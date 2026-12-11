package dev.tote.files.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Environment
import android.os.StatFs
import android.os.storage.StorageManager
import android.os.storage.StorageVolume
import androidx.core.content.ContextCompat
import dev.tote.files.domain.PathSecurity
import dev.tote.files.model.QuickRootInfo
import dev.tote.files.model.QuickRootKind
import dev.tote.files.model.StorageVolumeInfo
import dev.tote.files.model.StorageVolumeKind
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.File

interface StorageVolumeSource {
    val volumes: StateFlow<List<StorageVolumeInfo>>
    val quickRoots: StateFlow<List<QuickRootInfo>>
    fun refresh()
    fun startObserving()
    fun stopObserving()
    fun allowedRoots(): Set<String>
    fun appPrivateDirs(): Set<String>
}

class AndroidStorageVolumeRepository(
    private val context: Context,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : StorageVolumeSource {

    private val scope = CoroutineScope(SupervisorJob() + ioDispatcher)
    private val _volumes = MutableStateFlow<List<StorageVolumeInfo>>(emptyList())
    override val volumes: StateFlow<List<StorageVolumeInfo>> = _volumes.asStateFlow()

    private val _quickRoots = MutableStateFlow<List<QuickRootInfo>>(emptyList())
    override val quickRoots: StateFlow<List<QuickRootInfo>> = _quickRoots.asStateFlow()

    private var receiverRegistered = false
    private val mediaReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            refresh()
        }
    }

    override fun refresh() {
        scope.launch {
            val discovered = discoverStorageVolumes(context)
            _volumes.value = discovered
            _quickRoots.value = discoverQuickRoots(discovered)
        }
    }

    override fun startObserving() {
        refresh()
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_MEDIA_MOUNTED)
            addAction(Intent.ACTION_MEDIA_UNMOUNTED)
            addAction(Intent.ACTION_MEDIA_EJECT)
            addAction(Intent.ACTION_MEDIA_REMOVED)
            addDataScheme("file")
        }
        ContextCompat.registerReceiver(
            context,
            mediaReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        receiverRegistered = true
    }

    override fun stopObserving() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(mediaReceiver) }
        receiverRegistered = false
    }

    override fun allowedRoots(): Set<String> {
        val current = _volumes.value.map { it.rootPath }.toMutableSet()
        if (current.isEmpty()) {
            current += discoverStorageVolumes(context).map { it.rootPath }
        }
        return current
    }

    override fun appPrivateDirs(): Set<String> = collectAppPrivateDirs(context)

    companion object {
        private val EXCLUDED_STORAGE_NAMES = setOf("emulated", "self", "enc_emulated")

        fun collectAppPrivateDirs(context: Context): Set<String> {
            val candidates = listOfNotNull(
                context.filesDir,
                context.cacheDir,
                context.codeCacheDir,
                context.noBackupFilesDir,
                context.dataDir,
            )
            return candidates.mapNotNull { PathSecurity.canonicalize(it) }.toSet()
        }

        fun discoverStorageVolumes(context: Context): List<StorageVolumeInfo> {
            val discovered = LinkedHashMap<String, StorageVolumeInfo>()
            val storageManager = context.getSystemService(StorageManager::class.java)
            val systemVolumes = storageManager?.storageVolumes.orEmpty()

            for (volume in systemVolumes) {
                if (volume.state != Environment.MEDIA_MOUNTED && volume.state != Environment.MEDIA_MOUNTED_READ_ONLY) {
                    continue
                }
                val rootFile = resolveVolumeDirectory(volume) ?: continue
                addVolumeIfAccessible(context, discovered, rootFile, volume)
            }

            for (externalDir in context.getExternalFilesDirs(null).filterNotNull()) {
                val rootFile = extractStorageRootFromAppExternal(externalDir) ?: continue
                addVolumeIfAccessible(context, discovered, rootFile, volume = null)
            }

            scanDirectStorageMounts(context, discovered)

            if (discovered.isEmpty()) {
                val fallbackPrimary = Environment.getExternalStorageDirectory()
                addVolumeIfAccessible(context, discovered, fallbackPrimary, volume = null, forcePrimary = true)
            }

            return discovered.values.sortedWith(
                compareByDescending<StorageVolumeInfo> { it.isPrimary }
                    .thenBy { it.kind.ordinal }
                    .thenBy { it.rootPath },
            )
        }

        private fun scanDirectStorageMounts(
            context: Context,
            discovered: MutableMap<String, StorageVolumeInfo>,
        ) {
            val storageRoot = File("/storage")
            val children = storageRoot.listFiles() ?: return
            for (child in children) {
                if (!child.isDirectory || child.name in EXCLUDED_STORAGE_NAMES) continue
                if (!child.canRead()) continue
                addVolumeIfAccessible(context, discovered, child, volume = null)
            }
        }

        private fun addVolumeIfAccessible(
            context: Context,
            discovered: MutableMap<String, StorageVolumeInfo>,
            rootFile: File,
            volume: StorageVolume?,
            forcePrimary: Boolean = false,
        ) {
            if (!rootFile.isDirectory) return
            val canonical = PathSecurity.canonicalize(rootFile) ?: return
            if (canonical in discovered) return

            val primaryPath = PathSecurity.canonicalize(Environment.getExternalStorageDirectory())
            val isPrimary = forcePrimary || volume?.isPrimary == true || canonical == primaryPath
            val isRemovable = volume?.isRemovable ?: !isPrimary
            val description = volume?.getDescription(context)?.takeIf { it.isNotBlank() }
            val kind = classifyVolumeKind(isPrimary, description, canonical)
            val (totalBytes, freeBytes) = readVolumeCapacity(canonical)
            val isReadOnly = volume?.state == Environment.MEDIA_MOUNTED_READ_ONLY || !rootFile.canWrite()

            discovered[canonical] = StorageVolumeInfo(
                id = volume?.uuid ?: if (isPrimary) "primary" else rootFile.name,
                label = if (isPrimary) null else description ?: rootFile.name,
                rootPath = canonical,
                kind = kind,
                totalBytes = totalBytes,
                freeBytes = freeBytes,
                isRemovable = isRemovable,
                isReadOnly = isReadOnly,
                isPrimary = isPrimary,
            )
        }

        private fun resolveVolumeDirectory(volume: StorageVolume): File? {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                return volume.directory
            }
            if (volume.isPrimary) {
                return Environment.getExternalStorageDirectory()
            }
            val uuid = volume.uuid
            if (!uuid.isNullOrBlank()) {
                val candidate = File("/storage/$uuid")
                if (candidate.isDirectory) return candidate
            }
            return null
        }

        private fun extractStorageRootFromAppExternal(appExternalDir: File): File? {
            val normalized = PathSecurity.normalizePath(appExternalDir.absolutePath)
            val marker = "/Android/data/"
            val idx = normalized.indexOf(marker)
            if (idx <= 0) return null
            return File(normalized.substring(0, idx))
        }

        private fun classifyVolumeKind(
            isPrimary: Boolean,
            description: String?,
            canonicalPath: String,
        ): StorageVolumeKind {
            if (isPrimary) return StorageVolumeKind.INTERNAL
            val combined = "${description.orEmpty()} $canonicalPath".lowercase()
            return if ("usb" in combined || "otg" in combined) {
                StorageVolumeKind.USB
            } else {
                StorageVolumeKind.SD_CARD
            }
        }

        private fun readVolumeCapacity(path: String): Pair<Long, Long> {
            return runCatching {
                val stat = StatFs(path)
                stat.totalBytes to stat.availableBytes
            }.getOrDefault(0L to 0L)
        }

        private fun discoverQuickRoots(volumes: List<StorageVolumeInfo>): List<QuickRootInfo> {
            val primaryRoot = volumes.firstOrNull { it.isPrimary }?.rootPath ?: return emptyList()
            val mapping = listOf(
                QuickRootKind.DOWNLOADS to Environment.DIRECTORY_DOWNLOADS,
                QuickRootKind.MOVIES to Environment.DIRECTORY_MOVIES,
                QuickRootKind.PICTURES to Environment.DIRECTORY_PICTURES,
                QuickRootKind.DOCUMENTS to Environment.DIRECTORY_DOCUMENTS,
            )
            return mapping.mapNotNull { (kind, dirName) ->
                val dir = File(primaryRoot, dirName)
                if (dir.isDirectory) {
                    val canonical = PathSecurity.canonicalize(dir) ?: return@mapNotNull null
                    QuickRootInfo(kind = kind, path = canonical)
                } else {
                    null
                }
            }
        }
    }
}
