package dev.tote.files.ui.tv

import androidx.annotation.DrawableRes
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Border
import androidx.tv.material3.Button
import androidx.tv.material3.ButtonDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.ListItem
import androidx.tv.material3.ListItemDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import dev.tote.files.R
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.domain.ByteSizeFormatter
import dev.tote.files.model.BreadcrumbSegment
import dev.tote.files.model.ClipboardMode
import dev.tote.files.model.FileItem
import dev.tote.files.model.PickerMode
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.ViewMode
import dev.tote.files.model.ZipEntryItem
import dev.tote.files.ui.BrowserUiState
import dev.tote.files.ui.FileBrowserViewModel
import dev.tote.files.ui.PaneState
import dev.tote.files.ui.components.FileThumbnail
import dev.tote.files.ui.dialogs.TextInputDialog
import dev.tote.files.ui.theme.ToteColors
import dev.tote.files.ui.theme.formatEpochTimestamp
import dev.tote.files.ui.theme.resolveQuickRootIcon
import dev.tote.files.ui.theme.resolveQuickRootLabel
import dev.tote.files.ui.theme.resolveStatusMessage
import dev.tote.files.ui.theme.resolveVolumeIcon
import dev.tote.files.ui.theme.resolveVolumeLabel

private val TvSidebarShape = RoundedCornerShape(16.dp)
private val TvPaneShape = RoundedCornerShape(16.dp)
private val TvRowShape = RoundedCornerShape(12.dp)
private val TvCardShape = RoundedCornerShape(14.dp)
private val TvChipShape = RoundedCornerShape(10.dp)

