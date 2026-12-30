package com.aihub.proxyapp.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.aihub.proxyapp.model.ThemeMode

val RoyalBlue = Color(0xFF1A3DA8)
val RoyalBlueDark = Color(0xFF122C7A)
val RoyalBlueBright = Color(0xFF5B86FF)
val LimeAccent = Color(0xFFC8F338)
val LimeOnAccent = Color(0xFF0F172A)
val CanvasLight = Color(0xFFF5F7FB)
val CardWhite = Color(0xFFFFFFFF)
val EmeraldStatus = Color(0xFF16A34A)
val EmeraldSoft = Color(0xFFDCFCE7)
val AmberWarningBg = Color(0xFFFEF3C7)
val AmberWarningText = Color(0xFF92400E)
val ErrorRed = Color(0xFFDC2626)
val ErrorRedSoft = Color(0xFFFEE2E2)
val TextPrimary = Color(0xFF0F172A)
val TextSecondary = Color(0xFF64748B)
val DividerSubtle = Color(0xFFE2E8F0)
val SurfaceMuted = Color(0xFFEEF2F8)

private val AiHubLightColorScheme = lightColorScheme(
    primary = RoyalBlue,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDBE4FF),
    onPrimaryContainer = RoyalBlueDark,
    secondary = RoyalBlue,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDBE4FF),
    onSecondaryContainer = RoyalBlueDark,
    tertiary = EmeraldStatus,
    onTertiary = Color.White,
    background = CanvasLight,
    onBackground = TextPrimary,
    surface = CardWhite,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceMuted,
    onSurfaceVariant = TextSecondary,
    outline = DividerSubtle,
    error = ErrorRed,
    onError = Color.White,
)

private val AiHubDarkColorScheme = darkColorScheme(
    primary = RoyalBlueBright,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF1E326B),
    onPrimaryContainer = Color(0xFFDBE4FF),
    secondary = RoyalBlueBright,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFF1E326B),
    onSecondaryContainer = Color(0xFFDBE4FF),
    tertiary = Color(0xFF22C55E),
    onTertiary = Color(0xFF052E16),
    background = Color(0xFF0B1120),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF131C31),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1E293B),
    onSurfaceVariant = Color(0xFF94A3B8),
    outline = Color(0xFF28354D),
    error = Color(0xFFF87171),
    onError = Color(0xFF450A0A),
)

private val AiHubTypography = Typography(
    headlineSmall = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontWeight = FontWeight.Bold,
        fontSize = 19.sp,
        lineHeight = 24.sp,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
    ),
    titleSmall = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp,
    ),
    bodyLarge = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
    ),
    bodyMedium = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    bodySmall = TextStyle(
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
    ),
    labelLarge = TextStyle(
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp,
    ),
    labelMedium = TextStyle(
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 15.sp,
    ),
)

@Composable
fun AiHubTheme(
    themeMode: ThemeMode = ThemeMode.LIGHT,
    content: @Composable () -> Unit,
) {
    val useDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (useDark) AiHubDarkColorScheme else AiHubLightColorScheme,
        typography = AiHubTypography,
        content = content,
    )
}
