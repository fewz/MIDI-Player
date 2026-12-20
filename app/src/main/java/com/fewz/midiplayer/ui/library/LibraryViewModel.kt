package com.fewz.midiplayer.ui.library

import android.app.Application
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.fewz.midiplayer.AppContainer
import com.fewz.midiplayer.MidiPlayerApp
import com.fewz.midiplayer.R
import com.fewz.midiplayer.data.Library
import com.fewz.midiplayer.data.LibraryError
import com.fewz.midiplayer.data.LibraryException
import com.fewz.midiplayer.data.SongEntry
import com.fewz.midiplayer.data.readAtMost
import com.fewz.midiplayer.ui.common.Format
import com.fewz.midiplayer.ui.common.ToastKind
import com.fewz.midiplayer.ui.common.ToastMessage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class LibraryUiState(
    val loading: Boolean = true,
    val songs: List<SongEntry> = emptyList(),
    /** Why the list could not be read (null = fine). */
    val error: String? = null,
    /** File names being imported right now (placeholder cards). */
    val importing: List<String> = emptyList(),
    /** A song just imported: its card gets a primary border for 2 s and the list scrolls to it. */
    val highlightId: String? = null,
)

sealed interface LibraryEvent {
    data class Toast(val message: ToastMessage) : LibraryEvent

    /** Open the Android share sheet for [uri] (a FileProvider URI of a copy in the cache). */
    data class Share(val uri: Uri, val fileName: String) : LibraryEvent
}

/** Library screen logic. All disk and content-resolver work runs on [Dispatchers.IO]. */
class LibraryViewModel(app: Application) : AndroidViewModel(app) {
    private val container: AppContainer = (app as MidiPlayerApp).container
    private val library: Library = container.library

    private val _state = MutableStateFlow(LibraryUiState())
    val state: StateFlow<LibraryUiState> = _state.asStateFlow()

    private val events = Channel<LibraryEvent>(Channel.UNLIMITED)
    val eventFlow = events.receiveAsFlow()

    init {
        refresh()
        // files from "Open with" / share wait in the inbox until this screen exists
        viewModelScope.launch {
            container.importInbox.collect { list ->
                if (list.isNotEmpty()) container.takeImports().forEach { import(it) }
            }
        }
    }

    private fun text(id: Int, vararg args: Any) = getApplication<Application>().getString(id, *args)

    private fun toast(text: String, kind: ToastKind = ToastKind.OK) {
        events.trySend(LibraryEvent.Toast(ToastMessage(text, kind)))
    }

    fun refresh() {
        viewModelScope.launch {
            _state.update { it.copy(loading = it.songs.isEmpty(), error = null) }
            try {
                val list = withContext(Dispatchers.IO) { library.list() }
                _state.update { it.copy(loading = false, songs = list, error = null) }
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: e.javaClass.simpleName) }
            }
        }
    }

    // ---- import ---------------------------------------------------------------------------

    fun import(uri: Uri) {
        viewModelScope.launch {
            val resolver = getApplication<Application>().contentResolver
            val name = withContext(Dispatchers.IO) { displayName(uri) }
            _state.update { it.copy(importing = it.importing + name) }
            try {
                val entry = withContext(Dispatchers.IO) {
                    val bytes = resolver.openInputStream(uri)?.use { it.readAtMost(Library.MAX_IMPORT_BYTES) }
                        ?: throw LibraryException(LibraryError.TOO_BIG, "File terlalu besar (maks. 5 MB).")
                    library.import(bytes, name)
                }
                val list = withContext(Dispatchers.IO) { library.list() }
                _state.update { it.copy(songs = list, loading = false, error = null, highlightId = entry.id) }
                toast(text(R.string.imported, entry.title))
                launch {
                    delay(2000)
                    _state.update { if (it.highlightId == entry.id) it.copy(highlightId = null) else it }
                }
            } catch (e: LibraryException) {
                toast(e.message ?: "", ToastKind.ERROR)
            } catch (e: Exception) {
                toast(text(R.string.err_import, e.message ?: e.javaClass.simpleName), ToastKind.ERROR)
            } finally {
                _state.update { s -> s.copy(importing = s.importing - name) }
            }
        }
    }

    private fun displayName(uri: Uri): String {
        val resolver = getApplication<Application>().contentResolver
        val fromProvider = try {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            }
        } catch (_: Exception) {
            null
        }
        return fromProvider ?: uri.lastPathSegment ?: "lagu.mid"
    }

    // ---- delete ---------------------------------------------------------------------------

    fun deleteSong(id: String) = mutate { library.deleteSong(id) }

    fun deleteVersion(id: String, version: String) = mutate { library.deleteVersion(id, version) }

    private fun mutate(block: () -> Unit) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: LibraryException) {
                toast(e.message ?: "", ToastKind.ERROR)
            }
            try {
                val list = withContext(Dispatchers.IO) { library.list() }
                _state.update { it.copy(songs = list) }
            } catch (_: Exception) {
            }
        }
    }

    // ---- export ---------------------------------------------------------------------------

    /** Copies the file into the cache and asks the UI to open the share sheet. */
    fun share(song: SongEntry, version: String?) {
        viewModelScope.launch {
            try {
                val fileName = Format.exportFileName(song.title, version)
                val ctx = getApplication<Application>()
                val file = withContext(Dispatchers.IO) {
                    val dir = File(ctx.cacheDir, "share").apply { mkdirs() }
                    dir.listFiles()?.forEach { it.delete() }
                    File(dir, fileName).also { it.writeBytes(bytesOf(song.id, version)) }
                }
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.fileprovider", file)
                events.trySend(LibraryEvent.Share(uri, fileName))
            } catch (e: LibraryException) {
                toast(e.message ?: "", ToastKind.ERROR)
            } catch (e: Exception) {
                toast(text(R.string.err_export, e.message ?: e.javaClass.simpleName), ToastKind.ERROR)
            }
        }
    }

    /** Writes the file to [target], the document the user picked in "Simpan ke…". */
    fun saveTo(song: SongEntry, version: String?, target: Uri) {
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    val bytes = bytesOf(song.id, version)
                    val out = getApplication<Application>().contentResolver.openOutputStream(target, "wt")
                        ?: throw java.io.IOException("Tidak bisa membuka file tujuan")
                    out.use { it.write(bytes) }
                }
                toast(text(R.string.exported, Format.exportFileName(song.title, version)))
            } catch (e: LibraryException) {
                toast(e.message ?: "", ToastKind.ERROR)
            } catch (e: Exception) {
                toast(text(R.string.err_export, e.message ?: e.javaClass.simpleName), ToastKind.ERROR)
            }
        }
    }

    private fun bytesOf(id: String, version: String?): ByteArray =
        if (version == null) library.exportOriginal(id) else library.exportVersion(id, version)
}
