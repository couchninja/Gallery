package org.fossify.gallery.helpers

import android.content.Context
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.commons.helpers.SORT_BY_SIZE
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.createDirectoryFromMedia
import org.fossify.gallery.extensions.directoryDB
import org.fossify.gallery.extensions.getNoMediaFoldersSync
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.Medium

/** Rebuilds the `directories` table from visible rows in `media_files`. */
object DirectoryAggregator {
    fun rebuildFolder(context: Context, parentPath: String) {
        val media = MediaFileQuery.loadVisibleMedia(context, parentPath, getVideosOnly = false, getImagesOnly = false)
        if (media.isEmpty()) {
            return
        }
        val config = context.config
        MediaFetcher(context).sortMedia(media, config.getFolderSorting(parentPath))
        val directory = context.createDirectoryFromMedia(
            path = parentPath,
            curMedia = media,
            albumCovers = config.parseAlbumCovers(),
            hiddenString = context.getString(org.fossify.gallery.R.string.hidden),
            includedFolders = config.includedFolders,
            getProperFileSize = config.directorySorting and SORT_BY_SIZE != 0,
            noMediaFolders = context.getNoMediaFoldersSync(),
        )
        context.directoryDB.insert(directory)
    }

    fun rebuild(context: Context) {
        val rows = context.mediaFilesDB.getActive()
        if (rows.isEmpty()) {
            return
        }

        val config = context.config
        val preferMediaStoreModified = config.directorySorting and SORT_BY_DATE_MODIFIED != 0
        val useFilenameDates = config.guessCaptureDateFromFilename
        val hiddenFilter = HiddenFilter(
            showHidden = config.shouldShowHidden,
            includedFolders = config.includedFolders,
            excludedFolders = if (config.temporarilyShowExcluded) HashSet() else config.excludedFolders,
        )
        val reasonResolver = HiddenReasonResolver(context.getNoMediaFoldersSync())

        val byParent = HashMap<String, ArrayList<Medium>>()
        for (row in rows) {
            if (!PresenceRules.isVisible(row)) {
                continue
            }
            if (!hiddenFilter.isShown(row.parentPath, row.hiddenReason)) {
                val computed = reasonResolver.reasonFor(row.parentPath)
                if (!hiddenFilter.isShown(row.parentPath, computed)) {
                    continue
                }
            }
            byParent.getOrPut(row.parentPath) { ArrayList() }
                .add(MediaFileResolver.toMedium(row, preferMediaStoreModified, useFilenameDates))
        }

        val albumCovers = config.parseAlbumCovers()
        val hiddenString = context.getString(org.fossify.gallery.R.string.hidden)
        val includedFolders = config.includedFolders
        val noMediaFolders = context.getNoMediaFoldersSync()
        val getProperFileSize = config.directorySorting and SORT_BY_SIZE != 0

        val fetcher = MediaFetcher(context)
        val directories = ArrayList<Directory>(byParent.size)
        for ((parentPath, media) in byParent) {
            if (media.isEmpty()) {
                continue
            }
            fetcher.sortMedia(media, config.getFolderSorting(parentPath))
            directories += context.createDirectoryFromMedia(
                path = parentPath,
                curMedia = media,
                albumCovers = albumCovers,
                hiddenString = hiddenString,
                includedFolders = includedFolders,
                getProperFileSize = getProperFileSize,
                noMediaFolders = noMediaFolders,
            )
        }
        context.directoryDB.insertAll(directories)
    }
}
