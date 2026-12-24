package com.ldp.store.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.ldp.store.data.ThemeMode

// Soft teal accent used consistently across dark/AMOLED themes
val LdpTeal = Color(0xFF2DD4BF)
val LdpTealDark = Color(0xFF0F766E)
val LdpTealContainerDark = Color(0xFF10302E)
val LdpTealOnContainerDark = Color(0xFF99F6E4)
val LdpTealContainerLight = Color(0xFFCCFBF1)
val LdpTealOnContainerLight = Color(0xFF064E3B)

private val AmoledColorScheme = darkColorScheme(
    primary = LdpTeal,
    onPrimary = Color(0xFF00201D),
    primaryContainer = LdpTealContainerDark,
    onPrimaryContainer = LdpTealOnContainerDark,
    secondary = Color(0xFF80CBC4),
    onSecondary = Color(0xFF00201D),
    secondaryContainer = Color(0xFF172423),
    onSecondaryContainer = Color(0xFFB2DFDB),
    tertiary = Color(0xFF60A5FA),
    background = Color(0xFF000000),
    onBackground = Color(0xFFF3F4F6),
    surface = Color(0xFF000000),
    onSurface = Color(0xFFF3F4F6),
    surfaceVariant = Color(0xFF121212),
    onSurfaceVariant = Color(0xFFA1A1AA),
    surfaceContainerLowest = Color(0xFF000000),
    surfaceContainerLow = Color(0xFF0B0B0B),
    surfaceContainer = Color(0xFF121212),
    surfaceContainerHigh = Color(0xFF1A1A1A),
    surfaceContainerHighest = Color(0xFF222222),
    outline = Color(0xFF27272A),
    outlineVariant = Color(0xFF1F1F22),
    error = Color(0xFFF87171),
    onError = Color(0xFF2C0B0E),
    errorContainer = Color(0xFF3F1518),
    onErrorContainer = Color(0xFFFECACA)
)

private val DarkColorScheme = darkColorScheme(
    primary = LdpTeal,
    onPrimary = Color(0xFF00201D),
    primaryContainer = Color(0xFF133A37),
    onPrimaryContainer = LdpTealOnContainerDark,
    secondary = Color(0xFF94A3B8),
    onSecondary = Color(0xFF0F172A),
    secondaryContainer = Color(0xFF1E293B),
    onSecondaryContainer = Color(0xFFCBD5E1),
    tertiary = Color(0xFF60A5FA),
    background = Color(0xFF0F1115),
    onBackground = Color(0xFFF1F5F9),
    surface = Color(0xFF0F1115),
    onSurface = Color(0xFFF1F5F9),
    surfaceVariant = Color(0xFF1A1E26),
    onSurfaceVariant = Color(0xFF94A3B8),
    surfaceContainerLowest = Color(0xFF0B0D11),
    surfaceContainerLow = Color(0xFF141820),
    surfaceContainer = Color(0xFF1A1E26),
    surfaceContainerHigh = Color(0xFF222731),
    surfaceContainerHighest = Color(0xFF2A303C),
    outline = Color(0xFF333B48),
    outlineVariant = Color(0xFF252B36),
    error = Color(0xFFF87171),
    onError = Color(0xFF2C0B0E),
    errorContainer = Color(0xFF451A1E),
    onErrorContainer = Color(0xFFFECACA)
)

private val LightColorScheme = lightColorScheme(
    primary = LdpTealDark,
    onPrimary = Color.White,
    primaryContainer = LdpTealContainerLight,
    onPrimaryContainer = LdpTealOnContainerLight,
    secondary = Color(0xFF475569),
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFE2E8F0),
    onSecondaryContainer = Color(0xFF0F172A),
    tertiary = Color(0xFF2563EB),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF0F172A),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF0F172A),
    surfaceVariant = Color(0xFFFFFFFF),
    onSurfaceVariant = Color(0xFF475569),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = Color(0xFFFFFFFF),
    surfaceContainerHigh = Color(0xFFE2E8F0),
    surfaceContainerHighest = Color(0xFFCBD5E1),
    outline = Color(0xFFCBD5E1),
    outlineVariant = Color(0xFFE2E8F0),
    error = Color(0xFFDC2626),
    onError = Color.White,
    errorContainer = Color(0xFFFEE2E2),
    onErrorContainer = Color(0xFF7F1D1D)
)

private val LdpTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 24.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.3).sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 20.sp,
        lineHeight = 26.sp,
        letterSpacing = (-0.2).sp
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        lineHeight = 22.sp
    ),
    titleSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 14.sp,
        lineHeight = 20.sp
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 19.sp
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 13.sp,
        lineHeight = 18.sp
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.2.sp
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        lineHeight = 12.sp,
        letterSpacing = 0.3.sp
    )
)

private val LdpShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(14.dp),
    large = RoundedCornerShape(18.dp),
    extraLarge = RoundedCornerShape(24.dp)
)

@Composable
fun LDPStoreTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeMode) {
        ThemeMode.AMOLED -> AmoledColorScheme
        ThemeMode.DARK -> DarkColorScheme
        ThemeMode.LIGHT -> LightColorScheme
        ThemeMode.SYSTEM -> if (isSystemInDarkTheme()) DarkColorScheme else LightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        typography = LdpTypography,
        shapes = LdpShapes,
        content = content
    )
}
