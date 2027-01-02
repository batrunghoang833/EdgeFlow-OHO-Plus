package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.database.ContentObserver
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.edgeflow.oho.core.compat.HapticHelper
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.core.model.QuickToolItem
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Samsung One UI / Good Lock OHO+ v2.2 Quick Panel:
 * - Anchor-aligned opening: swiping from Left/Right edge at Y places the vertical center
 *   of the Quick Panel's Left/Right edge right at Y (clamped cleanly within screen safe insets).
 * - Adaptive Landscape mode: uses configurable 4..6 columns (default 6 columns = 2 compact rows)
 *   so Quick Panel fits comfortably in Landscape while still tracking vertical swipe position.
 * - 100% uniform icon sizing: every icon across Brightness, Audio/Media, and all 21 QuickToolItem
 *   tiles is rendered on a strict 24x24 normalized grid with identical optical bounding box & stroke weight.
 */
class QuickToolsOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val isTorchOn: () -> Boolean,
    private val onToolAction: (QuickToolItem, Boolean) -> Unit,
    private val onMediaAction: (ActionType) -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var rootView: FrameLayout? = null
    private var settingsObserver: ContentObserver? = null
    private var audioReceiver: BroadcastReceiver? = null
    private var receiverRegistered = false

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide, anchorRawY: Float = -1f) {
        if (isShowing) dismiss() else show(config, side, anchorRawY)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig, side: EdgeSide, anchorRawY: Float = -1f) {
        dismiss()
        val screen = ScreenMetricsHelper.read(context)
        val isLandscape = screen.isLandscape
        val cols = if (isLandscape) config.quickToolsLandscapeColumns.coerceIn(4, 6) else 4

        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val accent = config.animationColorArgb.toInt()
        // Samsung One UI frosted dark tile palette
        val inactiveCircleBg = Color.argb(
            58,
            (Color.red(accent) * 0.75f + 55).toInt().coerceIn(0, 255),
            (Color.green(accent) * 0.75f + 60).toInt().coerceIn(0, 255),
            (Color.blue(accent) * 0.75f + 70).toInt().coerceIn(0, 255)
        )
        val activeCircleBg = Color.rgb(245, 248, 255)
        val activeIconTint = Color.rgb(17, 22, 32)
        val inactiveIconTint = accent

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(76, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        // Responsive width: compact 252dp in 4-col portrait; sleek 328dp in 6-col landscape
        val targetDpWidth = when {
            isLandscape && cols == 6 -> 328
            isLandscape && cols == 5 -> 290
            else -> 252
        }
        val cardWidth = minOf((screen.widthPx * (if (isLandscape) 0.56f else 0.70f)).toInt(), dp(targetDpWidth))
        val padH = dp(12)
        val padV = dp(if (isLandscape) 10 else 12)

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(padH, padV, padH, padV)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb(242, 22, 24, 31))
                setStroke(dp(1), Color.argb(46, 255, 255, 255))
            }
            elevation = dp(14).toFloat()
            isClickable = true
            alpha = 0.80f
            scaleX = 0.92f
            scaleY = 0.92f
        }

        // Live widget references for real-time ContentObserver & BroadcastReceiver sync
        val hwMaxBrightness = ScreenMetricsHelper.hardwareMaxBrightness()
        var brightSliderRef: PillSliderView? = null
        var autoBtnRef: TextView? = null
        var volSliderRef: PillSliderView? = null
        var speakerIconRef: QuickPanelHeaderIconView? = null
        var soundTileUpdater: (() -> Unit)? = null

        fun readBrightnessValue(maxScale: Int): Int {
            val rawInt = try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            } catch (_: Throwable) { -1 }
            if (rawInt in 0..65535) return rawInt
            val rawFloat = try {
                Settings.System.getFloat(context.contentResolver, "screen_brightness_float", -1f)
            } catch (_: Throwable) { -1f }
            return if (rawFloat in 0f..1f) (rawFloat * maxScale).roundToInt() else (maxScale / 2)
        }

        fun readBrightnessAuto(): Boolean = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (_: Throwable) { false }

        fun currentSpeakerGlyph(): HeaderGlyph = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> HeaderGlyph.SPEAKER_MUTE
            AudioManager.RINGER_MODE_VIBRATE -> HeaderGlyph.SPEAKER_VIBRATE
            else -> HeaderGlyph.SPEAKER
        }

        fun updateAutoBtnUi(isAuto: Boolean) {
            val btn = autoBtnRef ?: return
            btn.setTextColor(if (isAuto) activeIconTint else Color.WHITE)
            (btn.background as? GradientDrawable)?.setColor(
                if (isAuto) activeCircleBg else Color.argb(46, 255, 255, 255)
            )
        }

        fun syncBrightnessFromSystem() {
            val slider = brightSliderRef
            if (slider != null && !slider.isDragging) {
                val curMax = slider.getMax()
                val raw = readBrightnessValue(curMax)
                if (raw > curMax && raw <= 65535) {
                    val bumpedMax = when {
                        raw > 4095 -> 16383
                        raw > 2047 -> 4095
                        else -> 2047
                    }
                    slider.setMax(maxOf(bumpedMax, raw))
                }
                slider.setProgressSilently(raw.coerceAtLeast(1))
            }
            updateAutoBtnUi(readBrightnessAuto())
        }

        fun syncVolumeFromSystem() {
            val slider = volSliderRef
            if (slider != null && !slider.isDragging) {
                val maxM = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val curM = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxM)
                slider.setMax(maxM)
                slider.setProgressSilently(curM)
            }
            speakerIconRef?.setGlyph(currentSpeakerGlyph())
            soundTileUpdater?.invoke()
        }

        // --- 1. Brightness Pill Row (Samsung One UI style) ---
        if (config.showBrightnessSliderInQuickTools) {
            val initialBright = readBrightnessValue(hwMaxBrightness)
            val initialMax = maxOf(
                hwMaxBrightness,
                when {
                    initialBright > 4095 -> 16383
                    initialBright > 255 -> 4095
                    else -> 255
                }
            )
            val initialAuto = readBrightnessAuto()

            val brightRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(if (isLandscape) 28 else 30)
                ).apply {
                    marginStart = dp(2)
                    marginEnd = dp(2)
                    bottomMargin = dp(if (isLandscape) 6 else 8)
                }
            }

            brightRow.addView(QuickPanelHeaderIconView(context, HeaderGlyph.SUN, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(9) }
            })

            val brightSlider = PillSliderView(
                context = context,
                max = initialMax,
                initialProgress = initialBright.coerceIn(1, initialMax),
                activeColor = accent,
                trackColor = Color.argb(68, 255, 255, 255),
                barHeightPx = dp(20).toFloat()
            ) { value ->
                if (PermissionChecker.canWriteSettings(context)) {
                    try {
                        if (readBrightnessAuto()) {
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                            )
                            updateAutoBtnUi(false)
                        }
                        val maxNow = brightSliderRef?.getMax() ?: initialMax
                        val clamped = value.coerceIn(1, maxNow)
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            clamped
                        )
                    } catch (_: Throwable) { }
                } else {
                    dismiss()
                    HyperOsHelper.openWriteSettings(context)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f)
            }
            brightSliderRef = brightSlider

            val autoBtn = TextView(context).apply {
                text = "A"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                paint.isFakeBoldText = true
                setTextColor(if (initialAuto) activeIconTint else Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginStart = dp(8) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (initialAuto) activeCircleBg else Color.argb(46, 255, 255, 255))
                }
                setOnClickListener {
                    if (!PermissionChecker.canWriteSettings(context)) {
                        dismiss()
                        HyperOsHelper.openWriteSettings(context)
                        return@setOnClickListener
                    }
                    val nextAuto = !readBrightnessAuto()
                    try {
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            if (nextAuto) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                            else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                    } catch (_: Throwable) { }
                    updateAutoBtnUi(nextAuto)
                    for (delayMs in longArrayOf(120L, 350L, 700L, 1200L)) {
                        mainHandler.postDelayed({
                            if (isShowing) syncBrightnessFromSystem()
                        }, delayMs)
                    }
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                }
            }
            autoBtnRef = autoBtn

            brightRow.addView(brightSlider)
            brightRow.addView(autoBtn)
            card.addView(brightRow)
        }

        // --- 2. Samsung Audio & Media Sub-Card (Uniform 20dp icons, Arrows = ±10% Volume!) ---
        if (config.showVolumeSliderInQuickTools || config.showMediaControlsInQuickTools) {
            val audioBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(if (isLandscape) 7 else 9), dp(10), dp(if (isLandscape) 6 else 8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.argb(215, 9, 11, 16))
                    setStroke(dp(1), Color.argb(28, 255, 255, 255))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(if (isLandscape) 7 else 10) }
            }

            val maxMusic = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curMusic = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxMusic)

            if (config.showVolumeSliderInQuickTools) {
                val volRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(28)
                    )
                }
                val speakerIcon = QuickPanelHeaderIconView(context, currentSpeakerGlyph(), accent).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(9) }
                    setOnClickListener {
                        onToolAction(QuickToolItem.SOUND_MODE, false)
                        HapticHelper.perform(context, HapticStyle.LIGHT)
                    }
                }
                speakerIconRef = speakerIcon

                val volSlider = PillSliderView(
                    context = context,
                    max = maxMusic,
                    initialProgress = curMusic,
                    activeColor = accent,
                    trackColor = Color.argb(68, 255, 255, 255),
                    barHeightPx = dp(20).toFloat()
                ) { value ->
                    try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, maxMusic), 0)
                    } catch (_: Throwable) { }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(28), 1f)
                }
                volSliderRef = volSlider
                volRow.addView(speakerIcon)
                volRow.addView(volSlider)
                audioBox.addView(volRow)
            }

            if (config.showMediaControlsInQuickTools) {
                val ctrlRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(if (isLandscape) 26 else 28)
                    ).apply { topMargin = dp(if (config.showVolumeSliderInQuickTools) 6 else 0) }
                }

                fun addCtrlButton(glyph: HeaderGlyph, onClick: () -> Unit) {
                    val slot = FrameLayout(context).apply {
                        layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.MATCH_PARENT, 1f)
                        setOnClickListener { onClick() }
                    }
                    slot.addView(QuickPanelHeaderIconView(context, glyph, accent).apply {
                        layoutParams = FrameLayout.LayoutParams(dp(19), dp(19), Gravity.CENTER)
                    })
                    ctrlRow.addView(slot)
                }

                addCtrlButton(HeaderGlyph.MEDIA_PREV) {
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                    onMediaAction(ActionType.MEDIA_PREV)
                }
                addCtrlButton(HeaderGlyph.MEDIA_PLAY) {
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                    onMediaAction(ActionType.MEDIA_PLAY_PAUSE)
                }
                addCtrlButton(HeaderGlyph.MEDIA_NEXT) {
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                    onMediaAction(ActionType.MEDIA_NEXT)
                }

                fun nudgeVolume(direction: Int) {
                    val cur = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxMusic)
                    val next = computeSteppedVolume(cur, maxMusic, direction)
                    try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, 0)
                    } catch (_: Throwable) { }
                    volSliderRef?.setProgressSilently(next)
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                }

                addCtrlButton(HeaderGlyph.CHEVRON_UP) { nudgeVolume(+1) }
                addCtrlButton(HeaderGlyph.CHEVRON_DOWN) { nudgeVolume(-1) }
                audioBox.addView(ctrlRow)
            }
            card.addView(audioBox)
        }

        // --- 3. Samsung Circular Icon Grid (Uniform 20dp icon in 43/40dp circle) ---
        val grid = GridLayout(context).apply {
            columnCount = cols
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val items = config.quickToolItems.take(18)
        val tileSize = dp(if (isLandscape) 40 else 44)
        val cellHeight = dp(if (isLandscape) 46 else 51)
        val iconBoxSize = dp(if (isLandscape) 19 else 20)

        for (item in items) {
            val active = isItemActive(item, audio, config)
            val wrapper = FrameLayout(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = cellHeight
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                }
            }
            val circle = FrameLayout(context).apply {
                layoutParams = FrameLayout.LayoutParams(tileSize, tileSize, Gravity.CENTER)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (active) activeCircleBg else inactiveCircleBg)
                }
            }
            val icon = QuickToolBadgeIconView(
                context = context,
                item = item,
                ringerModeProvider = { audio.ringerMode },
                tint = if (active) activeIconTint else inactiveIconTint
            ).apply {
                layoutParams = FrameLayout.LayoutParams(iconBoxSize, iconBoxSize, Gravity.CENTER)
            }
            circle.addView(icon)

            fun updateCircleVisual(nowActive: Boolean) {
                (circle.background as? GradientDrawable)?.setColor(
                    if (nowActive) activeCircleBg else inactiveCircleBg
                )
                icon.setTint(if (nowActive) activeIconTint else inactiveIconTint)
                icon.invalidate()
            }
            if (item == QuickToolItem.SOUND_MODE) {
                soundTileUpdater = { updateCircleVisual(isItemActive(item, audio, config)) }
            }

            circle.setOnClickListener {
                HapticHelper.perform(context, HapticStyle.LIGHT)
                val shouldDismiss = item in DISMISS_ON_CLICK
                if (shouldDismiss) dismiss()
                onToolAction(item, false)
                if (!shouldDismiss && isShowing) {
                    mainHandler.postDelayed({
                        if (isShowing) updateCircleVisual(isItemActive(item, audio, config))
                    }, 340L)
                }
            }
            circle.setOnLongClickListener {
                HapticHelper.perform(context, HapticStyle.MEDIUM)
                dismiss()
                onToolAction(item, true)
                true
            }
            wrapper.addView(circle)
            grid.addView(wrapper)
        }

        // Pad incomplete final row so GridLayout column weights stay 100% equal
        val remainder = items.size % cols
        if (remainder != 0) {
            for (k in 0 until (cols - remainder)) {
                grid.addView(View(context).apply {
                    layoutParams = GridLayout.LayoutParams().apply {
                        width = 0
                        height = cellHeight
                        columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    }
                })
            }
        }

        if (isLandscape) {
            val maxGridH = (screen.heightPx * 0.54f).toInt().coerceAtLeast(dp(96))
            grid.measure(
                View.MeasureSpec.makeMeasureSpec(cardWidth - padH * 2, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED)
            )
            if (grid.measuredHeight > maxGridH) {
                val scroll = ScrollView(context).apply {
                    isVerticalScrollBarEnabled = false
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        maxGridH
                    )
                    addView(grid)
                }
                card.addView(scroll)
            } else {
                card.addView(grid)
            }
        } else {
            card.addView(grid)
        }

        // --- 4. Exact Swipe-Anchor Vertical Alignment ---
        // Measure exact card height so the midpoint of the Left/Right edge of Quick Panel
        // lands directly on `anchorRawY` (clamped safely inside screen top/bottom insets).
        val maxAllowedCardH = (screen.heightPx - screen.topInsetPx - screen.bottomInsetPx - dp(16))
            .coerceAtLeast(dp(160))
        card.measure(
            View.MeasureSpec.makeMeasureSpec(cardWidth, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(maxAllowedCardH, View.MeasureSpec.AT_MOST)
        )
        val measuredH = card.measuredHeight.coerceAtLeast(dp(140))
        val safeTop = maxOf(screen.topInsetPx, dp(8)) + dp(6)
        val safeBottomPad = maxOf(screen.bottomInsetPx, dp(8)) + dp(6)
        val desiredAnchorY = if (anchorRawY > 0f) anchorRawY else (screen.heightPx * 0.50f)
        val resolvedTopMargin = computeAnchoredTopMargin(
            anchorY = desiredAnchorY,
            cardHeight = measuredH,
            screenHeight = screen.heightPx,
            safeTop = safeTop,
            safeBottomPadding = safeBottomPad
        )

        card.pivotX = if (side == EdgeSide.LEFT) 0f else cardWidth.toFloat()
        card.pivotY = (desiredAnchorY - resolvedTopMargin).coerceIn(dp(24).toFloat(), (measuredH - dp(24)).toFloat())

        val cardLp = FrameLayout.LayoutParams(cardWidth, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = (if (side == EdgeSide.LEFT) Gravity.START else Gravity.END) or Gravity.TOP
            topMargin = resolvedTopMargin
            marginStart = dp(12)
            marginEnd = dp(12)
        }
        backdrop.addView(card, cardLp)

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        if (SafeWindowManager.addView(wm, backdrop, lp)) {
            rootView = backdrop
            backdrop.requestFocus()
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(115L).start()
            registerLiveObservers(
                onBrightnessChanged = { syncBrightnessFromSystem() },
                onVolumeChanged = { syncVolumeFromSystem() }
            )
            mainHandler.post {
                if (isShowing) {
                    syncBrightnessFromSystem()
                    syncVolumeFromSystem()
                }
            }
        }
    }

    private fun registerLiveObservers(
        onBrightnessChanged: () -> Unit,
        onVolumeChanged: () -> Unit
    ) {
        unregisterLiveObservers()

        val observer = object : ContentObserver(mainHandler) {
            override fun onChange(selfChange: Boolean, uri: Uri?) {
                onBrightnessChanged()
            }
        }
        try {
            val cr = context.contentResolver
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS),
                false,
                observer
            )
            cr.registerContentObserver(
                Settings.System.getUriFor(Settings.System.SCREEN_BRIGHTNESS_MODE),
                false,
                observer
            )
            cr.registerContentObserver(
                Settings.System.getUriFor("screen_brightness_float"),
                false,
                observer
            )
            settingsObserver = observer
        } catch (_: Throwable) { }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context?, intent: Intent?) {
                when (intent?.action) {
                    ACTION_VOLUME_CHANGED -> {
                        val stream = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, -1)
                        if (stream == AudioManager.STREAM_MUSIC || stream == -1) {
                            onVolumeChanged()
                        }
                    }
                    AudioManager.RINGER_MODE_CHANGED_ACTION -> {
                        onVolumeChanged()
                    }
                }
            }
        }
        try {
            val filter = IntentFilter().apply {
                addAction(ACTION_VOLUME_CHANGED)
                addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.registerReceiver(receiver, filter, Context.RECEIVER_EXPORTED)
            } else {
                context.registerReceiver(receiver, filter)
            }
            audioReceiver = receiver
            receiverRegistered = true
        } catch (_: Throwable) { }
    }

    private fun unregisterLiveObservers() {
        settingsObserver?.let {
            try { context.contentResolver.unregisterContentObserver(it) } catch (_: Throwable) { }
        }
        settingsObserver = null

        if (receiverRegistered) {
            audioReceiver?.let {
                try { context.unregisterReceiver(it) } catch (_: Throwable) { }
            }
            receiverRegistered = false
        }
        audioReceiver = null
    }

    fun dismiss() {
        unregisterLiveObservers()
        mainHandler.removeCallbacksAndMessages(null)
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun isItemActive(item: QuickToolItem, audio: AudioManager, config: EdgeFlowConfig): Boolean {
        return when (item) {
            QuickToolItem.WIFI_PANEL -> SecureSettingsHelper.isWifiEnabled(context)
            QuickToolItem.MOBILE_DATA_PANEL -> SecureSettingsHelper.isMobileDataEnabled(context)
            QuickToolItem.BLUETOOTH_PANEL -> SecureSettingsHelper.isBluetoothEnabled(context)
            QuickToolItem.NFC_PANEL -> SecureSettingsHelper.isNfcEnabled(context)
            QuickToolItem.FLASHLIGHT -> isTorchOn()
            QuickToolItem.AUTO_ROTATE -> try {
                Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
            } catch (_: Throwable) { false }
            QuickToolItem.DND -> try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
                nm.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL
            } catch (_: Throwable) { false }
            QuickToolItem.SOUND_MODE -> audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
            QuickToolItem.PAUSE_HANDLES -> config.paused
            else -> false
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        private const val ACTION_VOLUME_CHANGED = "android.media.VOLUME_CHANGED_ACTION"
        private const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"

        /** Adjusts volume by ~10% of max volume per tap (minimum 1 step). */
        fun computeSteppedVolume(current: Int, max: Int, direction: Int): Int {
            val safeMax = max.coerceAtLeast(1)
            val step = (safeMax * 0.10f).roundToInt().coerceAtLeast(1)
            return (current + direction * step).coerceIn(0, safeMax)
        }

        /** Computes clamped topMargin placing the vertical center of the Quick Panel at `anchorY`. */
        fun computeAnchoredTopMargin(
            anchorY: Float,
            cardHeight: Int,
            screenHeight: Int,
            safeTop: Int,
            safeBottomPadding: Int
        ): Int {
            val targetY = if (anchorY > 0f) anchorY else screenHeight * 0.5f
            val maxTop = (screenHeight - safeBottomPadding - cardHeight).coerceAtLeast(safeTop)
            return (targetY - cardHeight / 2f).roundToInt().coerceIn(safeTop, maxTop)
        }

        private val DISMISS_ON_CLICK = setOf(
            QuickToolItem.WIFI_PANEL,
            QuickToolItem.MOBILE_DATA_PANEL,
            QuickToolItem.BLUETOOTH_PANEL,
            QuickToolItem.NFC_PANEL,
            QuickToolItem.SCREENSHOT,
            QuickToolItem.LOCK_SCREEN,
            QuickToolItem.SPLIT_SCREEN,
            QuickToolItem.NOTIFICATIONS,
            QuickToolItem.QUICK_SETTINGS,
            QuickToolItem.POWER_MENU,
            QuickToolItem.VIRTUAL_TOUCHPAD,
            QuickToolItem.TASK_SWITCHER,
            QuickToolItem.QUICK_LAUNCHER,
            QuickToolItem.FLOATING_NAV,
            QuickToolItem.PIE_MENU,
            QuickToolItem.PAUSE_HANDLES,
            QuickToolItem.BANK_MODE
        )
    }
}

