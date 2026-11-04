package org.fossify.gallery.helpers

import android.content.ContentResolver
import android.content.Context
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.provider.MediaStore
import android.provider.MediaStore.Files
import android.provider.MediaStore.MediaColumns
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.helpers.isRPlus
import org.fossify.gallery.extensions.getNoMediaFoldersSync
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.extensions.mediaStoreSyncDB
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.gallery.models.MediaFile
import org.fossify.gallery.models.MediaStoreSyncState

/** Mirrors MediaStore into the `ms_*` columns of `media_files`, comparing only against those columns. */
class MediaStoreCrawler(private val context: Context) {
    data class Result(val changedRows: Int, val removedRows: Int, val changedFolders: Set<String>)

    private val dao = context.mediaFilesDB

    /**
     * [deltaAllowed] lets an unscoped run on Android 11+ query only rows whose `GENERATION_MODIFIED` went up per volume.
     * Folder runs and Android 8-10 always do a full pass of their scope.
     */
    fun crawl(scope: CrawlScope, deltaAllowed: Boolean, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Result {
        val runStart = System.currentTimeMillis()
        val volumes = volumePlans(scope, deltaAllowed)
        val records = ArrayList<MediaStoreRecord>()
        volumes.forEach { records.addAll(query(it, scope)) }

        val isFullCoverage = volumes.all { it.isFull }
        val liveIds: Set<Long>? = if (isFullCoverage) null else queryAllIds()

        val changedFolders = HashSet<String>()
        val changed = writeRecords(records, runStart, changedFolders, onProgress)
        val removed = markUnseenAbsent(records, liveIds, scope, runStart, changedFolders)

        if (scope == CrawlScope.All) {
            volumes.forEach { plan ->
                if (plan.volumeName != null) {
                    context.mediaStoreSyncDB.put(MediaStoreSyncState(plan.volumeName, plan.version, plan.generation))
                }
            }
        }
        return Result(changed, removed, changedFolders)
    }

    /** True when some volume's generation moved since the last committed run, or MediaStore was rebuilt. */
    fun hasPendingChanges(): Boolean {
        if (!isRPlus()) {
            return true
        }
        return MediaStore.getExternalVolumeNames(context).any { volume ->
            GenerationTracking.hasChanges(
                context.mediaStoreSyncDB.get(volume),
                MediaStore.getVersion(context, volume),
                MediaStore.getGeneration(context, volume)
            )
        }
    }

    private class VolumePlan(
        val volumeName: String?,
        val uri: Uri,
        val isFull: Boolean,
        val sinceGeneration: Long,
        val version: String,
        val generation: Long,
    )

    private fun volumePlans(scope: CrawlScope, deltaAllowed: Boolean): List<VolumePlan> {
        if (!isRPlus()) {
            return listOf(VolumePlan(null, Files.getContentUri("external"), true, 0L, "", 0L))
        }

        // Finishing a pending write may not bump GENERATION_MODIFIED in a way a delta query sees, and rows stored before
        // the DATE_EXPIRES rule need one rewrite, so a stored pending row forces a full pass.
        val hasStoredPending = dao.countPending() > 0
        return MediaStore.getExternalVolumeNames(context).map { volume ->
            val stored = context.mediaStoreSyncDB.get(volume)
            val version = MediaStore.getVersion(context, volume)
            val generation = MediaStore.getGeneration(context, volume)
            val isFull = scope != CrawlScope.All || !deltaAllowed || hasStoredPending ||
                GenerationTracking.needsFullPass(stored, version, generation)
            VolumePlan(volume, Files.getContentUri(volume), isFull, stored?.generation ?: 0L, version, generation)
        }
    }

    private fun query(plan: VolumePlan, scope: CrawlScope): List<MediaStoreRecord> {
        val projection = arrayListOf(
            MediaColumns._ID,
            MediaColumns.DATA,
            MediaColumns.SIZE,
            MediaColumns.DATE_MODIFIED,
            MediaColumns.DATE_TAKEN,
            MediaColumns.DURATION,
        )
        if (isRPlus()) {
            projection.addAll(
                listOf(MediaColumns.GENERATION_MODIFIED, MediaColumns.IS_PENDING, MediaColumns.DATE_EXPIRES, MediaColumns.IS_TRASHED)
            )
        }

        val selection = StringBuilder("${MediaColumns.DATA} IS NOT NULL")
        val args = ArrayList<String>()
        if (scope is CrawlScope.Folder) {
            selection.append(" AND ${MediaColumns.DATA} LIKE ?")
            args.add("${scope.path}/%")
        }
        if (!plan.isFull) {
            selection.append(" AND ${MediaColumns.GENERATION_MODIFIED} > ?")
            args.add(plan.sinceGeneration.toString())
        }

        val records = ArrayList<MediaStoreRecord>()
        queryIncludingPendingAndTrashed(plan.uri, projection.toTypedArray(), selection.toString(), args.toTypedArray())?.use { cursor ->
            val id = cursor.getColumnIndexOrThrow(MediaColumns._ID)
            val data = cursor.getColumnIndexOrThrow(MediaColumns.DATA)
            val size = cursor.getColumnIndexOrThrow(MediaColumns.SIZE)
            val modified = cursor.getColumnIndexOrThrow(MediaColumns.DATE_MODIFIED)
            val taken = cursor.getColumnIndexOrThrow(MediaColumns.DATE_TAKEN)
            val duration = cursor.getColumnIndexOrThrow(MediaColumns.DURATION)
            val generation = if (isRPlus()) cursor.getColumnIndexOrThrow(MediaColumns.GENERATION_MODIFIED) else -1
            val pending = if (isRPlus()) cursor.getColumnIndexOrThrow(MediaColumns.IS_PENDING) else -1
            val expires = if (isRPlus()) cursor.getColumnIndexOrThrow(MediaColumns.DATE_EXPIRES) else -1
            val trashed = if (isRPlus()) cursor.getColumnIndexOrThrow(MediaColumns.IS_TRASHED) else -1
            val now = System.currentTimeMillis()
            while (cursor.moveToNext()) {
                val path = PathNormalizer.normalize(cursor.getString(data) ?: continue)
                if (MediaTypes.typeOf(path) == null) {
                    continue
                }
                if (scope is CrawlScope.Folder && !scope.covers(path.getParentPath())) {
                    continue
                }
                records.add(
                    MediaStoreRecord(
                        id = cursor.getLong(id),
                        path = path,
                        size = cursor.getLong(size),
                        dateModifiedMs = cursor.getLong(modified) * 1000L,
                        dateTaken = cursor.getLongOrZero(taken),
                        durationMs = cursor.getLongOrZero(duration),
                        generationModified = if (generation >= 0) cursor.getLong(generation) else 0L,
                        isPending = pending >= 0 && ChangeDetection.isActivelyPending(
                            isPendingFlag = cursor.getInt(pending) != 0,
                            dateExpiresSec = cursor.getLongOrZero(expires),
                            nowMs = now,
                        ),
                        isTrashed = trashed >= 0 && cursor.getInt(trashed) != 0,
                    )
                )
            }
        }
        return records
    }

    private fun queryAllIds(): Set<Long> {
        val ids = HashSet<Long>()
        queryIncludingPendingAndTrashed(Files.getContentUri("external"), arrayOf(MediaColumns._ID), null, null)?.use { cursor ->
            while (cursor.moveToNext()) {
                ids.add(cursor.getLong(0))
            }
        }
        return ids
    }

    private fun queryIncludingPendingAndTrashed(uri: Uri, projection: Array<String>, selection: String?, args: Array<String>?): Cursor? {
        return try {
            if (isRPlus()) {
                val bundle = Bundle().apply {
                    putString(ContentResolver.QUERY_ARG_SQL_SELECTION, selection)
                    putStringArray(ContentResolver.QUERY_ARG_SQL_SELECTION_ARGS, args)
                    putInt(MediaStore.QUERY_ARG_MATCH_PENDING, MediaStore.MATCH_INCLUDE)
                    putInt(MediaStore.QUERY_ARG_MATCH_TRASHED, MediaStore.MATCH_INCLUDE)
                }
                context.contentResolver.query(uri, projection, bundle, null)
            } else {
                context.contentResolver.query(uri, projection, selection, args, null)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun writeRecords(
        records: List<MediaStoreRecord>,
        runStart: Long,
        changedFolders: MutableSet<String>,
        onProgress: (done: Int, total: Int) -> Unit,
    ): Int {
        val hiddenReasons = HiddenReasonResolver(context.getNoMediaFoldersSync().map(PathNormalizer::normalize))
        val recycleBinPath = context.recycleBinPath
        var changed = 0
        var done = 0
        onProgress(0, records.size)

        records.chunked(BATCH_SIZE).forEach { batch ->
            val existing = existingRows(batch.map { it.path })
            val inserts = ArrayList<MediaFile>()
            val updates = ArrayList<MediaFile>()
            for (record in batch) {
                if (RecycleBinPaths.isInBin(record.path, recycleBinPath)) {
                    continue
                }
                val row = existing[record.path.lowercase()]
                if (row == null) {
                    inserts.add(newRow(record, runStart, hiddenReasons))
                } else if (row.deletedTs == 0L && applyRecord(row, record, runStart)) {
                    updates.add(row)
                } else {
                    continue
                }
                changedFolders.add(record.path.getParentPath())
            }
            dao.writeBatch(inserts, updates)
            changed += inserts.size + updates.size
            done += batch.size
            onProgress(done, records.size)
        }
        return changed
    }

    private fun existingRows(paths: List<String>): Map<String, MediaFile> {
        return dao.getByPaths(paths).associateBy { it.fullPath.lowercase() }
    }

    private fun newRow(record: MediaStoreRecord, runStart: Long, hiddenReasons: HiddenReasonResolver): MediaFile {
        val parentPath = record.path.getParentPath()
        val filename = record.path.substringAfterLast('/')
        return MediaFile(
            fullPath = record.path,
            filename = filename,
            parentPath = parentPath,
            type = MediaTypes.typeOf(record.path) ?: TYPE_IMAGES,
            hiddenReason = hiddenReasons.reasonFor(parentPath),
            filenameDateTaken = MediaTypes.filenameDateTaken(filename),
        ).also { row ->
            row.applyRecord(record, runStart)
            statNow(row, runStart)
            row.metadataDirty = true
        }
    }

    /** Returns true when the row needs writing. Bytes are marked for a reread only when MediaStore saw the file change. */
    private fun applyRecord(row: MediaFile, record: MediaStoreRecord, runStart: Long): Boolean {
        val contentChanged = ChangeDetection.mediaStoreChanged(row, record)
        val flagsChanged = row.msState != PresenceState.PRESENT ||
            row.msIsPending != record.isPending ||
            row.msIsTrashed != record.isTrashed ||
            row.msDateTaken != record.dateTaken ||
            row.msDuration != record.durationMs
        if (!contentChanged && !flagsChanged) {
            return false
        }

        row.applyRecord(record, runStart)
        if (contentChanged) {
            row.metadataDirty = true
            statNow(row, runStart)
        }
        return true
    }

    private fun MediaFile.applyRecord(record: MediaStoreRecord, runStart: Long) {
        msId = record.id
        msSize = record.size
        msDateModified = record.dateModifiedMs
        msDateTaken = record.dateTaken
        msGenerationModified = record.generationModified
        msDuration = record.durationMs
        msIsPending = record.isPending
        msIsTrashed = record.isTrashed
        if (msState != PresenceState.PRESENT) {
            msState = PresenceState.PRESENT
            msCheckedAt = runStart
        }
    }

    /** Fills the filesystem columns right away so a new row doesn't wait for the filesystem crawler. */
    private fun statNow(row: MediaFile, runStart: Long) {
        val stat = FileStat.read(row.fullPath) ?: return
        if (ChangeDetection.fsChanged(row, stat)) {
            row.applyFsStat(stat)
            row.metadataDirty = true
        }
        if (row.fsState != PresenceState.PRESENT) {
            row.fsState = PresenceState.PRESENT
            row.fsCheckedAt = runStart
        }
    }

    private fun markUnseenAbsent(
        records: List<MediaStoreRecord>,
        liveIds: Set<Long>?,
        scope: CrawlScope,
        runStart: Long,
        changedFolders: MutableSet<String>,
    ): Int {
        val seenPaths = records.mapTo(HashSet()) { it.path.lowercase() }
        val volumes = VolumeState()
        val candidates = when (scope) {
            CrawlScope.All -> dao.getActive()
            is CrawlScope.Folder -> dao.getActiveInFolder(scope.path)
        }
        val absentIds = candidates.filter { row ->
            val seen = if (liveIds != null) row.msId in liveIds else row.fullPath.lowercase() in seenPaths
            PresenceRules.shouldMarkAbsent(row.msState, seen, row.parentPath, scope, volumes.isMounted(row.fullPath))
        }.onEach { changedFolders.add(it.parentPath) }.mapNotNull { it.id }

        absentIds.chunked(BATCH_SIZE).forEach { dao.setMediaStoreState(it, PresenceState.ABSENT, runStart) }
        return absentIds.size + dao.deleteGone()
    }

    private fun Cursor.getLongOrZero(index: Int): Long = if (isNull(index)) 0L else getLong(index)

    companion object {
        private const val BATCH_SIZE = 500
    }
}
