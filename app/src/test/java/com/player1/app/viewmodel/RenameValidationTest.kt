package com.player1.app.viewmodel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RenameValidationTest {
    private val siblings = listOf("holiday.mp4", "Beach.MP4", "notes.mkv")

    private fun check(input: String, base: String = "holiday", ext: String = "mp4", names: Collection<String> = siblings) =
        checkRename(input, base, ext, names)

    private fun assertInvalid(r: RenameCheck) = assertTrue("expected Invalid but was $r", r is RenameCheck.Invalid)

    @Test fun validNewNameKeepsExtension() {
        assertEquals(RenameCheck.Valid("trip", "trip.mp4"), check("trip"))
    }

    @Test fun inputIsTrimmed() {
        assertEquals(RenameCheck.Valid("trip", "trip.mp4"), check("  trip  "))
    }

    @Test fun emptyOrBlankIsInvalid() {
        assertInvalid(check(""))
        assertInvalid(check("   "))
    }

    @Test fun sameNameIsNoOp() {
        assertEquals(RenameCheck.Unchanged, check("holiday"))
        assertEquals(RenameCheck.Unchanged, check(" holiday "))
    }

    @Test fun caseOnlyChangeIsNoOp() {
        assertEquals(RenameCheck.Unchanged, check("HOLIDAY"))
    }

    @Test fun typedExtensionIsNotDoubled() {
        assertEquals(RenameCheck.Valid("trip", "trip.mp4"), check("trip.mp4"))
        assertEquals(RenameCheck.Valid("trip", "trip.mp4"), check("trip.MP4"))
        assertEquals(RenameCheck.Unchanged, check("holiday.mp4"))
    }

    @Test fun otherDotsStayInTheName() {
        assertEquals(RenameCheck.Valid("my.trip", "my.trip.mp4"), check("my.trip"))
    }

    @Test fun slashAndReservedCharactersAreInvalid() {
        for (bad in listOf("a/b", "a\\b", "a:b", "a*b", "a?b", "a\"b", "a<b", "a>b", "a|b")) {
            assertInvalid(check(bad))
        }
    }

    @Test fun controlCharactersAreInvalid() {
        assertInvalid(check("a\u0000b"))
        assertInvalid(check("a\nb"))
        assertInvalid(check("a\tb"))
    }

    @Test fun leadingDotIsInvalid() {
        assertInvalid(check(".hidden"))
        assertInvalid(check(".."))
        assertInvalid(check("."))
    }

    @Test fun conflictIsCaseInsensitive() {
        assertInvalid(check("beach"))
        assertInvalid(check("notes", ext = "mkv", base = "other", names = siblings))
    }

    @Test fun conflictOnlyWithSameExtension() {
        // "notes.mkv" exists, but this file is an mp4: notes.mp4 is free
        assertEquals(RenameCheck.Valid("notes", "notes.mp4"), check("notes"))
    }

    @Test fun tooLongIsInvalid() {
        assertInvalid(check("x".repeat(252)))
        assertEquals(RenameCheck.Valid("x".repeat(251), "x".repeat(251) + ".mp4"), check("x".repeat(251)))
        // 255 bytes, not characters
        assertInvalid(check("é".repeat(130)))
    }

    @Test fun fileWithoutExtension() {
        assertEquals(RenameCheck.Valid("clip2", "clip2"), checkRename("clip2", "clip", "", listOf("clip")))
    }

    @Test fun unicodeNamesAreFine() {
        assertEquals(RenameCheck.Valid("旅行", "旅行.mp4"), check("旅行"))
    }
}
