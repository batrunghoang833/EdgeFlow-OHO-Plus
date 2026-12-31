package com.edgeflow.oho.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper

class KeepAliveActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            ACTION_TOGGLE_PAUSE -> {
                val repo = EdgeFlowApp.from(context).repository
                repo.update { it.copy(paused = !it.paused) }
                KeepAliveService.sync(context, repo.config.value)
            }
            ACTION_RESTORE_ACCESSIBILITY -> {
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                nm?.cancel(KeepAliveService.BANK_NOTIFICATION_ID)
                if (!SecureSettingsHelper.restoreAccessibility(context)) {
                    HyperOsHelper.openAccessibilitySettings(context)
                }
            }
        }
    }

    companion object {
        const val ACTION_TOGGLE_PAUSE = "com.edgeflow.oho.ACTION_TOGGLE_PAUSE"
        const val ACTION_RESTORE_ACCESSIBILITY = "com.edgeflow.oho.ACTION_RESTORE_ACCESSIBILITY"
    }
}
