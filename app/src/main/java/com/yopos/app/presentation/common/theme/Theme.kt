package com.yopos.app.presentation.common.theme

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yopos.app.domain.model.ThemeModeOption

private val YoPosDarkColorScheme = darkColorScheme(
    primary = YoCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFF3F0D1B),
    onPrimaryContainer = Color(0xFFFFD9DF),
    secondary = YoEmerald,
    onSecondary = Color(0xFF042F1E),
    secondaryContainer = Color(0xFF064E3B),
    onSecondaryContainer = Color(0xFFA7F3D0),
    tertiary = YoWarning,
    onTertiary = Color(0xFF1A1100),
    background = YoDarkBackground,
    onBackground = YoDarkText,
    surface = YoDarkSurface,
    onSurface = YoDarkText,
    surfaceVariant = YoDarkSurfaceElevated,
    onSurfaceVariant = YoDarkMuted,
    outline = YoDarkLine,
    outlineVariant = Color(0xFF2D3E58),
    error = YoError,
    onError = Color.White
)

private val YoPosLightColorScheme = lightColorScheme(
    primary = YoCrimson,
    onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE4E8),
    onPrimaryContainer = Color(0xFF5F0A1B),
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
    outlineVariant = Color(0xFF94A3B8),
    error = YoError,
    onError = Color.White
)

val YoPosTypography = Typography(
    displaySmall = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 32.sp, lineHeight = 36.sp, letterSpacing = (-0.6).sp),
    headlineLarge = TextStyle(fontWeight = FontWeight.ExtraBold, fontSize = 28.sp, lineHeight = 34.sp, letterSpacing = (-0.5).sp),
    headlineMedium = TextStyle(fontWeight = FontWeight.Bold, fontSize = 22.sp, lineHeight = 28.sp, letterSpacing = (-0.3).sp),
    headlineSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 18.sp, lineHeight = 24.sp),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 15.sp, lineHeight = 20.sp),
    titleSmall = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 18.sp),
    bodyLarge = TextStyle(fontWeight = FontWeight.Normal, fontSize = 15.sp, lineHeight = 22.sp),
    bodyMedium = TextStyle(fontWeight = FontWeight.Normal, fontSize = 13.sp, lineHeight = 18.sp),
    bodySmall = TextStyle(fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 16.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.Bold, fontSize = 13.sp, lineHeight = 16.sp),
    labelMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = 0.3.sp),
    labelSmall = TextStyle(fontWeight = FontWeight.Bold, fontSize = 10.sp, lineHeight = 12.sp, letterSpacing = 0.6.sp)
)

val YoPosShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp)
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
        shapes = YoPosShapes,
        content = content
    )
}
