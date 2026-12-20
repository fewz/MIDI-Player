package com.fewz.midiplayer.roll

import com.fewz.midi.Note
import kotlin.math.max
import kotlin.math.min

/** Piano range limits (A0..C8). */
const val PIANO_LOW = 21
const val PIANO_HIGH = 108

fun isBlackKey(pitch: Int): Boolean = when (((pitch % 12) + 12) % 12) {
    1, 3, 6, 8, 10 -> true
    else -> false
}

/** The keys shown, [lo]..[hi] inclusive. Both ends are white keys. */
data class PitchRange(val lo: Int, val hi: Int) {
    operator fun contains(pitch: Int) = pitch in lo..hi
    val whiteKeyCount: Int get() = (lo..hi).count { !isBlackKey(it) }

    companion object {
        /** The whole piano. */
        val FULL = PitchRange(PIANO_LOW, PIANO_HIGH)

        /** Shown for a song without notes: C3..C6. */
        val EMPTY_SONG = PitchRange(48, 84)

        /**
         * The player's range, ported from `falling.js`: lowest / highest note +- 2 semitones, at
         * least 4 octaves (48 semitones), ends moved outwards to white keys, within A0..C8.
         * [lowest] / [highest] are null for a song without notes.
         */
        fun fit(lowest: Int?, highest: Int?): PitchRange {
            if (lowest == null || highest == null || lowest > highest) return EMPTY_SONG
            var lo = max(PIANO_LOW, lowest - 2)
            var hi = min(PIANO_HIGH, highest + 2)
            while (hi - lo < 48) {
                if (lo > PIANO_LOW) lo--
                if (hi < PIANO_HIGH && hi - lo < 48) hi++
                if (lo == PIANO_LOW && hi == PIANO_HIGH) break
            }
            while (isBlackKey(lo)) lo--
            while (isBlackKey(hi)) hi++
            return PitchRange(lo, hi)
        }

        fun fit(notes: List<Note>): PitchRange {
            val inPiano = notes.filter { it.pitch in PIANO_LOW..PIANO_HIGH }
            return fit(inPiano.minOfOrNull { it.pitch }, inPiano.maxOfOrNull { it.pitch })
        }
    }
}

/**
 * Where every key of [range] sits in a keyboard [width] wide (any unit: px or dp): white keys equal
 * width, black keys [BLACK_WIDTH] x a white key, centred on the boundary (`keyLayout()` of keyboard.js).
 */
class KeyLayout(val range: PitchRange, val width: Float) {
    val whiteWidth: Float = if (range.whiteKeyCount > 0) width / range.whiteKeyCount else width
    val blackWidth: Float = whiteWidth * BLACK_WIDTH
    private val xs = FloatArray(range.hi - range.lo + 1)

    init {
        var x = 0f
        for (p in range.lo..range.hi) {
            if (isBlackKey(p)) xs[p - range.lo] = x - blackWidth / 2
            else {
                xs[p - range.lo] = x
                x += whiteWidth
            }
        }
    }

    fun has(pitch: Int) = pitch in range

    /** Left edge of the key; NaN outside the range. */
    fun x(pitch: Int): Float = if (pitch in range) xs[pitch - range.lo] else Float.NaN

    fun keyWidth(pitch: Int): Float = if (isBlackKey(pitch)) blackWidth else whiteWidth

    fun centerX(pitch: Int): Float = x(pitch) + keyWidth(pitch) / 2

    /**
     * The key under [x]. A black key wins when [blackZone] is true (the touch is in the upper, black
     * part of the keyboard, or in the falling area where black notes are drawn on top).
     */
    fun pitchAt(x: Float, blackZone: Boolean): Int? {
        if (x < 0f || x >= width) return null
        if (blackZone) {
            for (p in range.lo..range.hi) {
                if (isBlackKey(p) && x >= xs[p - range.lo] && x < xs[p - range.lo] + blackWidth) return p
            }
        }
        val white = (x / whiteWidth).toInt().coerceAtMost(range.whiteKeyCount - 1)
        var seen = -1
        for (p in range.lo..range.hi) {
            if (!isBlackKey(p) && ++seen == white) return p
        }
        return null
    }

    companion object {
        const val BLACK_WIDTH = 0.6f
        const val BLACK_HEIGHT = 0.62f

        /**
         * Keyboard height: 5.5 x the white key width, between [minHeight] and [maxHeight], and never
         * more than [maxStageFraction] of the stage height [stageHeight] (all in the same unit).
         */
        fun keyboardHeight(
            whiteWidth: Float, stageHeight: Float, minHeight: Float, maxHeight: Float,
            maxStageFraction: Float = 0.28f,
        ): Float = min(whiteWidth * 5.5f, maxHeight).coerceAtLeast(minHeight).coerceAtMost(stageHeight * maxStageFraction)
    }
}
