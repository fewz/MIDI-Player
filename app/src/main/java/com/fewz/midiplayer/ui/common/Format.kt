package com.fewz.midiplayer.ui.common

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Text helpers shared by the screens (spec section 4: decimal separator is always `.`). */
object Format {
    /** `m:ss`. */
    fun time(seconds: Double): String {
        val s = seconds.coerceAtLeast(0.0).toInt()
        return "${s / 60}:${(s % 60).toString().padStart(2, '0')}"
    }

    /** `m:ss.s` (playhead pill, ruler). */
    fun timeTenths(seconds: Double): String {
        val t = Math.floor(seconds.coerceAtLeast(0.0) * 10 + 1e-6).toLong()
        val whole = (t / 10).toInt()
        return "${whole / 60}:${(whole % 60).toString().padStart(2, '0')}.${t % 10}"
    }

    /** `m:ss.ss` (drag labels). */
    fun timeHundredths(seconds: Double): String {
        val t = Math.floor(seconds.coerceAtLeast(0.0) * 100 + 1e-6).toLong()
        val whole = (t / 100).toInt()
        return "${whole / 60}:${(whole % 60).toString().padStart(2, '0')}.${(t % 100).toString().padStart(2, '0')}"
    }

    private val NAMES = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    /** `C4` = MIDI 60, sharps with `#`. */
    fun noteName(pitch: Int): String = NAMES[((pitch % 12) + 12) % 12] + (Math.floorDiv(pitch, 12) - 1)

    /** `20 Des` (format `d MMM`, id-ID). */
    fun date(millis: Long, locale: Locale = Locale.forLanguageTag("id-ID")): String =
        SimpleDateFormat("d MMM", locale).format(Date(millis))

    /** `20 Des 14:32`. */
    fun dateTime(millis: Long, locale: Locale = Locale.forLanguageTag("id-ID")): String =
        SimpleDateFormat("d MMM HH:mm", locale).format(Date(millis))

    /** `<judul>.mid` for the original, `<judul> - <versi>.mid` for a version; characters a file system refuses become `_`. */
    fun exportFileName(title: String, version: String?): String {
        val base = if (version == null) title else "$title - $version"
        val clean = base.map { if (it in "\\/:*?\"<>|" || it.isISOControl()) '_' else it }.joinToString("").trim().trim('.')
        return (clean.ifEmpty { "lagu" }) + ".mid"
    }
}
