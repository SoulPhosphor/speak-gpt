package org.teslasoft.assistant.ui.util

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.progressindicator.LinearProgressIndicator
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.includes.PdfConversionProgress
import org.teslasoft.assistant.util.summarizer.SummarizerProgress

/** View ownership only. The conversion's clock survives replacing its screen. */
class PdfConversionDialog(
    activity: Activity,
    private val startedAt: Long,
    private val cancel: () -> Unit
) {
    private val handler = Handler(Looper.getMainLooper())
    private val view = activity.layoutInflater.inflate(R.layout.dialog_pdf_conversion, null)
    private var progress: PdfConversionProgress? = null
    private var dotsStep = 0
    private var stopped = false
    private val dialog: AlertDialog = MaterialAlertDialogBuilder(activity, R.style.App_MaterialAlertDialog)
        .setView(view).setCancelable(false).create()
    private val tick = object : Runnable {
        override fun run() {
            if (stopped) return
            dotsStep = (dotsStep + 1) % 4
            view.findViewById<TextView>(R.id.pdf_conversion_dots).text = ".".repeat(dotsStep)
            handler.postDelayed(this, view.resources.getInteger(R.integer.progress_dialog_dots_step_ms).toLong())
        }
    }
    private val timer = object : Runnable {
        override fun run() {
            if (stopped) return
            renderTime()
            handler.postDelayed(this, 1000L)
        }
    }
    init {
        view.findViewById<MaterialButton>(R.id.btn_dialog_action).apply {
            setText(R.string.btn_cancel)
            setOnClickListener { cancel() }
        }
        dialog.setOnDismissListener { stopTicking() }
    }

    fun render(value: PdfConversionProgress) {
        progress = value
        view.findViewById<View>(R.id.pdf_conversion_spinner).visibility = if (value.singlePage) View.VISIBLE else View.GONE
        view.findViewById<LinearProgressIndicator>(R.id.pdf_conversion_bar).apply {
            visibility = if (value.singlePage) View.GONE else View.VISIBLE
            setProgressCompat(value.percent, true)
        }
        view.findViewById<TextView>(R.id.pdf_conversion_status).apply {
            text = when (value.status) {
                PdfConversionProgress.Status.CONVERTING -> context.getString(R.string.pdf_conversion_converting)
                PdfConversionProgress.Status.PROCESSING_FILE -> context.getString(R.string.pdf_conversion_processing_file, value.fileNumber, value.fileCount)
                PdfConversionProgress.Status.PROCESSING -> context.getString(R.string.pdf_conversion_processing)
            }
        }
        view.findViewById<View>(R.id.pdf_conversion_dots).visibility = if (value.singlePage) View.GONE else View.VISIBLE
        renderTime()
        if (!dialog.isShowing) {
            dialog.show()
            handler.post(tick)
            handler.postDelayed(timer, 1000L)
        }
    }

    private fun renderTime() {
        view.findViewById<TextView>(R.id.pdf_conversion_total_time).text = view.context.getString(
            R.string.summarizer_progress_total_time,
            SummarizerProgress.duration(SystemClock.elapsedRealtime() - startedAt)
        )
    }
    private fun stopTicking() {
        stopped = true
        handler.removeCallbacks(tick)
        handler.removeCallbacks(timer)
    }
    fun dismiss() { stopTicking(); dialog.dismiss() }
}
