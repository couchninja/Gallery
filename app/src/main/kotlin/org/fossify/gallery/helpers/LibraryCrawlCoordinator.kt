package org.fossify.gallery.helpers

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import org.fossify.commons.helpers.isRPlus
import org.fossify.gallery.extensions.directoryDB
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Runs the MediaStore crawler, the filesystem crawler and the metadata reader. Triggers are app start (once the first grid
 * has drawn), opening a folder, MediaStore changes while the app is in the foreground, and returning to the foreground.
 */
object LibraryCrawlCoordinator {
    private const val TAG = "LibraryCrawl"
    private const val START_FALLBACK_MS = 500L
    private const val OBSERVER_DEBOUNCE_MS = 1_000L
    private const val FOREGROUND_DEBOUNCE_MS = 1_000L
    private const val CHANGED_THROTTLE_MS = 1_500L
    private const val PROGRESS_THROTTLE_MS = 250L

    fun interface ProgressListener {
        fun onProgress(progress: Map<CrawlProgress.Worker, CrawlProgress>)
    }

    private lateinit var app: Context
    private val main = Handler(Looper.getMainLooper())

    private val mediaStoreExecutor = singleThread("crawl-mediastore")
    private val filesystemExecutor = singleThread("crawl-filesystem")
    private val readerExecutor = singleThread("metadata-reader")

    private val started = AtomicBoolean(false)
    private val permissionGranted = AtomicBoolean(false)
    private val folderCrawlsRunning = java.util.concurrent.atomic.AtomicInteger(0)
    private val readerQueued = AtomicBoolean(false)
    private val pendingScopes = HashMap<CrawlProgress.Worker, MutableSet<CrawlScope>>()

    @Volatile
    private var openFolder = ""

    private val progress = java.util.concurrent.ConcurrentHashMap<CrawlProgress.Worker, CrawlProgress>()
    private val listeners = java.util.concurrent.CopyOnWriteArraySet<ProgressListener>()
    private var lastProgressSent = 0L
    private var progressQueued = false

    private var lastChangedSent = 0L
    private var changedQueued = false

    private var startedActivities = 0
    private var observerRegistered = false

    fun init(application: Application) {
        app = application.applicationContext
        application.registerActivityLifecycleCallbacks(foregroundTracker)
    }

    /** Called once media permission is granted; app-start crawls then wait for the first grid draw or [START_FALLBACK_MS]. */
    fun onPermissionGranted() {
        if (permissionGranted.compareAndSet(false, true)) {
            main.postDelayed(startRunnable, START_FALLBACK_MS)
        }
    }

    /** Called when a grid has drawn its first frame. */
    fun onFirstGridDrawn() {
        if (permissionGranted.get()) {
            main.post(startRunnable)
        }
    }

    /** Crawls one folder with both crawlers, ahead of the rest of the library. */
    fun onFolderOpened(path: String) {
        if (path.isEmpty()) {
            return
        }
        val folder = PathNormalizer.normalize(path)
        openFolder = folder
        if (!started.get()) {
            return
        }
        val scope = CrawlScope.Folder(folder)
        runMediaStore(scope, deltaAllowed = false)
        runFilesystem(scope)
    }

    fun onFolderClosed(path: String) {
        if (openFolder.equals(PathNormalizer.normalize(path), ignoreCase = true)) {
            openFolder = ""
        }
    }

    /** Included folders were added or excluded ones removed: crawl just those folders. */
    fun onFoldersAdded(paths: Collection<String>) {
        if (!started.get()) {
            return
        }
        paths.map { CrawlScope.Folder(PathNormalizer.normalize(it)) }.forEach {
            runMediaStore(it, deltaAllowed = false)
            runFilesystem(it)
        }
    }

    /** Reads metadata for one file right away, for the viewer. */
    /** Re-runs both crawlers over the whole library and drains dirty rows through the metadata reader. */
    fun forceFullRescan() {
        if (!permissionGranted.get()) {
            return
        }
        started.set(true)
        runMediaStore(CrawlScope.All, deltaAllowed = false)
        runFilesystem(CrawlScope.All)
        scheduleReader()
    }

