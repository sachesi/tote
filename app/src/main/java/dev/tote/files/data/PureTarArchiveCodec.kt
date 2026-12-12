package dev.tote.files.data

import dev.tote.files.domain.ZipSecurity
import dev.tote.files.model.FileOpException
import dev.tote.files.model.FileOpKind
import dev.tote.files.model.FileOpProgress
import dev.tote.files.model.ZipEntryItem
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.BufferedInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.zip.GZIPInputStream

internal enum class ArchiveFormat {
    ZIP,
    TAR,
    TAR_GZ,
    GZIP,
}

internal object PureArchiveSupport {

    private const val TAR_BLOCK_SIZE = 512
    private const val IO_BUFFER_BYTES = 64 * 1024

    fun detectFormat(path: String): ArchiveFormat {
        val lower = path.lowercase()
        return when {
            lower.endsWith(".tar.gz") || lower.endsWith(".tgz") -> ArchiveFormat.TAR_GZ
            lower.endsWith(".tar") -> ArchiveFormat.TAR
            lower.endsWith(".gz") -> ArchiveFormat.GZIP
            else -> ArchiveFormat.ZIP
        }
    }

    suspend fun listTarEntries(archiveFile: File, gzipped: Boolean): List<ZipEntryItem> {
        val items = mutableListOf<ZipEntryItem>()
        var totalUncompressed = 0L
        openTarStream(archiveFile, gzipped).use { stream ->
            var pendingLongName: String? = null
            val header = ByteArray(TAR_BLOCK_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val headerRead = readFullyOrEof(stream, header)
                if (headerRead == 0 || isZeroBlock(header)) break
                if (headerRead < TAR_BLOCK_SIZE) {
                    throw FileOpException.CorruptZip("Truncated TAR header")
                }

                val typeFlag = header[156].toInt().toChar()
                val size = parseOctal(header, 124, 12)
                if (size < 0L) throw FileOpException.CorruptZip("Invalid TAR entry size")
                val mtimeMs = parseOctal(header, 136, 12) * 1_000L

                if (typeFlag == 'L') {
                    pendingLongName = readBoundedTextPayload(stream, size)
                    skipTarPadding(stream, size)
                    continue
                }
                if (typeFlag == 'x' || typeFlag == 'g') {
                    val paxText = readBoundedTextPayload(stream, size)
                    skipTarPadding(stream, size)
                    if (typeFlag == 'x') {
                        parsePaxPath(paxText)?.let { pendingLongName = it }
                    }
                    continue
                }

                val rawName = pendingLongName ?: parseTarName(header)
                pendingLongName = null

                val isDir = typeFlag == '5' || rawName.endsWith('/')
                val isRegular = typeFlag == '0' || typeFlag == '\u0000'
                if (isDir || isRegular) {
                    val safePath = ZipSecurity.validateEntryName(rawName)
                        ?: throw FileOpException.UnsafeZip("Rejected unsafe archive entry: $rawName")
                    totalUncompressed += size
                    ZipSecurity.checkBombLimits(
                        entryCount = items.size + 1,
                        totalUncompressedBytes = totalUncompressed,
                        compressedBytes = archiveFile.length().coerceAtLeast(1L),
                        uncompressedBytes = size,
                    )?.let { violation ->
                        throw FileOpException.UnsafeZip("Archive limit exceeded: $violation")
                    }
                    items += ZipEntryItem(
                        entryPath = safePath,
                        name = safePath.substringAfterLast('/'),
                        isDirectory = isDir,
                        compressedSize = size,
                        uncompressedSize = size,
                        lastModifiedEpochMs = mtimeMs.coerceAtLeast(0L),
                    )
                }
                skipExact(stream, size + tarPaddingBytes(size))
            }
        }
        return items
    }

