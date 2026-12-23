package org.teslasoft.assistant.ui.activities

import android.content.Intent
import android.net.Uri
import android.view.View
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.documents.*
import org.teslasoft.assistant.preferences.includes.DocumentImporter

internal val DocumentAccess.icon get() = when (this) {
    DocumentAccess.AVAILABLE -> R.drawable.ic_doc_file_text
    DocumentAccess.LOCKED -> R.drawable.ic_doc_file_lock
    DocumentAccess.DETACHED -> R.drawable.ic_doc_sticky_note_off
}

internal val DocumentAccess.description get() = when (this) {
    DocumentAccess.AVAILABLE -> R.string.doc_available
    DocumentAccess.LOCKED -> R.string.doc_locked
    DocumentAccess.DETACHED -> R.string.doc_detached
}

internal class ChatDocuments(private val screen: ChatActivity) {
    private var dialog: android.app.Dialog? = null
    private var shown: DocumentApproval? = null

    fun hideApproval() {
        shown = null
        dialog?.dismiss()
        dialog = null
    }

    fun showApproval() {
        val session = screen.session
        val run = session.attachedReply ?: session.currentReplyRun
        val pending = run?.documentApproval
        if (shown === pending) return
        hideApproval()
        if (run == null || pending == null || screen.isFinishing || screen.isDestroyed ||
            !screen.chatStartupComplete || session.screen !== screen || screen.chatId != run.state.chatId ||
            !screen.lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.RESUMED)) return
        fun answer(allow: Boolean) {
            if (shown === pending && run.documentApproval === pending && session.screen === screen &&
                screen.chatId == run.state.chatId && (session.attachedReply ?: session.currentReplyRun) === run) {
                pending.answer(allow)
            }
        }
        shown = pending
        dialog = screen.documentDialog()
            .setTitle(R.string.doc_confirm_creation)
            .setMessage(pending.titles.joinToString("\n"))
            .setOnCancelListener { answer(false) }
            .showDocumentActions(primary = R.string.doc_confirm_create, onSecondary = { answer(false) }) {
                answer(true)
            }
    }

    private var creating = false
    private var pending: Pair<String, Long>? = null
    private var loading: Job? = null
    private val picker = screen.registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pending
        pending = null
        if (uri != null && target != null && screen.chatId == target.first) create(target, uri)
    }

    fun bindMenu(close: () -> Unit) {
        val enabled = screen.chatId.isNotBlank() && Preferences.getPreferences(screen, screen.chatId).getDocumentsEnabled()
        for (id in listOf(R.id.action_doc_create, R.id.action_doc_import)) {
            val row = screen.findViewById<View>(id) ?: continue
            row.visibility = if (enabled) View.VISIBLE else View.GONE
            row.setOnClickListener {
                close()
                val target = screen.chatId to ChatSetSourceGeneration.current(screen)
                if (id == R.id.action_doc_create) create(target, null)
                else {
                    pending = target
                    picker.launch(EditableFormats.pickerTypes)
                }
            }
        }
    }

    private fun create(target: Pair<String, Long>, uri: Uri?) = screen.lifecycleScope.launch {
        try {
            val copy = uri?.let { withContext(Dispatchers.IO) { DocumentImporter.editableCopy(screen, it) } }
            if (screen.chatId != target.first) return@launch
            if (copy?.reduced == true) {
                screen.documentDialog().setMessage(R.string.doc_loss)
                    .showDocumentActions(primary = R.string.btn_save) { store(target, copy) }
            } else store(target, copy)
        } catch (cancel: CancellationException) { throw cancel }
        catch (_: Exception) { toast(R.string.doc_import_problem) }
    }

    private fun store(target: Pair<String, Long>, copy: DocumentImporter.EditableCopy?) =
        screen.lifecycleScope.launch {
            val chat = target.first
            if (chat != screen.chatId || deciding || creating) return@launch
            creating = true
            val result = try { withContext(Dispatchers.IO) {
                try {
                    LocalDocuments.create(screen, Preferences.getPreferences(screen, chat), chat, target.second,
                        copy?.markdown.orEmpty(), title = copy?.title.orEmpty())
                } catch (error: Exception) {
                    logDocumentFailure(screen, "manual creation", error)
                    DocumentCreation.Unavailable
                }
            } } finally { creating = false }
            when (result) {
                is DocumentCreation.Saved -> open(chat, result.document)
                DocumentCreation.Full -> Toast.makeText(screen,
                    screen.getString(R.string.document_limit, DocumentPolicy.LIMIT), Toast.LENGTH_LONG).show()
                DocumentCreation.Unavailable -> toast(R.string.document_save_failed)
            }
        }

    private var deciding = false

    fun beforeLeaving(proceed: () -> Unit) {
        if (deciding || creating) return
        val session = screen.session
        val chat = screen.chatId
        if (!session.pendingConversation || session.messages.isNotEmpty() || chat.isBlank()) {
            proceed()
            return
        }
        fun current() = screen.chatId == chat && !screen.isFinishing && !screen.isDestroyed
        deciding = true
        screen.lifecycleScope.launch {
            try {
                val draft = withContext(Dispatchers.IO) { LocalDocuments.draft(screen, chat) }
                if (!current()) return@launch
                if (draft == null || !session.pendingConversation || session.messages.isNotEmpty()) {
                    deciding = false
                    proceed()
                    return@launch
                }
                fun choose(save: Boolean) {
                    screen.lifecycleScope.launch decision@{
                        try {
                            if (!current() || !session.pendingConversation || session.messages.isNotEmpty()) return@decision
                            val done = withContext(Dispatchers.IO) {
                                LocalDocuments.resolveDraft(screen, chat, draft, save)
                            }
                            if (!current()) return@decision
                            if (!done) {
                                toast(R.string.doc_failed)
                                return@decision
                            }
                            if (save) session.finishPendingCommit()
                            refresh()
                            proceed()
                        } catch (cancel: CancellationException) { throw cancel }
                        catch (error: Exception) {
                            logDocumentFailure(screen, "resolve draft", error)
                            toast(R.string.doc_failed)
                        }
                        finally { deciding = false }
                    }
                }
                screen.documentDialog()
                    .setTitle(R.string.doc_discard_artifact)
                    .setMessage(if (draft.items.size == 1) R.string.doc_discard_artifact_message
                        else R.string.doc_discard_artifacts_message)
                    .setOnCancelListener { deciding = false }
                    .showDocumentActions(primary = R.string.btn_save, secondary = R.string.doc_discard,
                        onSecondary = { choose(false) }) { choose(true) }
            } catch (cancel: CancellationException) { throw cancel }
            catch (error: Exception) {
                logDocumentFailure(screen, "read draft", error)
                deciding = false
                toast(R.string.doc_failed)
            }
        }
    }

    private fun open(chat: String, item: DocumentSummary) {
        if (screen.chatId == chat) screen.startActivity(Intent(screen, DocumentEditorActivity::class.java)
            .putExtra("chat", chat).putExtra("document", item.id))
    }

    fun openSavedStatus(target: String) {
        val items = loadHeader(screen.chatId)
        items.singleOrNull { it.id == target }?.let { open(screen.chatId, it); return }
        screen.findViewById<ImageButton>(R.id.btn_documents)?.takeIf { items.isNotEmpty() }
            ?.performClick()
    }

    private fun toast(message: Int) = Toast.makeText(screen, message, Toast.LENGTH_LONG).show()

    fun complete(run: org.teslasoft.assistant.conversation.reply.ReplyRun) {
        if (screen.isFinishing || screen.isDestroyed || screen.chatId != run.state.chatId) return
        refresh()
        val notice = run.takeDocumentNotice() ?: return
        if (notice == R.string.doc_model_saved) {
            toast(notice)
            return
        }
        val message = if (notice == R.string.document_limit)
            screen.getString(notice, DocumentPolicy.LIMIT) else screen.getString(notice)
        screen.documentDialog()
            .setMessage(message).showDocumentActions(secondary = null)
    }

    // Read only the header metadata on the chat startup worker, before the first frame.
    fun loadHeader(chat: String): List<DocumentSummary> {
        if (chat.isBlank()) return emptyList()
        return try { LocalDocuments.withChat(screen, chat) { db, owner -> db.list(owner) }.orEmpty() }
        catch (error: Exception) {
            logDocumentFailure(screen, "load header", error)
            emptyList()
        }
    }

    fun refresh() {
        loading?.cancel()
        val chat = screen.chatId
        loading = screen.lifecycleScope.launch {
            val items = withContext(Dispatchers.IO) { loadHeader(chat) }
            bindHeader(chat, items)
        }
    }

    fun bindHeader(chat: String, items: List<DocumentSummary>) {
        if (screen.chatId != chat) return
        val button = screen.findViewById<ImageButton>(R.id.btn_documents) ?: return
        if (items.isEmpty()) {
            button.visibility = View.GONE
            button.setOnClickListener(null)
            screen.refreshNewChatButton()
            return
        }
        val access = items.minBy { it.access.ordinal }.access
        button.setImageResource(access.icon)
        button.contentDescription = screen.getString(R.string.doc_description,
            screen.getString(R.string.tile_documents_title), screen.getString(access.description))
        button.visibility = View.VISIBLE
        screen.refreshNewChatButton()
        button.setOnClickListener {
            if (items.size == 1) open(chat, items.single())
            else PopupMenu(screen, button, 0, 0, R.style.Widget_App_CompactActionPopup).apply {
                if (android.os.Build.VERSION.SDK_INT >= 29) setForceShowIcon(true)
                for (item in items) {
                    menu.add(screen.getString(R.string.doc_description, item.title,
                        screen.getString(item.access.description))).setIcon(item.access.icon)
                        .setOnMenuItemClickListener { open(chat, item); true }
                }
                show()
            }
        }
    }
}
