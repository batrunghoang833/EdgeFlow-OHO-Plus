package com.edgeflow.oho.service

import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.R

/**
 * Quick Settings / HyperOS Control Center Tile for instant 1-tap Pause / Resume (great for gamers!).
 */
class EdgeFlowTileService : TileService() {

    override fun onStartListening() {
        super.onStartListening()
        updateTile()
    }

    override fun onClick() {
        super.onClick()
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
        val cfg = EdgeFlowApp.from(this).repository.config.value
        val active = cfg.masterEnabled && !cfg.paused
        tile.state = if (active) Tile.STATE_ACTIVE else Tile.STATE_INACTIVE
        tile.label = getString(R.string.tile_label)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            tile.subtitle = getString(if (active) R.string.tile_active else R.string.tile_paused)
        }
        tile.updateTile()
    }
}
