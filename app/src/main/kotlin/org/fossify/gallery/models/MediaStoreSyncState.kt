package org.fossify.gallery.models

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

/** Last committed MediaStore crawl per external volume. */
@Entity(tableName = "media_store_sync")
data class MediaStoreSyncState(
    @PrimaryKey @ColumnInfo(name = "volume_name") var volumeName: String,
    /** `MediaStore.getVersion(context, volume)`; a different value means MediaStore was rebuilt. */
    @ColumnInfo(name = "version") var version: String,
    @ColumnInfo(name = "generation") var generation: Long,
)
