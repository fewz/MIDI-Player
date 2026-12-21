package com.fewz.midiplayer.data

import com.fewz.midi.ControlChange
import com.fewz.midi.Hand
import com.fewz.midi.HandSource
import com.fewz.midi.Song
import com.fewz.midiplayer.midiBytes
import com.fewz.midiplayer.note
import com.fewz.midiplayer.songOf
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class LibraryTest {
    @get:Rule val tmp = TemporaryFolder()
    private lateinit var root: File
    private var now = 1_000L
    private lateinit var lib: Library

    private val bytes = midiBytes(note(60, 0.0, 0.5), note(48, 0.5, 1.0, Hand.LEFT))

    @Before fun setUp() {
        root = File(tmp.root, "library")
        lib = Library(root) { now }
    }

    private fun fail(error: LibraryError, block: () -> Unit): LibraryException {
        val e = assertThrows(LibraryException::class.java) { block() }
        assertEquals(error, e.error)
        return e
    }

    // ---- import ----

    @Test fun importStoresOriginalByteForByte() {
        val e = lib.import(bytes, "Fur Elise.mid")
        assertEquals("Fur Elise", e.title)
        assertEquals(1_000L, e.importedAt)
        assertEquals(2, e.noteCount)
        assertEquals(1.0, e.durationSeconds, 0.01)
        assertEquals(HandSource.TRACK_NAMES, e.handSource)
        assertArrayEquals(bytes, File(root, "${e.id}/original.mid").readBytes())
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
        assertEquals(2, lib.loadOriginal(e.id).notes.size)
    }

    @Test fun importRejectsNonMidiWithIndonesianMessage() {
        assertEquals("Bukan file MIDI.", fail(LibraryError.NOT_MIDI) { lib.import("hello".toByteArray(), "a.mid") }.message)
        fail(LibraryError.NOT_MIDI) { lib.import(ByteArray(0), "a.mid") }
        assertTrue(lib.list().isEmpty())
    }

    @Test fun importRejectsFileWithoutNotes() {
        val e = fail(LibraryError.NO_NOTES) { lib.import(midiBytes(), "empty.mid") }
        assertEquals("File tidak berisi not.", e.message)
        assertTrue(lib.list().isEmpty())
    }

    @Test fun importRejectsOver5Mb() {
        val e = fail(LibraryError.TOO_BIG) { lib.import(ByteArray(5 * 1024 * 1024 + 1), "big.mid") }
        assertEquals("File terlalu besar (maks. 5 MB).", e.message)
    }

    @Test fun titleFromFileName() {
        assertEquals("Song", Library.titleFrom("Song.MID"))
        assertEquals("Song", Library.titleFrom("Song.midi"))
        assertEquals("My.song", Library.titleFrom("My.song.mid"))
        assertEquals("No ext", Library.titleFrom("No ext"))
        assertEquals("x", Library.titleFrom("C:\\dir\\x.mid"))
        assertEquals("x", Library.titleFrom("/a/b/x.mid"))
        assertEquals("Tanpa judul", Library.titleFrom("  .mid"))
    }

    // ---- list ----

    @Test fun listIsNewestFirstWithVersions() {
        now = 1; val a = lib.import(bytes, "a.mid")
        now = 3; val c = lib.import(bytes, "c.mid")
        now = 2; val b = lib.import(bytes, "b.mid")
        assertEquals(listOf(c.id, b.id, a.id), lib.list().map { it.id })
        lib.saveAs(a.id, "edit 1", songOf(note(60, 0.0, 1.0)))
        val e = lib.get(a.id)!!
        assertEquals(listOf("edit 1"), e.versions.map { it.name })
        assertTrue(e.versions[0].sizeBytes > 0)
        assertNull(lib.get("nope"))
    }

    @Test fun listSkipsBrokenFolders() {
        lib.import(bytes, "a.mid")
        File(root, "junk").mkdirs()
        File(root, "junk/song.json").writeText("{ not json")
        assertEquals(1, lib.list().size)
    }

    // ---- versions ----

    @Test fun saveAsWritesVersionAndNeverTouchesOriginal() {
        val e = lib.import(bytes, "a.mid")
        val edited = Song(listOf(note(72, 1.0, 2.0), note(40, 0.0, 0.5, Hand.LEFT)), listOf(ControlChange(0.5, 64, 127)))
        assertEquals("edit 1", lib.saveAs(e.id, "  edit 1 ", edited))
        assertArrayEquals(bytes, File(root, "${e.id}/original.mid").readBytes())
        val back = lib.loadVersion(e.id, "edit 1")
        assertEquals(setOf(72, 40), back.notes.map { it.pitch }.toSet())
        assertEquals(1, back.pedal.size)
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
    }

    @Test fun existingVersionNameIsRefusedCaseInsensitive() {
        val e = lib.import(bytes, "a.mid")
        lib.saveAs(e.id, "Take 1", songOf(note(60, 0.0, 1.0)))
        val err = fail(LibraryError.NAME_EXISTS) { lib.saveAs(e.id, "take 1", songOf(note(61, 0.0, 1.0))) }
        assertEquals("Nama \"take 1\" sudah dipakai. Pilih nama lain.", err.message)
        // the first version is unchanged
        assertEquals(60, lib.loadVersion(e.id, "Take 1").notes.single().pitch)
        assertFalse(lib.isNameFree(e.id, "TAKE 1"))
        assertTrue(lib.isNameFree(e.id, "Take 2"))
    }

    @Test fun nameRules() {
        val e = lib.import(bytes, "a.mid")
        val s = songOf(note(60, 0.0, 1.0))
        assertEquals("Nama tidak boleh kosong.", fail(LibraryError.NAME_EMPTY) { lib.saveAs(e.id, "   ", s) }.message)
        assertEquals("Maksimal 60 karakter.", fail(LibraryError.NAME_TOO_LONG) { lib.saveAs(e.id, "x".repeat(61), s) }.message)
        assertEquals("Hanya huruf, angka, spasi, - dan _.", fail(LibraryError.NAME_INVALID) { lib.saveAs(e.id, "a/b", s) }.message)
        fail(LibraryError.NAME_INVALID) { lib.saveAs(e.id, "a.b", s) }
        fail(LibraryError.NAME_INVALID) { lib.saveAs(e.id, "..", s) }
        fail(LibraryError.NAME_RESERVED) { lib.saveAs(e.id, "CON", s) }
        assertEquals("x".repeat(60), lib.saveAs(e.id, "x".repeat(60), s))
        assertEquals("Lagu ku-1_b", lib.saveAs(e.id, "Lagu ku-1_b", s))
        assertEquals("Évé 2", lib.saveAs(e.id, "Évé 2", s))
        assertEquals(3, lib.get(e.id)!!.versions.size)
    }

    @Test fun saveOverwritesVersionButNotOriginal() {
        val e = lib.import(bytes, "a.mid")
        lib.saveAs(e.id, "v", songOf(note(60, 0.0, 1.0)))
        lib.save(e.id, "v", songOf(note(65, 0.0, 1.0), note(66, 1.0, 2.0)))
        assertEquals(2, lib.loadVersion(e.id, "v").notes.size)
        assertEquals(1, lib.get(e.id)!!.versions.size)
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
        // there is no way to save over the original or a missing version
        fail(LibraryError.NOT_FOUND) { lib.save(e.id, "original", songOf(note(1, 0.0, 1.0))) }
        fail(LibraryError.NOT_FOUND) { lib.save(e.id, "nope", songOf(note(1, 0.0, 1.0))) }
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
    }

    @Test fun defaultVersionNameSkipsUsed() {
        val e = lib.import(bytes, "a.mid")
        assertEquals("edit 1", lib.defaultVersionName(e.id))
        lib.saveAs(e.id, "edit 1", songOf(note(60, 0.0, 1.0)))
        lib.saveAs(e.id, "Edit 2", songOf(note(60, 0.0, 1.0)))
        assertEquals("edit 3", lib.defaultVersionName(e.id))
    }

    @Test fun exportVersionReturnsFileBytes() {
        val e = lib.import(bytes, "a.mid")
        lib.saveAs(e.id, "v", songOf(note(60, 0.0, 1.0)))
        val b = lib.exportVersion(e.id, "v")
        assertEquals(60, com.fewz.midi.SmfReader.read(b).notes.single().pitch)
        fail(LibraryError.NOT_FOUND) { lib.exportVersion(e.id, "zzz") }
        assertEquals("Versi \"zzz\" tidak ditemukan.", fail(LibraryError.NOT_FOUND) { lib.loadVersion(e.id, "zzz") }.message)
    }

    // ---- delete ----

    @Test fun deleteVersionKeepsOriginalAndOthers() {
        val e = lib.import(bytes, "a.mid")
        lib.saveAs(e.id, "one", songOf(note(60, 0.0, 1.0)))
        lib.saveAs(e.id, "two", songOf(note(61, 0.0, 1.0)))
        lib.deleteVersion(e.id, "one")
        assertEquals(listOf("two"), lib.get(e.id)!!.versions.map { it.name })
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
        fail(LibraryError.NOT_FOUND) { lib.deleteVersion(e.id, "one") }
    }

    @Test fun deleteSongRemovesEverything() {
        val e = lib.import(bytes, "a.mid")
        val other = lib.import(bytes, "b.mid")
        lib.saveAs(e.id, "one", songOf(note(60, 0.0, 1.0)))
        lib.saveDraft(e.id, songOf(note(60, 0.0, 1.0)), null)
        lib.deleteSong(e.id)
        assertFalse(File(root, e.id).exists())
        assertEquals(listOf(other.id), lib.list().map { it.id })
        fail(LibraryError.NOT_FOUND) { lib.deleteSong(e.id) }
        fail(LibraryError.NOT_FOUND) { lib.loadOriginal(e.id) }
    }

    @Test fun badIdCannotEscapeTheLibrary() {
        assertThrows(IllegalArgumentException::class.java) { lib.loadOriginal("../x") }
        assertThrows(IllegalArgumentException::class.java) { lib.deleteSong("..") }
    }

    // ---- song.json ----

    @Test fun lastHandChoiceIsRemembered() {
        val e = lib.import(bytes, "a.mid")
        assertNull(e.lastHandChoice)
        lib.setLastHandChoice(e.id, "RIGHT")
        assertEquals("RIGHT", Library(root).get(e.id)!!.lastHandChoice) // a new instance reads it from disk
        lib.setLastHandChoice(e.id, null)
        assertNull(lib.get(e.id)!!.lastHandChoice)
        assertEquals("a", lib.get(e.id)!!.title)
    }

    @Test fun checkpointsArePerVersionAndSurviveOtherWrites() {
        val e = lib.import(bytes, "a.mid")
        lib.saveAs(e.id, "Edit 1", songOf(note(60, 0.0, 1.0)))
        assertTrue(lib.checkpoints(e.id, null).isEmpty())
        lib.setCheckpoints(e.id, null, listOf(30.0, 10.0))
        lib.setCheckpoints(e.id, "Edit 1", listOf(5.0))
        lib.setLastHandChoice(e.id, "LEFT") // another song.json write keeps them
        val fresh = Library(root)
        assertEquals(listOf(10.0, 30.0), fresh.checkpoints(e.id, null))
        assertEquals(listOf(5.0), fresh.checkpoints(e.id, "edit 1")) // names match case-insensitively
        lib.setCheckpoints(e.id, null, emptyList())
        assertTrue(lib.checkpoints(e.id, null).isEmpty())
        assertEquals(listOf(5.0), lib.checkpoints(e.id, "Edit 1"))
    }

    @Test fun copyAndDeleteVersionCheckpoints() {
        val e = lib.import(bytes, "a.mid")
        lib.setCheckpoints(e.id, null, listOf(2.0))
        lib.saveAs(e.id, "v2", songOf(note(60, 0.0, 1.0)))
        lib.copyCheckpoints(e.id, null, "v2")
        assertEquals(listOf(2.0), lib.checkpoints(e.id, "v2"))
        lib.deleteVersion(e.id, "V2")
        assertTrue(lib.checkpoints(e.id, "v2").isEmpty())
        assertEquals(listOf(2.0), lib.checkpoints(e.id, null))
    }

    @Test fun oldOrBrokenCheckpointFieldStillLoads() {
        val e = lib.import(bytes, "a.mid")
        val meta = File(File(root, e.id), "song.json")
        meta.writeText(meta.readText().trimEnd().removeSuffix("}") + ",\"checkpoints\":{\"\":[\"x\",4,1.5],\"bad\":3}}")
        assertEquals(listOf(1.5, 4.0), lib.checkpoints(e.id, null))
        assertNotNull(lib.get(e.id))
    }

    // ---- draft ----

    @Test fun draftRoundTrip() {
        val e = lib.import(bytes, "a.mid")
        assertNull(lib.loadDraft(e.id))
        assertFalse(lib.hasDraft(e.id))
        val song = Song(
            listOf(note(60, 0.123, 0.5, Hand.RIGHT, 99), note(40, 0.0, 1.0, Hand.LEFT, 20)),
            listOf(ControlChange(0.25, 64, 127), ControlChange(0.75, 64, 0)),
        )
        now = 777
        lib.saveDraft(e.id, song, "edit 1")
        assertTrue(lib.hasDraft(e.id))
        assertTrue(lib.get(e.id)!!.hasDraft)
        val d = lib.loadDraft(e.id)!!
        assertEquals("edit 1", d.baseVersion)
        assertEquals(777L, d.savedAt)
        assertEquals(song.notes.sortedBy { it.start }, d.song.notes)
        assertEquals(song.pedal, d.song.pedal)
        // overwriting works, and null base = the original
        lib.saveDraft(e.id, songOf(note(61, 0.0, 1.0)), null)
        val d2 = lib.loadDraft(e.id)!!
        assertNull(d2.baseVersion)
        assertEquals(1, d2.song.notes.size)
        // the draft never touches the original or creates versions
        assertArrayEquals(bytes, lib.exportOriginal(e.id))
        assertTrue(lib.get(e.id)!!.versions.isEmpty())
        lib.deleteDraft(e.id)
        assertNull(lib.loadDraft(e.id))
        assertFalse(lib.hasDraft(e.id))
    }

    @Test fun corruptDraftIsDroppedNotThrown() {
        val e = lib.import(bytes, "a.mid")
        File(root, "${e.id}/draft.json").writeText("{\"notes\": [1,")
        assertNull(lib.loadDraft(e.id))
        assertFalse(lib.hasDraft(e.id))
    }

    @Test fun draftForMissingSongFails() {
        fail(LibraryError.NOT_FOUND) { lib.saveDraft("nope", songOf(note(60, 0.0, 1.0)), null) }
        assertNotNull(lib.import(bytes, "a.mid"))
    }
}
