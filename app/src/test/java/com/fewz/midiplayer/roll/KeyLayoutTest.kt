package com.fewz.midiplayer.roll

import com.fewz.midi.Hand
import com.fewz.midi.Note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class KeyLayoutTest {
    @Test fun blackKeys() {
        listOf(22, 61, 63, 66, 68, 70).forEach { assertTrue("$it", isBlackKey(it)) }
        listOf(21, 60, 62, 64, 65, 67, 69, 71, 108).forEach { assertFalse("$it", isBlackKey(it)) }
    }

    @Test fun emptySongIsC3toC6() = assertEquals(PitchRange(48, 84), PitchRange.fit(null, null))

    @Test fun fitAddsMarginAndFourOctavesAndWhiteEnds() {
        val r = PitchRange.fit(60, 72) // margin gives 58..74, too small: grows to 48 semitones
        assertTrue(r.hi - r.lo >= 48)
        assertFalse(isBlackKey(r.lo))
        assertFalse(isBlackKey(r.hi))
        assertTrue(60 in r && 72 in r)
    }

    @Test fun fitKeepsWideSongsWithMargin() {
        val r = PitchRange.fit(30, 100) // 28..102, already wider than 4 octaves
        assertEquals(28, r.lo)
        assertEquals(103, r.hi) // 102 is F# (black): the end moves outwards to G
    }

    @Test fun fitStaysInsidePiano() {
        assertEquals(PitchRange(21, 108).let { it.lo to it.hi }, PitchRange.fit(21, 108).let { it.lo to it.hi })
        val low = PitchRange.fit(21, 30)
        assertTrue(low.lo >= PIANO_LOW)
        assertTrue(low.hi - low.lo >= 48)
        val high = PitchRange.fit(100, 108)
        assertTrue(high.hi <= PIANO_HIGH)
    }

    @Test fun fitEndsMoveOutwardsToWhiteKeys() {
        // 36+2 = 38 (D, white); use a note whose margin lands on a black key: 59 - 2 = 57 (A, white), 62 + 2 = 64
        val r = PitchRange.fit(58, 62) // 56 is G# (black) -> moves down to G (55) after growth rules
        assertFalse(isBlackKey(r.lo))
    }

    @Test fun fitFromNotesIgnoresOutOfPianoPitches() {
        val notes = listOf(Note(5, 0.0, 1.0, 80, Hand.RIGHT), Note(60, 0.0, 1.0, 80, Hand.RIGHT))
        val r = PitchRange.fit(notes)
        assertTrue(60 in r)
        assertTrue(r.lo >= PIANO_LOW)
    }

    @Test fun whiteKeyCount() {
        assertEquals(52, PitchRange.FULL.whiteKeyCount) // A0..C8 = 52 white keys
        assertEquals(22, PitchRange(48, 84).whiteKeyCount)
    }

    @Test fun layoutPositions() {
        val l = KeyLayout(PitchRange(60, 72), 700f) // C4..C5: 8 white keys
        assertEquals(87.5f, l.whiteWidth, 1e-4f)
        assertEquals(0f, l.x(60), 1e-4f)
        assertEquals(87.5f, l.x(62), 1e-4f)
        // C# is centred on the C | D boundary
        assertEquals(87.5f - l.blackWidth / 2, l.x(61), 1e-4f)
        assertEquals(87.5f * 7, l.x(72), 1e-3f)
        assertTrue(l.x(40).isNaN())
        assertEquals(0.6f * 87.5f, l.blackWidth, 1e-4f)
    }

    @Test fun pitchAtX() {
        val l = KeyLayout(PitchRange(60, 72), 700f)
        assertEquals(60, l.pitchAt(10f, blackZone = false))
        assertEquals(62, l.pitchAt(100f, blackZone = false))
        assertEquals(61, l.pitchAt(88f, blackZone = true)) // on the C# bar
        assertEquals(60, l.pitchAt(80f, blackZone = false)) // same x below the black keys is white C
        assertEquals(72, l.pitchAt(699f, blackZone = true))
        assertNull(l.pitchAt(-1f, false))
        assertNull(l.pitchAt(700f, false))
    }

    @Test fun keyboardHeight() {
        // 5.5 x white key, clamped 56..110, at most 28 % of the stage
        assertEquals(110f, KeyLayout.keyboardHeight(40f, 1000f, 56f, 110f), 1e-4f)
        assertEquals(60.5f, KeyLayout.keyboardHeight(11f, 1000f, 56f, 110f), 1e-4f)
        assertEquals(56f, KeyLayout.keyboardHeight(5f, 1000f, 56f, 110f), 1e-4f)
        assertEquals(84f, KeyLayout.keyboardHeight(40f, 300f, 56f, 110f), 1e-4f) // 28 % of 300
    }

    @Test fun rollLayoutSplitsStage() {
        val l = RollLayout.create(800f, 400f, PitchRange(48, 84), 56f, 110f)
        assertEquals(400f, l.fallHeight + l.keyboardHeight, 1e-3f)
        assertTrue(l.keyboardHeight <= 400f * 0.28f + 1e-3f)
        assertTrue(l.isOnKeyboard(l.fallHeight))
        assertFalse(l.isOnKeyboard(l.fallHeight - 1))
    }

    @Test fun keyboardTouchUsesBlackKeysOnlyOnTheirUpperPart() {
        val l = RollLayout.create(700f, 400f, PitchRange(60, 72), 56f, 110f)
        val x = 88f // on the C# bar horizontally
        assertEquals(61, l.keyAt(x, l.fallHeight + 5f))
        assertEquals(60, l.keyAt(80f, l.fallHeight + l.keyboardHeight - 2f))
    }
}
