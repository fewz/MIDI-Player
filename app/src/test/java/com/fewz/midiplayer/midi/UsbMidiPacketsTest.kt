package com.fewz.midiplayer.midi

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class UsbMidiPacketsTest {
    private fun bytes(vararg v: Int) = ByteArray(v.size) { v[it].toByte() }

    @Test fun decodesNoteOnAndOff() {
        val packets = bytes(0x09, 0x90, 60, 100, 0x08, 0x80, 60, 0)
        assertArrayEquals(bytes(0x90, 60, 100, 0x80, 60, 0), UsbMidiPackets.decode(packets))
    }

    @Test fun skipsPaddingAndPartialPackets() {
        val packets = bytes(0x00, 0, 0, 0, 0x09, 0x91, 64, 80, 0x09, 0x91)
        assertArrayEquals(bytes(0x91, 64, 80), UsbMidiPackets.decode(packets))
    }

    @Test fun decodeHonoursCountAndCableNumber() {
        val packets = bytes(0x19, 0x90, 60, 100, 0x09, 0x90, 62, 100)
        assertArrayEquals(bytes(0x90, 60, 100), UsbMidiPackets.decode(packets, 4))
    }

    @Test fun decodesTwoAndOneByteMessages() {
        val packets = bytes(0x0C, 0xC0, 5, 0, 0x0F, 0xF8, 0, 0, 0x0B, 0xB0, 64, 127)
        assertArrayEquals(bytes(0xC0, 5, 0xF8, 0xB0, 64, 127), UsbMidiPackets.decode(packets))
    }

    @Test fun decodedStreamFeedsTheInputParser() {
        val events = mutableListOf<MidiEvent>()
        val parser = MidiInputParser()
        val stream = UsbMidiPackets.decode(bytes(0x09, 0x90, 60, 100, 0x09, 0x90, 60, 0))
        parser.feed(stream) { events += it }
        assertEquals(listOf(MidiEvent.NoteOn(60, 100), MidiEvent.NoteOff(60)), events)
    }

    @Test fun encodesWhatTheAppSends() {
        assertArrayEquals(bytes(0x09, 0x90, 60, 90), UsbMidiPackets.encode(MidiOut.noteOn(60, 90)))
        assertArrayEquals(bytes(0x08, 0x80, 60, 0), UsbMidiPackets.encode(MidiOut.noteOff(60)))
        val all = UsbMidiPackets.encode(MidiOut.allNotesOff())
        assertEquals(0, all.size % 4)
        assertArrayEquals(MidiOut.allNotesOff(), UsbMidiPackets.decode(all))
    }

    @Test fun encodeHandlesRunningStatusAndProgramChange() {
        val midi = bytes(0x90, 60, 100, 64, 100, 0xC1, 7)
        assertArrayEquals(
            bytes(0x09, 0x90, 60, 100, 0x09, 0x90, 64, 100, 0x0C, 0xC1, 7, 0),
            UsbMidiPackets.encode(midi),
        )
    }

    @Test fun encodeDropsSystemMessagesAndStrayData() {
        val midi = bytes(5, 0xF0, 1, 2, 0xF7, 0x90, 60, 100)
        assertArrayEquals(bytes(0x09, 0x90, 60, 100), UsbMidiPackets.encode(midi))
    }
}
