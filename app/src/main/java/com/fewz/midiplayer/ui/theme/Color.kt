package com.fewz.midiplayer.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

// Colour tokens. Source: docs/design/android-midi-player.md, sections 1.1 and 1.2.
// Values match the MIDITranscriptor web app (web token in the comment).

// ---- Base palette (web CSS variables) ----
val Bg = Color(0xFF111318)            // --bg
val Stage = Color(0xFF0B0C10)         // falling-area fill
val Panel = Color(0xFF1A1D24)         // --panel
val PanelLow = Color(0xFF15171D)      // between bg and panel (time grid, surfaceContainerLow)
val PanelHigh = Color(0xFF23272F)     // switch track off, pressed rows
val Line = Color(0xFF2A2E38)          // --line
val TextMain = Color(0xFFE8E9EC)      // --text
val Muted = Color(0xFF8B90A0)         // --muted
val Accent = Color(0xFF5EB8FF)        // --accent
val OnAccent = Color(0xFF06121D)
val AccentContainer = Color(0xFF17344D)
val OnAccentContainer = Color(0xFFCFE8FF)
val Dirty = Color(0xFFFFB35E)         // --dirty
val OnDirty = Color(0xFF1D1206)
val Err = Color(0xFFFF6B6B)           // --err
val OnErr = Color(0xFF1D0606)
val ErrContainer = Color(0xFF4A1C1C)
val OnErrContainer = Color(0xFFFFD6D6)
val Ok = Color(0xFF5FD39A)            // --ok

// ---- Hands (falling notes and lit keys) ----
val RightLight = Color(0xFF5FD39A)    // right hand, white-key notes
val RightDark = Color(0xFF2F9A68)     // right hand, black-key notes
val LeftLight = Color(0xFF5EB8FF)     // left hand, white-key notes
val LeftDark = Color(0xFF2F7FC4)      // left hand, black-key notes

// ---- Keyboard ----
val WhiteKey = Color(0xFFE8E9EC)
val BlackKey = Color(0xFF16181D)
val UserKeyLight = Color(0xFFD48BFF)  // key pressed by the user, nothing expected there
val UserKeyDark = Color(0xFF9A52C4)
val ExpectRightLight = Color(0xFFA4DEC3)
val ExpectRightDark = Color(0xFF235943)
val ExpectLeftLight = Color(0xFFA3D1F6)
val ExpectLeftDark = Color(0xFF234C71)
val WrongLight = Color(0xFFFF6B6B)
val WrongDark = Color(0xFFC44A4A)

/**
 * Everything the canvas draws, plus status colours Material has no role for.
 * One dark instance ([DarkMidiPlayerColors]); read it with `MidiPlayerTheme.colors`.
 */
