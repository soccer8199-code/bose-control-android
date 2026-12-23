package com.bosecontrol.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bosecontrol.audio.EqEngineStatus
import com.bosecontrol.bmap.preset.TenBandEqPreset
import com.bosecontrol.bmap.preset.TenBandEqSettings
import com.bosecontrol.bmap.preset.TenBandEqSpec
import com.bosecontrol.bmap.protocol.EqCurveMath
import com.bosecontrol.ui.theme.OneUiTheme
import com.bosecontrol.ui.theme.OneUiTokens
import com.bosecontrol.ui.theme.tabular
import java.util.UUID
import kotlin.math.abs

enum class EqPanelMode {
    HEADPHONE_3_BAND,
    PRECISION_10_BAND
}

/**
 * One UI 7 2-segment capsule switch: Headphone 3-Band (BMAP) vs Precision 10-Band (Android).
 */
@Composable
fun OneUiEqModeSegmentedSwitch(
    selected: EqPanelMode,
    tenBandActive: Boolean,
    onSelect: (EqPanelMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val chrome = OneUiTheme.chrome
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceVariant,
        border = BorderStroke(1.dp, chrome.cardBorder),
        modifier = modifier
            .fillMaxWidth()
            .height(44.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EqModeTab(
                label = "간편 3밴드",
                isSelected = selected == EqPanelMode.HEADPHONE_3_BAND,
                showActiveDot = false,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(EqPanelMode.HEADPHONE_3_BAND)
                },
                modifier = Modifier.weight(1f)
            )
            EqModeTab(
                label = "세부 10밴드",
                isSelected = selected == EqPanelMode.PRECISION_10_BAND,
                showActiveDot = tenBandActive,
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onSelect(EqPanelMode.PRECISION_10_BAND)
                },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun EqModeTab(
    label: String,
    isSelected: Boolean,
    showActiveDot: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqModeBg_$label"
    )
    val fg by animateColorAsState(
        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqModeFg_$label"
    )

    Box(
        modifier = modifier
            .fillMaxHeight()
            .clip(CircleShape)
            .background(bg)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (showActiveDot) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.secondary)
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = fg,
                maxLines = 1
            )
        }
    }
}

/**
 * Live 10-point smooth Catmull-Rom Cubic Bézier EQ Curve Visualizer (-12..+12 dB).
 */
