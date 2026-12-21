package com.fewz.midiplayer.practice

import com.fewz.midi.Hand
import com.fewz.midi.Note

/** Which hand(s) the user plays on the keyboard. [NONE] is "Dengarkan": the app plays everything. */
enum class UserHands {
    RIGHT, LEFT, BOTH, NONE;

    fun plays(hand: Hand): Boolean = when (this) {
        RIGHT -> hand == Hand.RIGHT
        LEFT -> hand == Hand.LEFT
        BOTH -> true
        NONE -> false
    }
}

/** How a key is drawn; the first match of the spec's colour table. */
enum class KeyKind {
    /** Nothing. (Idle keys are not in [PracticeFrame.keys].) */
    IDLE,

    /** A note the app plays itself is sounding. */
    APP_PLAYING,

    /** The user holds it and nothing is expected there (violet). */
    USER_PRESSED,

    /** The user's hand should play it (now, or the chord the song waits for) and it is not held. */
    EXPECTED,

    /** Expected and held: correct. */
    EXPECTED_HELD,

    /** Wait mode, song stopped, and the user holds a key that is not expected (red). */
    WRONG,
}

/**
 * @property hand hand of the expected / app-played note (null for USER_PRESSED and WRONG)
 * @property pressedAt song time of the last press of this key (for the 250 ms flash), if held
 */
data class KeyState(val kind: KeyKind, val hand: Hand? = null, val pressedAt: Double? = null)

/**
 * What the caller (the player screen) must do after [PracticeEngine.update].
 *
 * @property time the song time to use now. In wait mode this is less than the time asked for while
 *   the song waits: set the clock back to it so the notes stay on the hit line.
 * @property waiting wait mode and the song is stopped at a chord the user has not played yet
 * @property pendingChord the notes the song waits for (empty when not waiting)
 * @property missing pitches of [pendingChord] not held yet ("Tekan: E4 · G4")
 * @property autoOn notes the app must start now (send note-on)
 * @property autoOff notes the app must stop now (send note-off); also after a seek or a change of hands
 * @property keys state of every key that is not idle, by pitch
 */
class PracticeFrame(
    val time: Double,
    val waiting: Boolean,
    val pendingChord: List<Note>,
    val missing: List<Int>,
    val autoOn: List<Note>,
    val autoOff: List<Note>,
    val keys: Map<Int, KeyState>,
)

/**
 * Practice logic, driven by the caller's clock; no threads, no Android. Typical loop (every frame):
 * ```
 * engine.noteOn(pitch, songTime)            // from the MIDI input, any time before update
 * val f = engine.update(clock.time)
 * clock.time = f.time                       // holds the clock while waiting
 * f.autoOn / f.autoOff -> send to the keyboard (or the sound output)
 * draw f.keys
 * ```
 * Call [seek] when the user scrubs or restarts (do not rely on `update` for big forward jumps: it would
 * start every note it skips over). [update] with a time before the previous one counts as a seek.
 *
 * - The hand(s) the user plays come from [userHands]; the app plays the rest.
 * - Wait mode ([waitMode], needs [userHands] != NONE): a chord is the user's notes that start within
 *   [CHORD_WINDOW] (50 ms) of the first one. When the clock reaches a chord, it holds until every
 *   key of the chord is down. Keys held before the clock arrives count; a key that was already
 *   held for the previous chord must be released and pressed again (repeated notes).
 * - Wrong keys cost nothing: no penalty, only the red key while the song waits.
 */
