package com.edgeflow.oho.core.compat

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.provider.Settings
import android.telephony.TelephonyManager

/**
 * Standalone system helper (NO Shizuku, NO Wireless Debugging, NO external app):
 * - Reads real Wi-Fi / Mobile Data / Bluetooth / NFC hardware states
 * - Uses one-time ADB `WRITE_SECURE_SETTINGS` to cleanly disable OR re-enable
 *   EdgeFlow's AccessibilityService in 1 tap (Control Center Tile, Notification, or In-App)
 *   so VNeID and banking apps never see EdgeFlow active when toggled off.
 */
object SecureSettingsHelper {

    const val GRANT_COMMAND =
        "adb shell pm grant com.edgeflow.oho android.permission.WRITE_SECURE_SETTINGS"

    @Volatile
    var lastManualRestoreUptimeMs: Long = 0L

    fun hasPermission(context: Context): Boolean = try {
        context.checkSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS) ==
            PackageManager.PERMISSION_GRANTED
    } catch (_: Throwable) {
        false
    }

    /**
     * Re-enables EdgeFlow's AccessibilityService directly via `WRITE_SECURE_SETTINGS`
     * while preserving any other enabled accessibility services.
     */
    fun enableEdgeFlowAccessibility(context: Context): Boolean {
        if (!hasPermission(context)) return false
        return try {
            val cr = context.contentResolver
            val target = "${context.packageName}/com.edgeflow.oho.service.EdgeFlowAccessibilityService"
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.trim()
                ?.takeUnless { it == "null" || it.isBlank() }
                .orEmpty()
            val updated = mergeAccessibilityServiceList(current, target)
            val ok1 = Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, updated)
            val ok2 = Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 1)
            ok1 && ok2
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Completely removes EdgeFlow's AccessibilityService from `Settings.Secure` via
     * `WRITE_SECURE_SETTINGS`. If no other accessibility services remain enabled,
     * also sets `ACCESSIBILITY_ENABLED = 0` so VNeID & banking apps see Accessibility 100% OFF.
     */
    fun disableEdgeFlowAccessibility(context: Context): Boolean {
        if (!hasPermission(context)) return false
        return try {
            val cr = context.contentResolver
            val pkg = context.packageName
            val current = Settings.Secure.getString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
                ?.trim()
                ?.takeUnless { it == "null" || it.isBlank() }
                .orEmpty()
            val remaining = removePackageFromAccessibilityList(current, pkg)
            val ok1 = Settings.Secure.putString(cr, Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES, remaining)
            if (remaining.isEmpty()) {
                Settings.Secure.putInt(cr, Settings.Secure.ACCESSIBILITY_ENABLED, 0)
            }
            ok1
        } catch (_: Throwable) {
            false
        }
    }

    fun restoreAccessibility(context: Context): Boolean {
        lastManualRestoreUptimeMs = android.os.SystemClock.uptimeMillis()
        return enableEdgeFlowAccessibility(context)
    }

    // --- Real hardware connectivity state readers ---

    fun isWifiEnabled(context: Context): Boolean = try {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wm?.isWifiEnabled == true
    } catch (_: Throwable) { false }

    @SuppressLint("MissingPermission")
    fun isMobileDataEnabled(context: Context): Boolean = try {
        val tm = context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        tm?.isDataEnabled == true
    } catch (_: Throwable) { false }

    @SuppressLint("MissingPermission")
    fun isBluetoothEnabled(context: Context): Boolean = try {
        val bm = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter?.isEnabled == true
    } catch (_: Throwable) { false }

    fun isNfcEnabled(context: Context): Boolean = try {
        NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
    } catch (_: Throwable) { false }

    // --- Pure string helpers (unit-tested) ---

    fun mergeAccessibilityServiceList(existing: String, target: String): String {
        val parts = existing.split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" }
            .toMutableList()
        if (target !in parts) parts.add(target)
        return parts.joinToString(":")
    }

    fun removePackageFromAccessibilityList(existing: String, packageName: String): String {
        val prefix = "$packageName/"
        return existing.split(':')
            .map { it.trim() }
            .filter { it.isNotEmpty() && it != "null" && !it.startsWith(prefix) }
            .joinToString(":")
    }
}
