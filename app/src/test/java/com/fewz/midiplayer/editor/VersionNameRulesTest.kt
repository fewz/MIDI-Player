package com.fewz.midiplayer.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class VersionNameRulesTest {
    private val existing = listOf("edit 1", "Latihan")

    @Test fun freeValidNameHasNoError() = assertNull(VersionNameRules.check("edit 2", existing))

    @Test fun emptyAndSpaces() {
        assertEquals("Nama tidak boleh kosong.", VersionNameRules.check("", existing))
        assertEquals("Nama tidak boleh kosong.", VersionNameRules.check("   ", existing))
    }

    @Test fun otherCharacters() = assertEquals("Hanya huruf, angka, spasi, - dan _.", VersionNameRules.check("a/b", existing))

    @Test fun tooLong() = assertEquals("Maksimal 60 karakter.", VersionNameRules.check("a".repeat(61), existing))

    @Test fun existingNameIsRefusedIgnoringCaseAndSpaces() {
        assertEquals("Nama \"edit 1\" sudah dipakai. Pilih nama lain.", VersionNameRules.check("edit 1", existing))
        assertEquals("Nama \"latihan\" sudah dipakai. Pilih nama lain.", VersionNameRules.check("  latihan ", existing))
    }

    @Test fun nextDefaultIsTheFirstFreeNumber() {
        assertEquals("edit 1", VersionNameRules.nextDefault(emptyList()))
        assertEquals("edit 2", VersionNameRules.nextDefault(listOf("edit 1", "Latihan")))
        assertEquals("edit 1", VersionNameRules.nextDefault(listOf("edit 2")))
        assertEquals("edit 3", VersionNameRules.nextDefault(listOf("EDIT 1", "edit 2")))
    }
}
