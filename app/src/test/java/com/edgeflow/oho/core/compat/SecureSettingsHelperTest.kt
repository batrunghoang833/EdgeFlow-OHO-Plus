package com.edgeflow.oho.core.compat

import com.edgeflow.oho.core.data.ConfigSerializer
import com.edgeflow.oho.core.gesture.ContextRuleEvaluator
import com.edgeflow.oho.core.gesture.ContextSnapshot
import com.edgeflow.oho.core.gesture.HandleDisplayState
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.LandscapeMode
import com.edgeflow.oho.service.ControlCenterToggleAutomator
import com.edgeflow.oho.service.ControlCenterToggleAutomator.ToggleTarget
import com.edgeflow.oho.service.KeepAliveService
import com.edgeflow.oho.service.overlay.QuickToolsOverlay
import com.edgeflow.oho.service.overlay.RadialPieOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SecureSettingsHelperTest {

    @Test
    fun mergeAccessibilityServiceList_preservesExistingAndAvoidsDuplicates() {
        val target = "com.edgeflow.oho/com.edgeflow.oho.service.EdgeFlowAccessibilityService"
        assertEquals(target, SecureSettingsHelper.mergeAccessibilityServiceList("", target))
        assertEquals(target, SecureSettingsHelper.mergeAccessibilityServiceList("null", target))
        assertEquals(
            "com.other/.Svc:$target",
            SecureSettingsHelper.mergeAccessibilityServiceList("com.other/.Svc", target)
        )
        assertEquals(
            "com.other/.Svc:$target",
            SecureSettingsHelper.mergeAccessibilityServiceList("com.other/.Svc:$target", target)
        )
    }

    @Test
    fun removePackageFromAccessibilityList_removesEdgeFlowCleanly() {
        val target = "com.edgeflow.oho/com.edgeflow.oho.service.EdgeFlowAccessibilityService"
        assertEquals("", SecureSettingsHelper.removePackageFromAccessibilityList(target, "com.edgeflow.oho"))
        assertEquals(
            "com.other/.Svc",
            SecureSettingsHelper.removePackageFromAccessibilityList("com.other/.Svc:$target", "com.edgeflow.oho")
        )
        assertEquals(
            "com.a/.One:com.b/.Two",
            SecureSettingsHelper.removePackageFromAccessibilityList("com.a/.One:$target:com.b/.Two", "com.edgeflow.oho")
        )
    }

    @Test
    fun quickToolsVolumeStep_changesByTenPercentAndClamps() {
        assertEquals(10, QuickToolsOverlay.computeSteppedVolume(8, 15, +1))
        assertEquals(6, QuickToolsOverlay.computeSteppedVolume(8, 15, -1))
        assertEquals(60, QuickToolsOverlay.computeSteppedVolume(50, 100, +1))
        assertEquals(40, QuickToolsOverlay.computeSteppedVolume(50, 100, -1))
        assertEquals(100, QuickToolsOverlay.computeSteppedVolume(96, 100, +1))
        assertEquals(0, QuickToolsOverlay.computeSteppedVolume(4, 100, -1))
    }

    @Test
    fun controlCenterKeywordMatcher_matchesTargetsAndRejectsFalsePositives() {
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi-Fi, Connected to Dao Cong B", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi\u2011Fi", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "WLAN", "com.android.systemui:id/qs_wifi"))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Internet, AndroidWifi", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi-Fi Hotspot", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi-Fi calling", ""))

        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Mobile data, On", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Dữ liệu di động", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Internet, T-Mobile", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Data Saver", ""))

        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.BLUETOOTH, "Bluetooth, On", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.BLUETOOTH, "Bluetooth.", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.BLUETOOTH, "Bluetooth tethering", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.NFC, "NFC", ""))
    }

    @Test
    fun quickPanelAnchorPositioning_centersAtSwipePointAndClampsAtEdges() {
        // Middle swipe at Y=1400 with cardHeight=700 -> topMargin = 1050 (center = 1050 + 350 = 1400!)
        assertEquals(
            1050,
            QuickToolsOverlay.computeAnchoredTopMargin(
                anchorY = 1400f,
                cardHeight = 700,
                screenHeight = 2400,
                safeTop = 80,
                safeBottomPadding = 80
            )
        )
        // High swipe near top (Y=200) clamps cleanly to safeTop=80
        assertEquals(
            80,
            QuickToolsOverlay.computeAnchoredTopMargin(
                anchorY = 200f,
                cardHeight = 700,
                screenHeight = 2400,
                safeTop = 80,
                safeBottomPadding = 80
            )
        )
        // Low swipe near bottom (Y=2300) clamps cleanly to 2400 - 80 - 700 = 1620
        assertEquals(
            1620,
            QuickToolsOverlay.computeAnchoredTopMargin(
                anchorY = 2300f,
                cardHeight = 700,
                screenHeight = 2400,
                safeTop = 80,
                safeBottomPadding = 80
            )
        )
    }

    @Test
    fun bankExitWatcher_distinguishesTransientSystemOverlaysFromRealApps() {
        assertTrue(KeepAliveService.isTransientOverlayPackage("com.android.systemui"))
        assertTrue(KeepAliveService.isTransientOverlayPackage("com.miui.biometric"))
        assertTrue(KeepAliveService.isTransientOverlayPackage("com.google.android.permissioncontroller"))
        assertTrue(KeepAliveService.isTransientOverlayPackage("com.google.android.inputmethod.latin"))

        assertFalse(KeepAliveService.isTransientOverlayPackage("com.miui.home"))
        assertFalse(KeepAliveService.isTransientOverlayPackage("com.google.android.apps.nexuslauncher"))
        assertFalse(KeepAliveService.isTransientOverlayPackage("com.android.chrome"))
    }

    @Test
    fun landscapeConfigAndSerializer_preservesLandscapeWidthAndColumns() {
        val base = EdgeFlowConfig(
            autoRestoreAfterBankExit = true,
            quickToolsLandscapeColumns = 5,
            landscapeMode = LandscapeMode.ACTIVE_SEPARATE
        )
        val editedHandles = base.handles.map { it.copy(widthDp = 18f, landscapeWidthDp = 10f) }
        val cfg = base.copy(handles = editedHandles)

        val json = ConfigSerializer.toJson(cfg)
        val parsed = ConfigSerializer.fromJsonOrNull(json)
        assertNotNull(parsed)
        assertEquals(true, parsed!!.autoRestoreAfterBankExit)
        assertEquals(5, parsed.quickToolsLandscapeColumns)
        assertEquals(10f, parsed.handles.first().landscapeWidthDp, 0.01f)

        val portraitMetrics = ContextRuleEvaluator.computeHandleMetrics(
            handle = parsed.handles.first(),
            config = parsed,
            ctx = ContextSnapshot(isLandscape = false),
            screenHeightPx = 2400,
            density = 3f,
            topInsetPx = 60,
            bottomInsetPx = 40
        )
        val landscapeMetrics = ContextRuleEvaluator.computeHandleMetrics(
            handle = parsed.handles.first(),
            config = parsed,
            ctx = ContextSnapshot(isLandscape = true),
            screenHeightPx = 1080,
            density = 3f,
            topInsetPx = 0,
            bottomInsetPx = 40
        )
        assertEquals(54, portraitMetrics.widthPx) // 18dp * 3
        assertEquals(30, landscapeMetrics.widthPx) // 10dp * 3

        val disabledCfg = parsed.copy(landscapeMode = LandscapeMode.DISABLE)
        val hiddenMetrics = ContextRuleEvaluator.computeHandleMetrics(
            handle = disabledCfg.handles.first(),
            config = disabledCfg,
            ctx = ContextSnapshot(isLandscape = true),
            screenHeightPx = 1080,
            density = 3f,
            topInsetPx = 0,
            bottomInsetPx = 40
        )
        assertEquals(HandleDisplayState.HIDDEN, hiddenMetrics.displayState)
    }

    @Test
    fun radialPieOverlay_safeGeometryNeverCrashesInCompactLandscape() {
        val (radius, anchorY) = RadialPieOverlay.computeSafeGeometry(
            requestedRadiusPx = 510f, // 170dp at 3x density (would crash coerceIn on 1080px landscape!)
            anchorY = 200f,
            screenHeightPx = 1080,
            density = 3f
        )
        assertTrue(radius <= 540f - 102f)
        assertTrue(anchorY in radius..(1080f - radius))
    }
}
