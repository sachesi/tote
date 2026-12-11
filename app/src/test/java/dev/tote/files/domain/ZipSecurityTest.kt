package dev.tote.files.domain

import dev.tote.files.model.ZipEntryItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class ZipSecurityTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun rejectsZipSlipAndMalformedEntryNames() {
        val malicious = listOf(
            "",
            "../evil.txt",
            "a/../../evil.txt",
            "/etc/passwd",
            "\\windows\\system32\\cmd.exe",
            "C:evil.txt",
            "C:/evil.txt",
            "dir/./file.txt",
            "dir/name\u202E.txt",
            "a".repeat(ZipSecurity.MAX_PATH_LENGTH + 1),
        )
        val destDir = tempFolder.newFolder("extract")
        for (entry in malicious) {
            assertNull("Expected null for $entry", ZipSecurity.validateEntryName(entry))
            assertNull("Expected blocked target for $entry", ZipSecurity.resolveExtractionTarget(destDir, entry))
        }
    }

    @Test
    fun acceptsSafeNestedEntryPaths() {
        val destDir = tempFolder.newFolder("extract_ok")
        assertEquals("docs/readme.txt", ZipSecurity.validateEntryName("docs/readme.txt"))
        assertEquals("docs/sub", ZipSecurity.validateEntryName("docs/sub/"))

        val target = ZipSecurity.resolveExtractionTarget(destDir, "docs/readme.txt")
        assertNotNull(target)
        assertTrue(PathSecurity.isWithinRoot(target!!.path, destDir.canonicalPath))
    }

    @Test
    fun detectsZipBombLimits() {
        assertNull(
            ZipSecurity.checkBombLimits(
                entryCount = 10,
                totalUncompressedBytes = 512 * 1024L,
                compressedBytes = 1024L,
                uncompressedBytes = 512 * 1024L,
            ),
        )
        assertEquals(
            ZipLimitViolation.TOO_MANY_ENTRIES,
            ZipSecurity.checkBombLimits(
                entryCount = ZipSecurity.MAX_ENTRIES + 1,
                totalUncompressedBytes = 100L,
                compressedBytes = 50L,
                uncompressedBytes = 100L,
            ),
        )
        assertEquals(
            ZipLimitViolation.TOTAL_SIZE_EXCEEDED,
            ZipSecurity.checkBombLimits(
                entryCount = 1,
                totalUncompressedBytes = ZipSecurity.MAX_UNCOMPRESSED_BYTES + 1,
                compressedBytes = 100_000_000L,
                uncompressedBytes = 100_000_000L,
            ),
        )
        assertEquals(
            ZipLimitViolation.COMPRESSION_RATIO_EXCEEDED,
            ZipSecurity.checkBombLimits(
                entryCount = 1,
                totalUncompressedBytes = 50L * 1024L * 1024L,
                compressedBytes = 1000L,
                uncompressedBytes = 50L * 1024L * 1024L,
            ),
        )
    }

    @Test
    fun listsVirtualDirectoriesWithSynthesizedFolders() {
        val entries = listOf(
            ZipEntryItem("docs/a.txt", "a.txt", false, 10, 20, 100L),
            ZipEntryItem("docs/nested/b.txt", "b.txt", false, 10, 20, 100L),
            ZipEntryItem("readme.md", "readme.md", false, 5, 10, 200L),
        )

        val rootItems = ZipSecurity.listVirtualDirectory(entries, "")
        assertEquals(listOf("docs", "readme.md"), rootItems.map { it.name })
        assertTrue(rootItems.first().isDirectory)

        val docsItems = ZipSecurity.listVirtualDirectory(entries, "docs")
        assertEquals(listOf("nested", "a.txt"), docsItems.map { it.name })
        assertTrue(docsItems.first().isDirectory)
    }
}
