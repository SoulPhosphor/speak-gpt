package org.teslasoft.assistant.ui.activities

import android.app.Application
import android.view.View
import android.widget.TextView
import androidx.core.widget.addTextChangedListener
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.google.android.material.button.MaterialButton
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.textfield.TextInputEditText
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.ui.widgets.AppDropdown
import org.teslasoft.assistant.util.summarizer.CompactionVersions
import org.teslasoft.assistant.util.summarizer.SummarizerController
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSession
import org.teslasoft.assistant.util.summarizer.SummarizerPromptSets

/** Hold the in-flight call across rotation without retaining the activity or resending. */
internal class SummaryRefinement(application: Application) : AndroidViewModel(application) {
    data class Request(val versions: CompactionVersions.State, val index: Int, val redo: Boolean)
    var request: Request? = null
    var pending: Deferred<CompactionVersions.State?>? = null

    fun start(chatId: String, input: Request, prompt: String) {
        if (pending != null) return
        val version = input.versions.versions[input.index]
        val source = if (input.redo) version.baseText else version.text
        val app = getApplication<Application>()
        pending = viewModelScope.async {
            try {
                val prefs = Preferences.getPreferences(app, chatId)
                val result = SummarizerController(app) { chatId }.refineSummary(prefs, prompt, source)
                result?.let { CompactionVersions.refined(input.versions, input.index, input.redo, it) }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                null
            }
        }
    }
}

internal fun ConversationSummaryActivity.refineDialog(
    chatId: String, prefs: Preferences, redo: Boolean, cancel: () -> Unit, submit: (String) -> Unit
) {
    val kind = SummarizerPromptSets.Kind.REFINING
    val prompts = SummarizerPromptSets.load(prefs, kind)
    val session = SummarizerPromptSession
    val chosen = session.chosenId(chatId, kind)
    val labels = prompts.map { it.name } + getString(R.string.refine_custom)
    var selected = if (chosen == SummarizerPromptSession.CUSTOM) prompts.size
        else SummarizerPromptSets.selectedIndex(prompts, chosen)
    val body = layoutInflater.inflate(R.layout.dialog_refine_summary, null)
    val dialog = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)
        .setTitle(if (redo) R.string.refine_redo else R.string.refine_summary)
        .setView(body).setOnCancelListener { cancel() }.create()
    val picker = body.findViewById<TextView>(R.id.refine_picker)
    val box = body.findViewById<TextInputEditText>(R.id.refine_draft)
    val action = body.findViewById<MaterialButton>(R.id.btn_dialog_primary_action)
    fun instruction() = prompts.getOrNull(selected)?.text ?: box.text.toString()
    fun refresh() {
        picker.text = labels[selected]
        body.findViewById<View>(R.id.refine_custom_area).visibility =
            if (selected == prompts.size) View.VISIBLE else View.GONE
        action.isEnabled = instruction().isNotBlank()
    }
    box.setText(session.draft(chatId))
    box.addTextChangedListener {
        session.editDraft(chatId, it.toString())
        action.isEnabled = instruction().isNotBlank()
    }
    body.findViewById<View>(R.id.refine_clear).setOnClickListener { box.setText("") }
    picker.setOnClickListener {
        AppDropdown.show(picker, labels, selected) { index ->
            selected = index
            session.choose(chatId, kind, prompts.getOrNull(index)?.id ?: SummarizerPromptSession.CUSTOM)
            refresh()
        }
    }
    body.findViewById<MaterialButton>(R.id.btn_dialog_destructive_action).apply {
        setText(R.string.btn_cancel)
        setOnClickListener { dialog.cancel() }
    }
    action.setText(R.string.refine_action)
    action.setOnClickListener {
        session.choose(chatId, kind, prompts.getOrNull(selected)?.id ?: SummarizerPromptSession.CUSTOM)
        dialog.dismiss()
        submit(instruction())
    }
    refresh()
    dialog.show()
}
