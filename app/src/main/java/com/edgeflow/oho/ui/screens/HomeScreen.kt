package com.edgeflow.oho.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.compat.ShizukuStatus
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.HandleSlot
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import com.edgeflow.oho.ui.components.PhoneHandlePreview
import com.edgeflow.oho.ui.components.SectionCard
import com.edgeflow.oho.ui.i18n.AppStrings

/**
 * Samsung Good Lock One Hand Operation+ inspired main screen:
 * Master Switch -> Live Handle Preview -> Left / Right Handle cards -> Grouped settings rows.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    a11yEnabled: Boolean,
    batteryIgnored: Boolean,
    secureSettingsOk: Boolean,
    shizukuStatus: ShizukuStatus,
    onToggleMaster: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onEnterBankMode: () -> Unit,
    onRestoreAccessibility: () -> Unit,
    onToggleHandleSide: (EdgeSide, Boolean) -> Unit,
    onSelectHandle: (HandleConfig) -> Unit,
    onOpenTools: () -> Unit,
    onOpenStyle: () -> Unit,
    onOpenSystem: () -> Unit
) {
    val leftMain = config.handles.firstOrNull { it.side == EdgeSide.LEFT && it.slot == HandleSlot.MAIN }
    val rightMain = config.handles.firstOrNull { it.side == EdgeSide.RIGHT && it.slot == HandleSlot.MAIN }
    val isActive = config.masterEnabled && !config.paused && a11yEnabled

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Master Switch Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = if (isActive) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            strings.appName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        val statusText = when {
                            !a11yEnabled -> if (strings.isVi) "Đang tắt Trợ năng (An toàn Ngân hàng)" else "Accessibility Off (Bank Safe)"
                            !config.masterEnabled -> strings.masterOff
                            config.paused -> strings.pausedLabel
                            else -> when {
                                secureSettingsOk -> "v2.0.2 · 120Hz · Bank Safe Ready"
                                shizukuStatus.ready -> "v2.0.2 · 120Hz · Shizuku OK"
                                else -> "v2.0.2 · 120Hz Ready"
                            }
                        }
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer.copy(0.85f)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = config.masterEnabled, onCheckedChange = onToggleMaster)
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (a11yEnabled) {
                        FilledTonalButton(onClick = onTogglePause) {
                            Icon(
                                if (config.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (config.paused) strings.resumeBtn else strings.pauseBtn)
                        }
                        OutlinedButton(onClick = onEnterBankMode) {
                            Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isVi) "VNeID / Bank" else "Bank Mode")
                        }
                    } else {
                        Button(onClick = onRestoreAccessibility) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (strings.isVi) "Bật Trợ năng" else "Enable Accessibility")
                        }
                    }
                }
            }
        }

        // Alert Banner if Accessibility, battery, or WRITE_SECURE_SETTINGS needs setup
        if (!a11yEnabled || !batteryIgnored || !secureSettingsOk) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                onClick = onOpenSystem
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (!a11yEnabled || !batteryIgnored) Icons.Rounded.WarningAmber else Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (!a11yEnabled || !batteryIgnored) Color(0xFFFBBF24) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Text(
                        when {
                            !a11yEnabled -> if (strings.isVi) "Chạm để bật lại Trợ năng (hoặc xem hướng dẫn 1 chạm)." else "Tap to re-enable Accessibility."
                            !batteryIgnored -> strings.batteryMissing
                            else -> if (strings.isVi) "Mẹo VNeID/MB Bank: cấp WRITE_SECURE_SETTINGS 1 lần rồi tắt ADB (không lo lỗi CA-E010)." else "Bank/VNeID tip: grant WRITE_SECURE_SETTINGS once & turn off ADB."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Live visual preview of handles
        SectionCard {
            PhoneHandlePreview(
                handles = config.handles,
                onSelectHandle = onSelectHandle
            )
            Text(
                strings.livePreviewHint,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Samsung OHO+ Core 2 Handle Cards (Left / Right)
        SectionCard(title = if (strings.isVi) "Tay nắm cử chỉ" else "Gesture Handles") {
            if (leftMain != null) {
                HandleEntryRow(
                    title = strings.sideLeft,
                    subtitle = strings.bindingDisplayName(leftMain.bindingFor(com.edgeflow.oho.core.model.GestureSlot.SHORT_STRAIGHT)) { it },
                    enabled = leftMain.enabled,
                    onToggle = { onToggleHandleSide(EdgeSide.LEFT, it) },
                    onClick = { onSelectHandle(leftMain) }
                )
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
            }
            if (rightMain != null) {
                HandleEntryRow(
                    title = strings.sideRight,
                    subtitle = strings.bindingDisplayName(rightMain.bindingFor(com.edgeflow.oho.core.model.GestureSlot.SHORT_STRAIGHT)) { it },
                    enabled = rightMain.enabled,
                    onToggle = { onToggleHandleSide(EdgeSide.RIGHT, it) },
                    onClick = { onSelectHandle(rightMain) }
                )
            }
        }

        // Grouped Samsung-style settings navigation
        SectionCard(title = if (strings.isVi) "Tùy chỉnh" else "Configuration") {
            NavRow(
                icon = Icons.Rounded.Palette,
                title = if (strings.isVi) "Cài đặt cử chỉ & Hiệu ứng" else "Gesture Settings & Style",
                subtitle = if (strings.isVi) "Khoảng cách vuốt, góc chéo, rung, hiệu ứng 120Hz" else "Swipe distance, angles, haptics, 120Hz animation",
                onClick = onOpenStyle
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            NavRow(
                icon = Icons.Rounded.Widgets,
                title = if (strings.isVi) "Công cụ nổi (Quick Tools)" else "Power Tools (Quick Tools)",
                subtitle = if (strings.isVi) "Quick Tools gọn kiểu Samsung, Launcher, Touchpad, Pie" else "Compact Samsung Quick Tools, Launcher, Touchpad, Pie",
                onClick = onOpenTools
            )
            HorizontalDivider(modifier = Modifier.padding(vertical = 2.dp))
            NavRow(
                icon = Icons.Rounded.Settings,
                title = if (strings.isVi) "VNeID / Ngân hàng, HyperOS & Cài đặt" else "Bank Mode, HyperOS & Settings",
                subtitle = if (strings.isVi) "Cấp WRITE_SECURE_SETTINGS 1 lần, ngoại lệ game, Sao lưu" else "One-time WRITE_SECURE_SETTINGS, exclusions, Backup",
                onClick = onOpenSystem
            )
        }

        // Quick live preview chips when service is active
        if (EdgeFlowAccessibilityService.isRunning) {
            SectionCard(title = strings.quickTestActions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for ((act, label) in listOf(
                        ActionType.QUICK_TOOLS to "Quick Tools",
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
private fun HandleEntryRow(
    title: String,
    subtitle: String,
    enabled: Boolean,
    onToggle: (Boolean) -> Unit,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 8.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Rounded.Swipe, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = enabled, onCheckedChange = onToggle)
    }
}

@Composable
private fun NavRow(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(22.dp))
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
