package com.fewz.midiplayer.midi

import java.io.ByteArrayOutputStream

/**
 * USB-MIDI 1.0 event packets (4 bytes: cable/CIN, then up to 3 MIDI bytes). Used for keyboards that
 * speak this format on a non-standard ("vendor-specific") USB interface, such as older Yamaha PSR
 * models, which Android's own MIDI service does not pick up. Pure code, no Android.
 */
object UsbMidiPackets {
    const val PACKET_SIZE = 4

    /** Number of MIDI bytes carried by a packet with Code Index Number [cin] (0 = none/reserved). */
    fun lengthOf(cin: Int): Int = when (cin and 0x0F) {
        0x5, 0xF -> 1
        0x2, 0x6, 0xC, 0xD -> 2
        0x3, 0x4, 0x7, 0x8, 0x9, 0xA, 0xB, 0xE -> 3
        else -> 0 // 0x0, 0x1: reserved, also all-zero padding
    }

    /** The plain MIDI byte stream inside [count] bytes of packets (a trailing partial packet is ignored). */
    fun decode(buf: ByteArray, count: Int = buf.size): ByteArray {
        val out = ByteArrayOutputStream(count)
        var i = 0
        while (i + PACKET_SIZE <= count) {
            val n = lengthOf(buf[i].toInt())
            out.write(buf, i + 1, n)
            i += PACKET_SIZE
        }
        return out.toByteArray()
    }

    /**
     * Packets for a plain MIDI byte stream of channel messages (what the app sends: notes and control
     * changes; running status allowed). System messages are dropped: the app never sends them.
     */
    fun encode(midi: ByteArray, cable: Int = 0): ByteArray {
        val out = ByteArrayOutputStream(midi.size / 2 * PACKET_SIZE + PACKET_SIZE)
        var status = 0
        var i = 0
        while (i < midi.size) {
            val b = midi[i].toInt() and 0xFF
            if (b >= 0xF0) { // system message: skip it and its data bytes
                status = 0
                i++
                while (i < midi.size && (midi[i].toInt() and 0x80) == 0) i++
                continue
            }
            if (b >= 0x80) {
                status = b
                i++
            }
            if (status == 0) { // data byte without a status
                i++
                continue
            }
            val dataLen = if ((status and 0xF0) == 0xC0 || (status and 0xF0) == 0xD0) 1 else 2
            if (i + dataLen > midi.size) break
            out.write(((cable and 0x0F) shl 4) or (status shr 4))
            out.write(status)
            out.write(midi[i].toInt())
            out.write(if (dataLen == 2) midi[i + 1].toInt() else 0)
            i += dataLen
        }
        return out.toByteArray()
    }
}
