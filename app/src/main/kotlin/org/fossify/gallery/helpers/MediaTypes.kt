package org.fossify.gallery.helpers

import org.fossify.commons.extensions.isGif
import org.fossify.commons.extensions.isImageFast
import org.fossify.commons.extensions.isPortrait
import org.fossify.commons.extensions.isRawFast
import org.fossify.commons.extensions.isSvg
import org.fossify.commons.extensions.isVideoFast

object MediaTypes {
    /** The gallery media type for [path], or null when the extension isn't one the app shows. */
    fun typeOf(path: String): Int? = when {
        path.isVideoFast() -> TYPE_VIDEOS
        path.isGif() -> TYPE_GIFS
        path.isRawFast() -> TYPE_RAWS
        path.isSvg() -> TYPE_SVGS
        path.isPortrait() -> TYPE_PORTRAITS
        path.isImageFast() -> TYPE_IMAGES
        else -> null
    }

    fun filenameDateTaken(filename: String): Long {
        val raw = CaptureTimeReader.parseTimestampFromFilename(filename)
            ?: CaptureTimeReader.parseCompactDateFromFilename(filename)
            ?: return 0L
        return CaptureTimeReader.normalizeCaptureTimeMillis(raw)
    }
}
