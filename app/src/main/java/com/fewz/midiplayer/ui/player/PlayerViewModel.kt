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
import com.fewz.midiplayer.data.LibraryError
import com.fewz.midiplayer.data.LibraryException
import com.fewz.midiplayer.midi.MidiEvent
import com.fewz.midiplayer.practice.ClockMath
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.KeyState
import com.fewz.midiplayer.practice.PracticeEngine
import com.fewz.midiplayer.practice.PracticeFrame
import com.fewz.midiplayer.practice.Speed
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.RollViewport
import com.fewz.midiplayer.roll.SortedNoteSource
import com.fewz.midiplayer.ui.common.ToastKind
import com.fewz.midiplayer.ui.common.ToastMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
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

    // ---- loaded song ----------------------------------------------------------------------
    var notes: SortedNoteSource = SortedNoteSource(emptyList())
        private set
    var range: PitchRange = PitchRange.EMPTY_SONG
        private set
    private var song: Song = Song(emptyList())
    private var engine: PracticeEngine? = null
    private var duration = 0.0

    private val audio = FallbackPlayer(app)
    private var audioRunning = false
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
                    is MidiEvent.NoteOn -> eng.noteOn(e.pitch, nowSeconds())
                    is MidiEvent.NoteOff -> eng.noteOff(e.pitch, nowSeconds())
                    is MidiEvent.AllNotesOff -> eng.releaseAllKeys()
                }
            }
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
                song = loaded
                notes = SortedNoteSource(loaded.notes)
                range = PitchRange.fit(loaded.notes)
                duration = loaded.notes.maxOfOrNull { it.end } ?: 0.0
                val connected = midi.state.value.connected != null
                val remembered = entry.lastHandChoice?.let { c -> UserHands.entries.firstOrNull { it.name == c } }
                val hands = if (connected) remembered ?: UserHands.BOTH else UserHands.NONE
                engine = PracticeEngine(loaded.notes, hands, waitMode = false)
                time = 0.0; uiTime = 0.0
                _state.update {
                    it.copy(
                        load = PlayerLoad.Ready, title = entry.title, duration = duration,
                        noteCount = loaded.notes.size, hands = hands, waitMode = false, playing = false, atEnd = false,
                    )
                }
            } catch (e: LibraryException) {
                _state.update { it.copy(load = PlayerLoad.Error(e.message ?: "", e.error == LibraryError.NOT_FOUND && version != null)) }
            } catch (e: Exception) {
                val msg = getApplication<Application>().getString(R.string.err_load, e.message ?: e.javaClass.simpleName)
                _state.update { it.copy(load = PlayerLoad.Error(msg, false)) }
            }
        }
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
                val speed = if (audio.speedSupported) Speed.factor(s.speedPercent).toFloat() else 1f
                audioRunning = audio.start(time, speed)
                graceUntil = nowSeconds() + 0.4
                if (!audioRunning) toast(R.string.sound_error, ToastKind.ERROR)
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

    fun pause() {
        playJob?.cancel()
        playJob = null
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

    /** Jumps to [t] seconds; sounding notes are stopped. */
    fun seekTo(t: Double) {
        time = t.coerceIn(0.0, duration)
        uiTime = time
        lastUiTime = time
        engine?.seek(time)
        if (audioRunning) {
            audio.seekTo(time)
            graceUntil = nowSeconds() + 0.4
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
    }
}

