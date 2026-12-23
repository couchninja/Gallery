package org.fossify.gallery.helpers

import android.content.Context
import androidx.annotation.IdRes
import androidx.annotation.StringRes
import org.fossify.gallery.R
import org.fossify.gallery.extensions.config
import org.fossify.gallery.models.Medium
import org.fossify.gallery.models.ThumbnailItem
import java.util.Locale

enum class ThumbnailGridView(
    val storageId: String,
    @IdRes val menuItemId: Int,
    @StringRes val labelRes: Int,
    val iconRes: Int,
) {
    ALL(
        storageId = "all",
        menuItemId = R.id.thumbnail_view_all,
        labelRes = R.string.thumbnail_grid_view_all,
        iconRes = org.fossify.commons.R.drawable.ic_apps_vector,
    ),
    UNRATED(
        storageId = "unrated",
        menuItemId = R.id.thumbnail_view_unrated,
        labelRes = R.string.thumbnail_grid_view_unrated,
        iconRes = org.fossify.commons.R.drawable.ic_star_outline_vector,
    ),
    VIDEOS(
        storageId = "videos",
        menuItemId = R.id.thumbnail_view_videos,
        labelRes = R.string.thumbnail_grid_view_videos,
        iconRes = R.drawable.ic_videos_nav_vector,
    ),
    TOP_RATED(
        storageId = "top_rated",
        menuItemId = R.id.thumbnail_view_top_rated,
        labelRes = R.string.thumbnail_grid_view_top_rated,
        iconRes = org.fossify.commons.R.drawable.ic_star_vector,
    ),
    TAGS(
        storageId = "tags",
        menuItemId = R.id.thumbnail_view_tags,
        labelRes = R.string.thumbnail_grid_view_tags,
        iconRes = R.drawable.ic_xmp_tags_nav_vector,
    ),
    CARDS(
        storageId = "cards",
        menuItemId = R.id.thumbnail_view_cards,
        labelRes = R.string.thumbnail_grid_view_cards,
        iconRes = R.drawable.ic_cards_vector,
    ),
    AH(
        storageId = "ah",
        menuItemId = R.id.thumbnail_view_ah,
        labelRes = R.string.thumbnail_grid_view_ah,
        iconRes = R.drawable.ic_cards_vector,
    ),
    FAVORITES(
        storageId = "favorites",
        menuItemId = R.id.thumbnail_view_favorites,
        labelRes = R.string.thumbnail_grid_view_favorites,
        iconRes = R.drawable.ic_xmp_tag_favorite_nav_vector,
    ),
    RECYCLE_BIN(
        storageId = "recycle_bin",
        menuItemId = R.id.thumbnail_view_recycle_bin,
        labelRes = org.fossify.commons.R.string.recycle_bin,
        iconRes = org.fossify.commons.R.drawable.ic_delete_vector,
    ),
    ;

    fun matchesMedium(medium: Medium, stickyUnratedPaths: Set<String>?, selectedTagPaths: Set<String>?): Boolean {
        return when (this) {
            ALL -> true
            UNRATED -> {
                if (stickyUnratedPaths != null) {
                    medium.path in stickyUnratedPaths
                } else {
                    medium.isJpeg() && medium.exifRating == 0
                }
            }
            VIDEOS -> medium.isVideo()
            TOP_RATED -> medium.isJpeg() && medium.exifRating >= 4
            TAGS -> selectedTagPaths != null && medium.path in selectedTagPaths
            CARDS -> mediumHasCardTag(medium)
            FAVORITES -> mediumHasFavoriteTag(medium)
            AH -> mediumHasAhTag(medium)
            RECYCLE_BIN -> true
        }
    }

    private fun mediumHasCardTag(medium: Medium): Boolean {
        return XmpTagDisplay.mediumHasCardTag(XmpTagIndex.getTags(medium.path))
    }

    private fun mediumHasFavoriteTag(medium: Medium): Boolean {
        return XmpTagDisplay.mediumHasFavoriteTag(XmpTagIndex.getTags(medium.path))
    }

    private fun mediumHasAhTag(medium: Medium): Boolean {
        return XmpTagDisplay.mediumHasAhTag(XmpTagIndex.getTags(medium.path))
    }

    companion object {
        val defaultOrder: List<ThumbnailGridView> = entries

        fun fromStorageId(id: String): ThumbnailGridView {
            return entries.firstOrNull { it.storageId == id } ?: ALL
        }

        fun fromMenuItemId(@IdRes itemId: Int): ThumbnailGridView? {
            return entries.firstOrNull { it.menuItemId == itemId }
        }
    }
}

