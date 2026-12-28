package com.curveguard.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.curveguard.app.domain.ForgettingCurveData
import com.curveguard.app.ui.theme.CurveColors
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Interactive-style Compose Canvas graph in 3D Creamy Porcelain & Gold aesthetic visualizing
 * retention history, past review spikes, live dot, predicted decay, and 85%/92% target line.
 */
@Composable
fun ForgettingCurveChart(
    curveData: ForgettingCurveData,
    isImpChapter: Boolean,
    isNotStarted: Boolean,
    modifier: Modifier = Modifier
) {
    val accentColor = if (isImpChapter) CurveColors.GoldChampagne else CurveColors.ObsidianBlack
    val allPoints = (curveData.historyPoints + curveData.futurePoints)
    val maxDay = max(7.0, allPoints.maxOfOrNull { it.dayOffsetFromFirst } ?: 14.0)

    Luxury3DCard(
        modifier = modifier.fillMaxWidth(),
        isGoldAccent = isImpChapter
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "Forgetting Curve",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = if (isNotStarted) {
                            "Baseline Ebbinghaus preview (log once to activate)"
                        } else {
                            val pct = (curveData.currentRetention * 100).roundToInt()
                            val targetPct = (curveData.targetRetention * 100).roundToInt()
                            "Now: $pct% · Trigger at $targetPct%"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = CurveColors.TextMuted
                    )
                }

                val statusText = when {
                    isNotStarted -> "Not Started"
                    curveData.daysUntilThreshold <= 0.0 -> "DUE NOW"
                    else -> "Due in ${"%.1f".format(curveData.daysUntilThreshold)}d"
                }
                val statusColor = when {
                    isNotStarted -> CurveColors.TextMuted
                    curveData.daysUntilThreshold <= 0.0 -> CurveColors.RedCritical
                    curveData.daysUntilThreshold <= 1.2 -> CurveColors.GoldDeep
                    else -> CurveColors.EmeraldMastered
                }
                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(50)
                ) {
                    Text(
                        text = statusText,
                        color = statusColor,
                        style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(180.dp)
            ) {
                val leftPad = 12f
                val rightPad = 12f
                val topPad = 14f
                val bottomPad = 14f
                val chartW = size.width - leftPad - rightPad
                val chartH = size.height - topPad - bottomPad

                fun xFor(dayOffset: Double): Float {
                    return leftPad + ((dayOffset / maxDay).toFloat().coerceIn(0f, 1f) * chartW)
                }

                fun yFor(retention: Double): Float {
                    return topPad + ((1.0 - retention.coerceIn(0.0, 1.0)).toFloat() * chartH)
                }

                for (pct in listOf(1.0, 0.75, 0.50, 0.25)) {
                    val y = yFor(pct)
                    drawLine(
                        color = CurveColors.BorderSubtle,
                        start = Offset(leftPad, y),
                        end = Offset(leftPad + chartW, y),
                        strokeWidth = 1.5f
                    )
                }

                // Target retention threshold dashed gold line
                val targetY = yFor(curveData.targetRetention)
                drawLine(
                    color = CurveColors.GoldChampagne,
                    start = Offset(leftPad, targetY),
                    end = Offset(leftPad + chartW, targetY),
                    strokeWidth = 3f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(12f, 8f), 0f)
                )

                // Historical solid path + review spike dots
                if (curveData.historyPoints.size >= 2) {
                    val histPath = Path()
                    curveData.historyPoints.forEachIndexed { idx, pt ->
                        val x = xFor(pt.dayOffsetFromFirst)
                        val y = yFor(pt.retention)
                        if (idx == 0) histPath.moveTo(x, y) else histPath.lineTo(x, y)
                    }
                    drawPath(
                        path = histPath,
                        color = CurveColors.EmeraldMastered,
                        style = Stroke(width = 5f, cap = StrokeCap.Round)
                    )
                    curveData.historyPoints.filter { it.isReviewMarker }.forEach { pt ->
                        drawCircle(
                            color = CurveColors.EmeraldMastered,
                            radius = 7f,
                            center = Offset(xFor(pt.dayOffsetFromFirst), yFor(pt.retention))
                        )
                    }
                }

                // Predicted decay path + soft champagne/obsidian area fill
                if (curveData.futurePoints.size >= 2) {
                    val futPath = Path()
                    val fillPath = Path()
                    curveData.futurePoints.forEachIndexed { idx, pt ->
                        val x = xFor(pt.dayOffsetFromFirst)
                        val y = yFor(pt.retention)
                        if (idx == 0) {
                            futPath.moveTo(x, y)
                            fillPath.moveTo(x, yFor(0.0))
                            fillPath.lineTo(x, y)
                        } else {
                            futPath.lineTo(x, y)
                            fillPath.lineTo(x, y)
                        }
                    }
                    val lastPt = curveData.futurePoints.last()
                    fillPath.lineTo(xFor(lastPt.dayOffsetFromFirst), yFor(0.0))
                    fillPath.close()

                    drawPath(
                        path = fillPath,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                CurveColors.GoldChampagne.copy(alpha = 0.22f),
                                Color.Transparent
                            )
                        )
                    )
                    drawPath(
                        path = futPath,
                        color = accentColor,
                        style = Stroke(
                            width = 5f,
                            cap = StrokeCap.Round,
                            pathEffect = if (isNotStarted) PathEffect.dashPathEffect(floatArrayOf(14f, 8f), 0f) else null
                        )
                    )
                }

                // Live current-time marker (Obsidian halo + Gold center)
                if (!isNotStarted) {
                    val cx = xFor(curveData.currentDayOffset)
                    val cy = yFor(curveData.currentRetention)
                    drawCircle(
                        color = CurveColors.ObsidianBlack.copy(alpha = 0.22f),
                        radius = 15f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = CurveColors.ObsidianBlack,
                        radius = 8f,
                        center = Offset(cx, cy)
                    )
                    drawCircle(
                        color = CurveColors.GoldLight,
                        radius = 4f,
                        center = Offset(cx, cy)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                LegendItem(color = CurveColors.EmeraldMastered, label = "Past Reviews")
                LegendItem(color = accentColor, label = "Predicted Decay")
                LegendItem(
                    color = CurveColors.GoldChampagne,
                    label = if (isImpChapter) "92% IMP Target" else "85% Target"
                )
            }
        }
    }
}

@Composable
private fun LegendItem(color: Color, label: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .background(color, CircleShape)
        )
        Text(text = label, style = MaterialTheme.typography.labelSmall, color = CurveColors.TextMuted)
    }
}
