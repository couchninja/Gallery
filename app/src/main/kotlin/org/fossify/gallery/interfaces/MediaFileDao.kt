package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import org.fossify.gallery.models.MediaFile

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

    @Query("SELECT * FROM media_files WHERE deleted_ts = 0 AND parent_path = :parentPath COLLATE NOCASE")
    fun getActiveInFolder(parentPath: String): List<MediaFile>

    @Query("SELECT * FROM media_files WHERE deleted_ts != 0")
    fun getBinned(): List<MediaFile>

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
}
