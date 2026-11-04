package org.fossify.gallery.helpers

import android.os.Environment
import java.io.File

/** Caches `Environment.getExternalStorageState` per `/storage/<volume>` root for one crawl run. */
class VolumeState {
    private val mountedByRoot = HashMap<String, Boolean>()

    fun isMounted(path: String): Boolean {
        val root = rootOf(path) ?: return true
        return mountedByRoot.getOrPut(root) {
            try {
                Environment.getExternalStorageState(File(root)) == Environment.MEDIA_MOUNTED
            } catch (_: Exception) {
                false
            }
        }
    }

    private fun rootOf(path: String): String? {
        if (!path.startsWith("/storage/")) {
            return null
        }
        val segments = path.split('/')
        return if (segments.getOrNull(2) == "emulated") {
            segments.take(4).joinToString("/")
        } else {
            segments.take(3).joinToString("/")
        }
    }
}