object ThumbnailGridViewConfig {
    private const val ORDER_SEPARATOR = "|"

    fun getViewsInOrder(context: Context): List<ThumbnailGridView> {
        val config = context.config
        val hiddenIds = config.hiddenThumbnailGridViews
            .split(ORDER_SEPARATOR)
            .filter { it.isNotEmpty() }
            .toSet()
        val savedOrder = config.thumbnailGridViewOrder
            .split(ORDER_SEPARATOR)
            .mapNotNull { token ->
                ThumbnailGridView.entries.firstOrNull { it.storageId == token }
            }
        val base = if (savedOrder.isEmpty()) {
            ThumbnailGridView.defaultOrder
        } else {
            (savedOrder + ThumbnailGridView.defaultOrder.filter { it !in savedOrder }).distinct()
        }
        val hiddenViews = hiddenIds.mapNotNull { id ->
            ThumbnailGridView.entries.firstOrNull { it.storageId == id }
        }
        return (base + hiddenViews.filter { it !in base }).distinct()
    }

    fun getVisibleViewsInOrder(context: Context): List<ThumbnailGridView> = getViewsInOrder(context)

    fun saveViewOrder(context: Context, viewsInOrder: List<ThumbnailGridView>) {
        context.config.thumbnailGridViewOrder = viewsInOrder.joinToString(ORDER_SEPARATOR) { it.storageId }
        context.config.hiddenThumbnailGridViews = ""
    }

    fun getSelectedView(context: Context, folderKey: String): ThumbnailGridView {
        val view = ThumbnailGridView.fromStorageId(context.config.getThumbnailGridView(folderKey))
        // Tags view needs a session tag choice and is never restored from settings.
        return if (view == ThumbnailGridView.TAGS) ThumbnailGridView.ALL else view
    }

    fun setSelectedView(context: Context, folderKey: String, view: ThumbnailGridView) {
        context.config.setThumbnailGridView(folderKey, view.storageId)
    }

    fun resetAllPhotosGridToAll(context: Context) {
        setSelectedView(context, SHOW_ALL, ThumbnailGridView.ALL)
    }
}

fun filterMediaForThumbnailGridView(
    rawMedia: List<ThumbnailItem>,
    view: ThumbnailGridView,
    stickyUnratedPaths: Set<String>?,
    selectedTag: String? = null,
    showPrivateTagged: Boolean = false,
): ArrayList<Medium> {
    val selectedTagPaths = if (view == ThumbnailGridView.TAGS) {
        selectedTag?.takeIf { it.isNotEmpty() }?.let { XmpTagIndex.getPathsWithTag(it) }
    } else {
        null
    }
    val result = ArrayList<Medium>(rawMedia.size)
    for (item in rawMedia) {
        if (item !is Medium) {
            continue
        }
        if (!showPrivateTagged && PrivateTaggedMedia.hasPrivateTag(item)) {
            continue
        }
        if (view.matchesMedium(item, stickyUnratedPaths, selectedTagPaths)) {
            result.add(item)
        }
    }
    return result
}

fun folderKeyForThumbnailGridViews(path: String, showAll: Boolean): String {
    return if (showAll || path.isEmpty()) {
        SHOW_ALL
    } else {
        path.lowercase(Locale.getDefault())
    }
}

fun isRecycleBinThumbnailGrid(showAll: Boolean, mediaPath: String, view: ThumbnailGridView): Boolean {
    return showAll && mediaPath.isEmpty() && view == ThumbnailGridView.RECYCLE_BIN
}

/** Folder path passed to media cache helpers and [org.fossify.gallery.helpers.MediaFileQuery]. */
fun thumbnailGridMediaFetchPath(showAll: Boolean, mediaPath: String, view: ThumbnailGridView): String {
    return when {
        isRecycleBinThumbnailGrid(showAll, mediaPath, view) -> RECYCLE_BIN
        showAll && mediaPath.isEmpty() -> ""
        else -> mediaPath
    }
}

fun thumbnailGridMediaFetchShowAll(showAll: Boolean, mediaPath: String, view: ThumbnailGridView): Boolean {
    return showAll && mediaPath.isEmpty() && view != ThumbnailGridView.RECYCLE_BIN
}
