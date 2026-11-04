package org.fossify.gallery.helpers

import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getParentPath
import org.fossify.gallery.models.MediaFile

/** A binned file lives at `recycleBinPath + originalPath`; its row is keyed by that real path. */
object RecycleBinPaths {
    fun isInBin(path: String, recycleBinPath: String): Boolean = path.startsWith("$recycleBinPath/")

    fun binPathFor(originalPath: String, recycleBinPath: String): String = "$recycleBinPath$originalPath"

    fun originalPathFor(binPath: String, recycleBinPath: String): String? {
        return if (isInBin(binPath, recycleBinPath)) binPath.removePrefix(recycleBinPath) else null
    }

    /** Same content, so the bytes columns stay; MediaStore doesn't index the app's private bin folder. */
    fun toBinRow(row: MediaFile, binPath: String, deletedTs: Long, stat: FileStat?): MediaFile {
        return row.copy(
            fullPath = binPath,
            filename = binPath.getFilenameFromPath(),
            parentPath = binPath.getParentPath(),
            originalPath = row.fullPath,
            deletedTs = deletedTs,
        ).also {
            it.clearMediaStore()
            stat?.let { s -> it.applyStatsAfterOwnWrite(s) }
        }
    }

    fun toRestoredRow(row: MediaFile, restoredPath: String, stat: FileStat?): MediaFile {
        return row.copy(
            fullPath = restoredPath,
            filename = restoredPath.getFilenameFromPath(),
            parentPath = restoredPath.getParentPath(),
            originalPath = "",
            deletedTs = 0L,
        ).also { restored -> stat?.let { restored.applyStatsAfterOwnWrite(it) } }
    }

    /** A bin file found without a row: the old deletion time is unknown, so the auto-delete countdown starts at [now]. */
    fun rowForUnknownBinFile(binPath: String, recycleBinPath: String, type: Int, now: Long): MediaFile? {
        val originalPath = originalPathFor(binPath, recycleBinPath) ?: return null
        return MediaFile(
            fullPath = binPath,
            filename = binPath.getFilenameFromPath(),
            parentPath = binPath.getParentPath(),
            type = type,
            deletedTs = now,
            originalPath = originalPath,
        )
    }

    private fun MediaFile.clearMediaStore() {
        msId = 0L
        msSize = 0L
        msDateModified = 0L
        msDateTaken = 0L
        msGenerationModified = 0L
        msDuration = 0L
        msIsPending = false
        msIsTrashed = false
        msState = PresenceState.UNKNOWN
        msCheckedAt = 0L
    }

    /** Only a row that was clean before stays clean; the snapshot follows the stat so the copy isn't flagged as changed. */
    private fun MediaFile.applyStatsAfterOwnWrite(stat: FileStat) {
        val wasClean = !metadataDirty && fsStat() == bytesReadStat()
        applyFsStat(stat)
        fsState = PresenceState.PRESENT
        if (wasClean) {
            applyBytesReadStat(stat)
        }
    }
}
