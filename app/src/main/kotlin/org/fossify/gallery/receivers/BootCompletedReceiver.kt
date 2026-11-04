package org.fossify.gallery.receivers

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Library refresh runs from [org.fossify.gallery.helpers.LibraryCrawlCoordinator] at app start, not at boot. */
class BootCompletedReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = Unit
}
