package com.fewz.midi

import java.io.InputStream

/**
 * Reads Standard MIDI Files (format 0 and 1; format 2 is read like 1) into a [Song] in seconds.
 * Tempo changes from every track form one tempo map. Hands are assigned as described in [HandAssigner].
 */
object SmfReader {
    private const val DEFAULT_TEMPO = 500_000L // microseconds per quarter note
    private const val MIN_NOTE_SECONDS = 0.01

    fun read(stream: InputStream): Song = read(stream.readBytes())

    fun read(data: ByteArray): Song {
        val parsed = parse(data)
        val toSeconds = timeConverter(parsed)

        val rawNotes = ArrayList<RawNote>()
        val pedal = LinkedHashSet<ControlChange>() // pedal copied into both hand tracks collapses
        for (track in parsed.tracks) {
            val open = HashMap<Long, ArrayDeque<OpenNote>>() // key: channel, pitch
            var lastTick = 0L
            for (e in track.events) {
                lastTick = maxOf(lastTick, e.tick)
                when (e) {
                    is Ev.NoteOn -> open.getOrPut(key(e.channel, e.pitch)) { ArrayDeque() }
                        .addLast(OpenNote(e.tick, e.velocity))
                    is Ev.NoteOff -> open[key(e.channel, e.pitch)]?.removeFirstOrNull()?.let {
                        rawNotes += RawNote(track.index, e.pitch, it.tick, e.tick, it.velocity)
                    }
                    is Ev.Pedal -> pedal += ControlChange(toSeconds(e.tick), ControlChange.SUSTAIN, e.value)
                    else -> {}
                }
            }
            // Never released: end at the last event of the track.
            for ((k, queue) in open) {
                for (n in queue) rawNotes += RawNote(track.index, (k and 0xFF).toInt(), n.tick, lastTick, n.velocity)
            }
        }

        val hands = HandAssigner.assign(rawNotes.map { it.track }, rawNotes.map { it.pitch }, parsed.trackNames)
        val notes = rawNotes.mapIndexed { i, n ->
            val start = toSeconds(n.startTick)
            Note(n.pitch, start, maxOf(toSeconds(n.endTick), start + MIN_NOTE_SECONDS), n.velocity, hands.hands[i])
        }.sortedWith(compareBy({ it.start }, { it.pitch }))

        return Song(notes, pedal.sortedBy { it.time }, hands.source)
    }

    private fun key(channel: Int, pitch: Int): Long = (channel.toLong() shl 8) or pitch.toLong()

    private class OpenNote(val tick: Long, val velocity: Int)
    private class RawNote(val track: Int, val pitch: Int, val startTick: Long, val endTick: Long, val velocity: Int)

    // ---- parsing ----------------------------------------------------------------------

    private sealed interface Ev {
        val tick: Long

        class NoteOn(override val tick: Long, val channel: Int, val pitch: Int, val velocity: Int) : Ev
        class NoteOff(override val tick: Long, val channel: Int, val pitch: Int) : Ev
        class Pedal(override val tick: Long, val value: Int) : Ev
        class Tempo(override val tick: Long, val microsPerQuarter: Long) : Ev
    }

    private class TrackData(val index: Int, val events: List<Ev>)

    private class Parsed(
        val ticksPerQuarter: Int, // 0 when SMPTE
        val ticksPerSecondSmpte: Double,
        val tracks: List<TrackData>,
        val trackNames: Map<Int, String>,
    )

    private class Cursor(val data: ByteArray, var pos: Int, val end: Int) {
        fun remaining() = end - pos

        fun u8(): Int {
            if (pos >= end) throw MidiFormatException("MIDI file is truncated.")
            return data[pos++].toInt() and 0xFF
        }

        fun u16(): Int = (u8() shl 8) or u8()

        fun u32(): Long = (u16().toLong() shl 16) or u16().toLong()

        fun varLen(): Long {
            var v = 0L
            repeat(4) {
                val b = u8()
                v = (v shl 7) or (b and 0x7F).toLong()
                if (b and 0x80 == 0) return v
            }
            throw MidiFormatException("Invalid variable-length number in MIDI file.")
        }

        fun skip(n: Long) {
            if (n > remaining()) throw MidiFormatException("MIDI file is truncated.")
            pos += n.toInt()
        }
    }

