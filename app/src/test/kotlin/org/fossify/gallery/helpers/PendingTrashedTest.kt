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
    fun grids_hidePendingAndTrashed() {
        assertFalse(PresenceRules.isVisible(row().copy(msIsPending = true)))
        assertFalse(PresenceRules.isVisible(row().copy(msIsTrashed = true)))
        assertTrue(PresenceRules.isVisible(row()))
    }
}
