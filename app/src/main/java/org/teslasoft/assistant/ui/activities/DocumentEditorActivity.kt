package org.teslasoft.assistant.ui.activities

import android.os.Bundle
import android.view.View
import android.widget.*
import androidx.activity.addCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.core.widget.doBeforeTextChanged
import androidx.core.widget.doOnTextChanged
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.documents.*
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.util.ScreenChrome

internal class DocumentState : ViewModel() {
    lateinit var item: DocumentSummary
    lateinit var draft: DocumentDraft
    var saved = ""
    var pending: PendingTyping? = null
    val typing = TypingHistory()
    val pendingFormats = mutableSetOf<InlineFormat>()
    val editor = Any()
    var key: DocumentEditing.Key? = null
    override fun onCleared() {
        key?.let { DocumentEditing.draft(it, editor, false) }
        super.onCleared()
    }
    var cursor = 0
    var exporting: String? = null
    val ready get() = ::draft.isInitialized
    private var saving: Deferred<Boolean>? = null

    suspend fun awaitSave() { saving?.join() }

    // Both the commit and the bookkeeping survive a replaced Activity. The
    // caller supplies only app storage and stable IDs, never a screen.
    suspend fun save(restore: String?, owner: CoroutineScope = viewModelScope,
                     write: suspend (Long, String) -> Boolean): Boolean {
        val source = restore ?: draft.source
        val revision = item.revision
        val job = owner.async {
            val committed = try { write(revision, source) }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) { false }
            if (!committed) return@async false
            if (source != saved) item = item.copy(revision = revision + 1)
            saved = source
            if (restore != null && pending == null) draft = DocumentDraft(restore)
            key?.let { DocumentEditing.draft(it, editor, pending != null || draft.source != saved) }
            true
        }
        saving = job
        return job.await()
    }
}

