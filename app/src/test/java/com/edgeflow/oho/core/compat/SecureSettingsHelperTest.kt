package com.edgeflow.oho.core.compat

import com.edgeflow.oho.service.ControlCenterToggleAutomator
import com.edgeflow.oho.service.ControlCenterToggleAutomator.ToggleTarget
import com.edgeflow.oho.service.overlay.QuickToolsOverlay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "WLAN", "com.android.systemui:id/qs_wifi"))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi-Fi Hotspot", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.WIFI, "Wi-Fi calling", ""))

        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Mobile data, On", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Dữ liệu di động", ""))
        assertFalse(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.MOBILE_DATA, "Data Saver", ""))

        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.BLUETOOTH, "Bluetooth, On", ""))
        assertTrue(ControlCenterToggleAutomator.matchesTargetKeywords(ToggleTarget.NFC, "NFC", ""))
    }
}
