package com.fewz.midi

/** Which hand plays a note. */
enum class Hand { RIGHT, LEFT }

/** A note in seconds. [pitch] and [velocity] are 0..127. */
data class Note(
    val pitch: Int,
    val start: Double,
    val end: Double,
    val velocity: Int,
    val hand: Hand,
) {
    val duration: Double get() = end - start
}

/** A control change in seconds; in practice the sustain pedal (controller 64). */
data class ControlChange(val time: Double, val controller: Int, val value: Int) {
    companion object {
        const val SUSTAIN = 64
    }
}

/** How the hands of a [Song] were decided when it was read. */
enum class HandSource {
    /** Tracks named "Right Hand" / "Left Hand" (or right/left/kanan/kiri). */
    TRACK_NAMES,

    /** Exactly two tracks with notes: first right, second left. */
    TWO_TRACKS,

    /** Split by pitch: >= 60 right, below left. */
    PITCH_SPLIT,

    /** The song was built in code or edited, not read from a file. */
    MANUAL,
}

/** [notes] sorted by start then pitch; [pedal] sorted by time. Times in seconds. */
data class Song(
    val notes: List<Note>,
    val pedal: List<ControlChange> = emptyList(),
    val handSource: HandSource = HandSource.MANUAL,
)

/** Thrown for input that is not a valid or complete Standard MIDI File. */
class MidiFormatException(message: String) : Exception(message)
