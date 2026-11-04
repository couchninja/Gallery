package org.fossify.gallery.helpers

import android.content.Context
import android.media.MediaScannerConnection
import org.fossify.commons.helpers.isRPlus
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Best-effort `MediaScannerConnection.scanFile` hints. MediaStore is never the source of truth: the scanner skips files
 * whose size and mtime are unchanged, and on Android 11+ FUSE already rescans files when their writer closes them.
 */
object MediaStoreNudger {
    private const val BATCH_SIZE = 100

    /** Path to the mtime it was last nudged for, so a lagging file is nudged at most once per change. */
    private val nudged = ConcurrentHashMap<String, Long>()

    /** After our own writes; only needed before Android 11, where nothing rescans the file for us. */
    fun afterOwnWrite(context: Context, paths: Collection<String>) {
        if (!isRPlus()) {
            nudge(context, paths)
        }
    }

    /** For files whose size or mtime on disk disagree with MediaStore. */
    fun forLagging(context: Context, paths: Collection<String>) {
        nudge(context, paths)
    }

    private fun nudge(context: Context, paths: Collection<String>) {
        val toScan = paths.filter { path ->
            val mtime = File(path).lastModified()
            nudged.put(path.lowercase(), mtime) != mtime
        }
        toScan.chunked(BATCH_SIZE).forEach { batch ->
            MediaScannerConnection.scanFile(context.applicationContext, batch.toTypedArray(), null) { path, uri ->
                if (uri == null && path != null) {
                    nudged.remove(path.lowercase())
                }
            }
        }
    }
}
