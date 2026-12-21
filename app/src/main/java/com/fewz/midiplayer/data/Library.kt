package com.fewz.midiplayer.data

import com.fewz.midi.ControlChange
import com.fewz.midi.Hand
import com.fewz.midi.HandSource
import com.fewz.midi.MidiFormatException
import com.fewz.midi.Note
import com.fewz.midi.SmfReader
import com.fewz.midi.SmfWriter
import com.fewz.midi.Song
import com.fewz.midiplayer.practice.Checkpoints
import java.io.File
import java.io.IOException
import java.util.UUID

/**
 * The song library on disk. [root] is `context.filesDir/library` on the phone; tests pass a temp dir.
 *
 * ```
 * <root>/<song-id>/original.mid      imported bytes, written once, never changed
 * <root>/<song-id>/versions/<name>.mid
 * <root>/<song-id>/song.json         title, import time, hand source, last hand choice, counts,
 *                                    checkpoints per file ("" = original, else the version name)
 * <root>/<song-id>/draft.json        editor autosave
 * ```
 * Stateless: every call reads the disk, so it can be used from any thread (not at the same time
 * on the same song). All failures are [LibraryException] with an Indonesian message.
 */
class Library(private val root: File, private val clock: () -> Long = System::currentTimeMillis) {

    // ---- import ---------------------------------------------------------------------------

    /** Validates [bytes] as a MIDI file with notes and stores it. The title comes from [displayName]. */
    fun import(bytes: ByteArray, displayName: String): SongEntry {
        if (bytes.size > MAX_IMPORT_BYTES) {
            throw LibraryException(LibraryError.TOO_BIG, "File terlalu besar (maks. 5 MB).")
        }
        val song = try {
            SmfReader.read(bytes)
        } catch (e: MidiFormatException) {
            throw LibraryException(LibraryError.NOT_MIDI, "Bukan file MIDI.", e)
        }
        if (song.notes.isEmpty()) throw LibraryException(LibraryError.NO_NOTES, "File tidak berisi not.")

        val id = UUID.randomUUID().toString()
        val dir = File(root, id)
        try {
            File(dir, VERSIONS).mkdirs()
            File(dir, ORIGINAL).writeBytes(bytes)
            val meta = Meta(
                title = titleFrom(displayName),
                importedAt = clock(),
                handSource = song.handSource,
                noteCount = song.notes.size,
                duration = song.notes.maxOf { it.end },
                lastHandChoice = null,
                checkpoints = emptyMap(),
            )
            writeMeta(dir, meta)
        } catch (e: IOException) {
            dir.deleteRecursively()
            throw ioError(e)
        }
        return get(id)!!
    }

    // ---- listing --------------------------------------------------------------------------

    /** All songs, newest import first. Folders that cannot be read are skipped. */
    fun list(): List<SongEntry> =
        (root.listFiles() ?: emptyArray()).filter { it.isDirectory }
            .mapNotNull { entryOf(it) }
            .sortedWith(compareByDescending<SongEntry> { it.importedAt }.thenBy { it.id })

    fun get(id: String): SongEntry? = songDir(id).takeIf { it.isDirectory }?.let { entryOf(it) }

    // ---- reading --------------------------------------------------------------------------

    fun loadOriginal(id: String): Song = readSong(originalFile(id), "File asli tidak ditemukan.")

    fun loadVersion(id: String, name: String): Song =
        readSong(versionFile(id, name), "Versi \"$name\" tidak ditemukan.")

    fun exportOriginal(id: String): ByteArray = readBytes(originalFile(id), "File asli tidak ditemukan.")

    fun exportVersion(id: String, name: String): ByteArray =
        readBytes(versionFile(id, name), "Versi \"$name\" tidak ditemukan.")

    // ---- saving ---------------------------------------------------------------------------

    /**
     * "Save as": a new version [name] (see [validateVersionName]). The original is never touched.
     * @return the stored (trimmed) name
     */
    fun saveAs(id: String, name: String, song: Song): String {
        requireSong(id)
        val clean = validateVersionName(name)
        if (versionNames(id).any { it.equals(clean, ignoreCase = true) }) {
            throw LibraryException(LibraryError.NAME_EXISTS, "Nama \"$clean\" sudah dipakai. Pilih nama lain.")
        }
        writeVersion(id, clean, song)
        return clean
    }

