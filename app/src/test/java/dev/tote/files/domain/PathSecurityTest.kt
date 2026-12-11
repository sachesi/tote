package dev.tote.files.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class PathSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun enforcesStrictRootContainmentWithoutPrefixSpoofing() {
        assertTrue(PathSecurity.isWithinRoot("/storage/emulated/0", "/storage/emulated/0"))
        assertTrue(PathSecurity.isWithinRoot("/storage/emulated/0/Download", "/storage/emulated/0"))
        assertFalse(PathSecurity.isWithinRoot("/storage/emulated/02/secret", "/storage/emulated/0"))
        assertFalse(PathSecurity.isWithinRoot("/storage/emulated", "/storage/emulated/0"))
        assertFalse(PathSecurity.isWithinRoot("", "/storage/emulated/0"))
    }

    @Test
    fun detectsAppPrivatePaths() {
        val privateDirs = listOf("/data/user/0/dev.tote.files/files", "/data/user/0/dev.tote.files/cache")
        assertTrue(PathSecurity.isAppPrivatePath("/data/user/0/dev.tote.files/cache/thumb.png", privateDirs))
        assertTrue(PathSecurity.isAppPrivatePath("/data/data/dev.tote.files/files/prefs.json", emptyList()))
        assertTrue(PathSecurity.isAppPrivatePath("/data/user/10/dev.tote.files/files/x", emptyList()))
        assertTrue(PathSecurity.isAppPrivatePath("/data/user_de/0/dev.tote.files", emptyList()))
        assertFalse(PathSecurity.isAppPrivatePath("/storage/emulated/0/Documents/a.txt", privateDirs))
    }

    @Test
    fun detectsSelfOrDescendantDestination() {
        assertTrue(PathSecurity.isSelfOrDescendant("/storage/emulated/0/A", "/storage/emulated/0/A"))
        assertTrue(PathSecurity.isSelfOrDescendant("/storage/emulated/0/A", "/storage/emulated/0/A/sub"))
        assertFalse(PathSecurity.isSelfOrDescendant("/storage/emulated/0/A", "/storage/emulated/0/AB"))
    }

    @Test
    fun resolveSafeChildBlocksTraversalAndAcceptsValidChild() {
        val root = tempFolder.newFolder("sandbox")
        assertNull(PathSecurity.resolveSafeChild(root, "../escape"))
        assertNull(PathSecurity.resolveSafeChild(root, "sub/file.txt"))
        assertNull(PathSecurity.resolveSafeChild(root, ".."))

        val resolved = PathSecurity.resolveSafeChild(root, "safe.txt")
        assertNotNull(resolved)
        assertTrue(PathSecurity.isWithinRoot(resolved!!.path, root.canonicalPath))
    }

    @Test
    fun detectsSymbolicLinks() {
        val root = tempFolder.newFolder("links")
        val target = File(root, "target.txt").apply { writeText("hello") }
        val link = File(root, "alias.txt")
        Files.createSymbolicLink(link.toPath(), target.toPath())

        assertTrue(PathSecurity.isSymbolicLink(link))
        assertFalse(PathSecurity.isSymbolicLink(target))
    }

    @Test
    fun preservesTrailingSpacesInExistingDirectoryNames() {
        val pathWithSpace = "/storage/emulated/0/Download/Show Name "
        assertEquals(pathWithSpace, PathSecurity.normalizePath(pathWithSpace))
        assertEquals(pathWithSpace, PathSecurity.normalizePath("$pathWithSpace/"))
        assertTrue(PathSecurity.isWithinRoot(pathWithSpace, "/storage/emulated/0"))
    }
}