    fun readNow(path: String, callback: (xmpChanged: Boolean) -> Unit) {
        readerExecutor.execute {
            val changed = runCatching { MetadataReader(app).readNow(PathNormalizer.normalize(path)) }.getOrDefault(false)
            callback(changed)
        }
    }

    fun addProgressListener(listener: ProgressListener) {
        listeners.add(listener)
        listener.onProgress(HashMap(progress))
    }

    fun removeProgressListener(listener: ProgressListener) {
        listeners.remove(listener)
    }

    fun currentProgress(): Map<CrawlProgress.Worker, CrawlProgress> = HashMap(progress)

    private val startRunnable = Runnable {
        if (!started.compareAndSet(false, true)) {
            return@Runnable
        }
        val folder = openFolder
        if (folder.isNotEmpty()) {
            val scope = CrawlScope.Folder(folder)
            runMediaStore(scope, deltaAllowed = false)
            runFilesystem(scope)
        }
        runMediaStore(CrawlScope.All, deltaAllowed = true)
        runFilesystem(CrawlScope.All)
        if (folder.isEmpty()) {
            scheduleReader()
        }
    }

    private fun runMediaStore(scope: CrawlScope, deltaAllowed: Boolean) {
        if (!enqueue(CrawlProgress.Worker.MEDIA_STORE, scope)) {
            return
        }
        trackFolderCrawl(scope, +1)
        mediaStoreExecutor.execute {
            dequeue(CrawlProgress.Worker.MEDIA_STORE, scope)
            try {
                val result = MediaStoreCrawler(app).crawl(scope, deltaAllowed) { done, total ->
                    publish(CrawlProgress(CrawlProgress.Worker.MEDIA_STORE, true, done, total, folderOf(scope)))
                }
                if (result.changedRows > 0 || result.removedRows > 0 || app.directoryDB.count() == 0) {
                    runCatching { DirectoryAggregator.rebuild(app) }
                    notifyLibraryChanged()
                }
            } catch (e: Exception) {
                Log.w(TAG, "MediaStore crawl failed", e)
            } finally {
                publish(CrawlProgress(CrawlProgress.Worker.MEDIA_STORE, false))
                trackFolderCrawl(scope, -1)
                scheduleReader()
            }
        }
    }

