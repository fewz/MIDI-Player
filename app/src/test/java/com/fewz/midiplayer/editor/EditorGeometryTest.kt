package com.fewz.midiplayer.editor

import com.fewz.midi.Hand
import com.fewz.midiplayer.roll.PitchRange
import com.fewz.midiplayer.roll.RollLayout
import com.fewz.midiplayer.roll.RollViewport
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import com.fewz.midiplayer.note
import com.fewz.midiplayer.songOf

class EditorGeometryTest {
    private val layout = RollLayout.create(1000f, 600f, PitchRange(48, 84), 56f, 110f)
    private val vp = RollViewport(layout, time = 0.0, windowSeconds = 5.0) // fallHeight / 5 px per second
    private val dp = 1f

    private fun state(vararg n: com.fewz.midi.Note, selected: Boolean = false): EditorState {
        val s = EditorState.open(songOf(*n))
        return if (selected) s.selectAll() else s
    }

    private fun xOf(pitch: Int) = layout.keys.centerX(pitch)

    // ---- handles --------------------------------------------------------------------------------

    @Test fun tallBarKeepsHandlesInside() {
        val h = HandleGeometry.of(100f, 200f, dp) // 100 px tall >= 48 dp
        assertEquals(108f, h.topCenterY, 0f)
        assertEquals(192f, h.bottomCenterY, 0f)
        assertEquals(84f..124f, h.topHit)
        assertEquals(176f..216f, h.bottomHit)
    }

    @Test fun shortBarPutsHandlesOutside() {
        val h = HandleGeometry.of(100f, 120f, dp) // 20 px < 48 dp
        assertEquals(88f, h.topCenterY, 0f)
        assertEquals(132f, h.bottomCenterY, 0f)
        assertEquals(60f..102f, h.topHit)
        assertEquals(118f..160f, h.bottomHit)
        // the body between the two hit areas stays grabbable
        assertFalse(110f in h.topHit)
        assertFalse(110f in h.bottomHit)
    }

    @Test fun handleSizesScaleWithDensity() {
        val h = HandleGeometry.of(0f, 200f, 2f) // 100 dp tall
        assertEquals(16f, h.topCenterY, 0f)
        assertEquals(-32f..48f, h.topHit)
    }

    // ---- hit testing ----------------------------------------------------------------------------

    @Test fun handleOfASelectedNoteBeatsEverything() {
        val s = state(note(60, 1.0, 1.2), selected = true) // short bar: handles outside
        val r = NoteBars.rect(vp, s.notes[0], dp)!!
        val top = HandleGeometry.of(r.top, r.bottom, dp).topCenterY
        val hit = EditorHitTest.hit(r.centerX, top, vp, s, dp, handles = true)
        assertEquals(EditorHit.Handle(s.notes[0].id, top = true), hit)
        val bottom = HandleGeometry.of(r.top, r.bottom, dp).bottomCenterY
        assertEquals(EditorHit.Handle(s.notes[0].id, top = false), EditorHitTest.hit(r.centerX, bottom, vp, s, dp, handles = true))
    }

    @Test fun noHandlesWhilePlaying() {
        val s = state(note(60, 1.0, 1.2), selected = true)
        val r = NoteBars.rect(vp, s.notes[0], dp)!!
        val top = HandleGeometry.of(r.top, r.bottom, dp).topCenterY
        assertEquals(EditorHit.Empty, EditorHitTest.hit(r.centerX, top - 30f, vp, s, dp, handles = false))
    }

    @Test fun unselectedNotesHaveNoHandles() {
        val s = state(note(60, 1.0, 3.0))
        val r = NoteBars.rect(vp, s.notes[0], dp)!!
        val hit = EditorHitTest.hit(r.centerX, r.top - 6f, vp, s, dp, handles = true)
        assertTrue(hit is EditorHit.UnselectedNote) // within the 8 dp tolerance above the bar
    }

    @Test fun tapOnTheBarSelectsItAndOutsideTheSlopIsEmpty() {
        val s = state(note(60, 1.0, 3.0))
        val y = vp.yOfTime(2.0)
        assertTrue(EditorHitTest.hit(xOf(60), y, vp, s, dp, true) is EditorHit.UnselectedNote)
        assertEquals(EditorHit.Empty, EditorHitTest.hit(xOf(60) + 3 * layout.keys.whiteWidth, y, vp, s, dp, true))
    }

    @Test fun nearMissWithinTheToleranceHitsTheNearestNote() {
        val s = state(note(64, 1.0, 3.0)) // E4: no black key to its right
        val y = vp.yOfTime(2.0)
        val edge = layout.keys.x(64) + layout.keys.whiteWidth // right edge of the key
        assertTrue(EditorHitTest.hit(edge + 10f, y, vp, s, dp, true) is EditorHit.UnselectedNote) // 12 dp slop
        assertEquals(EditorHit.Empty, EditorHitTest.hit(edge + 30f, y, vp, s, dp, true))
    }

    @Test fun belowTheHitLineIsTheKeyboard() {
        val s = state(note(60, 0.0, 3.0))
        assertEquals(EditorHit.Keyboard, EditorHitTest.hit(xOf(60), layout.fallHeight + 5f, vp, s, dp, true))
    }

    @Test fun selectedNoteBodyIsReportedAsSelected() {
        val s = state(note(60, 1.0, 3.0), selected = true)
        val y = vp.yOfTime(2.0) // middle of a tall bar: no handle there
        assertEquals(EditorHit.SelectedNote(s.notes[0].id), EditorHitTest.hit(xOf(60), y, vp, s, dp, true))
    }