    /** "Save": overwrites the existing version [name]. There is no way to overwrite the original. */
    fun save(id: String, name: String, song: Song) {
        requireSong(id)
        val existing = versionNames(id).firstOrNull { it.equals(name.trim(), ignoreCase = true) }
            ?: throw LibraryException(LibraryError.NOT_FOUND, "Versi \"$name\" tidak ditemukan.")
        writeVersion(id, existing, song)
    }

    /** True when [name] is valid and not yet used by a version of [id]. */
    fun isNameFree(id: String, name: String): Boolean = try {
        val clean = validateVersionName(name)
        versionNames(id).none { it.equals(clean, ignoreCase = true) }
    } catch (_: LibraryException) {
        false
    }

    /** `edit 1`, `edit 2`, ... the first one not used (as MIDITranscriptor's default name). */
    fun defaultVersionName(id: String): String {
        val used = versionNames(id).map { it.lowercase() }.toSet()
        var i = 1
        while ("edit $i" in used) i++
        return "edit $i"
    }

    // ---- deleting -------------------------------------------------------------------------

    fun deleteSong(id: String) {
        val dir = songDir(id)
        if (!dir.isDirectory) throw LibraryException(LibraryError.NOT_FOUND, "File tidak ditemukan. Mungkin sudah dihapus.")
        if (!dir.deleteRecursively()) throw LibraryException(LibraryError.IO, "Gagal menghapus lagu.")
    }

    /** Deletes one version. The original stays; the draft (if any) is separate: the caller decides. */
    fun deleteVersion(id: String, name: String) {
        val f = versionFile(id, name)
        if (!f.isFile) throw LibraryException(LibraryError.NOT_FOUND, "Versi \"$name\" tidak ditemukan.")
        if (!f.delete()) throw LibraryException(LibraryError.IO, "Gagal menghapus versi.")
        try {
            updateMeta(id) { m -> m.copy(checkpoints = m.checkpoints.filterKeys { !it.equals(cpKey(name), ignoreCase = true) }) }
        } catch (_: LibraryException) {
            // the version is gone; stale checkpoints in song.json are harmless
        }
    }

    // ---- song.json ------------------------------------------------------------------------

    /** Remembers the player's hand choice for this song (spec decision 9); null forgets it. */
    fun setLastHandChoice(id: String, choice: String?) = updateMeta(id) { it.copy(lastHandChoice = choice) }

    /** Checkpoints (seconds, sorted) of the original ([version] null) or of a version. */
    fun checkpoints(id: String, version: String?): List<Double> {
        val meta = readMeta(requireSong(id)) ?: return emptyList()
        val key = cpKey(version)
        return meta.checkpoints.entries.firstOrNull { it.key.equals(key, ignoreCase = true) }?.value ?: emptyList()
    }

    /** Replaces the checkpoints of the original ([version] null) or of a version; empty removes them. */
    fun setCheckpoints(id: String, version: String?, list: List<Double>) = updateMeta(id) { m ->
        val key = cpKey(version)
        val rest = m.checkpoints.filterKeys { !it.equals(key, ignoreCase = true) }
        val clean = Checkpoints.sanitize(list)
        m.copy(checkpoints = if (clean.isEmpty()) rest else rest + (key to clean))
    }

    /** "Save as" from the editor: the new version [to] starts with the checkpoints of [from] (null = original). */
    fun copyCheckpoints(id: String, from: String?, to: String) {
        val list = checkpoints(id, from)
        if (list.isNotEmpty()) setCheckpoints(id, to, list)
    }

    private fun cpKey(version: String?) = version?.trim() ?: ""

    private fun updateMeta(id: String, change: (Meta) -> Meta) {
        val dir = requireSong(id)
        val meta = readMeta(dir) ?: throw LibraryException(LibraryError.NOT_FOUND, "File tidak ditemukan. Mungkin sudah dihapus.")
        try {
            writeMeta(dir, change(meta))
        } catch (e: IOException) {
            throw ioError(e)
        }
    }

    // ---- draft ----------------------------------------------------------------------------

    fun saveDraft(id: String, song: Song, baseVersion: String?) {
        val dir = requireSong(id)
        val json = mapOf(
            "format" to 1L,
            "savedAt" to clock(),
            "baseVersion" to baseVersion,
            "notes" to song.notes.map {
                mapOf(
                    "pitch" to it.pitch.toLong(), "start" to it.start, "end" to it.end,
                    "velocity" to it.velocity.toLong(), "hand" to if (it.hand == Hand.RIGHT) "R" else "L",
                )
            },
            "pedal" to song.pedal.map {
                mapOf("time" to it.time, "controller" to it.controller.toLong(), "value" to it.value.toLong())
            },
        )
        try {
            atomicWrite(File(dir, DRAFT), Json.write(json))
        } catch (e: IOException) {
            throw ioError(e)
        }
    }

