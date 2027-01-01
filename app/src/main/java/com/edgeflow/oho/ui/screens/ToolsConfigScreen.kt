package com.edgeflow.oho.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.model.*
import com.edgeflow.oho.service.EdgeFlowAccessibilityService
import com.edgeflow.oho.ui.components.*
import com.edgeflow.oho.ui.i18n.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ToolsConfigScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    appCatalog: AppCatalog,
    onUpdateConfig: ((EdgeFlowConfig) -> EdgeFlowConfig) -> Unit
) {
    var showLauncherAppsDialog by remember { mutableStateOf(false) }
    var editingPieIndex by remember { mutableStateOf<Int?>(null) }

    if (showLauncherAppsDialog) {
        MultiAppPickerDialog(
            title = strings.manageLauncherApps,
            strings = strings,
            appCatalog = appCatalog,
            initialSelected = config.quickLauncher.apps,
            showGameFilter = false,
            onDismiss = { showLauncherAppsDialog = false },
            onSave = { apps ->
                onUpdateConfig { it.copy(quickLauncher = it.quickLauncher.copy(apps = apps)) }
                showLauncherAppsDialog = false
            }
        )
    }

    editingPieIndex?.let { idx ->
        val current = config.pieMenu.items.getOrNull(idx) ?: GestureBinding(ActionType.NONE)
        ActionPickerDialog(
            strings = strings,
            appCatalog = appCatalog,
            currentBinding = current,
            onDismiss = { editingPieIndex = null },
            onPicked = { picked ->
                onUpdateConfig { cfg ->
                    val list = cfg.pieMenu.items.toMutableList()
                    while (list.size <= idx) list.add(GestureBinding(ActionType.NONE))
                    list[idx] = picked
                    cfg.copy(pieMenu = cfg.pieMenu.copy(items = list))
                }
                editingPieIndex = null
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
        // Quick Tools
        SectionCard(title = strings.quickToolsSection) {
            SwitchRow(
                title = strings.qtBrightness,
                checked = config.showBrightnessSliderInQuickTools,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showBrightnessSliderInQuickTools = v) } }
            )
            SwitchRow(
                title = strings.qtVolume,
                checked = config.showVolumeSliderInQuickTools,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showVolumeSliderInQuickTools = v) } }
            )
            SwitchRow(
                title = strings.qtMedia,
                checked = config.showMediaControlsInQuickTools,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showMediaControlsInQuickTools = v) } }
            )
            LabeledSlider(
                label = if (strings.isVi) "Số cột Quick Panel khi xoay ngang" else "Landscape Quick Panel columns",
                value = config.quickToolsLandscapeColumns.toFloat(),
                valueText = if (strings.isVi) "${config.quickToolsLandscapeColumns} cột" else "${config.quickToolsLandscapeColumns} cols",
                range = 4f..6f,
                steps = 1,
                onValueChange = { v ->
                    onUpdateConfig { it.copy(quickToolsLandscapeColumns = v.toInt().coerceIn(4, 6)) }
                }
            )
            Text(
                if (strings.isVi)
                    "Mẹo: Khi vuốt mở Quick Panel từ cạnh trái hoặc cạnh phải, tâm cạnh của bảng sẽ tự căn đúng ngay vị trí ngón tay bạn vuốt (cả màn hình dọc lẫn xoay ngang)."
                else
                    "Tip: Quick Panel automatically aligns its edge center with your exact vertical swipe position in both Portrait and Landscape.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
            )
            Text(
                strings.qtButtons,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 6.dp, bottom = 6.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (item in QuickToolItem.entries) {
                    val selected = item in config.quickToolItems
                    FilterChip(
                        selected = selected,
                        onClick = {
                            onUpdateConfig { cfg ->
                                val next = cfg.quickToolItems.toMutableList()
                                if (item in next) {
                                    if (next.size > 1) next.remove(item)
                                } else {
                                    next.add(item)
                                }
                                cfg.copy(quickToolItems = next)
                            }
                        },
                        label = { Text(strings.quickToolLabel(item)) }
                    )
                }
            }
            PreviewToolButton(ActionType.QUICK_TOOLS, strings)
        }

        // Quick Launcher
        SectionCard(title = strings.quickLauncherSection) {
            OutlinedButton(
                onClick = { showLauncherAppsDialog = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Apps, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("${strings.manageLauncherApps} (${config.quickLauncher.apps.size})")
            }
            Spacer(Modifier.height(8.dp))
            LabeledSlider(
                label = strings.columnsLabel,
                value = config.quickLauncher.columns.toFloat(),
                valueText = "${config.quickLauncher.columns}",
                range = 3f..5f,
                steps = 1,
                onValueChange = { v ->
                    onUpdateConfig { it.copy(quickLauncher = it.quickLauncher.copy(columns = v.toInt())) }
                }
            )
            LabeledSlider(
                label = strings.rowsLabel,
                value = config.quickLauncher.rows.toFloat(),
                valueText = "${config.quickLauncher.rows}",
                range = 2f..4f,
                steps = 1,
                onValueChange = { v ->
                    onUpdateConfig { it.copy(quickLauncher = it.quickLauncher.copy(rows = v.toInt())) }
                }
            )
            SwitchRow(
                title = strings.loopPages,
                checked = config.quickLauncher.loopPages,
                onCheckedChange = { v -> onUpdateConfig { it.copy(quickLauncher = it.quickLauncher.copy(loopPages = v)) } }
            )
            SwitchRow(
                title = strings.closeOnLaunch,
                checked = config.quickLauncher.closeOnLaunch,
                onCheckedChange = { v -> onUpdateConfig { it.copy(quickLauncher = it.quickLauncher.copy(closeOnLaunch = v)) } }
            )
            PreviewToolButton(ActionType.QUICK_LAUNCHER, strings)
        }

        // Virtual Touchpad
        SectionCard(title = strings.touchpadSection) {
            val tp = config.touchpad
            LabeledSlider(
                label = strings.tpSensitivity,
                value = tp.sensitivity,
                valueText = "${"%.2f".format(tp.sensitivity)}x",
                range = 0.6f..3.2f,
                onValueChange = { v -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(sensitivity = v)) } }
            )
            LabeledSlider(
                label = strings.tpCursorSize,
                value = tp.cursorSizeDp,
                valueText = "${tp.cursorSizeDp.fmtInt()} dp",
                range = 16f..42f,
                onValueChange = { v -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(cursorSizeDp = v)) } }
            )
            LabeledSlider(
                label = strings.tpHeight,
                value = tp.padHeightDp,
                valueText = "${tp.padHeightDp.fmtInt()} dp",
                range = 130f..300f,
                onValueChange = { v -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(padHeightDp = v)) } }
            )
            LabeledSlider(
                label = strings.tpOpacity,
                value = tp.padOpacityPercent.toFloat(),
                valueText = "${tp.padOpacityPercent}%",
                range = 40f..100f,
                onValueChange = { v -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(padOpacityPercent = v.toInt())) } }
            )
            LabeledSlider(
                label = strings.tpAutoHide,
                value = tp.autoHideSeconds.toFloat(),
                valueText = if (tp.autoHideSeconds == 0) "Off" else "${tp.autoHideSeconds}s",
                range = 0f..60f,
                onValueChange = { v -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(autoHideSeconds = v.toInt())) } }
            )
            ColorPaletteRow(
                label = if (strings.isVi) "Màu con trỏ" else "Cursor color",
                selectedArgb = tp.cursorColorArgb,
                onSelect = { c -> onUpdateConfig { it.copy(touchpad = it.touchpad.copy(cursorColorArgb = c)) } }
            )
            PreviewToolButton(ActionType.VIRTUAL_TOUCHPAD, strings)
        }

        // Radial Pie Menu (Reddit wishlist!)
        SectionCard(title = strings.pieSection) {
            LabeledSlider(
                label = strings.pieRadius,
                value = config.pieMenu.radiusDp,
                valueText = "${config.pieMenu.radiusDp.fmtInt()} dp",
                range = 100f..170f,
                onValueChange = { v -> onUpdateConfig { it.copy(pieMenu = it.pieMenu.copy(radiusDp = v)) } }
            )
            Text(
                strings.pieSlots,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            val slots = config.pieMenu.items
            for (i in 0 until 8) {
                val binding = slots.getOrNull(i) ?: GestureBinding(ActionType.NONE)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { editingPieIndex = i }
                        .padding(vertical = 8.dp, horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        "#${i + 1}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(34.dp)
                    )
                    Text(
                        strings.bindingDisplayName(binding) { appCatalog.getAppLabel(it) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.weight(1f)
                    )
                    Icon(Icons.Rounded.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            PreviewToolButton(ActionType.PIE_MENU, strings)
        }

        // Floating Nav Bar
        SectionCard(title = strings.floatNavSection) {
            val fn = config.floatingNav
            SwitchRow(
                title = strings.fnLock,
                checked = fn.showLock,
                onCheckedChange = { v -> onUpdateConfig { it.copy(floatingNav = it.floatingNav.copy(showLock = v)) } }
            )
            SwitchRow(
                title = strings.fnPullDown,
                checked = fn.showPullDown,
                onCheckedChange = { v -> onUpdateConfig { it.copy(floatingNav = it.floatingNav.copy(showPullDown = v)) } }
            )
            LabeledSlider(
                label = strings.fnOpacity,
                value = fn.opacityPercent.toFloat(),
                valueText = "${fn.opacityPercent}%",
                range = 40f..100f,
                onValueChange = { v -> onUpdateConfig { it.copy(floatingNav = it.floatingNav.copy(opacityPercent = v.toInt())) } }
            )
            LabeledSlider(
                label = strings.tpAutoHide,
                value = fn.autoHideSeconds.toFloat(),
                valueText = if (fn.autoHideSeconds == 0) "Off" else "${fn.autoHideSeconds}s",
                range = 0f..30f,
                onValueChange = { v -> onUpdateConfig { it.copy(floatingNav = it.floatingNav.copy(autoHideSeconds = v.toInt())) } }
            )
            PreviewToolButton(ActionType.FLOATING_NAV, strings)
        }
    }
}

@Composable
private fun PreviewToolButton(action: ActionType, strings: AppStrings) {
    if (!EdgeFlowAccessibilityService.isRunning) return
    Spacer(Modifier.height(6.dp))
    FilledTonalButton(
        onClick = { EdgeFlowAccessibilityService.instance?.triggerToolForPreview(action) },
        modifier = Modifier.fillMaxWidth()
    ) {
        Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(if (strings.isVi) "Mở thử ngay" else "Preview now")
    }
}
