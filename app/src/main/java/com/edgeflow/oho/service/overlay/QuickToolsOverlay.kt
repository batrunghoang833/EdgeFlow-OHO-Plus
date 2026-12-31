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
import android.widget.TextView
import com.edgeflow.oho.core.compat.ActionIconDrawer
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
 * Compact Samsung OHO+ v2.1 Quick Tools panel:
 * - Sized snugly for one-thumb reach (~248dp max width)
 * - Thick pill Brightness slider + Auto (A) toggle
 * - Separate rounded Audio & Media box with pill Volume slider, Prev / Play / Next,
 *   and Up / Down arrows adjusting media volume by ±10% per tap (updates slider live!)
 * - Clean 3x4 grid of 12 circular icon-only buttons using Samsung-style glyphs.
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

    fun toggle(config: EdgeFlowConfig, side: EdgeSide) {
        if (isShowing) dismiss() else show(config, side)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig, side: EdgeSide) {
        dismiss()
        val screen = ScreenMetricsHelper.read(context)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val accent = config.animationColorArgb.toInt()
        val inactiveCircleBg = Color.argb(66, Color.red(accent), Color.green(accent), Color.blue(accent))
        val activeCircleBg = Color.argb(245, 245, 248, 252)

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(80, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        // Compact Samsung-matched width
        val cardWidth = minOf((screen.widthPx * 0.67f).toInt(), dp(248))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(11), dp(11), dp(11), dp(11))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(240, 20, 17, 22))
                setStroke(dp(1), Color.argb(52, 255, 255, 255))
            }
            elevation = dp(12).toFloat()
            isClickable = true
            alpha = 0.78f
            scaleX = 0.94f
            scaleY = 0.94f
        }

        // Track live widgets so system changes update them in real time
        var brightSliderRef: PillSliderView? = null
        var autoBtnRef: TextView? = null
        var volSliderRef: PillSliderView? = null
        var soundTileUpdater: (() -> Unit)? = null

        fun readBrightnessValue(): Int {
            val rawInt = try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, -1)
            } catch (_: Throwable) { -1 }
            if (rawInt in 0..4095) return rawInt
            val rawFloat = try {
                Settings.System.getFloat(context.contentResolver, "screen_brightness_float", -1f)
            } catch (_: Throwable) { -1f }
            return if (rawFloat in 0f..1f) (rawFloat * 255f).roundToInt() else 128
        }

        fun readBrightnessAuto(): Boolean = try {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
        } catch (_: Throwable) { false }

        fun updateAutoBtnUi(isAuto: Boolean) {
            val btn = autoBtnRef ?: return
            btn.setTextColor(if (isAuto) Color.rgb(16, 20, 28) else Color.WHITE)
            (btn.background as? GradientDrawable)?.setColor(
                if (isAuto) activeCircleBg else Color.argb(46, 255, 255, 255)
            )
        }

        fun syncBrightnessFromSystem() {
            val slider = brightSliderRef
            if (slider != null && !slider.isDragging) {
                val raw = readBrightnessValue()
                // Support OEMs (e.g. some MIUI/HyperOS builds) that store brightness up to 4095
                if (raw > slider.getMax() && raw <= 4095) {
                    slider.setMax(4095)
                }
                slider.setProgressSilently(raw.coerceAtLeast(1))
            }
            updateAutoBtnUi(readBrightnessAuto())
        }

        fun syncVolumeFromSystem() {
            val slider = volSliderRef ?: return
            if (!slider.isDragging) {
                val maxM = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val curM = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxM)
                slider.setMax(maxM)
                slider.setProgressSilently(curM)
            }
            soundTileUpdater?.invoke()
        }

        // --- 1. Compact Brightness Pill Row ---
        if (config.showBrightnessSliderInQuickTools) {
            val initialBright = readBrightnessValue()
            val initialMax = if (initialBright > 255) 4095 else 255
            var autoBright = readBrightnessAuto()

            val brightRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(28)
                ).apply { bottomMargin = dp(8) }
            }

            brightRow.addView(SunGlyphView(context, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(dp(19), dp(19)).apply { marginEnd = dp(8) }
            })

            val brightSlider = PillSliderView(
                context = context,
                max = initialMax,
                initialProgress = initialBright.coerceIn(1, initialMax),
                activeColor = accent,
                trackColor = Color.argb(72, 255, 255, 255)
            ) { value ->
                if (PermissionChecker.canWriteSettings(context)) {
                    try {
                        if (autoBright) {
                            Settings.System.putInt(
                                context.contentResolver,
                                Settings.System.SCREEN_BRIGHTNESS_MODE,
                                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                            )
                            autoBright = false
                            updateAutoBtnUi(false)
                        }
                        val maxNow = brightSliderRef?.getMax() ?: initialMax
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            value.coerceIn(1, maxNow)
                        )
                    } catch (_: Throwable) { }
                } else {
                    dismiss()
                    HyperOsHelper.openWriteSettings(context)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(20), 1f)
            }
            brightSliderRef = brightSlider

            val autoBtn = TextView(context).apply {
                text = "A"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                paint.isFakeBoldText = true
                setTextColor(if (autoBright) Color.rgb(16, 20, 28) else Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginStart = dp(7) }
                background = GradientDrawable().apply {
                    shape = GradientDrawable.OVAL
                    setColor(if (autoBright) activeCircleBg else Color.argb(46, 255, 255, 255))
                }
                setOnClickListener {
                    if (!PermissionChecker.canWriteSettings(context)) {
                        dismiss()
                        HyperOsHelper.openWriteSettings(context)
                        return@setOnClickListener
                    }
                    autoBright = !readBrightnessAuto()
                    try {
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            if (autoBright) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                            else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                    } catch (_: Throwable) { }
                    updateAutoBtnUi(autoBright)
                    // Catch HyperOS ambient-light ramp shortly after toggling Auto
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

        // --- 2. Compact Samsung Audio & Media Box (Arrows = ±10% Volume!) ---
        if (config.showVolumeSliderInQuickTools || config.showMediaControlsInQuickTools) {
            val audioBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(10), dp(8), dp(10), dp(7))
                background = GradientDrawable().apply {
                    cornerRadius = dp(18).toFloat()
                    setColor(Color.argb(200, 5, 7, 10))
                    setStroke(dp(1), Color.argb(28, 255, 255, 255))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(9) }
            }

            val maxMusic = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curMusic = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxMusic)

            if (config.showVolumeSliderInQuickTools) {
                val volRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(24)
                    )
                }
                val speakerIcon = SamsungGlyphView(context, SamsungGlyph.SPEAKER, accent).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(20), dp(20)).apply { marginEnd = dp(8) }
                    setOnClickListener {
                        onToolAction(QuickToolItem.SOUND_MODE, false)
                        HapticHelper.perform(context, HapticStyle.LIGHT)
                    }
                }
                val volSlider = PillSliderView(
                    context = context,
                    max = maxMusic,
                    initialProgress = curMusic,
                    activeColor = accent,
                    trackColor = Color.argb(72, 255, 255, 255)
                ) { value ->
                    try {
                        audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, maxMusic), 0)
                    } catch (_: Throwable) { }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(20), 1f)
                }
                volSliderRef = volSlider
                volRow.addView(speakerIcon)
                volRow.addView(volSlider)
                audioBox.addView(volRow)
            }

            // 5-button row: Prev | Play/Pause | Next | Up (+10% Vol) | Down (-10% Vol)
            val ctrlRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(28)
                ).apply { topMargin = dp(6) }
            }

            val mediaGlyphs = listOf(
                SamsungGlyph.MEDIA_PREV to ActionType.MEDIA_PREV,
                SamsungGlyph.MEDIA_PLAY_PAUSE to ActionType.MEDIA_PLAY_PAUSE,
                SamsungGlyph.MEDIA_NEXT to ActionType.MEDIA_NEXT
            )
            for ((glyph, act) in mediaGlyphs) {
                ctrlRow.addView(SamsungGlyphView(context, glyph, accent).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f)
                    setOnClickListener {
                        HapticHelper.perform(context, HapticStyle.LIGHT)
                        onMediaAction(act)
                    }
                })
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

            ctrlRow.addView(ChevronGlyphView(context, up = true, tint = accent).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(24), 0.9f)
                setOnClickListener { nudgeVolume(+1) }
            })
            ctrlRow.addView(ChevronGlyphView(context, up = false, tint = accent).apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(24), 0.9f)
                setOnClickListener { nudgeVolume(-1) }
            })
            audioBox.addView(ctrlRow)
            card.addView(audioBox)
        }

        // --- 3. Compact Samsung 3x4 Circular Icon Grid ---
        val grid = GridLayout(context).apply {
            columnCount = 4
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val items = config.quickToolItems.take(16)
        val tileSize = dp(43)
        for (item in items) {
            val active = isItemActive(item, audio, config)
            val wrapper = FrameLayout(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(50)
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
                context,
                item,
                if (active) Color.rgb(18, 22, 30) else accent
            ).apply {
                layoutParams = FrameLayout.LayoutParams(dp(20), dp(20), Gravity.CENTER)
            }
            circle.addView(icon)

            fun updateCircleVisual(nowActive: Boolean) {
                (circle.background as? GradientDrawable)?.setColor(
                    if (nowActive) activeCircleBg else inactiveCircleBg
                )
                icon.setTint(if (nowActive) Color.rgb(18, 22, 30) else accent)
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
                    }, 360L)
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
        card.addView(grid)

        val cardLp = FrameLayout.LayoutParams(cardWidth, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = (if (side == EdgeSide.LEFT) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            marginStart = dp(14)
            marginEnd = dp(14)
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
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(105L).start()
            registerLiveObservers(
                onBrightnessChanged = { syncBrightnessFromSystem() },
                onVolumeChanged = { syncVolumeFromSystem() }
            )
            // Initial re-sync on next frame in case system value shifted right as panel opened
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

private enum class SamsungGlyph {
    SPEAKER, MEDIA_PREV, MEDIA_PLAY_PAUSE, MEDIA_NEXT
}

@SuppressLint("ViewConstructor")
private class SamsungGlyphView(context: Context, private val glyph: SamsungGlyph, tint: Int) : View(context) {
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
    private val oval = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.42f
        stroke.strokeWidth = (r * 0.22f).coerceAtLeast(2.2f)
        path.reset()
        when (glyph) {
            SamsungGlyph.SPEAKER -> {
                path.moveTo(cx - r * 0.72f, cy - r * 0.30f)
                path.lineTo(cx - r * 0.32f, cy - r * 0.30f)
                path.lineTo(cx + r * 0.14f, cy - r * 0.70f)
                path.lineTo(cx + r * 0.14f, cy + r * 0.70f)
                path.lineTo(cx - r * 0.32f, cy + r * 0.30f)
                path.lineTo(cx - r * 0.72f, cy + r * 0.30f)
                path.close()
                canvas.drawPath(path, fill)
                oval.set(cx + r * 0.16f, cy - r * 0.34f, cx + r * 0.52f, cy + r * 0.34f)
                canvas.drawArc(oval, -55f, 110f, false, stroke)
                oval.set(cx + r * 0.22f, cy - r * 0.62f, cx + r * 0.80f, cy + r * 0.62f)
                canvas.drawArc(oval, -52f, 104f, false, stroke)
            }
            SamsungGlyph.MEDIA_PREV -> {
                canvas.drawLine(cx - r * 0.50f, cy - r * 0.55f, cx - r * 0.50f, cy + r * 0.55f, stroke)
                path.moveTo(cx + r * 0.55f, cy - r * 0.56f)
                path.lineTo(cx - r * 0.22f, cy)
                path.lineTo(cx + r * 0.55f, cy + r * 0.56f)
                path.close()
                canvas.drawPath(path, fill)
            }
            SamsungGlyph.MEDIA_PLAY_PAUSE -> {
                // Solid play triangle + subtle pause bar pair
                path.moveTo(cx - r * 0.48f, cy - r * 0.62f)
                path.lineTo(cx + r * 0.58f, cy)
                path.lineTo(cx - r * 0.48f, cy + r * 0.62f)
                path.close()
                canvas.drawPath(path, fill)
            }
            SamsungGlyph.MEDIA_NEXT -> {
                path.moveTo(cx - r * 0.55f, cy - r * 0.56f)
                path.lineTo(cx + r * 0.22f, cy)
                path.lineTo(cx - r * 0.55f, cy + r * 0.56f)
                path.close()
                canvas.drawPath(path, fill)
                canvas.drawLine(cx + r * 0.50f, cy - r * 0.55f, cx + r * 0.50f, cy + r * 0.55f, stroke)
            }
        }
    }
}

/** Thick rounded pill slider matching Samsung OHO+ / One UI aesthetics. */
@SuppressLint("ViewConstructor")
private class PillSliderView(
    context: Context,
    private var max: Int,
    initialProgress: Int,
    activeColor: Int,
    trackColor: Int,
    private val onProgressChanged: (Int) -> Unit
) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeColor }
    private val rect = RectF()
    private val fillRect = RectF()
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
        val h = height.toFloat()
        if (w <= 0f || h <= 0f) return
        val r = h / 2f
        rect.set(0f, 0f, w, h)
        canvas.drawRoundRect(rect, r, r, trackPaint)
        val fraction = (progress.toFloat() / max.coerceAtLeast(1)).coerceIn(0.06f, 1f)
        fillRect.set(0f, 0f, w * fraction, h)
        canvas.drawRoundRect(fillRect, r, r, fillPaint)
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

@SuppressLint("ViewConstructor")
private class SunGlyphView(context: Context, tint: Int) : View(context) {
    private val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private val s = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.24f
        s.strokeWidth = r * 0.36f
        canvas.drawCircle(cx, cy, r, p)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            canvas.drawLine(
                cx + (cos(a) * r * 1.48f).toFloat(),
                cy + (sin(a) * r * 1.48f).toFloat(),
                cx + (cos(a) * r * 1.92f).toFloat(),
                cy + (sin(a) * r * 1.92f).toFloat(),
                s
            )
        }
    }
}

