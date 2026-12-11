package dev.tote.files.data

import dev.tote.files.domain.PreferencesCodec
import dev.tote.files.model.AppPreferences
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.IOException

interface PreferencesStore {
    val preferences: StateFlow<AppPreferences>
    suspend fun load()
    suspend fun update(transform: (AppPreferences) -> AppPreferences)
}

class FilePreferencesRepository(
    private val preferencesFile: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    persistScope: CoroutineScope = CoroutineScope(SupervisorJob() + ioDispatcher),
) : PreferencesStore {

    private val _preferences = MutableStateFlow(AppPreferences())
    override val preferences: StateFlow<AppPreferences> = _preferences.asStateFlow()

    private val stateMutex = Mutex()
    private val writeMutex = Mutex()
    private val saveRequests = MutableSharedFlow<AppPreferences>(
        extraBufferCapacity = 1,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    private var initializedFromDisk = false

    init {
        persistScope.launch(ioDispatcher) {
            saveRequests.collect { snapshot ->
                writeMutex.withLock { writeAtomically(snapshot) }
            }
        }
    }

    override suspend fun load() {
        stateMutex.withLock {
            ensureLoadedLocked()
        }
    }

    override suspend fun update(transform: (AppPreferences) -> AppPreferences) {
        stateMutex.withLock {
            ensureLoadedLocked()
            val next = PreferencesCodec.normalize(transform(_preferences.value))
            if (next == _preferences.value) return
            _preferences.value = next
            saveRequests.tryEmit(next)
        }
    }

    private suspend fun ensureLoadedLocked() {
        if (initializedFromDisk) return
        val loaded = withContext(ioDispatcher) { readFromDisk() }
        if (loaded != null) {
            _preferences.value = loaded
        }
        initializedFromDisk = true
    }

    private fun readFromDisk(): AppPreferences? {
        if (!preferencesFile.isFile) return null
        val content = runCatching { preferencesFile.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return PreferencesCodec.decode(content).getOrNull()
    }

    private fun writeAtomically(snapshot: AppPreferences) {
        val parent = preferencesFile.parentFile ?: preferencesFile.absoluteFile.parentFile
        if (parent != null && !parent.exists()) {
            parent.mkdirs()
        }
        val bytes = PreferencesCodec.encode(snapshot).toByteArray(Charsets.UTF_8)
        val tempFile = File(parent, "${preferencesFile.name}.tmp")
        try {
            FileOutputStream(tempFile).use { stream ->
                stream.write(bytes)
                stream.flush()
                stream.fd.sync()
            }
            if (!tempFile.renameTo(preferencesFile)) {
                tempFile.delete()
            }
        } catch (_: IOException) {
            tempFile.delete()
        }
    }
}
