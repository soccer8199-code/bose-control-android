package com.bosecontrol.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.NoiseAware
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.bosecontrol.bmap.protocol.AnrMode
import com.bosecontrol.bmap.protocol.DeviceCategory
import com.bosecontrol.bmap.protocol.EqCurveMath
import com.bosecontrol.bmap.protocol.EqSettings
import com.bosecontrol.bmap.protocol.SpatialMode
import com.bosecontrol.bmap.theme.ThemeMode
import com.bosecontrol.bmap.widget.AncBarLogic
import com.bosecontrol.ui.theme.OneUiTheme
import com.bosecontrol.ui.theme.OneUiTokens
import com.bosecontrol.ui.theme.tabular

/**
 * Option D (QC Bold Mark) 26dp mini symbol for the in-app Logo 1 top header:
 * Rounded squircle (#161A23) + crisp geometric "QC" vector + Electric Blue 1-tap dot (#3B82F6).
 */
@Composable
fun QcBoldMarkMiniSymbol(
    modifier: Modifier = Modifier
) {
    val bgTop = Color(0xFF1A2138)
    val bgBottom = Color(0xFF111521)
    val electricBlue = Color(0xFF3B82F6)

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Brush.linearGradient(listOf(bgTop, bgBottom)))
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val strokeW = w * 0.095f

            // Bold geometric "Q" ring + tail
            val qCenter = Offset(w * 0.34f, h * 0.56f)
            val r = w * 0.175f
            drawCircle(
                color = Color.White,
                radius = r,
                center = qCenter,
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )
            drawLine(
                color = Color.White,
                start = Offset(w * 0.415f, h * 0.64f),
                end = Offset(w * 0.505f, h * 0.765f),
                strokeWidth = strokeW * 0.96f,
                cap = StrokeCap.Round
            )

            // Bold geometric "C"
            val cLeft = w * 0.69f - r
            val cTop = h * 0.56f - r
            drawArc(
                color = Color.White,
                startAngle = 46f,
                sweepAngle = 268f,
                useCenter = false,
                topLeft = Offset(cLeft, cTop),
                size = Size(r * 2f, r * 2f),
                style = Stroke(width = strokeW, cap = StrokeCap.Round)
            )

            // Top-right Electric Blue 1-tap dot + soft glow ring
            val dotCenter = Offset(w * 0.80f, h * 0.24f)
            drawCircle(
                color = electricBlue.copy(alpha = 0.36f),
                radius = w * 0.115f,
                center = dotCenter
            )
            drawCircle(
                color = electricBlue,
                radius = w * 0.068f,
                center = dotCenter
            )
        }
    }
}

/**
 * Adaptive Bose device silhouette that switches cleanly between Over-Ear Headphones,
 * In-Ear Earbuds (QC Ultra Earbuds / Earbuds II / Gen 1), and Open-Ear Cuffs (Ultra Open).
 */
@Composable
fun BoseDeviceSilhouetteCanvas(
    category: DeviceCategory,
    connected: Boolean,
    ancLevel: Int,
    modifier: Modifier = Modifier
) {
    when (category) {
        DeviceCategory.HEADPHONES -> HeadphoneSilhouetteCanvas(connected, ancLevel, modifier)
        DeviceCategory.EARBUDS -> EarbudsSilhouetteCanvas(connected, ancLevel, modifier)
        DeviceCategory.OPEN_EAR -> OpenEarSilhouetteCanvas(connected, modifier)
    }
}

/**
 * Custom Bose QC Ultra Earbuds twin contoured silhouette drawn cleanly on Canvas.
 */
