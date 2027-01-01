package com.edgeflow.oho.core.gesture

import com.edgeflow.oho.core.model.*

enum class HandleDisplayState {
    VISIBLE,
    DIMMED_EXCLUDED,
    HIDDEN
}

data class ContextSnapshot(
    val foregroundPackage: String = "",
    val isLandscape: Boolean = false,
    val isKeyboardVisible: Boolean = false,
    val keyboardHeightPx: Int = 0,
    val isLockScreenActive: Boolean = false
)

data class HandleLayoutMetrics(
    val displayState: HandleDisplayState,
    val widthPx: Int,
    val heightPx: Int,
    val centerYPx: Int
)

/**
 * Pure Kotlin evaluator for contextual rules (Keyboard, Landscape, Lock Screen, App Exceptions, Pause).
 * Decoupled from Android views so it can be exhaustively unit-tested.
 */
object ContextRuleEvaluator {

    fun evaluateHandleState(config: EdgeFlowConfig, ctx: ContextSnapshot): HandleDisplayState {
        if (!config.masterEnabled || config.paused) return HandleDisplayState.HIDDEN

        if (ctx.isLockScreenActive && config.lockScreenMode == LockScreenMode.DISABLED) {
            return HandleDisplayState.HIDDEN
        }

        if (ctx.isLandscape && config.landscapeMode == LandscapeMode.DISABLE) {
            return HandleDisplayState.HIDDEN
        }

        if (ctx.isKeyboardVisible && config.keyboardMode == KeyboardMode.HIDE) {
            return HandleDisplayState.HIDDEN
        }

        if (ctx.foregroundPackage.isNotEmpty() && ctx.foregroundPackage in config.excludedPackages) {
            return if (config.dimExcludedInsteadOfHide) {
                HandleDisplayState.DIMMED_EXCLUDED
            } else {
                HandleDisplayState.HIDDEN
            }
        }

        return HandleDisplayState.VISIBLE
    }

    fun isActionAllowedInContext(
        action: ActionType,
        config: EdgeFlowConfig,
        ctx: ContextSnapshot
    ): Boolean {
        if (action == ActionType.NONE) return false
        if (ctx.isLockScreenActive && config.lockScreenMode == LockScreenMode.SAFE_ONLY) {
            return action.safeOnLockScreen
        }
        return true
    }

    fun computeHandleMetrics(
        handle: HandleConfig,
        config: EdgeFlowConfig,
        ctx: ContextSnapshot,
        screenHeightPx: Int,
        density: Float,
        topInsetPx: Int,
        bottomInsetPx: Int
    ): HandleLayoutMetrics {
        val state = if (!handle.enabled) HandleDisplayState.HIDDEN else evaluateHandleState(config, ctx)
        if (state == HandleDisplayState.HIDDEN || screenHeightPx <= 0) {
            return HandleLayoutMetrics(HandleDisplayState.HIDDEN, 0, 0, 0)
        }

        val effectiveWidthDp = when {
            ctx.isLandscape && config.landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapeWidthDp
            ctx.isLandscape && config.landscapeMode == LandscapeMode.SHRINK -> (handle.widthDp * 0.8f).coerceAtLeast(6f)
            else -> handle.widthDp
        }
        val widthPx = (effectiveWidthDp * density).toInt().coerceAtLeast((6 * density).toInt())

        val baseHeightPct = when {
            ctx.isLandscape && config.landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapeHeightPercent
            ctx.isLandscape && config.landscapeMode == LandscapeMode.SHRINK -> handle.heightPercent * 0.65f
            else -> handle.heightPercent
        }
        val basePosPct = when {
            ctx.isLandscape && config.landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapePositionPercent
            else -> handle.positionPercent
        }

        val safeTop = topInsetPx.coerceAtLeast(0)
        val effectiveBottom = if (ctx.isKeyboardVisible && config.keyboardMode == KeyboardMode.ADJUST_ABOVE) {
            (screenHeightPx - ctx.keyboardHeightPx).coerceAtLeast(safeTop + (80 * density).toInt())
        } else {
            (screenHeightPx - bottomInsetPx).coerceAtLeast(safeTop + (80 * density).toInt())
        }

        val usableHeight = (effectiveBottom - safeTop).coerceAtLeast((60 * density).toInt())
        var heightPx = ((usableHeight * (baseHeightPct / 100f))).toInt()
            .coerceIn((42 * density).toInt(), usableHeight)

        var centerYPx = safeTop + (usableHeight * (basePosPct / 100f)).toInt()

        // Clamp within usable band so handle never clips off top/bottom or behind keyboard
        val half = heightPx / 2
        val minCenter = safeTop + half
        val maxCenter = effectiveBottom - half
        if (maxCenter >= minCenter) {
            centerYPx = centerYPx.coerceIn(minCenter, maxCenter)
        } else {
            heightPx = usableHeight
            centerYPx = safeTop + usableHeight / 2
        }

        return HandleLayoutMetrics(
            displayState = state,
            widthPx = widthPx,
            heightPx = heightPx,
            centerYPx = centerYPx
        )
    }
}
