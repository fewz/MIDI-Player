package com.fewz.midiplayer.editor

import com.fewz.midi.ControlChange
import com.fewz.midi.Hand
import com.fewz.midi.HandSource
import com.fewz.midi.Note
import com.fewz.midi.Song
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** A note being edited. [id] is stable across edits (selection refers to it); times in seconds. */
data class EditorNote(
    val id: Long,
    val pitch: Int,
    val start: Double,
    val end: Double,
    val velocity: Int,
    val hand: Hand,
) {
    val duration: Double get() = end - start
    fun toNote() = Note(pitch, start, end, velocity, hand)
}

/** Copied notes; [base] is the earliest start, so a paste keeps the relative spacing. */
data class Clipboard(val notes: List<EditorNote>, val base: Double)

/** The notes (and the selection) at the moment a gesture began; used to compute and to cancel. */
data class GestureBase(val notes: List<EditorNote>, val selection: Set<Long>)

object EditorRules {
    const val MIN_PITCH = 21 // A0
    const val MAX_PITCH = 108 // C8
    const val MIN_LENGTH = 0.02 // seconds
    const val MAX_UNDO = 200
    const val NEW_NOTE_LENGTH = 0.25
    const val DEFAULT_VELOCITY = 80

    /** A new note is right-hand when its pitch is above G4 (as MIDITranscriptor's editor). */
    const val RIGHT_HAND_ABOVE = 67

    /** Repeated nudges with the same key within this time are one undo step. */
    const val NUDGE_MERGE_MS = 800L
}

/**
 * The editing model of the note editor: notes, selection, clipboard, undo/redo. **Immutable**:
 * every action returns a new [EditorState], so the UI can hold it in a `MutableStateFlow` /
 * Compose state and just assign the result (`state = state.deleteSelected()`).
 * Behaviour is ported from MIDITranscriptor's `frontend/editor.js`.
 *
 * Rules: times are rounded to ms after a 10 ms step; a note is at least 20 ms long; start >= 0;
 * pitch 21..108; undo keeps up to 200 snapshots; one finished gesture is one undo step.
 *
 * ### Gestures
 * A drag (move / resize) is `beginGesture()`, then many calls of [moveSelection] / [resizeEnd] /
 * [resizeStart] with the **total** delta since the start of the drag (the notes are recomputed
 * from the snapshot every time, so nothing accumulates), then [commitGesture] (one undo step, none
 * if nothing changed) or [cancelGesture] (a second finger landed: everything returns). Outside a
 * gesture the same methods act at once and make their own undo step (used by buttons).
 * Selection changes made during a gesture are not undone by [cancelGesture] except for the notes.
 */
