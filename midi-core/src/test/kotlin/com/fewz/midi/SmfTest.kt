package com.fewz.midi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class SmfTest {
    private val eps = 1e-6

    private fun resource(name: String): ByteArray =
        javaClass.getResourceAsStream("/$name")!!.use { it.readBytes() }

    @Test
    fun format0SingleTrackWithDefaultTempo() {
        // 480 tpq, default 120 bpm: 480 ticks = 0.5 s
        val t = TrackBuilder().on(0, 72).off(480, 72).on(0, 48).off(960, 48).end()
        val song = SmfReader.read(smf(0, 480, t))
        assertEquals(2, song.notes.size)
        val n = song.notes[0]
        assertEquals(72, n.pitch); assertEquals(0.0, n.start, eps); assertEquals(0.5, n.end, eps)
        assertEquals(Hand.RIGHT, n.hand)
        assertEquals(48, song.notes[1].pitch); assertEquals(Hand.LEFT, song.notes[1].hand)
        assertEquals(0.5, song.notes[1].start, eps); assertEquals(1.5, song.notes[1].end, eps)
        assertEquals(HandSource.PITCH_SPLIT, song.handSource)
    }

    @Test
    fun tempoChangesAcrossTracks() {
        // 480 tpq. 0..480 at 500000 (0.5 s), then 250000 us/quarter -> 480 ticks = 0.25 s.
        val meta = TrackBuilder().tempo(0, 500_000).tempo(480, 250_000).end()
        val notes = TrackBuilder().on(0, 60).off(480, 60).on(0, 62).off(480, 62).on(0, 64).off(960, 64).end()
        val song = SmfReader.read(smf(1, 480, meta, notes))
        assertEquals(0.0, song.notes[0].start, eps); assertEquals(0.5, song.notes[0].end, eps)
        assertEquals(0.5, song.notes[1].start, eps); assertEquals(0.75, song.notes[1].end, eps)
        assertEquals(0.75, song.notes[2].start, eps); assertEquals(1.25, song.notes[2].end, eps)
    }

    @Test
    fun runningStatusAndVelocityZeroNoteOff() {
        val t = TrackBuilder()
            .raw(0, 0x90, 60, 90)
            .raw(240, 62, 90)          // running status note-on
            .raw(240, 60, 0)           // running status, velocity 0 = note-off
            .raw(240, 62, 0)
            .end()
        val song = SmfReader.read(smf(0, 480, t))
        assertEquals(2, song.notes.size)
        val a = song.notes.first { it.pitch == 60 }
        val b = song.notes.first { it.pitch == 62 }
        assertEquals(0.0, a.start, eps); assertEquals(0.5, a.end, eps)
        assertEquals(0.25, b.start, eps); assertEquals(0.75, b.end, eps)
        assertEquals(90, a.velocity)
    }

    @Test
    fun overlappingSamePitchNotesPairFirstInFirstOut() {
        val t = TrackBuilder().on(0, 60, 50).on(240, 60, 70).off(240, 60).off(240, 60).end()
        val song = SmfReader.read(smf(0, 480, t))
        assertEquals(2, song.notes.size)
        assertEquals(0.0, song.notes[0].start, eps); assertEquals(0.5, song.notes[0].end, eps)
        assertEquals(50, song.notes[0].velocity)
        assertEquals(0.25, song.notes[1].start, eps); assertEquals(0.75, song.notes[1].end, eps)
    }

    @Test
    fun sysexMetaAndOtherEventsAreSkipped() {
        val t = TrackBuilder()
            .raw(0, 0xF0, 3, 1, 2, 0xF7)             // sysex
            .raw(0, 0xFF, 0x01, 4, 'a'.code, 'b'.code, 'c'.code, 'd'.code) // text meta
            .raw(0, 0xC0, 5)                         // program change
            .raw(0, 0xE0, 0, 64)                     // pitch bend
            .raw(0, 0xB0, 7, 100)                    // volume, not kept
            .on(0, 60).off(480, 60).end()
        val song = SmfReader.read(smf(0, 480, t))
        assertEquals(1, song.notes.size)
        assertTrue(song.pedal.isEmpty())
    }

    @Test
    fun sustainPedalIsKeptAndDuplicatesAcrossHandTracksCollapse() {
        val a = TrackBuilder().raw(0, 0xB0, 64, 127).on(0, 72).off(480, 72).raw(0, 0xB0, 64, 0).end()
        val b = TrackBuilder().raw(0, 0xB1, 64, 127).on(0, 40, 80, 1).off(480, 40, 1).raw(0, 0xB1, 64, 0).end()
        val song = SmfReader.read(smf(1, 480, a, b))
        assertEquals(listOf(ControlChange(0.0, 64, 127), ControlChange(0.5, 64, 0)), song.pedal)
        assertEquals(HandSource.TWO_TRACKS, song.handSource)
    }

    @Test
    fun handsFromTrackNames() {
        val a = TrackBuilder().name(0, "Piano LEFT").on(0, 80).off(480, 80).end()
        val b = TrackBuilder().name(0, "kanan").on(0, 30).off(480, 30).end()
        val c = TrackBuilder().name(0, "Other").on(0, 50).off(480, 50).end()
        val song = SmfReader.read(smf(1, 480, a, b, c))
        assertEquals(HandSource.TRACK_NAMES, song.handSource)
        assertEquals(Hand.LEFT, song.notes.first { it.pitch == 80 }.hand)
        assertEquals(Hand.RIGHT, song.notes.first { it.pitch == 30 }.hand)
    }

    @Test
    fun twoUnnamedTracksFirstRightSecondLeft() {
        val a = TrackBuilder().on(0, 30).off(480, 30).end()
        val b = TrackBuilder().on(0, 90).off(480, 90).end()
        val song = SmfReader.read(smf(1, 480, a, b))
        assertEquals(HandSource.TWO_TRACKS, song.handSource)
        assertEquals(Hand.RIGHT, song.notes.first { it.pitch == 30 }.hand)
        assertEquals(Hand.LEFT, song.notes.first { it.pitch == 90 }.hand)
    }

    @Test
    fun errorsAreClear() {
        for (bad in listOf(ByteArray(0), "not a midi file at all".toByteArray())) {
            try { SmfReader.read(bad); fail() } catch (e: MidiFormatException) { assertTrue(e.message!!.isNotEmpty()) }
        }
        val good = smf(0, 480, TrackBuilder().on(0, 60).off(480, 60).end())
        for (cut in listOf(10, 14, 20, good.size - 3)) {
            try { SmfReader.read(good.copyOf(cut)); fail("cut $cut") } catch (_: MidiFormatException) {}
        }
    }

    @Test
    fun roundTripKeepsNotesHandsVelocityAndPedal() {
        val src = Song(
            notes = listOf(
                Note(72, 0.0, 0.5, 90, Hand.RIGHT),
                Note(48, 0.0, 1.2345, 60, Hand.LEFT),
                Note(74, 0.7771, 0.9, 100, Hand.RIGHT),
                Note(55, 2.0, 2.02, 33, Hand.LEFT),
            ).sortedWith(compareBy({ it.start }, { it.pitch })),
            pedal = listOf(ControlChange(0.1, 64, 127), ControlChange(1.0, 64, 0)),
        )
        val back = SmfReader.read(SmfWriter.write(src))
        assertEquals(HandSource.TRACK_NAMES, back.handSource)
        assertEquals(src.notes.size, back.notes.size)
        for ((a, b) in src.notes.zip(back.notes)) {
            assertEquals(a.pitch, b.pitch); assertEquals(a.hand, b.hand); assertEquals(a.velocity, b.velocity)
            assertEquals(a.start, b.start, 0.001); assertEquals(a.end, b.end, 0.001)
        }
        assertEquals(src.pedal.size, back.pedal.size)
        for ((a, b) in src.pedal.zip(back.pedal)) {
            assertEquals(a.time, b.time, 0.001); assertEquals(a.value, b.value)
        }
    }

    @Test
    fun writerLayoutMatchesMidiTranscriptor() {
        val bytes = SmfWriter.write(Song(listOf(Note(60, 0.0, 1.0, 80, Hand.RIGHT)), listOf(ControlChange(0.0, 64, 127))))
        val hex = bytes.joinToString("") { "%02x".format(it) }
        // header: type 1, 3 tracks, 480 tpq
        assertTrue(hex.startsWith("4d546864000000060001000301e0"))
        // meta track: tempo 500000, 4/4
        assertTrue(hex.contains("4d54726b" + "00000013" + "00ff510307a120" + "00ff5804040218" + "08" + "00ff2f00"))
        assertTrue("Right Hand".toByteArray().let { String(bytes, Charsets.ISO_8859_1).contains("Right Hand") })
        // at tick 0 the pedal (order 0) comes before the note on (order 1); channel 0 for right hand
        assertTrue(hex.contains("00c000" + "00b0407f" + "00903c50"))
    }

    @Test
    fun readsMidiTranscriptorFileWithTwoHandTracks() {
        val song = SmfReader.read(resource("result_two_hands.mid"))
        assertEquals(HandSource.TRACK_NAMES, song.handSource)
        assertEquals(375, song.notes.count { it.hand == Hand.RIGHT })
        assertEquals(430, song.notes.count { it.hand == Hand.LEFT })
        assertTrue(song.pedal.isNotEmpty())
        assertEquals(song.pedal.map { it.time }.sorted(), song.pedal.map { it.time })
        val end = song.notes.maxOf { it.end }
        assertEquals(267.6, end, 1.5) // mido: file length 267.6 s
        // re-writing and re-reading changes nothing audible
        val again = SmfReader.read(SmfWriter.write(song))
        assertEquals(song.notes.size, again.notes.size)
        for ((a, b) in song.notes.zip(again.notes)) {
            assertEquals(a.pitch, b.pitch); assertEquals(a.hand, b.hand)
            assertEquals(a.start, b.start, 0.001); assertEquals(a.end, b.end, 0.001)
        }
    }

    @Test
    fun readsSingleTrackArpeggioBySplittingPitch() {
        val song = SmfReader.read(resource("test_arpeggio.mid"))
        assertEquals(HandSource.PITCH_SPLIT, song.handSource)
        assertTrue(song.notes.isNotEmpty())
        for (n in song.notes) assertEquals(if (n.pitch >= 60) Hand.RIGHT else Hand.LEFT, n.hand)
        assertTrue(song.pedal.isNotEmpty())
    }
}
