package com.edgeflow.oho.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.edgeflow.oho.EdgeFlowApp

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_LOCKED_BOOT_COMPLETED ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED
        ) {
            val cfg = EdgeFlowApp.from(context).repository.config.value
            KeepAliveService.sync(context, cfg)
        }
    }
}
