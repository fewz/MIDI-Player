package com.fewz.midiplayer.data

import com.fewz.midiplayer.roll.PitchRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class KeyboardRangeCodecTest {
    @Test fun roundTrip() {
        val r = KeyboardRange.Calibrated(PitchRange(36, 96))
        assertEquals("36,96", KeyboardRangeCodec.encode(r))
        assertEquals(r, KeyboardRangeCodec.decode("36,96"))
        assertEquals(61, (KeyboardRangeCodec.decode("36,96") as KeyboardRange.Calibrated).keyCount)
        assertEquals(KeyboardRange.Skipped, KeyboardRangeCodec.decode(KeyboardRangeCodec.encode(KeyboardRange.Skipped)))
    }

    @Test fun toleratesSpaces() {
        assertEquals(KeyboardRange.Calibrated(PitchRange(36, 96)), KeyboardRangeCodec.decode(" 36 , 96 "))
    }

    @Test fun invalidIsNull() {
        for (bad in listOf(null, "", "abc", "36", "36,96,1", "a,b", "96,36", "60,70", "-1,60", "60,128", "skipped2")) {
            assertNull("'$bad'", KeyboardRangeCodec.decode(bad))
        }
    }
}
