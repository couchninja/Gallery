package org.fossify.gallery.helpers

/** Per-source presence in [org.fossify.gallery.models.MediaFile] (`ms_state`, `fs_state`). */
object PresenceState {
    /** This source hasn't checked the path yet. */
    const val UNKNOWN = 0
    const val PRESENT = 1
    const val ABSENT = 2
}

/** `bytes_date_taken_status` in [org.fossify.gallery.models.MediaFile]. */
object BytesDateStatus {
    const val UNREAD = 0
    const val FOUND = 1
    /** Read and nothing usable found, or the read failed or timed out; retried only when the file's stat changes. */
    const val NOT_FOUND = 2
}

/**
 * `hidden_reason` in [org.fossify.gallery.models.MediaFile], set by the crawlers from what is on disk. Excluded folders
 * are a setting and are applied when reading, see [HiddenFilter].
 */
object HiddenReason {
    const val NONE = 0
    const val NOMEDIA = 1
    const val DOT_FOLDER = 2
}
