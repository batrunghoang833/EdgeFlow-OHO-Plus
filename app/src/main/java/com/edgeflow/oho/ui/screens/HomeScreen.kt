package com.edgeflow.oho.ui.screens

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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.HyperOsHelper
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import com.edgeflow.oho.ui.components.PhoneHandlePreview
import com.edgeflow.oho.ui.components.SectionCard
import com.edgeflow.oho.ui.i18n.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HomeScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    a11yEnabled: Boolean,
    overlayEnabled: Boolean,
    batteryIgnored: Boolean,
    onToggleMaster: (Boolean) -> Unit,
    onTogglePause: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onOpenHyperOsGuide: () -> Unit,
    onSelectHandle: (HandleConfig) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Hero Header Card
        val isActive = config.masterEnabled && !config.paused && a11yEnabled
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = if (isActive) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            strings.appName,
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer
                            else MaterialTheme.colorScheme.onSurface
                        )
                        Spacer(Modifier.height(2.dp))
                        val statusText = when {
                            !a11yEnabled -> strings.a11yMissing
                            !config.masterEnabled -> strings.masterOff
                            config.paused -> strings.pausedLabel
                            else -> strings.activeReady
                        }
                        Text(
                            statusText,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isActive) MaterialTheme.colorScheme.onPrimaryContainer.copy(0.85f)
                            else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = config.masterEnabled,
                        onCheckedChange = onToggleMaster
                    )
                }

                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (config.masterEnabled && a11yEnabled) {
                        FilledTonalButton(onClick = onTogglePause) {
                            Icon(
                                if (config.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (config.paused) strings.resumeBtn else strings.pauseBtn)
                        }
                    } else if (!a11yEnabled) {
                        Button(onClick = onOpenAccessibility) {
                            Icon(Icons.Rounded.AccessibilityNew, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(strings.grant)
                        }
                    }
                    OutlinedButton(onClick = onOpenHyperOsGuide) {
                        Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(17.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(if (strings.isVi) "Tối ưu" else "Health")
                    }
                }
            }
        }

        // HyperOS / Permission warning card
        if (HyperOsHelper.isXiaomiFamily || !a11yEnabled || !batteryIgnored) {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = if (!a11yEnabled || !batteryIgnored) Color(0xFF3A2B12) else MaterialTheme.colorScheme.surfaceVariant,
                onClick = onOpenHyperOsGuide
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (!a11yEnabled || !batteryIgnored) Icons.Rounded.WarningAmber else Icons.Rounded.VerifiedUser,
                        contentDescription = null,
                        tint = if (!a11yEnabled || !batteryIgnored) Color(0xFFFBBF24) else Color(0xFF4ADE80),
                        modifier = Modifier.size(26.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            strings.openHyperOsGuide,
                            style = MaterialTheme.typography.titleSmall,
                            color = if (!a11yEnabled || !batteryIgnored) Color(0xFFFFE082) else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            strings.hyperOsAlertDesc,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (!a11yEnabled || !batteryIgnored) Color(0xFFFFE082).copy(0.85f) else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        // Service Status Chips
        SectionCard(title = strings.serviceStatusTitle) {
            StatusRow(ok = a11yEnabled, text = if (a11yEnabled) strings.a11yGranted else strings.a11yMissing)
            StatusRow(ok = overlayEnabled, text = if (overlayEnabled) strings.overlayGranted else strings.overlayMissing)
            StatusRow(ok = batteryIgnored, text = if (batteryIgnored) strings.batteryGranted else strings.batteryMissing)
            Spacer(Modifier.height(4.dp))
            Text(
                HyperOsHelper.deviceSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Live interactive handle preview
        SectionCard(title = strings.livePreview) {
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

        // Quick live test launcher for overlays
        if (EdgeFlowAccessibilityService.isRunning) {
            SectionCard(title = strings.quickTestActions) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val previews = listOf(
                        ActionType.QUICK_TOOLS to "Quick Tools",
                        ActionType.QUICK_LAUNCHER to "Quick Launcher",
                        ActionType.TASK_SWITCHER to "Task Switcher",
                        ActionType.VIRTUAL_TOUCHPAD to "Touchpad",
                        ActionType.FLOATING_NAV to "Floating Nav",
                        ActionType.PIE_MENU to "Pie Menu"
                    )
                    for ((act, label) in previews) {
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
private fun StatusRow(ok: Boolean, text: String) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.ErrorOutline,
            contentDescription = null,
            tint = if (ok) Color(0xFF4ADE80) else Color(0xFFFBBF24),
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (ok) FontWeight.Normal else FontWeight.Medium
        )
    }
}
