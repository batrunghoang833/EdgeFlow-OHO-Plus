package com.edgeflow.oho.core.model

enum class EdgeSide { LEFT, RIGHT }

enum class HandleSlot { MAIN, TOP, BOTTOM }

enum class GestureDirection { STRAIGHT, UP, DOWN }

enum class SwipeLength { SHORT, LONG }

enum class GestureSlot(val direction: GestureDirection, val length: SwipeLength) {
    SHORT_STRAIGHT(GestureDirection.STRAIGHT, SwipeLength.SHORT),
    SHORT_UP(GestureDirection.UP, SwipeLength.SHORT),
    SHORT_DOWN(GestureDirection.DOWN, SwipeLength.SHORT),
    LONG_STRAIGHT(GestureDirection.STRAIGHT, SwipeLength.LONG),
    LONG_UP(GestureDirection.UP, SwipeLength.LONG),
    LONG_DOWN(GestureDirection.DOWN, SwipeLength.LONG);

    companion object {
        fun of(direction: GestureDirection, length: SwipeLength): GestureSlot = when (length) {
            SwipeLength.SHORT -> when (direction) {
                GestureDirection.STRAIGHT -> SHORT_STRAIGHT
                GestureDirection.UP -> SHORT_UP
                GestureDirection.DOWN -> SHORT_DOWN
            }
            SwipeLength.LONG -> when (direction) {
                GestureDirection.STRAIGHT -> LONG_STRAIGHT
                GestureDirection.UP -> LONG_UP
                GestureDirection.DOWN -> LONG_DOWN
            }
        }
    }
}

enum class ActionCategory {
    NAVIGATION, PANELS, SYSTEM, MEDIA, TOOLS, APPS
}

enum class ActionType(
    val category: ActionCategory,
    val safeOnLockScreen: Boolean = false
) {
    NONE(ActionCategory.NAVIGATION, true),

    // Navigation
    BACK(ActionCategory.NAVIGATION, true),
    HOME(ActionCategory.NAVIGATION, false),
    RECENTS(ActionCategory.NAVIGATION, false),
    PREVIOUS_APP(ActionCategory.NAVIGATION, false),
    BROWSER_FORWARD(ActionCategory.NAVIGATION, false),
    ALL_APPS(ActionCategory.NAVIGATION, false),
    SCROLL_TOP(ActionCategory.NAVIGATION, false),
    SCROLL_UP(ActionCategory.NAVIGATION, false),
    SCROLL_DOWN(ActionCategory.NAVIGATION, false),

    // Panels & Reachability
    NOTIFICATIONS(ActionCategory.PANELS, true),
    QUICK_SETTINGS(ActionCategory.PANELS, true),
    PULL_SCREEN_DOWN(ActionCategory.PANELS, false),
    POWER_MENU(ActionCategory.PANELS, true),

    // System
    LOCK_SCREEN(ActionCategory.SYSTEM, true),
    SCREENSHOT(ActionCategory.SYSTEM, true),
    SPLIT_SCREEN(ActionCategory.SYSTEM, false),
    FLASHLIGHT(ActionCategory.SYSTEM, true),
    TOGGLE_AUTO_ROTATE(ActionCategory.SYSTEM, true),
    TOGGLE_DND(ActionCategory.SYSTEM, true),
    ASSISTANT(ActionCategory.SYSTEM, false),
    WEB_SEARCH(ActionCategory.SYSTEM, false),
    TOGGLE_PAUSE(ActionCategory.SYSTEM, true),
    BANK_MODE(ActionCategory.SYSTEM, true),

    // Media & Volume
    VOLUME_PANEL(ActionCategory.MEDIA, true),
    VOLUME_UP(ActionCategory.MEDIA, true),
    VOLUME_DOWN(ActionCategory.MEDIA, true),
    TOGGLE_MUTE(ActionCategory.MEDIA, true),
    MEDIA_PLAY_PAUSE(ActionCategory.MEDIA, true),
    MEDIA_NEXT(ActionCategory.MEDIA, true),
    MEDIA_PREV(ActionCategory.MEDIA, true),

    // Power Tools (OHO+ signature overlays + Reddit wishlist)
    QUICK_TOOLS(ActionCategory.TOOLS, true),
    TASK_SWITCHER(ActionCategory.TOOLS, false),
    VIRTUAL_TOUCHPAD(ActionCategory.TOOLS, false),
    QUICK_LAUNCHER(ActionCategory.TOOLS, false),
    FLOATING_NAV(ActionCategory.TOOLS, false),
    PIE_MENU(ActionCategory.TOOLS, false),

    // Apps / Custom
    LAUNCH_APP(ActionCategory.APPS, false),
    OPEN_URL(ActionCategory.APPS, false)
}