class DocumentEditorActivity : FragmentActivity() {
    private val state by viewModels<DocumentState>()
    private val chat by lazy { requireNotNull(intent.getStringExtra("chat")) }
    private val id by lazy { requireNotNull(intent.getStringExtra("document")) }
    private lateinit var field: DocumentField
    private lateinit var saveButton: ImageButton
    private lateinit var lock: ImageButton
    private lateinit var view: MarkdownView
    private val key by lazy { DocumentEditing.Key(chat, id) }
    private var readOnly = false
    private val blocked get() = readOnly || key in DocumentEditing.busy.value
    private fun dirty() = state.pending != null || state.draft.source != state.saved
    private fun markDraft() = DocumentEditing.draft(key, state.editor, dirty())
    private var busy = false
    private var painting = false
    private var replaying = false
    private val formats = mapOf(
        R.id.document_format_bold to InlineFormat.BOLD,
        R.id.document_format_italic to InlineFormat.ITALIC,
        R.id.document_format_strikethrough to InlineFormat.STRIKE
    )
    private val alignments = mapOf(
        R.id.document_format_align_left to DocumentAlignment.LEFT,
        R.id.document_format_align_center to DocumentAlignment.CENTER,
        R.id.document_format_align_right to DocumentAlignment.RIGHT,
        R.id.document_format_align_justify to DocumentAlignment.JUSTIFY
    )
    private val pendingFormats get() = state.pendingFormats
    private val exportPicker = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val ext = state.exporting
        state.exporting = null
        if (uri != null && ext != null) runAction {
            val source = state.draft.source
            withContext(Dispatchers.IO) {
                checkNotNull(contentResolver.openOutputStream(uri, "wt")).use { out ->
                    DocumentExport.write(source, ext, out)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_document_editor)
        field = findViewById(R.id.doc_field)
        lock = findViewById(R.id.doc_lock)
        saveButton = findViewById(R.id.btn_save)
        val back = findViewById<View>(R.id.btn_back)
        val menu = findViewById<View>(R.id.doc_options)
        val bar = findViewById<View>(R.id.action_bar)
        ScreenChrome.apply(this, bar, back, lock, saveButton, menu)
        ScreenChrome.fitSystemBarsAndKeyboard(findViewById(R.id.root), bar, findViewById(R.id.doc_content))
        field.isEnabled = false
        state.key = key
        back.setOnClickListener { leave() }
        onBackPressedDispatcher.addCallback(this) { leave() }
        saveButton.setOnClickListener { save(false) }
        lock.setOnClickListener {
            if (state.ready && !busy) access(if (state.item.access == DocumentAccess.AVAILABLE)
                DocumentAccess.LOCKED else DocumentAccess.AVAILABLE)
        }
        menu.setOnClickListener { if (state.ready && !busy) options(it) }
        runAction {
            state.awaitSave()
            if (!state.ready) {
                val (item, source) = database { db, owner ->
                    val item = db.list(owner).single { it.id == id }
                    item to checkNotNull(db.read(owner, id))
                }
                state.item = item
                state.saved = source
                state.draft = DocumentDraft(source)
            }
            view = withContext(Dispatchers.Default) { state.draft.view() }
            if (flush()) paint(state.cursor) else {
                // Keep a still-unmapped edit visible after recreation, including
                // a selection spanning protected syntax. Undo can discard it.
                field.setText(state.pending?.visible(view.text) ?: view.text)
                field.setSelection(state.cursor.coerceIn(0, field.length()))
            }
            header()
            field.isEnabled = true
            markDraft()
            bindToolbar()
            field.moved = {
                if (!painting && !busy && state.pending == null && field.length() == view.text.length) selection()
            }
            var deleted = ""
            field.doBeforeTextChanged { chars, start, count, _ ->
                if (!painting && !replaying && chars != null) {
                    deleted = if (count == 0) "" else android.text.TextUtils.substring(chars, start, start + count)
                }
            }
            field.doOnTextChanged { chars, start, removed, added ->
                if (!painting && chars != null && (removed != 0 || added != 0)) {
                    val changes = state.pending ?: PendingTyping()
                    val inserted = android.text.TextUtils.substring(chars, start, start + added)
                    if (!replaying && deleted == inserted) return@doOnTextChanged
                    val hadRedo = state.typing.canRedo
                    if (!replaying) state.typing.record(start, deleted, inserted, android.os.SystemClock.uptimeMillis())
                    changes.change(start, removed, inserted)
                    val first = state.pending == null
                    state.pending = changes.takeUnless { it.empty }
                    state.cursor = start + added
                    if (first || changes.empty) markDraft()
                    if (!replaying && (first || changes.empty || hadRedo)) updateHistoryButtons()
                }
            }
            observeDocument()
        }
    }

    private fun observeDocument() {
        val listener = field.keyListener
        val movement = field.movementMethod
        val notice = findViewById<TextView>(R.id.doc_edit_notice)
        val toolbar = findViewById<View>(R.id.doc_toolbar)
        fun pause(value: Boolean) {
            if (readOnly == value) return
            readOnly = value
            // Changing selectable mode reassigns the Editable and triggers
            // TextWatchers. That is a display change, never a user draft.
            val start = field.selectionStart
            val end = field.selectionEnd
            painting = true
            try {
                field.setTextIsSelectable(value)
                field.keyListener = if (value) null else listener
                field.movementMethod = movement
                field.isCursorVisible = !value
                field.isFocusableInTouchMode = true
                field.isLongClickable = true
                if (start >= 0 && end >= 0) field.setSelection(start, end)
                val ime = getSystemService(INPUT_METHOD_SERVICE) as android.view.inputmethod.InputMethodManager
                if (value) ime.hideSoftInputFromWindow(field.windowToken, 0)
                ime.restartInput(field)
            } finally { painting = false }
            saveButton.isEnabled = !value
            toolbar.visibility = if (value) View.GONE else View.VISIBLE
        }
        lifecycleScope.launch {
            var previous: Boolean? = null
            DocumentEditing.busy.collect { active ->
                val locked = key in active
                if (previous == locked) return@collect
                previous = locked
                if (locked) {
                    pause(true)
                    notice.setText(if (dirty()) R.string.doc_ai_draft else R.string.doc_ai_busy)
                    notice.visibility = View.VISIBLE
                    return@collect
                }
                // A screen opened during generation may still show the prior
                // revision. Refresh only a clean editor, before enabling input.
                while (busy) delay(40)
                notice.visibility = View.GONE
                try {
                    val revision = state.item.revision
                    val updated = database { db, owner ->
                        val item = db.list(owner).single { it.id == id }
                        item to if (item.revision != revision) checkNotNull(db.read(owner, id)) else null
                    }
                    if (key in DocumentEditing.busy.value || state.item.revision != revision) return@collect
                    val source = updated.second
                    if (source != null && dirty()) {
                        notice.setText(R.string.doc_newer_version)
                        notice.visibility = View.VISIBLE
                    } else {
                        state.item = updated.first
                        if (source != null) {
                            pause(true)
                            val cursor = field.selectionEnd
                            state.saved = source
                            state.draft = DocumentDraft(source)
                            state.typing.clear()
                            pendingFormats.clear()
                            paint(cursor)
                        }
                        header()
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (_: Exception) { toast(R.string.doc_failed) }
                finally { if (key !in DocumentEditing.busy.value) pause(false) }
            }
        }
    }

    override fun onStop() {
        if (::field.isInitialized) state.cursor = field.selectionEnd.coerceAtLeast(0)
        super.onStop()
    }

    private fun runAction(action: suspend () -> Unit) {
        if (busy) return
        busy = true
        lifecycleScope.launch {
            try { action() }
            catch (cancel: CancellationException) { throw cancel }
            catch (_: Exception) {
                toast(R.string.doc_failed)
                if (!::view.isInitialized) finish()
            } finally {
                if (state.ready) markDraft()
                busy = false
            }
        }
    }

    private suspend fun <T : Any> database(block: (EditableDocumentStore, String) -> T): T =
        withContext(Dispatchers.IO) { checkNotNull(LocalDocuments.withChat(applicationContext, chat, block)) }

    private fun header() {
        title = state.item.title
        lock.contentDescription = getString(state.item.access.description)
        lock.setImageResource(if (state.item.access == DocumentAccess.AVAILABLE)
            R.drawable.ic_doc_lock_open else R.drawable.ic_lock)
    }

    private fun toast(message: Int) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    private suspend fun paint(cursor: Int, end: Int = cursor) {
        val projection = withContext(Dispatchers.Default) { state.draft.view() }
        val styled = withContext(Dispatchers.Default) { projection.render() }
        view = projection
        if (state.pending != null) return
        painting = true
        try {
            field.setText(styled)
            field.setSelection(cursor.coerceIn(0, styled.length), end.coerceIn(0, styled.length))
        } finally { painting = false }
        selection()
    }

    private fun bounds(): Pair<Int, Int> {
        val a = field.selectionStart.coerceIn(0, view.text.length)
        val b = field.selectionEnd.coerceIn(0, view.text.length)
        return minOf(a,b) to maxOf(a,b)
    }

    private fun selection() {
        val (start, end) = bounds()
        val blocks = view.selected(start, end)
        fun selected(id: Int, condition: (MarkdownBlock) -> Boolean) {
            findViewById<View>(id).isSelected = blocks.isNotEmpty() && blocks.all(condition)
        }
        selected(R.id.document_format_list) { it.kind == BlockKind.BULLET }
        selected(R.id.document_format_list_ordered) { it.kind == BlockKind.NUMBER }
        selected(R.id.document_format_quote) { it.kind == BlockKind.QUOTE }
        selected(R.id.document_format_type) { it.level > 0 && it.level == blocks.first().level }
        findViewById<View>(R.id.document_format_link).isSelected = view.spans.any {
            it.link != null && view.visual(it.content) <= start && view.visual(it.contentEnd) >= end
        }
        alignments.forEach { (button, value) ->
            findViewById<View>(button).isSelected = blocks.isNotEmpty() &&
                blocks.all { (it.alignment ?: DocumentAlignment.LEFT) == value }
        }
        formats.forEach { (button, value) ->
            findViewById<View>(button).isSelected = value in pendingFormats || view.spans.any {
                it.format == value && view.visual(it.content) <= start && view.visual(it.contentEnd) >= end
            }
        }
        updateHistoryButtons()
    }

    private fun updateHistoryButtons() {
        findViewById<View>(R.id.document_format_undo_2).isEnabled = state.typing.canUndo || state.draft.canUndo || state.pending != null
        findViewById<View>(R.id.document_format_redo_2).isEnabled = state.typing.canRedo || (state.pending == null && !state.typing.canUndo && state.draft.canRedo)
    }

    /** Materialize changes only at an explicit editor action or recreation. */
    private suspend fun flush(): Boolean {
        val latest = state.pending ?: return true
        val version = latest.version
        val changes = latest.snapshot()
        val previous = view
        val cursor = state.cursor
        val marker = pendingFormats.joinToString("") { it.marker }
        val parsed = withContext(Dispatchers.Default) {
            try {
                val edits = changes.flatMap { edit ->
                    val value = edit.replacement
                    val typed = if (marker.isEmpty() || value.isBlank()) value
                        else marker + value + marker.reversed()
                    previous.replacement(edit.from, edit.until, typed)
                }
                val next = DocumentMarkdown.apply(previous.source, edits)
                DocumentMarkdown.parse(next).also { DocumentMarkdown.validateParsed(previous, it) }
            } catch (_: IllegalArgumentException) { null }
        }
        if (state.pending !== latest || version != latest.version || view !== previous) return false
        if (parsed == null) {
            toast(R.string.doc_unsupported)
            return false
        }
        state.draft.commit(state.draft.generation, parsed.source, changes.first().from, cursor, parsed)
        view = parsed
        state.pending = null
        state.typing.clear()
        pendingFormats.clear()
        if (field.isEnabled && (marker.isNotEmpty() || !parsed.text.contentEquals(field.text ?: ""))) {
            paint(cursor)
        } else updateHistoryButtons()
        return state.pending == null
    }

    private fun command(preserveText: Boolean = false, operation: (Int, Int) -> String) = runAction {
        if (!flush()) return@runAction
        val (start, end) = bounds()
        val original = view
        val parsed = try {
            withContext(Dispatchers.Default) {
                val next = operation(start, end)
                if (next == original.source) original else DocumentMarkdown.parse(next).also {
                    DocumentMarkdown.validateParsed(original, it)
                    if (preserveText) require(it.text == original.text)
                }
            }
        }
        catch (_: IllegalArgumentException) { toast(R.string.doc_unsupported); return@runAction }
        if (state.pending != null || blocked || view !== original) return@runAction
        if (parsed === original) { selection(); return@runAction }
        DocumentEditing.draft(key, state.editor, true)
        state.typing.clear()
        state.draft.commit(state.draft.generation, parsed.source, start, end, parsed)
        view = parsed
        paint(start, end)
    }

    private fun bindToolbar() {
        fun bind(button: Int, action: () -> Unit) {
            findViewById<View>(button).setOnClickListener { if (!busy && !blocked) action() }
        }
        formats.forEach { (button, format) -> bind(button) {
            command { start, end ->
                if (start == end) {
                    if (!pendingFormats.add(format)) pendingFormats.remove(format)
                    view.source
                } else view.toggle(start, end, format)
            }
        } }
        alignments.forEach { (button, alignment) -> bind(button) {
            command { start, end -> view.align(start, end, alignment) }
        } }
        fun replay(redo: Boolean) {
            replaying = true
            try {
                state.typing.replay(redo) { start, removed, inserted ->
                    field.text?.replace(start, start + removed, inserted)
                    field.setSelection(start + inserted.length)
                }
                if (!state.typing.canUndo) state.pending = null
                markDraft()
                updateHistoryButtons()
            } finally { replaying = false }
        }
        bind(R.id.document_format_undo_2) { runAction {
            if (state.typing.canUndo) replay(false)
            else if (state.pending == null) {
                state.typing.clear()
                state.draft.undo()?.let { paint(it) }
            }
        } }
        bind(R.id.document_format_redo_2) { runAction {
            if (state.typing.canRedo) replay(true)
            else if (state.pending == null) state.draft.redo()?.let { paint(it) }
        } }
        bind(R.id.document_format_type) {
            val names = (0..6).map { if (it == 0) getString(R.string.doc_normal) else getString(R.string.doc_heading, it) }
            dialog().setTitle(R.string.document_format_type).setItems(names.toTypedArray()) { _, level ->
                command(preserveText = true) { a,b ->
                    view.prefix(a,b, if (level == 0) "" else "#".repeat(level) + " ", true)
                }
            }.show()
        }
        mapOf(R.id.document_format_list to "- ", R.id.document_format_list_ordered to "1. ",
            R.id.document_format_quote to "> ").forEach { (button, marker) ->
            bind(button) { command { a,b -> view.prefix(a,b,marker,false) } }
        }
        bind(R.id.document_format_link) {
            val (start,end) = bounds()
            val existing = view.spans.firstOrNull {
                it.link != null && view.visual(it.content) <= start && view.visual(it.contentEnd) >= end
            }
            prompt(R.string.document_format_link, existing?.link.orEmpty()) { url ->
                command { a,b ->
                    require((url.startsWith("https://") || url.startsWith("http://")) &&
                        url.none { it.isWhitespace() || it in "()<>\\" })
                    if (existing != null) view.source.replaceRange(existing.contentEnd, existing.end, "]($url)")
                    else {
                        require(a < b)
                        view.replace(a,b,"[" + view.text.substring(a,b) + "]($url)")
                    }
                }
            }
        }
    }

    private fun dialog() = MaterialAlertDialogBuilder(this, R.style.App_MaterialAlertDialog)

    private fun prompt(label: Int, value: String, accept: (String) -> Unit) {
        val input = EditText(this).apply { setSingleLine(); setText(value); contentDescription = getString(label) }
        dialog().setTitle(label).setView(input).setNegativeButton(android.R.string.cancel,null)
            .setPositiveButton(android.R.string.ok) { _, _ -> accept(input.text.toString()) }.show()
    }

    private fun access(target: DocumentAccess) {
        fun change() = runAction {
            check(database { db, owner -> db.setAccess(owner, id, state.item.access, target) })
            state.item = state.item.copy(access = target)
            header()
        }
        if (state.item.access == DocumentAccess.DETACHED) {
            dialog().setTitle(R.string.doc_allow).setMessage(R.string.doc_allow_prompt)
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok) { _,_ -> change() }.show()
        } else change()
    }

    private fun options(anchor: View) {
        val popup = PopupMenu(this, anchor)
        fun item(title: Int, action: () -> Unit) {
            popup.menu.add(title).setOnMenuItemClickListener { action(); true }
        }
        item(R.string.doc_rename) {
            prompt(R.string.doc_rename, state.item.title) { name ->
                runAction {
                    check(database { db, owner -> db.rename(owner, id, name) })
                    state.item = state.item.copy(title = name)
                    header()
                }
            }
        }
        item(R.string.doc_history) { history() }
        item(R.string.doc_export) {
            runAction {
                if (!flush()) return@runAction
                val formats = arrayOf("Markdown (.md)", "Plain Text (.txt)", "Word (.docx)")
                dialog().setTitle(R.string.doc_export).setItems(formats) { _, index ->
                    val extension = listOf("md","txt","docx")[index]
                    state.exporting = extension
                    exportPicker.launch(state.item.title + "." + extension)
                }.show()
            }
        }
        if (state.item.access == DocumentAccess.DETACHED) {
            item(R.string.doc_restore_access) { access(DocumentAccess.AVAILABLE) }
        } else item(R.string.doc_remove_access) { access(DocumentAccess.DETACHED) }
        item(R.string.doc_delete) {
            dialog().setMessage(R.string.doc_delete_prompt).setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(R.string.btn_delete) { _,_ -> runAction {
                    check(database { db, owner -> db.delete(owner, id) })
                    withContext(Dispatchers.IO) { LocalDocuments.draft(applicationContext, chat) }
                    finish()
                } }.show()
        }
        popup.show()
    }

    private fun history() = runAction {
        if (!flush()) return@runAction
        val versions = database { db, owner -> db.history(owner, id) }
        if (versions.isEmpty()) { toast(R.string.doc_empty_history); return@runAction }
        val labels = versions.map {
            val author = getString(if (it.author == DocumentAuthor.USER) R.string.doc_user else R.string.doc_model)
            java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.editedAt)) + " · " + author
        }
        dialog().setTitle(R.string.doc_history).setItems(labels.toTypedArray()) { _, index ->
            runAction {
                val old = database { db, owner -> checkNotNull(db.read(owner, id, versions[index].revision)) }
                val preview = withContext(Dispatchers.Default) { DocumentMarkdown.parse(old).render() }
                val review = dialog().setTitle(labels[index]).setMessage(preview)
                    .setNegativeButton(android.R.string.cancel,null)
                if (!blocked && state.saved == state.draft.source && state.pending == null) {
                    review.setPositiveButton(R.string.doc_restore) { _,_ -> save(false, old) }
                }
                review.show()
            }
        }.show()
    }

