package org.fossify.gallery.helpers

import android.content.Context
import org.fossify.commons.extensions.getFilenameFromPath
import org.fossify.commons.extensions.getParentPath
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.models.MediaMetadata

/** Updates `media_files` after in-app file operations (XMP, rename, recycle bin). */
object MediaFileWrites {
    fun Context.commitXmpWrite(path: String, metadata: XmpMetadata) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mediaFilesDB.getByPath(path) ?: return
        val stat = FileStat.read(path) ?: return
        val updated = row.copy(
            xmpRating = metadata.rating.coerceIn(0, 5),
            xmpTags = MediaMetadata.encodeTags(metadata.tags),
        ).also {
            it.applyFsStat(stat)
            it.fsState = PresenceState.PRESENT
            it.applyBytesReadStat(stat)
            it.metadataDirty = false
        }
        mediaFilesDB.updateAll(listOf(updated))
        XmpTagIndex.update(path, metadata.tags)
        MediaStoreNudger.afterOwnWrite(this, listOf(path))
    }

    /** The file's pixels were rewritten in place (editor, rotate); refreshes stat so thumbnail keys change. */
    fun Context.commitFileRewrite(path: String) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mediaFilesDB.getByPath(path) ?: return
        val stat = FileStat.read(path) ?: return
        val updated = row.copy().also {
            it.applyFsStat(stat)
            it.fsState = PresenceState.PRESENT
            it.metadataDirty = true
        }
        mediaFilesDB.updateAll(listOf(updated))
        MediaStoreNudger.afterOwnWrite(this, listOf(path))
    }

    fun Context.moveRowToRecycleBin(sourcePath: String, binPath: String, deletedTs: Long) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mediaFilesDB.getByPath(sourcePath) ?: return
        val stat = FileStat.read(binPath)
        val binned = RecycleBinPaths.toBinRow(row, binPath, deletedTs, stat)
        mediaFilesDB.deleteByPath(sourcePath)
        mediaFilesDB.insertAll(listOf(binned))
    }

    fun Context.restoreRowFromRecycleBin(binPath: String, restoredPath: String) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mediaFilesDB.getByPath(binPath) ?: return
        val stat = FileStat.read(restoredPath)
        val restored = RecycleBinPaths.toRestoredRow(row, restoredPath, stat)
        mediaFilesDB.deleteByPath(binPath)
        mediaFilesDB.insertAll(listOf(restored))
    }

    fun Context.renameMediaFilePath(oldPath: String, newPath: String) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mediaFilesDB.getByPath(oldPath) ?: return
        val updated = row.copy(
            fullPath = newPath,
            filename = newPath.getFilenameFromPath(),
            parentPath = newPath.getParentPath(),
        )
        mediaFilesDB.deleteByPath(oldPath)
        mediaFilesDB.insertAll(listOf(updated))
        XmpTagIndex.remove(oldPath)
        if (row.xmpTags.isNotEmpty()) {
            XmpTagIndex.update(newPath, MediaMetadata.decodeTags(row.xmpTags))
        }
    }

    fun Context.deleteMediaFileRow(path: String) {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        mediaFilesDB.deleteByPath(path)
        XmpTagIndex.remove(path)
    }

    fun Context.clearBinnedMediaFileRows() {
        if (mediaFilesDB.countActive() == 0) {
            return
        }
        mediaFilesDB.getBinned().forEach { deleteMediaFileRow(it.fullPath) }
    }
}
