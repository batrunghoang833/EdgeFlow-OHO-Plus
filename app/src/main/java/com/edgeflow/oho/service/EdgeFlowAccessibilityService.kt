package com.edgeflow.oho.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.Configuration
import android.graphics.Path
import android.graphics.Rect
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.display.DisplayManager
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.service.quicksettings.TileService
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import com.edgeflow.oho.core.gesture.ContextRuleEvaluator
import com.edgeflow.oho.core.gesture.ContextSnapshot
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureBinding
import com.edgeflow.oho.core.model.GestureSlot
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.KeyboardMode
import com.edgeflow.oho.core.model.QuickToolItem
import com.edgeflow.oho.service.overlay.FloatingNavOverlay
import com.edgeflow.oho.service.overlay.HandleGestureListener
import com.edgeflow.oho.service.overlay.HandleOverlayManager
import com.edgeflow.oho.service.overlay.QuickLauncherOverlay
import com.edgeflow.oho.service.overlay.QuickToolsOverlay
import com.edgeflow.oho.service.overlay.RadialPieOverlay
import com.edgeflow.oho.service.overlay.ReachabilityGuideOverlay
import com.edgeflow.oho.service.overlay.TaskSwitcherOverlay
import com.edgeflow.oho.service.overlay.VirtualTouchpadOverlay
import com.edgeflow.oho.ui.i18n.AppStrings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * Core AccessibilityService driving EdgeFlow OHO+.
 * Designed to stay tiny in memory when MainActivity is closed (pure View overlays, zero Compose runtime).
 */
class EdgeFlowAccessibilityService : AccessibilityService(), HandleGestureListener {

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private lateinit var wm: WindowManager
    private lateinit var app: EdgeFlowApp
    private lateinit var handleManager: HandleOverlayManager
    private lateinit var quickToolsOverlay: QuickToolsOverlay
    private lateinit var quickLauncherOverlay: QuickLauncherOverlay
    private lateinit var taskSwitcherOverlay: TaskSwitcherOverlay
    private lateinit var touchpadOverlay: VirtualTouchpadOverlay
    private lateinit var floatingNavOverlay: FloatingNavOverlay
    private lateinit var radialPieOverlay: RadialPieOverlay
    private lateinit var reachabilityOverlay: ReachabilityGuideOverlay
    private lateinit var controlCenterAutomator: ControlCenterToggleAutomator

    private var cameraManager: CameraManager? = null
    private var displayManager: DisplayManager? = null
    private var torchCameraId: String? = null
    @Volatile private var torchEnabled = false

    private var currentConfig: EdgeFlowConfig = EdgeFlowConfig()
    private var currentContext = ContextSnapshot()
    private var lastAnchorY = 800f
    private var lastQuickToolsSide: EdgeSide = EdgeSide.RIGHT
    private var lastRealAppPackage: String = ""
    private var currentRealAppPackage: String = ""
    private var bypassAutoBankUntilExitPkg: String = ""
    private var lastDisplayRotation: Int = -1

