package com.fewz.midiplayer.editor

import com.fewz.midiplayer.roll.KeyLayout
import com.fewz.midiplayer.roll.PIANO_HIGH
import com.fewz.midiplayer.roll.PIANO_LOW
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.ui.common.Format
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/**
 * The keyboard range of the editor (spec 2.3 "fitted, then only growing"). Pure, no Android.
 */
object EditorRange {
    /** A note closer than this many semitones to the edge makes the range grow after an edit. */
    const val EDGE_MARGIN = 3
    const val MIN_SPAN = 48

    /**
     * Range on open: the C at or below `lowest - 3` .. the C at or above `highest + 3`, at least 4
     * octaves, within A0..C8. Null pitches = empty song (C3..C6). [full] = the whole piano
     * (screens >= 1200 dp wide).
     */
    fun initial(lowest: Int?, highest: Int?, full: Boolean = false): PitchRange {
        if (full) return PitchRange.FULL
        if (lowest == null || highest == null || lowest > highest) return PitchRange.EMPTY_SONG
        var lo = floorToC(lowest.coerceIn(PIANO_LOW, PIANO_HIGH) - EDGE_MARGIN).coerceAtLeast(PIANO_LOW)
        var hi = ceilToC(highest.coerceIn(PIANO_LOW, PIANO_HIGH) + EDGE_MARGIN).coerceAtMost(PIANO_HIGH)
        var extendLow = true
        while (hi - lo < MIN_SPAN) {
            val canLo = lo > PIANO_LOW
            val canHi = hi < PIANO_HIGH
            if (!canLo && !canHi) break
            if ((extendLow && canLo) || !canHi) lo = max(PIANO_LOW, lo - 12) else hi = min(PIANO_HIGH, hi + 12)
            extendLow = !extendLow
        }
        return PitchRange(lo, hi)
    }

    /**
     * After a finished edit: when the lowest / highest note is less than [EDGE_MARGIN] semitones from an
     * edge, that edge moves out by one octave (A0 / C8 at most). Never shrinks.
     */
    fun grow(range: PitchRange, lowest: Int?, highest: Int?): PitchRange {
        var lo = range.lo
        var hi = range.hi
        if (lowest != null) while (lowest - lo < EDGE_MARGIN && lo > PIANO_LOW) lo = max(PIANO_LOW, lo - 12)
        if (highest != null) while (hi - highest < EDGE_MARGIN && hi < PIANO_HIGH) hi = min(PIANO_HIGH, hi + 12)
        return if (lo == range.lo && hi == range.hi) range else PitchRange(lo, hi)
    }

    /** Largest move of the selection (pitches [selMin]..[selMax]) that stays inside [range]. */
    fun clampSemitones(delta: Int, selMin: Int, selMax: Int, range: PitchRange): Int {
        val lo = range.lo - selMin
        val hi = range.hi - selMax
        return if (lo > hi) 0 else delta.coerceIn(lo, hi)
    }

    private fun floorToC(p: Int) = p - Math.floorMod(p, 12)
    private fun ceilToC(p: Int) = p + (12 - Math.floorMod(p, 12)) % 12
}

/** Finger x -> pitch (spec 3.2 move: snapped to keys, with hysteresis). */
object PitchTracking {
    /** The pitch changes only when the finger is this fraction of a key (centre distance) past the border. */
    const val HYSTERESIS = 0.3f

    /**
     * The pitch under the finger at [x], starting from [current]: it moves up while the finger is past
     * the border to the next key by [HYSTERESIS] of the key spacing (and down likewise), so a finger
     * resting near a border does not flicker between two keys. Several keys can be crossed in one call.
     */
    fun update(current: Int, x: Float, keys: KeyLayout): Int {
        var p = current.coerceIn(keys.range.lo, keys.range.hi)
        while (p < keys.range.hi) {
            val spacing = keys.centerX(p + 1) - keys.centerX(p)
            if (x > (keys.centerX(p) + keys.centerX(p + 1)) / 2 + HYSTERESIS * spacing) p++ else break
        }
        while (p > keys.range.lo) {
            val spacing = keys.centerX(p) - keys.centerX(p - 1)
            if (x < (keys.centerX(p) + keys.centerX(p - 1)) / 2 - HYSTERESIS * spacing) p-- else break
        }
        return p
    }

