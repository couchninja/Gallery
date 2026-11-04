package org.fossify.gallery.helpers

import androidx.recyclerview.widget.DiffUtil
import org.fossify.gallery.models.Directory
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import org.fossify.gallery.models.ThumbnailSection

/** In-place list updates for library crawl refreshes. */
object ThumbnailListDiffUtil {
    fun diffDirectories(old: List<Directory>, new: List<Directory>): DiffUtil.DiffResult {
        return DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = new.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int) = old[oldPos].path == new[newPos].path
            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val a = old[oldPos]
                val b = new[newPos]
                return a.name == b.name &&
                    a.tmb == b.tmb &&
                    a.mediaCnt == b.mediaCnt &&
                    a.modified == b.modified &&
                    a.taken == b.taken &&
                    a.size == b.size &&
                    a.types == b.types &&
                    a.sortValue == b.sortValue
            }
        })
    }

    fun diffMedia(old: List<ThumbnailItem>, new: List<ThumbnailItem>): DiffUtil.DiffResult {
        return DiffUtil.calculateDiff(object : DiffUtil.Callback() {
            override fun getOldListSize() = old.size
            override fun getNewListSize() = new.size
            override fun areItemsTheSame(oldPos: Int, newPos: Int): Boolean {
                val o = old[oldPos]
                val n = new[newPos]
                return when {
                    o is ThumbnailSection && n is ThumbnailSection -> o.title == n.title
                    o is Medium && n is Medium -> o.path == n.path
                    else -> false
                }
            }

            override fun areContentsTheSame(oldPos: Int, newPos: Int): Boolean {
                val o = old[oldPos]
                val n = new[newPos]
                return when {
                    o is ThumbnailSection && n is ThumbnailSection -> o.title == n.title
                    o is Medium && n is Medium ->
                        o.name == n.name &&
                            o.modified == n.modified &&
                            o.taken == n.taken &&
                            o.size == n.size &&
                            o.type == n.type &&
                            o.exifRating == n.exifRating &&
                            o.videoDuration == n.videoDuration &&
                            o.deletedTS == n.deletedTS
                    else -> false
                }
            }
        })
    }
}
