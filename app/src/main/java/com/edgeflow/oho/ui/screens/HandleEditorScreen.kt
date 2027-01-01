package com.edgeflow.oho.ui.screens

import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.CompareArrows
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.model.*
import com.edgeflow.oho.ui.components.*
import com.edgeflow.oho.ui.i18n.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun HandleEditorScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    appCatalog: AppCatalog,
    selectedHandleId: String,
    onSelectHandleId: (String) -> Unit,
    onUpdateConfig: ((EdgeFlowConfig) -> EdgeFlowConfig) -> Unit
) {
    val context = LocalContext.current
    val handle = config.handleById(selectedHandleId) ?: config.handles.first()
    var editingSlot by remember { mutableStateOf<GestureSlot?>(null) }
    var editingLandscape by remember { mutableStateOf(false) }

    editingSlot?.let { slot ->
        ActionPickerDialog(
            strings = strings,
            appCatalog = appCatalog,
            currentBinding = handle.bindingFor(slot),
            onDismiss = { editingSlot = null },
            onPicked = { binding ->
                onUpdateConfig { cfg ->
                    cfg.copy(handles = cfg.handles.map { h ->
                        if (h.id == handle.id) {
                            h.copy(bindings = h.bindings + (slot to binding))
                        } else h
                    })
                }
                editingSlot = null
            }
        )
    }

    fun mutateHandle(transform: (HandleConfig) -> HandleConfig) {
        onUpdateConfig { cfg ->
            cfg.copy(handles = cfg.handles.map { if (it.id == handle.id) transform(it) else it })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Side Selector (Left / Right)
        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
            EdgeSide.entries.forEachIndexed { idx, side ->
                SegmentedButton(
                    selected = handle.side == side,
                    onClick = {
                        val target = config.handles.firstOrNull { it.side == side && it.slot == handle.slot }
                        if (target != null) onSelectHandleId(target.id)
                    },
                    shape = SegmentedButtonDefaults.itemShape(idx, EdgeSide.entries.size)
                ) {
                    Text(if (side == EdgeSide.LEFT) strings.sideLeft else strings.sideRight)
                }
            }
        }

        // Slot Chips (Main / Top / Bottom — up to 6 independent handles)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            for (slot in HandleSlot.entries) {
                val h = config.handles.firstOrNull { it.side == handle.side && it.slot == slot } ?: continue
                FilterChip(
                    selected = h.id == handle.id,
                    onClick = { onSelectHandleId(h.id) },
                    label = {
                        val base = when (slot) {
                            HandleSlot.MAIN -> if (strings.isVi) "Giữa" else "Main"
                            HandleSlot.TOP -> strings.handleTop
                            HandleSlot.BOTTOM -> strings.handleBottom
                        }
                        Text(if (h.enabled) "● $base" else base)
                    },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Interactive Portrait / Landscape live preview
        SectionCard {
            PhoneHandlePreview(
                handles = config.handles,
                selectedHandleId = handle.id,
                isVi = strings.isVi,
                initialLandscape = editingLandscape,
                onOrientationChanged = { editingLandscape = it },
                onSelectHandle = { onSelectHandleId(it.id) }
            )
            Spacer(Modifier.height(6.dp))
            SwitchRow(
                title = "${strings.enableHandle} (${strings.handleLabel(handle)})",
                checked = handle.enabled,
                onCheckedChange = { on -> mutateHandle { it.copy(enabled = on) } }
            )
        }

        // Gestures card (6 slots with uniform 38dp One UI squircle icons)
        SectionCard(title = strings.gesturesTitle) {
            Text(
                strings.shortSwipeTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            for (slot in listOf(GestureSlot.SHORT_STRAIGHT, GestureSlot.SHORT_UP, GestureSlot.SHORT_DOWN)) {
                GestureBindingRow(
                    slot = slot,
                    label = strings.slotLabel(slot),
                    value = strings.bindingDisplayName(handle.bindingFor(slot)) { appCatalog.getAppLabel(it) },
                    isLong = false,
                    onClick = { editingSlot = slot }
                )
            }
            OneUiInsetDivider()
            Spacer(Modifier.height(4.dp))
            Text(
                strings.longSwipeTitle,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(bottom = 4.dp)
            )
            for (slot in listOf(GestureSlot.LONG_STRAIGHT, GestureSlot.LONG_UP, GestureSlot.LONG_DOWN)) {
                GestureBindingRow(
                    slot = slot,
                    label = strings.slotLabel(slot),
                    value = strings.bindingDisplayName(handle.bindingFor(slot)) { appCatalog.getAppLabel(it) },
                    isLong = true,
                    onClick = { editingSlot = slot }
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = {
                    val oppositeSide = if (handle.side == EdgeSide.LEFT) EdgeSide.RIGHT else EdgeSide.LEFT
                    onUpdateConfig { cfg ->
                        cfg.copy(handles = cfg.handles.map { h ->
                            if (h.side == oppositeSide && h.slot == handle.slot) {
                                h.copy(bindings = handle.bindings.toMap())
                            } else h
                        })
                    }
                    Toast.makeText(context, strings.copiedToast, Toast.LENGTH_SHORT).show()
                },
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Rounded.CompareArrows, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text(strings.copyToOpposite)
            }
        }

        // Portrait Geometry & Appearance
        SectionCard(title = if (strings.isVi) "Kích thước màn hình dọc (Portrait)" else "Portrait Handle Size & Position") {
            LabeledSlider(
                label = strings.widthDp,
                value = handle.widthDp,
                valueText = "${handle.widthDp.fmtInt()} dp",
                range = 6f..30f,
                onValueChange = { v ->
                    editingLandscape = false
                    mutateHandle { it.copy(widthDp = v) }
                }
            )
            LabeledSlider(
                label = strings.heightPct,
                value = handle.heightPercent,
                valueText = "${handle.heightPercent.fmtInt()}%",
                range = 10f..88f,
                onValueChange = { v ->
                    editingLandscape = false
                    mutateHandle { it.copy(heightPercent = v) }
                }
            )
            LabeledSlider(
                label = strings.positionPct,
                value = handle.positionPercent,
                valueText = "${handle.positionPercent.fmtInt()}%",
                range = 8f..95f,
                onValueChange = { v ->
                    editingLandscape = false
                    mutateHandle { it.copy(positionPercent = v) }
                }
            )
        }

        // Full Landscape Handle Customization Section
        SectionCard(title = if (strings.isVi) "Điều chỉnh màn hình nằm ngang (Landscape)" else "Landscape Handle Customization") {
            Text(
                strings.landscapeModeTitle,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.padding(bottom = 6.dp)
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in LandscapeMode.entries) {
                    FilterChip(
                        selected = config.landscapeMode == m,
                        onClick = {
                            editingLandscape = true
                            onUpdateConfig { it.copy(landscapeMode = m) }
                        },
                        label = { Text(strings.landscapeModeLabel(m)) }
                    )
                }
            }
            if (config.landscapeMode == LandscapeMode.ACTIVE_SEPARATE) {
                Spacer(Modifier.height(6.dp))
                LabeledSlider(
                    label = if (strings.isVi) "Độ dày vùng chạm ngang" else "Landscape touch width",
                    value = handle.landscapeWidthDp,
                    valueText = "${handle.landscapeWidthDp.fmtInt()} dp",
                    range = 6f..30f,
                    onValueChange = { v ->
                        editingLandscape = true
                        mutateHandle { it.copy(landscapeWidthDp = v) }
                    }
                )
                LabeledSlider(
                    label = if (strings.isVi) "Chiều dài tay nắm ngang" else "Landscape handle height",
                    value = handle.landscapeHeightPercent,
                    valueText = "${handle.landscapeHeightPercent.fmtInt()}%",
                    range = 12f..88f,
                    onValueChange = { v ->
                        editingLandscape = true
                        mutateHandle { it.copy(landscapeHeightPercent = v) }
                    }
                )
                LabeledSlider(
                    label = if (strings.isVi) "Vị trí dọc khi xoay ngang" else "Landscape vertical position",
                    value = handle.landscapePositionPercent,
                    valueText = "${handle.landscapePositionPercent.fmtInt()}%",
                    range = 10f..92f,
                    onValueChange = { v ->
                        editingLandscape = true
                        mutateHandle { it.copy(landscapePositionPercent = v) }
                    }
                )
            }
        }

        // Visual Appearance
        SectionCard(title = if (strings.isVi) "Màu sắc & Độ trong suốt" else "Appearance") {
            LabeledSlider(
                label = strings.opacityPct,
                value = handle.opacityPercent.toFloat(),
                valueText = "${handle.opacityPercent}%",
                range = 0f..100f,
                onValueChange = { v -> mutateHandle { it.copy(opacityPercent = v.toInt()) } }
            )
            LabeledSlider(
                label = strings.cornerRadius,
                value = handle.cornerRadiusDp,
                valueText = "${handle.cornerRadiusDp.fmtInt()} dp",
                range = 0f..22f,
                onValueChange = { v -> mutateHandle { it.copy(cornerRadiusDp = v) } }
            )
            ColorPaletteRow(
                label = strings.handleColor,
                selectedArgb = handle.colorArgb,
                onSelect = { c -> mutateHandle { it.copy(colorArgb = c) } }
            )
            SwitchRow(
                title = strings.strokeBorder,
                checked = handle.strokeEnabled,
                onCheckedChange = { on -> mutateHandle { it.copy(strokeEnabled = on) } }
            )
        }
    }
}

@Composable
private fun GestureBindingRow(
    slot: GestureSlot,
    label: String,
    value: String,
    isLong: Boolean,
    onClick: () -> Unit
) {
    val icon = when (slot.direction) {
        GestureDirection.UP -> Icons.Rounded.NorthEast
        GestureDirection.DOWN -> Icons.Rounded.SouthEast
        GestureDirection.STRAIGHT -> Icons.Rounded.East
    }
    val tint = if (isLong) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 7.dp, horizontal = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        OneUiIconBadge(icon = icon, tint = tint, boxSize = 36.dp, iconSize = 19.dp)
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.width(4.dp))
        Icon(
            Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(19.dp)
        )
    }
}