    /** The draft, or null when there is none or it cannot be read (a corrupt draft is deleted). */
    fun loadDraft(id: String): Draft? {
        val f = File(songDir(id), DRAFT)
        if (!f.isFile) return null
        return try {
            val m = Json.parse(f.readText()) as Map<*, *>
            val notes = (m["notes"] as List<*>).map {
                val n = it as Map<*, *>
                Note(
                    pitch = (n["pitch"] as Number).toInt(), start = (n["start"] as Number).toDouble(),
                    end = (n["end"] as Number).toDouble(), velocity = (n["velocity"] as Number).toInt(),
                    hand = if (n["hand"] == "R") Hand.RIGHT else Hand.LEFT,
                )
            }
            val pedal = (m["pedal"] as List<*>).map {
                val c = it as Map<*, *>
                ControlChange((c["time"] as Number).toDouble(), (c["controller"] as Number).toInt(), (c["value"] as Number).toInt())
            }
            Draft(
                Song(notes.sortedWith(compareBy({ it.start }, { it.pitch })), pedal, HandSource.MANUAL),
                m["baseVersion"] as String?,
                (m["savedAt"] as Number).toLong(),
            )
        } catch (e: Exception) {
            f.delete()
            null
        }
    }

    fun deleteDraft(id: String) {
        File(songDir(id), DRAFT).delete()
    }

    fun hasDraft(id: String): Boolean = File(songDir(id), DRAFT).isFile

    // ---- internals ------------------------------------------------------------------------

    private data class Meta(
        val title: String, val importedAt: Long, val handSource: HandSource,
        val noteCount: Int, val duration: Double, val lastHandChoice: String?,
        val checkpoints: Map<String, List<Double>>,
    )

    private fun songDir(id: String): File {
        // ids are UUIDs made here; refuse anything that could leave the library folder
        require(id.isNotEmpty() && id.none { it == '/' || it == '\\' } && id != "." && id != "..") { "Bad song id" }
        return File(root, id)
    }

    private fun requireSong(id: String): File = songDir(id).also {
        if (!it.isDirectory) throw LibraryException(LibraryError.NOT_FOUND, "File tidak ditemukan. Mungkin sudah dihapus.")
    }

    private fun originalFile(id: String) = File(songDir(id), ORIGINAL)

    private fun versionFile(id: String, name: String): File {
        // an existing file's real name wins over the case the caller typed
        val match = versionNames(id).firstOrNull { it.equals(name.trim(), ignoreCase = true) }
        return File(File(songDir(id), VERSIONS), (match ?: name.trim()).let { n ->
            require(n.none { it == '/' || it == '\\' }) { "Bad version name" }
            "$n.mid"
        })
    }

    private fun versionNames(id: String): List<String> =
        File(songDir(id), VERSIONS).listFiles()?.filter { it.isFile && it.name.endsWith(".mid") }
            ?.map { it.name.removeSuffix(".mid") } ?: emptyList()

    private fun entryOf(dir: File): SongEntry? {
        val meta = readMeta(dir) ?: return null
        if (!File(dir, ORIGINAL).isFile) return null
        val versions = File(dir, VERSIONS).listFiles()?.filter { it.isFile && it.name.endsWith(".mid") }
            ?.map { VersionEntry(it.name.removeSuffix(".mid"), it.lastModified(), it.length()) }
            ?.sortedWith(compareByDescending<VersionEntry> { it.modifiedAt }.thenBy { it.name.lowercase() })
            ?: emptyList()
        return SongEntry(
            dir.name, meta.title, meta.importedAt, meta.handSource, meta.noteCount, meta.duration,
            meta.lastHandChoice, versions, File(dir, DRAFT).isFile,
        )
    }

    private fun readMeta(dir: File): Meta? = try {
        val m = Json.parse(File(dir, META).readText()) as Map<*, *>
        Meta(
            title = m["title"] as String,
            importedAt = (m["importedAt"] as Number).toLong(),
            handSource = HandSource.valueOf(m["handSource"] as String),
            noteCount = (m["noteCount"] as Number).toInt(),
            duration = (m["durationSeconds"] as Number).toDouble(),
            lastHandChoice = m["lastHandChoice"] as String?,
            checkpoints = readCheckpoints(m["checkpoints"]),
        )
    } catch (e: Exception) {
        null
    }

