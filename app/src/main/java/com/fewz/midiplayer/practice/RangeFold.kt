package com.fewz.midiplayer.practice

import com.fewz.midi.Note
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.isBlackKey

/** The practice copy of a song and how many notes were moved to get it. */
data class FoldResult(val notes: List<Note>, val movedCount: Int)

/**
 * Octave folding for keyboards smaller than the song: a note below the keyboard moves up by whole
 * octaves until it fits, a note above moves down. The file is never changed; this builds a copy.
 */
object RangeFold {
    /** A range needs at least one full octave (13 keys) so that every pitch has a place to fold to. */
    const val MIN_KEYS = 13

    fun foldPitch(pitch: Int, range: PitchRange): Int {
        if (range.hi - range.lo + 1 < MIN_KEYS) return pitch
        return when {
            pitch < range.lo -> pitch + 12 * ((range.lo - pitch + 11) / 12)
            pitch > range.hi -> pitch - 12 * ((pitch - range.hi + 11) / 12)
            else -> pitch
        }
    }

    /**
     * Folds [notes] into [range]. After folding, notes of the **same hand** and the same pitch that
     * overlap in time are merged (earlier start, later end, velocity of the earlier one), but only
     * when a moved note is involved: the song's own overlaps stay as they are. Notes of different
     * hands on one pitch are kept. [FoldResult.movedCount] counts notes that changed pitch.
     */
    fun fold(notes: List<Note>, range: PitchRange): FoldResult {
        var moved = 0
        val folded = ArrayList<Pair<Note, Boolean>>(notes.size)
        for (n in notes) {
            val p = foldPitch(n.pitch, range)
            if (p != n.pitch) moved++
            folded += n.copy(pitch = p) to (p != n.pitch)
        }
        if (moved == 0) return FoldResult(notes, 0)

        val out = ArrayList<Note>(folded.size)
        val groups = folded.groupBy { it.first.hand to it.first.pitch }
        for (group in groups.values) {
            if (group.none { it.second }) {
                group.forEach { out += it.first }
                continue
            }
            val sorted = group.sortedBy { it.first.start }
            var cur = sorted[0].first
            var curMoved = sorted[0].second
            for (i in 1 until sorted.size) {
                val (next, nextMoved) = sorted[i]
                if (next.start < cur.end && (curMoved || nextMoved)) {
                    cur = cur.copy(end = maxOf(cur.end, next.end))
                    curMoved = true
                } else {
                    out += cur
                    cur = next
                    curMoved = nextMoved
                }
            }
            out += cur
        }
        out.sortWith(compareBy({ it.start }, { it.pitch }))
        return FoldResult(out, moved)
    }

    /**
     * The roll range for a folded song: fitted to the notes as usual, but never wider than the
     * keyboard. An end that lands on a black key moves outwards by one key (as [PitchRange.fit] does).
     */
    fun rollRange(foldedNotes: List<Note>, keyboard: PitchRange): PitchRange {
        val fit = PitchRange.fit(foldedNotes)
        var lo = maxOf(fit.lo, keyboard.lo)
        var hi = minOf(fit.hi, keyboard.hi)
        if (lo > hi) return keyboard
        while (isBlackKey(lo) && lo > 0) lo--
        while (isBlackKey(hi) && hi < 127) hi++
        return PitchRange(lo, hi)
    }
}
