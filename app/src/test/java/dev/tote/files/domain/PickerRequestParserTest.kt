package dev.tote.files.domain

import dev.tote.files.model.PickerMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PickerRequestParserTest {

    @Test
    fun parsesOpenDocumentAndSanitizesMimeFilters() {
        val request = PickerRequestParser.parse(
            action = PickerRequestParser.ACTION_OPEN_DOCUMENT,
            allowMultiple = true,
            mimeType = "image/*",
            extraMimeTypes = arrayOf("application/pdf", "bad mime", "IMAGE/*"),
            initialTitle = "ignored.txt",
        )
        assertEquals(PickerMode.OPEN_DOCUMENT, request.mode)
        assertTrue(request.allowMultiple)
        assertEquals(listOf("image/*", "application/pdf"), request.mimeFilters)
        assertEquals("", request.initialTitle)
    }

    @Test
    fun parsesCreateDocumentAndSanitizesUntrustedTitle() {
        val request = PickerRequestParser.parse(
            action = PickerRequestParser.ACTION_CREATE_DOCUMENT,
            allowMultiple = true,
            mimeType = "text/plain",
            extraMimeTypes = null,
            initialTitle = "../evil\u202E/note.txt",
        )
        assertEquals(PickerMode.CREATE_DOCUMENT, request.mode)
        assertFalse(request.allowMultiple)
        assertEquals(".._evil_note.txt", request.initialTitle)
    }

    @Test
    fun parsesOpenDocumentTreeIgnoringMimeAndMultiple() {
        val request = PickerRequestParser.parse(
            action = PickerRequestParser.ACTION_OPEN_DOCUMENT_TREE,
            allowMultiple = true,
            mimeType = "image/*",
            extraMimeTypes = arrayOf("text/plain"),
            initialTitle = "ignored",
        )
        assertEquals(PickerMode.OPEN_DOCUMENT_TREE, request.mode)
        assertFalse(request.allowMultiple)
        assertTrue(request.mimeFilters.isEmpty())
        assertEquals("", request.initialTitle)
    }
}