    suspend fun extractTarEntries(
        archiveFile: File,
        gzipped: Boolean,
        entryPaths: Set<String>?,
        destDir: File,
        ensureSafeDirectory: (File, File) -> Unit,
        onProgress: (FileOpProgress) -> Unit,
    ) {
        val filters = entryPaths?.map { it.trim('/') }?.filter { it.isNotEmpty() }?.toSet()
        val buffer = ByteArray(IO_BUFFER_BYTES)
        var entryCount = 0
        var totalExtractedBytes = 0L
        val archiveSize = archiveFile.length().coerceAtLeast(1L)

        openTarStream(archiveFile, gzipped).use { stream ->
            var pendingLongName: String? = null
            val header = ByteArray(TAR_BLOCK_SIZE)
            while (true) {
                currentCoroutineContext().ensureActive()
                val headerRead = readFullyOrEof(stream, header)
                if (headerRead == 0 || isZeroBlock(header)) break
                if (headerRead < TAR_BLOCK_SIZE) {
                    throw FileOpException.CorruptZip("Truncated TAR header")
                }

                val typeFlag = header[156].toInt().toChar()
                val size = parseOctal(header, 124, 12)
                if (size < 0L) throw FileOpException.CorruptZip("Invalid TAR entry size")

                if (typeFlag == 'L') {
                    pendingLongName = readBoundedTextPayload(stream, size)
                    skipTarPadding(stream, size)
                    continue
                }
                if (typeFlag == 'x' || typeFlag == 'g') {
                    val paxText = readBoundedTextPayload(stream, size)
                    skipTarPadding(stream, size)
                    if (typeFlag == 'x') {
                        parsePaxPath(paxText)?.let { pendingLongName = it }
                    }
                    continue
                }

                val rawName = pendingLongName ?: parseTarName(header)
                pendingLongName = null

                val isDir = typeFlag == '5' || rawName.endsWith('/')
                val isRegular = typeFlag == '0' || typeFlag == '\u0000'
                if (!isDir && !isRegular) {
                    skipExact(stream, size + tarPaddingBytes(size))
                    continue
                }

                val safePath = ZipSecurity.validateEntryName(rawName)
                    ?: throw FileOpException.UnsafeZip("Rejected unsafe archive entry: $rawName")
                if (filters != null && filters.none { safePath == it || safePath.startsWith("$it/") }) {
                    skipExact(stream, size + tarPaddingBytes(size))
                    continue
                }

                entryCount++
                val target = ZipSecurity.resolveExtractionTarget(destDir, safePath)
                    ?: throw FileOpException.UnsafeZip("Path traversal blocked: $safePath")

                onProgress(
                    FileOpProgress(
                        kind = FileOpKind.EXTRACT,
                        currentItemName = target.name,
                        completedItems = entryCount - 1,
                        totalItems = entryCount,
                        copiedBytes = totalExtractedBytes,
                        isIndeterminate = true,
                    ),
                )

                if (isDir) {
                    ensureSafeDirectory(destDir, target)
                    skipExact(stream, size + tarPaddingBytes(size))
                } else {
                    val parent = target.parentFile ?: throw FileOpException.UnsafeZip("Missing parent")
                    ensureSafeDirectory(destDir, parent)
                    totalExtractedBytes = copyTarFilePayload(
                        stream = stream,
                        target = target,
                        size = size,
                        archiveSize = archiveSize,
                        entryCount = entryCount,
                        runningBytes = totalExtractedBytes,
                        buffer = buffer,
                    )
                    skipTarPadding(stream, size)
                }
            }
        }

        onProgress(
            FileOpProgress(
                kind = FileOpKind.EXTRACT,
                currentItemName = "",
                completedItems = entryCount,
                totalItems = entryCount,
                copiedBytes = totalExtractedBytes,
            ),
        )
    }

    fun listGzipEntry(archiveFile: File): List<ZipEntryItem> {
        val innerName = deriveGzipInnerName(archiveFile.name)
        val safePath = ZipSecurity.validateEntryName(innerName)
            ?: throw FileOpException.UnsafeZip("Rejected unsafe GZIP name: $innerName")
        return listOf(
            ZipEntryItem(
                entryPath = safePath,
                name = safePath,
                isDirectory = false,
                compressedSize = archiveFile.length(),
                uncompressedSize = archiveFile.length(),
                lastModifiedEpochMs = archiveFile.lastModified(),
            ),
        )
    }

