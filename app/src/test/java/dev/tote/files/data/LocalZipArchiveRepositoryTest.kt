package dev.tote.files.data

import dev.tote.files.model.FileOpException
import dev.tote.files.model.StatusMessage
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class LocalZipArchiveRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun compressListAndExtractRoundTripsCleanly() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("zip_storage")
        val repo = LocalZipArchiveRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val folder = File(root, "docs").apply { mkdir() }
        File(folder, "readme.txt").apply { writeText("tote zip payload") }
        val archivePath = File(root, "bundle.zip").path

        val compressed = repo.compress(listOf(folder.path), archivePath) {}
        assertTrue(compressed.isSuccess)

        val entries = repo.listEntries(archivePath).getOrThrow()
        assertEquals(listOf("docs/readme.txt"), entries.map { it.entryPath })

        val outDir = File(root, "out").apply { mkdir() }
        val extracted = repo.extract(archivePath, null, outDir.path) {}
        assertTrue(extracted.isSuccess)
        assertEquals("tote zip payload", File(outDir, "docs/readme.txt").readText())
    }

    @Test
    fun blocksZipSlipDuringBrowseAndExtraction() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("zip_slip")
        val repo = LocalZipArchiveRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val evilZip = File(root, "evil.zip")
        ZipOutputStream(FileOutputStream(evilZip)).use { zos ->
            zos.putNextEntry(ZipEntry("../escaped.txt"))
            zos.write("pwned".toByteArray())
            zos.closeEntry()
        }

        val listResult = repo.listEntries(evilZip.path)
        assertTrue(listResult.isFailure)
        assertEquals(StatusMessage.ERROR_ZIP_UNSAFE, (listResult.exceptionOrNull() as FileOpException).status)

        val outDir = File(root, "target").apply { mkdir() }
        val extractResult = repo.extract(evilZip.path, null, outDir.path) {}
        assertTrue(extractResult.isFailure)
        assertEquals(StatusMessage.ERROR_ZIP_UNSAFE, (extractResult.exceptionOrNull() as FileOpException).status)
        assertFalse(File(root, "escaped.txt").exists())
    }

    @Test
    fun blocksHighRatioZipBombDuringExtraction() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("zip_bomb")
        val repo = LocalZipArchiveRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val bombZip = File(root, "bomb.zip")
        // 2 MiB of zeros compresses to ~2 KB (> 500x ratio, exceeds 100x limit above 1 MiB threshold)
        ZipOutputStream(FileOutputStream(bombZip)).use { zos ->
            zos.putNextEntry(ZipEntry("zeros.bin"))
            val chunk = ByteArray(64 * 1024)
            repeat(32) { zos.write(chunk) }
            zos.closeEntry()
        }

        val outDir = File(root, "out").apply { mkdir() }
        val extractResult = repo.extract(bombZip.path, null, outDir.path) {}
        assertTrue(extractResult.isFailure)
        assertEquals(StatusMessage.ERROR_ZIP_UNSAFE, (extractResult.exceptionOrNull() as FileOpException).status)
        assertFalse(File(outDir, "zeros.bin").exists())
    }
}
