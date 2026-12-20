package com.fewz.midiplayer.midi

/** A note event from the keyboard. Pure data: the parser below makes them, the player consumes them. */
sealed interface MidiEvent {
    data class NoteOn(val pitch: Int, val velocity: Int, val channel: Int = 0) : MidiEvent
    data class NoteOff(val pitch: Int, val channel: Int = 0) : MidiEvent

    /** Controller 123 (all notes off) or 120 (all sound off). */
    data class AllNotesOff(val channel: Int = 0) : MidiEvent
}

/**
 * Turns the raw MIDI bytes of an input port into [MidiEvent]s. Handles running status, note-on with
 * velocity 0 (= note-off), real-time bytes in the middle of a message, system-exclusive data and
 * messages split over several [feed] calls. Not thread-safe: use one parser per port.
 */
class MidiInputParser {
    private var status = 0            // running status (0x80..0xEF), 0 = none
    private var needed = 0            // data bytes the current message needs
    private var data1 = 0
    private var have = 0
    private var inSysex = false

    fun reset() {
        status = 0; needed = 0; have = 0; inSysex = false
    }

    fun feed(bytes: ByteArray, offset: Int = 0, count: Int = bytes.size - offset, out: (MidiEvent) -> Unit) {
        for (i in offset until offset + count) feedByte(bytes[i].toInt() and 0xFF, out)
    }

    private fun feedByte(b: Int, out: (MidiEvent) -> Unit) {
        if (b >= 0xF8) return // real time (clock, active sensing...): never changes the state
        if (b >= 0x80) {
            when {
                b == 0xF0 -> { inSysex = true; status = 0; needed = 0 }
                b == 0xF7 -> { inSysex = false; status = 0; needed = 0 }
                b >= 0xF1 -> { inSysex = false; status = 0; needed = 0 } // system common: not handled, cancels running status
                else -> {
                    inSysex = false
                    status = b
                    needed = dataBytes(b)
                    have = 0
                }
            }
            return
        }
        if (inSysex || status == 0) return // data byte we cannot place
        if (have == 0 && needed == 2) {
            data1 = b; have = 1; return
        }
        val first = if (needed == 2) data1 else b
        val second = if (needed == 2) b else 0
        have = 0
        emit(status, first, second, out)
    }

    private fun emit(st: Int, d1: Int, d2: Int, out: (MidiEvent) -> Unit) {
        val ch = st and 0x0F
        when (st and 0xF0) {
            0x90 -> out(if (d2 == 0) MidiEvent.NoteOff(d1, ch) else MidiEvent.NoteOn(d1, d2, ch))
            0x80 -> out(MidiEvent.NoteOff(d1, ch))
            0xB0 -> if ((d1 == 123 || d1 == 120) && d2 == 0) out(MidiEvent.AllNotesOff(ch))
        }
    }

    private fun dataBytes(st: Int) = when (st and 0xF0) {
        0xC0, 0xD0 -> 1
        else -> 2
    }
}

/** Bytes to send to the keyboard. */
object MidiOut {
    fun noteOn(pitch: Int, velocity: Int, channel: Int = 0) =
        byteArrayOf((0x90 or channel).toByte(), pitch.coerceIn(0, 127).toByte(), velocity.coerceIn(1, 127).toByte())

    fun noteOff(pitch: Int, channel: Int = 0) =
        byteArrayOf((0x80 or channel).toByte(), pitch.coerceIn(0, 127).toByte(), 0)

    /** Sustain pedal up, then "all notes off" (CC 123): nothing keeps sounding. */
    fun allNotesOff(channel: Int = 0) = byteArrayOf(
        (0xB0 or channel).toByte(), 64, 0,
        (0xB0 or channel).toByte(), 123, 0,
    )
}
