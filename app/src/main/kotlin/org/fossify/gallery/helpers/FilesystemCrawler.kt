package org.fossify.gallery.helpers

import android.content.Context
import android.os.Environment
import org.fossify.commons.extensions.getParentPath
import org.fossify.commons.extensions.isExternalStorageManager
import org.fossify.commons.extensions.recycleBinPath
import org.fossify.commons.helpers.isRPlus
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getNoMediaFoldersSync
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.models.MediaFile
import java.io.File

/** Stats files on disk into the `fs_*` columns of `media_files`, comparing only against those columns. */
class FilesystemCrawler(private val context: Context) {
    data class Result(
        val changedRows: Int,
        val removedRows: Int,
        val changedFolders: Set<String>,
        /** Paths whose size or whole-second mtime disagree with MediaStore, see [MediaStoreNudger]. */
        val mediaStoreLagging: List<String>,
    )

    private val dao = context.mediaFilesDB

    fun crawl(scope: CrawlScope, onProgress: (done: Int, total: Int) -> Unit = { _, _ -> }): Result {
        val runStart = System.currentTimeMillis()
        val recycleBinPath = context.recycleBinPath
        val hiddenReasons = HiddenReasonResolver(context.getNoMediaFoldersSync().map(PathNormalizer::normalize))
        val volumes = VolumeState()
        // Without "all files" access, scoped storage hides many files from listings, so only known paths are statted.
        val canList = !isRPlus() || isExternalStorageManager()

        val folders = when (scope) {
            CrawlScope.All -> foldersToCrawl(recycleBinPath, hiddenReasons)
            is CrawlScope.Folder -> listOf(scope.path)
        }

        val pending = PendingWrites()
        val changedFolders = HashSet<String>()
        val lagging = ArrayList<String>()
        var removed = 0
        onProgress(0, folders.size)
        folders.forEachIndexed { index, folder ->
            removed += crawlFolder(folder, runStart, canList, recycleBinPath, hiddenReasons, volumes, pending, changedFolders, lagging)
            if (pending.size >= BATCH_SIZE) {
                pending.flush()
            }
            onProgress(index + 1, folders.size)
        }
        pending.flush()
        removed += dao.deleteGone()
        return Result(pending.written, removed, changedFolders, lagging)
    }

    /**
     * Folders MediaStore or earlier crawls know, `.nomedia` parents, included and previously shown folders, and the recycle
     * bin tree. Hidden folders come last so visible ones fill in first.
     */
    private fun foldersToCrawl(recycleBinPath: String, hiddenReasons: HiddenReasonResolver): List<String> {
        val config = context.config
        val folders = LinkedHashSet<String>()
        dao.getActiveFolders().forEach { folders.add(it) }
        listOf(Environment.DIRECTORY_DCIM, Environment.DIRECTORY_PICTURES).forEach {
            folders.add(Environment.getExternalStoragePublicDirectory(it).absolutePath)
        }
        folders.addAll(context.getNoMediaFoldersSync())
        folders.addAll(config.includedFolders)
        folders.addAll(config.everShownFolders)

        val binFolders = LinkedHashSet<String>()
        File(recycleBinPath).walkTopDown().filter { it.isDirectory }.forEach { binFolders.add(it.absolutePath) }
        dao.getBinned().forEach { binFolders.add(it.parentPath) }

        val otgPath = config.OTGPath
        val normalized = folders.asSequence()
            .map(PathNormalizer::normalize)
            .filter { it.startsWith("/") && (otgPath.isEmpty() || !it.startsWith(otgPath)) }
            .distinctBy { it.lowercase() }
            .sortedBy { if (hiddenReasons.reasonFor(it) == HiddenReason.NONE) 0 else 1 }
            .toList()
        return normalized + binFolders.filter { it.isNotEmpty() }
    }

