package dev.tote.files.data

import android.database.Cursor
import android.net.Uri
import android.os.Environment
import android.os.ParcelFileDescriptor
import androidx.core.content.FileProvider
import dev.tote.files.domain.PathSecurity
import java.io.File
import java.io.FileNotFoundException

/**
 * Defense-in-depth FileProvider enforcing that served URIs stay inside shared storage
 * and can never resolve into app-private filesDir, cacheDir, or /data directories.
 */
class ToteFileProvider : FileProvider() {

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        enforcePublicStorageUri(uri)
        return super.query(uri, projection, selection, selectionArgs, sortOrder)
    }

    override fun getType(uri: Uri): String? {
        enforcePublicStorageUri(uri)
        return super.getType(uri)
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor? {
        enforcePublicStorageUri(uri)
        return super.openFile(uri, mode)
    }

    private fun enforcePublicStorageUri(uri: Uri) {
        val ctx = context ?: throw SecurityException("Provider context unavailable")
        val segments = uri.pathSegments
        if (segments.size < 2 || segments.any { it == ".." || it == "." || it.contains('\u0000') }) {
            throw SecurityException("Malformed provider URI")
        }

        val rootName = segments.first()
        val relative = segments.drop(1).joinToString("/")
        val baseDir = when (rootName) {
            STORAGE_ROOT_NAME -> File("/storage")
            EXTERNAL_PRIMARY_NAME -> Environment.getExternalStorageDirectory()
            else -> throw SecurityException("Unknown provider root: $rootName")
        }
        val candidate = File(baseDir, relative)
        val canonical = PathSecurity.canonicalize(candidate)
            ?: throw FileNotFoundException("Unable to canonicalize URI target")
        val privateDirs = AndroidStorageVolumeRepository.collectAppPrivateDirs(ctx)
        if (PathSecurity.isAppPrivatePath(canonical, privateDirs, ctx.packageName)) {
            throw SecurityException("Refusing to expose app-private path")
        }
        val roots = AndroidStorageVolumeRepository.discoverStorageVolumes(ctx).map { it.rootPath }
        if (!PathSecurity.isWithinAnyRoot(canonical, roots)) {
            throw SecurityException("URI target is outside authorized storage roots")
        }
    }

    companion object {
        const val AUTHORITY_SUFFIX = ".fileprovider"
        private const val STORAGE_ROOT_NAME = "storage_root"
        private const val EXTERNAL_PRIMARY_NAME = "external_primary"
    }
}
