package com.curveguard.app.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Timeline
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.curveguard.app.ui.theme.CurveColors

enum class AppMode {
    PLANNER,
    VAULT
}

/**
 * Tactile 3D creamy porcelain card with warm depth shadow, subtle ivory bevel gradient,
 * and crisp pearl or champagne-gold hairline border.
 */
@Composable
fun Luxury3DCard(
    modifier: Modifier = Modifier,
    isGoldAccent: Boolean = false,
    cornerRadius: Dp = 20.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val borderBrush = if (isGoldAccent) {
        Brush.linearGradient(listOf(CurveColors.GoldLight, CurveColors.GoldChampagne, CurveColors.GoldDeep))
    } else {
        Brush.verticalGradient(listOf(Color.White, CurveColors.BorderSubtle))
    }
    val surfaceBrush = Brush.verticalGradient(
        colors = listOf(CurveColors.IvoryTop, CurveColors.IvoryBottom)
    )

    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Box(
        modifier = modifier
            .shadow(
                elevation = if (isGoldAccent) 11.dp else 8.dp,
                shape = shape,
                ambientColor = Color(0x333B2A10),
                spotColor = Color(0x47281C08)
            )
            .clip(shape)
            .background(surfaceBrush)
            .border(width = if (isGoldAccent) 1.4.dp else 1.dp, brush = borderBrush, shape = shape)
            .then(clickMod)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Sculpted 3D obsidian noir card accented with a brushed champagne-gold border.
 */
@Composable
fun ObsidianGold3DCard(
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 22.dp,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = RoundedCornerShape(cornerRadius)
    val obsidianBrush = Brush.linearGradient(
        colors = listOf(Color(0xFF23232D), CurveColors.ObsidianBlack)
    )
    val goldBorder = Brush.linearGradient(
        colors = listOf(CurveColors.GoldLight, CurveColors.GoldChampagne, CurveColors.GoldDeep)
    )
    val clickMod = if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier

    Box(
        modifier = modifier
            .shadow(
                elevation = 14.dp,
                shape = shape,
                ambientColor = Color(0x401A1408),
                spotColor = Color(0x55120E06)
            )
            .clip(shape)
            .background(obsidianBrush)
            .border(width = 1.4.dp, brush = goldBorder, shape = shape)
            .then(clickMod)
    ) {
        Column(modifier = Modifier.fillMaxWidth(), content = content)
    }
}

/**
 * Top luxury dual-app pill bar instantly switching between:
 * - PLANNER (Main App: what to study next, syllabus, 0->100 exam roadmap)
 * - VAULT (Connected Sub-App: completed chapters & individual forgetting-curve timetable)
 */
@Composable
fun AppModeSwitcherBar(
    activeMode: AppMode,
    completedCount: Int,
    dueCount: Int,
    onSelectMode: (AppMode) -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(18.dp)
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .shadow(
                elevation = 8.dp,
                shape = shape,
                ambientColor = Color(0x28352610),
                spotColor = Color(0x38251A09)
            ),
        shape = shape,
        color = CurveColors.SurfaceCard
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .border(1.dp, CurveColors.BorderSubtle, shape)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            ModeSegmentPill(
                title = "Planner App",
                subtitle = "What to Study",
                selected = activeMode == AppMode.PLANNER,
                icon = {
                    Icon(
                        Icons.Rounded.AutoAwesome,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (activeMode == AppMode.PLANNER) CurveColors.GoldLight else CurveColors.TextMuted
                    )
                },
                onClick = { onSelectMode(AppMode.PLANNER) },
                modifier = Modifier.weight(1f)
            )
            ModeSegmentPill(
                title = "Vault App",
                subtitle = if (dueCount > 0) "$completedCount done · $dueCount due" else "$completedCount done",
                selected = activeMode == AppMode.VAULT,
                icon = {
                    Icon(
                        Icons.Rounded.Timeline,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                        tint = if (activeMode == AppMode.VAULT) CurveColors.GoldLight else CurveColors.TextMuted
                    )
                },
                onClick = { onSelectMode(AppMode.VAULT) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ModeSegmentPill(
    title: String,
    subtitle: String,
    selected: Boolean,
    icon: @Composable () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val pillShape = RoundedCornerShape(14.dp)
    val bgModifier = if (selected) {
        Modifier
            .clip(pillShape)
            .background(Brush.linearGradient(listOf(CurveColors.ObsidianSurface, CurveColors.ObsidianBlack)))
            .border(
                1.dp,
                Brush.linearGradient(listOf(CurveColors.GoldLight, CurveColors.GoldChampagne)),
                pillShape
            )
    } else {
        Modifier
            .clip(pillShape)
            .background(Color.Transparent)
    }

    Row(
        modifier = modifier
            .then(bgModifier)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        icon()
        Spacer(modifier = Modifier.width(6.dp))
        Column {
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (selected) CurveColors.IvoryOnDark else CurveColors.TextPrimary
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = if (selected) CurveColors.GoldLight else CurveColors.TextMuted
            )
        }
    }
}