@Immutable
data class MidiPlayerColors(
    // Stage
    val stage: Color,
    val octaveLine: Color,
    val timeGrid: Color,
    // Hands
    val rightLight: Color,
    val rightDark: Color,
    val leftLight: Color,
    val leftDark: Color,
    // Keyboard
    val whiteKey: Color,
    val blackKey: Color,
    val keyLabel: Color,
    val hitLine: Color,
    /** Bottom colour of the 12 dp glow above the hit line; fade to [hitGlowEnd] at the top. */
    val hitGlow: Color,
    val hitGlowEnd: Color,
    val userKeyLight: Color,
    val userKeyDark: Color,
    val expectRightLight: Color,
    val expectRightDark: Color,
    val expectLeftLight: Color,
    val expectLeftDark: Color,
    /** Flash on a correctly pressed key and its note bar: this colour at alpha 0.55 → 0 over 250 ms. */
    val correctFlash: Color,
    val wrongLight: Color,
    val wrongDark: Color,
    // Editing marks (never a hand hue)
    val selectStroke: Color,
    val selectSeparator: Color,
    val selectTint: Color,
    val ghost: Color,
    val selBoxFill: Color,
    val selBoxStroke: Color,
    val handle: Color,
    val handleStroke: Color,
    /** New / pasted notes: this colour at alpha 0.55 → 0 over 400 ms, ease-out. */
    val pasteFlash: Color,
    // Status
    val dirty: Color,
    /** Checkpoint markers on the seek bar, the loop section (docs/design/checkpoints.md). */
    val checkpoint: Color,
    val onCheckpoint: Color,
    val ok: Color,
    // Label look (drag label, zoom pill, "Tekan:" pill)
    val labelBg: Color,
    val labelBorder: Color,
    val labelText: Color,
    /** Player overlay scrim: [scrimTop] at the top edge → [scrimTopEnd] at 112 dp. */
    val scrimTop: Color,
    val scrimTopEnd: Color,
) {
    /** Note bar / lit-key colour of a hand. */
    fun hand(right: Boolean, blackKey: Boolean): Color = when {
        right && blackKey -> rightDark
        right -> rightLight
        blackKey -> leftDark
        else -> leftLight
    }

    /** Pale "expected, not pressed yet" key colour of a hand. */
    fun expect(right: Boolean, blackKey: Boolean): Color = when {
        right && blackKey -> expectRightDark
        right -> expectRightLight
        blackKey -> expectLeftDark
        else -> expectLeftLight
    }

    fun userKey(blackKey: Boolean): Color = if (blackKey) userKeyDark else userKeyLight

    fun wrong(blackKey: Boolean): Color = if (blackKey) wrongDark else wrongLight

    fun idleKey(blackKey: Boolean): Color = if (blackKey) this.blackKey else whiteKey
}

/** Alpha constants used with the colours above (spec 1.2, 2.2). */
object MidiPlayerAlpha {
    const val FLASH_START = 0.55f        // correct-key flash and paste flash start alpha
    const val OTHER_HAND = 0.50f         // notes of the hand the app plays, when the user plays one hand
    const val DISABLED = 0.38f           // disabled tool buttons, chips, FAB
    const val SCRIM = 0.55f              // dialog scrim (black)
    const val PROGRESS_LINE = 0.70f      // 2 dp progress line when the player controls are hidden
    const val SHADOW = 0.40f             // menu/dialog/toast shadow (black)
    const val OUT_OF_RANGE = 0.25f       // keys outside the calibrated range in the calibration strip
    const val LOOP_SECTION = 0.35f       // checkpoint colour over the seek-bar track of the loop section
}

val DarkMidiPlayerColors = MidiPlayerColors(
    stage = Stage,
    octaveLine = Panel,
    timeGrid = PanelLow,
    rightLight = RightLight,
    rightDark = RightDark,
    leftLight = LeftLight,
    leftDark = LeftDark,
    whiteKey = WhiteKey,
    blackKey = BlackKey,
    keyLabel = Muted,
    hitLine = Accent,
    hitGlow = Accent.copy(alpha = 0.35f),
    hitGlowEnd = Accent.copy(alpha = 0f),
    userKeyLight = UserKeyLight,
    userKeyDark = UserKeyDark,
    expectRightLight = ExpectRightLight,
    expectRightDark = ExpectRightDark,
    expectLeftLight = ExpectLeftLight,
    expectLeftDark = ExpectLeftDark,
    correctFlash = Color.White,
    wrongLight = WrongLight,
    wrongDark = WrongDark,
    selectStroke = Color.White,
    selectSeparator = Stage,
    selectTint = Color.White.copy(alpha = 0.12f),
    ghost = TextMain.copy(alpha = 0.35f),
    selBoxFill = Accent.copy(alpha = 0.12f),
    selBoxStroke = Accent,
    handle = Color.White.copy(alpha = 0.95f),
    handleStroke = Stage,
    pasteFlash = Color.White,
    dirty = Dirty,
    checkpoint = Dirty,
    onCheckpoint = OnDirty,
    ok = Ok,
    labelBg = Panel,
    labelBorder = Line,
    labelText = TextMain,
    scrimTop = Stage.copy(alpha = 0.88f),
    scrimTopEnd = Stage.copy(alpha = 0f),
)
