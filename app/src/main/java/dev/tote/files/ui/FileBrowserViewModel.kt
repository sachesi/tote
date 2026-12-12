package dev.tote.files.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import dev.tote.files.data.FileOperationsStore
import dev.tote.files.data.PreferencesStore
import dev.tote.files.data.StorageVolumeSource
import dev.tote.files.data.ZipArchiveStore
import dev.tote.files.domain.FileSorter
import dev.tote.files.domain.FilenameSanitizer
import dev.tote.files.domain.FilenameValidationResult
import dev.tote.files.domain.PathSecurity
import dev.tote.files.domain.ZipSecurity
import dev.tote.files.model.AppPreferences
import dev.tote.files.model.Bookmark
import dev.tote.files.model.ClipboardMode
import dev.tote.files.model.ClipboardState
import dev.tote.files.model.ConflictChoice
import dev.tote.files.model.ConflictPrompt
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.FileItem
import dev.tote.files.model.FileOpException
import dev.tote.files.model.FileProperties
import dev.tote.files.model.PickerMode
import dev.tote.files.model.PickerRequest
import dev.tote.files.model.SortDirection
import dev.tote.files.model.SortField
import dev.tote.files.model.StatusMessage
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.ThemePreference
import dev.tote.files.model.ViewMode
import dev.tote.files.model.ZipEntryItem
import dev.tote.files.ui.media.AudioSession
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

