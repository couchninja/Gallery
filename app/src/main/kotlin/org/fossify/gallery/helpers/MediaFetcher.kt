package org.fossify.gallery.helpers

import android.content.Context
import android.text.format.DateFormat
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.gallery.R
import org.fossify.gallery.extensions.*
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection
import java.util.Calendar
import java.util.Locale

data class MetadataCache(
    val dateTakens: HashMap<String, Long>,
    val exifRatings: HashMap<String, Int>
)

class MediaFetcher(val context: Context) {
    var shouldStop = false


    /** Ratings and capture dates from indexed [org.fossify.gallery.models.MediaFile] rows only. */
    fun getFolderMetadataCache(folder: String, includeDates: Boolean = true): MetadataCache =
        mergeMetadataEntries(loadMetadataEntries(folder), includeDates)

    fun getAllMetadataCache(includeDates: Boolean = true): MetadataCache =
        mergeMetadataEntries(loadMetadataEntries(null), includeDates)

    fun getFolderExifRatings(folder: String): HashMap<String, Int> = getFolderMetadataCache(folder, includeDates = false).exifRatings

    fun getExifRatings(): HashMap<String, Int> = getAllMetadataCache(includeDates = false).exifRatings

    /** A null [folder] loads every row. */
    private fun loadMetadataEntries(folder: String?) = try {
        if (context.mediaFilesDB.countActive() > 0) {
            val rows = if (folder == null) {
                context.mediaFilesDB.getActiveListRows()
            } else {
                context.mediaFilesDB.getActiveInFolderListRows(folder)
            }
            rows.map { row ->
                org.fossify.gallery.models.MediaMetadata(
                    id = row.id?.toInt(),
                    fullPath = row.fullPath,
                    filename = row.filename,
                    parentPath = row.parentPath,
                    lastModified = row.fsMtimeMs,
                    dateTaken = if (row.bytesDateTakenStatus == BytesDateStatus.FOUND) row.bytesDateTaken else 0L,
                    dateTakenSource = 0,
                    lastFixed = 0,
                    rating = row.xmpRating,
                    tags = "",
                )
            }
        } else {
            emptyList()
        }
    } catch (_: Exception) {
        emptyList()
    }

    private fun mergeMetadataEntries(
        entries: List<org.fossify.gallery.models.MediaMetadata>,
        includeDates: Boolean,
    ): MetadataCache {
        val dateTakens = HashMap<String, Long>()
        val exifRatings = HashMap<String, Int>()
        entries.forEach { entry ->
            if (includeDates) {
                val normalized = CaptureTimeReader.normalizeCaptureTimeMillis(entry.dateTaken)
                if (normalized != 0L) {
                    dateTakens[entry.fullPath] = normalized
                }
            }
            exifRatings[entry.fullPath] = entry.rating.coerceIn(0, 5)
        }
        return MetadataCache(dateTakens, exifRatings)
    }

    fun sortMedia(media: ArrayList<Medium>, sorting: Int) {
        if (sorting and SORT_BY_RANDOM != 0) {
            media.shuffle()
            return
        }

        val sortsByCaptureTime = sorting and (SORT_BY_NAME or SORT_BY_PATH or SORT_BY_SIZE or SORT_BY_DATE_MODIFIED) == 0
        if (sortsByCaptureTime) {
            val keyed = media.map { CaptureTimeSortEntry(it.resolvedCaptureTimeMillis(), it) }
            val comparator = if (sorting and SORT_DESCENDING != 0) {
                compareByDescending<CaptureTimeSortEntry> { it.captureTime }
            } else {
                compareBy { it.captureTime }
            }
            media.clear()
            keyed.sortedWith(comparator).mapTo(media) { it.medium }
            return
        }

        media.sortWith { o1, o2 ->
            o1 as Medium
            o2 as Medium
            var result = when {
                sorting and SORT_BY_NAME != 0 -> {
                    if (sorting and SORT_USE_NUMERIC_VALUE != 0) {
                        AlphanumericComparator().compare(o1.name.normalizeString().lowercase(Locale.getDefault()), o2.name.normalizeString().lowercase(Locale.getDefault()))
                    } else {
                        o1.name.normalizeString().lowercase(Locale.getDefault()).compareTo(o2.name.normalizeString().lowercase(Locale.getDefault()))
                    }
                }

                sorting and SORT_BY_PATH != 0 -> {
                    if (sorting and SORT_USE_NUMERIC_VALUE != 0) {
                        AlphanumericComparator().compare(o1.path.lowercase(Locale.getDefault()), o2.path.lowercase(Locale.getDefault()))
                    } else {
                        o1.path.lowercase(Locale.getDefault()).compareTo(o2.path.lowercase(Locale.getDefault()))
                    }
                }

                sorting and SORT_BY_SIZE != 0 -> o1.size.compareTo(o2.size)
                sorting and SORT_BY_DATE_MODIFIED != 0 -> o1.modified.compareTo(o2.modified)
                else -> o1.resolvedCaptureTimeMillis().compareTo(o2.resolvedCaptureTimeMillis())
            }

            if (sorting and SORT_DESCENDING != 0) {
                result *= -1
            }
            result
        }
    }

