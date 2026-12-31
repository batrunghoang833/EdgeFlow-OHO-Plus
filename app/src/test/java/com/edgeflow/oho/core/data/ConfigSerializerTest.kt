package com.edgeflow.oho.core.data

import com.edgeflow.oho.core.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ConfigSerializerTest {

    @Test
    fun fullRoundTripPreservesAllSettings() {
        val original = EdgeFlowConfig(
            masterEnabled = true,
            paused = true,
            shortSwipeDistanceDp = 42f,
            longSwipeDistanceDp = 112f,
            longSwipeHoldMs = 310L,
            longSwipeTriggerOnHold = true,
            diagonalAngleDeg = 35f,
            cancelBackThresholdDp = 22f,
            verticalScrollPassthrough = false,
            animationStyle = AnimationStyle.BUBBLE_ICON,
            animationColorArgb = 0xFFFB7185L,
            animationSizePercent = 125,
            showActionHintLabel = false,
            shortHaptic = HapticStyle.STRONG,
            longHaptic = HapticStyle.MEDIUM,
            cancelHaptic = HapticStyle.LIGHT,
            keyboardMode = KeyboardMode.HIDE,
            landscapeMode = LandscapeMode.SHRINK,
            lockScreenMode = LockScreenMode.DISABLED,
            excludedPackages = setOf("com.tencent.tmgp.sgame", "com.miHoYo.GenshinImpact"),
            bankPackages = setOf("com.vnid", "com.mbmobile", "com.VCB"),
            dimExcludedInsteadOfHide = true,
            keepAliveServiceEnabled = false,
            themeMode = ThemeMode.DARK,
            language = AppLanguage.VI,
            quickToolItems = listOf(QuickToolItem.WIFI_PANEL, QuickToolItem.MOBILE_DATA_PANEL, QuickToolItem.BANK_MODE, QuickToolItem.NFC_PANEL),
            touchpad = TouchpadConfig(sensitivity = 2.2f, cursorSizeDp = 30f, padOpacityPercent = 72),
            quickLauncher = QuickLauncherConfig(
                apps = listOf("com.android.chrome", "org.telegram.messenger"),
                columns = 5,
                rows = 3,
                loopPages = false
            )
        )

        val json = ConfigSerializer.toJson(original)
        val decoded = ConfigSerializer.fromJsonOrNull(json)
        assertNotNull(decoded)
        assertEquals(original, decoded)
    }

    @Test
    fun invalidJsonReturnsNullSafely() {
        assertNull(ConfigSerializer.fromJsonOrNull("{broken"))
        assertNull(ConfigSerializer.fromJsonOrNull(""))
    }

    @Test
    fun partialJsonMergesMissingHandlesAndClampsOutOfRangeValues() {
        val partial = """
            {
              "shortSwipeDistanceDp": 5,
              "longSwipeDistanceDp": 999,
              "diagonalAngleDeg": 120,
              "animationStyle": "NON_EXISTENT_STYLE",
              "handles": [
                {
                  "id": "right_main",
                  "side": "RIGHT",
                  "slot": "MAIN",
                  "enabled": true,
                  "widthDp": 999,
                  "opacityPercent": -40
                }
              ]
            }
        """.trimIndent()
        val cfg = ConfigSerializer.fromJsonOrNull(partial)
        assertNotNull(cfg)
        cfg!!
        assertEquals(6, cfg.handles.size)
        assertEquals(18f, cfg.shortSwipeDistanceDp, 0.01f)
        assertEquals(200f, cfg.longSwipeDistanceDp, 0.01f)
        assertEquals(55f, cfg.diagonalAngleDeg, 0.01f)
        assertEquals(AnimationStyle.CURVED_LINE, cfg.animationStyle)
        val rm = cfg.handleById("right_main")!!
        assertEquals(32f, rm.widthDp, 0.01f)
        assertEquals(0, rm.opacityPercent)
        assertTrue(cfg.handleById("left_main")!!.enabled)
        // Missing bankPackages in v1 backup defaults cleanly to Vietnamese bank + VNeID preset
        assertTrue("com.vnid" in cfg.bankPackages)
        assertTrue("com.mbmobile" in cfg.bankPackages)
    }
}