@Composable
fun TvBrowserShell(
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    modifier: Modifier = Modifier,
) {
    var showSearchInputDialog by remember { mutableStateOf(false) }
    var showCreateNameDialog by remember { mutableStateOf(false) }
    var restoreFocusPath by remember(state.currentPath, state.activeZipPath, state.zipVirtualDir) {
        mutableStateOf<String?>(null)
    }
    val paneFirstRequesters = remember { listOf(FocusRequester(), FocusRequester()) }
    val paneRestoreRequesters = remember { listOf(FocusRequester(), FocusRequester()) }
    val sidebarFallbackRequester = remember { FocusRequester() }

    val activePane = state.activePane
    LaunchedEffect(
        activePane.currentPath,
        activePane.activeZipPath,
        activePane.zipVirtualDir,
        activePane.isLoading,
        state.activeDialog == null,
    ) {
        if (!activePane.isLoading && state.activeDialog == null && !showSearchInputDialog && !showCreateNameDialog) {
            val paneIdx = state.activePaneIndex
            val hasRestoreTarget = !activePane.isZipMode && restoreFocusPath != null &&
                activePane.entries.any { it.path == restoreFocusPath }
            val hasItems = if (activePane.isZipMode) {
                activePane.zipEntries.isNotEmpty()
            } else {
                activePane.entries.isNotEmpty()
            }
            val target = when {
                hasRestoreTarget -> paneRestoreRequesters[paneIdx]
                hasItems -> paneFirstRequesters[paneIdx]
                else -> sidebarFallbackRequester
            }
            runCatching { target.requestFocus() }
        }
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .background(ToteColors.Background)
            .padding(horizontal = if (state.isDualPaneActive) 18.dp else 24.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.spacedBy(if (state.isDualPaneActive) 14.dp else 20.dp),
    ) {
        TvSidebar(
            state = state,
            widthDp = if (state.isDualPaneActive) 232 else 276,
            firstItemRequester = sidebarFallbackRequester,
            onSelectPath = viewModel::navigateToDirectory,
            onOpenSettings = viewModel::openSettings,
        )

        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (state.isPickerMode) {
                TvPickerHeaderBar(
                    state = state,
                    onEditCreateName = { showCreateNameDialog = true },
                    onConfirm = viewModel::confirmPickerAction,
                    onCancel = viewModel::cancelPicker,
                )
            }

            if (!state.isDualPaneActive) {
                TvBreadcrumbRow(
                    paneIndex = 0,
                    pane = state.panes[0],
                    state = state,
                    viewModel = viewModel,
                )
            }

            TvToolbarRow(
                state = state,
                viewModel = viewModel,
                onOpenSearchDialog = { showSearchInputDialog = true },
            )

            if (state.isLoading || state.isSearching) {
                LinearProgressIndicator(
                    color = ToteColors.Accent,
                    trackColor = ToteColors.SurfaceElevated,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp),
                )
            }

            if (!state.isDualPaneActive) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                ) {
                    TvContentPane(
                        paneIndex = 0,
                        pane = state.panes[0],
                        state = state,
                        viewModel = viewModel,
                        thumbnailCache = thumbnailCache,
                        firstItemRequester = paneFirstRequesters[0],
                        restoreFocusPath = restoreFocusPath,
                        restoreItemRequester = paneRestoreRequesters[0],
                        onRememberFocusPath = { restoreFocusPath = it },
                    )
                }
            } else {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    for (paneIdx in 0..1) {
                        TvDualPaneColumn(
                            paneIndex = paneIdx,
                            pane = state.panes[paneIdx],
                            state = state,
                            viewModel = viewModel,
                            thumbnailCache = thumbnailCache,
                            firstItemRequester = paneFirstRequesters[paneIdx],
                            restoreFocusPath = if (state.activePaneIndex == paneIdx) restoreFocusPath else null,
                            restoreItemRequester = paneRestoreRequesters[paneIdx],
                            onRememberFocusPath = { restoreFocusPath = it },
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxHeight(),
                        )
                    }
                }
            }
        }
    }

    if (showSearchInputDialog) {
        TextInputDialog(
            title = stringResource(R.string.action_search),
            hint = stringResource(R.string.search_hint),
            initialValue = state.searchQuery,
            confirmLabel = stringResource(R.string.action_search),
            onConfirm = { query ->
                showSearchInputDialog = false
                viewModel.openSearch()
                viewModel.updateSearchQuery(query)
            },
            onDismiss = { showSearchInputDialog = false },
        )
    }

    if (showCreateNameDialog) {
        TextInputDialog(
            title = stringResource(R.string.picker_title_create),
            hint = stringResource(R.string.picker_filename_hint),
            initialValue = state.createFileName,
            confirmLabel = stringResource(R.string.action_confirm),
            onConfirm = { newName ->
                showCreateNameDialog = false
                viewModel.updateCreateFileName(newName)
            },
            onDismiss = { showCreateNameDialog = false },
        )
    }
}

@Composable
private fun TvDualPaneColumn(
    paneIndex: Int,
    pane: PaneState,
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    firstItemRequester: FocusRequester,
    restoreFocusPath: String?,
    restoreItemRequester: FocusRequester,
    onRememberFocusPath: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val isActive = state.activePaneIndex == paneIndex
    Column(
        modifier = modifier
            .background(ToteColors.Surface.copy(alpha = 0.42f), TvPaneShape)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) ToteColors.Accent.copy(alpha = 0.7f) else ToteColors.HairlineBorder,
                shape = TvPaneShape,
            )
            .onFocusChanged { focusState ->
                if (focusState.hasFocus) {
                    viewModel.setActivePane(paneIndex)
                }
            }
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.pane_label, paneIndex + 1),
                style = MaterialTheme.typography.labelMedium,
                color = if (isActive) ToteColors.Accent else ToteColors.TextMuted,
                modifier = Modifier.padding(start = 4.dp),
            )
            TvBreadcrumbRow(
                paneIndex = paneIndex,
                pane = pane,
                state = state,
                viewModel = viewModel,
                modifier = Modifier.weight(1f),
            )
        }

        Box(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            TvContentPane(
                paneIndex = paneIndex,
                pane = pane,
                state = state,
                viewModel = viewModel,
                thumbnailCache = thumbnailCache,
                firstItemRequester = firstItemRequester,
                restoreFocusPath = restoreFocusPath,
                restoreItemRequester = restoreItemRequester,
                onRememberFocusPath = onRememberFocusPath,
            )
        }
    }
}

