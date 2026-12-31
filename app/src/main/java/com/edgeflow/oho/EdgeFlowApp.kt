package com.edgeflow.oho

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.compat.ShizukuHelper
import com.edgeflow.oho.core.data.ConfigRepository

class EdgeFlowApp : Application() {

    lateinit var repository: ConfigRepository
        private set

    lateinit var appCatalog: AppCatalog
        private set

    override fun onCreate() {
        super.onCreate()
        repository = ConfigRepository(this)
        appCatalog = AppCatalog(this)
        ShizukuHelper.init(this)
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        val channel = NotificationChannel(
            CHANNEL_KEEP_ALIVE,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
            enableLights(false)
            enableVibration(false)
            setSound(null, null)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        const val CHANNEL_KEEP_ALIVE = "edgeflow_keep_alive"

        fun from(context: Context): EdgeFlowApp =
            context.applicationContext as EdgeFlowApp
    }
}