    private fun runFilesystem(scope: CrawlScope) {
        if (!enqueue(CrawlProgress.Worker.FILESYSTEM, scope)) {
            return
        }
        trackFolderCrawl(scope, +1)
        filesystemExecutor.execute {
            dequeue(CrawlProgress.Worker.FILESYSTEM, scope)
            try {
                val result = FilesystemCrawler(app).crawl(scope) { done, total ->
                    publish(CrawlProgress(CrawlProgress.Worker.FILESYSTEM, true, done, total, folderOf(scope)))
                }
                if (result.mediaStoreLagging.isNotEmpty()) {
                    MediaStoreNudger.forLagging(app, result.mediaStoreLagging)
                }
                if (result.changedRows > 0 || result.removedRows > 0 || app.directoryDB.count() == 0) {
                    runCatching { DirectoryAggregator.rebuild(app) }
                    notifyLibraryChanged()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Filesystem crawl failed", e)
            } finally {
                publish(CrawlProgress(CrawlProgress.Worker.FILESYSTEM, false))
                trackFolderCrawl(scope, -1)
                scheduleReader()
            }
        }
    }

    /** One queued reader run at a time; it drains every dirty row, so later triggers fold into it. */
    private fun scheduleReader() {
        if (!readerQueued.compareAndSet(false, true)) {
            return
        }
        readerExecutor.execute {
            readerQueued.set(false)
            try {
                val result = MetadataReader(app).readDirty(
                    openFolder = openFolder,
                    shouldPause = { folderCrawlsRunning.get() > 0 },
                ) { done, total ->
                    publish(CrawlProgress(CrawlProgress.Worker.METADATA, total > 0, done, total))
                }
                if (result.datesChanged) {
                    notifyLibraryChanged()
                }
            } catch (e: Exception) {
                Log.w(TAG, "Metadata read failed", e)
            } finally {
                publish(CrawlProgress(CrawlProgress.Worker.METADATA, false))
            }
        }
    }

    /** False when the same worker already has this scope queued; that queued run will cover the new trigger. */
    private fun enqueue(worker: CrawlProgress.Worker, scope: CrawlScope): Boolean = synchronized(pendingScopes) {
        pendingScopes.getOrPut(worker) { HashSet() }.add(scope)
    }

    private fun dequeue(worker: CrawlProgress.Worker, scope: CrawlScope) = synchronized(pendingScopes) {
        pendingScopes[worker]?.remove(scope)
    }

    private fun trackFolderCrawl(scope: CrawlScope, delta: Int) {
        if (scope is CrawlScope.Folder) {
            folderCrawlsRunning.addAndGet(delta)
        }
    }

    private fun folderOf(scope: CrawlScope) = (scope as? CrawlScope.Folder)?.path

    private fun publish(update: CrawlProgress) {
        progress[update.worker] = update
        main.post {
            val now = System.currentTimeMillis()
            val wait = PROGRESS_THROTTLE_MS - (now - lastProgressSent)
            if (!update.running || wait <= 0) {
                sendProgress()
            } else if (!progressQueued) {
                progressQueued = true
                main.postDelayed({ sendProgress() }, wait)
            }
        }
    }

    private fun sendProgress() {
        progressQueued = false
        lastProgressSent = System.currentTimeMillis()
        val snapshot = HashMap(progress)
        listeners.forEach { it.onProgress(snapshot) }
        app.sendBroadcast(Intent(ACTION_MEDIA_METADATA_INDEX_PROGRESS).setPackage(app.packageName))
    }

    /** At most every [CHANGED_THROTTLE_MS] while work runs; grids reload from the table when they receive it. */
    private fun notifyLibraryChanged() {
        main.post {
            val wait = CHANGED_THROTTLE_MS - (System.currentTimeMillis() - lastChangedSent)
            if (wait <= 0) {
                sendLibraryChanged()
            } else if (!changedQueued) {
                changedQueued = true
                main.postDelayed({ sendLibraryChanged() }, wait)
            }
        }
    }

    private fun sendLibraryChanged() {
        changedQueued = false
        lastChangedSent = System.currentTimeMillis()
        app.sendBroadcast(Intent(ACTION_LIBRARY_CHANGED).setPackage(app.packageName))
    }

    private val observerRunnable = Runnable {
        if (started.get()) {
            runMediaStore(CrawlScope.All, deltaAllowed = true)
        }
    }

    private val observer = object : ContentObserver(main) {
        override fun onChange(selfChange: Boolean, uri: Uri?) {
            main.removeCallbacks(observerRunnable)
            main.postDelayed(observerRunnable, OBSERVER_DEBOUNCE_MS)
        }
    }

    private val foregroundRunnable = Runnable {
        if (!started.get()) {
            return@Runnable
        }
        mediaStoreExecutor.execute {
            val changed = runCatching { !isRPlus() || MediaStoreCrawler(app).hasPendingChanges() }.getOrDefault(false)
            if (changed) {
                runMediaStore(CrawlScope.All, deltaAllowed = true)
            }
        }
    }

    private val foregroundTracker = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityStarted(activity: Activity) {
            startedActivities++
            if (startedActivities == 1) {
                onEnterForeground()
            }
        }

        override fun onActivityStopped(activity: Activity) {
            startedActivities--
            if (startedActivities == 0) {
                onLeaveForeground()
            }
        }

        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {}
        override fun onActivityResumed(activity: Activity) {}
        override fun onActivityPaused(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {}
    }

    private fun onEnterForeground() {
        if (!observerRegistered) {
            try {
                app.contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
                app.contentResolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
                observerRegistered = true
            } catch (e: SecurityException) {
                Log.w(TAG, "Cannot observe MediaStore", e)
            }
        }
        if (started.get()) {
            main.removeCallbacks(foregroundRunnable)
            main.postDelayed(foregroundRunnable, FOREGROUND_DEBOUNCE_MS)
        }
    }

    private fun onLeaveForeground() {
        main.removeCallbacks(foregroundRunnable)
        main.removeCallbacks(observerRunnable)
        if (observerRegistered) {
            app.contentResolver.unregisterContentObserver(observer)
            observerRegistered = false
        }
    }

    private fun singleThread(name: String): ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, name).apply { isDaemon = true }
    }
}