@Composable
fun OneUiTenBandCurveVisualizer(
    settings: TenBandEqSettings,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    height: Dp = 176.dp
) {
    val norm = settings.normalized()
    val animatedGains = List(TenBandEqSpec.BAND_COUNT) { idx ->
        val animated by animateFloatAsState(
            targetValue = norm.gainsDb[idx],
            animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
            label = "eq10CurveBand_$idx"
        )
        animated
    }

    val chrome = OneUiTheme.chrome
    val primary = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
    }
    val surfaceColor = MaterialTheme.colorScheme.surface
    val majorGuideColor = chrome.chartGridMajor
    val minorGuideColor = chrome.chartGridMinor
    val subtleBg = chrome.chartBackground
    val axisTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val chartShape = RoundedCornerShape(20.dp)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(chartShape)
            .background(subtleBg)
            .border(1.dp, chrome.cardBorder, chartShape)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(height - 34.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val zeroY = EqCurveMath.tenBandGainToNormalizedY(0f) * h
                    val topY = EqCurveMath.tenBandGainToNormalizedY(12f) * h
                    val bottomY = EqCurveMath.tenBandGainToNormalizedY(-12f) * h
                    val plusSixY = EqCurveMath.tenBandGainToNormalizedY(6f) * h
                    val minusSixY = EqCurveMath.tenBandGainToNormalizedY(-6f) * h
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f), 0f)
                    val gradientBrush = Brush.verticalGradient(
                        colors = listOf(
                            primary.copy(alpha = if (enabled) 0.25f else 0.10f),
                            primary.copy(alpha = 0.04f),
                            Color.Transparent
                        ),
                        startY = topY,
                        endY = h
                    )
                    val strokePath = Path()
                    val fillPath = Path()
                    val strokeStyle = Stroke(width = 2.8.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val guidePx = 1.dp.toPx()
                    val zeroPx = 1.2.dp.toPx()
                    val haloR = 6.5.dp.toPx()
                    val outerR = 4.dp.toPx()
                    val innerR = 2.6.dp.toPx()

                    onDrawBehind {
                        listOf(topY, plusSixY, minusSixY, bottomY).forEach { y ->
                            drawLine(
                                color = minorGuideColor,
                                start = Offset(0f, y),
                                end = Offset(w, y),
                                strokeWidth = guidePx
                            )
                        }
                        drawLine(
                            color = majorGuideColor,
                            start = Offset(0f, zeroY),
                            end = Offset(w, zeroY),
                            strokeWidth = zeroPx,
                            pathEffect = dashEffect
                        )

                        val anchors = EqCurveMath.buildTenBandAnchorPoints(animatedGains)
                        val segments = EqCurveMath.buildTenBandCubicSegments(animatedGains)

                        anchors.forEach { pt ->
                            drawLine(
                                color = minorGuideColor.copy(alpha = 0.65f),
                                start = Offset(pt.x * w, topY),
                                end = Offset(pt.x * w, bottomY),
                                strokeWidth = guidePx
                            )
                        }

                        strokePath.reset()
                        val first = segments.first().p0
                        strokePath.moveTo(first.x * w, first.y * h)
                        for (seg in segments) {
                            strokePath.cubicTo(
                                seg.c1.x * w, seg.c1.y * h,
                                seg.c2.x * w, seg.c2.y * h,
                                seg.p1.x * w, seg.p1.y * h
                            )
                        }

                        fillPath.reset()
                        fillPath.addPath(strokePath)
                        fillPath.lineTo(anchors.last().x * w, h)
                        fillPath.lineTo(anchors.first().x * w, h)
                        fillPath.close()

                        drawPath(path = fillPath, brush = gradientBrush)
                        drawPath(path = strokePath, color = primary, style = strokeStyle)

                        anchors.forEach { pt ->
                            val c = Offset(pt.x * w, pt.y * h)
                            drawCircle(color = primary.copy(alpha = 0.20f), radius = haloR, center = c)
                            drawCircle(color = surfaceColor, radius = outerR, center = c)
                            drawCircle(color = primary, radius = innerR, center = c)
                        }
                    }
                }
        ) {

            Text(
                "+12",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.TopStart)
            )
            Text(
                "0 dB",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Text(
                "-12",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.65f),
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }

        // ISO frequency legend across bottom
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TenBandEqSpec.ISO_LABELS.forEach { freq ->
                Text(
                    text = freq,
                    style = MaterialTheme.typography.labelSmall.tabular(),
                    color = axisTextColor.copy(alpha = 0.78f),
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 10-Band Vertical Capsule Fader Rack:
 * - On wide screens (>= 480dp, Fold unfolded / Tab S9 Ultra): all 10 bands fit simultaneously.
 * - On narrow screens (< 480dp, Fold cover): horizontal scroll with generous 48dp per column to prevent mis-taps.
 */
@Composable
fun OneUiTenBandFaderRack(
    settings: TenBandEqSettings,
    enabled: Boolean,
    onBandChanged: (index: Int, gainDb: Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val norm = settings.normalized()
    BoxWithConstraints(modifier = modifier.fillMaxWidth()) {
        val isWide = maxWidth >= 460.dp
        if (isWide) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                for (i in 0 until TenBandEqSpec.BAND_COUNT) {
                    VerticalBandCapsuleFader(
                        freqLabel = TenBandEqSpec.ISO_LABELS[i],
                        gainDb = norm.gainsDb[i],
                        enabled = enabled,
                        onGainChanged = { onBandChanged(i, it) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        } else {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                for (i in 0 until TenBandEqSpec.BAND_COUNT) {
                    VerticalBandCapsuleFader(
                        freqLabel = TenBandEqSpec.ISO_LABELS[i],
                        gainDb = norm.gainsDb[i],
                        enabled = enabled,
                        onGainChanged = { onBandChanged(i, it) },
                        modifier = Modifier.width(48.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun VerticalBandCapsuleFader(
    freqLabel: String,
    gainDb: Float,
    enabled: Boolean,
    onGainChanged: (Float) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var liveGain by remember(gainDb) { mutableFloatStateOf(TenBandEqSpec.roundToHalfDb(gainDb)) }
    var isDragging by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    val animGain by animateFloatAsState(
        targetValue = liveGain,
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "fader_$freqLabel"
    )
    // 1:1 finger-locked response during drag; crisp spring on preset jump
    val displayGain = if (isDragging) liveGain else animGain

    val chrome = OneUiTheme.chrome
    val trackColor = chrome.trackStrong
    val activeColor = if (enabled) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.62f)
    }
    val centerMark = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.46f)
    val thumbInner = MaterialTheme.colorScheme.surface
    val faderShape = RoundedCornerShape(15.dp)

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = TenBandEqSpec.formatDb(liveGain),
            style = MaterialTheme.typography.labelSmall.tabular(),
            fontWeight = if (liveGain != 0f) FontWeight.Bold else FontWeight.Medium,
            color = if (liveGain != 0f && enabled) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            textAlign = TextAlign.Center,
            maxLines = 1
        )

        Box(
            modifier = Modifier
                .width(30.dp)
                .height(148.dp)
                .clip(faderShape)
                .background(trackColor)
                .border(0.75.dp, chrome.cardBorder, faderShape)
                .onSizeChanged { barSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val h = barSize.height.coerceAtLeast(1)
                        val next = EqCurveMath.verticalFractionToHalfDb(offset.y / h.toFloat())
                        if (next != liveGain) {
                            if (next == 0f || next.toInt() != liveGain.toInt()) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            }
                            liveGain = next
                            onGainChanged(next)
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            val h = barSize.height.coerceAtLeast(1)
                            val next = EqCurveMath.verticalFractionToHalfDb(start.y / h.toFloat())
                            if (next != liveGain) {
                                if (next == 0f) haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                liveGain = next
                                onGainChanged(next)
                            }
                        },
                        onVerticalDrag = { change, _ ->
                            change.consume()
                            val h = barSize.height.coerceAtLeast(1)
                            val next = EqCurveMath.verticalFractionToHalfDb(change.position.y / h.toFloat())
                            if (next != liveGain) {
                                if (next == 0f || (liveGain < 0f && next > 0f) || (liveGain > 0f && next < 0f)) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                liveGain = next
                                onGainChanged(next)
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            onGainChanged(liveGain)
                        },
                        onDragCancel = {
                            isDragging = false
                            liveGain = TenBandEqSpec.roundToHalfDb(gainDb)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val inset = w * 0.5f
                val span = (h - inset * 2f).coerceAtLeast(1f)
                val centerY = inset + span * 0.5f
                val targetY = inset + ((12f - displayGain) / 24f) * span

                // 0 dB center guide mark
                drawLine(
                    color = centerMark,
                    start = Offset(w * 0.22f, centerY),
                    end = Offset(w * 0.78f, centerY),
                    strokeWidth = 1.4.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Bidirectional active fill from 0 dB center
                if (abs(targetY - centerY) > 1f) {
                    val top = minOf(centerY, targetY)
                    val barH = abs(targetY - centerY)
                    drawRoundRect(
                        color = activeColor.copy(alpha = 0.85f),
                        topLeft = Offset(w * 0.16f, top),
                        size = Size(w * 0.68f, barH),
                        cornerRadius = CornerRadius(w * 0.34f, w * 0.34f)
                    )
                }

                // Tactile thumb knob
                drawCircle(
                    color = activeColor,
                    radius = w * 0.35f,
                    center = Offset(w * 0.5f, targetY)
                )
                drawCircle(
                    color = thumbInner,
                    radius = w * 0.18f,
                    center = Offset(w * 0.5f, targetY)
                )
            }
        }

        Text(
            text = freqLabel,
            style = MaterialTheme.typography.labelSmall.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            maxLines = 1
        )
    }
}

/**
 * Complete 10-Band Precision EQ view embedded inside SoundEqSection.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun TenBandPrecisionEqPanel(
    enabled: Boolean,
    autoPreamp: Boolean,
    manualPreampDb: Float,
    limiterEnabled: Boolean,
    settings: TenBandEqSettings,
    presets: List<TenBandEqPreset>,
    activePresetId: String?,
    engineStatus: EqEngineStatus,
    onEnabledChange: (Boolean) -> Unit,
    onAutoPreampChange: (Boolean) -> Unit,
    onManualPreampChange: (Float) -> Unit,
    onLimiterChange: (Boolean) -> Unit,
    onBandChanged: (index: Int, gainDb: Float) -> Unit,
    onSelectPreset: (TenBandEqPreset) -> Unit,
    onEditPreset: (TenBandEqPreset) -> Unit,
    onSaveNewPreset: () -> Unit,
    onOverwriteActivePreset: (String) -> Unit,
    onResetFlat: () -> Unit,
    onRestoreDefaults: () -> Unit
) {
    val chrome = OneUiTheme.chrome
    val effectivePreamp = settings.effectivePreampDb(autoPreamp, manualPreampDb)
    val selectedPreset = presets.firstOrNull { it.id == activePresetId }

    // 1. Master ON/OFF + Engine Status Pill
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = "세부 이퀄라이저",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Surface(
                    shape = CircleShape,
                    color = when (engineStatus) {
                        is EqEngineStatus.Active -> MaterialTheme.colorScheme.secondaryContainer
                        is EqEngineStatus.AttachFailed, is EqEngineStatus.UnsupportedApi -> MaterialTheme.colorScheme.errorContainer
                        EqEngineStatus.Disabled -> MaterialTheme.colorScheme.surfaceVariant
                    },
                    border = if (engineStatus is EqEngineStatus.Disabled) BorderStroke(0.75.dp, chrome.cardBorder) else null
                ) {
                    Text(
                        text = engineStatus.shortLabelKo(),
                        style = MaterialTheme.typography.labelSmall.tabular(),
                        fontWeight = FontWeight.SemiBold,
                        color = when (engineStatus) {
                            is EqEngineStatus.Active -> MaterialTheme.colorScheme.onSecondaryContainer
                            is EqEngineStatus.AttachFailed, is EqEngineStatus.UnsupportedApi -> MaterialTheme.colorScheme.onErrorContainer
                            EqEngineStatus.Disabled -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = "이 기기에서 재생되는 소리에 적용돼요",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = enabled,
            onCheckedChange = onEnabledChange,
            enabled = engineStatus !is EqEngineStatus.UnsupportedApi
        )
    }

    if (engineStatus is EqEngineStatus.AttachFailed) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = MaterialTheme.colorScheme.errorContainer,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = "이 기기에서는 세부 EQ를 켤 수 없어요.",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
            )
        }
    }

    // Device EQ overlap notice chip when enabled
    if (enabled) {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.75.dp, chrome.cardBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Rounded.Info,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "기기 기본 EQ와 함께 켜면 소리가 달라질 수 있어요.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    // Sound protection + Live compensation readout + Limiter compact control bar
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        FilterChip(
            selected = autoPreamp,
            onClick = { onAutoPreampChange(!autoPreamp) },
            label = { Text("음질 보호", maxLines = 1) },
            leadingIcon = if (autoPreamp) {
                { Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(15.dp)) }
            } else null
        )
        FilterChip(
            selected = limiterEnabled,
            onClick = { onLimiterChange(!limiterEnabled) },
            label = { Text("최대음 제한", maxLines = 1) }
        )
        Spacer(Modifier.weight(1f))
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceVariant,
            border = BorderStroke(0.75.dp, chrome.cardBorder)
        ) {
            Text(
                text = "보정 ${TenBandEqSpec.formatDb(effectivePreamp)} dB",
                style = MaterialTheme.typography.labelSmall.tabular(),
                fontWeight = FontWeight.Bold,
                color = if (effectivePreamp < 0f) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
            )
        }
    }

    // Manual compensation slider when Sound Protection is OFF
    if (!autoPreamp) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                "음량 보정",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Slider(
                value = manualPreampDb,
                onValueChange = { onManualPreampChange(TenBandEqSpec.clampManualPreamp(it)) },
                valueRange = TenBandEqSpec.MIN_MANUAL_PREAMP_DB..TenBandEqSpec.MAX_MANUAL_PREAMP_DB,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${TenBandEqSpec.formatDb(manualPreampDb)} dB",
                style = MaterialTheme.typography.labelSmall.tabular(),
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }

    // 2. Live 10-Point Cubic Bézier EQ Curve (176.dp)
    OneUiTenBandCurveVisualizer(
        settings = settings,
        enabled = enabled,
        height = 176.dp
    )

    // 3. Horizontal Scrollable 10-Band Presets (8 built-in + unlimited user custom)
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(presets, key = { it.id }) { preset ->
            val isSelected = activePresetId == preset.id
            val chipBg by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "eq10Chip_${preset.id}"
            )
            val chipFg by animateColorAsState(
                targetValue = if (isSelected) {
                    MaterialTheme.colorScheme.onPrimary
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "eq10ChipFg_${preset.id}"
            )

            Surface(
                shape = CircleShape,
                color = chipBg,
                contentColor = chipFg,
                border = if (!isSelected) BorderStroke(0.75.dp, chrome.cardBorder) else null,
                modifier = Modifier
                    .clip(CircleShape)
                    .combinedClickable(
                        onClick = { onSelectPreset(preset) },
                        onLongClick = { onEditPreset(preset) }
                    )
            ) {
                Text(
                    text = preset.name,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
        }
    }

    // Preset subtitle + quick CRUD actions
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = selectedPreset?.subtitle ?: "직접 조절 중 · 프리셋을 길게 눌러 편집",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        if (selectedPreset != null) {
            TextButton(
                onClick = { onEditPreset(selectedPreset) },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)
            ) {
                Text("편집", style = MaterialTheme.typography.labelSmall)
            }
        }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        FilledTonalButton(
            onClick = onSaveNewPreset,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
        ) {
            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(15.dp))
            Spacer(Modifier.width(3.dp))
            Text("저장", style = MaterialTheme.typography.labelMedium)
        }
        if (selectedPreset != null) {
            OutlinedButton(
                onClick = { onOverwriteActivePreset(selectedPreset.id) },
                shape = CircleShape,
                contentPadding = PaddingValues(horizontal = 11.dp, vertical = 6.dp)
            ) {
                Text("덮어쓰기", style = MaterialTheme.typography.labelMedium)
            }
        }
        Spacer(Modifier.weight(1f))
        TextButton(
            onClick = onResetFlat,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text("모두 0", style = MaterialTheme.typography.labelMedium)
        }
        TextButton(
            onClick = onRestoreDefaults,
            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
        ) {
            Text(
                "기본 복원",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

    // 4. 10-Band Vertical Capsule Fader Rack
    OneUiTenBandFaderRack(
        settings = settings,
        enabled = enabled,
        onBandChanged = onBandChanged
    )
}

/**
 * One UI 7 ModalBottomSheet for creating, editing, or deleting a custom 10-band EQ preset.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TenBandPresetEditorSheet(
    initial: TenBandEqPreset?,
    currentSettings: TenBandEqSettings,
    onDismiss: () -> Unit,
    onSave: (TenBandEqPreset) -> Unit,
    onDelete: ((String) -> Unit)? = null
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var subtitle by remember { mutableStateOf(initial?.subtitle ?: "") }
    var editedSettings by remember { mutableStateOf(initial?.settings?.normalized() ?: currentSettings.normalized()) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        shape = RoundedCornerShape(topStart = OneUiTokens.SheetTopCorner, topEnd = OneUiTokens.SheetTopCorner),
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 22.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial == null) "새 세부 EQ 저장" else "세부 EQ 편집",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                FilledTonalButton(
                    onClick = { editedSettings = currentSettings.normalized() },
                    shape = CircleShape,
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 5.dp)
                ) {
                    Text("현재 값 적용", style = MaterialTheme.typography.labelSmall)
                }
            }

            OneUiTenBandCurveVisualizer(
                settings = editedSettings,
                enabled = true,
                height = 136.dp
            )

            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("프리셋 이름") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = subtitle,
                onValueChange = { subtitle = it },
                label = { Text("설명 (선택)") },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )

            OneUiTenBandFaderRack(
                settings = editedSettings,
                enabled = true,
                onBandChanged = { idx, gain -> editedSettings = editedSettings.withBand(idx, gain) }
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (initial != null && onDelete != null) {
                    OutlinedButton(
                        onClick = { onDelete(initial.id) },
                        shape = CircleShape,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("삭제")
                    }
                }
                Spacer(Modifier.weight(1f))
                TextButton(onClick = onDismiss) { Text("취소") }
                Button(
                    enabled = name.isNotBlank(),
                    shape = CircleShape,
                    onClick = {
                        onSave(
                            TenBandEqPreset(
                                id = initial?.id ?: "eq10_custom_${UUID.randomUUID().toString().take(8)}",
                                name = name.trim(),
                                subtitle = subtitle.trim().ifBlank { "내 EQ" },
                                settings = editedSettings.normalized(),
                                isBuiltIn = initial?.isBuiltIn ?: false
                            )
                        )
                    }
                ) {
                    Text("저장")
                }
            }
        }
    }
}
