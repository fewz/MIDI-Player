package com.fewz.midiplayer.practice

import com.fewz.midiplayer.practice.Checkpoints.AddResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CheckpointsTest {
    @Test fun addKeepsSortedAndReturnsIndex() {
        val r = Checkpoints.add(listOf(10.0, 30.0), 20.0) as AddResult.Added
        assertEquals(listOf(10.0, 20.0, 30.0), r.list)
        assertEquals(1, r.index)
    }

    @Test fun addRefusesTooCloseAndFull() {
        assertEquals(AddResult.TooClose, Checkpoints.add(listOf(10.0), 10.6))
        assertEquals(AddResult.TooClose, Checkpoints.add(listOf(10.0), 9.4))
        val full = (0 until Checkpoints.MAX_COUNT).map { it * 5.0 }
        assertEquals(AddResult.Full, Checkpoints.add(full, 1000.0))
    }

    @Test fun removeByIndex() {
        assertEquals(listOf(10.0, 30.0), Checkpoints.remove(listOf(10.0, 20.0, 30.0), 1))
        assertEquals(listOf(10.0), Checkpoints.remove(listOf(10.0), 5))
    }

    @Test fun sanitizeDropsBadAndCloseValues() {
        assertEquals(listOf(1.0, 3.0), Checkpoints.sanitize(listOf(3.0, Double.NaN, -1.0, 1.0, 3.5)))
    }

    @Test fun jumpTargetHasLeadInClampedAtZero() {
        assertEquals(8.0, Checkpoints.jumpTarget(10.0), 1e-9)
        assertEquals(0.0, Checkpoints.jumpTarget(1.0), 1e-9)
    }

    @Test fun sections() {
        val cp = listOf(10.0, 20.0)
        assertEquals(0.0, Checkpoints.sectionStart(cp, 5.0), 1e-9)
        assertEquals(10.0, Checkpoints.sectionStart(cp, 10.0), 1e-9)
        assertEquals(20.0, Checkpoints.sectionStart(cp, 25.0), 1e-9)
        assertEquals(10.0, Checkpoints.sectionEnd(cp, 0.0, 60.0), 1e-9)
        assertEquals(20.0, Checkpoints.sectionEnd(cp, 10.0, 60.0), 1e-9)
        assertEquals(60.0, Checkpoints.sectionEnd(cp, 20.0, 60.0), 1e-9)
    }

    @Test fun loopFromSurvivesLeadInBeforeTheMark() {
        // after looping back the clock is at 8 s (inside section 0..10) but the section stays 10..20
        val cp = listOf(10.0, 20.0)
        assertEquals(10.0, Checkpoints.keepSection(cp, 10.0, 8.0), 1e-9)
        assertFalse(Checkpoints.loopReached(cp, 10.0, 8.0, 60.0))
        assertTrue(Checkpoints.loopReached(cp, 10.0, 20.0, 60.0))
    }

    @Test fun addingAtTheClockMovesTheSectionInsteadOfLoopingAtOnce() {
        // looping 10..20, clock at 15, a checkpoint is added at 15
        val cp = listOf(10.0, 15.0, 20.0)
        val from = Checkpoints.keepSection(cp, 10.0, 15.0)
        assertEquals(15.0, from, 1e-9)
        assertFalse(Checkpoints.loopReached(cp, from, 15.0, 60.0))
    }

    @Test fun deletedSectionStartFallsBackToTheClock() {
        assertEquals(0.0, Checkpoints.keepSection(listOf(20.0), 10.0, 15.0), 1e-9)
    }

    @Test fun lastSectionLoopsAtSongEnd() {
        assertTrue(Checkpoints.loopReached(listOf(10.0), 10.0, 60.0, 60.0))
    }

    @Test fun groupsMergeCloseMarkersAndSkipPastEnd() {
        val g = Checkpoints.groups(listOf(10.0, 11.0, 50.0, 120.0), 100.0, 0.05f)
        assertEquals(2, g.size)
        assertEquals(0, g[0].first); assertEquals(1, g[0].last)
        assertEquals(0.105f, g[0].fraction, 1e-4f)
        assertTrue(g[1].single); assertEquals(2, g[1].first)
    }

    @Test fun groupsEmpty() {
        assertTrue(Checkpoints.groups(emptyList(), 100.0, 0.05f).isEmpty())
        assertTrue(Checkpoints.groups(listOf(1.0), 0.0, 0.05f).isEmpty())
    }
}
