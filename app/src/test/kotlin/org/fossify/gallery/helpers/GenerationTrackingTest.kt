package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaStoreSyncState
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GenerationTrackingTest {
    private val stored = MediaStoreSyncState("external_primary", "v1", 100L)

    @Test
    fun firstRun_isFullPass() {
        assertTrue(GenerationTracking.needsFullPass(null, "v1", 100L))
    }

    @Test
    fun versionChange_forcesFullPass() {
        assertTrue(GenerationTracking.needsFullPass(stored, "v2", 150L))
    }

    @Test
    fun lowerGeneration_forcesFullPass() {
        assertTrue(GenerationTracking.needsFullPass(stored, "v1", 50L))
    }

    @Test
    fun higherGeneration_isDelta() {
        assertFalse(GenerationTracking.needsFullPass(stored, "v1", 150L))
        assertTrue(GenerationTracking.hasChanges(stored, "v1", 150L))
    }

    @Test
    fun sameGeneration_hasNoChanges() {
        assertFalse(GenerationTracking.hasChanges(stored, "v1", 100L))
    }
}