@Composable
fun EarbudsSilhouetteCanvas(
    connected: Boolean,
    ancLevel: Int,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val subtleText = MaterialTheme.colorScheme.onSurfaceVariant

    val rimColor by animateColorAsState(
        targetValue = if (connected) primary else subtleText.copy(alpha = 0.55f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "earbudRim"
    )
    val bodyColor = onSurface.copy(alpha = if (connected) 0.88f else 0.45f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        if (connected) {
            val haloAlpha = 0.08f + (ancLevel.coerceIn(0, 10) / 10f) * 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = haloAlpha), Color.Transparent),
                    center = Offset(cx, h * 0.52f),
                    radius = w * 0.50f
                ),
                radius = w * 0.50f,
                center = Offset(cx, h * 0.52f)
            )
        }

        // Left earbud body + contoured stem + silicone tip
        val budW = w * 0.25f
        val budH = h * 0.28f
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.16f, h * 0.24f),
            size = Size(budW, budH),
            cornerRadius = CornerRadius(budW * 0.48f, budW * 0.48f)
        )
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.23f, h * 0.44f),
            size = Size(w * 0.11f, h * 0.34f),
            cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
        )
        drawCircle(
            color = surfaceVariant,
            radius = w * 0.085f,
            center = Offset(w * 0.18f, h * 0.38f)
        )
        drawLine(
            color = rimColor,
            start = Offset(w * 0.285f, h * 0.48f),
            end = Offset(w * 0.285f, h * 0.72f),
            strokeWidth = w * 0.024f,
            cap = StrokeCap.Round
        )

        // Right earbud body + contoured stem + silicone tip
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.84f - budW, h * 0.24f),
            size = Size(budW, budH),
            cornerRadius = CornerRadius(budW * 0.48f, budW * 0.48f)
        )
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.66f, h * 0.44f),
            size = Size(w * 0.11f, h * 0.34f),
            cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
        )
        drawCircle(
            color = surfaceVariant,
            radius = w * 0.085f,
            center = Offset(w * 0.82f, h * 0.38f)
        )
        drawLine(
            color = rimColor,
            start = Offset(w * 0.715f, h * 0.48f),
            end = Offset(w * 0.715f, h * 0.72f),
            strokeWidth = w * 0.024f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Custom Bose Ultra Open Earbuds twin C-cuff silhouette drawn cleanly on Canvas.
 */
@Composable
fun OpenEarSilhouetteCanvas(
    connected: Boolean,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val subtleText = MaterialTheme.colorScheme.onSurfaceVariant

    val rimColor by animateColorAsState(
        targetValue = if (connected) primary else subtleText.copy(alpha = 0.55f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "openEarRim"
    )
    val bodyColor = onSurface.copy(alpha = if (connected) 0.88f else 0.45f)

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        if (connected) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = 0.14f), Color.Transparent),
                    center = Offset(cx, h * 0.52f),
                    radius = w * 0.50f
                ),
                radius = w * 0.50f,
                center = Offset(cx, h * 0.52f)
            )
        }

        val cuffStroke = w * 0.075f
        // Left open-ear C-cuff + acoustic barrel
        drawArc(
            color = bodyColor,
            startAngle = 120f,
            sweepAngle = 220f,
            useCenter = false,
            topLeft = Offset(w * 0.14f, h * 0.25f),
            size = Size(w * 0.30f, h * 0.46f),
            style = Stroke(width = cuffStroke, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = rimColor,
            topLeft = Offset(w * 0.32f, h * 0.30f),
            size = Size(w * 0.11f, h * 0.34f),
            cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
        )

        // Right open-ear C-cuff + acoustic barrel
        drawArc(
            color = bodyColor,
            startAngle = 200f,
            sweepAngle = 220f,
            useCenter = false,
            topLeft = Offset(w * 0.56f, h * 0.25f),
            size = Size(w * 0.30f, h * 0.46f),
            style = Stroke(width = cuffStroke, cap = StrokeCap.Round)
        )
        drawRoundRect(
            color = rimColor,
            topLeft = Offset(w * 0.57f, h * 0.30f),
            size = Size(w * 0.11f, h * 0.34f),
            cornerRadius = CornerRadius(w * 0.055f, w * 0.055f)
        )
    }
}

/**
 * Custom Bose QuietComfort Ultra 2 over-ear headphone silhouette drawn cleanly on Canvas.
 */
