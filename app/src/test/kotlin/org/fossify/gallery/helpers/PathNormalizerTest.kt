package org.fossify.gallery.helpers

import org.junit.Assert.assertEquals
import org.junit.Test

class PathNormalizerTest {
    @Test
    fun primaryAliases_becomeCanonical() {
        assertEquals("/storage/emulated/0/DCIM/a.jpg", PathNormalizer.normalize("/sdcard/DCIM/a.jpg"))
        assertEquals("/storage/emulated/0/DCIM/a.jpg", PathNormalizer.normalize("/storage/self/primary/DCIM/a.jpg"))
        assertEquals("/storage/emulated/0/DCIM/a.jpg", PathNormalizer.normalize("/mnt/sdcard/DCIM/a.jpg"))
        assertEquals("/storage/emulated/0", PathNormalizer.normalize("/sdcard"))
    }

    @Test
    fun sdCardPath_staysUnchanged() {
        assertEquals("/storage/1A2B-3C4D/DCIM/a.jpg", PathNormalizer.normalize("/storage/1A2B-3C4D/DCIM/a.jpg"))
    }

    @Test
    fun similarPrefix_isNotAnAlias() {
        assertEquals("/sdcardx/a.jpg", PathNormalizer.normalize("/sdcardx/a.jpg"))
    }

    @Test
    fun trailingAndDoubleSlashes_areRemoved() {
        assertEquals("/storage/emulated/0/DCIM", PathNormalizer.normalize("/storage/emulated/0/DCIM/"))
        assertEquals("/storage/emulated/0/DCIM/a.jpg", PathNormalizer.normalize("/storage//emulated/0///DCIM/a.jpg"))
        assertEquals("/", PathNormalizer.normalize("/"))
    }
}