    /** A missing or broken "checkpoints" field is no checkpoints, never a broken song. */
    private fun readCheckpoints(v: Any?): Map<String, List<Double>> {
        val m = v as? Map<*, *> ?: return emptyMap()
        val out = LinkedHashMap<String, List<Double>>()
        for ((k, list) in m) {
            if (k !is String || list !is List<*>) continue
            val clean = Checkpoints.sanitize(list.filterIsInstance<Number>().map { it.toDouble() })
            if (clean.isNotEmpty()) out[k] = clean
        }
        return out
    }

    private fun writeMeta(dir: File, m: Meta) = atomicWrite(
        File(dir, META),
        Json.write(
            mapOf(
                "title" to m.title, "importedAt" to m.importedAt, "handSource" to m.handSource.name,
                "noteCount" to m.noteCount.toLong(), "durationSeconds" to m.duration,
                "lastHandChoice" to m.lastHandChoice,
            ) + (if (m.checkpoints.isEmpty()) emptyMap() else mapOf("checkpoints" to m.checkpoints)),
        ),
    )

    private fun writeVersion(id: String, name: String, song: Song) {
        try {
            val dir = File(songDir(id), VERSIONS).apply { mkdirs() }
            val target = File(dir, "$name.mid")
            val tmp = File(dir, "$name.mid.tmp")
            tmp.writeBytes(SmfWriter.write(song))
            if (target.exists() && !target.delete()) throw IOException("Cannot replace ${target.name}")
            if (!tmp.renameTo(target)) throw IOException("Cannot rename ${tmp.name}")
        } catch (e: IOException) {
            throw ioError(e)
        }
    }

    private fun atomicWrite(target: File, text: String) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeText(text)
        if (target.exists() && !target.delete()) throw IOException("Cannot replace ${target.name}")
        if (!tmp.renameTo(target)) throw IOException("Cannot rename ${tmp.name}")
    }

    private fun readBytes(f: File, missing: String): ByteArray {
        if (!f.isFile) throw LibraryException(LibraryError.NOT_FOUND, missing)
        return try {
            f.readBytes()
        } catch (e: IOException) {
            throw ioError(e)
        }
    }

    private fun readSong(f: File, missing: String): Song = try {
        SmfReader.read(readBytes(f, missing))
    } catch (e: MidiFormatException) {
        throw LibraryException(LibraryError.NOT_MIDI, "Gagal memuat: ${e.message}", e)
    }

    private fun ioError(e: IOException) = LibraryException(LibraryError.IO, "Gagal menyimpan: ${e.message}", e)

    companion object {
        const val MAX_IMPORT_BYTES = 5 * 1024 * 1024
        const val MAX_NAME_LENGTH = 60
        private const val ORIGINAL = "original.mid"
        private const val VERSIONS = "versions"
        private const val META = "song.json"
        private const val DRAFT = "draft.json"
        private val RESERVED = setOf("con", "prn", "aux", "nul") +
            (1..9).map { "com$it" } + (1..9).map { "lpt$it" }

        /** Title from a file name: no folders, no `.mid` / `.midi`, trimmed; "Tanpa judul" if nothing is left. */
        fun titleFrom(displayName: String): String {
            val base = displayName.substringAfterLast('/').substringAfterLast('\\').trim()
            val noExt = if (base.lowercase().let { it.endsWith(".mid") || it.endsWith(".midi") }) base.substringBeforeLast('.') else base
            return noExt.trim().take(100).ifEmpty { "Tanpa judul" }
        }

        /**
         * MIDITranscriptor's rules: trimmed, letters / digits / space / - / _, at most 60 characters.
         * @return the stored name
         */
        fun validateVersionName(raw: String): String {
            val name = raw.trim()
            if (name.isEmpty()) throw LibraryException(LibraryError.NAME_EMPTY, "Nama tidak boleh kosong.")
            if (name.length > MAX_NAME_LENGTH) {
                throw LibraryException(LibraryError.NAME_TOO_LONG, "Maksimal $MAX_NAME_LENGTH karakter.")
            }
            if (!name.all { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }) {
                throw LibraryException(LibraryError.NAME_INVALID, "Hanya huruf, angka, spasi, - dan _.")
            }
            if (name.lowercase() in RESERVED) {
                throw LibraryException(LibraryError.NAME_RESERVED, "Nama ini tidak boleh dipakai.")
            }
            return name
        }
    }
}
