package com.edgeflow.oho.core.compat

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.edgeflow.oho.core.model.ActionType

/**
 * Crisp zero-allocation vector icons rendered directly on Canvas for 120Hz overlays
 * (SwipeFeedbackView, QuickToolsOverlay, FloatingNavOverlay, RadialPieOverlay).
 */
object ActionIconDrawer {

    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val path = Path()
    private val rect = RectF()

    fun draw(canvas: Canvas, action: ActionType, cx: Float, cy: Float, radius: Float, color: Int) {
        val s = radius * 0.78f
        val sw = (radius * 0.18f).coerceAtLeast(2.2f)
        strokePaint.color = color
        strokePaint.strokeWidth = sw
        fillPaint.color = color
        path.reset()

        when (action) {
            ActionType.BACK -> {
                path.moveTo(cx + s * 0.4f, cy - s * 0.72f)
                path.lineTo(cx - s * 0.42f, cy)
                path.lineTo(cx + s * 0.4f, cy + s * 0.72f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.BROWSER_FORWARD -> {
                path.moveTo(cx - s * 0.4f, cy - s * 0.72f)
                path.lineTo(cx + s * 0.42f, cy)
                path.lineTo(cx - s * 0.4f, cy + s * 0.72f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.HOME -> {
                rect.set(cx - s * 0.62f, cy - s * 0.62f, cx + s * 0.62f, cy + s * 0.62f)
                canvas.drawRoundRect(rect, s * 0.28f, s * 0.28f, strokePaint)
            }
            ActionType.RECENTS -> {
                for (dx in floatArrayOf(-0.52f, 0f, 0.52f)) {
                    canvas.drawLine(cx + s * dx, cy - s * 0.6f, cx + s * dx, cy + s * 0.6f, strokePaint)
                }
            }
            ActionType.PREVIOUS_APP -> {
                path.moveTo(cx - s * 0.62f, cy - s * 0.25f)
                path.lineTo(cx + s * 0.55f, cy - s * 0.25f)
                path.lineTo(cx + s * 0.22f, cy - s * 0.6f)
                path.moveTo(cx + s * 0.62f, cy + s * 0.28f)
                path.lineTo(cx - s * 0.55f, cy + s * 0.28f)
                path.lineTo(cx - s * 0.22f, cy + s * 0.62f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.NOTIFICATIONS, ActionType.QUICK_SETTINGS -> {
                canvas.drawLine(cx, cy - s * 0.72f, cx, cy + s * 0.5f, strokePaint)
                path.moveTo(cx - s * 0.52f, cy + s * 0.1f)
                path.lineTo(cx, cy + s * 0.65f)
                path.lineTo(cx + s * 0.52f, cy + s * 0.1f)
                canvas.drawPath(path, strokePaint)
                if (action == ActionType.QUICK_SETTINGS) {
                    canvas.drawLine(cx - s * 0.5f, cy - s * 0.72f, cx + s * 0.5f, cy - s * 0.72f, strokePaint)
                }
            }
            ActionType.PULL_SCREEN_DOWN, ActionType.SCROLL_DOWN -> {
                path.moveTo(cx - s * 0.55f, cy - s * 0.4f)
                path.lineTo(cx, cy + s * 0.15f)
                path.lineTo(cx + s * 0.55f, cy - s * 0.4f)
                path.moveTo(cx - s * 0.55f, cy + s * 0.12f)
                path.lineTo(cx, cy + s * 0.65f)
                path.lineTo(cx + s * 0.55f, cy + s * 0.12f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.SCROLL_UP, ActionType.SCROLL_TOP -> {
                path.moveTo(cx - s * 0.55f, cy + s * 0.35f)
                path.lineTo(cx, cy - s * 0.2f)
                path.lineTo(cx + s * 0.55f, cy + s * 0.35f)
                canvas.drawPath(path, strokePaint)
                if (action == ActionType.SCROLL_TOP) {
                    canvas.drawLine(cx - s * 0.55f, cy - s * 0.62f, cx + s * 0.55f, cy - s * 0.62f, strokePaint)
                }
            }
            ActionType.LOCK_SCREEN -> {
                rect.set(cx - s * 0.55f, cy - s * 0.05f, cx + s * 0.55f, cy + s * 0.72f)
                canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, strokePaint)
                rect.set(cx - s * 0.34f, cy - s * 0.72f, cx + s * 0.34f, cy)
                canvas.drawArc(rect, 180f, 180f, false, strokePaint)
            }
            ActionType.POWER_MENU -> {
                rect.set(cx - s * 0.62f, cy - s * 0.62f, cx + s * 0.62f, cy + s * 0.62f)
                canvas.drawArc(rect, -55f, 290f, false, strokePaint)
                canvas.drawLine(cx, cy - s * 0.75f, cx, cy - s * 0.05f, strokePaint)
            }
            ActionType.SCREENSHOT -> {
                rect.set(cx - s * 0.7f, cy - s * 0.5f, cx + s * 0.7f, cy + s * 0.55f)
                canvas.drawRoundRect(rect, s * 0.16f, s * 0.16f, strokePaint)
                canvas.drawCircle(cx, cy + s * 0.03f, s * 0.25f, strokePaint)
            }
            ActionType.FLASHLIGHT -> {
                path.moveTo(cx + s * 0.15f, cy - s * 0.75f)
                path.lineTo(cx - s * 0.45f, cy + s * 0.05f)
                path.lineTo(cx + s * 0.05f, cy + s * 0.05f)
                path.lineTo(cx - s * 0.15f, cy + s * 0.75f)
                path.lineTo(cx + s * 0.45f, cy - s * 0.08f)
                path.lineTo(cx - s * 0.05f, cy - s * 0.08f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            ActionType.SPLIT_SCREEN -> {
                rect.set(cx - s * 0.62f, cy - s * 0.62f, cx + s * 0.62f, cy + s * 0.62f)
                canvas.drawRoundRect(rect, s * 0.18f, s * 0.18f, strokePaint)
                canvas.drawLine(cx - s * 0.62f, cy, cx + s * 0.62f, cy, strokePaint)
            }
            ActionType.QUICK_TOOLS, ActionType.ALL_APPS, ActionType.QUICK_LAUNCHER -> {
                val r = s * 0.2f
                val step = if (action == ActionType.QUICK_TOOLS) 0.46f else 0.5f
                for (row in -1..1) {
                    if (action == ActionType.QUICK_TOOLS && row == 0) continue
                    for (col in -1..1) {
                        if (action == ActionType.QUICK_TOOLS && col == 0) continue
                        canvas.drawCircle(cx + col * s * step, cy + row * s * step, r, fillPaint)
                    }
                }
            }
            ActionType.TASK_SWITCHER -> {
                rect.set(cx - s * 0.7f, cy - s * 0.4f, cx - s * 0.1f, cy + s * 0.5f)
                canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, strokePaint)
                rect.set(cx + s * 0.05f, cy - s * 0.58f, cx + s * 0.68f, cy + s * 0.58f)
                canvas.drawRoundRect(rect, s * 0.12f, s * 0.12f, strokePaint)
            }
            ActionType.VIRTUAL_TOUCHPAD -> {
                rect.set(cx - s * 0.64f, cy - s * 0.62f, cx + s * 0.64f, cy + s * 0.62f)
                canvas.drawRoundRect(rect, s * 0.22f, s * 0.22f, strokePaint)
                path.moveTo(cx - s * 0.22f, cy - s * 0.34f)
                path.lineTo(cx - s * 0.22f, cy + s * 0.36f)
                path.lineTo(cx + s * 0.04f, cy + s * 0.15f)
                path.lineTo(cx + s * 0.34f, cy + s * 0.25f)
                path.close()
                canvas.drawPath(path, fillPaint)
            }
            ActionType.PIE_MENU -> {
                canvas.drawCircle(cx, cy, s * 0.65f, strokePaint)
                canvas.drawCircle(cx, cy, s * 0.22f, fillPaint)
                canvas.drawLine(cx, cy - s * 0.22f, cx, cy - s * 0.65f, strokePaint)
                canvas.drawLine(cx + s * 0.19f, cy + s * 0.11f, cx + s * 0.56f, cy + s * 0.33f, strokePaint)
                canvas.drawLine(cx - s * 0.19f, cy + s * 0.11f, cx - s * 0.56f, cy + s * 0.33f, strokePaint)
            }
            ActionType.FLOATING_NAV -> {
                rect.set(cx - s * 0.72f, cy - s * 0.32f, cx + s * 0.72f, cy + s * 0.32f)
                canvas.drawRoundRect(rect, s * 0.32f, s * 0.32f, strokePaint)
                canvas.drawCircle(cx - s * 0.36f, cy, s * 0.1f, fillPaint)
                canvas.drawCircle(cx, cy, s * 0.1f, fillPaint)
                canvas.drawCircle(cx + s * 0.36f, cy, s * 0.1f, fillPaint)
            }
            ActionType.VOLUME_PANEL, ActionType.VOLUME_UP, ActionType.VOLUME_DOWN, ActionType.TOGGLE_MUTE -> {
                path.moveTo(cx - s * 0.62f, cy - s * 0.26f)
                path.lineTo(cx - s * 0.28f, cy - s * 0.26f)
                path.lineTo(cx + s * 0.1f, cy - s * 0.62f)
                path.lineTo(cx + s * 0.1f, cy + s * 0.62f)
                path.lineTo(cx - s * 0.28f, cy + s * 0.26f)
                path.lineTo(cx - s * 0.62f, cy + s * 0.26f)
                path.close()
                canvas.drawPath(path, fillPaint)
                if (action == ActionType.TOGGLE_MUTE) {
                    canvas.drawLine(cx + s * 0.32f, cy - s * 0.3f, cx + s * 0.72f, cy + s * 0.3f, strokePaint)
                    canvas.drawLine(cx + s * 0.72f, cy - s * 0.3f, cx + s * 0.32f, cy + s * 0.3f, strokePaint)
                } else {
                    rect.set(cx + s * 0.1f, cy - s * 0.38f, cx + s * 0.56f, cy + s * 0.38f)
                    canvas.drawArc(rect, -55f, 110f, false, strokePaint)
                }
            }
            ActionType.MEDIA_PLAY_PAUSE -> {
                path.moveTo(cx - s * 0.55f, cy - s * 0.55f)
                path.lineTo(cx + s * 0.12f, cy)
                path.lineTo(cx - s * 0.55f, cy + s * 0.55f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawLine(cx + s * 0.3f, cy - s * 0.48f, cx + s * 0.3f, cy + s * 0.48f, strokePaint)
                canvas.drawLine(cx + s * 0.6f, cy - s * 0.48f, cx + s * 0.6f, cy + s * 0.48f, strokePaint)
            }
            ActionType.MEDIA_NEXT -> {
                path.moveTo(cx - s * 0.58f, cy - s * 0.5f)
                path.lineTo(cx + s * 0.18f, cy)
                path.lineTo(cx - s * 0.58f, cy + s * 0.5f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawLine(cx + s * 0.42f, cy - s * 0.5f, cx + s * 0.42f, cy + s * 0.5f, strokePaint)
            }
            ActionType.MEDIA_PREV -> {
                path.moveTo(cx + s * 0.58f, cy - s * 0.5f)
                path.lineTo(cx - s * 0.18f, cy)
                path.lineTo(cx + s * 0.58f, cy + s * 0.5f)
                path.close()
                canvas.drawPath(path, fillPaint)
                canvas.drawLine(cx - s * 0.42f, cy - s * 0.5f, cx - s * 0.42f, cy + s * 0.5f, strokePaint)
            }
            ActionType.TOGGLE_AUTO_ROTATE -> {
                rect.set(cx - s * 0.56f, cy - s * 0.56f, cx + s * 0.56f, cy + s * 0.56f)
                canvas.drawArc(rect, -30f, 280f, false, strokePaint)
                path.moveTo(cx + s * 0.42f, cy - s * 0.58f)
                path.lineTo(cx + s * 0.58f, cy - s * 0.18f)
                path.lineTo(cx + s * 0.18f, cy - s * 0.25f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.TOGGLE_DND -> {
                canvas.drawCircle(cx, cy, s * 0.62f, strokePaint)
                canvas.drawLine(cx - s * 0.34f, cy, cx + s * 0.34f, cy, strokePaint)
            }
            ActionType.TOGGLE_PAUSE -> {
                canvas.drawLine(cx - s * 0.26f, cy - s * 0.56f, cx - s * 0.26f, cy + s * 0.56f, strokePaint)
                canvas.drawLine(cx + s * 0.26f, cy - s * 0.56f, cx + s * 0.26f, cy + s * 0.56f, strokePaint)
            }
            ActionType.BANK_MODE -> {
                path.moveTo(cx, cy - s * 0.72f)
                path.lineTo(cx + s * 0.58f, cy - s * 0.44f)
                path.lineTo(cx + s * 0.58f, cy + s * 0.05f)
                path.cubicTo(cx + s * 0.58f, cy + s * 0.45f, cx + s * 0.28f, cy + s * 0.68f, cx, cy + s * 0.78f)
                path.cubicTo(cx - s * 0.28f, cy + s * 0.68f, cx - s * 0.58f, cy + s * 0.45f, cx - s * 0.58f, cy + s * 0.05f)
                path.lineTo(cx - s * 0.58f, cy - s * 0.44f)
                path.close()
                canvas.drawPath(path, strokePaint)
                // Inner checkmark
                path.reset()
                path.moveTo(cx - s * 0.22f, cy + s * 0.04f)
                path.lineTo(cx - s * 0.04f, cy + s * 0.24f)
                path.lineTo(cx + s * 0.26f, cy - s * 0.16f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.ASSISTANT, ActionType.WEB_SEARCH -> {
                canvas.drawCircle(cx - s * 0.12f, cy - s * 0.12f, s * 0.45f, strokePaint)
                canvas.drawLine(cx + s * 0.2f, cy + s * 0.2f, cx + s * 0.62f, cy + s * 0.62f, strokePaint)
            }
            ActionType.LAUNCH_APP, ActionType.OPEN_URL -> {
                rect.set(cx - s * 0.58f, cy - s * 0.58f, cx + s * 0.58f, cy + s * 0.58f)
                canvas.drawRoundRect(rect, s * 0.25f, s * 0.25f, strokePaint)
                path.moveTo(cx - s * 0.22f, cy + s * 0.22f)
                path.lineTo(cx + s * 0.25f, cy - s * 0.25f)
                path.moveTo(cx - s * 0.08f, cy - s * 0.25f)
                path.lineTo(cx + s * 0.25f, cy - s * 0.25f)
                path.lineTo(cx + s * 0.25f, cy + s * 0.08f)
                canvas.drawPath(path, strokePaint)
            }
            ActionType.NONE -> {
                canvas.drawCircle(cx, cy, s * 0.18f, strokePaint)
            }
        }
    }
}
