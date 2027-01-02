package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.ui.i18n.AppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Multi-page floating Quick Launcher with page cycling/looping (matching latest Samsung OHO+).
 */
class QuickLauncherOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val appCatalog: AppCatalog,
    private val scope: CoroutineScope,
    private val onLaunchBankApp: ((String) -> Unit)? = null
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var rootView: FrameLayout? = null
    private var loadJob: Job? = null
    private var currentPage = 0

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide) {
        if (isShowing) dismiss() else show(config, side)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig, side: EdgeSide) {
        dismiss()
        currentPage = 0
        val strings = AppStrings.resolve(config.language)
        val screen = ScreenMetricsHelper.read(context)
        val ql = config.quickLauncher
        val accent = config.animationColorArgb.toInt()
        val pageSize = (ql.columns * ql.rows).coerceAtLeast(4)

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

        val cardWidth = minOf((screen.widthPx * (if (screen.isLandscape) 0.62f else 0.86f)).toInt(), dp(356))
        val isLandscape = screen.isLandscape
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14), dp(14), dp(14), dp(12))
            background = GradientDrawable().apply {
                cornerRadius = dp(26).toFloat()
                setColor(Color.argb(252, 16, 22, 32))
                setStroke(dp(1), Color.argb(58, 255, 255, 255))
            }
            elevation = dp(12).toFloat()
            isClickable = true
            alpha = 0.72f
            scaleX = 0.94f
            scaleY = 0.94f
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Quick Launcher"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val prevBtn = TextView(context).apply {
            text = "‹"
            setTextColor(Color.argb(220, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(dp(10), 0, dp(10), 0)
        }
        val nextBtn = TextView(context).apply {
            text = "›"
            setTextColor(Color.argb(220, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            setPadding(dp(10), 0, dp(10), 0)
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.argb(210, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(8), dp(2), dp(4), dp(2))
            setOnClickListener { dismiss() }
        }
        header.addView(title)
        header.addView(prevBtn)
        header.addView(nextBtn)
        header.addView(closeBtn)
        card.addView(header)

        var swipeCallback: ((Int) -> Unit)? = null
        var swipeDownX = 0f
        var swipeDownY = 0f
        val gridContainer = object : FrameLayout(context) {
            override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        swipeDownX = ev.rawX
                        swipeDownY = ev.rawY
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = ev.rawX - swipeDownX
                        val dy = ev.rawY - swipeDownY
                        if (abs(dx) > dp(28) && abs(dx) > abs(dy) * 1.4f) {
                            return true
                        }
                    }
                }
                return super.onInterceptTouchEvent(ev)
            }

            @SuppressLint("ClickableViewAccessibility")
            override fun onTouchEvent(ev: MotionEvent): Boolean {
                if (ev.actionMasked == MotionEvent.ACTION_UP) {
                    val dx = ev.rawX - swipeDownX
                    if (abs(dx) > dp(36)) {
                        swipeCallback?.invoke(if (dx < 0) 1 else -1)
                        return true
                    }
                }
                return true
            }
        }.apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(if (isLandscape) 6 else 10) }
        }
        val grid = GridLayout(context).apply {
            columnCount = ql.columns
            layoutParams = FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT
            )
        }
        if (isLandscape) {
            val maxGridH = (screen.heightPx * 0.58f).toInt().coerceAtLeast(dp(120))
            val scroll = android.widget.ScrollView(context).apply {
                isVerticalScrollBarEnabled = false
                layoutParams = FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT
                )
                addView(grid)
            }
            gridContainer.layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                minOf(maxGridH, dp(ql.rows * 68))
            ).apply { topMargin = dp(6) }
            gridContainer.addView(scroll)
        } else {
            gridContainer.addView(grid)
        }
        val dotsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(20)
            ).apply { topMargin = dp(8) }
        }
        val statusText = TextView(context).apply {
            text = if (strings.isVi) "Đang tải ứng dụng..." else "Loading apps..."
            setTextColor(Color.argb(180, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
            gravity = Gravity.CENTER
            setPadding(0, dp(20), 0, dp(20))
        }
        card.addView(statusText)
        card.addView(gridContainer)
        card.addView(dotsRow)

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

        if (!SafeWindowManager.addView(wm, backdrop, lp)) return
        rootView = backdrop
        backdrop.requestFocus()
        card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(155L).start()

        loadJob = scope.launch(Dispatchers.Main) {
            val allApps = appCatalog.getLaunchableApps()
            val chosenPkgs = if (ql.apps.isNotEmpty()) {
                ql.apps.filter { pkg -> allApps.any { it.packageName == pkg } }
            } else {
                allApps.take(pageSize * 2).map { it.packageName }
            }

            if (rootView !== backdrop) return@launch
            if (chosenPkgs.isEmpty()) {
                statusText.text = if (strings.isVi) "Chưa có ứng dụng nào." else "No apps available."
                return@launch
            }
            statusText.visibility = android.view.View.GONE

            val totalPages = ((chosenPkgs.size + pageSize - 1) / pageSize).coerceAtLeast(1)

            fun renderPage(pageIdx: Int) {
                currentPage = pageIdx
                grid.removeAllViews()
                dotsRow.removeAllViews()

                val start = pageIdx * pageSize
                val end = minOf(start + pageSize, chosenPkgs.size)
                for (i in start until end) {
                    val pkg = chosenPkgs[i]
                    val item = LinearLayout(context).apply {
                        orientation = LinearLayout.VERTICAL
                        gravity = Gravity.CENTER
                        setPadding(dp(4), dp(if (isLandscape) 5 else 8), dp(4), dp(if (isLandscape) 5 else 8))
                        layoutParams = GridLayout.LayoutParams().apply {
                            width = 0
                            height = dp(if (isLandscape) 66 else 82)
                            columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                            setMargins(dp(2), dp(2), dp(2), dp(2))
                        }
                        background = GradientDrawable().apply {
                            cornerRadius = dp(16).toFloat()
                            setColor(Color.argb(26, 255, 255, 255))
                        }
                        setOnClickListener {
                            if (pkg in config.bankPackages && onLaunchBankApp != null) {
                                dismiss()
                                onLaunchBankApp.invoke(pkg)
                            } else {
                                appCatalog.launchApp(pkg)
                                if (ql.closeOnLaunch) dismiss()
                            }
                        }
                    }
                    val icon = ImageView(context).apply {
                        val iconSz = dp(if (isLandscape) 34 else 42)
                        layoutParams = LinearLayout.LayoutParams(iconSz, iconSz)
                        appCatalog.getAppIcon(pkg)?.let { setImageDrawable(it) }
                    }
                    val label = TextView(context).apply {
                        text = appCatalog.getAppLabel(pkg)
                        setTextColor(Color.argb(235, 255, 255, 255))
                        setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                        maxLines = 1
                        ellipsize = TextUtils.TruncateAt.END
                        gravity = Gravity.CENTER
                        layoutParams = LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                        ).apply { topMargin = dp(4) }
                    }
                    item.addView(icon)
                    item.addView(label)
                    grid.addView(item)
                }

                // Fill incomplete final row cells to keep even column widths
                val countOnPage = end - start
                val rem = countOnPage % ql.columns
                if (rem != 0) {
                    for (k in 0 until (ql.columns - rem)) {
                        val spacer = android.view.View(context).apply {
                            layoutParams = GridLayout.LayoutParams().apply {
                                width = 0
                                height = dp(1)
                                columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                            }
                        }
                        grid.addView(spacer)
                    }
                }

                if (totalPages > 1) {
                    for (p in 0 until totalPages) {
                        val dot = android.view.View(context).apply {
                            val active = p == pageIdx
                            layoutParams = LinearLayout.LayoutParams(
                                dp(if (active) 18 else 7), dp(7)
                            ).apply { setMargins(dp(4), 0, dp(4), 0) }
                            background = GradientDrawable().apply {
                                cornerRadius = dp(4).toFloat()
                                setColor(if (active) accent else Color.argb(90, 255, 255, 255))
                            }
                            setOnClickListener { renderPage(p) }
                        }
                        dotsRow.addView(dot)
                    }
                }

                prevBtn.visibility = if (totalPages > 1) android.view.View.VISIBLE else android.view.View.INVISIBLE
                nextBtn.visibility = if (totalPages > 1) android.view.View.VISIBLE else android.view.View.INVISIBLE
            }

            fun movePage(delta: Int) {
                if (totalPages <= 1) return
                val next = if (ql.loopPages) {
                    (currentPage + delta + totalPages) % totalPages
                } else {
                    (currentPage + delta).coerceIn(0, totalPages - 1)
                }
                if (next != currentPage) {
                    grid.alpha = 0.25f
                    renderPage(next)
                    grid.animate().alpha(1f).setDuration(140L).start()
                }
            }

            prevBtn.setOnClickListener { movePage(-1) }
            nextBtn.setOnClickListener { movePage(1) }
            swipeCallback = { delta -> movePage(delta) }

            renderPage(0)
        }
    }

    fun dismiss() {
        loadJob?.cancel()
        loadJob = null
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun dp(value: Int): Int = (value * density).toInt()
}
