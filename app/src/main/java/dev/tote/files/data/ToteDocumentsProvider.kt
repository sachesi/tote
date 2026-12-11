package dev.tote.files.data

import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.provider.DocumentsContract.Document
import android.provider.DocumentsContract.Root
import android.provider.DocumentsProvider
import dev.tote.files.R
import dev.tote.files.domain.FilenameSanitizer
import dev.tote.files.domain.FilenameValidationResult
import dev.tote.files.domain.MimeClassifier
import dev.tote.files.domain.PathSecurity
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException
import java.nio.file.Files

class ToteDocumentsProvider : DocumentsProvider() {

    override fun onCreate(): Boolean = true

    override fun queryRoots(projection: Array<out String>?): Cursor {
        val ctx = context ?: return MatrixCursor(resolveRootProjection(projection))
        val cursor = MatrixCursor(resolveRootProjection(projection))
        val volumes = AndroidStorageVolumeRepository.discoverStorageVolumes(ctx)

        for (volume in volumes) {
            val flags = Root.FLAG_LOCAL_ONLY or
                Root.FLAG_SUPPORTS_IS_CHILD or
                if (!volume.isReadOnly) Root.FLAG_SUPPORTS_CREATE else 0
            val title = volume.label ?: ctx.getString(R.string.root_internal_storage)
            cursor.newRow().apply {
                add(Root.COLUMN_ROOT_ID, volume.rootPath)
                add(Root.COLUMN_DOCUMENT_ID, volume.rootPath)
                add(Root.COLUMN_TITLE, title)
                add(Root.COLUMN_SUMMARY, volume.rootPath)
                add(Root.COLUMN_FLAGS, flags)
                add(Root.COLUMN_MIME_TYPES, "*/*")
                add(Root.COLUMN_AVAILABLE_BYTES, volume.freeBytes)
                add(Root.COLUMN_CAPACITY_BYTES, volume.totalBytes)
                add(Root.COLUMN_ICON, R.mipmap.ic_launcher)
            }
        }
        return cursor
    }

    override fun queryDocument(documentId: String, projection: Array<out String>?): Cursor {
        val file = resolveAuthorizedFile(documentId)
        val cursor = MatrixCursor(resolveDocumentProjection(projection))
        includeFile(cursor, file)
        return cursor
    }

    override fun queryChildDocuments(
        parentDocumentId: String,
        projection: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val parent = resolveAuthorizedFile(parentDocumentId)
        if (!parent.isDirectory) {
            throw FileNotFoundException("Not a directory: $parentDocumentId")
        }
        val cursor = MatrixCursor(resolveDocumentProjection(projection))
        val children = parent.listFiles().orEmpty()
        for (child in children) {
            val childCanonical = PathSecurity.canonicalize(child) ?: continue
            if (isPathAuthorized(childCanonical)) {
                includeFile(cursor, child)
            }
        }
        return cursor
    }

    override fun openDocument(
        documentId: String,
        mode: String,
        signal: CancellationSignal?,
    ): ParcelFileDescriptor {
        val file = resolveAuthorizedFile(documentId)
        if (file.isDirectory) {
            throw FileNotFoundException("Cannot open directory as stream: $documentId")
        }
        val accessMode = ParcelFileDescriptor.parseMode(mode)
        val isWriteMode = (accessMode and ParcelFileDescriptor.MODE_WRITE_ONLY) != 0 ||
            (accessMode and ParcelFileDescriptor.MODE_READ_WRITE) != 0
        if (isWriteMode && PathSecurity.isSymbolicLink(file)) {
            throw FileNotFoundException("Refusing to write through symlink: $documentId")
        }
        return ParcelFileDescriptor.open(file, accessMode)
    }

    override fun createDocument(
        parentDocumentId: String,
        mimeType: String,
        displayName: String,
    ): String {
        val parent = resolveAuthorizedFile(parentDocumentId)
        if (!parent.isDirectory || !parent.canWrite()) {
            throw FileNotFoundException("Parent is not writable: $parentDocumentId")
        }
        val safeName = FilenameSanitizer.sanitizeSuggestedTitle(displayName)
        if (FilenameSanitizer.validateFilename(safeName) !is FilenameValidationResult.Valid) {
            throw FileNotFoundException("Invalid display name: $displayName")
        }
        val existingNames = parent.list()?.toSet().orEmpty()
        val uniqueName = FilenameSanitizer.generateUniqueName(safeName, existingNames)
        val target = PathSecurity.resolveSafeChild(parent, uniqueName)
            ?: throw FileNotFoundException("Unsafe child name: $uniqueName")

        val created = if (mimeType == Document.MIME_TYPE_DIR) {
            target.mkdir()
        } else {
            try {
                target.createNewFile()
            } catch (err: IOException) {
                throw FileNotFoundException("Failed to create file: ${err.message}")
            }
        }
        if (!created) {
            throw FileNotFoundException("Unable to create document: $uniqueName")
        }
        return PathSecurity.canonicalize(target) ?: target.absolutePath
    }

    override fun deleteDocument(documentId: String) {
        val target = resolveAuthorizedFile(documentId)
        if (!deleteEntrySafe(target)) {
            throw FileNotFoundException("Failed to delete: $documentId")
        }
    }