@Composable
private fun TvSidebar(
    state: BrowserUiState,
    widthDp: Int,
    firstItemRequester: FocusRequester,
    onSelectPath: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .width(widthDp.dp)
            .fillMaxHeight()
            .background(ToteColors.Surface, TvSidebarShape)
            .border(1.dp, ToteColors.SpecularRimBrush, TvSidebarShape)
            .padding(12.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TvSidebarHeading(stringResource(R.string.section_storage))
        state.volumes.forEachIndexed { index, volume ->
            TvVolumeItem(
                volume = volume,
                selected = state.currentPath == volume.rootPath,
                onClick = { onSelectPath(volume.rootPath) },
                modifier = if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier,
            )
        }

        if (state.quickRoots.isNotEmpty()) {
            TvSidebarHeading(stringResource(R.string.section_quick_roots))
            for (root in state.quickRoots) {
                TvSidebarNavItem(
                    label = resolveQuickRootLabel(root.kind),
                    iconRes = resolveQuickRootIcon(root.kind),
                    selected = state.currentPath == root.path,
                    onClick = { onSelectPath(root.path) },
                )
            }
        }

        TvSidebarHeading(stringResource(R.string.section_bookmarks))
        if (state.preferences.bookmarks.isEmpty()) {
            Text(
                text = stringResource(R.string.bookmarks_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = ToteColors.TextMuted,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 2.dp),
            )
        } else {
            for (bookmark in state.preferences.bookmarks) {
                TvSidebarNavItem(
                    label = bookmark.label,
                    iconRes = R.drawable.ic_bookmark,
                    selected = state.currentPath == bookmark.path,
                    onClick = { onSelectPath(bookmark.path) },
                )
            }
        }

        if (!state.isPickerMode) {
            Spacer(modifier = Modifier.height(4.dp))
            TvSidebarNavItem(
                label = stringResource(R.string.action_settings),
                iconRes = R.drawable.ic_settings,
                selected = false,
                onClick = onOpenSettings,
            )
        }
    }
}

@Composable
private fun TvSidebarHeading(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = ToteColors.TextSecondary,
        modifier = Modifier.padding(start = 8.dp, top = 6.dp),
    )
}

