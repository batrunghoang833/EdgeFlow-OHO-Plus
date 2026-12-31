package com.edgeflow.oho.service

import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.R
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.ui.MainActivity

/**
 * Optional ultra-lightweight Foreground Service (`specialUse` compliant for Android 14–17)
 * helping HyperOS keep the process alive while giving users a 1-tap Pause/Resume notification.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val config = EdgeFlowApp.from(this).repository.config.value
        val notification = buildNotification(this, config)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (_: Throwable) {
            stopSelf()
        }
        return START_STICKY
    }

    companion object {
        private const val NOTIFICATION_ID = 4107
        const val BANK_NOTIFICATION_ID = 4108

        fun showBankModeRestoreNotification(context: Context) {
            if (!PermissionChecker.hasNotificationPermission(context)) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager ?: return
            val noti = NotificationCompat.Builder(context, EdgeFlowApp.CHANNEL_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_tile_edgeflow)
                .setContentTitle(context.getString(R.string.notif_bank_title))
                .setContentText(context.getString(R.string.notif_bank_text))
                .setAutoCancel(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(
                    PendingIntent.getBroadcast(
                        context,
                        20,
                        Intent(context, KeepAliveActionReceiver::class.java).apply {
                            action = KeepAliveActionReceiver.ACTION_RESTORE_ACCESSIBILITY
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .addAction(
                    0,
                    context.getString(R.string.notif_bank_restore),
                    PendingIntent.getBroadcast(
                        context,
                        21,
                        Intent(context, KeepAliveActionReceiver::class.java).apply {
                            action = KeepAliveActionReceiver.ACTION_RESTORE_ACCESSIBILITY
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .build()
            nm.notify(BANK_NOTIFICATION_ID, noti)
        }

        fun sync(context: Context, config: EdgeFlowConfig) {
            val shouldRun = config.masterEnabled &&
                config.keepAliveServiceEnabled &&
                PermissionChecker.hasNotificationPermission(context)
            val intent = Intent(context, KeepAliveService::class.java)
            if (shouldRun) {
                try {
                    context.startForegroundService(intent)
                } catch (_: Throwable) {
                    // Android 12+ background start restrictions: safely ignore until app opens
                }
            } else {
                try {
                    context.stopService(intent)
                } catch (_: Throwable) { }
            }
        }

        private fun buildNotification(context: Context, config: EdgeFlowConfig) =
            NotificationCompat.Builder(context, EdgeFlowApp.CHANNEL_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_tile_edgeflow)
                .setContentTitle(
                    context.getString(
                        if (config.paused) R.string.notif_title_paused else R.string.notif_title_active
                    )
                )
                .setContentText(
                    context.getString(
                        if (config.paused) R.string.notif_text_paused else R.string.notif_text_active
                    )
                )
                .setOngoing(true)
                .setSilent(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setContentIntent(
                    PendingIntent.getActivity(
                        context,
                        10,
                        Intent(context, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .addAction(
                    0,
                    context.getString(
                        if (config.paused) R.string.notif_action_resume else R.string.notif_action_pause
                    ),
                    PendingIntent.getBroadcast(
                        context,
                        11,
                        Intent(context, KeepAliveActionReceiver::class.java).apply {
                            action = KeepAliveActionReceiver.ACTION_TOGGLE_PAUSE
                        },
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                )
                .build()
    }
}
