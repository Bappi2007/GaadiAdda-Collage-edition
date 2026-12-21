package com.gaadiadda.college.gatekeeper.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Mandatory canonical 4-colour palette from Shared/Branding/palette.json.
 * No dynamic colour, no dark palette, no gradients, no extra semantic colours.
 */
object GaadiAddaColors {
    val Navy = Color(0xFF082B68)
    val Orange = Color(0xFFFF6900)
    val White = Color(0xFFFFFFFF)
    val LightGrey = Color(0xFFF3F6FA)
}

object GaadiAddaSpacing {
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 20.dp
    val Xxl = 24.dp
}

private val GaadiAddaShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

private val GaadiAddaTypography = Typography(
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 26.sp,
        lineHeight = 32.sp,
        letterSpacing = (-0.2).sp,
        color = GaadiAddaColors.Navy,
    ),
    headlineSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.ExtraBold,
        fontSize = 22.sp,
        lineHeight = 28.sp,
        color = GaadiAddaColors.Navy,
    ),
    titleLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 18.sp,
        lineHeight = 24.sp,
        color = GaadiAddaColors.Navy,
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 16.sp,
        lineHeight = 22.sp,
        color = GaadiAddaColors.Navy,
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 20.sp,
        color = GaadiAddaColors.Navy,
    ),
    bodySmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 17.sp,
        color = GaadiAddaColors.Navy,
    ),
    labelLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 14.sp,
        lineHeight = 18.sp,
        letterSpacing = 0.1.sp,
        color = GaadiAddaColors.Navy,
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = 0.2.sp,
        color = GaadiAddaColors.Navy,
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 11.sp,
        lineHeight = 14.sp,
        letterSpacing = 0.3.sp,
        color = GaadiAddaColors.Navy,
    ),
)

private val GaadiAddaColorScheme = lightColorScheme(
    primary = GaadiAddaColors.Navy,
    onPrimary = GaadiAddaColors.White,
    primaryContainer = GaadiAddaColors.LightGrey,
    onPrimaryContainer = GaadiAddaColors.Navy,
    secondary = GaadiAddaColors.Orange,
    onSecondary = GaadiAddaColors.Navy,
    secondaryContainer = GaadiAddaColors.LightGrey,
    onSecondaryContainer = GaadiAddaColors.Navy,
    tertiary = GaadiAddaColors.Navy,
    onTertiary = GaadiAddaColors.White,
    tertiaryContainer = GaadiAddaColors.LightGrey,
    onTertiaryContainer = GaadiAddaColors.Navy,
    background = GaadiAddaColors.White,
    onBackground = GaadiAddaColors.Navy,
    surface = GaadiAddaColors.White,
    onSurface = GaadiAddaColors.Navy,
    surfaceVariant = GaadiAddaColors.LightGrey,
    onSurfaceVariant = GaadiAddaColors.Navy,
    surfaceContainerLowest = GaadiAddaColors.White,
    surfaceContainerLow = GaadiAddaColors.LightGrey,
    surfaceContainer = GaadiAddaColors.LightGrey,
    surfaceContainerHigh = GaadiAddaColors.LightGrey,
    surfaceContainerHighest = GaadiAddaColors.LightGrey,
    outline = GaadiAddaColors.Navy,
    outlineVariant = GaadiAddaColors.Navy,
    error = GaadiAddaColors.Navy,
    onError = GaadiAddaColors.White,
    errorContainer = GaadiAddaColors.LightGrey,
    onErrorContainer = GaadiAddaColors.Navy,
)

@Composable
fun GaadiAddaTheme(content: @Composable () -> Unit) {
    // Intentionally ignores system dark theme and wallpaper dynamic colours.
    MaterialTheme(
        colorScheme = GaadiAddaColorScheme,
        typography = GaadiAddaTypography,
        shapes = GaadiAddaShapes,
        content = content,
    )
}
