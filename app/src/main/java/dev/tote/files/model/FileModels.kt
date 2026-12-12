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

enum class FileCategoryFilter {
    ALL,
    IMAGES,
    VIDEO,
    AUDIO,
    DOCUMENTS,
    ARCHIVES,
    APKS,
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
        get() = isSupportedArchive

    val isSupportedArchive: Boolean
        get() {
            if (isDirectory) return false
            val lower = name.lowercase()
            return lower.endsWith(".zip") ||
                lower.endsWith(".tar") ||
                lower.endsWith(".tar.gz") ||
                lower.endsWith(".tgz") ||
                lower.endsWith(".gz")
        }

    val isApk: Boolean
        get() = !isDirectory && extension.equals("apk", ignoreCase = true)

    val isPdf: Boolean
        get() = !isDirectory && extension.equals("pdf", ignoreCase = true)

    val isImage: Boolean
        get() = !isDirectory && category == FileCategory.IMAGE

    val isAudio: Boolean
        get() = !isDirectory && category == FileCategory.AUDIO

    val isTextEditable: Boolean
        get() = !isDirectory && (
            category == FileCategory.CODE ||
                mimeType.startsWith("text/") ||
                extension.lowercase() in TEXT_EXTENSIONS
            )

    val supportsThumbnail: Boolean
        get() = !isDirectory && (
            category == FileCategory.IMAGE ||
                category == FileCategory.VIDEO ||
                category == FileCategory.APK ||
                isPdf
            )

    companion object {
        private val TEXT_EXTENSIONS = setOf(
            "txt", "md", "markdown", "log", "csv", "tsv", "ini", "cfg", "conf",
            "properties", "env", "toml", "yaml", "yml", "json", "xml", "html",
            "htm", "css", "js", "ts", "kt", "kts", "java", "py", "sh", "rs",
            "c", "h", "cpp", "hpp", "gradle", "sql", "gitignore", "pro",
        )
    }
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
