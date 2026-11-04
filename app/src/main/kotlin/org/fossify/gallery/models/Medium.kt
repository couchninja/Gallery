package org.fossify.gallery.models

import android.content.Context
import com.bumptech.glide.signature.ObjectKey
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.FileDirItem
import org.fossify.gallery.helpers.*
import java.io.File
import java.io.Serializable
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** Grid / viewer model merged from a [MediaFile] row by [org.fossify.gallery.helpers.MediaFileResolver]. */
data class Medium(
    var id: Long?,
    var name: String,
    var path: String,
    var parentPath: String,
    var modified: Long,
    var taken: Long,
    var size: Long,
    var type: Int,
    var videoDuration: Int,
    var deletedTS: Long,
    var mediaStoreId: Long,
) : Serializable, ThumbnailItem() {

    var gridPosition: Int = 0

    var exifRating: Int = 0

    constructor() : this(null, "", "", "", 0L, 0L, 0L, 0, 0, 0L, 0L)

    companion object {
        private const val serialVersionUID = -6553149366975655L
        private const val DAY_MILLIS = 86_400_000L

        // java.util.GregorianCalendar uses Julian dates before 1582-10-15.
        private const val GREGORIAN_CUTOVER_MILLIS = -12_219_292_800_000L
    }

    fun isWebP() = name.isWebP()

    fun isGIF() = type == TYPE_GIFS

    fun isImage() = type == TYPE_IMAGES

    fun isVideo() = type == TYPE_VIDEOS

    fun isRaw() = type == TYPE_RAWS

    fun isSVG() = type == TYPE_SVGS

    fun isPortrait() = type == TYPE_PORTRAITS

    fun isApng() = name.isApng()

    fun isAvif() = name.endsWith(".avif", true) // switch to commons extension.

    fun isHidden() = name.startsWith('.')

    fun isHeic() = name.lowercase(Locale.getDefault()).endsWith(".heic") || name.lowercase(Locale.getDefault()).endsWith(".heif")

    fun getBubbleText(sorting: Int, context: Context, dateFormat: String, timeFormat: String) = when {
        sorting and SORT_BY_NAME != 0 -> name
        sorting and SORT_BY_PATH != 0 -> path
        sorting and SORT_BY_SIZE != 0 -> size.formatSize()
        sorting and SORT_BY_DATE_MODIFIED != 0 -> modified.formatDate(context, dateFormat, timeFormat)
        sorting and SORT_BY_RANDOM != 0 -> name
        else -> resolvedCaptureTimeMillis().formatDate(context)
    }

    fun resolvedCaptureTimeMillis(): Long = CaptureTimeReader.resolveCaptureTimeMillis(taken, modified)

    private fun captureTimeForGrouping(): Long {
        return resolvedCaptureTimeMillis().takeIf { CaptureTimeReader.isPlausibleCaptureTimeMillis(it) }
            ?: modified.takeIf { CaptureTimeReader.isPlausibleCaptureTimeMillis(it) }
            ?: 0L
    }

    private fun groupingKeyForCaptureTime(monthly: Boolean): String {
        val captureTime = captureTimeForGrouping()
        return if (captureTime != 0L) {
            getDayStartTS(captureTime, monthly)
        } else {
            ""
        }
    }

    fun getGroupingKey(groupBy: Int): String {
        return when {
            groupBy and GROUP_BY_LAST_MODIFIED_DAILY != 0 -> getDayStartTS(modified, false)
            groupBy and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 -> getDayStartTS(modified, true)
            groupBy and GROUP_BY_DATE_TAKEN_DAILY != 0 -> groupingKeyForCaptureTime(false)
            groupBy and GROUP_BY_DATE_TAKEN_MONTHLY != 0 -> groupingKeyForCaptureTime(true)
            groupBy and GROUP_BY_FILE_TYPE != 0 -> type.toString()
            groupBy and GROUP_BY_EXTENSION != 0 -> name.getFilenameExtension().lowercase(Locale.getDefault())
            groupBy and GROUP_BY_FOLDER != 0 -> parentPath
            else -> ""
        }
    }

    fun getIsInRecycleBin() = deletedTS != 0L

    private fun getDayStartTS(ts: Long, resetDays: Boolean): String {
        if (ts == 0L) {
            return "0"
        }

        if (!resetDays && ts >= GREGORIAN_CUTOVER_MILLIS) {
            return (Math.floorDiv(ts, DAY_MILLIS) * DAY_MILLIS).toString()
        }

        val calendar = Calendar.getInstance(TimeZone.getTimeZone("UTC"), Locale.ENGLISH).apply {
            timeInMillis = ts
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            if (resetDays) {
                set(Calendar.DAY_OF_MONTH, 1)
            }
        }

        return calendar.timeInMillis.toString()
    }

    fun getSignature(): String {
        val lastModified = if (modified > 1) {
            modified
        } else {
            File(path).lastModified()
        }

        return "$path-$lastModified-$size"
    }

    fun getKey() = ObjectKey(getSignature())

    fun toFileDirItem() = FileDirItem(path, name, false, 0, size, modified, mediaStoreId)
}
