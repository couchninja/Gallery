package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile

/** One MediaStore cursor row, with `DATE_MODIFIED` already in milliseconds. */
data class MediaStoreRecord(
    val id: Long,
    val path: String,
    val size: Long,
    val dateModifiedMs: Long,
    val dateTaken: Long,
    val durationMs: Long,
    val generationModified: Long,
    val isPending: Boolean,
    val isTrashed: Boolean,
)

object ChangeDetection {
    /**
     * Size, mtime, ctime and inode are compared on every volume. ctime catches external edits that put mtime back
     * (ExifTool `-P`, digiKam "keep timestamp"), and the inode catches apps that save to a temp file and rename it over
     * the original. Accepted cost: FAT/exFAT SD cards get new inode numbers on every mount, so a remount rereads the
     * card, and chmod/chown bump ctime.
     */
    fun fsChanged(row: MediaFile, stat: FileStat): Boolean = row.fsStat() != stat

    fun mediaStoreChanged(row: MediaFile, record: MediaStoreRecord): Boolean {
        return row.msId != record.id ||
            row.msSize != record.size ||
            row.msDateModified != record.dateModifiedMs ||
            record.generationModified > row.msGenerationModified
    }

    /** True when the file still looks exactly like it did when its bytes were last read. */
    fun matchesBytesRead(row: MediaFile, stat: FileStat): Boolean = row.bytesReadStat() == stat

    /** Size or mtime differ between the sources; the MediaStore scanner compares only those two. */
    fun mediaStoreLagsFilesystem(row: MediaFile): Boolean {
        if (row.fsState != PresenceState.PRESENT || row.msState != PresenceState.PRESENT) {
            return false
        }
        return row.fsSize != row.msSize || row.fsMtimeMs / 1000L != row.msDateModified / 1000L
    }

    /**
     * MediaStore `IS_PENDING` only counts while `DATE_EXPIRES` is in the future. A real pending insert gets an expiry
     * (about a week out) and MediaStore deletes it if the writer never finishes. Some apps leave rows with
     * `IS_PENDING = 1`, no expiry, and empty size/date even though the file on disk is complete. WhatsApp does this for
     * thousands of files in its `.nomedia` folders (`Private`, `Sent`, `Stickers`), and because those folders are never
     * rescanned the flag never clears. Trusting it would hide those files from grids and the metadata reader forever.
     */
    fun isActivelyPending(isPendingFlag: Boolean, dateExpiresSec: Long, nowMs: Long): Boolean =
        isPendingFlag && dateExpiresSec * 1000L > nowMs
}
