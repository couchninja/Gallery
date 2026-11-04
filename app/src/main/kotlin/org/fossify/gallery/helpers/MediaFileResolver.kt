package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.fossify.gallery.models.Medium
import kotlin.math.roundToInt

/** Merges the per-source columns of a [MediaFile] row into the values the UI shows. */
object MediaFileResolver {
    enum class DateTakenSource { BYTES, MEDIA_STORE, FILENAME, LAST_MODIFIED, NONE }

    data class ResolvedDateTaken(val millis: Long, val source: DateTakenSource)

    /** Bytes, then MediaStore, then the filename (when [useFilenameDates]), then [lastModified]. */
    fun resolveDateTaken(row: MediaFile, useFilenameDates: Boolean, lastModified: Long): ResolvedDateTaken {
        if (row.bytesDateTakenStatus == BytesDateStatus.FOUND) {
            CaptureTimeReader.normalizeCaptureTimeMillis(row.bytesDateTaken).takeIf { it != 0L }?.let {
                return ResolvedDateTaken(it, DateTakenSource.BYTES)
            }
        }
        CaptureTimeReader.normalizeCaptureTimeMillis(row.msDateTaken).takeIf { it != 0L }?.let {
            return ResolvedDateTaken(it, DateTakenSource.MEDIA_STORE)
        }
        if (useFilenameDates) {
            CaptureTimeReader.normalizeCaptureTimeMillis(row.filenameDateTaken).takeIf { it != 0L }?.let {
                return ResolvedDateTaken(it, DateTakenSource.FILENAME)
            }
        }
        if (CaptureTimeReader.isPlausibleCaptureTimeMillis(lastModified)) {
            return ResolvedDateTaken(lastModified, DateTakenSource.LAST_MODIFIED)
        }
        return ResolvedDateTaken(0L, DateTakenSource.NONE)
    }

    /** MediaStore `DATE_MODIFIED` when sorting by last modified, otherwise the filesystem mtime; each falls back to the other. */
    fun resolveLastModified(row: MediaFile, preferMediaStore: Boolean): Long {
        val fs = row.fsMtimeMs
        val ms = row.msDateModified
        return if (preferMediaStore) {
            ms.takeIf { it > 0L } ?: fs
        } else {
            fs.takeIf { it > 0L } ?: ms
        }
    }

    fun resolveSize(row: MediaFile): Long = row.fsSize.takeIf { it > 0L } ?: row.msSize

    fun resolveVideoDurationMillis(row: MediaFile): Long = row.bytesVideoDuration.takeIf { it > 0L } ?: row.msDuration

    fun toMedium(row: MediaFile, preferMediaStoreModified: Boolean, useFilenameDates: Boolean): Medium {
        val lastModified = resolveLastModified(row, preferMediaStoreModified)
        return Medium(
            id = row.id,
            name = row.filename,
            path = row.fullPath,
            parentPath = row.parentPath,
            modified = lastModified,
            taken = resolveDateTaken(row, useFilenameDates, lastModified).millis,
            size = resolveSize(row),
            type = row.type,
            videoDuration = (resolveVideoDurationMillis(row) / 1000.0).roundToInt(),
            deletedTS = row.deletedTs,
            mediaStoreId = row.msId,
        ).apply {
            exifRating = row.xmpRating
        }
    }
}
