package dev.tote.files.data

import dev.tote.files.domain.FilenameSanitizer
import dev.tote.files.domain.FilenameValidationResult
import dev.tote.files.domain.MimeClassifier
import dev.tote.files.domain.PathSecurity
import dev.tote.files.model.ConflictChoice
import dev.tote.files.model.ConflictPrompt
import dev.tote.files.model.ConflictResolution
import dev.tote.files.model.FileItem
import dev.tote.files.model.FileOpException
import dev.tote.files.model.FileOpKind
import dev.tote.files.model.FileOpProgress
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest
import java.util.ArrayDeque

interface FileOperationsStore {
    suspend fun listDirectory(path: String): Result<List<FileItem>>
    fun searchRecursive(
        rootPath: String,
        query: String,
        showHidden: Boolean,
        maxDepth: Int = DEFAULT_SEARCH_DEPTH,
        maxResults: Int = DEFAULT_SEARCH_RESULTS,
    ): Flow<List<FileItem>>

    suspend fun createDirectory(parentPath: String, name: String): Result<FileItem>
    suspend fun createEmptyFile(
        parentPath: String,
        name: String,
        allowExisting: Boolean = true,
    ): Result<FileItem>
    suspend fun rename(sourcePath: String, newName: String): Result<FileItem>
    suspend fun delete(paths: List<String>, onProgress: (FileOpProgress) -> Unit): Result<Unit>
    suspend fun copyOrMove(
        sources: List<String>,
        destinationDir: String,
        move: Boolean,
        onConflict: suspend (ConflictPrompt) -> ConflictChoice,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<Unit>

    suspend fun computeFolderStats(path: String): Result<Pair<Long, Int>>
    suspend fun computeSha256(path: String): Result<String>
    suspend fun inspectItem(path: String): Result<FileItem>
    suspend fun readTextFile(path: String, maxBytes: Long = DEFAULT_MAX_TEXT_BYTES): Result<String>
    suspend fun writeTextFile(path: String, content: String): Result<Unit>

    companion object {
        const val DEFAULT_SEARCH_DEPTH = 12
        const val DEFAULT_SEARCH_RESULTS = 500
        const val DEFAULT_MAX_TEXT_BYTES = 2L * 1024L * 1024L
    }
}

class LocalFileOperationsRepository(
    private val allowedRootsProvider: () -> Set<String>,
    private val appPrivateDirsProvider: () -> Set<String>,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : FileOperationsStore {

    override suspend fun listDirectory(path: String): Result<List<FileItem>> = withContext(ioDispatcher) {
        runFileOp {
            val dir = requireAllowedExistingFile(path)
            if (!dir.isDirectory || !dir.canRead()) {
                throw FileOpException.IoFailure("Directory is not readable: $path")
            }
            val children = dir.listFiles() ?: throw FileOpException.IoFailure("Failed to list: $path")
            children.map { child -> toFileItem(child) }
        }
    }

    override fun searchRecursive(
        rootPath: String,
        query: String,
        showHidden: Boolean,
        maxDepth: Int,
        maxResults: Int,
    ): Flow<List<FileItem>> = flow {
        val needle = query.trim().lowercase()
        if (needle.isEmpty()) {
            emit(emptyList())
            return@flow
        }
        val rootDir = runCatching { requireAllowedExistingFile(rootPath) }.getOrNull()
        if (rootDir == null || !rootDir.isDirectory) {
            emit(emptyList())
            return@flow
        }

        val matches = mutableListOf<FileItem>()
        val visitedDirs = HashSet<String>()
        val queue = ArrayDeque<Pair<File, Int>>()
        PathSecurity.canonicalize(rootDir)?.let { visitedDirs.add(it) }
        queue.add(rootDir to 0)

        while (queue.isNotEmpty() && matches.size < maxResults) {
            currentCoroutineContext().ensureActive()
            val (dir, depth) = queue.removeFirst()
            val children = dir.listFiles() ?: continue
            var batchAdded = false

            for (child in children) {
                if (matches.size >= maxResults) break
                val name = child.name
                if (!showHidden && name.startsWith('.')) continue

                if (name.lowercase().contains(needle)) {
                    matches += toFileItem(child)
                    batchAdded = true
                }
                if (child.isDirectory && depth < maxDepth && !PathSecurity.isSymbolicLink(child)) {
                    val canonicalChild = PathSecurity.canonicalize(child)
                    if (canonicalChild != null && visitedDirs.add(canonicalChild)) {
                        queue.add(child to (depth + 1))
                    }
                }
            }
            if (batchAdded) {
                emit(matches.toList())
            }
        }
        emit(matches.toList())
    }.flowOn(ioDispatcher)

    override suspend fun createDirectory(parentPath: String, name: String): Result<FileItem> =
        withContext(ioDispatcher) {
            runFileOp {
                val target = resolveWritableChildTarget(parentPath, name)
                if (target.exists()) throw FileOpException.AlreadyExists(target.path)
                if (!target.mkdir()) {
                    throw FileOpException.IoFailure("Failed to create folder: ${target.path}")
                }
                toFileItem(target)
            }
        }

    override suspend fun createEmptyFile(
        parentPath: String,
        name: String,
        allowExisting: Boolean,
    ): Result<FileItem> =
        withContext(ioDispatcher) {
            runFileOp {
                val target = resolveWritableChildTarget(parentPath, name)
                if (!target.exists()) {
                    try {
                        if (!target.createNewFile()) {
                            throw FileOpException.IoFailure("Failed to create file: ${target.path}")
                        }
                    } catch (err: IOException) {
                        throw FileOpException.IoFailure("Failed to create file: ${target.path}", err)
                    }
                } else if (!allowExisting || target.isDirectory) {
                    throw FileOpException.AlreadyExists(target.path)
                }
                toFileItem(target)
            }
        }

    override suspend fun rename(sourcePath: String, newName: String): Result<FileItem> =
        withContext(ioDispatcher) {
            runFileOp {
                val source = requireAllowedExistingFile(sourcePath)
                val parent = source.parentFile ?: throw FileOpException.IoFailure("No parent directory")
                val target = resolveWritableChildTarget(parent.path, newName)
                if (target.exists() && target.canonicalPath != source.canonicalPath) {
                    throw FileOpException.AlreadyExists(target.path)
                }
                if (!source.renameTo(target)) {
                    throw FileOpException.IoFailure("Failed to rename ${source.path} to ${target.path}")
                }
                toFileItem(target)
            }
        }

    override suspend fun delete(
        paths: List<String>,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<Unit> = withContext(ioDispatcher) {
        runFileOp {
            val total = paths.size
            for ((index, path) in paths.withIndex()) {
                currentCoroutineContext().ensureActive()
                val target = requireAllowedExistingFile(path)
                onProgress(
                    FileOpProgress(
                        kind = FileOpKind.DELETE,
                        currentItemName = target.name,
                        completedItems = index,
                        totalItems = total,
                    ),
                )
                deleteRecursivelySafe(target)
            }
            onProgress(
                FileOpProgress(
                    kind = FileOpKind.DELETE,
                    currentItemName = "",
                    completedItems = total,
                    totalItems = total,
                ),
            )
        }
    }

    override suspend fun copyOrMove(
        sources: List<String>,
        destinationDir: String,
        move: Boolean,
        onConflict: suspend (ConflictPrompt) -> ConflictChoice,
        onProgress: (FileOpProgress) -> Unit,
    ): Result<Unit> = withContext(ioDispatcher) {
        runFileOp {
            val dest = requireAllowedExistingFile(destinationDir)
            if (!dest.isDirectory || !dest.canWrite()) {
                throw FileOpException.ReadOnly(destinationDir)
            }
            val destCanonical = PathSecurity.canonicalize(dest)
                ?: throw FileOpException.IoFailure("Unable to canonicalize destination")

            val resolvedSources = sources.map { requireAllowedExistingFile(it) }
            val totalBytes = resolvedSources.sumOf { estimateBytesSafe(it, HashSet()) }
            val progressTracker = TransferTracker(
                kind = if (move) FileOpKind.MOVE else FileOpKind.COPY,
                totalItems = resolvedSources.size,
                totalBytes = totalBytes,
                onProgress = onProgress,
            )
            var batchPolicy: ConflictResolution? = null

            for ((index, source) in resolvedSources.withIndex()) {
                currentCoroutineContext().ensureActive()
                val srcCanonical = PathSecurity.canonicalize(source)
                    ?: throw FileOpException.IoFailure("Unable to canonicalize source")
                if (source.isDirectory && PathSecurity.isSelfOrDescendant(srcCanonical, destCanonical)) {
                    throw FileOpException.SelfDestination(destCanonical)
                }

                val desiredTarget = PathSecurity.resolveSafeChild(dest, source.name)
                    ?: throw FileOpException.InvalidName(source.name)
                if (move && srcCanonical == desiredTarget.path) {
                    progressTracker.markItemComplete(index + 1, source.name)
                    continue
                }

                val resolved = resolveTargetConflict(
                    destDir = dest,
                    desiredTarget = desiredTarget,
                    batchPolicy = batchPolicy,
                    onConflict = onConflict,
                )
                batchPolicy = resolved.updatedBatchPolicy
                val finalTarget = resolved.targetFile
                if (finalTarget == null) {
                    progressTracker.markItemComplete(index + 1, source.name)
                    continue
                }

                transferSingleEntry(
                    source = source,
                    target = finalTarget,
                    move = move,
                    overwrite = resolved.overwrite,
                    tracker = progressTracker,
                    itemIndex = index,
                )
                progressTracker.markItemComplete(index + 1, source.name)
            }
        }
    }

    override suspend fun computeFolderStats(path: String): Result<Pair<Long, Int>> =
        withContext(ioDispatcher) {
            runFileOp {
                val root = requireAllowedExistingFile(path)
                if (!root.isDirectory) return@runFileOp (root.length() to 1)
                var totalBytes = 0L
                var count = 0
                val visited = HashSet<String>()
                val stack = ArrayDeque<File>()
                PathSecurity.canonicalize(root)?.let { visited.add(it) }
                stack.add(root)

                while (stack.isNotEmpty()) {
                    currentCoroutineContext().ensureActive()
                    val current = stack.removeLast()
                    val children = current.listFiles() ?: continue
                    for (child in children) {
                        count++
                        if (PathSecurity.isSymbolicLink(child)) continue
                        if (child.isDirectory) {
                            val canonical = PathSecurity.canonicalize(child)
                            if (canonical != null && visited.add(canonical)) {
                                stack.add(child)
                            }
                        } else {
                            totalBytes += child.length()
                        }
                    }
                }
                totalBytes to count
            }
        }

    override suspend fun computeSha256(path: String): Result<String> = withContext(ioDispatcher) {
        runFileOp {
            val file = requireAllowedExistingFile(path)
            if (!file.isFile || !file.canRead()) {
                throw FileOpException.IoFailure("File is not readable: $path")
            }
            val digest = MessageDigest.getInstance("SHA-256")
            val buffer = ByteArray(HASH_BUFFER_BYTES)
            try {
                FileInputStream(file).use { stream ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = stream.read(buffer)
                        if (read < 0) break
                        digest.update(buffer, 0, read)
                    }
                }
            } catch (err: IOException) {
                throw FileOpException.IoFailure("Failed to hash ${file.name}", err)
            }
            digest.digest().toHexString()
        }
    }

    override suspend fun inspectItem(path: String): Result<FileItem> = withContext(ioDispatcher) {
        runFileOp {
            val file = requireAllowedExistingFile(path)
            toFileItem(file)
        }
    }

    override suspend fun readTextFile(path: String, maxBytes: Long): Result<String> =
        withContext(ioDispatcher) {
            runFileOp {
                val file = requireAllowedExistingFile(path)
                if (!file.isFile || !file.canRead()) {
                    throw FileOpException.IoFailure("File is not readable: $path")
                }
                if (file.length() > maxBytes) {
                    throw FileOpException.FileTooLarge(path)
                }
                file.readText(Charsets.UTF_8)
            }
        }

    override suspend fun writeTextFile(path: String, content: String): Result<Unit> =
        withContext(ioDispatcher) {
            runFileOp {
                val target = requireAllowedExistingFile(path)
                if (!target.isFile || !target.canWrite()) {
                    throw FileOpException.ReadOnly(path)
                }
                val parent = target.parentFile ?: throw FileOpException.IoFailure("Missing parent directory")
                val temp = File(parent, ".${target.name}.${System.nanoTime()}.tote.tmp")
                try {
                    FileOutputStream(temp).use { stream ->
                        stream.write(content.toByteArray(Charsets.UTF_8))
                        stream.flush()
                        runCatching { stream.fd.sync() }
                    }
                    if (!temp.renameTo(target)) {
                        target.writeText(content, Charsets.UTF_8)
                        temp.delete()
                    }
                } catch (err: Throwable) {
                    temp.delete()
                    if (err is CancellationException || err is FileOpException) throw err
                    throw FileOpException.IoFailure("Failed to save ${target.name}", err)
                }
            }
        }

    private fun resolveWritableChildTarget(parentPath: String, rawName: String): File {
        val parent = requireAllowedExistingFile(parentPath)
        if (!parent.isDirectory || !parent.canWrite()) {
            throw FileOpException.ReadOnly(parentPath)
        }
        val validated = FilenameSanitizer.validateFilename(rawName)
        if (validated !is FilenameValidationResult.Valid) {
            throw FileOpException.InvalidName(rawName)
        }
        return PathSecurity.resolveSafeChild(parent, validated.name)
            ?: throw FileOpException.InvalidName(rawName)
    }

    private fun requireAllowedExistingFile(rawPath: String): File {
        val file = File(rawPath)
        val isSymlink = PathSecurity.isSymbolicLink(file)
        if (!file.exists() && !isSymlink) {
            throw FileOpException.IoFailure("Path does not exist: $rawPath")
        }
        val checkPath = if (isSymlink) {
            val parentCanonical = file.parentFile?.let { PathSecurity.canonicalize(it) }
                ?: throw FileOpException.IoFailure("Unable to resolve symlink parent")
            "$parentCanonical/${file.name}"
        } else {
            PathSecurity.canonicalize(file)
                ?: throw FileOpException.IoFailure("Unable to canonicalize path: $rawPath")
        }
        val privateDirs = appPrivateDirsProvider()
        if (PathSecurity.isAppPrivatePath(checkPath, privateDirs)) {
            throw FileOpException.IoFailure("Access denied to app-private path")
        }
        val allowedRoots = allowedRootsProvider()
        if (allowedRoots.isNotEmpty() && !PathSecurity.isWithinAnyRoot(checkPath, allowedRoots)) {
            throw FileOpException.IoFailure("Path is outside allowed storage roots")
        }
        return file
    }

    private suspend fun deleteRecursivelySafe(target: File) {
        currentCoroutineContext().ensureActive()
        // Never traverse through symlinks; delete the link entry itself.
        if (PathSecurity.isSymbolicLink(target)) {
            if (!Files.deleteIfExists(target.toPath())) {
                throw FileOpException.IoFailure("Failed to delete symlink: ${target.path}")
            }
            return
        }
        if (target.isDirectory) {
            val children = target.listFiles() ?: emptyArray()
            for (child in children) {
                deleteRecursivelySafe(child)
            }
        }
        if (!target.delete()) {
            throw FileOpException.IoFailure("Failed to delete: ${target.path}")
        }
    }

    private data class ConflictResolvedTarget(
        val targetFile: File?,
        val overwrite: Boolean,
        val updatedBatchPolicy: ConflictResolution?,
    )

    private suspend fun resolveTargetConflict(
        destDir: File,
        desiredTarget: File,
        batchPolicy: ConflictResolution?,
        onConflict: suspend (ConflictPrompt) -> ConflictChoice,
    ): ConflictResolvedTarget {
        if (!desiredTarget.exists() && !PathSecurity.isSymbolicLink(desiredTarget)) {
            return ConflictResolvedTarget(desiredTarget, overwrite = false, updatedBatchPolicy = batchPolicy)
        }
        val decision = if (batchPolicy != null) {
            ConflictChoice(batchPolicy, applyToAll = true)
        } else {
            onConflict(ConflictPrompt(existingName = desiredTarget.name, destinationPath = desiredTarget.path))
        }
        val nextBatch = if (decision.applyToAll) decision.resolution else batchPolicy
        return when (decision.resolution) {
            ConflictResolution.SKIP -> ConflictResolvedTarget(null, overwrite = false, updatedBatchPolicy = nextBatch)
            ConflictResolution.OVERWRITE ->
                ConflictResolvedTarget(desiredTarget, overwrite = true, updatedBatchPolicy = nextBatch)
            ConflictResolution.KEEP_BOTH -> {
                val existingNames = destDir.list()?.toSet().orEmpty()
                val uniqueName = FilenameSanitizer.generateUniqueName(desiredTarget.name, existingNames)
                val uniqueTarget = PathSecurity.resolveSafeChild(destDir, uniqueName)
                    ?: throw FileOpException.InvalidName(uniqueName)
                ConflictResolvedTarget(uniqueTarget, overwrite = false, updatedBatchPolicy = nextBatch)
            }
        }
    }

    private suspend fun transferSingleEntry(
        source: File,
        target: File,
        move: Boolean,
        overwrite: Boolean,
        tracker: TransferTracker,
        itemIndex: Int,
    ) {
        if (overwrite && (target.exists() || PathSecurity.isSymbolicLink(target))) {
            if (target.isDirectory && !source.isDirectory) {
                deleteRecursivelySafe(target)
            } else if (!target.isDirectory && source.isDirectory) {
                deleteRecursivelySafe(target)
            }
        }

        if (move && tryAtomicMove(source, target, overwrite)) {
            tracker.addBytes(if (source.isFile) target.length() else 0L, itemIndex, target.name)
            return
        }

        copyRecursivelySafe(source, target, visitedDirs = HashSet(), tracker = tracker, itemIndex = itemIndex)
        if (move) {
            deleteRecursivelySafe(source)
        }
    }

    private fun tryAtomicMove(source: File, target: File, overwrite: Boolean): Boolean {
        if (target.exists() && !overwrite) return false
        if (overwrite && target.exists() && !target.isDirectory && !target.delete()) {
            return false
        }
        return source.renameTo(target)
    }

    private suspend fun copyRecursivelySafe(
        source: File,
        target: File,
        visitedDirs: MutableSet<String>,
        tracker: TransferTracker,
        itemIndex: Int,
    ) {
        currentCoroutineContext().ensureActive()
        if (PathSecurity.isSymbolicLink(source)) return

        if (source.isDirectory) {
            val canonicalSrc = PathSecurity.canonicalize(source) ?: return
            if (!visitedDirs.add(canonicalSrc)) return
            if (!target.exists() && !target.mkdirs()) {
                throw FileOpException.IoFailure("Failed to create folder: ${target.path}")
            }
            val children = source.listFiles() ?: emptyArray()
            for (child in children) {
                val childTarget = PathSecurity.resolveSafeChild(target, child.name)
                    ?: throw FileOpException.InvalidName(child.name)
                copyRecursivelySafe(child, childTarget, visitedDirs, tracker, itemIndex)
            }
            return
        }

        copyFileAtomically(source, target, tracker, itemIndex)
    }

    private suspend fun copyFileAtomically(
        source: File,
        target: File,
        tracker: TransferTracker,
        itemIndex: Int,
    ) {
        val parent = target.parentFile ?: throw FileOpException.IoFailure("Missing parent directory")
        val tempFile = File(parent, ".${target.name}.${System.nanoTime()}.tote.tmp")
        val buffer = ByteArray(COPY_BUFFER_BYTES)
        try {
            FileInputStream(source).use { input ->
                FileOutputStream(tempFile).use { output ->
                    while (true) {
                        currentCoroutineContext().ensureActive()
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        tracker.addBytes(read.toLong(), itemIndex, source.name)
                    }
                    output.flush()
                }
            }
            if (target.exists() && !target.delete()) {
                throw FileOpException.IoFailure("Unable to replace ${target.path}")
            }
            if (!tempFile.renameTo(target)) {
                throw FileOpException.IoFailure("Unable to finalize copy to ${target.path}")
            }
            target.setLastModified(source.lastModified())
        } catch (err: Throwable) {
            tempFile.delete()
            if (err is CancellationException || err is FileOpException) throw err
            throw FileOpException.IoFailure("Copy failed for ${source.name}", err)
        }
    }

    private fun estimateBytesSafe(file: File, visited: MutableSet<String>): Long {
        if (PathSecurity.isSymbolicLink(file)) return 0L
        if (!file.isDirectory) return file.length()
        val canonical = PathSecurity.canonicalize(file) ?: return 0L
        if (!visited.add(canonical)) return 0L
        return file.listFiles()?.sumOf { estimateBytesSafe(it, visited) } ?: 0L
    }

    private fun toFileItem(file: File): FileItem {
        val isSymlink = PathSecurity.isSymbolicLink(file)
        val isDir = file.isDirectory
        val name = file.name
        val mime = MimeClassifier.mimeTypeFor(name, isDir)
        val ext = if (isDir) "" else MimeClassifier.extensionOf(name)
        val canonical = if (isSymlink) {
            val parent = file.parentFile?.let { PathSecurity.canonicalize(it) }
            if (parent != null) "$parent/$name" else file.absolutePath
        } else {
            PathSecurity.canonicalize(file) ?: file.absolutePath
        }
        return FileItem(
            path = PathSecurity.normalizePath(file.absolutePath),
            canonicalPath = canonical,
            name = name,
            isDirectory = isDir,
            isSymlink = isSymlink,
            sizeBytes = if (isDir) 0L else file.length(),
            lastModifiedEpochMs = file.lastModified(),
            mimeType = mime,
            category = MimeClassifier.categoryFor(name, isDir, mime),
            isHidden = name.startsWith('.'),
            isReadable = file.canRead(),
            isWritable = file.canWrite(),
            extension = ext,
        )
    }

    private inline fun <T> runFileOp(block: () -> T): Result<T> {
        return try {
            Result.success(block())
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (err: FileOpException) {
            Result.failure(err)
        } catch (err: SecurityException) {
            Result.failure(FileOpException.ReadOnly(err.message ?: "Permission denied"))
        } catch (err: IOException) {
            Result.failure(FileOpException.IoFailure(err.message ?: "I/O failure", err))
        }
    }

    private class TransferTracker(
        private val kind: FileOpKind,
        private val totalItems: Int,
        private val totalBytes: Long,
        private val onProgress: (FileOpProgress) -> Unit,
    ) {
        private var copiedBytes = 0L
        private var lastEmittedBytes = 0L

        fun addBytes(delta: Long, completedItems: Int, currentName: String) {
            copiedBytes += delta
            if (copiedBytes - lastEmittedBytes >= PROGRESS_EMIT_STEP_BYTES || copiedBytes >= totalBytes) {
                lastEmittedBytes = copiedBytes
                emit(completedItems, currentName)
            }
        }

        fun markItemComplete(completedItems: Int, currentName: String) {
            emit(completedItems, currentName)
        }

        private fun emit(completedItems: Int, currentName: String) {
            onProgress(
                FileOpProgress(
                    kind = kind,
                    currentItemName = currentName,
                    completedItems = completedItems,
                    totalItems = totalItems,
                    copiedBytes = copiedBytes,
                    totalBytes = totalBytes,
                ),
            )
        }
    }

    private fun ByteArray.toHexString(): String {
        val out = CharArray(size * 2)
        for (i in indices) {
            val v = this[i].toInt() and 0xFF
            out[i * 2] = HEX_CHARS[v ushr 4]
            out[i * 2 + 1] = HEX_CHARS[v and 0x0F]
        }
        return String(out)
    }

    companion object {
        private val HEX_CHARS = "0123456789abcdef".toCharArray()
        private const val COPY_BUFFER_BYTES = 64 * 1024
        private const val HASH_BUFFER_BYTES = 64 * 1024
        private const val PROGRESS_EMIT_STEP_BYTES = 256 * 1024L
    }
}
