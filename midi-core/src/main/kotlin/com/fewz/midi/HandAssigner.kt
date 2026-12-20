package com.fewz.midi

/** Decides the hand of each note of a file that has no hand information of its own. */
object HandAssigner {
    /** Notes at or above this pitch (middle C) go to the right hand when splitting by pitch. */
    const val SPLIT_PITCH = 60

    class Result(val hands: List<Hand>, val source: HandSource)

    /**
     * @param noteTracks track index of each note
     * @param pitches pitch of each note
     * @param trackNames track name by track index (missing = no name)
     */
    fun assign(noteTracks: List<Int>, pitches: List<Int>, trackNames: Map<Int, String>): Result {
        val tracksWithNotes = noteTracks.distinct().sorted()

        // Rule 1: track names.
        val byName = tracksWithNotes.associateWith { handFromName(trackNames[it]) }.filterValues { it != null }
        if (byName.isNotEmpty()) {
            val hasRight = byName.containsValue(Hand.RIGHT)
            val hasLeft = byName.containsValue(Hand.LEFT)
            val hands = noteTracks.mapIndexed { i, t ->
                byName[t] ?: when {
                    hasRight && !hasLeft -> Hand.LEFT // the other hand
                    hasLeft && !hasRight -> Hand.RIGHT
                    else -> byPitch(pitches[i])
                }
            }
            return Result(hands, HandSource.TRACK_NAMES)
        }

        // Rule 2: exactly two tracks with notes.
        if (tracksWithNotes.size == 2) {
            val first = tracksWithNotes[0]
            return Result(noteTracks.map { if (it == first) Hand.RIGHT else Hand.LEFT }, HandSource.TWO_TRACKS)
        }

        // Rule 3: split by pitch.
        return Result(pitches.map(::byPitch), HandSource.PITCH_SPLIT)
    }

    private fun byPitch(pitch: Int) = if (pitch >= SPLIT_PITCH) Hand.RIGHT else Hand.LEFT

    private fun handFromName(name: String?): Hand? {
        if (name == null) return null
        val n = name.lowercase()
        val right = "right" in n || "kanan" in n
        val left = "left" in n || "kiri" in n
        return when {
            right && !left -> Hand.RIGHT
            left && !right -> Hand.LEFT
            else -> null
        }
    }
}
