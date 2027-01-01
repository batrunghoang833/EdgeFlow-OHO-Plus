package com.edgeflow.oho.service

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.R
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SecureSettingsHelper

/**
 * Quick Settings / HyperOS Control Center Tile (`EdgeFlow OHO+`):
 * - When ON  -> Tapping genuinely turns OFF EdgeFlow's AccessibilityService (`disableSelf()` +
 *               `WRITE_SECURE_SETTINGS` removal) so VNeID & banking apps open with zero warnings!
 * - When OFF -> Tapping genuinely turns ON EdgeFlow's AccessibilityService in 0.1s via
 *               `WRITE_SECURE_SETTINGS` (no Shizuku, no Wireless Debugging, no Settings navigation!).
 */
class EdgeFlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        val repo = EdgeFlowApp.from(this).repository
        val currentlyEnabled = PermissionChecker.isAccessibilityEnabled(this)

        if (currentlyEnabled) {
            // Manual OFF from Control Center Tile: genuinely disable AccessibilityService (manual stay-off until user taps ON or opens & exits a bank app)
            val disabledViaSecure = SecureSettingsHelper.disableEdgeFlowAccessibility(this)
            val liveService = EdgeFlowAccessibilityService.instance
            if (liveService != null) {
                liveService.enterBankMode(launchPackage = null, watchForExit = false)
            } else if (!disabledViaSecure) {
                openAccessibilitySettingsFromTile()
            } else {
                KeepAliveService.showBankModeRestoreNotification(this)
                try { stopService(Intent(this, KeepAliveService::class.java)) } catch (_: Throwable) { }
            }
        } else {
            // Re-enable AccessibilityService in 1 tap via WRITE_SECURE_SETTINGS
            KeepAliveService.stopBankWatch(this)
            repo.update { it.copy(masterEnabled = true, paused = false) }
            if (!SecureSettingsHelper.restoreAccessibility(this)) {
                openAccessibilitySettingsFromTile()
            } else {
                KeepAliveService.sync(this, repo.config.value)
            }
        }
        updateTile()
    }

    @SuppressLint("StartActivityAndCollapseDeprecated")
    private fun openAccessibilitySettingsFromTile() {
        val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                val pi = PendingIntent.getActivity(
                    this,
                    99,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                startActivityAndCollapse(pi)
            } else {
                @Suppress("DEPRECATION")
                startActivityAndCollapse(intent)
            }
        } catch (_: Throwable) {
            try { startActivity(intent) } catch (_: Throwable) { }
        }
    }

    private fun updateTile() {
        val tile = qsTile ?: return
        val a11yOn = PermissionChecker.isAccessibilityEnabled(this)
        val cfg = EdgeFlowApp.from(this).repository.config.value
        val active = a11yOn && cfg.masterEnabled && !cfg.paused
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(
                when {
                    !a11yOn -> R.string.tile_bank_off
                    active -> R.string.tile_active
                    else -> R.string.tile_paused
                }
            )
        }
        tile.updateTile()
    }
}
