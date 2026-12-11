package dev.tote.files.domain

import dev.tote.files.model.AppPreferences
import dev.tote.files.model.Bookmark
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.ThemePreference
import dev.tote.files.model.ViewMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PreferencesCodecTest {

    @Test
    fun roundTripsNormalizedPreferences() {
        val original = AppPreferences(
            sortField = SortField.DATE,
            sortDirection = SortDirection.DESCENDING,
            foldersFirst = false,
            showHiddenFiles = true,
            viewMode = ViewMode.GRID,
            dualPaneEnabled = true,
            themePreference = ThemePreference.SYSTEM,
            dynamicColor = true,
            bookmarks = listOf(
                Bookmark("/storage/emulated/0/Download/", "Downloads"),
                Bookmark("/storage/emulated/0/Download", "Duplicate"),
                Bookmark("relative/bad", "Invalid"),
                Bookmark("/storage/emulated/0/Music", ""),
            ),
            lastDirectory = "/storage/emulated/0/Download/",
        )

        val encoded = PreferencesCodec.encode(original)
        val decoded = PreferencesCodec.decode(encoded).getOrThrow()

        assertEquals(SortField.DATE, decoded.sortField)
        assertEquals(SortDirection.DESCENDING, decoded.sortDirection)
        assertEquals(ViewMode.GRID, decoded.viewMode)
        assertTrue(decoded.dualPaneEnabled)
        assertEquals(ThemePreference.SYSTEM, decoded.themePreference)
        assertEquals("/storage/emulated/0/Download", decoded.lastDirectory)
        assertEquals(
            listOf(
                Bookmark("/storage/emulated/0/Download", "Downloads"),
                Bookmark("/storage/emulated/0/Music", "Music"),
            ),
            decoded.bookmarks,
        )
    }

    @Test
    fun failsCleanlyOnMalformedJson() {
        assertTrue(PreferencesCodec.decode("{not-json").isFailure)
    }
}
