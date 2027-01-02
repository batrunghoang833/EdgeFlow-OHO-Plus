package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import com.edgeflow.oho.core.compat.HapticHelper
import com.edgeflow.oho.core.gesture.GestureEvent
import com.edgeflow.oho.core.gesture.GestureParams
import com.edgeflow.oho.core.gesture.GestureRecognizer
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureSlot
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.SwipeLength

interface HandleGestureListener {
    fun onGestureTracking(
        handle: HandleConfig,
        anchorRawY: Float,
        inwardPx: Float,
        deltaYPx: Float,
        progressShort: Float,
        progressLong: Float,
        slot: GestureSlot?,
        cancelled: Boolean
    )
    fun onGestureTriggered(handle: HandleConfig, slot: GestureSlot, anchorRawY: Float)
    fun onGestureEnded(handle: HandleConfig, cancelled: Boolean)
}

/**
 * Lightweight edge handle view running directly on WindowManager.
 * Handles touch recognition with zero object allocation inside ACTION_MOVE,
 * registers systemGestureExclusionRects on API 29+ to prevent OS back conflicts,
 * and supports hold-to-long-swipe timers.
 */
@SuppressLint("ViewConstructor")
class GestureHandleView(
    context: Context,
    private var handleConfig: HandleConfig,
    private val listener: HandleGestureListener
) : View(context) {

    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private val mainHandler = Handler(Looper.getMainLooper())
    private val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val pillRect = RectF()
    private val exclusionRect = Rect()

    private var appConfig: EdgeFlowConfig = EdgeFlowConfig()
    private var dimmed: Boolean = false
    private var anchorRawY: Float = 0f
    private var lastSlot: GestureSlot? = null
    private var hasTriggeredHold = false
    private var exclusionHeightLimitPx: Int = (196f * density).toInt()
    private var lastAppliedExclusionW = -1
    private var lastAppliedExclusionH = -1
    private var lastAppliedExclusionCap = -1

    private val recognizer = GestureRecognizer(handleConfig.side, buildParams(appConfig))

    private val holdChecker = object : Runnable {
        override fun run() {
            val fired = recognizer.checkHoldTrigger(System.currentTimeMillis())
            if (fired != null) {
                hasTriggeredHold = true
                HapticHelper.perform(context, appConfig.longHaptic)
                listener.onGestureTriggered(handleConfig, fired, anchorRawY)
                listener.onGestureEnded(handleConfig, cancelled = false)
                lastSlot = null
            }
        }
    }

    init {
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        isFocusable = false
        isClickable = true
        setLayerType(LAYER_TYPE_HARDWARE, null)
    }

    fun updateConfigs(handle: HandleConfig, config: EdgeFlowConfig, dimmed: Boolean, exclusionCapPx: Int) {
        val visualChanged = handleConfig != handle || this.dimmed != dimmed
        this.handleConfig = handle
        this.appConfig = config
        this.dimmed = dimmed
        this.exclusionHeightLimitPx = exclusionCapPx.coerceAtLeast(0)
        recognizer.updateParams(buildParams(config))
        updateExclusionRects()
        if (visualChanged) invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        updateExclusionRects()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        if (changed) updateExclusionRects()
    }

    private fun updateExclusionRects() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) return
        if (width <= 0 || height <= 0 || exclusionHeightLimitPx <= 0) {
            if (lastAppliedExclusionCap != 0) {
                systemGestureExclusionRects = emptyList()
                lastAppliedExclusionCap = 0
                lastAppliedExclusionW = width
                lastAppliedExclusionH = height
            }
            return
        }
        val cappedH = minOf(height, exclusionHeightLimitPx)
        if (width == lastAppliedExclusionW && height == lastAppliedExclusionH && cappedH == lastAppliedExclusionCap) {
            return
        }
        lastAppliedExclusionW = width
        lastAppliedExclusionH = height
        lastAppliedExclusionCap = cappedH
        val top = (height - cappedH) / 2
        exclusionRect.set(0, top, width, top + cappedH)
        systemGestureExclusionRects = listOf(exclusionRect)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val baseOpacity = handleConfig.opacityPercent.coerceIn(0, 100)
        if (baseOpacity <= 0) return

        val effectiveAlpha = if (dimmed) {
            (baseOpacity * 0.35f * 2.55f).toInt().coerceIn(0, 255)
        } else {
            (baseOpacity * 2.55f).toInt().coerceIn(0, 255)
        }
        val c = handleConfig.colorArgb.toInt()
        pillPaint.color = Color.argb(effectiveAlpha, Color.red(c), Color.green(c), Color.blue(c))

        // Scale sleek visual bar subtly with handle width (3dp..8dp) while keeping the wider touch hit zone invisible
        val visualBarWidth = (width * 0.30f).coerceIn(3f * density, minOf(width.toFloat(), 8f * density))
        val radius = handleConfig.cornerRadiusDp * density
        val vPad = 4f * density
        if (handleConfig.side == EdgeSide.LEFT) {
            pillRect.set(0f, vPad, visualBarWidth, (height - vPad).coerceAtLeast(vPad + 2f))
        } else {
            pillRect.set(width - visualBarWidth, vPad, width.toFloat(), (height - vPad).coerceAtLeast(vPad + 2f))
        }
        canvas.drawRoundRect(pillRect, radius, radius, pillPaint)

        if (handleConfig.strokeEnabled && effectiveAlpha > 20) {
            val sc = handleConfig.strokeColorArgb.toInt()
            strokePaint.color = Color.argb((effectiveAlpha * 0.9f).toInt().coerceIn(0, 255), Color.red(sc), Color.green(sc), Color.blue(sc))
            strokePaint.strokeWidth = 1f * density
            canvas.drawRoundRect(pillRect, radius, radius, strokePaint)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(event: MotionEvent): Boolean {
        val rawX = event.rawX
        val rawY = event.rawY
        val now = System.currentTimeMillis()

        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                anchorRawY = rawY
                lastSlot = null
                hasTriggeredHold = false
                mainHandler.removeCallbacks(holdChecker)
                recognizer.onDown(rawX, rawY, now)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                if (hasTriggeredHold) return true
                val ev = recognizer.onMove(rawX, rawY, now)
                when (ev) {
                    is GestureEvent.Tracking -> {
                        val slot = ev.activeSlot
                        if (slot != lastSlot) {
                            if (slot != null && !ev.cancelled) {
                                val haptic = if (slot.length == SwipeLength.LONG) {
                                    appConfig.longHaptic
                                } else {
                                    appConfig.shortHaptic
                                }
                                HapticHelper.perform(context, haptic)
                                if (appConfig.longSwipeTriggerOnHold && slot.length == SwipeLength.SHORT) {
                                    mainHandler.removeCallbacks(holdChecker)
                                    mainHandler.postDelayed(holdChecker, appConfig.longSwipeHoldMs)
                                }
                            } else if (ev.cancelled && lastSlot != null) {
                                mainHandler.removeCallbacks(holdChecker)
                                HapticHelper.perform(context, appConfig.cancelHaptic)
                            }
                            lastSlot = slot
                        }
                        listener.onGestureTracking(
                            handle = handleConfig,
                            anchorRawY = anchorRawY,
                            inwardPx = ev.inwardPx,
                            deltaYPx = ev.deltaYPx,
                            progressShort = ev.progressShort,
                            progressLong = ev.progressLong,
                            slot = slot,
                            cancelled = ev.cancelled
                        )
                    }
                    GestureEvent.PassedThroughToScroll -> {
                        mainHandler.removeCallbacks(holdChecker)
                        lastSlot = null
                        listener.onGestureEnded(handleConfig, cancelled = true)
                    }
                    else -> Unit
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                mainHandler.removeCallbacks(holdChecker)
                if (hasTriggeredHold) {
                    hasTriggeredHold = false
                    return true
                }
                val ev = recognizer.onUp(rawX, rawY, now)
                lastSlot = null
                when (ev) {
                    is GestureEvent.Triggered -> {
                        listener.onGestureTriggered(handleConfig, ev.slot, anchorRawY)
                        listener.onGestureEnded(handleConfig, cancelled = false)
                    }
                    else -> {
                        listener.onGestureEnded(handleConfig, cancelled = true)
                    }
                }
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                mainHandler.removeCallbacks(holdChecker)
                recognizer.onCancel()
                lastSlot = null
                hasTriggeredHold = false
                listener.onGestureEnded(handleConfig, cancelled = true)
                return true
            }
        }
        return super.onTouchEvent(event)
    }

    override fun onDetachedFromWindow() {
        mainHandler.removeCallbacks(holdChecker)
        recognizer.onCancel()
        super.onDetachedFromWindow()
    }

    private fun buildParams(cfg: EdgeFlowConfig): GestureParams = GestureParams(
        shortDistancePx = cfg.shortSwipeDistanceDp * density,
        longDistancePx = cfg.longSwipeDistanceDp * density,
        cancelThresholdPx = cfg.cancelBackThresholdDp * density,
        diagonalAngleDeg = cfg.diagonalAngleDeg,
        longHoldMs = cfg.longSwipeHoldMs,
        longTriggerOnHold = cfg.longSwipeTriggerOnHold,
        verticalScrollPassthrough = cfg.verticalScrollPassthrough
    )
}
