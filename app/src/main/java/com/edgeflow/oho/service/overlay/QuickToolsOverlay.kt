package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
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
import com.edgeflow.oho.core.compat.ShizukuHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.core.model.QuickToolItem

/**
 * Samsung OHO+ v2 style Quick Tools panel:
 * - Thick 120Hz pill Brightness slider with Auto toggle
 * - Separate rounded Audio & Media container with pill Volume slider, Prev/Play/Next,
 *   and inline expand/collapse (chevron) revealing 4 independent audio channels
 *   (Media, Ringtone, Notification, System)
 * - Clean 3x4 grid of 12 circular icon-only buttons with direct Shizuku toggle (tap)
 *   and detail settings (long press).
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
    private var audioExpanded = false

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide) {
        if (isShowing) dismiss() else show(config, side)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig, side: EdgeSide) {
        dismiss()
        audioExpanded = false
        val screen = ScreenMetricsHelper.read(context)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val accent = config.animationColorArgb.toInt()
        val accentSoftBg = Color.argb(68, Color.red(accent), Color.green(accent), Color.blue(accent))
        val activeCircleBg = Color.argb(242, 244, 248, 252)
        val inactiveCircleBg = accentSoftBg

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(90, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        val cardWidth = minOf((screen.widthPx * 0.78f).toInt(), dp(294))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(28).toFloat()
                setColor(Color.argb(236, 22, 18, 24))
                setStroke(dp(1), Color.argb(54, 255, 255, 255))
            }
            elevation = dp(14).toFloat()
            isClickable = true
            alpha = 0.72f
            scaleX = 0.94f
            scaleY = 0.94f
        }

        // --- 1. Brightness Pill Row ---
        if (config.showBrightnessSliderInQuickTools) {
            val curBright = try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            } catch (_: Throwable) { 128 }
            var autoBright = try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS_MODE, 0) ==
                    Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
            } catch (_: Throwable) { false }

            val brightRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(36)
                ).apply { bottomMargin = dp(10) }
            }

            val sunIcon = SunGlyphView(context, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(dp(22), dp(22)).apply { marginEnd = dp(10) }
            }

            val brightSlider = PillSliderView(
                context = context,
                max = 255,
                initialProgress = curBright.coerceIn(1, 255),
                activeColor = accent,
                trackColor = Color.argb(72, 255, 255, 255)
            ) { value ->
                if (PermissionChecker.canWriteSettings(context)) {
                    try {
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            value.coerceIn(1, 255)
                        )
                        autoBright = false
                    } catch (_: Throwable) { }
                } else {
                    dismiss()
                    HyperOsHelper.openWriteSettings(context)
                }
            }.apply {
                layoutParams = LinearLayout.LayoutParams(0, dp(26), 1f)
            }

            val autoBtn = TextView(context).apply {
                text = "A"
                gravity = Gravity.CENTER
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                paint.isFakeBoldText = true
                setTextColor(if (autoBright) Color.rgb(16, 20, 28) else Color.WHITE)
                layoutParams = LinearLayout.LayoutParams(dp(26), dp(26)).apply { marginStart = dp(8) }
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
                    autoBright = !autoBright
                    try {
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            if (autoBright) Settings.System.SCREEN_BRIGHTNESS_MODE_AUTOMATIC
                            else Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                    } catch (_: Throwable) { }
                    setTextColor(if (autoBright) Color.rgb(16, 20, 28) else Color.WHITE)
                    (background as? GradientDrawable)?.setColor(
                        if (autoBright) activeCircleBg else Color.argb(46, 255, 255, 255)
                    )
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                }
            }

            brightRow.addView(sunIcon)
            brightRow.addView(brightSlider)
            brightRow.addView(autoBtn)
            card.addView(brightRow)
        }

        // --- 2. Samsung-style Audio & Media Box (with expandable 4-channel sliders) ---
        if (config.showVolumeSliderInQuickTools || config.showMediaControlsInQuickTools) {
            val audioBox = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(12), dp(10), dp(12), dp(10))
                background = GradientDrawable().apply {
                    cornerRadius = dp(20).toFloat()
                    setColor(Color.argb(190, 5, 7, 10))
                    setStroke(dp(1), Color.argb(28, 255, 255, 255))
                }
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(12) }
            }

            if (config.showVolumeSliderInQuickTools) {
                val maxMusic = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
                val curMusic = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxMusic)
                val volRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(30)
                    )
                }
                val speakerIcon = MiniActionIconView(context, ActionType.VOLUME_PANEL, accent).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(24), dp(24)).apply { marginEnd = dp(10) }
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
                    layoutParams = LinearLayout.LayoutParams(0, dp(24), 1f)
                }
                volRow.addView(speakerIcon)
                volRow.addView(volSlider)
                audioBox.addView(volRow)
            }

            // Expandable 4-channel volume section (Media / Ringtone / Notification / System)
            val expandedContainer = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                visibility = View.GONE
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(8) }
            }
            val streams = listOf(
                Triple(AudioManager.STREAM_RING, "R", "Ring"),
                Triple(AudioManager.STREAM_NOTIFICATION, "N", "Notif"),
                Triple(AudioManager.STREAM_SYSTEM, "S", "Sys"),
                Triple(AudioManager.STREAM_ALARM, "A", "Alarm")
            )
            for ((stream, tag, _) in streams) {
                val maxV = audio.getStreamMaxVolume(stream).coerceAtLeast(1)
                val curV = audio.getStreamVolume(stream).coerceIn(0, maxV)
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(26)
                    ).apply { topMargin = dp(4) }
                }
                val tagView = TextView(context).apply {
                    text = tag
                    gravity = Gravity.CENTER
                    setTextColor(accent)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                    paint.isFakeBoldText = true
                    layoutParams = LinearLayout.LayoutParams(dp(24), dp(22)).apply { marginEnd = dp(8) }
                }
                val slider = PillSliderView(
                    context = context,
                    max = maxV,
                    initialProgress = curV,
                    activeColor = accent,
                    trackColor = Color.argb(60, 255, 255, 255)
                ) { v ->
                    try { audio.setStreamVolume(stream, v.coerceIn(0, maxV), 0) } catch (_: Throwable) { }
                }.apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(20), 1f)
                }
                row.addView(tagView)
                row.addView(slider)
                expandedContainer.addView(row)
            }

            if (config.showMediaControlsInQuickTools || config.showVolumeSliderInQuickTools) {
                val ctrlRow = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, dp(34)
                    ).apply { topMargin = dp(8) }
                }
                for (act in listOf(ActionType.MEDIA_PREV, ActionType.MEDIA_PLAY_PAUSE, ActionType.MEDIA_NEXT)) {
                    ctrlRow.addView(MiniActionIconView(context, act, accent).apply {
                        layoutParams = LinearLayout.LayoutParams(0, dp(30), 1f)
                        setOnClickListener {
                            HapticHelper.perform(context, HapticStyle.LIGHT)
                            onMediaAction(act)
                        }
                    })
                }
                val chevronUp = ChevronGlyphView(context, up = true, tint = Color.argb(210, 255, 255, 255)).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(28), 0.75f)
                }
                val chevronDown = ChevronGlyphView(context, up = false, tint = accent).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(28), 0.75f)
                }
                val toggleExpand: (Boolean) -> Unit = { expand ->
                    audioExpanded = expand
                    expandedContainer.visibility = if (expand) View.VISIBLE else View.GONE
                    HapticHelper.perform(context, HapticStyle.LIGHT)
                }
                chevronUp.setOnClickListener { toggleExpand(false) }
                chevronDown.setOnClickListener { toggleExpand(!audioExpanded) }
                ctrlRow.addView(chevronUp)
                ctrlRow.addView(chevronDown)
                audioBox.addView(ctrlRow)
            }
            audioBox.addView(expandedContainer)
            card.addView(audioBox)
        }

        // --- 3. Samsung 3x4 Circular Icon-Only Quick Tools Grid ---
        val grid = GridLayout(context).apply {
            columnCount = 4
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        val items = config.quickToolItems.take(16)
        val tileSize = dp(52)
        for (item in items) {
            val active = isItemActive(item, audio, config)
            val wrapper = FrameLayout(context).apply {
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(60)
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
                layoutParams = FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER)
            }
            circle.addView(icon)

            fun updateCircleVisual(nowActive: Boolean) {
                (circle.background as? GradientDrawable)?.setColor(
                    if (nowActive) activeCircleBg else inactiveCircleBg
                )
                icon.setTint(if (nowActive) Color.rgb(18, 22, 30) else accent)
            }

            circle.setOnClickListener {
                HapticHelper.perform(context, HapticStyle.LIGHT)
                val shouldDismiss = item in DISMISS_ON_CLICK
                if (shouldDismiss) dismiss()
                onToolAction(item, false)
                if (!shouldDismiss && isShowing) {
                    // Refresh real hardware state shortly after Shizuku toggle fires
                    mainHandler.postDelayed({
                        if (isShowing) updateCircleVisual(isItemActive(item, audio, config))
                    }, 380L)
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
            marginStart = dp(16)
            marginEnd = dp(16)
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
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(110L).start()
        }
    }

    fun dismiss() {
        mainHandler.removeCallbacksAndMessages(null)
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun isItemActive(item: QuickToolItem, audio: AudioManager, config: EdgeFlowConfig): Boolean {
        return when (item) {
            QuickToolItem.WIFI_PANEL -> ShizukuHelper.isWifiEnabled(context)
            QuickToolItem.MOBILE_DATA_PANEL -> ShizukuHelper.isMobileDataEnabled(context)
            QuickToolItem.BLUETOOTH_PANEL -> ShizukuHelper.isBluetoothEnabled(context)
            QuickToolItem.NFC_PANEL -> ShizukuHelper.isNfcEnabled(context)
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
        private val DISMISS_ON_CLICK = setOf(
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

/** Thick rounded pill slider matching Samsung OHO+ / One UI / HyperOS aesthetics. */
@SuppressLint("ViewConstructor")
private class PillSliderView(
    context: Context,
    private val max: Int,
    initialProgress: Int,
    private val activeColor: Int,
    private val trackColor: Int,
    private val onProgressChanged: (Int) -> Unit
) : View(context) {
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = trackColor }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = activeColor }
    private val rect = RectF()
    private val fillRect = RectF()
    private var progress = initialProgress.coerceIn(0, max.coerceAtLeast(1))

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
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP -> {
                parent?.requestDisallowInterceptTouchEvent(true)
                val pct = (event.x / width.toFloat()).coerceIn(0f, 1f)
                val next = (pct * max).toInt()
                if (next != progress) {
                    progress = next
                    invalidate()
                    onProgressChanged(next)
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
        s.strokeWidth = r * 0.34f
        canvas.drawCircle(cx, cy, r, p)
        for (i in 0 until 8) {
            val a = Math.toRadians(i * 45.0)
            val r1 = r * 1.48f
            val r2 = r * 1.92f
            canvas.drawLine(
                cx + (kotlin.math.cos(a) * r1).toFloat(),
                cy + (kotlin.math.sin(a) * r1).toFloat(),
                cx + (kotlin.math.cos(a) * r2).toFloat(),
                cy + (kotlin.math.sin(a) * r2).toFloat(),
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
        paint.strokeWidth = (r * 0.3f).coerceAtLeast(2.4f)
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
        val r = minOf(width, height) * 0.44f
        paint.strokeWidth = (r * 0.19f).coerceAtLeast(2.3f)
        when (item) {
            QuickToolItem.WIFI_PANEL -> {
                for (scale in floatArrayOf(0.92f, 0.58f)) {
                    val rr = r * scale
                    oval.set(cx - rr, cy - rr * 0.65f, cx + rr, cy + rr * 1.35f)
                    canvas.drawArc(oval, -140f, 100f, false, paint)
                }
                canvas.drawCircle(cx, cy + r * 0.52f, r * 0.15f, fillPaint)
            }
            QuickToolItem.BLUETOOTH_PANEL -> {
                path.reset()
                path.moveTo(cx - r * 0.4f, cy - r * 0.32f)
                path.lineTo(cx + r * 0.4f, cy + r * 0.32f)
                path.lineTo(cx, cy + r * 0.72f)
                path.lineTo(cx, cy - r * 0.72f)
                path.lineTo(cx + r * 0.4f, cy - r * 0.32f)
                path.lineTo(cx - r * 0.4f, cy + r * 0.32f)
                canvas.drawPath(path, paint)
            }
            QuickToolItem.MOBILE_DATA_PANEL -> {
                // Up & Down arrows matching Samsung Quick Tools
                val dx = r * 0.34f
                canvas.drawLine(cx - dx, cy - r * 0.55f, cx - dx, cy + r * 0.55f, paint)
                path.reset()
                path.moveTo(cx - dx - r * 0.28f, cy + r * 0.22f)
                path.lineTo(cx - dx, cy + r * 0.58f)
                path.lineTo(cx - dx + r * 0.28f, cy + r * 0.22f)
                canvas.drawPath(path, paint)

                canvas.drawLine(cx + dx, cy + r * 0.55f, cx + dx, cy - r * 0.55f, paint)
                path.reset()
                path.moveTo(cx + dx - r * 0.28f, cy - r * 0.22f)
                path.lineTo(cx + dx, cy - r * 0.58f)
                path.lineTo(cx + dx + r * 0.28f, cy - r * 0.22f)
                canvas.drawPath(path, paint)
            }
            QuickToolItem.NFC_PANEL -> {
                oval.set(cx - r * 0.6f, cy - r * 0.68f, cx + r * 0.6f, cy + r * 0.68f)
                canvas.drawRoundRect(oval, r * 0.16f, r * 0.16f, paint)
                for (scale in floatArrayOf(0.45f, 0.22f)) {
                    val rr = r * scale
                    oval.set(cx - rr, cy - rr, cx + rr, cy + rr)
                    canvas.drawArc(oval, -50f, 100f, false, paint)
                }
            }
            else -> {
                val mapped = when (item) {
                    QuickToolItem.FLASHLIGHT -> ActionType.FLASHLIGHT
                    QuickToolItem.AUTO_ROTATE -> ActionType.TOGGLE_AUTO_ROTATE
                    QuickToolItem.DND -> ActionType.TOGGLE_DND
                    QuickToolItem.SOUND_MODE -> ActionType.VOLUME_PANEL
                    QuickToolItem.SCREENSHOT -> ActionType.SCREENSHOT
                    QuickToolItem.LOCK_SCREEN -> ActionType.LOCK_SCREEN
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
