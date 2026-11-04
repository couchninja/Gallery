package org.fossify.gallery.helpers

import android.content.Context
import android.content.Intent
import android.os.Process
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.models.MediaFile
import org.fossify.gallery.models.MediaMetadata
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/** Reads capture date, XMP rating and tags, and video duration from the bytes of dirty `media_files` rows. */
class MetadataReader(private val context: Context) {
    data class Result(val read: Int, val datesChanged: Boolean, val xmpChanged: Boolean)

    private val dao = context.mediaFilesDB

    /**
     * Reads dirty rows in batches until none are left. [openFolder] goes first; [shouldPause] is polled between batches so
     * a running crawl of the open folder can commit before more reads start.
     */
    fun readDirty(
        openFolder: String = "",
        shouldPause: () -> Boolean = { false },
        onProgress: (done: Int, total: Int) -> Unit = { _, _ -> },
    ): Result {
        Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
        // Rows that changed during their read stay dirty; skip them for the rest of this run instead of spinning on them.
        val skipped = HashSet<Long>()
        var done = 0
        var datesChanged = false
        var xmpChanged = false
        var total = dao.countDirty()
        onProgress(0, total)
        while (true) {
            while (shouldPause()) {
                Thread.sleep(PAUSE_POLL_MS)
            }
            val batch = dao.getDirty(openFolder, BATCH_SIZE + skipped.size).filter { it.id !in skipped }
            if (batch.isEmpty()) {
                break
            }
            var batchDates = false
            var batchXmp = false
            for (row in batch) {
                when (val outcome = readRow(row)) {
                    is Outcome.Committed -> {
                        batchDates = batchDates || outcome.dateChanged
                        batchXmp = batchXmp || outcome.xmpChanged
                    }
                    Outcome.ChangedDuringRead -> row.id?.let { skipped.add(it) }
                    Outcome.Gone, Outcome.NoChange -> Unit
                }
                done++
            }
            total = maxOf(total, done + dao.countDirty() - skipped.size)
            onProgress(done, total)
            datesChanged = datesChanged || batchDates
            xmpChanged = xmpChanged || batchXmp
            if (batchDates || batchXmp) {
                notifyUpdated(batchDates, batchXmp, null)
            }
        }
        return Result(done, datesChanged, xmpChanged)
    }

    /**
     * Reads one file right away, for the viewer. Returns true when its rating or tags changed. Skips files unchanged
     * since the last committed read.
     */
    fun readNow(path: String): Boolean {
        val row = dao.getByPath(path) ?: return false
        val outcome = readRow(row)
        if (outcome is Outcome.Committed && (outcome.dateChanged || outcome.xmpChanged)) {
            notifyUpdated(outcome.dateChanged, outcome.xmpChanged, if (outcome.xmpChanged) row.fullPath else null)
        }
        return outcome is Outcome.Committed && outcome.xmpChanged
    }

    private sealed class Outcome {
        data class Committed(val dateChanged: Boolean, val xmpChanged: Boolean) : Outcome()
        object NoChange : Outcome()
        object ChangedDuringRead : Outcome()
        object Gone : Outcome()
    }

    private fun readRow(row: MediaFile): Outcome {
        val id = row.id ?: return Outcome.NoChange
        if (MetadataReadPolicy.shouldSkip(row)) {
            return Outcome.NoChange
        }
        val before = when (val lookup = FileStat.lookup(row.fullPath)) {
            is FileStat.Lookup.Found -> lookup.stat
            FileStat.Lookup.Missing -> {
                dao.setFilesystemState(listOf(id), PresenceState.ABSENT, System.currentTimeMillis())
                dao.clearDirty(id)
                return Outcome.Gone
            }
            FileStat.Lookup.Unreadable -> {
                dao.clearDirty(id)
                return Outcome.Gone
            }
        }
        if (!MetadataReadPolicy.needsRead(row, before)) {
            if (row.metadataDirty) {
                dao.clearDirty(id)
            }
            return Outcome.NoChange
        }

        val plan = MetadataReadPolicy.planFor(row.fullPath, row.type)
        val xmp = if (plan.xmp) runCatching { readXmpMetadataFromPath(row.fullPath) }.getOrNull() else null
        var date: Long? = null
        var duration = 0L
        if (plan.exifDate) {
            date = CaptureTimeReader.readExifCaptureTimeMillis(context, row.fullPath, row.msId)
        }
        if (plan.video) {
            readVideoWithTimeout(row)?.let {
                date = it.captureTimeMillis
                duration = it.durationMs
            }
        }

        if (!MetadataReadPolicy.canCommit(before, FileStat.read(row.fullPath))) {
            return Outcome.ChangedDuringRead
        }

        val normalizedDate = date?.let { CaptureTimeReader.normalizeCaptureTimeMillis(it) } ?: 0L
        val dateStatus = if (normalizedDate != 0L) BytesDateStatus.FOUND else BytesDateStatus.NOT_FOUND
        val rating = xmp?.rating?.coerceIn(0, 5) ?: row.xmpRating
        val tags = xmp?.let { MediaMetadata.encodeTags(it.tags) } ?: row.xmpTags
        val committed = dao.commitRead(
            id = id,
            dateTaken = normalizedDate,
            dateStatus = dateStatus,
            rating = rating,
            tags = tags,
            videoDuration = duration,
            size = before.size,
            mtimeMs = before.mtimeMs,
            ctimeMs = before.ctimeMs,
            inode = before.inode,
            prevSize = row.bytesReadSize,
            prevMtimeMs = row.bytesReadMtimeMs,
            prevCtimeMs = row.bytesReadCtimeMs,
            prevInode = row.bytesReadInode,
        ) > 0
        if (!committed) {
            return Outcome.ChangedDuringRead
        }

        val xmpChanged = rating != row.xmpRating || tags != row.xmpTags
        if (xmpChanged) {
            XmpTagIndex.update(row.fullPath, MediaMetadata.decodeTags(tags))
        }
        val dateChanged = normalizedDate != row.bytesDateTaken || dateStatus != row.bytesDateTakenStatus
        return Outcome.Committed(dateChanged, xmpChanged)
    }

    /** A hung or failing retriever counts as "no date found"; the file is retried only after its stat changes. */
    private fun readVideoWithTimeout(row: MediaFile): CaptureTimeReader.VideoMetadata? {
        val future = videoExecutor.submit<CaptureTimeReader.VideoMetadata?> {
            CaptureTimeReader.readVideoMetadata(context, row.fullPath, row.msId)
        }
        return try {
            future.get(VIDEO_READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
            future.cancel(true)
            null
        }
    }

    private fun notifyUpdated(datesChanged: Boolean, xmpChanged: Boolean, xmpPath: String?) {
        val intent = Intent(ACTION_MEDIA_METADATA_INDEX_UPDATED).setPackage(context.packageName)
            .putExtra(EXTRA_METADATA_DATES_CHANGED, datesChanged)
            .putExtra(EXTRA_METADATA_XMP_CHANGED, xmpChanged)
        if (xmpPath != null) {
            intent.putExtra(EXTRA_METADATA_XMP_CHANGED_PATH, xmpPath)
        }
        context.sendBroadcast(intent)
    }

    companion object {
        private const val BATCH_SIZE = 100
        private const val PAUSE_POLL_MS = 100L
        private const val VIDEO_READ_TIMEOUT_MS = 3_000L

        private val videoExecutor = Executors.newCachedThreadPool { runnable ->
            Thread(runnable, "video-metadata").apply { isDaemon = true }
        }
    }
}
