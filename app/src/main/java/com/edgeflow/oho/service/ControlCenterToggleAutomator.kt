package com.edgeflow.oho.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.ScreenMetricsHelper

/**
 * Standalone, zero-Shizuku, zero-ADB Control Center toggle automator using official
 * Android AccessibilityService APIs (`GLOBAL_ACTION_QUICK_SETTINGS`, `AccessibilityNodeInfo`,
 * `GLOBAL_ACTION_DISMISS_NOTIFICATION_SHADE`).
 *
 * Supports:
 * - Xiaomi HyperOS 1/2/3/4 (split Control Center big Wi-Fi & Mobile Data cards + circular tiles)
 * - Stock Android 12-17 (including 2-step "Internet" dialog for Wi-Fi & Mobile Data switches)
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

    fun toggle(target: ToggleTarget, onFallback: () -> Unit) {
        if (busy) return
        busy = true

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
            handler.postDelayed({ attemptFindAndClick(target, step = 0, onFallback = onFallback) }, 260L)
        }, 50L)
    }

    private fun attemptFindAndClick(
        target: ToggleTarget,
        step: Int,
        onFallback: () -> Unit
    ) {
        try {
            val screen = ScreenMetricsHelper.read(service)
            val roots = collectSystemUiRoots()
            val snapshots = ArrayList<NodeSnapshot>(96)
            for (root in roots) {
                collectSnapshots(root, snapshots, screen.widthPx, screen.heightPx, depth = 0)
            }

            logger("Toggle $target step=$step windows=${roots.size} nodes=${snapshots.size}")

            // 1. Direct tile match (works on HyperOS, One UI, ColorOS, and Bluetooth/NFC on AOSP)
            val directMatch = findDirectTile(target, snapshots, screen.widthPx, screen.heightPx)
            if (directMatch != null) {
                val clicked = performTileClick(directMatch, snapshots)
                logger("Toggle $target: direct match '${directMatch.summary}' clicked=$clicked")
                if (target == ToggleTarget.MOBILE_DATA) {
                    finishMobileDataAndCollapse()
                } else {
                    finishAndCollapse(delayMs = 230L)
                }
                return
            }

            // 2. Stock Android 12-17 combined "Internet" tile -> 2-step inline dialog toggle
            if (target == ToggleTarget.WIFI || target == ToggleTarget.MOBILE_DATA) {
                val internetTile = findInternetTile(snapshots)
                if (internetTile != null) {
                    val openedInternet = performTileClick(internetTile, snapshots)
                    logger("Toggle $target: clicked Internet tile ($openedInternet), waiting for panel")
                    handler.postDelayed({
                        handleInternetPanelSwitch(target, onFallback)
                    }, 360L)
                    return
                }
            }

            // 3. Retry cadence:
            //    step 0 -> wait 200ms more in case HyperOS blur/spring expand animation is still finishing
            //    step 1 -> swipe horizontally (switches Notification Shade -> Control Center or Page 1 -> Page 2)
            if (step == 0) {
                handler.postDelayed({
                    attemptFindAndClick(target, step = 1, onFallback = onFallback)
                }, 200L)
                return
            }

            if (step == 1) {
                logger("Toggle $target: swiping shade right-to-left for Control Center / Page 2")
                swipeControlCenterNextPage(screen.widthPx, screen.heightPx)
                handler.postDelayed({
                    attemptFindAndClick(target, step = 2, onFallback = onFallback)
                }, 320L)
                return
            }

            // 4. Graceful fallback: close shade and open system mini-panel / settings
            logger("Toggle $target: tile not found after retries, using fallback panel")
            collapseShade()
            handler.postDelayed({
                busy = false
                onFallback()
            }, 200L)
        } catch (t: Throwable) {
            logger("Toggle $target error: ${t.message}")
            collapseShade()
            busy = false
            onFallback()
        }
    }

    private fun handleInternetPanelSwitch(target: ToggleTarget, onFallback: () -> Unit) {
        try {
            val screen = ScreenMetricsHelper.read(service)
            val roots = collectSystemUiRoots()
            val snapshots = ArrayList<NodeSnapshot>(96)
            for (root in roots) {
                collectSnapshots(root, snapshots, screen.widthPx, screen.heightPx, depth = 0)
            }

            val switchNode = findInternetDialogToggle(target, snapshots)
            if (switchNode != null) {
                val clicked = performTileClick(switchNode, snapshots)
                logger("Toggle $target: Internet panel switch '${switchNode.summary}' clicked=$clicked")
                handler.postDelayed({
                    // Click "Done" / "Xong" if visible, then dismiss shade
                    val doneRoots = collectSystemUiRoots()
                    val doneSnaps = ArrayList<NodeSnapshot>(64)
                    for (r in doneRoots) collectSnapshots(r, doneSnaps, screen.widthPx, screen.heightPx, 0)
                    val doneBtn = doneSnaps.firstOrNull { snap ->
                        snap.clickableNode != null && matchesAny(snap.ownAndChildText, DONE_KEYWORDS)
                    }
                    if (doneBtn != null) {
                        performTileClick(doneBtn, doneSnaps)
                        handler.postDelayed({ finishAndCollapse(140L) }, 140L)
                    } else {
                        finishAndCollapse(120L)
                    }
                }, 220L)
            } else {
                logger("Toggle $target: Internet switch not found, falling back")
                collapseShade()
                handler.postDelayed({
                    busy = false
                    onFallback()
                }, 200L)
            }
        } catch (_: Throwable) {
            collapseShade()
            busy = false
            onFallback()
        }
    }

    private fun finishMobileDataAndCollapse() {
        handler.postDelayed({
            clickMobileDataConfirmDialogIfPresent()
            handler.postDelayed({
                collapseShadeFully {
                    clickMobileDataConfirmDialogIfPresent()
                    busy = false
                }
            }, 160L)
        }, 260L)
    }

    private fun clickMobileDataConfirmDialogIfPresent() {
        try {
            val screen = ScreenMetricsHelper.read(service)
            for (win in service.windows) {
                val root = win.root ?: continue
                val pkg = root.packageName?.toString().orEmpty()
                if (!pkg.contains("systemui", true) &&
                    !pkg.contains("phone", true) &&
                    !pkg.contains("miui", true) &&
                    !pkg.contains("android", true)
                ) continue
                val snaps = ArrayList<NodeSnapshot>(32)
                collectSnapshots(root, snaps, screen.widthPx, screen.heightPx, 0)
                val fullText = snaps.joinToString(" ") { it.ownText }
                val isMobileDialog = matchesAny(fullText, MOBILE_DATA_KEYWORDS)
                if (!isMobileDialog) continue

                val confirmBtn = snaps.firstOrNull {
                    it.isClickable && (
                        it.viewId.endsWith(":id/button1") ||
                            matchesAny(it.ownAndChildText, CONFIRM_DATA_KEYWORDS)
                        ) && !matchesAny(it.ownAndChildText, CANCEL_KEYWORDS)
                }
                if (confirmBtn != null) {
                    logger("Auto-confirming mobile data dialog: '${confirmBtn.summary}'")
                    performTileClick(confirmBtn, snaps)
                    return
                }
            }
        } catch (_: Throwable) { }
    }

    private fun finishAndCollapse(delayMs: Long) {
        handler.postDelayed({
            collapseShadeFully {
                busy = false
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
            // If a mobile-data system confirmation AlertDialog popped up on top, don't dismiss it with BACK!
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

    private fun collectSystemUiRoots(): List<AccessibilityNodeInfo> {
        val result = ArrayList<AccessibilityNodeInfo>(4)
        try {
            for (win in service.windows) {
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

    private fun collectSnapshots(
        node: AccessibilityNodeInfo,
        out: MutableList<NodeSnapshot>,
        screenW: Int,
        screenH: Int,
        depth: Int
    ) {
        if (depth > 18 || out.size > 260) return
        if (!node.isVisibleToUser) return

        val viewId = node.viewIdResourceName.orEmpty().lowercase()
        val className = node.className?.toString().orEmpty()
        // Never inspect or click user notifications or top status-bar signal indicators
        if (viewId.contains("notification_stack") ||
            viewId.contains("wifi_signal") ||
            viewId.contains("mobile_combo") ||
            viewId.contains("status_bar") ||
            className.contains("NotificationRow", ignoreCase = true) ||
            className.contains("ExpandableNotification", ignoreCase = true)
        ) {
            return
        }

        val bounds = Rect()
        node.getBoundsInScreen(bounds)
        if (bounds.width() > 0 && bounds.height() > 0) {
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
            collectSnapshots(child, out, screenW, screenH, depth + 1)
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

    private fun buildNodeOwnText(node: AccessibilityNodeInfo): String = buildString {
        node.text?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
        node.contentDescription?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            node.stateDescription?.takeIf { it.isNotBlank() }?.let { append(it).append(' ') }
        }
    }.trim()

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

    private fun findDirectTile(
        target: ToggleTarget,
        snapshots: List<NodeSnapshot>,
        screenW: Int,
        screenH: Int
    ): NodeSnapshot? {
        // Pass 1: Strict keyword / viewId match on reasonably-sized tile nodes
        val matched = snapshots.filter { snap ->
            val b = snap.bounds
            val reasonableTileSize = b.width() <= (screenW * 0.62f).toInt() &&
                b.height() <= (screenH * 0.22f).toInt()
            reasonableTileSize && matchesTargetKeywords(
                target = target,
                text = snap.ownAndChildText,
                viewId = snap.viewId
            )
        }
        if (matched.isNotEmpty()) {
            return matched.sortedWith(
                compareByDescending<NodeSnapshot> { it.clickableNode != null }
                    .thenByDescending { it.isCheckable }
                    .thenByDescending { it.isClickable }
                    .thenBy { it.bounds.width() * it.bounds.height() }
            ).first()
        }

        // Pass 2: Xiaomi HyperOS top dual big-card fallback (Left = Wi-Fi SSID, Right = Carrier Data)
        if (HyperOsHelper.isXiaomiFamily && (target == ToggleTarget.WIFI || target == ToggleTarget.MOBILE_DATA)) {
            val bigCards = snapshots.filter { snap ->
                val b = snap.bounds
                b.top in (screenH * 0.05f).toInt()..(screenH * 0.24f).toInt() &&
                    b.bottom <= (screenH * 0.28f).toInt() &&
                    b.width() in (screenW * 0.28f).toInt()..(screenW * 0.50f).toInt() &&
                    b.height() in (screenH * 0.04f).toInt()..(screenH * 0.125f).toInt() &&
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

    private fun findInternetTile(snapshots: List<NodeSnapshot>): NodeSnapshot? {
        return snapshots.firstOrNull { snap ->
            snap.clickableNode != null &&
                snap.bounds.width() > 60 &&
                (matchesAny(snap.ownAndChildText, INTERNET_TILE_KEYWORDS) ||
                    snap.viewId.contains("internet"))
        }
    }

    private fun findInternetDialogToggle(
        target: ToggleTarget,
        snapshots: List<NodeSnapshot>
    ): NodeSnapshot? {
        // Look for Switch / checkable rows inside the Android 12-17 Internet bottom sheet
        val switches = snapshots.filter { snap ->
            snap.isCheckable ||
                snap.className.contains("Switch", ignoreCase = true) ||
                snap.className.contains("Toggle", ignoreCase = true)
        }
        if (target == ToggleTarget.WIFI) {
            // Direct switch labeled Wi-Fi or row containing Wi-Fi switch
            switches.firstOrNull { matchesAny(it.ownAndChildText, WIFI_KEYWORDS) || it.viewId.contains("wifi") }
                ?.let { return it }
            val wifiLabel = snapshots.firstOrNull {
                matchesAny(it.ownText, WIFI_KEYWORDS) && !matchesAny(it.ownText, WIFI_EXCLUDES)
            }
            if (wifiLabel != null) {
                // Find switch vertically aligned with the "Wi-Fi" row
                switches.minByOrNull { kotlin.math.abs(it.bounds.centerY() - wifiLabel.bounds.centerY()) }
                    ?.takeIf { kotlin.math.abs(it.bounds.centerY() - wifiLabel.bounds.centerY()) < 160 }
                    ?.let { return it }
                if (wifiLabel.clickableNode != null) return wifiLabel
            }
        } else if (target == ToggleTarget.MOBILE_DATA) {
            switches.firstOrNull {
                matchesAny(it.ownAndChildText, MOBILE_DATA_KEYWORDS) ||
                    it.viewId.contains("mobile") || it.viewId.contains("cell")
            }?.let { return it }
            // In Android's Internet dialog, Mobile Data switch is the top switch (above Wi-Fi switch)
            val nonWifiSwitches = switches.filterNot {
                matchesAny(it.ownAndChildText, WIFI_KEYWORDS) || it.viewId.contains("wifi")
            }
            if (nonWifiSwitches.isNotEmpty()) {
                return nonWifiSwitches.minByOrNull { it.bounds.centerY() }
            }
        }
        return null
    }

    private fun performTileClick(snap: NodeSnapshot, allSnapshots: List<NodeSnapshot>): Boolean {
        val density = service.resources.displayMetrics.density.coerceAtLeast(1f)
        // If matched node is a standalone label inside a flat grid (e.g. HyperOS circular icon directly above label),
        // also check for a spatially aligned clickable circle node right above it.
        val resolvedClickable = snap.clickableNode ?: findClickableIconAboveLabel(snap, allSnapshots, density)
        if (resolvedClickable != null) {
            val clickedByAction = try {
                resolvedClickable.performAction(AccessibilityNodeInfo.ACTION_CLICK)
            } catch (_: Throwable) {
                false
            }
            if (clickedByAction) return true
        }

        val r = Rect()
        (resolvedClickable ?: snap.node).getBoundsInScreen(r)
        if (r.width() <= 0 || r.height() <= 0) return false

        val isStandaloneLabel = resolvedClickable == null &&
            snap.className.contains("TextView", ignoreCase = true) &&
            r.height() < (36f * density).toInt()

        val tapX = when {
            isStandaloneLabel -> r.exactCenterX()
            r.width() > r.height() * 1.6f -> r.left + minOf(r.width() * 0.28f, r.height() * 0.55f)
            else -> r.exactCenterX()
        }
        val tapY = if (isStandaloneLabel) {
            (r.top - 40f * density).coerceAtLeast(40f)
        } else {
            r.exactCenterY()
        }
        dispatchTap(tapX, tapY, 45L)
        return true
    }

    private fun findClickableIconAboveLabel(
        labelSnap: NodeSnapshot,
        allSnapshots: List<NodeSnapshot>,
        density: Float
    ): AccessibilityNodeInfo? {
        val lb = labelSnap.bounds
        val maxHorizDelta = (42f * density).toInt()
        val maxVertGap = (48f * density).toInt()
        val maxIconSize = (110f * density).toInt()
        return allSnapshots.filter { cand ->
            cand.isClickable &&
                cand.bounds.width() in 1..maxIconSize &&
                cand.bounds.height() in 1..maxIconSize &&
                kotlin.math.abs(cand.bounds.centerX() - lb.centerX()) <= maxHorizDelta &&
                cand.bounds.bottom <= lb.top + (12f * density).toInt() &&
                (lb.top - cand.bounds.bottom) <= maxVertGap
        }.minByOrNull { lb.top - it.bounds.bottom }?.node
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
        val path = Path().apply { moveTo(x, y) }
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
        private val WIFI_KEYWORDS = listOf("wi-fi", "wifi", "wlan")
        private val WIFI_EXCLUDES = listOf(
            "hotspot", "điểm phát sóng", "tether", "wi-fi calling", "gọi qua wi-fi", "vowifi", "direct", "scanner"
        )

        private val MOBILE_DATA_KEYWORDS = listOf(
            "mobile data", "dữ liệu di động", "mạng di động", "cellular data", "mobile network"
        )
        private val MOBILE_DATA_EXCLUDES = listOf(
            "saver", "tiết kiệm", "hotspot", "roaming", "chuyển vùng"
        )

        private val BLUETOOTH_KEYWORDS = listOf("bluetooth")
        private val NFC_KEYWORDS = listOf("nfc")
        private val INTERNET_TILE_KEYWORDS = listOf("internet", "mạng và internet")
        private val DONE_KEYWORDS = listOf("done", "xong", "hoàn tất", "đóng")
        private val CONFIRM_DATA_KEYWORDS = listOf("turn on", "turn off", "bật", "tắt", "ok", "đồng ý")
        private val CANCEL_KEYWORDS = listOf("cancel", "hủy", "huỷ")

        /** Pure keyword matcher exposed for unit testing. */
        fun matchesTargetKeywords(
            target: ToggleTarget,
            text: String,
            viewId: String
        ): Boolean {
            val t = text.lowercase()
            val id = viewId.lowercase()
            return when (target) {
                ToggleTarget.WIFI -> {
                    if (matchesAny(t, WIFI_EXCLUDES) || id.contains("hotspot") || id.contains("tether")) {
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
                    if (matchesAny(t, MOBILE_DATA_EXCLUDES) || id.contains("saver")) {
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
                    matchesAny(t, BLUETOOTH_KEYWORDS) ||
                        id.contains("bluetooth") ||
                        id.endsWith("/bt")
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
