package dev.tote.files.model

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

enum class StorageVolumeKind {
    INTERNAL,
    SD_CARD,
    USB,
}

enum class QuickRootKind {
    DOWNLOADS,
    MOVIES,
    PICTURES,
    DOCUMENTS,
}

@Immutable
data class StorageVolumeInfo(
    val id: String,
    val label: String?,
    val rootPath: String,
    val kind: StorageVolumeKind,
    val totalBytes: Long,
    val freeBytes: Long,
    val isRemovable: Boolean,
    val isReadOnly: Boolean,
    val isPrimary: Boolean,
) {
    val usedBytes: Long
        get() = (totalBytes - freeBytes).coerceAtLeast(0L)

    val usedFraction: Float
        get() = if (totalBytes <= 0L) 0f else (usedBytes.toDouble() / totalBytes.toDouble()).toFloat().coerceIn(0f, 1f)
}

@Immutable
data class QuickRootInfo(
    val kind: QuickRootKind,
    val path: String,
)

@Immutable
@Serializable
data class Bookmark(
    val path: String,
    val label: String,
)

@Immutable
data class BreadcrumbSegment(
    val label: String,
    val path: String,
    val isRoot: Boolean = false,
    val isVirtualZip: Boolean = false,
)
