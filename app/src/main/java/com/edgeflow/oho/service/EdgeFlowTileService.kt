package com.edgeflow.oho.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.R
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SecureSettingsHelper

/**
 * Quick Settings / HyperOS Control Center Tile for instant 1-tap Pause / Resume
 * AND 1-tap restore of Accessibility after Bank / VNeID mode
 * (prefers WRITE_SECURE_SETTINGS so no Shizuku/ADB stays enabled!).
 */
class EdgeFlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
        if (!PermissionChecker.isAccessibilityEnabled(this)) {
            if (!SecureSettingsHelper.restoreAccessibility(this)) {
                HyperOsHelper.openAccessibilitySettings(this)
            }
            updateTile()
            return
        }
        val repo = EdgeFlowApp.from(this).repository
        repo.update { cfg ->
            if (!cfg.masterEnabled) cfg.copy(masterEnabled = true, paused = false)
            else cfg.copy(paused = !cfg.paused)
        }
        KeepAliveService.sync(this, repo.config.value)
        updateTile()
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