    private val displayListener = object : DisplayManager.DisplayListener {
        override fun onDisplayAdded(displayId: Int) = Unit
        override fun onDisplayRemoved(displayId: Int) = Unit
        override fun onDisplayChanged(displayId: Int) {
            if (displayId != android.view.Display.DEFAULT_DISPLAY) return
            val rot = displayManager?.getDisplay(displayId)?.rotation ?: return
            if (rot != lastDisplayRotation) {
                lastDisplayRotation = rot
                handleOrientationTransition()
            }
        }
    }

    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (cameraId == torchCameraId) torchEnabled = enabled
        }
    }

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF, Intent.ACTION_USER_PRESENT, Intent.ACTION_SCREEN_ON -> {
                    refreshContextSnapshot()
                }
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        instance = this
        isRunning = true

        app = EdgeFlowApp.from(this)
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        initTorch()
        initOverlays()
        registerScreenReceiver()
        registerDisplayListener()

        currentConfig = app.repository.config.value
        refreshContextSnapshot()
        mainHandler.postDelayed({
            if (isRunning && instance === this) {
                refreshContextSnapshot()
            }
        }, 350L)
        app.repository.log("Service", "Connected on ${HyperOsHelper.deviceSummary}")

        // Sync keep-alive service (also clears any active bank-watch state)
        KeepAliveService.stopBankWatch(this)
        KeepAliveService.sync(this, currentConfig)

        serviceScope.launch {
            app.repository.config.collectLatest { cfg ->
                val prevKeepAlive = currentConfig.keepAliveServiceEnabled
                val prevPaused = currentConfig.paused
                val prevKb = currentConfig.keyboardMode
                currentConfig = cfg
                if (prevKb != cfg.keyboardMode) {
                    applyOptimalEventMask(cfg)
                }
                handleManager.apply(cfg, currentContext)
                if (prevKeepAlive != cfg.keepAliveServiceEnabled || prevPaused != cfg.paused) {
                    KeepAliveService.sync(this@EdgeFlowAccessibilityService, cfg)
                    requestTileRefresh()
                }
            }
        }
        applyOptimalEventMask(currentConfig)
    }

    private fun applyOptimalEventMask(cfg: EdgeFlowConfig) {
        try {
            val info = serviceInfo ?: return
            val wantWindows = cfg.keyboardMode != KeyboardMode.KEEP
            val mask = if (wantWindows) {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED or AccessibilityEvent.TYPE_WINDOWS_CHANGED
            } else {
                AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
            }
            if (info.eventTypes != mask) {
                info.eventTypes = mask
                serviceInfo = info
            }
        } catch (_: Throwable) { }
    }

    private fun initTorch() {
        try {
            val cm = getSystemService(Context.CAMERA_SERVICE) as? CameraManager ?: return
            cameraManager = cm
            torchCameraId = cm.cameraIdList.firstOrNull { id ->
                val c = cm.getCameraCharacteristics(id)
                c.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    c.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            }
            cm.registerTorchCallback(torchCallback, mainHandler)
        } catch (_: Throwable) { }
    }

    private fun initOverlays() {
        handleManager = HandleOverlayManager(this, wm, this)
        quickToolsOverlay = QuickToolsOverlay(
            context = this,
            wm = wm,
            isTorchOn = { torchEnabled },
            onToolAction = { item, longPress -> handleQuickToolItem(item, longPress) },
            onMediaAction = { act -> executeAction(GestureBinding(act), EdgeSide.RIGHT) }
        )
        quickLauncherOverlay = QuickLauncherOverlay(
            context = this,
            wm = wm,
            appCatalog = app.appCatalog,
            scope = serviceScope,
            onLaunchBankApp = { pkg -> enterBankMode(pkg) }
        )
        taskSwitcherOverlay = TaskSwitcherOverlay(
            context = this,
            wm = wm,
            appCatalog = app.appCatalog,
            onOpenRecents = { performGlobalAction(GLOBAL_ACTION_RECENTS) },
            onPreviousApp = { switchToPreviousApp() },
            onLaunchBankApp = { pkg -> enterBankMode(pkg) }
        )
        touchpadOverlay = VirtualTouchpadOverlay(
            service = this,
            wm = wm,
            onBackAction = { performGlobalAction(GLOBAL_ACTION_BACK) }
        )
        floatingNavOverlay = FloatingNavOverlay(this, wm) { act ->
            executeAction(GestureBinding(act), EdgeSide.RIGHT)
        }
        radialPieOverlay = RadialPieOverlay(this, wm) { binding ->
            executeAction(binding, EdgeSide.RIGHT)
        }
        reachabilityOverlay = ReachabilityGuideOverlay(
            context = this,
            wm = wm,
            onLaunchTouchpad = { touchpadOverlay.show(currentConfig) },
            onNotifications = { performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS) },
            onQuickSettings = { performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS) }
        )
        controlCenterAutomator = ControlCenterToggleAutomator(this) { msg ->
            app.repository.log("QSAuto", msg)
        }
    }

    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, filter)
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val type = event.eventType
        if (type == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val pkg = event.packageName?.toString().orEmpty()
            if (pkg.isNotBlank() && pkg !in IGNORED_FOREGROUND_PACKAGES) {
                if (bypassAutoBankUntilExitPkg.isNotEmpty() && pkg != bypassAutoBankUntilExitPkg) {
                    bypassAutoBankUntilExitPkg = ""
                }
                if (currentConfig.autoBankModeOnForeground &&
                    pkg != packageName &&
                    pkg in currentConfig.bankPackages
                ) {
                    val sinceManualRestore =
                        android.os.SystemClock.uptimeMillis() - SecureSettingsHelper.lastManualRestoreUptimeMs
                    if (sinceManualRestore in 0L..2500L && currentRealAppPackage.isEmpty()) {
                        // User manually restored EdgeFlow while still viewing the bank app; wait until they leave it
                        bypassAutoBankUntilExitPkg = pkg
                    } else if (pkg != bypassAutoBankUntilExitPkg) {
                        app.repository.log("BankMode", "Auto-disabling Accessibility for foreground bank app: $pkg")
                        enterBankMode(launchPackage = null, activeBankPkg = pkg, watchForExit = true)
                        return
                    }
                }
                if (pkg != currentRealAppPackage) {
                    if (currentRealAppPackage.isNotBlank() && currentRealAppPackage != packageName) {
                        lastRealAppPackage = currentRealAppPackage
                    }
                    currentRealAppPackage = pkg
                    if (pkg != packageName) {
                        app.repository.recordRecentPackage(pkg)
                    }
                    app.repository.log("App", "Foreground=$pkg (prev=$lastRealAppPackage)")
                }
            }
            refreshContextSnapshot()
        } else if (type == AccessibilityEvent.TYPE_WINDOWS_CHANGED) {
            refreshContextSnapshot()
        }
    }

    private fun registerDisplayListener() {
        try {
            val dm = getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager ?: return
            displayManager = dm
            lastDisplayRotation = dm.getDisplay(android.view.Display.DEFAULT_DISPLAY)?.rotation ?: -1
            dm.registerDisplayListener(displayListener, mainHandler)
        } catch (_: Throwable) { }
    }

    private fun handleOrientationTransition() {
        // Dismiss transient modals so they don't stay off-screen after rotating
        dismissModals(except = null)
        refreshContextSnapshot()
        mainHandler.postDelayed({
            if (isRunning && instance === this) refreshContextSnapshot()
        }, 160L)
        mainHandler.postDelayed({
            if (isRunning && instance === this) refreshContextSnapshot()
        }, 420L)
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        handleOrientationTransition()
    }

    override fun onInterrupt() {
        handleManager.hideFeedbackAnimated()
    }

    override fun onUnbind(intent: Intent?): Boolean {
        cleanup()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        cleanup()
        super.onDestroy()
    }

    private fun cleanup() {
        isRunning = false
        if (instance === this) instance = null
        try { unregisterReceiver(screenReceiver) } catch (_: Throwable) { }
        try { displayManager?.unregisterDisplayListener(displayListener) } catch (_: Throwable) { }
        try { cameraManager?.unregisterTorchCallback(torchCallback) } catch (_: Throwable) { }
        mainHandler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        if (::handleManager.isInitialized) handleManager.releaseAll()
        if (::quickToolsOverlay.isInitialized) quickToolsOverlay.dismiss()
        if (::quickLauncherOverlay.isInitialized) quickLauncherOverlay.dismiss()
        if (::taskSwitcherOverlay.isInitialized) taskSwitcherOverlay.dismiss()
        if (::touchpadOverlay.isInitialized) touchpadOverlay.dismiss()
        if (::floatingNavOverlay.isInitialized) floatingNavOverlay.dismiss()
        if (::radialPieOverlay.isInitialized) radialPieOverlay.dismiss()
        if (::reachabilityOverlay.isInitialized) reachabilityOverlay.dismiss()
    }

    private fun refreshContextSnapshot() {
        val screen = ScreenMetricsHelper.read(this)
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val locked = km?.isKeyguardLocked == true
        val imeHeight = detectKeyboardHeightPx(screen.heightPx)
        val next = ContextSnapshot(
            foregroundPackage = currentRealAppPackage,
            isLandscape = screen.isLandscape,
            isKeyboardVisible = imeHeight > (screen.density * 110f).toInt(),
            keyboardHeightPx = imeHeight,
            isLockScreenActive = locked
        )
        if (next != currentContext) {
            currentContext = next
            handleManager.apply(currentConfig, currentContext)
        } else {
            // Still ensure handles remain attached after display changes
            handleManager.apply(currentConfig, currentContext)
        }
    }

    private fun detectKeyboardHeightPx(screenHeightPx: Int): Int {
        return try {
            val rect = Rect()
            var maxImeHeight = 0
            for (win in windows) {
                if (win.type == AccessibilityWindowInfo.TYPE_INPUT_METHOD) {
                    win.getBoundsInScreen(rect)
                    val h = (screenHeightPx - rect.top).coerceAtLeast(0)
                    if (h > maxImeHeight && rect.height() > 0) {
                        maxImeHeight = h
                    }
                }
            }
            maxImeHeight
        } catch (_: Throwable) {
            0
        }
    }

    // --- HandleGestureListener ---

    override fun onGestureTracking(
        handle: HandleConfig,
        anchorRawY: Float,
        inwardPx: Float,
        deltaYPx: Float,
        progressShort: Float,
        progressLong: Float,
        slot: GestureSlot?,
        cancelled: Boolean
    ) {
        lastAnchorY = anchorRawY
        val binding = slot?.let { handle.bindingFor(it) } ?: GestureBinding(ActionType.NONE)
        val strings = AppStrings.resolve(currentConfig.language)
        val label = if (slot != null && binding.action != ActionType.NONE) {
            strings.bindingDisplayName(binding) { app.appCatalog.getAppLabel(it) }
        } else ""

        handleManager.showFeedback(
            handle = handle,
            anchorRawY = anchorRawY,
            inwardPx = inwardPx,
            deltaYPx = deltaYPx,
            progressShort = progressShort,
            progressLong = progressLong,
            slot = slot,
            action = binding.action,
            label = label,
            cancelled = cancelled
        )
    }

    override fun onGestureTriggered(handle: HandleConfig, slot: GestureSlot, anchorRawY: Float) {
        if (anchorRawY > 0f) lastAnchorY = anchorRawY
        val binding = handle.bindingFor(slot)
        app.repository.log("Gesture", "${handle.id} $slot @y=${lastAnchorY.toInt()} -> ${binding.action}")
        executeAction(binding, handle.side)
    }

    override fun onGestureEnded(handle: HandleConfig, cancelled: Boolean) {
        handleManager.hideFeedbackAnimated()
    }

    // --- Public trigger helper for live testing from Settings UI ---

    fun triggerToolForPreview(action: ActionType) {
        val screen = ScreenMetricsHelper.read(this)
        lastAnchorY = screen.heightPx * 0.50f
        mainHandler.post { executeAction(GestureBinding(action), EdgeSide.RIGHT) }
    }

    // --- Action Executor (35+ real working actions) ---

    private fun executeAction(binding: GestureBinding, side: EdgeSide) {
        val action = binding.action
        if (!ContextRuleEvaluator.isActionAllowedInContext(action, currentConfig, currentContext)) {
            app.repository.log("Action", "Blocked in context: $action")
            return
        }

        when (action) {
            ActionType.NONE -> Unit
            ActionType.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
            ActionType.HOME -> performGlobalAction(GLOBAL_ACTION_HOME)
            ActionType.RECENTS -> performGlobalAction(GLOBAL_ACTION_RECENTS)
            ActionType.PREVIOUS_APP -> switchToPreviousApp()
            ActionType.BROWSER_FORWARD -> dispatchEdgeForwardSwipe()
            ActionType.ALL_APPS -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    performGlobalAction(GLOBAL_ACTION_ACCESSIBILITY_ALL_APPS)
                } else {
                    quickLauncherOverlay.toggle(currentConfig, side)
                }
            }
            ActionType.SCROLL_TOP -> dispatchScroll(down = false, strong = true)
            ActionType.SCROLL_UP -> dispatchScroll(down = false, strong = false)
            ActionType.SCROLL_DOWN -> dispatchScroll(down = true, strong = false)

            ActionType.NOTIFICATIONS -> performGlobalAction(GLOBAL_ACTION_NOTIFICATIONS)
            ActionType.QUICK_SETTINGS -> performGlobalAction(GLOBAL_ACTION_QUICK_SETTINGS)
            ActionType.PULL_SCREEN_DOWN -> {
                dismissModals(except = ActionType.PULL_SCREEN_DOWN)
                reachabilityOverlay.toggle(currentConfig)
            }
            ActionType.POWER_MENU -> performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)

            ActionType.LOCK_SCREEN -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    performGlobalAction(GLOBAL_ACTION_LOCK_SCREEN)
                } else {
                    performGlobalAction(GLOBAL_ACTION_POWER_DIALOG)
                }
            }
            ActionType.SCREENSHOT -> {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    // Slight delay so swipe feedback clears before screenshot frame
                    mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_TAKE_SCREENSHOT) }, 190L)
                }
            }
            ActionType.SPLIT_SCREEN -> performGlobalAction(GLOBAL_ACTION_TOGGLE_SPLIT_SCREEN)
            ActionType.FLASHLIGHT -> toggleFlashlight()
            ActionType.TOGGLE_AUTO_ROTATE -> toggleAutoRotate()
            ActionType.TOGGLE_DND -> toggleDnd()
            ActionType.ASSISTANT -> {
                HyperOsHelper.tryStart(this, Intent(Intent.ACTION_VOICE_COMMAND))
            }
            ActionType.WEB_SEARCH -> {
                HyperOsHelper.tryStart(this, Intent(Intent.ACTION_WEB_SEARCH))
            }
            ActionType.TOGGLE_PAUSE -> {
                app.repository.update { it.copy(paused = !it.paused) }
            }
            ActionType.BANK_MODE -> enterBankMode(null)

            ActionType.VOLUME_PANEL -> adjustVolume(AudioManager.ADJUST_SAME, true)
            ActionType.VOLUME_UP -> adjustVolume(AudioManager.ADJUST_RAISE, true)
            ActionType.VOLUME_DOWN -> adjustVolume(AudioManager.ADJUST_LOWER, true)
            ActionType.TOGGLE_MUTE -> cycleRingerMode()
            ActionType.MEDIA_PLAY_PAUSE -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            ActionType.MEDIA_NEXT -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_NEXT)
            ActionType.MEDIA_PREV -> sendMediaKey(KeyEvent.KEYCODE_MEDIA_PREVIOUS)

            ActionType.QUICK_TOOLS -> {
                dismissModals(except = ActionType.QUICK_TOOLS)
                lastQuickToolsSide = side
                quickToolsOverlay.toggle(currentConfig, side, lastAnchorY)
            }
            ActionType.TASK_SWITCHER -> {
                dismissModals(except = ActionType.TASK_SWITCHER)
                taskSwitcherOverlay.toggle(
                    currentConfig, side, app.repository.recentPackages.value
                )
            }
            ActionType.VIRTUAL_TOUCHPAD -> {
                dismissModals(except = ActionType.VIRTUAL_TOUCHPAD)
                touchpadOverlay.toggle(currentConfig)
            }
            ActionType.QUICK_LAUNCHER -> {
                dismissModals(except = ActionType.QUICK_LAUNCHER)
                quickLauncherOverlay.toggle(currentConfig, side)
            }
            ActionType.FLOATING_NAV -> floatingNavOverlay.toggle(currentConfig)
            ActionType.PIE_MENU -> {
                dismissModals(except = ActionType.PIE_MENU)
                radialPieOverlay.toggle(currentConfig, side, lastAnchorY)
            }

            ActionType.LAUNCH_APP -> {
                if (binding.appPackage.isNotBlank()) {
                    if (binding.appPackage in currentConfig.bankPackages) {
                        enterBankMode(launchPackage = binding.appPackage, activeBankPkg = binding.appPackage, watchForExit = true)
                    } else {
                        app.appCatalog.launchApp(binding.appPackage)
                    }
                }
            }
            ActionType.OPEN_URL -> {
                if (binding.url.isNotBlank()) {
                    app.appCatalog.openUrl(binding.url)
                }
            }
        }
    }

    private fun dismissModals(except: ActionType? = null) {
        if (except != ActionType.QUICK_TOOLS) quickToolsOverlay.dismiss()
        if (except != ActionType.QUICK_LAUNCHER) quickLauncherOverlay.dismiss()
        if (except != ActionType.TASK_SWITCHER) taskSwitcherOverlay.dismiss()
        if (except != ActionType.VIRTUAL_TOUCHPAD) touchpadOverlay.dismiss()
        if (except != ActionType.PIE_MENU) radialPieOverlay.dismiss()
        if (except != ActionType.PULL_SCREEN_DOWN) reachabilityOverlay.dismiss()
    }

    /**
     * Bank / VNeID Safe Mode: officially calls AccessibilityService.disableSelf() AND removes
     * EdgeFlow from Settings.Secure (when WRITE_SECURE_SETTINGS is granted) so VNeID & banking
     * apps see Accessibility 100% disabled.
     */
    fun enterBankMode(
        launchPackage: String?,
        activeBankPkg: String? = launchPackage,
        watchForExit: Boolean = true
    ) {
        app.repository.log("BankMode", "Entering bank mode (launch=$launchPackage, active=$activeBankPkg, watch=$watchForExit)")
        dismissModals(null)
        if (::handleManager.isInitialized) handleManager.releaseAll()

        val canAutoWatchExit = watchForExit &&
            currentConfig.autoRestoreAfterBankExit &&
            SecureSettingsHelper.hasPermission(this) &&
            PermissionChecker.hasUsageStatsPermission(this)

        if (canAutoWatchExit) {
            val started = KeepAliveService.startBankExitWatch(
                context = this,
                activeBankPackage = activeBankPkg.orEmpty(),
                launchingDeferred = !launchPackage.isNullOrBlank()
            )
            if (!started) {
                KeepAliveService.showBankModeRestoreNotification(this)
            }
        } else {
            try { stopService(Intent(this, KeepAliveService::class.java)) } catch (_: Throwable) { }
            KeepAliveService.showBankModeRestoreNotification(this)
        }

        if (!launchPackage.isNullOrBlank()) {
            mainHandler.postDelayed({ app.appCatalog.launchApp(launchPackage) }, 170L)
        }
        disableSelf()
        SecureSettingsHelper.disableEdgeFlowAccessibility(this)
        requestTileRefresh()
    }

    private fun handleQuickToolItem(item: QuickToolItem, longPress: Boolean) {
        when (item) {
            QuickToolItem.WIFI_PANEL -> {
                if (longPress) {
                    HyperOsHelper.tryStart(this, Intent(Settings.ACTION_WIFI_SETTINGS))
                } else {
                    controlCenterAutomator.toggle(ControlCenterToggleAutomator.ToggleTarget.WIFI) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            HyperOsHelper.tryStart(this, Intent(Settings.Panel.ACTION_WIFI))
                        } else {
                            HyperOsHelper.tryStart(this, Intent(Settings.ACTION_WIFI_SETTINGS))
                        }
                    }
                }
            }
            QuickToolItem.BLUETOOTH_PANEL -> {
                if (longPress) {
                    HyperOsHelper.tryStart(this, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                } else {
                    controlCenterAutomator.toggle(ControlCenterToggleAutomator.ToggleTarget.BLUETOOTH) {
                        HyperOsHelper.tryStart(this, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
                    }
                }
            }
            QuickToolItem.MOBILE_DATA_PANEL -> {
                if (longPress) {
                    HyperOsHelper.tryStart(this, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                } else {
                    controlCenterAutomator.toggle(ControlCenterToggleAutomator.ToggleTarget.MOBILE_DATA) {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                            HyperOsHelper.tryStart(this, Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY))
                        } else {
                            HyperOsHelper.tryStart(this, Intent(Settings.ACTION_DATA_ROAMING_SETTINGS))
                        }
                    }
                }
            }
            QuickToolItem.NFC_PANEL -> {
                if (longPress) {
                    HyperOsHelper.openNfcSettings(this)
                } else {
                    controlCenterAutomator.toggle(ControlCenterToggleAutomator.ToggleTarget.NFC) {
                        HyperOsHelper.openNfcSettings(this)
                    }
                }
            }
            QuickToolItem.FLASHLIGHT -> toggleFlashlight()
            QuickToolItem.AUTO_ROTATE -> toggleAutoRotate()
            QuickToolItem.DND -> toggleDnd()
            QuickToolItem.SOUND_MODE -> {
                if (longPress) HyperOsHelper.tryStart(this, Intent(Settings.ACTION_SOUND_SETTINGS))
                else cycleRingerMode()
            }
            QuickToolItem.SCREENSHOT -> executeAction(GestureBinding(ActionType.SCREENSHOT), EdgeSide.RIGHT)
            QuickToolItem.LOCK_SCREEN -> executeAction(GestureBinding(ActionType.LOCK_SCREEN), EdgeSide.RIGHT)
            QuickToolItem.SPLIT_SCREEN -> executeAction(GestureBinding(ActionType.SPLIT_SCREEN), EdgeSide.RIGHT)
            QuickToolItem.NOTIFICATIONS -> executeAction(GestureBinding(ActionType.NOTIFICATIONS), EdgeSide.RIGHT)
            QuickToolItem.QUICK_SETTINGS -> executeAction(GestureBinding(ActionType.QUICK_SETTINGS), EdgeSide.RIGHT)
            QuickToolItem.POWER_MENU -> executeAction(GestureBinding(ActionType.POWER_MENU), EdgeSide.RIGHT)
            QuickToolItem.VIRTUAL_TOUCHPAD -> touchpadOverlay.toggle(currentConfig)
            QuickToolItem.TASK_SWITCHER -> taskSwitcherOverlay.toggle(
                currentConfig, lastQuickToolsSide, app.repository.recentPackages.value
            )
            QuickToolItem.QUICK_LAUNCHER -> quickLauncherOverlay.toggle(currentConfig, lastQuickToolsSide)
            QuickToolItem.FLOATING_NAV -> floatingNavOverlay.toggle(currentConfig)
            QuickToolItem.PIE_MENU -> radialPieOverlay.toggle(currentConfig, lastQuickToolsSide, lastAnchorY)
            QuickToolItem.PAUSE_HANDLES -> app.repository.update { it.copy(paused = !it.paused) }
            QuickToolItem.BANK_MODE -> enterBankMode(null)
        }
    }

    private fun switchToPreviousApp() {
        val recents = app.repository.recentPackages.value
        val candidate = recents.firstOrNull { it != currentRealAppPackage && it != packageName }
            ?: lastRealAppPackage.takeIf { it.isNotBlank() && it != packageName }
        if (candidate != null && app.appCatalog.launchApp(candidate)) {
            return
        }
        // Fallback: native Android quick-switch double Recents tap
        performGlobalAction(GLOBAL_ACTION_RECENTS)
        mainHandler.postDelayed({ performGlobalAction(GLOBAL_ACTION_RECENTS) }, 220L)
    }

    private fun toggleFlashlight() {
        val id = torchCameraId ?: return
        try {
            cameraManager?.setTorchMode(id, !torchEnabled)
            torchEnabled = !torchEnabled
        } catch (_: Throwable) { }
    }

    private fun toggleAutoRotate() {
        if (!PermissionChecker.canWriteSettings(this)) {
            HyperOsHelper.openWriteSettings(this)
            return
        }
        try {
            val cur = Settings.System.getInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0)
            Settings.System.putInt(contentResolver, Settings.System.ACCELEROMETER_ROTATION, if (cur == 1) 0 else 1)
        } catch (_: Throwable) { }
    }

    private fun toggleDnd() {
        if (!PermissionChecker.hasDndPolicyAccess(this)) {
            HyperOsHelper.openDndAccessSettings(this)
            return
        }
        try {
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val next = if (nm.currentInterruptionFilter == NotificationManager.INTERRUPTION_FILTER_ALL) {
                NotificationManager.INTERRUPTION_FILTER_PRIORITY
            } else {
                NotificationManager.INTERRUPTION_FILTER_ALL
            }
            nm.setInterruptionFilter(next)
        } catch (_: Throwable) { }
    }

    private fun adjustVolume(direction: Int, showUi: Boolean) {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val flags = if (showUi) AudioManager.FLAG_SHOW_UI else 0
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, flags)
        } catch (_: Throwable) { }
    }

    private fun cycleRingerMode() {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val next = when (audio.ringerMode) {
                AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
                AudioManager.RINGER_MODE_VIBRATE ->
                    if (PermissionChecker.hasDndPolicyAccess(this)) AudioManager.RINGER_MODE_SILENT
                    else AudioManager.RINGER_MODE_NORMAL
                else -> AudioManager.RINGER_MODE_NORMAL
            }
            audio.ringerMode = next
        } catch (_: Throwable) { }
    }

    private fun sendMediaKey(keyCode: Int) {
        try {
            val audio = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            audio.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
        } catch (_: Throwable) { }
    }

    private fun dispatchScroll(down: Boolean, strong: Boolean) {
        val screen = ScreenMetricsHelper.read(this)
        val x = screen.widthPx * 0.5f
        val yStart = if (down) screen.heightPx * 0.72f else screen.heightPx * 0.30f
        val yEnd = if (down) screen.heightPx * 0.25f else screen.heightPx * 0.76f
        val duration = if (strong) 130L else 280L
        val repeat = if (strong) 3 else 1
        repeat(repeat) { step ->
            mainHandler.postDelayed({
                val path = Path().apply {
                    moveTo(x, yStart)
                    lineTo(x, yEnd)
                }
                val gesture = GestureDescription.Builder()
                    .addStroke(GestureDescription.StrokeDescription(path, 0L, duration))
                    .build()
                try { dispatchGesture(gesture, null, null) } catch (_: Throwable) { }
            }, step * (duration + 45L))
        }
    }

    private fun dispatchEdgeForwardSwipe() {
        val screen = ScreenMetricsHelper.read(this)
        val y = screen.heightPx * 0.5f
        val path = Path().apply {
            moveTo(screen.widthPx * 0.85f, y)
            lineTo(screen.widthPx * 0.15f, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, 180L))
            .build()
        try { dispatchGesture(gesture, null, null) } catch (_: Throwable) { }
    }

    private fun requestTileRefresh() {
        try {
            TileService.requestListeningState(this, ComponentName(this, EdgeFlowTileService::class.java))
        } catch (_: Throwable) { }
    }

    companion object {
        @Volatile var isRunning: Boolean = false
            private set
        @Volatile var instance: EdgeFlowAccessibilityService? = null
            private set

        private val IGNORED_FOREGROUND_PACKAGES = setOf(
            "com.android.systemui",
            "com.miui.securitycore",
            "com.google.android.inputmethod.latin",
            "com.sohu.inputmethod.sogou.xiaomi",
            "com.baidu.input_mi",
            "com.touchtype.swiftkey",
            "com.samsung.android.honeyboard",
            "android"
        )
    }
}
