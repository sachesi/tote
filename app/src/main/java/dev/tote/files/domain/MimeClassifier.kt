package dev.tote.files.domain

import dev.tote.files.model.FileCategory

object MimeClassifier {
    const val DIRECTORY_MIME = "vnd.android.document/directory"
    const val GENERIC_MIME = "application/octet-stream"
    const val APK_MIME = "application/vnd.android.package-archive"
    const val ZIP_MIME = "application/zip"

    private val extensionToMime = mapOf(
        // Images
        "jpg" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "png" to "image/png",
        "webp" to "image/webp",
        "gif" to "image/gif",
        "bmp" to "image/bmp",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "avif" to "image/avif",
        "svg" to "image/svg+xml",
        "ico" to "image/x-icon",
        // Video
        "mp4" to "video/mp4",
        "m4v" to "video/mp4",
        "mkv" to "video/x-matroska",
        "webm" to "video/webm",
        "avi" to "video/x-msvideo",
        "mov" to "video/quicktime",
        "ts" to "video/mp2t",
        "3gp" to "video/3gpp",
        // Audio
        "mp3" to "audio/mpeg",
        "flac" to "audio/flac",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "wav" to "audio/wav",
        "m4a" to "audio/mp4",
        "aac" to "audio/aac",
        // Documents
        "pdf" to "application/pdf",
        "txt" to "text/plain",
        "md" to "text/markdown",
        "csv" to "text/csv",
        "rtf" to "application/rtf",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "epub" to "application/epub+zip",
        // Archives
        "zip" to ZIP_MIME,
        "tar" to "application/x-tar",
        "gz" to "application/gzip",
        "tgz" to "application/gzip",
        "bz2" to "application/x-bzip2",
        "xz" to "application/x-xz",
        "7z" to "application/x-7z-compressed",
        "rar" to "application/vnd.rar",
        // Packages
        "apk" to APK_MIME,
        // Code & config
        "json" to "application/json",
        "xml" to "application/xml",
        "html" to "text/html",
        "htm" to "text/html",
        "css" to "text/css",
        "js" to "text/javascript",
        "kt" to "text/x-kotlin",
        "kts" to "text/x-kotlin",
        "java" to "text/x-java-source",
        "py" to "text/x-python",
        "sh" to "text/x-shellscript",
        "yaml" to "text/yaml",
        "yml" to "text/yaml",
        "toml" to "application/toml",
        "ini" to "text/plain",
        "conf" to "text/plain",
        "log" to "text/plain",
        "c" to "text/x-c",
        "h" to "text/x-c",
        "cpp" to "text/x-c++",
        "rs" to "text/x-rust",
    )

    private val codeExtensions = setOf(
        "json", "xml", "html", "htm", "css", "js", "kt", "kts", "java",
        "py", "sh", "yaml", "yml", "toml", "ini", "conf", "c", "h", "cpp", "rs",
    )

    private val archiveExtensions = setOf("zip", "tar", "gz", "tgz", "bz2", "xz", "7z", "rar")

    private val mimePattern = Regex("^[a-z0-9!#$&^_.+-]+/[a-z0-9*!#$&^_.+-]+$")

    fun extensionOf(fileName: String): String {
        val dotIndex = fileName.lastIndexOf('.')
        if (dotIndex <= 0 || dotIndex == fileName.lastIndex) return ""
        return fileName.substring(dotIndex + 1).lowercase()
    }

    fun mimeTypeFor(fileName: String, isDirectory: Boolean): String {
        if (isDirectory) return DIRECTORY_MIME
        val ext = extensionOf(fileName)
        return extensionToMime[ext] ?: GENERIC_MIME
    }

    fun categoryFor(fileName: String, isDirectory: Boolean, mimeType: String): FileCategory {
        if (isDirectory) return FileCategory.FOLDER
        val ext = extensionOf(fileName)
        return when {
            ext == "apk" || mimeType == APK_MIME -> FileCategory.APK
            ext in archiveExtensions || mimeType == ZIP_MIME -> FileCategory.ARCHIVE
            ext in codeExtensions -> FileCategory.CODE
            mimeType.startsWith("image/") -> FileCategory.IMAGE
            mimeType.startsWith("video/") -> FileCategory.VIDEO
            mimeType.startsWith("audio/") -> FileCategory.AUDIO
            mimeType.startsWith("text/") ||
                mimeType == "application/pdf" ||
                mimeType.contains("word") ||
                mimeType.contains("excel") ||
                mimeType.contains("powerpoint") ||
                mimeType.contains("officedocument") ||
                mimeType == "application/epub+zip" -> FileCategory.DOCUMENT
            else -> FileCategory.OTHER
        }
    }

    fun sanitizeMimeFilters(rawFilters: Collection<String>): List<String> {
        val cleaned = rawFilters
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() && (it == "*/*" || mimePattern.matches(it)) }
            .distinct()
        return if ("*/*" in cleaned) emptyList() else cleaned
    }

    fun matchesMimeFilters(
        mimeType: String,
        extension: String,
        filters: List<String>,
    ): Boolean {
        if (filters.isEmpty()) return true
        val normalizedMime = mimeType.lowercase()
        val inferred = extensionToMime[extension.lowercase()]
        return filters.any { filter ->
            matchesSingleFilter(normalizedMime, filter) ||
                (inferred != null && matchesSingleFilter(inferred, filter))
        }
    }

    private fun matchesSingleFilter(mime: String, filter: String): Boolean {
        if (filter == "*/*") return true
        if (filter.endsWith("/*")) {
            val prefix = filter.removeSuffix("*")
            return mime.startsWith(prefix)
        }
        return mime == filter
    }
}
