package com.fewz.midiplayer.roll

/**
 * Static geometry of a falling-notes view in pixels: the stage size, the key layout and the split into
 * the falling area (top) and the keyboard (bottom). Does not depend on time, so a gesture handler can
 * keep it between frames.
 */
class RollLayout(
    val width: Float,
    val height: Float,
    val keys: KeyLayout,
    val keyboardHeight: Float,
) {
    /** Height of the falling area = y of the hit line. */
    val fallHeight: Float get() = height - keyboardHeight
    val range: PitchRange get() = keys.range

    /** True when [y] is on the keyboard (below the hit line). */
    fun isOnKeyboard(y: Float) = y >= fallHeight

    /** The key a touch at ([x], [y]) is on. On the keyboard the black keys only cover the top 62 %. */
    fun keyAt(x: Float, y: Float): Int? {
        val blackZone = if (isOnKeyboard(y)) y - fallHeight < keyboardHeight * KeyLayout.BLACK_HEIGHT else true
        return keys.pitchAt(x, blackZone)
    }

    companion object {
        /**
         * @param minKeyboard / [maxKeyboard] in px (56 dp / 110 dp on the phone)
         */
        fun create(width: Float, height: Float, range: PitchRange, minKeyboard: Float, maxKeyboard: Float): RollLayout {
            val probe = KeyLayout(range, width)
            val kb = KeyLayout.keyboardHeight(probe.whiteWidth, height, minKeyboard, maxKeyboard)
            return RollLayout(width, height, probe, kb)
        }
    }
}

/**
 * [RollLayout] plus the time: [time] is the song time at the hit line, [windowSeconds] how many seconds
 * of future are visible above it. Notes fall: a later note is higher up.
 */
class RollViewport(val layout: RollLayout, val time: Double, val windowSeconds: Double) {
    val pixelsPerSecond: Float = (layout.fallHeight / windowSeconds).toFloat()

    /** First and last time visible in the falling area. */
    val fromTime: Double get() = time
    val toTime: Double get() = time + windowSeconds

    fun yOfTime(t: Double): Float = layout.fallHeight - ((t - time) * pixelsPerSecond).toFloat()

    fun timeOfY(y: Float): Double = time + (layout.fallHeight - y) / pixelsPerSecond

    companion object {
        const val MIN_WINDOW_PLAYER = 1.0
        const val MAX_WINDOW_PLAYER = 10.0
        const val DEFAULT_WINDOW_PLAYER = 3.0
        const val MIN_WINDOW_EDITOR = 1.0
        const val MAX_WINDOW_EDITOR = 30.0
        const val DEFAULT_WINDOW_EDITOR = 5.0
    }
}

/** A note as the renderer sees it. [id] is 0 for the player; the editor passes its note id (selection). */
class RollNote(val id: Long, val pitch: Int, val start: Double, val end: Double, val hand: com.fewz.midi.Hand)

/** Where the renderer gets the notes of the visible time window from. The editor wraps its state. */
fun interface RollNoteSource {
    /** Calls [block] for every note that overlaps `from..to` (start < to and end > from). */
    fun forEachInWindow(from: Double, to: Double, block: (RollNote) -> Unit)
}

/** Sorted-by-start notes with a binary search for the first one that can still be visible. */
class SortedNoteSource(notes: List<com.fewz.midi.Note>) : RollNoteSource {
    private val sorted = notes.sortedBy { it.start }
    private val maxDuration = sorted.maxOfOrNull { it.end - it.start } ?: 0.0

    override fun forEachInWindow(from: Double, to: Double, block: (RollNote) -> Unit) {
        var i = firstCandidate(from)
        while (i < sorted.size) {
            val n = sorted[i++]
            if (n.start >= to) break
            if (n.end > from) block(RollNote(0, n.pitch, n.start, n.end, n.hand))
        }
    }

    private fun firstCandidate(from: Double): Int {
        val t = from - maxDuration
        var lo = 0
        var hi = sorted.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (sorted[mid].start < t) lo = mid + 1 else hi = mid
        }
        return lo
    }
}
