package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey
import org.fossify.gallery.helpers.BytesDateStatus
import org.fossify.gallery.helpers.HiddenReason
import org.fossify.gallery.helpers.PresenceState

/**
 * One row per media file. Every column group is written by a single source and never filled in from another one;
 * [org.fossify.gallery.helpers.MediaFileResolver] merges them when a value is shown.
 *
 * Times are epoch milliseconds, except [msDateTaken], which keeps the raw MediaStore value (seconds or milliseconds).
 */
@Entity(
    tableName = "media_files",
    indices = [
        Index(value = ["full_path"], unique = true),
        Index(value = ["parent_path", "deleted_ts"]),
        Index(value = ["metadata_dirty"]),
    ]
)
data class MediaFile(
    @PrimaryKey(autoGenerate = true) @ColumnInfo(name = "id") var id: Long? = null,
    @ColumnInfo(name = "full_path") var fullPath: String,
    @ColumnInfo(name = "filename") var filename: String,
    @ColumnInfo(name = "parent_path") var parentPath: String,
    @ColumnInfo(name = "type") var type: Int,
    @ColumnInfo(name = "deleted_ts") var deletedTs: Long = 0L,
    /** Set only for recycle-bin rows: where the file lived before it was binned. */
    @ColumnInfo(name = "original_path") var originalPath: String = "",
    @ColumnInfo(name = "hidden_reason") var hiddenReason: Int = HiddenReason.NONE,

    @ColumnInfo(name = "ms_id") var msId: Long = 0L,
    @ColumnInfo(name = "ms_size") var msSize: Long = 0L,
    @ColumnInfo(name = "ms_date_modified") var msDateModified: Long = 0L,
    @ColumnInfo(name = "ms_date_taken") var msDateTaken: Long = 0L,
    @ColumnInfo(name = "ms_generation_modified") var msGenerationModified: Long = 0L,
    @ColumnInfo(name = "ms_duration") var msDuration: Long = 0L,
    @ColumnInfo(name = "ms_is_pending") var msIsPending: Boolean = false,
    @ColumnInfo(name = "ms_is_trashed") var msIsTrashed: Boolean = false,
    @ColumnInfo(name = "ms_state") var msState: Int = PresenceState.UNKNOWN,
    @ColumnInfo(name = "ms_checked_at") var msCheckedAt: Long = 0L,

    @ColumnInfo(name = "fs_size") var fsSize: Long = 0L,
    @ColumnInfo(name = "fs_mtime_ms") var fsMtimeMs: Long = 0L,
    @ColumnInfo(name = "fs_ctime_ms") var fsCtimeMs: Long = 0L,
    @ColumnInfo(name = "fs_inode") var fsInode: Long = 0L,
    @ColumnInfo(name = "fs_state") var fsState: Int = PresenceState.UNKNOWN,
    @ColumnInfo(name = "fs_checked_at") var fsCheckedAt: Long = 0L,

    @ColumnInfo(name = "bytes_date_taken") var bytesDateTaken: Long = 0L,
    @ColumnInfo(name = "bytes_date_taken_status") var bytesDateTakenStatus: Int = BytesDateStatus.UNREAD,
    @ColumnInfo(name = "xmp_rating") var xmpRating: Int = 0,
    /** Newline-separated `dc:subject` tags, see [MediaMetadata.encodeTags]. */
    @ColumnInfo(name = "xmp_tags") var xmpTags: String = "",
    @ColumnInfo(name = "bytes_video_duration") var bytesVideoDuration: Long = 0L,

    @ColumnInfo(name = "bytes_read_size") var bytesReadSize: Long = 0L,
    @ColumnInfo(name = "bytes_read_mtime_ms") var bytesReadMtimeMs: Long = 0L,
    @ColumnInfo(name = "bytes_read_ctime_ms") var bytesReadCtimeMs: Long = 0L,
    @ColumnInfo(name = "bytes_read_inode") var bytesReadInode: Long = 0L,

    @ColumnInfo(name = "filename_date_taken") var filenameDateTaken: Long = 0L,

    @ColumnInfo(name = "metadata_dirty") var metadataDirty: Boolean = true,
)
