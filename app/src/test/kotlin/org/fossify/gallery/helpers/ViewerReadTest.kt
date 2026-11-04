package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ViewerReadTest {
    private val stat = FileStat(size = 100L, mtimeMs = 1_000L, ctimeMs = 1_100L, inode = 9L)

    private fun row() = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        bytesDateTakenStatus = BytesDateStatus.FOUND,
        bytesReadSize = stat.size,
        bytesReadMtimeMs = stat.mtimeMs,
        bytesReadCtimeMs = stat.ctimeMs,
        bytesReadInode = stat.inode,
    )

    @Test
    fun needsRead_skippedWhenStatMatchesSnapshot() {
        assertFalse(MetadataReadPolicy.needsRead(row(), stat))
    }

    @Test
    fun needsRead_whenUnread() {
        val unread = row().copy(bytesDateTakenStatus = BytesDateStatus.UNREAD)
        assertTrue(MetadataReadPolicy.needsRead(unread, stat))
    }

    @Test
    fun needsRead_whenMtimeChanged() {
        assertTrue(MetadataReadPolicy.needsRead(row(), stat.copy(mtimeMs = stat.mtimeMs + 1L)))
    }

    @Test
    fun canCommit_requiresUnchangedStat() {
        assertTrue(MetadataReadPolicy.canCommit(stat, stat))
        assertFalse(MetadataReadPolicy.canCommit(stat, stat.copy(size = stat.size + 1L)))
    }
}
