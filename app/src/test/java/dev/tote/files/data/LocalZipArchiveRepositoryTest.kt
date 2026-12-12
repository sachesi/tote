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
import java.util.zip.GZIPOutputStream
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

    @Test
    fun listsAndExtractsTarGzAndGzipArchivesAndBlocksTraversal() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val root = tempFolder.newFolder("tar_storage")
        val repo = LocalZipArchiveRepository(
            allowedRootsProvider = { setOf(root.canonicalPath) },
            appPrivateDirsProvider = { emptySet() },
            ioDispatcher = dispatcher,
        )

        val tgzFile = File(root, "pack.tar.gz")
        GZIPOutputStream(FileOutputStream(tgzFile)).use { gz ->
            writeMinimalTarEntry(gz, "sub/hello.txt", "tar payload".toByteArray())
            gz.write(ByteArray(1024))
        }
        val entries = repo.listEntries(tgzFile.path).getOrThrow()
        assertEquals(listOf("sub/hello.txt"), entries.map { it.entryPath })

        val outDir = File(root, "out").apply { mkdir() }
        assertTrue(repo.extract(tgzFile.path, null, outDir.path) {}.isSuccess)
        assertEquals("tar payload", File(outDir, "sub/hello.txt").readText())

        val gzFile = File(root, "single.log.gz")
        GZIPOutputStream(FileOutputStream(gzFile)).use { gz ->
            gz.write("gzip log line".toByteArray())
        }
        assertEquals(listOf("single.log"), repo.listEntries(gzFile.path).getOrThrow().map { it.entryPath })
        assertTrue(repo.extract(gzFile.path, null, outDir.path) {}.isSuccess)
        assertEquals("gzip log line", File(outDir, "single.log").readText())

        val evilTar = File(root, "evil.tar")
        FileOutputStream(evilTar).use { out ->
            writeMinimalTarEntry(out, "../escape.txt", "bad".toByteArray())
            out.write(ByteArray(1024))
        }
        val blocked = repo.extract(evilTar.path, null, outDir.path) {}
        assertTrue(blocked.isFailure)
        assertEquals(StatusMessage.ERROR_ZIP_UNSAFE, (blocked.exceptionOrNull() as FileOpException).status)
        assertFalse(File(root, "escape.txt").exists())
    }

    private fun writeMinimalTarEntry(out: java.io.OutputStream, name: String, payload: ByteArray) {
        val header = ByteArray(512)
        val nameBytes = name.toByteArray(Charsets.UTF_8)
        System.arraycopy(nameBytes, 0, header, 0, nameBytes.size)
        val sizeOctal = "%011o".format(payload.size).toByteArray(Charsets.US_ASCII)
        System.arraycopy(sizeOctal, 0, header, 124, sizeOctal.size)
        header[156] = '0'.code.toByte()
        for (i in 148 until 156) header[i] = ' '.code.toByte()
        val checksum = header.sumOf { it.toInt() and 0xFF }
        val chkBytes = "%06o\u0000 ".format(checksum).toByteArray(Charsets.US_ASCII)
        System.arraycopy(chkBytes, 0, header, 148, chkBytes.size)
        out.write(header)
        out.write(payload)
        val pad = (512 - (payload.size % 512)) % 512
        if (pad > 0) out.write(ByteArray(pad))
    }
}
