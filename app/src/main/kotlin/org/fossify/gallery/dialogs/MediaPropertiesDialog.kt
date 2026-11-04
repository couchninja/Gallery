package org.fossify.gallery.dialogs

import android.app.Activity
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import android.view.View
import android.widget.LinearLayout
import androidx.appcompat.app.AlertDialog
import androidx.exifinterface.media.ExifInterface
import org.fossify.commons.R
import org.fossify.commons.activities.BaseSimpleActivity
import org.fossify.commons.dialogs.BasePropertiesDialog
import org.fossify.commons.dialogs.ConfirmationDialog
import org.fossify.commons.extensions.*
import org.fossify.commons.helpers.*
import org.fossify.commons.models.FileDirItem
import org.fossify.commons.views.MyTextView
import org.fossify.gallery.R as GalleryR
import org.fossify.gallery.extensions.config
import org.fossify.gallery.extensions.mediaFilesDB
import org.fossify.commons.helpers.SORT_BY_DATE_MODIFIED
import org.fossify.gallery.helpers.BytesDateStatus
import org.fossify.gallery.helpers.CaptureTimeReader
import org.fossify.gallery.helpers.MediaFileResolver
import org.fossify.gallery.helpers.PresenceState
import org.fossify.gallery.models.MediaFile
import org.fossify.gallery.models.MediaMetadata
import java.io.File
import java.io.InputStream
import java.util.*

// Fork of org.fossify.commons.dialogs.PropertiesDialog (commons 7.1.3): path includes filename for display and copy.
class MediaPropertiesDialog : BasePropertiesDialog {
    private var mCountHiddenItems = false

