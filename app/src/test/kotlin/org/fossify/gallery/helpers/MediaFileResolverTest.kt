package org.fossify.gallery.helpers

import org.fossify.gallery.helpers.MediaFileResolver.DateTakenSource
import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertEquals
import org.junit.Test

class MediaFileResolverTest {
    private val bytesDate = 1_600_000_000_000L
    private val mediaStoreDate = 1_500_000_000_000L
    private val filenameDate = 1_400_000_000_000L
    private val fsMtime = 1_650_000_000_000L
    private val msModified = 1_660_000_000_000L

    private fun row() = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        bytesDateTaken = bytesDate,
        bytesDateTakenStatus = BytesDateStatus.FOUND,
        msDateTaken = mediaStoreDate,
        filenameDateTaken = filenameDate,
        fsMtimeMs = fsMtime,
        msDateModified = msModified,
    )

    @Test
    fun dateTaken_prefersBytes() {
        val resolved = MediaFileResolver.resolveDateTaken(row(), useFilenameDates = true, lastModified = fsMtime)
        assertEquals(ResolvedExpect(bytesDate, DateTakenSource.BYTES), resolved.toExpect())
    }

    @Test
    fun dateTaken_ignoresBytesUnlessFound() {
        val unread = row().copy(bytesDateTakenStatus = BytesDateStatus.UNREAD)
        val resolved = MediaFileResolver.resolveDateTaken(unread, useFilenameDates = true, lastModified = fsMtime)
        assertEquals(ResolvedExpect(mediaStoreDate, DateTakenSource.MEDIA_STORE), resolved.toExpect())
    }

    @Test
    fun dateTaken_mediaStoreSecondsAreScaled() {
        val seconds = row().copy(bytesDateTakenStatus = BytesDateStatus.NOT_FOUND, msDateTaken = mediaStoreDate / 1000L)
        val resolved = MediaFileResolver.resolveDateTaken(seconds, useFilenameDates = true, lastModified = fsMtime)
        assertEquals(ResolvedExpect(mediaStoreDate, DateTakenSource.MEDIA_STORE), resolved.toExpect())
    }

    @Test
    fun dateTaken_filenameOnlyWhenEnabled() {
        val noMetadata = row().copy(bytesDateTakenStatus = BytesDateStatus.NOT_FOUND, msDateTaken = 0L)
        assertEquals(
            ResolvedExpect(filenameDate, DateTakenSource.FILENAME),
            MediaFileResolver.resolveDateTaken(noMetadata, useFilenameDates = true, lastModified = fsMtime).toExpect()
        )
        assertEquals(
            ResolvedExpect(fsMtime, DateTakenSource.LAST_MODIFIED),
            MediaFileResolver.resolveDateTaken(noMetadata, useFilenameDates = false, lastModified = fsMtime).toExpect()
        )
    }

    @Test
    fun dateTaken_noneWhenNothingPlausible() {
        val empty = row().copy(bytesDateTakenStatus = BytesDateStatus.NOT_FOUND, msDateTaken = 0L, filenameDateTaken = 0L)
        assertEquals(
            ResolvedExpect(0L, DateTakenSource.NONE),
            MediaFileResolver.resolveDateTaken(empty, useFilenameDates = true, lastModified = 5L).toExpect()
        )
    }

    @Test
    fun lastModified_followsSortPreferenceWithFallback() {
        assertEquals(fsMtime, MediaFileResolver.resolveLastModified(row(), preferMediaStore = false))
        assertEquals(msModified, MediaFileResolver.resolveLastModified(row(), preferMediaStore = true))
        assertEquals(fsMtime, MediaFileResolver.resolveLastModified(row().copy(msDateModified = 0L), preferMediaStore = true))
        assertEquals(msModified, MediaFileResolver.resolveLastModified(row().copy(fsMtimeMs = 0L), preferMediaStore = false))
    }

    @Test
    fun size_prefersFilesystem() {
        assertEquals(10L, MediaFileResolver.resolveSize(row().copy(fsSize = 10L, msSize = 20L)))
        assertEquals(20L, MediaFileResolver.resolveSize(row().copy(fsSize = 0L, msSize = 20L)))
    }

    @Test
    fun toMedium_carriesResolvedValues() {
        val medium = MediaFileResolver.toMedium(
            row().copy(fsSize = 10L, xmpRating = 4, msDuration = 2_400L, msId = 7L),
            preferMediaStoreModified = false,
            useFilenameDates = false
        )
        assertEquals(fsMtime, medium.modified)
        assertEquals(bytesDate, medium.taken)
        assertEquals(10L, medium.size)
        assertEquals(4, medium.exifRating)
        assertEquals(2, medium.videoDuration)
        assertEquals(7L, medium.mediaStoreId)
    }

    private data class ResolvedExpect(val millis: Long, val source: DateTakenSource)

    private fun MediaFileResolver.ResolvedDateTaken.toExpect() = ResolvedExpect(millis, source)
}
