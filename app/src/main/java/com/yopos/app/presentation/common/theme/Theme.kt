package com.yopos.app.presentation.common.theme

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
import com.yopos.app.domain.model.ThemeModeOption

private val YoPosDarkColorScheme = darkColorScheme(
    primary = YoPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF2E1065),
    onPrimaryContainer = Color(0xFFEDE9FE),
    secondary = YoEmerald,
    onSecondary = Color(0xFF042F1E),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = YoWarning,
    onTertiary = Color.Black,
    background = YoDarkBackground,
    onBackground = YoDarkText,
    surface = YoDarkSurface,
    onSurface = YoDarkText,
    surfaceVariant = YoDarkSurfaceElevated,
    onSurfaceVariant = YoDarkMuted,
    outline = YoDarkLine,
    outlineVariant = Color(0xFF3A3563),
    error = YoCrimson,
    onError = Color.White
)

private val YoPosLightColorScheme = lightColorScheme(
    primary = YoPurple,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFEDE9FE),
    onPrimaryContainer = Color(0xFF3B0764),
    secondary = YoEmerald,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFD1FAE5),
    onSecondaryContainer = Color(0xFF064E3B),
    tertiary = YoWarning,
    onTertiary = Color.Black,
    background = YoLightBackground,
    onBackground = YoLightText,
    surface = YoLightSurface,
    onSurface = YoLightText,
    surfaceVariant = YoLightSurfaceElevated,
    onSurfaceVariant = YoLightMuted,
    outline = YoLightLine,
    outlineVariant = Color(0xFFA5A0C8),
    error = YoCrimson,
    onError = Color.White
)

private val YoPosTypography = Typography(
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 10.sp, letterSpacing = 0.6.sp)
)

@Composable
fun YoPosTheme(
    themeMode: ThemeModeOption = ThemeModeOption.DARK,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeModeOption.DARK -> true
        ThemeModeOption.LIGHT -> false
        ThemeModeOption.SYSTEM -> isSystemInDarkTheme()
    }

    MaterialTheme(
        colorScheme = if (darkTheme) YoPosDarkColorScheme else YoPosLightColorScheme,
        typography = YoPosTypography,
        content = content
    )
}
