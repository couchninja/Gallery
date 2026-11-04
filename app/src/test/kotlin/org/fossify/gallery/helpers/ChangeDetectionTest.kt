package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ChangeDetectionTest {
    private val stat = FileStat(size = 1_000L, mtimeMs = 1_600_000_000_123L, ctimeMs = 1_600_000_000_456L, inode = 77L)

    private fun row() = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        msId = 5L,
        msSize = 1_000L,
        msDateModified = 1_600_000_000_000L,
        msGenerationModified = 10L,
    ).also { it.applyFsStat(stat) }

    private fun record(
        id: Long = 5L,
        size: Long = 1_000L,
        modified: Long = 1_600_000_000_000L,
        generation: Long = 10L,
    ) = MediaStoreRecord(id, "/storage/emulated/0/DCIM/a.jpg", size, modified, 0L, 0L, generation, false, false)

    @Test
    fun identicalStat_isUnchanged() {
        assertFalse(ChangeDetection.fsChanged(row(), stat))
    }

    @Test
    fun anyStatField_marksChanged() {
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(size = 1_001L)))
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(mtimeMs = stat.mtimeMs + 1L)))
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(inode = 78L)))
    }

    @Test
    fun restoredMtimeWithNewCtime_isChanged() {
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(ctimeMs = stat.ctimeMs + 5_000L)))
    }

    @Test
    fun tempFileReplace_givesNewInode() {
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(inode = 1234L, ctimeMs = stat.ctimeMs + 1L)))
    }

    @Test
    fun subSecondMtime_isCompared() {
        assertTrue(ChangeDetection.fsChanged(row(), stat.copy(mtimeMs = 1_600_000_000_124L)))
    }

    @Test
    fun mediaStore_comparesIdSizeModifiedAndGeneration() {
        assertFalse(ChangeDetection.mediaStoreChanged(row(), record()))
        assertTrue(ChangeDetection.mediaStoreChanged(row(), record(id = 6L)))
        assertTrue(ChangeDetection.mediaStoreChanged(row(), record(size = 2L)))
        assertTrue(ChangeDetection.mediaStoreChanged(row(), record(modified = 1_600_000_001_000L)))
        assertTrue(ChangeDetection.mediaStoreChanged(row(), record(generation = 11L)))
        assertFalse(ChangeDetection.mediaStoreChanged(row(), record(generation = 9L)))
    }

    @Test
    fun mediaStoreLag_onlyOnSizeOrWholeSecondMtime() {
        val synced = row().copy(fsState = PresenceState.PRESENT, msState = PresenceState.PRESENT)
        assertFalse(ChangeDetection.mediaStoreLagsFilesystem(synced))
        assertTrue(ChangeDetection.mediaStoreLagsFilesystem(synced.copy(msSize = 1L)))
        assertTrue(ChangeDetection.mediaStoreLagsFilesystem(synced.copy(fsMtimeMs = 1_600_000_005_000L)))
        assertFalse(ChangeDetection.mediaStoreLagsFilesystem(synced.copy(fsInode = 1L, fsCtimeMs = 1L)))
    }
}
