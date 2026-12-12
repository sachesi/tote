package dev.tote.files.ui

import androidx.compose.runtime.Immutable
import dev.tote.files.domain.PathSecurity
import dev.tote.files.model.AppPreferences
import dev.tote.files.model.ClipboardState
import dev.tote.files.model.ConflictPrompt
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.FileItem
import dev.tote.files.model.FileOpProgress
import dev.tote.files.model.FileProperties
import dev.tote.files.model.PickerMode
import dev.tote.files.model.PickerRequest
import dev.tote.files.model.QuickRootInfo
import dev.tote.files.model.StatusMessage
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.ZipEntryItem
import dev.tote.files.ui.media.AudioSession

sealed interface ActiveDialog {
    data object NewFolder : ActiveDialog
    data object NewFile : ActiveDialog
    data class Rename(val item: FileItem) : ActiveDialog
    data class DeleteConfirm(val items: List<FileItem>, val totalBytes: Long) : ActiveDialog
    data class Compress(val sourcePaths: List<String>, val suggestedName: String) : ActiveDialog
    data class Properties(val properties: FileProperties) : ActiveDialog
    data class ActionSheet(val item: FileItem, val paneIndex: Int = 0) : ActiveDialog
    data class ImageViewer(val images: List<FileItem>, val initialIndex: Int) : ActiveDialog
    data class TextEditor(val item: FileItem, val content: String, val isSaving: Boolean = false) : ActiveDialog
    data object SortSheet : ActiveDialog
    data object Settings : ActiveDialog
}

sealed interface BrowserEffect {
    data class OpenFile(val item: FileItem, val forceChooser: Boolean) : BrowserEffect
    data class ShareFiles(val items: List<FileItem>) : BrowserEffect
    data class InstallApk(val item: FileItem) : BrowserEffect
    data class CompletePickerFiles(val items: List<FileItem>, val writable: Boolean) : BrowserEffect
    data class CompletePickerTree(val directoryPath: String) : BrowserEffect
    data object CancelPicker : BrowserEffect
    data class CopyText(val text: String) : BrowserEffect
}

@Immutable
data class PaneState(
    val currentPath: String = "",
    val activeZipPath: String? = null,
    val zipVirtualDir: String = "",
    val entries: List<FileItem> = emptyList(),
    val zipEntries: List<ZipEntryItem> = emptyList(),
    val isLoading: Boolean = false,
    val directoryError: StatusMessage? = null,
    val selectedPaths: Set<String> = emptySet(),
    val selectedZipEntryPaths: Set<String> = emptySet(),
) {
    val isZipMode: Boolean
        get() = activeZipPath != null

    val isSelectionMode: Boolean
        get() = selectedPaths.isNotEmpty() || selectedZipEntryPaths.isNotEmpty()
}

@Immutable
data class BrowserUiState(
    val hasStoragePermission: Boolean = false,
    val pickerRequest: PickerRequest? = null,
    val volumes: List<StorageVolumeInfo> = emptyList(),
    val quickRoots: List<QuickRootInfo> = emptyList(),
    val panes: List<PaneState> = listOf(PaneState(), PaneState()),
    val activePaneIndex: Int = 0,
    val searchActive: Boolean = false,
    val searchQuery: String = "",
    val searchResults: List<FileItem> = emptyList(),
    val isSearching: Boolean = false,
    val categoryFilter: FileCategoryFilter = FileCategoryFilter.ALL,
    val audioSession: AudioSession? = null,
    val clipboard: ClipboardState? = null,
    val preferences: AppPreferences = AppPreferences(),
    val createFileName: String = "",
    val activeOperation: FileOpProgress? = null,
    val conflictPrompt: ConflictPrompt? = null,
    val activeDialog: ActiveDialog? = null,
    val dialogError: StatusMessage? = null,
    val statusMessage: StatusMessage? = null,
) {
    val isPickerMode: Boolean
        get() = pickerRequest != null

    val isDualPaneActive: Boolean
        get() = preferences.dualPaneEnabled && !isPickerMode

    val activePane: PaneState
        get() = panes[activePaneIndex.coerceIn(0, panes.lastIndex)]

    val otherPaneIndex: Int
        get() = if (activePaneIndex == 0) 1 else 0

    val otherPane: PaneState
        get() = panes[otherPaneIndex]

    val canTransferToOtherPane: Boolean
        get() = isDualPaneActive &&
            otherPane.currentPath.isNotEmpty() &&
            otherPane.activeZipPath == null

    val currentPath: String
        get() = activePane.currentPath

    val activeZipPath: String?
        get() = activePane.activeZipPath

    val zipVirtualDir: String
        get() = activePane.zipVirtualDir

    val entries: List<FileItem>
        get() = activePane.entries

    val zipEntries: List<ZipEntryItem>
        get() = activePane.zipEntries

    val isLoading: Boolean
        get() = activePane.isLoading

    val directoryError: StatusMessage?
        get() = activePane.directoryError

    val selectedPaths: Set<String>
        get() = activePane.selectedPaths

    val selectedZipEntryPaths: Set<String>
        get() = activePane.selectedZipEntryPaths

    val isZipMode: Boolean
        get() = activePane.isZipMode

    val isSelectionMode: Boolean
        get() = activePane.isSelectionMode

    val isDirectoryTreePicker: Boolean
        get() = pickerRequest?.mode == PickerMode.OPEN_DOCUMENT_TREE

    val currentRoot: StorageVolumeInfo?
        get() = rootForPath(currentPath)

    val canCreateInCurrentDir: Boolean
        get() = !isZipMode && currentPath.isNotEmpty() && currentRoot?.isReadOnly != true

    val isCurrentFolderBookmarked: Boolean
        get() = currentPath.isNotEmpty() && preferences.bookmarks.any { it.path == currentPath }

    fun rootForPath(path: String): StorageVolumeInfo? {
        return volumes.firstOrNull { PathSecurity.isWithinRoot(path, it.rootPath) }
            ?: volumes.firstOrNull { it.isPrimary }
            ?: volumes.firstOrNull()
    }
}
