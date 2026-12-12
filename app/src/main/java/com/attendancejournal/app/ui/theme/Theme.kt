package com.attendancejournal.app.ui.theme

import android.os.Build
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/**
 * Фирменные цвета (статика). Используются только для построения брендовой
 * [DarkColorScheme] вне композиции — туда composable-геттеры ходить не могут.
 */
private object BrandColors {
    val Background = Color(0xFF0D0D0F)
    val Surface = Color(0xFF151519)
    val SurfaceElevated = Color(0xFF1E1E24)
    val Border = Color(0xFF2B2B34)
    val Accent = Color(0xFFFF6B00)
    val AccentSoft = Color(0x29FF6B00)
    val TextPrimary = Color(0xFFF2F2F6)
    val TextSecondary = Color(0xFF9898A6)
    val Absent = Color(0xFFFF5C5C)
}

/**
 * Цвета интерфейса. Тематические свойства читают текущую схему
 * [MaterialTheme.colorScheme]: в фирменном режиме роли схемы построены из тех же
 * значений, а при включённом Material You весь интерфейс перекрашивается целиком —
 * раньше захардкоженные константы не давали динамической палитре применяться
 * ни к чему, кроме компонентов, читавших colorScheme напрямую.
 * Семантические цвета присутствия/отсутствия статичны в обоих режимах.
 */
object JournalColors {
    val Background: Color
        @Composable get() = MaterialTheme.colorScheme.background

    val Surface: Color
        @Composable get() = MaterialTheme.colorScheme.surface

    val SurfaceElevated: Color
        @Composable get() = MaterialTheme.colorScheme.surfaceVariant

    val Border: Color
        @Composable get() = MaterialTheme.colorScheme.outlineVariant

    val Accent: Color
        @Composable get() = MaterialTheme.colorScheme.primary

    val AccentSoft: Color
        @Composable get() = MaterialTheme.colorScheme.primaryContainer

    val TextPrimary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurface

    val TextSecondary: Color
        @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

    val Present = Color(0xFF4ADE80)
    val PresentBg = Color(0x1F4ADE80)
    val Absent = Color(0xFFFF5C5C)
    val AbsentBg = Color(0x24FF5C5C)
}

private val DarkColorScheme = darkColorScheme(
    primary = BrandColors.Accent,
    onPrimary = Color(0xFF111111),
    primaryContainer = BrandColors.AccentSoft,
    onPrimaryContainer = BrandColors.Accent,
    secondary = Color(0xFFB0B0BD),
    onSecondary = Color(0xFF121215),
    background = BrandColors.Background,
    onBackground = BrandColors.TextPrimary,
    surface = BrandColors.Surface,
    onSurface = BrandColors.TextPrimary,
    surfaceVariant = BrandColors.SurfaceElevated,
    onSurfaceVariant = BrandColors.TextSecondary,
    outline = BrandColors.Border,
    outlineVariant = BrandColors.Border,
    error = BrandColors.Absent
)

private val LightColorScheme = lightColorScheme(
    primary = Color(0xFFD95700),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFFFE5D3),
    onPrimaryContainer = Color(0xFF3E1600),
    secondary = Color(0xFF565664),
    onSecondary = Color(0xFFFFFFFF),
    background = Color(0xFFF7F7FA),
    onBackground = Color(0xFF141418),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF141418),
    surfaceVariant = Color(0xFFEDEDF2),
    onSurfaceVariant = Color(0xFF5A5A68),
    outline = Color(0xFFD5D5E0),
    outlineVariant = Color(0xFFE3E3EC),
    error = Color(0xFFD32F2F)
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
fun AttendanceJournalTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    // WHY: Динамические цвета Material You (dynamicDarkColorScheme / dynamicLightColorScheme)
    // доступны только на Android 12+ (API 31, Build.VERSION_CODES.S); их вызов на API 26–30
    // вызывает краш из-за отсутствия системных цветовых ресурсов @android:color/system_*.
    val useDynamicColor = dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val colorScheme = when {
        useDynamicColor && darkTheme -> dynamicDarkColorScheme(context)
        useDynamicColor && !darkTheme -> dynamicLightColorScheme(context)
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = AppTypography,
        content = content
    )
}