/** Thick rounded pill slider matching Samsung One UI 7 / OHO+ aesthetics with enlarged touch target. */
@SuppressLint("ViewConstructor")
private class PillSliderView(
    context: Context,
    private var max: Int,
    initialProgress: Int,
    activeColor: Int,
    trackColor: Int,
    private val barHeightPx: Float,
    private val onProgressChanged: (Int) -> Unit
) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeColor }
    private val rect = RectF()
    private val fillRect = RectF()
    private val clipPath = Path()
    private var progress = initialProgress.coerceIn(0, max.coerceAtLeast(1))
    var isDragging: Boolean = false
        private set

    fun getMax(): Int = max

    fun setMax(newMax: Int) {
        val safe = newMax.coerceAtLeast(1)
        if (safe != max) {
            max = safe
            progress = progress.coerceIn(0, max)
            invalidate()
        }
    }

    fun setProgressSilently(value: Int) {
        val next = value.coerceIn(0, max.coerceAtLeast(1))
        if (next != progress) {
            progress = next
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val totalH = height.toFloat()
        if (w <= 0f || totalH <= 0f) return
        val h = barHeightPx.coerceIn(10f, totalH)
        val top = (totalH - h) / 2f
        val bottom = top + h
        val r = h / 2f
        rect.set(0f, top, w, bottom)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        if (progress <= 0) return
        val fraction = (progress.toFloat() / max.coerceAtLeast(1)).coerceIn(0f, 1f)
        val fillW = (w * fraction).coerceAtLeast(h)
        val save = canvas.save()
        clipPath.reset()
        clipPath.addRoundRect(rect, r, r, Path.Direction.CW)
        canvas.clipPath(clipPath)
        fillRect.set(0f, top, fillW.coerceAtMost(w), bottom)
        canvas.drawRoundRect(fillRect, r, r, fillPaint)
        canvas.restoreToCount(save)
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (width <= 0) return false
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                isDragging = true
                parent?.requestDisallowInterceptTouchEvent(true)
                val pct = (event.x / width.toFloat()).coerceIn(0f, 1f)
                val next = (pct * max).roundToInt()
                if (next != progress) {
                    progress = next
                    invalidate()
                    onProgressChanged(next)
                }
                return true
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                isDragging = false
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    val pct = (event.x / width.toFloat()).coerceIn(0f, 1f)
                    val next = (pct * max).roundToInt()
                    if (next != progress) {
                        progress = next
                        invalidate()
                        onProgressChanged(next)
                    }
                }
                return true
            }
        }
        return super.onTouchEvent(event)
    }
}

