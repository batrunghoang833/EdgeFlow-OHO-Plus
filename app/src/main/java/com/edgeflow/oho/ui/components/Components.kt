package com.edgeflow.oho.ui.components

import android.graphics.Bitmap
import android.graphics.Canvas as AndroidCanvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.StayCurrentLandscape
import androidx.compose.material.icons.rounded.StayCurrentPortrait
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.edgeflow.oho.core.compat.AppCatalog
import com.edgeflow.oho.core.compat.InstalledAppInfo
import com.edgeflow.oho.core.model.ActionCategory
import com.edgeflow.oho.core.model.ActionType
import com.edgeflow.oho.core.model.EdgeSide
import com.edgeflow.oho.core.model.GestureBinding
import com.edgeflow.oho.core.model.HandleConfig
import com.edgeflow.oho.core.model.LandscapeMode
import com.edgeflow.oho.ui.i18n.AppStrings
import kotlin.math.roundToInt

val PresetAccentColors = listOf(
    0xFF387AFFL, // Samsung One UI Blue
    0xFF4FC3F7L, // Good Lock Sky Cyan
    0xFF818CF8L, // Indigo
    0xFFA78BFAL, // Violet
    0xFF34D399L, // Emerald
    0xFF2DD4BFL, // Teal
    0xFFFBBF24L, // Amber
    0xFFFB7185L, // Rose
    0xFFFFFFFFL, // Pure White
    0xFF94A3B8L  // Slate
)

/**
 * Uniform 38dp Samsung One UI squircle icon badge with fixed 20dp inner glyph
 * so every icon across the entire app shares identical size and visual weight.
 */
@Composable
fun OneUiIconBadge(
    icon: ImageVector,
    tint: Color = MaterialTheme.colorScheme.primary,
    boxSize: Dp = 38.dp,
    iconSize: Dp = 20.dp
) {
    Box(
        modifier = Modifier
            .size(boxSize)
            .clip(RoundedCornerShape(13.dp))
            .background(tint.copy(alpha = 0.14f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(iconSize)
        )
    }
}

/**
 * Samsung One UI 7 grouped section card: external subtle subheader + clean 26dp rounded surface.
 */
@Composable
fun SectionCard(
    modifier: Modifier = Modifier,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(modifier = modifier.fillMaxWidth()) {
        if (title != null) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 14.dp, bottom = 6.dp, top = 2.dp)
            )
        }
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            tonalElevation = 0.dp
        ) {
            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                content()
            }
        }
    }
}

@Composable
fun OneUiInsetDivider(startIndent: Dp = 50.dp) {
    HorizontalDivider(
        modifier = Modifier.padding(start = startIndent, top = 2.dp, bottom = 2.dp),
        thickness = 0.7.dp,
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.65f)
    )
}

@Composable
fun LabeledSlider(
    label: String,
    value: Float,
    valueText: String,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
    steps: Int = 0
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(
                valueText,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = onValueChange,
            valueRange = range,
            steps = steps
        )
    }
}

