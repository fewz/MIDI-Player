package com.fewz.midiplayer.editor

import com.fewz.midiplayer.roll.KeyLayout
import com.fewz.midiplayer.roll.PitchRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class EditorMathTest {
    // ---- keyboard range ----------------------------------------------------------------------

    @Test fun initialRangeStartsAndEndsOnC() {
        // notes E3 (52) .. G4 (67): lo = C at/below 49 = 48, hi = C at/above 70 = 72; 24 semitones -> widened to 4 octaves
        val r = EditorRange.initial(52, 67)
        assertEquals(0, r.lo % 12)
        assertEquals(0, r.hi % 12)
        assertTrue(r.hi - r.lo >= 48)
        assertTrue(52 - r.lo >= 3 && r.hi - 67 >= 3)
    }

    @Test fun initialRangeWidensAlternately() {
        val r = EditorRange.initial(60, 62) // lo 48 (C3), hi 72 (C5)
        assertEquals(48, r.hi - r.lo)
        assertEquals(36, r.lo) // low first: 36..72 is already 36 -> then high: 36..84
        assertEquals(84, r.hi)
    }

    @Test fun initialRangeIsClampedToPiano() {
        val r = EditorRange.initial(21, 108)
        assertEquals(PitchRange.FULL, r)
        val low = EditorRange.initial(22, 30)
        assertEquals(21, low.lo)
        assertTrue(low.hi - low.lo >= 48)
    }

    @Test fun initialRangeForEmptySongAndWideScreen() {
        assertEquals(PitchRange.EMPTY_SONG, EditorRange.initial(null, null))
        assertEquals(PitchRange.FULL, EditorRange.initial(60, 62, full = true))
    }

    @Test fun rangeGrowsOneOctaveNearAnEdge() {
        val r = PitchRange(36, 84)
        assertEquals(PitchRange(24, 84), EditorRange.grow(r, lowest = 38, highest = 70)) // 2 semitones from the bottom
        assertEquals(PitchRange(36, 96), EditorRange.grow(r, lowest = 50, highest = 82))
        assertEquals(PitchRange(24, 96), EditorRange.grow(r, lowest = 36, highest = 84))
    }

    @Test fun rangeDoesNotGrowWithEnoughMarginAndNeverShrinks() {
        val r = PitchRange(36, 84)
        assertSame(r, EditorRange.grow(r, lowest = 39, highest = 81)) // exactly 3 semitones: enough
        assertSame(r, EditorRange.grow(r, lowest = 60, highest = 60))
        assertSame(r, EditorRange.grow(r, lowest = null, highest = null))
    }

    @Test fun rangeStopsAtThePianoEnds() {
        assertEquals(PitchRange(21, 108), EditorRange.grow(PitchRange(24, 96), lowest = 24, highest = 96))
        val full = PitchRange(21, 108)
        assertSame(full, EditorRange.grow(full, lowest = 21, highest = 108))
    }

    @Test fun semitoneMoveIsClampedToTheEdges() {
        val r = PitchRange(48, 84)
        assertEquals(-2, EditorRange.clampSemitones(-10, selMin = 50, selMax = 60, range = r))
        assertEquals(5, EditorRange.clampSemitones(20, selMin = 50, selMax = 79, range = r))
        assertEquals(3, EditorRange.clampSemitones(3, selMin = 50, selMax = 60, range = r))
    }

    // ---- pitch hysteresis ---------------------------------------------------------------------

    private val keys = KeyLayout(PitchRange(48, 72), 700f) // 15 white keys of 46.67 px

    @Test fun pitchStaysInsideTheHysteresisBand() {
        // C4 (60) and D4 (62) are white keys with C#4 between; C4 centre vs C#4 centre
        val c4 = keys.centerX(60)
        val cs4 = keys.centerX(61)
        val border = (c4 + cs4) / 2
        val margin = PitchTracking.HYSTERESIS * (cs4 - c4)
        assertEquals(60, PitchTracking.update(60, border + margin - 0.5f, keys)) // not far enough
        assertEquals(61, PitchTracking.update(60, border + margin + 0.5f, keys))
    }

    @Test fun pitchDoesNotFlickerBackImmediately() {
        val c4 = keys.centerX(60)
        val cs4 = keys.centerX(61)
        val border = (c4 + cs4) / 2
        val x = border + PitchTracking.HYSTERESIS * (cs4 - c4) + 1f
        val up = PitchTracking.update(60, x, keys)
        assertEquals(61, up)
        // finger moves back a little, still on the C# side of the border: stays on 61
        assertEquals(61, PitchTracking.update(up, border + 0.5f, keys))
        // and only goes back past the border minus the margin
        assertEquals(60, PitchTracking.update(up, border - PitchTracking.HYSTERESIS * (cs4 - c4) - 1f, keys))
    }

    @Test fun pitchCanCrossSeveralKeysAtOnce() {
        assertEquals(66, PitchTracking.update(60, keys.centerX(66), keys))
        assertEquals(52, PitchTracking.update(60, keys.centerX(52), keys))
    }

    @Test fun pitchIsClampedToTheKeyboard() {
        assertEquals(72, PitchTracking.update(60, 10_000f, keys))
        assertEquals(48, PitchTracking.update(60, -10_000f, keys))
    }

    @Test fun positionOfAPointInsideAKeyIsWithinHalfASemitone() {
        val p = PitchTracking.position(keys.centerX(60), keys)!!
        assertEquals(60.0, p, 1e-6)
        val edge = PitchTracking.position(keys.x(62) + 1f, keys)!! // left edge of D4, black C#4 is left of it
        assertTrue(edge in 61.0..62.0)
    }

    // ---- scrolling ------------------------------------------------------------------------------

    @Test fun autoScrollIsZeroInTheMiddleAndFullAtTheEdges() {
        val h = 400f
        val zone = 40f
        assertEquals(0.0, AutoScroll.velocity(200f, h, zone, 5.0), 0.0)
        assertEquals(0.0, AutoScroll.velocity(40f, h, zone, 5.0), 1e-9) // border of the top zone
        assertEquals(5.0, AutoScroll.velocity(0f, h, zone, 5.0), 1e-9) // one window per second, forward
        assertEquals(2.5, AutoScroll.velocity(20f, h, zone, 5.0), 1e-9)
        assertEquals(0.0, AutoScroll.velocity(360f, h, zone, 5.0), 1e-9) // border above the hit line
        assertEquals(-5.0, AutoScroll.velocity(400f, h, zone, 5.0), 1e-9) // at the hit line: backward
        assertEquals(-5.0, AutoScroll.velocity(480f, h, zone, 5.0), 1e-9) // below it: capped
        assertEquals(-2.5, AutoScroll.velocity(380f, h, zone, 5.0), 1e-9)
    }

    @Test fun scrollDirectionFollowsTheSwitch() {
        assertEquals(1.0, ScrollMath.timeDelta(-100f, 100f, upIsForward = true), 1e-9)
        assertEquals(-1.0, ScrollMath.timeDelta(-100f, 100f, upIsForward = false), 1e-9)
    }

    @Test fun playheadStaysBetweenZeroAndTwoSecondsPastTheEnd() {
        assertEquals(0.0, ScrollMath.clampTime(-3.0, 10.0), 0.0)
        assertEquals(12.0, ScrollMath.clampTime(99.0, 10.0), 0.0)
        assertEquals(5.5, ScrollMath.clampTime(5.5, 10.0), 0.0)
    }

    // ---- ruler ----------------------------------------------------------------------------------

    @Test fun rulerPicksTheSmallestStepWithEnoughSpacing() {
        assertEquals(1.0, Ruler.step(40f, 32f), 0.0)   // 40 px/s: 1 s = 40 px
        assertEquals(0.1, Ruler.step(400f, 32f), 0.0)
        assertEquals(5.0, Ruler.step(8f, 32f), 0.0)    // 5 s = 40 px
        assertEquals(60.0, Ruler.step(0.1f, 32f), 0.0) // nothing fits: the largest
    }

    @Test fun rulerMinorStepsFollowTheSpec() {
        assertEquals(0.2, Ruler.minorStep(1.0), 1e-12)
        assertEquals(0.1, Ruler.minorStep(0.2), 1e-12) // 0.2 -> halves
        assertEquals(1.0, Ruler.minorStep(2.0), 1e-12)
        assertEquals(7.5, Ruler.minorStep(15.0), 1e-12)
        assertEquals(1.0, Ruler.minorStep(5.0), 1e-12)
    }

    @Test fun rulerTicksMarkMajorEveryStep() {
        val t = Ruler.ticks(0.0, 3.0, 1.0)
        val majors = t.filter { it.major }.map { Math.round(it.time * 1000) / 1000.0 }
        assertEquals(listOf(0.0, 1.0, 2.0, 3.0), majors)
        assertEquals(16, t.size) // 0 .. 3 s every 0.2 s
    }

    @Test fun rulerNeverShowsNegativeTimes() {
        val t = Ruler.ticks(-2.0, 1.0, 1.0)
        assertEquals(0.0, t.first().time, 0.0)
        assertTrue(t.none { it.time < 0 })
    }

    @Test fun rulerStartsInsideTheWindow() {
        val t = Ruler.ticks(4.3, 6.1, 1.0)
        assertTrue(t.all { it.time >= 4.3 - 1e-9 && it.time <= 6.1 + 1e-9 })
        assertTrue(t.any { it.major && Math.abs(it.time - 5.0) < 1e-9 })
        assertFalse(t.any { it.major && Math.abs(it.time - 4.0) < 1e-9 })
    }

    // ---- drag labels ----------------------------------------------------------------------------

    @Test fun dragLabelTexts() {
        assertEquals("E4 · 0:12.34", DragLabels.move(64, 12.34, 0))
        assertEquals("E4 · 0:12.34  (+3 not)", DragLabels.move(64, 12.34, 3))
        assertEquals("0:12.80 · 0.46 s", DragLabels.resize(12.8, 0.46))
    }
}
