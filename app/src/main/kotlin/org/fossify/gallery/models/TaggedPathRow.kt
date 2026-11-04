package org.fossify.gallery.models

import androidx.room.ColumnInfo

data class TaggedPathRow(
    @ColumnInfo(name = "full_path") val fullPath: String,
    @ColumnInfo(name = "xmp_tags") val xmpTags: String,
)
