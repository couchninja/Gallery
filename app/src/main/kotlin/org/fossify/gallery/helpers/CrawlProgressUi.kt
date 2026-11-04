package org.fossify.gallery.helpers

import android.view.View
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.fossify.gallery.R

object CrawlProgressUi {
    fun update(holder: View?, progress: Map<CrawlProgress.Worker, CrawlProgress>) {
        if (holder == null) {
            return
        }
        val anyRunning = progress.values.any { it.running }
        holder.visibility = if (anyRunning) View.VISIBLE else View.GONE
        if (!anyRunning) {
            return
        }

        bind(
            bar = holder.findViewById(R.id.crawl_progress_mediastore),
            state = progress[CrawlProgress.Worker.MEDIA_STORE],
        )
        bind(
            bar = holder.findViewById(R.id.crawl_progress_filesystem),
            state = progress[CrawlProgress.Worker.FILESYSTEM],
        )
        bind(
            bar = holder.findViewById(R.id.crawl_progress_metadata),
            state = progress[CrawlProgress.Worker.METADATA],
        )
    }

    private fun bind(bar: LinearProgressIndicator?, state: CrawlProgress?) {
        if (bar == null) {
            return
        }
        if (state == null || !state.running) {
            bar.visibility = View.GONE
            return
        }
        bar.visibility = View.VISIBLE
        if (state.isDeterminate) {
            bar.isIndeterminate = false
            bar.max = 100
            bar.progress = (state.done * 100 / state.total.coerceAtLeast(1)).coerceIn(0, 100)
        } else {
            bar.isIndeterminate = true
        }
    }
}
