package com.fewz.midiplayer.data

import android.content.SharedPreferences
import com.fewz.midiplayer.practice.RangeFold
import com.fewz.midiplayer.roll.PitchRange
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** What is remembered about one keyboard (by name). */
sealed interface KeyboardRange {
    /** The user pressed the lowest and highest key. */
    data class Calibrated(val range: PitchRange) : KeyboardRange {
        val keyCount: Int get() = range.hi - range.lo + 1
    }

    /** "Lewati": treated as the full range, never asked again. */
    data object Skipped : KeyboardRange
}

/** Stored text: `lo,hi` or `skipped`. Pure, so it can be unit-tested. */
object KeyboardRangeCodec {
    const val SKIPPED = "skipped"

    fun encode(r: KeyboardRange): String = when (r) {
        is KeyboardRange.Calibrated -> "${r.range.lo},${r.range.hi}"
        KeyboardRange.Skipped -> SKIPPED
    }

    /** Null for anything that is not valid (no entry, garbage, out of 0..127, fewer than 13 keys). */
    fun decode(text: String?): KeyboardRange? {
        if (text == null) return null
        val t = text.trim()
        if (t == SKIPPED) return KeyboardRange.Skipped
        val parts = t.split(',')
        if (parts.size != 2) return null
        val lo = parts[0].trim().toIntOrNull() ?: return null
        val hi = parts[1].trim().toIntOrNull() ?: return null
        if (lo !in 0..127 || hi !in 0..127 || hi - lo + 1 < RangeFold.MIN_KEYS) return null
        return KeyboardRange.Calibrated(PitchRange(lo, hi))
    }
}

/**
 * The calibrated range per keyboard **name** (a USB id changes with every plug-in). [entries] updates
 * when something is saved, so the player can react.
 */
class KeyboardRanges(private val prefs: SharedPreferences) {
    private val _entries = MutableStateFlow(readAll())
    val entries: StateFlow<Map<String, KeyboardRange>> = _entries.asStateFlow()

    /** Names whose calibration dialog already opened by itself in this app session. */
    private val prompted = HashSet<String>()

    private fun readAll(): Map<String, KeyboardRange> {
        val out = HashMap<String, KeyboardRange>()
        for ((k, v) in prefs.all) KeyboardRangeCodec.decode(v as? String)?.let { out[k] = it }
        return out
    }

    fun get(name: String): KeyboardRange? = _entries.value[name]

    fun saveRange(name: String, lo: Int, hi: Int) = put(name, KeyboardRange.Calibrated(PitchRange(minOf(lo, hi), maxOf(lo, hi))))

    fun skip(name: String) = put(name, KeyboardRange.Skipped)

    private fun put(name: String, r: KeyboardRange) {
        prefs.edit().putString(name, KeyboardRangeCodec.encode(r)).apply()
        _entries.value = _entries.value + (name to r)
    }

    /** True the first time per session for [name]; the auto dialog uses it to open at most once. */
    fun markPrompted(name: String): Boolean = prompted.add(name)

    fun unmarkPrompted(name: String) {
        prompted.remove(name)
    }
}
