package dev.tote.files.data

import dev.tote.files.model.Bookmark
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.ViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

@OptIn(ExperimentalCoroutinesApi::class)
class FilePreferencesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun persistsAtomicallyAndReloadsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val file = File(tempFolder.newFolder("prefs"), "tote_preferences.json")
        val persistScope = CoroutineScope(SupervisorJob() + dispatcher)
        val writer = FilePreferencesRepository(file, dispatcher, persistScope)

        writer.update {
            it.copy(
                sortField = SortField.SIZE,
                sortDirection = SortDirection.DESCENDING,
                showHiddenFiles = true,
                viewMode = ViewMode.GRID,
                bookmarks = listOf(Bookmark("/storage/emulated/0/Download", "Downloads")),
            )
        }
        advanceUntilIdle()
        assertTrue(file.isFile)

        val reader = FilePreferencesRepository(file, dispatcher, persistScope)
        reader.load()
        advanceUntilIdle()

        val loaded = reader.preferences.value
        assertEquals(SortField.SIZE, loaded.sortField)
        assertEquals(SortDirection.DESCENDING, loaded.sortDirection)
        assertTrue(loaded.showHiddenFiles)
        assertEquals(ViewMode.GRID, loaded.viewMode)
        assertEquals(listOf(Bookmark("/storage/emulated/0/Download", "Downloads")), loaded.bookmarks)
    }

    @Test
    fun fallsBackToDefaultsWhenFileIsCorrupt() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val file = File(tempFolder.newFolder("corrupt_prefs"), "tote_preferences.json")
        file.writeText("{corrupt json payload")
        val persistScope = CoroutineScope(SupervisorJob() + dispatcher)

        val repo = FilePreferencesRepository(file, dispatcher, persistScope)
        repo.load()
        advanceUntilIdle()

        assertEquals(SortField.NAME, repo.preferences.value.sortField)
        assertEquals(ViewMode.LIST, repo.preferences.value.viewMode)
    }
}