private enum class HeaderGlyph {
    SUN, SPEAKER, SPEAKER_VIBRATE, SPEAKER_MUTE,
    MEDIA_PREV, MEDIA_PLAY, MEDIA_NEXT,
    CHEVRON_UP, CHEVRON_DOWN
}

/**
 * Uniform 24x24 normalized header & media glyphs so Sun, Speaker, Prev, Play, Next, and Up/Down
 * all share identical optical size and stroke weight.
 */
@SuppressLint("ViewConstructor")
private class QuickPanelHeaderIconView(
    context: Context,
    private var glyph: HeaderGlyph,
    tint: Int
) : View(context) {
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()
    private val rect = RectF()

    fun setGlyph(newGlyph: HeaderGlyph) {
        if (glyph != newGlyph) {
            glyph = newGlyph
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val u = size / 24f
        val ox = (width - size) / 2f
        val oy = (height - size) / 2f
        fun x(v: Float) = ox + v * u
        fun y(v: Float) = oy + v * u

        stroke.strokeWidth = (2.05f * u).coerceAtLeast(2.1f)
        path.reset()

        when (glyph) {
            HeaderGlyph.SUN -> {
                canvas.drawCircle(x(12f), y(12f), 4.0f * u, fill)
                for (i in 0 until 8) {
                    val a = Math.toRadians(i * 45.0)
                    val ca = cos(a).toFloat()
                    val sa = sin(a).toFloat()
                    canvas.drawLine(
                        x(12f + ca * 6.3f), y(12f + sa * 6.3f),
                        x(12f + ca * 8.6f), y(12f + sa * 8.6f),
                        stroke
                    )
                }
            }
            HeaderGlyph.SPEAKER, HeaderGlyph.SPEAKER_VIBRATE, HeaderGlyph.SPEAKER_MUTE -> {
                drawSamsungSpeakerCone(canvas, ::x, ::y, fill)
                when (glyph) {
                    HeaderGlyph.SPEAKER -> {
                        rect.set(x(11.6f), y(8.2f), x(16.0f), y(15.8f))
                        canvas.drawArc(rect, -52f, 104f, false, stroke)
                        rect.set(x(12.2f), y(5.4f), x(19.4f), y(18.6f))
                        canvas.drawArc(rect, -50f, 100f, false, stroke)
                    }
                    HeaderGlyph.SPEAKER_VIBRATE -> {
                        path.moveTo(x(15.2f), y(7.5f))
                        path.lineTo(x(16.8f), y(9.7f))
                        path.lineTo(x(15.2f), y(12.0f))
                        path.lineTo(x(16.8f), y(14.3f))
                        path.lineTo(x(15.2f), y(16.5f))
                        canvas.drawPath(path, stroke)
                    }
                    HeaderGlyph.SPEAKER_MUTE -> {
                        canvas.drawLine(x(14.5f), y(9.2f), x(19.2f), y(14.8f), stroke)
                        canvas.drawLine(x(19.2f), y(9.2f), x(14.5f), y(14.8f), stroke)
                    }
                    else -> Unit
                }
            }
            HeaderGlyph.MEDIA_PREV -> {
                canvas.drawLine(x(6.2f), y(6.4f), x(6.2f), y(17.6f), stroke)
                path.moveTo(x(17.8f), y(6.2f))
                path.lineTo(x(8.8f), y(12.0f))
                path.lineTo(x(17.8f), y(17.8f))
                path.close()
                canvas.drawPath(path, fill)
            }
            HeaderGlyph.MEDIA_PLAY -> {
                path.moveTo(x(7.4f), y(5.6f))
                path.lineTo(x(18.4f), y(12.0f))
                path.lineTo(x(7.4f), y(18.4f))
                path.close()
                canvas.drawPath(path, fill)
            }
            HeaderGlyph.MEDIA_NEXT -> {
                path.moveTo(x(6.2f), y(6.2f))
                path.lineTo(x(15.2f), y(12.0f))
                path.lineTo(x(6.2f), y(17.8f))
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawLine(x(17.8f), y(6.4f), x(17.8f), y(17.6f), stroke)
            }
            HeaderGlyph.CHEVRON_UP -> {
                path.moveTo(x(5.8f), y(15.0f))
                path.lineTo(x(12.0f), y(8.8f))
                path.lineTo(x(18.2f), y(15.0f))
                canvas.drawPath(path, stroke)
            }
            HeaderGlyph.CHEVRON_DOWN -> {
                path.moveTo(x(5.8f), y(9.0f))
                path.lineTo(x(12.0f), y(15.2f))
                path.lineTo(x(18.2f), y(9.0f))
                canvas.drawPath(path, stroke)
            }
        }
    }
}

private inline fun drawSamsungSpeakerCone(
    canvas: Canvas,
    x: (Float) -> Float,
    y: (Float) -> Float,
    fillPaint: Paint
) {
    val p = Path().apply {
        moveTo(x(4.6f), y(9.3f))
        lineTo(x(8.2f), y(9.3f))
        lineTo(x(12.6f), y(5.4f))
        lineTo(x(12.6f), y(18.6f))
        lineTo(x(8.2f), y(14.7f))
        lineTo(x(4.6f), y(14.7f))
        close()
    }
    canvas.drawPath(p, fillPaint)
}

/**
 * Uniform 24x24 Samsung One UI vector glyphs for ALL 21 QuickToolItem circular buttons.
 * Every single icon occupies the exact same [4.5..19.5] optical box with uniform 2.05u stroke width
 * so there is zero size discrepancy ("cái to cái nhỏ") across any combination of tiles.
 */
@SuppressLint("ViewConstructor")
private class QuickToolBadgeIconView(
    context: Context,
    private val item: QuickToolItem,
    private val ringerModeProvider: () -> Int,
    private var tint: Int
) : View(context) {
    private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun setTint(newTint: Int) {
        if (tint != newTint) {
            tint = newTint
            stroke.color = newTint
            fill.color = newTint
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val size = minOf(width, height).toFloat()
        if (size <= 0f) return
        val u = size / 24f
        val ox = (width - size) / 2f
        val oy = (height - size) / 2f
        fun x(v: Float) = ox + v * u
        fun y(v: Float) = oy + v * u

        stroke.strokeWidth = (2.05f * u).coerceAtLeast(2.1f)
        path.reset()

        when (item) {
            QuickToolItem.WIFI_PANEL -> {
                // Samsung 3-wave concentric Wi-Fi fan + crisp bottom dot
                for (rad in floatArrayOf(11.4f, 7.8f, 4.3f)) {
                    rect.set(x(12f - rad), y(17.6f - rad), x(12f + rad), y(17.6f + rad))
                    canvas.drawArc(rect, -136f, 92f, false, stroke)
                }
                canvas.drawCircle(x(12f), y(17.8f), 1.45f * u, fill)
            }
            QuickToolItem.MOBILE_DATA_PANEL -> {
                // Bold twin vertical arrows (Samsung Mobile Data ↓↑)
                canvas.drawLine(x(8.5f), y(5.2f), x(8.5f), y(18.6f), stroke)
                path.moveTo(x(5.6f), y(15.5f))
                path.lineTo(x(8.5f), y(18.8f))
                path.lineTo(x(11.4f), y(15.5f))
                canvas.drawPath(path, stroke)

                path.reset()
                canvas.drawLine(x(15.5f), y(18.8f), x(15.5f), y(5.4f), stroke)
                path.moveTo(x(12.6f), y(8.5f))
                path.lineTo(x(15.5f), y(5.2f))
                path.lineTo(x(18.4f), y(8.5f))
                canvas.drawPath(path, stroke)
            }
            QuickToolItem.SOUND_MODE -> {
                drawSamsungSpeakerCone(canvas, ::x, ::y, fill)
                when (ringerModeProvider()) {
                    AudioManager.RINGER_MODE_SILENT -> {
                        canvas.drawLine(x(14.6f), y(9.2f), x(19.2f), y(14.8f), stroke)
                        canvas.drawLine(x(19.2f), y(9.2f), x(14.6f), y(14.8f), stroke)
                    }
                    AudioManager.RINGER_MODE_VIBRATE -> {
                        path.moveTo(x(15.4f), y(7.4f))
                        path.lineTo(x(17.0f), y(9.7f))
                        path.lineTo(x(15.4f), y(12.0f))
                        path.lineTo(x(17.0f), y(14.3f))
                        path.lineTo(x(15.4f), y(16.6f))
                        canvas.drawPath(path, stroke)
                    }
                    else -> {
                        rect.set(x(11.6f), y(8.2f), x(16.0f), y(15.8f))
                        canvas.drawArc(rect, -52f, 104f, false, stroke)
                        rect.set(x(12.2f), y(5.4f), x(19.4f), y(18.6f))
                        canvas.drawArc(rect, -50f, 100f, false, stroke)
                    }
                }
            }
            QuickToolItem.BLUETOOTH_PANEL -> {
                path.moveTo(x(8.0f), y(8.4f))
                path.lineTo(x(16.2f), y(15.6f))
                path.lineTo(x(12.0f), y(19.2f))
                path.lineTo(x(12.0f), y(4.8f))
                path.lineTo(x(16.2f), y(8.4f))
                path.lineTo(x(8.0f), y(15.6f))
                canvas.drawPath(path, stroke)
            }
            QuickToolItem.AUTO_ROTATE -> {
                // Samsung Auto-Rotate phone + curved rotation arrow
                rect.set(x(7.4f), y(5.2f), x(16.6f), y(18.8f))
                canvas.drawRoundRect(rect, 2.2f * u, 2.2f * u, stroke)
                rect.set(x(9.4f), y(9.4f), x(14.6f), y(14.6f))
                canvas.drawArc(rect, -40f, 245f, false, stroke)
                path.moveTo(x(13.2f), y(8.2f))
                path.lineTo(x(15.0f), y(10.2f))
                path.lineTo(x(12.8f), y(11.0f))
                canvas.drawPath(path, stroke)
            }
            QuickToolItem.FLASHLIGHT -> {
                rect.set(x(7.6f), y(4.8f), x(16.4f), y(7.6f))
                canvas.drawRoundRect(rect, 1.1f * u, 1.1f * u, fill)
                path.moveTo(x(7.8f), y(8.4f))
                path.lineTo(x(16.2f), y(8.4f))
                path.lineTo(x(14.4f), y(11.6f))
                path.lineTo(x(14.4f), y(19.2f))
                path.lineTo(x(9.6f), y(19.2f))
                path.lineTo(x(9.6f), y(11.6f))
                path.close()
                canvas.drawPath(path, fill)
            }
            QuickToolItem.SCREENSHOT -> {
                val a = 5.2f
                val b = 18.8f
                val arm = 3.8f
                path.moveTo(x(a), y(a + arm)); path.lineTo(x(a), y(a)); path.lineTo(x(a + arm), y(a))
                path.moveTo(x(b - arm), y(a)); path.lineTo(x(b), y(a)); path.lineTo(x(b), y(a + arm))
                path.moveTo(x(b), y(b - arm)); path.lineTo(x(b), y(b)); path.lineTo(x(b - arm), y(b))
                path.moveTo(x(a + arm), y(b)); path.lineTo(x(a), y(b)); path.lineTo(x(a), y(b - arm))
                canvas.drawPath(path, stroke)
                rect.set(x(9.0f), y(9.6f), x(15.0f), y(14.4f))
                canvas.drawRoundRect(rect, 1.2f * u, 1.2f * u, fill)
            }
            QuickToolItem.BANK_MODE -> {
                // Full-scale Samsung Knox Shield + Checkmark
                path.moveTo(x(12.0f), y(4.8f))
                path.lineTo(x(18.4f), y(7.6f))
                path.lineTo(x(18.4f), y(12.4f))
                path.cubicTo(x(18.4f), y(16.2f), x(15.5f), y(18.4f), x(12.0f), y(19.4f))
                path.cubicTo(x(8.5f), y(18.4f), x(5.6f), y(16.2f), x(5.6f), y(12.4f))
                path.lineTo(x(5.6f), y(7.6f))
                path.close()
                canvas.drawPath(path, stroke)
                path.reset()
                path.moveTo(x(9.3f), y(12.1f))
                path.lineTo(x(11.3f), y(14.2f))
                path.lineTo(x(15.0f), y(10.2f))
                canvas.drawPath(path, stroke)
            }
            QuickToolItem.LOCK_SCREEN -> {
                // Full-scale rounded Samsung Padlock
                rect.set(x(6.4f), y(10.8f), x(17.6f), y(18.8f))
                canvas.drawRoundRect(rect, 2.2f * u, 2.2f * u, stroke)
                rect.set(x(8.5f), y(5.2f), x(15.5f), y(11.6f))
                canvas.drawArc(rect, 180f, 180f, false, stroke)
                canvas.drawCircle(x(12f), y(14.8f), 1.35f * u, fill)
            }
            QuickToolItem.NFC_PANEL -> {
                rect.set(x(5.6f), y(5.2f), x(18.4f), y(18.8f))
                canvas.drawRoundRect(rect, 2.6f * u, 2.6f * u, stroke)
                path.moveTo(x(9.2f), y(15.6f))
                path.lineTo(x(9.2f), y(8.4f))
                path.lineTo(x(14.8f), y(15.6f))
                path.lineTo(x(14.8f), y(8.4f))
                canvas.drawPath(path, stroke)
            }
            QuickToolItem.POWER_MENU -> {
                // Full-scale bold Samsung Power symbol (matches Wi-Fi & Bluetooth visual weight!)
                rect.set(x(5.4f), y(5.8f), x(18.6f), y(19.0f))
                canvas.drawArc(rect, -56f, 292f, false, stroke)
                canvas.drawLine(x(12.0f), y(4.8f), x(12.0f), y(11.8f), stroke)
            }
            QuickToolItem.VIRTUAL_TOUCHPAD -> {
                // Full-scale trackpad frame + crisp cursor arrow
                rect.set(x(5.2f), y(5.6f), x(18.8f), y(18.4f))
                canvas.drawRoundRect(rect, 2.4f * u, 2.4f * u, stroke)
                path.moveTo(x(9.6f), y(8.6f))
                path.lineTo(x(9.6f), y(15.6f))
                path.lineTo(x(11.9f), y(13.6f))
                path.lineTo(x(14.8f), y(14.6f))
                path.close()
                canvas.drawPath(path, fill)
            }
            QuickToolItem.DND -> {
                canvas.drawCircle(x(12f), y(12f), 6.8f * u, stroke)
                canvas.drawLine(x(8.4f), y(12f), x(15.6f), y(12f), stroke)
            }
            QuickToolItem.SPLIT_SCREEN -> {
                rect.set(x(5.4f), y(5.4f), x(18.6f), y(18.6f))
                canvas.drawRoundRect(rect, 2.4f * u, 2.4f * u, stroke)
                canvas.drawLine(x(5.6f), y(12f), x(18.4f), y(12f), stroke)
            }
            QuickToolItem.NOTIFICATIONS -> {
                path.moveTo(x(12f), y(5.0f))
                path.cubicTo(x(8.4f), y(5.0f), x(7.2f), y(8.0f), x(7.2f), y(11.8f))
                path.lineTo(x(5.8f), y(15.2f))
                path.lineTo(x(18.2f), y(15.2f))
                path.lineTo(x(16.8f), y(11.8f))
                path.cubicTo(x(16.8f), y(8.0f), x(15.6f), y(5.0f), x(12f), y(5.0f))
                canvas.drawPath(path, stroke)
                rect.set(x(10.0f), y(15.6f), x(14.0f), y(19.0f))
                canvas.drawArc(rect, 0f, 180f, false, stroke)
            }
            QuickToolItem.QUICK_SETTINGS -> {
                canvas.drawLine(x(5.6f), y(8.6f), x(18.4f), y(8.6f), stroke)
                canvas.drawCircle(x(9.6f), y(8.6f), 2.1f * u, fill)
                canvas.drawLine(x(5.6f), y(15.4f), x(18.4f), y(15.4f), stroke)
                canvas.drawCircle(x(14.6f), y(15.4f), 2.1f * u, fill)
            }
            QuickToolItem.TASK_SWITCHER -> {
                rect.set(x(5.2f), y(7.0f), x(12.2f), y(17.4f))
                canvas.drawRoundRect(rect, 1.8f * u, 1.8f * u, stroke)
                rect.set(x(10.6f), y(5.4f), x(18.8f), y(18.6f))
                canvas.drawRoundRect(rect, 1.8f * u, 1.8f * u, stroke)
            }
            QuickToolItem.QUICK_LAUNCHER -> {
                for (ry in floatArrayOf(5.6f, 13.0f)) {
                    for (rx in floatArrayOf(5.6f, 13.0f)) {
                        rect.set(x(rx), y(ry), x(rx + 5.4f), y(ry + 5.4f))
                        canvas.drawRoundRect(rect, 1.6f * u, 1.6f * u, stroke)
                    }
                }
            }
            QuickToolItem.FLOATING_NAV -> {
                rect.set(x(4.8f), y(8.4f), x(19.2f), y(15.6f))
                canvas.drawRoundRect(rect, 3.6f * u, 3.6f * u, stroke)
                canvas.drawCircle(x(8.6f), y(12f), 1.25f * u, fill)
                canvas.drawCircle(x(12.0f), y(12f), 1.25f * u, fill)
                canvas.drawCircle(x(15.4f), y(12f), 1.25f * u, fill)
            }
            QuickToolItem.PIE_MENU -> {
                canvas.drawCircle(x(12f), y(12f), 6.8f * u, stroke)
                canvas.drawCircle(x(12f), y(12f), 2.0f * u, fill)
                canvas.drawLine(x(12f), y(5.2f), x(12f), y(10.0f), stroke)
                canvas.drawLine(x(13.8f), y(13.1f), x(17.8f), y(15.5f), stroke)
                canvas.drawLine(x(10.2f), y(13.1f), x(6.2f), y(15.5f), stroke)
            }
            QuickToolItem.PAUSE_HANDLES -> {
                canvas.drawCircle(x(12f), y(12f), 6.8f * u, stroke)
                canvas.drawLine(x(9.8f), y(9.0f), x(9.8f), y(15.0f), stroke)
                canvas.drawLine(x(14.2f), y(9.0f), x(14.2f), y(15.0f), stroke)
            }
        }
    }
}