@Composable
fun SwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
fun ColorPaletteRow(
    label: String,
    selectedArgb: Long,
    onSelect: (Long) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 8.dp))
        LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(PresetAccentColors) { argb ->
                val selected = argb == selectedArgb
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(Color(argb))
                        .border(
                            width = if (selected) 2.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.onBackground else Color.Gray.copy(0.45f),
                            shape = CircleShape
                        )
                        .clickable { onSelect(argb) },
                    contentAlignment = Alignment.Center
                ) {
                    if (selected) {
                        val checkTint = if (argb == 0xFFFFFFFFL || argb == 0xFFFBBF24L) Color.Black else Color.White
                        Icon(
                            Icons.Rounded.Check,
                            contentDescription = null,
                            tint = checkTint,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

/**
 * Interactive Samsung Good Lock miniature phone preview supporting BOTH Portrait and Landscape modes,
 * accurately mirroring `ContextRuleEvaluator` (`ACTIVE_SEPARATE`, `SHRINK`, and `DISABLE`).
 */
@Composable
fun PhoneHandlePreview(
    handles: List<HandleConfig>,
    selectedHandleId: String? = null,
    isVi: Boolean = true,
    landscapeMode: LandscapeMode = LandscapeMode.ACTIVE_SEPARATE,
    controlledLandscape: Boolean? = null,
    onOrientationChanged: ((Boolean) -> Unit)? = null,
    onSelectHandle: (HandleConfig) -> Unit
) {
    var internalLandscape by remember { mutableStateOf(false) }
    val landscape = controlledLandscape ?: internalLandscape

    fun setLandscape(value: Boolean) {
        internalLandscape = value
        onOrientationChanged?.invoke(value)
    }

    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Samsung-style compact Portrait / Landscape pill toggle
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = MaterialTheme.colorScheme.background
        ) {
            Row(modifier = Modifier.padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                PreviewModeChip(
                    selected = !landscape,
                    icon = Icons.Rounded.StayCurrentPortrait,
                    label = if (isVi) "Màn hình dọc" else "Portrait",
                    onClick = { setLandscape(false) }
                )
                PreviewModeChip(
                    selected = landscape,
                    icon = Icons.Rounded.StayCurrentLandscape,
                    label = if (isVi) "Xoay ngang" else "Landscape",
                    onClick = { setLandscape(true) }
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(if (landscape) 136.dp else 218.dp),
            contentAlignment = Alignment.Center
        ) {
            val frameColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.24f)
            val screenColor = MaterialTheme.colorScheme.background
            val phoneWidth = if (landscape) 244.dp else 124.dp
            val phoneHeight = if (landscape) 118.dp else 212.dp
            val hiddenInLandscape = landscape && landscapeMode == LandscapeMode.DISABLE

            Box(
                modifier = Modifier
                    .width(phoneWidth)
                    .height(phoneHeight)
                    .clip(RoundedCornerShape(22.dp))
                    .background(screenColor)
                    .border(2.2.dp, frameColor, RoundedCornerShape(22.dp))
            ) {
                // Punch-hole camera dot (top center in portrait, spaced cleanly inside left handle in landscape)
                Box(
                    modifier = Modifier
                        .align(if (landscape) Alignment.CenterStart else Alignment.TopCenter)
                        .padding(
                            start = if (landscape) 16.dp else 0.dp,
                            top = if (landscape) 0.dp else 7.dp
                        )
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(frameColor)
                )
                // Bottom gesture navigation bar
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = 5.dp)
                        .width(if (landscape) 64.dp else 42.dp)
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(frameColor.copy(alpha = 0.7f))
                )

                if (hiddenInLandscape) {
                    Text(
                        text = if (isVi) "Đang tắt khi xoay ngang" else "Disabled in Landscape",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.align(Alignment.Center)
                    )
                } else {
                    val selectedOutlineColor = MaterialTheme.colorScheme.primary
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val inset = 3.5.dp.toPx()
                        val vInset = if (landscape) 10.dp.toPx() else 18.dp.toPx()
                        val usableH = (h - vInset * 2f).coerceAtLeast(32f)
                        for (handle in handles) {
                            if (!handle.enabled) continue
                            val hPct = when {
                                landscape && landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapeHeightPercent
                                landscape && landscapeMode == LandscapeMode.SHRINK -> handle.heightPercent * 0.65f
                                else -> handle.heightPercent
                            }
                            val pPct = when {
                                landscape && landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapePositionPercent
                                else -> handle.positionPercent
                            }
                            val wDp = when {
                                landscape && landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapeWidthDp
                                landscape && landscapeMode == LandscapeMode.SHRINK -> (handle.widthDp * 0.8f).coerceAtLeast(6f)
                                else -> handle.widthDp
                            }

                            val pillH = (usableH * (hPct / 100f)).coerceIn(14.dp.toPx(), usableH * 0.94f)
                            val cy = (vInset + usableH * (pPct / 100f))
                                .coerceIn(vInset + pillH / 2f, h - vInset - pillH / 2f)
                            val pillW = (wDp * 0.38f).dp.toPx().coerceIn(4.5.dp.toPx(), 12.dp.toPx())
                            val x = if (handle.side == EdgeSide.LEFT) inset else w - inset - pillW
                            val alpha = if (handle.opacityPercent == 0) 0.38f else (handle.opacityPercent / 100f).coerceIn(0.65f, 1f)
                            val baseColor = Color(handle.colorArgb).copy(alpha = alpha)
                            drawRoundRect(
                                color = baseColor,
                                topLeft = Offset(x, cy - pillH / 2f),
                                size = Size(pillW, pillH),
                                cornerRadius = CornerRadius(pillW / 2f, pillW / 2f)
                            )
                            if (handle.id == selectedHandleId) {
                                drawRoundRect(
                                    color = selectedOutlineColor,
                                    topLeft = Offset(x - 1.5.dp.toPx(), cy - pillH / 2f - 1.5.dp.toPx()),
                                    size = Size(pillW + 3.dp.toPx(), pillH + 3.dp.toPx()),
                                    cornerRadius = CornerRadius(pillW, pillW),
                                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.8.dp.toPx())
                                )
                            }
                        }
                    }

                    // Touch targets for tapping handles in preview
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val maxH = maxHeight
                        for (handle in handles) {
                            if (!handle.enabled) continue
                            val hPct = when {
                                landscape && landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapeHeightPercent
                                landscape && landscapeMode == LandscapeMode.SHRINK -> handle.heightPercent * 0.65f
                                else -> handle.heightPercent
                            }
                            val pPct = when {
                                landscape && landscapeMode == LandscapeMode.ACTIVE_SEPARATE -> handle.landscapePositionPercent
                                else -> handle.positionPercent
                            }
                            val hDp = (maxH * (hPct / 100f)).coerceIn(20.dp, maxH * 0.90f)
                            val yDp = (maxH * (pPct / 100f) - hDp / 2f).coerceIn(0.dp, maxH - hDp)
                            Box(
                                modifier = Modifier
                                    .offset(y = yDp)
                                    .align(if (handle.side == EdgeSide.LEFT) Alignment.TopStart else Alignment.TopEnd)
                                    .width(28.dp)
                                    .height(hDp)
                                    .clickable { onSelectHandle(handle) }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PreviewModeChip(
    selected: Boolean,
    icon: ImageVector,
    label: String,
    onClick: () -> Unit
) {
    val bg = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
    val fg = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(17.dp))
            .background(bg)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(15.dp))
        Spacer(Modifier.width(5.dp))
        Text(label, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = fg)
    }
}

@Composable
fun ActionPickerDialog(
    strings: AppStrings,
    appCatalog: AppCatalog,
    currentBinding: GestureBinding,
    onDismiss: () -> Unit,
    onPicked: (GestureBinding) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<ActionCategory?>(null) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showUrlInput by remember { mutableStateOf(false) }

    if (showAppPicker) {
        SingleAppPickerDialog(
            strings = strings,
            appCatalog = appCatalog,
            onDismiss = { showAppPicker = false },
            onPick = { pkg, label ->
                onPicked(GestureBinding(ActionType.LAUNCH_APP, appPackage = pkg, customLabel = label))
            }
        )
        return
    }

    if (showUrlInput) {
        var urlText by remember { mutableStateOf(currentBinding.url.ifBlank { "https://" }) }
        AlertDialog(
            onDismissRequest = { showUrlInput = false },
            title = { Text(strings.enterUrlTitle) },
            text = {
                OutlinedTextField(
                    value = urlText,
                    onValueChange = { urlText = it },
                    singleLine = true,
                    placeholder = { Text("https://example.com") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val trimmed = urlText.trim()
                    if (trimmed.isNotEmpty()) {
                        onPicked(GestureBinding(ActionType.OPEN_URL, url = trimmed))
                    }
                }) { Text(strings.save) }
            },
            dismissButton = {
                TextButton(onClick = { showUrlInput = false }) { Text(strings.cancel) }
            }
        )
        return
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .fillMaxHeight(0.84f),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        strings.pickActionTitle,
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = strings.cancel)
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.searchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                )
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 10.dp)
                ) {
                    item {
                        FilterChip(
                            selected = selectedCategory == null,
                            onClick = { selectedCategory = null },
                            label = { Text(strings.allFilter) }
                        )
                    }
                    items(ActionCategory.entries) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = { selectedCategory = cat },
                            label = { Text(strings.categoryLabel(cat)) }
                        )
                    }
                }

                val q = query.trim().lowercase()
                val filtered = remember(q, selectedCategory, strings) {
                    ActionType.entries.filter { act ->
                        (selectedCategory == null || act.category == selectedCategory) &&
                            (q.isEmpty() || strings.actionLabel(act).lowercase().contains(q) || act.name.lowercase().contains(q))
                    }
                }

                LazyColumn(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(filtered) { action ->
                        val isSelected = action == currentBinding.action
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.background.copy(alpha = 0.65f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    when (action) {
                                        ActionType.LAUNCH_APP -> showAppPicker = true
                                        ActionType.OPEN_URL -> showUrlInput = true
                                        else -> onPicked(GestureBinding(action))
                                    }
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        strings.actionLabel(action),
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                    Text(
                                        strings.categoryLabel(action.category),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SingleAppPickerDialog(
    strings: AppStrings,
    appCatalog: AppCatalog,
    onDismiss: () -> Unit,
    onPick: (String, String) -> Unit
) {
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        apps = appCatalog.getLaunchableApps()
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.92f).fillMaxHeight(0.84f),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(strings.pickAppTitle, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    IconButton(onClick = onDismiss) { Icon(Icons.Rounded.Close, contentDescription = null) }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.searchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp)
                )
                if (loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    val q = query.trim().lowercase()
                    val filtered = remember(apps, q) {
                        apps.filter { q.isEmpty() || it.label.lowercase().contains(q) || it.packageName.lowercase().contains(q) }
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable { onPick(app.packageName, app.label) }
                                    .padding(horizontal = 8.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AppIconImage(appCatalog, app.packageName, modifier = Modifier.size(38.dp))
                                Column(modifier = Modifier.padding(start = 12.dp).weight(1f)) {
                                    Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    Text(app.packageName, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun MultiAppPickerDialog(
    title: String,
    strings: AppStrings,
    appCatalog: AppCatalog,
    initialSelected: List<String>,
    showGameFilter: Boolean = false,
    onDismiss: () -> Unit,
    onSave: (List<String>) -> Unit
) {
    var apps by remember { mutableStateOf<List<InstalledAppInfo>>(emptyList()) }
    var loading by remember { mutableStateOf(true) }
    var query by remember { mutableStateOf("") }
    var filterMode by remember { mutableIntStateOf(0) }
    val selected = remember { mutableStateListOf<String>().apply { addAll(initialSelected) } }

    LaunchedEffect(Unit) {
        apps = appCatalog.getLaunchableApps()
        loading = false
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            modifier = Modifier.fillMaxWidth(0.94f).fillMaxHeight(0.86f),
            shape = RoundedCornerShape(26.dp),
            color = MaterialTheme.colorScheme.surfaceVariant
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text("$title (${selected.size})", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onSave(selected.toList()) }) { Text(strings.done) }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(strings.searchHint) },
                    leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(bottom = 8.dp)) {
                    FilterChip(selected = filterMode == 0, onClick = { filterMode = 0 }, label = { Text(strings.allFilter) })
                    if (showGameFilter) {
                        FilterChip(selected = filterMode == 1, onClick = { filterMode = 1 }, label = { Text(strings.gamesFilter) })
                    }
                    FilterChip(selected = filterMode == 2, onClick = { filterMode = 2 }, label = { Text(strings.selectedFilter) })
                }
                if (loading) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else {
                    val q = query.trim().lowercase()
                    val filtered = apps.filter { app ->
                        val matchQuery = q.isEmpty() || app.label.lowercase().contains(q) || app.packageName.lowercase().contains(q)
                        val matchFilter = when (filterMode) {
                            1 -> app.isGame
                            2 -> app.packageName in selected
                            else -> true
                        }
                        matchQuery && matchFilter
                    }
                    LazyColumn(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        items(filtered, key = { it.packageName }) { app ->
                            val checked = app.packageName in selected
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        if (checked) selected.remove(app.packageName) else selected.add(app.packageName)
                                    }
                                    .padding(horizontal = 6.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(
                                    checked = checked,
                                    onCheckedChange = { isNow ->
                                        if (isNow && app.packageName !in selected) selected.add(app.packageName)
                                        else if (!isNow) selected.remove(app.packageName)
                                    }
                                )
                                AppIconImage(appCatalog, app.packageName, modifier = Modifier.size(36.dp))
                                Column(modifier = Modifier.padding(start = 10.dp).weight(1f)) {
                                    Text(app.label, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                                    if (app.isGame) {
                                        Text("Game", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AppIconImage(appCatalog: AppCatalog, packageName: String, modifier: Modifier = Modifier) {
    val bitmap = remember(packageName) {
        drawableToBitmap(appCatalog.getAppIcon(packageName))
    }
    if (bitmap != null) {
        Image(bitmap = bitmap.asImageBitmap(), contentDescription = null, modifier = modifier.clip(RoundedCornerShape(10.dp)))
    } else {
        Box(modifier = modifier.clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.outline.copy(0.3f)))
    }
}

private fun drawableToBitmap(drawable: Drawable?): Bitmap? {
    if (drawable == null) return null
    val size = 96
    val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(bmp)
    drawable.setBounds(0, 0, size, size)
    drawable.draw(canvas)
    return bmp
}

fun Float.fmtInt(): String = this.roundToInt().toString()
