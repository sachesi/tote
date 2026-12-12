package dev.tote.files.ui.touch

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.BottomAppBar
import androidx.compose.material3.Button
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.VerticalDivider
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import dev.tote.files.R
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.domain.ByteSizeFormatter
import dev.tote.files.model.ClipboardMode
import dev.tote.files.model.PickerMode
import dev.tote.files.model.ViewMode
import dev.tote.files.ui.BrowserUiState
import dev.tote.files.ui.FileBrowserViewModel
import dev.tote.files.ui.PaneState
import dev.tote.files.ui.WindowWidthClass
import dev.tote.files.ui.theme.resolveStatusMessage
import dev.tote.files.ui.theme.resolveVolumeLabel
import kotlinx.coroutines.launch

private val FramedPanelShape = RoundedCornerShape(16.dp)

@Composable
fun TouchBrowserShell(
    state: BrowserUiState,
    widthClass: WindowWidthClass,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    snackbarHost: @Composable () -> Unit,
) {
    val drawerState = rememberDrawerState(initialValue = DrawerValue.Closed)
    val coroutineScope = rememberCoroutineScope()
    val usePermanentSidebar = widthClass == WindowWidthClass.EXPANDED
    val useFramedLayout = widthClass != WindowWidthClass.COMPACT

    val navigateAndCloseDrawer: (String) -> Unit = { path ->
        viewModel.navigateToDirectory(path)
        if (!usePermanentSidebar) {
            coroutineScope.launch { drawerState.close() }
        }
    }

    val openSettingsAndClose: () -> Unit = {
        viewModel.openSettings()
        if (!usePermanentSidebar) {
            coroutineScope.launch { drawerState.close() }
        }
    }

    if (usePermanentSidebar) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = FramedPanelShape,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .width(if (state.isDualPaneActive) 244.dp else 272.dp)
                    .fillMaxHeight(),
            ) {
                TouchNavigationSidebarContent(
                    volumes = state.volumes,
                    quickRoots = state.quickRoots,
                    bookmarks = state.preferences.bookmarks,
                    currentPath = state.currentPath,
                    isPickerMode = state.isPickerMode,
                    onSelectPath = navigateAndCloseDrawer,
                    onOpenSettings = openSettingsAndClose,
                )
            }
            Surface(
                shape = FramedPanelShape,
                color = MaterialTheme.colorScheme.surface,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
            ) {
                TouchMainScaffold(
                    state = state,
                    widthClass = widthClass,
                    useFramedLayout = true,
                    showDrawerButton = false,
                    onOpenDrawer = {},
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                    snackbarHost = snackbarHost,
                )
            }
        }
    } else {
        val isDrawerOpenOrOpening = drawerState.isOpen || drawerState.targetValue == DrawerValue.Open
        BackHandler(enabled = state.activeDialog == null && isDrawerOpenOrOpening) {
            coroutineScope.launch { drawerState.close() }
        }
        ModalNavigationDrawer(
            drawerState = drawerState,
            gesturesEnabled = isDrawerOpenOrOpening || !state.isDualPaneActive || state.activePaneIndex == 0,
            drawerContent = {
                if (useFramedLayout) {
                    ModalDrawerSheet(
                        drawerContainerColor = Color.Transparent,
                        drawerTonalElevation = 0.dp,
                        windowInsets = WindowInsets(0),
                        modifier = Modifier
                            .widthIn(max = 312.dp)
                            .fillMaxWidth(0.82f),
                    ) {
                        Surface(
                            shape = FramedPanelShape,
                            color = MaterialTheme.colorScheme.surface,
                            contentColor = MaterialTheme.colorScheme.onSurface,
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            modifier = Modifier
                                .fillMaxSize()
                                .statusBarsPadding()
                                .navigationBarsPadding()
                                .padding(10.dp),
                        ) {
                            TouchNavigationSidebarContent(
                                volumes = state.volumes,
                                quickRoots = state.quickRoots,
                                bookmarks = state.preferences.bookmarks,
                                currentPath = state.currentPath,
                                isPickerMode = state.isPickerMode,
                                onSelectPath = navigateAndCloseDrawer,
                                onOpenSettings = openSettingsAndClose,
                                onCloseDrawer = { coroutineScope.launch { drawerState.close() } },
                            )
                        }
                    }
                } else {
                    ModalDrawerSheet(
                        modifier = Modifier
                            .widthIn(max = 292.dp)
                            .fillMaxWidth(0.82f),
                    ) {
                        TouchNavigationSidebarContent(
                            volumes = state.volumes,
                            quickRoots = state.quickRoots,
                            bookmarks = state.preferences.bookmarks,
                            currentPath = state.currentPath,
                            isPickerMode = state.isPickerMode,
                            onSelectPath = navigateAndCloseDrawer,
                            onOpenSettings = openSettingsAndClose,
                            onCloseDrawer = { coroutineScope.launch { drawerState.close() } },
                        )
                    }
                }
            },
        ) {
            if (useFramedLayout) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background)
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(10.dp),
                ) {
                    Surface(
                        shape = FramedPanelShape,
                        color = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        TouchMainScaffold(
                            state = state,
                            widthClass = widthClass,
                            useFramedLayout = true,
                            showDrawerButton = true,
                            onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                            viewModel = viewModel,
                            thumbnailCache = thumbnailCache,
                            snackbarHost = snackbarHost,
                        )
                    }
                }
            } else {
                TouchMainScaffold(
                    state = state,
                    widthClass = widthClass,
                    useFramedLayout = false,
                    showDrawerButton = true,
                    onOpenDrawer = { coroutineScope.launch { drawerState.open() } },
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                    snackbarHost = snackbarHost,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TouchMainScaffold(
    state: BrowserUiState,
    widthClass: WindowWidthClass,
    useFramedLayout: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    snackbarHost: @Composable () -> Unit,
) {
    Scaffold(
        containerColor = if (useFramedLayout) Color.Transparent else MaterialTheme.colorScheme.background,
        contentColor = if (useFramedLayout) {
            MaterialTheme.colorScheme.onSurface
        } else {
            MaterialTheme.colorScheme.onBackground
        },
        contentWindowInsets = if (useFramedLayout) WindowInsets(0) else TopAppBarDefaults.windowInsets,
        snackbarHost = snackbarHost,
        topBar = {
            TouchBrowserTopBar(
                state = state,
                widthClass = widthClass,
                useFramedLayout = useFramedLayout,
                showDrawerButton = showDrawerButton,
                onOpenDrawer = onOpenDrawer,
                viewModel = viewModel,
            )
        },
        bottomBar = {
            TouchContextualBottomBar(
                state = state,
                useFramedLayout = useFramedLayout,
                viewModel = viewModel,
            )
        },
        floatingActionButton = {
            if (state.canCreateInCurrentDir && !state.isSelectionMode && !state.searchActive) {
                val pickerMode = state.pickerRequest?.mode
                if (pickerMode == null || pickerMode == PickerMode.CREATE_DOCUMENT ||
                    pickerMode == PickerMode.OPEN_DOCUMENT_TREE
                ) {
                    FloatingActionButton(
                        onClick = viewModel::openNewFolderDialog,
                        modifier = Modifier.imePadding(),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_create_new_folder),
                            contentDescription = stringResource(R.string.action_new_folder),
                        )
                    }
                }
            }
        },
    ) { innerPadding ->
        TouchBrowserBody(
            state = state,
            widthClass = widthClass,
            viewModel = viewModel,
            thumbnailCache = thumbnailCache,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TouchBrowserTopBar(
    state: BrowserUiState,
    widthClass: WindowWidthClass,
    useFramedLayout: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    viewModel: FileBrowserViewModel,
) {
    when {
        state.isSelectionMode -> SelectionTopBar(
            state = state,
            useFramedLayout = useFramedLayout,
            viewModel = viewModel,
        )
        state.searchActive -> SearchTopBar(
            query = state.searchQuery,
            useFramedLayout = useFramedLayout,
            viewModel = viewModel,
        )
        state.isPickerMode -> PickerTopBar(
            state = state,
            useFramedLayout = useFramedLayout,
            showDrawerButton = showDrawerButton,
            onOpenDrawer = onOpenDrawer,
            viewModel = viewModel,
        )
        else -> ManagerTopBar(
            state = state,
            widthClass = widthClass,
            useFramedLayout = useFramedLayout,
            showDrawerButton = showDrawerButton,
            onOpenDrawer = onOpenDrawer,
            viewModel = viewModel,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun framedTopBarColors(useFramedLayout: Boolean) = if (useFramedLayout) {
    TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
} else {
    TopAppBarDefaults.topAppBarColors()
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun framedTopBarInsets(useFramedLayout: Boolean): WindowInsets = if (useFramedLayout) {
    WindowInsets(0)
} else {
    TopAppBarDefaults.windowInsets
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SelectionTopBar(
    state: BrowserUiState,
    useFramedLayout: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val count = if (state.isZipMode) state.selectedZipEntryPaths.size else state.selectedPaths.size
    TopAppBar(
        colors = framedTopBarColors(useFramedLayout),
        windowInsets = framedTopBarInsets(useFramedLayout),
        navigationIcon = {
            IconButton(onClick = viewModel::clearSelection) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_clear_selection),
                )
            }
        },
        title = { Text(text = pluralStringResource(R.plurals.selected_count, count, count)) },
        actions = {
            if (count == 1 && !state.isZipMode && !state.isPickerMode) {
                val single = viewModel.selectedFileItems().firstOrNull()
                if (single != null) {
                    IconButton(
                        onClick = {
                            viewModel.clearSelection()
                            viewModel.openActionSheet(single)
                        },
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_more_vert),
                            contentDescription = stringResource(R.string.action_more),
                        )
                    }
                }
            }
            IconButton(onClick = viewModel::selectAll) {
                Icon(
                    painter = painterResource(R.drawable.ic_select_all),
                    contentDescription = stringResource(R.string.action_select_all),
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchTopBar(
    query: String,
    useFramedLayout: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val searchRequester = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { searchRequester.requestFocus() }
    }

    TopAppBar(
        colors = framedTopBarColors(useFramedLayout),
        windowInsets = framedTopBarInsets(useFramedLayout),
        navigationIcon = {
            IconButton(onClick = viewModel::closeSearch) {
                Icon(
                    painter = painterResource(R.drawable.ic_arrow_back),
                    contentDescription = stringResource(R.string.nav_back),
                )
            }
        },
        title = {
            TextField(
                value = query,
                onValueChange = viewModel::updateSearchQuery,
                placeholder = { Text(text = stringResource(R.string.search_hint)) },
                singleLine = true,
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                colors = TextFieldDefaults.colors(
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(searchRequester),
            )
        },
        actions = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { viewModel.updateSearchQuery("") }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_close),
                        contentDescription = stringResource(R.string.search_clear),
                    )
                }
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PickerTopBar(
    state: BrowserUiState,
    useFramedLayout: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    viewModel: FileBrowserViewModel,
) {
    val picker = state.pickerRequest ?: return
    val titleRes = when (picker.mode) {
        PickerMode.OPEN_DOCUMENT, PickerMode.GET_CONTENT ->
            if (picker.allowMultiple) R.string.picker_title_open_multiple else R.string.picker_title_open
        PickerMode.CREATE_DOCUMENT -> R.string.picker_title_create
        PickerMode.OPEN_DOCUMENT_TREE -> R.string.picker_title_tree
    }

    TopAppBar(
        colors = framedTopBarColors(useFramedLayout),
        windowInsets = framedTopBarInsets(useFramedLayout),
        navigationIcon = {
            if (showDrawerButton) {
                IconButton(onClick = onOpenDrawer) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu),
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
            }
        },
        title = {
            Column {
                Text(text = stringResource(titleRes), maxLines = 1, overflow = TextOverflow.Ellipsis)
                if (picker.mimeFilters.isNotEmpty()) {
                    Text(
                        text = stringResource(R.string.picker_filter_badge, picker.mimeFilters.joinToString(", ")),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        },
        actions = {
            if ((picker.mode == PickerMode.CREATE_DOCUMENT || picker.mode == PickerMode.OPEN_DOCUMENT_TREE) &&
                state.canCreateInCurrentDir
            ) {
                IconButton(onClick = viewModel::openNewFolderDialog) {
                    Icon(
                        painter = painterResource(R.drawable.ic_create_new_folder),
                        contentDescription = stringResource(R.string.action_new_folder),
                    )
                }
            }
            IconButton(onClick = viewModel::openSearch) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.action_search),
                )
            }
            TextButton(onClick = viewModel::cancelPicker) {
                Text(text = stringResource(R.string.action_cancel))
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ManagerTopBar(
    state: BrowserUiState,
    widthClass: WindowWidthClass,
    useFramedLayout: Boolean,
    showDrawerButton: Boolean,
    onOpenDrawer: () -> Unit,
    viewModel: FileBrowserViewModel,
) {
    var overflowExpanded by remember { mutableStateOf(false) }

    TopAppBar(
        colors = framedTopBarColors(useFramedLayout),
        windowInsets = framedTopBarInsets(useFramedLayout),
        navigationIcon = {
            if (showDrawerButton) {
                IconButton(onClick = onOpenDrawer) {
                    Icon(
                        painter = painterResource(R.drawable.ic_menu),
                        contentDescription = stringResource(R.string.nav_menu),
                    )
                }
            }
        },
        title = {
            val rootPath = state.currentRoot?.rootPath
            val activeZip = state.activeZipPath
            val title = when {
                activeZip != null -> activeZip.substringAfterLast('/')
                state.currentPath.isNotEmpty() && state.currentPath != rootPath ->
                    state.currentPath.substringAfterLast('/')
                else -> stringResource(R.string.app_name)
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        },
        actions = {
            if (widthClass != WindowWidthClass.COMPACT && state.canCreateInCurrentDir) {
                IconButton(onClick = viewModel::openNewFolderDialog) {
                    Icon(
                        painter = painterResource(R.drawable.ic_create_new_folder),
                        contentDescription = stringResource(R.string.action_new_folder),
                    )
                }
                IconButton(onClick = viewModel::openNewFileDialog) {
                    Icon(
                        painter = painterResource(R.drawable.ic_create_new_file),
                        contentDescription = stringResource(R.string.action_new_file),
                    )
                }
            }
            IconButton(onClick = viewModel::openSearch) {
                Icon(
                    painter = painterResource(R.drawable.ic_search),
                    contentDescription = stringResource(R.string.action_search),
                )
            }
            IconButton(onClick = viewModel::toggleViewMode) {
                val isList = state.preferences.viewMode == ViewMode.LIST
                Icon(
                    painter = painterResource(if (isList) R.drawable.ic_view_grid else R.drawable.ic_view_list),
                    contentDescription = stringResource(
                        if (isList) R.string.action_view_grid else R.string.action_view_list,
                    ),
                )
            }
            IconButton(onClick = viewModel::openSortDialog) {
                Icon(
                    painter = painterResource(R.drawable.ic_sort),
                    contentDescription = stringResource(R.string.action_sort),
                )
            }
            Box {
                IconButton(onClick = { overflowExpanded = true }) {
                    Icon(
                        painter = painterResource(R.drawable.ic_more_vert),
                        contentDescription = stringResource(R.string.action_more),
                    )
                }
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { overflowExpanded = false },
                ) {
                    if (state.canCreateInCurrentDir) {
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.action_new_folder)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_create_new_folder),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                overflowExpanded = false
                                viewModel.openNewFolderDialog()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text(text = stringResource(R.string.action_new_file)) },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(R.drawable.ic_create_new_file),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                overflowExpanded = false
                                viewModel.openNewFileDialog()
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = {
                            Text(
                                text = stringResource(
                                    if (state.preferences.showHiddenFiles) {
                                        R.string.action_hide_hidden
                                    } else {
                                        R.string.action_show_hidden
                                    },
                                ),
                            )
                        },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(
                                    if (state.preferences.showHiddenFiles) {
                                        R.drawable.ic_visibility_off
                                    } else {
                                        R.drawable.ic_visibility
                                    },
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            viewModel.toggleShowHiddenFiles()
                        },
                    )
                    if (!state.isZipMode && state.currentPath.isNotEmpty()) {
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = stringResource(
                                        if (state.isCurrentFolderBookmarked) {
                                            R.string.action_unpin_folder
                                        } else {
                                            R.string.action_pin_folder
                                        },
                                    ),
                                )
                            },
                            leadingIcon = {
                                Icon(
                                    painter = painterResource(
                                        if (state.isCurrentFolderBookmarked) {
                                            R.drawable.ic_bookmark
                                        } else {
                                            R.drawable.ic_bookmark_outline
                                        },
                                    ),
                                    contentDescription = null,
                                    modifier = Modifier.size(20.dp),
                                )
                            },
                            onClick = {
                                overflowExpanded = false
                                viewModel.toggleBookmarkForPath(state.currentPath)
                            },
                        )
                    }
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.action_refresh)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_refresh),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            viewModel.refreshCurrentDirectory()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(text = stringResource(R.string.action_settings)) },
                        leadingIcon = {
                            Icon(
                                painter = painterResource(R.drawable.ic_settings),
                                contentDescription = null,
                                modifier = Modifier.size(20.dp),
                            )
                        },
                        onClick = {
                            overflowExpanded = false
                            viewModel.openSettings()
                        },
                    )
                }
            }
        },
    )
}

