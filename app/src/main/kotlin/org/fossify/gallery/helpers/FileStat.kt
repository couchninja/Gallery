package org.fossify.gallery.helpers

import android.os.Build
import android.system.ErrnoException
import android.system.Os
import android.system.OsConstants
import org.fossify.gallery.models.MediaFile

/** The parts of `stat(2)` the crawlers and the metadata reader compare. Times are epoch milliseconds. */
data class FileStat(val size: Long, val mtimeMs: Long, val ctimeMs: Long, val inode: Long) {
    sealed class Lookup {
        data class Found(val stat: FileStat) : Lookup()
        object Missing : Lookup()
        /** Permission or I/O error: says nothing about whether the file exists. */
        object Unreadable : Lookup()
    }

    companion object {
        fun read(path: String): FileStat? = (lookup(path) as? Lookup.Found)?.stat

        fun lookup(path: String): Lookup {
            return try {
                Lookup.Found(statOrThrow(path))
            } catch (e: ErrnoException) {
                if (e.errno == OsConstants.ENOENT || e.errno == OsConstants.ENOTDIR) Lookup.Missing else Lookup.Unreadable
            } catch (_: Exception) {
                Lookup.Unreadable
            }
        }

        private fun statOrThrow(path: String): FileStat {
            val st = Os.stat(path)
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                FileStat(
                    size = st.st_size,
                    mtimeMs = st.st_mtim.tv_sec * 1000L + st.st_mtim.tv_nsec / 1_000_000L,
                    ctimeMs = st.st_ctim.tv_sec * 1000L + st.st_ctim.tv_nsec / 1_000_000L,
                    inode = st.st_ino,
                )
            } else {
                FileStat(st.st_size, st.st_mtime * 1000L, st.st_ctime * 1000L, st.st_ino)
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
