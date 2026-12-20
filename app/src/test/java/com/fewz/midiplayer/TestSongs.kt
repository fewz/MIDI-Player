package com.fewz.midiplayer

import com.fewz.midi.Hand
import com.fewz.midi.Note
import com.fewz.midi.SmfWriter
import com.fewz.midi.Song

fun note(pitch: Int, start: Double, end: Double, hand: Hand = Hand.RIGHT, velocity: Int = 80) =
    Note(pitch, start, end, velocity, hand)

fun songOf(vararg notes: Note) = Song(notes.sortedWith(compareBy({ it.start }, { it.pitch })))

fun midiBytes(vararg notes: Note): ByteArray = SmfWriter.write(songOf(*notes))
