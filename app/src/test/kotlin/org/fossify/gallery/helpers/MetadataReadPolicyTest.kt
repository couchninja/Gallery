package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MetadataReadPolicyTest {
    private val stat = FileStat(size = 1_000L, mtimeMs = 1_600_000_000_123L, ctimeMs = 1_600_000_000_456L, inode = 77L)

    private fun row(status: Int = BytesDateStatus.FOUND) = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        bytesDateTakenStatus = status,
    ).also { it.applyBytesReadStat(stat) }

    @Test
    fun jpeg_readsXmpAndExifDate() {
        assertEquals(MetadataReadPolicy.Plan(xmp = true, exifDate = true, video = false), MetadataReadPolicy.planFor("/a/B.JPEG", TYPE_IMAGES))
    }

    @Test
    fun otherImages_readExifDateOnly() {
        assertEquals(MetadataReadPolicy.Plan(xmp = false, exifDate = true, video = false), MetadataReadPolicy.planFor("/a/b.heic", TYPE_IMAGES))
        assertEquals(MetadataReadPolicy.Plan(xmp = false, exifDate = true, video = false), MetadataReadPolicy.planFor("/a/b.dng", TYPE_RAWS))
    }

    @Test
    fun videos_readThroughRetriever() {
        assertEquals(MetadataReadPolicy.Plan(xmp = false, exifDate = false, video = true), MetadataReadPolicy.planFor("/a/b.mp4", TYPE_VIDEOS))
    }

    @Test
    fun gifsAndSvgs_readNothing() {
        assertTrue(MetadataReadPolicy.planFor("/a/b.gif", TYPE_GIFS).readsNothing)
        assertTrue(MetadataReadPolicy.planFor("/a/b.svg", TYPE_SVGS).readsNothing)
    }

    @Test
    fun priority_jpegsThenImagesThenVideos() {
        val order = listOf("/a/v.mp4" to TYPE_VIDEOS, "/a/p.png" to TYPE_IMAGES, "/a/j.jpg" to TYPE_IMAGES)
            .sortedBy { MetadataReadPolicy.priority(it.first, it.second) }
            .map { it.first }
        assertEquals(listOf("/a/j.jpg", "/a/p.png", "/a/v.mp4"), order)
    }

    @Test
    fun pendingRows_areSkipped() {
        assertTrue(MetadataReadPolicy.shouldSkip(row().apply { msIsPending = true }))
        assertFalse(MetadataReadPolicy.shouldSkip(row()))
    }

    @Test
    fun unchangedSinceLastRead_needsNoRead() {
        assertFalse(MetadataReadPolicy.needsRead(row(), stat))
    }

    @Test
    fun unreadOrChanged_needsRead() {
        assertTrue(MetadataReadPolicy.needsRead(row(BytesDateStatus.UNREAD), stat))
        assertTrue(MetadataReadPolicy.needsRead(row(), stat.copy(ctimeMs = stat.ctimeMs + 1)))
        assertTrue(MetadataReadPolicy.needsRead(row(), stat.copy(inode = 78L)))
    }

    @Test
    fun commit_onlyWhenFileUnchangedDuringRead() {
        assertTrue(MetadataReadPolicy.canCommit(stat, stat.copy()))
        assertFalse(MetadataReadPolicy.canCommit(stat, stat.copy(mtimeMs = stat.mtimeMs + 1)))
        assertFalse(MetadataReadPolicy.canCommit(stat, null))
    }
}
