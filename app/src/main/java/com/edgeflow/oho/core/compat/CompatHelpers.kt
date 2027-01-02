package com.edgeflow.oho.core.compat

import android.Manifest
import android.accessibilityservice.AccessibilityServiceInfo
import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Insets
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.hardware.display.DisplayManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.util.DisplayMetrics
import android.util.LruCache
import android.view.Display
import android.view.Surface
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ScreenInfo(
    val widthPx: Int,
    val heightPx: Int,
    val density: Float,
    val isLandscape: Boolean,
    val topInsetPx: Int,
    val bottomInsetPx: Int
)

object ScreenMetricsHelper {
    @Suppress("DEPRECATION")
    fun read(context: Context): ScreenInfo {
        val dmService = context.getSystemService(Context.DISPLAY_SERVICE) as? DisplayManager
        val display = dmService?.getDisplay(Display.DEFAULT_DISPLAY)
        val displayCtx = if (display != null) {
            try { context.createDisplayContext(display) } catch (_: Throwable) { context }
        } else {
            context
        }
        val wm = (displayCtx.getSystemService(Context.WINDOW_SERVICE) as? WindowManager)
            ?: (context.getSystemService(Context.WINDOW_SERVICE) as WindowManager)
        val density = displayCtx.resources.displayMetrics.density
            .takeIf { it > 0f }
            ?: context.resources.displayMetrics.density.coerceAtLeast(1f)

        // Real display metrics from DisplayManagerService always reflect live orientation
        // even when called from a non-visual AccessibilityService while Auto-Rotate is OFF.
        val realDm = DisplayMetrics()
        val hasRealDm = try {
            if (display != null) {
                display.getRealMetrics(realDm)
                realDm.widthPixels > 0 && realDm.heightPixels > 0
            } else false
        } catch (_: Throwable) { false }

        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val maxBounds: Rect = wm.maximumWindowMetrics.bounds
            val curMetrics = wm.currentWindowMetrics
            val insets: Insets = curMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.statusBars() or WindowInsets.Type.displayCutout()
            )
            val navInsets: Insets = curMetrics.windowInsets.getInsetsIgnoringVisibility(
                WindowInsets.Type.navigationBars()
            )

            val rawW = if (hasRealDm) realDm.widthPixels else maxBounds.width()
            val rawH = if (hasRealDm) realDm.heightPixels else maxBounds.height()
            val rot = display?.rotation ?: Surface.ROTATION_0
            // Cross-check display rotation if a Service WindowManager lags behind an Activity-locked rotation
            val widthPx: Int
            val heightPx: Int
            if (hasRealDm) {
                widthPx = rawW.coerceAtLeast(1)
                heightPx = rawH.coerceAtLeast(1)
            } else {
                val expectLandscape = (rot == Surface.ROTATION_90 || rot == Surface.ROTATION_270)
                if (expectLandscape && rawW < rawH) {
                    widthPx = rawH.coerceAtLeast(1)
                    heightPx = rawW.coerceAtLeast(1)
                } else {
                    widthPx = rawW.coerceAtLeast(1)
                    heightPx = rawH.coerceAtLeast(1)
                }
            }
            val isLandscape = widthPx > heightPx
            ScreenInfo(
                widthPx = widthPx,
                heightPx = heightPx,
                density = if (hasRealDm && realDm.density > 0f) realDm.density else density,
                isLandscape = isLandscape,
                topInsetPx = insets.top.coerceIn(0, (heightPx * 0.2f).toInt()),
                bottomInsetPx = navInsets.bottom.coerceIn(0, (heightPx * 0.2f).toInt())
            )
        } else {
            if (!hasRealDm) {
                wm.defaultDisplay.getRealMetrics(realDm)
            }
            @SuppressLint("DiscouragedApi", "InternalInsetResource")
            val statusRes = context.resources.getIdentifier("status_bar_height", "dimen", "android")
            val topInset = if (statusRes > 0) context.resources.getDimensionPixelSize(statusRes) else 0
            ScreenInfo(
                widthPx = realDm.widthPixels.coerceAtLeast(1),
                heightPx = realDm.heightPixels.coerceAtLeast(1),
                density = realDm.density.coerceAtLeast(1f),
                isLandscape = realDm.widthPixels > realDm.heightPixels,
                topInsetPx = topInset,
                bottomInsetPx = 0
            )
        }
    }

    /**
     * Reads the device's real integer brightness ceiling from Android framework resources
     * (e.g. 4095 on Xiaomi Redmi Turbo 4 / HyperOS AMOLED panels, 255 on AOSP/Pixel).
     */
    @SuppressLint("DiscouragedApi")
    fun hardwareMaxBrightness(): Int {
        return try {
            val sysRes = Resources.getSystem()
            val resId = sysRes.getIdentifier("config_screenBrightnessSettingMaximum", "integer", "android")
            val max = if (resId != 0) sysRes.getInteger(resId) else 255
            if (max in 255..65535) max else 255
        } catch (_: Throwable) {
            255
        }
    }

    fun dpToPx(context: Context, dp: Float): Float =
        dp * context.resources.displayMetrics.density
}