class FileBrowserViewModel(
    private val storageVolumes: StorageVolumeSource,
    private val fileOperations: FileOperationsStore,
    private val zipArchives: ZipArchiveStore,
    private val preferencesStore: PreferencesStore,
    private val clearThumbnailCacheAction: suspend () -> Unit,
    pickerRequest: PickerRequest? = null,
) : ViewModel() {

    private val _uiState = MutableStateFlow(
        BrowserUiState(
            pickerRequest = pickerRequest,
            createFileName = pickerRequest?.initialTitle.orEmpty(),
        ),
    )
    val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    private val _effects = MutableSharedFlow<BrowserEffect>(extraBufferCapacity = 8)
    val effects: SharedFlow<BrowserEffect> = _effects.asSharedFlow()

    private val rawEntriesByPane: Array<List<FileItem>> = arrayOf(emptyList(), emptyList())
    private val allZipEntriesByPane: Array<List<ZipEntryItem>> = arrayOf(emptyList(), emptyList())
    private val loadJobs: Array<Job?> = arrayOf(null, null)
    private var searchJob: Job? = null
    private var operationJob: Job? = null
    private var propertiesJob: Job? = null
    private var pendingConflict: CompletableDeferred<ConflictChoice>? = null

    init {
        viewModelScope.launch { preferencesStore.load() }
        observePreferences()
        observeVolumes()
        observeQuickRoots()
    }

    private fun observePreferences() {
        viewModelScope.launch {
            preferencesStore.preferences.collect { prefs ->
                _uiState.update { state ->
                    val updatedPanes = state.panes.mapIndexed { idx, pane ->
                        pane.copy(
                            entries = applySortAndFilter(
                                items = rawEntriesByPane[idx],
                                prefs = prefs,
                                picker = state.pickerRequest,
                                categoryFilter = if (state.isPickerMode) FileCategoryFilter.ALL else state.categoryFilter,
                            ),
                        )
                    }
                    state.copy(
                        preferences = prefs,
                        panes = updatedPanes,
                        activePaneIndex = if (prefs.dualPaneEnabled && !state.isPickerMode) {
                            state.activePaneIndex
                        } else {
                            0
                        },
                    )
                }
                ensureSecondaryPaneInitializedIfNeeded()
            }
        }
    }

    private fun observeVolumes() {
        viewModelScope.launch {
            storageVolumes.volumes.collect { volumes ->
                val current = _uiState.value
                _uiState.update { it.copy(volumes = volumes) }
                if (current.hasStoragePermission && volumes.isNotEmpty() && current.panes[0].currentPath.isEmpty()) {
                    openInitialDirectories(volumes, current.preferences)
                }
            }
        }
    }

    private fun observeQuickRoots() {
        viewModelScope.launch {
            storageVolumes.quickRoots.collect { roots ->
                _uiState.update { it.copy(quickRoots = roots) }
            }
        }
    }

    fun onPermissionChanged(granted: Boolean) {
        val wasGranted = _uiState.value.hasStoragePermission
        _uiState.update { it.copy(hasStoragePermission = granted) }
        if (!granted) return
        storageVolumes.refresh()
        val state = _uiState.value
        if (!wasGranted || state.panes[0].currentPath.isEmpty()) {
            if (state.volumes.isNotEmpty()) {
                openInitialDirectories(state.volumes, state.preferences)
            }
        } else {
            refreshVisiblePanes()
        }
    }

    private fun openInitialDirectories(volumes: List<StorageVolumeInfo>, prefs: AppPreferences) {
        val primaryRoot = volumes.firstOrNull { it.isPrimary }?.rootPath ?: volumes.first().rootPath
        val lastDir = prefs.lastDirectory
        val pane0Target = if (lastDir != null && volumes.any { PathSecurity.isWithinRoot(lastDir, it.rootPath) }) {
            lastDir
        } else {
            primaryRoot
        }
        navigateToDirectory(pane0Target, paneIndex = 0)
        if (prefs.dualPaneEnabled && !_uiState.value.isPickerMode) {
            navigateToDirectory(primaryRoot, paneIndex = 1)
        }
    }

    private fun ensureSecondaryPaneInitializedIfNeeded() {
        val state = _uiState.value
        if (!state.hasStoragePermission || !state.isDualPaneActive) return
        if (state.panes[1].currentPath.isNotEmpty()) return
        val fallback = state.volumes.firstOrNull { it.isPrimary }?.rootPath
            ?: state.panes[0].currentPath
        if (fallback.isNotEmpty()) {
            navigateToDirectory(fallback, paneIndex = 1)
        }
    }

    fun setActivePane(index: Int) {
        val state = _uiState.value
        if (!state.isDualPaneActive) return
        val clamped = index.coerceIn(0, 1)
        if (clamped == state.activePaneIndex) return
        closeSearchInternal()
        _uiState.update {
            it.copy(
                activePaneIndex = clamped,
                searchActive = false,
                searchQuery = "",
                searchResults = emptyList(),
                isSearching = false,
            )
        }
    }

    fun setDualPaneEnabled(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.update { it.copy(dualPaneEnabled = enabled) }
        }
        if (!enabled) {
            _uiState.update { it.copy(activePaneIndex = 0) }
        } else {
            ensureSecondaryPaneInitializedIfNeeded()
        }
    }

    fun navigateToDirectory(path: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        val normalized = PathSecurity.normalizePath(path)
        if (normalized.isEmpty()) return
        val targetPane = paneIndex.coerceIn(0, 1)
        if (targetPane == _uiState.value.activePaneIndex) {
            closeSearchInternal()
        }
        allZipEntriesByPane[targetPane] = emptyList()
        updatePane(targetPane) {
            it.copy(
                currentPath = normalized,
                activeZipPath = null,
                zipVirtualDir = "",
                zipEntries = emptyList(),
                selectedPaths = emptySet(),
                selectedZipEntryPaths = emptySet(),
                directoryError = null,
            )
        }
        if (targetPane == _uiState.value.activePaneIndex) {
            _uiState.update {
                it.copy(
                    searchActive = false,
                    searchQuery = "",
                    searchResults = emptyList(),
                    isSearching = false,
                    categoryFilter = FileCategoryFilter.ALL,
                )
            }
        }
        if (targetPane == 0 && !_uiState.value.isPickerMode) {
            viewModelScope.launch { preferencesStore.update { it.copy(lastDirectory = normalized) } }
        }
        loadDirectoryContents(normalized, targetPane)
    }

    fun refreshCurrentDirectory(paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        storageVolumes.refresh()
        refreshSinglePane(targetPane)
    }

    private fun refreshVisiblePanes() {
        storageVolumes.refresh()
        refreshSinglePane(0)
        if (_uiState.value.isDualPaneActive) {
            refreshSinglePane(1)
        }
    }

    private fun refreshSinglePane(paneIndex: Int) {
        val pane = _uiState.value.panes[paneIndex]
        if (pane.activeZipPath != null) {
            openZipArchive(pane.activeZipPath, pane.zipVirtualDir, paneIndex)
        } else if (pane.currentPath.isNotEmpty()) {
            loadDirectoryContents(pane.currentPath, paneIndex)
        }
    }

    private fun loadDirectoryContents(path: String, paneIndex: Int) {
        loadJobs[paneIndex]?.cancel()
        loadJobs[paneIndex] = viewModelScope.launch {
            updatePane(paneIndex) { it.copy(isLoading = true, directoryError = null) }
            val result = fileOperations.listDirectory(path)
            result.onSuccess { items ->
                rawEntriesByPane[paneIndex] = items
                val latest = _uiState.value
                val filtered = applySortAndFilter(
                    items = items,
                    prefs = latest.preferences,
                    picker = latest.pickerRequest,
                    categoryFilter = if (latest.isPickerMode) FileCategoryFilter.ALL else latest.categoryFilter,
                )
                updatePane(paneIndex) {
                    it.copy(entries = filtered, isLoading = false, directoryError = null)
                }
            }.onFailure { err ->
                rawEntriesByPane[paneIndex] = emptyList()
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_READ_DIRECTORY
                updatePane(paneIndex) {
                    it.copy(entries = emptyList(), isLoading = false, directoryError = status)
                }
            }
        }
    }

    fun onItemActivated(item: FileItem, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        if (_uiState.value.isDualPaneActive && targetPane != _uiState.value.activePaneIndex) {
            setActivePane(targetPane)
        }
        val state = _uiState.value
        val pane = state.panes[targetPane]
        if (pane.isSelectionMode) {
            toggleSelection(item.path, targetPane)
            return
        }
        if (item.isDirectory) {
            navigateToDirectory(item.path, targetPane)
            return
        }
        val picker = state.pickerRequest
        if (picker != null) {
            handlePickerFileActivation(item, picker)
            return
        }
        if (item.isSupportedArchive) {
            openZipArchive(item.path, "", targetPane)
        } else if (item.isApk) {
            requestInstallApk(item)
        } else if (item.isAudio) {
            startAudioPlayback(item, targetPane)
        } else if (item.isImage) {
            openImageViewer(item, targetPane)
        } else if (item.isTextEditable) {
            openTextEditor(item)
        } else {
            _effects.tryEmit(BrowserEffect.OpenFile(item, forceChooser = false))
        }
    }

    fun setCategoryFilter(filter: FileCategoryFilter) {
        _uiState.update { state ->
            val effective = if (state.isPickerMode) FileCategoryFilter.ALL else filter
            val updatedPanes = state.panes.mapIndexed { idx, pane ->
                pane.copy(
                    entries = applySortAndFilter(
                        items = rawEntriesByPane[idx],
                        prefs = state.preferences,
                        picker = state.pickerRequest,
                        categoryFilter = effective,
                    ),
                )
            }
            state.copy(categoryFilter = effective, panes = updatedPanes)
        }
    }

    private fun startAudioPlayback(item: FileItem, paneIndex: Int) {
        val state = _uiState.value
        val pool = if (state.searchActive && paneIndex == state.activePaneIndex) {
            state.searchResults
        } else {
            state.panes[paneIndex].entries
        }
        val audioQueue = pool.filter { it.isAudio }.ifEmpty { listOf(item) }
        val startIndex = audioQueue.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update { it.copy(audioSession = AudioSession(queue = audioQueue, currentIndex = startIndex)) }
    }

    fun skipAudioTrack(delta: Int) {
        _uiState.update { state ->
            val session = state.audioSession ?: return@update state
            val nextIdx = (session.currentIndex + delta).coerceIn(0, session.queue.lastIndex)
            state.copy(audioSession = session.copy(currentIndex = nextIdx))
        }
    }

    fun stopAudioPlayback() {
        _uiState.update { it.copy(audioSession = null) }
    }

    fun onAudioPlaybackError() {
        _uiState.update { it.copy(audioSession = null, statusMessage = StatusMessage.ERROR_AUDIO_PLAYBACK) }
    }

    private fun openImageViewer(item: FileItem, paneIndex: Int) {
        val state = _uiState.value
        val pool = if (state.searchActive && paneIndex == state.activePaneIndex) {
            state.searchResults
        } else {
            state.panes[paneIndex].entries
        }
        val images = pool.filter { it.isImage }.ifEmpty { listOf(item) }
        val index = images.indexOfFirst { it.path == item.path }.coerceAtLeast(0)
        _uiState.update { it.copy(activeDialog = ActiveDialog.ImageViewer(images = images, initialIndex = index)) }
    }

    private fun openTextEditor(item: FileItem) {
        viewModelScope.launch {
            fileOperations.readTextFile(item.path).onSuccess { text ->
                _uiState.update { it.copy(activeDialog = ActiveDialog.TextEditor(item = item, content = text)) }
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED
                showStatus(status)
            }
        }
    }

    fun saveTextEditor(updatedContent: String) {
        val dialog = _uiState.value.activeDialog as? ActiveDialog.TextEditor ?: return
        if (dialog.isSaving) return
        _uiState.update { it.copy(activeDialog = dialog.copy(isSaving = true)) }
        viewModelScope.launch {
            fileOperations.writeTextFile(dialog.item.path, updatedContent).onSuccess {
                _uiState.update {
                    it.copy(
                        activeDialog = ActiveDialog.TextEditor(
                            item = dialog.item,
                            content = updatedContent,
                            isSaving = false,
                        ),
                        statusMessage = StatusMessage.FILE_SAVED,
                    )
                }
                refreshVisiblePanes()
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED
                _uiState.update {
                    it.copy(
                        activeDialog = dialog.copy(isSaving = false),
                        statusMessage = status,
                    )
                }
            }
        }
    }

    private fun handlePickerFileActivation(item: FileItem, picker: PickerRequest) {
        when (picker.mode) {
            PickerMode.OPEN_DOCUMENT, PickerMode.GET_CONTENT -> {
                if (picker.allowMultiple) {
                    toggleSelection(item.path, 0)
                } else {
                    val writable = picker.mode == PickerMode.OPEN_DOCUMENT && item.isWritable
                    _effects.tryEmit(BrowserEffect.CompletePickerFiles(listOf(item), writable = writable))
                }
            }
            PickerMode.CREATE_DOCUMENT -> {
                _uiState.update { it.copy(createFileName = item.name) }
            }
            PickerMode.OPEN_DOCUMENT_TREE -> Unit
        }
    }

    fun onZipEntryActivated(entry: ZipEntryItem, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        if (_uiState.value.isDualPaneActive && targetPane != _uiState.value.activePaneIndex) {
            setActivePane(targetPane)
        }
        val pane = _uiState.value.panes[targetPane]
        if (pane.selectedZipEntryPaths.isNotEmpty()) {
            toggleZipSelection(entry.entryPath, targetPane)
            return
        }
        if (entry.isDirectory) {
            navigateZipVirtualDir(entry.entryPath, targetPane)
        } else {
            toggleZipSelection(entry.entryPath, targetPane)
        }
    }

    fun navigateZipVirtualDir(virtualDir: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        val clean = virtualDir.trim('/')
        val children = ZipSecurity.listVirtualDirectory(allZipEntriesByPane[targetPane], clean)
        updatePane(targetPane) {
            it.copy(
                zipVirtualDir = clean,
                zipEntries = children,
                selectedZipEntryPaths = emptySet(),
            )
        }
    }

    private fun openZipArchive(zipPath: String, initialVirtualDir: String, paneIndex: Int) {
        loadJobs[paneIndex]?.cancel()
        loadJobs[paneIndex] = viewModelScope.launch {
            updatePane(paneIndex) { it.copy(isLoading = true, directoryError = null) }
            zipArchives.listEntries(zipPath).onSuccess { entries ->
                allZipEntriesByPane[paneIndex] = entries
                val cleanDir = initialVirtualDir.trim('/')
                updatePane(paneIndex) {
                    it.copy(
                        activeZipPath = zipPath,
                        zipVirtualDir = cleanDir,
                        zipEntries = ZipSecurity.listVirtualDirectory(entries, cleanDir),
                        selectedPaths = emptySet(),
                        selectedZipEntryPaths = emptySet(),
                        isLoading = false,
                        directoryError = null,
                    )
                }
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_ZIP_CORRUPT
                updatePane(paneIndex) { it.copy(isLoading = false) }
                showStatus(status)
            }
        }
    }

    fun onBackPressed(): Boolean {
        val state = _uiState.value
        val paneIndex = state.activePaneIndex
        val pane = state.activePane
        if (state.activeDialog != null) {
            dismissDialog()
            return true
        }
        if (state.searchActive) {
            closeSearch()
            return true
        }
        if (pane.isSelectionMode) {
            clearSelection(paneIndex)
            return true
        }
        if (pane.activeZipPath != null) {
            navigateUpFromZip(pane.zipVirtualDir, paneIndex)
            return true
        }
        val rootPath = state.rootForPath(pane.currentPath)?.rootPath ?: return false
        if (pane.currentPath == rootPath || !PathSecurity.isWithinRoot(pane.currentPath, rootPath)) {
            return false
        }
        val parent = File(pane.currentPath).parent ?: return false
        if (!PathSecurity.isWithinRoot(parent, rootPath)) return false
        navigateToDirectory(parent, paneIndex)
        return true
    }

    private fun navigateUpFromZip(currentZipDir: String, paneIndex: Int) {
        val clean = currentZipDir.trim('/')
        if (clean.isEmpty()) {
            allZipEntriesByPane[paneIndex] = emptyList()
            updatePane(paneIndex) {
                it.copy(activeZipPath = null, zipVirtualDir = "", zipEntries = emptyList())
            }
        } else {
            val parent = clean.substringBeforeLast('/', missingDelimiterValue = "")
            navigateZipVirtualDir(parent, paneIndex)
        }
    }

    fun toggleSelection(path: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        if (_uiState.value.isDualPaneActive && targetPane != _uiState.value.activePaneIndex) {
            setActivePane(targetPane)
        }
        updatePane(targetPane) { pane ->
            val next = if (path in pane.selectedPaths) pane.selectedPaths - path else pane.selectedPaths + path
            pane.copy(selectedPaths = next)
        }
    }

    fun toggleZipSelection(entryPath: String, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        updatePane(targetPane) { pane ->
            val next = if (entryPath in pane.selectedZipEntryPaths) {
                pane.selectedZipEntryPaths - entryPath
            } else {
                pane.selectedZipEntryPaths + entryPath
            }
            pane.copy(selectedZipEntryPaths = next)
        }
    }

    fun selectAll(paneIndex: Int = _uiState.value.activePaneIndex) {
        val state = _uiState.value
        val targetPane = paneIndex.coerceIn(0, 1)
        val pane = state.panes[targetPane]
        if (pane.isZipMode) {
            updatePane(targetPane) { it.copy(selectedZipEntryPaths = pane.zipEntries.map { e -> e.entryPath }.toSet()) }
        } else {
            val visible = if (state.searchActive && targetPane == state.activePaneIndex) {
                state.searchResults
            } else {
                pane.entries
            }
            val pickable = if (state.pickerRequest?.mode == PickerMode.OPEN_DOCUMENT ||
                state.pickerRequest?.mode == PickerMode.GET_CONTENT
            ) {
                visible.filter { !it.isDirectory }
            } else {
                visible
            }
            updatePane(targetPane) { it.copy(selectedPaths = pickable.map { item -> item.path }.toSet()) }
        }
    }

    fun clearSelection(paneIndex: Int = _uiState.value.activePaneIndex) {
        updatePane(paneIndex.coerceIn(0, 1)) {
            it.copy(selectedPaths = emptySet(), selectedZipEntryPaths = emptySet())
        }
    }

    fun openSearch() {
        _uiState.update { it.copy(searchActive = true, searchQuery = "", searchResults = emptyList()) }
    }

    fun closeSearch() {
        closeSearchInternal()
        _uiState.update { it.copy(searchActive = false, searchQuery = "", searchResults = emptyList(), isSearching = false) }
    }

    private fun closeSearchInternal() {
        searchJob?.cancel()
        searchJob = null
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
        searchJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            _uiState.update { it.copy(searchResults = emptyList(), isSearching = false) }
            return
        }
        val state = _uiState.value
        searchJob = viewModelScope.launch {
            _uiState.update { it.copy(isSearching = true) }
            delay(SEARCH_DEBOUNCE_MS)
            fileOperations.searchRecursive(
                rootPath = state.currentPath,
                query = trimmed,
                showHidden = state.preferences.showHiddenFiles,
            ).collect { found ->
                val latest = _uiState.value
                val sorted = applySortAndFilter(found, latest.preferences, latest.pickerRequest)
                _uiState.update { it.copy(searchResults = sorted) }
            }
            _uiState.update { it.copy(isSearching = false) }
        }
    }

    fun openActionSheet(item: FileItem, paneIndex: Int = _uiState.value.activePaneIndex) {
        val targetPane = paneIndex.coerceIn(0, 1)
        if (_uiState.value.isDualPaneActive && targetPane != _uiState.value.activePaneIndex) {
            setActivePane(targetPane)
        }
        _uiState.update { it.copy(activeDialog = ActiveDialog.ActionSheet(item, targetPane)) }
    }

    fun openNewFolderDialog() {
        openCreateDialog(ActiveDialog.NewFolder)
    }

    fun openNewFileDialog() {
        openCreateDialog(ActiveDialog.NewFile)
    }

    private fun openCreateDialog(dialog: ActiveDialog) {
        val state = _uiState.value
        if (state.isZipMode || state.currentPath.isEmpty()) return
        if (state.currentRoot?.isReadOnly == true) {
            showStatus(StatusMessage.ERROR_READ_ONLY)
            return
        }
        _uiState.update { it.copy(activeDialog = dialog, dialogError = null) }
    }

    fun openRenameDialog(item: FileItem) {
        _uiState.update { it.copy(activeDialog = ActiveDialog.Rename(item), dialogError = null) }
    }

    fun openSortDialog() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.SortSheet) }
    }

    fun openSettings() {
        _uiState.update { it.copy(activeDialog = ActiveDialog.Settings) }
    }

    fun openCompressDialog(sourcePaths: List<String>) {
        if (sourcePaths.isEmpty()) return
        val baseName = if (sourcePaths.size == 1) {
            File(sourcePaths.first()).nameWithoutExtension.ifEmpty { File(sourcePaths.first()).name }
        } else {
            File(_uiState.value.currentPath).name.ifEmpty { "archive" }
        }
        _uiState.update {
            it.copy(activeDialog = ActiveDialog.Compress(sourcePaths, "$baseName.zip"), dialogError = null)
        }
    }

    fun openDeleteConfirmation(items: List<FileItem>) {
        if (items.isEmpty()) return
        val knownBytes = items.sumOf { it.sizeBytes }
        _uiState.update { it.copy(activeDialog = ActiveDialog.DeleteConfirm(items, knownBytes)) }
        if (items.any { it.isDirectory }) {
            viewModelScope.launch {
                var total = 0L
                for (item in items) {
                    total += if (item.isDirectory) {
                        fileOperations.computeFolderStats(item.path).getOrNull()?.first ?: 0L
                    } else {
                        item.sizeBytes
                    }
                }
                _uiState.update { state ->
                    val current = state.activeDialog as? ActiveDialog.DeleteConfirm
                    if (current != null && current.items == items) {
                        state.copy(activeDialog = current.copy(totalBytes = total))
                    } else {
                        state
                    }
                }
            }
        }
    }

    fun openProperties(item: FileItem) {
        propertiesJob?.cancel()
        val initial = FileProperties(item = item, isComputingSize = item.isDirectory)
        _uiState.update { it.copy(activeDialog = ActiveDialog.Properties(initial)) }
        if (item.isDirectory) {
            propertiesJob = viewModelScope.launch {
                val stats = fileOperations.computeFolderStats(item.path).getOrNull()
                _uiState.update { state ->
                    val current = state.activeDialog as? ActiveDialog.Properties ?: return@update state
                    if (current.properties.item.path != item.path) return@update state
                    state.copy(
                        activeDialog = ActiveDialog.Properties(
                            current.properties.copy(
                                recursiveSizeBytes = stats?.first,
                                recursiveItemCount = stats?.second,
                                isComputingSize = false,
                            ),
                        ),
                    )
                }
            }
        }
    }

    fun computePropertiesSha256() {
        val dialog = _uiState.value.activeDialog as? ActiveDialog.Properties ?: return
        val item = dialog.properties.item
        if (item.isDirectory || dialog.properties.isComputingHash) return

        _uiState.update {
            it.copy(activeDialog = ActiveDialog.Properties(dialog.properties.copy(isComputingHash = true)))
        }
        propertiesJob?.cancel()
        propertiesJob = viewModelScope.launch {
            val result = fileOperations.computeSha256(item.path)
            _uiState.update { state ->
                val current = state.activeDialog as? ActiveDialog.Properties ?: return@update state
                if (current.properties.item.path != item.path) return@update state
                state.copy(
                    activeDialog = ActiveDialog.Properties(
                        current.properties.copy(
                            sha256Hex = result.getOrNull(),
                            isComputingHash = false,
                        ),
                    ),
                    statusMessage = if (result.isFailure) StatusMessage.ERROR_OPERATION_FAILED else state.statusMessage,
                )
            }
        }
    }

    fun copyChecksumToClipboard(hash: String) {
        _effects.tryEmit(BrowserEffect.CopyText(hash))
        showStatus(StatusMessage.CHECKSUM_COPIED)
    }

    fun clearDialogError() {
        if (_uiState.value.dialogError != null) {
            _uiState.update { it.copy(dialogError = null) }
        }
    }

    fun dismissDialog() {
        propertiesJob?.cancel()
        _uiState.update { it.copy(activeDialog = null, dialogError = null) }
    }

    fun createFolder(rawName: String) {
        val parentPath = _uiState.value.currentPath
        if (parentPath.isEmpty()) return
        viewModelScope.launch {
            fileOperations.createDirectory(parentPath, rawName).onSuccess {
                _uiState.update {
                    it.copy(
                        activeDialog = null,
                        dialogError = null,
                        statusMessage = StatusMessage.FOLDER_CREATED,
                    )
                }
                refreshVisiblePanes()
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED
                _uiState.update { it.copy(dialogError = status) }
            }
        }
    }

    fun createFile(rawName: String) {
        val parentPath = _uiState.value.currentPath
        if (parentPath.isEmpty()) return
        viewModelScope.launch {
            fileOperations.createEmptyFile(parentPath, rawName, allowExisting = false).onSuccess {
                _uiState.update {
                    it.copy(
                        activeDialog = null,
                        dialogError = null,
                        statusMessage = StatusMessage.FILE_CREATED,
                    )
                }
                refreshVisiblePanes()
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED
                _uiState.update { it.copy(dialogError = status) }
            }
        }
    }

    fun renameItem(item: FileItem, newName: String) {
        viewModelScope.launch {
            fileOperations.rename(item.path, newName).onSuccess {
                _uiState.update {
                    it.copy(
                        activeDialog = null,
                        dialogError = null,
                        statusMessage = StatusMessage.RENAMED,
                    )
                }
                refreshVisiblePanes()
            }.onFailure { err ->
                val status = (err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED
                _uiState.update { it.copy(dialogError = status) }
            }
        }
    }

    fun confirmDelete(items: List<FileItem>) {
        dismissDialog()
        runBatchOperation(successMessage = StatusMessage.DELETED) {
            fileOperations.delete(items.map { it.path }) { progress ->
                _uiState.update { it.copy(activeOperation = progress) }
            }
        }
    }

    fun stageClipboard(paths: List<String>, mode: ClipboardMode) {
        if (paths.isEmpty()) return
        clearSelection(_uiState.value.activePaneIndex)
        _uiState.update {
            it.copy(
                clipboard = ClipboardState(mode = mode, sourcePaths = paths),
                activeDialog = null,
            )
        }
    }

    fun clearClipboard() {
        _uiState.update { it.copy(clipboard = null) }
    }

    fun pasteClipboardHere() {
        val clip = _uiState.value.clipboard ?: return
        val destDir = _uiState.value.currentPath
        if (destDir.isEmpty() || _uiState.value.isZipMode) return
        val move = clip.mode == ClipboardMode.MOVE
        val successMsg = if (move) StatusMessage.MOVED else StatusMessage.COPIED

        runBatchOperation(
            successMessage = successMsg,
            onSuccessHook = { _uiState.update { it.copy(clipboard = null) } },
        ) {
            fileOperations.copyOrMove(
                sources = clip.sourcePaths,
                destinationDir = destDir,
                move = move,
                onConflict = ::awaitConflictResolution,
                onProgress = { progress -> _uiState.update { it.copy(activeOperation = progress) } },
            )
        }
    }

    fun copyToOtherPane(sourcePaths: List<String>) {
        transferToOtherPane(sourcePaths, move = false)
    }

    fun moveToOtherPane(sourcePaths: List<String>) {
        transferToOtherPane(sourcePaths, move = true)
    }

    private fun transferToOtherPane(sourcePaths: List<String>, move: Boolean) {
        val state = _uiState.value
        if (sourcePaths.isEmpty() || !state.canTransferToOtherPane) return
        val destDir = state.otherPane.currentPath
        dismissDialog()
        runBatchOperation(
            successMessage = if (move) StatusMessage.MOVED else StatusMessage.COPIED,
        ) {
            fileOperations.copyOrMove(
                sources = sourcePaths,
                destinationDir = destDir,
                move = move,
                onConflict = ::awaitConflictResolution,
                onProgress = { progress -> _uiState.update { it.copy(activeOperation = progress) } },
            )
        }
    }

    fun compressItems(sourcePaths: List<String>, rawArchiveName: String) {
        val trimmed = rawArchiveName.trim()
        val withExt = if (trimmed.endsWith(".zip", ignoreCase = true)) trimmed else "$trimmed.zip"
        if (FilenameSanitizer.validateFilename(withExt) !is FilenameValidationResult.Valid) {
            _uiState.update { it.copy(dialogError = StatusMessage.ERROR_INVALID_NAME) }
            return
        }
        val outputPath = "${_uiState.value.currentPath}/$withExt"
        dismissDialog()
        runBatchOperation(successMessage = StatusMessage.COMPRESSED) {
            zipArchives.compress(sourcePaths, outputPath) { progress ->
                _uiState.update { it.copy(activeOperation = progress) }
            }.map { }
        }
    }

    fun extractArchive(zipPath: String, selectedEntryPaths: Set<String>? = null) {
        extractArchiveTo(zipPath, selectedEntryPaths, _uiState.value.currentPath)
    }

    fun extractArchiveToOtherPane(zipPath: String, selectedEntryPaths: Set<String>? = null) {
        val state = _uiState.value
        if (!state.canTransferToOtherPane) return
        extractArchiveTo(zipPath, selectedEntryPaths, state.otherPane.currentPath)
    }

    private fun extractArchiveTo(
        zipPath: String,
        selectedEntryPaths: Set<String>?,
        destinationDir: String,
    ) {
        if (destinationDir.isEmpty()) return
        dismissDialog()
        runBatchOperation(successMessage = StatusMessage.EXTRACTED) {
            zipArchives.extract(zipPath, selectedEntryPaths, destinationDir) { progress ->
                _uiState.update { it.copy(activeOperation = progress) }
            }
        }
    }

    fun resolveConflict(choice: ConflictChoice) {
        _uiState.update { it.copy(conflictPrompt = null) }
        pendingConflict?.complete(choice)
        pendingConflict = null
    }

    fun cancelActiveOperation() {
        pendingConflict?.cancel()
        pendingConflict = null
        operationJob?.cancel()
        operationJob = null
        _uiState.update {
            it.copy(
                activeOperation = null,
                conflictPrompt = null,
                statusMessage = StatusMessage.OPERATION_CANCELED,
            )
        }
    }

    private suspend fun awaitConflictResolution(prompt: ConflictPrompt): ConflictChoice {
        val deferred = CompletableDeferred<ConflictChoice>()
        pendingConflict = deferred
        _uiState.update { it.copy(conflictPrompt = prompt) }
        return try {
            deferred.await()
        } finally {
            _uiState.update { it.copy(conflictPrompt = null) }
            if (pendingConflict === deferred) pendingConflict = null
        }
    }

    private fun runBatchOperation(
        successMessage: StatusMessage,
        onSuccessHook: () -> Unit = {},
        block: suspend () -> Result<Unit>,
    ) {
        operationJob?.cancel()
        operationJob = viewModelScope.launch {
            try {
                val result = block()
                clearAllSelections()
                _uiState.update { it.copy(activeOperation = null, conflictPrompt = null) }
                result.onSuccess {
                    onSuccessHook()
                    showStatus(successMessage)
                    refreshVisiblePanes()
                }.onFailure { err ->
                    showStatus((err as? FileOpException)?.status ?: StatusMessage.ERROR_OPERATION_FAILED)
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        activeOperation = null,
                        conflictPrompt = null,
                        statusMessage = StatusMessage.OPERATION_CANCELED,
                    )
                }
                refreshVisiblePanes()
            }
        }
    }

    private fun clearAllSelections() {
        _uiState.update { state ->
            state.copy(
                panes = state.panes.map { it.copy(selectedPaths = emptySet(), selectedZipEntryPaths = emptySet()) },
            )
        }
    }

    fun openExternal(item: FileItem, forceChooser: Boolean) {
        dismissDialog()
        _effects.tryEmit(BrowserEffect.OpenFile(item, forceChooser))
    }

    fun shareItems(items: List<FileItem>) {
        val filesOnly = items.filter { !it.isDirectory }
        if (filesOnly.isEmpty()) return
        dismissDialog()
        clearSelection()
        _effects.tryEmit(BrowserEffect.ShareFiles(filesOnly))
    }

    fun requestInstallApk(item: FileItem) {
        if (!item.isApk || !item.isReadable) {
            showStatus(StatusMessage.ERROR_APK_INSTALL_FAILED)
            return
        }
        dismissDialog()
        _effects.tryEmit(BrowserEffect.InstallApk(item))
    }

    fun updateCreateFileName(name: String) {
        _uiState.update { it.copy(createFileName = name) }
    }

    fun confirmPickerAction() {
        val state = _uiState.value
        val picker = state.pickerRequest ?: return
        when (picker.mode) {
            PickerMode.OPEN_DOCUMENT, PickerMode.GET_CONTENT -> {
                val pool = if (state.searchActive) state.searchResults else state.entries
                val chosen = pool.filter { it.path in state.selectedPaths && !it.isDirectory }
                if (chosen.isEmpty()) return
                val writable = picker.mode == PickerMode.OPEN_DOCUMENT && chosen.all { it.isWritable }
                _effects.tryEmit(BrowserEffect.CompletePickerFiles(chosen, writable = writable))
            }
            PickerMode.OPEN_DOCUMENT_TREE -> {
                if (state.currentPath.isNotEmpty()) {
                    _effects.tryEmit(BrowserEffect.CompletePickerTree(state.currentPath))
                }
            }
            PickerMode.CREATE_DOCUMENT -> confirmCreateDocument(state.currentPath, state.createFileName)
        }
    }

    private fun confirmCreateDocument(parentPath: String, rawFileName: String) {
        val validated = FilenameSanitizer.validateFilename(rawFileName)
        if (validated !is FilenameValidationResult.Valid) {
            showStatus(StatusMessage.ERROR_INVALID_NAME)
            return
        }
        viewModelScope.launch {
            fileOperations.createEmptyFile(parentPath, validated.name).onSuccess { created ->
                _effects.tryEmit(BrowserEffect.CompletePickerFiles(listOf(created), writable = true))
            }.onFailure { err ->
                showStatus((err as? FileOpException)?.status ?: StatusMessage.ERROR_PICKER_FAILED)
            }
        }
    }

    fun cancelPicker() {
        _effects.tryEmit(BrowserEffect.CancelPicker)
    }

    fun toggleBookmarkForPath(path: String) {
        val normalized = PathSecurity.normalizePath(path)
        if (normalized.isEmpty()) return
        val existing = _uiState.value.preferences.bookmarks.any { it.path == normalized }
        viewModelScope.launch {
            preferencesStore.update { prefs ->
                val updated = if (existing) {
                    prefs.bookmarks.filterNot { it.path == normalized }
                } else {
                    prefs.bookmarks + Bookmark(
                        path = normalized,
                        label = File(normalized).name.ifEmpty { normalized },
                    )
                }
                prefs.copy(bookmarks = updated)
            }
            showStatus(if (existing) StatusMessage.BOOKMARK_REMOVED else StatusMessage.BOOKMARK_ADDED)
        }
    }

    fun updateSort(field: SortField, direction: SortDirection) {
        viewModelScope.launch {
            preferencesStore.update { it.copy(sortField = field, sortDirection = direction) }
        }
    }

    fun setFoldersFirst(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.update { it.copy(foldersFirst = enabled) }
        }
    }

    fun toggleShowHiddenFiles() {
        val next = !_uiState.value.preferences.showHiddenFiles
        viewModelScope.launch {
            preferencesStore.update { it.copy(showHiddenFiles = next) }
        }
    }

    fun toggleViewMode() {
        val next = if (_uiState.value.preferences.viewMode == ViewMode.LIST) ViewMode.GRID else ViewMode.LIST
        viewModelScope.launch {
            preferencesStore.update { it.copy(viewMode = next) }
        }
    }

    fun setThemePreference(theme: ThemePreference) {
        viewModelScope.launch {
            preferencesStore.update { it.copy(themePreference = theme) }
        }
    }

    fun setDynamicColor(enabled: Boolean) {
        viewModelScope.launch {
            preferencesStore.update { it.copy(dynamicColor = enabled) }
        }
    }

    fun clearThumbnailCache() {
        viewModelScope.launch {
            clearThumbnailCacheAction()
            showStatus(StatusMessage.CACHE_CLEARED)
        }
    }

    fun showStatus(message: StatusMessage) {
        _uiState.update { it.copy(statusMessage = message) }
    }

    fun dismissStatus() {
        _uiState.update { it.copy(statusMessage = null) }
    }

    fun selectedFileItems(paneIndex: Int = _uiState.value.activePaneIndex): List<FileItem> {
        val state = _uiState.value
        val targetPane = paneIndex.coerceIn(0, 1)
        val pane = state.panes[targetPane]
        val pool = if (state.searchActive && targetPane == state.activePaneIndex) {
            state.searchResults
        } else {
            pane.entries
        }
        return pool.filter { it.path in pane.selectedPaths }
    }

    private fun updatePane(paneIndex: Int, transform: (PaneState) -> PaneState) {
        _uiState.update { state ->
            val updated = state.panes.toMutableList()
            updated[paneIndex] = transform(updated[paneIndex])
            state.copy(panes = updated)
        }
    }

    private fun applySortAndFilter(
        items: List<FileItem>,
        prefs: AppPreferences,
        picker: PickerRequest?,
        categoryFilter: FileCategoryFilter = FileCategoryFilter.ALL,
    ): List<FileItem> {
        return FileSorter.filterAndSort(
            items = items,
            sortSpec = prefs.sortSpec,
            showHidden = prefs.showHiddenFiles,
            mimeFilters = picker?.mimeFilters.orEmpty(),
            directoriesOnly = picker?.mode == PickerMode.OPEN_DOCUMENT_TREE,
            categoryFilter = categoryFilter,
        )
    }

    companion object {
        private const val SEARCH_DEBOUNCE_MS = 220L

        fun factory(
            storageVolumes: StorageVolumeSource,
            fileOperations: FileOperationsStore,
            zipArchives: ZipArchiveStore,
            preferencesStore: PreferencesStore,
            clearThumbnailCacheAction: suspend () -> Unit,
            pickerRequest: PickerRequest? = null,
        ): ViewModelProvider.Factory = object : ViewModelProvider.Factory {
            @Suppress("UNCHECKED_CAST")
            override fun <T : ViewModel> create(modelClass: Class<T>): T {
                return FileBrowserViewModel(
                    storageVolumes = storageVolumes,
                    fileOperations = fileOperations,
                    zipArchives = zipArchives,
                    preferencesStore = preferencesStore,
                    clearThumbnailCacheAction = clearThumbnailCacheAction,
                    pickerRequest = pickerRequest,
                ) as T
            }
        }
    }
}
