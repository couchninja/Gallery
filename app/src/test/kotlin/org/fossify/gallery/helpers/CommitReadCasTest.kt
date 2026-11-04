package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Compare-and-set rules used when clearing [MediaFile.metadataDirty] after a byte read. */
class CommitReadCasTest {
    private val snapshot = FileStat(size = 500L, mtimeMs = 2_000L, ctimeMs = 2_100L, inode = 42L)

    private fun rowWithSnapshot() = MediaFile(
        fullPath = "/storage/emulated/0/P/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/P",
        type = TYPE_IMAGES,
        bytesReadSize = snapshot.size,
        bytesReadMtimeMs = snapshot.mtimeMs,
        bytesReadCtimeMs = snapshot.ctimeMs,
        bytesReadInode = snapshot.inode,
        metadataDirty = true,
    )

    @Test
    fun matchesBytesRead_whenSnapshotEqualsCurrentStat() {
        assertTrue(ChangeDetection.matchesBytesRead(rowWithSnapshot(), snapshot))
    }

    @Test
    fun matchesBytesRead_falseWhenAnyFieldDiffers() {
        assertFalse(ChangeDetection.matchesBytesRead(rowWithSnapshot(), snapshot.copy(inode = 43L)))
        assertFalse(ChangeDetection.matchesBytesRead(rowWithSnapshot(), snapshot.copy(ctimeMs = snapshot.ctimeMs + 1L)))
    }

    @Test
    fun commitBlockedWhenFileChangedDuringRead() {
        assertFalse(MetadataReadPolicy.canCommit(snapshot, snapshot.copy(mtimeMs = snapshot.mtimeMs + 1L)))
    }
}