@Composable
private fun TvVolumeItem(
    volume: StorageVolumeInfo,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = TvRowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) ToteColors.AccentContainer else ToteColors.SurfaceElevated,
            contentColor = ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, ToteColors.Accent), shape = TvRowShape),
        ),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    painter = painterResource(resolveVolumeIcon(volume.kind)),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = resolveVolumeLabel(volume),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
            }
            if (volume.totalBytes > 0L) {
                LinearProgressIndicator(
                    progress = { volume.usedFraction },
                    color = ToteColors.Accent,
                    trackColor = ToteColors.HairlineBorder,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .clip(RoundedCornerShape(2.dp)),
                )
                Text(
                    text = stringResource(
                        R.string.storage_capacity_summary,
                        ByteSizeFormatter.formatBytes(volume.freeBytes),
                        ByteSizeFormatter.formatBytes(volume.totalBytes),
                    ),
                    style = MaterialTheme.typography.labelMedium,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun TvSidebarNavItem(
    label: String,
    @DrawableRes iconRes: Int,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(shape = TvRowShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) ToteColors.AccentContainer else ToteColors.SurfaceGlass,
            contentColor = ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
        border = ClickableSurfaceDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, ToteColors.Accent), shape = TvRowShape),
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                painter = painterResource(iconRes),
                contentDescription = null,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvPickerHeaderBar(
    state: BrowserUiState,
    onEditCreateName: () -> Unit,
    onConfirm: () -> Unit,
    onCancel: () -> Unit,
) {
    val picker = state.pickerRequest ?: return
    val titleRes = when (picker.mode) {
        PickerMode.OPEN_DOCUMENT, PickerMode.GET_CONTENT ->
            if (picker.allowMultiple) R.string.picker_title_open_multiple else R.string.picker_title_open
        PickerMode.CREATE_DOCUMENT -> R.string.picker_title_create
        PickerMode.OPEN_DOCUMENT_TREE -> R.string.picker_title_tree
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(ToteColors.AccentContainer, TvRowShape)
            .border(1.dp, ToteColors.Accent.copy(alpha = 0.45f), TvRowShape)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(titleRes),
                style = MaterialTheme.typography.titleLarge,
                color = ToteColors.TextPrimary,
            )
            if (picker.mode == PickerMode.CREATE_DOCUMENT) {
                Text(
                    text = state.createFileName.ifBlank { stringResource(R.string.picker_filename_hint) },
                    style = MaterialTheme.typography.bodyMedium,
                    color = ToteColors.Accent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            } else if (picker.mimeFilters.isNotEmpty()) {
                Text(
                    text = stringResource(R.string.picker_filter_badge, picker.mimeFilters.joinToString(", ")),
                    style = MaterialTheme.typography.bodyMedium,
                    color = ToteColors.TextSecondary,
                )
            }
        }

        if (picker.mode == PickerMode.CREATE_DOCUMENT) {
            TvActionButton(
                label = stringResource(R.string.action_rename),
                iconRes = R.drawable.ic_edit,
                onClick = onEditCreateName,
            )
            TvActionButton(
                label = stringResource(R.string.action_save),
                iconRes = R.drawable.ic_check,
                onClick = onConfirm,
                emphasized = true,
            )
        } else if (picker.mode == PickerMode.OPEN_DOCUMENT_TREE) {
            TvActionButton(
                label = stringResource(R.string.picker_confirm_folder),
                iconRes = R.drawable.ic_check,
                onClick = onConfirm,
                emphasized = true,
            )
        } else if (picker.allowMultiple && state.selectedPaths.isNotEmpty()) {
            TvActionButton(
                label = stringResource(R.string.picker_confirm_files, state.selectedPaths.size),
                iconRes = R.drawable.ic_check,
                onClick = onConfirm,
                emphasized = true,
            )
        }

        TvActionButton(
            label = stringResource(R.string.action_cancel),
            iconRes = R.drawable.ic_close,
            onClick = onCancel,
        )
    }
}

@Composable
private fun TvBreadcrumbRow(
    paneIndex: Int,
    pane: PaneState,
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    modifier: Modifier = Modifier,
) {
    val root = state.rootForPath(pane.currentPath)
    val rootLabel = root?.let { resolveVolumeLabel(it) } ?: stringResource(R.string.root_internal_storage)
    val segments = remember(pane.currentPath, root?.rootPath, rootLabel, pane.activeZipPath, pane.zipVirtualDir) {
        ByteSizeFormatter.buildBreadcrumbs(
            currentPath = pane.currentPath,
            rootPath = root?.rootPath.orEmpty(),
            rootLabel = rootLabel,
            activeZipPath = pane.activeZipPath,
            zipVirtualDir = pane.zipVirtualDir,
        )
    }

    val listState = rememberLazyListState()
    LaunchedEffect(segments.size) {
        if (segments.isNotEmpty()) {
            listState.animateScrollToItem(segments.lastIndex)
        }
    }

    LazyRow(
        state = listState,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier.fillMaxWidth(),
    ) {
        itemsIndexed(segments, key = { idx, seg -> "$paneIndex:${seg.isVirtualZip}:${seg.path}:$idx" }) { idx, seg ->
            TvBreadcrumbChip(
                segment = seg,
                isCurrent = idx == segments.lastIndex,
                onClick = {
                    viewModel.setActivePane(paneIndex)
                    if (seg.isVirtualZip) {
                        viewModel.navigateZipVirtualDir(seg.path, paneIndex)
                    } else {
                        viewModel.navigateToDirectory(seg.path, paneIndex)
                    }
                },
            )
            if (idx < segments.lastIndex) {
                Icon(
                    painter = painterResource(R.drawable.ic_chevron_right),
                    contentDescription = null,
                    tint = ToteColors.TextMuted,
                    modifier = Modifier.size(16.dp),
                )
            }
        }
    }
}