    private fun crawlFolder(
        folder: String,
        runStart: Long,
        canList: Boolean,
        recycleBinPath: String,
        hiddenReasons: HiddenReasonResolver,
        volumes: VolumeState,
        pending: PendingWrites,
        changedFolders: MutableSet<String>,
        lagging: MutableList<String>,
    ): Int {
        val existing = dao.getFromParent(folder).associateByTo(HashMap()) { it.fullPath.lowercase() }
        val isBinFolder = folder == recycleBinPath || RecycleBinPaths.isInBin(folder, recycleBinPath)
        val folderFile = File(folder)
        val listed: List<String>? = if (canList || isBinFolder) {
            folderFile.listFiles()?.filter { it.isFile && MediaTypes.typeOf(it.name) != null }?.map { PathNormalizer.normalize(it.absolutePath) }
        } else {
            existing.values.map { it.fullPath }
        }

        if (listed == null) {
            // Unreadable or missing folder: only a missing folder on a mounted volume says its files are gone.
            if (folderFile.exists() || !volumes.isMounted(folder)) {
                return 0
            }
        }

        val reason = hiddenReasons.reasonFor(folder)
        val seen = HashSet<String>()
        listed?.forEach { path ->
            val lookup = FileStat.lookup(path)
            if (lookup !is FileStat.Lookup.Found) {
                if (lookup is FileStat.Lookup.Unreadable) {
                    seen.add(path.lowercase())
                }
                return@forEach
            }
            seen.add(path.lowercase())

            val row = existing[path.lowercase()]
            if (row == null) {
                newRow(path, lookup.stat, runStart, reason, isBinFolder, recycleBinPath)?.let {
                    pending.inserts.add(it)
                    changedFolders.add(folder)
                }
            } else if (applyStat(row, lookup.stat, runStart, reason)) {
                pending.updates.add(row)
                changedFolders.add(folder)
                if (ChangeDetection.mediaStoreLagsFilesystem(row)) {
                    lagging.add(row.fullPath)
                }
            }
        }

        val absentIds = existing.values.filter { row ->
            PresenceRules.shouldMarkAbsent(row.fsState, row.fullPath.lowercase() in seen, row.parentPath, CrawlScope.Folder(folder), volumes.isMounted(row.fullPath))
        }.mapNotNull { it.id }
        if (absentIds.isNotEmpty()) {
            pending.flush()
            dao.setFilesystemState(absentIds, PresenceState.ABSENT, runStart)
            changedFolders.add(folder)
        }
        return absentIds.size
    }

    private fun newRow(path: String, stat: FileStat, runStart: Long, reason: Int, isBin: Boolean, recycleBinPath: String): MediaFile? {
        val type = MediaTypes.typeOf(path) ?: return null
        val row = if (isBin) {
            RecycleBinPaths.rowForUnknownBinFile(path, recycleBinPath, type, runStart) ?: return null
        } else {
            MediaFile(
                fullPath = path,
                filename = path.substringAfterLast('/'),
                parentPath = path.getParentPath(),
                type = type,
                hiddenReason = reason,
            )
        }
        row.filenameDateTaken = MediaTypes.filenameDateTaken(row.originalPath.ifEmpty { path }.substringAfterLast('/'))
        row.applyFsStat(stat)
        row.fsState = PresenceState.PRESENT
        row.fsCheckedAt = runStart
        row.metadataDirty = true
        return row
    }

    private fun applyStat(row: MediaFile, stat: FileStat, runStart: Long, reason: Int): Boolean {
        var changed = false
        if (ChangeDetection.fsChanged(row, stat)) {
            row.applyFsStat(stat)
            row.metadataDirty = true
            changed = true
        }
        if (row.fsState != PresenceState.PRESENT) {
            row.fsState = PresenceState.PRESENT
            row.fsCheckedAt = runStart
            changed = true
        }
        if (row.deletedTs == 0L && row.hiddenReason != reason) {
            row.hiddenReason = reason
            changed = true
        }
        return changed
    }

    private inner class PendingWrites {
        val inserts = ArrayList<MediaFile>()
        val updates = ArrayList<MediaFile>()
        var written = 0
            private set

        val size get() = inserts.size + updates.size

        fun flush() {
            if (size == 0) {
                return
            }
            dao.writeBatch(inserts, updates)
            written += size
            inserts.clear()
            updates.clear()
        }
    }

    companion object {
        private const val BATCH_SIZE = 500
    }
}