object HyperOsHelper {
    val isXiaomiFamily: Boolean by lazy {
        val brand = (Build.MANUFACTURER + " " + Build.BRAND).lowercase()
        brand.contains("xiaomi") || brand.contains("redmi") || brand.contains("poco")
    }

    val hyperOsVersion: String? by lazy {
        getSystemProperty("ro.mi.os.version.name")
            ?: getSystemProperty("ro.miui.ui.version.name")
    }

    val deviceSummary: String
        get() = buildString {
            append(Build.MANUFACTURER.replaceFirstChar { it.uppercase() })
            append(" ")
            append(Build.MODEL)
            append(" · Android ")
            append(Build.VERSION.RELEASE)
            append(" (API ")
            append(Build.VERSION.SDK_INT)
            append(")")
            hyperOsVersion?.takeIf { it.isNotBlank() }?.let {
                append(" · ")
                append(it)
            }
        }

    @SuppressLint("PrivateApi")
    private fun getSystemProperty(key: String): String? {
        return try {
            val clazz = Class.forName("android.os.SystemProperties")
            val method = clazz.getMethod("get", String::class.java)
            (method.invoke(null, key) as? String)?.takeIf { it.isNotBlank() }
        } catch (_: Throwable) {
            null
        }
    }

    fun openAutoStartSettings(context: Context): Boolean {
        val candidates = listOf(
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.autostart.AutoStartManagementActivity"
                )
            ),
            Intent().setComponent(
                ComponentName(
                    "com.miui.securitycenter",
                    "com.miui.powercenter.PowerSettings"
                )
            )
        )
        for (intent in candidates) {
            if (tryStart(context, intent)) return true
        }
        return openAppDetails(context)
    }

    fun openXiaomiOtherPermissions(context: Context): Boolean {
        val candidates = listOf(
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.PermissionsEditorActivity"
                )
                putExtra("extra_pkgname", context.packageName)
            },
            Intent("miui.intent.action.APP_PERM_EDITOR").apply {
                setClassName(
                    "com.miui.securitycenter",
                    "com.miui.permcenter.permissions.AppPermissionsEditorActivity"
                )
                putExtra("extra_pkgname", context.packageName)
            }
        )
        for (intent in candidates) {
            if (tryStart(context, intent)) return true
        }
        return openAppDetails(context)
    }

    fun openBatterySaverSettings(context: Context): Boolean {
        val xiaomiIntent = Intent().setComponent(
            ComponentName(
                "com.miui.powerkeeper",
                "com.miui.powerkeeper.ui.HiddenAppsConfigActivity"
            )
        ).apply {
            putExtra("package_name", context.packageName)
            putExtra("package_label", "EdgeFlow OHO+")
        }
        if (isXiaomiFamily && tryStart(context, xiaomiIntent)) return true
        return openIgnoreBatteryOptimization(context)
    }

    @SuppressLint("BatteryLife")
    fun openIgnoreBatteryOptimization(context: Context): Boolean {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
            data = Uri.parse("package:${context.packageName}")
        }
        if (tryStart(context, direct)) return true
        return tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            || openAppDetails(context)
    }

    fun openAccessibilitySettings(context: Context): Boolean {
        return tryStart(context, Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
    }

    fun openOverlaySettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        )
        return tryStart(context, intent) || openAppDetails(context)
    }

    fun openWriteSettings(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return tryStart(context, intent) || openAppDetails(context)
    }

    fun openDndAccessSettings(context: Context): Boolean {
        return tryStart(context, Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS))
            || openAppDetails(context)
    }

    fun openAppDetails(context: Context): Boolean {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        return tryStart(context, intent)
    }

    fun openOneHandedModeSettings(context: Context): Boolean {
        val intent = Intent("android.settings.ONE_HANDED_SETTINGS")
        if (tryStart(context, intent)) return true
        return tryStart(context, Intent(Settings.ACTION_SETTINGS))
    }

    fun openNfcSettings(context: Context): Boolean =
        tryStart(context, Intent(Settings.ACTION_NFC_SETTINGS))
            || tryStart(context, Intent(Settings.ACTION_WIRELESS_SETTINGS))

    fun openUsageAccessSettings(context: Context): Boolean {
        val perPkg = Intent(
            Settings.ACTION_USAGE_ACCESS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        )
        if (tryStart(context, perPkg)) return true
        return tryStart(context, Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS))
    }

    fun tryStart(context: Context, intent: Intent): Boolean {
        return try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }
}

