package com.edgeflow.oho.service

import android.app.KeyguardManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.quicksettings.TileService
import androidx.core.app.NotificationCompat
import com.edgeflow.oho.EdgeFlowApp
import com.edgeflow.oho.R
import com.edgeflow.oho.core.compat.PermissionChecker
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.ui.MainActivity

/**
 * Ultra-lightweight Foreground Service (`specialUse` compliant for Android 14–17):
 * 1. Keeps EdgeFlow alive on HyperOS with a 1-tap Pause/Resume notification.
 * 2. When Bank / VNeID Mode disables `EdgeFlowAccessibilityService`, optionally runs a
 *    lightweight `UsageStatsManager` exit watcher (0% CPU when inactive) so the moment
 *    the bank app leaves full screen (Home, Recents, App Switch, Split/Floating Window),
 *    EdgeFlow automatically re-enables its `AccessibilityService` via `WRITE_SECURE_SETTINGS`!
 */
class KeepAliveService : Service() {

    private val handler = Handler(Looper.getMainLooper())
    private var watchingBankExit = false
    private var watchStartWallMs = 0L
    private var watchStartUptimeMs = 0L
    private var lastCursorWallMs = 0L
    private var lastProcessedEventTs = 0L
    private var hasEnteredBank = false
    private var launchGraceUntilUptimeMs = 0L
    private var currentTopPackage = ""
    private var currentTopClassName = ""
    private var exitedBankSinceUptimeMs = 0L
    private var exitedDebounceMs = 420L