@SuppressLint("ViewConstructor")
private class ChevronGlyphView(context: Context, private val up: Boolean, tint: Int) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.26f
        paint.strokeWidth = (r * 0.32f).coerceAtLeast(2.4f)
        path.reset()
        if (up) {
            path.moveTo(cx - r, cy + r * 0.4f)
            path.lineTo(cx, cy - r * 0.45f)
            path.lineTo(cx + r, cy + r * 0.4f)
        } else {
            path.moveTo(cx - r, cy - r * 0.4f)
            path.lineTo(cx, cy + r * 0.45f)
            path.lineTo(cx + r, cy - r * 0.4f)
        }
        canvas.drawPath(path, paint)
    }
}

@SuppressLint("ViewConstructor")
internal class MiniActionIconView(
    context: Context,
    private val action: ActionType,
    private val tint: Int
) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) * 0.44f
        ActionIconDrawer.draw(canvas, action, width / 2f, height / 2f, r, tint)
    }
}

/** Crisp Samsung OHO+-matched vector glyphs for the 12 circular Quick Tools tiles. */
@SuppressLint("ViewConstructor")
private class QuickToolBadgeIconView(
    context: Context,
    private val item: QuickToolItem,
    private var tint: Int
) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val oval = RectF()

    fun setTint(newTint: Int) {
        if (tint != newTint) {
            tint = newTint
            paint.color = newTint
            fillPaint.color = newTint
            invalidate()
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.45f
        paint.strokeWidth = (r * 0.20f).coerceAtLeast(2.3f)
        path.reset()
        when (item) {
            QuickToolItem.WIFI_PANEL -> {
                for (scale in floatArrayOf(0.95f, 0.62f)) {
                    val rr = r * scale
                    oval.set(cx - rr, cy - rr * 0.62f, cx + rr, cy + rr * 1.38f)
                    canvas.drawArc(oval, -138f, 96f, false, paint)
                }
                canvas.drawCircle(cx, cy + r * 0.56f, r * 0.16f, fillPaint)
            }
            QuickToolItem.MOBILE_DATA_PANEL -> {
                val dx = r * 0.34f
                canvas.drawLine(cx - dx, cy - r * 0.56f, cx - dx, cy + r * 0.56f, paint)
                path.moveTo(cx - dx - r * 0.28f, cy + r * 0.22f)
                path.lineTo(cx - dx, cy + r * 0.58f)
                path.lineTo(cx - dx + r * 0.28f, cy + r * 0.22f)
                canvas.drawPath(path, paint)

                path.reset()
                canvas.drawLine(cx + dx, cy + r * 0.56f, cx + dx, cy - r * 0.56f, paint)
                path.moveTo(cx + dx - r * 0.28f, cy - r * 0.22f)
                path.lineTo(cx + dx, cy - r * 0.58f)
                path.lineTo(cx + dx + r * 0.28f, cy - r * 0.22f)
                canvas.drawPath(path, paint)
            }
            QuickToolItem.SOUND_MODE -> {
                path.moveTo(cx - r * 0.72f, cy - r * 0.28f)
                path.lineTo(cx - r * 0.32f, cy - r * 0.28f)
                path.lineTo(cx + r * 0.12f, cy - r * 0.68f)
                path.lineTo(cx + r * 0.12f, cy + r * 0.68f)
                path.lineTo(cx - r * 0.32f, cy + r * 0.28f)
                path.lineTo(cx - r * 0.72f, cy + r * 0.28f)
                path.close()
                canvas.drawPath(path, fillPaint)
                oval.set(cx + r * 0.14f, cy - r * 0.35f, cx + r * 0.54f, cy + r * 0.35f)
                canvas.drawArc(oval, -52f, 104f, false, paint)
                oval.set(cx + r * 0.18f, cy - r * 0.62f, cx + r * 0.80f, cy + r * 0.62f)
                canvas.drawArc(oval, -50f, 100f, false, paint)
            }
            QuickToolItem.BLUETOOTH_PANEL -> {
                path.moveTo(cx - r * 0.38f, cy - r * 0.32f)
                path.lineTo(cx + r * 0.40f, cy + r * 0.32f)
                path.lineTo(cx, cy + r * 0.74f)
                path.lineTo(cx, cy - r * 0.74f)
                path.lineTo(cx + r * 0.40f, cy - r * 0.32f)
                path.lineTo(cx - r * 0.38f, cy + r * 0.32f)
                canvas.drawPath(path, paint)
            }
            QuickToolItem.FLASHLIGHT -> {
                // Solid Samsung-style flashlight torch silhouette
                oval.set(cx - r * 0.42f, cy - r * 0.80f, cx + r * 0.42f, cy - r * 0.46f)
                canvas.drawRoundRect(oval, r * 0.10f, r * 0.10f, fillPaint)
                path.moveTo(cx - r * 0.40f, cy - r * 0.40f)
                path.lineTo(cx + r * 0.40f, cy - r * 0.40f)
                path.lineTo(cx + r * 0.22f, cy - r * 0.08f)
                path.lineTo(cx + r * 0.22f, cy + r * 0.72f)
                path.lineTo(cx - r * 0.22f, cy + r * 0.72f)
                path.lineTo(cx - r * 0.22f, cy - r * 0.08f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            QuickToolItem.SCREENSHOT -> {
                // 4 corner crop brackets (Samsung Smart Capture / Screenshot)
                val s = r * 0.72f
                val arm = r * 0.34f
                // Top-left
                path.moveTo(cx - s, cy - s + arm); path.lineTo(cx - s, cy - s); path.lineTo(cx - s + arm, cy - s)
                // Top-right
                path.moveTo(cx + s - arm, cy - s); path.lineTo(cx + s, cy - s); path.lineTo(cx + s, cy - s + arm)
                // Bottom-right
                path.moveTo(cx + s, cy + s - arm); path.lineTo(cx + s, cy + s); path.lineTo(cx + s - arm, cy + s)
                // Bottom-left
                path.moveTo(cx - s + arm, cy + s); path.lineTo(cx - s, cy + s); path.lineTo(cx - s, cy + s - arm)
                canvas.drawPath(path, paint)
                oval.set(cx - r * 0.32f, cy - r * 0.22f, cx + r * 0.32f, cy + r * 0.22f)
                canvas.drawRoundRect(oval, r * 0.08f, r * 0.08f, fillPaint)
            }
            QuickToolItem.AUTO_ROTATE -> {
                // Portrait phone with small inner L-tick (matching Samsung Rotate tile)
                oval.set(cx - r * 0.48f, cy - r * 0.74f, cx + r * 0.48f, cy + r * 0.74f)
                canvas.drawRoundRect(oval, r * 0.16f, r * 0.16f, paint)
                canvas.drawLine(cx - r * 0.06f, cy - r * 0.24f, cx - r * 0.06f, cy + r * 0.16f, paint)
                canvas.drawLine(cx - r * 0.06f, cy + r * 0.16f, cx + r * 0.22f, cy + r * 0.16f, paint)
            }
            QuickToolItem.LOCK_SCREEN -> {
                // Phone frame with solid padlock inside (exact Samsung style)
                oval.set(cx - r * 0.48f, cy - r * 0.76f, cx + r * 0.48f, cy + r * 0.76f)
                canvas.drawRoundRect(oval, r * 0.16f, r * 0.16f, paint)
                oval.set(cx - r * 0.22f, cy - r * 0.06f, cx + r * 0.22f, cy + r * 0.30f)
                canvas.drawRoundRect(oval, r * 0.06f, r * 0.06f, fillPaint)
                oval.set(cx - r * 0.14f, cy - r * 0.32f, cx + r * 0.14f, cy - r * 0.02f)
                canvas.drawArc(oval, 180f, 180f, false, paint)
            }
            QuickToolItem.NFC_PANEL -> {
                oval.set(cx - r * 0.56f, cy - r * 0.72f, cx + r * 0.56f, cy + r * 0.72f)
                canvas.drawRoundRect(oval, r * 0.16f, r * 0.16f, paint)
                for (scale in floatArrayOf(0.46f, 0.22f)) {
                    val rr = r * scale
                    oval.set(cx - rr, cy - rr, cx + rr, cy + rr)
                    canvas.drawArc(oval, -52f, 104f, false, paint)
                }
            }
            else -> {
                val mapped = when (item) {
                    QuickToolItem.DND -> ActionType.TOGGLE_DND
                    QuickToolItem.SPLIT_SCREEN -> ActionType.SPLIT_SCREEN
                    QuickToolItem.NOTIFICATIONS -> ActionType.NOTIFICATIONS
                    QuickToolItem.QUICK_SETTINGS -> ActionType.QUICK_SETTINGS
                    QuickToolItem.POWER_MENU -> ActionType.POWER_MENU
                    QuickToolItem.VIRTUAL_TOUCHPAD -> ActionType.VIRTUAL_TOUCHPAD
                    QuickToolItem.TASK_SWITCHER -> ActionType.TASK_SWITCHER
                    QuickToolItem.QUICK_LAUNCHER -> ActionType.QUICK_LAUNCHER
                    QuickToolItem.FLOATING_NAV -> ActionType.FLOATING_NAV
                    QuickToolItem.PIE_MENU -> ActionType.PIE_MENU
                    QuickToolItem.PAUSE_HANDLES -> ActionType.TOGGLE_PAUSE
                    QuickToolItem.BANK_MODE -> ActionType.BANK_MODE
                    else -> ActionType.QUICK_SETTINGS
                }
                ActionIconDrawer.draw(canvas, mapped, cx, cy, r, tint)
            }
        }
    }
}
