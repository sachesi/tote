package dev.tote.files.di

import android.content.Context
import dev.tote.files.data.AndroidStorageVolumeRepository
import dev.tote.files.data.FileOperationsStore
import dev.tote.files.data.FilePreferencesRepository
import dev.tote.files.data.LocalFileOperationsRepository
import dev.tote.files.data.LocalZipArchiveRepository
import dev.tote.files.data.PreferencesStore
import dev.tote.files.data.StorageVolumeSource
import dev.tote.files.data.ThumbnailCache
import dev.tote.files.data.ZipArchiveStore
import java.io.File

class AppContainer(context: Context) {
    private val appContext = context.applicationContext

    val storageVolumeRepository: StorageVolumeSource = AndroidStorageVolumeRepository(appContext)

    val preferencesRepository: PreferencesStore = FilePreferencesRepository(
        preferencesFile = File(appContext.filesDir, PREFERENCES_FILE_NAME),
    )

    val fileOperationsRepository: FileOperationsStore = LocalFileOperationsRepository(
        allowedRootsProvider = { storageVolumeRepository.allowedRoots() },
        appPrivateDirsProvider = { storageVolumeRepository.appPrivateDirs() },
    )

    val zipArchiveRepository: ZipArchiveStore = LocalZipArchiveRepository(
        allowedRootsProvider = { storageVolumeRepository.allowedRoots() },
        appPrivateDirsProvider = { storageVolumeRepository.appPrivateDirs() },
    )

    val thumbnailCache: ThumbnailCache = ThumbnailCache(appContext)

    companion object {
        private const val PREFERENCES_FILE_NAME = "tote_preferences.json"
    }
}
