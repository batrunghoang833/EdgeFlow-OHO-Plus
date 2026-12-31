package com.edgeflow.oho.core.gesture

import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GestureRecognizerTest {

    private fun params(
        shortPx: Float = 100f,
        longPx: Float = 260f,
        cancelPx: Float = 45f,
        diagDeg: Float = 30f,
        holdMs: Long = 240L,
        holdTrigger: Boolean = false,
        scrollPass: Boolean = true
    ) = GestureParams(
        shortDistancePx = shortPx,
        longDistancePx = longPx,
        cancelThresholdPx = cancelPx,
        diagonalAngleDeg = diagDeg,
        longHoldMs = holdMs,
        longTriggerOnHold = holdTrigger,
        verticalScrollPassthrough = scrollPass
    )

    @Test
    fun leftEdge_shortStraightSwipe() {
        val r = GestureRecognizer(EdgeSide.LEFT, params())
        r.onDown(0f, 500f, 0L)
        val ev = r.onMove(140f, 505f, 50L)
        assertTrue(ev is GestureEvent.Tracking)
        assertEquals(GestureSlot.SHORT_STRAIGHT, (ev as GestureEvent.Tracking).activeSlot)
        val up = r.onUp(140f, 505f, 90L)
        assertEquals(GestureEvent.Triggered(GestureSlot.SHORT_STRAIGHT), up)
    }

    @Test
    fun rightEdge_shortStraightSwipe() {
        val r = GestureRecognizer(EdgeSide.RIGHT, params())
        r.onDown(1080f, 500f, 0L)
        val up = r.onUp(920f, 495f, 70L)
        assertEquals(GestureEvent.Triggered(GestureSlot.SHORT_STRAIGHT), up)
    }

    @Test
    fun rightEdge_diagonalUpAndDown() {
        val r = GestureRecognizer(EdgeSide.RIGHT, params())
        r.onDown(1080f, 500f, 0L)
        assertEquals(GestureEvent.Triggered(GestureSlot.SHORT_UP), r.onUp(960f, 360f, 80L))

        r.onDown(1080f, 500f, 200L)
        assertEquals(GestureEvent.Triggered(GestureSlot.SHORT_DOWN), r.onUp(960f, 640f, 280L))
    }

    @Test
    fun longSwipeByDistance() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 80f, longPx = 220f))
        r.onDown(0f, 600f, 0L)
        assertEquals(GestureEvent.Triggered(GestureSlot.LONG_STRAIGHT), r.onUp(280f, 600f, 100L))
    }

    @Test
    fun longSwipeDiagonalUpAndDown() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 80f, longPx = 220f))
        r.onDown(0f, 600f, 0L)
        assertEquals(GestureEvent.Triggered(GestureSlot.LONG_UP), r.onUp(200f, 380f, 120L))

        r.onDown(0f, 600f, 300L)
        assertEquals(GestureEvent.Triggered(GestureSlot.LONG_DOWN), r.onUp(200f, 820f, 420L))
    }

    @Test
    fun slideBackCancelsGesture() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 100f, cancelPx = 45f))
        r.onDown(0f, 500f, 0L)
        val stretched = r.onMove(150f, 500f, 50L) as GestureEvent.Tracking
        assertEquals(GestureSlot.SHORT_STRAIGHT, stretched.activeSlot)
        val pulledBack = r.onMove(15f, 500f, 120L) as GestureEvent.Tracking
        assertTrue(pulledBack.cancelled)
        assertNull(pulledBack.activeSlot)
        assertEquals(GestureEvent.Cancelled, r.onUp(15f, 500f, 150L))
    }

    @Test
    fun holdToLongSwipeTriggersWhenHeld() {
        val r = GestureRecognizer(EdgeSide.RIGHT, params(shortPx = 90f, longPx = 240f, holdMs = 220L, holdTrigger = true))
        r.onDown(1080f, 600f, 0L)
        val move = r.onMove(940f, 600f, 40L) as GestureEvent.Tracking
        assertEquals(GestureSlot.SHORT_STRAIGHT, move.activeSlot)
        assertNull(r.checkHoldTrigger(150L))
        val fired = r.checkHoldTrigger(270L)
        assertNotNull(fired)
        assertEquals(GestureSlot.LONG_STRAIGHT, fired)
    }

    @Test
    fun steepVerticalDragPassesThroughToScroll() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 100f, scrollPass = true))
        r.onDown(10f, 500f, 0L)
        val ev = r.onMove(18f, 620f, 40L)
        assertEquals(GestureEvent.PassedThroughToScroll, ev)
        assertEquals(GestureEvent.PassedThroughToScroll, r.onUp(20f, 700f, 80L))
    }

    @Test
    fun hysteresisPreventsBoundaryFlicker() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 100f, diagDeg = 30f))
        r.onDown(0f, 500f, 0L)
        // 25 degrees -> STRAIGHT
        val ev1 = r.onMove(100f, 453f, 20L) as GestureEvent.Tracking
        assertEquals(GestureSlot.SHORT_STRAIGHT, ev1.activeSlot)
        // 33 degrees -> within hysteresis band (30+6=36), stays STRAIGHT!
        val ev2 = r.onMove(100f, 435f, 40L) as GestureEvent.Tracking
        assertEquals(GestureSlot.SHORT_STRAIGHT, ev2.activeSlot)
        // 42 degrees -> crosses hysteresis band -> UP!
        val ev3 = r.onMove(100f, 410f, 60L) as GestureEvent.Tracking
        assertEquals(GestureSlot.SHORT_UP, ev3.activeSlot)
    }

    @Test
    fun tapBelowThresholdCancelsCleanly() {
        val r = GestureRecognizer(EdgeSide.LEFT, params(shortPx = 100f))
        r.onDown(5f, 500f, 0L)
        assertEquals(GestureEvent.Cancelled, r.onUp(20f, 510f, 60L))
    }
}
