package com.edgeflow.oho.core.compat

import com.edgeflow.oho.service.overlay.QuickToolsOverlay
import org.junit.Assert.assertEquals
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
    fun quickToolsVolumeStep_changesByTenPercentAndClamps() {
        // Max 15 (standard Android media stream): 10% rounds to 2 steps
        assertEquals(10, QuickToolsOverlay.computeSteppedVolume(8, 15, +1))
        assertEquals(6, QuickToolsOverlay.computeSteppedVolume(8, 15, -1))
        // Max 100: exactly +10 / -10
        assertEquals(60, QuickToolsOverlay.computeSteppedVolume(50, 100, +1))
        assertEquals(40, QuickToolsOverlay.computeSteppedVolume(50, 100, -1))
        // Clamping at boundaries
        assertEquals(100, QuickToolsOverlay.computeSteppedVolume(96, 100, +1))
        assertEquals(0, QuickToolsOverlay.computeSteppedVolume(4, 100, -1))
    }
}
