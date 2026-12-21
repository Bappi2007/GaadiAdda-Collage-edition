package com.gaadiadda.college.gatekeeper.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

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
        content = content,
    )
}
