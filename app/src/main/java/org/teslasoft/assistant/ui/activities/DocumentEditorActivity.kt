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
import org.teslasoft.assistant.ui.util.CompactActionPopup
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collect
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.documents.*
import org.teslasoft.assistant.ui.util.SaveIconFlash
import org.teslasoft.assistant.ui.util.ScreenChrome

// Keep the stored bytes separate from the clean editing baseline. Displaying
// legacy alignment markup must neither dirty the draft nor hide a real write.
internal class DocumentBaseline(item: DocumentSummary, val stored: String) {
    val source = if (item.author == DocumentAuthor.MODEL) DocumentMarkdown.modelSource(stored) else stored
}

internal class DocumentState : ViewModel() {
    lateinit var item: DocumentSummary
    lateinit var draft: DocumentDraft
    var saved = ""
    private var originalSource: String? = null

    fun loadBaseline(baseline: DocumentBaseline) {
        saved = baseline.source
        originalSource = baseline.stored.takeUnless { it == saved }
        draft = DocumentDraft(saved)
    }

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
            if (source != (originalSource ?: saved)) item = item.copy(revision = revision + 1)
            originalSource = null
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

    override fun onResume() {
        super.onResume()
        if (::field.isInitialized) field.traceKeyboard(
            org.teslasoft.assistant.preferences.Preferences.getPreferences(this, "")
                .getKeyboardDocumentInteractionDebugging())
    }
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
    private var replayFormats: Set<InlineFormat>? = null
    private val replaying get() = replayFormats != null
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
        androidx.core.view.WindowCompat.setDecorFitsSystemWindows(window, false)
        setContentView(R.layout.activity_document_editor)
        field = findViewById(R.id.doc_field)
        lock = findViewById(R.id.doc_lock)
        saveButton = findViewById(R.id.btn_save)
        val back = findViewById<View>(R.id.btn_back)
        val menu = findViewById<View>(R.id.doc_options)
        val bar = findViewById<View>(R.id.action_bar)
        ScreenChrome.apply(this, bar, back, lock, saveButton, menu)
        if (android.os.Build.VERSION.SDK_INT >= 29) field.matchChatHandleSize()
        field.bindKeyboard(findViewById(R.id.root), bar)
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
                    item to DocumentBaseline(item, checkNotNull(db.read(owner, id)))
                }
                state.item = item
                state.loadBaseline(source)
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
            var hadSelection = false
            field.moved = {
                if (!painting && !busy && field.selectionStart >= 0 &&
                    (hadSelection || field.selectionStart != field.selectionEnd || field.selectionEnd != state.cursor)) {
                    hadSelection = field.selectionStart != field.selectionEnd
                    selection()
                    state.cursor = field.selectionEnd.coerceAtLeast(0)
                }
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
                    // Keyboards often resend the whole composing word. Record only
                    // the changed part so toggling a button cannot restyle its prefix.
                    val prefix = if (replaying || removed == 0) 0 else deleted.commonPrefixWith(inserted).length
                    if (prefix > 0) changes.forEachStyle(start, start + prefix) { a, b, formats ->
                        field.styleInsertion(a, b, formats.toSet())
                    }
                    if (!replaying && prefix == removed && prefix == added) return@doOnTextChanged
                    val at = start + prefix
                    val delta = inserted.substring(prefix)
                    val hadRedo = state.typing.canRedo
                    val active = replayFormats ?: pendingFormats
                    if (!replaying) state.typing.record(at, deleted.substring(prefix), delta, android.os.SystemClock.uptimeMillis(), active, changes)
                    changes.change(at, removed - prefix, delta, active.toList())
                    field.styleInsertion(at, start + added, active)
                    field.changed(start, start + added)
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
                        item to if (item.revision != revision) DocumentBaseline(item, checkNotNull(db.read(owner, id))) else null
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
                            state.loadBaseline(source)
                            state.typing.clear()
                            pendingFormats.clear()
                            paint(cursor)
                        }
                        header()
                    }
                } catch (cancel: CancellationException) { throw cancel }
                catch (error: Exception) {
                    logDocumentFailure(this@DocumentEditorActivity, "editor save", error)
                    toast(R.string.doc_failed)
                }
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
            catch (error: Exception) {
                logDocumentFailure(this@DocumentEditorActivity, "editor action", error)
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
        val color = field.currentTextColor
        val styled = withContext(Dispatchers.Default) { projection.render(color) }
        view = projection
        if (state.pending != null) return
        painting = true
        try {
            field.setText(styled)
            field.changed(0, styled.length)
            field.setSelection(cursor.coerceIn(0, styled.length), end.coerceIn(0, styled.length))
        } finally { painting = false }
        selection()
    }

    private fun bounds(): Pair<Int, Int> {
        fun offset(value: Int) = (state.pending?.original(value) ?: value).coerceIn(0, view.text.length)
        val a = offset(field.selectionStart)
        val b = offset(field.selectionEnd)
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
            val rangeSelected = field.selectionStart != field.selectionEnd
            val active = if (!rangeSelected) value in pendingFormats else {
                val buffer = field.text
                val a = minOf(field.selectionStart, field.selectionEnd).coerceAtLeast(0)
                val b = maxOf(field.selectionStart, field.selectionEnd).coerceAtLeast(a)
                (buffer != null && buffer.getSpans(a, b, TypedStyle::class.java).any {
                    value in it.formats && buffer.getSpanStart(it) <= a && buffer.getSpanEnd(it) >= b
                }) || (start != end && view.spans.any {
                    it.format == value && view.visual(it.content) <= start && view.visual(it.contentEnd) >= end
                })
            }
            findViewById<View>(button).isSelected = active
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
        val changes = latest.snapshot(literal = true, view = view)
        val previous = view
        val cursor = state.cursor
        val prepared = withContext(Dispatchers.Default) {
            try {
                val edits = changes.flatMap { edit ->
                    previous.typingEdits(edit.from, edit.until, edit.replacement)
                }
                val next = DocumentMarkdown.apply(previous.source, edits)
                DocumentDraft.Prepared(previous.source, DocumentMarkdown.parse(next).also {
                    DocumentMarkdown.validateParsed(previous, it)
                })
            } catch (_: IllegalArgumentException) { null }
        }
        if (state.pending !== latest || version != latest.version || view !== previous) return false
        if (prepared == null || (field.isEnabled && !prepared.view.text.contentEquals(field.text ?: ""))) {
            toast(R.string.doc_unsupported)
            return false
        }
        state.draft.commit(prepared, changes.first().from, cursor)
        view = prepared.view
        state.pending = null
        state.typing.clear()
        if (field.isEnabled) {
            // Reconcile Android's expanding spans with the saved paragraph
            // boundaries without replacing the Editable or moving the caret.
            view.restyle(field, changes.first().visibleRange.first, changes.last().visibleRange.last)
            selection()
        } else updateHistoryButtons()
        return state.pending == null
    }

    private fun command(preserveText: Boolean = false, operation: (Int, Int) -> String) = runAction {
        if (!flush()) return@runAction
        val (start, end) = bounds()
        val original = view
        val prepared = try {
            withContext(Dispatchers.Default) {
                val next = operation(start, end)
                val result = if (next == original.source) original else DocumentMarkdown.parse(next).also {
                    DocumentMarkdown.validateParsed(original, it)
                    if (preserveText) require(it.text == original.text)
                }
                DocumentDraft.Prepared(original.source, result)
            }
        }
        catch (_: IllegalArgumentException) { toast(R.string.doc_unsupported); return@runAction }
        if (state.pending != null || blocked || view !== original) return@runAction
        val parsed = prepared.view
        if (parsed === original) { selection(); return@runAction }
        DocumentEditing.draft(key, state.editor, true)
        state.typing.clear()
        state.draft.commit(prepared, start, end)
        view = parsed
        if (parsed.text == original.text) {
            parsed.restyle(field, start, end)
            selection()
        } else paint(start, end)
    }

    private fun bindToolbar() {
        fun bind(button: Int, action: () -> Unit) {
            findViewById<View>(button).setOnClickListener { if (!busy && !blocked) action() }
        }
        formats.forEach { (button, format) -> bind(button) {
            if (field.selectionStart >= 0 && field.selectionStart == field.selectionEnd) {
                if (!pendingFormats.add(format)) pendingFormats.remove(format)
                selection()
            } else {
                pendingFormats.remove(format)
                command(preserveText = true) { start, end -> view.toggle(start, end, format) }
            }
        } }
        alignments.forEach { (button, alignment) -> bind(button) {
            command { start, end -> view.align(start, end, alignment) }
        } }
        fun replay(redo: Boolean) {
            try {
                state.typing.replay(redo) { start, removed, inserted, active ->
                    replayFormats = active
                    field.text?.replace(start, start + removed, inserted)
                    field.setSelection(start + inserted.length)
                }
                if (!state.typing.canUndo) state.pending = null
                markDraft()
                updateHistoryButtons()
            } finally { replayFormats = null }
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
            documentDialog().setTitle(R.string.document_format_type).setItems(names.toTypedArray()) { _, level ->
                command(preserveText = true) { a,b ->
                    view.prefix(a,b, if (level == 0) "" else "#".repeat(level) + " ", true)
                }
            }.show()
        }
        mapOf(R.id.document_format_list to "- ", R.id.document_format_list_ordered to "1. ",
            R.id.document_format_quote to "> ").forEach { (button, marker) ->
            bind(button) { command { a,b -> view.prefix(a,b,marker,false) } }
        }
        bind(R.id.document_format_link) { runAction {
            if (!flush()) return@runAction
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
        } }
    }

    private fun prompt(label: Int, value: String, accept: (String) -> Unit) {
        val panel = layoutInflater.inflate(R.layout.dialog_name_entry, null)
        panel.findViewById<com.google.android.material.textfield.TextInputLayout>(R.id.name_entry_layout)
            .hint = getString(label)
        val input = panel.findViewById<EditText>(R.id.name_entry_field)
        if (label == R.string.document_format_link) {
            input.inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
        }
        input.setText(value)
        documentDialog().setTitle(label).showDocumentActions(panel) { accept(input.text.toString()) }
    }

    private fun access(target: DocumentAccess) {
        fun change() = runAction {
            check(database { db, owner -> db.setAccess(owner, id, state.item.access, target) })
            state.item = state.item.copy(access = target)
            header()
        }
        if (state.item.access == DocumentAccess.DETACHED) {
            documentDialog().setTitle(R.string.doc_allow).setMessage(R.string.doc_allow_prompt)
                .showDocumentActions { change() }
        } else change()
    }

    private fun options(anchor: View) {
        val actions = linkedMapOf<Int, () -> Unit>()
        fun item(title: Int, action: () -> Unit) {
            actions[title] = action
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
            showDocumentExport { extension ->
                runAction {
                    if (!flush()) return@runAction
                    state.exporting = extension
                    exportPicker.launch(state.item.title + "." + extension)
                }
            }
        }
        if (state.item.access == DocumentAccess.DETACHED) {
            item(R.string.doc_restore_access) { access(DocumentAccess.AVAILABLE) }
        } else item(R.string.doc_remove_access) { access(DocumentAccess.DETACHED) }
        item(R.string.doc_delete) {
            documentDialog().setMessage(R.string.doc_delete_prompt).showDocumentActions(primary = R.string.btn_delete) {
                runAction {
                    check(database { db, owner -> db.delete(owner, id) })
                    withContext(Dispatchers.IO) { LocalDocuments.draft(applicationContext, chat) }
                    finish()
                }
            }
        }
        val popup = CompactActionPopup(this, anchor)
        actions.keys.forEachIndexed { index, title -> popup.add(title, index, getString(title)) }
        popup.onAction { title ->
            actions.getValue(title).invoke()
            true
        }.show()
    }

    private fun history() = runAction {
        if (!flush()) return@runAction
        val versions = database { db, owner -> db.history(owner, id) }
        if (versions.isEmpty()) { toast(R.string.doc_empty_history); return@runAction }
        val labels = versions.map {
            val author = getString(if (it.author == DocumentAuthor.USER) R.string.doc_user else R.string.doc_model)
            java.text.DateFormat.getDateTimeInstance().format(java.util.Date(it.editedAt)) + " · " + author
        }
        documentDialog().setTitle(R.string.doc_history).setItems(labels.toTypedArray()) { _, index ->
            runAction {
                val old = database { db, owner -> checkNotNull(db.read(owner, id, versions[index].revision)) }
                val color = field.currentTextColor
                val preview = withContext(Dispatchers.Default) { DocumentMarkdown.parse(old).render(color) }
                val review = documentDialog().setTitle(labels[index]).setMessage(preview)
                if (!blocked && state.saved == state.draft.source && state.pending == null) {
                    review.showDocumentActions(primary = R.string.doc_restore) { save(false, old) }
                } else {
                    review.showDocumentActions(primary = R.string.btn_cancel, secondary = null)
                }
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
        val popup = documentDialog().setTitle(R.string.name_style_unsaved_title).setMessage(R.string.doc_unsaved)
            .setView(actions).create()
        fun action(id: Int, label: Int, block: () -> Unit) {
            actions.findViewById<Button>(id).apply {
                setText(label)
                setOnClickListener { popup.dismiss(); block() }
            }
        }
        action(R.id.btn_dialog_cancel_action, R.string.btn_cancel) {}
        action(R.id.btn_dialog_discard_action, R.string.doc_discard) { finish() }
        action(R.id.btn_dialog_save_action, R.string.btn_save) { save(true) }
        popup.show()
    }
}
