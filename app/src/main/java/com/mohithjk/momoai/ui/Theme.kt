package com.mohithjk.momoai.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object MomoColors {
    val Canvas = Color(0xFF0A0A0C)
    val Sheet = Color(0xFF0E0F12)
    val Card = Color(0xFF14151B)
    val CardElevated = Color(0xFF1A1B23)
    val Rule = Color(0xFF232530)
    val InkPrimary = Color(0xFFEDEEF0)
    val InkSecondary = Color(0xFF9EA4B0)
    val InkMuted = Color(0xFF6B7280)
    val Violet = Color(0xFFB892FF)
    val VioletDim = Color(0x33B892FF)
    val Mint = Color(0xFF3DD68C)
    val Coral = Color(0xFFF0736A)
    val Amber = Color(0xFFF6C177)
}

private val MomoDarkScheme = darkColorScheme(
    primary = MomoColors.Violet,
    onPrimary = Color(0xFF110D1A),
    secondary = MomoColors.Mint,
    onSecondary = Color(0xFF091A12),
    background = MomoColors.Canvas,
    onBackground = MomoColors.InkPrimary,
    surface = MomoColors.Sheet,
    onSurface = MomoColors.InkPrimary,
    surfaceVariant = MomoColors.Card,
    onSurfaceVariant = MomoColors.InkSecondary,
    outline = MomoColors.Rule,
    error = MomoColors.Coral,
)

private val MomoTypography = Typography(
    headlineSmall = TextStyle(fontSize = 20.sp, fontWeight = FontWeight.Bold, color = MomoColors.InkPrimary),
    titleMedium = TextStyle(fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = MomoColors.InkPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = MomoColors.InkPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = MomoColors.InkSecondary),
    labelSmall = TextStyle(fontSize = 11.sp, fontFamily = FontFamily.Monospace, color = MomoColors.InkSecondary),
)

@Composable
fun MomoTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = MomoDarkScheme,
        typography = MomoTypography,
        content = content,
    )
}
