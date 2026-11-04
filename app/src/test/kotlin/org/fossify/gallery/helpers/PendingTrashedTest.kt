package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PendingTrashedTest {
    private fun row() = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        fsState = PresenceState.PRESENT,
        msState = PresenceState.PRESENT,
    )

    @Test
    fun reader_skipsPending() {
        assertTrue(MetadataReadPolicy.shouldSkip(row().copy(msIsPending = true)))
        assertFalse(MetadataReadPolicy.shouldSkip(row()))
    }

    @Test
    fun pending_requiresFutureExpiry() {
        val now = 1_800_000_000_000L
        assertTrue(ChangeDetection.isActivelyPending(true, now / 1000L + 3600, now))
        assertFalse(ChangeDetection.isActivelyPending(true, 0L, now))
        assertFalse(ChangeDetection.isActivelyPending(true, now / 1000L - 3600, now))
        assertFalse(ChangeDetection.isActivelyPending(false, now / 1000L + 3600, now))
    }

    @Test
    fun grids_hidePendingAndTrashed() {
        assertFalse(PresenceRules.isVisible(row().copy(msIsPending = true)))
        assertFalse(PresenceRules.isVisible(row().copy(msIsTrashed = true)))
        assertTrue(PresenceRules.isVisible(row()))
    }
}
