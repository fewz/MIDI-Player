package com.fewz.midiplayer.practice

import com.fewz.midi.Hand
import com.fewz.midiplayer.note
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PracticeEngineTest {
    private val eps = 1e-9

    // Right: C4 1.0-1.5, E4 2.0-2.5, chord G4+B4 3.0-3.5 (B4 30 ms later). Left: C3 0.0-4.0.
    private val song = listOf(
        note(60, 1.0, 1.5), note(64, 2.0, 2.5), note(67, 3.0, 3.5), note(71, 3.03, 3.5),
        note(48, 0.0, 4.0, Hand.LEFT),
    )

    private fun engine(hands: UserHands, wait: Boolean = false, notes: List<com.fewz.midi.Note> = song) =
        PracticeEngine(notes, hands, wait)

    // ---- hands ----

    @Test fun userHandsPlays() {
        assertTrue(UserHands.RIGHT.plays(Hand.RIGHT)); assertFalse(UserHands.RIGHT.plays(Hand.LEFT))
        assertTrue(UserHands.LEFT.plays(Hand.LEFT)); assertFalse(UserHands.LEFT.plays(Hand.RIGHT))
        assertTrue(UserHands.BOTH.plays(Hand.LEFT) && UserHands.BOTH.plays(Hand.RIGHT))
        assertFalse(UserHands.NONE.plays(Hand.LEFT) || UserHands.NONE.plays(Hand.RIGHT))
    }

    @Test fun appPlaysTheOtherHandAutomatically() {
        val e = engine(UserHands.RIGHT)
        val f0 = e.update(0.0)
        assertEquals(listOf(48), f0.autoOn.map { it.pitch }) // left hand starts at 0
        val f1 = e.update(3.0)
        assertTrue(f1.autoOn.isEmpty()) // right-hand notes are the user's
        assertTrue(f1.autoOff.isEmpty())
        val f2 = e.update(4.0)
        assertEquals(listOf(48), f2.autoOff.map { it.pitch })
    }

    @Test fun leftHandUserMeansAppPlaysRight() {
        val e = engine(UserHands.LEFT)
        val on = (0..40).flatMap { e.update(it / 10.0).autoOn }.map { it.pitch }
        assertEquals(listOf(60, 64, 67, 71), on)
    }

    @Test fun listenModeAppPlaysEverythingInOrder() {
        val e = engine(UserHands.NONE)
        val on = ArrayList<Int>()
        val off = ArrayList<Int>()
        var t = 0.0
        while (t <= 4.5) {
            val f = e.update(t)
            on += f.autoOn.map { it.pitch }
            off += f.autoOff.map { it.pitch }
            t += 0.05
        }
        assertEquals(listOf(48, 60, 64, 67, 71), on)
        assertEquals(setOf(48, 60, 64, 67, 71), off.toSet())
        assertEquals(5, off.size)
    }

    @Test fun bothHandsMeansNothingAutomatic() {
        val e = engine(UserHands.BOTH)
        assertTrue((0..45).all { e.update(it / 10.0).autoOn.isEmpty() })
    }

    @Test fun autoNoteStartsExactlyOnce() {
        val e = engine(UserHands.RIGHT)
        e.update(0.0)
        repeat(5) { assertTrue(e.update(0.01 * (it + 1)).autoOn.isEmpty()) }
    }

    @Test fun seekStopsSoundingNotesAndDoesNotReplaySkipped() {
        val e = engine(UserHands.NONE)
        e.update(0.0); e.update(1.2) // C3 and C4 sounding
        e.seek(3.2)
        val f = e.update(3.2)
        assertEquals(setOf(48, 60), f.autoOff.map { it.pitch }.toSet())
        assertTrue(f.autoOn.isEmpty()) // nothing in between replayed; C3 spans the seek point and is not restarted
        assertTrue(e.update(4.1).autoOff.isEmpty()) // so it has nothing to stop either
    }

    @Test fun goingBackwardsCountsAsSeek() {
        val e = engine(UserHands.NONE)
        e.update(2.2)
        val f = e.update(0.5)
        assertTrue(f.autoOff.any { it.pitch == 48 })
        assertTrue(f.autoOn.none { it.pitch == 60 })
        assertEquals(listOf(60), e.update(1.1).autoOn.map { it.pitch })
    }

    @Test fun changingHandsStopsAppNotes() {
        val e = engine(UserHands.RIGHT)
        e.update(0.0); e.update(1.0)
        e.configure(UserHands.BOTH, false)
        val f = e.update(1.1)
        assertEquals(listOf(48), f.autoOff.map { it.pitch })
        assertTrue(f.autoOn.isEmpty())
    }

    // ---- wait mode ----

    @Test fun clockRunsFreelyUntilTheFirstExpectedChord() {
        val e = engine(UserHands.RIGHT, wait = true)
        for (t in listOf(0.0, 0.5, 0.99)) {
            val f = e.update(t)
            assertFalse(f.waiting); assertEquals(t, f.time, eps)
        }
    }

    @Test fun waitModeHoldsUntilAllExpectedKeysAreDown() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.update(0.5)
        val f = e.update(1.2) // clock passed the C4 at 1.0 without a key
        assertTrue(f.waiting)
        assertEquals(1.0, f.time, eps) // the clock must be held at the chord
        assertEquals(listOf(60), f.pendingChord.map { it.pitch })
        assertEquals(listOf(60), f.missing)
        // still held while time keeps coming
        assertEquals(1.0, e.update(5.0).time, eps)
        // press the key: the next update moves on
        e.noteOn(60, 1.0)
        val g = e.update(1.0)
        assertFalse(g.waiting)
        assertEquals(1.0, g.time, eps)
        val h = e.update(1.4)
        assertFalse(h.waiting); assertEquals(1.4, h.time, eps)
    }

    @Test fun wrongKeyDoesNotAdvance() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.update(1.0)
        e.noteOn(61, 1.0)
        val f = e.update(1.3)
        assertTrue(f.waiting)
        assertEquals(KeyKind.WRONG, f.keys[61]!!.kind)
        assertEquals(KeyKind.EXPECTED, f.keys[60]!!.kind)
        e.noteOff(61, 1.0)
        assertFalse(e.update(1.3).keys.containsKey(61))
    }

    @Test fun chordNeedsEveryKey() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.update(1.0); e.noteOn(60, 1.0); e.update(1.0); e.noteOff(60, 1.1)
        e.update(1.3)
        e.update(2.0); e.noteOn(64, 2.0); e.update(2.0); e.noteOff(64, 2.1)
        val f = e.update(3.2) // chord G4 + B4 (30 ms apart = one chord)
        assertTrue(f.waiting)
        assertEquals(3.0, f.time, eps)
        assertEquals(setOf(67, 71), f.pendingChord.map { it.pitch }.toSet())
        e.noteOn(67, 3.0)
        val g = e.update(3.0)
        assertTrue(g.waiting) // B4 is still missing
        assertEquals(listOf(71), g.missing)
        assertEquals(KeyKind.EXPECTED_HELD, g.keys[67]!!.kind)
        assertEquals(KeyKind.EXPECTED, g.keys[71]!!.kind)
        e.noteOn(71, 3.0)
        val h = e.update(3.0)
        assertFalse(h.waiting)
        assertTrue(h.missing.isEmpty())
        assertEquals(3.2, e.update(3.2).time, eps)
    }

    @Test fun chordWindowIs50ms() {
        val notes = listOf(note(60, 1.0, 2.0), note(64, 1.049, 2.0), note(67, 1.2, 2.0))
        val e = engine(UserHands.RIGHT, true, notes)
        val f = e.update(1.3)
        assertEquals(setOf(60, 64), f.pendingChord.map { it.pitch }.toSet())
        e.noteOn(60, 1.0); e.noteOn(64, 1.0)
        val g = e.update(1.3) // chord 1 done; G4 at 1.2 is its own chord
        assertTrue(g.waiting)
        assertEquals(1.2, g.time, eps)
        assertEquals(listOf(67), g.pendingChord.map { it.pitch })
    }

    @Test fun chordLongerThan50msIsSplit() {
        val notes = listOf(note(60, 1.0, 2.0), note(64, 1.06, 2.0))
        val e = engine(UserHands.RIGHT, true, notes)
        assertEquals(listOf(60), e.update(1.5).pendingChord.map { it.pitch })
    }

    @Test fun keyHeldEarlyCountsWhenTheClockArrives() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.noteOn(60, 0.9)
        e.update(0.9)
        val f = e.update(1.1)
        assertFalse(f.waiting)
        assertEquals(1.1, f.time, eps)
    }

    @Test fun repeatedNoteNeedsANewPress() {
        val notes = listOf(note(60, 1.0, 1.2), note(60, 2.0, 2.2))
        val e = engine(UserHands.RIGHT, true, notes)
        e.update(1.0); e.noteOn(60, 1.0)
        assertFalse(e.update(1.1).waiting)
        // key stays down: the second C4 must not pass by itself
        val f = e.update(2.5)
        assertTrue(f.waiting); assertEquals(2.0, f.time, eps)
        assertEquals(KeyKind.EXPECTED, f.keys[60]!!.kind)
        e.noteOff(60, 2.0); e.noteOn(60, 2.0)
        assertFalse(e.update(2.0).waiting)
    }

    @Test fun otherHandKeepsPlayingWhileWaitingUpToTheHold() {
        val e = engine(UserHands.RIGHT, wait = true)
        val seen = ArrayList<Int>()
        seen += e.update(0.0).autoOn.map { it.pitch }
        seen += e.update(1.2).autoOn.map { it.pitch } // held at 1.0
        assertEquals(listOf(48), seen)
        // no auto note ends while the song waits
        assertTrue(e.update(9.0).autoOff.isEmpty())
    }

    @Test fun autoNotesStartedOnlyWhenTheClockReachesThem() {
        val notes = listOf(note(60, 1.0, 1.5), note(48, 1.5, 2.0, Hand.LEFT))
        val e = engine(UserHands.RIGHT, true, notes)
        val f = e.update(2.0)
        assertTrue(f.waiting)
        assertTrue(f.autoOn.isEmpty()) // C3 at 1.5 is after the hold at 1.0
        e.noteOn(60, 1.0)
        assertEquals(listOf(48), e.update(1.6).autoOn.map { it.pitch })
    }

    @Test fun waitModeNeedsAHand() {
        val e = engine(UserHands.NONE, wait = true)
        assertFalse(e.canWait)
        val f = e.update(2.0)
        assertFalse(f.waiting)
        assertEquals(2.0, f.time, eps)
    }

    @Test fun waitModeOffNeverHolds() {
        val e = engine(UserHands.RIGHT, wait = false)
        val f = e.update(3.2)
        assertFalse(f.waiting)
        assertEquals(3.2, f.time, eps)
    }

    @Test fun togglingWaitModeKeepsPosition() {
        val e = engine(UserHands.RIGHT, wait = false)
        e.update(1.8)
        e.configure(UserHands.RIGHT, true)
        val f = e.update(1.9)
        assertFalse(f.waiting) // C4 at 1.0 was passed before: only later chords count
        val g = e.update(2.1)
        assertTrue(g.waiting); assertEquals(2.0, g.time, eps)
    }

    @Test fun seekBackReArmsChords() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.update(1.0); e.noteOn(60, 1.0); e.update(1.1); e.noteOff(60, 1.1)
        e.seek(0.5)
        val f = e.update(1.2)
        assertTrue(f.waiting); assertEquals(1.0, f.time, eps)
    }

    @Test fun seekPastAChordSkipsIt() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.seek(1.5)
        val f = e.update(1.8)
        assertFalse(f.waiting)
        assertEquals(1.8, f.time, eps)
    }

    @Test fun finishedSongDoesNotHang() {
        val e = engine(UserHands.RIGHT, wait = true)
        e.update(1.0); e.noteOn(60, 1.0); e.update(1.1); e.noteOff(60, 1.1)
        e.update(2.0); e.noteOn(64, 2.0); e.update(2.1); e.noteOff(64, 2.1)
        e.update(3.0); e.noteOn(67, 3.0); e.noteOn(71, 3.0)
        val f = e.update(10.0)
        assertFalse(f.waiting); assertEquals(10.0, f.time, eps)
    }

    // ---- key states ----

    @Test fun expectedKeyShowsWhileUserNoteSoundsInNormalMode() {
        val e = engine(UserHands.RIGHT)
        val f = e.update(1.2)
        val k = f.keys[60]!!
        assertEquals(KeyKind.EXPECTED, k.kind); assertEquals(Hand.RIGHT, k.hand)
        assertFalse(e.update(1.6).keys.containsKey(60)) // note over
        e.update(1.7)
        e.noteOn(60, 1.7)
        assertEquals(KeyKind.USER_PRESSED, e.update(1.8).keys[60]!!.kind) // nothing expected there
    }

    @Test fun correctKeyIsExpectedHeldWithPressTime() {
        val e = engine(UserHands.RIGHT)
        e.update(1.0)
        e.noteOn(60, 1.02)
        val k = e.update(1.1).keys[60]!!
        assertEquals(KeyKind.EXPECTED_HELD, k.kind)
        assertEquals(1.02, k.pressedAt!!, eps)
        assertEquals(Hand.RIGHT, k.hand)
    }

    @Test fun wrongKeyIsVioletOutsideWaitMode() {
        val e = engine(UserHands.RIGHT, wait = false)
        e.update(1.0)
        e.noteOn(61, 1.0)
        val f = e.update(1.1)
        assertEquals(KeyKind.USER_PRESSED, f.keys[61]!!.kind)
        assertNull(f.keys[61]!!.hand)
    }

    @Test fun appPlayedKeysAreMarked() {
        val e = engine(UserHands.RIGHT)
        val f = e.update(0.5)
        val k = f.keys[48]!!
        assertEquals(KeyKind.APP_PLAYING, k.kind)
        assertEquals(Hand.LEFT, k.hand)
        // the key the user presses on top of an app note shows as user-pressed
        e.noteOn(48, 0.5)
        assertEquals(KeyKind.USER_PRESSED, e.update(0.6).keys[48]!!.kind)
    }

    @Test fun releaseAllKeysClearsHeld() {
        val e = engine(UserHands.RIGHT)
        e.noteOn(61, 0.0)
        e.releaseAllKeys()
        assertFalse(e.update(0.1).keys.containsKey(61))
    }

    @Test fun emptySongIsHarmless() {
        val e = PracticeEngine(emptyList(), UserHands.BOTH, true)
        val f = e.update(5.0)
        assertFalse(f.waiting)
        assertTrue(f.keys.isEmpty())
    }

    // ---- silent lead-in (checkpoints) ----

    @Test fun quietLeadInIgnoresNotesBeforeTheCheckpoint() {
        // checkpoint at 2.0, lead-in from 0.5: C4 (1.0) and the left C3 (0.0) must stay silent and unlit
        val e = engine(UserHands.RIGHT, wait = true)
        e.seek(0.5, quietBefore = 2.0)
        val f1 = e.update(1.2)
        assertTrue(f1.autoOn.isEmpty())
        assertFalse(f1.waiting) // does not wait for C4 at 1.0
        assertNull(f1.keys[60])
        val f2 = e.update(2.0)
        assertTrue(f2.waiting) // waits for E4 at the checkpoint
        assertEquals(listOf(64), f2.missing)
    }

    @Test fun plainSeekEndsTheQuietLeadIn() {
        val e = engine(UserHands.RIGHT)
        e.seek(0.5, quietBefore = 2.0)
        e.seek(0.0)
        assertEquals(listOf(48), e.update(0.0).autoOn.map { it.pitch })
    }
}
