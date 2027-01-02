package com.edgeflow.oho.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.PointF
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.ScreenInfo
import com.edgeflow.oho.core.compat.ScreenMetricsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import kotlin.math.abs

/**
 * Standalone, zero-Shizuku, zero-ADB Control Center toggle automator using official
 * Android AccessibilityService APIs (`GLOBAL_ACTION_QUICK_SETTINGS`, `AccessibilityNodeInfo`,
 * `dispatchGesture`, `GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE`).
 *
 * Supports:
 * - Xiaomi HyperOS 1/2/3/4 (top dual Wi-Fi & Mobile Data pill cards + circular Bluetooth/NFC grid tiles)
 * - Stock Android 12-16 (combined "Internet" dialog for Wi-Fi/Mobile Data + inline Bluetooth dialog)
 * - Stock Android 17+ (Compose split QS tiles with left circular icon 1-tap toggle)
 * - Samsung One UI / ColorOS / Realme / Vivo direct Quick Settings tiles
 * - Both Vietnamese and English system locales.
 */
class ControlCenterToggleAutomator(
    private val service: AccessibilityService,
    private val logger: (String) -> Unit
) {
    enum class ToggleTarget {
        WIFI,
        MOBILE_DATA,
        BLUETOOTH,
        NFC
    }

    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var busy = false

    private val busyWatchdog = Runnable {
        if (busy) {
            logger("QSAuto watchdog released busy lock")
            busy = false
        }
    }

    fun toggle(target: ToggleTarget, onFallback: () -> Unit) {
        if (busy) return
        busy = true
        handler.removeCallbacks(busyWatchdog)
        handler.postDelayed(busyWatchdog, 11_000L)

        // Give QuickToolsOverlay 50ms to detach cleanly before expanding Control Center
        handler.postDelayed({
            val opened = try {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_QUICK_SETTINGS)
            } catch (_: Throwable) {
                false
            }
            logger("Toggle $target: openQS=$opened")
            if (!opened) {
                swipeTopRightControlCenter()
            }
            handler.postDelayed({ attemptFindAndClick(target, step = 0, onFallback = onFallback) }, 380L)
        }, 50L)
    }

    private fun releaseBusy() {
        handler.removeCallbacks(busyWatchdog)
        busy = false
    }

    private fun readHardwareState(target: ToggleTarget): Boolean? = try {
        when (target) {
            ToggleTarget.WIFI -> SecureSettingsHelper.isWifiEnabled(service)
            ToggleTarget.MOBILE_DATA -> SecureSettingsHelper.isMobileDataEnabled(service)
            ToggleTarget.BLUETOOTH -> SecureSettingsHelper.isBluetoothEnabled(service)
            ToggleTarget.NFC -> SecureSettingsHelper.isNfcEnabled(service)
        }
    } catch (_: Throwable) {
        null
    }

    private fun attemptFindAndClick(
        target: ToggleTarget,
        step: Int,
        onFallback: () -> Unit
    ) {
        try {
            val screen = ScreenMetricsHelper.read(service)
            val roots = collectSystemUiRoots()
            val snapshots = ArrayList<NodeSnapshot>(160)
            for (root in roots) {
                collectSnapshotsForWindow(root, snapshots, screen.widthPx, screen.heightPx)
            }

            logger("Toggle $target step=$step windows=${roots.size} nodes=${snapshots.size}")

            // 1. Direct tile match (HyperOS, One UI, ColorOS, Android 17 Compose QS, and Bluetooth/NFC on AOSP)
            val directMatch = findDirectTile(target, snapshots, screen)
            if (directMatch != null) {
                val stateBefore = readHardwareState(target)
                val tapPoint = computeIconTapPoint(directMatch, snapshots, screen)
                val useGestureFirst = shouldPreferGestureTapForDirectTile(target, directMatch)
                val clicked = performTileClick(
                    snap = directMatch,
                    allSnapshots = snapshots,
                    screen = screen,
                    preferGestureTap = useGestureFirst,
                    explicitTapPoint = tapPoint
                )
                logger(
                    "Toggle $target: direct='${directMatch.summary}' gestureFirst=$useGestureFirst " +
                        "tap=(${tapPoint.x.toInt()},${tapPoint.y.toInt()}) clicked=$clicked before=$stateBefore"
                )
                verifyAndFinishDirectToggle(
                    target = target,
                    matchedSnap = directMatch,
                    tapPoint = tapPoint,
                    usedGestureFirst = useGestureFirst,
                    stateBefore = stateBefore,
                    attempt = 0
                )
                return
            }

            // 2. Stock Android 12-16 combined "Internet" tile -> 2-step inline dialog toggle
            if (target == ToggleTarget.WIFI || target == ToggleTarget.MOBILE_DATA) {
                val internetTile = findInternetTile(snapshots, screen)
                if (internetTile != null) {
                    val openedInternet = performTileClick(
                        snap = internetTile,
                        allSnapshots = snapshots,
                        screen = screen,
                        preferGestureTap = false
                    )
                    logger("Toggle $target: clicked Internet tile '${internetTile.summary}' ($openedInternet)")
                    handler.postDelayed({
                        handleInternetPanelSwitch(target, attempt = 0, onFallback = onFallback)
                    }, 560L)
                    return
                }
            }

            // 3. Retry cadence:
            //    step 0 -> wait 220ms more in case HyperOS blur/spring expand animation is still finishing
            //    step 1 -> swipe horizontally (switches Notification Shade -> Control Center or Page 1 -> Page 2)
            //    step 2 (Xiaomi circular tiles) -> scroll the lower Control Center grid slightly up in case tile is on row 4+
            if (step == 0) {
                handler.postDelayed({
                    attemptFindAndClick(target, step = 1, onFallback = onFallback)
                }, 220L)
                return
            }

            if (step == 1) {
                logger("Toggle $target: swiping shade right-to-left for Control Center / Page 2")
                swipeControlCenterNextPage(screen.widthPx, screen.heightPx)
                handler.postDelayed({
                    attemptFindAndClick(target, step = 2, onFallback = onFallback)
                }, 340L)
                return
            }

            if (step == 2 && HyperOsHelper.isXiaomiFamily &&
                (target == ToggleTarget.BLUETOOTH || target == ToggleTarget.NFC)
            ) {
                logger("Toggle $target: scrolling HyperOS tile grid up to reveal lower rows")
                dispatchSwipe(
                    screen.widthPx * 0.5f,
                    screen.heightPx * 0.78f,
                    screen.widthPx * 0.5f,
                    screen.heightPx * 0.42f,
                    180L
                )
                handler.postDelayed({
                    attemptFindAndClick(target, step = 3, onFallback = onFallback)
                }, 340L)
                return
            }

            // 4. Graceful fallback: close shade and open system mini-panel / settings
            logger("Toggle $target: tile not found after retries, using fallback panel")
            collapseShade()
            handler.postDelayed({
                releaseBusy()
                onFallback()
            }, 200L)
        } catch (t: Throwable) {
            logger("Toggle $target error: ${t.message}")
            collapseShade()
            releaseBusy()
            onFallback()
        }
    }

    /**
     * HyperOS circular tiles (Bluetooth / NFC) use custom spring-touch listeners that frequently
     * ignore synthetic `ACTION_CLICK`; Android 17+ Compose split tiles toggle in 1 tap when tapped
     * on the circular icon (whereas `ACTION_CLICK` on the whole pill opens details).
     */
    private fun shouldPreferGestureTapForDirectTile(
        target: ToggleTarget,
        snap: NodeSnapshot
    ): Boolean {
        if (Build.VERSION.SDK_INT >= 37) return true
        if (HyperOsHelper.isXiaomiFamily && (target == ToggleTarget.BLUETOOTH || target == ToggleTarget.NFC)) {
            return true
        }
        // If matched node has no clickable target at all, gesture tap is required
        return snap.clickableNode == null
    }

    /**
     * Verifies hardware state after tapping a direct tile, handles Mobile Data confirm dialogs and
     * Android 15/16 inline Bluetooth dialogs, and automatically retries once with the complementary
     * click strategy (`dispatchTap` <-> `ACTION_CLICK`) if hardware state has not flipped yet.
     */
    private fun verifyAndFinishDirectToggle(
        target: ToggleTarget,
        matchedSnap: NodeSnapshot,
        tapPoint: PointF,
        usedGestureFirst: Boolean,
        stateBefore: Boolean?,
        attempt: Int
    ) {
        val waitMs = when {
            attempt == 0 && target == ToggleTarget.MOBILE_DATA -> 340L
            attempt == 0 && usedGestureFirst -> 380L
            attempt == 0 -> 320L
            else -> 440L
        }
        handler.postDelayed({
            try {
                // 1. Mobile data confirmation AlertDialog check (HyperOS / AOSP)
                if (target == ToggleTarget.MOBILE_DATA && clickMobileDataConfirmDialogIfPresent()) {
                    handler.postDelayed({
                        collapseShadeFully {
                            clickMobileDataConfirmDialogIfPresent()
                            releaseBusy()
                        }
                    }, 240L)
                    return@postDelayed
                }

                // 2. Fast path: hardware state already flipped -> collapse immediately!
                val stateNow = readHardwareState(target)
                if (stateBefore != null && stateNow != null && stateNow != stateBefore) {
                    logger("Toggle $target confirmed flipped ($stateBefore -> $stateNow)")
                    collapseShadeFully { releaseBusy() }
                    return@postDelayed
                }

                // 3. Inline Bluetooth dialog check (Android 15/16 `bluetooth_toggle` "Use Bluetooth")
                if (target == ToggleTarget.BLUETOOTH) {
                    val screen = ScreenMetricsHelper.read(service)
                    val roots = collectSystemUiRoots()
                    val snaps = ArrayList<NodeSnapshot>(96)
                    for (r in roots) collectSnapshotsForWindow(r, snaps, screen.widthPx, screen.heightPx)

                    val btDialogSwitch = snaps.firstOrNull { snap ->
                        (snap.isCheckable || snap.className.contains("Switch", true)) && (
                            snap.viewId.contains("bluetooth_toggle") ||
                                snap.ownAndChildText.contains("use bluetooth") ||
                                snap.ownAndChildText.contains("sử dụng bluetooth") ||
                                snap.ownAndChildText.contains("bật bluetooth")
                            )
                    }
                    if (btDialogSwitch != null) {
                        val toggled = performTileClick(btDialogSwitch, snaps, screen, preferGestureTap = true)
                        logger("Toggle BLUETOOTH: inline dialog switch tapped=$toggled")
                        handler.postDelayed({
                            val closedByDone = clickDialogDoneButton(screen.widthPx, screen.heightPx)
                            if (!closedByDone) {
                                try { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) } catch (_: Throwable) { }
                            }
                            handler.postDelayed({ finishAndCollapse(80L) }, 380L)
                        }, 260L)
                        return@postDelayed
                    }
                }

                // 4. Wait once more before collapsing/retrying:
                //    - If we already dispatched a real gesture tap on the icon (HyperOS circular tiles / Android 17),
                //      NEVER double-tap (slow Bluetooth/Wi-Fi HALs take 400-700ms and a 2nd tap would revert it!).
                //    - If we only tried synthetic ACTION_CLICK first and state hasn't flipped yet on Xiaomi/non-BT,
                //      fall back once to a real gesture tap at `tapPoint`.
                if (attempt == 0) {
                    if (!usedGestureFirst && (HyperOsHelper.isXiaomiFamily || target != ToggleTarget.BLUETOOTH)) {
                        logger("Toggle $target retry via gesture tap (${tapPoint.x.toInt()},${tapPoint.y.toInt()})")
                        dispatchTap(tapPoint.x, tapPoint.y, 65L)
                    }
                    verifyAndFinishDirectToggle(
                        target = target,
                        matchedSnap = matchedSnap,
                        tapPoint = tapPoint,
                        usedGestureFirst = usedGestureFirst,
                        stateBefore = stateBefore,
                        attempt = 1
                    )
                    return@postDelayed
                }
            } catch (_: Throwable) { }

            collapseShadeFully {
                if (target == ToggleTarget.MOBILE_DATA) {
                    clickMobileDataConfirmDialogIfPresent()
                }
                releaseBusy()
            }
        }, waitMs)
    }

    private fun handleInternetPanelSwitch(
        target: ToggleTarget,
        attempt: Int,
        onFallback: () -> Unit
    ) {
        try {
            val screen = ScreenMetricsHelper.read(service)
            val roots = collectSystemUiRoots()
            val snapshots = ArrayList<NodeSnapshot>(160)
            for (root in roots) {
                collectSnapshotsForWindow(root, snapshots, screen.widthPx, screen.heightPx)
            }

            val switchNode = findInternetDialogToggle(target, snapshots)
            if (switchNode != null) {
                val clicked = performTileClick(switchNode, snapshots, screen, preferGestureTap = true)
                logger("Toggle $target: Internet panel switch '${switchNode.summary}' tapped=$clicked")
                val waitBeforeConfirm = if (target == ToggleTarget.MOBILE_DATA) 600L else 280L
                handler.postDelayed({
                    if (target == ToggleTarget.MOBILE_DATA) {
                        val confirmed = clickMobileDataConfirmDialogIfPresent()
                        if (!confirmed) {
                            handler.postDelayed({
                                clickMobileDataConfirmDialogIfPresent()
                            }, 280L)
                        }
                    }
                    val afterConfirmDelay = if (target == ToggleTarget.MOBILE_DATA) 500L else 0L
                    handler.postDelayed({
                        val closedByDone = clickDialogDoneButton(screen.widthPx, screen.heightPx)
                        if (!closedByDone) {
                            try { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) } catch (_: Throwable) { }
                        }
                        handler.postDelayed({ finishAndCollapse(100L) }, 400L)
                    }, afterConfirmDelay)
                }, waitBeforeConfirm)
            } else if (attempt < 2) {
                // Retry up to twice (280ms each) while DialogTransitionAnimator finishes
                handler.postDelayed({
                    handleInternetPanelSwitch(target, attempt = attempt + 1, onFallback = onFallback)
                }, 280L)
            } else {
                logger("Toggle $target: Internet switch not found, falling back")
                collapseShadeFully {
                    releaseBusy()
                    onFallback()
                }
            }
        } catch (_: Throwable) {
            collapseShade()
            releaseBusy()
            onFallback()
        }
    }

    private fun clickDialogDoneButton(screenW: Int, screenH: Int): Boolean {
        return try {
            val doneRoots = collectSystemUiRoots()
            val doneSnaps = ArrayList<NodeSnapshot>(96)
            for (r in doneRoots) collectSnapshotsForWindow(r, doneSnaps, screenW, screenH)
            val maxBtnW = (screenW * 0.48f).toInt()
            val maxBtnH = (screenH * 0.12f).toInt()
            val doneBtn = doneSnaps.filter { s ->
                s.isClickable &&
                    s.bounds.width() in 40..maxBtnW &&
                    s.bounds.height() in 30..maxBtnH && (
                        s.viewId.endsWith("done_button") ||
                            matchesAny(s.ownText, DONE_KEYWORDS) ||
                            matchesAny(s.ownAndChildText, DONE_KEYWORDS)
                        )
            }.minByOrNull { it.bounds.width() * it.bounds.height() }
            if (doneBtn != null) {
                performTileClick(doneBtn, doneSnaps, ScreenMetricsHelper.read(service), preferGestureTap = false)
            } else {
                false
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun clickMobileDataConfirmDialogIfPresent(): Boolean {
        try {
            val screen = ScreenMetricsHelper.read(service)
            val candidateRoots = ArrayList<AccessibilityNodeInfo>(8)
            // Always inspect rootInActiveWindow first — on Android 16+, AlertDialog windows are often
            // surfaced via rootInActiveWindow before/without appearing in service.windows!
            try {
                service.rootInActiveWindow?.let { candidateRoots.add(it) }
            } catch (_: Throwable) { }
            val orderedWins = service.windows.sortedWith(
                compareByDescending<AccessibilityWindowInfo> { it.isFocused || it.isActive }
                    .thenByDescending { it.layer }
            )
            for (win in orderedWins) {
                val r = win.root ?: continue
                if (candidateRoots.none { it == r }) candidateRoots.add(r)
            }

            for (root in candidateRoots) {
                val pkg = root.packageName?.toString().orEmpty()
                if (!pkg.contains("systemui", true) &&
                    !pkg.contains("phone", true) &&
                    !pkg.contains("miui", true) &&
                    !pkg.contains("android", true)
                ) continue
                val snaps = ArrayList<NodeSnapshot>(48)
                collectSnapshotsForWindow(root, snaps, screen.widthPx, screen.heightPx)
                // Skip the Internet connectivity sheet itself; we only want the confirmation AlertDialog
                if (snaps.any { it.viewId.contains("internet_connectivity_dialog") }) continue
                val fullText = snaps.joinToString(" ") { it.ownText }
                val isMobileDialog = matchesAny(fullText, MOBILE_DATA_KEYWORDS) ||
                    snaps.any { it.viewId.endsWith(":id/alerttitle") && it.ownText.contains("data") }
                if (!isMobileDialog) continue

                val confirmBtn = snaps.filter {
                    it.isClickable &&
                        it.bounds.height() < (screen.heightPx * 0.14f).toInt() && (
                            it.viewId.endsWith(":id/button1") ||
                                matchesAny(it.ownText, CONFIRM_DATA_KEYWORDS) ||
                                matchesAny(it.ownAndChildText, CONFIRM_DATA_KEYWORDS)
                            ) && !matchesAny(it.ownAndChildText, CANCEL_KEYWORDS)
                }.minByOrNull { it.bounds.width() * it.bounds.height() }
                if (confirmBtn != null) {
                    logger("Auto-confirming mobile data dialog: '${confirmBtn.summary}'")
                    performTileClick(confirmBtn, snaps, screen, preferGestureTap = false)
                    return true
                }
            }
        } catch (_: Throwable) { }
        return false
    }

    private fun finishAndCollapse(delayMs: Long) {
        handler.postDelayed({
            collapseShadeFully {
                releaseBusy()
            }
        }, delayMs)
    }

    /**
     * Reliably collapses both 1-stage (Xiaomi HyperOS split Control Center) and
     * 2-stage (Stock Android 12-17 Full Quick Settings -> Notification Shade -> App)
     * panels, while strictly checking `isControlCenterStillFocused()` before each `BACK`
     * so `BACK` is NEVER sent to the user's foreground app.
     */
    private fun collapseShadeFully(onDone: () -> Unit) {
        collapseShade()
        handler.postDelayed({
            if (isControlCenterStillFocused()) {
                try { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) } catch (_: Throwable) { }
                handler.postDelayed({
                    if (isControlCenterStillFocused()) {
                        try { service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK) } catch (_: Throwable) { }
                    }
                    handler.postDelayed(onDone, 180L)
                }, 260L)
            } else {
                onDone()
            }
        }, 240L)
    }

    private fun isControlCenterStillFocused(): Boolean {
        return try {
            val screen = ScreenMetricsHelper.read(service)
            for (win in service.windows) {
                if (!win.isActive && !win.isFocused) continue
                if (win.type != AccessibilityWindowInfo.TYPE_SYSTEM) continue
                val r = Rect()
                win.getBoundsInScreen(r)
                if (r.width() >= (screen.widthPx * 0.85f).toInt() &&
                    r.height() >= (screen.heightPx * 0.55f).toInt()
                ) {
                    val pkg = win.root?.packageName?.toString().orEmpty()
                    if (pkg.contains("systemui", ignoreCase = true) || pkg.contains("miui", ignoreCase = true)) {
                        return true
                    }
                }
            }
            false
        } catch (_: Throwable) {
            false
        }
    }

    private fun collapseShade() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val ok = service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE)
                if (!ok) service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            } else {
                service.performGlobalAction(AccessibilityService.GLOBAL_ACTION_BACK)
            }
        } catch (_: Throwable) { }
    }

    /**
     * Returns SystemUI / MIUI windows sorted with focused, active, and highest-layer windows FIRST
     * so dialogs (`Internet`, `Bluetooth`, `Confirm`) and the active Control Center are always
     * inspected before background notification shades.
     */
    private fun collectSystemUiRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(6)
        try {
            val ordered = service.windows.sortedWith(
                compareByDescending<AccessibilityWindowInfo> { it.isFocused || it.isActive }
                    .thenByDescending { it.layer }
            )
            for (win in ordered) {
                val root = win.root ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (win.type == AccessibilityWindowInfo.TYPE_SYSTEM ||
                    pkg.contains("systemui", ignoreCase = true) ||
                    pkg.contains("miui", ignoreCase = true)
                ) {
                    result.add(root)
                }
            }
        } catch (_: Throwable) { }
        if (result.isEmpty()) {
            try {
                service.rootInActiveWindow?.let { result.add(it) }
            } catch (_: Throwable) { }
        }
        return result
    }

    private fun collectSnapshotsForWindow(
        root: AccessibilityNodeInfo,
        out: MutableList<NodeSnapshot>,
        screenW: Int,
        screenH: Int
    ) {
        val windowStartSize = out.size
        collectSnapshots(root, out, screenW, screenH, depth = 0, maxTotal = windowStartSize + MAX_NODES_PER_WINDOW)
    }

    private fun collectSnapshots(
        node: AccessibilityNodeInfo,
        out: MutableList<NodeSnapshot>,
        screenW: Int,
        screenH: Int,
        depth: Int,
        maxTotal: Int
    ) {
        if (depth > MAX_TREE_DEPTH || out.size >= maxTotal) return
        if (!node.isVisibleToUser) return

        val viewId = node.viewIdResourceName.orEmpty().lowercase()
        val className = node.className?.toString().orEmpty()
        // Never inspect or click user notifications or top status-bar signal indicators
        if (viewId.contains("notification_stack") ||
            viewId.contains("wifi_signal") ||
            viewId.contains("mobile_combo") ||
            viewId.contains("status_bar") ||
            viewId.contains("status_icons") ||
            viewId.contains("system_icons") ||
            viewId.contains("signal_cluster") ||
            className.contains("NotificationRow", ignoreCase = true) ||
            className.contains("ExpandableNotification", ignoreCase = true)
        ) {
            return
        }

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        val onScreen = bounds.width() > 0 &&
            bounds.height() > 0 &&
            bounds.right > 0 &&
            bounds.left < screenW &&
            bounds.bottom > 0 &&
            bounds.top < screenH

        if (onScreen) {
            val ownText = buildNodeOwnText(node)
            val aggText = buildAggregatedText(node, maxDepth = 4)
            val clickableTarget = findNearestTileClickable(node, screenW, screenH)
            out.add(
                NodeSnapshot(
                    node = node,
                    clickableNode = clickableTarget,
                    ownText = ownText.lowercase(),
                    ownAndChildText = aggText.lowercase(),
                    viewId = viewId,
                    className = className,
                    isCheckable = node.isCheckable,
                    isClickable = node.isClickable,
                    bounds = bounds
                )
            )
        }

        val count = node.childCount
        for (i in 0 until count) {
            val child = try { node.getChild(i) } catch (_: Throwable) { null } ?: continue
            collectSnapshots(child, out, screenW, screenH, depth + 1, maxTotal)
        }
    }

    private fun findNearestTileClickable(
        node: AccessibilityNodeInfo,
        screenW: Int,
        screenH: Int
    ): AccessibilityNodeInfo? {
        if (node.isClickable) return node
        // Check ancestors up to 4 levels, stopping before giant full-screen shade containers
        var cur: AccessibilityNodeInfo? = node.parent
        var hops = 0
        val r = Rect()
        while (cur != null && hops < 4) {
            cur.getBoundsInScreen(r)
            val tooLarge = r.width() > screenW * 0.88f && r.height() > screenH * 0.24f
            if (!tooLarge && cur.isClickable) return cur
            cur = cur.parent
            hops++
        }
        // HyperOS sibling layout fallback: circular clickable icon sits right above text label inside cell
        val parent = node.parent
        if (parent != null) {
            parent.getBoundsInScreen(r)
            if (r.width() in 1..(screenW * 0.52f).toInt() && r.height() in 1..(screenH * 0.25f).toInt()) {
                for (i in 0 until parent.childCount) {
                    val sibling = try { parent.getChild(i) } catch (_: Throwable) { null } ?: continue
                    if (sibling.isClickable) return sibling
                }
            }
        }
        return null
    }

    private fun buildNodeOwnText(node: AccessibilityNodeInfo): String = normalizeHyphens(
        buildString {
            node.text?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            node.contentDescription?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                node.stateDescription?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
            }
        }.trim()
    )

    private fun buildAggregatedText(node: AccessibilityNodeInfo, maxDepth: Int): String {
        val sb = StringBuilder()
        fun walk(n: AccessibilityNodeInfo, d: Int) {
            if (d > maxDepth) return
            val own = buildNodeOwnText(n)
            if (own.isNotEmpty()) sb.append(own).append(' ')
            val c = n.childCount
            for (i in 0 until c) {
                val ch = try { n.getChild(i) } catch (_: Throwable) { null } ?: continue
                walk(ch, d + 1)
            }
        }
        walk(node, 0)
        return sb.toString().trim()
    }

    private fun statusBarGuardY(screen: ScreenInfo): Int =
        maxOf(screen.topInsetPx + (6f * screen.density).toInt(), (screen.heightPx * 0.055f).toInt())

    private fun findDirectTile(
        target: ToggleTarget,
        snapshots: List<NodeSnapshot>,
        screen: ScreenInfo
    ): NodeSnapshot? {
        val screenW = screen.widthPx
        val screenH = screen.heightPx
        val density = screen.density
        val topGuard = statusBarGuardY(screen)
        val minIconDim = (22f * density).toInt()

        // Pass 1: Strict keyword / viewId match on reasonably-sized tile nodes below the status bar
        val matched = snapshots.filter { snap ->
            val b = snap.bounds
            val belowStatusBar = b.bottom > topGuard
            val notTinyStatusIcon = b.width() >= minIconDim || b.height() >= minIconDim
            val reasonableTileSize = b.width() <= (screenW * 0.62f).toInt() &&
                b.height() <= (screenH * 0.24f).toInt()
            // Never match secondary SSID/carrier subtitle (`app_label`) or a child of the combined "Internet" tile!
            val isSecondarySubtitle = snap.viewId.endsWith("app_label") || snap.viewId.endsWith("secondary_label")
            val parentClickableText = snap.clickableNode?.let { buildNodeOwnText(it).lowercase().trim() }.orEmpty()
            val belongsToCombinedInternetTile =
                (target == ToggleTarget.WIFI || target == ToggleTarget.MOBILE_DATA) && (
                    parentClickableText.startsWith("internet") ||
                        parentClickableText.startsWith("mạng và internet")
                    )
            belowStatusBar &&
                notTinyStatusIcon &&
                reasonableTileSize &&
                !isSecondarySubtitle &&
                !belongsToCombinedInternetTile &&
                matchesTargetKeywords(
                    target = target,
                    text = snap.ownAndChildText,
                    viewId = snap.viewId
                )
        }
        if (matched.isNotEmpty()) {
            val minSquareIcon = (36f * density).toInt()
            return matched.sortedWith(
                compareByDescending<NodeSnapshot> {
                    // On Android 17+ Compose QS, strongly prefer the square left toggle icon over text labels
                    Build.VERSION.SDK_INT >= 37 &&
                        it.bounds.width() >= minSquareIcon &&
                        it.bounds.height() >= minSquareIcon &&
                        abs(it.bounds.width() - it.bounds.height()) <= (18f * density).toInt() &&
                        matchesTargetKeywords(target, it.ownText, it.viewId)
                }
                    .thenByDescending { matchesTargetKeywords(target, it.ownText, it.viewId) }
                    .thenByDescending { it.clickableNode != null }
                    .thenByDescending { it.isCheckable }
                    .thenByDescending { it.isClickable }
                    .thenBy { it.bounds.width() * it.bounds.height() }
            ).first()
        }

        // Pass 2: Xiaomi HyperOS top dual big-card fallback (Left = Wi-Fi SSID, Right = Carrier Data)
        if (HyperOsHelper.isXiaomiFamily && (target == ToggleTarget.WIFI || target == ToggleTarget.MOBILE_DATA)) {
            val bigCards = snapshots.filter { snap ->
                val b = snap.bounds
                b.top in (screenH * 0.05f).toInt()..(screenH * 0.26f).toInt() &&
                    b.bottom <= (screenH * 0.30f).toInt() &&
                    b.width() in (screenW * 0.28f).toInt()..(screenW * 0.50f).toInt() &&
                    b.height() in (screenH * 0.04f).toInt()..(screenH * 0.13f).toInt() &&
                    b.width() > (b.height() * 1.5f).toInt()
            }.sortedWith(
                compareByDescending<NodeSnapshot> { it.isClickable }
                    .thenByDescending { it.clickableNode != null }
                    .thenByDescending { it.bounds.width() * it.bounds.height() }
            )
            val sideCard = bigCards.firstOrNull { snap ->
                if (target == ToggleTarget.WIFI) snap.bounds.centerX() < screenW / 2
                else snap.bounds.centerX() > screenW / 2
            }
            if (sideCard != null) return sideCard
        }

        return null
    }

    private fun findInternetTile(
        snapshots: List<NodeSnapshot>,
        screen: ScreenInfo
    ): NodeSnapshot? {
        val topGuard = statusBarGuardY(screen)
        return snapshots.filter { snap ->
            val b = snap.bounds
            b.bottom > topGuard &&
                snap.clickableNode != null &&
                b.width() in 60..(screen.widthPx * 0.62f).toInt() &&
                b.height() in 30..(screen.heightPx * 0.22f).toInt() &&
                (matchesAny(snap.ownAndChildText, INTERNET_TILE_KEYWORDS) ||
                    snap.viewId.contains("internet"))
        }.sortedWith(
            compareByDescending<NodeSnapshot> { it.isCheckable }
                .thenByDescending { it.isClickable }
                .thenBy { it.bounds.width() * it.bounds.height() }
        ).firstOrNull()
    }

    private fun findInternetDialogToggle(
        target: ToggleTarget,
        snapshots: List<NodeSnapshot>
    ): NodeSnapshot? {
        val switches = snapshots.filter { snap ->
            snap.isCheckable ||
                snap.className.contains("Switch", ignoreCase = true) ||
                snap.className.contains("Toggle", ignoreCase = true)
        }
        if (target == ToggleTarget.WIFI) {
            switches.firstOrNull {
                it.viewId.contains("wifi_toggle") ||
                    it.viewId.contains("wifi") ||
                    matchesAny(it.ownAndChildText, WIFI_KEYWORDS)
            }?.let { return it }
            val wifiLabel = snapshots.firstOrNull {
                it.viewId.contains("wifi_toggle") ||
                    (matchesAny(it.ownText, WIFI_KEYWORDS) && !matchesAny(it.ownText, WIFI_EXCLUDES))
            }
            if (wifiLabel != null) {
                switches.minByOrNull { abs(it.bounds.centerY() - wifiLabel.bounds.centerY()) }
                    ?.takeIf { abs(it.bounds.centerY() - wifiLabel.bounds.centerY()) < 160 }
                    ?.let { return it }
                if (wifiLabel.clickableNode != null) return wifiLabel
            }
        } else if (target == ToggleTarget.MOBILE_DATA) {
            switches.firstOrNull {
                it.viewId.contains("mobile_toggle") ||
                    matchesAny(it.ownAndChildText, MOBILE_DATA_KEYWORDS) ||
                    it.viewId.contains("mobile") || it.viewId.contains("cell")
            }?.let { return it }
            val nonWifiSwitches = switches.filterNot {
                matchesAny(it.ownAndChildText, WIFI_KEYWORDS) || it.viewId.contains("wifi")
            }
            if (nonWifiSwitches.isNotEmpty()) {
                return nonWifiSwitches.minByOrNull { it.bounds.centerY() }
            }
        }
        return null
    }

    /**
     * Computes the exact center of the circular/pill toggle icon for a matched QS node:
     * - Standalone TextView label ("Bluetooth" / "NFC" on HyperOS): locates the circular icon
     *   directly above the label (even if `isClickable == false`), or offsets 34dp above the label.
     * - TextView next to a square left icon (Android 17 Compose QS): locates the left icon center.
     * - Tall vertical cell (HyperOS tile wrapper = circle on top + label at bottom): upper 36% center.
     * - Wide horizontal pill (HyperOS top big card / Android 17 pill): left toggle icon area.
     */
    private fun computeIconTapPoint(
        snap: NodeSnapshot,
        allSnapshots: List<NodeSnapshot>,
        screen: ScreenInfo
    ): PointF {
        val density = screen.density
        val b = snap.bounds
        val isShortTextLabel = (snap.className.contains("TextView", ignoreCase = true) ||
            (b.height() < (36f * density).toInt() && b.width() < (145f * density).toInt()))

        if (isShortTextLabel) {
            // 1. Check for a square/circular icon directly ABOVE the label (HyperOS 4 circular grid!)
            val iconAbove = findIconAboveLabel(snap, allSnapshots, density)
            if (iconAbove != null) {
                return PointF(iconAbove.bounds.exactCenterX(), iconAbove.bounds.exactCenterY())
            }
            // 2. Check for a square icon directly to the LEFT of the label (Android 17 Compose split tile!)
            val iconLeft = findIconLeftOfLabel(snap, allSnapshots, density)
            if (iconLeft != null) {
                return PointF(iconLeft.bounds.exactCenterX(), iconLeft.bounds.exactCenterY())
            }
            // 3. Geometric fallback above label on Xiaomi circular grid
            if (HyperOsHelper.isXiaomiFamily) {
                val safeY = (b.top - 34f * density).coerceAtLeast(statusBarGuardY(screen) + 24f * density)
                return PointF(b.exactCenterX(), safeY)
            }
        }

        // If snap is a tall vertical tile container (circle top + text bottom on HyperOS), aim at the circle!
        if (b.height() > b.width() * 1.15f) {
            val upperCircle = allSnapshots.firstOrNull { cand ->
                cand !== snap &&
                    cand.bounds.left >= b.left - 8 &&
                    cand.bounds.right <= b.right + 8 &&
                    cand.bounds.top >= b.top - 8 &&
                    cand.bounds.bottom <= b.top + (b.height() * 0.78f).toInt() &&
                    cand.bounds.width() in (36f * density).toInt()..(96f * density).toInt() &&
                    abs(cand.bounds.width() - cand.bounds.height()) <= (18f * density).toInt()
            }
            if (upperCircle != null) {
                return PointF(upperCircle.bounds.exactCenterX(), upperCircle.bounds.exactCenterY())
            }
            return PointF(b.exactCenterX(), b.top + b.height() * 0.36f)
        }

        // Wide horizontal pill: tap the left toggle icon side
        if (b.width() > b.height() * 1.6f) {
            val tapX = b.left + minOf(b.width() * 0.26f, b.height() * 0.55f)
            return PointF(tapX, b.exactCenterY())
        }

        return PointF(b.exactCenterX(), b.exactCenterY())
    }

    private fun performTileClick(
        snap: NodeSnapshot,
        allSnapshots: List<NodeSnapshot>,
        screen: ScreenInfo,
        preferGestureTap: Boolean = false,
        explicitTapPoint: PointF? = null
    ): Boolean {
        val density = screen.density
        val resolvedClickable = snap.clickableNode ?: findIconAboveLabel(snap, allSnapshots, density)?.clickableNode
        if (!preferGestureTap && resolvedClickable != null) {
            val clickedByAction = try {
                resolvedClickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Throwable) {
                false
            }
            if (clickedByAction) return true
        }

        if (explicitTapPoint != null) {
            dispatchTap(explicitTapPoint.x, explicitTapPoint.y, 55L)
            return true
        }

        val r = Rect()
        val boundsTarget = if (preferGestureTap) snap.node else (resolvedClickable ?: snap.node)
        boundsTarget.getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false

        val tapPt = if (preferGestureTap) {
            PointF(r.exactCenterX(), r.exactCenterY())
        } else {
            computeIconTapPoint(snap, allSnapshots, screen)
        }
        dispatchTap(tapPt.x, tapPt.y, 55L)
        return true
    }

    /**
     * Finds the circular toggle icon directly above a text label (e.g. HyperOS 4 "Bluetooth" / "NFC"),
     * matching BOTH clickable and custom touch-handled non-clickable icon views.
     */
    private fun findIconAboveLabel(
        labelSnap: NodeSnapshot,
        allSnapshots: List<NodeSnapshot>,
        density: Float
    ): NodeSnapshot? {
        val lb = labelSnap.bounds
        val maxHorizDelta = (44f * density).toInt()
        val maxVertGap = (48f * density).toInt()
        val minIconSize = (32f * density).toInt()
        val maxIconSize = (108f * density).toInt()
        return allSnapshots.filter { cand ->
            cand !== labelSnap &&
                !cand.className.contains("TextView", ignoreCase = true) &&
                cand.bounds.width() in minIconSize..maxIconSize &&
                cand.bounds.height() in minIconSize..maxIconSize &&
                abs(cand.bounds.width() - cand.bounds.height()) <= (24f * density).toInt() &&
                abs(cand.bounds.centerX() - lb.centerX()) <= maxHorizDelta &&
                cand.bounds.bottom <= lb.top + (14f * density).toInt() &&
                (lb.top - cand.bounds.bottom) <= maxVertGap
        }.sortedWith(
            compareByDescending<NodeSnapshot> { it.isClickable }
                .thenBy { abs(lb.top - it.bounds.bottom) }
        ).firstOrNull()
    }

    private fun findIconLeftOfLabel(
        labelSnap: NodeSnapshot,
        allSnapshots: List<NodeSnapshot>,
        density: Float
    ): NodeSnapshot? {
        val lb = labelSnap.bounds
        val minIconSize = (32f * density).toInt()
        val maxIconSize = (96f * density).toInt()
        val maxHorizGap = (32f * density).toInt()
        return allSnapshots.filter { cand ->
            cand !== labelSnap &&
                !cand.className.contains("TextView", ignoreCase = true) &&
                cand.bounds.width() in minIconSize..maxIconSize &&
                cand.bounds.height() in minIconSize..maxIconSize &&
                abs(cand.bounds.width() - cand.bounds.height()) <= (20f * density).toInt() &&
                cand.bounds.right <= lb.left + (14f * density).toInt() &&
                (lb.left - cand.bounds.right) <= maxHorizGap &&
                abs(cand.bounds.centerY() - lb.centerY()) <= (36f * density).toInt()
        }.minByOrNull { abs(lb.left - it.bounds.right) }
    }

    private fun swipeTopRightControlCenter() {
        val s = ScreenMetricsHelper.read(service)
        val x = s.widthPx * 0.84f
        val y1 = 4f
        val y2 = s.heightPx * 0.44f
        dispatchSwipe(x, y1, x, y2, 115L)
    }

    private fun swipeControlCenterNextPage(screenW: Int, screenH: Int) {
        val y = screenH * 0.58f
        dispatchSwipe(screenW * 0.84f, y, screenW * 0.16f, y, 140L)
    }

    private fun dispatchTap(x: Float, y: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(x, y)
            lineTo(x, y)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        try { service.dispatchGesture(gesture, null, null) } catch (_: Throwable) { }
    }

    private fun dispatchSwipe(x1: Float, y1: Float, x2: Float, y2: Float, durationMs: Long) {
        val path = Path().apply {
            moveTo(x1, y1)
            lineTo(x2, y2)
        }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0L, durationMs))
            .build()
        try { service.dispatchGesture(gesture, null, null) } catch (_: Throwable) { }
    }

    private data class NodeSnapshot(
        val node: AccessibilityNodeInfo,
        val clickableNode: AccessibilityNodeInfo?,
        val ownText: String,
        val ownAndChildText: String,
        val viewId: String,
        val className: String,
        val isCheckable: Boolean,
        val isClickable: Boolean,
        val bounds: Rect
    ) {
        val summary: String get() = ownAndChildText.take(40).ifBlank { viewId }
    }

    companion object {
        private const val MAX_TREE_DEPTH = 24
        private const val MAX_NODES_PER_WINDOW = 450

        private val WIFI_KEYWORDS = listOf("wi-fi", "wifi", "wlan")
        private val WIFI_EXCLUDES = listOf(
            "hotspot", "điểm phát sóng", "tether", "wi-fi calling", "gọi qua wi-fi", "vowifi", "direct", "scanner", "signal"
        )

        private val MOBILE_DATA_KEYWORDS = listOf(
            "mobile data", "dữ liệu di động", "mạng di động", "cellular data", "mobile network"
        )
        private val MOBILE_DATA_EXCLUDES = listOf(
            "saver", "tiết kiệm", "hotspot", "roaming", "chuyển vùng"
        )

        private val BLUETOOTH_KEYWORDS = listOf("bluetooth")
        private val BLUETOOTH_EXCLUDES = listOf("tether", "chia sẻ", "audio", "headset", "earbuds")
        private val NFC_KEYWORDS = listOf("nfc")
        private val INTERNET_TILE_KEYWORDS = listOf("internet", "mạng và internet")
        private val DONE_KEYWORDS = listOf("done", "xong", "hoàn tất", "đóng")
        private val CONFIRM_DATA_KEYWORDS = listOf("turn on", "turn off", "bật", "tắt", "ok", "đồng ý")
        private val CANCEL_KEYWORDS = listOf("cancel", "hủy", "huỷ")

        fun normalizeHyphens(input: String): String =
            input
                .replace('\u2010', '-')
                .replace('\u2011', '-')
                .replace('\u2012', '-')
                .replace('\u2013', '-')
                .replace('\u2212', '-')

        /** Pure keyword matcher exposed for unit testing. */
        fun matchesTargetKeywords(
            target: ToggleTarget,
            text: String,
            viewId: String
        ): Boolean {
            val t = normalizeHyphens(text).lowercase().trim()
            val id = viewId.lowercase()
            return when (target) {
                ToggleTarget.WIFI -> {
                    val isCombinedInternetTile = t.startsWith("internet") ||
                        t.startsWith("mạng và internet") ||
                        id.contains("internet")
                    if (isCombinedInternetTile ||
                        matchesAny(t, WIFI_EXCLUDES) ||
                        id.contains("hotspot") ||
                        id.contains("tether")
                    ) {
                        false
                    } else {
                        matchesAny(t, WIFI_KEYWORDS) ||
                            id.endsWith("/wifi") ||
                            id.contains("qs_wifi") ||
                            id.contains("wifi_tile") ||
                            id.contains("wlan")
                    }
                }
                ToggleTarget.MOBILE_DATA -> {
                    val isCombinedInternetTile = t.startsWith("internet") ||
                        t.startsWith("mạng và internet") ||
                        id.contains("internet")
                    if (isCombinedInternetTile || matchesAny(t, MOBILE_DATA_EXCLUDES) || id.contains("saver")) {
                        false
                    } else {
                        matchesAny(t, MOBILE_DATA_KEYWORDS) ||
                            id.contains("mobile_data") ||
                            id.contains("cell_tile") ||
                            id.endsWith("/cell") ||
                            id.contains("data_tile")
                    }
                }
                ToggleTarget.BLUETOOTH -> {
                    if (matchesAny(t, BLUETOOTH_EXCLUDES) || id.contains("tether")) {
                        false
                    } else {
                        matchesAny(t, BLUETOOTH_KEYWORDS) ||
                            id.contains("bluetooth") ||
                            id.endsWith("/bt")
                    }
                }
                ToggleTarget.NFC -> {
                    matchesAny(t, NFC_KEYWORDS) || id.contains("nfc")
                }
            }
        }

        private fun matchesAny(haystack: String, needles: List<String>): Boolean {
            if (haystack.isEmpty()) return false
            return needles.any { haystack.contains(it) }
        }
    }
}
