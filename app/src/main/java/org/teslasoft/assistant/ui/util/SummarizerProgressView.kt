package org.teslasoft.assistant.ui.util

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.teslasoft.assistant.R
import org.teslasoft.assistant.util.summarizer.SummarizerController.OperationState
import org.teslasoft.assistant.util.summarizer.SummarizerProgress

/** Dialog-only rendering. Dismissing a view never owns or cancels the operation. */
class SummarizerProgressView(private val view: View, chatId: String) {
    private val handler = Handler(Looper.getMainLooper())
    private var progress: SummarizerProgress? = null
    private var ticking = false
    private var dotsStep = 0
    private val timer = object : Runnable {
        override fun run() {
            if (!ticking) return
            renderTime()
            handler.postDelayed(this, 1000L)
        }
    }
    private val dots = object : Runnable {
        override fun run() {
            if (!ticking) return
            dotsStep = (dotsStep + 1) % 4
            view.findViewById<TextView>(R.id.compaction_dots).text = ".".repeat(dotsStep)
            handler.postDelayed(this, view.resources.getInteger(R.integer.progress_dialog_dots_step_ms).toLong())
        }
    }

    init { SummarizerModelLine.bind(view, chatId) }

    fun running(state: OperationState.Running) {
        progress = state.progress
        percent(state.percent)
        renderTime()
        if (!ticking) {
            ticking = true
            handler.postDelayed(timer, 1000L)
            handler.postDelayed(dots, view.resources.getInteger(R.integer.progress_dialog_dots_step_ms).toLong())
        }
    }

    fun complete(state: OperationState.Succeeded, message: Int) {
        progress = state.progress
        stop()
        percent(100)
        view.findViewById<TextView>(R.id.compaction_status).setText(message)
        view.findViewById<View>(R.id.compaction_dots).visibility = View.GONE
        renderTime()
    }

    private fun percent(value: Int) {
        view.findViewById<TextView>(R.id.compaction_percent).text =
            view.context.getString(R.string.compaction_dialog_percent, value)
        view.findViewById<LinearProgressIndicator>(R.id.compaction_progress).setProgressCompat(value, true)
    }

    private fun renderTime() {
        val p = progress ?: return
        val now = SystemClock.elapsedRealtime()
        view.findViewById<View>(R.id.progress_dialog_step_row).visibility =
            if (p.finishedAt == null) View.VISIBLE else View.GONE
        view.findViewById<View>(R.id.progress_dialog_context).visibility =
            if (p.finishedAt == null && p.outlineTags && p.label() != SummarizerProgress.Stage.GENERATING_TAGS.label)
                View.VISIBLE else View.GONE
        view.findViewById<TextView>(R.id.progress_dialog_stage).text = view.context.getString(p.label(), p.chunk)
        view.findViewById<TextView>(R.id.progress_dialog_step_time).text = SummarizerProgress.duration(p.stepElapsed(now))
        view.findViewById<TextView>(R.id.progress_dialog_total_time).apply {
            visibility = View.VISIBLE
            text = context.getString(R.string.summarizer_progress_total_time, SummarizerProgress.duration(p.totalElapsed(now)))
        }
        if (p.model.isNotBlank()) view.findViewById<TextView>(R.id.progress_dialog_model).apply {
            visibility = View.VISIBLE
            text = context.getString(R.string.progress_dialog_summarizer_model, p.model)
        }
    }

    fun stop() {
        ticking = false
        handler.removeCallbacks(timer)
        handler.removeCallbacks(dots)
    }
}