    suspend fun extractGzipFile(
        archiveFile: File,
        destDir: File,
        ensureSafeDirectory: (File, File) -> Unit,
        onProgress: (FileOpProgress) -> Unit,
    ) {
        val innerName = deriveGzipInnerName(archiveFile.name)
        val safePath = ZipSecurity.validateEntryName(innerName)
            ?: throw FileOpException.UnsafeZip("Rejected unsafe GZIP name: $innerName")
        val target = ZipSecurity.resolveExtractionTarget(destDir, safePath)
            ?: throw FileOpException.UnsafeZip("Path traversal blocked: $safePath")
        val parent = target.parentFile ?: throw FileOpException.UnsafeZip("Missing parent")
        ensureSafeDirectory(destDir, parent)

        val buffer = ByteArray(IO_BUFFER_BYTES)
        val compressedSize = archiveFile.length().coerceAtLeast(1L)
        var totalWritten = 0L

        onProgress(
            FileOpProgress(
                kind = FileOpKind.EXTRACT,
                currentItemName = target.name,
                completedItems = 0,
                totalItems = 1,
                isIndeterminate = true,
            ),
        )

        try {
            GZIPInputStream(BufferedInputStream(FileInputStream(archiveFile))).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        totalWritten += read
                        ZipSecurity.checkBombLimits(
                            entryCount = 1,
                            totalUncompressedBytes = totalWritten,
                            compressedBytes = compressedSize,
                            uncompressedBytes = totalWritten,
                        )?.let { violation ->
                            throw FileOpException.UnsafeZip("Extraction aborted: $violation")
                        }
                        output.write(buffer, 0, read)
                    }
                    output.flush()
                }
            }
        } catch (err: Throwable) {
            target.delete()
            throw err
        }

        onProgress(
            FileOpProgress(
                kind = FileOpKind.EXTRACT,
                currentItemName = "",
                completedItems = 1,
                totalItems = 1,
                copiedBytes = totalWritten,
            ),
        )
    }

    private suspend fun copyTarFilePayload(
        stream: InputStream,
        target: File,
        size: Long,
        archiveSize: Long,
        entryCount: Int,
        runningBytes: Long,
        buffer: ByteArray,
    ): Long {
        var remaining = size
        var total = runningBytes
        var writtenForEntry = 0L
        try {
            FileOutputStream(target).use { output ->
                while (remaining > 0L) {
                    currentCoroutineContext().ensureActive()
                    val toRead = minOf(remaining, buffer.size.toLong()).toInt()
                    val read = stream.read(buffer, 0, toRead)
                    if (read < 0) throw FileOpException.CorruptZip("Unexpected EOF in TAR entry")
                    remaining -= read
                    writtenForEntry += read
                    total += read
                    ZipSecurity.checkBombLimits(
                        entryCount = entryCount,
                        totalUncompressedBytes = total,
                        compressedBytes = archiveSize,
                        uncompressedBytes = writtenForEntry,
                    )?.let { violation ->
                        throw FileOpException.UnsafeZip("Extraction aborted: $violation")
                    }
                    output.write(buffer, 0, read)
                }
                output.flush()
            }
        } catch (err: Throwable) {
            target.delete()
            throw err
        }
        return total
    }

    private fun openTarStream(archiveFile: File, gzipped: Boolean): InputStream {
        val buffered = BufferedInputStream(FileInputStream(archiveFile))
        return if (gzipped) GZIPInputStream(buffered) else buffered
    }

    private fun deriveGzipInnerName(fileName: String): String {
        val stripped = if (fileName.endsWith(".gz", ignoreCase = true)) {
            fileName.dropLast(3)
        } else {
            fileName
        }
        return stripped.ifBlank { "extracted.bin" }
    }

    private fun parseTarName(header: ByteArray): String {
        val name = parseNullTerminatedString(header, 0, 100)
        val prefix = parseNullTerminatedString(header, 345, 155)
        return if (prefix.isNotEmpty()) "$prefix/$name" else name
    }

    private fun parseNullTerminatedString(bytes: ByteArray, offset: Int, length: Int): String {
        var end = offset
        val limit = (offset + length).coerceAtMost(bytes.size)
        while (end < limit && bytes[end] != 0.toByte()) end++
        return String(bytes, offset, end - offset, Charsets.UTF_8)
    }

    private fun parseOctal(bytes: ByteArray, offset: Int, length: Int): Long {
        var result = 0L
        var seenDigit = false
        val limit = (offset + length).coerceAtMost(bytes.size)
        for (i in offset until limit) {
            val b = bytes[i].toInt() and 0xFF
            if (b == 0) break
            if (b == ' '.code) {
                if (seenDigit) break
                continue
            }
            if (b !in '0'.code..'7'.code) return -1L
            seenDigit = true
            result = (result shl 3) + (b - '0'.code)
        }
        return result
    }

    private fun parsePaxPath(paxText: String): String? {
        for (line in paxText.lineSequence()) {
            val spaceIdx = line.indexOf(' ')
            if (spaceIdx <= 0) continue
            val record = line.substring(spaceIdx + 1)
            if (record.startsWith("path=")) {
                return record.removePrefix("path=")
            }
        }
        return null
    }

    private fun readBoundedTextPayload(stream: InputStream, size: Long): String {
        if (size <= 0L || size > 64 * 1024L) {
            throw FileOpException.UnsafeZip("Oversized TAR metadata header")
        }
        val bytes = ByteArray(size.toInt())
        val read = readFullyOrEof(stream, bytes)
        if (read < bytes.size) throw FileOpException.CorruptZip("Truncated TAR metadata")
        return String(bytes, Charsets.UTF_8).trimEnd('\u0000')
    }

    private fun readFullyOrEof(stream: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val read = stream.read(buffer, offset, buffer.size - offset)
            if (read < 0) break
            offset += read
        }
        return offset
    }

    private fun isZeroBlock(block: ByteArray): Boolean = block.all { it == 0.toByte() }

    private fun tarPaddingBytes(size: Long): Long {
        val rem = size % TAR_BLOCK_SIZE
        return if (rem == 0L) 0L else TAR_BLOCK_SIZE - rem
    }

    private fun skipTarPadding(stream: InputStream, size: Long) {
        skipExact(stream, tarPaddingBytes(size))
    }

    private fun skipExact(stream: InputStream, count: Long) {
        var remaining = count
        val scratch = ByteArray(4096)
        while (remaining > 0L) {
            val toRead = minOf(remaining, scratch.size.toLong()).toInt()
            val read = stream.read(scratch, 0, toRead)
            if (read < 0) break
            remaining -= read
        }
    }
}
