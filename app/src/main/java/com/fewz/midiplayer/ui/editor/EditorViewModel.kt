package com.fewz.midiplayer.ui.editor

import android.app.Application
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.fewz.midi.Hand
import com.fewz.midiplayer.AppContainer
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.audio.FallbackPlayer
import com.fewz.midiplayer.data.Draft
import com.fewz.midiplayer.data.LibraryError
import com.fewz.midiplayer.data.LibraryException
import com.fewz.midiplayer.editor.EditorRange
import com.fewz.midiplayer.editor.EditorState
import com.fewz.midiplayer.editor.ScrollMath
import com.fewz.midiplayer.editor.VersionNameRules
import com.fewz.midiplayer.practice.ClockMath
import com.fewz.midiplayer.practice.KeyKind
import com.fewz.midiplayer.practice.PracticeEngine
import com.fewz.midiplayer.practice.UserHands
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.RollViewport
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

sealed interface EditorLoad {
    data object Loading : EditorLoad
    data class Error(val message: String, val versionMissing: Boolean) : EditorLoad
    data object Ready : EditorLoad
}

/** The slow-changing part of the editor screen (the notes are in [EditorViewModel.editor]). */
data class EditorUi(
    val load: EditorLoad = EditorLoad.Loading,
    val title: String = "",
    /** The version being edited; null = the original (Save then means Save as). */
    val file: String? = null,
    val multiSelect: Boolean = false,
    val playing: Boolean = false,
    val saving: Boolean = false,
    /** A draft of an earlier session waits for the user's answer. */
    val draftPrompt: Boolean = false,
    /** Names of the versions that exist (for the Save-as name check). */
    val versionNames: Set<String> = emptySet(),
    /** The next free `edit N`. */
    val defaultName: String = "edit 1",
)

/** A lit key: the hand colour, or null for a key the user pressed (violet). */
data class KeyLit(val hand: Hand?)

/** New / pasted notes flash once; [stamp] changes for every flash. */
data class Flash(val ids: Set<Long>, val stamp: Long)

/**
 * Editor logic around the immutable [EditorState]: loading (original, version, draft), every action,
 * the playhead and window, the keyboard range, playback, saving and the autosave draft.
 *
 * Editing is refused while playing or saving (spec decision 4). Every finished edit calls [finishEdit]:
 * the keyboard range may grow and the draft is written ~2 s later.
 */
class EditorViewModel(app: Application, handle: SavedStateHandle) : AndroidViewModel(app) {
    private val container: AppContainer = (app as MidiPlayerApp).container
    private val library = container.library
    private val midi = container.midi
    val songId: String = checkNotNull(handle["songId"])
    private val openVersion: String? = handle.get<String>("version")?.takeIf { it.isNotEmpty() }

    private val _editor = MutableStateFlow(EditorState(emptyList()))
    val editor: StateFlow<EditorState> = _editor.asStateFlow()

    private val _ui = MutableStateFlow(EditorUi(file = openVersion))
    val ui: StateFlow<EditorUi> = _ui.asStateFlow()

    private val toasts = Channel<ToastMessage>(Channel.UNLIMITED)
    val toastFlow = toasts.receiveAsFlow()

    // ---- per-frame state (read while drawing) ---------------------------------------------
    /** Song time at the hit line = the playhead. */
    var time by mutableDoubleStateOf(0.0)
        private set
    var windowSeconds by mutableDoubleStateOf(RollViewport.DEFAULT_WINDOW_EDITOR)
        private set

    /** Keys shown: fitted on open, then only growing (spec 2.3). */
    var range by mutableStateOf(PitchRange.EMPTY_SONG)
        private set

    /** Lit keys: notes sounding in the editor's playback and keys tapped on the screen. */
    var keys by mutableStateOf<Map<Int, KeyLit>>(emptyMap())
        private set
    var flash by mutableStateOf<Flash?>(null)
        private set

    val isPlaying: Boolean get() = _ui.value.playing
    val canEdit: Boolean get() = _ui.value.let { it.load is EditorLoad.Ready && !it.playing && !it.saving && !it.draftPrompt }