    private val bankPollRunnable = object : Runnable {
        override fun run() {
            if (!watchingBankExit) return
            try {
                pollBankExitOnce()
            } catch (_: Throwable) { }
            if (watchingBankExit) {
                handler.postDelayed(this, POLL_INTERVAL_MS)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val repo = EdgeFlowApp.from(this).repository
        val config = repo.config.value

        when (intent?.action) {
            ACTION_WATCH_BANK_EXIT -> {
                val initialBankPkg = intent.getStringExtra(EXTRA_BANK_PACKAGE).orEmpty()
                val launchingDeferred = intent.getBooleanExtra(EXTRA_LAUNCHING_DEFERRED, false)
                beginBankExitWatch(config, initialBankPkg, launchingDeferred)
                return START_STICKY
            }
            ACTION_STOP_BANK_WATCH -> {
                stopBankExitWatch()
                if (!shouldRunNormalKeepAlive(this, config)) {
                    stopSelf()
                    return START_NOT_STICKY
                }
            }
        }

        if (!watchingBankExit) {
            promoteToForegroundOrStop(buildNotification(this, config), stopOnFailure = true)
        }
        return START_STICKY
    }

    override fun onDestroy() {
        stopBankExitWatch()
        super.onDestroy()
    }

    private fun beginBankExitWatch(
        config: EdgeFlowConfig,
        initialBankPkg: String,
        launchingDeferred: Boolean
    ) {
        handler.removeCallbacks(bankPollRunnable)
        val nowWall = System.currentTimeMillis()
        val nowUptime = SystemClock.uptimeMillis()

        watchingBankExit = true
        watchStartWallMs = nowWall
        watchStartUptimeMs = nowUptime
        lastCursorWallMs = nowWall - 120L
        lastProcessedEventTs = nowWall - 120L
        hasEnteredBank = initialBankPkg.isNotBlank() && !launchingDeferred
        launchGraceUntilUptimeMs = if (launchingDeferred) nowUptime + 2600L else nowUptime + 350L
        currentTopPackage = initialBankPkg
        currentTopClassName = ""
        exitedBankSinceUptimeMs = 0L
        exitedDebounceMs = 420L

        // Cancel separate static bank notification if present; foreground notification takes over cleanly
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        if (PermissionChecker.hasNotificationPermission(this)) {
            nm?.cancel(BANK_NOTIFICATION_ID)
            promoteToForegroundOrStop(buildBankWatchNotification(this, autoWatch = true), stopOnFailure = false)
        }

        handler.postDelayed(bankPollRunnable, POLL_INTERVAL_MS)
    }

    private fun stopBankExitWatch() {
        watchingBankExit = false
        handler.removeCallbacks(bankPollRunnable)
    }

    private fun pollBankExitOnce() {
        val app = EdgeFlowApp.from(this)
        val cfg = app.repository.config.value

        // Stop watching if Accessibility is already back ON or timeout exceeded (30 min)
        if (PermissionChecker.isAccessibilityEnabled(this)) {
            finishBankWatchAndSync(cfg, restoredNow = false)
            return
        }
        val nowUptime = SystemClock.uptimeMillis()
        if (nowUptime - watchStartUptimeMs > MAX_WATCH_DURATION_MS ||
            !SecureSettingsHelper.hasPermission(this) ||
            !PermissionChecker.hasUsageStatsPermission(this)
        ) {
            stopBankExitWatch()
            showBankModeRestoreNotification(this)
            if (!shouldRunNormalKeepAlive(this, cfg)) stopSelf()
            return
        }

        val usm = getSystemService(Context.USAGE_STATS_SERVICE) as? UsageStatsManager ?: return
        val nowWall = System.currentTimeMillis()
        val queryStart = (lastCursorWallMs - 200L).coerceAtLeast(watchStartWallMs - 150L)
        val events = usm.queryEvents(queryStart, nowWall)
        lastCursorWallMs = nowWall

        val bankPkgs = cfg.bankPackages
        val ev = UsageEvents.Event()
        while (events != null && events.hasNextEvent()) {
            events.getNextEvent(ev)
            if (ev.timeStamp <= lastProcessedEventTs) continue
            lastProcessedEventTs = ev.timeStamp
            val pkg = ev.packageName ?: continue

            when (ev.eventType) {
                UsageEvents.Event.ACTIVITY_RESUMED -> {
                    if (pkg in bankPkgs) {
                        hasEnteredBank = true
                        currentTopPackage = pkg
                        currentTopClassName = ev.className.orEmpty()
                        exitedBankSinceUptimeMs = 0L
                    } else if (!isTransientOverlayPackage(pkg)) {
                        currentTopPackage = pkg
                        currentTopClassName = ev.className.orEmpty()
                        if (hasEnteredBank && nowUptime >= launchGraceUntilUptimeMs) {
                            if (exitedBankSinceUptimeMs == 0L) {
                                exitedBankSinceUptimeMs = nowUptime
                                exitedDebounceMs = 420L
                            }
                        }
                    }
                }
                EVENT_ACTIVITY_STOPPED -> {
                    // Only trigger if the ACTUAL currently-resumed top bank Activity itself stopped
                    // (ignores delayed SplashActivity onStop after LoginActivity already resumed!)
                    val cls = ev.className.orEmpty()
                    val sameTopActivity = currentTopClassName.isEmpty() || cls == currentTopClassName
                    if (hasEnteredBank &&
                        pkg in bankPkgs &&
                        pkg == currentTopPackage &&
                        sameTopActivity &&
                        nowUptime >= launchGraceUntilUptimeMs &&
                        exitedBankSinceUptimeMs == 0L
                    ) {
                        exitedBankSinceUptimeMs = nowUptime
                        exitedDebounceMs = 720L
                    }
                }
            }
        }

        if (!hasEnteredBank || exitedBankSinceUptimeMs == 0L) return
        if (nowUptime - exitedBankSinceUptimeMs < exitedDebounceMs) return

        // Only auto-restore while screen is interactive & unlocked so locking screen inside a bank app
        // does not prematurely re-enable Accessibility while the bank app is still underneath the lockscreen
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager
        val km = getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        if (pm?.isInteractive == false || km?.isKeyguardLocked == true) {
            return
        }

        app.repository.log("BankMode", "Exited bank app (top=$currentTopPackage) -> auto-restoring Accessibility")
        app.repository.update { it.copy(masterEnabled = true, paused = false) }
        val restored = SecureSettingsHelper.restoreAccessibility(this)
        finishBankWatchAndSync(app.repository.config.value, restoredNow = restored)
    }

    private fun finishBankWatchAndSync(config: EdgeFlowConfig, restoredNow: Boolean) {
        stopBankExitWatch()
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        nm?.cancel(BANK_NOTIFICATION_ID)
        try {
            TileService.requestListeningState(this, ComponentName(this, EdgeFlowTileService::class.java))
        } catch (_: Throwable) { }

        if (restoredNow || PermissionChecker.isAccessibilityEnabled(this)) {
            if (shouldRunNormalKeepAlive(this, config)) {
                promoteToForegroundOrStop(buildNotification(this, config), stopOnFailure = false)
            } else {
                try { stopForeground(STOP_FOREGROUND_REMOVE) } catch (_: Throwable) { }
                stopSelf()
            }
        }
    }

    private fun promoteToForegroundOrStop(notification: android.app.Notification, stopOnFailure: Boolean) {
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
            if (stopOnFailure) stopSelf()
        }
    }

    companion object {
        private const val NOTIFICATION_ID = 4107
        const val BANK_NOTIFICATION_ID = 4108
        private const val POLL_INTERVAL_MS = 420L
        private const val MAX_WATCH_DURATION_MS = 30L * 60L * 1000L
        private const val EVENT_ACTIVITY_STOPPED = 23 // UsageEvents.Event.ACTIVITY_STOPPED (API 29+)

        const val ACTION_WATCH_BANK_EXIT = "com.edgeflow.oho.ACTION_WATCH_BANK_EXIT"
        const val ACTION_STOP_BANK_WATCH = "com.edgeflow.oho.ACTION_STOP_BANK_WATCH"
        private const val EXTRA_BANK_PACKAGE = "extra_bank_package"
        private const val EXTRA_LAUNCHING_DEFERRED = "extra_launching_deferred"

        private val TRANSIENT_OVERLAY_PACKAGES = setOf(
            "android",
            "com.android.systemui",
            "com.miui.securitycore",
            "com.miui.biometric",
            "com.xiaomi.biometric",
            "com.fingerprints.sensortesttool",
            "com.google.android.permissioncontroller",
            "com.android.permissioncontroller",
            "com.lbe.security.miui",
            "com.google.android.gms",
            "com.google.android.inputmethod.latin",
            "com.sohu.inputmethod.sogou.xiaomi",
            "com.baidu.input_mi",
            "com.touchtype.swiftkey",
            "com.samsung.android.honeyboard"
        )

        fun isTransientOverlayPackage(pkg: String): Boolean {
            if (pkg.isBlank()) return true
            if (pkg in TRANSIENT_OVERLAY_PACKAGES) return true
            return pkg.contains("inputmethod", ignoreCase = true) ||
                pkg.contains("biometric", ignoreCase = true) ||
                pkg.contains("permissioncontroller", ignoreCase = true)
        }

        fun startBankExitWatch(
            context: Context,
            activeBankPackage: String,
            launchingDeferred: Boolean = false
        ): Boolean {
            val intent = Intent(context, KeepAliveService::class.java).apply {
                action = ACTION_WATCH_BANK_EXIT
                putExtra(EXTRA_BANK_PACKAGE, activeBankPackage)
                putExtra(EXTRA_LAUNCHING_DEFERRED, launchingDeferred)
            }
            return try {
                if (PermissionChecker.hasNotificationPermission(context)) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
                true
            } catch (_: Throwable) {
                try {
                    context.startService(intent)
                    true
                } catch (_: Throwable) {
                    false
                }
            }
        }

        fun stopBankWatch(context: Context) {
            try {
                context.startService(
                    Intent(context, KeepAliveService::class.java).apply {
                        action = ACTION_STOP_BANK_WATCH
                    }
                )
            } catch (_: Throwable) { }
        }

        fun showBankModeRestoreNotification(context: Context) {
            if (!PermissionChecker.hasNotificationPermission(context)) return
            val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
            nm.notify(BANK_NOTIFICATION_ID, buildBankWatchNotification(context, autoWatch = false))
        }

        private fun buildBankWatchNotification(context: Context, autoWatch: Boolean) =
            NotificationCompat.Builder(context, EdgeFlowApp.CHANNEL_KEEP_ALIVE)
                .setSmallIcon(R.drawable.ic_tile_edgeflow)
                .setContentTitle(context.getString(R.string.notif_bank_title))
                .setContentText(
                    context.getString(
                        if (autoWatch) R.string.notif_bank_auto_text else R.string.notif_bank_text
                    )
                )
                .setOngoing(autoWatch)
                .setAutoCancel(!autoWatch)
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

        private fun shouldRunNormalKeepAlive(context: Context, config: EdgeFlowConfig): Boolean =
            config.masterEnabled &&
                config.keepAliveServiceEnabled &&
                PermissionChecker.hasNotificationPermission(context) &&
                PermissionChecker.isAccessibilityEnabled(context)

        fun sync(context: Context, config: EdgeFlowConfig) {
            if (!PermissionChecker.isAccessibilityEnabled(context)) return
            val shouldRun = shouldRunNormalKeepAlive(context, config)
            val intent = Intent(context, KeepAliveService::class.java)
            if (shouldRun) {
                try {
                    context.startForegroundService(intent)
                } catch (_: Throwable) { }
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