data class GestureBinding(
    val action: ActionType = ActionType.NONE,
    val appPackage: String = "",
    val url: String = "",
    val customLabel: String = ""
)

data class HandleConfig(
    val id: String,
    val side: EdgeSide,
    val slot: HandleSlot,
    val enabled: Boolean,
    val widthDp: Float = 14f,
    val heightPercent: Float = 44f,
    val positionPercent: Float = 62f,
    val landscapeWidthDp: Float = 12f,
    val landscapeHeightPercent: Float = 40f,
    val landscapePositionPercent: Float = 55f,
    val colorArgb: Long = 0xFF387AFFL,
    val opacityPercent: Int = 35,
    val cornerRadiusDp: Float = 12f,
    val strokeEnabled: Boolean = false,
    val strokeColorArgb: Long = 0xFFFFFFFFL,
    val bindings: Map<GestureSlot, GestureBinding> = emptyMap()
) {
    fun bindingFor(slot: GestureSlot): GestureBinding = bindings[slot] ?: GestureBinding(ActionType.NONE)
}

enum class AnimationStyle { NONE, CURVED_LINE, ARROW, BUBBLE_ICON, MINIMAL_LINE }

enum class HapticStyle { OFF, LIGHT, MEDIUM, STRONG }

enum class KeyboardMode { ADJUST_ABOVE, HIDE, KEEP }

enum class LandscapeMode { ACTIVE_SEPARATE, SHRINK, DISABLE }

enum class LockScreenMode { ENABLED, SAFE_ONLY, DISABLED }

enum class ThemeMode { SYSTEM, DARK, LIGHT }

enum class AppLanguage { SYSTEM, VI, EN }

enum class QuickToolItem {
    WIFI_PANEL,
    BLUETOOTH_PANEL,
    MOBILE_DATA_PANEL,
    NFC_PANEL,
    FLASHLIGHT,
    AUTO_ROTATE,
    DND,
    SOUND_MODE,
    SCREENSHOT,
    LOCK_SCREEN,
    SPLIT_SCREEN,
    NOTIFICATIONS,
    QUICK_SETTINGS,
    POWER_MENU,
    VIRTUAL_TOUCHPAD,
    TASK_SWITCHER,
    QUICK_LAUNCHER,
    FLOATING_NAV,
    PIE_MENU,
    PAUSE_HANDLES,
    BANK_MODE
}

data class TouchpadConfig(
    val sensitivity: Float = 1.65f,
    val cursorSizeDp: Float = 24f,
    val cursorColorArgb: Long = 0xFF4FC3F7L,
    val padOpacityPercent: Int = 94,
    val padHeightDp: Float = 190f,
    val autoHideSeconds: Int = 20
)

data class QuickLauncherConfig(
    val apps: List<String> = emptyList(),
    val columns: Int = 4,
    val rows: Int = 2,
    val loopPages: Boolean = true,
    val closeOnLaunch: Boolean = true
)

data class PieMenuConfig(
    val items: List<GestureBinding> = EdgeFlowConfig.defaultPieItems(),
    val radiusDp: Float = 140f
)

data class FloatingNavConfig(
    val showLock: Boolean = true,
    val showPullDown: Boolean = true,
    val autoHideSeconds: Int = 0,
    val opacityPercent: Int = 90,
    val verticalPositionPercent: Float = 78f
)

