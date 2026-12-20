package com.fewz.midiplayer.roll

import androidx.compose.ui.graphics.Color
import com.fewz.midi.Hand
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.KeyState
import com.fewz.midiplayer.ui.theme.MidiPlayerAlpha
import com.fewz.midiplayer.ui.theme.MidiPlayerColors

/** How one key is drawn: its [color] and a white [flash] (0..1, multiplied by 0.55 when drawn). */
class KeyPaint(val color: Color, val flash: Float = 0f)

/** Length of the flash on a correctly pressed key and note bar. */
const val FLASH_SECONDS = 0.25

/**
 * The colour of a key from its [PracticeEngine][com.fewz.midiplayer.practice.PracticeEngine] state
 * (spec 2.2 "Key colours"); null = idle. [now] and `KeyState.pressedAt` are on the same clock (seconds).
 */
fun keyPaintOf(state: KeyState?, pitch: Int, colors: MidiPlayerColors, now: Double): KeyPaint? {
    if (state == null) return null
    val black = isBlackKey(pitch)
    val right = state.hand == Hand.RIGHT
    return when (state.kind) {
        KeyKind.IDLE -> null
        KeyKind.APP_PLAYING -> KeyPaint(colors.hand(right, black))
        KeyKind.USER_PRESSED -> KeyPaint(colors.userKey(black))
        KeyKind.EXPECTED -> KeyPaint(colors.expect(right, black))
        KeyKind.EXPECTED_HELD -> KeyPaint(colors.hand(right, black), flashOf(state.pressedAt, now))
        KeyKind.WRONG -> KeyPaint(colors.wrong(black))
    }
}

/** 1 right after the press, 0 after [FLASH_SECONDS]. */
fun flashOf(pressedAt: Double?, now: Double): Float {
    if (pressedAt == null) return 0f
    return (1.0 - (now - pressedAt) / FLASH_SECONDS).coerceIn(0.0, 1.0).toFloat()
}

/** Alpha of the white flash at its strongest. */
const val FLASH_ALPHA = MidiPlayerAlpha.FLASH_START
