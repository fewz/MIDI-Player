package com.fewz.midiplayer

import com.fewz.midi.Hand
import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeTest {
    @Test
    fun midiCoreIsOnTheClasspath() {
        assertEquals(2, Hand.entries.size)
    }
}
