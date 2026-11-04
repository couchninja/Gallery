package org.fossify.gallery.helpers

import android.os.Build
import android.system.Os
import org.fossify.gallery.models.MediaFile

/** The parts of `stat(2)` the crawlers and the metadata reader compare. Times are epoch milliseconds. */
data class FileStat(val size: Long, val mtimeMs: Long, val ctimeMs: Long, val inode: Long) {
    companion object {
        fun read(path: String): FileStat? {
            return try {
                val st = Os.stat(path)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                    FileStat(
                        size = st.st_size,
                        mtimeMs = st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L,
                        ctimeMs = st.st_ctim.tv_sec * 1000L + st.st_ctim.tv_nsec / 1_000_000L,
                        inode = st.st_ino,
                    )
                } else {
                    FileStat(st.st_size, st.st_mtime * 1000L, st.st_ctime * 1000L, st.st_ino)
                }
            } catch (_: Exception) {
                null
            }
        }
    }
}

fun MediaFile.fsStat() = FileStat(fsSize, fsMtimeMs, fsCtimeMs, fsInode)

fun MediaFile.bytesReadStat() = FileStat(bytesReadSize, bytesReadMtimeMs, bytesReadCtimeMs, bytesReadInode)

fun MediaFile.applyFsStat(stat: FileStat) {
    fsSize = stat.size
    fsMtimeMs = stat.mtimeMs
    fsCtimeMs = stat.ctimeMs
    fsInode = stat.inode
}

fun MediaFile.applyBytesReadStat(stat: FileStat) {
    bytesReadSize = stat.size
    bytesReadMtimeMs = stat.mtimeMs
    bytesReadCtimeMs = stat.ctimeMs
    bytesReadInode = stat.inode
}
