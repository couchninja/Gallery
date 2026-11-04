package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaStoreSyncState

object GenerationTracking {
    /** A missing row, a different MediaStore version or a generation that went backwards means MediaStore was rebuilt. */
    fun needsFullPass(stored: MediaStoreSyncState?, currentVersion: String, currentGeneration: Long): Boolean {
        return stored == null || stored.version != currentVersion || currentGeneration < stored.generation
    }

    fun hasChanges(stored: MediaStoreSyncState?, currentVersion: String, currentGeneration: Long): Boolean {
        return needsFullPass(stored, currentVersion, currentGeneration) || currentGeneration > stored!!.generation
    }
}
