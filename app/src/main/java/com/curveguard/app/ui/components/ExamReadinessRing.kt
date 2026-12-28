package com.curveguard.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.curveguard.app.domain.ReadinessTier
import com.curveguard.app.ui.theme.CurveColors

@Composable
fun ExamReadinessRing(
    scorePercent: Int,
    tier: ReadinessTier,
    modifier: Modifier = Modifier,
    size: Dp = 56.dp,
    strokeWidth: Dp = 6.dp,
    trackColor: Color = CurveColors.BorderSubtle,
    labelColor: Color = CurveColors.TextPrimary
) {
    val clamped = scorePercent.coerceIn(0, 100)
    val ringColor = when (tier) {
        ReadinessTier.EXAM_READY -> CurveColors.EmeraldMastered
        ReadinessTier.ON_TRACK -> CurveColors.GoldChampagne
        ReadinessTier.AT_RISK -> CurveColors.AmberImp
        ReadinessTier.CRITICAL -> CurveColors.RedCritical
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val strokePx = strokeWidth.toPx()
            val stroke = Stroke(width = strokePx, cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            val sweep = (clamped / 100f) * 360f
            if (sweep > 0f) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = sweep,
                    useCenter = false,
                    style = stroke
                )
            }
        }
        Text(
            text = "$clamped%",
            style = MaterialTheme.typography.labelMedium.copy(
                fontSize = if (size <= 48.dp) 11.sp else 12.sp,
                fontWeight = FontWeight.ExtraBold
            ),
            color = labelColor,
            maxLines = 1
        )
    }
}
