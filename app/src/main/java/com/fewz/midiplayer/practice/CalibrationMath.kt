package com.fewz.midiplayer.practice

import com.fewz.midiplayer.roll.isBlackKey

/** What the two calibration presses add up to. */
sealed interface CalibrationResult {
    val lo: Int
    val hi: Int
    val count: Int get() = hi - lo + 1

    /** Fewer than [RangeFold.MIN_KEYS] keys: cannot be saved. */
    data class TooFew(override val lo: Int, override val hi: Int) : CalibrationResult

    /** [unusual]: not a common size, or an end is a black key; still savable. */
    data class Valid(override val lo: Int, override val hi: Int, val unusual: Boolean) : CalibrationResult
}

object CalibrationMath {
    val COMMON_SIZES = setOf(25, 32, 37, 49, 61, 73, 76, 88)

    /** Note-ons this soon after the first key are ignored (a palm or two fingers on one end). */
    const val CHORD_GUARD_MS = 300L

    fun keyCount(lo: Int, hi: Int) = hi - lo + 1

    fun isCommonSize(count: Int) = count in COMMON_SIZES

    /** The two presses in any order -> sorted result. */
    fun evaluate(a: Int, b: Int): CalibrationResult {
        val lo = minOf(a, b)
        val hi = maxOf(a, b)
        val count = keyCount(lo, hi)
        if (count < RangeFold.MIN_KEYS) return CalibrationResult.TooFew(lo, hi)
        return CalibrationResult.Valid(lo, hi, unusual = !isCommonSize(count) || isBlackKey(lo) || isBlackKey(hi))
    }
}

/** The dialog's state machine: first key, second key, result. Immutable; every event returns the next state. */
data class CalibrationState(val first: Int? = null, val second: Int? = null, val firstAtMs: Long = 0L) {
    enum class Step { FIRST, SECOND, RESULT }

    val step: Step
        get() = when {
            first == null -> Step.FIRST
            second == null -> Step.SECOND
            else -> Step.RESULT
        }

    val result: CalibrationResult?
        get() = if (first != null && second != null) CalibrationMath.evaluate(first, second) else null

    /** A note-on (velocity > 0) at [atMs] (any monotonic clock, milliseconds). */
    fun onNoteOn(pitch: Int, atMs: Long): CalibrationState = when (step) {
        Step.FIRST -> copy(first = pitch, firstAtMs = atMs)
        Step.SECOND ->
            if (pitch == first || atMs - firstAtMs < CalibrationMath.CHORD_GUARD_MS) this
            else copy(second = pitch)
        Step.RESULT -> this
    }
}
