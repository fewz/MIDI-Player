package com.fewz.midiplayer.practice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalibrationMathTest {
    private fun valid(a: Int, b: Int) = CalibrationMath.evaluate(a, b) as CalibrationResult.Valid

    @Test fun sixtyOneKeysIsCommon() {
        val r = valid(36, 96)
        assertEquals(61, r.count)
        assertFalse(r.unusual)
    }

    @Test fun swappedPressesAreSorted() {
        val r = valid(96, 36)
        assertEquals(36, r.lo); assertEquals(96, r.hi)
    }

    @Test fun commonSizes() {
        for (n in listOf(25, 32, 37, 49, 61, 73, 76, 88)) assertTrue(CalibrationMath.isCommonSize(n))
        assertFalse(CalibrationMath.isCommonSize(60))
        assertFalse(CalibrationMath.isCommonSize(62))
    }

    @Test fun unusualSizeWarns() {
        assertTrue(valid(36, 98).unusual) // 63 keys, D7
    }

    @Test fun blackKeyEndWarns() {
        // 61 keys from C#2 to C#7 is a common size but starts on a black key
        val r = valid(37, 97)
        assertEquals(61, r.count)
        assertTrue(r.unusual)
        assertTrue(valid(36, 97).unusual) // 62 keys anyway
        assertTrue(valid(21, 109 - 1).let { it.count == 88 && !it.unusual }) // A0..C8
        assertTrue(valid(22, 109).unusual) // 88 keys but both ends black (A#0..C#8)
    }

    @Test fun fewerThanThirteenRefused() {
        assertTrue(CalibrationMath.evaluate(60, 71) is CalibrationResult.TooFew) // 12 keys
        assertTrue(CalibrationMath.evaluate(60, 72) is CalibrationResult.Valid) // 13 keys
        assertEquals(5, CalibrationMath.evaluate(60, 64).count)
    }

    @Test fun stateFlow() {
        var s = CalibrationState()
        assertEquals(CalibrationState.Step.FIRST, s.step)
        s = s.onNoteOn(36, 1000)
        assertEquals(CalibrationState.Step.SECOND, s.step)
        assertNull(s.result)
        s = s.onNoteOn(96, 2000)
        assertEquals(CalibrationState.Step.RESULT, s.step)
        assertEquals(61, s.result!!.count)
    }

    @Test fun samePitchIgnoredInStep2() {
        val s = CalibrationState().onNoteOn(36, 0).onNoteOn(36, 5000)
        assertEquals(CalibrationState.Step.SECOND, s.step)
    }

    @Test fun chordGuard() {
        val s = CalibrationState().onNoteOn(36, 1000).onNoteOn(38, 1299)
        assertEquals(CalibrationState.Step.SECOND, s.step)
        val s2 = s.onNoteOn(38, 1300)
        assertEquals(CalibrationState.Step.RESULT, s2.step)
    }

    @Test fun rightKeyFirst() {
        val s = CalibrationState().onNoteOn(96, 0).onNoteOn(36, 1000)
        assertEquals(36, s.result!!.lo)
        assertEquals(96, s.result!!.hi)
    }

    @Test fun resultIgnoresMoreNotes() {
        val s = CalibrationState().onNoteOn(36, 0).onNoteOn(96, 1000)
        assertEquals(s, s.onNoteOn(50, 2000))
    }
}
