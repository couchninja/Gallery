package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HiddenReasonTest {
    private val root = "/storage/emulated/0"

    @Test
    fun dotFolder_anywhereInPath() {
        val resolver = HiddenReasonResolver(emptyList()) { false }
        assertEquals(HiddenReason.DOT_FOLDER, resolver.reasonFor("$root/.thumbs"))
        assertEquals(HiddenReason.DOT_FOLDER, resolver.reasonFor("$root/.hidden/sub"))
        assertEquals(HiddenReason.NONE, resolver.reasonFor("$root/DCIM/Camera"))
    }

    @Test
    fun noMedia_inFolderOrAncestor() {
        val onDisk = setOf("$root/WhatsApp/Media")
        val resolver = HiddenReasonResolver(listOf("$root/Known")) { it in onDisk }
        assertEquals(HiddenReason.NOMEDIA, resolver.reasonFor("$root/Known"))
        assertEquals(HiddenReason.NOMEDIA, resolver.reasonFor("$root/WhatsApp/Media/Images"))
        assertEquals(HiddenReason.NONE, resolver.reasonFor("$root/WhatsApp"))
    }

    @Test
    fun noMediaChecks_areCached() {
        var checks = 0
        val resolver = HiddenReasonResolver(emptyList()) { checks++; false }
        resolver.reasonFor("$root/DCIM/Camera")
        val afterFirst = checks
        resolver.reasonFor("$root/DCIM/Other")
        assertEquals(afterFirst + 1, checks)
    }

    @Test
    fun filter_showHiddenSetting() {
        val hidden = HiddenFilter(showHidden = false, includedFolders = mutableSetOf(), excludedFolders = mutableSetOf())
        val shown = HiddenFilter(showHidden = true, includedFolders = mutableSetOf(), excludedFolders = mutableSetOf())
        assertTrue(hidden.isShown("$root/DCIM", HiddenReason.NONE))
        assertFalse(hidden.isShown("$root/.thumbs", HiddenReason.DOT_FOLDER))
        assertFalse(hidden.isShown("$root/Media", HiddenReason.NOMEDIA))
        assertTrue(shown.isShown("$root/.thumbs", HiddenReason.DOT_FOLDER))
        assertTrue(shown.isShown("$root/Media", HiddenReason.NOMEDIA))
    }

    @Test
    fun filter_excludedFolders() {
        val excluded = mutableSetOf("$root/Screenshots")
        val filter = HiddenFilter(showHidden = true, includedFolders = mutableSetOf(), excludedFolders = excluded)
        assertFalse(filter.isShown("$root/Screenshots", HiddenReason.NONE))
        assertFalse(filter.isShown("$root/Screenshots/Sub", HiddenReason.NONE))

        val temporarilyShown = HiddenFilter(showHidden = true, includedFolders = mutableSetOf(), excludedFolders = mutableSetOf())
        assertTrue(temporarilyShown.isShown("$root/Screenshots", HiddenReason.NONE))
    }

    @Test
    fun filter_includedFolderOverridesHiddenAndParentExclusion() {
        val filter = HiddenFilter(
            showHidden = false,
            includedFolders = mutableSetOf("$root/Media/Keep"),
            excludedFolders = mutableSetOf("$root/Media"),
        )
        assertTrue(filter.isShown("$root/Media/Keep", HiddenReason.NOMEDIA))
        assertFalse(filter.isShown("$root/Media", HiddenReason.NONE))
    }
}
