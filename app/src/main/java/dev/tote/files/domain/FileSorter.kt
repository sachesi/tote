package dev.tote.files.domain

import dev.tote.files.model.FileCategory
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.FileItem
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.SortSpec

object FileSorter {

    fun filterAndSort(
        items: List<FileItem>,
        sortSpec: SortSpec,
        showHidden: Boolean,
        mimeFilters: List<String> = emptyList(),
        directoriesOnly: Boolean = false,
        categoryFilter: FileCategoryFilter = FileCategoryFilter.ALL,
    ): List<FileItem> {
        val filtered = items.filter { item ->
            if (!showHidden && item.isHidden) return@filter false
            if (directoriesOnly && !item.isDirectory) return@filter false
            if (categoryFilter != FileCategoryFilter.ALL && !matchesCategoryFilter(item, categoryFilter)) {
                return@filter false
            }
            if (!item.isDirectory && mimeFilters.isNotEmpty()) {
                return@filter MimeClassifier.matchesMimeFilters(
                    mimeType = item.mimeType,
                    extension = item.extension,
                    filters = mimeFilters,
                )
            }
            true
        }

        val comparator = buildComparator(sortSpec)
        return filtered.sortedWith(comparator)
    }

    private fun matchesCategoryFilter(item: FileItem, filter: FileCategoryFilter): Boolean {
        if (item.isDirectory) return false
        return when (filter) {
            FileCategoryFilter.ALL -> true
            FileCategoryFilter.IMAGES -> item.category == FileCategory.IMAGE
            FileCategoryFilter.VIDEO -> item.category == FileCategory.VIDEO
            FileCategoryFilter.AUDIO -> item.category == FileCategory.AUDIO
            FileCategoryFilter.DOCUMENTS ->
                item.category == FileCategory.DOCUMENT || item.category == FileCategory.CODE
            FileCategoryFilter.ARCHIVES -> item.category == FileCategory.ARCHIVE || item.isSupportedArchive
            FileCategoryFilter.APKS -> item.isApk
        }
    }

    fun naturalCompare(first: String, second: String): Int {
        var i = 0
        var j = 0
        while (i < first.length && j < second.length) {
            val c1 = first[i]
            val c2 = second[j]
            if (c1.isDigit() && c2.isDigit()) {
                val numCmp = compareDigitRuns(first, i, second, j)
                if (numCmp.comparison != 0) return numCmp.comparison
                i = numCmp.nextFirstIndex
                j = numCmp.nextSecondIndex
            } else {
                val diff = c1.lowercaseChar().compareTo(c2.lowercaseChar())
                if (diff != 0) return diff
                i++
                j++
            }
        }
        val lengthDiff = first.length - second.length
        return if (lengthDiff != 0) lengthDiff else first.compareTo(second)
    }

    private fun buildComparator(spec: SortSpec): Comparator<FileItem> {
        val fieldComparator = Comparator<FileItem> { a, b ->
            val raw = when (spec.field) {
                SortField.NAME -> naturalCompare(a.name, b.name)
                SortField.DATE -> a.lastModifiedEpochMs.compareTo(b.lastModifiedEpochMs)
                SortField.SIZE -> a.sizeBytes.compareTo(b.sizeBytes)
                SortField.TYPE -> a.extension.lowercase().compareTo(b.extension.lowercase())
            }
            val directed = if (spec.direction == SortDirection.ASCENDING) raw else -raw
            if (directed != 0) directed else naturalCompare(a.name, b.name)
        }

        return if (spec.foldersFirst) {
            Comparator { a, b ->
                val folderCmp = b.isDirectory.compareTo(a.isDirectory)
                if (folderCmp != 0) folderCmp else fieldComparator.compare(a, b)
            }
        } else {
            fieldComparator
        }
    }

    private data class DigitRunResult(
        val comparison: Int,
        val nextFirstIndex: Int,
        val nextSecondIndex: Int,
    )

    private fun compareDigitRuns(
        first: String,
        startFirst: Int,
        second: String,
        startSecond: Int,
    ): DigitRunResult {
        var endFirst = startFirst
        while (endFirst < first.length && first[endFirst].isDigit()) endFirst++
        var endSecond = startSecond
        while (endSecond < second.length && second[endSecond].isDigit()) endSecond++

        val trimmedFirst = first.substring(startFirst, endFirst).trimStart('0')
        val trimmedSecond = second.substring(startSecond, endSecond).trimStart('0')

        val valueCmp = when {
            trimmedFirst.length != trimmedSecond.length -> trimmedFirst.length - trimmedSecond.length
            else -> trimmedFirst.compareTo(trimmedSecond)
        }
        val finalCmp = if (valueCmp != 0) {
            valueCmp
        } else {
            (endFirst - startFirst) - (endSecond - startSecond)
        }
        return DigitRunResult(finalCmp, endFirst, endSecond)
    }
}
