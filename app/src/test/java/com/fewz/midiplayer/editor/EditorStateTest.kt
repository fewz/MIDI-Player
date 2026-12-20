package com.fewz.midiplayer.editor

import com.fewz.midi.ControlChange
import com.fewz.midi.Hand
import com.fewz.midiplayer.note
import com.fewz.midiplayer.songOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorStateTest {
    private val eps = 1e-9

    /** C4 0-1 R, E4 1-2 R, G3 1-1.5 L, C3 3-4 L. Ids are 1..4 in start order. */
    private fun basic() = EditorState.open(
        songOf(note(60, 0.0, 1.0), note(64, 1.0, 2.0), note(55, 1.0, 1.5, Hand.LEFT, 60), note(48, 3.0, 4.0, Hand.LEFT, 100)),
    )

    private fun EditorState.byPitch(p: Int) = notes.single { it.pitch == p }
    private fun EditorState.sel(vararg pitches: Int) = copy(selection = pitches.map { byPitch(it).id }.toSet())
    private fun EditorState.pitches() = notes.map { it.pitch }

    // ---- selection ----

    @Test fun selectToggleClearAll() {
        var s = basic()
        assertEquals(0, s.selectionCount)
        s = s.select(s.byPitch(60).id)
        assertEquals(setOf(s.byPitch(60).id), s.selection)
        s = s.select(s.byPitch(64).id) // replaces
        assertEquals(setOf(s.byPitch(64).id), s.selection)
        s = s.toggle(s.byPitch(60).id)
        assertEquals(2, s.selectionCount)
        s = s.toggle(s.byPitch(64).id)
        assertEquals(setOf(s.byPitch(60).id), s.selection)
        assertEquals(4, s.selectAll().selectionCount)
        assertEquals(0, s.selectAll().clearSelection().selectionCount)
        assertEquals(s.selection, s.select(999).selection) // unknown id ignored
        assertFalse(s.select(s.byPitch(60).id).isDirty)
        assertFalse(s.selectAll().canUndo) // selection is not an undo step
    }

    @Test fun boxSelectByTimeAndPitchRange() {
        val s = basic()
        // time 0.5..1.2 touches C4, E4 and G3; pitch 54..61 touches G3 and C4 only
        val r = s.boxSelect(0.5, 1.2, 54.0, 61.0)
        assertEquals(setOf(60, 55), r.selectedNotes.map { it.pitch }.toSet())
        // order of corners does not matter
        assertEquals(r.selection, s.boxSelect(1.2, 0.5, 61.0, 54.0).selection)
        // a box that only touches by an edge selects nothing
        assertTrue(s.boxSelect(2.0, 3.0, 40.0, 70.0).selection.isEmpty())
        // keep adds to an existing selection
        val keep = s.sel(48).selection
        assertEquals(setOf(48, 60), s.boxSelect(0.1, 0.2, 59.6, 60.4, keep).selectedNotes.map { it.pitch }.toSet())
        // fractional key positions: 60.4 is still inside C4 (60 +- 0.5)
        assertEquals(1, s.boxSelect(0.1, 0.2, 60.4, 60.4).selectionCount)
        assertEquals(0, s.boxSelect(0.1, 0.2, 60.6, 61.0).selectionCount)
    }

    // ---- delete / hand / copy ----

    @Test fun deleteSelectedIsOneUndoStep() {
        val s = basic().sel(60, 64).deleteSelected()
        assertEquals(listOf(55, 48), s.pitches())
        assertEquals(0, s.selectionCount)
        assertTrue(s.isDirty)
        val u = s.undo()
        assertEquals(4, u.notes.size)
        assertFalse(u.isDirty)
    }

    @Test fun actionsWithoutSelectionDoNothing() {
        val s = basic()
        assertSame(s, s.deleteSelected())
        assertSame(s, s.switchHand())
        assertSame(s, s.copySelected())
        assertSame(s, s.cutSelected())
        assertSame(s, s.moveSelection(1, 1.0))
        assertSame(s, s.resizeEnd(1.0))
        assertSame(s, s.resizeStart(1.0))
        assertSame(s, s.nudge(1, 0.0))
        assertSame(s, s.paste(1.0)) // empty clipboard
        assertFalse(s.canUndo)
    }

    @Test fun switchHandSwapsOnlyTheSelection() {
        val s = basic().sel(60, 55).switchHand()
        assertEquals(Hand.LEFT, s.byPitch(60).hand)
        assertEquals(Hand.RIGHT, s.byPitch(55).hand)
        assertEquals(Hand.RIGHT, s.byPitch(64).hand)
        assertEquals(Hand.LEFT, s.byPitch(48).hand)
        assertEquals(setOf(60, 55), s.selectedNotes.map { it.pitch }.toSet()) // selection stays
        assertEquals(Hand.RIGHT, s.switchHand().byPitch(60).hand)
        assertEquals(Hand.RIGHT, s.undo().byPitch(60).hand)
    }

    @Test fun copyDoesNotChangeNotesOrHistory() {
        val s = basic().sel(60).copySelected()
        assertTrue(s.canPaste)
        assertFalse(s.canUndo)
        assertFalse(s.isDirty)
    }

    @Test fun cutIsCopyPlusDeleteInOneStep() {
        val s = basic().sel(64, 55).cutSelected()
        assertEquals(listOf(60, 48), s.pitches())
        assertTrue(s.canPaste)
        assertEquals(basic().notes, s.undo().notes) // one undo restores both
        assertFalse(s.undo().canUndo)
    }

    // ---- paste ----

    @Test fun pasteAtPlayheadKeepsSpacingPitchesAndHands() {
        // copy E4 (1.0-2.0 R) and G3 (1.0-1.5 L) and C3 (3.0-4.0 L): base = 1.0
        val s = basic().sel(64, 55, 48).copySelected().clearSelection().paste(10.004)
        assertEquals(7, s.notes.size)
        val pasted = s.selectedNotes
        assertEquals(3, pasted.size)
        // playhead rounded to 10 ms -> 10.00
        val e4 = pasted.single { it.pitch == 64 }
        assertEquals(10.0, e4.start, eps); assertEquals(11.0, e4.end, eps); assertEquals(Hand.RIGHT, e4.hand)
        val g3 = pasted.single { it.pitch == 55 }
        assertEquals(10.0, g3.start, eps); assertEquals(10.5, g3.end, eps); assertEquals(Hand.LEFT, g3.hand); assertEquals(60, g3.velocity)
        val c3 = pasted.single { it.pitch == 48 }
        assertEquals(12.0, c3.start, eps); assertEquals(13.0, c3.end, eps)
        // new ids, originals untouched, pasted notes are the selection
        assertEquals(7, s.notes.map { it.id }.toSet().size)
        assertTrue(basic().notes.all { it in s.notes })
        // one undo step
        assertEquals(basic().notes, s.undo().notes)
    }

    @Test fun pasteBeforeTheStartIsClampedAtZeroAndCanRepeat() {
        val s = basic().sel(48).copySelected()
        val p = s.paste(-5.0).paste(2.0)
        assertEquals(6, p.notes.size)
        assertEquals(0.0, p.notes.first().start, eps)
        assertEquals(1, p.selectionCount) // only the last paste is selected
    }

    @Test fun cutThenPasteMovesNotesInTime() {
        val s = basic().sel(48).cutSelected().paste(0.5)
        assertEquals(0.5, s.byPitch(48).start, eps)
        assertEquals(1.5, s.byPitch(48).end, eps)
    }

    // ---- add note ----

    @Test fun addNoteDefaults() {
        // velocities 80,80,60,100 -> sorted 60,80,80,100 -> index 2 = 80
        val s = basic().addNote(2.504, 70)
        val n = s.selectedNotes.single()
        assertEquals(70, n.pitch)
        assertEquals(2.5, n.start, eps)
        assertEquals(2.75, n.end, eps)
        assertEquals(80, n.velocity)
        assertEquals(Hand.RIGHT, n.hand)
        assertEquals(1, s.selectionCount)
        assertEquals(5, s.notes.size)
        assertEquals(4, s.undo().notes.size)
    }

    @Test fun addNoteHandByRegisterBoundary() {
        assertEquals(Hand.LEFT, basic().addNote(0.0, 67).selectedNotes.single().hand) // G4 is left
        assertEquals(Hand.RIGHT, basic().addNote(0.0, 68).selectedNotes.single().hand)
    }

    @Test fun addNoteInEmptySongUsesVelocity80AndClamps() {
        val s = EditorState.open(songOf()).addNote(-3.0, 200)
        val n = s.selectedNotes.single()
        assertEquals(80, n.velocity)
        assertEquals(0.0, n.start, eps)
        assertEquals(108, n.pitch)
        assertEquals(21, EditorState.open(songOf()).addNote(0.0, 0).selectedNotes.single().pitch)
    }

    // ---- move ----

    @Test fun moveSelectionByPitchAndTime() {
        val s = basic().sel(60, 64).moveSelection(2, 0.5)
        assertEquals(setOf(62, 66), s.selectedNotes.map { it.pitch }.toSet())
        assertEquals(0.5, s.byPitch(62).start, eps)
        assertEquals(1.5, s.byPitch(62).end, eps)
        assertEquals(1.5, s.byPitch(66).start, eps)
        assertEquals(1.0, s.byPitch(55).start, eps) // unselected untouched
        assertEquals(basic().notes, s.undo().notes)
    }

    @Test fun moveRoundsTimeTo10ms() {
        val s = basic().sel(48).moveSelection(0, 0.234)
        assertEquals(3.23, s.byPitch(48).start, eps)
    }

    @Test fun moveClampsAtZeroKeepingSpacing() {
        val s = basic().sel(60, 64).moveSelection(0, -5.0) // C4 starts at 0 already
        assertEquals(0.0, s.byPitch(60).start, eps)
        assertEquals(1.0, s.byPitch(64).start, eps)
        val t = basic().sel(64, 48).moveSelection(0, -2.5) // E4 at 1.0 limits to -1.0
        assertEquals(0.0, t.byPitch(64).start, eps)
        assertEquals(2.0, t.byPitch(48).start, eps)
    }

    @Test fun moveClampsAtPianoRangeKeepingShape() {
        val low = EditorState.open(songOf(note(22, 0.0, 1.0), note(30, 0.0, 1.0)))
        val a = low.sel(22, 30).moveSelection(-10, 0.0)
        assertEquals(listOf(21, 29), a.pitches())
        val high = EditorState.open(songOf(note(100, 0.0, 1.0), note(107, 0.0, 1.0)))
        val b = high.sel(100, 107).moveSelection(+5, 0.0)
        assertEquals(listOf(101, 108), b.pitches())
    }

    @Test fun moveByZeroMakesNoUndoStep() {
        val s = basic().sel(60)
        assertSame(s, s.moveSelection(0, 0.0))
    }

    // ---- resize ----

    @Test fun resizeEndAndMinimumLength() {
        val s = basic().sel(60, 55).resizeEnd(0.5)
        assertEquals(1.5, s.byPitch(60).end, eps)
        assertEquals(2.0, s.byPitch(55).end, eps)
        assertEquals(0.0, s.byPitch(60).start, eps)
        val tiny = basic().sel(60).resizeEnd(-10.0)
        assertEquals(0.02, tiny.byPitch(60).duration, eps)
        assertEquals(0.0, tiny.byPitch(60).start, eps)
    }

    @Test fun resizeStartClampsAtZeroAndMinimumLength() {
        val s = basic().sel(64).resizeStart(0.3)
        assertEquals(1.3, s.byPitch(64).start, eps)
        assertEquals(2.0, s.byPitch(64).end, eps)
        val early = basic().sel(55).resizeStart(-5.0)
        assertEquals(0.0, early.byPitch(55).start, eps)
        assertEquals(1.5, early.byPitch(55).end, eps)
        val late = basic().sel(64).resizeStart(50.0)
        assertEquals(1.98, late.byPitch(64).start, eps)
        assertEquals(0.02, late.byPitch(64).duration, 1e-6)
    }

    @Test fun resizeKeepsListSorted() {
        val s = basic().sel(48).resizeStart(-3.5) // 3.0 -> 0.0 (clamped), now sorts with C4
        assertEquals(0.0, s.notes.first().start, eps)
        assertEquals(listOf(48, 60), s.pitches().take(2))
    }

    // ---- nudge ----

    @Test fun nudgeSemitoneAndTime() {
        val s = basic().sel(60).nudge(1, 0.0)
        assertEquals(61, s.selectedNotes.single().pitch)
        val t = basic().sel(64).nudge(0, 0.01)
        assertEquals(1.01, t.byPitch(64).start, eps)
        assertEquals(2.01, t.byPitch(64).end, eps)
        assertEquals(0.0, basic().sel(60).nudge(0, -0.1).byPitch(60).start, eps) // clamped at 0
    }

    @Test fun nudgeOutOfRangeDoesNothing() {
        val s = EditorState.open(songOf(note(108, 0.0, 1.0), note(60, 0.0, 1.0))).selectAll()
        assertSame(s, s.nudge(1, 0.0))
        val l = EditorState.open(songOf(note(21, 0.0, 1.0))).selectAll()
        assertSame(l, l.nudge(-1, 0.0))
    }

    @Test fun repeatedNudgesMergeIntoOneUndoStep() {
        var s = basic().sel(60)
        s = s.nudge(1, 0.0, "r", 1000).nudge(1, 0.0, "r", 1300).nudge(1, 0.0, "r", 1700)
        assertEquals(63, s.selectedNotes.single().pitch)
        assertEquals(60, s.undo().byPitch(60).pitch)
        assertFalse(s.undo().canUndo)
        // different key, or a pause > 800 ms, starts a new step
        val t = basic().sel(60).nudge(1, 0.0, "r", 1000).nudge(1, 0.0, "l", 1100).nudge(1, 0.0, "l", 2000)
        assertEquals(3, generateSequence(t) { if (it.canUndo) it.undo() else null }.count() - 1)
        // without a key never merges
        val u = basic().sel(60).nudge(1, 0.0).nudge(1, 0.0)
        assertTrue(u.undo().canUndo)
    }

    @Test fun otherEditBreaksNudgeMerge() {
        val s = basic().sel(60).nudge(1, 0.0, "r", 1000).switchHand().nudge(1, 0.0, "r", 1100)
        assertEquals(3, generateSequence(s) { if (it.canUndo) it.undo() else null }.count() - 1)
    }

    // ---- gestures ----

    @Test fun dragIsOneUndoStepAndRecomputesFromTheStart() {
        var s = basic().sel(60, 64).beginGesture()
        s = s.moveSelection(1, 0.5)
        s = s.moveSelection(3, 0.7) // total delta since the start, not added to the previous call
        s = s.moveSelection(2, 1.0)
        assertEquals(62, s.selectedNotes.minOf { it.pitch })
        assertEquals(1.0, s.byPitch(62).start, eps)
        assertFalse(s.canUndo) // not while the gesture runs
        s = s.commitGesture()
        assertTrue(s.canUndo)
        assertEquals(basic().notes, s.undo().notes) // one step undoes the whole drag
        assertFalse(s.undo().canUndo)
        assertTrue(s.undo().canRedo)
        assertEquals(s.notes, s.undo().redo().notes)
    }

    @Test fun gestureWithoutChangeIsNoUndoStep() {
        val s = basic().sel(60).beginGesture().moveSelection(0, 0.0).commitGesture()
        assertFalse(s.canUndo)
        val m = basic().sel(60).beginGesture().moveSelection(5, 0.0).moveSelection(0, 0.0).commitGesture()
        assertFalse(m.canUndo) // dragged away and back
    }

    @Test fun cancelGestureRestoresNotesWithoutUndoStep() {
        val s = basic().sel(60, 64).beginGesture().moveSelection(4, 2.0).resizeEnd(1.0).cancelGesture()
        assertEquals(basic().notes, s.notes)
        assertFalse(s.canUndo)
        assertNull(s.gesture)
        assertEquals(2, s.selectionCount)
    }

    @Test fun resizeGestures() {
        var s = basic().sel(64).beginGesture()
        s = s.resizeEnd(0.2).resizeEnd(0.4)
        assertEquals(2.4, s.byPitch(64).end, eps)
        s = s.commitGesture()
        assertEquals(2.0, s.undo().byPitch(64).end, eps)
        var t = basic().sel(64).beginGesture().resizeStart(0.1).resizeStart(0.25).commitGesture()
        assertEquals(1.25, t.byPitch(64).start, eps)
        t = t.undo()
        assertEquals(1.0, t.byPitch(64).start, eps)
    }

    @Test fun undoRedoAreIgnoredInsideAGesture() {
        val s = basic().sel(60).deleteSelected().sel(64).beginGesture()
        assertSame(s, s.undo())
        assertFalse(s.canUndo)
    }

    @Test fun aSecondBeginCommitsTheFirst() {
        val s = basic().sel(60).beginGesture().moveSelection(1, 0.0).beginGesture().moveSelection(2, 0.0).commitGesture()
        assertEquals(63, s.selectedNotes.single().pitch) // the second drag starts from the committed first
        assertEquals(2, generateSequence(s) { if (it.canUndo) it.undo() else null }.count() - 1)
    }

    // ---- undo / redo ----

    @Test fun undoRedoChain() {
        var s = basic().sel(60).deleteSelected()
        s = s.addNote(5.0, 72)
        s = s.selectAll().switchHand()
        assertTrue(s.canUndo); assertFalse(s.canRedo)
        val u3 = s.undo().undo().undo()
        assertEquals(basic().notes, u3.notes)
        assertFalse(u3.canUndo)
        assertTrue(u3.canRedo)
        assertEquals(s.notes, u3.redo().redo().redo().notes)
        // a new edit clears redo
        assertFalse(u3.redo().deleteSelectedOrAdd().canRedo)
    }

    private fun EditorState.deleteSelectedOrAdd() = addNote(0.0, 60)

    @Test fun undoDropsSelectionOfRemovedNotes() {
        val s = basic().addNote(9.0, 70)
        val id = s.selection.single()
        val u = s.undo()
        assertFalse(id in u.notes.map { it.id })
        assertTrue(u.selection.isEmpty())
        assertTrue(u.redo().notes.any { it.id == id })
    }

    @Test fun historyIsLimitedTo200() {
        var s = EditorState.open(songOf(note(60, 0.0, 1.0))).selectAll()
        repeat(250) { s = s.switchHand() }
        var steps = 0
        while (s.canUndo) { s = s.undo(); steps++ }
        assertEquals(200, steps)
        // 250 swaps, 200 undone: 50 swaps remain -> even -> still the original hand
        assertEquals(Hand.RIGHT, s.notes.single().hand)
    }

    @Test fun historyLimitAlsoAppliesToGestures() {
        var s = EditorState.open(songOf(note(60, 0.0, 1.0))).selectAll()
        repeat(210) { i -> s = s.beginGesture().moveSelection(0, 0.01 * ((i % 2) + 1)).commitGesture() }
        var steps = 0
        while (s.canUndo) { s = s.undo(); steps++ }
        assertEquals(200, steps)
    }

    // ---- dirty / save ----

    @Test fun dirtyFlagAndMarkSaved() {
        var s = basic()
        assertFalse(s.isDirty)
        s = s.sel(60).switchHand()
        assertTrue(s.isDirty)
        s = s.markSaved()
        assertFalse(s.isDirty)
        assertTrue(s.canUndo) // history stays
        assertTrue(s.undo().isDirty) // undo past the save point is a change
        assertFalse(s.undo().redo().isDirty)
        assertFalse(basic().sel(60).switchHand().switchHand().isDirty) // back to the same content
    }

    @Test fun openWithDifferentSavedStateIsDirty() {
        val original = songOf(note(60, 0.0, 1.0))
        val draft = songOf(note(60, 0.0, 1.0), note(62, 1.0, 2.0))
        val s = EditorState.open(draft, saved = original)
        assertTrue(s.isDirty)
        assertFalse(s.markSaved().isDirty)
        assertFalse(s.sel(62).deleteSelected().isDirty)
    }

    @Test fun toSongKeepsPedalAndNotes() {
        val song = songOf(note(60, 0.0, 1.0)).copy(pedal = listOf(ControlChange(0.5, 64, 127)))
        val s = EditorState.open(song).selectAll().moveSelection(2, 0.0)
        val out = s.toSong()
        assertEquals(62, out.notes.single().pitch)
        assertEquals(song.pedal, out.pedal)
    }

    // ---- queries ----

    @Test fun notesInWindowFindsOverlapsIncludingLongNotes() {
        val s = EditorState.open(
            songOf(note(60, 0.0, 10.0), note(62, 1.0, 2.0), note(64, 3.0, 4.0), note(65, 5.0, 6.0)),
        )
        assertEquals(setOf(60, 62), s.notesInWindow(1.5, 2.5).map { it.pitch }.toSet())
        assertEquals(setOf(60), s.notesInWindow(7.0, 8.0).map { it.pitch }.toSet()) // long note started far before
        assertEquals(setOf(60, 64), s.notesInWindow(2.0, 3.5).map { it.pitch }.toSet()) // touching edges do not count
        assertTrue(s.notesInWindow(20.0, 30.0).isEmpty())
        assertTrue(s.notesInWindow(3.0, 3.0).isEmpty())
        assertEquals(listOf(60, 62, 64, 65), s.notesInWindow(-1.0, 100.0).map { it.pitch })
    }

    @Test fun notesInWindowMatchesBruteForceOnManyNotes() {
        val rnd = java.util.Random(7)
        val notes = (0 until 2000).map {
            val st = rnd.nextDouble() * 200
            note(21 + rnd.nextInt(88), st, st + 0.02 + rnd.nextDouble() * 3)
        }
        val s = EditorState.open(songOf(*notes.toTypedArray()))
        repeat(50) {
            val a = rnd.nextDouble() * 200
            val b = a + rnd.nextDouble() * 5
            val expect = s.notes.filter { it.start < b && it.end > a }.map { it.id }
            assertEquals(expect, s.notesInWindow(a, b).map { it.id })
        }
    }

    @Test fun noteAtContainmentAndTolerance() {
        val s = basic()
        assertEquals(60, s.noteAt(0.5, 60.0)!!.pitch)
        assertEquals(60, s.noteAt(0.5, 60.4)!!.pitch)
        assertNull(s.noteAt(0.5, 60.7))
        assertNull(s.noteAt(0.5, 61.0))
        assertNull(s.noteAt(2.5, 60.0))
        // tolerance
        assertEquals(60, s.noteAt(0.5, 60.7, pitchTolerance = 0.3)!!.pitch)
        assertNull(s.noteAt(0.5, 60.9, pitchTolerance = 0.3))
        assertEquals(48, s.noteAt(2.9, 48.0, timeTolerance = 0.15)!!.pitch)
        assertNull(s.noteAt(2.7, 48.0, timeTolerance = 0.15))
        assertEquals(48, s.noteAt(4.1, 48.0, timeTolerance = 0.15)!!.pitch)
    }

    @Test fun noteAtPrefersContainingThenSelectedThenBlackThenNearest() {
        // overlapping in the touch tolerance: C#4 (black) and C4 (white), the point is on the boundary 60.5
        val s = EditorState.open(songOf(note(60, 0.0, 1.0), note(61, 0.0, 1.0)))
        assertEquals(61, s.noteAt(0.5, 60.5)!!.pitch) // both contain: black wins
        assertEquals(60, s.sel(60).noteAt(0.5, 60.5)!!.pitch) // selected beats black
        // contain beats near
        val t = EditorState.open(songOf(note(60, 0.0, 1.0), note(62, 0.0, 1.0)))
        assertEquals(60, t.noteAt(0.5, 60.4, pitchTolerance = 5.0)!!.pitch)
        // nearest when nothing contains
        val u = EditorState.open(songOf(note(60, 0.0, 1.0), note(63, 0.0, 1.0)))
        assertEquals(60, u.noteAt(0.5, 61.4, pitchTolerance = 5.0)!!.pitch)
        assertEquals(63, u.noteAt(0.5, 62.0, pitchTolerance = 5.0)!!.pitch)
    }

    @Test fun ruleConstants() {
        assertEquals(21, EditorRules.MIN_PITCH)
        assertEquals(108, EditorRules.MAX_PITCH)
        assertEquals(0.02, EditorRules.MIN_LENGTH, 0.0)
        assertEquals(200, EditorRules.MAX_UNDO)
    }
}
