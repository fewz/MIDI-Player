package com.fewz.midiplayer.ui

import com.fewz.midiplayer.data.readAtMost
import com.fewz.midiplayer.ui.common.Format
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.util.Locale

class FormatTest {
    @Test fun times() {
        assertEquals("0:00", Format.time(0.0))
        assertEquals("0:42", Format.time(42.9))
        assertEquals("3:12", Format.time(192.0))
        assertEquals("0:00", Format.time(-5.0))
        assertEquals("0:12.3", Format.timeTenths(12.34))
        assertEquals("1:05.0", Format.timeTenths(65.0))
        assertEquals("0:12.34", Format.timeHundredths(12.34))
        assertEquals("0:12.05", Format.timeHundredths(12.05))
    }

    @Test fun noteNames() {
        assertEquals("C4", Format.noteName(60))
        assertEquals("F#3", Format.noteName(54))
        assertEquals("A0", Format.noteName(21))
        assertEquals("C8", Format.noteName(108))
        assertEquals("E4", Format.noteName(64))
    }

    @Test fun exportFileNames() {
        assertEquals("Lagu ABC.mid", Format.exportFileName("Lagu ABC", null))
        assertEquals("Lagu ABC - edit 2.mid", Format.exportFileName("Lagu ABC", "edit 2"))
        assertEquals("a_b_c.mid", Format.exportFileName("a/b:c", null))
        assertEquals("lagu.mid", Format.exportFileName("...", null))
    }

    @Test fun dateInIndonesian() {
        // 20 Dec 2026 12:00 UTC; the day is 20 in every time zone from UTC-12 to UTC+11
        val ms = java.util.GregorianCalendar(2026, java.util.Calendar.DECEMBER, 20, 12, 0).timeInMillis
        assertEquals("20 Des", Format.date(ms, Locale.forLanguageTag("id-ID")))
    }

    @Test fun readAtMostStopsAtTheLimit() {
        assertArrayEquals(byteArrayOf(1, 2, 3), ByteArrayInputStream(byteArrayOf(1, 2, 3)).readAtMost(3))
        assertNull(ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)).readAtMost(3))
        assertArrayEquals(ByteArray(0), ByteArrayInputStream(ByteArray(0)).readAtMost(10))
    }
}
