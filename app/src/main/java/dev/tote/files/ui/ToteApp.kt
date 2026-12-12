package dev.tote.files.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import dev.tote.files.R
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.model.ClipboardMode
import dev.tote.files.model.FileItem
import dev.tote.files.ui.components.RetainedOverlaySlot
import dev.tote.files.ui.dialogs.ConflictResolutionDialog
import dev.tote.files.ui.dialogs.DeleteConfirmDialog
import dev.tote.files.ui.dialogs.OperationProgressDialog
import dev.tote.files.ui.dialogs.PropertiesDialog
import dev.tote.files.ui.dialogs.SortOptionsDialog
import dev.tote.files.ui.dialogs.TextInputDialog
import dev.tote.files.ui.media.AudioMiniPlayerBar
import dev.tote.files.ui.settings.SettingsScreen
import dev.tote.files.ui.theme.ToteColors
import dev.tote.files.ui.theme.TouchToteTheme
import dev.tote.files.ui.theme.TvToteTheme
import dev.tote.files.ui.theme.resolveStatusMessage
import dev.tote.files.ui.touch.TouchBrowserShell
import dev.tote.files.ui.touch.TouchFileActionSheet
import dev.tote.files.ui.tv.TvBrowserShell
import dev.tote.files.ui.tv.TvFileActionSheet
import dev.tote.files.ui.viewer.ImageViewerOverlay
import dev.tote.files.ui.viewer.TextEditorOverlay
import kotlinx.coroutines.delay

@Composable
fun ToteApp(
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    onRequestStoragePermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onFinishActivity: () -> Unit,
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val formFactor = rememberDeviceFormFactor()

    BackHandler {
        if (!viewModel.onBackPressed()) {
            if (state.isPickerMode) {
                viewModel.cancelPicker()
            } else {
                onFinishActivity()
            }
        }
    }

    val content: @Composable () -> Unit = {
        ToteAppContent(
            state = state,
            formFactor = formFactor,
            viewModel = viewModel,
            thumbnailCache = thumbnailCache,
            onRequestStoragePermission = onRequestStoragePermission,
            onOpenAppSettings = onOpenAppSettings,
        )
    }

    if (formFactor.isTv) {
        TvToteTheme(content = content)
    } else {
        TouchToteTheme(
            preference = state.preferences.themePreference,
            dynamicColor = state.preferences.dynamicColor,
            content = content,
        )
    }
}

@Composable
private fun ToteAppContent(
    state: BrowserUiState,
    formFactor: DeviceFormFactor,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    onRequestStoragePermission: () -> Unit,
    onOpenAppSettings: () -> Unit,
) {
    if (!state.hasStoragePermission) {
        OnboardingScreen(
            isTv = formFactor.isTv,
            onRequestPermission = onRequestStoragePermission,
            onOpenAppSettings = onOpenAppSettings,
        )
        return
    }

    val snackbarHostState = remember { SnackbarHostState() }
    val statusText = state.statusMessage?.let { resolveStatusMessage(it) }

    LaunchedEffect(state.statusMessage) {
        val text = statusText ?: return@LaunchedEffect
        if (formFactor.isTv) {
            delay(TV_STATUS_TIMEOUT_MS)
            viewModel.dismissStatus()
        } else {
            snackbarHostState.showSnackbar(text)
            viewModel.dismissStatus()
        }
    }

    val showingFullOverlay = state.activeDialog is ActiveDialog.Settings ||
        state.activeDialog is ActiveDialog.ImageViewer ||
        state.activeDialog is ActiveDialog.TextEditor

    Box(modifier = Modifier.fillMaxSize()) {
        RetainedOverlaySlot(visible = !showingFullOverlay) {
            if (formFactor.isTv) {
                TvBrowserShell(
                    state = state,
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                )
            } else {
                TouchBrowserShell(
                    state = state,
                    widthClass = formFactor.widthClass,
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                    snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
                )
            }
        }

        val audioSession = state.audioSession
        if (audioSession != null && !showingFullOverlay) {
            AudioMiniPlayerBar(
                session = audioSession,
                onPrevious = { viewModel.skipAudioTrack(-1) },
                onNext = { viewModel.skipAudioTrack(1) },
                onClose = viewModel::stopAudioPlayback,
                onError = viewModel::onAudioPlaybackError,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(4f)
                    .padding(bottom = if (formFactor.isTv) 16.dp else 80.dp),
            )
        }

        when (val overlay = state.activeDialog) {
            ActiveDialog.Settings -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(5f),
            ) {
                SettingsScreen(
                    preferences = state.preferences,
                    isTv = formFactor.isTv,
                    onSetTheme = viewModel::setThemePreference,
                    onSetDynamicColor = viewModel::setDynamicColor,
                    onToggleShowHidden = viewModel::toggleShowHiddenFiles,
                    onSetFoldersFirst = viewModel::setFoldersFirst,
                    onSetDualPane = viewModel::setDualPaneEnabled,
                    onClearThumbnailCache = viewModel::clearThumbnailCache,
                    onClose = viewModel::dismissDialog,
                )
            }
            is ActiveDialog.ImageViewer -> ImageViewerOverlay(
                images = overlay.images,
                initialIndex = overlay.initialIndex,
                onOpenWith = { viewModel.openExternal(it, forceChooser = true) },
                onShare = { viewModel.shareItems(listOf(it)) },
                onClose = viewModel::dismissDialog,
                modifier = Modifier.zIndex(12f),
            )
            is ActiveDialog.TextEditor -> TextEditorOverlay(
                item = overlay.item,
                initialText = overlay.content,
                isSaving = overlay.isSaving,
                onSave = viewModel::saveTextEditor,
                onOpenWith = { viewModel.openExternal(overlay.item, forceChooser = true) },
                onClose = viewModel::dismissDialog,
                modifier = Modifier.zIndex(12f),
            )
            else -> Unit
        }

        if (formFactor.isTv && statusText != null) {
            TvStatusToast(
                message = statusText,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(20f)
                    .padding(bottom = 28.dp),
            )
        }

        ToteDialogHost(
            state = state,
            isTv = formFactor.isTv,
            viewModel = viewModel,
        )
    }
}

