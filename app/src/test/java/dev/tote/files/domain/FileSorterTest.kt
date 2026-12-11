package dev.tote.files.domain

import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileItem
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.SortSpec
import org.junit.Assert.assertEquals
import org.junit.Test

class FileSorterTest {

    private fun item(
        name: String,
        isDirectory: Boolean = false,
        size: Long = 100L,
        modified: Long = 1000L,
        mime: String = MimeClassifier.mimeTypeFor(name, isDirectory),
    ): FileItem {
        val ext = if (isDirectory) "" else MimeClassifier.extensionOf(name)
        return FileItem(
            path = "/storage/emulated/0/$name",
            canonicalPath = "/storage/emulated/0/$name",
            name = name,
            isDirectory = isDirectory,
            isSymlink = false,
            sizeBytes = size,
            lastModifiedEpochMs = modified,
            mimeType = mime,
            category = MimeClassifier.categoryFor(name, isDirectory, mime),
            isHidden = name.startsWith('.'),
            isReadable = true,
            isWritable = true,
            extension = ext,
        )
    }

    @Test
    fun sortsNaturallyWithFoldersFirstAndHiddenToggle() {
        val items = listOf(
            item("file10.txt"),
            item("file2.txt"),
            item(".secret.txt"),
            item("zeta", isDirectory = true),
            item("alpha", isDirectory = true),
        )

        val visible = FileSorter.filterAndSort(items, SortSpec(), showHidden = false)
        assertEquals(listOf("alpha", "zeta", "file2.txt", "file10.txt"), visible.map { it.name })

        val withHidden = FileSorter.filterAndSort(items, SortSpec(), showHidden = true)
        assertEquals(
            listOf("alpha", "zeta", ".secret.txt", "file2.txt", "file10.txt"),
            withHidden.map { it.name },
        )
    }

    @Test
    fun sortsBySizeDescendingAndFiltersPickerMimeAndDirectories() {
        val items = listOf(
            item("small.png", size = 50L),
            item("large.jpg", size = 5000L),
            item("video.mp4", size = 9000L),
            item("folder", isDirectory = true, size = 0L),
        )

        val imagesOnly = FileSorter.filterAndSort(
            items = items,
            sortSpec = SortSpec(SortField.SIZE, SortDirection.DESCENDING, foldersFirst = true),
            showHidden = false,
            mimeFilters = listOf("image/*"),
        )
        assertEquals(listOf("folder", "large.jpg", "small.png"), imagesOnly.map { it.name })

        val dirsOnly = FileSorter.filterAndSort(
            items = items,
            sortSpec = SortSpec(),
            showHidden = false,
            directoriesOnly = true,
        )
        assertEquals(listOf("folder"), dirsOnly.map { it.name })
    }
}
