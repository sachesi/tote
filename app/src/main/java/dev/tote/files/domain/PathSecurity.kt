package dev.tote.files.domain

import java.io.File
import java.io.IOException
import java.nio.file.Files

object PathSecurity {

    fun canonicalize(file: File): String? {
        return try {
            normalizePath(file.canonicalPath)
        } catch (_: IOException) {
            null
        } catch (_: SecurityException) {
            null
        }
    }

    fun normalizePath(rawPath: String): String {
        if (rawPath.isBlank()) return ""
        val collapsed = rawPath.replace(Regex("/+"), "/")
        return if (collapsed.length > 1 && collapsed.endsWith('/')) {
            collapsed.dropLast(1)
        } else {
            collapsed
        }
    }

    fun isWithinRoot(candidatePath: String, rootPath: String): Boolean {
        val candidate = normalizePath(candidatePath)
        val root = normalizePath(rootPath)
        if (candidate.isEmpty() || root.isEmpty()) return false
        if (root == "/") return candidate.startsWith('/')
        return candidate == root || candidate.startsWith("$root/")
    }

    fun isWithinAnyRoot(candidatePath: String, allowedRoots: Collection<String>): Boolean {
        if (allowedRoots.isEmpty()) return false
        return allowedRoots.any { root -> isWithinRoot(candidatePath, root) }
    }

    @Suppress("SdCardPath")
    fun isAppPrivatePath(
        candidatePath: String,
        appPrivateDirs: Collection<String>,
        packageName: String = "dev.tote.files",
    ): Boolean {
        val candidate = normalizePath(candidatePath)
        if (candidate.isEmpty()) return true
        if (appPrivateDirs.any { dir -> isWithinRoot(candidate, dir) }) {
            return true
        }
        return isWithinRoot(candidate, "/data/data/$packageName") ||
            candidate.matches(Regex("^/data/user/\\d+/${Regex.escape(packageName)}(/.*)?$")) ||
            candidate.matches(Regex("^/data/user_de/\\d+/${Regex.escape(packageName)}(/.*)?$"))
    }

    fun isSelfOrDescendant(sourceCanonicalPath: String, destinationCanonicalPath: String): Boolean {
        return isWithinRoot(destinationCanonicalPath, sourceCanonicalPath)
    }

    fun isSymbolicLink(file: File): Boolean {
        return try {
            Files.isSymbolicLink(file.toPath())
        } catch (_: SecurityException) {
            false
        } catch (_: java.nio.file.InvalidPathException) {
            false
        }
    }

    fun resolveSafeChild(parentDir: File, childName: String): File? {
        val validated = FilenameSanitizer.validateFilename(childName)
        if (validated !is FilenameValidationResult.Valid) return null

        val canonicalParent = canonicalize(parentDir) ?: return null
        val candidate = File(parentDir, validated.name)
        val canonicalCandidate = canonicalize(candidate) ?: return null
        if (!isWithinRoot(canonicalCandidate, canonicalParent) || canonicalCandidate == canonicalParent) {
            return null
        }
        return File(canonicalCandidate)
    }
}
