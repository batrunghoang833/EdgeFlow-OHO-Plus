package com.edgeflow.oho.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.quicksettings.TileService
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper

class KeepAliveActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val repo = EdgeFlowApp.from(context).repository
        when (intent?.action) {
            ACTION_TOGGLE_PAUSE -> {
                repo.update { it.copy(paused = !it.paused) }
                KeepAliveService.sync(context, repo.config.value)
            }
            ACTION_RESTORE_ACCESSIBILITY -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(KeepAliveService.BANK_NOTIFICATION_ID)
                KeepAliveService.stopBankWatch(context)
                repo.update { it.copy(masterEnabled = true, paused = false) }
                if (!SecureSettingsHelper.restoreAccessibility(context)) {
                    HyperOsHelper.openAccessibilitySettings(context)
                } else {
                    KeepAliveService.sync(context, repo.config.value)
                }
            }
        }
        try {
            TileService.requestListeningState(context, ComponentName(context, EdgeFlowTileService::class.java))
        } catch (_: Throwable) { }
    }

    companion object {
        const val ACTION_TOGGLE_PAUSE = "com.edgeflow.oho.ACTION_TOGGLE_PAUSE"
        const val ACTION_RESTORE_ACCESSIBILITY = "com.edgeflow.oho.ACTION_RESTORE_ACCESSIBILITY"
    }
}
