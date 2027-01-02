package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.os.Build
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import com.edgeflow.oho.core.compat.ActionIconDrawer
import com.edgeflow.oho.core.compat.HapticHelper
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureBinding
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.ui.i18n.AppStrings
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * Radial Pie Menu (top Reddit OHO+ user wishlist feature!).
 * Fans out up to 8 ergonomic action bubbles around the user's thumb side with 120Hz selection feedback.
 */
class RadialPieOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onSelect: (GestureBinding) -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var rootView: FrameLayout? = null

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide, anchorY: Float) {
        if (isShowing) dismiss() else show(config, side, anchorY)
    }

    fun show(config: EdgeFlowConfig, side: EdgeSide, anchorY: Float) {
        dismiss()
        val items = config.pieMenu.items.filter { it.action != ActionType.NONE }
        if (items.isEmpty()) return

        val screen = ScreenMetricsHelper.read(context)
        val strings = AppStrings.resolve(config.language)
        val accent = config.animationColorArgb.toInt()
        val (safeRadiusPx, safeAnchorY) = computeSafeGeometry(
            requestedRadiusPx = config.pieMenu.radiusDp * density,
            anchorY = anchorY,
            screenHeightPx = screen.heightPx,
            density = density
        )

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(105, 0, 0, 0))
            isFocusableInTouchMode = true
        }

        val pieView = PieCanvasView(
            context = context,
            side = side,
            anchorY = safeAnchorY,
            radiusPx = safeRadiusPx,
            items = items,
            accent = accent,
            labelResolver = { binding -> strings.actionLabel(binding.action) },
            onPick = { binding ->
                dismiss()
                onSelect(binding)
            },
            onCancel = { dismiss() }
        )
        backdrop.addView(pieView, FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT
        ))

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
            pieView.alpha = 0f
            pieView.scaleX = 0.9f
            pieView.scaleY = 0.9f
            pieView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(150L).start()
        }
    }

    fun dismiss() {
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    companion object {
        /**
         * Safely clamps radial radius and vertical center so Landscape screens never throw
         * `IllegalArgumentException` from `coerceIn` when `2 * radius > screenHeight`.
         */
        fun computeSafeGeometry(
            requestedRadiusPx: Float,
            anchorY: Float,
            screenHeightPx: Int,
            density: Float
        ): Pair<Float, Float> {
            val pad = 34f * density
            val maxRadius = ((screenHeightPx * 0.5f) - pad).coerceAtLeast(64f * density)
            val safeRadius = requestedRadiusPx.coerceIn(64f * density, maxRadius)
            val minY = safeRadius + pad
            val maxY = screenHeightPx - safeRadius - pad
            val safeAnchor = if (maxY >= minY) {
                (if (anchorY > 0f) anchorY else screenHeightPx * 0.5f).coerceIn(minY, maxY)
            } else {
                screenHeightPx * 0.5f
            }
            return safeRadius to safeAnchor
        }
    }
}

@SuppressLint("ViewConstructor")
private class PieCanvasView(
    context: Context,
    private val side: EdgeSide,
    private val anchorY: Float,
    private val radiusPx: Float,
    private val items: List<GestureBinding>,
    private val accent: Int,
    private val labelResolver: (GestureBinding) -> String,
    private val onPick: (GestureBinding) -> Unit,
    private val onCancel: () -> Unit
) : View(context) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 1.8f * density
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 13f * density
        textAlign = Paint.Align.CENTER
        isFakeBoldText = true
    }

    private var hoveredIndex = -1
    private val nodeCentersX = FloatArray(items.size)
    private val nodeCentersY = FloatArray(items.size)
    private val bubbleR = (if (items.size >= 7) 21.5f else 25f) * density

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = if (side == EdgeSide.LEFT) 18f * density else width - 18f * density
        val cy = anchorY

        val n = items.size
        val maxFitRadius = ((height * 0.5f) - 34f * density).coerceAtLeast(64f * density)
        val effectiveRadius = if (n >= 7) maxOf(radiusPx, 138f * density).coerceAtMost(maxFitRadius) else radiusPx.coerceAtMost(maxFitRadius)

        // Subtle arc guide
        ringPaint.color = Color.argb(65, 255, 255, 255)
        canvas.drawCircle(cx, cy, effectiveRadius, ringPaint)

        // Center cancel hub
        bgPaint.color = Color.argb(235, 18, 25, 36)
        canvas.drawCircle(cx, cy, 22f * density, bgPaint)
        ringPaint.color = Color.argb(130, 255, 255, 255)
        canvas.drawCircle(cx, cy, 22f * density, ringPaint)

        val sweepDeg = if (n >= 7) 168.0 else 150.0
        val startDeg = if (side == EdgeSide.LEFT) -sweepDeg / 2.0 else 180.0 - sweepDeg / 2.0
        for (i in 0 until n) {
            val deg = if (n == 1) (startDeg + sweepDeg / 2.0) else startDeg + sweepDeg * i / (n - 1)
            val rad = Math.toRadians(deg)
            val nx = cx + (cos(rad) * effectiveRadius).toFloat()
            val ny = cy + (sin(rad) * effectiveRadius).toFloat()
            nodeCentersX[i] = nx
            nodeCentersY[i] = ny

            val selected = i == hoveredIndex
            val r = if (selected) bubbleR * 1.18f else bubbleR
            bgPaint.color = if (selected) accent else Color.argb(248, 18, 25, 36)
            canvas.drawCircle(nx, ny, r, bgPaint)
            ringPaint.color = if (selected) Color.WHITE else Color.argb(75, 255, 255, 255)
            canvas.drawCircle(nx, ny, r, ringPaint)
            ActionIconDrawer.draw(
                canvas, items[i].action, nx, ny, r * 0.72f,
                if (selected) Color.rgb(10, 18, 28) else Color.WHITE
            )
        }

        if (hoveredIndex in items.indices) {
            val label = labelResolver(items[hoveredIndex])
            val pillW = textPaint.measureText(label) + 28f * density
            val lx = width / 2f
            val ly = (cy - radiusPx - 54f * density).coerceAtLeast(48f * density)
            bgPaint.color = Color.argb(230, 16, 24, 36)
            canvas.drawRoundRect(
                lx - pillW / 2f, ly - 18f * density,
                lx + pillW / 2f, ly + 18f * density,
                18f * density, 18f * density, bgPaint
            )
            val base = ly - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(label, lx, base, textPaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val x = event.x
        val y = event.y
        val hit = findNearest(x, y)
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> {
                if (hit != hoveredIndex) {
                    hoveredIndex = hit
                    if (hit >= 0) HapticHelper.perform(context, HapticStyle.LIGHT)
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                if (hit in items.indices) {
                    onPick(items[hit])
                } else {
                    onCancel()
                }
                return true
            }
        }
        return true
    }

    private fun findNearest(x: Float, y: Float): Int {
        var best = -1
        var bestDist = bubbleR * 1.65f
        for (i in items.indices) {
            val d = hypot(x - nodeCentersX[i], y - nodeCentersY[i])
            if (d < bestDist) {
                bestDist = d
                best = i
            }
        }
        return best
    }
}