    fun groupMedia(media: ArrayList<Medium>, path: String): ArrayList<ThumbnailItem> {
        val pathToCheck = if (path.isEmpty()) SHOW_ALL else path
        val currentGrouping = context.config.getFolderGrouping(pathToCheck)
        if (currentGrouping and GROUP_BY_NONE != 0) {
            return media as ArrayList<ThumbnailItem>
        }

        val thumbnailItems = ArrayList<ThumbnailItem>()
        if (context.config.scrollHorizontally) {
            media.mapTo(thumbnailItems) { it }
            return thumbnailItems
        }

        val mediumGroups = LinkedHashMap<String, ArrayList<Medium>>()
        media.forEach {
            mediumGroups.getOrPut(it.getGroupingKey(currentGrouping)) { ArrayList() }.add(it)
        }

        val sortDescending = currentGrouping and GROUP_DESCENDING != 0
        val sorted = if (currentGrouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 || currentGrouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 ||
            currentGrouping and GROUP_BY_DATE_TAKEN_DAILY != 0 || currentGrouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0
        ) {
            val byNumericKey = mediumGroups.entries.map { (it.key.toLongOrNull() ?: 0L) to it }
            val ordered = if (sortDescending) {
                byNumericKey.sortedByDescending { it.first }
            } else {
                byNumericKey.sortedBy { it.first }
            }
            ordered.map { it.second }
        } else {
            mediumGroups.toSortedMap(if (sortDescending) compareByDescending { it } else compareBy { it }).entries.toList()
        }

        val dateFormatter = GroupDateFormatter(context.config.dateFormat)
        val today = dateFormatter.format(System.currentTimeMillis().toString(), true)
        val yesterday = dateFormatter.format((System.currentTimeMillis() - DAY_SECONDS * 1000).toString(), true)
        for ((key, value) in sorted) {
            var currentGridPosition = 0
            val sectionKey = getFormattedKey(key, currentGrouping, today, yesterday, value.size, dateFormatter)
            thumbnailItems.add(ThumbnailSection(sectionKey))

            value.forEach {
                it.gridPosition = currentGridPosition++
            }

            thumbnailItems.addAll(value)
        }

        return thumbnailItems
    }

    private fun getFormattedKey(
        key: String,
        grouping: Int,
        today: String,
        yesterday: String,
        count: Int,
        dateFormatter: GroupDateFormatter,
    ): String {
        var result = when {
            grouping and GROUP_BY_LAST_MODIFIED_DAILY != 0 || grouping and GROUP_BY_DATE_TAKEN_DAILY != 0 -> getFinalDate(
                dateFormatter.format(key, true),
                today,
                yesterday
            )

            grouping and GROUP_BY_LAST_MODIFIED_MONTHLY != 0 || grouping and GROUP_BY_DATE_TAKEN_MONTHLY != 0 -> dateFormatter.format(key, false)
            grouping and GROUP_BY_FILE_TYPE != 0 -> getFileTypeString(key)
            grouping and GROUP_BY_EXTENSION != 0 -> key.uppercase(Locale.getDefault())
            grouping and GROUP_BY_FOLDER != 0 -> context.humanizePath(key)
            else -> key
        }

        if (result.isEmpty()) {
            result = context.getString(org.fossify.commons.R.string.unknown)
        }

        return if (grouping and GROUP_SHOW_FILE_COUNT != 0) {
            "$result ($count)"
        } else {
            result
        }
    }

    private fun getFinalDate(date: String, today: String, yesterday: String): String {
        return when (date) {
            today -> context.getString(org.fossify.commons.R.string.today)
            yesterday -> context.getString(org.fossify.commons.R.string.yesterday)
            else -> date
        }
    }

    private class GroupDateFormatter(private val dayFormat: String) {
        private val calendar = Calendar.getInstance(Locale.ENGLISH)

        fun format(timestamp: String, showDay: Boolean): String {
            val millis = timestamp.toLongOrNull() ?: return ""
            calendar.timeInMillis = millis
            return DateFormat.format(if (showDay) dayFormat else "MMMM yyyy", calendar).toString()
        }
    }

    private fun getFileTypeString(key: String): String {
        val stringId = when (key.toInt()) {
            TYPE_IMAGES -> R.string.images
            TYPE_VIDEOS -> R.string.videos
            TYPE_GIFS -> R.string.gifs
            TYPE_RAWS -> R.string.raw_images
            TYPE_SVGS -> R.string.svgs
            else -> R.string.portraits
        }
        return context.getString(stringId)
    }

    private class CaptureTimeSortEntry(val captureTime: Long, val medium: Medium)
}
