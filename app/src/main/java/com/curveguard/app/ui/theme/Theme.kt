package com.curveguard.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object CurveColors {
    // Creamy-White Porcelain & Alabaster Luxury Surfaces
    val CreamCanvas = Color(0xFFF7F3EB)
    val IvoryTop = Color(0xFFFFFFFF)
    val IvoryBottom = Color(0xFFF2EADC)
    val BgDark = CreamCanvas // Compatibility alias for root canvas background
    val SurfaceCard = Color(0xFFFFFDF9)
    val SurfaceElevated = Color(0xFFF1E9DA)
    val BorderSubtle = Color(0xFFE2D6C1)

    // Obsidian Noir & Brushed Champagne Gold Accents
    val ObsidianBlack = Color(0xFF121217)
    val ObsidianSurface = Color(0xFF1E1E26)
    val IvoryOnDark = Color(0xFFFAF6EE)
    val GoldChampagne = Color(0xFFC59B38)
    val GoldLight = Color(0xFFE7CC80)
    val GoldDeep = Color(0xFF8C6616)
    val BorderGold = Color(0xFFD6B25E)

    // Semantic Status & High-Contrast Text Tokens
    val CyanAccent = GoldDeep
    val AmberImp = GoldChampagne
    val AmberImpLight = GoldDeep
    val RedCritical = Color(0xFFB91C1C)
    val EmeraldMastered = Color(0xFF157347)
    val TextPrimary = Color(0xFF171614)
    val TextMuted = Color(0xFF6B655D)
}

private val LuxuryColorScheme = lightColorScheme(
    primary = CurveColors.ObsidianBlack,
    onPrimary = CurveColors.IvoryOnDark,
    primaryContainer = CurveColors.SurfaceElevated,
    onPrimaryContainer = CurveColors.TextPrimary,
    secondary = CurveColors.GoldChampagne,
    onSecondary = CurveColors.ObsidianBlack,
    secondaryContainer = Color(0xFFF5E9CA),
    onSecondaryContainer = CurveColors.GoldDeep,
    tertiary = CurveColors.EmeraldMastered,
    onTertiary = Color.White,
    background = CurveColors.CreamCanvas,
    onBackground = CurveColors.TextPrimary,
    surface = CurveColors.SurfaceCard,
    onSurface = CurveColors.TextPrimary,
    surfaceVariant = CurveColors.SurfaceElevated,
    onSurfaceVariant = CurveColors.TextMuted,
    error = CurveColors.RedCritical,
    onError = Color.White,
    outline = CurveColors.BorderSubtle
)

private val LuxuryTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 23.sp,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        color = CurveColors.TextPrimary
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.Bold,
        color = CurveColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = CurveColors.TextPrimary
    ),
    bodyMedium = TextStyle(fontSize = 14.sp, color = CurveColors.TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, color = CurveColors.TextMuted),
    labelLarge = TextStyle(fontSize = 13.sp, fontWeight = FontWeight.SemiBold),
    labelSmall = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Medium, color = CurveColors.TextMuted)
)

@Composable
fun CurveGuardTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = LuxuryColorScheme,
        typography = LuxuryTypography,
        content = content
    )
}