    override fun renameDocument(documentId: String, displayName: String): String {
        val source = resolveAuthorizedFile(documentId)
        val parent = source.parentFile ?: throw FileNotFoundException("Missing parent")
        val validated = FilenameSanitizer.validateFilename(displayName)
        if (validated !is FilenameValidationResult.Valid) {
            throw FileNotFoundException("Invalid name: $displayName")
        }
        val target = PathSecurity.resolveSafeChild(parent, validated.name)
            ?: throw FileNotFoundException("Unsafe rename target")
        if (target.exists() || !source.renameTo(target)) {
            throw FileNotFoundException("Unable to rename to ${validated.name}")
        }
        return PathSecurity.canonicalize(target) ?: target.absolutePath
    }

    override fun isChildDocument(parentDocumentId: String, documentId: String): Boolean {
        val parentCanonical = runCatching {
            PathSecurity.canonicalize(resolveAuthorizedFile(parentDocumentId))
        }.getOrNull() ?: return false
        val childCanonical = runCatching {
            PathSecurity.canonicalize(resolveAuthorizedFile(documentId))
        }.getOrNull() ?: return false
        return PathSecurity.isWithinRoot(childCanonical, parentCanonical)
    }

    override fun getDocumentType(documentId: String): String {
        val file = resolveAuthorizedFile(documentId)
        return MimeClassifier.mimeTypeFor(file.name, file.isDirectory)
    }

    private fun includeFile(cursor: MatrixCursor, file: File) {
        val canonical = PathSecurity.canonicalize(file) ?: file.absolutePath
        val isDir = file.isDirectory
        val canWrite = file.canWrite()
        var flags = 0
        if (canWrite) {
            flags = flags or Document.FLAG_SUPPORTS_DELETE or Document.FLAG_SUPPORTS_RENAME
            flags = flags or if (isDir) Document.FLAG_DIR_SUPPORTS_CREATE else Document.FLAG_SUPPORTS_WRITE
        }
        cursor.newRow().apply {
            add(Document.COLUMN_DOCUMENT_ID, canonical)
            add(Document.COLUMN_DISPLAY_NAME, file.name)
            add(Document.COLUMN_SIZE, if (isDir) 0L else file.length())
            add(Document.COLUMN_MIME_TYPE, MimeClassifier.mimeTypeFor(file.name, isDir))
            add(Document.COLUMN_LAST_MODIFIED, file.lastModified())
            add(Document.COLUMN_FLAGS, flags)
        }
    }

    private fun resolveAuthorizedFile(documentId: String): File {
        if (documentId.isBlank() || !documentId.startsWith('/')) {
            throw FileNotFoundException("Malformed document ID")
        }
        val file = File(documentId)
        val isSymlink = PathSecurity.isSymbolicLink(file)
        if (!file.exists() && !isSymlink) {
            throw FileNotFoundException("Document does not exist: $documentId")
        }
        val canonical = PathSecurity.canonicalize(file)
            ?: throw FileNotFoundException("Unable to canonicalize document ID")
        if (!isPathAuthorized(canonical)) {
            throw SecurityException("Document path is outside authorized storage roots")
        }
        return File(canonical)
    }

    private fun isPathAuthorized(canonicalPath: String): Boolean {
        val ctx = context ?: return false
        val privateDirs = AndroidStorageVolumeRepository.collectAppPrivateDirs(ctx)
        if (PathSecurity.isAppPrivatePath(canonicalPath, privateDirs, ctx.packageName)) {
            return false
        }
        val roots = authorizedRoots(ctx)
        return PathSecurity.isWithinAnyRoot(canonicalPath, roots)
    }

    private fun authorizedRoots(ctx: Context): Set<String> {
        return AndroidStorageVolumeRepository.discoverStorageVolumes(ctx)
            .map { it.rootPath }
            .toSet()
    }

    private fun deleteEntrySafe(target: File): Boolean {
        if (PathSecurity.isSymbolicLink(target)) {
            return runCatching { Files.deleteIfExists(target.toPath()) }.getOrDefault(false)
        }
        if (target.isDirectory) {
            for (child in target.listFiles().orEmpty()) {
                if (!deleteEntrySafe(child)) return false
            }
        }
        return target.delete()
    }

    private fun resolveRootProjection(projection: Array<out String>?): Array<out String> {
        return projection ?: DEFAULT_ROOT_PROJECTION
    }

    private fun resolveDocumentProjection(projection: Array<out String>?): Array<out String> {
        return projection ?: DEFAULT_DOCUMENT_PROJECTION
    }

    companion object {
        const val AUTHORITY_SUFFIX = ".documents"

        private val DEFAULT_ROOT_PROJECTION = arrayOf(
            Root.COLUMN_ROOT_ID,
            Root.COLUMN_MIME_TYPES,
            Root.COLUMN_FLAGS,
            Root.COLUMN_ICON,
            Root.COLUMN_TITLE,
            Root.COLUMN_SUMMARY,
            Root.COLUMN_DOCUMENT_ID,
            Root.COLUMN_AVAILABLE_BYTES,
            Root.COLUMN_CAPACITY_BYTES,
        )

        private val DEFAULT_DOCUMENT_PROJECTION = arrayOf(
            Document.COLUMN_DOCUMENT_ID,
            Document.COLUMN_MIME_TYPE,
            Document.COLUMN_DISPLAY_NAME,
            Document.COLUMN_LAST_MODIFIED,
            Document.COLUMN_FLAGS,
            Document.COLUMN_SIZE,
        )
    }
}
