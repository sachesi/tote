package dev.tote.files

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import dev.tote.files.data.FileUriHelper
import dev.tote.files.di.AppContainer
import dev.tote.files.domain.MimeClassifier
import dev.tote.files.model.FileItem
import dev.tote.files.model.PickerRequest
import dev.tote.files.model.StatusMessage
import dev.tote.files.ui.BrowserEffect
import dev.tote.files.ui.FileBrowserViewModel
import dev.tote.files.ui.ToteApp
import dev.tote.files.ui.isTelevisionDevice
import kotlinx.coroutines.launch
import java.io.File

abstract class BaseToteActivity : ComponentActivity() {

    protected open fun resolvePickerRequest(): PickerRequest? = null

    private val container: AppContainer
        get() = (application as ToteApplication).container

    protected val viewModel: FileBrowserViewModel by viewModels {
        FileBrowserViewModel.factory(
            storageVolumes = container.storageVolumeRepository,
            fileOperations = container.fileOperationsRepository,
            zipArchives = container.zipArchiveRepository,
            preferencesStore = container.preferencesRepository,
            clearThumbnailCacheAction = { container.thumbnailCache.clearAll() },
            pickerRequest = resolvePickerRequest(),
        )
    }

    private val legacyPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        viewModel.onPermissionChanged(hasStorageAccess())
    }

    private val allFilesAccessLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.onPermissionChanged(hasStorageAccess())
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!isTelevisionDevice(this)) {
            enableEdgeToEdge(
                statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
                navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            )
        }
        viewModel.onPermissionChanged(hasStorageAccess())
        observeEffects()

        setContent {
            ToteApp(
                viewModel = viewModel,
                thumbnailCache = container.thumbnailCache,
                onRequestStoragePermission = ::requestStorageAccess,
                onOpenAppSettings = ::openAppDetailsSettings,
                onFinishActivity = ::finish,
            )
        }
    }

    override fun onStart() {
        super.onStart()
        container.storageVolumeRepository.startObserving()
    }

    override fun onResume() {
        super.onResume()
        viewModel.onPermissionChanged(hasStorageAccess())
    }

    override fun onStop() {
        container.storageVolumeRepository.stopObserving()
        super.onStop()
    }

    private fun observeEffects() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                viewModel.effects.collect { effect ->
                    when (effect) {
                        is BrowserEffect.OpenFile -> handleOpenFile(effect.item, effect.forceChooser)
                        is BrowserEffect.ShareFiles -> handleShareFiles(effect.items)
                        is BrowserEffect.InstallApk -> handleInstallApk(effect.item)
                        is BrowserEffect.CompletePickerFiles ->
                            handleCompletePickerFiles(effect.items, effect.writable)
                        is BrowserEffect.CompletePickerTree -> handleCompletePickerTree(effect.directoryPath)
                        BrowserEffect.CancelPicker -> {
                            setResult(RESULT_CANCELED)
                            finish()
                        }
                        is BrowserEffect.CopyText -> copyToClipboard(effect.text)
                    }
                }
            }
        }
    }

    private fun hasStorageAccess(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            return Environment.isExternalStorageManager()
        }
        val readGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.READ_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        val writeGranted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.WRITE_EXTERNAL_STORAGE,
        ) == PackageManager.PERMISSION_GRANTED
        return readGranted && writeGranted
    }

    private fun requestStorageAccess() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val appSpecific = Intent(
                Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                Uri.fromParts("package", packageName, null),
            )
            val fallbackAll = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
            val launched = launchActivityResultSafely(appSpecific) ||
                launchActivityResultSafely(fallbackAll)
            if (!launched) {
                openAppDetailsSettings()
            }
        } else {
            legacyPermissionLauncher.launch(
                arrayOf(
                    Manifest.permission.READ_EXTERNAL_STORAGE,
                    Manifest.permission.WRITE_EXTERNAL_STORAGE,
                ),
            )
        }
    }

    private fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", packageName, null),
        )
        startSafely(intent)
    }

    private fun handleOpenFile(item: FileItem, forceChooser: Boolean) {
        val uri = FileUriHelper.buildFileProviderUri(
            context = this,
            file = File(item.path),
            allowedRoots = container.storageVolumeRepository.allowedRoots(),
            appPrivateDirs = container.storageVolumeRepository.appPrivateDirs(),
        )
        if (uri == null) {
            viewModel.showStatus(StatusMessage.ERROR_NO_APP_TO_OPEN)
            return
        }
        val viewIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val finalIntent = if (forceChooser) {
            Intent.createChooser(viewIntent, getString(R.string.action_open_with))
        } else {
            viewIntent
        }
        if (!startSafely(finalIntent)) {
            viewModel.showStatus(StatusMessage.ERROR_NO_APP_TO_OPEN)
        }
    }

    private fun handleShareFiles(items: List<FileItem>) {
        val allowedRoots = container.storageVolumeRepository.allowedRoots()
        val privateDirs = container.storageVolumeRepository.appPrivateDirs()
        val uris = ArrayList<Uri>(items.size)
        for (item in items) {
            val uri = FileUriHelper.buildFileProviderUri(this, File(item.path), allowedRoots, privateDirs)
            if (uri != null) uris.add(uri)
        }
        if (uris.isEmpty()) {
            viewModel.showStatus(StatusMessage.ERROR_OPERATION_FAILED)
            return
        }

        val shareIntent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = items.first().mimeType
                putExtra(Intent.EXTRA_STREAM, uris.first())
                clipData = ClipData.newRawUri(items.first().name, uris.first())
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = "*/*"
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
                val clip = ClipData.newRawUri(items.first().name, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
        }
        val chooser = Intent.createChooser(shareIntent, getString(R.string.action_share))
        if (!startSafely(chooser)) {
            viewModel.showStatus(StatusMessage.ERROR_NO_APP_TO_OPEN)
        }
    }

    private fun handleInstallApk(item: FileItem) {
        val file = File(item.path)
        if (!file.isFile || !file.canRead() || !item.isApk) {
            viewModel.showStatus(StatusMessage.ERROR_APK_INSTALL_FAILED)
            return
        }
        if (!packageManager.canRequestPackageInstalls()) {
            val settingsIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.fromParts("package", packageName, null),
            )
            startSafely(settingsIntent)
            viewModel.showStatus(StatusMessage.ERROR_APK_INSTALL_PERMISSION)
            return
        }

        val uri = FileUriHelper.buildFileProviderUri(
            context = this,
            file = file,
            allowedRoots = container.storageVolumeRepository.allowedRoots(),
            appPrivateDirs = container.storageVolumeRepository.appPrivateDirs(),
        )
        if (uri == null) {
            viewModel.showStatus(StatusMessage.ERROR_APK_INSTALL_FAILED)
            return
        }
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, MimeClassifier.APK_MIME)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        if (!startSafely(installIntent)) {
            viewModel.showStatus(StatusMessage.ERROR_APK_INSTALL_FAILED)
        }
    }

    private fun handleCompletePickerFiles(items: List<FileItem>, writable: Boolean) {
        if (items.isEmpty()) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val uris = items.map { FileUriHelper.buildDocumentUri(this, it.canonicalPath) }
        var flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION
        if (writable) {
            flags = flags or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        }

        val resultIntent = Intent().apply {
            addFlags(flags)
            if (uris.size == 1) {
                data = uris.first()
            } else {
                val clip = ClipData.newRawUri(items.first().name, uris.first())
                for (i in 1 until uris.size) {
                    clip.addItem(ClipData.Item(uris[i]))
                }
                clipData = clip
            }
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun handleCompletePickerTree(directoryPath: String) {
        val treeUri = FileUriHelper.buildTreeDocumentUri(this, directoryPath)
        val resultIntent = Intent().apply {
            data = treeUri
            addFlags(
                Intent.FLAG_GRANT_READ_URI_PERMISSION or
                    Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
                    Intent.FLAG_GRANT_PREFIX_URI_PERMISSION,
            )
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }

    private fun copyToClipboard(text: String) {
        val manager = getSystemService(ClipboardManager::class.java) ?: return
        manager.setPrimaryClip(ClipData.newPlainText(getString(R.string.properties_sha256), text))
    }

    private fun launchActivityResultSafely(intent: Intent): Boolean {
        return try {
            allFilesAccessLauncher.launch(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

    private fun startSafely(intent: Intent): Boolean {
        return try {
            startActivity(intent)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }
}
