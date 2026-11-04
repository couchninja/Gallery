package org.fossify.gallery.databases

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import org.fossify.gallery.interfaces.*
import org.fossify.gallery.models.*

@Database(
    entities = [
        Directory::class,
        Medium::class,
        Widget::class,
        MediaMetadata::class,
        MediaFile::class,
        MediaStoreSyncState::class,
    ],
    version = 16,
    exportSchema = true,
)
abstract class GalleryDatabase : RoomDatabase() {

    abstract fun DirectoryDao(): DirectoryDao

    abstract fun MediumDao(): MediumDao

    abstract fun WidgetsDao(): WidgetsDao

    abstract fun MediaMetadataDao(): MediaMetadataDao

    abstract fun MediaFileDao(): MediaFileDao

    abstract fun MediaStoreSyncDao(): MediaStoreSyncDao

    companion object {
        private var db: GalleryDatabase? = null

        fun getInstance(context: Context): GalleryDatabase {
            if (db == null) {
                synchronized(GalleryDatabase::class) {
                    if (db == null) {
                        db = Room.databaseBuilder(context.applicationContext, GalleryDatabase::class.java, "gallery.db")
                            .fallbackToDestructiveMigration()
                            .addMigrations(RebuildMigration(14), RebuildMigration(15))
                            .build()
                    }
                }
            }
            return db!!
        }

        fun destroyInstance() {
            if (db?.isOpen == true) {
                db?.close()
            }
            db = null
        }

        /**
         * Everything except `widgets` is a cache of what is on disk, so upgrades drop those tables and the crawlers refill
         * them. The statements match the exported schema in `app/schemas`.
         */
        private class RebuildMigration(from: Int) : Migration(from, DATABASE_VERSION) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val tables = ArrayList<String>()
                val keep = "'widgets', 'android_metadata', 'room_master_table'"
                db.query("SELECT name FROM sqlite_master WHERE type = 'table' AND name NOT LIKE 'sqlite_%' AND name NOT IN ($keep)")
                    .use { cursor ->
                        while (cursor.moveToNext()) {
                            tables.add(cursor.getString(0))
                        }
                    }
                tables.forEach { db.execSQL("DROP TABLE IF EXISTS `$it`") }
                REBUILD_STATEMENTS.forEach { db.execSQL(it) }
            }
        }

        private const val DATABASE_VERSION = 16

        private val REBUILD_STATEMENTS = listOf(
            "CREATE TABLE IF NOT EXISTS `directories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, `path` TEXT NOT NULL, " +
                "`thumbnail` TEXT NOT NULL, `filename` TEXT NOT NULL, `media_count` INTEGER NOT NULL, " +
                "`last_modified` INTEGER NOT NULL, `date_taken` INTEGER NOT NULL, `size` INTEGER NOT NULL, " +
                "`location` INTEGER NOT NULL, `media_types` INTEGER NOT NULL, `sort_value` TEXT NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_directories_path` ON `directories` (`path`)",
            "CREATE TABLE IF NOT EXISTS `media` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, `filename` TEXT NOT NULL, " +
                "`full_path` TEXT NOT NULL, `parent_path` TEXT NOT NULL, `last_modified` INTEGER NOT NULL, " +
                "`date_taken` INTEGER NOT NULL, `size` INTEGER NOT NULL, `type` INTEGER NOT NULL, " +
                "`video_duration` INTEGER NOT NULL, `deleted_ts` INTEGER NOT NULL, `media_store_id` INTEGER NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_media_full_path` ON `media` (`full_path`)",
            "CREATE TABLE IF NOT EXISTS `media_metadata` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, " +
                "`full_path` TEXT NOT NULL, `filename` TEXT NOT NULL, `parent_path` TEXT NOT NULL, " +
                "`last_modified` INTEGER NOT NULL, `date_taken` INTEGER NOT NULL, `date_taken_source` INTEGER NOT NULL, " +
                "`last_fixed` INTEGER NOT NULL, `rating` INTEGER NOT NULL, `tags` TEXT NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_media_metadata_full_path` ON `media_metadata` (`full_path`)",
            "CREATE TABLE IF NOT EXISTS `media_files` (`id` INTEGER PRIMARY KEY AUTOINCREMENT, `full_path` TEXT NOT NULL, " +
                "`filename` TEXT NOT NULL, `parent_path` TEXT NOT NULL, `type` INTEGER NOT NULL, " +
                "`deleted_ts` INTEGER NOT NULL, `original_path` TEXT NOT NULL, `hidden_reason` INTEGER NOT NULL, " +
                "`ms_id` INTEGER NOT NULL, `ms_size` INTEGER NOT NULL, `ms_date_modified` INTEGER NOT NULL, " +
                "`ms_date_taken` INTEGER NOT NULL, `ms_generation_modified` INTEGER NOT NULL, `ms_duration` INTEGER NOT NULL, " +
                "`ms_is_pending` INTEGER NOT NULL, `ms_is_trashed` INTEGER NOT NULL, `ms_state` INTEGER NOT NULL, " +
                "`ms_checked_at` INTEGER NOT NULL, `fs_size` INTEGER NOT NULL, `fs_mtime_ms` INTEGER NOT NULL, " +
                "`fs_ctime_ms` INTEGER NOT NULL, `fs_inode` INTEGER NOT NULL, `fs_state` INTEGER NOT NULL, " +
                "`fs_checked_at` INTEGER NOT NULL, `bytes_date_taken` INTEGER NOT NULL, " +
                "`bytes_date_taken_status` INTEGER NOT NULL, `xmp_rating` INTEGER NOT NULL, `xmp_tags` TEXT NOT NULL, " +
                "`bytes_video_duration` INTEGER NOT NULL, `bytes_read_size` INTEGER NOT NULL, " +
                "`bytes_read_mtime_ms` INTEGER NOT NULL, `bytes_read_ctime_ms` INTEGER NOT NULL, " +
                "`bytes_read_inode` INTEGER NOT NULL, `filename_date_taken` INTEGER NOT NULL, " +
                "`metadata_dirty` INTEGER NOT NULL)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_media_files_full_path` ON `media_files` (`full_path`)",
            "CREATE INDEX IF NOT EXISTS `index_media_files_parent_path_deleted_ts` ON `media_files` (`parent_path`, " +
                "`deleted_ts`)",
            "CREATE INDEX IF NOT EXISTS `index_media_files_metadata_dirty` ON `media_files` (`metadata_dirty`)",
            "CREATE TABLE IF NOT EXISTS `media_store_sync` (`volume_name` TEXT NOT NULL, `version` TEXT NOT NULL, " +
                "`generation` INTEGER NOT NULL, PRIMARY KEY(`volume_name`))",
        )
    }
}
