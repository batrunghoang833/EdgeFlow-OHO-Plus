package com.edgeflow.oho.core.compat

import android.annotation.SuppressLint
import android.bluetooth.BluetoothManager
import android.content.Context
import android.content.pm.PackageManager
import android.net.wifi.WifiManager
import android.nfc.NfcAdapter
import android.os.Build
import android.telephony.TelephonyManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import rikka.shizuku.Shizuku
import java.io.BufferedReader
import java.io.InputStreamReader

data class ShizukuStatus(
    val installed: Boolean = false,
    val running: Boolean = false,
    val permissionGranted: Boolean = false
) {
    val ready: Boolean get() = running && permissionGranted
}

/**
 * Optional Shizuku integration (no root required) for:
 * - Direct Wi-Fi, Mobile Data (4G/5G), Bluetooth & NFC toggling from Quick Tools v2
 * - 1-tap re-enabling of EdgeFlow AccessibilityService after Bank / VNeID safe mode
 *
 * Gracefully falls back to standard Android panels/settings when Shizuku is absent.
 */
object ShizukuHelper {

    private const val REQUEST_CODE_SHIZUKU = 2001

    private val _status = MutableStateFlow(ShizukuStatus())
    val status: StateFlow<ShizukuStatus> = _status.asStateFlow()

    private var listenersRegistered = false
    private var appContext: Context? = null

    private val binderReceivedListener = Shizuku.OnBinderReceivedListener {
        refresh()
    }
    private val binderDeadListener = Shizuku.OnBinderDeadListener {
        refresh()
    }
    private val permissionResultListener = Shizuku.OnRequestPermissionResultListener { code, _ ->
        if (code == REQUEST_CODE_SHIZUKU) refresh()
    }

    fun init(context: Context) {
        appContext = context.applicationContext
        if (!listenersRegistered) {
            try {
                Shizuku.addBinderReceivedListenerSticky(binderReceivedListener)
                Shizuku.addBinderDeadListener(binderDeadListener)
                Shizuku.addRequestPermissionResultListener(permissionResultListener)
                listenersRegistered = true
            } catch (_: Throwable) {
                // Shizuku runtime unavailable on this device
            }
        }
        refresh()
    }

    fun refresh(): ShizukuStatus {
        val ctx = appContext
        val installed = ctx?.let { isPackageInstalled(it, "moe.shizuku.privileged.api") } ?: false
        val running = try {
            Shizuku.pingBinder()
        } catch (_: Throwable) {
            false
        }
        val granted = if (running) {
            try {
                if (Shizuku.isPreV11()) false
                else Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED
            } catch (_: Throwable) {
                false
            }
        } else false

        val next = ShizukuStatus(installed = installed, running = running, permissionGranted = granted)
        _status.value = next
        return next
    }

    fun requestPermission(): Boolean {
        return try {
            if (!Shizuku.pingBinder() || Shizuku.isPreV11()) return false
            if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
                refresh()
                return true
            }
            if (Shizuku.shouldShowRequestPermissionRationale()) return false
            Shizuku.requestPermission(REQUEST_CODE_SHIZUKU)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun isReady(): Boolean = refresh().ready

    // --- Real hardware state readers (zero Shizuku needed) ---

    fun isWifiEnabled(context: Context): Boolean = try {
        val wm = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager
        wm?.isWifiEnabled == true
    } catch (_: Throwable) { false }

    @SuppressLint("MissingPermission")
    fun isMobileDataEnabled(context: Context): Boolean = try {
        val tm = context.applicationContext.getSystemService(Context.TELEPHONY_SERVICE) as? TelephonyManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) tm?.isDataEnabled == true else false
    } catch (_: Throwable) { false }

    @SuppressLint("MissingPermission")
    fun isBluetoothEnabled(context: Context): Boolean = try {
        val bm = context.applicationContext.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
        bm?.adapter?.isEnabled == true
    } catch (_: Throwable) { false }

    fun isNfcEnabled(context: Context): Boolean = try {
        NfcAdapter.getDefaultAdapter(context)?.isEnabled == true
    } catch (_: Throwable) { false }

    // --- Direct Shizuku toggles ---

    fun toggleWifi(context: Context): Boolean {
        if (!isReady()) return false
        val target = !isWifiEnabled(context)
        val cmd = if (target) "cmd wifi set-wifi-enabled enabled" else "cmd wifi set-wifi-enabled disabled"
        if (runShellCommand(cmd)) return true
        return runShellCommand(if (target) "svc wifi enable" else "svc wifi disable")
    }

    fun toggleMobileData(context: Context): Boolean {
        if (!isReady()) return false
        val target = !isMobileDataEnabled(context)
        if (runShellCommand(if (target) "svc data enable" else "svc data disable")) return true
        return runShellCommand(if (target) "cmd phone data enable" else "cmd phone data disable")
    }

    fun toggleBluetooth(context: Context): Boolean {
        if (!isReady()) return false
        val target = !isBluetoothEnabled(context)
        if (runShellCommand(if (target) "cmd bluetooth_manager enable" else "cmd bluetooth_manager disable")) return true
        return runShellCommand(if (target) "svc bluetooth enable" else "svc bluetooth disable")
    }

    fun toggleNfc(context: Context): Boolean {
        if (!isReady()) return false
        val target = !isNfcEnabled(context)
        return runShellCommand(if (target) "svc nfc enable" else "svc nfc disable")
    }

    /**
     * Re-enables EdgeFlow's AccessibilityService via Shizuku after user exits Bank / VNeID mode.
     * Preserves any other enabled accessibility services in the list.
     */
    fun enableEdgeFlowAccessibility(context: Context): Boolean {
        if (!isReady()) return false
        val targetComponent = "${context.packageName}/com.edgeflow.oho.service.EdgeFlowAccessibilityService"
        val current = runShellCommandOutput("settings get secure enabled_accessibility_services")
            ?.trim()
            ?.takeUnless { it == "null" || it.isBlank() }
            .orEmpty()
        val parts = current.split(':').filter { it.isNotBlank() }.toMutableList()
        if (targetComponent !in parts) parts.add(targetComponent)
        val joined = parts.joinToString(":")
        val ok1 = runShellCommand("settings put secure enabled_accessibility_services $joined")
        val ok2 = runShellCommand("settings put secure accessibility_enabled 1")
        return ok1 && ok2
    }

    @SuppressLint("PrivateApi")
    private fun runShellCommand(command: String): Boolean {
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val exitCode = process.waitFor()
            process.destroy()
            exitCode == 0
        } catch (_: Throwable) {
            false
        }
    }

    @SuppressLint("PrivateApi")
    private fun runShellCommandOutput(command: String): String? {
        return try {
            val method = Shizuku::class.java.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val process = method.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            val out = BufferedReader(InputStreamReader(process.inputStream)).use { it.readText() }
            process.waitFor()
            process.destroy()
            out
        } catch (_: Throwable) {
            null
        }
    }

    private fun isPackageInstalled(context: Context, pkg: String): Boolean = try {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.packageManager.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            context.packageManager.getPackageInfo(pkg, 0)
        }
        true
    } catch (_: Throwable) {
        false
    }
}