@Composable
fun HeadphoneSilhouetteCanvas(
    connected: Boolean,
    ancLevel: Int,
    modifier: Modifier = Modifier
) {
    val primary = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    val surfaceVariant = MaterialTheme.colorScheme.surfaceVariant
    val subtleText = MaterialTheme.colorScheme.onSurfaceVariant

    val rimColor by animateColorAsState(
        targetValue = if (connected) primary else subtleText.copy(alpha = 0.55f),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "headphoneRim"
    )
    val bodyColor = onSurface.copy(alpha = if (connected) 0.88f else 0.45f)
    val cushionColor = surfaceVariant

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val cx = w * 0.5f

        // Subtle ambient acoustic halo when connected
        if (connected) {
            val haloAlpha = 0.08f + (ancLevel.coerceIn(0, 10) / 10f) * 0.10f
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(primary.copy(alpha = haloAlpha), Color.Transparent),
                    center = Offset(cx, h * 0.56f),
                    radius = w * 0.52f
                ),
                radius = w * 0.52f,
                center = Offset(cx, h * 0.56f)
            )
        }

        // Sculpted outer headband arch (QC Ultra wide smooth silhouette)
        val bandStroke = w * 0.085f
        val archRectTop = h * 0.10f
        val archRectHeight = h * 0.68f
        val archLeft = w * 0.16f
        val archWidth = w * 0.68f
        drawArc(
            color = bodyColor,
            startAngle = 192f,
            sweepAngle = 156f,
            useCenter = false,
            topLeft = Offset(archLeft, archRectTop),
            size = Size(archWidth, archRectHeight),
            style = Stroke(width = bandStroke, cap = StrokeCap.Round)
        )

        // Subtle metallic highlight along upper headband ridge
        drawArc(
            color = rimColor.copy(alpha = if (connected) 0.65f else 0.25f),
            startAngle = 212f,
            sweepAngle = 116f,
            useCenter = false,
            topLeft = Offset(archLeft + bandStroke * 0.18f, archRectTop + bandStroke * 0.12f),
            size = Size(archWidth - bandStroke * 0.36f, archRectHeight - bandStroke * 0.24f),
            style = Stroke(width = bandStroke * 0.22f, cap = StrokeCap.Round)
        )

        // Signature QC Ultra tapered metallic yokes
        val yokeWidth = w * 0.042f
        drawLine(
            color = rimColor.copy(alpha = 0.85f),
            start = Offset(w * 0.185f, h * 0.45f),
            end = Offset(w * 0.225f, h * 0.57f),
            strokeWidth = yokeWidth,
            cap = StrokeCap.Round
        )
        drawLine(
            color = rimColor.copy(alpha = 0.85f),
            start = Offset(w * 0.815f, h * 0.45f),
            end = Offset(w * 0.775f, h * 0.57f),
            strokeWidth = yokeWidth,
            cap = StrokeCap.Round
        )

        // Left & right sculpted over-ear cups
        val cupW = w * 0.20f
        val cupH = h * 0.34f
        val cupTop = h * 0.52f
        val cupRadius = CornerRadius(cupW * 0.50f, cupW * 0.50f)

        // Left outer shell
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.13f, cupTop),
            size = Size(cupW, cupH),
            cornerRadius = cupRadius
        )
        // Left plush inner cushion
        drawRoundRect(
            color = cushionColor,
            topLeft = Offset(w * 0.27f, cupTop + h * 0.025f),
            size = Size(w * 0.09f, cupH - h * 0.05f),
            cornerRadius = CornerRadius(w * 0.045f, w * 0.045f)
        )
        // Left acoustic accent bar
        drawLine(
            color = rimColor,
            start = Offset(w * 0.19f, cupTop + cupH * 0.28f),
            end = Offset(w * 0.19f, cupTop + cupH * 0.72f),
            strokeWidth = w * 0.022f,
            cap = StrokeCap.Round
        )

        // Right outer shell
        drawRoundRect(
            color = bodyColor,
            topLeft = Offset(w * 0.87f - cupW, cupTop),
            size = Size(cupW, cupH),
            cornerRadius = cupRadius
        )
        // Right plush inner cushion
        drawRoundRect(
            color = cushionColor,
            topLeft = Offset(w * 0.64f, cupTop + h * 0.025f),
            size = Size(w * 0.09f, cupH - h * 0.05f),
            cornerRadius = CornerRadius(w * 0.045f, w * 0.045f)
        )
        // Right acoustic accent bar
        drawLine(
            color = rimColor,
            start = Offset(w * 0.81f, cupTop + cupH * 0.28f),
            end = Offset(w * 0.81f, cupTop + cupH * 0.72f),
            strokeWidth = w * 0.022f,
            cap = StrokeCap.Round
        )
    }
}

