package com.edgeflow.oho.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.SecureSettingsHelper
import com.edgeflow.oho.core.model.*
import com.edgeflow.oho.ui.components.MultiAppPickerDialog
import com.edgeflow.oho.ui.components.SectionCard
import com.edgeflow.oho.ui.components.SwitchRow
import com.edgeflow.oho.ui.i18n.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SystemAndHyperOsScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    appCatalog: AppCatalog,
    logs: List<String>,
    a11yEnabled: Boolean,
    overlayEnabled: Boolean,
    batteryIgnored: Boolean,
    writeSettingsOk: Boolean,
    secureSettingsOk: Boolean,
    usageStatsOk: Boolean,
    dndOk: Boolean,
    notifOk: Boolean,
    onRequestNotifPermission: () -> Unit,
    onUpdateConfig: ((EdgeFlowConfig) -> EdgeFlowConfig) -> Unit,
    onExportJson: () -> Unit,
    onImportJson: () -> Unit,
    onResetDefaults: () -> Unit,
    onClearLogs: () -> Unit
) {
    val context = LocalContext.current
    var showExcludedPicker by remember { mutableStateOf(false) }
    var showBankPicker by remember { mutableStateOf(false) }
    var showResetConfirm by remember { mutableStateOf(false) }

    if (showBankPicker) {
        MultiAppPickerDialog(
            title = if (strings.isVi) "App Ngân hàng / VNeID" else "Bank / VNeID Apps",
            strings = strings,
            appCatalog = appCatalog,
            initialSelected = config.bankPackages.toList(),
            showGameFilter = false,
            onDismiss = { showBankPicker = false },
            onSave = { pkgs ->
                onUpdateConfig { it.copy(bankPackages = pkgs.toSet()) }
                showBankPicker = false
            }
        )
    }

    if (showExcludedPicker) {
        MultiAppPickerDialog(
            title = strings.excludedAppsTitle,
            strings = strings,
            appCatalog = appCatalog,
            initialSelected = config.excludedPackages.toList(),
            showGameFilter = true,
            onDismiss = { showExcludedPicker = false },
            onSave = { pkgs ->
                onUpdateConfig { it.copy(excludedPackages = pkgs.toSet()) }
                showExcludedPicker = false
            }
        )
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text(strings.resetBtn) },
            text = {
                Text(
                    if (strings.isVi) "Khôi phục toàn bộ tay nắm, cử chỉ và tùy chỉnh về mặc định?"
                    else "Reset all handles, gestures, and tool settings to defaults?"
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showResetConfirm = false
                    onResetDefaults()
                }) { Text(strings.resetBtn, color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text(strings.cancel) }
            }
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Recommended VNeID / Bank Mode Card (WRITE_SECURE_SETTINGS — zero background Shizuku, zero CA-E010!)
        SectionCard(
            title = if (strings.isVi) "VNeID / Ngân hàng (Khuyên dùng · Không lỗi CA-E010)" else "Bank / VNeID Mode (Recommended · Zero ADB)"
        ) {
            CheckActionItem(
                title = "WRITE_SECURE_SETTINGS",
                subtitle = if (secureSettingsOk) {
                    if (strings.isVi) "Đã cấp! Có thể tắt sạch ADB / Tùy chọn nhà phát triển và gỡ Shizuku."
                    else "Granted! Turn off ADB & Developer Options safely."
                } else {
                    if (strings.isVi) "Cắm laptop chạy lệnh dưới đây đúng 1 lần duy nhất → sau đó TẮT ADB & Tùy chọn nhà phát triển."
                    else "Run the ADB command once from PC → then turn OFF ADB & Developer Options."
                },
                granted = secureSettingsOk,
                actionLabel = if (strings.isVi) "Copy lệnh" else "Copy cmd",
                onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("ADB command", SecureSettingsHelper.GRANT_COMMAND))
                    Toast.makeText(
                        context,
                        if (strings.isVi) "Đã copy lệnh ADB!" else "Copied ADB command!",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .padding(10.dp)
            ) {
                Text(
                    SecureSettingsHelper.GRANT_COMMAND,
                    fontFamily = FontFamily.Monospace,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            SwitchRow(
                title = if (strings.isVi) "Tự động tắt Trợ năng khi mở VNeID / Ngân hàng" else "Auto-disable Accessibility on Bank / VNeID open",
                subtitle = if (strings.isVi) "Mở VNeID hoặc MB Bank là tự tắt Trợ năng thật ngay lập tức." else "Opening any selected bank app automatically turns Accessibility off.",
                checked = config.autoBankModeOnForeground,
                onCheckedChange = { v -> onUpdateConfig { it.copy(autoBankModeOnForeground = v) } }
            )
            SwitchRow(
                title = if (strings.isVi) "Tự động bật lại khi thoát app Ngân hàng" else "Auto-restore when exiting Bank / VNeID app",
                subtitle = if (strings.isVi) "Ngay khi thoát app Ngân hàng về màn hình chính hoặc chuyển sang app khác, tay nắm EdgeFlow tự bật lại!" else "Automatically turns EdgeFlow back ON once the bank app leaves full screen.",
                checked = config.autoRestoreAfterBankExit,
                onCheckedChange = { v -> onUpdateConfig { it.copy(autoRestoreAfterBankExit = v) } }
            )
            CheckActionItem(
                title = if (strings.isVi) "Quyền nhận biết thoát Ngân hàng (Usage Access)" else "Usage Access (for Auto-Restore on Bank Exit)",
                subtitle = if (usageStatsOk) {
                    if (strings.isVi) "Đã cấp! Tự động bật lại EdgeFlow ngay khi thoát VNeID / Ngân hàng."
                    else "Granted! EdgeFlow auto-restores as soon as you exit Bank apps."
                } else {
                    if (strings.isVi) "Chạm 'Cấp quyền' → chọn EdgeFlow OHO+ → bật 'Cho phép truy cập dữ liệu sử dụng' (chỉ bật 1 lần trên đt, không cần PC)."
                    else "Tap Grant → EdgeFlow OHO+ → Allow usage tracking (1-time on phone, no PC needed)."
                },
                granted = usageStatsOk,
                actionLabel = strings.grant,
                onClick = { HyperOsHelper.openUsageAccessSettings(context) }
            )
            OutlinedButton(
                onClick = { showBankPicker = true },
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp)
            ) {
                Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    if (strings.isVi) "App Ngân hàng / VNeID tự tắt Trợ năng (${config.bankPackages.size})"
                    else "Bank / VNeID auto-disable list (${config.bankPackages.size})"
                )
            }
            Text(
                if (strings.isVi)
                    "Cách dùng: Kéo Control Center bấm ô 'EdgeFlow OHO+' để TẮT thật Trợ năng trước khi vào VNeID/MB Bank → dùng xong bấm lại ô 'EdgeFlow OHO+' để BẬT lại ngay trong 0.1 giây! (Nút Wi-Fi, 4G, Bluetooth, NFC trên Quick Tools cũng tự bật/tắt trực tiếp qua Control Center mà không cần Shizuku.)"
                else
                    "Tap the 'EdgeFlow OHO+' Control Center tile to genuinely turn Accessibility OFF for VNeID/Banking, and tap it again afterward to restore in 0.1s! Wi-Fi, 4G, Bluetooth & NFC also toggle directly without Shizuku.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        // HyperOS / Redmi Turbo 4 Survival Checklist
        SectionCard(title = strings.openHyperOsGuide) {
            Text(
                HyperOsHelper.deviceSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 8.dp)
            )
            CheckActionItem(
                title = if (strings.isVi) "1. Quyền Trợ năng (Bắt buộc)" else "1. Accessibility Service (Required)",
                subtitle = if (strings.isVi)
                    "Nếu cài APK bị khóa 'Cài đặt bị hạn chế': Thông tin ứng dụng → ⋮ → Cho phép cài đặt bị hạn chế."
                else
                    "If sideloaded & blocked: App Info → ⋮ → Allow restricted settings.",
                granted = a11yEnabled,
                actionLabel = strings.openSettings,
                onClick = { HyperOsHelper.openAccessibilitySettings(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "2. Không giới hạn Pin (Android)" else "2. Ignore Battery Optimization",
                subtitle = if (strings.isVi) "Ngăn Doze / HyperOS đóng băng dịch vụ khi tắt màn hình."
                else "Prevents Doze / OEM standby from freezing gestures.",
                granted = batteryIgnored,
                actionLabel = strings.grant,
                onClick = { HyperOsHelper.openIgnoreBatteryOptimization(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "3. Tự khởi chạy nền (Autostart)" else "3. Autostart (HyperOS)",
                subtitle = if (strings.isVi) "Bật công tắc EdgeFlow OHO+ trong mục Tự khởi chạy."
                else "Enable EdgeFlow OHO+ inside HyperOS Autostart.",
                granted = null,
                actionLabel = strings.manual,
                onClick = { HyperOsHelper.openAutoStartSettings(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "4. Cửa sổ pop-up nền & Màn hình khóa" else "4. Pop-up windows & Lock screen",
                subtitle = if (strings.isVi) "Quyền khác → Bật 'Hiển thị cửa sổ pop-up khi chạy nền' + 'Hiển thị trên màn hình khóa'."
                else "Other permissions → Allow background pop-ups & lock screen display.",
                granted = null,
                actionLabel = strings.manual,
                onClick = { HyperOsHelper.openXiaomiOtherPermissions(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "5. Tiết kiệm pin HyperOS: Không hạn chế" else "5. HyperOS Battery Saver: No restrictions",
                subtitle = if (strings.isVi) "Đặt chế độ pin của app thành 'Không hạn chế'."
                else "Set per-app battery policy to 'No restrictions'.",
                granted = null,
                actionLabel = strings.manual,
                onClick = { HyperOsHelper.openBatterySaverSettings(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "6. Hiển thị trên ứng dụng khác (Dự phòng)" else "6. Display over other apps",
                subtitle = if (strings.isVi) "Khuyên cấp để overlay ổn định hơn trên HyperOS 4."
                else "Recommended for rock-solid overlay behavior on HyperOS 4.",
                granted = overlayEnabled,
                actionLabel = strings.grant,
                onClick = { HyperOsHelper.openOverlaySettings(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "7. Quyền độ sáng & xoay MH (Quick Tools)" else "7. Write Settings (Brightness / Rotate)",
                subtitle = null,
                granted = writeSettingsOk,
                actionLabel = strings.grant,
                onClick = { HyperOsHelper.openWriteSettings(context) }
            )
            CheckActionItem(
                title = if (strings.isVi) "8. Quyền Không làm phiền (DND)" else "8. Do Not Disturb Access",
                subtitle = null,
                granted = dndOk,
                actionLabel = strings.grant,
                onClick = { HyperOsHelper.openDndAccessSettings(context) }
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                CheckActionItem(
                    title = if (strings.isVi) "9. Quyền Thông báo (cho Keep-Alive)" else "9. Notifications (Keep-Alive)",
                    subtitle = null,
                    granted = notifOk,
                    actionLabel = strings.grant,
                    onClick = onRequestNotifPermission
                )
            }
            Spacer(Modifier.height(6.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    if (strings.isVi)
                        "Mẹo cuối (rất quan trọng): Mở Đa nhiệm → nhấn giữ thẻ EdgeFlow OHO+ → bấm biểu tượng Ổ khóa để khi nhấn 'Xóa tất cả' app không bị kill!"
                    else
                        "Final tip: Open Recents → long-press EdgeFlow OHO+ card → tap the Lock icon so 'Clear All' never kills it!",
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(12.dp)
                )
            }
        }

        // Smart Context Rules
        SectionCard(title = strings.contextSection) {
            Text(strings.keyboardModeTitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in KeyboardMode.entries) {
                    FilterChip(
                        selected = config.keyboardMode == m,
                        onClick = { onUpdateConfig { it.copy(keyboardMode = m) } },
                        label = { Text(strings.keyboardModeLabel(m)) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(strings.landscapeModeTitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in LandscapeMode.entries) {
                    FilterChip(
                        selected = config.landscapeMode == m,
                        onClick = { onUpdateConfig { it.copy(landscapeMode = m) } },
                        label = { Text(strings.landscapeModeLabel(m)) }
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(strings.lockScreenModeTitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in LockScreenMode.entries) {
                    FilterChip(
                        selected = config.lockScreenMode == m,
                        onClick = { onUpdateConfig { it.copy(lockScreenMode = m) } },
                        label = { Text(strings.lockScreenModeLabel(m)) }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { showExcludedPicker = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Block, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${strings.excludedAppsManage} (${config.excludedPackages.size})")
            }
            SwitchRow(
                title = strings.dimExcluded,
                checked = config.dimExcludedInsteadOfHide,
                onCheckedChange = { v -> onUpdateConfig { it.copy(dimExcludedInsteadOfHide = v) } }
            )
        }

        // Preferences & Backup
        SectionCard(title = strings.prefsSection) {
            SwitchRow(
                title = strings.keepAliveTitle,
                subtitle = strings.keepAliveDesc,
                checked = config.keepAliveServiceEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(keepAliveServiceEnabled = v) } }
            )
            Text(strings.themeTitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (tm in ThemeMode.entries) {
                    FilterChip(
                        selected = config.themeMode == tm,
                        onClick = { onUpdateConfig { it.copy(themeMode = tm) } },
                        label = {
                            Text(
                                when (tm) {
                                    ThemeMode.SYSTEM -> if (strings.isVi) "Hệ thống" else "System"
                                    ThemeMode.DARK -> if (strings.isVi) "Tối" else "Dark"
                                    ThemeMode.LIGHT -> if (strings.isVi) "Sáng" else "Light"
                                }
                            )
                        }
                    )
                }
            }
            Text(strings.langTitle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp, bottom = 4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (lang in AppLanguage.entries) {
                    FilterChip(
                        selected = config.language == lang,
                        onClick = { onUpdateConfig { it.copy(language = lang) } },
                        label = {
                            Text(
                                when (lang) {
                                    AppLanguage.SYSTEM -> if (strings.isVi) "Hệ thống" else "System"
                                    AppLanguage.VI -> "Tiếng Việt"
                                    AppLanguage.EN -> "English"
                                }
                            )
                        }
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(onClick = onExportJson, modifier = Modifier.weight(1f)) {
                    Text(strings.exportBtn, maxLines = 1)
                }
                OutlinedButton(onClick = onImportJson, modifier = Modifier.weight(1f)) {
                    Text(strings.importBtn, maxLines = 1)
                }
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = { showResetConfirm = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(strings.resetBtn, color = MaterialTheme.colorScheme.error)
            }
        }

        // Debug Logs
        SectionCard(title = strings.debugLogsTitle) {
            SwitchRow(
                title = strings.debugLogsTitle,
                checked = config.showDebugLogs,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showDebugLogs = v) } }
            )
            if (config.showDebugLogs) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onClearLogs) { Text(strings.clearLogs) }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 80.dp, max = 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.background)
                        .padding(10.dp)
                ) {
                    Text(
                        text = if (logs.isEmpty()) "(empty)" else logs.takeLast(40).joinToString("\n"),
                        fontFamily = FontFamily.Monospace,
                        fontSize = 10.5.sp,
                        lineHeight = 14.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun CheckActionItem(
    title: String,
    subtitle: String?,
    granted: Boolean?,
    actionLabel: String,
    onClick: () -> Unit
) {
    val icon = when (granted) {
        true -> Icons.Rounded.CheckCircle
        false -> Icons.Rounded.ErrorOutline
        null -> Icons.Rounded.SettingsSuggest
    }
    val tint = when (granted) {
        true -> Color(0xFF10B981)
        false -> Color(0xFFF59E0B)
        null -> MaterialTheme.colorScheme.primary
    }
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        com.edgeflow.oho.ui.components.OneUiIconBadge(
            icon = icon,
            tint = tint,
            boxSize = 36.dp,
            iconSize = 19.dp
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        TextButton(onClick = onClick) {
            Text(if (granted == true) "✓" else actionLabel)
        }
    }
}
