package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile

/** What a crawl run covered: every crawled folder, or a single folder (not its subfolders). */
sealed class CrawlScope {
    object All : CrawlScope()
    data class Folder(val path: String) : CrawlScope()

    fun covers(parentPath: String): Boolean = when (this) {
        All -> true
        is Folder -> parentPath.equals(path, ignoreCase = true)
    }
}

object PresenceRules {
    /** The filesystem wins; MediaStore only counts while the filesystem hasn't looked yet. */
    fun isVisible(row: MediaFile): Boolean {
        if (row.msIsPending || row.msIsTrashed) {
            return false
        }
        return when (row.fsState) {
            PresenceState.PRESENT -> true
            PresenceState.UNKNOWN -> row.msState == PresenceState.PRESENT
            else -> false
        }
    }

    /** A row whose filesystem state is still unknown is never deleted. */
    fun isDeletable(row: MediaFile): Boolean = row.fsState == PresenceState.ABSENT && row.msState != PresenceState.PRESENT

    /** A row the run didn't see becomes absent only if the run covered its folder and its volume is mounted. */
    fun shouldMarkAbsent(state: Int, seen: Boolean, parentPath: String, scope: CrawlScope, isVolumeMounted: Boolean): Boolean {
        return state != PresenceState.ABSENT && !seen && isVolumeMounted && scope.covers(parentPath)
    }
}
