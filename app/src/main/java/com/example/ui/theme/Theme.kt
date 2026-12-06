package com.example.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.dp

private val LightColors = lightColorScheme(
    primary = ComicCrimson,
    onPrimary = NewsprintCard,
    primaryContainer = ComicCrimsonContainer,
    onPrimaryContainer = OnComicCrimsonContainer,
    secondary = ArchiveGold,
    onSecondary = NewsprintCard,
    secondaryContainer = ArchiveGoldContainer,
    onSecondaryContainer = OnArchiveGoldContainer,
    tertiary = ArchiveTeal,
    onTertiary = NewsprintCard,
    tertiaryContainer = ArchiveTealContainer,
    onTertiaryContainer = OnArchiveTealContainer,
    background = NewsprintCream,
    onBackground = InkBlack,
    surface = NewsprintCard,
    onSurface = InkBlack,
    surfaceVariant = NewsprintElevated,
    onSurfaceVariant = InkMuted,
    surfaceContainerLowest = NewsprintCard,
    surfaceContainerLow = NewsprintCream,
    surfaceContainer = NewsprintElevated,
    surfaceContainerHigh = NewsprintHighest,
    outline = InkBorder,
    outlineVariant = SubtleRule,
    error = ComicCrimsonDark,
    onError = NewsprintCard,
    errorContainer = ComicCrimsonContainer,
    onErrorContainer = OnComicCrimsonContainer
)

private val DarkColors = darkColorScheme(
    primary = DarkCrimson,
    onPrimary = OnDarkCrimson,
    primaryContainer = DarkCrimsonContainer,
    onPrimaryContainer = OnDarkCrimsonContainer,
    secondary = DarkGold,
    onSecondary = OnDarkGold,
    secondaryContainer = DarkGoldContainer,
    onSecondaryContainer = OnDarkGoldContainer,
    tertiary = DarkTeal,
    onTertiary = OnDarkTeal,
    tertiaryContainer = DarkTealContainer,
    onTertiaryContainer = OnDarkTealContainer,
    background = PressroomBg,
    onBackground = PaperLight,
    surface = PressroomCard,
    onSurface = PaperLight,
    surfaceVariant = PressroomElevated,
    onSurfaceVariant = PaperMuted,
    surfaceContainerLowest = PressroomBg,
    surfaceContainerLow = PressroomCard,
    surfaceContainer = PressroomElevated,
    surfaceContainerHigh = PressroomHighest,
    outline = PaperMuted,
    outlineVariant = DarkRule,
    error = DarkCrimson,
    onError = OnDarkCrimson,
    errorContainer = DarkCrimsonContainer,
    onErrorContainer = OnDarkCrimsonContainer
)

val IssueSpinShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    extraLarge = RoundedCornerShape(22.dp)
)

@Composable
fun IssueSpinTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    // Use our intentional editorial risograph palette consistently
    val colorScheme = if (darkTheme) DarkColors else LightColors

    MaterialTheme(
        colorScheme = colorScheme,
        typography = IssueSpinTypography,
        shapes = IssueSpinShapes,
        content = content
    )
}
