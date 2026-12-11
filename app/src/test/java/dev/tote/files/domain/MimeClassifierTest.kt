package dev.tote.files.domain

import dev.tote.files.model.FileCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MimeClassifierTest {

    @Test
    fun classifiesCommonTypesAndCategories() {
        assertEquals("image/jpeg", MimeClassifier.mimeTypeFor("photo.JPG", false))
        assertEquals(FileCategory.IMAGE, MimeClassifier.categoryFor("photo.JPG", false, "image/jpeg"))
        assertEquals(MimeClassifier.APK_MIME, MimeClassifier.mimeTypeFor("app.apk", false))
        assertEquals(FileCategory.APK, MimeClassifier.categoryFor("app.apk", false, MimeClassifier.APK_MIME))
        assertEquals(MimeClassifier.ZIP_MIME, MimeClassifier.mimeTypeFor("backup.zip", false))
        assertEquals(FileCategory.ARCHIVE, MimeClassifier.categoryFor("backup.zip", false, MimeClassifier.ZIP_MIME))
        assertEquals(MimeClassifier.DIRECTORY_MIME, MimeClassifier.mimeTypeFor("Music", true))
        assertEquals(FileCategory.FOLDER, MimeClassifier.categoryFor("Music", true, MimeClassifier.DIRECTORY_MIME))
    }

    @Test
    fun sanitizesAndMatchesMimeFilters() {
        assertEquals(emptyList<String>(), MimeClassifier.sanitizeMimeFilters(listOf("*/*", "image/*")))
        assertEquals(
            listOf("image/*", "application/pdf"),
            MimeClassifier.sanitizeMimeFilters(listOf(" Image/* ", "invalid", "application/pdf", "image/*")),
        )

        val filters = listOf("image/*", "application/pdf")
        assertTrue(MimeClassifier.matchesMimeFilters("image/png", "png", filters))
        assertTrue(MimeClassifier.matchesMimeFilters("application/octet-stream", "pdf", filters))
        assertFalse(MimeClassifier.matchesMimeFilters("video/mp4", "mp4", filters))
    }
}
