package com.example.camera

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.dp
import com.example.core.GridOverlayType
import com.example.ui.theme.MiraAmber
import com.example.ui.theme.MiraAmberBright
import com.example.ui.theme.MiraFocusGreen
import com.example.ui.theme.MiraGlassBorder
import com.example.ui.theme.MiraGlassDark
import com.example.ui.theme.MiraGlassPanel
import com.example.ui.theme.MiraTextSecondary
import com.example.ui.theme.MiraZebraWarn
import kotlin.math.abs

/**
 * Clean thin yellow/amber rounded rectangular face-tracking outlines.
 * Transparent interior, zero text, zero fill, zero excessive glow.
 * Always rendered inside the clipped camera preview viewport.
 */
@Composable
fun FaceTrackingOverlay(
    faces: List<TrackedFaceBox>,
    modifier: Modifier = Modifier,
) {
    if (faces.isEmpty()) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val strokeWidth = 1.65.dp.toPx()
        val corner = CornerRadius(10.dp.toPx(), 10.dp.toPx())
        faces.forEach { face ->
            val r = face.rect
            val left = r.left * size.width
            val top = r.top * size.height
            val w = (r.right - r.left) * size.width
            val h = (r.bottom - r.top) * size.height
            if (w > 4f && h > 4f) {
                drawRoundRect(
                    color = MiraAmberBright,
                    topLeft = Offset(left, top),
                    size = Size(w, h),
                    cornerRadius = corner,
                    style = Stroke(width = strokeWidth),
                )
            }
        }
    }
}