data class EditorState(
    /** Sorted by start, then pitch, then id. */
    val notes: List<EditorNote>,
    val pedal: List<ControlChange> = emptyList(),
    val selection: Set<Long> = emptySet(),
    val clipboard: Clipboard? = null,
    val handSource: HandSource = HandSource.MANUAL,
    private val undoStack: List<List<EditorNote>> = emptyList(),
    private val redoStack: List<List<EditorNote>> = emptyList(),
    val gesture: GestureBase? = null,
    private val savedNotes: List<Note> = notes.map { it.toNote() },
    private val nextId: Long = (notes.maxOfOrNull { it.id } ?: 0L) + 1,
    private val nudgeKey: String? = null,
    private val nudgeAt: Long = 0,
) {
    // ---- queries --------------------------------------------------------------------------

    val canUndo: Boolean get() = gesture == null && undoStack.isNotEmpty()
    val canRedo: Boolean get() = gesture == null && redoStack.isNotEmpty()
    val canPaste: Boolean get() = clipboard != null
    val selectionCount: Int get() = selection.size
    val selectedNotes: List<EditorNote> get() = notes.filter { it.id in selection }

    /** True when the notes differ from the last saved / opened state (undoing back to it is clean again). */
    val isDirty: Boolean
        get() {
            if (notes.size != savedNotes.size) return true
            // the order of both lists is (start, pitch), so a position-wise comparison is exact
            for (i in notes.indices) if (notes[i].toNote() != savedNotes[i]) return true
            return false
        }

    private val maxDuration: Double by lazy { notes.maxOfOrNull { it.duration } ?: 0.0 }

    /** End of the last note (0 when empty). */
    val songEnd: Double get() = notes.maxOfOrNull { it.end } ?: 0.0

    fun toSong() = Song(notes.map { it.toNote() }, pedal, handSource)

    /** The state after a successful save: not dirty any more. Undo history stays. */
    fun markSaved(): EditorState = copy(savedNotes = notes.map { it.toNote() })

    // ---- selection ------------------------------------------------------------------------

    /** Tap on a note with multi-select off: it becomes the only selected note. */
    fun select(id: Long): EditorState = if (notes.any { it.id == id }) copy(selection = setOf(id)) else this

    /** Tap on a note with multi-select on: add / remove it. */
    fun toggle(id: Long): EditorState {
        if (notes.none { it.id == id }) return this
        return copy(selection = if (id in selection) selection - id else selection + id)
    }

    fun selectAll(): EditorState = copy(selection = notes.mapTo(HashSet()) { it.id })

    fun clearSelection(): EditorState = if (selection.isEmpty()) this else copy(selection = emptySet())

    /**
     * Box selection (call on every move of the finger; it is live). Selects every note that touches
     * the rectangle: time range [t0]..[t1] (any order) and pitch range [p0]..[p1] (any order; a note
     * at pitch p fills p-0.5..p+0.5, so fractional key positions work). The result is [keep] plus
     * the hits; pass the selection at the start of the box (or empty) as [keep].
     */
    fun boxSelect(t0: Double, t1: Double, p0: Double, p1: Double, keep: Set<Long> = emptySet()): EditorState {
        val from = min(t0, t1)
        val to = max(t0, t1)
        val lo = min(p0, p1)
        val hi = max(p0, p1)
        val hits = notesInWindow(from, to).filter { it.pitch + 0.5 > lo && it.pitch - 0.5 < hi }
        return copy(selection = keep + hits.map { it.id })
    }

    // ---- editing actions ------------------------------------------------------------------

    fun deleteSelected(): EditorState {
        if (selection.isEmpty()) return this
        return commit(notes.filter { it.id !in selection }, clearSel = true)
    }

    /** Swaps right and left for the selected notes. */
    fun switchHand(): EditorState {
        if (selection.isEmpty()) return this
        return commit(notes.map { if (it.id in selection) it.copy(hand = it.hand.other()) else it })
    }

    fun copySelected(): EditorState {
        val s = selectedNotes
        if (s.isEmpty()) return this
        return copy(clipboard = Clipboard(s, s.minOf { it.start }))
    }

    /** Copy and delete as one undo step. */
    fun cutSelected(): EditorState = copySelected().deleteSelected()

    /**
     * Pastes at [playhead] (rounded to 10 ms): the earliest copied note lands there, the others keep
     * their distance, pitch and hand. The pasted notes become the selection. No clipboard: nothing.
     */
    fun paste(playhead: Double): EditorState {
        val clip = clipboard ?: return this
        val at = r2(max(0.0, playhead))
        var id = nextId
        val made = clip.notes.map {
            it.copy(id = id++, start = r3(at + it.start - clip.base), end = r3(at + it.end - clip.base))
        }
        return commit(notes + made, selection = made.mapTo(HashSet()) { it.id }, nextId = id)
    }

    /**
     * New note at [time] (rounded to 10 ms, >= 0) and [pitch] (clamped to 21..108): 250 ms long,
     * velocity = median of the song (80 when empty), hand right above G4 else left. It becomes the
     * only selected note.
     */
    fun addNote(time: Double, pitch: Int): EditorState {
        val p = pitch.coerceIn(EditorRules.MIN_PITCH, EditorRules.MAX_PITCH)
        val vs = notes.map { it.velocity }.sorted()
        val start = max(0.0, r2(time))
        val n = EditorNote(
            id = nextId, pitch = p, start = start, end = r3(start + EditorRules.NEW_NOTE_LENGTH),
            velocity = if (vs.isEmpty()) EditorRules.DEFAULT_VELOCITY else vs[vs.size shr 1],
            hand = if (p > EditorRules.RIGHT_HAND_ABOVE) Hand.RIGHT else Hand.LEFT,
        )
        return commit(notes + n, selection = setOf(n.id), nextId = nextId + 1)
    }

    /**
     * Moves the selection by [semitones] and [seconds] (seconds rounded to 10 ms). All notes stop
     * together at 0 s and at A0 / C8, so the spacing and the chord shapes survive.
     * In a gesture: the total delta since [beginGesture].
     */
    fun moveSelection(semitones: Int, seconds: Double): EditorState {
        val base = gesture?.notes ?: notes
        val s = base.filter { it.id in selection }
        if (s.isEmpty()) return this
        val dp = semitones.coerceIn(EditorRules.MIN_PITCH - s.minOf { it.pitch }, EditorRules.MAX_PITCH - s.maxOf { it.pitch })
        val dt = max(r2(seconds), -s.minOf { it.start })
        return apply(base) { n ->
            if (n.id in selection) n.copy(pitch = n.pitch + dp, start = r3(max(0.0, n.start + dt)), end = r3(n.end + dt)) else n
        }
    }

    /** Changes the end of every selected note by [seconds] (rounded to 10 ms); min length 20 ms. */
    fun resizeEnd(seconds: Double): EditorState {
        val base = gesture?.notes ?: notes
        if (selection.isEmpty()) return this
        val dt = r2(seconds)
        return apply(base) { n ->
            if (n.id in selection) n.copy(end = r3(max(n.start + EditorRules.MIN_LENGTH, n.end + dt))) else n
        }
    }

    /** Changes the start of every selected note by [seconds] (rounded to 10 ms); start >= 0, min length 20 ms. */
    fun resizeStart(seconds: Double): EditorState {
        val base = gesture?.notes ?: notes
        if (selection.isEmpty()) return this
        val dt = r2(seconds)
        return apply(base) { n ->
            if (n.id in selection) {
                n.copy(start = r3((n.start + dt).coerceIn(0.0, max(0.0, n.end - EditorRules.MIN_LENGTH))))
            } else n
        }
    }

    /**
     * Button nudge: like [moveSelection] but, as the web editor, a pitch change that would leave
     * 21..108 does nothing at all. Repeated nudges with the same [mergeKey] within 800 ms of [nowMs]
     * are one undo step (holding a button does not fill the history).
     */
    fun nudge(semitones: Int, seconds: Double, mergeKey: String? = null, nowMs: Long = 0): EditorState {
        val s = selectedNotes
        if (s.isEmpty()) return this
        if (s.any { it.pitch + semitones < EditorRules.MIN_PITCH || it.pitch + semitones > EditorRules.MAX_PITCH }) return this
        val dt = max(seconds, -s.minOf { it.start })
        val next = notes.map { n ->
            if (n.id in selection) n.copy(pitch = n.pitch + semitones, start = r3(n.start + dt), end = r3(n.end + dt)) else n
        }
        val merge = mergeKey != null && mergeKey == nudgeKey && nowMs - nudgeAt < EditorRules.NUDGE_MERGE_MS && undoStack.isNotEmpty()
        return commit(next, merge = merge).copy(nudgeKey = mergeKey, nudgeAt = nowMs)
    }

    // ---- gestures -------------------------------------------------------------------------

    fun beginGesture(): EditorState {
        val s = if (gesture != null) commitGesture() else this
        return s.copy(gesture = GestureBase(s.notes, s.selection))
    }

    /** Ends the drag: one undo step if the notes changed, none otherwise. */
    fun commitGesture(): EditorState {
        val g = gesture ?: return this
        if (g.notes == notes) return copy(gesture = null)
        return copy(
            undoStack = (undoStack + listOf(g.notes)).takeLast(EditorRules.MAX_UNDO),
            redoStack = emptyList(), gesture = null, nudgeKey = null,
        )
    }

    /** Aborts the drag: the notes and the selection return to where they were; no undo step. */
    fun cancelGesture(): EditorState {
        val g = gesture ?: return this
        return copy(notes = g.notes, selection = g.selection, gesture = null)
    }

    // ---- undo / redo ----------------------------------------------------------------------

    fun undo(): EditorState {
        if (!canUndo) return this
        return copy(
            notes = undoStack.last(), undoStack = undoStack.dropLast(1), redoStack = redoStack + listOf(notes),
            nudgeKey = null,
        ).pruned()
    }

    fun redo(): EditorState {
        if (!canRedo) return this
        return copy(
            notes = redoStack.last(), redoStack = redoStack.dropLast(1), undoStack = undoStack + listOf(notes),
            nudgeKey = null,
        ).pruned()
    }

    // ---- queries for drawing and hit testing ---------------------------------------------

    /**
     * Notes that overlap the time window [from]..[to] (start < to and end > from), in start order.
     * Binary search on the sorted starts; cost ~ log n + visible notes (+ the longest note's reach).
     */
    fun notesInWindow(from: Double, to: Double): List<EditorNote> {
        if (notes.isEmpty() || to <= from) return emptyList()
        val first = lowerBound(from - maxDuration)
        val out = ArrayList<EditorNote>()
        for (i in first until notes.size) {
            val n = notes[i]
            if (n.start >= to) break
            if (n.end > from) out += n
        }
        return out
    }

    /**
     * Which note a touch at ([time], [pitch]) hits. [pitch] is a key position (a note at pitch p fills
     * p-0.5..p+0.5, so 60.3 is still inside C4). A note that contains the point wins; otherwise the
     * nearest note within [timeTolerance] seconds and [pitchTolerance] semitones (the UI converts
     * 8 dp / 12 dp). Ties: selected notes, then black-key notes, then the nearest.
     */
    fun noteAt(time: Double, pitch: Double, timeTolerance: Double = 0.0, pitchTolerance: Double = 0.0): EditorNote? {
        var best: EditorNote? = null
        var bestKey: DoubleArray? = null
        for (n in notesInWindow(time - timeTolerance, time + timeTolerance + 1e-9)) {
            val dt = max(0.0, max(n.start - time, time - n.end))
            val dp = max(0.0, abs(pitch - n.pitch) - 0.5)
            if (dt > timeTolerance || dp > pitchTolerance) continue
            val contains = dt == 0.0 && dp == 0.0
            val dist = dt * 1000.0 + dp // time is in seconds, pitch in semitones: only a tie-break
            val sel = if (n.id in selection) 0.0 else 1.0
            val black = if (isBlack(n.pitch)) 0.0 else 1.0
            val key = if (contains) doubleArrayOf(0.0, sel, black, dist) else doubleArrayOf(1.0, dist, sel, black)
            if (bestKey == null || compare(key, bestKey) < 0) {
                best = n; bestKey = key
            }
        }
        return best
    }

    // ---- internals ------------------------------------------------------------------------

    private fun lowerBound(t: Double): Int {
        var lo = 0
        var hi = notes.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (notes[mid].start < t) lo = mid + 1 else hi = mid
        }
        return lo
    }

    /** Applies [f] to the [base] notes: inside a gesture it only replaces the notes, else it is one step. */
    private fun apply(base: List<EditorNote>, f: (EditorNote) -> EditorNote): EditorState {
        val next = sorted(base.map(f))
        if (gesture != null) return copy(notes = next)
        return if (next == notes) this else commit(next)
    }

    private fun commit(
        next: List<EditorNote>,
        selection: Set<Long> = this.selection,
        clearSel: Boolean = false,
        nextId: Long = this.nextId,
        merge: Boolean = false,
    ): EditorState {
        val undo = if (merge) undoStack else (undoStack + listOf(notes)).takeLast(EditorRules.MAX_UNDO)
        return copy(
            notes = sorted(next), selection = if (clearSel) emptySet() else selection, nextId = nextId,
            undoStack = undo, redoStack = emptyList(), nudgeKey = null,
        ).pruned()
    }

    private fun pruned(): EditorState {
        val ids = notes.mapTo(HashSet()) { it.id }
        val keep = selection.filterTo(HashSet()) { it in ids }
        return if (keep.size == selection.size) this else copy(selection = keep)
    }

    companion object {
        /** Opens [song] for editing. [saved] is what counts as "not changed" (default: [song] itself). */
        fun open(song: Song, saved: Song = song): EditorState {
            val notes = sorted(song.notes.mapIndexed { i, n -> EditorNote(i + 1L, n.pitch, n.start, n.end, n.velocity, n.hand) })
            return EditorState(
                notes = notes, pedal = song.pedal, handSource = song.handSource,
                savedNotes = saved.notes.sortedWith(compareBy({ it.start }, { it.pitch })),
            )
        }

        private fun sorted(l: List<EditorNote>) = l.sortedWith(compareBy({ it.start }, { it.pitch }, { it.id }))
        private fun isBlack(pitch: Int) = pitch % 12 in BLACK
        private val BLACK = setOf(1, 3, 6, 8, 10)
        private fun compare(a: DoubleArray, b: DoubleArray): Int {
            for (i in a.indices) if (a[i] != b[i]) return a[i].compareTo(b[i])
            return 0
        }
        private fun r2(x: Double) = Math.round(x * 100) / 100.0
        private fun r3(x: Double) = Math.round(x * 1000) / 1000.0
        private fun Hand.other() = if (this == Hand.RIGHT) Hand.LEFT else Hand.RIGHT
    }
}
