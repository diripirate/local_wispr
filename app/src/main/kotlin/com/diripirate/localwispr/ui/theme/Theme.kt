package com.diripirate.localwispr.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object WisprColors {
    val Background = Color(0xFF0B0D12)
    val Surface = Color(0xFF131722)
    val SurfaceElevated = Color(0xFF1A1F2E)
    val Border = Color(0xFF262D40)
    val Primary = Color(0xFF6366F1)
    val PrimarySoft = Color(0xFFA5B4FC)
    val TextPrimary = Color(0xFFF8FAFC)
    val TextSecondary = Color(0xFF94A3B8)
    val Success = Color(0xFF10B981)
    val Warning = Color(0xFFF59E0B)
    val Danger = Color(0xFFFB7185)
}

private val DarkScheme = darkColorScheme(
    primary = WisprColors.Primary,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF272B52),
    onPrimaryContainer = WisprColors.PrimarySoft,
    secondary = WisprColors.PrimarySoft,
    background = WisprColors.Background,
    onBackground = WisprColors.TextPrimary,
    surface = WisprColors.Surface,
    onSurface = WisprColors.TextPrimary,
    surfaceVariant = WisprColors.SurfaceElevated,
    onSurfaceVariant = WisprColors.TextSecondary,
    outline = WisprColors.Border,
    error = WisprColors.Danger,
)

private val WisprTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 22.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.4).sp,
        color = WisprColors.TextPrimary,
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        fontWeight = FontWeight.SemiBold,
        color = WisprColors.TextPrimary,
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = WisprColors.TextPrimary,
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        color = WisprColors.TextSecondary,
    ),
    labelMedium = TextStyle(
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
    ),
)

@Composable
fun LocalWisprTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        typography = WisprTypography,
        content = content,
    )
}
