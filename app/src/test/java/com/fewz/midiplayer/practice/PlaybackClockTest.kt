package com.fewz.midiplayer.practice

import com.fewz.midi.Hand
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackClockTest {
    @Test fun speedSnapsToFive() {
        assertEquals(100, Speed.snap(100f))
        assertEquals(75, Speed.snap(74f))
        assertEquals(80, Speed.snap(77.6f))
        assertEquals(25, Speed.snap(3f))
        assertEquals(150, Speed.snap(400f))
        assertEquals(0.5, Speed.factor(50), 1e-9)
    }

    @Test fun advanceScalesWithSpeed() {
        assertEquals(1.5, ClockMath.advance(1.0, 0.25, 2.0, 10.0), 1e-9)
        assertEquals(1.125, ClockMath.advance(1.0, 0.25, 0.5, 10.0), 1e-9)
    }

    @Test fun advanceStopsAtTheEnd() {
        assertEquals(10.0, ClockMath.advance(9.9, 1.0, 1.0, 10.0), 1e-9)
    }

    @Test fun reconcileSlewsSmallDifferences() {
        assertEquals(1.001, ClockMath.reconcile(1.0, 1.01), 1e-9)
    }

    @Test fun reconcileJumpsOnBigDifferences() {
        assertEquals(2.0, ClockMath.reconcile(1.0, 2.0), 1e-9)
        assertEquals(0.5, ClockMath.reconcile(1.0, 0.5), 1e-9)
    }

    @Test fun scrubUpIsForwardByDefault() {
        // 100 px per second: a drag of 50 px up (dy = -50) moves 0.5 s forward
        assertEquals(5.5, ClockMath.scrub(5.0, -50f, 100f, 60.0), 1e-9)
        assertEquals(4.5, ClockMath.scrub(5.0, 50f, 100f, 60.0), 1e-9)
        assertEquals(4.5, ClockMath.scrub(5.0, -50f, 100f, 60.0, upIsForward = false), 1e-9)
    }

    @Test fun scrubIsClamped() {
        assertEquals(0.0, ClockMath.scrub(0.2, 500f, 100f, 60.0), 1e-9)
        assertEquals(60.0, ClockMath.scrub(59.9, -500f, 100f, 60.0), 1e-9)
    }

    @Test fun zoomWindowIsClamped() {
        assertEquals(1.5, ClockMath.zoomWindow(3.0, 2f, 1.0, 10.0), 1e-9)   // fingers apart: fewer seconds
        assertEquals(1.0, ClockMath.zoomWindow(3.0, 10f, 1.0, 10.0), 1e-9)
        assertEquals(10.0, ClockMath.zoomWindow(8.0, 0.5f, 1.0, 10.0), 1e-9)
    }

    @Test fun otherHandIsDimmedOnlyWhenPlayingOneHand() {
        assertEquals(0.5f, PracticeLook.noteAlpha(UserHands.RIGHT, Hand.LEFT), 0f)
        assertEquals(1f, PracticeLook.noteAlpha(UserHands.RIGHT, Hand.RIGHT), 0f)
        assertEquals(0.5f, PracticeLook.noteAlpha(UserHands.LEFT, Hand.RIGHT), 0f)
        assertEquals(1f, PracticeLook.noteAlpha(UserHands.BOTH, Hand.LEFT), 0f)
        assertEquals(1f, PracticeLook.noteAlpha(UserHands.NONE, Hand.RIGHT), 0f)
    }
}
