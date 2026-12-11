package dev.tote.files.domain

import dev.tote.files.model.ZipEntryItem
import java.io.File

enum class ZipLimitViolation {
    TOO_MANY_ENTRIES,
    TOTAL_SIZE_EXCEEDED,
    COMPRESSION_RATIO_EXCEEDED,
}

object ZipSecurity {
    const val MAX_ENTRIES = 10_000
    const val MAX_PATH_LENGTH = 512
    const val MAX_UNCOMPRESSED_BYTES = 2L * 1024L * 1024L * 1024L
    const val MAX_COMPRESSION_RATIO = 100.0
    const val RATIO_CHECK_THRESHOLD_BYTES = 1L * 1024L * 1024L

    fun validateEntryName(rawEntryName: String): String? {
        if (rawEntryName.isEmpty() || rawEntryName.length > MAX_PATH_LENGTH) return null
        if (rawEntryName.startsWith('/') || rawEntryName.startsWith('\\')) return null
        if (hasWindowsDrivePrefix(rawEntryName)) return null
        if (rawEntryName.any { FilenameSanitizer.isForbiddenControlOrBidi(it) }) return null

        val normalized = rawEntryName.replace('\\', '/').trimEnd('/')
        if (normalized.isEmpty()) return null

        val segments = normalized.split('/')
        for (segment in segments) {
            if (segment.isEmpty() || segment == "." || segment == "..") return null
            if (FilenameSanitizer.validateFilename(segment) !is FilenameValidationResult.Valid) {
                return null
            }
        }
        return segments.joinToString("/")
    }

    fun resolveExtractionTarget(destDir: File, rawEntryName: String): File? {
        val safeRelative = validateEntryName(rawEntryName) ?: return null
        val canonicalDest = PathSecurity.canonicalize(destDir) ?: return null
        val target = File(destDir, safeRelative)
        val canonicalTarget = PathSecurity.canonicalize(target) ?: return null
        if (!PathSecurity.isWithinRoot(canonicalTarget, canonicalDest) || canonicalTarget == canonicalDest) {
            return null
        }
        return File(canonicalTarget)
    }

    fun checkBombLimits(
        entryCount: Int,
        totalUncompressedBytes: Long,
        compressedBytes: Long,
        uncompressedBytes: Long,
    ): ZipLimitViolation? {
        if (entryCount > MAX_ENTRIES) {
            return ZipLimitViolation.TOO_MANY_ENTRIES
        }
        if (totalUncompressedBytes > MAX_UNCOMPRESSED_BYTES || uncompressedBytes > MAX_UNCOMPRESSED_BYTES) {
            return ZipLimitViolation.TOTAL_SIZE_EXCEEDED
        }
        if (uncompressedBytes >= RATIO_CHECK_THRESHOLD_BYTES) {
            val ratio = if (compressedBytes <= 0L) {
                Double.POSITIVE_INFINITY
            } else {
                uncompressedBytes.toDouble() / compressedBytes.toDouble()
            }
            if (ratio > MAX_COMPRESSION_RATIO) {
                return ZipLimitViolation.COMPRESSION_RATIO_EXCEEDED
            }
        }
        return null
    }

    fun listVirtualDirectory(
        allEntries: List<ZipEntryItem>,
        virtualDir: String,
    ): List<ZipEntryItem> {
        val prefix = virtualDir.trim('/').let { if (it.isEmpty()) "" else "$it/" }
        val directItems = LinkedHashMap<String, ZipEntryItem>()

        for (entry in allEntries) {
            val clean = entry.entryPath.trim('/')
            if (clean.isEmpty()) continue
            if (prefix.isNotEmpty() && !clean.startsWith(prefix)) continue

            val remainder = clean.removePrefix(prefix)
            if (remainder.isEmpty()) continue

            val slashIdx = remainder.indexOf('/')
            if (slashIdx >= 0) {
                val childFolderName = remainder.substring(0, slashIdx)
                val childFolderPath = "$prefix$childFolderName"
                directItems.putIfAbsent(
                    childFolderPath,
                    ZipEntryItem(
                        entryPath = childFolderPath,
                        name = childFolderName,
                        isDirectory = true,
                        compressedSize = 0L,
                        uncompressedSize = 0L,
                        lastModifiedEpochMs = entry.lastModifiedEpochMs,
                    ),
                )
            } else {
                val existing = directItems[clean]
                if (existing == null || !existing.isDirectory || entry.isDirectory) {
                    directItems[clean] = entry.copy(
                        entryPath = clean,
                        name = remainder,
                    )
                }
            }
        }

        return directItems.values.sortedWith(
            compareByDescending<ZipEntryItem> { it.isDirectory }
                .thenComparator { a, b -> FileSorter.naturalCompare(a.name, b.name) },
        )
    }

    private fun hasWindowsDrivePrefix(value: String): Boolean {
        return value.length >= 2 && value[0].isLetter() && value[1] == ':'
    }
}
