package dev.tote.files.data

import dev.tote.files.domain.FilenameSanitizer
import dev.tote.files.domain.FilenameValidationResult
import dev.tote.files.domain.MimeClassifier
import dev.tote.files.domain.PathSecurity
import dev.tote.files.domain.ZipSecurity
import dev.tote.files.model.FileItem
import dev.tote.files.model.FileOpException
import dev.tote.files.model.FileOpKind
import dev.tote.files.model.FileOpProgress
import dev.tote.files.model.ZipEntryItem
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipException
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

interface ZipArchiveStore {
    suspend fun listEntries(zipPath: String): Result<List<ZipEntryItem>>
    suspend fun extract(
        zipPath: String,
        entryPaths: Set<String>?,
        destinationDir: String,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<Unit>

    suspend fun compress(
        sourcePaths: List<String>,
        outputZipPath: String,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<FileItem>
}

class LocalZipArchiveRepository(
    private val allowedRootsProvider: () -> Set<String>,
    private val appPrivateDirsProvider: () -> Set<String>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : ZipArchiveStore {

    override suspend fun listEntries(zipPath: String): Result<List<ZipEntryItem>> =
        withContext(ioDispatcher) {
            runZipOp {
                val archiveFile = requireAllowedFile(zipPath)
                if (!archiveFile.isFile || !archiveFile.canRead()) {
                    throw FileOpException.CorruptZip("Archive is not readable: $zipPath")
                }
                when (PureArchiveSupport.detectFormat(archiveFile.name)) {
                    ArchiveFormat.TAR -> PureArchiveSupport.listTarEntries(archiveFile, gzipped = false)
                    ArchiveFormat.TAR_GZ -> PureArchiveSupport.listTarEntries(archiveFile, gzipped = true)
                    ArchiveFormat.GZIP -> PureArchiveSupport.listGzipEntry(archiveFile)
                    ArchiveFormat.ZIP -> listZipEntries(archiveFile)
                }
            }
        }

    private suspend fun listZipEntries(archiveFile: File): List<ZipEntryItem> {
        val items = mutableListOf<ZipEntryItem>()
        var totalUncompressed = 0L

        ZipFile(archiveFile).use { zip ->
            val entries = zip.entries()
            while (entries.hasMoreElements()) {
                currentCoroutineContext().ensureActive()
                val entry = entries.nextElement()
                val safePath = ZipSecurity.validateEntryName(entry.name)
                    ?: throw FileOpException.UnsafeZip("Rejected unsafe entry: ${entry.name}")

                val uncompressed = entry.size.coerceAtLeast(0L)
                val compressed = entry.compressedSize.coerceAtLeast(0L)
                totalUncompressed += uncompressed
                ZipSecurity.checkBombLimits(
                    entryCount = items.size + 1,
                    totalUncompressedBytes = totalUncompressed,
                    compressedBytes = compressed,
                    uncompressedBytes = uncompressed,
                )?.let { violation ->
                    throw FileOpException.UnsafeZip("Archive limit exceeded: $violation")
                }

                items += ZipEntryItem(
                    entryPath = safePath,
                    name = safePath.substringAfterLast('/'),
                    isDirectory = entry.isDirectory,
                    compressedSize = compressed,
                    uncompressedSize = uncompressed,
                    lastModifiedEpochMs = entry.time.coerceAtLeast(0L),
                )
            }
        }
        return items
    }

    override suspend fun extract(
        zipPath: String,
        entryPaths: Set<String>?,
        destinationDir: String,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<Unit> = withContext(ioDispatcher) {
        runZipOp {
            val archiveFile = requireAllowedFile(zipPath)
            val destDir = requireAllowedFile(destinationDir)
            if (!destDir.isDirectory || !destDir.canWrite()) {
                throw FileOpException.ReadOnly(destinationDir)
            }

            when (PureArchiveSupport.detectFormat(archiveFile.name)) {
                ArchiveFormat.TAR -> {
                    PureArchiveSupport.extractTarEntries(
                        archiveFile = archiveFile,
                        gzipped = false,
                        entryPaths = entryPaths,
                        destDir = destDir,
                        ensureSafeDirectory = ::ensureSafeDirectory,
                        onProgress = onProgress,
                    )
                    return@runZipOp
                }
                ArchiveFormat.TAR_GZ -> {
                    PureArchiveSupport.extractTarEntries(
                        archiveFile = archiveFile,
                        gzipped = true,
                        entryPaths = entryPaths,
                        destDir = destDir,
                        ensureSafeDirectory = ::ensureSafeDirectory,
                        onProgress = onProgress,
                    )
                    return@runZipOp
                }
                ArchiveFormat.GZIP -> {
                    PureArchiveSupport.extractGzipFile(
                        archiveFile = archiveFile,
                        destDir = destDir,
                        ensureSafeDirectory = ::ensureSafeDirectory,
                        onProgress = onProgress,
                    )
                    return@runZipOp
                }
                ArchiveFormat.ZIP -> Unit
            }

            ZipFile(archiveFile).use { zip ->
                val matchedEntries = collectExtractionEntries(zip, entryPaths)
                val totalCount = matchedEntries.size
                var totalExtractedBytes = 0L
                val buffer = ByteArray(IO_BUFFER_BYTES)

                for ((index, entryPair) in matchedEntries.withIndex()) {
                    currentCoroutineContext().ensureActive()
                    val (entry, safeRelativePath) = entryPair
                    val target = ZipSecurity.resolveExtractionTarget(destDir, safeRelativePath)
                        ?: throw FileOpException.UnsafeZip("Zip-slip blocked: $safeRelativePath")

                    onProgress(
                        FileOpProgress(
                            kind = FileOpKind.EXTRACT,
                            currentItemName = target.name,
                            completedItems = index,
                            totalItems = totalCount,
                            copiedBytes = totalExtractedBytes,
                        ),
                    )

                    if (entry.isDirectory) {
                        ensureSafeDirectory(destDir, target)
                    } else {
                        totalExtractedBytes = extractEntryFile(
                            zip = zip,
                            entry = entry,
                            destDir = destDir,
                            target = target,
                            entryCountSoFar = index + 1,
                            totalBytesSoFar = totalExtractedBytes,
                            buffer = buffer,
                        )
                    }
                }

                onProgress(
                    FileOpProgress(
                        kind = FileOpKind.EXTRACT,
                        currentItemName = "",
                        completedItems = totalCount,
                        totalItems = totalCount,
                        copiedBytes = totalExtractedBytes,
                    ),
                )
            }
        }
    }

    override suspend fun compress(
        sourcePaths: List<String>,
        outputZipPath: String,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<FileItem> = withContext(ioDispatcher) {
        runZipOp {
            val outputFile = File(outputZipPath)
            val parent = outputFile.parentFile ?: throw FileOpException.IoFailure("Missing output folder")
            requireAllowedFile(parent.path)
            if (!parent.canWrite()) throw FileOpException.ReadOnly(parent.path)
            if (FilenameSanitizer.validateFilename(outputFile.name) !is FilenameValidationResult.Valid) {
                throw FileOpException.InvalidName(outputFile.name)
            }
            val safeOutput = PathSecurity.resolveSafeChild(parent, outputFile.name)
                ?: throw FileOpException.InvalidName(outputFile.name)
            if (safeOutput.exists()) throw FileOpException.AlreadyExists(safeOutput.path)

            val sources = sourcePaths.map { requireAllowedFile(it) }
            val tempZip = File(parent, ".${safeOutput.name}.${System.nanoTime()}.tote.tmp")
            val filesToPack = collectFilesForCompression(sources)
            val totalCount = filesToPack.size

            try {
                ZipOutputStream(BufferedOutputStream(FileOutputStream(tempZip))).use { zos ->
                    val buffer = ByteArray(IO_BUFFER_BYTES)
                    for ((index, entrySpec) in filesToPack.withIndex()) {
                        currentCoroutineContext().ensureActive()
                        onProgress(
                            FileOpProgress(
                                kind = FileOpKind.COMPRESS,
                                currentItemName = entrySpec.file.name,
                                completedItems = index,
                                totalItems = totalCount,
                            ),
                        )
                        writeZipEntry(zos, entrySpec, buffer)
                    }
                }
                if (!tempZip.renameTo(safeOutput)) {
                    throw FileOpException.IoFailure("Unable to finalize archive ${safeOutput.name}")
                }
            } catch (err: Throwable) {
                tempZip.delete()
                throw err
            }

            onProgress(
                FileOpProgress(
                    kind = FileOpKind.COMPRESS,
                    currentItemName = "",
                    completedItems = totalCount,
                    totalItems = totalCount,
                ),
            )
            buildFileItem(safeOutput)
        }
    }

    private fun collectExtractionEntries(
        zip: ZipFile,
        entryPaths: Set<String>?,
    ): List<Pair<ZipEntry, String>> {
        val result = mutableListOf<Pair<ZipEntry, String>>()
        val normalizedFilters = entryPaths?.map { it.trim('/') }?.filter { it.isNotEmpty() }?.toSet()
        val entries = zip.entries()
        var seenCount = 0

        while (entries.hasMoreElements()) {
            val entry = entries.nextElement()
            seenCount++
            if (seenCount > ZipSecurity.MAX_ENTRIES) {
                throw FileOpException.UnsafeZip("Too many archive entries")
            }
            val safePath = ZipSecurity.validateEntryName(entry.name)
                ?: throw FileOpException.UnsafeZip("Rejected unsafe entry: ${entry.name}")
            if (normalizedFilters != null && !matchesSelection(safePath, normalizedFilters)) {
                continue
            }
            result += entry to safePath
        }
        return result
    }

    private fun matchesSelection(entryPath: String, filters: Set<String>): Boolean {
        return filters.any { filter ->
            entryPath == filter || entryPath.startsWith("$filter/")
        }
    }

    private suspend fun extractEntryFile(
        zip: ZipFile,
        entry: ZipEntry,
        destDir: File,
        target: File,
        entryCountSoFar: Int,
        totalBytesSoFar: Long,
        buffer: ByteArray,
    ): Long {
        val parent = target.parentFile ?: throw FileOpException.UnsafeZip("Missing extraction parent")
        ensureSafeDirectory(destDir, parent)

        var runningTotal = totalBytesSoFar
        var entryBytes = 0L
        val compressedSize = entry.compressedSize.coerceAtLeast(0L)

        try {
            zip.getInputStream(entry).use { input ->
                FileOutputStream(target).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        entryBytes += read
                        runningTotal += read
                        ZipSecurity.checkBombLimits(
                            entryCount = entryCountSoFar,
                            totalUncompressedBytes = runningTotal,
                            compressedBytes = compressedSize,
                            uncompressedBytes = entryBytes,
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
        return runningTotal
    }

    private fun ensureSafeDirectory(destDir: File, directory: File) {
        if (!directory.exists() && !directory.mkdirs()) {
            throw FileOpException.IoFailure("Unable to create folder: ${directory.path}")
        }
        val canonicalDest = PathSecurity.canonicalize(destDir)
            ?: throw FileOpException.UnsafeZip("Unable to canonicalize destination")
        val canonicalDir = PathSecurity.canonicalize(directory)
            ?: throw FileOpException.UnsafeZip("Unable to canonicalize extraction directory")
        if (!PathSecurity.isWithinRoot(canonicalDir, canonicalDest)) {
            throw FileOpException.UnsafeZip("Extraction directory escaped destination root")
        }
    }

    private data class CompressionEntry(
        val file: File,
        val archivePath: String,
        val isDirectory: Boolean,
    )

    private fun collectFilesForCompression(sources: List<File>): List<CompressionEntry> {
        val out = mutableListOf<CompressionEntry>()
        val visited = HashSet<String>()
        for (source in sources) {
            appendCompressionTree(source, source.name, visited, out)
        }
        return out
    }

    private fun appendCompressionTree(
        current: File,
        relativePath: String,
        visitedDirs: MutableSet<String>,
        out: MutableList<CompressionEntry>,
    ) {
        if (PathSecurity.isSymbolicLink(current)) return
        if (out.size >= ZipSecurity.MAX_ENTRIES) {
            throw FileOpException.UnsafeZip("Too many items to compress")
        }
        if (current.isDirectory) {
            val canonical = PathSecurity.canonicalize(current) ?: return
            if (!visitedDirs.add(canonical)) return
            val children = current.listFiles().orEmpty()
            if (children.isEmpty()) {
                out += CompressionEntry(current, "$relativePath/", isDirectory = true)
            } else {
                for (child in children) {
                    appendCompressionTree(child, "$relativePath/${child.name}", visitedDirs, out)
                }
            }
        } else if (current.isFile) {
            out += CompressionEntry(current, relativePath, isDirectory = false)
        }
    }

    private suspend fun writeZipEntry(
        zos: ZipOutputStream,
        spec: CompressionEntry,
        buffer: ByteArray,
    ) {
        val entry = ZipEntry(spec.archivePath).apply {
            time = spec.file.lastModified()
        }
        zos.putNextEntry(entry)
        if (!spec.isDirectory) {
            FileInputStream(spec.file).use { input ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val read = input.read(buffer)
                    if (read < 0) break
                    zos.write(buffer, 0, read)
                }
            }
        }
        zos.closeEntry()
    }

    private fun requireAllowedFile(rawPath: String): File {
        val file = File(rawPath)
        val canonical = PathSecurity.canonicalize(file)
            ?: throw FileOpException.IoFailure("Unable to canonicalize path: $rawPath")
        if (PathSecurity.isAppPrivatePath(canonical, appPrivateDirsProvider())) {
            throw FileOpException.IoFailure("Access denied to app-private path")
        }
        val roots = allowedRootsProvider()
        if (roots.isNotEmpty() && !PathSecurity.isWithinAnyRoot(canonical, roots)) {
            throw FileOpException.IoFailure("Path outside allowed storage roots")
        }
        return File(canonical)
    }

    private fun buildFileItem(file: File): FileItem {
        val canonical = PathSecurity.canonicalize(file) ?: file.absolutePath
        val mime = MimeClassifier.ZIP_MIME
        return FileItem(
            path = canonical,
            canonicalPath = canonical,
            name = file.name,
            isDirectory = false,
            isSymlink = false,
            sizeBytes = file.length(),
            lastModifiedEpochMs = file.lastModified(),
            mimeType = mime,
            category = MimeClassifier.categoryFor(file.name, false, mime),
            isHidden = file.name.startsWith('.'),
            isReadable = file.canRead(),
            isWritable = file.canWrite(),
            extension = "zip",
        )
    }

    private inline fun <T> runZipOp(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: FileOpException) {
            Result.failure(err)
        } catch (err: ZipException) {
            Result.failure(FileOpException.CorruptZip(err.message ?: "Invalid ZIP", err))
        } catch (err: IOException) {
            Result.failure(FileOpException.CorruptZip(err.message ?: "ZIP I/O error", err))
        } catch (err: SecurityException) {
            Result.failure(FileOpException.ReadOnly(err.message ?: "Permission denied"))
        }
    }

    companion object {
        private const val IO_BUFFER_BYTES = 64 * 1024
    }
}
