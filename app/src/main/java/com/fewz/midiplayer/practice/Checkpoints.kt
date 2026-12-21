package com.fewz.midiplayer.practice

import kotlin.math.max

/**
 * Checkpoints (marks in the song, seconds, always sorted) and the loop section between two of them.
 * Pure: no Android, unit-tested. See docs/plans/checkpoints.md.
 */
object Checkpoints {
    /** Jumping to a checkpoint starts this much earlier, so the notes fall in before the mark. */
    const val LEAD_IN_S = 2.0

    /** A new checkpoint closer than this to an existing one is refused (double taps). */
    const val MIN_GAP_S = 1.0

    const val MAX_COUNT = 20

    /** Tolerance for "the clock is at this checkpoint". */
    private const val EPS = 0.05

    sealed interface AddResult {
        data class Added(val list: List<Double>, val index: Int) : AddResult
        data object TooClose : AddResult
        data object Full : AddResult
    }

    fun add(list: List<Double>, t: Double): AddResult {
        if (list.any { kotlin.math.abs(it - t) < MIN_GAP_S }) return AddResult.TooClose
        if (list.size >= MAX_COUNT) return AddResult.Full
        val out = (list + t).sorted()
        return AddResult.Added(out, out.indexOf(t))
    }

    fun remove(list: List<Double>, index: Int): List<Double> =
        if (index in list.indices) list.filterIndexed { i, _ -> i != index } else list

    /** Cleans a stored list: finite, not negative, sorted, at least [MIN_GAP_S] apart, at most [MAX_COUNT]. */
    fun sanitize(raw: List<Double>): List<Double> {
        val out = ArrayList<Double>()
        for (t in raw.filter { it.isFinite() && it >= 0.0 }.sorted()) {
            if (out.size >= MAX_COUNT) break
            if (out.isEmpty() || t - out.last() >= MIN_GAP_S) out += t
        }
        return out
    }

    /** Where the clock goes when jumping to the mark [t]. */
    fun jumpTarget(t: Double): Double = max(0.0, t - LEAD_IN_S)

    /** The start of the section [t] is in: the last checkpoint at or before [t], or 0. */
    fun sectionStart(list: List<Double>, t: Double): Double = list.lastOrNull { it <= t + EPS } ?: 0.0

    /** The end of the section starting at [start]: the next checkpoint, or [duration]. */
    fun sectionEnd(list: List<Double>, start: Double, duration: Double): Double =
        list.firstOrNull { it > start + EPS }?.coerceAtMost(duration) ?: duration

    /**
     * The loop section after the checkpoints changed. [loopFrom] stays when it still exists (0 always
     * does) and no checkpoint now lies between it and the clock [time]; otherwise the section is the one
     * [time] is in. So a checkpoint added at the clock while looping moves the section to it instead of
     * ending the section at once.
     */
    fun keepSection(list: List<Double>, loopFrom: Double, time: Double): Double {
        val exists = loopFrom == 0.0 || list.any { kotlin.math.abs(it - loopFrom) < EPS }
        val passed = list.any { it > loopFrom + EPS && it <= time + EPS }
        return if (exists && !passed) loopFrom else sectionStart(list, time)
    }

    /** True when the playing clock [time] reached the end of the loop section starting at [loopFrom]. */
    fun loopReached(list: List<Double>, loopFrom: Double, time: Double, duration: Double): Boolean =
        time >= sectionEnd(list, loopFrom, duration) - 1e-6

    /** A run of checkpoints [first]..[last] (indices) drawn as one marker at [fraction] of the bar. */
    data class Group(val first: Int, val last: Int, val fraction: Float) {
        val single: Boolean get() = first == last
    }

    /**
     * Seek-bar markers: checkpoints whose positions (fractions 0..1 of [duration]) are closer than
     * [minGapFraction] to the previous one merge into one group. Checkpoints past the end are left out.
     */
    fun groups(list: List<Double>, duration: Double, minGapFraction: Float): List<Group> {
        if (duration <= 0.0) return emptyList()
        val out = ArrayList<Group>()
        var first = -1
        var prev = 0f
        fun close(last: Int) {
            val a = (list[first] / duration).toFloat()
            val b = (list[last] / duration).toFloat()
            out += Group(first, last, (a + b) / 2f)
        }
        for (i in list.indices) {
            if (list[i] > duration) break
            val f = (list[i] / duration).toFloat()
            if (first < 0) first = i
            else if (f - prev >= minGapFraction) { close(i - 1); first = i }
            prev = f
        }
        if (first >= 0) close(list.indexOfLast { it <= duration })
        return out
    }
}
