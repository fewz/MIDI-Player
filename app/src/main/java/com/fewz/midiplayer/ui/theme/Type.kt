package com.fewz.midiplayer.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

// Typography. Source: docs/design/android-midi-player.md, section 1.3.
// Roboto (the platform default, web `system-ui`); web px -> sp 1:1.

private val Base = TextStyle(fontFamily = FontFamily.Default)

val MidiPlayerTypography = Typography(
    titleLarge = Base.copy(
        fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp,
    ),
    titleMedium = Base.copy(
        fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
    ),
    bodyLarge = Base.copy(
        fontSize = 15.sp, lineHeight = 22.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
    ),
    bodyMedium = Base.copy(
        fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
    ),
    bodySmall = Base.copy(
        fontSize = 12.sp, lineHeight = 16.sp, fontWeight = FontWeight.Normal, letterSpacing = 0.sp,
    ),
    labelLarge = Base.copy(
        fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
    ),
    labelMedium = Base.copy(
        fontSize = 13.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
    ),
    labelSmall = Base.copy(
        fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.sp,
    ),
)

/** OpenType feature for tabular digits (web `tabular-nums`): times, counts and % do not jump. */
const val TABULAR_NUMS = "tnum"

/** This style with tabular digits. Use for every number shown (times, note counts, %). */
fun TextStyle.tabular(): TextStyle = copy(fontFeatureSettings = TABULAR_NUMS)

/** Extra styles the Material scale has no slot for. */
object MidiPlayerTextStyles {
    /** Editor/player title in the 48 dp toolbar (titleMedium at 15 sp). */
    val toolbarTitle = MidiPlayerTypography.titleMedium.copy(fontSize = 15.sp, lineHeight = 20.sp)

    /** Ruler time labels: 10 sp, tabular, muted colour applied by the caller. */
    val rulerLabel = MidiPlayerTypography.labelSmall.copy(
        fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Normal,
        fontFeatureSettings = TABULAR_NUMS,
    )

    /** Playhead pill on the ruler: 10 sp bold, tabular. */
    val playheadPill = MidiPlayerTypography.labelSmall.copy(
        fontSize = 10.sp, lineHeight = 12.sp, fontWeight = FontWeight.Bold,
        fontFeatureSettings = TABULAR_NUMS,
    )

    /** `C1`…`C8` key labels: max 11 sp (scale down to whiteKeyWidth × 0.5 on narrow keys). */
    val keyLabel = MidiPlayerTypography.labelSmall.copy(
        fontWeight = FontWeight.Normal, letterSpacing = 0.em,
    )
}