    private var fullKeyboard = false
    private var pendingDraft: Draft? = null
    private var flashStamp = 0L

    // ---- playback ---------------------------------------------------------------------------
    private val audio = FallbackPlayer(app)
    private var audioRunning = false
    private var engine: PracticeEngine? = null
    private var playJob: Job? = null
    private var lastFrameNanos = 0L
    private var graceUntil = 0.0
    private var engineKeys = emptyMap<Int, KeyLit>()
    private var tapped = emptySet<Int>()

    // ---- draft ------------------------------------------------------------------------------
    private var draftJob: Job? = null
    private var draftEnabled = true
    private val draftLock = Any()

    init {
        audio.onError = {
            audioRunning = false
            toast(R.string.sound_error, ToastKind.ERROR)
        }
        load()
        viewModelScope.launch {
            midi.lost.collect {
                val wasPlaying = isPlaying
                pause()
                toast(if (wasPlaying) R.string.kb_lost_paused else R.string.kb_lost, ToastKind.ERROR)
            }
        }
    }

    private fun text(id: Int, vararg args: Any): String = getApplication<Application>().getString(id, *args)

    private fun toast(id: Int, kind: ToastKind = ToastKind.OK, vararg args: Any) {
        toasts.trySend(ToastMessage(text(id, *args), kind))
    }

    private fun nowSeconds() = System.nanoTime() / 1e9

    // ---- loading --------------------------------------------------------------------------

    private class Loaded(val title: String, val versions: Set<String>, val default: String, val song: com.fewz.midi.Song, val draft: Draft?)

    fun load() {
        _ui.update { it.copy(load = EditorLoad.Loading) }
        viewModelScope.launch {
            try {
                val loaded = withContext(Dispatchers.IO) {
                    val entry = library.get(songId) ?: throw LibraryException(LibraryError.NOT_FOUND, text(R.string.err_file_missing))
                    val song = if (openVersion == null) library.loadOriginal(songId) else library.loadVersion(songId, openVersion)
                    Loaded(
                        entry.title, entry.versions.map { it.name }.toSet(), library.defaultVersionName(songId), song,
                        library.loadDraft(songId),
                    )
                }
                var draft = loaded.draft
                if (draft != null && !EditorState.open(draft.song, saved = loaded.song).isDirty) {
                    withContext(Dispatchers.IO) { library.deleteDraft(songId) } // nothing to recover
                    draft = null
                }
                val state = EditorState.open(loaded.song)
                _editor.value = state
                range = initialRange(state)
                time = 0.0
                pendingDraft = draft
                _ui.update {
                    it.copy(
                        load = EditorLoad.Ready, title = loaded.title, versionNames = loaded.versions,
                        defaultName = loaded.default, draftPrompt = draft != null,
                    )
                }
            } catch (e: LibraryException) {
                _ui.update { it.copy(load = EditorLoad.Error(e.message ?: "", e.error == LibraryError.NOT_FOUND && openVersion != null)) }
            } catch (e: Exception) {
                _ui.update { it.copy(load = EditorLoad.Error(text(R.string.err_load, e.message ?: e.javaClass.simpleName), false)) }
            }
        }
    }

    private fun initialRange(s: EditorState): PitchRange =
        EditorRange.initial(s.notes.minOfOrNull { it.pitch }, s.notes.maxOfOrNull { it.pitch }, fullKeyboard)

    /** Screens >= 1200 dp wide show all 88 keys. Called once by the screen. */
    fun setFullKeyboard(full: Boolean) {
        if (full == fullKeyboard) return
        fullKeyboard = full
        range = if (full) PitchRange.FULL else initialRange(_editor.value)
    }

    // ---- draft prompt -----------------------------------------------------------------------

