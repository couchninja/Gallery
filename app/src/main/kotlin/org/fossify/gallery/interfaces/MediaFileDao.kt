package org.fossify.gallery.interfaces

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import org.fossify.gallery.models.MediaFile

@Dao
interface MediaFileDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    fun insertAll(rows: List<MediaFile>)

    @Update
    fun updateAll(rows: List<MediaFile>)

    @Query("SELECT * FROM media_files WHERE full_path = :path COLLATE NOCASE LIMIT 1")
    fun getByPath(path: String): MediaFile?

    @Query("SELECT * FROM media_files WHERE parent_path = :parentPath COLLATE NOCASE")
    fun getFromParent(parentPath: String): List<MediaFile>

    @Query("SELECT * FROM media_files")
    fun getAll(): List<MediaFile>

    @Query("DELETE FROM media_files WHERE full_path = :path COLLATE NOCASE")
    fun deleteByPath(path: String)
}
