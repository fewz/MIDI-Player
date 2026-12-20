package com.fewz.midi

import java.io.ByteArrayOutputStream

/** Tiny SMF builder for tests; track events are raw bytes with a delta each. */
class TrackBuilder {
    val out = ByteArrayOutputStream()

    fun raw(delta: Int, vararg bytes: Int) = apply {
        varLen(out, delta)
        bytes.forEach { out.write(it) }
    }

    fun tempo(delta: Int, micros: Int) = raw(delta, 0xFF, 0x51, 3, micros shr 16 and 0xFF, micros shr 8 and 0xFF, micros and 0xFF)
    fun name(delta: Int, name: String) = apply {
        varLen(out, delta); out.write(0xFF); out.write(0x03); out.write(name.length); out.write(name.toByteArray())
    }
    fun on(delta: Int, pitch: Int, vel: Int = 80, ch: Int = 0) = raw(delta, 0x90 or ch, pitch, vel)
    fun off(delta: Int, pitch: Int, ch: Int = 0) = raw(delta, 0x80 or ch, pitch, 0)
    fun end(delta: Int = 0) = raw(delta, 0xFF, 0x2F, 0)

    fun bytes(): ByteArray = out.toByteArray()

    companion object {
        fun varLen(out: ByteArrayOutputStream, value: Int) {
            val parts = mutableListOf(value and 0x7F)
            var v = value shr 7
            while (v > 0) { parts += (v and 0x7F) or 0x80; v = v shr 7 }
            parts.reversed().forEach { out.write(it) }
        }
    }
}

fun smf(format: Int, division: Int, vararg tracks: TrackBuilder): ByteArray {
    val out = ByteArrayOutputStream()
    out.write("MThd".toByteArray())
    listOf(0, 0, 0, 6, 0, format, 0, tracks.size, division shr 8, division and 0xFF).forEach { out.write(it) }
    for (t in tracks) {
        val b = t.bytes()
        out.write("MTrk".toByteArray())
        listOf(b.size shr 24, b.size shr 16, b.size shr 8, b.size).forEach { out.write(it and 0xFF) }
        out.write(b)
    }
    return out.toByteArray()
}