@Composable
private fun TvBreadcrumbChip(
    segment: BreadcrumbSegment,
    isCurrent: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(shape = TvChipShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isCurrent) ToteColors.AccentContainer else ToteColors.Surface,
            contentColor = if (isCurrent) ToteColors.Accent else ToteColors.TextSecondary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
    ) {
        Text(
            text = segment.label,
            style = MaterialTheme.typography.labelLarge,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
        )
    }
}

@Composable
private fun TvToolbarRow(
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    onOpenSearchDialog: () -> Unit,
) {
    LazyRow(
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier.fillMaxWidth(),
    ) {
        if (state.isSelectionMode && !state.isZipMode) {
            val selectedItems = viewModel.selectedFileItems()
            val selectedList = state.selectedPaths.toList()
            item(key = "sel_clear") {
                val count = state.selectedPaths.size
                TvActionButton(
                    label = pluralStringResource(R.plurals.selected_count, count, count),
                    iconRes = R.drawable.ic_close,
                    onClick = viewModel::clearSelection,
                )
            }
            item(key = "sel_all") {
                TvActionButton(
                    label = stringResource(R.string.action_select_all),
                    iconRes = R.drawable.ic_select_all,
                    onClick = viewModel::selectAll,
                )
            }
            if (!state.isPickerMode) {
                if (state.canTransferToOtherPane) {
                    item(key = "sel_copy_pane") {
                        TvActionButton(
                            label = stringResource(R.string.action_copy_to_other_pane),
                            iconRes = R.drawable.ic_copy,
                            onClick = { viewModel.copyToOtherPane(selectedList) },
                            emphasized = true,
                        )
                    }
                    item(key = "sel_move_pane") {
                        TvActionButton(
                            label = stringResource(R.string.action_move_to_other_pane),
                            iconRes = R.drawable.ic_move,
                            onClick = { viewModel.moveToOtherPane(selectedList) },
                            emphasized = true,
                        )
                    }
                }
                item(key = "sel_copy") {
                    TvActionButton(
                        label = stringResource(R.string.action_copy),
                        iconRes = R.drawable.ic_copy,
                        onClick = { viewModel.stageClipboard(selectedList, ClipboardMode.COPY) },
                    )
                }
                item(key = "sel_move") {
                    TvActionButton(
                        label = stringResource(R.string.action_move),
                        iconRes = R.drawable.ic_move,
                        onClick = { viewModel.stageClipboard(selectedList, ClipboardMode.MOVE) },
                    )
                }
                item(key = "sel_zip") {
                    TvActionButton(
                        label = stringResource(R.string.action_compress),
                        iconRes = R.drawable.ic_compress,
                        onClick = { viewModel.openCompressDialog(selectedList) },
                    )
                }
                item(key = "sel_del") {
                    TvActionButton(
                        label = stringResource(R.string.action_delete),
                        iconRes = R.drawable.ic_delete,
                        onClick = { viewModel.openDeleteConfirmation(selectedItems) },
                    )
                }
            }
            return@LazyRow
        }

        if (state.searchActive) {
            item(key = "search_clear") {
                TvActionButton(
                    label = stringResource(R.string.search_results_header, state.searchResults.size),
                    iconRes = R.drawable.ic_close,
                    onClick = viewModel::closeSearch,
                    emphasized = true,
                )
            }
        }

        val activeZip = state.activeZipPath
        if (activeZip != null) {
            val hasSelection = state.selectedZipEntryPaths.isNotEmpty()
            val selectedOrNull = if (hasSelection) state.selectedZipEntryPaths else null
            item(key = "zip_extract") {
                TvActionButton(
                    label = stringResource(
                        if (hasSelection) R.string.action_extract_here else R.string.action_extract_all,
                    ),
                    iconRes = R.drawable.ic_extract,
                    onClick = { viewModel.extractArchive(activeZip, selectedOrNull) },
                    emphasized = true,
                )
            }
            if (state.canTransferToOtherPane) {
                item(key = "zip_extract_other") {
                    TvActionButton(
                        label = stringResource(R.string.action_extract_to_other_pane),
                        iconRes = R.drawable.ic_extract,
                        onClick = { viewModel.extractArchiveToOtherPane(activeZip, selectedOrNull) },
                    )
                }
            }
        } else {
            val clipboard = state.clipboard
            if (clipboard != null && !state.isPickerMode) {
                item(key = "paste") {
                    TvActionButton(
                        label = stringResource(R.string.action_paste_here, clipboard.sourcePaths.size),
                        iconRes = R.drawable.ic_paste,
                        onClick = viewModel::pasteClipboardHere,
                        emphasized = true,
                    )
                }
                item(key = "clear_clip") {
                    TvActionButton(
                        label = stringResource(R.string.action_cancel_clipboard),
                        iconRes = R.drawable.ic_close,
                        onClick = viewModel::clearClipboard,
                    )
                }
            }

            item(key = "search") {
                TvActionButton(
                    label = stringResource(R.string.action_search),
                    iconRes = R.drawable.ic_search,
                    onClick = onOpenSearchDialog,
                )
            }
            item(key = "sort") {
                TvActionButton(
                    label = stringResource(R.string.action_sort),
                    iconRes = R.drawable.ic_sort,
                    onClick = viewModel::openSortDialog,
                )
            }
            item(key = "view") {
                val isList = state.preferences.viewMode == ViewMode.LIST
                TvActionButton(
                    label = stringResource(if (isList) R.string.action_view_grid else R.string.action_view_list),
                    iconRes = if (isList) R.drawable.ic_view_grid else R.drawable.ic_view_list,
                    onClick = viewModel::toggleViewMode,
                )
            }
            val pickerMode = state.pickerRequest?.mode
            if (pickerMode == null || pickerMode == PickerMode.CREATE_DOCUMENT ||
                pickerMode == PickerMode.OPEN_DOCUMENT_TREE
            ) {
                item(key = "new_folder") {
                    TvActionButton(
                        label = stringResource(R.string.action_new_folder),
                        iconRes = R.drawable.ic_create_new_folder,
                        onClick = viewModel::openNewFolderDialog,
                    )
                }
            }
            if (!state.isPickerMode) {
                item(key = "pin") {
                    TvActionButton(
                        label = stringResource(
                            if (state.isCurrentFolderBookmarked) {
                                R.string.action_unpin_folder
                            } else {
                                R.string.action_pin_folder
                            },
                        ),
                        iconRes = if (state.isCurrentFolderBookmarked) {
                            R.drawable.ic_bookmark
                        } else {
                            R.drawable.ic_bookmark_outline
                        },
                        onClick = { viewModel.toggleBookmarkForPath(state.currentPath) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TvActionButton(
    label: String,
    @DrawableRes iconRes: Int,
    onClick: () -> Unit,
    emphasized: Boolean = false,
) {
    Button(
        onClick = onClick,
        shape = ButtonDefaults.shape(shape = TvChipShape),
        colors = ButtonDefaults.colors(
            containerColor = if (emphasized) ToteColors.Accent else ToteColors.Surface,
            contentColor = if (emphasized) ToteColors.FocusedContent else ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ButtonDefaults.scale(focusedScale = 1.03f),
        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            modifier = Modifier.size(16.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = label, style = MaterialTheme.typography.labelLarge, maxLines = 1)
    }
}

@Composable
private fun TvContentPane(
    paneIndex: Int,
    pane: PaneState,
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    firstItemRequester: FocusRequester,
    restoreFocusPath: String?,
    restoreItemRequester: FocusRequester,
    onRememberFocusPath: (String) -> Unit,
) {
    if (pane.isZipMode) {
        if (pane.zipEntries.isEmpty() && !pane.isLoading) {
            TvEmptyState(stringResource(R.string.zip_empty))
        } else {
            LazyColumn(
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 4.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                itemsIndexed(pane.zipEntries, key = { _, e -> e.entryPath }) { index, entry ->
                    TvZipEntryRow(
                        entry = entry,
                        selected = entry.entryPath in pane.selectedZipEntryPaths,
                        onClick = { viewModel.onZipEntryActivated(entry, paneIndex) },
                        modifier = if (index == 0) Modifier.focusRequester(firstItemRequester) else Modifier,
                    )
                }
            }
        }
        return
    }

    val error = pane.directoryError
    if (error != null) {
        TvEmptyState(resolveStatusMessage(error))
        return
    }

    val isSearchingThisPane = state.searchActive && paneIndex == state.activePaneIndex
    val displayed = if (isSearchingThisPane) state.searchResults else pane.entries
    if (displayed.isEmpty() && !pane.isLoading && (!isSearchingThisPane || !state.isSearching)) {
        TvEmptyState(stringResource(if (isSearchingThisPane) R.string.search_empty else R.string.folder_empty))
        return
    }

    if (state.preferences.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = if (state.isDualPaneActive) 136.dp else 156.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(displayed, key = { _, item -> item.path }) { index, item ->
                val focusMod = when {
                    item.path == restoreFocusPath -> Modifier.focusRequester(restoreItemRequester)
                    index == 0 -> Modifier.focusRequester(firstItemRequester)
                    else -> Modifier
                }
                TvFileGridTile(
                    item = item,
                    selected = item.path in pane.selectedPaths,
                    thumbnailCache = thumbnailCache,
                    onClick = { viewModel.onItemActivated(item, paneIndex) },
                    onLongPressOrMenu = {
                        onRememberFocusPath(item.path)
                        if (!state.isPickerMode) {
                            viewModel.openActionSheet(item, paneIndex)
                        } else if (state.pickerRequest?.allowMultiple == true) {
                            viewModel.toggleSelection(item.path, paneIndex)
                        }
                    },
                    modifier = focusMod,
                )
            }
        }
    } else {
        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(6.dp),
            contentPadding = PaddingValues(vertical = 4.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            itemsIndexed(displayed, key = { _, item -> item.path }) { index, item ->
                val focusMod = when {
                    item.path == restoreFocusPath -> Modifier.focusRequester(restoreItemRequester)
                    index == 0 -> Modifier.focusRequester(firstItemRequester)
                    else -> Modifier
                }
                TvFileListRow(
                    item = item,
                    selected = item.path in pane.selectedPaths,
                    thumbnailCache = thumbnailCache,
                    onClick = { viewModel.onItemActivated(item, paneIndex) },
                    onLongPressOrMenu = {
                        onRememberFocusPath(item.path)
                        if (!state.isPickerMode) {
                            viewModel.openActionSheet(item, paneIndex)
                        } else if (state.pickerRequest?.allowMultiple == true) {
                            viewModel.toggleSelection(item.path, paneIndex)
                        }
                    },
                    modifier = focusMod,
                )
            }
        }
    }
}

@Composable
private fun TvFileListRow(
    item: FileItem,
    selected: Boolean,
    thumbnailCache: ThumbnailCache,
    onClick: () -> Unit,
    onLongPressOrMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val menuKeyModifier = Modifier.onKeyEvent { event ->
        if (event.type == KeyEventType.KeyDown && event.key == Key.Menu) {
            onLongPressOrMenu()
            true
        } else {
            false
        }
    }

    ListItem(
        selected = selected,
        onClick = onClick,
        onLongClick = onLongPressOrMenu,
        modifier = modifier
            .fillMaxWidth()
            .then(menuKeyModifier),
        leadingContent = {
            FileThumbnail(item = item, thumbnailCache = thumbnailCache, size = 40.dp)
        },
        headlineContent = {
            Text(
                text = item.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            val detail = if (item.isDirectory) {
                stringResource(R.string.folder_item_label)
            } else {
                "${ByteSizeFormatter.formatBytes(item.sizeBytes)} · ${formatEpochTimestamp(item.lastModifiedEpochMs)}"
            }
            Text(
                text = detail,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        trailingContent = if (selected) {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            null
        },
        shape = ListItemDefaults.shape(shape = TvRowShape),
        colors = ListItemDefaults.colors(
            containerColor = if (selected) ToteColors.AccentContainer else ToteColors.Surface,
            contentColor = ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
            selectedContainerColor = ToteColors.AccentContainer,
            selectedContentColor = ToteColors.TextPrimary,
        ),
        scale = ListItemDefaults.scale(focusedScale = 1.015f),
        border = ListItemDefaults.border(
            focusedBorder = Border(BorderStroke(2.dp, ToteColors.Accent), shape = TvRowShape),
        ),
    )
}

@Composable
private fun TvFileGridTile(
    item: FileItem,
    selected: Boolean,
    thumbnailCache: ThumbnailCache,
    onClick: () -> Unit,
    onLongPressOrMenu: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        onLongClick = onLongPressOrMenu,
        modifier = modifier
            .fillMaxWidth()
            .onKeyEvent { event ->
                if (event.type == KeyEventType.KeyDown && event.key == Key.Menu) {
                    onLongPressOrMenu()
                    true
                } else {
                    false
                }
            },
        shape = ClickableSurfaceDefaults.shape(shape = TvCardShape),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) ToteColors.AccentContainer else ToteColors.Surface,
            contentColor = ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.03f),
        border = ClickableSurfaceDefaults.border(
            border = Border(BorderStroke(1.dp, ToteColors.SubtleBorder), shape = TvCardShape),
            focusedBorder = Border(BorderStroke(2.dp, ToteColors.Accent), shape = TvCardShape),
        ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            FileThumbnail(item = item, thumbnailCache = thumbnailCache, size = 76.dp)
            Text(
                text = item.name,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun TvZipEntryRow(
    entry: ZipEntryItem,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        selected = selected,
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        leadingContent = {
            Icon(
                painter = painterResource(if (entry.isDirectory) R.drawable.ic_folder else R.drawable.ic_archive),
                contentDescription = null,
                modifier = Modifier.size(22.dp),
            )
        },
        headlineContent = {
            Text(
                text = entry.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        supportingContent = {
            Text(
                text = if (entry.isDirectory) {
                    stringResource(R.string.folder_item_label)
                } else {
                    ByteSizeFormatter.formatBytes(entry.uncompressedSize)
                },
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        trailingContent = if (selected) {
            {
                Icon(
                    painter = painterResource(R.drawable.ic_check),
                    contentDescription = null,
                    modifier = Modifier.size(20.dp),
                )
            }
        } else {
            null
        },
        shape = ListItemDefaults.shape(shape = TvRowShape),
        colors = ListItemDefaults.colors(
            containerColor = if (selected) ToteColors.AccentContainer else ToteColors.Surface,
            contentColor = ToteColors.TextPrimary,
            focusedContainerColor = ToteColors.FocusedContainer,
            focusedContentColor = ToteColors.FocusedContent,
        ),
        scale = ListItemDefaults.scale(focusedScale = 1.015f),
    )
}

@Composable
private fun TvEmptyState(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.titleLarge,
            color = ToteColors.TextSecondary,
        )
    }
}
