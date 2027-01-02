package com.edgeflow.oho.service.overlay

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.edgeflow.oho.core.compat.HapticHelper
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.ui.i18n.AppStrings
import kotlin.math.abs

/**
 * Full-featured Virtual Touchpad matching & upgrading Samsung OHO+:
 * - Relative trackpad with customizable sensitivity, cursor size/color, opacity, height
 * - Single tap -> dispatches real screen tap at cursor coordinates
 * - Long-press button -> dispatches 550ms long press at cursor
 * - Drag mode button -> pick start point, move cursor, tap again to drag smoothly
 * - Built-in scroll strip + Scroll Up / Scroll Down / Back / Close buttons
 * - Auto-hide inactivity timer
 */
class VirtualTouchpadOverlay(
    private val service: AccessibilityService,
    private val wm: WindowManager,
    private val onBackAction: () -> Unit
) {
    private val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
    private val handler = Handler(Looper.getMainLooper())

    private var cursorView: CursorPointerView? = null
    private var cursorParams: WindowManager.LayoutParams? = null
    private var padView: FrameLayout? = null
    private var padParams: WindowManager.LayoutParams? = null

    private var cursorX = 0f
    private var cursorY = 0f
    private var dragStartX: Float? = null
    private var dragStartY: Float? = null
    private var autoHideMs = 0L

    private val autoHideRunnable = Runnable { dismiss() }

    val isShowing: Boolean get() = padView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig) {
        if (isShowing) dismiss() else show(config)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig) {
        dismiss()
        val tp = config.touchpad
        val strings = AppStrings.resolve(config.language)
        val screen = ScreenMetricsHelper.read(service)
        autoHideMs = (tp.autoHideSeconds * 1000L).coerceAtLeast(0L)

        cursorX = screen.widthPx * 0.5f
        cursorY = screen.heightPx * 0.25f
        dragStartX = null
        dragStartY = null

        val cSize = (tp.cursorSizeDp * density).toInt().coerceAtLeast(dp(16))
        val cView = CursorPointerView(service, tp.cursorColorArgb.toInt())
        val cParams = WindowManager.LayoutParams(
            cSize, cSize,
            SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (cursorX - cSize * 0.2f).toInt()
            y = (cursorY - cSize * 0.1f).toInt()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        val padAlpha = (tp.padOpacityPercent * 2.55f).toInt().coerceIn(75, 255)
        val padWidth = minOf((screen.widthPx * (if (screen.isLandscape) 0.52f else 0.88f)).toInt(), dp(360))
        val maxLandscapePadH = if (screen.isLandscape) (screen.heightPx * 0.56f).toInt().coerceAtLeast(dp(120)) else dp(320)
        val padHeight = (tp.padHeightDp * density).toInt().coerceIn(dp(120), maxLandscapePadH)
        val accent = tp.cursorColorArgb.toInt()

        val root = FrameLayout(service)
        val shell = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(padAlpha, 16, 22, 32))
                setStroke(dp(1), Color.argb(80, Color.red(accent), Color.green(accent), Color.blue(accent)))
            }
            elevation = dp(10).toFloat()
            setPadding(dp(10), dp(8), dp(10), dp(10))
        }

        // Top toolbar: Drag / Long Press / Scroll Up / Scroll Down / Back / Close
        val toolbar = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(36)
            )
        }

        val dragBtn = toolPill(if (strings.isVi) "Kéo" else "Drag", Color.argb(45, 255, 255, 255))
        val holdBtn = toolPill(if (strings.isVi) "Giữ" else "Hold", Color.argb(45, 255, 255, 255))
        val upBtn = toolPill("↑", Color.argb(45, 255, 255, 255))
        val downBtn = toolPill("↓", Color.argb(45, 255, 255, 255))
        val backBtn = toolPill("‹", Color.argb(45, 255, 255, 255))
        val closeBtn = toolPill("✕", Color.argb(80, 239, 83, 80))

        toolbar.addView(dragBtn)
        toolbar.addView(holdBtn)
        toolbar.addView(upBtn)
        toolbar.addView(downBtn)
        toolbar.addView(backBtn)
        toolbar.addView(closeBtn)
        shell.addView(toolbar)

        // Touch surface
        val surface = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, 0, 1f
            ).apply { topMargin = dp(8) }
        }

        val trackHint = TextView(service).apply {
            text = if (strings.isVi)
                "Di chuột · Chạm để bấm"
            else
                "Slide to move · Tap to click"
            gravity = Gravity.CENTER
            setTextColor(Color.argb(120, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.MATCH_PARENT, 1f
            )
            background = GradientDrawable().apply {
                cornerRadius = dp(16).toFloat()
                setColor(Color.argb(20, 255, 255, 255))
            }
        }

        val scrollStrip = TextView(service).apply {
            text = "↕\n\nS\nC\nR\nO\nL\nL"
            gravity = Gravity.CENTER
            setTextColor(Color.argb(145, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9f)
            layoutParams = LinearLayout.LayoutParams(
                dp(36), LinearLayout.LayoutParams.MATCH_PARENT
            ).apply { marginStart = dp(8) }
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(Color.argb(36, Color.red(accent), Color.green(accent), Color.blue(accent)))
            }
        }

        surface.addView(trackHint)
        surface.addView(scrollStrip)
        shell.addView(surface)
        root.addView(shell, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.MATCH_PARENT
        ))

        val pParams = WindowManager.LayoutParams(
            padWidth, padHeight,
            SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            y = screen.bottomInsetPx + dp(20)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        fun updateDragBadge() {
            val dragging = dragStartX != null
            (dragBtn.background as? GradientDrawable)?.setColor(
                if (dragging) accent else Color.argb(45, 255, 255, 255)
            )
            dragBtn.setTextColor(if (dragging) Color.rgb(10, 18, 28) else Color.WHITE)
            trackHint.text = when {
                dragging -> if (strings.isVi) "Đang chọn điểm đích · Chạm để thả" else "Move to end · Tap to drop"
                else -> if (strings.isVi) "Di chuột · Chạm để bấm" else "Slide to move · Tap to click"
            }
        }

        dragBtn.setOnClickListener {
            resetAutoHide()
            if (dragStartX == null) {
                dragStartX = cursorX
                dragStartY = cursorY
                HapticHelper.perform(service, HapticStyle.LIGHT)
            } else {
                dragStartX = null
                dragStartY = null
            }
            updateDragBadge()
        }

        holdBtn.setOnClickListener {
            resetAutoHide()
            HapticHelper.perform(service, HapticStyle.MEDIUM)
            dispatchTap(cursorX, cursorY, durationMs = 550L)
        }

        upBtn.setOnClickListener {
            resetAutoHide()
            val cur = ScreenMetricsHelper.read(service)
            dispatchSwipe(cursorX, cur.heightPx * 0.35f, cursorX, cur.heightPx * 0.72f, 260L)
        }

        downBtn.setOnClickListener {
            resetAutoHide()
            val cur = ScreenMetricsHelper.read(service)
            dispatchSwipe(cursorX, cur.heightPx * 0.72f, cursorX, cur.heightPx * 0.35f, 260L)
        }

        backBtn.setOnClickListener {
            resetAutoHide()
            onBackAction()
        }

        closeBtn.setOnClickListener { dismiss() }

        // Trackpad gesture logic
        var downX = 0f
        var downY = 0f
        var lastX = 0f
        var lastY = 0f
        var moved = false
        var downTime = 0L

        trackHint.setOnTouchListener { _, ev ->
            resetAutoHide()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    lastX = ev.rawX
                    lastY = ev.rawY
                    moved = false
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = ev.rawX - lastX
                    val dy = ev.rawY - lastY
                    lastX = ev.rawX
                    lastY = ev.rawY
                    if (!moved && (abs(ev.rawX - downX) > dp(6) || abs(ev.rawY - downY) > dp(6))) {
                        moved = true
                    }
                    val curScreen = ScreenMetricsHelper.read(service)
                    cursorX = (cursorX + dx * tp.sensitivity).coerceIn(4f, curScreen.widthPx - 4f)
                    cursorY = (cursorY + dy * tp.sensitivity).coerceIn(4f, curScreen.heightPx - 4f)
                    cParams.x = (cursorX - cSize * 0.2f).toInt()
                    cParams.y = (cursorY - cSize * 0.1f).toInt()
                    SafeWindowManager.updateView(wm, cView, cParams)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val elapsed = System.currentTimeMillis() - downTime
                    if (!moved && elapsed < 450L) {
                        val sx = dragStartX
                        val sy = dragStartY
                        if (sx != null && sy != null) {
                            dragStartX = null
                            dragStartY = null
                            updateDragBadge()
                            HapticHelper.perform(service, HapticStyle.MEDIUM)
                            dispatchSwipe(sx, sy, cursorX, cursorY, 320L)
                        } else {
                            HapticHelper.perform(service, HapticStyle.LIGHT)
                            dispatchTap(cursorX, cursorY, 45L)
                        }
                    } else if (!moved && elapsed >= 450L) {
                        HapticHelper.perform(service, HapticStyle.MEDIUM)
                        dispatchTap(cursorX, cursorY, 550L)
                    }
                    true
                }
                else -> true
            }
        }

        // Scroll strip: drag vertically to scroll at cursor position
        var scrollStartY = 0f
        scrollStrip.setOnTouchListener { _, ev ->
            resetAutoHide()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    scrollStartY = ev.rawY
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val dy = ev.rawY - scrollStartY
                    if (abs(dy) > dp(18)) {
                        val curScreen = ScreenMetricsHelper.read(service)
                        val startY = (curScreen.heightPx * 0.5f).coerceIn(100f, curScreen.heightPx - 100f)
                        val delta = (dy * 2.2f).coerceIn(-curScreen.heightPx * 0.35f, curScreen.heightPx * 0.35f)
                        dispatchSwipe(cursorX, startY, cursorX, (startY + delta).coerceIn(60f, curScreen.heightPx - 60f), 220L)
                    }
                    true
                }
                else -> true
            }
        }

        if (SafeWindowManager.addView(wm, root, pParams)) {
            padView = root
            padParams = pParams
            if (SafeWindowManager.addView(wm, cView, cParams)) {
                cursorView = cView
                cursorParams = cParams
            }
            resetAutoHide()
        }
    }

    private fun toolPill(label: String, bg: Int): TextView = TextView(service).apply {
        text = label
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        paint.isFakeBoldText = true
        layoutParams = LinearLayout.LayoutParams(0, dp(32), 1f).apply {
            setMargins(dp(2), 0, dp(2), 0)
        }
        background = GradientDrawable().apply {
            cornerRadius = dp(12).toFloat()
            setColor(bg)
        }
    }

    private fun dispatchTap(x: Float, y: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(25L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        try {
            service.dispatchGesture(gesture, null, null)
        } catch (_: Throwable) { }
    }

    private fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val stroke = GestureDescription.StrokeDescription(path, 0L, durationMs.coerceAtLeast(100L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        try {
            service.dispatchGesture(gesture, null, null)
        } catch (_: Throwable) { }
    }

    private fun resetAutoHide() {
        handler.removeCallbacks(autoHideRunnable)
        if (autoHideMs > 0L) {
            handler.postDelayed(autoHideRunnable, autoHideMs)
        }
    }

    fun dismiss() {
        handler.removeCallbacks(autoHideRunnable)
        cursorView?.let { SafeWindowManager.removeView(wm, it) }
        padView?.let { SafeWindowManager.removeView(wm, it) }
        cursorView = null
        cursorParams = null
        padView = null
        padParams = null
        dragStartX = null
        dragStartY = null
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}

@SuppressLint("ViewConstructor")
private class CursorPointerView(context: Context, color: Int) : View(context) {
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        this.color = color
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2.5f
        this.color = Color.WHITE
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val w = width.toFloat()
        val h = height.toFloat()
        path.reset()
        path.moveTo(w * 0.16f, h * 0.08f)
        path.lineTo(w * 0.16f, h * 0.88f)
        path.lineTo(w * 0.40f, h * 0.68f)
        path.lineTo(w * 0.60f, h * 0.94f)
        path.lineTo(w * 0.72f, h * 0.88f)
        path.lineTo(w * 0.52f, h * 0.62f)
        path.lineTo(w * 0.84f, h * 0.58f)
        path.close()
        canvas.drawPath(path, fillPaint)
        canvas.drawPath(path, strokePaint)
    }
}
