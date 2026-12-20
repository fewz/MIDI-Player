package com.fewz.midiplayer.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

// Theme. Source: docs/design/android-midi-player.md, sections 0 and 1.
// Dark only, no dynamic colour (Material You would recolour the accent and break the
// match with MIDITranscriptor).

val MidiPlayerColorScheme: ColorScheme = darkColorScheme(
    primary = Accent,
    onPrimary = OnAccent,
    primaryContainer = AccentContainer,
    onPrimaryContainer = OnAccentContainer,
    inversePrimary = Accent,
    secondary = Accent,
    onSecondary = OnAccent,
    secondaryContainer = AccentContainer,
    onSecondaryContainer = TextMain,
    tertiary = Dirty,
    onTertiary = OnDirty,
    tertiaryContainer = Color(0xFF4A3414),
    onTertiaryContainer = Color(0xFFFFE2C2),
    background = Bg,
    onBackground = TextMain,
    surface = Bg,
    onSurface = TextMain,
    surfaceVariant = PanelHigh,
    onSurfaceVariant = Muted,
    surfaceTint = Color.Transparent,  // elevation 0 everywhere: no tonal tint
    inverseSurface = TextMain,
    inverseOnSurface = Bg,
    error = Err,
    onError = OnErr,
    errorContainer = ErrContainer,
    onErrorContainer = OnErrContainer,
    outline = Line,
    outlineVariant = Line,
    scrim = Color.Black,
    surfaceBright = PanelHigh,
    surfaceDim = Stage,
    surfaceContainerLowest = Stage,
    surfaceContainerLow = PanelLow,
    surfaceContainer = Panel,
    surfaceContainerHigh = Panel,
    surfaceContainerHighest = PanelHigh,
)

val MidiPlayerShapes = Shapes(
    extraSmall = RoundedCornerShape(Dimens.radiusExtraSmall),
    small = RoundedCornerShape(Dimens.radiusSmall),
    medium = RoundedCornerShape(Dimens.radiusMedium),
    large = RoundedCornerShape(Dimens.radiusLarge),
    extraLarge = RoundedCornerShape(Dimens.radiusExtraLarge),
)

val LocalMidiPlayerColors = staticCompositionLocalOf { DarkMidiPlayerColors }

@Composable
fun MidiPlayerTheme(content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalMidiPlayerColors provides DarkMidiPlayerColors) {
        MaterialTheme(
            colorScheme = MidiPlayerColorScheme,
            typography = MidiPlayerTypography,
            shapes = MidiPlayerShapes,
            content = content,
        )
    }
}

/** Accessors, as `MaterialTheme.colorScheme`: `MidiPlayerTheme.colors.stage`. */
object MidiPlayerTheme {
    val colors: MidiPlayerColors
        @Composable
        @ReadOnlyComposable
        get() = LocalMidiPlayerColors.current

    val dimens: Dimens get() = Dimens
}