object PermissionChecker {
    fun isAccessibilityEnabled(context: Context): Boolean {
        return try {
            val cr = context.contentResolver
            val enabledSetting = Settings.Secure.getString(
                cr,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            ).orEmpty()
            val expectedFlat = "${context.packageName}/${EdgeFlowAccessibilityService::class.java.name}"
            val expectedShort = "${context.packageName}/.service.EdgeFlowAccessibilityService"
            val inSecureList = enabledSetting.split(':').any { entry ->
                val trimmed = entry.trim()
                trimmed.equals(expectedFlat, ignoreCase = true) ||
                    trimmed.equals(expectedShort, ignoreCase = true) ||
                    trimmed.startsWith("${context.packageName}/", ignoreCase = true)
            }
            if (inSecureList) return true

            val am = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
                ?: return false
            val expected = ComponentName(context, EdgeFlowAccessibilityService::class.java)
            val enabled = am.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            enabled.any {
                val info = it.resolveInfo?.serviceInfo ?: return@any false
                info.packageName == expected.packageName && info.name == expected.className
            }
        } catch (_: Throwable) {
            EdgeFlowAccessibilityService.isRunning
        }
    }

    fun canDrawOverlays(context: Context): Boolean =
        Settings.canDrawOverlays(context)

    fun isIgnoringBatteryOptimizations(context: Context): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return true
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun canWriteSettings(context: Context): Boolean =
        Settings.System.canWrite(context)

    fun hasDndPolicyAccess(context: Context): Boolean {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
            ?: return false
        return nm.isNotificationPolicyAccessGranted
    }

    fun hasNotificationPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    @Suppress("DEPRECATION")
    fun hasUsageStatsPermission(context: Context): Boolean {
        return try {
            val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? android.app.AppOpsManager
                ?: return false
            val mode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                appOps.unsafeCheckOpNoThrow(
                    android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    context.packageName
                )
            } else {
                @Suppress("DEPRECATION")
                appOps.checkOpNoThrow(
                    android.app.AppOpsManager.OPSTR_GET_USAGE_STATS,
                    android.os.Process.myUid(),
                    context.packageName
                )
            }
            mode == android.app.AppOpsManager.MODE_ALLOWED
        } catch (_: Throwable) {
            false
        }
    }
}

object HapticHelper {
    @Suppress("DEPRECATION")
    fun perform(context: Context, style: HapticStyle) {
        if (style == HapticStyle.OFF) return
        try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
                vm?.defaultVibrator
            } else {
                context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
            } ?: return

            if (!vibrator.hasVibrator()) return

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val effectId = when (style) {
                    HapticStyle.LIGHT -> VibrationEffect.EFFECT_TICK
                    HapticStyle.MEDIUM -> VibrationEffect.EFFECT_CLICK
                    HapticStyle.STRONG -> VibrationEffect.EFFECT_HEAVY_CLICK
                    HapticStyle.OFF -> return
                }
                vibrator.vibrate(VibrationEffect.createPredefined(effectId))
            } else {
                val (durationMs, amplitude) = when (style) {
                    HapticStyle.LIGHT -> 12L to 80
                    HapticStyle.MEDIUM -> 22L to 150
                    HapticStyle.STRONG -> 36L to 230
                    HapticStyle.OFF -> return
                }
                vibrator.vibrate(VibrationEffect.createOneShot(durationMs, amplitude))
            }
        } catch (_: Throwable) {
            // Silently ignore OEM vibrator quirks
        }
    }
}

