package dev.tote.files.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ByteSizeFormatterTest {

    @Test
    fun formatsBytesAcrossUnits() {
        assertEquals("0 B", ByteSizeFormatter.formatBytes(-10))
        assertEquals("512 B", ByteSizeFormatter.formatBytes(512))
        assertEquals("1.0 KB", ByteSizeFormatter.formatBytes(1024))
        assertEquals("2.5 MB", ByteSizeFormatter.formatBytes((2.5 * 1024 * 1024).toLong()))
        assertEquals("120 GB", ByteSizeFormatter.formatBytes(120L * 1024 * 1024 * 1024))
    }

    @Test
    fun buildsBreadcrumbsForFilesystemAndVirtualZip() {
        val crumbs = ByteSizeFormatter.buildBreadcrumbs(
            currentPath = "/storage/emulated/0/Download/Archive",
            rootPath = "/storage/emulated/0",
            rootLabel = "Internal Storage",
            activeZipPath = "/storage/emulated/0/Download/Archive/bundle.zip",
            zipVirtualDir = "docs/v1",
        )
        assertEquals(
            listOf("Internal Storage", "Download", "Archive", "bundle.zip", "docs", "v1"),
            crumbs.map { it.label },
        )
        assertTrue(crumbs[0].isRoot)
        assertTrue(crumbs[3].isVirtualZip)
        assertEquals("", crumbs[3].path)
        assertEquals("docs/v1", crumbs[5].path)
    }
}
