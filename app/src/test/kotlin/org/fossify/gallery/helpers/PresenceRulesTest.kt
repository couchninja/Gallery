package org.fossify.gallery.helpers

import org.fossify.gallery.models.MediaFile
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PresenceRulesTest {
    private fun row(fs: Int, ms: Int) = MediaFile(
        fullPath = "/storage/emulated/0/DCIM/a.jpg",
        filename = "a.jpg",
        parentPath = "/storage/emulated/0/DCIM",
        type = TYPE_IMAGES,
        fsState = fs,
        msState = ms,
    )

    @Test
    fun visibility_filesystemWins() {
        assertTrue(PresenceRules.isVisible(row(PresenceState.PRESENT, PresenceState.ABSENT)))
        assertTrue(PresenceRules.isVisible(row(PresenceState.UNKNOWN, PresenceState.PRESENT)))
        assertFalse(PresenceRules.isVisible(row(PresenceState.UNKNOWN, PresenceState.UNKNOWN)))
        assertFalse(PresenceRules.isVisible(row(PresenceState.ABSENT, PresenceState.PRESENT)))
    }

    @Test
    fun visibility_hidesPendingAndTrashed() {
        assertFalse(PresenceRules.isVisible(row(PresenceState.PRESENT, PresenceState.PRESENT).copy(msIsPending = true)))
        assertFalse(PresenceRules.isVisible(row(PresenceState.PRESENT, PresenceState.PRESENT).copy(msIsTrashed = true)))
    }

    @Test
    fun deletion_needsFilesystemAbsentAndMediaStoreNotPresent() {
        assertTrue(PresenceRules.isDeletable(row(PresenceState.ABSENT, PresenceState.ABSENT)))
        assertTrue(PresenceRules.isDeletable(row(PresenceState.ABSENT, PresenceState.UNKNOWN)))
        assertFalse(PresenceRules.isDeletable(row(PresenceState.ABSENT, PresenceState.PRESENT)))
        assertFalse(PresenceRules.isDeletable(row(PresenceState.UNKNOWN, PresenceState.ABSENT)))
    }

    @Test
    fun folderScope_onlyMarksThatFolder() {
        val scope = CrawlScope.Folder("/storage/emulated/0/DCIM")
        assertTrue(markAbsent(scope, "/storage/emulated/0/DCIM"))
        assertTrue(markAbsent(scope, "/storage/emulated/0/dcim"))
        assertFalse(markAbsent(scope, "/storage/emulated/0/DCIM/Camera"))
        assertFalse(markAbsent(scope, "/storage/emulated/0/Pictures"))
        assertTrue(markAbsent(CrawlScope.All, "/storage/emulated/0/Pictures"))
    }

    @Test
    fun unmountedVolume_isUntouched() {
        assertFalse(markAbsent(CrawlScope.All, "/storage/1A2B-3C4D/DCIM", mounted = false))
    }

    @Test
    fun seenDuringRun_staysPresent() {
        assertFalse(
            PresenceRules.shouldMarkAbsent(PresenceState.PRESENT, seen = true, parentPath = "/a", scope = CrawlScope.All, isVolumeMounted = true)
        )
    }

    private fun markAbsent(scope: CrawlScope, parent: String, mounted: Boolean = true) =
        PresenceRules.shouldMarkAbsent(PresenceState.PRESENT, seen = false, parentPath = parent, scope = scope, isVolumeMounted = mounted)
}
