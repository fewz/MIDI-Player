package com.fewz.midiplayer.ui.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.fewz.midi.Hand
import com.fewz.midi.Song
import com.fewz.midiplayer.AppContainer
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.audio.FallbackPlayer
import com.fewz.midiplayer.data.KeyboardRange
import com.fewz.midiplayer.data.LibraryError
import com.fewz.midiplayer.data.LibraryException
import com.fewz.midiplayer.midi.MidiEvent
import com.fewz.midiplayer.practice.Checkpoints
import com.fewz.midiplayer.practice.ClockMath
import com.fewz.midiplayer.practice.FoldResult
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.KeyState
import com.fewz.midiplayer.practice.PracticeEngine
import com.fewz.midiplayer.practice.PracticeFrame
import com.fewz.midiplayer.practice.RangeFold
import com.fewz.midiplayer.practice.Speed
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.roll.SortedNoteSource
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.common.ToastKind
import com.fewz.midiplayer.ui.common.ToastMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface PlayerLoad {
    data object Loading : PlayerLoad
    data class Error(val message: String, val versionMissing: Boolean) : PlayerLoad
    data object Ready : PlayerLoad
}

/** The slow-changing part of the player (the per-frame time and keys are Compose state on the view model). */
data class PlayerState(
    val load: PlayerLoad = PlayerLoad.Loading,
    val title: String = "",
    val version: String? = null,
    val duration: Double = 0.0,
    val noteCount: Int = 0,
    val hands: UserHands = UserHands.BOTH,
    val waitMode: Boolean = false,
    val speedPercent: Int = Speed.DEFAULT,
    val playing: Boolean = false,
    val atEnd: Boolean = false,
    /** False once the phone's MediaPlayer refused a speed change (only matters without a keyboard). */
    val phoneSpeedSupported: Boolean = true,
    /** Checkpoints of this file (seconds, sorted). */
    val checkpoints: List<Double> = emptyList(),
    /** Loop the section from [loopFrom] to the next checkpoint (or the song end). */
    val loop: Boolean = false,
    val loopFrom: Double = 0.0,
) {
    val empty: Boolean get() = load is PlayerLoad.Ready && noteCount == 0
}

/** A key the song waits for, with the hand it belongs to (the "Tekan:" pill). */
data class PendingKey(val pitch: Int, val hand: Hand)

/**
 * Player logic. **Clock:** [onFrame] is called once per display frame (from `withFrameNanos` in the
 * screen). While playing it advances the song time by `dt x speed`; without a keyboard it is pulled
 * towards the MediaPlayer position. Then it feeds the clock to the [PracticeEngine], which says which
 * notes the app must start / stop ([PracticeFrame.autoOn] / `autoOff`, sent to the keyboard) and which
 * keys to light. In wait mode the engine gives back an earlier time, which holds the clock.
 *
 * **Sound:** keyboard connected with output and "Kirim suara" on -> the app's notes go to the keyboard
 * through MIDI. Otherwise the app's notes are written to a temp .mid and played by [FallbackPlayer].
 * In wait mode without a keyboard output the app's hand is silent (the clock stops and starts).
 */
class PlayerViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val container: AppContainer = (app as MidiPlayerApp).container
    private val library = container.library
    private val midi = container.midi
    private val songId: String = checkNotNull(handle["songId"])
    private val version: String? = handle.get<String>("version")?.takeIf { it.isNotEmpty() }

    private val _state = MutableStateFlow(PlayerState(version = version))
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    private val toasts = Channel<ToastMessage>(Channel.UNLIMITED)
    val toastFlow = toasts.receiveAsFlow()

    // ---- per-frame state (read while drawing) ---------------------------------------------
    /** Song time at the hit line. */
    var time by mutableDoubleStateOf(0.0)
        private set

    /** Same as [time] but updated at most every 50 ms: for texts and the seek bar. */
    var uiTime by mutableDoubleStateOf(0.0)
        private set

    /** Lit keys (engine state + keys tapped on the screen). */
    var keys by mutableStateOf<Map<Int, KeyState>>(emptyMap())
        private set

    /** Wall clock (seconds) of the last frame; the flash of a pressed key fades on this clock. */
    var wallNow by mutableDoubleStateOf(0.0)
        private set

    /** Keys the song has been waiting for for over a second; empty otherwise. */
    var waitPill by mutableStateOf<List<PendingKey>>(emptyList())
        private set

    var windowSeconds by mutableDoubleStateOf(RollViewport.DEFAULT_WINDOW_PLAYER)
        private set

    /**
     * Silent lead-in: after a jump to a checkpoint (or a loop restart) the clock starts 2 s early, and
     * notes starting before the checkpoint are hidden, not played and not waited for, until the next
     * manual seek. Minus infinity = off.
     */
    var quietBefore by mutableDoubleStateOf(Double.NEGATIVE_INFINITY)
        private set

    // ---- loaded song ----------------------------------------------------------------------
    /** The notes to draw and practise: a folded copy when a calibrated keyboard is connected. */
    var notes: SortedNoteSource by mutableStateOf(SortedNoteSource(emptyList()))
        private set
    var range: PitchRange by mutableStateOf(PitchRange.EMPTY_SONG)
        private set

    /** The song as in the file, and the practice copy (folded into [appliedRange]). */
    private var original: Song = Song(emptyList())
    private var song: Song = Song(emptyList())

    /** The keyboard range the practice copy was built for; null = the real notes. */
    private var appliedRange: PitchRange? = null
    private var outOfRangeShown = false
    private var engine: PracticeEngine? = null
    private var duration = 0.0

    private val audio = FallbackPlayer(app)
    private var audioRunning = false
    /** Phone sound is on but held at [quietBefore] until the clock reaches it (silent lead-in). */
    private var audioHeld = false
    private var playJob: Job? = null
    private var lastFrameNanos = 0L
    private var graceUntil = 0.0
    private var waitingSince = 0.0
    private var lastUiTime = -1.0
    private var resumeAfterScrub = false
    private var tapped = emptySet<Int>()

    init {
        windowSeconds = container.playerWindows[songId] ?: RollViewport.DEFAULT_WINDOW_PLAYER
        audio.onError = {
            audioRunning = false
            toast(R.string.sound_error, ToastKind.ERROR)
        }
        load()
        viewModelScope.launch {
            midi.input.collect { e ->
                val eng = engine ?: return@collect
                when (e) {
                    is MidiEvent.NoteOn -> {
                        eng.noteOn(e.pitch, nowSeconds())
                        warnOutOfRange(e.pitch)
                    }
                    is MidiEvent.NoteOff -> eng.noteOff(e.pitch, nowSeconds())
                    is MidiEvent.AllNotesOff -> eng.releaseAllKeys()
                }
            }
        }
        // keyboard connected / disconnected / (re)calibrated: rebuild the practice copy
        viewModelScope.launch {
            combine(
                midi.state.map { it.connected?.takeIf { c -> c.hasInput }?.name }.distinctUntilChanged(),
                container.keyboardRanges.entries,
            ) { _, _ -> currentKeyboardRange() }
                .distinctUntilChanged()
                .collect { rebuildForRange() }
        }
        viewModelScope.launch {
            midi.lost.collect {
                val wasPlaying = _state.value.playing
                pause()
                engine?.releaseAllKeys()
                if (_state.value.waitMode) setWaitMode(false)
                toast(if (wasPlaying) R.string.kb_lost_paused else R.string.kb_lost, ToastKind.ERROR)
            }
        }
    }

    private fun nowSeconds() = System.nanoTime() / 1e9

    private fun toast(id: Int, kind: ToastKind = ToastKind.OK, vararg args: Any) {
        toasts.trySend(ToastMessage(getApplication<Application>().getString(id, *args), kind))
    }

    // ---- loading --------------------------------------------------------------------------

    fun load() {
        _state.update { it.copy(load = PlayerLoad.Loading) }
        viewModelScope.launch {
            try {
                val (entry, loaded) = withContext(Dispatchers.IO) {
                    val e = library.get(songId)
                        ?: throw LibraryException(LibraryError.NOT_FOUND, getApplication<Application>().getString(R.string.err_file_missing))
                    e to (if (version == null) library.loadOriginal(songId) else library.loadVersion(songId, version))
                }
                val checkpoints = withContext(Dispatchers.IO) {
                    try { library.checkpoints(songId, version) } catch (_: LibraryException) { emptyList() }
                }
                original = loaded
                val folded = buildPractice(currentKeyboardRange())
                duration = loaded.notes.maxOfOrNull { it.end } ?: 0.0
                val connected = midi.state.value.connected != null
                val remembered = entry.lastHandChoice?.let { c -> UserHands.entries.firstOrNull { it.name == c } }
                val hands = if (connected) remembered ?: UserHands.BOTH else UserHands.NONE
                engine = PracticeEngine(song.notes, hands, waitMode = false)
                time = 0.0; uiTime = 0.0
                quietBefore = Double.NEGATIVE_INFINITY
                _state.update {
                    it.copy(
                        load = PlayerLoad.Ready, title = entry.title, duration = duration,
                        noteCount = loaded.notes.size, hands = hands, waitMode = false, playing = false, atEnd = false,
                        checkpoints = checkpoints, loop = false, loopFrom = 0.0,
                    )
                }
                toastFolded(folded)
            } catch (e: LibraryException) {
                _state.update { it.copy(load = PlayerLoad.Error(e.message ?: "", e.error == LibraryError.NOT_FOUND && version != null)) }
            } catch (e: Exception) {
                val msg = getApplication<Application>().getString(R.string.err_load, e.message ?: e.javaClass.simpleName)
                _state.update { it.copy(load = PlayerLoad.Error(msg, false)) }
            }
        }
    }

    // ---- keyboard range (octave folding) --------------------------------------------------

    /** The calibrated range of the connected keyboard, or null (none, skipped, not calibrated, output only). */
    private fun currentKeyboardRange(): PitchRange? {
        val c = midi.state.value.connected?.takeIf { it.hasInput } ?: return null
        return (container.keyboardRanges.get(c.name) as? KeyboardRange.Calibrated)?.range
    }

    /** Builds [song], [notes] and [range] for [kb] (null = the real notes) from [original]. */
    private fun buildPractice(kb: PitchRange?): FoldResult {
        val folded = if (kb != null) RangeFold.fold(original.notes, kb) else FoldResult(original.notes, 0)
        song = original.copy(notes = folded.notes)
        notes = SortedNoteSource(song.notes)
        range = if (kb != null) RangeFold.rollRange(song.notes, kb) else PitchRange.fit(song.notes)
        appliedRange = kb
        outOfRangeShown = false
        return folded
    }

    /** The keyboard or its range changed: pause, then swap the notes (never under a running clock). */
    private fun rebuildForRange() {
        if (_state.value.load !is PlayerLoad.Ready) return
        val kb = currentKeyboardRange()
        if (kb == appliedRange) return
        pause()
        audio.release()
        val folded = buildPractice(kb)
        val s = _state.value
        engine = PracticeEngine(song.notes, s.hands, s.waitMode).also {
            if (quietBefore > time) it.seek(time, quietBefore) else it.seek(time)
        }
        keys = emptyMap()
        waitPill = emptyList()
        toastFolded(folded)
    }

    private fun toastFolded(folded: FoldResult) {
        val kb = appliedRange ?: return
        if (folded.movedCount > 0) toast(R.string.kb_fold_toast, ToastKind.OK, folded.movedCount, kb.hi - kb.lo + 1)
    }

    /** A key outside the calibrated range: once per load, a hint with a way to recalibrate. */
    private fun warnOutOfRange(pitch: Int) {
        val r = appliedRange ?: return
        if (pitch in r || outOfRangeShown) return
        outOfRangeShown = true
        val app = getApplication<Application>()
        toasts.trySend(
            ToastMessage(
                app.getString(R.string.kb_out_of_range), ToastKind.WARN,
                actionLabel = app.getString(R.string.kb_recalibrate), actionId = ACTION_RECALIBRATE,
            ),
        )
    }

    // ---- the frame loop -------------------------------------------------------------------

    /** Call once per frame with the frame time in nanoseconds. */
    fun onFrame(frameNanos: Long) {
        val eng = engine ?: return
        val dt = if (lastFrameNanos == 0L) 0.0 else ((frameNanos - lastFrameNanos) / 1e9).coerceIn(0.0, 0.1)
        lastFrameNanos = frameNanos
        val now = nowSeconds()
        wallNow = now
        val s = _state.value
        if (s.playing) {
            var t = ClockMath.advance(time, dt, effectiveSpeed(), duration)
            if (audioRunning && audio.isPlaying && now > graceUntil) t = ClockMath.reconcile(t, audio.positionSeconds)
            time = t
            // loop: the end of the section jumps back to its start (with the lead-in)
            if (s.loop && s.checkpoints.isNotEmpty() && Checkpoints.loopReached(s.checkpoints, s.loopFrom, time, duration)) {
                moveClock(Checkpoints.jumpTarget(s.loopFrom), quiet = s.loopFrom)
            }
            // the silent lead-in is over: the phone sound starts at the checkpoint
            if (audioHeld && audioRunning && time >= quietBefore - 1e-6) startHeldAudio()
        }
        val f = eng.update(time)
        if (f.waiting && f.time < time) time = f.time
        send(f)
        keys = merge(f.keys)
        updateWaitPill(f, s.playing, now)
        if (kotlin.math.abs(time - lastUiTime) >= 0.05 || !s.playing) {
            uiTime = time
            lastUiTime = time
        }
        if (s.playing && !f.waiting && time >= duration - 1e-6) finish()
    }

    private fun merge(engineKeys: Map<Int, KeyState>): Map<Int, KeyState> {
        if (tapped.isEmpty()) return engineKeys
        val out = HashMap(engineKeys)
        for (p in tapped) if (p !in out) out[p] = KeyState(KeyKind.USER_PRESSED)
        return out
    }

    private fun updateWaitPill(f: PracticeFrame, playing: Boolean, now: Double) {
        if (!playing || !f.waiting) {
            waitingSince = 0.0
            if (waitPill.isNotEmpty()) waitPill = emptyList()
            return
        }
        if (waitingSince == 0.0) waitingSince = now
        if (now - waitingSince >= 1.0) {
            val missing = f.missing.toSet()
            waitPill = f.pendingChord.filter { it.pitch in missing }.distinctBy { it.pitch }.map { PendingKey(it.pitch, it.hand) }
        }
    }

    private fun send(f: PracticeFrame) {
        if (!midi.state.value.soundToKeyboard) return
        for (n in f.autoOff) midi.noteOff(n.pitch)
        for (n in f.autoOn) midi.noteOn(n.pitch, n.velocity.coerceIn(1, 127))
    }

    private fun effectiveSpeed(): Double {
        val factor = Speed.factor(_state.value.speedPercent)
        return if (audioRunning && !audio.speedSupported) 1.0 else factor
    }

    // ---- transport ------------------------------------------------------------------------

    fun togglePlay() {
        if (_state.value.playing || playJob?.isActive == true) pause() else play()
    }

    fun play() {
        val s = _state.value
        if (s.load !is PlayerLoad.Ready || s.empty || s.playing || playJob?.isActive == true) return
        playJob = viewModelScope.launch {
            if (s.atEnd || time >= duration - 0.01) seekTo(0.0)
            startPlayback()
        }
    }

    private suspend fun startPlayback() {
        val s = _state.value
        val eng = engine ?: return
        val toKeyboard = midi.state.value.soundToKeyboard
        audioRunning = false
        val appNotes = song.notes.filter { !s.hands.plays(it.hand) }
        if (!toKeyboard && !(s.waitMode && eng.canWait) && appNotes.isNotEmpty()) {
            val key = s.hands
            val ok = audio.isLoaded(key) || audio.load(Song(appNotes, song.pedal), key)
            if (ok) {
                if (quietBefore > time + 1e-6) {
                    // silent lead-in: the sound starts when the clock reaches the checkpoint
                    audio.seekTo(quietBefore)
                    audioRunning = true
                    audioHeld = true
                } else {
                    audioHeld = false
                    audioRunning = audio.start(time, audioSpeed())
                    graceUntil = nowSeconds() + 0.4
                    if (!audioRunning) toast(R.string.sound_error, ToastKind.ERROR)
                }
            } else {
                toast(R.string.sound_error, ToastKind.ERROR)
            }
            if (!container.phoneSoundHintShown) {
                container.phoneSoundHintShown = true
                toast(R.string.phone_sound)
            }
        }
        lastFrameNanos = 0L
        _state.update { it.copy(playing = true, atEnd = false, phoneSpeedSupported = audio.speedSupported) }
    }

    private fun audioSpeed(): Float = if (audio.speedSupported) Speed.factor(_state.value.speedPercent).toFloat() else 1f

    private fun startHeldAudio() {
        audioHeld = false
        audioRunning = audio.start(time, audioSpeed())
        graceUntil = nowSeconds() + 0.4
        if (!audioRunning) toast(R.string.sound_error, ToastKind.ERROR)
    }

    fun pause() {
        playJob?.cancel()
        playJob = null
        audioHeld = false
        val wasPlaying = _state.value.playing
        if (audioRunning) {
            audio.pause()
            audioRunning = false
        }
        if (wasPlaying || midi.state.value.connected != null) midi.sendAllNotesOff()
        waitPill = emptyList()
        if (wasPlaying) _state.update { it.copy(playing = false) }
    }

    private fun finish() {
        pause()
        _state.update { it.copy(atEnd = true) }
    }

    /** Jumps to [t] seconds; sounding notes are stopped. With loop on, the section becomes the one [t] is in. */
    fun seekTo(t: Double) {
        moveClock(t)
        val s = _state.value
        if (s.loop) _state.update { it.copy(loopFrom = Checkpoints.sectionStart(s.checkpoints, time)) }
    }

    /**
     * Moves the clock without touching the loop section (the loop itself and checkpoint jumps).
     * [quiet] > [t] starts a silent lead-in up to [quiet]; otherwise any lead-in ends.
     */
    private fun moveClock(t: Double, quiet: Double = Double.NEGATIVE_INFINITY) {
        time = t.coerceIn(0.0, duration)
        uiTime = time
        lastUiTime = time
        quietBefore = if (quiet > time + 1e-6) quiet else Double.NEGATIVE_INFINITY
        if (quietBefore > time) engine?.seek(time, quietBefore) else engine?.seek(time)
        if (audioRunning) {
            if (quietBefore > time) {
                audio.pause()
                audio.seekTo(quietBefore)
                audioHeld = true
            } else if (audioHeld) {
                startHeldAudio()
            } else {
                audio.seekTo(time)
                graceUntil = nowSeconds() + 0.4
            }
        }
        midi.sendAllNotesOff()
        if (_state.value.atEnd && time < duration - 0.01) _state.update { it.copy(atEnd = false) }
    }

    /** A drag on the seek bar or the stage starts: playback pauses and resumes after [scrubEnd]. */
    fun scrubStart() {
        resumeAfterScrub = _state.value.playing
        if (resumeAfterScrub) pause()
    }

    fun scrubTo(t: Double) = seekTo(t)

    fun scrubDrag(dyPixels: Float, pixelsPerSecond: Float) {
        seekTo(ClockMath.scrub(time, dyPixels, pixelsPerSecond, duration, upIsForward = SCRUB_UP_IS_FORWARD))
    }

    fun scrubEnd() {
        if (resumeAfterScrub) {
            resumeAfterScrub = false
            if (time < duration - 0.01) play()
        }
    }

    // ---- checkpoints and loop -------------------------------------------------------------

    /** Adds a checkpoint at the hit line. */
    fun addCheckpoint() {
        val s = _state.value
        if (s.load !is PlayerLoad.Ready || s.empty) return
        when (val r = Checkpoints.add(s.checkpoints, time)) {
            is Checkpoints.AddResult.Added -> {
                setCheckpoints(r.list)
                toast(R.string.cp_added, ToastKind.OK, r.index + 1, Format.time(time))
            }
            Checkpoints.AddResult.TooClose -> toast(R.string.cp_too_close, ToastKind.WARN)
            Checkpoints.AddResult.Full -> toast(R.string.cp_full, ToastKind.WARN, Checkpoints.MAX_COUNT)
        }
    }

    fun removeCheckpoint(index: Int) {
        val list = _state.value.checkpoints
        if (index !in list.indices) return
        setCheckpoints(Checkpoints.remove(list, index))
        toast(R.string.cp_removed)
    }

    fun clearCheckpoints() {
        if (_state.value.checkpoints.isEmpty()) return
        setCheckpoints(emptyList())
        toast(R.string.cp_cleared)
    }

    /** Jumps to checkpoint [index] (minus the lead-in); playing keeps playing, paused stays paused. */
    fun jumpToCheckpoint(index: Int) {
        val s = _state.value
        val t = s.checkpoints.getOrNull(index) ?: return
        if (s.load !is PlayerLoad.Ready) return
        moveClock(Checkpoints.jumpTarget(t), quiet = t)
        if (s.loop) _state.update { it.copy(loopFrom = t) }
    }

    fun setLoop(on: Boolean) {
        val s = _state.value
        val allowed = on && s.checkpoints.isNotEmpty()
        if (allowed == s.loop) return
        val from = Checkpoints.sectionStart(s.checkpoints, time)
        _state.update { it.copy(loop = allowed, loopFrom = from) }
        if (allowed) {
            toast(R.string.loop_on, ToastKind.OK, Format.time(from), Format.time(Checkpoints.sectionEnd(s.checkpoints, from, duration)))
        }
    }

    private fun setCheckpoints(list: List<Double>) {
        _state.update {
            it.copy(
                checkpoints = list,
                loop = it.loop && list.isNotEmpty(),
                loopFrom = Checkpoints.keepSection(list, it.loopFrom, time),
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                library.setCheckpoints(songId, version, list)
            } catch (e: LibraryException) {
                toast(R.string.cp_save_error, ToastKind.ERROR, e.message ?: "")
            }
        }
    }

    // ---- practice settings ----------------------------------------------------------------

    fun setHands(hands: UserHands) {
        val s = _state.value
        if (hands == s.hands) return
        val wait = s.waitMode && hands != UserHands.NONE
        val wasPlaying = s.playing
        if (wasPlaying) pause()
        audio.release()
        engine?.configure(hands, wait, time)
        _state.update { it.copy(hands = hands, waitMode = wait) }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                library.setLastHandChoice(songId, hands.name)
            } catch (_: LibraryException) {
            }
        }
        if (wasPlaying) play()
    }

    /** Wait mode needs a keyboard and a hand the user plays; otherwise it stays off. */
    fun setWaitMode(on: Boolean) {
        val s = _state.value
        val allowed = on && midi.state.value.connected != null && s.hands != UserHands.NONE
        if (allowed == s.waitMode) return
        val wasPlaying = s.playing
        if (wasPlaying) pause()
        engine?.configure(s.hands, allowed, time)
        _state.update { it.copy(waitMode = allowed) }
        if (wasPlaying) play()
    }

    fun setSpeed(percent: Int) {
        val p = percent.coerceIn(Speed.MIN, Speed.MAX)
        _state.update { it.copy(speedPercent = p) }
        if (audioRunning && !audio.setSpeed(Speed.factor(p).toFloat())) {
            _state.update { it.copy(phoneSpeedSupported = audio.speedSupported) }
        }
    }

    fun setWindow(seconds: Double) {
        windowSeconds = seconds.coerceIn(RollViewport.MIN_WINDOW_PLAYER, RollViewport.MAX_WINDOW_PLAYER)
        container.playerWindows[songId] = windowSeconds
    }

    // ---- keys tapped on the screen --------------------------------------------------------

    fun tapKey(pitch: Int) {
        tapped = tapped + pitch
        val toKeyboard = midi.state.value.soundToKeyboard
        if (toKeyboard) midi.noteOn(pitch, 90)
        viewModelScope.launch {
            delay(300)
            if (toKeyboard) midi.noteOff(pitch)
            tapped = tapped - pitch
        }
    }

    override fun onCleared() {
        audio.release()
        if (midi.state.value.connected != null) midi.sendAllNotesOff()
    }

    companion object {
        /** Spec 2.2 / 3.5: "up = forward". Flip if dragging the notes feels backwards on the phone. */
        const val SCRUB_UP_IS_FORWARD = true

        /** Id of the toast action that opens the calibration dialog. */
        const val ACTION_RECALIBRATE = "recalibrate"
    }
}