/**
 * Samsung One UI 7 Quick Panel-style thick tactile capsule slider for ANC (0..10).
 * Supports both direct tap and horizontal drag with spring fill animation and haptic step ticks.
 */
@Composable
fun OneUiAncCapsuleSlider(
    level: Int,
    onLevelCommitted: (Int) -> Unit,
    onPreviewChanged: (Int) -> Unit = {},
    modifier: Modifier = Modifier,
    height: Dp = 50.dp
) {
    val haptic = LocalHapticFeedback.current
    var liveLevel by remember(level) { mutableIntStateOf(AncBarLogic.clampAnc(level)) }
    var isDragging by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    val targetFraction = (liveLevel / AncBarLogic.MAX_ANC.toFloat()).coerceIn(0f, 1f)
    val animatedFraction by animateFloatAsState(
        targetValue = targetFraction,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioNoBouncy,
            stiffness = Spring.StiffnessMedium
        ),
        label = "ancFillFraction"
    )
    // 1:1 zero-lag finger tracking while dragging; crisp spring on tap or preset jump
    val displayFraction = if (isDragging) targetFraction else animatedFraction

    val chrome = OneUiTheme.chrome
    val trackColor = chrome.trackStrong
    val activeFillColor = MaterialTheme.colorScheme.primary
    val onActiveColor = MaterialTheme.colorScheme.onPrimary
    val inactiveDotColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.42f)
    val activeDotColor = MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.46f)
    val capsuleShape = RoundedCornerShape(height / 2)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(capsuleShape)
            .background(trackColor)
            .border(1.dp, chrome.cardBorder, capsuleShape)
            .onSizeChanged { barSize = it }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val width = barSize.width.coerceAtLeast(1)
                    val chosen = AncBarLogic.fractionToAncLevel(offset.x / width.toFloat())
                    if (chosen != liveLevel) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    liveLevel = chosen
                    onPreviewChanged(chosen)
                    onLevelCommitted(chosen)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { startOffset ->
                        isDragging = true
                        val width = barSize.width.coerceAtLeast(1)
                        val chosen = AncBarLogic.fractionToAncLevel(startOffset.x / width.toFloat())
                        if (chosen != liveLevel) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            liveLevel = chosen
                            onPreviewChanged(chosen)
                        }
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val width = barSize.width.coerceAtLeast(1)
                        val chosen = AncBarLogic.fractionToAncLevel(change.position.x / width.toFloat())
                        if (chosen != liveLevel) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            liveLevel = chosen
                            onPreviewChanged(chosen)
                        }
                    },
                    onDragEnd = {
                        isDragging = false
                        onLevelCommitted(liveLevel)
                    },
                    onDragCancel = {
                        isDragging = false
                        liveLevel = AncBarLogic.clampAnc(level)
                        onPreviewChanged(liveLevel)
                    }
                )
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val h = size.height
            val w = size.width
            val minPillWidth = h // keep left cap perfectly round even at level 0
            val fillW = minPillWidth + (w - minPillWidth) * displayFraction

            // Filled capsule
            drawRoundRect(
                color = if (liveLevel == 0) activeFillColor.copy(alpha = 0.32f) else activeFillColor,
                topLeft = Offset.Zero,
                size = Size(fillW, h),
                cornerRadius = CornerRadius(h / 2f, h / 2f)
            )

            // Subtle 0..10 detent dots along track
            val inset = h * 0.5f
            val span = (w - inset * 2f).coerceAtLeast(1f)
            for (step in 1..10) {
                val x = inset + (step / 10f) * span
                val isInsideFill = x <= fillW - h * 0.18f
                val isCurrent = step == liveLevel
                val radius = if (isCurrent) 3.2.dp.toPx() else 1.8.dp.toPx()
                drawCircle(
                    color = when {
                        isCurrent && liveLevel > 0 -> onActiveColor.copy(alpha = 0.92f)
                        isInsideFill -> activeDotColor
                        else -> inactiveDotColor
                    },
                    radius = radius,
                    center = Offset(x, h * 0.5f)
                )
            }
        }

        // Leading icon inside the left capsule head
        Box(
            modifier = Modifier
                .size(height)
                .align(Alignment.CenterStart),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.NoiseAware,
                contentDescription = null,
                tint = if (liveLevel > 0) onActiveColor else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/**
 * One UI 7 4-segment capsule control for QC35 / QC35 II Discrete ANR (강함 | 약함 | 바람 | 끔).
 */
@Composable
fun OneUiAnrSegmentedPill(
    selected: AnrMode,
    onSelect: (AnrMode) -> Unit,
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
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AnrMode.displayOrder.forEach { mode ->
                val isSelected = selected == mode
                val bg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "anrBg_${mode.name}"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "anrFg_${mode.name}"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.shortLabelKo,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * One UI 7 3-segment capsule control for Spatial / Immersive Audio (Off | Still | Motion).
 */
@Composable
fun OneUiSpatialSegmentedPill(
    selected: SpatialMode,
    onSelect: (SpatialMode) -> Unit,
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
            SpatialMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val bg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "spatialBg_${mode.name}"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "spatialFg_${mode.name}"
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = mode.shortLabelKo,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * Clean One UI pill toggle button with spring color animation (for Wind Block & ActiveSense).
 */
@Composable
fun OneUiTogglePill(
    title: String,
    subtitle: String,
    checked: Boolean,
    icon: ImageVector,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val chrome = OneUiTheme.chrome
    val bgColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggleBg_$title"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.primary.copy(alpha = if (chrome.isDark) 0.45f else 0.35f)
        } else {
            chrome.cardBorder
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggleBorder_$title"
    )
    val iconTint by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggleIcon_$title"
    )
    val titleColor by animateColorAsState(
        targetValue = if (checked) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        },
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "toggleTitle_$title"
    )

    Surface(
        onClick = {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            onCheckedChange(!checked)
        },
        shape = RoundedCornerShape(OneUiTokens.PillCorner),
        color = bgColor,
        border = BorderStroke(1.dp, borderColor),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .clip(CircleShape)
                    .background(
                        if (checked) {
                            MaterialTheme.colorScheme.primary.copy(alpha = if (chrome.isDark) 0.24f else 0.16f)
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(18.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = titleColor,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = if (checked) "켜짐" else subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = if (checked) {
                        MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.85f)
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Live 3-band Cubic Bézier EQ Curve visualizer (allEQ / QuietRebellion inspired)
 * with spring-animated morphing across EQ presets.
 */
@Composable
fun OneUiEqCurveVisualizer(
    eq: EqSettings,
    modifier: Modifier = Modifier,
    height: Dp = 156.dp
) {
    val animBass by animateFloatAsState(
        targetValue = eq.bass.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqCurveBass"
    )
    val animMid by animateFloatAsState(
        targetValue = eq.mid.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqCurveMid"
    )
    val animTreble by animateFloatAsState(
        targetValue = eq.treble.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "eqCurveTreble"
    )

    val chrome = OneUiTheme.chrome
    val primary = MaterialTheme.colorScheme.primary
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
                .height(height - 32.dp)
                .drawWithCache {
                    val w = size.width
                    val h = size.height
                    val zeroY = EqCurveMath.levelToNormalizedY(0f) * h
                    val topGuideY = EqCurveMath.levelToNormalizedY(10f) * h
                    val bottomGuideY = EqCurveMath.levelToNormalizedY(-10f) * h
                    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
                    val gradientBrush = Brush.verticalGradient(
                        colors = listOf(
                            primary.copy(alpha = 0.24f),
                            primary.copy(alpha = 0.05f),
                            Color.Transparent
                        ),
                        startY = topGuideY,
                        endY = h
                    )
                    val strokePath = Path()
                    val fillPath = Path()
                    val strokeStyle = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                    val guideStrokePx = 1.dp.toPx()
                    val zeroStrokePx = 1.2.dp.toPx()
                    val haloRadius = 9.dp.toPx()
                    val outerDotRadius = 5.5.dp.toPx()
                    val innerDotRadius = 3.5.dp.toPx()

                    onDrawBehind {
                        drawLine(
                            color = minorGuideColor,
                            start = Offset(0f, topGuideY),
                            end = Offset(w, topGuideY),
                            strokeWidth = guideStrokePx
                        )
                        drawLine(
                            color = minorGuideColor,
                            start = Offset(0f, bottomGuideY),
                            end = Offset(w, bottomGuideY),
                            strokeWidth = guideStrokePx
                        )
                        drawLine(
                            color = majorGuideColor,
                            start = Offset(0f, zeroY),
                            end = Offset(w, zeroY),
                            strokeWidth = zeroStrokePx,
                            pathEffect = dashEffect
                        )
                        listOf(EqCurveMath.BASS_X, EqCurveMath.MID_X, EqCurveMath.TREBLE_X).forEach { nx ->
                            drawLine(
                                color = minorGuideColor,
                                start = Offset(nx * w, topGuideY),
                                end = Offset(nx * w, bottomGuideY),
                                strokeWidth = guideStrokePx
                            )
                        }

                        val segments = EqCurveMath.buildCubicSegments(animBass, animMid, animTreble)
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
                        fillPath.lineTo(w, h)
                        fillPath.lineTo(0f, h)
                        fillPath.close()

                        drawPath(path = fillPath, brush = gradientBrush)
                        drawPath(path = strokePath, color = primary, style = strokeStyle)

                        val anchors = listOf(
                            EqCurveMath.BASS_X to EqCurveMath.levelToNormalizedY(animBass),
                            EqCurveMath.MID_X to EqCurveMath.levelToNormalizedY(animMid),
                            EqCurveMath.TREBLE_X to EqCurveMath.levelToNormalizedY(animTreble)
                        )
                        anchors.forEach { (nx, ny) ->
                            val center = Offset(nx * w, ny * h)
                            drawCircle(color = primary.copy(alpha = 0.20f), radius = haloRadius, center = center)
                            drawCircle(color = surfaceColor, radius = outerDotRadius, center = center)
                            drawCircle(color = primary, radius = innerDotRadius, center = center)
                        }
                    }
                }
        ) {

            // Crisp tabular dB scale labels on left edge
            Text(
                "+10",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.TopStart)
            )
            Text(
                "0 dB",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.CenterStart)
            )
            Text(
                "-10",
                style = MaterialTheme.typography.labelSmall.tabular(),
                color = axisTextColor.copy(alpha = 0.85f),
                modifier = Modifier.align(Alignment.BottomStart)
            )
        }

        // Frequency band axis labels
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            EqBandAxisLabel("저음", eq.bass)
            EqBandAxisLabel("중음", eq.mid)
            EqBandAxisLabel("고음", eq.treble)
        }
    }
}

@Composable
private fun EqBandAxisLabel(title: String, value: Int) {
    val formatted = if (value > 0) "+$value" else "$value"
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            title,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            formatted,
            style = MaterialTheme.typography.labelSmall.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (value != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

/**
 * Bidirectional center-zero One UI capsule slider for -10..+10 EQ bands with haptic ticks.
 */
@Composable
fun OneUiBandCapsuleSlider(
    label: String,
    value: Int,
    onPreviewChanged: (Int) -> Unit = {},
    onValueCommitted: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var liveValue by remember(value) { mutableIntStateOf(value.coerceIn(-10, 10)) }
    var isDragging by remember { mutableStateOf(false) }
    var barSize by remember { mutableStateOf(IntSize.Zero) }

    val animLevel by animateFloatAsState(
        targetValue = liveValue.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessMedium),
        label = "eqBand_$label"
    )
    val displayLevel = if (isDragging) liveValue.toFloat() else animLevel

    val chrome = OneUiTheme.chrome
    val trackColor = chrome.trackStrong
    val primary = MaterialTheme.colorScheme.primary
    val centerMark = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f)
    val thumbColor = MaterialTheme.colorScheme.surface
    val trackShape = RoundedCornerShape(18.dp)

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.width(66.dp)
        )

        Box(
            modifier = Modifier
                .weight(1f)
                .height(36.dp)
                .clip(trackShape)
                .background(trackColor)
                .border(0.75.dp, chrome.cardBorder, trackShape)
                .onSizeChanged { barSize = it }
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        val w = barSize.width.coerceAtLeast(1)
                        val next = AncBarLogic.fractionToEqLevel(offset.x / w.toFloat())
                        if (next != liveValue) {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        }
                        liveValue = next
                        onPreviewChanged(next)
                        onValueCommitted(next)
                    }
                }
                .pointerInput(Unit) {
                    detectHorizontalDragGestures(
                        onDragStart = { start ->
                            isDragging = true
                            val w = barSize.width.coerceAtLeast(1)
                            val next = AncBarLogic.fractionToEqLevel(start.x / w.toFloat())
                            if (next != liveValue) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                liveValue = next
                                onPreviewChanged(next)
                            }
                        },
                        onHorizontalDrag = { change, _ ->
                            change.consume()
                            val w = barSize.width.coerceAtLeast(1)
                            val next = AncBarLogic.fractionToEqLevel(change.position.x / w.toFloat())
                            if (next != liveValue) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                liveValue = next
                                onPreviewChanged(next)
                            }
                        },
                        onDragEnd = {
                            isDragging = false
                            onValueCommitted(liveValue)
                        },
                        onDragCancel = {
                            isDragging = false
                            liveValue = value.coerceIn(-10, 10)
                            onPreviewChanged(liveValue)
                        }
                    )
                }
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val inset = h * 0.5f
                val span = (w - inset * 2f).coerceAtLeast(1f)
                val centerX = inset + span * 0.5f
                val targetX = inset + ((displayLevel + 10f) / 20f) * span

                // Center zero tick
                drawLine(
                    color = centerMark,
                    start = Offset(centerX, h * 0.26f),
                    end = Offset(centerX, h * 0.74f),
                    strokeWidth = 1.5.dp.toPx(),
                    cap = StrokeCap.Round
                )

                // Bidirectional active bar growing from center
                if (kotlin.math.abs(targetX - centerX) > 1f) {
                    val left = minOf(centerX, targetX)
                    val barW = kotlin.math.abs(targetX - centerX)
                    drawRoundRect(
                        color = primary.copy(alpha = 0.85f),
                        topLeft = Offset(left, h * 0.16f),
                        size = Size(barW, h * 0.68f),
                        cornerRadius = CornerRadius(h * 0.34f, h * 0.34f)
                    )
                }

                // Smooth tactile pill thumb
                drawCircle(
                    color = primary,
                    radius = h * 0.34f,
                    center = Offset(targetX, h * 0.5f)
                )
                drawCircle(
                    color = thumbColor,
                    radius = h * 0.18f,
                    center = Offset(targetX, h * 0.5f)
                )
            }
        }

        Text(
            text = if (liveValue > 0) "+$liveValue" else "$liveValue",
            style = MaterialTheme.typography.labelLarge.tabular(),
            fontWeight = FontWeight.Bold,
            color = if (liveValue != 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(34.dp)
        )
    }
}

