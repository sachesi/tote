package dev.tote.files.data

import dev.tote.files.model.ConflictChoice
import dev.tote.files.model.ConflictResolution
import dev.tote.files.model.FileOpException
import dev.tote.files.model.StatusMessage
import kotlinx.coroutines.flow.last
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.file.Files

class LocalFileOperationsRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun deleteDoesNotFollowSymlinkTargets() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("storage")
        val repo = LocalFileOperationsRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val victimDir = File(root, "important").apply { mkdir() }
        val victimFile = File(victimDir, "keep.txt").apply { writeText("preserve") }
        val folderWithLink = File(root, "work").apply { mkdir() }
        val symlink = File(folderWithLink, "link_to_important")
        Files.createSymbolicLink(symlink.toPath(), victimDir.toPath())

        val result = repo.delete(listOf(folderWithLink.path)) {}
        assertTrue(result.isSuccess)
        assertFalse(folderWithLink.exists())
        assertTrue("Target directory must remain untouched", victimDir.exists())
        assertTrue("Target file must remain untouched", victimFile.exists())
    }

    @Test
    fun copyHandlesConflictsAndBlocksSelfDestination() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("storage_copy")
        val repo = LocalFileOperationsRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val srcDir = File(root, "src").apply { mkdir() }
        val dstDir = File(root, "dst").apply { mkdir() }
        val srcFile = File(srcDir, "doc.txt").apply { writeText("new-content") }
        File(dstDir, "doc.txt").apply { writeText("old-content") }

        val keepBoth = repo.copyOrMove(
            sources = listOf(srcFile.path),
            destinationDir = dstDir.path,
            move = false,
            onConflict = { ConflictChoice(ConflictResolution.KEEP_BOTH) },
            onProgress = {},
        )
        assertTrue(keepBoth.isSuccess)
        assertEquals("old-content", File(dstDir, "doc.txt").readText())
        assertEquals("new-content", File(dstDir, "doc (1).txt").readText())

        val nested = File(srcDir, "child").apply { mkdir() }
        val selfMove = repo.copyOrMove(
            sources = listOf(srcDir.path),
            destinationDir = nested.path,
            move = true,
            onConflict = { ConflictChoice(ConflictResolution.SKIP) },
            onProgress = {},
        )
        assertTrue(selfMove.isFailure)
        val err = selfMove.exceptionOrNull() as FileOpException
        assertEquals(StatusMessage.ERROR_SELF_DESTINATION, err.status)
    }

    @Test
    fun computesStreamingSha256AndRecursiveSearch() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("storage_hash")
        val repo = LocalFileOperationsRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val sub = File(root, "sub").apply { mkdir() }
        val sample = File(sub, "hello.txt").apply { writeText("abc") }
        File(sub, ".hidden_hello.txt").apply { writeText("secret") }

        // Known SHA-256 of "abc"
        val hash = repo.computeSha256(sample.path).getOrThrow()
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", hash)

        val visibleSearch = repo.searchRecursive(root.path, "hello", showHidden = false).last()
        assertEquals(listOf("hello.txt"), visibleSearch.map { it.name })

        val hiddenSearch = repo.searchRecursive(root.path, "hello", showHidden = true).last()
        assertEquals(setOf("hello.txt", ".hidden_hello.txt"), hiddenSearch.map { it.name }.toSet())
    }

    @Test
    fun createEmptyFileRespectsAllowExistingFlag() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("storage_create")
        val repo = LocalFileOperationsRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val created = repo.createEmptyFile(root.path, "draft.txt", allowExisting = false)
        assertTrue(created.isSuccess)
        assertTrue(File(root, "draft.txt").isFile)

        val duplicate = repo.createEmptyFile(root.path, "draft.txt", allowExisting = false)
        assertTrue(duplicate.isFailure)
        val err = duplicate.exceptionOrNull() as FileOpException
        assertEquals(StatusMessage.ERROR_ALREADY_EXISTS, err.status)

        val allowedExisting = repo.createEmptyFile(root.path, "draft.txt", allowExisting = true)
        assertTrue(allowedExisting.isSuccess)
    }

    @Test
    fun readAndWriteTextFileEnforcesSizeLimit() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("storage_text")
        val repo = LocalFileOperationsRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val note = File(root, "note.txt").apply { writeText("hello") }
        assertEquals("hello", repo.readTextFile(note.path).getOrThrow())
        assertTrue(repo.writeTextFile(note.path, "updated").isSuccess)
        assertEquals("updated", note.readText())

        val tooBig = repo.readTextFile(note.path, maxBytes = 3L)
        assertTrue(tooBig.isFailure)
        assertEquals(StatusMessage.ERROR_FILE_TOO_LARGE, (tooBig.exceptionOrNull() as FileOpException).status)
    }
}
