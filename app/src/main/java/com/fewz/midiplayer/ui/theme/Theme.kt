package com.fewz.midiplayer.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Placeholder dark theme; the designer's spec will replace these colours.
private val DarkColors = darkColorScheme(
    background = Color(0xFF0F1115),
    surface = Color(0xFF171A21),
    onBackground = Color(0xFFE6E8EC),
    onSurface = Color(0xFFE6E8EC),
    primary = Color(0xFF5FD39A),
    secondary = Color(0xFF5EB8FF),
)

@Composable
fun MidiPlayerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = DarkColors, content = content)
}
