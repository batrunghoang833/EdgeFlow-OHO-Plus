package com.edgeflow.oho.service.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Build
import android.provider.Settings
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.edgeflow.oho.core.compat.ActionIconDrawer
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SafeWindowManager
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.QuickToolItem
import com.edgeflow.oho.ui.i18n.AppStrings

/**
 * Samsung OHO+-style thumb-reachable Quick Tools panel.
 * Features live Brightness slider, Volume slider, Media controls, and customizable utility toggles.
 */
class QuickToolsOverlay(
    private val context: Context,
    private val wm: WindowManager,
    private val isTorchOn: () -> Boolean,
    private val onToolAction: (QuickToolItem) -> Unit,
    private val onMediaAction: (ActionType) -> Unit
) {
    private val density = context.resources.displayMetrics.density.coerceAtLeast(1f)
    private var rootView: FrameLayout? = null

    val isShowing: Boolean get() = rootView?.isAttachedToWindow == true

    fun toggle(config: EdgeFlowConfig, side: EdgeSide) {
        if (isShowing) dismiss() else show(config, side)
    }

    @SuppressLint("ClickableViewAccessibility")
    fun show(config: EdgeFlowConfig, side: EdgeSide) {
        dismiss()
        val strings = AppStrings.resolve(config.language)
        val screen = ScreenMetricsHelper.read(context)
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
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

        val cardWidth = minOf((screen.widthPx * 0.84f).toInt(), dp(328))
        val card = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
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

        // Header
        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Quick Tools"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            paint.isFakeBoldText = true
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "✕"
            setTextColor(Color.argb(210, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            setPadding(dp(10), dp(4), dp(6), dp(4))
            setOnClickListener { dismiss() }
        }
        header.addView(title)
        header.addView(closeBtn)
        card.addView(header)

        // Brightness slider
        if (config.showBrightnessSliderInQuickTools) {
            val currentBright = try {
                Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS, 128)
            } catch (_: Throwable) { 128 }
            val canWrite = PermissionChecker.canWriteSettings(context)
            card.addView(makeSliderRow(
                label = if (strings.isVi) "Độ sáng" else "Brightness",
                hint = if (canWrite) null else (if (strings.isVi) "Cấp quyền" else "Grant"),
                max = 255,
                progress = currentBright.coerceIn(1, 255),
                accent = accent,
                onBadgeClick = {
                    dismiss()
                    HyperOsHelper.openWriteSettings(context)
                }
            ) { value ->
                if (PermissionChecker.canWriteSettings(context)) {
                    try {
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS_MODE,
                            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
                        )
                        Settings.System.putInt(
                            context.contentResolver,
                            Settings.System.SCREEN_BRIGHTNESS,
                            value.coerceIn(1, 255)
                        )
                    } catch (_: Throwable) { }
                }
            })
        }

        // Volume slider
        if (config.showVolumeSliderInQuickTools) {
            val maxVol = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val curVol = audio.getStreamVolume(AudioManager.STREAM_MUSIC).coerceIn(0, maxVol)
            card.addView(makeSliderRow(
                label = if (strings.isVi) "Âm lượng" else "Volume",
                hint = null,
                max = maxVol,
                progress = curVol,
                accent = accent,
                onBadgeClick = null
            ) { value ->
                try {
                    audio.setStreamVolume(AudioManager.STREAM_MUSIC, value.coerceIn(0, maxVol), 0)
                } catch (_: Throwable) { }
            })
        }

        // Media controls bar
        if (config.showMediaControlsInQuickTools) {
            val mediaRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, dp(44)
                ).apply { topMargin = dp(8) }
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(Color.argb(40, 255, 255, 255))
                }
            }
            for (act in listOf(ActionType.MEDIA_PREV, ActionType.MEDIA_PLAY_PAUSE, ActionType.MEDIA_NEXT)) {
                val iconView = MiniActionIconView(context, act, Color.WHITE).apply {
                    layoutParams = LinearLayout.LayoutParams(0, dp(40), 1f)
                    setOnClickListener { onMediaAction(act) }
                }
                mediaRow.addView(iconView)
            }
            card.addView(mediaRow)
        }

        // Quick Tools toggle grid (4 columns)
        val grid = GridLayout(context).apply {
            columnCount = 4
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(12) }
        }

        val items = config.quickToolItems
        for (item in items) {
            val tileActive = isItemActive(item, audio, config)
            val tile = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER
                setPadding(dp(4), dp(8), dp(4), dp(8))
                background = GradientDrawable().apply {
                    cornerRadius = dp(16).toFloat()
                    setColor(if (tileActive) Color.argb(210, Color.red(accent), Color.green(accent), Color.blue(accent)) else Color.argb(34, 255, 255, 255))
                }
                layoutParams = GridLayout.LayoutParams().apply {
                    width = 0
                    height = dp(64)
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(3), dp(3), dp(3), dp(3))
                }
                setOnClickListener {
                    val shouldDismiss = item in DISMISS_ON_CLICK
                    if (shouldDismiss) dismiss()
                    onToolAction(item)
                    if (!shouldDismiss && isShowing) {
                        // Refresh toggle visual immediately
                        val nowActive = isItemActive(item, audio, config)
                        (background as? GradientDrawable)?.setColor(
                            if (nowActive) Color.argb(210, Color.red(accent), Color.green(accent), Color.blue(accent))
                            else Color.argb(34, 255, 255, 255)
                        )
                    }
                }
            }
            val icon = QuickToolBadgeIconView(
                context,
                item,
                if (tileActive) Color.rgb(10, 18, 28) else Color.WHITE
            ).apply {
                layoutParams = LinearLayout.LayoutParams(dp(24), dp(24))
            }
            val lbl = TextView(context).apply {
                text = strings.quickToolLabel(item)
                setTextColor(if (tileActive) Color.rgb(10, 18, 28) else Color.argb(225, 255, 255, 255))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
                maxLines = 1
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply { topMargin = dp(4) }
            }
            tile.addView(icon)
            tile.addView(lbl)
            grid.addView(tile)
        }
        card.addView(grid)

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
            card.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(115L).start()
        }
    }

    fun dismiss() {
        val v = rootView ?: return
        rootView = null
        SafeWindowManager.removeView(wm, v)
    }

    private fun makeSliderRow(
        label: String,
        hint: String?,
        max: Int,
        progress: Int,
        accent: Int,
        onBadgeClick: (() -> Unit)?,
        onChanged: (Int) -> Unit
    ): LinearLayout {
        val col = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { topMargin = dp(10) }
        }
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val lbl = TextView(context).apply {
            text = label
            setTextColor(Color.argb(200, 255, 255, 255))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        row.addView(lbl)
        if (hint != null) {
            val badge = TextView(context).apply {
                text = hint
                setTextColor(accent)
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setOnClickListener { onBadgeClick?.invoke() }
            }
            row.addView(badge)
        }
        val seek = SeekBar(context).apply {
            this.max = max
            this.progress = progress
            thumb?.setTint(accent)
            progressDrawable?.setTint(accent)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, value: Int, fromUser: Boolean) {
                    if (fromUser) onChanged(value)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) = Unit
            })
        }
        col.addView(row)
        col.addView(seek)
        return col
    }

    private fun isItemActive(item: QuickToolItem, audio: AudioManager, config: EdgeFlowConfig): Boolean {
        return when (item) {
            QuickToolItem.FLASHLIGHT -> isTorchOn()
            QuickToolItem.AUTO_ROTATE -> try {
                Settings.System.getInt(context.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1
            } catch (_: Throwable) { false }
            QuickToolItem.DND -> try {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
                nm.currentInterruptionFilter != android.app.NotificationManager.INTERRUPTION_FILTER_ALL
            } catch (_: Throwable) { false }
            QuickToolItem.SOUND_MODE -> audio.ringerMode == AudioManager.RINGER_MODE_NORMAL
            QuickToolItem.PAUSE_HANDLES -> config.paused
            else -> false
        }
    }

    private fun dp(value: Int): Int = (value * density).toInt()

    companion object {
        private val DISMISS_ON_CLICK = setOf(
            QuickToolItem.WIFI_PANEL,
            QuickToolItem.BLUETOOTH_PANEL,
            QuickToolItem.MOBILE_DATA_PANEL,
            QuickToolItem.SCREENSHOT,
            QuickToolItem.LOCK_SCREEN,
            QuickToolItem.SPLIT_SCREEN,
            QuickToolItem.NOTIFICATIONS,
            QuickToolItem.QUICK_SETTINGS,
            QuickToolItem.POWER_MENU,
            QuickToolItem.VIRTUAL_TOUCHPAD,
            QuickToolItem.TASK_SWITCHER,
            QuickToolItem.QUICK_LAUNCHER,
            QuickToolItem.FLOATING_NAV,
            QuickToolItem.PIE_MENU,
            QuickToolItem.PAUSE_HANDLES
        )
    }
}