@Composable
private fun TouchBrowserBody(
    state: BrowserUiState,
    widthClass: WindowWidthClass,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    modifier: Modifier = Modifier,
) {
    Column(modifier = modifier) {
        val clipboard = state.clipboard
        if (clipboard != null && !state.isZipMode && !state.isPickerMode) {
            ClipboardActionBanner(
                count = clipboard.sourcePaths.size,
                onPaste = viewModel::pasteClipboardHere,
                onClear = viewModel::clearClipboard,
            )
        }

        if (state.isSearching) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }

        if (!state.isDualPaneActive) {
            TouchSinglePaneView(
                paneIndex = 0,
                pane = state.panes[0],
                state = state,
                showPaneHeader = false,
                viewModel = viewModel,
                thumbnailCache = thumbnailCache,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else if (widthClass == WindowWidthClass.COMPACT) {
            TouchCompactDualPanePager(
                state = state,
                viewModel = viewModel,
                thumbnailCache = thumbnailCache,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                TouchSinglePaneView(
                    paneIndex = 0,
                    pane = state.panes[0],
                    state = state,
                    showPaneHeader = true,
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
                VerticalDivider()
                TouchSinglePaneView(
                    paneIndex = 1,
                    pane = state.panes[1],
                    state = state,
                    showPaneHeader = true,
                    viewModel = viewModel,
                    thumbnailCache = thumbnailCache,
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun TouchCompactDualPanePager(
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    modifier: Modifier = Modifier,
) {
    val pagerState = rememberPagerState(initialPage = state.activePaneIndex, pageCount = { 2 })
    val scope = rememberCoroutineScope()

    LaunchedEffect(pagerState.currentPage) {
        viewModel.setActivePane(pagerState.currentPage)
    }
    LaunchedEffect(state.activePaneIndex) {
        if (pagerState.currentPage != state.activePaneIndex) {
            pagerState.animateScrollToPage(state.activePaneIndex)
        }
    }

    Column(modifier = modifier) {
        TouchPaneSwitcherStrip(
            panes = state.panes,
            activePaneIndex = pagerState.currentPage,
            state = state,
            onSelectPane = { idx ->
                viewModel.setActivePane(idx)
                scope.launch { pagerState.animateScrollToPage(idx) }
            },
        )
        HorizontalDivider()
        HorizontalPager(
            state = pagerState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) { page ->
            TouchSinglePaneView(
                paneIndex = page,
                pane = state.panes[page],
                state = state,
                showPaneHeader = false,
                viewModel = viewModel,
                thumbnailCache = thumbnailCache,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun TouchPaneSwitcherStrip(
    panes: List<PaneState>,
    activePaneIndex: Int,
    state: BrowserUiState,
    onSelectPane: (Int) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        panes.forEachIndexed { idx, pane ->
            val isActive = idx == activePaneIndex
            val folderLabel = resolvePaneShortLabel(pane, state)
            val shape = RoundedCornerShape(10.dp)
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(shape)
                    .background(
                        if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        },
                    )
                    .border(
                        width = 1.dp,
                        color = if (isActive) MaterialTheme.colorScheme.primary else Color.Transparent,
                        shape = shape,
                    )
                    .clickable { onSelectPane(idx) }
                    .padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                Text(
                    text = folderLabel,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TouchSinglePaneView(
    paneIndex: Int,
    pane: PaneState,
    state: BrowserUiState,
    showPaneHeader: Boolean,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
    modifier: Modifier = Modifier,
) {
    val isActive = state.activePaneIndex == paneIndex
    val root = state.rootForPath(pane.currentPath)
    val rootLabel = root?.let { resolveVolumeLabel(it) } ?: stringResource(R.string.root_internal_storage)
    val breadcrumbs = remember(pane.currentPath, root?.rootPath, rootLabel, pane.activeZipPath, pane.zipVirtualDir) {
        ByteSizeFormatter.buildBreadcrumbs(
            currentPath = pane.currentPath,
            rootPath = root?.rootPath.orEmpty(),
            rootLabel = rootLabel,
            activeZipPath = pane.activeZipPath,
            zipVirtualDir = pane.zipVirtualDir,
        )
    }

    Column(
        modifier = modifier.then(
            if (showPaneHeader && isActive) {
                Modifier.background(MaterialTheme.colorScheme.primary.copy(alpha = 0.03f))
            } else {
                Modifier
            },
        ),
    ) {
        if (showPaneHeader) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        if (isActive) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                        },
                    )
                    .clickable { viewModel.setActivePane(paneIndex) }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
            ) {
                Text(
                    text = resolvePaneShortLabel(pane, state),
                    style = MaterialTheme.typography.labelLarge,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        TouchBreadcrumbBar(
            segments = breadcrumbs,
            onSegmentClick = { segment ->
                viewModel.setActivePane(paneIndex)
                if (segment.isVirtualZip) {
                    viewModel.navigateZipVirtualDir(segment.path, paneIndex)
                } else {
                    viewModel.navigateToDirectory(segment.path, paneIndex)
                }
            },
        )
        if (!state.isPickerMode && !pane.isZipMode && !state.searchActive) {
            TouchCategoryFilterBar(
                selectedFilter = state.categoryFilter,
                onSelectFilter = viewModel::setCategoryFilter,
            )
        }
        HorizontalDivider()

        val activeZip = pane.activeZipPath
        if (activeZip != null) {
            val canExtractOther = isActive && state.canTransferToOtherPane
            ZipReadOnlyBanner(
                hasSelectedEntries = pane.selectedZipEntryPaths.isNotEmpty(),
                canExtractToOtherPane = canExtractOther,
                onExtractAll = {
                    viewModel.setActivePane(paneIndex)
                    viewModel.extractArchive(activeZip, null)
                },
                onExtractSelected = {
                    viewModel.setActivePane(paneIndex)
                    viewModel.extractArchive(activeZip, pane.selectedZipEntryPaths)
                },
                onExtractToOtherPane = {
                    viewModel.setActivePane(paneIndex)
                    val selected = pane.selectedZipEntryPaths.takeIf { it.isNotEmpty() }
                    viewModel.extractArchiveToOtherPane(activeZip, selected)
                },
            )
        }

        PullToRefreshBox(
            isRefreshing = pane.isLoading,
            onRefresh = { viewModel.refreshCurrentDirectory(paneIndex) },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
        ) {
            TouchEntryListOrGrid(
                paneIndex = paneIndex,
                pane = pane,
                state = state,
                viewModel = viewModel,
                thumbnailCache = thumbnailCache,
            )
        }
    }
}

@Composable
private fun resolvePaneShortLabel(pane: PaneState, state: BrowserUiState): String {
    val activeZip = pane.activeZipPath
    if (activeZip != null) return activeZip.substringAfterLast('/')
    val root = state.rootForPath(pane.currentPath)
    if (root != null && pane.currentPath == root.rootPath) {
        return resolveVolumeLabel(root)
    }
    return pane.currentPath.substringAfterLast('/').ifEmpty { stringResource(R.string.root_internal_storage) }
}

@Composable
private fun ClipboardActionBanner(
    count: Int,
    onPaste: () -> Unit,
    onClear: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = onPaste) {
                Icon(
                    painter = painterResource(R.drawable.ic_paste),
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(text = stringResource(R.string.action_paste_here, count))
            }
            IconButton(onClick = onClear) {
                Icon(
                    painter = painterResource(R.drawable.ic_close),
                    contentDescription = stringResource(R.string.action_cancel_clipboard),
                )
            }
        }
    }
}

@Composable
private fun ZipReadOnlyBanner(
    hasSelectedEntries: Boolean,
    canExtractToOtherPane: Boolean,
    onExtractAll: () -> Unit,
    onExtractSelected: () -> Unit,
    onExtractToOtherPane: () -> Unit,
) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 6.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = stringResource(R.string.zip_readonly_banner),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            if (canExtractToOtherPane) {
                TextButton(onClick = onExtractToOtherPane) {
                    Text(text = stringResource(R.string.action_extract_to_other_pane))
                }
            }
            TextButton(onClick = if (hasSelectedEntries) onExtractSelected else onExtractAll) {
                Text(
                    text = stringResource(
                        if (hasSelectedEntries) R.string.action_extract_here else R.string.action_extract_all,
                    ),
                )
            }
        }
    }
}

@Composable
private fun TouchEntryListOrGrid(
    paneIndex: Int,
    pane: PaneState,
    state: BrowserUiState,
    viewModel: FileBrowserViewModel,
    thumbnailCache: ThumbnailCache,
) {
    if (pane.isZipMode) {
        if (pane.zipEntries.isEmpty() && !pane.isLoading) {
            EmptyStatePlaceholder(stringResource(R.string.zip_empty))
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 4.dp),
            ) {
                items(pane.zipEntries, key = { it.entryPath }) { entry ->
                    TouchZipEntryRow(
                        entry = entry,
                        selected = entry.entryPath in pane.selectedZipEntryPaths,
                        onClick = { viewModel.onZipEntryActivated(entry, paneIndex) },
                    )
                }
            }
        }
        return
    }

    val error = pane.directoryError
    if (error != null) {
        EmptyStatePlaceholder(resolveStatusMessage(error))
        return
    }

    val isSearchingThisPane = state.searchActive && paneIndex == state.activePaneIndex
    val displayed = if (isSearchingThisPane) state.searchResults else pane.entries
    if (displayed.isEmpty() && !pane.isLoading && (!isSearchingThisPane || !state.isSearching)) {
        val emptyText = stringResource(if (isSearchingThisPane) R.string.search_empty else R.string.folder_empty)
        EmptyStatePlaceholder(emptyText)
        return
    }

    if (state.preferences.viewMode == ViewMode.GRID) {
        LazyVerticalGrid(
            columns = GridCells.Adaptive(minSize = 112.dp),
            contentPadding = PaddingValues(start = 10.dp, top = 10.dp, end = 10.dp, bottom = 84.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxSize(),
        ) {
            items(displayed, key = { it.path }) { item ->
                TouchFileGridCard(
                    item = item,
                    selected = item.path in pane.selectedPaths,
                    thumbnailCache = thumbnailCache,
                    onClick = { viewModel.onItemActivated(item, paneIndex) },
                    onLongClick = {
                        if (!state.isPickerMode || state.pickerRequest?.allowMultiple == true) {
                            viewModel.toggleSelection(item.path, paneIndex)
                        }
                    },
                )
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 84.dp, top = 4.dp),
        ) {
            items(displayed, key = { it.path }) { item ->
                TouchFileListRow(
                    item = item,
                    selected = item.path in pane.selectedPaths,
                    showOverflow = !state.isPickerMode && !pane.isSelectionMode,
                    thumbnailCache = thumbnailCache,
                    onClick = { viewModel.onItemActivated(item, paneIndex) },
                    onLongClick = {
                        if (!state.isPickerMode || state.pickerRequest?.allowMultiple == true) {
                            viewModel.toggleSelection(item.path, paneIndex)
                        }
                    },
                    onMoreClick = { viewModel.openActionSheet(item, paneIndex) },
                )
            }
        }
    }
}

@Composable
private fun EmptyStatePlaceholder(text: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun TouchContextualBottomBar(
    state: BrowserUiState,
    useFramedLayout: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val picker = state.pickerRequest
    if (picker != null) {
        PickerBottomBar(state = state, useFramedLayout = useFramedLayout, viewModel = viewModel)
        return
    }
    if (!state.isSelectionMode || state.isZipMode) return

    val selectedItems = viewModel.selectedFileItems()
    val selectedPathList = state.selectedPaths.toList()
    Column(modifier = Modifier.fillMaxWidth()) {
        if (state.canTransferToOtherPane) {
            Surface(tonalElevation = 3.dp, modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    FilledTonalButton(
                        onClick = { viewModel.copyToOtherPane(selectedPathList) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_copy),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_copy_to_other_pane),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    FilledTonalButton(
                        onClick = { viewModel.moveToOtherPane(selectedPathList) },
                        modifier = Modifier.weight(1f),
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_move),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = stringResource(R.string.action_move_to_other_pane),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
        BottomAppBar {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                IconButton(onClick = { viewModel.stageClipboard(selectedPathList, ClipboardMode.COPY) }) {
                    Icon(painterResource(R.drawable.ic_copy), contentDescription = stringResource(R.string.action_copy))
                }
                IconButton(onClick = { viewModel.stageClipboard(selectedPathList, ClipboardMode.MOVE) }) {
                    Icon(painterResource(R.drawable.ic_move), contentDescription = stringResource(R.string.action_move))
                }
                if (selectedItems.any { !it.isDirectory }) {
                    IconButton(onClick = { viewModel.shareItems(selectedItems) }) {
                        Icon(painterResource(R.drawable.ic_share), contentDescription = stringResource(R.string.action_share))
                    }
                }
                IconButton(onClick = { viewModel.openCompressDialog(selectedPathList) }) {
                    Icon(painterResource(R.drawable.ic_compress), contentDescription = stringResource(R.string.action_compress))
                }
                IconButton(onClick = { viewModel.openDeleteConfirmation(selectedItems) }) {
                    Icon(
                        painterResource(R.drawable.ic_delete),
                        contentDescription = stringResource(R.string.action_delete),
                        tint = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
    }
}

@Composable
private fun PickerBottomBar(
    state: BrowserUiState,
    useFramedLayout: Boolean,
    viewModel: FileBrowserViewModel,
) {
    val picker = state.pickerRequest ?: return
    val insetsModifier = if (useFramedLayout) {
        Modifier.imePadding()
    } else {
        Modifier.navigationBarsPadding().imePadding()
    }
    Surface(
        tonalElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .then(insetsModifier),
    ) {
        when (picker.mode) {
            PickerMode.CREATE_DOCUMENT -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    OutlinedTextField(
                        value = state.createFileName,
                        onValueChange = viewModel::updateCreateFileName,
                        label = { Text(text = stringResource(R.string.picker_filename_hint)) },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                    )
                    Button(
                        onClick = viewModel::confirmPickerAction,
                        enabled = state.createFileName.isNotBlank(),
                    ) {
                        Text(text = stringResource(R.string.action_save))
                    }
                }
            }
            PickerMode.OPEN_DOCUMENT_TREE -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.End,
                ) {
                    Button(onClick = viewModel::confirmPickerAction) {
                        Text(text = stringResource(R.string.picker_confirm_folder))
                    }
                }
            }
            PickerMode.OPEN_DOCUMENT, PickerMode.GET_CONTENT -> {
                if (picker.allowMultiple && state.selectedPaths.isNotEmpty()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.End,
                    ) {
                        Button(onClick = viewModel::confirmPickerAction) {
                            Text(text = stringResource(R.string.picker_confirm_files, state.selectedPaths.size))
                        }
                    }
                }
            }
        }
    }
}
