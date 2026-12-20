package com.fewz.midiplayer.editor

import com.fewz.midiplayer.data.Library
import com.fewz.midiplayer.data.LibraryException

/** Live check of a version name in the Save-as dialog (spec 2.3): the library's rules plus "already used". */
object VersionNameRules {
    /** The Indonesian error for [raw], or null when it is a free, valid name among [existing] versions. */
    fun check(raw: String, existing: Collection<String>): String? {
        val clean = try {
            Library.validateVersionName(raw)
        } catch (e: LibraryException) {
            return e.message
        }
        return if (existing.any { it.equals(clean, ignoreCase = true) }) "Nama \"$clean\" sudah dipakai. Pilih nama lain." else null
    }

    /** `edit 1`, `edit 2`, ... the first one not in [existing] (as `Library.defaultVersionName`, without the disk). */
    fun nextDefault(existing: Collection<String>): String {
        val used = existing.map { it.lowercase() }.toSet()
        var i = 1
        while ("edit $i" in used) i++
        return "edit $i"
    }
}