@Composable
private fun ToteDialogHost(
    state: BrowserUiState,
    isTv: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val activeProgress = state.activeOperation
    val conflict = state.conflictPrompt

    if (conflict != null) {
        ConflictResolutionDialog(
            prompt = conflict,
            onResolve = viewModel::resolveConflict,
            onCancelOperation = viewModel::cancelActiveOperation,
        )
    } else if (activeProgress != null) {
        OperationProgressDialog(
            progress = activeProgress,
            onCancel = viewModel::cancelActiveOperation,
        )
    }

    val dialogErrorText = state.dialogError?.let { resolveStatusMessage(it) }

    when (val dialog = state.activeDialog) {
        ActiveDialog.NewFolder -> TextInputDialog(
            title = stringResource(R.string.dialog_new_folder_title),
            hint = stringResource(R.string.dialog_new_folder_hint),
            initialValue = "",
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = viewModel::createFolder,
            onDismiss = viewModel::dismissDialog,
            errorMessage = dialogErrorText,
            onValueChanged = viewModel::clearDialogError,
        )
        ActiveDialog.NewFile -> TextInputDialog(
            title = stringResource(R.string.dialog_new_file_title),
            hint = stringResource(R.string.dialog_new_file_hint),
            initialValue = "",
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = viewModel::createFile,
            onDismiss = viewModel::dismissDialog,
            errorMessage = dialogErrorText,
            onValueChanged = viewModel::clearDialogError,
        )
        is ActiveDialog.Rename -> TextInputDialog(
            title = stringResource(R.string.dialog_rename_title),
            hint = stringResource(R.string.dialog_rename_hint),
            initialValue = dialog.item.name,
            confirmLabel = stringResource(R.string.action_rename),
            onConfirm = { newName -> viewModel.renameItem(dialog.item, newName) },
            onDismiss = viewModel::dismissDialog,
            errorMessage = dialogErrorText,
            onValueChanged = viewModel::clearDialogError,
        )
        is ActiveDialog.Compress -> TextInputDialog(
            title = stringResource(R.string.dialog_compress_title),
            hint = stringResource(R.string.dialog_compress_hint),
            initialValue = dialog.suggestedName,
            confirmLabel = stringResource(R.string.action_create),
            onConfirm = { archiveName -> viewModel.compressItems(dialog.sourcePaths, archiveName) },
            onDismiss = viewModel::dismissDialog,
            errorMessage = dialogErrorText,
            onValueChanged = viewModel::clearDialogError,
        )
        is ActiveDialog.DeleteConfirm -> DeleteConfirmDialog(
            itemCount = dialog.items.size,
            totalBytes = dialog.totalBytes,
            onConfirm = { viewModel.confirmDelete(dialog.items) },
            onDismiss = viewModel::dismissDialog,
        )
        is ActiveDialog.Properties -> PropertiesDialog(
            properties = dialog.properties,
            onComputeSha256 = viewModel::computePropertiesSha256,
            onCopySha256 = viewModel::copyChecksumToClipboard,
            onDismiss = viewModel::dismissDialog,
        )
        ActiveDialog.SortSheet -> SortOptionsDialog(
            sortSpec = state.preferences.sortSpec,
            showHidden = state.preferences.showHiddenFiles,
            onSelectSort = viewModel::updateSort,
            onToggleFoldersFirst = viewModel::setFoldersFirst,
            onToggleShowHidden = viewModel::toggleShowHiddenFiles,
            onDismiss = viewModel::dismissDialog,
        )
        is ActiveDialog.ActionSheet -> FileActionSheetHost(
            item = dialog.item,
            state = state,
            isTv = isTv,
            viewModel = viewModel,
        )
        ActiveDialog.Settings, is ActiveDialog.ImageViewer, is ActiveDialog.TextEditor, null -> Unit
    }
}

