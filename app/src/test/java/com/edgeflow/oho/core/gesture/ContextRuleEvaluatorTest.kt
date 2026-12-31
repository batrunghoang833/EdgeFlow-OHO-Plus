package com.edgeflow.oho.core.gesture

import com.edgeflow.oho.core.model.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ContextRuleEvaluatorTest {

    @Test
    fun pauseAndMasterDisableHideHandles() {
        val off = EdgeFlowConfig(masterEnabled = false)
        assertEquals(HandleDisplayState.HIDDEN, ContextRuleEvaluator.evaluateHandleState(off, ContextSnapshot()))

        val paused = EdgeFlowConfig(masterEnabled = true, paused = true)
        assertEquals(HandleDisplayState.HIDDEN, ContextRuleEvaluator.evaluateHandleState(paused, ContextSnapshot()))
    }

    @Test
    fun excludedAppsHideOrDimCorrectly() {
        val hideCfg = EdgeFlowConfig(excludedPackages = setOf("com.game.fps"), dimExcludedInsteadOfHide = false)
        assertEquals(
            HandleDisplayState.HIDDEN,
            ContextRuleEvaluator.evaluateHandleState(hideCfg, ContextSnapshot(foregroundPackage = "com.game.fps"))
        )

        val dimCfg = hideCfg.copy(dimExcludedInsteadOfHide = true)
        assertEquals(
            HandleDisplayState.DIMMED_EXCLUDED,
            ContextRuleEvaluator.evaluateHandleState(dimCfg, ContextSnapshot(foregroundPackage = "com.game.fps"))
        )
    }

    @Test
    fun keyboardAdjustMovesHandleAboveIme() {
        val cfg = EdgeFlowConfig(keyboardMode = KeyboardMode.ADJUST_ABOVE)
        val handle = cfg.handleById("right_main")!!
        val screenH = 2712 // Redmi Turbo 4 height
        val imeH = 980
        val metrics = ContextRuleEvaluator.computeHandleMetrics(
            handle = handle,
            config = cfg,
            ctx = ContextSnapshot(isKeyboardVisible = true, keyboardHeightPx = imeH),
            screenHeightPx = screenH,
            density = 2.78f,
            topInsetPx = 110,
            bottomInsetPx = 60
        )
        assertEquals(HandleDisplayState.VISIBLE, metrics.displayState)
        assertTrue(metrics.centerYPx + metrics.heightPx / 2 <= screenH - imeH)
    }

    @Test
    fun lockScreenSafeOnlyBlocksSensitiveActions() {
        val cfg = EdgeFlowConfig(lockScreenMode = LockScreenMode.SAFE_ONLY)
        val locked = ContextSnapshot(isLockScreenActive = true)
        assertTrue(ContextRuleEvaluator.isActionAllowedInContext(ActionType.FLASHLIGHT, cfg, locked))
        assertTrue(ContextRuleEvaluator.isActionAllowedInContext(ActionType.BACK, cfg, locked))
        assertFalse(ContextRuleEvaluator.isActionAllowedInContext(ActionType.LAUNCH_APP, cfg, locked))
        assertFalse(ContextRuleEvaluator.isActionAllowedInContext(ActionType.QUICK_LAUNCHER, cfg, locked))
    }

    @Test
    fun landscapeDisableAndShrinkWork() {
        val dis = EdgeFlowConfig(landscapeMode = LandscapeMode.DISABLE)
        assertEquals(HandleDisplayState.HIDDEN, ContextRuleEvaluator.evaluateHandleState(dis, ContextSnapshot(isLandscape = true)))

        val shrink = EdgeFlowConfig(landscapeMode = LandscapeMode.SHRINK)
        val handle = shrink.handleById("right_main")!!
        val normalM = ContextRuleEvaluator.computeHandleMetrics(handle, shrink, ContextSnapshot(), 2400, 3f, 80, 40)
        val landM = ContextRuleEvaluator.computeHandleMetrics(handle, shrink, ContextSnapshot(isLandscape = true), 1080, 3f, 0, 0)
        assertEquals(HandleDisplayState.VISIBLE, landM.displayState)
        assertTrue(landM.heightPx < normalM.heightPx)
    }
}