    private fun parse(data: ByteArray): Parsed {
        if (data.size < 14 || data[0] != 'M'.code.toByte() || data[1] != 'T'.code.toByte() ||
            data[2] != 'h'.code.toByte() || data[3] != 'd'.code.toByte()
        ) {
            throw MidiFormatException("Not a MIDI file (missing MThd header).")
        }
        val top = Cursor(data, 4, data.size)
        val headerLen = top.u32()
        if (headerLen < 6) throw MidiFormatException("Invalid MIDI header length.")
        val format = top.u16()
        val trackCount = top.u16()
        val division = top.u16()
        top.skip(headerLen - 6)
        if (format > 2) throw MidiFormatException("Unsupported MIDI format $format.")
        if (division == 0) throw MidiFormatException("Invalid MIDI time division 0.")

        var ticksPerQuarter = 0
        var smpteTicksPerSecond = 0.0
        if (division and 0x8000 != 0) {
            val fps = 256 - (division shr 8) // upper byte is negative frames per second
            val perFrame = division and 0xFF
            if (fps <= 0 || perFrame == 0) throw MidiFormatException("Invalid SMPTE time division.")
            smpteTicksPerSecond = fps.toDouble() * perFrame
        } else {
            ticksPerQuarter = division
        }

        val tracks = ArrayList<TrackData>()
        val names = HashMap<Int, String>()
        var index = 0
        while (tracks.size < trackCount) {
            if (top.remaining() < 8) throw MidiFormatException("MIDI file is truncated (expected $trackCount tracks).")
            val id = String(data, top.pos, 4, Charsets.ISO_8859_1)
            top.pos += 4
            val len = top.u32()
            if (len > top.remaining()) throw MidiFormatException("MIDI file is truncated (track data incomplete).")
            if (id == "MTrk") {
                val cursor = Cursor(data, top.pos, top.pos + len.toInt())
                tracks += parseTrack(index, cursor, names)
                index++
            }
            top.skip(len)
        }
        return Parsed(ticksPerQuarter, smpteTicksPerSecond, tracks, names)
    }

    private fun parseTrack(index: Int, c: Cursor, names: MutableMap<Int, String>): TrackData {
        val events = ArrayList<Ev>()
        var tick = 0L
        var running = -1
        var ended = false
        while (c.remaining() > 0 && !ended) {
            tick += c.varLen()
            var status = c.u8()
            if (status < 0x80) { // running status: this byte is already the first data byte
                if (running < 0) throw MidiFormatException("MIDI data byte without a status byte.")
                c.pos--
                status = running
            }
            when {
                status == 0xFF -> {
                    running = -1
                    val type = c.u8()
                    val len = c.varLen()
                    if (len > c.remaining()) throw MidiFormatException("MIDI file is truncated (meta event).")
                    val start = c.pos
                    when (type) {
                        0x2F -> ended = true
                        0x51 -> if (len == 3L) {
                            val us = (c.data[start].toLong() and 0xFF shl 16) or
                                (c.data[start + 1].toLong() and 0xFF shl 8) or
                                (c.data[start + 2].toLong() and 0xFF)
                            if (us > 0) events += Ev.Tempo(tick, us)
                        }
                        0x03 -> if (index !in names) {
                            names[index] = String(c.data, start, len.toInt(), Charsets.ISO_8859_1)
                        }
                    }
                    c.skip(len)
                }
                status == 0xF0 || status == 0xF7 -> {
                    running = -1
                    c.skip(c.varLen())
                }
                status >= 0xF8 -> {} // realtime bytes: no data
                status >= 0xF0 -> { // system common (not expected in files)
                    running = -1
                    when (status) {
                        0xF1, 0xF3 -> c.u8()
                        0xF2 -> { c.u8(); c.u8() }
                    }
                }
                else -> {
                    running = status
                    val channel = status and 0x0F
                    when (status and 0xF0) {
                        0x80 -> { val p = c.u8(); c.u8(); events += Ev.NoteOff(tick, channel, p) }
                        0x90 -> {
                            val p = c.u8()
                            val v = c.u8()
                            events += if (v == 0) Ev.NoteOff(tick, channel, p) else Ev.NoteOn(tick, channel, p, v)
                        }
                        0xA0 -> { c.u8(); c.u8() }
                        0xB0 -> {
                            val controller = c.u8()
                            val value = c.u8()
                            if (controller == ControlChange.SUSTAIN) events += Ev.Pedal(tick, value)
                        }
                        0xC0, 0xD0 -> c.u8()
                        0xE0 -> { c.u8(); c.u8() }
                    }
                }
            }
        }
        return TrackData(index, events)
    }

    // ---- tempo map ----------------------------------------------------------------------

    /** Returns a function converting an absolute tick to seconds using every track's tempo changes. */
    private fun timeConverter(p: Parsed): (Long) -> Double {
        if (p.ticksPerQuarter == 0) return { tick -> tick / p.ticksPerSecondSmpte }
        val tempos = p.tracks.flatMap { it.events }.filterIsInstance<Ev.Tempo>().sortedBy { it.tick }
        // Segment starts: tick, seconds at that tick, tempo from there on.
        val ticks = ArrayList<Long>()
        val secs = ArrayList<Double>()
        val tempoAt = ArrayList<Long>()
        ticks += 0L; secs += 0.0; tempoAt += DEFAULT_TEMPO
        for (t in tempos) {
            val last = ticks.size - 1
            val s = secs[last] + (t.tick - ticks[last]) * tempoAt[last] / 1_000_000.0 / p.ticksPerQuarter
            if (t.tick == ticks[last]) {
                tempoAt[last] = t.microsPerQuarter // later change at the same tick wins
            } else {
                ticks += t.tick; secs += s; tempoAt += t.microsPerQuarter
            }
        }
        return { tick ->
            var i = ticks.binarySearch(tick)
            if (i < 0) i = -i - 2
            secs[i] + (tick - ticks[i]) * tempoAt[i] / 1_000_000.0 / p.ticksPerQuarter
        }
    }
}
