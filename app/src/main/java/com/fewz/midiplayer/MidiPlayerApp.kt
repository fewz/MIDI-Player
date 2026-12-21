package com.fewz.midiplayer

import android.app.Application
import android.content.Context
import android.net.Uri
import com.fewz.midiplayer.data.KeyboardRanges
import com.fewz.midiplayer.data.Library
import com.fewz.midiplayer.midi.MidiController
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import java.io.File

/** Things that live as long as the process: the library, the keyboard connection, files waiting to be imported. */
class AppContainer(app: Application) {
    val library = Library(File(app.filesDir, "library"))
    val midi = MidiController(app)

    /** The calibrated key range per keyboard (by name). */
    val keyboardRanges = KeyboardRanges(app.getSharedPreferences("keyboards", Context.MODE_PRIVATE))

    /** Files from "Open with" / share; the Library screen takes them and imports them. */
    val importInbox = MutableStateFlow<List<Uri>>(emptyList())

    /** Visible seconds of the player per song, kept while the process lives (spec 2.2). */
    val playerWindows = HashMap<String, Double>()

    /** The "Suara dari HP" hint is shown once per session. */
    var phoneSoundHintShown = false

    fun offerImport(uri: Uri) = importInbox.update { it + uri }

    /** Removes and returns everything waiting. */
    fun takeImports(): List<Uri> {
        var taken = emptyList<Uri>()
        importInbox.update { taken = it; emptyList() }
        return taken
    }
}

class MidiPlayerApp : Application() {
    val container by lazy { AppContainer(this) }
}