/**
 * Clean Samsung One UI 7 section header providing consistent vertical rhythm across tabs.
 */
@Composable
fun OneUiSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable RowScope.() -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (trailing != null) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                content = trailing
            )
        }
    }
}

/**
 * One UI 7 3-segment capsule selector for ThemeMode (시스템 | 라이트 | 다크).
 */
@Composable
fun OneUiThemeModeSegmentedPill(
    selected: ThemeMode,
    onSelect: (ThemeMode) -> Unit,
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
            .height(48.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ThemeMode.entries.forEach { mode ->
                val isSelected = selected == mode
                val bg by animateColorAsState(
                    targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "themeModeBg_${mode.name}"
                )
                val fg by animateColorAsState(
                    targetValue = if (isSelected) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                    label = "themeModeFg_${mode.name}"
                )
                val icon = when (mode) {
                    ThemeMode.SYSTEM -> Icons.Rounded.BrightnessAuto
                    ThemeMode.LIGHT -> Icons.Rounded.LightMode
                    ThemeMode.DARK -> Icons.Rounded.DarkMode
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .background(bg)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onSelect(mode)
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                    ) {
                        Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(16.dp))
                        Text(
                            text = mode.shortLabelKo,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = fg,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * Clean Samsung One UI 7 grouped card container floating over the 3-tier neutral canvas
 * with physical 1dp border + crisp light elevation to prevent light-mode whiteout.
 */
@Composable
fun OneUiGroupedCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = OneUiTokens.GroupCorner,
    contentPadding: PaddingValues = PaddingValues(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val chrome = OneUiTheme.chrome
    Surface(
        shape = RoundedCornerShape(cornerRadius),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, chrome.cardBorder),
        shadowElevation = chrome.cardShadowElevation,
        tonalElevation = 0.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            content = content
        )
    }
}
