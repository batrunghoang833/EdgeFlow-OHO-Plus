package com.edgeflow.oho.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.edgeflow.oho.EdgeFlowApp

class KeepAliveActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == ACTION_TOGGLE_PAUSE) {
            val repo = EdgeFlowApp.from(context).repository
            repo.update { it.copy(paused = !it.paused) }
            KeepAliveService.sync(context, repo.config.value)
        }
    }

    companion object {
        const val ACTION_TOGGLE_PAUSE = "com.edgeflow.oho.ACTION_TOGGLE_PAUSE"
    }
}
