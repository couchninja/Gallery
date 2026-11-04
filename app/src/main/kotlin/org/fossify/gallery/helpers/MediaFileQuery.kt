package org.fossify.gallery.helpers

import android.content.Context
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.getNoMediaFoldersSync
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.helpers.TYPE_GIFS
import org.fossify.gallery.helpers.TYPE_IMAGES
import org.fossify.gallery.helpers.TYPE_PORTRAITS
import org.fossify.gallery.helpers.TYPE_RAWS
import org.fossify.gallery.helpers.TYPE_SVGS
import org.fossify.gallery.helpers.TYPE_VIDEOS
import org.fossify.gallery.models.Medium
import java.io.File

/** Loads visible [Medium] rows from [org.fossify.gallery.models.MediaFile], applying presence and hidden filters. */
object MediaFileQuery {
    fun loadVisibleMedia(
        context: Context,
        path: String,
        getVideosOnly: Boolean,
        getImagesOnly: Boolean,
    ): ArrayList<Medium> {
        val config = context.config
        val pathToUse = path.ifEmpty { SHOW_ALL }
        val preferMediaStoreModified = config.getFolderSorting(pathToUse) and SORT_BY_DATE_MODIFIED != 0
        val useFilenameDates = config.guessCaptureDateFromFilename

        val hiddenFilter = HiddenFilter(
            showHidden = config.shouldShowHidden,
            includedFolders = config.includedFolders,
            excludedFolders = if (config.temporarilyShowExcluded) HashSet() else config.excludedFolders,
        )
        val reasonResolver = HiddenReasonResolver(context.getNoMediaFoldersSync())

        val listRows = when {
            path == RECYCLE_BIN -> context.mediaFilesDB.getBinnedListRows()
            path.isEmpty() -> context.mediaFilesDB.getActiveListRows()
            else -> {
                val folders = foldersToLoad(path, config.filterMedia)
                folders.flatMap { folder ->
                    try {
                        context.mediaFilesDB.getActiveInFolderListRows(folder)
                    } catch (_: Exception) {
                        emptyList()
                    }
                }
            }
        }

        val media = ArrayList<Medium>(listRows.size)
        for (row in listRows.map { it.toMediaFile() }) {
            if (!PresenceRules.isVisible(row)) {
                continue
            }
            if (row.deletedTs == 0L && !hiddenFilter.isShown(row.parentPath, row.hiddenReason)) {
                continue
            }
            if (row.hiddenReason == HiddenReason.NONE && row.deletedTs == 0L) {
                val computed = reasonResolver.reasonFor(row.parentPath)
                if (computed != HiddenReason.NONE && !hiddenFilter.isShown(row.parentPath, computed)) {
                    continue
                }
            }
            media.add(MediaFileResolver.toMedium(row, preferMediaStoreModified, useFilenameDates))
        }

        return filterByMediaType(media, config.filterMedia, getVideosOnly, getImagesOnly)
    }

    private fun foldersToLoad(path: String, filterMedia: Int): List<String> {
        val folders = arrayListOf(path)
        if (filterMedia and TYPE_PORTRAITS != 0) {
            val allFiles = File(path).listFiles() ?: return folders
            allFiles.filter { it.name.startsWith("img_", true) && it.isDirectory }.forEach {
                folders.add(it.absolutePath)
            }
        }
        return folders
    }

    private fun filterByMediaType(
        media: ArrayList<Medium>,
        filterMedia: Int,
        getVideosOnly: Boolean,
        getImagesOnly: Boolean,
    ): ArrayList<Medium> {
        return when {
            getVideosOnly -> media.filter { it.type == TYPE_VIDEOS } as ArrayList<Medium>
            getImagesOnly -> media.filter { it.type == TYPE_IMAGES } as ArrayList<Medium>
            else -> media.filter {
                (filterMedia and TYPE_IMAGES != 0 && it.type == TYPE_IMAGES)
                    || (filterMedia and TYPE_VIDEOS != 0 && it.type == TYPE_VIDEOS)
                    || (filterMedia and TYPE_GIFS != 0 && it.type == TYPE_GIFS)
                    || (filterMedia and TYPE_RAWS != 0 && it.type == TYPE_RAWS)
                    || (filterMedia and TYPE_SVGS != 0 && it.type == TYPE_SVGS)
                    || (filterMedia and TYPE_PORTRAITS != 0 && it.type == TYPE_PORTRAITS)
            } as ArrayList<Medium>
        }
    }
}
