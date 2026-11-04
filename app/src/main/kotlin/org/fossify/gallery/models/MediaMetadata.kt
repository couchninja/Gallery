package org.fossify.gallery.models

/** Ephemeral metadata DTO and newline-separated XMP tag encoding (not persisted in its own table). */
data class MediaMetadata(
    var id: Int? = null,
    var fullPath: String = "",
    var filename: String = "",
    var parentPath: String = "",
    var lastModified: Long = 0L,
    var dateTaken: Long = 0L,
    var dateTakenSource: Int = 0,
    var lastFixed: Int = 0,
    var rating: Int = 0,
    /** Newline-separated `dc:subject` tags. */
    var tags: String = "",
) {
    fun tagList(): List<String> = decodeTags(tags)

    companion object {
        private const val TAG_SEPARATOR = "\n"

        fun encodeTags(tags: List<String>): String = tags.joinToString(TAG_SEPARATOR)

        fun decodeTags(encoded: String): List<String> =
            if (encoded.isEmpty()) emptyList() else encoded.split(TAG_SEPARATOR).filter { it.isNotEmpty() }
    }
}
