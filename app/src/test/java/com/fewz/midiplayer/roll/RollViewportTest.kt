package com.fewz.midiplayer.roll

import com.fewz.midi.Hand
import com.fewz.midi.Note
import org.junit.Assert.assertEquals
import org.junit.Test

class RollViewportTest {
    private val layout = RollLayout.create(800f, 500f, PitchRange(48, 84), 56f, 110f)

    @Test fun timeAtHitLineIsFallHeight() {
        val vp = RollViewport(layout, time = 10.0, windowSeconds = 3.0)
        assertEquals(layout.fallHeight, vp.yOfTime(10.0), 1e-3f)
        assertEquals(0f, vp.yOfTime(13.0), 1e-3f) // the top shows `window` seconds ahead
        assertEquals(10.0, vp.fromTime, 0.0)
        assertEquals(13.0, vp.toTime, 0.0)
    }

    @Test fun laterNotesAreHigher() {
        val vp = RollViewport(layout, 0.0, 5.0)
        assertEquals(true, vp.yOfTime(2.0) < vp.yOfTime(1.0))
    }

    @Test fun roundTrip() {
        val vp = RollViewport(layout, 4.25, 3.0)
        for (t in listOf(4.25, 5.0, 6.7, 7.0)) assertEquals(t, vp.timeOfY(vp.yOfTime(t)), 1e-4)
    }

    @Test fun pixelsPerSecond() {
        val vp = RollViewport(layout, 0.0, 2.0)
        assertEquals(layout.fallHeight / 2, vp.pixelsPerSecond, 1e-3f)
    }

    private fun source(vararg n: Triple<Int, Double, Double>) =
        SortedNoteSource(n.map { Note(it.first, it.second, it.third, 80, Hand.RIGHT) })

    private fun visible(s: RollNoteSource, from: Double, to: Double): List<Int> {
        val out = ArrayList<Int>()
        s.forEachInWindow(from, to) { out += it.pitch }
        return out
    }

    @Test fun windowFindsOverlappingNotes() {
        val s = source(
            Triple(60, 0.0, 1.0), Triple(61, 2.0, 3.0), Triple(62, 4.0, 5.0), Triple(63, 10.0, 11.0),
        )
        assertEquals(listOf(61, 62), visible(s, 2.5, 4.5))
        assertEquals(listOf(60), visible(s, 0.5, 1.5))
        assertEquals(emptyList<Int>(), visible(s, 6.0, 9.0))
    }

    @Test fun longNoteStartingBeforeTheWindowIsFound() {
        val s = source(Triple(40, 0.0, 30.0), Triple(60, 1.0, 1.5), Triple(61, 20.0, 21.0))
        assertEquals(listOf(40, 61), visible(s, 20.5, 22.0))
    }

    @Test fun touchingEdgesAreNotVisible() {
        val s = source(Triple(60, 0.0, 1.0), Triple(61, 3.0, 4.0))
        assertEquals(emptyList<Int>(), visible(s, 1.0, 3.0)) // ends exactly at from, starts exactly at to
    }

    @Test fun emptySource() {
        assertEquals(emptyList<Int>(), visible(SortedNoteSource(emptyList()), 0.0, 10.0))
    }
}