    /**
     * The key position under [x] as `noteAt` / `boxSelect` expect it: the pitch of the key under the
     * finger (black keys win, as they are drawn on top) plus the offset from the key centre in key
     * widths, so a point inside the key is `pitch - 0.5 .. pitch + 0.5`. Null when [x] is off the keys.
     */
    fun position(x: Float, keys: KeyLayout): Double? {
        val cx = x.coerceIn(0f, keys.width - 0.001f)
        val p = keys.pitchAt(cx, blackZone = true) ?: return null
        return p + ((cx - keys.centerX(p)) / keys.keyWidth(p)).toDouble()
    }
}

/** Scrolling the playhead time (spec 2.3, 3.2). */
object ScrollMath {
    /** The playhead may go this far past the end of the song. */
    const val EXTRA_AFTER_END = 2.0

    /** Spec 3.2 says "up = forward"; flip if it feels backwards on the phone (same switch as the player). */
    const val UP_IS_FORWARD = true

    fun clampTime(t: Double, songEnd: Double): Double = t.coerceIn(0.0, songEnd + EXTRA_AFTER_END)

    /** Seconds the playhead moves when the finger moves [dyPx] (down is positive) at [pixelsPerSecond]. */
    fun timeDelta(dyPx: Float, pixelsPerSecond: Float, upIsForward: Boolean = UP_IS_FORWARD): Double =
        (if (upIsForward) -dyPx else dyPx) / pixelsPerSecond.toDouble()
}

/** Auto-scroll while a finger drags near the top or bottom edge (spec 3.2). */
object AutoScroll {
    /**
     * Playhead speed in seconds per second for a finger at [y] (px from the top of the canvas): 0 at the
     * border of the [zone], one window length per second at the edge. Positive = forward (finger near the
     * top), negative = backward (finger near the hit line at [fallHeight] or below it).
     */
    fun velocity(y: Float, fallHeight: Float, zone: Float, windowSeconds: Double): Double {
        if (zone <= 0f) return 0.0
        val up = (zone - y) / zone
        if (up > 0f) return windowSeconds * min(up, 1f)
        val down = (y - (fallHeight - zone)) / zone
        if (down > 0f) return -windowSeconds * min(down, 1f)
        return 0.0
    }
}

/** The time ruler and grid (spec 2.3 "Ruler"). */
object Ruler {
    private val STEPS = doubleArrayOf(0.1, 0.2, 0.5, 1.0, 2.0, 5.0, 10.0, 15.0, 30.0, 60.0)
    private val HALVES = setOf(0.2, 2.0, 15.0)

    class Tick(val time: Double, val major: Boolean)

    /** The smallest step whose spacing is at least [minSpacingPx]. */
    fun step(pixelsPerSecond: Float, minSpacingPx: Float): Double =
        STEPS.firstOrNull { it * pixelsPerSecond >= minSpacingPx } ?: STEPS.last()

    /** Minor tick distance: step / 5, or step / 2 for 0.2, 2 and 15 s. */
    fun minorStep(step: Double): Double = if (step in HALVES) step / 2 else step / 5

    /** Ticks in [from]..[to] (never below 0), major ones every [step]. */
    fun ticks(from: Double, to: Double, step: Double): List<Tick> {
        val minor = minorStep(step)
        val perMajor = Math.round(step / minor).toInt()
        val first = ceil(max(from, 0.0) / minor - 1e-9).toLong()
        val last = floor(to / minor + 1e-9).toLong()
        if (last < first || last - first > 2000) return emptyList()
        val out = ArrayList<Tick>((last - first + 1).toInt())
        for (i in first..last) out += Tick(i * minor, i % perMajor == 0L)
        return out
    }
}

/** Texts of the drag label (spec 3.4). */
object DragLabels {
    /** `E4 · 0:12.34`, plus `  (+3 not)` when several notes move. */
    fun move(pitch: Int, start: Double, others: Int): String {
        val base = "${Format.noteName(pitch)} · ${Format.timeHundredths(start)}"
        return if (others > 0) "$base  (+$others not)" else base
    }

    /** `0:12.80 · 0.46 s` (time of the changed edge, length). */
    fun resize(edge: Double, length: Double): String =
        "${Format.timeHundredths(edge)} · ${String.format(Locale.US, "%.2f", length)} s"
}
