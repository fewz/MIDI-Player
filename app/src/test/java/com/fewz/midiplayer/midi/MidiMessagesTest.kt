package com.fewz.midiplayer.midi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MidiMessagesTest {
    private fun parse(vararg chunks: IntArray): List<MidiEvent> {
        val p = MidiInputParser()
        val out = ArrayList<MidiEvent>()
        for (c in chunks) p.feed(ByteArray(c.size) { c[it].toByte() }) { out += it }
        return out
    }

    @Test fun noteOnAndOff() {
        assertEquals(
            listOf(MidiEvent.NoteOn(60, 100, 0), MidiEvent.NoteOff(60, 0)),
            parse(intArrayOf(0x90, 60, 100, 0x80, 60, 40)),
        )
    }

    @Test fun noteOnWithVelocityZeroIsNoteOff() {
        assertEquals(listOf(MidiEvent.NoteOff(64, 0)), parse(intArrayOf(0x90, 64, 0)))
    }

    @Test fun runningStatus() {
        assertEquals(
            listOf(MidiEvent.NoteOn(60, 90, 0), MidiEvent.NoteOn(64, 80, 0), MidiEvent.NoteOff(60, 0)),
            parse(intArrayOf(0x90, 60, 90, 64, 80, 60, 0)),
        )
    }

    @Test fun channelIsKept() {
        assertEquals(listOf(MidiEvent.NoteOn(60, 90, 2)), parse(intArrayOf(0x92, 60, 90)))
    }

    @Test fun realTimeBytesInTheMiddleAreIgnored() {
        assertEquals(
            listOf(MidiEvent.NoteOn(60, 100, 0), MidiEvent.NoteOn(62, 100, 0)),
            parse(intArrayOf(0x90, 0xF8, 60, 0xFE, 100, 0xF8, 62, 100)),
        )
    }

    @Test fun messageSplitOverTwoFeeds() {
        assertEquals(listOf(MidiEvent.NoteOn(72, 55, 0)), parse(intArrayOf(0x90, 72), intArrayOf(55)))
    }

    @Test fun sysexIsSkippedAndCancelsRunningStatus() {
        val ev = parse(intArrayOf(0x90, 60, 100, 0xF0, 1, 2, 3, 0xF7, 62, 100, 0x90, 64, 100))
        assertEquals(listOf(MidiEvent.NoteOn(60, 100, 0), MidiEvent.NoteOn(64, 100, 0)), ev)
    }

    @Test fun strayDataBytesWithoutStatusAreIgnored() {
        assertTrue(parse(intArrayOf(60, 100, 20)).isEmpty())
    }

    @Test fun otherMessagesAreIgnoredButDoNotBreakRunningStatus() {
        // program change (1 data byte), pitch bend (2), then a note
        val ev = parse(intArrayOf(0xC0, 5, 0xE0, 0, 64, 0x90, 60, 100))
        assertEquals(listOf(MidiEvent.NoteOn(60, 100, 0)), ev)
    }

    @Test fun allNotesOffController() {
        assertEquals(listOf(MidiEvent.AllNotesOff(0)), parse(intArrayOf(0xB0, 123, 0)))
        assertTrue(parse(intArrayOf(0xB0, 64, 127)).isEmpty()) // sustain pedal is not "all off"
    }

    @Test fun offsetAndCount() {
        val p = MidiInputParser()
        val out = ArrayList<MidiEvent>()
        val data = byteArrayOf(9, 9, 0x90.toByte(), 60, 100, 9)
        p.feed(data, 2, 3) { out += it }
        assertEquals(listOf<MidiEvent>(MidiEvent.NoteOn(60, 100, 0)), out)
    }

    @Test fun outputBytes() {
        assertArrayEquals(byteArrayOf(0x90.toByte(), 60, 100), MidiOut.noteOn(60, 100))
        assertArrayEquals(byteArrayOf(0x80.toByte(), 60, 0), MidiOut.noteOff(60))
        assertArrayEquals(byteArrayOf(0xB0.toByte(), 64, 0, 0xB0.toByte(), 123, 0), MidiOut.allNotesOff())
        assertEquals(1, MidiOut.noteOn(60, 0)[2].toInt()) // velocity 0 would be a note-off
    }
}
