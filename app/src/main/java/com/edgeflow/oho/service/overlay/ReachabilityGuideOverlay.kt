package com.edgeflow.oho.service.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.ui.i18n.AppStrings

/**
 * Pull Screen Down / Reachability helper overlay.
 * Non-root Android prevents shifting another app's SurfaceFlinger layer directly,
 * so this provides instant thumb-level reach to top controls without misleading fake stubs.
 */
class ReachabilityGuideOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val onLaunchTouchpad: () -> Unit,
    private val onNotifications: () -> Unit,
    private val onQuickSettings: () -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var rootView: FrameLayout? = null

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig) {
        if (isShowing) dismiss() else show(config)
    }

    fun show(config: EdgeFlowConfig) {
        dismiss()
        val strings = AppStrings.resolve(config.language)
        val accent = config.animationColorArgb.toInt()

        val backdrop = object : FrameLayout(context) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    dismiss()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(18), dp(16), dp(18), dp(16))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb(242, 18, 25, 36))
                setStroke(dp(1), Color.argb(55, 255, 255, 255))
            }
            isClickable = true
        }

        card.addView(TextView(context).apply {
            text = if (strings.isVi) "Với tay một chạm (Reachability)" else "One-Hand Reachability"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            paint.isFakeBoldText = true
        })
        card.addView(TextView(context).apply {
            text = if (strings.isVi)
                "Chọn cách thao tác nửa trên màn hình nhanh bằng 1 ngón cái:"
            else
                "Pick how to reach the top area with one thumb:"
            setTextColor(Color.argb(190, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            setPadding(0, dp(4), 0, dp(12))
        })

        fun actionRow(label: String, highlight: Boolean = false, onClick: () -> Unit): TextView {
            return TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                setTextColor(if (highlight) Color.rgb(10, 18, 28) else Color.WHITE)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                paint.isFakeBoldText = true
                setPadding(dp(14), dp(12), dp(14), dp(12))
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { bottomMargin = dp(8) }
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (highlight) accent else Color.argb(40, 255, 255, 255))
                }
                setOnClickListener {
                    dismiss()
                    onClick()
                }
            }
        }

        card.addView(actionRow(if (strings.isVi) "Bật chuột ảo (Virtual Touchpad)" else "Open Virtual Touchpad", true, onLaunchTouchpad))
        card.addView(actionRow(if (strings.isVi) "Kéo thanh Thông báo" else "Expand Notification Shade", false, onNotifications))
        card.addView(actionRow(if (strings.isVi) "Mở Cài đặt nhanh" else "Expand Quick Settings", false, onQuickSettings))
        card.addView(actionRow(if (strings.isVi) "Mở chế độ 1 tay của hệ thống" else "System One-Handed Mode", false) {
            HyperOsHelper.openOneHandedModeSettings(context)
        })

        backdrop.addView(card, FrameLayout.LayoutParams(
            dp(310), FrameLayout.LayoutParams.WRAP_CONTENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            bottomMargin = dp(48)
        })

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
        }
    }

    fun dismiss() {
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
