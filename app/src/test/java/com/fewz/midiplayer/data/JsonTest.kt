package com.fewz.midiplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test

class JsonTest {
    @Test
    fun roundTripsNestedValues() {
        val v = mapOf(
            "s" to "a \"quoted\" \\ line\nnew\ttab é \u0001",
            "n" to listOf(1L, -2L, 3.5, 1.0e-7),
            "b" to true,
            "z" to null,
            "o" to mapOf("k" to emptyList<Any>(), "e" to emptyMap<String, Any>()),
        )
        assertEquals(v, Json.parse(Json.write(v)))
    }

    @Test
    fun parsesWhitespaceAndUnicodeEscapes() {
        val m = Json.parse(" { \"a\" : [ 1 , 2 ] , \"b\":\"\\u0041\" } ") as Map<*, *>
        assertEquals(listOf(1L, 2L), m["a"])
        assertEquals("A", m["b"])
        assertNull(Json.parse("null"))
    }

    @Test
    fun badInputThrows() {
        for (bad in listOf("", "{", "[1,]", "{\"a\" 1}", "\"abc", "tru", "{} x", "[1 2]")) {
            assertThrows(bad, Json.ParseException::class.java) { Json.parse(bad) }
        }
    }
}
