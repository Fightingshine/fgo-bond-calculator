package com.fgo.bond.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Chaldea official Deep-Teal Material 3 palette (pixel-matched to docs/界面截图)
val ChaldeaTealPrimary = Color(0xFF2C6860)
val ChaldeaTealPrimaryDark = Color(0xFF8CD5C9)
val ChaldeaTealContainer = Color(0xFFD1E8E2)
val ChaldeaOnTealContainer = Color(0xFF0E2C27)
val ChaldeaScaffoldBg = Color(0xFFECEFED)
val ChaldeaCardSurface = Color(0xFFF8FAF9)
val ChaldeaSurfaceVariant = Color(0xFFE1E6E4)
val ChaldeaDivider = Color(0xFFD7DDD9)
val ChaldeaGold = Color(0xFFD49622)
val ChaldeaWarningRed = Color(0xFFBA1A1A)

// Backwards-compatible aliases referenced by existing screens
val ChaldeaBlue = ChaldeaTealPrimary
val ChaldeaBlueDark = ChaldeaTealPrimaryDark
val ChaldeaTeal = ChaldeaTealPrimary
val ChaldeaSurfaceTint = ChaldeaScaffoldBg

private val LightColors = lightColorScheme(
    primary = ChaldeaTealPrimary,
    onPrimary = Color.White,
    primaryContainer = ChaldeaTealContainer,
    onPrimaryContainer = ChaldeaOnTealContainer,
    secondary = Color(0xFF4A635E),
    onSecondary = Color.White,
    secondaryContainer = ChaldeaTealContainer,
    onSecondaryContainer = ChaldeaOnTealContainer,
    tertiary = ChaldeaGold,
    onTertiary = Color.White,
    tertiaryContainer = Color(0xFFFCE8C3),
    onTertiaryContainer = Color(0xFF3E2900),
    background = ChaldeaScaffoldBg,
    onBackground = Color(0xFF191C1B),
    surface = ChaldeaCardSurface,
    onSurface = Color(0xFF191C1B),
    surfaceVariant = ChaldeaSurfaceVariant,
    onSurfaceVariant = Color(0xFF434C49),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = ChaldeaCardSurface,
    surfaceContainer = Color(0xFFF1F4F2),
    surfaceContainerHigh = ChaldeaScaffoldBg,
    surfaceContainerHighest = Color(0xFFE3E8E6),
    outline = Color(0xFF727C79),
    outlineVariant = ChaldeaDivider,
    error = ChaldeaWarningRed,
    onError = Color.White,
    errorContainer = Color(0xFFFFDAD6),
    onErrorContainer = Color(0xFF410002)
)

private val DarkColors = darkColorScheme(
    primary = ChaldeaTealPrimaryDark,
    onPrimary = Color(0xFF003731),
    primaryContainer = Color(0xFF134F47),
    onPrimaryContainer = Color(0xFFB3F0E5),
    secondary = Color(0xFFB1CCC6),
    onSecondary = Color(0xFF1C3530),
    secondaryContainer = Color(0xFF334B46),
    onSecondaryContainer = Color(0xFFCCE8E2),
    tertiary = Color(0xFFFFD54F),
    background = Color(0xFF111413),
    onBackground = Color(0xFFE1E3E1),
    surface = Color(0xFF191C1B),
    onSurface = Color(0xFFE1E3E1),
    surfaceVariant = Color(0xFF282E2C),
    onSurfaceVariant = Color(0xFFBEC9C5),
    surfaceContainerLow = Color(0xFF1B1F1E),
    surfaceContainerHigh = Color(0xFF111413),
    outline = Color(0xFF89938F),
    outlineVariant = Color(0xFF3D4744),
    error = Color(0xFFFFB4AB)
)

@Composable
fun FgoBondTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    MaterialTheme(
        colorScheme = if (darkTheme) DarkColors else LightColors,
        content = content
    )
}