class PracticeEngine(
    allNotes: List<Note>,
    userHands: UserHands,
    waitMode: Boolean = false,
) {
    private val notes = allNotes.sortedWith(compareBy({ it.start }, { it.pitch }))

    var userHands: UserHands = userHands
        private set
    var waitMode: Boolean = waitMode
        private set

    private var userNotes = emptyList<Note>()
    private var chords = emptyList<List<Note>>()
    private var autoNotes = emptyList<Note>()
    private var userMaxDur = 0.0

    private var lastTime = 0.0
    private var autoNext = 0
    private var chordNext = 0
    private val sounding = ArrayList<Note>() // auto notes started, not ended
    private val held = HashSet<Int>()
    private val consumed = HashSet<Int>()
    private val pressedAt = HashMap<Int, Double>()
    private val pendingOffs = ArrayList<Note>()

    /** Notes starting before this are ignored (not played, waited for or lit): a silent lead-in. */
    private var quietBefore = Double.NEGATIVE_INFINITY

    init {
        rebuild()
        seekInternal(0.0)
    }

    /** Whether wait mode can hold the song at all (it needs a hand to wait for). */
    val canWait: Boolean get() = userHands != UserHands.NONE

    /** Changes the hands / wait mode at song time [atTime]. Sounding app notes are stopped (in the next frame's autoOff). */
    fun configure(userHands: UserHands, waitMode: Boolean, atTime: Double = lastTime) {
        this.userHands = userHands
        this.waitMode = waitMode
        rebuild()
        seekInternal(atTime)
    }

    /** Jumps to [time]. Notes sounding are stopped in the next frame's autoOff; nothing in between is played. */
    fun seek(time: Double) {
        quietBefore = Double.NEGATIVE_INFINITY
        seekInternal(time)
    }

    /**
     * Jumps to [time] before a checkpoint [quietBefore]: the time up to the checkpoint is a silent
     * lead-in, notes starting before it are ignored until the next [seek].
     */
    fun seek(time: Double, quietBefore: Double) {
        this.quietBefore = quietBefore
        seekInternal(time)
    }

    /** A key went down at song time [songTime]. */
    fun noteOn(pitch: Int, songTime: Double) {
        held += pitch
        consumed -= pitch // a new press (even without a release) counts again
        pressedAt[pitch] = songTime
    }

    /** A key was released (also for note-on with velocity 0). */
    fun noteOff(pitch: Int, @Suppress("UNUSED_PARAMETER") songTime: Double) {
        held -= pitch
        consumed -= pitch
    }

    /** All keys up (keyboard disconnected). */
    fun releaseAllKeys() {
        held.clear(); consumed.clear()
    }

    fun update(songTime: Double): PracticeFrame {
        if (songTime < lastTime - 1e-9) seekInternal(songTime)
        var t = songTime
        var waiting = false
        var pending = emptyList<Note>()

        if (waitMode && canWait) {
            while (chordNext < chords.size && chords[chordNext][0].start <= t + EPS) {
                val chord = chords[chordNext]
                val pitches = chord.map { it.pitch }.toSet()
                if (pitches.all { it in held && it !in consumed }) {
                    consumed += pitches
                    chordNext++
                } else {
                    waiting = true
                    pending = chord
                    t = minOf(t, chord[0].start)
                    break
                }
            }
        }

        val autoOff = ArrayList<Note>(pendingOffs)
        pendingOffs.clear()
        val autoOn = ArrayList<Note>()
        // ends first so a repeated note is released before it is struck again
        val it = sounding.iterator()
        while (it.hasNext()) {
            val n = it.next()
            if (n.end <= t + EPS) { autoOff += n; it.remove() }
        }
        while (autoNext < autoNotes.size && autoNotes[autoNext].start <= t + EPS) {
            val n = autoNotes[autoNext++]
            autoOn += n
            if (n.end > t + EPS) sounding += n else autoOff += n
        }
        lastTime = t

        return PracticeFrame(
            time = t, waiting = waiting, pendingChord = pending,
            missing = pending.map { it.pitch }.distinct().filter { it !in held || it in consumed },
            autoOn = autoOn, autoOff = autoOff,
            keys = keyStates(t, waiting, pending),
        )
    }

    // ---- internals ------------------------------------------------------------------------

    private fun rebuild() {
        userNotes = notes.filter { userHands.plays(it.hand) }
        autoNotes = notes.filter { !userHands.plays(it.hand) }
        userMaxDur = userNotes.maxOfOrNull { it.end - it.start } ?: 0.0
        val list = ArrayList<List<Note>>()
        var i = 0
        while (i < userNotes.size) {
            val first = userNotes[i]
            var j = i + 1
            while (j < userNotes.size && userNotes[j].start <= first.start + CHORD_WINDOW + EPS) j++
            list += userNotes.subList(i, j).toList()
            i = j
        }
        chords = list
    }

    private fun seekInternal(time: Double) {
        pendingOffs += sounding
        sounding.clear()
        lastTime = time
        val from = maxOf(time, quietBefore)
        autoNext = autoNotes.indexOfFirst { it.start >= from - EPS }.let { if (it < 0) autoNotes.size else it }
        chordNext = chords.indexOfFirst { it[0].start >= from - EPS }.let { if (it < 0) chords.size else it }
        consumed.clear()
    }

    private fun keyStates(t: Double, waiting: Boolean, pending: List<Note>): Map<Int, KeyState> {
        val expected = HashMap<Int, Hand>()
        var lo = 0
        var hi = userNotes.size
        while (lo < hi) { // first note that could still be sounding: start >= t - longest note
            val mid = (lo + hi) ushr 1
            if (userNotes[mid].start < t - userMaxDur - EPS) lo = mid + 1 else hi = mid
        }
        for (i in lo until userNotes.size) {
            val n = userNotes[i]
            if (n.start > t + EPS) break
            if (n.end > t + EPS && n.start >= quietBefore - EPS) expected[n.pitch] = n.hand
        }
        for (n in pending) expected[n.pitch] = n.hand
        val out = HashMap<Int, KeyState>()
        for (n in sounding) out[n.pitch] = KeyState(KeyKind.APP_PLAYING, n.hand)
        for (p in held) out[p] = KeyState(KeyKind.USER_PRESSED, null, pressedAt[p])
        for ((p, hand) in expected) {
            val down = p in held && p !in consumed
            out[p] = KeyState(if (down) KeyKind.EXPECTED_HELD else KeyKind.EXPECTED, hand, if (down) pressedAt[p] else null)
        }
        if (waitMode && waiting) {
            for (p in held) if (p !in expected) out[p] = KeyState(KeyKind.WRONG, null, pressedAt[p])
        }
        return out
    }

    companion object {
        /** Notes of the user's hand(s) starting within this many seconds of the first are one chord. */
        const val CHORD_WINDOW = 0.05
        private const val EPS = 1e-6
    }
}
