package org.fossify.gallery.helpers

/** Progress of one background worker; [total] is 0 while it isn't known yet. */
data class CrawlProgress(
    val worker: Worker,
    val running: Boolean,
    val done: Int = 0,
    val total: Int = 0,
    val folder: String? = null,
) {
    enum class Worker { MEDIA_STORE, FILESYSTEM, METADATA }

    val isDeterminate get() = total > 0
}
