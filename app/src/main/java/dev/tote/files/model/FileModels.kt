package dev.tote.files.model

import androidx.compose.runtime.Immutable

enum class FileCategory {
    FOLDER,
    IMAGE,
    VIDEO,
    AUDIO,
    DOCUMENT,
    ARCHIVE,
    APK,
    CODE,
    OTHER,
}

@Immutable
data class FileItem(
    val path: String,
    val canonicalPath: String,
    val name: String,
    val isDirectory: Boolean,
    val isSymlink: Boolean,
    val sizeBytes: Long,
    val lastModifiedEpochMs: Long,
    val mimeType: String,
    val category: FileCategory,
    val isHidden: Boolean,
    val isReadable: Boolean,
    val isWritable: Boolean,
    val extension: String,
) {
    val isZipArchive: Boolean
        get() = !isDirectory && extension.equals("zip", ignoreCase = true)

    val isApk: Boolean
        get() = !isDirectory && extension.equals("apk", ignoreCase = true)

    val supportsThumbnail: Boolean
        get() = !isDirectory && (
            category == FileCategory.IMAGE ||
                category == FileCategory.VIDEO ||
                category == FileCategory.APK
            )
}

@Immutable
data class ZipEntryItem(
    val entryPath: String,
    val name: String,
    val isDirectory: Boolean,
    val compressedSize: Long,
    val uncompressedSize: Long,
    val lastModifiedEpochMs: Long,
)

@Immutable
data class FileProperties(
    val item: FileItem,
    val recursiveSizeBytes: Long? = null,
    val recursiveItemCount: Int? = null,
    val isComputingSize: Boolean = false,
    val sha256Hex: String? = null,
    val isComputingHash: Boolean = false,
)
