package com.attendancejournal.app.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

object JournalColors {
    val Background = Color(0xFF0D0D0F)
    val Surface = Color(0xFF151519)
    val SurfaceElevated = Color(0xFF1E1E24)
    val Border = Color(0xFF2B2B34)
    val Accent = Color(0xFFFF6B00)
    val AccentSoft = Color(0x29FF6B00)
    val TextPrimary = Color(0xFFF2F2F6)
    val TextSecondary = Color(0xFF9898A6)
    val Present = Color(0xFF4ADE80)
    val PresentBg = Color(0x1F4ADE80)
    val Absent = Color(0xFFFF5C5C)
    val AbsentBg = Color(0x24FF5C5C)
}

private val DarkColorScheme = darkColorScheme(
    primary = JournalColors.Accent,
    onPrimary = Color(0xFF111111),
    primaryContainer = JournalColors.AccentSoft,
    onPrimaryContainer = JournalColors.Accent,
    secondary = Color(0xFFB0B0BD),
    onSecondary = Color(0xFF121215),
    background = JournalColors.Background,
    onBackground = JournalColors.TextPrimary,
    surface = JournalColors.Surface,
    onSurface = JournalColors.TextPrimary,
    surfaceVariant = JournalColors.SurfaceElevated,
    onSurfaceVariant = JournalColors.TextSecondary,
    outline = JournalColors.Border,
    outlineVariant = JournalColors.Border,
    error = JournalColors.Absent
)

private val AppTypography = Typography(
    titleLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 20.sp,
        lineHeight = 26.sp
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 16.sp
    )
)

@Composable
fun AttendanceJournalTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkColorScheme,
        typography = AppTypography,
        content = content
    )
}
