package org.teslasoft.assistant.ui.util

import android.content.Intent
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.ClickableSpan
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import org.teslasoft.assistant.ui.activities.LogsActivity

/** An inline Error Log shortcut, using the message view's theme link color. */
object DialogErrorLogLink {
    fun attach(dialog: AlertDialog, label: String, chatId: String) {
        if (label.isEmpty()) return
        val message = dialog.findViewById<TextView>(android.R.id.message) ?: return
        attach(message, label, chatId) { dialog.dismiss() }
    }

    fun attach(message: TextView, label: String, chatId: String, onOpen: () -> Unit = {}) {
        val start = message.text.toString().indexOf(label)
        if (start < 0) return
        message.text = SpannableStringBuilder(message.text).apply {
            setSpan(object : ClickableSpan() {
                override fun onClick(widget: View) {
                    widget.context.startActivity(
                        Intent(widget.context, LogsActivity::class.java)
                            .putExtra("type", "crash")
                            .putExtra("chatId", chatId)
                    )
                    onOpen()
                }
            }, start, start + label.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        message.movementMethod = LinkMovementMethod.getInstance()
    }
}
