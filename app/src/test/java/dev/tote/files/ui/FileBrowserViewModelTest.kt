package dev.tote.files.ui

import dev.tote.files.data.FileOperationsStore
import dev.tote.files.data.PreferencesStore
import dev.tote.files.data.StorageVolumeSource
import dev.tote.files.data.ZipArchiveStore
import dev.tote.files.domain.MimeClassifier
import dev.tote.files.model.AppPreferences
import dev.tote.files.model.ClipboardMode
import dev.tote.files.model.ConflictChoice
import dev.tote.files.model.ConflictPrompt
import dev.tote.files.model.ConflictResolution
import dev.tote.files.model.FileCategoryFilter
import dev.tote.files.model.FileItem
import dev.tote.files.model.FileOpException
import dev.tote.files.model.FileOpProgress
import dev.tote.files.model.PickerMode
import dev.tote.files.model.PickerRequest
import dev.tote.files.model.QuickRootInfo
import dev.tote.files.model.StatusMessage
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.StorageVolumeKind
import dev.tote.files.model.ZipEntryItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class FileBrowserViewModelTest {

    private val testDispatcher = StandardTestDispatcher()

    @Before
    fun setUp() {
        Dispatchers.setMain(testDispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun navigatesFoldersZipArchivesAndBackStack() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val subPath = "$rootPath/Docs"
        val zipPath = "$subPath/pack.zip"
        val fakeFiles = FakeFileOperationsStore(
            directories = mapOf(
                rootPath to listOf(fakeItem(subPath, isDir = true)),
                subPath to listOf(fakeItem(zipPath, isDir = false)),
            ),
        )
        val fakeZip = FakeZipArchiveStore(
            entries = listOf(
                ZipEntryItem("inner/note.txt", "note.txt", false, 10, 20, 100L),
            ),
        )
        val vm = createViewModel(rootPath, fakeFiles, fakeZip)

        vm.onPermissionChanged(true)
        advanceUntilIdle()
        assertEquals(rootPath, vm.uiState.value.currentPath)
        assertEquals(listOf("Docs"), vm.uiState.value.entries.map { it.name })

        vm.onItemActivated(vm.uiState.value.entries.first())
        advanceUntilIdle()
        assertEquals(subPath, vm.uiState.value.currentPath)

        vm.onItemActivated(vm.uiState.value.entries.first())
        advanceUntilIdle()
        assertEquals(zipPath, vm.uiState.value.activeZipPath)
        assertEquals(listOf("inner"), vm.uiState.value.zipEntries.map { it.name })

        vm.onZipEntryActivated(vm.uiState.value.zipEntries.first())
        assertEquals("inner", vm.uiState.value.zipVirtualDir)
        assertEquals(listOf("note.txt"), vm.uiState.value.zipEntries.map { it.name })

        assertTrue(vm.onBackPressed())
        assertEquals("", vm.uiState.value.zipVirtualDir)
        assertTrue(vm.onBackPressed())
        assertNull(vm.uiState.value.activeZipPath)
        assertTrue(vm.onBackPressed())
        advanceUntilIdle()
        assertEquals(rootPath, vm.uiState.value.currentPath)
        assertFalse(vm.onBackPressed())
    }

    @Test
    fun pickerCreateAndOpenModesEmitExpectedEffects() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val photo = fakeItem("$rootPath/pic.png", isDir = false)
        val video = fakeItem("$rootPath/clip.mp4", isDir = false)
        val fakeFiles = FakeFileOperationsStore(directories = mapOf(rootPath to listOf(photo, video)))

        val openVm = createViewModel(
            rootPath = rootPath,
            fileOperations = fakeFiles,
            pickerRequest = PickerRequest(
                mode = PickerMode.OPEN_DOCUMENT,
                allowMultiple = false,
                mimeFilters = listOf("image/*"),
            ),
        )
        val openEffects = mutableListOf<BrowserEffect>()
        val collectJob = launch { openVm.effects.collect { openEffects += it } }

        openVm.onPermissionChanged(true)
        advanceUntilIdle()
        assertEquals(listOf("pic.png"), openVm.uiState.value.entries.map { it.name })

        openVm.onItemActivated(openVm.uiState.value.entries.first())
        advanceUntilIdle()
        assertEquals(
            listOf(BrowserEffect.CompletePickerFiles(listOf(photo), writable = true)),
            openEffects,
        )
        collectJob.cancel()

        val createVm = createViewModel(
            rootPath = rootPath,
            fileOperations = fakeFiles,
            pickerRequest = PickerRequest(
                mode = PickerMode.CREATE_DOCUMENT,
                initialTitle = "report.txt",
            ),
        )
        val createEffects = mutableListOf<BrowserEffect>()
        val createJob = launch { createVm.effects.collect { createEffects += it } }

        createVm.onPermissionChanged(true)
        advanceUntilIdle()
        createVm.updateCreateFileName("../evil.txt")
        createVm.confirmPickerAction()
        advanceUntilIdle()
        assertEquals(StatusMessage.ERROR_INVALID_NAME, createVm.uiState.value.statusMessage)
        assertTrue(createEffects.isEmpty())

        createVm.updateCreateFileName("report.txt")
        createVm.confirmPickerAction()
        advanceUntilIdle()
        assertEquals(1, createEffects.size)
        assertTrue(createEffects.first() is BrowserEffect.CompletePickerFiles)
        createJob.cancel()
    }

    @Test
    fun resolvesConflictDialogAndBookmarksPersistence() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val doc = fakeItem("$rootPath/a.txt", isDir = false)
        val fakeFiles = FakeFileOperationsStore(
            directories = mapOf(rootPath to listOf(doc)),
            triggerConflict = true,
        )
        val vm = createViewModel(rootPath, fakeFiles)
        vm.onPermissionChanged(true)
        advanceUntilIdle()

        vm.toggleBookmarkForPath(rootPath)
        advanceUntilIdle()
        assertTrue(vm.uiState.value.isCurrentFolderBookmarked)

        vm.stageClipboard(listOf(doc.path), ClipboardMode.COPY)
        vm.pasteClipboardHere()
        advanceUntilIdle()
        assertEquals("a.txt", vm.uiState.value.conflictPrompt?.existingName)

        vm.resolveConflict(ConflictChoice(ConflictResolution.KEEP_BOTH, applyToAll = true))
        advanceUntilIdle()
        assertNull(vm.uiState.value.conflictPrompt)
        assertEquals(StatusMessage.COPIED, vm.uiState.value.statusMessage)
    }

    @Test
    fun dualPaneNavigatesIndependentlyAndTransfersBetweenPanels() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val dirA = "$rootPath/FolderA"
        val dirB = "$rootPath/FolderB"
        val fileA = fakeItem("$dirA/note.txt", isDir = false)
        val zipA = fakeItem("$dirA/pack.zip", isDir = false)
        val fakeFiles = FakeFileOperationsStore(
            directories = mapOf(
                rootPath to listOf(fakeItem(dirA, isDir = true), fakeItem(dirB, isDir = true)),
                dirA to listOf(fileA, zipA),
                dirB to emptyList(),
            ),
        )
        val fakeZip = FakeZipArchiveStore()
        val vm = createViewModel(rootPath, fakeFiles, fakeZip)
        vm.onPermissionChanged(true)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.isDualPaneActive)
        vm.setDualPaneEnabled(true)
        advanceUntilIdle()

        assertTrue(vm.uiState.value.isDualPaneActive)
        assertEquals(rootPath, vm.uiState.value.panes[0].currentPath)
        assertEquals(rootPath, vm.uiState.value.panes[1].currentPath)

        vm.navigateToDirectory(dirA, paneIndex = 0)
        vm.navigateToDirectory(dirB, paneIndex = 1)
        advanceUntilIdle()
        assertEquals(dirA, vm.uiState.value.panes[0].currentPath)
        assertEquals(dirB, vm.uiState.value.panes[1].currentPath)
        assertTrue(vm.uiState.value.canTransferToOtherPane)

        vm.setActivePane(0)
        vm.copyToOtherPane(listOf(fileA.path))
        advanceUntilIdle()
        assertEquals(dirB, fakeFiles.lastCopyDest)
        assertFalse(fakeFiles.lastCopyMoveFlag)
        assertEquals(StatusMessage.COPIED, vm.uiState.value.statusMessage)

        vm.moveToOtherPane(listOf(fileA.path))
        advanceUntilIdle()
        assertEquals(dirB, fakeFiles.lastCopyDest)
        assertTrue(fakeFiles.lastCopyMoveFlag)
        assertEquals(StatusMessage.MOVED, vm.uiState.value.statusMessage)

        vm.extractArchiveToOtherPane(zipA.path, null)
        advanceUntilIdle()
        assertEquals(dirB, fakeZip.lastExtractDest)
        assertEquals(StatusMessage.EXTRACTED, vm.uiState.value.statusMessage)
    }

    @Test
    fun dualPaneRemainsDisabledInPickerMode() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val vm = createViewModel(
            rootPath = rootPath,
            fileOperations = FakeFileOperationsStore(mapOf(rootPath to emptyList())),
            pickerRequest = PickerRequest(mode = PickerMode.OPEN_DOCUMENT),
        )
        vm.onPermissionChanged(true)
        vm.setDualPaneEnabled(true)
        advanceUntilIdle()
        assertFalse(vm.uiState.value.isDualPaneActive)
        assertFalse(vm.uiState.value.canTransferToOtherPane)
    }

    @Test
    fun createFileAndFolderSurfaceInlineDialogErrors() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val fakeFiles = FakeFileOperationsStore(
            directories = mapOf(rootPath to emptyList()),
            failCreateWith = FileOpException.AlreadyExists("$rootPath/dup"),
        )
        val vm = createViewModel(rootPath = rootPath, fileOperations = fakeFiles)
        vm.onPermissionChanged(true)
        advanceUntilIdle()

        vm.openNewFolderDialog()
        assertEquals(ActiveDialog.NewFolder, vm.uiState.value.activeDialog)
        vm.createFolder("dup")
        advanceUntilIdle()
        assertEquals(ActiveDialog.NewFolder, vm.uiState.value.activeDialog)
        assertEquals(StatusMessage.ERROR_ALREADY_EXISTS, vm.uiState.value.dialogError)

        vm.clearDialogError()
        assertNull(vm.uiState.value.dialogError)

        vm.openNewFileDialog()
        assertEquals(ActiveDialog.NewFile, vm.uiState.value.activeDialog)
        fakeFiles.failCreateWith = null
        vm.createFile("notes.txt")
        advanceUntilIdle()
        assertNull(vm.uiState.value.activeDialog)
        assertNull(vm.uiState.value.dialogError)
        assertEquals(StatusMessage.FILE_CREATED, vm.uiState.value.statusMessage)
    }

    @Test
    fun readOnlyVolumeBlocksCreateDialogs() = runTest(testDispatcher) {
        val rootPath = "/storage/readonly"
        val vm = createViewModel(
            rootPath = rootPath,
            fileOperations = FakeFileOperationsStore(mapOf(rootPath to emptyList())),
            isReadOnly = true,
        )
        vm.onPermissionChanged(true)
        advanceUntilIdle()

        assertFalse(vm.uiState.value.canCreateInCurrentDir)
        vm.openNewFolderDialog()
        assertNull(vm.uiState.value.activeDialog)
        assertEquals(StatusMessage.ERROR_READ_ONLY, vm.uiState.value.statusMessage)
    }

    @Test
    fun categoryFilterAndBuiltInViewersWork() = runTest(testDispatcher) {
        val rootPath = "/storage/emulated/0"
        val song1 = fakeItem("$rootPath/track1.mp3", isDir = false)
        val song2 = fakeItem("$rootPath/track2.ogg", isDir = false)
        val photo = fakeItem("$rootPath/pic.jpg", isDir = false)
        val note = fakeItem("$rootPath/note.txt", isDir = false)
        val fakeFiles = FakeFileOperationsStore(
            directories = mapOf(rootPath to listOf(song1, song2, photo, note)),
        )
        val vm = createViewModel(rootPath = rootPath, fileOperations = fakeFiles)
        vm.onPermissionChanged(true)
        advanceUntilIdle()

        vm.setCategoryFilter(FileCategoryFilter.AUDIO)
        assertEquals(listOf("track1.mp3", "track2.ogg"), vm.uiState.value.entries.map { it.name })

        vm.onItemActivated(song1)
        assertEquals("track1.mp3", vm.uiState.value.audioSession?.currentItem?.name)
        vm.skipAudioTrack(1)
        assertEquals("track2.ogg", vm.uiState.value.audioSession?.currentItem?.name)
        vm.stopAudioPlayback()
        assertNull(vm.uiState.value.audioSession)

        vm.setCategoryFilter(FileCategoryFilter.ALL)
        vm.onItemActivated(photo)
        assertTrue(vm.uiState.value.activeDialog is ActiveDialog.ImageViewer)
        vm.dismissDialog()

        vm.onItemActivated(note)
        advanceUntilIdle()
        val editor = vm.uiState.value.activeDialog as ActiveDialog.TextEditor
        assertEquals("initial text", editor.content)
        vm.saveTextEditor("updated text")
        advanceUntilIdle()
        assertEquals("updated text", fakeFiles.lastSavedText)
        assertEquals(StatusMessage.FILE_SAVED, vm.uiState.value.statusMessage)
    }

    private fun createViewModel(
        rootPath: String,
        fileOperations: FileOperationsStore,
        zipArchives: ZipArchiveStore = FakeZipArchiveStore(),
        pickerRequest: PickerRequest? = null,
        isReadOnly: Boolean = false,
    ): FileBrowserViewModel {
        val volume = StorageVolumeInfo(
            id = "primary",
            label = null,
            rootPath = rootPath,
            kind = StorageVolumeKind.INTERNAL,
            totalBytes = 10_000L,
            freeBytes = 5_000L,
            isRemovable = false,
            isReadOnly = isReadOnly,
            isPrimary = true,
        )
        return FileBrowserViewModel(
            storageVolumes = FakeStorageVolumeSource(listOf(volume)),
            fileOperations = fileOperations,
            zipArchives = zipArchives,
            preferencesStore = FakePreferencesStore(),
            clearThumbnailCacheAction = {},
            pickerRequest = pickerRequest,
        )
    }

    private fun fakeItem(path: String, isDir: Boolean): FileItem {
        val name = path.substringAfterLast('/')
        val mime = MimeClassifier.mimeTypeFor(name, isDir)
        return FileItem(
            path = path,
            canonicalPath = path,
            name = name,
            isDirectory = isDir,
            isSymlink = false,
            sizeBytes = if (isDir) 0L else 128L,
            lastModifiedEpochMs = 1000L,
            mimeType = mime,
            category = MimeClassifier.categoryFor(name, isDir, mime),
            isHidden = name.startsWith('.'),
            isReadable = true,
            isWritable = true,
            extension = if (isDir) "" else MimeClassifier.extensionOf(name),
        )
    }

    private class FakeStorageVolumeSource(initial: List<StorageVolumeInfo>) : StorageVolumeSource {
        override val volumes: StateFlow<List<StorageVolumeInfo>> = MutableStateFlow(initial)
        override val quickRoots: StateFlow<List<QuickRootInfo>> = MutableStateFlow(emptyList())
        override fun refresh() = Unit
        override fun startObserving() = Unit
        override fun stopObserving() = Unit
        override fun allowedRoots(): Set<String> = volumes.value.map { it.rootPath }.toSet()
        override fun appPrivateDirs(): Set<String> = emptySet()
    }

    private class FakePreferencesStore : PreferencesStore {
        private val _prefs = MutableStateFlow(AppPreferences())
        override val preferences: StateFlow<AppPreferences> = _prefs
        override suspend fun load() = Unit
        override suspend fun update(transform: (AppPreferences) -> AppPreferences) {
            _prefs.value = transform(_prefs.value)
        }
    }

    private class FakeFileOperationsStore(
        private val directories: Map<String, List<FileItem>>,
        private val triggerConflict: Boolean = false,
        var failCreateWith: FileOpException? = null,
    ) : FileOperationsStore {
        var lastCopyDest: String? = null
        var lastCopyMoveFlag: Boolean = false
        var lastSavedText: String? = null

        override suspend fun listDirectory(path: String): Result<List<FileItem>> =
            Result.success(directories[path].orEmpty())

        override fun searchRecursive(
            rootPath: String,
            query: String,
            showHidden: Boolean,
            maxDepth: Int,
            maxResults: Int,
        ): Flow<List<FileItem>> = flowOf(
            directories.values.flatten().filter { it.name.contains(query, ignoreCase = true) },
        )

        override suspend fun createDirectory(parentPath: String, name: String): Result<FileItem> {
            failCreateWith?.let { return Result.failure(it) }
            return Result.success(
                FileItem(
                    path = "$parentPath/$name",
                    canonicalPath = "$parentPath/$name",
                    name = name,
                    isDirectory = true,
                    isSymlink = false,
                    sizeBytes = 0L,
                    lastModifiedEpochMs = 0L,
                    mimeType = MimeClassifier.DIRECTORY_MIME,
                    category = MimeClassifier.categoryFor(name, true, MimeClassifier.DIRECTORY_MIME),
                    isHidden = false,
                    isReadable = true,
                    isWritable = true,
                    extension = "",
                ),
            )
        }

        override suspend fun createEmptyFile(
            parentPath: String,
            name: String,
            allowExisting: Boolean,
        ): Result<FileItem> {
            failCreateWith?.let { return Result.failure(it) }
            val mime = MimeClassifier.mimeTypeFor(name, false)
            return Result.success(
                FileItem(
                    path = "$parentPath/$name",
                    canonicalPath = "$parentPath/$name",
                    name = name,
                    isDirectory = false,
                    isSymlink = false,
                    sizeBytes = 0L,
                    lastModifiedEpochMs = 0L,
                    mimeType = mime,
                    category = MimeClassifier.categoryFor(name, false, mime),
                    isHidden = false,
                    isReadable = true,
                    isWritable = true,
                    extension = MimeClassifier.extensionOf(name),
                ),
            )
        }

        override suspend fun rename(sourcePath: String, newName: String): Result<FileItem> =
            createEmptyFile(sourcePath.substringBeforeLast('/'), newName)

        override suspend fun delete(paths: List<String>, onProgress: (FileOpProgress) -> Unit): Result<Unit> =
            Result.success(Unit)

        override suspend fun copyOrMove(
            sources: List<String>,
            destinationDir: String,
            move: Boolean,
            onConflict: suspend (ConflictPrompt) -> ConflictChoice,
            onProgress: (FileOpProgress) -> Unit,
        ): Result<Unit> {
            lastCopyDest = destinationDir
            lastCopyMoveFlag = move
            if (triggerConflict && sources.isNotEmpty()) {
                val name = sources.first().substringAfterLast('/')
                onConflict(ConflictPrompt(name, "$destinationDir/$name"))
            }
            return Result.success(Unit)
        }

        override suspend fun computeFolderStats(path: String): Result<Pair<Long, Int>> = Result.success(512L to 2)
        override suspend fun computeSha256(path: String): Result<String> = Result.success("deadbeef")
        override suspend fun inspectItem(path: String): Result<FileItem> = createEmptyFile("/tmp", "item")
        override suspend fun readTextFile(path: String, maxBytes: Long): Result<String> = Result.success("initial text")
        override suspend fun writeTextFile(path: String, content: String): Result<Unit> {
            lastSavedText = content
            return Result.success(Unit)
        }
    }

    private class FakeZipArchiveStore(
        private val entries: List<ZipEntryItem> = emptyList(),
    ) : ZipArchiveStore {
        var lastExtractDest: String? = null

        override suspend fun listEntries(zipPath: String): Result<List<ZipEntryItem>> = Result.success(entries)
        override suspend fun extract(
            zipPath: String,
            entryPaths: Set<String>?,
            destinationDir: String,
            onProgress: (FileOpProgress) -> Unit,
        ): Result<Unit> {
            lastExtractDest = destinationDir
            return Result.success(Unit)
        }

        override suspend fun compress(
            sourcePaths: List<String>,
            outputZipPath: String,
            onProgress: (FileOpProgress) -> Unit,
        ): Result<FileItem> = Result.failure(UnsupportedOperationException())
    }
}
