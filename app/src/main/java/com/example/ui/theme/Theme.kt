package com.example.ui.theme

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp

private val LightColorScheme = lightColorScheme(
    primary = VaultTealLight,
    onPrimary = VaultOnTealLight,
    primaryContainer = VaultTealContainerLight,
    onPrimaryContainer = VaultOnTealContainerLight,
    secondary = VaultSlateLight,
    onSecondary = VaultOnSlateLight,
    secondaryContainer = VaultSlateContainerLight,
    onSecondaryContainer = VaultOnSlateContainerLight,
    tertiary = VaultAmberLight,
    onTertiary = VaultOnAmberLight,
    tertiaryContainer = VaultAmberContainerLight,
    onTertiaryContainer = VaultOnAmberContainerLight,
    error = VaultErrorLight,
    onError = VaultOnErrorLight,
    errorContainer = VaultErrorContainerLight,
    onErrorContainer = VaultOnErrorContainerLight,
    background = VaultBackgroundLight,
    onBackground = VaultOnBackgroundLight,
    surface = VaultSurfaceLight,
    onSurface = VaultOnSurfaceLight,
    surfaceVariant = VaultSurfaceVariantLight,
    onSurfaceVariant = VaultOnSurfaceVariantLight,
    outline = VaultOutlineLight,
    outlineVariant = VaultOutlineVariantLight,
    surfaceContainerLowest = VaultSurfaceLowestLight,
    surfaceContainerLow = VaultSurfaceLowLight,
    surfaceContainer = VaultSurfaceContainerLight,
    surfaceContainerHigh = VaultSurfaceHighLight,
    surfaceContainerHighest = VaultSurfaceHighestLight
)

private val DarkColorScheme = darkColorScheme(
    primary = VaultTealDark,
    onPrimary = VaultOnTealDark,
    primaryContainer = VaultTealContainerDark,
    onPrimaryContainer = VaultOnTealContainerDark,
    secondary = VaultSlateDark,
    onSecondary = VaultOnSlateDark,
    secondaryContainer = VaultSlateContainerDark,
    onSecondaryContainer = VaultOnSlateContainerDark,
    tertiary = VaultAmberDark,
    onTertiary = VaultOnAmberDark,
    tertiaryContainer = VaultAmberContainerDark,
    onTertiaryContainer = VaultOnAmberContainerDark,
    error = VaultErrorDark,
    onError = VaultOnErrorDark,
    errorContainer = VaultErrorContainerDark,
    onErrorContainer = VaultOnErrorContainerDark,
    background = VaultBackgroundDark,
    onBackground = VaultOnBackgroundDark,
    surface = VaultSurfaceDark,
    onSurface = VaultOnSurfaceDark,
    surfaceVariant = VaultSurfaceVariantDark,
    onSurfaceVariant = VaultOnSurfaceVariantDark,
    outline = VaultOutlineDark,
    outlineVariant = VaultOutlineVariantDark,
    surfaceContainerLowest = VaultSurfaceLowestDark,
    surfaceContainerLow = VaultSurfaceLowDark,
    surfaceContainer = VaultSurfaceContainerDark,
    surfaceContainerHigh = VaultSurfaceHighDark,
    surfaceContainerHighest = VaultSurfaceHighestDark
)

val VaultShapes = Shapes(
    extraSmall = RoundedCornerShape(6.dp),
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp)
)

@Immutable
data class VaultExtendedColors(
    val success: Color,
    val successContainer: Color
)

val LocalVaultColors = staticCompositionLocalOf {
    VaultExtendedColors(
        success = VaultSuccessLight,
        successContainer = VaultSuccessContainerLight
    )
}

enum class ThemeMode { SYSTEM, LIGHT, DARK }

@Composable
fun ApkVaultTheme(
    themeMode: ThemeMode = ThemeMode.SYSTEM,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit
) {
    val darkTheme = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
    }

    val colorScheme = when {
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S -> {
            val context = LocalContext.current
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        }
        darkTheme -> DarkColorScheme
        else -> LightColorScheme
    }

    val extendedColors = if (darkTheme) {
        VaultExtendedColors(
            success = VaultSuccessDark,
            successContainer = VaultSuccessContainerDark
        )
    } else {
        VaultExtendedColors(
            success = VaultSuccessLight,
            successContainer = VaultSuccessContainerLight
        )
    }

    CompositionLocalProvider(LocalVaultColors provides extendedColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = VaultTypography,
            shapes = VaultShapes,
            content = content
        )
    }
}
