package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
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
import android.widget.LinearLayout
import android.widget.TextView
import android.graphics.Canvas
import com.edgeflow.oho.core.compat.ActionIconDrawer
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import kotlin.math.abs

/**
 * Draggable Floating Navigation Bar with auto-snap & optional auto-hide fade.
 */
class FloatingNavOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onAction: (ActionType) -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val handler = Handler(Looper.getMainLooper())
    private var rootView: LinearLayout? = null
    private var params: WindowManager.LayoutParams? = null
    private val fadeRunnable = Runnable {
        rootView?.animate()?.alpha(0.28f)?.setDuration(300L)?.start()
    }
    private var autoHideMs = 0L

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig) {
        if (isShowing) dismiss() else show(config)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig) {
        dismiss()
        val fn = config.floatingNav
        val screen = ScreenMetricsHelper.read(context)
        val alpha = (fn.opacityPercent * 2.55f).toInt().coerceIn(80, 255)
        autoHideMs = (fn.autoHideSeconds * 1000L).coerceAtLeast(0L)

        val pill = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(6), dp(8), dp(6))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(alpha, 20, 28, 40))
                setStroke(dp(1), Color.argb(75, 255, 255, 255))
            }
            elevation = dp(10).toFloat()
        }

        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (screen.widthPx * 0.2f).toInt()
            val minY = maxOf(screen.topInsetPx, dp(24))
            val maxY = (screen.heightPx - dp(72)).coerceAtLeast(minY)
            y = (screen.heightPx * (fn.verticalPositionPercent / 100f)).toInt().coerceIn(minY, maxY)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }

        // Drag grip handle
        val grip = TextView(context).apply {
            text = "⋮"
            setTextColor(Color.argb(170, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 18f)
            setPadding(dp(6), dp(4), dp(6), dp(4))
        }
        var dX = 0f
        var dY = 0f
        var startLpX = 0
        var startLpY = 0
        var dragging = false
        grip.setOnTouchListener { _, ev ->
            wake()
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    dX = ev.rawX
                    dY = ev.rawY
                    startLpX = lp.x
                    startLpY = lp.y
                    dragging = false
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val mx = ev.rawX - dX
                    val my = ev.rawY - dY
                    if (abs(mx) > dp(4) || abs(my) > dp(4)) dragging = true
                    if (dragging) {
                        val s = ScreenMetricsHelper.read(context)
                        lp.x = (startLpX + mx.toInt()).coerceIn(0, (s.widthPx - pill.width).coerceAtLeast(0))
                        lp.y = (startLpY + my.toInt()).coerceIn(s.topInsetPx, (s.heightPx - pill.height).coerceAtLeast(0))
                        SafeWindowManager.updateView(wm, pill, lp)
                    }
                    true
                }
                else -> true
            }
        }
        pill.addView(grip)

        val actions = mutableListOf(ActionType.BACK, ActionType.HOME, ActionType.RECENTS)
        if (fn.showPullDown) actions.add(ActionType.NOTIFICATIONS)
        if (fn.showLock) actions.add(ActionType.LOCK_SCREEN)

        for (act in actions) {
            val btn = MiniActionIconView(context, act, Color.WHITE).apply {
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(36)).apply {
                    setMargins(dp(2), 0, dp(2), 0)
                }
                setOnClickListener {
                    wake()
                    onAction(act)
                }
            }
            pill.addView(btn)
        }

        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.argb(190, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dp(8), dp(4), dp(6), dp(4))
            setOnClickListener { dismiss() }
        }
        pill.addView(closeBtn)

        if (SafeWindowManager.addView(wm, pill, lp)) {
            rootView = pill
            params = lp
            wake()
        }
    }

    private fun wake() {
        rootView?.animate()?.alpha(1f)?.setDuration(120L)?.start()
        handler.removeCallbacks(fadeRunnable)
        if (autoHideMs > 0L) handler.postDelayed(fadeRunnable, autoHideMs)
    }

    fun dismiss() {
        handler.removeCallbacks(fadeRunnable)
        rootView?.let { SafeWindowManager.removeView(wm, it) }
        rootView = null
        params = null
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}

@SuppressLint("ViewConstructor")
private class MiniActionIconView(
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
