package com.fewz.midiplayer.data

import java.io.InputStream

/**
 * Reads at most [limit] bytes. Returns null when the stream has more than that (so a huge file is
 * refused without loading it into memory).
 */
fun InputStream.readAtMost(limit: Int): ByteArray? {
    val out = java.io.ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val n = read(buf)
        if (n < 0) break
        total += n
        if (total > limit) return null
        out.write(buf, 0, n)
    }
    return out.toByteArray()
}