    /** "Lanjutkan": the notes of the draft, marked as unsaved changes of the file the draft came from. */
    fun continueDraft() {
        val d = pendingDraft ?: return
        pendingDraft = null
        viewModelScope.launch {
            val (base, name) = withContext(Dispatchers.IO) {
                val known = d.baseVersion?.let { b -> _ui.value.versionNames.firstOrNull { it.equals(b, ignoreCase = true) } }
                try {
                    (if (known == null) library.loadOriginal(songId) else library.loadVersion(songId, known)) to known
                } catch (_: LibraryException) {
                    library.loadOriginal(songId) to null
                }
            }
            val state = EditorState.open(d.song, saved = base)
            _editor.value = state
            range = initialRange(state)
            _ui.update { it.copy(file = name, draftPrompt = false) }
            scheduleDraft()
        }
    }

    /** "Buang": delete the draft and edit the file as it is. */
    fun discardDraft() {
        pendingDraft = null
        _ui.update { it.copy(draftPrompt = false) }
        viewModelScope.launch(Dispatchers.IO) { removeDraft() }
    }

    // ---- selection (no undo step) -----------------------------------------------------------

    fun toggleMultiSelect() = _ui.update { it.copy(multiSelect = !it.multiSelect) }

    fun tapNote(id: Long) {
        val multi = _ui.value.multiSelect
        _editor.update { if (multi) it.toggle(id) else it.select(id) }
    }

    fun clearSelection() = _editor.update { it.clearSelection() }

    fun selectAll() {
        if (!canEdit) return
        _editor.update { it.selectAll() }
    }

    fun setSelection(ids: Set<Long>) = _editor.update { it.copy(selection = ids) }

    fun boxSelect(t0: Double, t1: Double, p0: Double, p1: Double, keep: Set<Long>) =
        _editor.update { it.boxSelect(t0, t1, p0, p1, keep) }

    // ---- actions (one undo step each) -------------------------------------------------------

    private inline fun edit(grabFlash: Boolean = false, crossinline f: (EditorState) -> EditorState) {
        if (!canEdit) return
        val before = _editor.value
        _editor.update { f(it) }
        if (grabFlash && _editor.value.notes !== before.notes) flash = Flash(_editor.value.selection, ++flashStamp)
        finishEdit()
    }

    fun deleteSelected() = edit { it.deleteSelected() }
    fun cut() = edit { it.cutSelected() }
    fun switchHand() = edit { it.switchHand() }
    fun undo() = edit { it.undo() }
    fun redo() = edit { it.redo() }
    fun paste() = edit(grabFlash = true) { it.paste(time) }

    fun copy() {
        if (!canEdit) return
        _editor.update { it.copySelected() }
    }

    fun addNote(atTime: Double, pitch: Int) = edit(grabFlash = true) { it.addNote(atTime, pitch) }

    /**
     * A nudge button press: [semitones] and [seconds]. Presses of the same button within 800 ms are one
     * undo step. Does nothing when no note would change (at 0 s or A0 / C8).
     */
    fun nudge(semitones: Int, seconds: Double) {
        if (!canEdit) return
        val before = _editor.value
        val after = before.nudge(semitones, seconds, "n:$semitones:$seconds", SystemClock.uptimeMillis())
        if (after.notes == before.notes) return
        _editor.value = after
        finishEdit()
    }

    // ---- gestures ---------------------------------------------------------------------------

    fun beginGesture() {
        if (canEdit) _editor.update { it.beginGesture() }
    }

    fun moveSelection(semitones: Int, seconds: Double) = _editor.update { it.moveSelection(semitones, seconds) }
    fun resizeEnd(seconds: Double) = _editor.update { it.resizeEnd(seconds) }
    fun resizeStart(seconds: Double) = _editor.update { it.resizeStart(seconds) }

    fun commitGesture() {
        _editor.update { it.commitGesture() }
        finishEdit()
    }

    fun cancelGesture() = _editor.update { it.cancelGesture() }

    // ---- after an edit: range and draft -----------------------------------------------------

    private fun finishEdit() {
        val notes = _editor.value.notes
        range = EditorRange.grow(range, notes.minOfOrNull { it.pitch }, notes.maxOfOrNull { it.pitch })
        scheduleDraft()
    }

    // ---- playhead and window ----------------------------------------------------------------

    /** Moves the playhead by [seconds]; false when it did not move (at a limit). */
    fun scrollTime(seconds: Double): Boolean {
        val t = ScrollMath.clampTime(time + seconds, _editor.value.songEnd)
        if (t == time) return false
        time = t
        return true
    }

