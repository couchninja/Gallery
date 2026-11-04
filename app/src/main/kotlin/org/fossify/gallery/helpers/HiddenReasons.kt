package org.fossify.gallery.helpers

import org.fossify.commons.helpers.NOMEDIA
import org.fossify.gallery.extensions.isThisOrParentExcluded
import org.fossify.gallery.extensions.isThisOrParentIncluded
import java.io.File

/** Works out [HiddenReason] per folder, checking each `.nomedia` candidate at most once per instance. */
class HiddenReasonResolver(
    knownNoMediaFolders: Collection<String>,
    private val noMediaExists: (folder: String) -> Boolean = { File(it, NOMEDIA).exists() },
) {
    private val noMediaByFolder = HashMap<String, Boolean>().apply {
        knownNoMediaFolders.forEach { put(it.lowercase(), true) }
    }
    private val reasonByFolder = HashMap<String, Int>()

    fun reasonFor(parentPath: String): Int = reasonByFolder.getOrPut(parentPath.lowercase()) { compute(parentPath) }

    private fun compute(parentPath: String): Int {
        if (parentPath.split('/').any { it.startsWith('.') }) {
            return HiddenReason.DOT_FOLDER
        }

        var folder = parentPath
        while (folder.count { it == '/' } > 1) {
            val hasNoMedia = noMediaByFolder.getOrPut(folder.lowercase()) { noMediaExists(folder) }
            if (hasNoMedia) {
                return HiddenReason.NOMEDIA
            }
            folder = folder.substringBeforeLast('/')
        }
        return HiddenReason.NONE
    }
}

/** The read-time half of folder visibility: the "show hidden" settings and the included and excluded folder lists. */
class HiddenFilter(
    private val showHidden: Boolean,
    private val includedFolders: MutableSet<String>,
    private val excludedFolders: MutableSet<String>,
) {
    private val shownByFolder = HashMap<String, Boolean>()

    fun isShown(parentPath: String, hiddenReason: Int): Boolean {
        return shownByFolder.getOrPut("$hiddenReason:${parentPath.lowercase()}") { compute(parentPath, hiddenReason) }
    }

    private fun compute(parentPath: String, hiddenReason: Int): Boolean {
        if (excludedFolders.any { it.equals(parentPath, true) }) {
            return false
        }
        if (parentPath.isThisOrParentIncluded(includedFolders)) {
            return true
        }
        if (parentPath.isThisOrParentExcluded(excludedFolders)) {
            return false
        }
        return showHidden || hiddenReason == HiddenReason.NONE
    }
}
