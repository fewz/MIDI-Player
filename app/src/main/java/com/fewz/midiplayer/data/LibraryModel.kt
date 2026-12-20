package com.fewz.midiplayer.data

import com.fewz.midi.HandSource
import com.fewz.midi.Song

/** Why a library operation failed. The [LibraryException.message] is Indonesian and meant for the user. */
enum class LibraryError {
    NOT_MIDI, NO_NOTES, TOO_BIG,
    NAME_EMPTY, NAME_TOO_LONG, NAME_INVALID, NAME_RESERVED, NAME_EXISTS,
    NOT_FOUND, IO,
}

class LibraryException(val error: LibraryError, message: String, cause: Throwable? = null) :
    Exception(message, cause)

/** One saved version ("Save as") of a song. [name] is also the file name without `.mid`. */
data class VersionEntry(val name: String, val modifiedAt: Long, val sizeBytes: Long)

/**
 * A song in the library, as shown in the list. [lastHandChoice] is the name of the player's hand
 * choice (`UserHands.name`, e.g. "RIGHT") or null when never chosen. [versions] newest first.
 */
data class SongEntry(
    val id: String,
    val title: String,
    val importedAt: Long,
    val handSource: HandSource,
    val noteCount: Int,
    val durationSeconds: Double,
    val lastHandChoice: String?,
    val versions: List<VersionEntry>,
    val hasDraft: Boolean,
)

/**
 * The editor's autosave: the notes being edited ([song]), and which file they came from
 * ([baseVersion] = version name, null = the original). Never overwrites the original or a version.
 */
data class Draft(val song: Song, val baseVersion: String?, val savedAt: Long)
