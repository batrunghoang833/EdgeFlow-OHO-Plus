package com.edgeflow.oho.core.gesture

import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureDirection
import com.edgeflow.oho.core.model.GestureSlot
import com.edgeflow.oho.core.model.SwipeLength
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot

data class GestureParams(
    val shortDistancePx: Float,
    val longDistancePx: Float,
    val cancelThresholdPx: Float,
    val diagonalAngleDeg: Float,
    val longHoldMs: Long,
    val longTriggerOnHold: Boolean,
    val verticalScrollPassthrough: Boolean
)

sealed interface GestureEvent {
    data object Idle : GestureEvent
    data object PassedThroughToScroll : GestureEvent
    data class Tracking(
        val side: EdgeSide,
        val inwardPx: Float,
        val deltaYPx: Float,
        val progressShort: Float,
        val progressLong: Float,
        val activeSlot: GestureSlot?,
        val cancelled: Boolean
    ) : GestureEvent
    data class Triggered(val slot: GestureSlot) : GestureEvent
    data object Cancelled : GestureEvent
}

/**
 * Pure Kotlin, zero-platform-dependency gesture recognizer tuned for 120Hz touch input.
 * Features:
 * - Direction hysteresis so straight swipes don't flicker into diagonal while lying down
 * - Cancel-by-sliding-back before release
 * - Immediate distance-based OR hold-duration-based long swipe trigger
 * - Steep vertical scroll pass-through option to avoid breaking scrolling lists
 */
