package com.edgeflow.oho.service.overlay

import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.ui.i18n.AppStrings

/**
 * One-hand Task Switcher overlay showing recently visited apps tracked by AccessibilityService.
 */
class TaskSwitcherOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val appCatalog: AppCatalog,
    private val onOpenRecents: () -> Unit,
    private val onPreviousApp: () -> Unit,
    private val onLaunchBankApp: ((String) -> Unit)? = null
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var rootView: FrameLayout? = null

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide, recentPackages: List<String>) {
        if (isShowing) dismiss() else show(config, side, recentPackages)
    }

    fun show(config: EdgeFlowConfig, side: EdgeSide, recentPackages: List<String>) {
        dismiss()
        val strings = AppStrings.resolve(config.language)
        val screen = ScreenMetricsHelper.read(context)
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
            setBackgroundColor(Color.argb(95, 0, 0, 0))
            isFocusableInTouchMode = true
            setOnClickListener { dismiss() }
        }

        val cardWidth = minOf((screen.widthPx * 0.78f).toInt(), dp(292))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(Color.argb(252, 16, 22, 32))
                setStroke(dp(1), Color.argb(58, 255, 255, 255))
            }
            elevation = dp(12).toFloat()
            isClickable = true
            alpha = 0.72f
            translationX = if (side == EdgeSide.LEFT) -dp(24).toFloat() else dp(24).toFloat()
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Task Switcher"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.argb(210, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(10), dp(2), dp(4), dp(2))
            setOnClickListener { dismiss() }
        }
        header.addView(title)
        header.addView(closeBtn)
        card.addView(header)

        // Quick action pills
        val pills = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10); bottomMargin = dp(8) }
        }
        pills.addView(pillButton(if (strings.isVi) "App trước" else "Last app", accent) {
            dismiss()
            onPreviousApp()
        })
        pills.addView(android.view.View(context).apply {
            layoutParams = LinearLayout.LayoutParams(dp(8), 1)
        })
        pills.addView(pillButton(if (strings.isVi) "Đa nhiệm" else "Recents", Color.argb(70, 255, 255, 255)) {
            dismiss()
            onOpenRecents()
        })
        card.addView(pills)

        val listContainer = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (recentPackages.isEmpty()) {
            listContainer.addView(TextView(context).apply {
                text = if (strings.isVi)
                    "Chưa ghi nhận app gần đây. Hãy chuyển vài app rồi thử lại."
                else
                    "No recent apps recorded yet. Switch between apps and try again."
                setTextColor(Color.argb(175, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
                setPadding(dp(6), dp(14), dp(6), dp(14))
            })
        } else {
            recentPackages.forEachIndexed { idx, pkg ->
                val row = LinearLayout(context).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(10), dp(8), dp(10), dp(8))
                    layoutParams = LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
                    ).apply { bottomMargin = dp(6) }
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(if (idx == 0) Color.argb(46, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.argb(24, 255, 255, 255))
                    }
                    setOnClickListener {
                        dismiss()
                        if (pkg in config.bankPackages && onLaunchBankApp != null) {
                            onLaunchBankApp.invoke(pkg)
                        } else {
                            appCatalog.launchApp(pkg)
                        }
                    }
                }
                val icon = ImageView(context).apply {
                    layoutParams = LinearLayout.LayoutParams(dp(34), dp(34))
                    appCatalog.getAppIcon(pkg)?.let { setImageDrawable(it) }
                }
                val texts = LinearLayout(context).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                        marginStart = dp(10)
                    }
                }
                texts.addView(TextView(context).apply {
                    text = appCatalog.getAppLabel(pkg)
                    setTextColor(Color.WHITE)
                    setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                })
                if (idx == 0) {
                    texts.addView(TextView(context).apply {
                        text = if (strings.isVi) "Đang mở / Gần nhất" else "Current / Latest"
                        setTextColor(accent)
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                    })
                }
                row.addView(icon)
                row.addView(texts)
                listContainer.addView(row)
            }
        }

        val scroll = ScrollView(context).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                minOf((screen.heightPx * 0.45f).toInt(), dp(320))
            )
            addView(listContainer)
        }
        card.addView(scroll)

        val cardLp = FrameLayout.LayoutParams(cardWidth, FrameLayout.LayoutParams.WRAP_CONTENT).apply {
            gravity = (if (side == EdgeSide.LEFT) Gravity.START else Gravity.END) or Gravity.CENTER_VERTICAL
            marginStart = dp(16)
            marginEnd = dp(16)
        }
        backdrop.addView(card, cardLp)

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
            card.animate().alpha(1f).translationX(0f).setDuration(170L).start()
        }
    }

    private fun pillButton(label: String, bgColor: Int, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            gravity = Gravity.CENTER
            setTextColor(if (Color.luminance(bgColor) > 0.5f) Color.rgb(10, 18, 28) else Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            paint.isFakeBoldText = true
            setPadding(dp(10), dp(8), dp(10), dp(8))
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            background = GradientDrawable().apply {
                cornerRadius = dp(14).toFloat()
                setColor(bgColor)
            }
            setOnClickListener { onClick() }
        }
    }

    fun dismiss() {
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
