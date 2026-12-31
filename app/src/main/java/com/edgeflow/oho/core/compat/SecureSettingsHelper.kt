package com.edgeflow.oho.core.compat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings

/**
 * Handles the one-time ADB permission `WRITE_SECURE_SETTINGS` so EdgeFlow can cleanly
 * re-enable its own AccessibilityService after Bank / VNeID mode WITH:
 * - NO background Shizuku process needed
 * - NO USB/Wireless Debugging left enabled (avoids VNeID CA-E010 error)
 * - Persistence across reboots until the app is uninstalled.
 */
object SecureSettingsHelper {

    const val GRANT_COMMAND =
        "adb shell pm grant com.edgeflow.oho android.permission.WRITE_SECURE_SETTINGS"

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
     * Unified 1-tap restore order:
     * 1) `WRITE_SECURE_SETTINGS` (no Shizuku/ADB needed, avoids VNeID CA-E010)
     * 2) Optional `Shizuku` fallback if user keeps Shizuku active
     * 3) Returns false -> caller opens Accessibility Settings screen directly.
     */
    fun restoreAccessibility(context: Context): Boolean {
        if (enableEdgeFlowAccessibility(context)) return true
        return ShizukuHelper.enableEdgeFlowAccessibility(context)
    }

    /** Pure helper extracted for unit testing. */
    fun mergeAccessibilityServiceList(existing: String, target: String): String {
        val parts = existing.split(':').map { it.trim() }.filter { it.isNotEmpty() && it != "null" }.toMutableList()
        if (target !in parts) parts.add(target)
        return parts.joinToString(":")
    }
}