@Composable
fun CompositionGridOverlay(
    gridType: GridOverlayType,
    modifier: Modifier = Modifier,
) {
    if (gridType == GridOverlayType.NONE) return
    Canvas(modifier = modifier.fillMaxSize()) {
        val lineColor = Color.White.copy(alpha = 0.28f)
        val accentLineColor = MiraAmberBright.copy(alpha = 0.42f)
        val stroke = 0.9.dp.toPx()

        when (gridType) {
            GridOverlayType.NONE -> Unit
            GridOverlayType.RULE_OF_THIRDS -> {
                for (i in 1..2) {
                    val x = size.width * i / 3f
                    val y = size.height * i / 3f
                    drawLine(lineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                    drawLine(lineColor, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }
            GridOverlayType.SQUARE -> {
                val side = minOf(size.width, size.height)
                val left = (size.width - side) / 2f
                val top = (size.height - side) / 2f
                drawRect(
                    color = accentLineColor,
                    topLeft = Offset(left, top),
                    size = Size(side, side),
                    style = Stroke(width = stroke * 1.2f),
                )
                for (i in 1..2) {
                    val x = left + side * i / 3f
                    val y = top + side * i / 3f
                    drawLine(lineColor, Offset(x, top), Offset(x, top + side), stroke)
                    drawLine(lineColor, Offset(left, y), Offset(left + side, y), stroke)
                }
            }
            GridOverlayType.GOLDEN_RATIO -> {
                val phi = 0.382f
                val invPhi = 0.618f
                val xs = listOf(size.width * phi, size.width * invPhi)
                val ys = listOf(size.height * phi, size.height * invPhi)
                xs.forEach { x ->
                    drawLine(accentLineColor, Offset(x, 0f), Offset(x, size.height), stroke)
                }
                ys.forEach { y ->
                    drawLine(accentLineColor, Offset(0f, y), Offset(size.width, y), stroke)
                }
            }
        }
    }
}

@Composable
fun HorizonLevelOverlay(
    angleDegrees: Float,
    autoLevelAssist: Boolean,
    modifier: Modifier = Modifier,
) {
    val smoothed by animateFloatAsState(
        targetValue = angleDegrees.coerceIn(-45f, 45f),
        animationSpec = spring(stiffness = 380f),
        label = "horizon_angle",
    )
    val isLevel = abs(smoothed) <= 1.2f
    val color = when {
        isLevel && autoLevelAssist -> MiraFocusGreen
        isLevel -> MiraAmberBright
        else -> Color.White.copy(alpha = 0.68f)
    }

    Canvas(modifier = modifier.fillMaxSize()) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val halfSpan = 64.dp.toPx()
        val gap = 14.dp.toPx()
        val stroke = if (isLevel) 2.2.dp.toPx() else 1.2.dp.toPx()

        drawLine(color.copy(alpha = 0.45f), Offset(cx - halfSpan - 12.dp.toPx(), cy), Offset(cx - halfSpan, cy), 1.dp.toPx())
        drawLine(color.copy(alpha = 0.45f), Offset(cx + halfSpan, cy), Offset(cx + halfSpan + 12.dp.toPx(), cy), 1.dp.toPx())

        rotate(degrees = -smoothed, pivot = Offset(cx, cy)) {
            drawLine(color, Offset(cx - halfSpan, cy), Offset(cx - gap, cy), stroke)
            drawLine(color, Offset(cx + gap, cy), Offset(cx + halfSpan, cy), stroke)
            if (isLevel) {
                drawCircle(color, radius = 3.dp.toPx(), center = Offset(cx, cy))
            }
        }
    }
}

@Composable
fun TelemetryPointsOverlay(
    telemetry: TelemetryFrame,
    showFocusPeaking: Boolean,
    showZebra: Boolean,
    modifier: Modifier = Modifier,
) {
    if (!showFocusPeaking && !showZebra) return
    Canvas(modifier = modifier.fillMaxSize()) {
        if (showFocusPeaking) {
            val peakColor = MiraFocusGreen.copy(alpha = 0.8f)
            telemetry.peakingPoints.forEach { (nx, ny) ->
                drawCircle(
                    color = peakColor,
                    radius = 2.2.dp.toPx(),
                    center = Offset(nx * size.width, ny * size.height),
                )
            }
        }
        if (showZebra) {
            val zebraColor = MiraZebraWarn.copy(alpha = 0.72f)
            val tick = 5.dp.toPx()
            telemetry.zebraPoints.forEach { (nx, ny) ->
                val px = nx * size.width
                val py = ny * size.height
                drawLine(
                    color = zebraColor,
                    start = Offset(px - tick, py + tick),
                    end = Offset(px + tick, py - tick),
                    strokeWidth = 1.6.dp.toPx(),
                )
            }
        }
    }
}

@Composable
fun FocusReticleOverlay(
    focusPoint: FocusPointUi?,
    modifier: Modifier = Modifier,
) {
    if (focusPoint == null) return
    val color = if (focusPoint.locked) MiraAmberBright else Color.White
    Canvas(modifier = modifier.fillMaxSize()) {
        val radius = 32.dp.toPx()
        val cx = focusPoint.x
        val cy = focusPoint.y
        val corner = 10.dp.toPx()
        val stroke = if (focusPoint.locked) 2.2.dp.toPx() else 1.5.dp.toPx()

        val left = cx - radius
        val top = cy - radius
        val right = cx + radius
        val bottom = cy + radius
        drawLine(color, Offset(left, top), Offset(left + corner, top), stroke)
        drawLine(color, Offset(left, top), Offset(left, top + corner), stroke)
        drawLine(color, Offset(right - corner, top), Offset(right, top), stroke)
        drawLine(color, Offset(right, top), Offset(right, top + corner), stroke)
        drawLine(color, Offset(left, bottom - corner), Offset(left, bottom), stroke)
        drawLine(color, Offset(left, bottom), Offset(left + corner, bottom), stroke)
        drawLine(color, Offset(right - corner, bottom), Offset(right, bottom), stroke)
        drawLine(color, Offset(right, bottom - corner), Offset(right, bottom), stroke)

        drawCircle(color.copy(alpha = 0.65f), radius = 3.dp.toPx(), center = Offset(cx, cy))
        if (focusPoint.locked) {
            drawCircle(
                color = MiraAmber.copy(alpha = 0.35f),
                radius = radius * 1.15f,
                center = Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx()),
            )
        }
    }
}

@Composable
fun LiveHistogramWidget(
    telemetry: TelemetryFrame,
    modifier: Modifier = Modifier,
) {
    MiraGlassPanel(
        modifier = modifier.width(126.dp),
        shape = RoundedCornerShape(12.dp),
        backgroundColor = MiraGlassDark,
        borderColor = MiraGlassBorder,
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "RGB • Y",
                    style = MaterialTheme.typography.labelSmall,
                    color = MiraTextSecondary,
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = if (telemetry.highlightClipPercent > 1f) {
                        "CLIP ${telemetry.highlightClipPercent.toInt()}%"
                    } else {
                        "${(telemetry.meanLuma * 100).toInt()}%"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = if (telemetry.highlightClipPercent > 2f) MiraZebraWarn else MiraAmberBright,
                )
            }
            Spacer(Modifier.height(4.dp))
            Canvas(
                modifier = Modifier
                    .width(110.dp)
                    .height(40.dp)
            ) {
                val bins = telemetry.luminanceBins
                if (bins.isEmpty()) return@Canvas
                val stepX = size.width / (bins.size - 1).coerceAtLeast(1)

                fun drawChannel(values: FloatArray, fill: Color, strokeColor: Color) {
                    val path = Path().apply {
                        moveTo(0f, size.height)
                        values.forEachIndexed { idx, v ->
                            val x = idx * stepX
                            val y = size.height - (v.coerceIn(0f, 1f) * size.height)
                            lineTo(x, y)
                        }
                        lineTo(size.width, size.height)
                        close()
                    }
                    drawPath(path, fill)
                    drawPath(path, strokeColor, style = Stroke(width = 1.dp.toPx()))
                }

                drawChannel(telemetry.redBins, Color(0x28EF4444), Color(0x99EF4444))
                drawChannel(telemetry.greenBins, Color(0x2422C55E), Color(0x8822C55E))
                drawChannel(telemetry.blueBins, Color(0x2838BDF8), Color(0x9938BDF8))
                drawChannel(bins, Color(0x30F8FAFC), Color(0xE0F8FAFC))
            }
        }
    }
}
