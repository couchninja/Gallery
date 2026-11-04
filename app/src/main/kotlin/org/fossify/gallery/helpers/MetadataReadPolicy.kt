package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile

/** What [MetadataReader] reads from a file's bytes, and when a read may be committed. */
object MetadataReadPolicy {
    data class Plan(val xmp: Boolean, val exifDate: Boolean, val video: Boolean) {
        val readsNothing get() = !xmp && !exifDate && !video
    }

    /** Dirty rows are read in this order: JPEGs, other images, then videos, which are slowest. */
    const val PRIORITY_JPEG = 0
    const val PRIORITY_IMAGE = 1
    const val PRIORITY_VIDEO = 2

    fun planFor(path: String, type: Int): Plan = when {
        type == TYPE_VIDEOS -> Plan(xmp = false, exifDate = false, video = true)
        isJpeg(path) -> Plan(xmp = true, exifDate = true, video = false)
        type == TYPE_GIFS || type == TYPE_SVGS -> Plan(xmp = false, exifDate = false, video = false)
        else -> Plan(xmp = false, exifDate = true, video = false)
    }

    fun priority(path: String, type: Int): Int = when {
        type == TYPE_VIDEOS -> PRIORITY_VIDEO
        isJpeg(path) -> PRIORITY_JPEG
        else -> PRIORITY_IMAGE
    }

    /** Pending files are still being written by another app. */
    fun shouldSkip(row: MediaFile): Boolean = row.msIsPending

    /** False when the file is unchanged since the last committed read, so the stored values are still current. */
    fun needsRead(row: MediaFile, current: FileStat): Boolean =
        row.bytesDateTakenStatus == BytesDateStatus.UNREAD || !ChangeDetection.matchesBytesRead(row, current)

    /** A read is committed only when the file didn't change while its bytes were being read. */
    fun canCommit(before: FileStat, after: FileStat?): Boolean = before == after

    private fun isJpeg(path: String): Boolean {
        val lower = path.lowercase()
        return lower.endsWith(".jpg") || lower.endsWith(".jpeg")
    }
}
