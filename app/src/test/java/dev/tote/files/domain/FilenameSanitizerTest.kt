package dev.tote.files.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FilenameSanitizerTest {

    @Test
    fun rejectsBlankAndReservedNames() {
        assertEquals(
            FilenameValidationResult.Invalid(FilenameError.BLANK),
            FilenameSanitizer.validateFilename("   "),
        )
        assertEquals(
            FilenameValidationResult.Invalid(FilenameError.RESERVED),
            FilenameSanitizer.validateFilename("."),
        )
        assertEquals(
            FilenameValidationResult.Invalid(FilenameError.RESERVED),
            FilenameSanitizer.validateFilename(".."),
        )
    }

    @Test
    fun rejectsSeparatorsControlAndBidiCharacters() {
        val badNames = listOf(
            "a/b.txt",
            "a\\b.txt",
            "file\u0000name.txt",
            "line\nbreak.txt",
            "tab\tname.txt",
            "spoof\u202Egpj.exe",
            "isolate\u2066name.txt",
            "rtl\u200Fname.txt",
            "alm\u061Cname.txt",
        )
        for (name in badNames) {
            assertEquals(
                "Expected invalid for $name",
                FilenameValidationResult.Invalid(FilenameError.INVALID_CHARACTER),
                FilenameSanitizer.validateFilename(name),
            )
        }
    }

    @Test
    fun enforces255Utf8ByteLimit() {
        val ascii255 = "a".repeat(255)
        assertEquals(
            FilenameValidationResult.Valid(ascii255),
            FilenameSanitizer.validateFilename(ascii255),
        )
        val ascii256 = "a".repeat(256)
        assertEquals(
            FilenameValidationResult.Invalid(FilenameError.TOO_LONG),
            FilenameSanitizer.validateFilename(ascii256),
        )
        // Cyrillic characters use 2 UTF-8 bytes each: 128 * 2 = 256 bytes > 255
        val cyrillic128 = "я".repeat(128)
        assertEquals(
            FilenameValidationResult.Invalid(FilenameError.TOO_LONG),
            FilenameSanitizer.validateFilename(cyrillic128),
        )
    }

    @Test
    fun sanitizesUntrustedSuggestedTitles() {
        assertEquals("untitled", FilenameSanitizer.sanitizeSuggestedTitle(null))
        assertEquals("untitled", FilenameSanitizer.sanitizeSuggestedTitle(".."))
        assertEquals("a_b_report.pdf", FilenameSanitizer.sanitizeSuggestedTitle("a/b\\report\u202E.pdf"))
        val oversized = "ф".repeat(200)
        val sanitized = FilenameSanitizer.sanitizeSuggestedTitle(oversized)
        assertTrue(sanitized.toByteArray(Charsets.UTF_8).size <= FilenameSanitizer.MAX_UTF8_BYTES)
        assertTrue(FilenameSanitizer.validateFilename(sanitized) is FilenameValidationResult.Valid)
    }

    @Test
    fun generatesConflictFreeUniqueNames() {
        assertEquals(
            "notes.txt",
            FilenameSanitizer.generateUniqueName("notes.txt", emptySet()),
        )
        assertEquals(
            "notes (1).txt",
            FilenameSanitizer.generateUniqueName("notes.txt", setOf("notes.txt")),
        )
        assertEquals(
            "notes (2).txt",
            FilenameSanitizer.generateUniqueName("notes.txt", setOf("notes.txt", "notes (1).txt")),
        )
        assertEquals(
            ".env (1)",
            FilenameSanitizer.generateUniqueName(".env", setOf(".env")),
        )
        assertEquals(
            "folder (1)",
            FilenameSanitizer.generateUniqueName("folder", setOf("folder")),
        )
    }
}
