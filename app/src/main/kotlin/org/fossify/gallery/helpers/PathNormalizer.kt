package org.fossify.gallery.helpers

/**
 * Turns known aliases of the primary volume into the canonical `/storage/emulated/0` form. Symlinks are not resolved,
 * because that would cost an extra syscall per file.
 */
object PathNormalizer {
    private const val PRIMARY = "/storage/emulated/0"
    private val PRIMARY_ALIASES = listOf("/sdcard", "/storage/self/primary", "/mnt/sdcard")
    private val MULTIPLE_SLASHES = Regex("/{2,}")

    fun normalize(path: String): String {
        if (path.isEmpty()) {
            return path
        }

        var result = path.replace(MULTIPLE_SLASHES, "/")
        if (result.length > 1) {
            result = result.trimEnd('/')
        }

        for (alias in PRIMARY_ALIASES) {
            if (result == alias || result.startsWith("$alias/")) {
                return PRIMARY + result.substring(alias.length)
            }
        }
        return result
    }
}