data class EdgeFlowConfig(
    val schemaVersion: Int = CURRENT_SCHEMA_VERSION,
    val masterEnabled: Boolean = true,
    val paused: Boolean = false,
    val handles: List<HandleConfig> = defaultHandles(),
    // Gesture recognition physics
    val shortSwipeDistanceDp: Float = 36f,
    val longSwipeDistanceDp: Float = 96f,
    val longSwipeHoldMs: Long = 240L,
    val longSwipeTriggerOnHold: Boolean = false,
    val diagonalAngleDeg: Float = 30f,
    val cancelBackThresholdDp: Float = 18f,
    val verticalScrollPassthrough: Boolean = true,
    // Visual feedback
    val animationStyle: AnimationStyle = AnimationStyle.CURVED_LINE,
    val animationColorArgb: Long = 0xFF4FC3F7L,
    val animationIconColorArgb: Long = 0xFFFFFFFFL,
    val animationOutlineEnabled: Boolean = true,
    val animationSizePercent: Int = 100,
    val showActionHintLabel: Boolean = true,
    // Haptics
    val shortHaptic: HapticStyle = HapticStyle.LIGHT,
    val longHaptic: HapticStyle = HapticStyle.MEDIUM,
    val cancelHaptic: HapticStyle = HapticStyle.OFF,
    // Context rules
    val keyboardMode: KeyboardMode = KeyboardMode.ADJUST_ABOVE,
    val landscapeMode: LandscapeMode = LandscapeMode.ACTIVE_SEPARATE,
    val lockScreenMode: LockScreenMode = LockScreenMode.SAFE_ONLY,
    val excludedPackages: Set<String> = emptySet(),
    val bankPackages: Set<String> = defaultBankPackages(),
    val autoBankModeOnForeground: Boolean = true,
    val autoRestoreAfterBankExit: Boolean = true,
    val dimExcludedInsteadOfHide: Boolean = false,
    // Reliability & Preferences
    val keepAliveServiceEnabled: Boolean = true,
    val showDebugLogs: Boolean = false,
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    // Power Tools
    val quickToolItems: List<QuickToolItem> = defaultQuickTools(),
    val showBrightnessSliderInQuickTools: Boolean = true,
    val showVolumeSliderInQuickTools: Boolean = true,
    val showMediaControlsInQuickTools: Boolean = true,
    val quickToolsLandscapeColumns: Int = 6,
    val touchpad: TouchpadConfig = TouchpadConfig(),
    val quickLauncher: QuickLauncherConfig = QuickLauncherConfig(),
    val pieMenu: PieMenuConfig = PieMenuConfig(),
    val floatingNav: FloatingNavConfig = FloatingNavConfig()
) {
    fun handleById(id: String): HandleConfig? = handles.find { it.id == id }

    companion object {
        const val CURRENT_SCHEMA_VERSION = 3

        fun defaultBankPackages(): Set<String> = setOf(
            "com.vnid",
            "vn.gov.vneid",
            "com.mbmobile",
            "com.mbbank.biz",
            "com.VCB",
            "vn.com.techcombank.bb.app",
            "com.vnpay.bidv",
            "com.vietinbank.ipay",
            "com.vnpay.Agribank3g",
            "com.agribank.agribankplus",
            "com.mservice.momotransfer",
            "com.tpb.mb.gprsandroid",
            "com.acb.acbmobile",
            "com.vpbank.vpbankonline",
            "com.sacombank.ewallet",
            "xyz.be.cake",
            "vn.com.msb.smartbanking",
            "com.vib.myvib2",
            "com.vnpay.hdbank",
            "vn.shb.mbanking",
            "vn.com.lpb.lienviet24h",
            "vn.com.vng.zalopay",
            "com.bplus.vtpay",
            "com.etax.icanhan"
        )

        fun defaultHandles(): List<HandleConfig> {
            val defaultBindings = mapOf(
                GestureSlot.SHORT_STRAIGHT to GestureBinding(ActionType.BACK),
                GestureSlot.SHORT_UP to GestureBinding(ActionType.RECENTS),
                GestureSlot.SHORT_DOWN to GestureBinding(ActionType.HOME),
                GestureSlot.LONG_STRAIGHT to GestureBinding(ActionType.PREVIOUS_APP),
                GestureSlot.LONG_UP to GestureBinding(ActionType.QUICK_TOOLS),
                GestureSlot.LONG_DOWN to GestureBinding(ActionType.NOTIFICATIONS)
            )
            val rightBindings = mapOf(
                GestureSlot.SHORT_STRAIGHT to GestureBinding(ActionType.BACK),
                GestureSlot.SHORT_UP to GestureBinding(ActionType.RECENTS),
                GestureSlot.SHORT_DOWN to GestureBinding(ActionType.HOME),
                GestureSlot.LONG_STRAIGHT to GestureBinding(ActionType.VIRTUAL_TOUCHPAD),
                GestureSlot.LONG_UP to GestureBinding(ActionType.QUICK_LAUNCHER),
                GestureSlot.LONG_DOWN to GestureBinding(ActionType.TASK_SWITCHER)
            )
            val topBindings = mapOf(
                GestureSlot.SHORT_STRAIGHT to GestureBinding(ActionType.NOTIFICATIONS),
                GestureSlot.SHORT_UP to GestureBinding(ActionType.QUICK_SETTINGS),
                GestureSlot.SHORT_DOWN to GestureBinding(ActionType.PULL_SCREEN_DOWN),
                GestureSlot.LONG_STRAIGHT to GestureBinding(ActionType.SCREENSHOT),
                GestureSlot.LONG_UP to GestureBinding(ActionType.FLASHLIGHT),
                GestureSlot.LONG_DOWN to GestureBinding(ActionType.SPLIT_SCREEN)
            )
            val bottomBindings = mapOf(
                GestureSlot.SHORT_STRAIGHT to GestureBinding(ActionType.PIE_MENU),
                GestureSlot.SHORT_UP to GestureBinding(ActionType.VOLUME_PANEL),
                GestureSlot.SHORT_DOWN to GestureBinding(ActionType.LOCK_SCREEN),
                GestureSlot.LONG_STRAIGHT to GestureBinding(ActionType.FLOATING_NAV),
                GestureSlot.LONG_UP to GestureBinding(ActionType.MEDIA_PLAY_PAUSE),
                GestureSlot.LONG_DOWN to GestureBinding(ActionType.TOGGLE_MUTE)
            )
            return listOf(
                HandleConfig(
                    id = "left_main",
                    side = EdgeSide.LEFT,
                    slot = HandleSlot.MAIN,
                    enabled = true,
                    widthDp = 15f,
                    heightPercent = 40f,
                    positionPercent = 66f,
                    colorArgb = 0xFF4FC3F7L,
                    opacityPercent = 32,
                    bindings = defaultBindings
                ),
                HandleConfig(
                    id = "right_main",
                    side = EdgeSide.RIGHT,
                    slot = HandleSlot.MAIN,
                    enabled = true,
                    widthDp = 15f,
                    heightPercent = 40f,
                    positionPercent = 66f,
                    colorArgb = 0xFF4FC3F7L,
                    opacityPercent = 32,
                    bindings = rightBindings
                ),
                HandleConfig(
                    id = "left_top",
                    side = EdgeSide.LEFT,
                    slot = HandleSlot.TOP,
                    enabled = false,
                    widthDp = 13f,
                    heightPercent = 24f,
                    positionPercent = 24f,
                    colorArgb = 0xFF81C784L,
                    opacityPercent = 28,
                    bindings = topBindings
                ),
                HandleConfig(
                    id = "right_top",
                    side = EdgeSide.RIGHT,
                    slot = HandleSlot.TOP,
                    enabled = false,
                    widthDp = 13f,
                    heightPercent = 24f,
                    positionPercent = 24f,
                    colorArgb = 0xFF81C784L,
                    opacityPercent = 28,
                    bindings = topBindings
                ),
                HandleConfig(
                    id = "left_bottom",
                    side = EdgeSide.LEFT,
                    slot = HandleSlot.BOTTOM,
                    enabled = false,
                    widthDp = 13f,
                    heightPercent = 18f,
                    positionPercent = 91f,
                    colorArgb = 0xFFFFB74DL,
                    opacityPercent = 28,
                    bindings = bottomBindings
                ),
                HandleConfig(
                    id = "right_bottom",
                    side = EdgeSide.RIGHT,
                    slot = HandleSlot.BOTTOM,
                    enabled = false,
                    widthDp = 13f,
                    heightPercent = 18f,
                    positionPercent = 91f,
                    colorArgb = 0xFFFFB74DL,
                    opacityPercent = 28,
                    bindings = bottomBindings
                )
            )
        }

        fun defaultQuickTools(): List<QuickToolItem> = listOf(
            QuickToolItem.WIFI_PANEL,
            QuickToolItem.MOBILE_DATA_PANEL,
            QuickToolItem.SOUND_MODE,
            QuickToolItem.BLUETOOTH_PANEL,
            QuickToolItem.AUTO_ROTATE,
            QuickToolItem.FLASHLIGHT,
            QuickToolItem.SCREENSHOT,
            QuickToolItem.BANK_MODE,
            QuickToolItem.LOCK_SCREEN,
            QuickToolItem.NFC_PANEL,
            QuickToolItem.POWER_MENU,
            QuickToolItem.VIRTUAL_TOUCHPAD
        )

        fun defaultPieItems(): List<GestureBinding> = listOf(
            GestureBinding(ActionType.BACK),
            GestureBinding(ActionType.HOME),
            GestureBinding(ActionType.RECENTS),
            GestureBinding(ActionType.QUICK_TOOLS),
            GestureBinding(ActionType.VIRTUAL_TOUCHPAD),
            GestureBinding(ActionType.FLASHLIGHT),
            GestureBinding(ActionType.SCREENSHOT),
            GestureBinding(ActionType.LOCK_SCREEN)
        )
    }
}
