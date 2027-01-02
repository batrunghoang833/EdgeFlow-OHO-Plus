package com.edgeflow.oho.service.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.view.Gravity
import android.view.WindowManager
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.gesture.ContextRuleEvaluator
import com.edgeflow.oho.core.gesture.ContextSnapshot
import com.edgeflow.oho.core.gesture.HandleDisplayState
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.HandleSlot

/**
 * Coordinates up to 6 independent edge handles (Left/Right × Main/Top/Bottom)
 * plus the shared 120Hz SwipeFeedbackView overlay.
 * Smartly budgets Android's 200dp-per-side systemGestureExclusionRects limit across handles.
 */
class HandleOverlayManager(
    private val context: Context,
    private val wm: WindowManager,
    private val listener: HandleGestureListener
) {
    private val handleViews = LinkedHashMap<String, GestureHandleView>()
    private val handleParams = LinkedHashMap<String, WindowManager.LayoutParams>()
    private val feedbackView = SwipeFeedbackView(context)
    private var feedbackAttached = false
    private var lastAppliedLandscape: Boolean? = null

    fun apply(config: EdgeFlowConfig, ctx: ContextSnapshot) {
        val screen = ScreenMetricsHelper.read(context)
        val orientationChanged = lastAppliedLandscape != null && lastAppliedLandscape != ctx.isLandscape
        lastAppliedLandscape = ctx.isLandscape
        feedbackView.applyConfig(config)

        val maxExclusionPx = (198f * screen.density).toInt()
        val remainingBySide = mutableMapOf(
            EdgeSide.LEFT to maxExclusionPx,
            EdgeSide.RIGHT to maxExclusionPx
        )

        // Prioritize MAIN handle first for OS back gesture exclusion budget
        val ordered = config.handles.sortedBy {
            when (it.slot) {
                HandleSlot.MAIN -> 0
                HandleSlot.TOP -> 1
                HandleSlot.BOTTOM -> 2
            }
        }

        val activeIds = mutableSetOf<String>()

        for (handle in ordered) {
            val metrics = ContextRuleEvaluator.computeHandleMetrics(
                handle = handle,
                config = config,
                ctx = ctx,
                screenHeightPx = screen.heightPx,
                density = screen.density,
                topInsetPx = screen.topInsetPx,
                bottomInsetPx = screen.bottomInsetPx
            )

            if (metrics.displayState == HandleDisplayState.HIDDEN) {
                removeHandle(handle.id)
                continue
            }

            activeIds.add(handle.id)
            val remaining = remainingBySide[handle.side] ?: 0
            val grantedExclusion = minOf(metrics.heightPx, remaining)
            remainingBySide[handle.side] = (remaining - grantedExclusion).coerceAtLeast(0)

            val gravity = (if (handle.side == EdgeSide.LEFT) Gravity.START else Gravity.END) or Gravity.TOP
            val yOffset = (metrics.centerYPx - metrics.heightPx / 2).coerceAtLeast(0)

            val view = handleViews.getOrPut(handle.id) {
                GestureHandleView(context, handle, listener)
            }
            val lp = handleParams.getOrPut(handle.id) {
                WindowManager.LayoutParams(
                    metrics.widthPx,
                    metrics.heightPx,
                    SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
                    WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                        WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                    PixelFormat.TRANSLUCENT
                ).apply {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                        layoutInDisplayCutoutMode =
                            WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                    }
                }
            }

            val geometryChanged = lp.width != metrics.widthPx ||
                lp.height != metrics.heightPx ||
                lp.gravity != gravity ||
                lp.y != yOffset

            lp.width = metrics.widthPx
            lp.height = metrics.heightPx
            lp.gravity = gravity
            lp.x = 0
            lp.y = yOffset

            view.updateConfigs(
                handle = handle,
                config = config,
                dimmed = metrics.displayState == HandleDisplayState.DIMMED_EXCLUDED,
                exclusionCapPx = grantedExclusion
            )

            if (!view.isAttachedToWindow) {
                SafeWindowManager.addView(wm, view, lp)
            } else if (geometryChanged || orientationChanged) {
                SafeWindowManager.updateView(wm, view, lp)
                view.invalidate()
            }
        }

        // Remove stale handles
        val stale = handleViews.keys.filter { it !in activeIds }
        for (id in stale) {
            removeHandle(id)
        }
    }

    fun showFeedback(
        handle: HandleConfig,
        anchorRawY: Float,
        inwardPx: Float,
        deltaYPx: Float,
        progressShort: Float,
        progressLong: Float,
        slot: com.edgeflow.oho.core.model.GestureSlot?,
        action: com.edgeflow.oho.core.model.ActionType,
        label: String,
        cancelled: Boolean
    ) {
        ensureFeedbackAttached()
        feedbackView.updateDrag(
            side = handle.side,
            anchorRawY = anchorRawY,
            inwardPx = inwardPx,
            deltaYPx = deltaYPx,
            progressShort = progressShort,
            progressLong = progressLong,
            slot = slot,
            action = action,
            label = label,
            cancelled = cancelled
        )
    }

    fun hideFeedbackAnimated() {
        if (!feedbackAttached) return
        feedbackView.animateOut {
            detachFeedback()
        }
    }

    private fun ensureFeedbackAttached() {
        if (feedbackAttached && feedbackView.isAttachedToWindow) return
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            SafeWindowManager.overlayType(preferAccessibilityOverlay = true),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS or
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
            PixelFormat.TRANSLUCENT
        ).apply {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        feedbackAttached = SafeWindowManager.addView(wm, feedbackView, lp)
    }

    private fun detachFeedback() {
        feedbackView.forceClear()
        SafeWindowManager.removeView(wm, feedbackView)
        feedbackAttached = false
    }

    private fun removeHandle(id: String) {
        handleViews.remove(id)?.let { SafeWindowManager.removeView(wm, it) }
        handleParams.remove(id)
    }

    fun releaseAll() {
        for (v in handleViews.values) {
            SafeWindowManager.removeView(wm, v)
        }
        handleViews.clear()
        handleParams.clear()
        detachFeedback()
    }
}