object SafeWindowManager {
    fun overlayType(preferAccessibilityOverlay: Boolean): Int {
        return if (preferAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }
    }

    fun addView(wm: WindowManager, view: View, params: WindowManager.LayoutParams): Boolean {
        if (view.isAttachedToWindow) return true
        return try {
            wm.addView(view, params)
            true
        } catch (_: Throwable) {
            if (params.type == WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY &&
                Settings.canDrawOverlays(view.context)
            ) {
                val originalType = params.type
                params.type = WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                try {
                    wm.addView(view, params)
                    true
                } catch (_: Throwable) {
                    params.type = originalType
                    false
                }
            } else {
                false
            }
        }
    }

    fun updateView(wm: WindowManager, view: View, params: WindowManager.LayoutParams): Boolean {
        if (!view.isAttachedToWindow) return false
        return try {
            wm.updateViewLayout(view, params)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun removeView(wm: WindowManager, view: View) {
        if (!view.isAttachedToWindow) return
        try {
            wm.removeViewImmediate(view)
        } catch (_: Throwable) {
            try {
                wm.removeView(view)
            } catch (_: Throwable) {
                // Already detached
            }
        }
    }
}

data class InstalledAppInfo(
    val packageName: String,
    val label: String,
    val isGame: Boolean
)

class AppCatalog(private val context: Context) {
    private val pm: PackageManager = context.packageManager
    @Volatile private var cachedApps: List<InstalledAppInfo>? = null
    private val iconCache = LruCache<String, Drawable>(48)
    private val labelCache = LruCache<String, String>(96)

    suspend fun getLaunchableApps(forceRefresh: Boolean = false): List<InstalledAppInfo> {
        cachedApps?.takeIf { !forceRefresh }?.let { return it }
        return withContext(Dispatchers.IO) {
            val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, 0)
            }
            val map = LinkedHashMap<String, InstalledAppInfo>()
            for (ri in resolved) {
                val pkg = ri.activityInfo?.packageName ?: continue
                if (pkg == context.packageName || map.containsKey(pkg)) continue
                val label = try {
                    ri.loadLabel(pm).toString()
                } catch (_: Throwable) {
                    pkg
                }
                val isGame = try {
                    val ai = ri.activityInfo.applicationInfo
                    ai.category == android.content.pm.ApplicationInfo.CATEGORY_GAME
                } catch (_: Throwable) {
                    false
                }
                map[pkg] = InstalledAppInfo(pkg, label, isGame)
                labelCache.put(pkg, label)
            }
            val sorted = map.values.sortedBy { it.label.lowercase() }
            cachedApps = sorted
            sorted
        }
    }

    fun getAppLabel(packageName: String): String {
        if (packageName.isBlank()) return ""
        labelCache.get(packageName)?.let { return it }
        return try {
            val ai = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0L))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            val label = pm.getApplicationLabel(ai).toString()
            labelCache.put(packageName, label)
            label
        } catch (_: Throwable) {
            packageName.substringAfterLast('.')
        }
    }

    fun getAppIcon(packageName: String): Drawable? {
        if (packageName.isBlank()) return null
        iconCache.get(packageName)?.let { return it }
        return try {
            val icon = pm.getApplicationIcon(packageName)
            iconCache.put(packageName, icon)
            icon
        } catch (_: Throwable) {
            null
        }
    }

    fun launchApp(packageName: String): Boolean {
        if (packageName.isBlank()) return false
        return try {
            val intent = pm.getLaunchIntentForPackage(packageName) ?: return false
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
            context.startActivity(intent)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun openUrl(rawUrl: String): Boolean {
        val url = rawUrl.trim()
        if (url.isEmpty()) return false
        val normalized = if (url.startsWith("http://") || url.startsWith("https://")) url else "https://$url"
        return HyperOsHelper.tryStart(context, Intent(Intent.ACTION_VIEW, Uri.parse(normalized)))
    }
}
