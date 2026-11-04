package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RecycleBinPathTest {
    private val bin = "/data/user/0/org.fossify.gallery/files"
    private val original = "/storage/emulated/0/DCIM/a.jpg"
    private val binPath = "$bin$original"
    private val stat = FileStat(size = 10L, mtimeMs = 1_000L, ctimeMs = 2_000L, inode = 3L)

    @Test
    fun originalPath_comesFromBinPath() {
        assertEquals(original, RecycleBinPaths.originalPathFor(binPath, bin))
        assertNull(RecycleBinPaths.originalPathFor(original, bin))
        assertEquals(binPath, RecycleBinPaths.binPathFor(original, bin))
    }

    @Test
    fun unknownBinFile_getsRowWithFreshCountdown() {
        val row = RecycleBinPaths.rowForUnknownBinFile(binPath, bin, TYPE_IMAGES, now = 5_000L)!!
        assertEquals(binPath, row.fullPath)
        assertEquals(original, row.originalPath)
        assertEquals(5_000L, row.deletedTs)
        assertEquals("$bin/storage/emulated/0/DCIM", row.parentPath)
    }

    @Test
    fun moveToBinAndBack_keepsBytesAndClearsMediaStore() {
        val row = MediaFile(
            fullPath = original,
            filename = "a.jpg",
            parentPath = "/storage/emulated/0/DCIM",
            type = TYPE_IMAGES,
            msId = 42L,
            msState = PresenceState.PRESENT,
            xmpRating = 4,
            bytesDateTaken = 1_600_000_000_000L,
            bytesDateTakenStatus = BytesDateStatus.FOUND,
            metadataDirty = false,
        ).also {
            it.applyFsStat(stat)
            it.applyBytesReadStat(stat)
        }

        val binStat = stat.copy(inode = 99L, ctimeMs = 9_000L)
        val binned = RecycleBinPaths.toBinRow(row, binPath, deletedTs = 7_000L, stat = binStat)
        assertEquals(binPath, binned.fullPath)
        assertEquals(original, binned.originalPath)
        assertEquals(7_000L, binned.deletedTs)
        assertEquals(0L, binned.msId)
        assertEquals(PresenceState.UNKNOWN, binned.msState)
        assertEquals(4, binned.xmpRating)
        assertEquals(binStat, binned.fsStat())
        assertTrue(ChangeDetection.matchesBytesRead(binned, binStat))
        assertFalse(binned.metadataDirty)

        val restoredStat = stat.copy(inode = 100L)
        val restored = RecycleBinPaths.toRestoredRow(binned, original, restoredStat)
        assertEquals(original, restored.fullPath)
        assertEquals("", restored.originalPath)
        assertEquals(0L, restored.deletedTs)
        assertEquals(restoredStat, restored.fsStat())
        assertTrue(ChangeDetection.matchesBytesRead(restored, restoredStat))
    }

    @Test
    fun dirtyRow_staysDirtyWhenBinned() {
        val dirty = MediaFile(fullPath = original, filename = "a.jpg", parentPath = "/storage/emulated/0/DCIM", type = TYPE_IMAGES)
        val binned = RecycleBinPaths.toBinRow(dirty, binPath, deletedTs = 1L, stat = stat)
        assertTrue(binned.metadataDirty)
        assertFalse(ChangeDetection.matchesBytesRead(binned, stat))
    }
}