    fun scrollBy(dyPx: Float, pixelsPerSecond: Float) {
        scrollTime(ScrollMath.timeDelta(dyPx, pixelsPerSecond))
    }

    fun zoomBy(zoom: Float) {
        windowSeconds = ClockMath.zoomWindow(windowSeconds, zoom, RollViewport.MIN_WINDOW_EDITOR, RollViewport.MAX_WINDOW_EDITOR)
    }

    // ---- keys tapped on the screen ----------------------------------------------------------

    fun tapKey(pitch: Int) {
        tapped = tapped + pitch
        publishKeys()
        val toKeyboard = midi.state.value.soundToKeyboard
        if (toKeyboard) midi.noteOn(pitch, 90)
        viewModelScope.launch {
            delay(300)
            if (toKeyboard) midi.noteOff(pitch)
            tapped = tapped - pitch
            publishKeys()
        }
    }

    private fun publishKeys() {
        if (tapped.isEmpty()) {
            keys = engineKeys
            return
        }
        val out = HashMap(engineKeys)
        for (p in tapped) if (p !in out) out[p] = KeyLit(null)
        keys = out
    }

    // ---- playback ---------------------------------------------------------------------------

    fun togglePlay() {
        if (isPlaying || playJob?.isActive == true) pause() else play()
    }