    @Test fun blackNoteWinsWhereItOverlapsAWhiteKey() {
        val s = state(note(61, 1.0, 3.0), note(60, 1.0, 3.0))
        val y = vp.yOfTime(2.0)
        val hit = EditorHitTest.hit(xOf(61), y, vp, s, dp, true) as EditorHit.UnselectedNote
        assertEquals(61, s.notes.first { it.id == hit.noteId }.pitch)
    }

    // ---- gesture classification -----------------------------------------------------------------

    @Test fun dragKindByWhereTheFingerWentDown() {
        assertEquals(DragKind.RESIZE_END, GestureRules.dragKind(EditorHit.Handle(1, true), false))
        assertEquals(DragKind.RESIZE_START, GestureRules.dragKind(EditorHit.Handle(1, false), false))
        assertEquals(DragKind.MOVE, GestureRules.dragKind(EditorHit.SelectedNote(1), false))
        assertEquals(DragKind.SCROLL, GestureRules.dragKind(EditorHit.UnselectedNote(1), false))
        assertEquals(DragKind.SCROLL, GestureRules.dragKind(EditorHit.Empty, false))
        assertEquals(DragKind.NONE, GestureRules.dragKind(EditorHit.Keyboard, false))
    }

    @Test fun whilePlayingOnlyATouchOnANotePausesAtOnce() {
        assertTrue(GestureRules.pausesOnTouch(EditorHit.SelectedNote(1)))
        assertTrue(GestureRules.pausesOnTouch(EditorHit.UnselectedNote(1)))
        assertFalse(GestureRules.pausesOnTouch(EditorHit.Empty))
        assertFalse(GestureRules.pausesOnTouch(EditorHit.Keyboard))
        assertFalse(GestureRules.pausesOnTouch(EditorHit.Handle(1, true)))
    }

    @Test fun whilePlayingEveryDragScrolls() {
        assertEquals(DragKind.SCROLL, GestureRules.dragKind(EditorHit.SelectedNote(1), true))
        assertEquals(DragKind.SCROLL, GestureRules.dragKind(EditorHit.Handle(1, true), true))
    }

    @Test fun longPressBoxesOnlyOnEmptySpaceOrAnUnselectedNote() {
        assertTrue(GestureRules.longPressBoxes(EditorHit.Empty, false))
        assertTrue(GestureRules.longPressBoxes(EditorHit.UnselectedNote(1), false))
        assertFalse(GestureRules.longPressBoxes(EditorHit.SelectedNote(1), false))
        assertFalse(GestureRules.longPressBoxes(EditorHit.Handle(1, true), false))
        assertFalse(GestureRules.longPressBoxes(EditorHit.Empty, true))
    }

    @Test fun tapKinds() {
        assertEquals(TapKind.NOTE, GestureRules.tapKind(EditorHit.SelectedNote(1), false))
        assertEquals(TapKind.NOTE, GestureRules.tapKind(EditorHit.UnselectedNote(1), false))
        assertEquals(TapKind.EMPTY, GestureRules.tapKind(EditorHit.Empty, false))
        assertEquals(TapKind.PLAY_KEY, GestureRules.tapKind(EditorHit.Keyboard, false))
        assertEquals(TapKind.PLAY_KEY, GestureRules.tapKind(EditorHit.Keyboard, true))
        assertEquals(TapKind.PAUSE, GestureRules.tapKind(EditorHit.Empty, true))
        assertEquals(TapKind.PAUSE, GestureRules.tapKind(EditorHit.UnselectedNote(1), true))
        assertEquals(TapKind.NONE, GestureRules.tapKind(EditorHit.Handle(1, true), false))
    }

    // ---- bar geometry ---------------------------------------------------------------------------

    @Test fun shortNotesAreDrawnAtLeastFourDpTall() {
        val s = state(note(60, 1.0, 1.01))
        val r = NoteBars.rect(vp, s.notes[0], 1f)!!
        assertEquals(4f, r.bottom - r.top, 1e-3f)
    }

    @Test fun barEdgesVisibility() {
        val long = state(note(60, 1.0, 30.0)).notes[0]
        val r = NoteBars.rect(vp, long, dp)!!
        assertFalse(r.topVisible) // the end is far above the view
        assertTrue(r.bottomVisible)
        val started = state(note(60, -0.0, 2.0)).notes[0]
        val vp2 = RollViewport(layout, 1.0, 5.0) // the note began before the hit line
        val r2 = NoteBars.rect(vp2, started, dp)!!
        assertFalse(r2.bottomVisible)
        assertTrue(r2.topVisible)
    }

    @Test fun noteOffTheKeyboardOrAboveTheViewHasNoRect() {
        val s = state(note(100, 1.0, 2.0), note(60, 20.0, 21.0))
        assertNull(NoteBars.rect(vp, s.notes.first { it.pitch == 100 }, dp))
        assertNull(NoteBars.rect(vp, s.notes.first { it.pitch == 60 }, dp))
        assertNotNull(NoteBars.rect(vp, 60, 1.0, 2.0, dp))
    }

    @Test fun handsAreKept() {
        val s = state(note(60, 1.0, 2.0, Hand.LEFT))
        assertEquals(Hand.LEFT, s.notes[0].hand)
    }
}
