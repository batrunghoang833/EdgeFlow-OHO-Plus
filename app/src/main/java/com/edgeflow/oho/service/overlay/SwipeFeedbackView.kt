package com.edgeflow.oho.service.overlay

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.view.View
import android.view.animation.PathInterpolator
import com.edgeflow.oho.core.compat.ActionIconDrawer
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.AnimationStyle
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureSlot
import com.edgeflow.oho.core.model.SwipeLength

/**
 * High-refresh-rate (120Hz) Canvas feedback overlay for edge swipes.
 * Pre-allocates Paint/Path/RectF objects so draw passes allocate zero heap objects.
 */
class SwipeFeedbackView(context: Context) : View(context) {

    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val releaseInterpolator = PathInterpolator(0.22f, 1f, 0.36f, 1f)

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = 12.5f * density
        isFakeBoldText = true
    }
    private val badgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = Color.argb(210, 15, 23, 34)
    }
    private val curvePath = Path()
    private val badgeRect = RectF()
    private val screenLoc = IntArray(2)

    private var style: AnimationStyle = AnimationStyle.CURVED_LINE
    private var primaryColor: Int = Color.parseColor("#4FC3F7")
    private var iconColor: Int = Color.WHITE
    private var outlineEnabled: Boolean = true
    private var sizeScale: Float = 1f
    private var showHintLabel: Boolean = true

    private var active = false
    private var side: EdgeSide = EdgeSide.LEFT
    private var anchorY: Float = 0f
    private var inwardPx: Float = 0f
    private var deltaYPx: Float = 0f
    private var progressShort: Float = 0f
    private var progressLong: Float = 0f
    private var isLongActive: Boolean = false
    private var cancelled: Boolean = false
    private var activeAction: ActionType = ActionType.NONE
    private var activeLabel: String = ""
    private var releaseFactor: Float = 1f

    private var releaseAnimator: ValueAnimator? = null
    private var onAnimationFinished: (() -> Unit)? = null

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = false
    }

    fun applyConfig(config: EdgeFlowConfig) {
        style = config.animationStyle
        primaryColor = config.animationColorArgb.toInt()
        iconColor = config.animationIconColorArgb.toInt()
        outlineEnabled = config.animationOutlineEnabled
        sizeScale = (config.animationSizePercent / 100f).coerceIn(0.6f, 1.6f)
        showHintLabel = config.showActionHintLabel
    }

    fun updateDrag(
        side: EdgeSide,
        anchorRawY: Float,
        inwardPx: Float,
        deltaYPx: Float,
        progressShort: Float,
        progressLong: Float,
        slot: GestureSlot?,
        action: ActionType,
        label: String,
        cancelled: Boolean
    ) {
        releaseAnimator?.cancel()
        releaseAnimator = null
        releaseFactor = 1f
        active = true
        this.side = side
        this.anchorY = anchorRawY
        this.inwardPx = inwardPx
        this.deltaYPx = deltaYPx
        this.progressShort = progressShort
        this.progressLong = progressLong
        this.isLongActive = slot?.length == SwipeLength.LONG
        this.cancelled = cancelled
        this.activeAction = action
        this.activeLabel = label
        invalidate()
    }

    fun animateOut(onDone: () -> Unit) {
        releaseAnimator?.cancel()
        if (!active || style == AnimationStyle.NONE) {
            active = false
            invalidate()
            onDone()
            return
        }
        onAnimationFinished = onDone
        releaseAnimator = ValueAnimator.ofFloat(1f, 0f).apply {
            duration = 165L
            interpolator = releaseInterpolator
            addUpdateListener { anim ->
                releaseFactor = anim.animatedValue as Float
                invalidate()
                if (releaseFactor <= 0.01f) {
                    active = false
                    val cb = onAnimationFinished
                    onAnimationFinished = null
                    cb?.invoke()
                }
            }
            start()
        }
    }

    fun forceClear() {
        releaseAnimator?.cancel()
        releaseAnimator = null
        onAnimationFinished = null
        active = false
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!active || style == AnimationStyle.NONE) return
        if (width <= 0 || height <= 0) return

        getLocationOnScreen(screenLoc)
        val localAnchorY = anchorY - screenLoc[1]

        val f = releaseFactor.coerceIn(0f, 1f)
        val p = progressShort.coerceIn(0f, 1f)
        val alphaBase = when {
            cancelled -> 0.42f
            isLongActive -> 0.96f
            p >= 1f -> 0.88f
            else -> 0.45f + 0.35f * p
        }
        val bgAlpha = (255 * alphaBase * f).toInt().coerceIn(0, 255)
        val tintColor = if (cancelled) Color.parseColor("#607D8B") else primaryColor
        fillPaint.color = withAlpha(tintColor, bgAlpha)
        strokePaint.color = withAlpha(Color.WHITE, (bgAlpha * 0.78f).toInt().coerceIn(0, 255))
        strokePaint.strokeWidth = 1.6f * density

        val edgeX = if (side == EdgeSide.LEFT) 0f else width.toFloat()
        val dir = if (side == EdgeSide.LEFT) 1f else -1f
        val maxPull = (if (isLongActive) 62f else 48f) * density * sizeScale
        val pullWidth = (maxPull * (0.28f + 0.72f * p.coerceAtLeast(inwardPx / (60f * density))) * f)
            .coerceIn(0f, 78f * density * sizeScale)
        val clampedShiftY = (deltaYPx * 0.28f).coerceIn(-46f * density, 46f * density)
        val centerY = localAnchorY + clampedShiftY

        when (style) {
            AnimationStyle.CURVED_LINE -> {
                val halfSpan = (84f + 22f * progressLong) * density * sizeScale * (0.75f + 0.25f * f)
                val apexX = edgeX + dir * pullWidth
                curvePath.reset()
                curvePath.moveTo(edgeX, centerY - halfSpan)
                curvePath.cubicTo(
                    edgeX, centerY - halfSpan * 0.48f,
                    apexX, centerY - halfSpan * 0.38f,
                    apexX, centerY
                )
                curvePath.cubicTo(
                    apexX, centerY + halfSpan * 0.38f,
                    edgeX, centerY + halfSpan * 0.48f,
                    edgeX, centerY + halfSpan
                )
                curvePath.close()
                canvas.drawPath(curvePath, fillPaint)
                if (outlineEnabled) {
                    canvas.drawPath(curvePath, strokePaint)
                }

                if (p > 0.35f && !cancelled) {
                    val iconCx = edgeX + dir * pullWidth * 0.56f
                    val iconRadius = 15f * density * sizeScale * (0.7f + 0.3f * f)
                    ActionIconDrawer.draw(
                        canvas, activeAction, iconCx, centerY, iconRadius,
                        withAlpha(iconColor, (255 * f).toInt().coerceIn(0, 255))
                    )
                }
            }
            AnimationStyle.ARROW -> {
                val radius = (18f + 12f * p + if (isLongActive) 5f else 0f) * density * sizeScale * f
                val cx = edgeX + dir * (pullWidth * 0.92f + 10f * density)
                canvas.drawCircle(cx, centerY, radius, fillPaint)
                if (outlineEnabled) {
                    canvas.drawCircle(cx, centerY, radius, strokePaint)
                }
                if (!cancelled && radius > 6f * density) {
                    ActionIconDrawer.draw(
                        canvas, activeAction, cx, centerY, radius * 0.85f,
                        withAlpha(iconColor, (255 * f).toInt().coerceIn(0, 255))
                    )
                }
            }
            AnimationStyle.BUBBLE_ICON -> {
                val radius = (22f + if (isLongActive) 6f else 0f) * density * sizeScale * f
                val cx = (edgeX + dir * (inwardPx.coerceIn(22f * density, 108f * density))).coerceIn(
                    radius + 8f * density, width - radius - 8f * density
                )
                val cy = (localAnchorY + deltaYPx.coerceIn(-100f * density, 100f * density)).coerceIn(
                    radius + 8f * density, height - radius - 8f * density
                )
                canvas.drawCircle(cx, cy, radius, fillPaint)
                if (outlineEnabled) canvas.drawCircle(cx, cy, radius, strokePaint)
                if (!cancelled && radius > 6f * density) {
                    ActionIconDrawer.draw(
                        canvas, activeAction, cx, cy, radius * 0.88f,
                        withAlpha(iconColor, (255 * f).toInt().coerceIn(0, 255))
                    )
                }
            }
            AnimationStyle.MINIMAL_LINE -> {
                val startX = edgeX
                val endX = edgeX + dir * (inwardPx.coerceAtLeast(18f * density) * f).coerceAtMost(110f * density)
                val endY = localAnchorY + deltaYPx.coerceIn(-90f * density, 90f * density) * f
                strokePaint.color = withAlpha(tintColor, bgAlpha)
                strokePaint.strokeWidth = (if (isLongActive) 5f else 3.2f) * density * sizeScale
                canvas.drawLine(startX, localAnchorY, endX, endY, strokePaint)
                canvas.drawCircle(endX, endY, 6f * density * f * sizeScale, fillPaint)
                if (!cancelled && p >= 0.9f) {
                    ActionIconDrawer.draw(
                        canvas, activeAction,
                        endX + dir * 20f * density, endY,
                        13f * density * sizeScale * f,
                        withAlpha(iconColor, (255 * f).toInt().coerceIn(0, 255))
                    )
                }
            }
            AnimationStyle.NONE -> Unit
        }

        // Action pill hint label next to indicator for instant muscle-memory clarity
        if (showHintLabel && !cancelled && activeLabel.isNotBlank() && p >= 0.98f && f > 0.4f) {
            val textW = textPaint.measureText(activeLabel)
            val padH = 11f * density
            val padV = 6f * density
            val badgeH = textPaint.textSize + padV * 2f
            val badgeW = textW + padH * 2f
            val offsetFromEdge = pullWidth + 24f * density * sizeScale
            val left = if (side == EdgeSide.LEFT) {
                (offsetFromEdge).coerceAtMost(width - badgeW - 12f * density)
            } else {
                (width - offsetFromEdge - badgeW).coerceAtLeast(12f * density)
            }
            val top = (centerY - badgeH / 2f).coerceIn(16f * density, height - badgeH - 16f * density)
            badgeRect.set(left, top, left + badgeW, top + badgeH)
            badgePaint.color = withAlpha(Color.rgb(18, 26, 38), (220 * f).toInt().coerceIn(0, 255))
            textPaint.color = withAlpha(Color.WHITE, (255 * f).toInt().coerceIn(0, 255))
            canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, badgePaint)
            if (isLongActive) {
                strokePaint.color = withAlpha(primaryColor, (230 * f).toInt().coerceIn(0, 255))
                strokePaint.strokeWidth = 1.4f * density
                canvas.drawRoundRect(badgeRect, badgeH / 2f, badgeH / 2f, strokePaint)
            }
            val baseline = top + badgeH / 2f - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(activeLabel, left + padH, baseline, textPaint)
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha.coerceIn(0, 255), Color.red(color), Color.green(color), Color.blue(color))
}
