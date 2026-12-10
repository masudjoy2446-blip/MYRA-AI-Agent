package com.example.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val MyraDarkColorScheme = darkColorScheme(
    primary = VibrantViolet,
    onPrimary = OnVibrantViolet,
    primaryContainer = ObsidianContainerHigh,
    onPrimaryContainer = VibrantViolet,
    secondary = NeonCyanAccent,
    onSecondary = ObsidianVoid,
    secondaryContainer = ObsidianContainer,
    onSecondaryContainer = CrispIce,
    tertiary = EmeraldReady,
    onTertiary = ObsidianVoid,
    background = ObsidianVoid,
    onBackground = CrispIce,
    surface = ObsidianSurface,
    onSurface = CrispIce,
    surfaceVariant = ObsidianContainer,
    onSurfaceVariant = MutedLavender,
    outline = ObsidianOutline,
    error = CrimsonAlert,
    onError = ObsidianVoid
)

private val MyraLightColorScheme = lightColorScheme(
    primary = DeepVioletPrimary,
    onPrimary = CloudSurface,
    primaryContainer = CloudContainer,
    onPrimaryContainer = InkDark,
    secondary = DeepIndigoSecondary,
    onSecondary = CloudSurface,
    secondaryContainer = CloudContainer,
    onSecondaryContainer = InkDark,
    tertiary = EmeraldReady,
    onTertiary = InkDark,
    background = CloudBackground,
    onBackground = InkDark,
    surface = CloudSurface,
    onSurface = InkDark,
    surfaceVariant = CloudContainer,
    onSurfaceVariant = InkMuted,
    outline = MutedLavender,
    error = CrimsonAlert,
    onError = CloudSurface
)

val MyraShapes = Shapes(
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(18.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp)
)

@Composable
fun MyraTheme(
    darkTheme: Boolean = true,
    content: @Composable () -> Unit
) {
    val colorScheme = if (darkTheme) MyraDarkColorScheme else MyraLightColorScheme
    MaterialTheme(
        colorScheme = colorScheme,
        typography = MyraTypography,
        shapes = MyraShapes,
        content = content
    )
}
