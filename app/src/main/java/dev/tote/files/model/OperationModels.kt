package dev.tote.files.model

import androidx.compose.runtime.Immutable

enum class PickerMode {
    OPEN_DOCUMENT,
    CREATE_DOCUMENT,
    GET_CONTENT,
    OPEN_DOCUMENT_TREE,
}

@Immutable
data class PickerRequest(
    val mode: PickerMode,
    val allowMultiple: Boolean = false,
    val mimeFilters: List<String> = emptyList(),
    val initialTitle: String = "",
)

enum class ConflictResolution {
    OVERWRITE,
    SKIP,
    KEEP_BOTH,
}

@Immutable
data class ConflictChoice(
    val resolution: ConflictResolution,
    val applyToAll: Boolean = false,
)

@Immutable
data class ConflictPrompt(
    val existingName: String,
    val destinationPath: String,
)

enum class FileOpKind {
    COPY,
    MOVE,
    DELETE,
    COMPRESS,
    EXTRACT,
}

@Immutable
data class FileOpProgress(
    val kind: FileOpKind,
    val currentItemName: String,
    val completedItems: Int,
    val totalItems: Int,
    val copiedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val isIndeterminate: Boolean = false,
) {
    val fraction: Float
        get() = when {
            isIndeterminate -> 0f
            totalBytes > 0L -> (copiedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
            totalItems > 0 -> (completedItems.toFloat() / totalItems.toFloat()).coerceIn(0f, 1f)
            else -> 0f
        }
}

enum class ClipboardMode {
    COPY,
    MOVE,
}

@Immutable
data class ClipboardState(
    val mode: ClipboardMode,
    val sourcePaths: List<String>,
)

enum class StatusMessage {
    FOLDER_CREATED,
    FILE_CREATED,
    FILE_SAVED,
    RENAMED,
    DELETED,
    COPIED,
    MOVED,
    COMPRESSED,
    EXTRACTED,
    OPERATION_CANCELED,
    CACHE_CLEARED,
    BOOKMARK_ADDED,
    BOOKMARK_REMOVED,
    CHECKSUM_COPIED,
    ERROR_INVALID_NAME,
    ERROR_ALREADY_EXISTS,
    ERROR_READ_DIRECTORY,
    ERROR_OPERATION_FAILED,
    ERROR_READ_ONLY,
    ERROR_SELF_DESTINATION,
    ERROR_ZIP_UNSAFE,
    ERROR_ZIP_CORRUPT,
    ERROR_NO_APP_TO_OPEN,
    ERROR_APK_INSTALL_PERMISSION,
    ERROR_APK_INSTALL_FAILED,
    ERROR_PICKER_FAILED,
    ERROR_FILE_TOO_LARGE,
    ERROR_AUDIO_PLAYBACK,
}

sealed class FileOpException(
    val status: StatusMessage,
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause) {
    class InvalidName(name: String) :
        FileOpException(StatusMessage.ERROR_INVALID_NAME, "Invalid file name: $name")

    class AlreadyExists(path: String) :
        FileOpException(StatusMessage.ERROR_ALREADY_EXISTS, "Target already exists: $path")

    class ReadOnly(path: String) :
        FileOpException(StatusMessage.ERROR_READ_ONLY, "Destination is read-only: $path")

    class SelfDestination(path: String) :
        FileOpException(StatusMessage.ERROR_SELF_DESTINATION, "Cannot place folder inside itself: $path")

    class UnsafeZip(reason: String) :
        FileOpException(StatusMessage.ERROR_ZIP_UNSAFE, "Unsafe ZIP archive: $reason")

    class CorruptZip(reason: String, cause: Throwable? = null) :
        FileOpException(StatusMessage.ERROR_ZIP_CORRUPT, "Corrupt ZIP archive: $reason", cause)

    class IoFailure(reason: String, cause: Throwable? = null) :
        FileOpException(StatusMessage.ERROR_OPERATION_FAILED, reason, cause)

    class FileTooLarge(path: String) :
        FileOpException(StatusMessage.ERROR_FILE_TOO_LARGE, "File exceeds editor size limit: $path")
}