    /**
     * A File Properties dialog constructor with an optional parameter, usable at 1 file selected
     *
     * @param activity request activity to avoid some Theme.AppCompat issues
     * @param path the file path
     * @param countHiddenItems toggle determining if we will count hidden files themselves and their sizes (reasonable only at directory properties)
     */
    constructor(activity: Activity, path: String, countHiddenItems: Boolean = false) : super(activity) {
        if (!activity.getDoesFilePathExist(path) && !path.startsWith("content://")) {
            activity.toast(String.format(activity.getString(R.string.source_file_doesnt_exist), path))
            return
        }

        mCountHiddenItems = countHiddenItems
        addProperties(path)

        val builder = activity.getAlertDialogBuilder()
            .setPositiveButton(R.string.ok, null)

        if (!path.startsWith("content://") && path.canModifyEXIF() && activity.isPathOnInternalStorage(path)) {
            if ((isRPlus() && Environment.isExternalStorageManager()) || (!isRPlus() && activity.hasPermission(PERMISSION_WRITE_STORAGE))) {
                builder.setNeutralButton(R.string.remove_exif, null)
            }
        }

        builder.apply {
            mActivity.setupDialogStuff(mDialogView.root, this, R.string.properties) { alertDialog ->
                alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    removeEXIFFromPath(path)
                }
            }
        }
    }

    private fun addProperties(path: String) {
        val fileDirItem = FileDirItem(path, path.getFilenameFromPath(), mActivity.getIsPathDirectory(path))
        addProperty(R.string.name, fileDirItem.name)
        addProperty(R.string.path, fileDirItem.path)
        addProperty(R.string.size, "…", R.id.properties_size)

        ensureBackgroundThread {
            val fileCount = fileDirItem.getProperFileCount(mActivity, mCountHiddenItems)
            val size = fileDirItem.getProperSize(mActivity, mCountHiddenItems).formatSize()

            val directChildrenCount = if (fileDirItem.isDirectory) {
                fileDirItem.getDirectChildrenCount(mActivity, mCountHiddenItems).toString()
            } else {
                0
            }

            this.mActivity.runOnUiThread {
                (mDialogView.propertiesHolder.findViewById<LinearLayout>(R.id.properties_size).findViewById<MyTextView>(R.id.property_value)).text = size

                if (fileDirItem.isDirectory) {
                    (mDialogView.propertiesHolder.findViewById<LinearLayout>(R.id.properties_file_count).findViewById<MyTextView>(R.id.property_value)).text =
                        fileCount.toString()
                    (mDialogView.propertiesHolder.findViewById<LinearLayout>(R.id.properties_direct_children_count)
                        .findViewById<MyTextView>(R.id.property_value)).text =
                        directChildrenCount.toString()
                }
            }

            if (!fileDirItem.isDirectory) {
                val filesystemModified = fileDirItem.getLastModified(mActivity)
                updatePropertyValue(
                    mActivity,
                    mDialogView.root,
                    GalleryR.id.properties_last_modified_filesystem,
                    filesystemModified.formatDate(mActivity)
                )

                var mediaStoreLabel = mActivity.getString(GalleryR.string.not_in_mediastore)
                if (!path.startsWith("content://")) {
                    val projection = arrayOf(MediaStore.Images.Media.DATE_MODIFIED)
                    val uri = MediaStore.Files.getContentUri("external")
                    val selection = "${MediaStore.MediaColumns.DATA} = ?"
                    val selectionArgs = arrayOf(path)
                    val cursor = mActivity.contentResolver.query(uri, projection, selection, selectionArgs, null)
                    cursor?.use {
                        if (cursor.moveToFirst()) {
                            val dateModified = cursor.getLongValue(MediaStore.Images.Media.DATE_MODIFIED) * 1000L
                            if (dateModified != 0L) {
                                mediaStoreLabel = dateModified.formatDate(mActivity)
                            }
                        }
                    }
                }
                updatePropertyValue(mActivity, mDialogView.root, GalleryR.id.properties_last_modified_mediastore, mediaStoreLabel)

                addIndexedSourceProperties(path)

                val exif = if (isNougatPlus() && mActivity.isPathOnOTG(fileDirItem.path)) {
                    ExifInterface((mActivity as BaseSimpleActivity).getFileInputStreamSync(fileDirItem.path)!!)
                } else if (isNougatPlus() && fileDirItem.path.startsWith("content://")) {
                    try {
                        ExifInterface(mActivity.contentResolver.openInputStream(Uri.parse(fileDirItem.path))!!)
                    } catch (e: Exception) {
                        return@ensureBackgroundThread
                    }
                } else if (mActivity.isRestrictedSAFOnlyRoot(path)) {
                    try {
                        ExifInterface(mActivity.contentResolver.openInputStream(mActivity.getAndroidSAFUri(path))!!)
                    } catch (e: Exception) {
                        return@ensureBackgroundThread
                    }
                } else {
                    try {
                        ExifInterface(fileDirItem.path)
                    } catch (e: Exception) {
                        return@ensureBackgroundThread
                    }
                }

                val latLon = FloatArray(2)
                if (exif.getLatLong(latLon)) {
                    mActivity.runOnUiThread {
                        addProperty(R.string.gps_coordinates, "${latLon[0]}, ${latLon[1]}")
                    }
                }

                val altitude = exif.getAltitude(0.0)
                if (altitude != 0.0) {
                    mActivity.runOnUiThread {
                        addProperty(R.string.altitude, "${altitude}m")
                    }
                }
            }
        }

        when {
            fileDirItem.isDirectory -> {
                addProperty(R.string.direct_children_count, "…", R.id.properties_direct_children_count)
                addProperty(R.string.files_count, "…", R.id.properties_file_count)
            }

            fileDirItem.path.isImageSlow() -> {
                fileDirItem.getResolution(mActivity)?.let { addProperty(R.string.resolution, it.formatAsResolution()) }
            }

            fileDirItem.path.isAudioSlow() -> {
                fileDirItem.getDuration(mActivity)?.let { addProperty(R.string.duration, it) }
                fileDirItem.getTitle(mActivity)?.let { addProperty(R.string.song_title, it) }
                fileDirItem.getArtist(mActivity)?.let { addProperty(R.string.artist, it) }
                fileDirItem.getAlbum(mActivity)?.let { addProperty(R.string.album, it) }
            }

            fileDirItem.path.isVideoSlow() -> {
                fileDirItem.getDuration(mActivity)?.let { addProperty(R.string.duration, it) }
                fileDirItem.getResolution(mActivity)?.let { addProperty(R.string.resolution, it.formatAsResolution()) }
                fileDirItem.getArtist(mActivity)?.let { addProperty(R.string.artist, it) }
                fileDirItem.getAlbum(mActivity)?.let { addProperty(R.string.album, it) }
            }
        }

        if (fileDirItem.isDirectory) {
            addProperty(R.string.last_modified, fileDirItem.getLastModified(mActivity).formatDate(mActivity))
        } else {
            addProperty(GalleryR.string.last_modified_mediastore, "…", GalleryR.id.properties_last_modified_mediastore)
            addProperty(GalleryR.string.last_modified_filesystem, "…", GalleryR.id.properties_last_modified_filesystem)
            try {
                addExifProperties(path, mActivity)
            } catch (e: Exception) {
                mActivity.showErrorToast(e)
                return
            }

            if (mActivity.baseConfig.appId.removeSuffix(".debug") == "org.fossify.filemanager") {
                calculateAndDisplayHash(
                    path = path,
                    labelRes = R.string.md5,
                    propertyId = R.id.properties_md5,
                    hashInputStream = { inputStream -> inputStream.md5() },
                    hashFile = { file -> file.md5() }
                )

                calculateAndDisplayHash(
                    path = path,
                    labelRes = R.string.sha1,
                    propertyId = R.id.properties_sha1,
                    hashInputStream = { inputStream -> inputStream.sha1() },
                    hashFile = { file -> file.sha1() }
                )

                calculateAndDisplayHash(
                    path = path,
                    labelRes = R.string.sha256,
                    propertyId = R.id.properties_sha256,
                    hashInputStream = { inputStream -> inputStream.sha256() },
                    hashFile = { file -> file.sha256() }
                )
            }
        }
    }

    /**
     * Calculate and display hash as a property in the dialog box
     * @param path Path of the file to check
     * @param labelRes Label resource to display to the user, e.g. R.string.md5 or R.string.sha1
     * @param propertyId Technical property, e.g. R.id.properties_md5 or R.id.properties_sha256
     * @param hashInputStream Pass the result given an InputStream, e.g. { inputStream -> inputStream.md5() }
     * @param hashFile Pass the result given a File, e.g. { file -> file.md5() }
     */
    private fun calculateAndDisplayHash(
        path: String,
        labelRes: Int,
        propertyId: Int,
        hashInputStream: (InputStream) -> String?,
        hashFile: (File) -> String?
    ) {
        addProperty(labelRes, "…", propertyId)
        ensureBackgroundThread {
            val digest = if (mActivity.isRestrictedSAFOnlyRoot(path)) {
                mActivity.contentResolver.openInputStream(mActivity.getAndroidSAFUri(path))?.let { hashInputStream(it) }
            } else {
                hashFile(File(path))
            }

            mActivity.runOnUiThread {
                if (digest != null) {
                    (mDialogView.propertiesHolder.findViewById<LinearLayout>(propertyId).findViewById<MyTextView>(R.id.property_value)).text =
                        digest
                } else {
                    mDialogView.propertiesHolder.findViewById<LinearLayout>(propertyId).beGone()
                }
            }
        }
    }

    private fun updatePropertyValue(activity: Activity, view: View, propertyId: Int, value: String) {
        activity.runOnUiThread {
            (view.findViewById<LinearLayout>(propertyId).findViewById<MyTextView>(R.id.property_value)).text = value
        }
    }

    private fun addIndexedSourceProperties(path: String) {
        if (mActivity.mediaFilesDB.countActive() == 0) {
            return
        }
        val row = mActivity.mediaFilesDB.getByPath(path) ?: return
        val cfg = mActivity.config
        val useFilenameDates = cfg.guessCaptureDateFromFilename
        val preferMsModified = cfg.getFolderSorting(path.getParentPath()) and SORT_BY_DATE_MODIFIED != 0
        val lastModified = MediaFileResolver.resolveLastModified(row, preferMsModified)
        val resolvedDate = MediaFileResolver.resolveDateTaken(row, useFilenameDates, lastModified)
        val live = queryLiveMediaStore(path)

        mActivity.runOnUiThread {
            addProperty(GalleryR.string.properties_sources, "")
            addProperty(
                GalleryR.string.size_filesystem,
                if (row.fsSize > 0L) row.fsSize.formatSize() else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(
                GalleryR.string.size_mediastore,
                if (row.msSize > 0L) row.msSize.formatSize() else mActivity.getString(GalleryR.string.value_unknown),
            )
            live?.size?.let {
                addProperty(GalleryR.string.live_mediastore_size, it.formatSize())
            }
            addProperty(
                GalleryR.string.last_modified_filesystem,
                if (row.fsMtimeMs > 0L) row.fsMtimeMs.formatDate(mActivity) else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(
                GalleryR.string.last_modified_filesystem_ctime,
                if (row.fsCtimeMs > 0L) row.fsCtimeMs.formatDate(mActivity) else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(
                GalleryR.string.inode_filesystem,
                if (row.fsInode != 0L) row.fsInode.toString() else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(
                GalleryR.string.date_taken_bytes,
                formatIndexedDate(row.bytesDateTaken, row.bytesDateTakenStatus == BytesDateStatus.FOUND),
            )
            addProperty(
                GalleryR.string.date_taken_mediastore,
                formatIndexedDate(row.msDateTaken, row.msDateTaken != 0L),
            )
            live?.dateTakenMs?.let {
                addProperty(GalleryR.string.live_mediastore_date_taken, it.formatDate(mActivity))
            }
            if (useFilenameDates) {
                addProperty(
                    GalleryR.string.date_taken_filename,
                    formatIndexedDate(row.filenameDateTaken, row.filenameDateTaken != 0L),
                )
            }
            addProperty(
                GalleryR.string.coalesced_date_taken,
                if (resolvedDate.millis != 0L) {
                    resolvedDate.millis.formatDate(mActivity)
                } else {
                    mActivity.getString(GalleryR.string.value_unknown)
                },
            )
            addProperty(GalleryR.string.coalesced_date_taken_source, resolvedDate.source.name.lowercase(Locale.getDefault()))
            addProperty(
                GalleryR.string.rating_xmp,
                if (row.xmpRating > 0) row.xmpRating.toString() else mActivity.getString(GalleryR.string.value_unknown),
            )
            val tags = MediaMetadata.decodeTags(row.xmpTags)
            addProperty(
                GalleryR.string.xmp_tags_property,
                if (tags.isEmpty()) mActivity.getString(GalleryR.string.value_unknown) else tags.joinToString(", "),
            )
            addProperty(
                GalleryR.string.ms_id_property,
                if (row.msId != 0L) row.msId.toString() else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(
                GalleryR.string.ms_generation_property,
                if (row.msGenerationModified != 0L) row.msGenerationModified.toString() else mActivity.getString(GalleryR.string.value_unknown),
            )
            addProperty(GalleryR.string.presence_filesystem, formatPresence(row.fsState, row.fsCheckedAt))
            addProperty(GalleryR.string.presence_mediastore, formatPresence(row.msState, row.msCheckedAt))
            addProperty(
                GalleryR.string.bytes_read_snapshot,
                formatBytesReadSnapshot(row),
            )
            addProperty(
                GalleryR.string.metadata_dirty_flag,
                if (row.metadataDirty) mActivity.getString(org.fossify.commons.R.string.yes) else mActivity.getString(org.fossify.commons.R.string.no),
            )
            addProperty(
                GalleryR.string.ms_pending_flag,
                if (row.msIsPending) mActivity.getString(org.fossify.commons.R.string.yes) else mActivity.getString(org.fossify.commons.R.string.no),
            )
            addProperty(
                GalleryR.string.ms_trashed_flag,
                if (row.msIsTrashed) mActivity.getString(org.fossify.commons.R.string.yes) else mActivity.getString(org.fossify.commons.R.string.no),
            )
            live?.dateModifiedMs?.let {
                addProperty(GalleryR.string.live_mediastore_date_modified, it.formatDate(mActivity))
            }
        }
    }

    private data class LiveMediaStoreValues(val size: Long, val dateModifiedMs: Long, val dateTakenMs: Long)

    private fun queryLiveMediaStore(path: String): LiveMediaStoreValues? {
        if (path.startsWith("content://")) {
            return null
        }
        val projection = arrayOf(
            MediaStore.MediaColumns.SIZE,
            MediaStore.MediaColumns.DATE_MODIFIED,
            MediaStore.Images.Media.DATE_TAKEN,
        )
        val uri = MediaStore.Files.getContentUri("external")
        val selection = "${MediaStore.MediaColumns.DATA} = ?"
        val cursor = mActivity.contentResolver.query(uri, projection, selection, arrayOf(path), null) ?: return null
        return cursor.use {
            if (!it.moveToFirst()) {
                return null
            }
            val size = it.getLongValue(MediaStore.MediaColumns.SIZE)
            val modified = it.getLongValue(MediaStore.MediaColumns.DATE_MODIFIED) * 1000L
            val taken = CaptureTimeReader.normalizeCaptureTimeMillis(it.getLongValue(MediaStore.Images.Media.DATE_TAKEN))
            LiveMediaStoreValues(size, modified, taken)
        }
    }

    private fun formatPresence(state: Int, checkedAt: Long): String {
        val label = when (state) {
            PresenceState.PRESENT -> mActivity.getString(GalleryR.string.presence_present)
            PresenceState.ABSENT -> mActivity.getString(GalleryR.string.presence_absent)
            else -> mActivity.getString(GalleryR.string.presence_unknown)
        }
        val checked = if (checkedAt > 0L) checkedAt.formatDate(mActivity) else mActivity.getString(GalleryR.string.value_unknown)
        return mActivity.getString(GalleryR.string.presence_checked_at, label, checked)
    }

    private fun formatBytesReadSnapshot(row: MediaFile): String {
        if (row.bytesReadSize == 0L && row.bytesReadMtimeMs == 0L) {
            return mActivity.getString(GalleryR.string.value_unknown)
        }
        return buildString {
            append(row.bytesReadSize.formatSize())
            append(", mtime ")
            append(if (row.bytesReadMtimeMs > 0L) row.bytesReadMtimeMs.formatDate(mActivity) else "?")
            append(", ctime ")
            append(if (row.bytesReadCtimeMs > 0L) row.bytesReadCtimeMs.formatDate(mActivity) else "?")
            append(", inode ")
            append(if (row.bytesReadInode != 0L) row.bytesReadInode else "?")
        }
    }

    private fun formatIndexedDate(millis: Long, known: Boolean): String {
        if (!known || millis == 0L) {
            return mActivity.getString(GalleryR.string.value_unknown)
        }
        return CaptureTimeReader.normalizeCaptureTimeMillis(millis).takeIf { it != 0L }
            ?.formatDate(mActivity)
            ?: mActivity.getString(GalleryR.string.value_unknown)
    }

    /**
     * A File Properties dialog constructor with an optional parameter, usable at multiple items selected
     *
     * @param activity request activity to avoid some Theme.AppCompat issues
     * @param path the file path
     * @param countHiddenItems toggle determining if we will count hidden files themselves and their sizes
     */
    constructor(activity: Activity, paths: List<String>, countHiddenItems: Boolean = false) : super(activity) {
        mCountHiddenItems = countHiddenItems

        val fileDirItems = ArrayList<FileDirItem>(paths.size)
        paths.forEach {
            val fileDirItem = FileDirItem(it, it.getFilenameFromPath(), activity.getIsPathDirectory(it))
            fileDirItems.add(fileDirItem)
        }

        val isSameParent = isSameParent(fileDirItems)

        addProperty(R.string.items_selected, paths.size.toString())
        if (isSameParent) {
            addProperty(R.string.path, fileDirItems[0].getParentPath())
        }

        addProperty(R.string.size, "…", R.id.properties_size)
        addProperty(R.string.files_count, "…", R.id.properties_file_count)

        ensureBackgroundThread {
            val fileCount = fileDirItems.sumByInt { it.getProperFileCount(activity, countHiddenItems) }
            val size = fileDirItems.sumByLong { it.getProperSize(activity, countHiddenItems) }.formatSize()
            activity.runOnUiThread {
                (mDialogView.propertiesHolder.findViewById<LinearLayout>(R.id.properties_size).findViewById<MyTextView>(R.id.property_value)).text = size
                (mDialogView.propertiesHolder.findViewById<LinearLayout>(R.id.properties_file_count).findViewById<MyTextView>(R.id.property_value)).text =
                    fileCount.toString()
            }
        }

        val builder = activity.getAlertDialogBuilder()
            .setPositiveButton(R.string.ok, null)

        if (!paths.any { it.startsWith("content://") } && paths.any { it.canModifyEXIF() } && paths.any { activity.isPathOnInternalStorage(it) }) {
            if ((isRPlus() && Environment.isExternalStorageManager()) || (!isRPlus() && activity.hasPermission(PERMISSION_WRITE_STORAGE))) {
                builder.setNeutralButton(R.string.remove_exif, null)
            }
        }

        builder.apply {
            mActivity.setupDialogStuff(mDialogView.root, this, R.string.properties) { alertDialog ->
                alertDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                    removeEXIFFromPaths(paths)
                }
            }
        }
    }

    private fun addExifProperties(path: String, activity: Activity) {
        val exif = if (isNougatPlus() && activity.isPathOnOTG(path)) {
            ExifInterface((activity as BaseSimpleActivity).getFileInputStreamSync(path)!!)
        } else if (isNougatPlus() && path.startsWith("content://")) {
            try {
                ExifInterface(activity.contentResolver.openInputStream(Uri.parse(path))!!)
            } catch (e: Exception) {
                return
            }
        } else if (activity.isRestrictedSAFOnlyRoot(path)) {
            try {
                ExifInterface(activity.contentResolver.openInputStream(activity.getAndroidSAFUri(path))!!)
            } catch (e: Exception) {
                return
            }
        } else {
            ExifInterface(path)
        }

        val dateTaken = exif.getExifDateTaken(activity)
        if (dateTaken.isNotEmpty()) {
            addProperty(R.string.date_taken, dateTaken)
        }

        val cameraModel = exif.getExifCameraModel()
        if (cameraModel.isNotEmpty()) {
            addProperty(R.string.camera, cameraModel)
        }

        val exifString = exif.getExifProperties()
        if (exifString.isNotEmpty()) {
            addProperty(R.string.exif, exifString)
        }
    }

    private fun removeEXIFFromPath(path: String) {
        ConfirmationDialog(mActivity, "", R.string.remove_exif_confirmation) {
            try {
                ExifInterface(path).removeValues()
                mActivity.toast(R.string.exif_removed)
                mPropertyView.findViewById<LinearLayout>(R.id.properties_holder).removeAllViews()
                addProperties(path)
            } catch (e: Exception) {
                mActivity.showErrorToast(e)
            }
        }
    }

    private fun removeEXIFFromPaths(paths: List<String>) {
        ConfirmationDialog(mActivity, "", R.string.remove_exif_confirmation) {
            try {
                paths.filter { mActivity.isPathOnInternalStorage(it) && it.canModifyEXIF() }.forEach {
                    ExifInterface(it).removeValues()
                }
                mActivity.toast(R.string.exif_removed)
            } catch (e: Exception) {
                mActivity.showErrorToast(e)
            }
        }
    }

    private fun isSameParent(fileDirItems: List<FileDirItem>): Boolean {
        var parent = fileDirItems[0].getParentPath()
        for (file in fileDirItems) {
            val curParent = file.getParentPath()
            if (curParent != parent) {
                return false
            }

            parent = curParent
        }
        return true
    }
}
