package com.edgeflow.oho.ui.screens

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.edgeflow.oho.core.compat.HapticHelper
import com.edgeflow.oho.core.model.AnimationStyle
import com.edgeflow.oho.core.model.EdgeFlowConfig
import com.edgeflow.oho.core.model.HapticStyle
import com.edgeflow.oho.ui.components.*
import com.edgeflow.oho.ui.i18n.AppStrings

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun StyleFeedbackScreen(
    config: EdgeFlowConfig,
    strings: AppStrings,
    onUpdateConfig: ((EdgeFlowConfig) -> EdgeFlowConfig) -> Unit
) {
    val context = LocalContext.current

    // Smooth looping preview pulse mimicking 120Hz swipe feedback
    val infinite = rememberInfiniteTransition(label = "swipePreview")
    val pull by infinite.animateFloat(
        initialValue = 0.15f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pull"
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Animation Style + Live Canvas Preview
        SectionCard(title = strings.animSection) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.background)
            ) {
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val cy = size.height / 2f
                    val color = Color(config.animationColorArgb)
                    val scale = (config.animationSizePercent / 100f).coerceIn(0.6f, 1.5f)
                    val edgeX = size.width
                    val reach = (64f * pull * scale).coerceAtMost(size.width * 0.45f)

                    when (config.animationStyle) {
                        AnimationStyle.CURVED_LINE -> {
                            val span = 88f * scale
                            val p = Path().apply {
                                moveTo(edgeX, cy - span)
                                cubicTo(edgeX, cy - span * 0.45f, edgeX - reach, cy - span * 0.35f, edgeX - reach, cy)
                                cubicTo(edgeX - reach, cy + span * 0.35f, edgeX, cy + span * 0.45f, edgeX, cy + span)
                                close()
                            }
                            drawPath(p, color.copy(alpha = 0.85f))
                            if (config.animationOutlineEnabled) {
                                drawPath(p, Color.White.copy(alpha = 0.7f), style = Stroke(width = 2.5f))
                            }
                        }
                        AnimationStyle.ARROW -> {
                            val r = (18f + 14f * pull) * scale
                            val cx = edgeX - reach - 14f
                            drawCircle(color.copy(alpha = 0.88f), r, Offset(cx, cy))
                            if (config.animationOutlineEnabled) {
                                drawCircle(Color.White.copy(alpha = 0.7f), r, Offset(cx, cy), style = Stroke(2.5f))
                            }
                        }
                        AnimationStyle.BUBBLE_ICON -> {
                            val r = 28f * scale
                            val cx = edgeX - 24f - reach * 1.15f
                            drawCircle(color.copy(alpha = 0.9f), r, Offset(cx, cy))
                            if (config.animationOutlineEnabled) {
                                drawCircle(Color.White.copy(alpha = 0.7f), r, Offset(cx, cy), style = Stroke(2.5f))
                            }
                        }
                        AnimationStyle.MINIMAL_LINE -> {
                            drawLine(color, Offset(edgeX, cy), Offset(edgeX - reach * 1.25f, cy), strokeWidth = 6f * scale)
                            drawCircle(color, 10f * scale, Offset(edgeX - reach * 1.25f, cy))
                        }
                        AnimationStyle.NONE -> Unit
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Text(strings.animStyle, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                for (st in AnimationStyle.entries) {
                    FilterChip(
                        selected = config.animationStyle == st,
                        onClick = { onUpdateConfig { it.copy(animationStyle = st) } },
                        label = { Text(strings.animationLabel(st)) }
                    )
                }
            }
            ColorPaletteRow(
                label = strings.animColor,
                selectedArgb = config.animationColorArgb,
                onSelect = { c -> onUpdateConfig { it.copy(animationColorArgb = c) } }
            )
            LabeledSlider(
                label = strings.animSize,
                value = config.animationSizePercent.toFloat(),
                valueText = "${config.animationSizePercent}%",
                range = 60f..150f,
                onValueChange = { v -> onUpdateConfig { it.copy(animationSizePercent = v.toInt()) } }
            )
            SwitchRow(
                title = strings.animOutline,
                checked = config.animationOutlineEnabled,
                onCheckedChange = { v -> onUpdateConfig { it.copy(animationOutlineEnabled = v) } }
            )
            SwitchRow(
                title = strings.animHintLabel,
                checked = config.showActionHintLabel,
                onCheckedChange = { v -> onUpdateConfig { it.copy(showActionHintLabel = v) } }
            )
        }

        // Haptic Feedback
        SectionCard(title = strings.hapticSection) {
            HapticChoiceRow(strings.hapticShort, config.shortHaptic, strings) { h ->
                HapticHelper.perform(context, h)
                onUpdateConfig { it.copy(shortHaptic = h) }
            }
            HapticChoiceRow(strings.hapticLong, config.longHaptic, strings) { h ->
                HapticHelper.perform(context, h)
                onUpdateConfig { it.copy(longHaptic = h) }
            }
            HapticChoiceRow(strings.hapticCancel, config.cancelHaptic, strings) { h ->
                HapticHelper.perform(context, h)
                onUpdateConfig { it.copy(cancelHaptic = h) }
            }
        }

        // Physics & Angles
        SectionCard(title = strings.physicsSection) {
            LabeledSlider(
                label = strings.shortDist,
                value = config.shortSwipeDistanceDp,
                valueText = "${config.shortSwipeDistanceDp.fmtInt()} dp",
                range = 20f..80f,
                onValueChange = { v ->
                    onUpdateConfig { cfg ->
                        cfg.copy(
                            shortSwipeDistanceDp = v,
                            longSwipeDistanceDp = cfg.longSwipeDistanceDp.coerceAtLeast(v + 24f)
                        )
                    }
                }
            )
            LabeledSlider(
                label = strings.longDist,
                value = config.longSwipeDistanceDp,
                valueText = "${config.longSwipeDistanceDp.fmtInt()} dp",
                range = (config.shortSwipeDistanceDp + 24f)..180f,
                onValueChange = { v -> onUpdateConfig { it.copy(longSwipeDistanceDp = v) } }
            )
            LabeledSlider(
                label = strings.diagAngle,
                value = config.diagonalAngleDeg,
                valueText = "${config.diagonalAngleDeg.fmtInt()}°",
                range = 15f..52f,
                onValueChange = { v -> onUpdateConfig { it.copy(diagonalAngleDeg = v) } }
            )
            LabeledSlider(
                label = strings.cancelThreshold,
                value = config.cancelBackThresholdDp,
                valueText = "${config.cancelBackThresholdDp.fmtInt()} dp",
                range = 6f..42f,
                onValueChange = { v -> onUpdateConfig { it.copy(cancelBackThresholdDp = v) } }
            )
            SwitchRow(
                title = strings.scrollPassthrough,
                subtitle = if (strings.isVi)
                    "Vuốt dọc sát cạnh sẽ bỏ qua cử chỉ để không kẹt cuộn trang."
                else
                    "Ignores steep vertical edge drags so scrolling never gets stuck.",
                checked = config.verticalScrollPassthrough,
                onCheckedChange = { v -> onUpdateConfig { it.copy(verticalScrollPassthrough = v) } }
            )
            SwitchRow(
                title = strings.longHoldTrigger,
                checked = config.longSwipeTriggerOnHold,
                onCheckedChange = { v -> onUpdateConfig { it.copy(longSwipeTriggerOnHold = v) } }
            )
            if (config.longSwipeTriggerOnHold) {
                LabeledSlider(
                    label = strings.longHoldMs,
                    value = config.longSwipeHoldMs.toFloat(),
                    valueText = "${config.longSwipeHoldMs} ms",
                    range = 120f..600f,
                    onValueChange = { v -> onUpdateConfig { it.copy(longSwipeHoldMs = v.toLong()) } }
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HapticChoiceRow(
    label: String,
    selected: HapticStyle,
    strings: AppStrings,
    onSelect: (HapticStyle) -> Unit
) {
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(bottom = 4.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (h in HapticStyle.entries) {
                FilterChip(
                    selected = h == selected,
                    onClick = { onSelect(h) },
                    label = { Text(strings.hapticLabel(h)) }
                )
            }
        }
    }
}
