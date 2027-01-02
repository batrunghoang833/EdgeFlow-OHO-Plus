package com.edgeflow.oho.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureSlot
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.HandleSlot
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import com.edgeflow.oho.ui.components.OneUiIconBadge
import com.edgeflow.oho.ui.components.OneUiInsetDivider
import com.edgeflow.oho.ui.components.PhoneHandlePreview
import com.edgeflow.oho.ui.components.SectionCard
import com.edgeflow.oho.ui.i18n.AppStrings

/**
 * Authentic Samsung One UI 7 / Good Lock One Hand Operation+ main screen:
 * - Clean One UI title header
 * - Signature One UI solid-blue Master Toggle Pill Bar ("Đang bật / On")
 * - Interactive Portrait & Landscape phone handle preview
 * - Samsung-style split-action Left / Right Handle rows with uniform 38dp squircle icon badges
 * - Grouped 26dp One UI cards with uniform category icon badges.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    appCatalog: AppCatalog,
    a11yEnabled: Boolean,
    batteryIgnored: Boolean,
    secureSettingsOk: Boolean,
    usageStatsOk: Boolean,
    onToggleMaster: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onEnterBankMode: () -> Unit,
    onRestoreAccessibility: () -> Unit,
    onToggleHandleSide: (EdgeSide, Boolean) -> Unit,
    onSelectHandle: (HandleConfig, Boolean) -> Unit,
    onOpenTools: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenSystem: () -> Unit
) {
    val context = LocalContext.current
    val versionTag = remember(context) {
        try {
            "v" + (context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "2.2.1")
        } catch (_: Throwable) {
            "v2.2.1"
        }
    }
    var previewLandscape by remember { mutableStateOf(false) }
    val leftMain = config.handles.firstOrNull { it.side == EdgeSide.LEFT && it.slot == HandleSlot.MAIN }
    val rightMain = config.handles.firstOrNull { it.side == EdgeSide.RIGHT && it.slot == HandleSlot.MAIN }
    val isActive = config.masterEnabled && !config.paused && a11yEnabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. Samsung One UI Title Header
        Column(modifier = Modifier.padding(horizontal = 6.dp, vertical = 4.dp)) {
            Text(
                text = strings.appName,
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onBackground
            )
            val subtitle = when {
                !a11yEnabled -> if (strings.isVi) "Trợ năng đang tắt (An toàn VNeID / Ngân hàng)" else "Accessibility Off (Bank Safe)"
                !config.masterEnabled -> strings.masterOff
                config.paused -> strings.pausedLabel
                secureSettingsOk && usageStatsOk ->
                    if (strings.isVi) "$versionTag · 120Hz · Tự tắt & tự bật lại Ngân hàng"
                    else "$versionTag · 120Hz · Auto Bank Switch Ready"
                else -> "$versionTag · One Hand Operation +"
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 2. Signature Samsung One UI Solid Master Toggle Pill Bar
        val pillBg = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant
        val pillFg = if (isActive) Color.White else MaterialTheme.colorScheme.onSurface
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .clickable {
                    if (!a11yEnabled && config.masterEnabled) onRestoreAccessibility()
                    else onToggleMaster(!config.masterEnabled)
                },
            shape = RoundedCornerShape(28.dp),
            color = pillBg
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = when {
                        !a11yEnabled || !config.masterEnabled -> if (strings.isVi) "Tắt" else "Off"
                        config.paused -> strings.pausedLabel
                        else -> if (strings.isVi) "Bật" else "On"
                    },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = pillFg,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = config.masterEnabled && a11yEnabled,
                    onCheckedChange = { wantOn ->
                        if (wantOn && !a11yEnabled) onRestoreAccessibility()
                        else onToggleMaster(wantOn)
                    },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.primary,
                        checkedTrackColor = Color.White,
                        uncheckedThumbColor = Color.White,
                        uncheckedTrackColor = MaterialTheme.colorScheme.outline
                    )
                )
            }
        }

        // Quick Action Pills (Pause / Bank Mode / Restore)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (a11yEnabled) {
                Surface(
                    onClick = onTogglePause,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            if (config.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            if (config.paused) strings.resumeBtn else strings.pauseBtn,
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
                Surface(
                    onClick = onEnterBankMode,
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        modifier = Modifier.padding(vertical = 11.dp, horizontal = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            Icons.Rounded.VerifiedUser,
                            contentDescription = null,
                            tint = Color(0xFF10B981),
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Text(
                            if (strings.isVi) "VNeID / Bank" else "Bank Mode",
                            style = MaterialTheme.typography.titleSmall
                        )
                    }
                }
            } else {
                Button(
                    onClick = onRestoreAccessibility,
                    shape = RoundedCornerShape(22.dp),
                    modifier = Modifier.fillMaxWidth().height(46.dp)
                ) {
                    Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(if (strings.isVi) "Bật lại Trợ năng ngay" else "Re-enable Accessibility")
                }
            }
        }

        // Smart Setup Banner
        if (!a11yEnabled || !batteryIgnored || !secureSettingsOk || (config.autoRestoreAfterBankExit && !usageStatsOk)) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                onClick = onOpenSystem
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OneUiIconBadge(
                        icon = if (!a11yEnabled || !batteryIgnored) Icons.Rounded.WarningAmber else Icons.Rounded.AutoMode,
                        tint = if (!a11yEnabled || !batteryIgnored) Color(0xFFF59E0B) else MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        when {
                            !a11yEnabled -> if (strings.isVi) "Chạm để bật lại Trợ năng hoặc xem thiết lập tự động." else "Tap to re-enable Accessibility."
                            !batteryIgnored -> strings.batteryMissing
                            !secureSettingsOk -> if (strings.isVi) "Cấp WRITE_SECURE_SETTINGS 1 lần qua PC để tắt/bật VNeID tự động." else "Grant WRITE_SECURE_SETTINGS once for auto Bank switch."
                            else -> if (strings.isVi) "Cấp quyền 'Truy cập dữ liệu sử dụng' để tự bật lại khi thoát app Ngân hàng!" else "Grant Usage Access to auto-restore when exiting Bank apps!"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp))
                }
            }
        }

        // 3. Interactive Portrait + Landscape Phone Handle Preview
        SectionCard {
            PhoneHandlePreview(
                handles = config.handles,
                isVi = strings.isVi,
                landscapeMode = config.landscapeMode,
                controlledLandscape = previewLandscape,
                onOrientationChanged = { previewLandscape = it },
                onSelectHandle = { onSelectHandle(it, previewLandscape) }
            )
            Spacer(Modifier.height(6.dp))
            Text(
                strings.livePreviewHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // 4. Samsung OHO+ Left & Right Edge Handle Rows (Split Tap + Switch)
        SectionCard(title = if (strings.isVi) "Tay nắm cử chỉ" else "Gesture Handles") {
            if (leftMain != null) {
                OneUiHandleEntryRow(
                    title = if (strings.isVi) "Tay nắm trái" else "Left handle",
                    subtitle = strings.bindingDisplayName(leftMain.bindingFor(GestureSlot.SHORT_STRAIGHT)) { appCatalog.getAppLabel(it) },
                    enabled = leftMain.enabled,
                    tint = Color(0xFF387AFF),
                    onToggle = { onToggleHandleSide(EdgeSide.LEFT, it) },
                    onClick = { onSelectHandle(leftMain, previewLandscape) }
                )
            }
            if (leftMain != null && rightMain != null) {
                OneUiInsetDivider()
            }
            if (rightMain != null) {
                OneUiHandleEntryRow(
                    title = if (strings.isVi) "Tay nắm phải" else "Right handle",
                    subtitle = strings.bindingDisplayName(rightMain.bindingFor(GestureSlot.SHORT_STRAIGHT)) { appCatalog.getAppLabel(it) },
                    enabled = rightMain.enabled,
                    tint = Color(0xFF00B8D4),
                    onToggle = { onToggleHandleSide(EdgeSide.RIGHT, it) },
                    onClick = { onSelectHandle(rightMain, previewLandscape) }
                )
            }
        }

        // 5. Samsung One UI Grouped Settings Rows (Uniform 38dp Squircle Badges)
        SectionCard(title = if (strings.isVi) "Cài đặt nâng cao" else "Advanced Settings") {
            OneUiNavRow(
                icon = Icons.Rounded.ScreenRotation,
                tint = Color(0xFF387AFF),
                title = if (strings.isVi) "Tay nắm phụ & Màn hình nằm ngang" else "Extra Handles & Landscape Layout",
                subtitle = if (strings.isVi) "6 vùng chạm, kích thước & vị trí riêng khi xoay ngang" else "6 zones, dedicated landscape size & position",
                onClick = { onSelectHandle(rightMain ?: config.handles.first(), true) }
            )
            OneUiInsetDivider()
            OneUiNavRow(
                icon = Icons.Rounded.Widgets,
                tint = Color(0xFF8B5CF6),
                title = if (strings.isVi) "Quick Panel & Công cụ nổi" else "Quick Panel & Power Tools",
                subtitle = if (strings.isVi) "Quick Panel theo vị trí vuốt, cột ngang, Launcher, Touchpad" else "Swipe-anchored Quick Panel, landscape columns, Touchpad",
                onClick = onOpenTools
            )
            OneUiInsetDivider()
            OneUiNavRow(
                icon = Icons.Rounded.Tune,
                tint = Color(0xFFF59E0B),
                title = if (strings.isVi) "Độ nhạy cử chỉ & Hiệu ứng 120Hz" else "Gesture Physics & 120Hz Feedback",
                subtitle = if (strings.isVi) "Khoảng cách vuốt, góc chéo, rung, đường cong Samsung" else "Swipe distance, angles, haptics, curved OHO+ animation",
                onClick = onOpenStyle
            )
            OneUiInsetDivider()
            OneUiNavRow(
                icon = Icons.Rounded.VerifiedUser,
                tint = Color(0xFF10B981),
                title = if (strings.isVi) "VNeID / Ngân hàng, HyperOS & Sao lưu" else "Bank Auto-Switch, HyperOS & Backup",
                subtitle = if (strings.isVi) "Tự tắt & tự bật lại khi thoát Ngân hàng, ngoại lệ game" else "Auto disable & auto restore on bank exit, exclusions",
                onClick = onOpenSystem
            )
        }

        // 6. Quick Preview Chips
        if (EdgeFlowAccessibilityService.isRunning) {
            SectionCard(title = strings.quickTestActions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for ((act, label) in listOf(
                        ActionType.QUICK_TOOLS to "Quick Panel",
                        ActionType.QUICK_LAUNCHER to "Launcher",
                        ActionType.TASK_SWITCHER to "Tasks",
                        ActionType.VIRTUAL_TOUCHPAD to "Touchpad",
                        ActionType.FLOATING_NAV to "Float Nav",
                        ActionType.PIE_MENU to "Pie Menu"
                    )) {
                        AssistChip(
                            onClick = { EdgeFlowAccessibilityService.instance?.triggerToolForPreview(act) },
                            label = { Text(label) },
                            leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp)) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OneUiHandleEntryRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    tint: Color,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OneUiIconBadge(icon = Icons.Rounded.Swipe, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        // Samsung One UI vertical divider separating detail tap from switch toggle
        Box(
            modifier = Modifier
                .padding(horizontal = 10.dp)
                .width(1.dp)
                .height(24.dp)
                .background(MaterialTheme.colorScheme.outline)
        )
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun OneUiNavRow(
    icon: ImageVector,
    tint: Color,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OneUiIconBadge(icon = icon, tint = tint)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}
