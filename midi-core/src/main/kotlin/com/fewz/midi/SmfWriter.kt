package com.fewz.midi

import java.io.ByteArrayOutputStream

/**
 * Writes a [Song] in exactly MIDITranscriptor's format (backend/hands.py `write_hands_midi`):
 * type 1, 480 ticks per quarter, 120 bpm, a meta track, then "Right Hand" (channel 0) and
 * "Left Hand" (channel 1); the pedal is copied into both hand tracks.
 */
object SmfWriter {
    private const val TICKS_PER_QUARTER = 480
    private const val TEMPO = 500_000
    private const val TICKS_PER_SECOND = TICKS_PER_QUARTER * 1_000_000.0 / TEMPO // 960

    private class Event(val tick: Long, val order: Int, val bytes: ByteArray)

    fun write(song: Song): ByteArray {
        val out = ByteArrayOutputStream()
        out.write(byteArrayOf('M'.code.toByte(), 'T'.code.toByte(), 'h'.code.toByte(), 'd'.code.toByte()))
        u32(out, 6)
        u16(out, 1) // format
        u16(out, 3) // tracks
        u16(out, TICKS_PER_QUARTER)

        track(out, listOf(
            0 to byteArrayOf(0xFF.toByte(), 0x51, 0x03, (TEMPO shr 16).toByte(), (TEMPO shr 8).toByte(), TEMPO.toByte()),
            0 to byteArrayOf(0xFF.toByte(), 0x58, 0x04, 4, 2, 24, 8), // 4/4
        ))
        hand(out, song, "Right Hand", 0, Hand.RIGHT)
        hand(out, song, "Left Hand", 1, Hand.LEFT)
        return out.toByteArray()
    }

    private fun hand(out: ByteArrayOutputStream, song: Song, name: String, channel: Int, hand: Hand) {
        val events = ArrayList<Event>() // offs sort before ons at the same tick; stable otherwise
        for (n in song.notes) {
            if (n.hand != hand) continue
            val on = ticks(n.start)
            val off = maxOf(ticks(n.end), on + 1)
            events += Event(on, 1, byteArrayOf((0x90 or channel).toByte(), n.pitch.toByte(), n.velocity.toByte()))
            events += Event(off, 0, byteArrayOf((0x80 or channel).toByte(), n.pitch.toByte(), 0))
        }
        for (c in song.pedal) {
            events += Event(
                ticks(c.time), 0,
                byteArrayOf((0xB0 or channel).toByte(), c.controller.toByte(), c.value.toByte()),
            )
        }
        val sorted = events.sortedWith(compareBy({ it.tick }, { it.order }))

        val nameBytes = name.toByteArray(Charsets.ISO_8859_1)
        val head = ArrayList<Pair<Int, ByteArray>>()
        head += 0 to (byteArrayOf(0xFF.toByte(), 0x03, nameBytes.size.toByte()) + nameBytes)
        head += 0 to byteArrayOf((0xC0 or channel).toByte(), 0) // program 0
        var last = 0L
        val body = ArrayList<Pair<Int, ByteArray>>(head)
        for (e in sorted) {
            body += (e.tick - last).toInt() to e.bytes
            last = e.tick
        }
        track(out, body)
    }

    private fun ticks(seconds: Double): Long = Math.rint(seconds * TICKS_PER_SECOND).toLong().coerceAtLeast(0)

    /** Writes an MTrk chunk from (delta ticks, event bytes) pairs plus an end-of-track. */
    private fun track(out: ByteArrayOutputStream, events: List<Pair<Int, ByteArray>>) {
        val body = ByteArrayOutputStream()
        for ((delta, bytes) in events) {
            varLen(body, delta.toLong())
            body.write(bytes)
        }
        varLen(body, 0)
        body.write(byteArrayOf(0xFF.toByte(), 0x2F, 0x00))
        out.write(byteArrayOf('M'.code.toByte(), 'T'.code.toByte(), 'r'.code.toByte(), 'k'.code.toByte()))
        u32(out, body.size().toLong())
        out.write(body.toByteArray())
    }

    private fun varLen(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val stack = ArrayList<Int>()
        stack += (v and 0x7F).toInt()
        v = v shr 7
        while (v > 0) {
            stack += ((v and 0x7F) or 0x80).toInt()
            v = v shr 7
        }
        for (i in stack.indices.reversed()) out.write(stack[i])
    }

    private fun u16(out: ByteArrayOutputStream, v: Int) {
        out.write(v shr 8); out.write(v)
    }

    private fun u32(out: ByteArrayOutputStream, v: Long) {
        u16(out, (v shr 16).toInt()); u16(out, v.toInt() and 0xFFFF)
    }
}
