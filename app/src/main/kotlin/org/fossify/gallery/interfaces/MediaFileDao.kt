package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import org.fossify.gallery.models.MediaFile
import org.fossify.gallery.models.MediaFileListRow
import org.fossify.gallery.models.TaggedPathRow

@Dao
interface MediaFileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(rows: List<MediaFile>)

    @Update
    fun updateAll(rows: List<MediaFile>)

    @Transaction
    fun writeBatch(inserts: List<MediaFile>, updates: List<MediaFile>) {
        if (inserts.isNotEmpty()) {
            insertAll(inserts)
        }
        if (updates.isNotEmpty()) {
            updateAll(updates)
        }
    }

    @Query("SELECT * FROM media_files WHERE full_path = :path COLLATE NOCASE LIMIT 1")
    fun getByPath(path: String): MediaFile?

    @Query("SELECT * FROM media_files WHERE full_path COLLATE NOCASE IN (:paths)")
    fun getByPaths(paths: List<String>): List<MediaFile>

    @Query("SELECT * FROM media_files WHERE parent_path = :parentPath COLLATE NOCASE")
    fun getFromParent(parentPath: String): List<MediaFile>

    @Query("SELECT * FROM media_files")
    fun getAll(): List<MediaFile>

    @Query("SELECT * FROM media_files WHERE deleted_ts = 0")
    fun getActive(): List<MediaFile>

    @Query(
        """SELECT id, full_path, filename, parent_path, type, deleted_ts, original_path, hidden_reason,
        ms_id, ms_size, ms_date_modified, ms_date_taken, ms_duration, ms_is_pending, ms_is_trashed, ms_state,
        fs_size, fs_mtime_ms, fs_state, bytes_date_taken, bytes_date_taken_status, xmp_rating, filename_date_taken,
        bytes_video_duration FROM media_files WHERE deleted_ts = 0"""
    )
    fun getActiveListRows(): List<MediaFileListRow>

    @Query("SELECT * FROM media_files WHERE deleted_ts = 0 AND parent_path = :parentPath COLLATE NOCASE")
    fun getActiveInFolder(parentPath: String): List<MediaFile>

    @Query(
        """SELECT id, full_path, filename, parent_path, type, deleted_ts, original_path, hidden_reason,
        ms_id, ms_size, ms_date_modified, ms_date_taken, ms_duration, ms_is_pending, ms_is_trashed, ms_state,
        fs_size, fs_mtime_ms, fs_state, bytes_date_taken, bytes_date_taken_status, xmp_rating, filename_date_taken,
        bytes_video_duration FROM media_files WHERE deleted_ts = 0 AND parent_path = :parentPath COLLATE NOCASE"""
    )
    fun getActiveInFolderListRows(parentPath: String): List<MediaFileListRow>

    @Query("SELECT * FROM media_files WHERE deleted_ts != 0")
    fun getBinned(): List<MediaFile>

    @Query(
        """SELECT id, full_path, filename, parent_path, type, deleted_ts, original_path, hidden_reason,
        ms_id, ms_size, ms_date_modified, ms_date_taken, ms_duration, ms_is_pending, ms_is_trashed, ms_state,
        fs_size, fs_mtime_ms, fs_state, bytes_date_taken, bytes_date_taken_status, xmp_rating, filename_date_taken,
        bytes_video_duration FROM media_files WHERE deleted_ts != 0"""
    )
    fun getBinnedListRows(): List<MediaFileListRow>

    @Query("SELECT * FROM media_files WHERE deleted_ts != 0 AND deleted_ts < :beforeTs")
    fun getBinnedOlderThan(beforeTs: Long): List<MediaFile>

    @Query("UPDATE media_files SET ms_state = :state, ms_checked_at = :checkedAt WHERE id IN (:ids)")
    fun setMediaStoreState(ids: List<Long>, state: Int, checkedAt: Long)

    @Query("UPDATE media_files SET fs_state = :state, fs_checked_at = :checkedAt WHERE id IN (:ids)")
    fun setFilesystemState(ids: List<Long>, state: Int, checkedAt: Long)

    @Query("UPDATE media_files SET hidden_reason = :reason WHERE parent_path = :parentPath COLLATE NOCASE")
    fun setHiddenReasonForFolder(parentPath: String, reason: Int)

    /** See [org.fossify.gallery.helpers.PresenceRules.isDeletable]. */
    @Query("DELETE FROM media_files WHERE fs_state = 2 AND ms_state != 1")
    fun deleteGone(): Int

    @Query("DELETE FROM media_files WHERE full_path = :path COLLATE NOCASE")
    fun deleteByPath(path: String)

    @Query("SELECT DISTINCT parent_path FROM media_files WHERE deleted_ts = 0")
    fun getActiveFolders(): List<String>

    /** Order matches [org.fossify.gallery.helpers.MetadataReadPolicy.priority], with [openFolder] first. */
    @Query(
        """SELECT * FROM media_files WHERE metadata_dirty = 1 AND ms_is_pending = 0 AND fs_state != 2
        ORDER BY (parent_path = :openFolder COLLATE NOCASE) DESC,
            CASE WHEN type = 2 THEN 2 WHEN lower(filename) LIKE '%.jpg' OR lower(filename) LIKE '%.jpeg' THEN 0 ELSE 1 END
        LIMIT :limit"""
    )
    fun getDirty(openFolder: String, limit: Int): List<MediaFile>

    @Query("SELECT COUNT(*) FROM media_files WHERE metadata_dirty = 1 AND ms_is_pending = 0 AND fs_state != 2")
    fun countDirty(): Int

    @Query("SELECT COUNT(*) FROM media_files WHERE ms_is_pending = 1 AND deleted_ts = 0")
    fun countPending(): Int

    @Query("SELECT full_path, xmp_tags FROM media_files WHERE xmp_tags != ''")
    fun getTaggedPathsAndTags(): List<TaggedPathRow>

    @Query("SELECT COUNT(*) FROM media_files WHERE deleted_ts = 0")
    fun countActive(): Int

    /**
     * Commits a read only if the `bytes_read_*` snapshot is still the one the read started from, so an in-app rating or tag
     * write that landed meanwhile is not overwritten.
     */
    @Query(
        """UPDATE media_files SET bytes_date_taken = :dateTaken, bytes_date_taken_status = :dateStatus,
            xmp_rating = :rating, xmp_tags = :tags, bytes_video_duration = :videoDuration,
            bytes_read_size = :size, bytes_read_mtime_ms = :mtimeMs, bytes_read_ctime_ms = :ctimeMs, bytes_read_inode = :inode,
            metadata_dirty = 0
        WHERE id = :id AND bytes_read_size = :prevSize AND bytes_read_mtime_ms = :prevMtimeMs
            AND bytes_read_ctime_ms = :prevCtimeMs AND bytes_read_inode = :prevInode"""
    )
    fun commitRead(
        id: Long,
        dateTaken: Long,
        dateStatus: Int,
        rating: Int,
        tags: String,
        videoDuration: Long,
        size: Long,
        mtimeMs: Long,
        ctimeMs: Long,
        inode: Long,
        prevSize: Long,
        prevMtimeMs: Long,
        prevCtimeMs: Long,
        prevInode: Long,
    ): Int

    @Query("UPDATE media_files SET metadata_dirty = 0 WHERE id = :id")
    fun clearDirty(id: Long)
}
