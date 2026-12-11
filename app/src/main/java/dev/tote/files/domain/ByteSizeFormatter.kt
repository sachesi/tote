package dev.tote.files.domain

import dev.tote.files.model.BreadcrumbSegment
import java.io.File
import java.util.Locale

object ByteSizeFormatter {
    private val units = arrayOf("B", "KB", "MB", "GB", "TB")

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"

        var value = safe.toDouble()
        var unitIndex = 0
        while (value >= 1024.0 && unitIndex < units.lastIndex) {
            value /= 1024.0
            unitIndex++
        }
        return if (value >= 100.0) {
            String.format(Locale.US, "%.0f %s", value, units[unitIndex])
        } else {
            String.format(Locale.US, "%.1f %s", value, units[unitIndex])
        }
    }

    fun buildBreadcrumbs(
        currentPath: String,
        rootPath: String,
        rootLabel: String,
        activeZipPath: String? = null,
        zipVirtualDir: String = "",
    ): List<BreadcrumbSegment> {
        val normalizedRoot = PathSecurity.normalizePath(rootPath)
        val normalizedCurrent = PathSecurity.normalizePath(currentPath)
        val segments = mutableListOf<BreadcrumbSegment>()

        if (normalizedRoot.isNotEmpty() && PathSecurity.isWithinRoot(normalizedCurrent, normalizedRoot)) {
            segments += BreadcrumbSegment(label = rootLabel, path = normalizedRoot, isRoot = true)
            val relative = normalizedCurrent.removePrefix(normalizedRoot).trim('/')
            if (relative.isNotEmpty()) {
                var running = normalizedRoot
                for (part in relative.split('/')) {
                    running = "$running/$part"
                    segments += BreadcrumbSegment(label = part, path = running)
                }
            }
        } else if (normalizedCurrent.isNotEmpty()) {
            segments += BreadcrumbSegment(label = "/", path = "/", isRoot = true)
            val relative = normalizedCurrent.trim('/')
            if (relative.isNotEmpty()) {
                var running = ""
                for (part in relative.split('/')) {
                    running = "$running/$part"
                    segments += BreadcrumbSegment(label = part, path = running)
                }
            }
        }

        if (!activeZipPath.isNullOrBlank()) {
            val zipName = File(activeZipPath).name.ifEmpty { activeZipPath }
            segments += BreadcrumbSegment(
                label = zipName,
                path = "",
                isVirtualZip = true,
            )
            val cleanZipDir = zipVirtualDir.trim('/')
            if (cleanZipDir.isNotEmpty()) {
                var runningZip = ""
                for (part in cleanZipDir.split('/')) {
                    runningZip = if (runningZip.isEmpty()) part else "$runningZip/$part"
                    segments += BreadcrumbSegment(
                        label = part,
                        path = runningZip,
                        isVirtualZip = true,
                    )
                }
            }
        }

        return segments
    }
}