class GestureRecognizer(
    private val side: EdgeSide,
    private var params: GestureParams
) {
    private var active = false
    private var passedThrough = false
    private var startX = 0f
    private var startY = 0f
    private var currentX = 0f
    private var currentY = 0f
    private var downTimeMs = 0L
    private var lockedDirection: GestureDirection? = null
    private var currentSlot: GestureSlot? = null
    private var longHoldArmedAtMs = -1L
    private var triggeredOnHold = false
    private var peakInwardPx = 0f
    private var isCancelledBack = false

    fun updateParams(newParams: GestureParams) {
        params = newParams
    }

    fun onDown(x: Float, y: Float, timeMs: Long) {
        active = true
        passedThrough = false
        startX = x
        startY = y
        currentX = x
        currentY = y
        downTimeMs = timeMs
        lockedDirection = null
        currentSlot = null
        longHoldArmedAtMs = -1L
        triggeredOnHold = false
        peakInwardPx = 0f
        isCancelledBack = false
    }

    fun onMove(x: Float, y: Float, timeMs: Long): GestureEvent {
        if (!active || passedThrough || triggeredOnHold) return GestureEvent.Idle

        currentX = x
        currentY = y

        val rawDx = currentX - startX
        val inwardPx = if (side == EdgeSide.LEFT) rawDx else -rawDx
        val dy = currentY - startY
        val absInward = inwardPx.coerceAtLeast(0f)
        val absDy = abs(dy)
        val distance = hypot(absInward, absDy)

        if (inwardPx > peakInwardPx) peakInwardPx = inwardPx

        // Before crossing activation threshold, detect steep vertical scroll gesture
        if (params.verticalScrollPassthrough &&
            peakInwardPx < params.shortDistancePx * 0.55f &&
            absDy > params.shortDistancePx * 0.65f
        ) {
            val angleFromHorizontal = Math.toDegrees(atan2(absDy.toDouble(), absInward.coerceAtLeast(0.01f).toDouble())).toFloat()
            if (angleFromHorizontal > VERTICAL_PASSTHROUGH_ANGLE_DEG) {
                passedThrough = true
                active = false
                return GestureEvent.PassedThroughToScroll
            }
        }

        // Cancel if user pulled thumb back toward the edge after stretching out
        val cancelZone = peakInwardPx >= params.shortDistancePx &&
            inwardPx < minOf(params.cancelThresholdPx, peakInwardPx * 0.42f)
        isCancelledBack = cancelZone

        val shortDist = params.shortDistancePx.coerceAtLeast(1f)
        val longDist = params.longDistancePx.coerceAtLeast(shortDist + 10f)

        val slot: GestureSlot? = if (!isCancelledBack && distance >= shortDist && inwardPx > shortDist * 0.35f) {
            val dir = resolveDirection(absInward, dy)
            val isLongByDistance = distance >= longDist
            if (isLongByDistance && !params.longTriggerOnHold) {
                GestureSlot.of(dir, SwipeLength.LONG)
            } else if (isLongByDistance && params.longTriggerOnHold) {
                if (longHoldArmedAtMs < 0L) longHoldArmedAtMs = timeMs
                val heldMs = timeMs - longHoldArmedAtMs
                if (heldMs >= params.longHoldMs) {
                    GestureSlot.of(dir, SwipeLength.LONG)
                } else {
                    GestureSlot.of(dir, SwipeLength.SHORT)
                }
            } else {
                // Allow hold-to-long even while in short range if user holds steadily past short threshold
                if (params.longTriggerOnHold) {
                    if (longHoldArmedAtMs < 0L) longHoldArmedAtMs = timeMs
                    val heldMs = timeMs - longHoldArmedAtMs
                    if (heldMs >= params.longHoldMs && inwardPx >= shortDist * 0.85f) {
                        GestureSlot.of(dir, SwipeLength.LONG)
                    } else {
                        GestureSlot.of(dir, SwipeLength.SHORT)
                    }
                } else {
                    longHoldArmedAtMs = -1L
                    GestureSlot.of(dir, SwipeLength.SHORT)
                }
            }
        } else {
            longHoldArmedAtMs = -1L
            null
        }

        currentSlot = slot

        return GestureEvent.Tracking(
            side = side,
            inwardPx = absInward,
            deltaYPx = dy,
            progressShort = (distance / shortDist).coerceIn(0f, 1f),
            progressLong = (distance / longDist).coerceIn(0f, 1f),
            activeSlot = slot,
            cancelled = isCancelledBack
        )
    }

    /**
     * Called by a scheduled timer when `longTriggerOnHold` is enabled so long swipe fires
     * smoothly while thumb is still held without requiring an extra MOVE event.
     */
    fun checkHoldTrigger(timeMs: Long): GestureSlot? {
        if (!active || passedThrough || triggeredOnHold || isCancelledBack) return null
        if (!params.longTriggerOnHold || longHoldArmedAtMs < 0L) return null
        val elapsed = timeMs - longHoldArmedAtMs
        if (elapsed < params.longHoldMs) return null
        val base = currentSlot ?: return null
        val longSlot = GestureSlot.of(base.direction, SwipeLength.LONG)
        currentSlot = longSlot
        triggeredOnHold = true
        active = false
        return longSlot
    }

    fun onUp(x: Float, y: Float, timeMs: Long): GestureEvent {
        if (!active) {
            return if (passedThrough) {
                passedThrough = false
                GestureEvent.PassedThroughToScroll
            } else {
                GestureEvent.Idle
            }
        }

        // Process final point to capture fast flicks
        onMove(x, y, timeMs)
        active = false

        val finalSlot = currentSlot
        val cancelled = isCancelledBack || finalSlot == null
        currentSlot = null
        lockedDirection = null
        longHoldArmedAtMs = -1L

        return if (cancelled) {
            GestureEvent.Cancelled
        } else {
            GestureEvent.Triggered(finalSlot)
        }
    }

    fun onCancel() {
        active = false
        passedThrough = false
        currentSlot = null
        lockedDirection = null
        longHoldArmedAtMs = -1L
        triggeredOnHold = false
        peakInwardPx = 0f
        isCancelledBack = false
    }

    fun isActive(): Boolean = active

    fun currentInwardPx(): Float {
        val rawDx = currentX - startX
        return if (side == EdgeSide.LEFT) rawDx.coerceAtLeast(0f) else (-rawDx).coerceAtLeast(0f)
    }

    fun currentDeltaYPx(): Float = currentY - startY

    private fun resolveDirection(absInward: Float, dy: Float): GestureDirection {
        val angleDeg = Math.toDegrees(atan2(abs(dy).toDouble(), absInward.coerceAtLeast(0.01f).toDouble())).toFloat()
        val threshold = params.diagonalAngleDeg.coerceIn(15f, 55f)
        val prev = lockedDirection

        // Apply angular hysteresis so boundary jitter doesn't flip the action mid-swipe
        val next = when {
            prev == GestureDirection.STRAIGHT && angleDeg < threshold + HYSTERESIS_DEG -> GestureDirection.STRAIGHT
            prev == GestureDirection.UP && dy < 0 && angleDeg > (threshold - HYSTERESIS_DEG) -> GestureDirection.UP
            prev == GestureDirection.DOWN && dy > 0 && angleDeg > (threshold - HYSTERESIS_DEG) -> GestureDirection.DOWN
            angleDeg < threshold -> GestureDirection.STRAIGHT
            dy < 0 -> GestureDirection.UP
            else -> GestureDirection.DOWN
        }
        lockedDirection = next
        return next
    }

    companion object {
        private const val HYSTERESIS_DEG = 6f
        private const val VERTICAL_PASSTHROUGH_ANGLE_DEG = 70f
    }
}
