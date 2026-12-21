package com.fewz.midiplayer.practice

import com.fewz.midi.Hand
import com.fewz.midiplayer.note
import com.fewz.midiplayer.roll.PitchRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test

class RangeFoldTest {
    private val kb61 = PitchRange(36, 96) // C2..C7

    @Test fun belowMovesUpByOctaves() {
        val r = RangeFold.fold(listOf(note(24, 0.0, 1.0), note(12, 2.0, 3.0)), kb61)
        assertEquals(listOf(36, 36), r.notes.map { it.pitch })
        assertEquals(2, r.movedCount)
    }

    @Test fun aboveMovesDown() {
        val r = RangeFold.fold(listOf(note(97, 0.0, 1.0), note(108, 1.0, 2.0)), kb61)
        assertEquals(listOf(85, 96), r.notes.map { it.pitch })
        assertEquals(2, r.movedCount)
    }

    @Test fun inRangeUnchanged() {
        val notes = listOf(note(36, 0.0, 1.0), note(60, 0.0, 1.0), note(96, 0.0, 1.0))
        val r = RangeFold.fold(notes, kb61)
        assertSame(notes, r.notes)
        assertEquals(0, r.movedCount)
    }

    @Test fun exactlyThirteenKeys() {
        val kb = PitchRange(60, 72)
        assertEquals(60, RangeFold.foldPitch(48, kb))
        assertEquals(61, RangeFold.foldPitch(25, kb)) // 25 + 36
        assertEquals(72, RangeFold.foldPitch(84, kb))
        assertEquals(71, RangeFold.foldPitch(107, kb)) // 107 - 36
        for (p in 0..127) assertEquals(true, RangeFold.foldPitch(p, kb) in 60..72)
    }

    @Test fun tooSmallRangeLeavesPitch() {
        assertEquals(20, RangeFold.foldPitch(20, PitchRange(60, 70)))
    }

    @Test fun sameHandOverlapMerged() {
        // A1 (33) folds onto A2 (45) while A2 already sounds
        val r = RangeFold.fold(listOf(note(45, 0.0, 2.0), note(33, 1.0, 3.0)), kb61)
        assertEquals(1, r.notes.size)
        assertEquals(45, r.notes[0].pitch)
        assertEquals(0.0, r.notes[0].start, 1e-9)
        assertEquals(3.0, r.notes[0].end, 1e-9)
        assertEquals(1, r.movedCount)
    }

    @Test fun differentHandsKept() {
        val r = RangeFold.fold(listOf(note(45, 0.0, 2.0, Hand.RIGHT), note(33, 1.0, 3.0, Hand.LEFT)), kb61)
        assertEquals(2, r.notes.size)
        assertEquals(setOf(45), r.notes.map { it.pitch }.toSet())
    }

    @Test fun repeatedNoteNotMerged() {
        val r = RangeFold.fold(listOf(note(45, 0.0, 1.0), note(33, 1.0, 2.0)), kb61)
        assertEquals(2, r.notes.size)
    }

    @Test fun songsOwnOverlapKeptWhenNothingInvolved() {
        val r = RangeFold.fold(listOf(note(60, 0.0, 2.0), note(60, 1.0, 3.0), note(20, 0.0, 1.0)), kb61)
        assertEquals(3, r.notes.size)
        assertEquals(1, r.movedCount)
    }

    @Test fun rollRangeStaysInKeyboard() {
        val notes = listOf(note(36, 0.0, 1.0), note(96, 0.0, 1.0))
        assertEquals(kb61, RangeFold.rollRange(notes, kb61))
        val narrow = listOf(note(60, 0.0, 1.0), note(62, 0.0, 1.0))
        val r = RangeFold.rollRange(narrow, kb61)
        assertEquals(true, r.lo >= 36 && r.hi <= 96)
    }

    @Test fun rollRangeBlackEndExtendsToWhite() {
        val kb = PitchRange(37, 97) // C#2..C#7
        val r = RangeFold.rollRange(listOf(note(37, 0.0, 1.0), note(97, 0.0, 1.0)), kb)
        assertEquals(36, r.lo)
        assertEquals(98, r.hi)
    }
}
