package org.fossify.gallery.helpers

import org.fossify.gallery.models.ThumbnailFolderPath
import org.fossify.gallery.models.ThumbnailItem

fun shouldShowFolderPathInGrid(showAll: Boolean, path: String): Boolean {
    return !showAll && path.isNotEmpty() && path != RECYCLE_BIN
}

fun ArrayList<ThumbnailItem>.withFolderPathHeader(
    showAll: Boolean,
    path: String,
    humanizedPath: String,
    scrollHeaderTitle: String? = null,
): ArrayList<ThumbnailItem> {
    val tagTitle = scrollHeaderTitle?.takeIf { it.isNotEmpty() }
    val folderTitle = humanizedPath.takeIf { shouldShowFolderPathInGrid(showAll, path) }
    val title = tagTitle ?: folderTitle ?: return this
    val copyText = tagTitle ?: path
    return ArrayList<ThumbnailItem>(size + 1).apply {
        add(ThumbnailFolderPath(title, copyText))
        addAll(this@withFolderPathHeader)
    }
}
