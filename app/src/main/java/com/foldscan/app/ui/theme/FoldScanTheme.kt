package com.foldscan.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object FoldColors {
    val DeepSlate = Color(0xFF090E16)
    val SurfaceDark = Color(0xFF111824)
    val SurfaceElevated = Color(0xFF182334)
    val SurfaceCard = Color(0xFF1E2B40)
    val BorderSubtle = Color(0xFF2B3B54)

    val CyanAccent = Color(0xFF38BDF8)
    val CobaltPrimary = Color(0xFF0EA5E9)
    val EmeraldLock = Color(0xFF22C55E)
    val AmberReady = Color(0xFFF59E0B)
    val DangerRed = Color(0xFFEF4444)

    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val TextMuted = Color(0xFF64748B)
}

private val FoldDarkColorScheme = darkColorScheme(
    primary = FoldColors.CyanAccent,
    onPrimary = Color(0xFF042233),
    primaryContainer = Color(0xFF0C4A6E),
    onPrimaryContainer = Color(0xFFE0F2FE),
    secondary = FoldColors.EmeraldLock,
    onSecondary = Color(0xFF042611),
    secondaryContainer = Color(0xFF14532D),
    onSecondaryContainer = Color(0xFFDCFCE7),
    tertiary = FoldColors.AmberReady,
    background = FoldColors.DeepSlate,
    onBackground = FoldColors.TextPrimary,
    surface = FoldColors.SurfaceDark,
    onSurface = FoldColors.TextPrimary,
    surfaceVariant = FoldColors.SurfaceElevated,
    onSurfaceVariant = FoldColors.TextSecondary,
    outline = FoldColors.BorderSubtle,
    error = FoldColors.DangerRed,
    onError = Color.White
)

private val FoldTypography = Typography(
    headlineMedium = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontSize = 18.sp,
        fontWeight = FontWeight.SemiBold
    ),
    titleMedium = TextStyle(
        fontSize = 15.sp,
        fontWeight = FontWeight.SemiBold
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.sp,
        fontWeight = FontWeight.Medium
    )
)

@Composable
fun FoldScanTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = FoldDarkColorScheme,
        typography = FoldTypography,
        content = content
    )
}