@SuppressLint("ViewConstructor")
internal class MiniActionIconView(
    context: Context,
    private val action: ActionType,
    private val tint: Int
) : View(context) {
    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val r = minOf(width, height) * 0.44f
        ActionIconDrawer.draw(canvas, action, width / 2f, height / 2f, r, tint)
    }
}

@SuppressLint("ViewConstructor")
private class QuickToolBadgeIconView(
    context: Context,
    private val item: QuickToolItem,
    private val tint: Int
) : View(context) {
    private val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = android.graphics.Paint.Style.STROKE
        strokeCap = android.graphics.Paint.Cap.ROUND
        strokeJoin = android.graphics.Paint.Join.ROUND
    }
    private val fillPaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply {
        color = tint
        style = android.graphics.Paint.Style.FILL
    }
    private val path = android.graphics.Path()
    private val oval = android.graphics.RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val r = minOf(width, height) * 0.42f
        paint.strokeWidth = (r * 0.18f).coerceAtLeast(2.2f)
        when (item) {
            QuickToolItem.WIFI_PANEL -> {
                for (scale in floatArrayOf(0.88f, 0.56f)) {
                    val rr = r * scale
                    oval.set(cx - rr, cy - rr * 0.65f, cx + rr, cy + rr * 1.35f)
                    canvas.drawArc(oval, -140f, 100f, false, paint)
                }
                canvas.drawCircle(cx, cy + r * 0.5f, r * 0.14f, fillPaint)
            }
            QuickToolItem.BLUETOOTH_PANEL -> {
                path.reset()
                path.moveTo(cx - r * 0.38f, cy - r * 0.32f)
                path.lineTo(cx + r * 0.38f, cy + r * 0.32f)
                path.lineTo(cx, cy + r * 0.72f)
                path.lineTo(cx, cy - r * 0.72f)
                path.lineTo(cx + r * 0.38f, cy - r * 0.32f)
                path.lineTo(cx - r * 0.38f, cy + r * 0.32f)
                canvas.drawPath(path, paint)
            }
            QuickToolItem.MOBILE_DATA_PANEL -> {
                for (i in 0..3) {
                    val bx = cx - r * 0.55f + i * r * 0.36f
                    val top = cy + r * (0.3f - i * 0.3f)
                    canvas.drawLine(bx, cy + r * 0.62f, bx, top, paint)
                }
            }
            else -> {
                val mapped = when (item) {
                    QuickToolItem.FLASHLIGHT -> ActionType.FLASHLIGHT
                    QuickToolItem.AUTO_ROTATE -> ActionType.TOGGLE_AUTO_ROTATE
                    QuickToolItem.DND -> ActionType.TOGGLE_DND
                    QuickToolItem.SOUND_MODE -> ActionType.VOLUME_PANEL
                    QuickToolItem.SCREENSHOT -> ActionType.SCREENSHOT
                    QuickToolItem.LOCK_SCREEN -> ActionType.LOCK_SCREEN
                    QuickToolItem.SPLIT_SCREEN -> ActionType.SPLIT_SCREEN
                    QuickToolItem.NOTIFICATIONS -> ActionType.NOTIFICATIONS
                    QuickToolItem.QUICK_SETTINGS -> ActionType.QUICK_SETTINGS
                    QuickToolItem.POWER_MENU -> ActionType.POWER_MENU
                    QuickToolItem.VIRTUAL_TOUCHPAD -> ActionType.VIRTUAL_TOUCHPAD
                    QuickToolItem.TASK_SWITCHER -> ActionType.TASK_SWITCHER
                    QuickToolItem.QUICK_LAUNCHER -> ActionType.QUICK_LAUNCHER
                    QuickToolItem.FLOATING_NAV -> ActionType.FLOATING_NAV
                    QuickToolItem.PIE_MENU -> ActionType.PIE_MENU
                    QuickToolItem.PAUSE_HANDLES -> ActionType.TOGGLE_PAUSE
                    else -> ActionType.QUICK_SETTINGS
                }
                ActionIconDrawer.draw(canvas, mapped, cx, cy, r, tint)
            }
        }
    }
}
