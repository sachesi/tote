package dev.tote.files.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.FileProvider
import dev.tote.files.domain.PathSecurity
import java.io.File

object FileUriHelper {

    fun fileProviderAuthority(context: Context): String =
        "${context.packageName}${ToteFileProvider.AUTHORITY_SUFFIX}"

    fun documentsAuthority(context: Context): String =
        "${context.packageName}${ToteDocumentsProvider.AUTHORITY_SUFFIX}"

    fun buildFileProviderUri(
        context: Context,
        file: File,
        allowedRoots: Set<String>,
        appPrivateDirs: Set<String>,
    ): Uri? {
        if (!file.exists() || file.isDirectory) return null
        val canonical = PathSecurity.canonicalize(file) ?: return null
        if (PathSecurity.isAppPrivatePath(canonical, appPrivateDirs, context.packageName)) {
            return null
        }
        if (allowedRoots.isNotEmpty() && !PathSecurity.isWithinAnyRoot(canonical, allowedRoots)) {
            return null
        }
        return runCatching {
            FileProvider.getUriForFile(context, fileProviderAuthority(context), File(canonical))
        }.getOrNull()
    }

    fun buildDocumentUri(context: Context, canonicalPath: String): Uri {
        return DocumentsContract.buildDocumentUri(
            documentsAuthority(context),
            PathSecurity.normalizePath(canonicalPath),
        )
    }

    fun buildTreeDocumentUri(context: Context, canonicalPath: String): Uri {
        return DocumentsContract.buildTreeDocumentUri(
            documentsAuthority(context),
            PathSecurity.normalizePath(canonicalPath),
        )
    }
}