    private fun save(exit: Boolean, restore: String? = null) = runAction {
        if (blocked || !flush() || blocked) return@runAction
        val app = applicationContext
        val target = key
        val success = state.save(restore) { revision, source ->
            withContext(Dispatchers.IO) {
                LocalDocuments.withChat(app, target.chat) { db, owner ->
                    db.save(owner, target.id, revision, source)
                } == true
            }
        }
        if (!success) {
            SaveIconFlash.flashError(saveButton)
            toast(R.string.doc_conflict)
            return@runAction
        }
        if (restore != null && state.pending == null) {
            state.typing.clear()
            paint(0)
        }
        SaveIconFlash.flash(saveButton)
        toast(R.string.companion_editor_saved_toast)
        if (exit && state.pending == null) finish()
    }

    private fun leave() {
        if (busy) return
        if (state.ready && state.pending != null && state.draft.source == state.saved &&
            view.text.contentEquals(field.text ?: "")) state.pending = null
        if (!state.ready || (state.pending == null && state.draft.source == state.saved)) {
            finish()
            return
        }
        val actions = layoutInflater.inflate(R.layout.dialog_cancel_discard_save_row, null)
        val popup = dialog().setTitle(R.string.name_style_unsaved_title).setMessage(R.string.doc_unsaved)
            .setView(actions).create()
        fun action(id: Int, label: Int, block: () -> Unit) {
            actions.findViewById<Button>(id).apply {
                setText(label)
                setOnClickListener { popup.dismiss(); block() }
            }
        }
        action(R.id.btn_dialog_cancel_action, android.R.string.cancel) {}
        action(R.id.btn_dialog_discard_action, R.string.doc_discard) { finish() }
        action(R.id.btn_dialog_save_action, R.string.btn_save) { save(true) }
        popup.show()
    }
}