    /** Plays the notes as they are now (not the saved file) from the playhead. */
    fun play() {
        val s = _ui.value
        val state = _editor.value
        if (s.load !is EditorLoad.Ready || s.playing || s.saving || s.draftPrompt || state.notes.isEmpty() || playJob?.isActive == true) return
        val end = state.songEnd
        if (time >= end - 0.01) time = 0.0
        val song = state.toSong()
        val eng = PracticeEngine(song.notes, UserHands.NONE, waitMode = false)
        eng.seek(time)
        engine = eng
        val toKeyboard = midi.state.value.soundToKeyboard
        playJob = viewModelScope.launch {
            audioRunning = false
            if (!toKeyboard) {
                audio.release()
                if (audio.load(song, Any())) {
                    audioRunning = audio.start(time, 1f)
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
            _ui.update { it.copy(playing = true) }
        }
    }

    fun pause() {
        playJob?.cancel()
        playJob = null
        val was = _ui.value.playing
        if (audioRunning) {
            audio.pause()
            audioRunning = false
        }
        if (was || midi.state.value.connected != null) midi.sendAllNotesOff()
        engine = null
        engineKeys = emptyMap()
        publishKeys()
        if (was) _ui.update { it.copy(playing = false) }
    }

    /** Once per display frame while the screen is visible. */
    fun onFrame(frameNanos: Long) {
        val eng = engine ?: return
        if (!_ui.value.playing) return
        val dt = if (lastFrameNanos == 0L) 0.0 else ((frameNanos - lastFrameNanos) / 1e9).coerceIn(0.0, 0.1)
        lastFrameNanos = frameNanos
        val end = _editor.value.songEnd
        var t = ClockMath.advance(time, dt, 1.0, end)
        if (audioRunning && audio.isPlaying && nowSeconds() > graceUntil) t = ClockMath.reconcile(t, audio.positionSeconds)
        time = t
        val f = eng.update(t)
        if (midi.state.value.soundToKeyboard) {
            for (n in f.autoOff) midi.noteOff(n.pitch)
            for (n in f.autoOn) midi.noteOn(n.pitch, n.velocity.coerceIn(1, 127))
        }
        engineKeys = f.keys.filterValues { it.kind == KeyKind.APP_PLAYING }.mapValues { KeyLit(it.value.hand) }
        publishKeys()
        if (t >= end - 1e-6) pause()
    }

    // ---- saving -----------------------------------------------------------------------------

    /** The notes to write: a gesture in progress counts as not happened. */
    private fun snapshot(): EditorState = _editor.value.let { if (it.gesture != null) it.cancelGesture() else it }

    /** "Save as": [onResult] gets null on success or the Indonesian error text. */
    fun saveAs(name: String, onResult: (String?) -> Unit) {
        if (_ui.value.saving) return
        pause()
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val song = snapshot().toSong()
            val base = _ui.value.file
            try {
                val stored = withContext(Dispatchers.IO) {
                    library.saveAs(songId, name, song).also {
                        removeDraft()
                        // the new version starts with the checkpoints of the file it was made from
                        try { library.copyCheckpoints(songId, base, it) } catch (_: LibraryException) {}
                    }
                }
                _editor.update { it.markSaved() }
                _ui.update {
                    val names = it.versionNames + stored
                    it.copy(saving = false, file = stored, versionNames = names, defaultName = VersionNameRules.nextDefault(names))
                }
                toast(R.string.saved_as, ToastKind.OK, stored)
                onResult(null)
            } catch (e: LibraryException) {
                _ui.update { it.copy(saving = false) }
                onResult(e.message ?: text(R.string.err_save, ""))
            } catch (e: Exception) {
                _ui.update { it.copy(saving = false) }
                onResult(text(R.string.err_save, e.message ?: e.javaClass.simpleName))
            }
        }
    }

    /** "Save" on a version: overwrites it. [onResult] gets null on success or the error text (also toasted). */
    fun saveOverwrite(onResult: (String?) -> Unit) {
        val file = _ui.value.file ?: return onResult(text(R.string.err_save, ""))
        if (_ui.value.saving) return
        pause()
        _ui.update { it.copy(saving = true) }
        viewModelScope.launch {
            val song = snapshot().toSong()
            try {
                withContext(Dispatchers.IO) {
                    library.save(songId, file, song)
                    removeDraft()
                }
                _editor.update { it.markSaved() }
                _ui.update { it.copy(saving = false) }
                toast(R.string.version_saved, ToastKind.OK, file)
                onResult(null)
            } catch (e: Exception) {
                _ui.update { it.copy(saving = false) }
                val msg = (e as? LibraryException)?.message ?: text(R.string.err_save, e.message ?: e.javaClass.simpleName)
                toast(msg, ToastKind.ERROR)
                onResult(msg)
            }
        }
    }

    private fun toast(message: String, kind: ToastKind) {
        toasts.trySend(ToastMessage(message, kind))
    }

    // ---- draft ------------------------------------------------------------------------------

    private fun scheduleDraft() {
        if (!draftEnabled) return
        draftJob?.cancel()
        draftJob = viewModelScope.launch {
            delay(DRAFT_DEBOUNCE_MS)
            withContext(Dispatchers.IO) { writeDraft() }
        }
    }

    /** Writes the draft when there are unsaved changes, removes it when there are none. */
    private fun writeDraft() = synchronized(draftLock) {
        if (!draftEnabled || pendingDraft != null || _ui.value.load !is EditorLoad.Ready) return@synchronized
        val st = snapshot()
        try {
            if (st.isDirty) library.saveDraft(songId, st.toSong(), _ui.value.file) else library.deleteDraft(songId)
        } catch (_: LibraryException) {
            // an autosave that fails is not worth interrupting the user
        }
    }

    private fun removeDraft() = synchronized(draftLock) {
        draftJob?.cancel()
        library.deleteDraft(songId)
    }

    /** The screen stops (home button, another app): pause and write the draft now. */
    fun onStop() {
        pause()
        draftJob?.cancel()
        if (_ui.value.load is EditorLoad.Ready) writeDraft()
    }

    /** The user leaves without saving ("Buang"): no draft may come back afterwards. */
    fun discardAndStopDrafting() {
        draftEnabled = false
        draftJob?.cancel()
        viewModelScope.launch(Dispatchers.IO) { removeDraft() }
    }

    /** Leaving a clean editor: a stale draft (if any) goes. */
    fun leaveClean() {
        if (_ui.value.load is EditorLoad.Ready && pendingDraft == null) discardAndStopDrafting()
    }

    override fun onCleared() {
        audio.release()
        if (midi.state.value.connected != null) midi.sendAllNotesOff()
    }

    companion object {
        const val DRAFT_DEBOUNCE_MS = 2000L
    }
}
