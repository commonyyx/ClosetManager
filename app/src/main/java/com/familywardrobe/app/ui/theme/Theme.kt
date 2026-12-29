package com.familywardrobe.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

val Clay = Color(0xFFB45638)
val ClayDark = Color(0xFF6E2F1C)
val Cream = Color(0xFFF7F1E8)
val Ink = Color(0xFF2B211C)
val Sage = Color(0xFF607A63)
val Honey = Color(0xFFD99A3D)
val Mist = Color(0xFFE9DED0)
val RoseMist = Color(0xFFF1D9CF)

private val LightColors = lightColorScheme(
    primary = Clay,
    onPrimary = Color.White,
    primaryContainer = RoseMist,
    onPrimaryContainer = Color(0xFF3C1A10),
    secondary = Sage,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFDCE7DA),
    onSecondaryContainer = Color(0xFF1C2C1E),
    tertiary = Honey,
    onTertiary = Color(0xFF33210A),
    background = Cream,
    onBackground = Ink,
    surface = Color(0xFFFFFBF6),
    onSurface = Ink,
    surfaceVariant = Color(0xFFEFE4D7),
    onSurfaceVariant = Color(0xFF6A5B52),
    outline = Color(0xFFC8B9AB),
    outlineVariant = Color(0xFFE7DACD),
    error = Color(0xFFB3261E)
)

private val DarkColors = darkColorScheme(
    primary = Color(0xFFF0A58D),
    onPrimary = Color(0xFF55200F),
    primaryContainer = Color(0xFF6B3322),
    onPrimaryContainer = Color(0xFFFFDAD0),
    secondary = Color(0xFFABC9AE),
    onSecondary = Color(0xFF17331D),
    secondaryContainer = Color(0xFF304A35),
    onSecondaryContainer = Color(0xFFC7E5CA),
    tertiary = Color(0xFFF1C27A),
    onTertiary = Color(0xFF452B07),
    background = Color(0xFF1B1613),
    onBackground = Color(0xFFF0E1D8),
    surface = Color(0xFF221C19),
    onSurface = Color(0xFFF0E1D8),
    surfaceVariant = Color(0xFF3A302B),
    onSurfaceVariant = Color(0xFFD5C4B9),
    outline = Color(0xFF8F7E73),
    outlineVariant = Color(0xFF4B3F38),
    error = Color(0xFFFFB4AB)
)

private val WardrobeTypography = Typography(
    displayLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 40.sp,
        lineHeight = 46.sp
    ),
    headlineLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 30.sp,
        lineHeight = 36.sp
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 24.sp,
        lineHeight = 30.sp
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.Serif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 21.sp,
        lineHeight = 27.sp
    ),
    titleMedium = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp),
    labelLarge = TextStyle(fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
)

@Composable
fun WardrobeTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        typography = WardrobeTypography,
        content = content
    )
}