@Composable
private fun FileActionSheetHost(
    item: FileItem,
    state: BrowserUiState,
    isTv: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val isBookmarked = state.preferences.bookmarks.any { it.path == item.path }
    val canTransferOtherPane = state.canTransferToOtherPane
    val onOpen = {
        viewModel.dismissDialog()
        viewModel.onItemActivated(item)
    }
    val onOpenWith = { viewModel.openExternal(item, forceChooser = true) }
    val onInstallApk = { viewModel.requestInstallApk(item) }
    val onExtractHere = { viewModel.extractArchive(item.path, null) }
    val onExtractToOtherPane = { viewModel.extractArchiveToOtherPane(item.path, null) }
    val onShare = { viewModel.shareItems(listOf(item)) }
    val onCopy = { viewModel.stageClipboard(listOf(item.path), ClipboardMode.COPY) }
    val onMove = { viewModel.stageClipboard(listOf(item.path), ClipboardMode.MOVE) }
    val onCopyToOtherPane = { viewModel.copyToOtherPane(listOf(item.path)) }
    val onMoveToOtherPane = { viewModel.moveToOtherPane(listOf(item.path)) }
    val onRename = { viewModel.openRenameDialog(item) }
    val onToggleBookmark = {
        viewModel.dismissDialog()
        viewModel.toggleBookmarkForPath(item.path)
    }
    val onCompress = { viewModel.openCompressDialog(listOf(item.path)) }
    val onProperties = { viewModel.openProperties(item) }
    val onDelete = { viewModel.openDeleteConfirmation(listOf(item)) }

    if (isTv) {
        TvFileActionSheet(
            item = item,
            isBookmarked = isBookmarked,
            isSelected = item.path in state.selectedPaths,
            canTransferToOtherPane = canTransferOtherPane,
            onOpen = onOpen,
            onOpenWith = onOpenWith,
            onInstallApk = onInstallApk,
            onExtractHere = onExtractHere,
            onExtractToOtherPane = onExtractToOtherPane,
            onToggleSelect = {
                viewModel.dismissDialog()
                viewModel.toggleSelection(item.path)
            },
            onShare = onShare,
            onCopy = onCopy,
            onMove = onMove,
            onCopyToOtherPane = onCopyToOtherPane,
            onMoveToOtherPane = onMoveToOtherPane,
            onRename = onRename,
            onToggleBookmark = onToggleBookmark,
            onCompress = onCompress,
            onProperties = onProperties,
            onDelete = onDelete,
            onDismiss = viewModel::dismissDialog,
        )
    } else {
        TouchFileActionSheet(
            item = item,
            isBookmarked = isBookmarked,
            canTransferToOtherPane = canTransferOtherPane,
            onOpen = onOpen,
            onOpenWith = onOpenWith,
            onInstallApk = onInstallApk,
            onExtractHere = onExtractHere,
            onExtractToOtherPane = onExtractToOtherPane,
            onShare = onShare,
            onCopy = onCopy,
            onMove = onMove,
            onCopyToOtherPane = onCopyToOtherPane,
            onMoveToOtherPane = onMoveToOtherPane,
            onRename = onRename,
            onToggleBookmark = onToggleBookmark,
            onCompress = onCompress,
            onProperties = onProperties,
            onDelete = onDelete,
            onDismiss = viewModel::dismissDialog,
        )
    }
}

@Composable
private fun TvStatusToast(
    message: String,
    modifier: Modifier = Modifier,
) {
    val shape = RoundedCornerShape(12.dp)
    Box(
        modifier = modifier
            .background(ToteColors.SheetBackground, shape)
            .border(1.dp, ToteColors.SpecularRimBrush, shape)
            .padding(horizontal = 20.dp, vertical = 12.dp),
    ) {
        Text(
            text = message,
            color = ToteColors.TextPrimary,
        )
    }
}

private const val TV_STATUS_TIMEOUT_MS = 2_800L
