package org.teslasoft.assistant.preferences.documents

import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.view.View
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.teslasoft.assistant.R
import org.teslasoft.assistant.ui.activities.DocumentEditorActivity
import org.teslasoft.assistant.ui.activities.showDocumentExport
import org.teslasoft.assistant.ui.activities.paintedBounds
import android.text.style.RelativeSizeSpan
import org.teslasoft.assistant.conversation.NewConversationCoordinator
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatSetSourceGeneration
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.ui.activities.render
import org.teslasoft.assistant.ui.activities.TypedStyle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditableDocumentStoreTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val name = "documents-test-${System.nanoTime()}.db"
    private fun open() = EditableDocumentStore(context, "test-key".toByteArray(), name)

    @Test fun savingNormalizedModelTextThenEditingUsesCommittedRevision() = kotlinx.coroutines.runBlocking {
        open().use { db ->
            val raw = "Text .center"
            val item = (db.create("a", raw, DocumentAuthor.MODEL) as DocumentCreation.Saved).document
            val state = org.teslasoft.assistant.ui.activities.DocumentState()
            state.item = item
            state.loadBaseline(org.teslasoft.assistant.ui.activities.DocumentBaseline(item, raw))
            assertEquals("Text {.center}", state.draft.source)
            assertEquals(state.saved, state.draft.source)
            val scope = this
            suspend fun saveDraft() = state.save(null, scope) { revision, source ->
                db.save("a", item.id, revision, source)
            }
            assertTrue(saveDraft())
            assertEquals(item.revision + 1, state.item.revision)
            assertTrue(saveDraft())
            assertEquals(item.revision + 1, state.item.revision)
            state.draft = DocumentDraft("Edited {.center}")
            assertTrue(saveDraft())
            assertEquals("Edited {.center}", db.read("a", item.id))
        }
    }

    @After fun cleanup() {
        context.deleteDatabase(name)
    }

    @Test fun headingBeforeTypingAndAfterSelectionKeepsWordsAndChangesSize() {
        val empty = DocumentMarkdown.parse("# ")
        val field = empty.render()
        field.append("First words")
        val typed = DocumentMarkdown.parse(empty.replace(0, 0, field.toString()))
        assertEquals(typed.text, field.toString())
        assertEquals("First words", field.toString())
        assertTrue(field.getSpans(0, field.length, RelativeSizeSpan::class.java).single().sizeChange > 1f)
        val next = DocumentMarkdown.parse(typed.prefix(0, field.length, "## ", true)).render()
        assertEquals(field.toString(), next.toString())
        assertTrue(next.getSpans(0, next.length, RelativeSizeSpan::class.java).single().sizeChange > 1f)
        assertEquals("Title\n\nAn AI document.", DocumentMarkdown.parse("# Title\n\nAn **AI** document.").text)
    }

    @Test fun keyboardResizeHoldsBottomLineWithoutMovingSelection() {
        val coordinator = NewConversationCoordinator(context)
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        val chat = coordinator.createDefaultPendingConversation().id
        try {
            settings.setDocumentsEnabled(true)
            val source = (1..180).joinToString("\n") { "Line $it" }
            val doc = (LocalDocuments.create(context, settings, chat, ChatSetSourceGeneration.current(context),
                source) as DocumentCreation.Saved).document
            val intent = Intent(context, DocumentEditorActivity::class.java)
                .putExtra("chat", chat).putExtra("document", doc.id)
            ActivityScenario.launch<DocumentEditorActivity>(intent).use { screen ->
                fun awaitFrame(condition: (EditText) -> Boolean) {
                    val deadline = SystemClock.elapsedRealtime() + 10000
                    var last = ""
                    while (SystemClock.elapsedRealtime() < deadline) {
                        var ready = false
                        screen.onActivity {
                            val field = it.findViewById<EditText>(R.id.doc_field)
                            ready = condition(field)
                            last = "height=${field.height} scroll=${field.scrollY} lines=${field.layout?.lineCount}"
                        }
                        if (ready) return
                        SystemClock.sleep(50)
                    }
                    fail("Document viewport did not settle ($last)")
                }
                awaitFrame { it.isEnabled && it.height > 0 && (it.layout?.lineCount ?: 0) >= 180 }
                var height = 0
                var bottom = 0
                var nav = 0
                var start = 0
                var end = 0
                fun inset(px: Int) {
                    screen.onActivity {
                        val host = it.findViewById<org.teslasoft.assistant.ui.chat.ChatImeInsetLayout>(R.id.doc_content)
                        host.applyBottomInsets(androidx.core.view.WindowInsetsCompat.Builder()
                            .setInsets(androidx.core.view.WindowInsetsCompat.Type.navigationBars(),
                                androidx.core.graphics.Insets.of(0, 0, 0, nav))
                            .setInsets(androidx.core.view.WindowInsetsCompat.Type.ime(),
                                androidx.core.graphics.Insets.of(0, 0, 0, px))
                            .setVisible(androidx.core.view.WindowInsetsCompat.Type.ime(), px > 0).build())
                    }
                }
                screen.onActivity {
                    val field = it.findViewById<EditText>(R.id.doc_field)
                    nav = it.findViewById<View>(R.id.doc_content).paddingBottom
                    height = field.height
                    field.scrollTo(0, height)
                    bottom = field.scrollY + height
                    start = field.selectionStart
                    end = field.selectionEnd
                }
                inset(nav + height / 3)
                awaitFrame { it.height < height && it.scrollY + it.height == bottom }
                inset(0)
                awaitFrame { it.height == height && it.scrollY + it.height == bottom }
                screen.onActivity {
                    val field = it.findViewById<EditText>(R.id.doc_field)
                    assertEquals(start, field.selectionStart)
                    assertEquals(end, field.selectionEnd)
                    assertEquals(source, field.text.toString())
                }
            }
        } finally {
            settings.setDocumentsEnabled(enabled)
            LocalDocuments.draft(context, chat)?.let { LocalDocuments.resolveDraft(context, chat, it, false) }
            coordinator.abandonPendingConversation(chat)
        }
    }

    @Test fun exportWaitsForOkayAndCancelForgetsTheChoice() {
        val coordinator = NewConversationCoordinator(context)
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        val chat = coordinator.createDefaultPendingConversation().id
        try {
            settings.setDocumentsEnabled(true)
            val doc = (LocalDocuments.create(context, settings, chat, ChatSetSourceGeneration.current(context),
                "Draft") as DocumentCreation.Saved).document
            val intent = Intent(context, DocumentEditorActivity::class.java)
                .putExtra("chat", chat).putExtra("document", doc.id)
            ActivityScenario.launch<DocumentEditorActivity>(intent).use { screen ->
                screen.onActivity { activity ->
                    val exports = mutableListOf<String>()
                    val first = activity.showDocumentExport { exports.add(it) }
                    val okay = checkNotNull(first.findViewById<View>(R.id.btn_dialog_primary_action))
                    assertFalse(okay.isEnabled)
                    val markdown = checkNotNull(first.findViewById<android.widget.RadioButton>(R.id.doc_export_md))
                    val word = checkNotNull(first.findViewById<android.widget.RadioButton>(R.id.doc_export_docx))
                    markdown.performClick()
                    assertTrue(markdown.isChecked && okay.isEnabled)
                    word.performClick()
                    assertTrue(!markdown.isChecked && word.isChecked && first.isShowing)
                    assertTrue(exports.isEmpty())
                    checkNotNull(first.findViewById<View>(R.id.btn_dialog_destructive_action)).performClick()
                    assertFalse(first.isShowing)
                    assertTrue(exports.isEmpty())
                    for ((id, extension) in listOf(R.id.doc_export_md to "md", R.id.doc_export_txt to "txt",
                        R.id.doc_export_docx to "docx")) {
                        val dialog = activity.showDocumentExport { exports.add(it) }
                        val confirm = checkNotNull(dialog.findViewById<View>(R.id.btn_dialog_primary_action))
                        assertFalse(confirm.isEnabled)
                        checkNotNull(dialog.findViewById<View>(id)).performClick()
                        assertTrue(confirm.isEnabled && dialog.isShowing)
                        confirm.performClick()
                        assertFalse(dialog.isShowing)
                        assertEquals(listOf(extension), exports)
                        exports.clear()
                    }
                }
            }
        } finally {
            settings.setDocumentsEnabled(enabled)
            LocalDocuments.draft(context, chat)?.let { LocalDocuments.resolveDraft(context, chat, it, false) }
            coordinator.abandonPendingConversation(chat)
        }
    }

    @Test fun typePauseChooseHeadingSaveAndReopenBeforeFirstMessage() {
        val coordinator = NewConversationCoordinator(context)
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        val chat = coordinator.createDefaultPendingConversation().id
        fun eventually(condition: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + 10000
            while (!condition()) {
                check(SystemClock.elapsedRealtime() < deadline) { "Editor did not reach the expected state" }
                SystemClock.sleep(50)
            }
        }
        try {
            settings.setDocumentsEnabled(true)
            val doc = (LocalDocuments.create(context, settings, chat, ChatSetSourceGeneration.current(context),
                "") as DocumentCreation.Saved).document
            fun launchEditor() = ActivityScenario.launch<DocumentEditorActivity>(
                Intent(context, DocumentEditorActivity::class.java)
                    .putExtra("chat", chat).putExtra("document", doc.id)
            )
            fun awaitField(screen: ActivityScenario<DocumentEditorActivity>, heading: Boolean) {
                eventually {
                    var ready = false
                    screen.onActivity {
                        val field = it.findViewById<EditText>(R.id.doc_field)
                        val text = field.text
                        ready = field.isEnabled && (!heading || (text.toString() == "First words" &&
                            text.getSpans(0, text.length, RelativeSizeSpan::class.java).any { size ->
                                size.sizeChange > 1f
                            }))
                    }
                    ready
                }
            }
            launchEditor().use { screen ->
                awaitField(screen, false)
                screen.onActivity { activity ->
                    if (android.os.Build.VERSION.SDK_INT >= 29) {
                        val field = activity.findViewById<EditText>(R.id.doc_field)
                        val target = checkNotNull(field.textSelectHandleLeft?.paintedBounds())
                        val dot = checkNotNull(field.textSelectHandle?.paintedBounds())
                        assertTrue("target=$target dot=$dot", kotlin.math.abs(target.width() - dot.width()) <= 2)
                        assertTrue("target=$target dot=$dot", kotlin.math.abs(target.height() - dot.height()) <= 2)
                        val highlight = com.google.android.material.color.MaterialColors.getColor(
                            field, R.attr.appTextSelectionHighlightColor)
                        assertEquals(highlight, field.highlightColor)
                    }
                    val menu = activity.findViewById<android.widget.ImageButton>(R.id.doc_options)
                    val save = activity.findViewById<android.widget.ImageButton>(R.id.btn_save)
                    assertTrue(menu.isShown && menu.drawable != null)
                    assertNotNull(menu.imageTintList)
                    assertEquals(save.imageTintList?.defaultColor, menu.imageTintList?.defaultColor)
                }
                lateinit var buffer: android.text.Editable
                screen.onActivity {
                    val field = it.findViewById<EditText>(R.id.doc_field)
                    buffer = field.text
                    assertTrue(field.requestFocus())
                    val input = checkNotNull(field.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
                    assertTrue(input.setComposingText("Fir", 1))
                    assertTrue(input.commitText("First", 1))
                }
                SystemClock.sleep(500)
                screen.onActivity {
                    val field = it.findViewById<EditText>(R.id.doc_field)
                    assertSame(buffer, field.text)
                    val input = checkNotNull(field.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
                    assertTrue(input.commitText(" words", 1))
                    field.setSelection(0, field.length())
                }
                SystemClock.sleep(500)
                screen.onActivity {
                    assertSame(buffer, it.findViewById<EditText>(R.id.doc_field).text)
                    it.findViewById<View>(R.id.document_format_type).performClick()
                }
                val device = UiDevice.getInstance(InstrumentationRegistry.getInstrumentation())
                val label = context.getString(R.string.doc_heading, 1)
                checkNotNull(device.wait(Until.findObject(By.text(label)), 5000L)).click()
                awaitField(screen, true)
                screen.onActivity { it.findViewById<View>(R.id.btn_save).performClick() }
                eventually { LocalDocuments.withChat(context, chat) { db, owner ->
                    db.read(owner, doc.id)
                } == "# First words" }
            }
            launchEditor().use { screen ->
                awaitField(screen, true)
                screen.onActivity { activity ->
                    val field = activity.findViewById<EditText>(R.id.doc_field)
                    val text = field.text
                    field.setSelection(text.length)
                    val buttons = listOf(R.id.document_format_bold, R.id.document_format_italic,
                        R.id.document_format_strikethrough).map { activity.findViewById<View>(it) }
                    for (button in buttons) {
                        button.performClick()
                        assertTrue(button.isSelected)
                    }
                    assertTrue(field.requestFocus())
                    val input = checkNotNull(field.onCreateInputConnection(android.view.inputmethod.EditorInfo()))
                    assertTrue(input.commitText("\nFirst", 1))
                    assertTrue(input.commitText("\nSecond", 1))
                    for (button in buttons) {
                        assertTrue(button.isSelected)
                        button.performClick()
                        assertFalse(button.isSelected)
                    }
                    val stop = text.length
                    val styles = text.getSpans(stop - 1, stop, TypedStyle::class.java)
                    assertTrue(styles.any { it.formats == setOf(InlineFormat.BOLD, InlineFormat.ITALIC, InlineFormat.STRIKE) })
                    assertTrue(input.commitText(" plain", 1))
                    assertTrue(text.getSpans(stop, text.length, TypedStyle::class.java).isEmpty())
                    activity.findViewById<View>(R.id.btn_save).performClick()
                }
                eventually { LocalDocuments.withChat(context, chat) { db, owner ->
                    db.list(owner).single().revision == 3L
                } == true }
                screen.onActivity {
                    val text = it.findViewById<EditText>(R.id.doc_field).text
                    val start = text.indexOf("Second")
                    assertTrue(text.getSpans(start, start + 1, RelativeSizeSpan::class.java).isEmpty())
                }
            }
            launchEditor().use { screen ->
                awaitField(screen, false)
                screen.onActivity { activity ->
                    val field = activity.findViewById<EditText>(R.id.doc_field)
                    val text = field.text
                    assertEquals("First words\nFirst\nSecond plain", text.toString())
                    for (word in listOf("\nFirst", "\nSecond", " plain")) {
                        val start = text.indexOf(word) + 1
                        val styles = text.getSpans(start, start + 1, android.text.style.StyleSpan::class.java)
                        val strike = text.getSpans(start, start + 1, android.text.style.StrikethroughSpan::class.java)
                        val active = word != " plain"
                        assertEquals(active, styles.any { it.style == android.graphics.Typeface.BOLD })
                        assertEquals(active, styles.any { it.style == android.graphics.Typeface.ITALIC })
                        assertEquals(active, strike.isNotEmpty())
                    }
                }
            }
        } finally {
            settings.setDocumentsEnabled(enabled)
            LocalDocuments.draft(context, chat)?.let { LocalDocuments.resolveDraft(context, chat, it, false) }
            coordinator.abandonPendingConversation(chat)
        }
    }

    @Test fun modelCreatesTwoFreshDocumentsAndAnInterruptedBatchRollsBack() {
        val coordinator = NewConversationCoordinator(context)
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        val pending = coordinator.createDefaultPendingConversation()
        val chat = pending.id
        try {
            settings.setDocumentsEnabled(true)
            val first = hashMapOf<String, Any>("message" to "Write two drafts", "isBot" to false)
            assertTrue(coordinator.commitPendingConversation(pending, arrayListOf(first)).succeeded)
            val turn = checkNotNull(DocumentTurn.prepare(context, chat, settings))
            try {
                val assembler = org.teslasoft.assistant.imagegen.StreamedToolCallAssembler()
                assembler.accept(0, "a", "create_", """{"title":null,"markdown":"First""")
                assembler.accept(1, "b", "create_document", "{}")
                assembler.accept(1, null, null, """{"markdown":"Second"}""")
                assembler.accept(0, null, "document", """ draft"}""")
                kotlinx.coroutines.runBlocking {
                    assertNull(turn.executeBatch(context, chat, assembler.assembled(), { titles ->
                        assertEquals(listOf("Document 1", "Document 2"), titles)
                        true
                    }) { true })
                }
            } finally { turn.close() }
            LocalDocuments.withChat(context, chat) { db, owner ->
                val rows = db.list(owner)
                assertEquals(listOf("First draft", "Second"), rows.map { db.read(owner, it.id) })
                assertTrue(runCatching {
                    db.atomic {
                        check(db.save(owner, rows.first().id, 1, "updated"))
                        db.create(owner, "third", DocumentAuthor.MODEL) { false }
                    }
                }.isFailure)
                assertEquals(rows, db.list(owner))
                assertEquals("First draft", db.read(owner, rows.first().id))
            } ?: fail("Missing document owner")
        } finally {
            settings.setDocumentsEnabled(enabled)
            if (coordinator.isPending(chat)) coordinator.abandonPendingConversation(chat)
            else {
                ChatNavigationRepository.get(context).removeChatMetadataBatch(setOf(chat))
                ChatPreferences.getChatPreferences().cleanupDeletedChatData(context, chat)
            }
        }
    }

    @Test fun modelCreationDecisionAndReadThenEditUseRealStorage() = kotlinx.coroutines.runBlocking {
        val coordinator = NewConversationCoordinator(context)
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        val automatic = settings.getAutomaticDocumentCreation()
        val pending = coordinator.createDefaultPendingConversation()
        val chat = pending.id
        fun call(name: String, body: String) = listOf(
            org.teslasoft.assistant.imagegen.StreamedToolCallAssembler.AssembledToolCall("0", name, body)
        )
        val create = call(DocumentTools.CREATE, """{"title":"Draft","markdown":"Body"}""")
        suspend fun turn(block: suspend (DocumentTurn) -> Unit) {
            val value = checkNotNull(DocumentTurn.prepare(context, chat, settings))
            try { block(value) } finally { value.close() }
        }
        try {
            settings.setDocumentsEnabled(true)
            settings.setAutomaticDocumentCreation(false)
            val first = hashMapOf<String, Any>("message" to "Write", "isBot" to false)
            assertTrue(coordinator.commitPendingConversation(pending, arrayListOf(first)).succeeded)
            turn { value ->
                val denied = runCatching {
                    value.executeBatch(context, chat, create, {
                        assertEquals(listOf("Draft"), it)
                        false
                    }) { true }
                }
                assertTrue(denied.exceptionOrNull() is CreationDeclined)
            }
            turn { value ->
                val changed = runCatching {
                    value.executeBatch(context, chat, create, {
                        settings.setAutomaticDocumentCreation(true)
                        true
                    }) { true }
                }
                assertTrue(changed.isFailure)
            }
            assertTrue(LocalDocuments.withChat(context, chat) { db, owner -> db.list(owner) }.isNullOrEmpty())
            turn { value ->
                assertNull(value.executeBatch(context, chat, create, { error("unexpected prompt") }) { true })
            }
            val id = checkNotNull(LocalDocuments.withChat(context, chat) { db, owner ->
                (db.create(owner, "Old", DocumentAuthor.USER) as DocumentCreation.Saved).document.id
            })
            turn { value ->
                val read = call(DocumentTools.READ, """{"id":"$id","start":null,"count":null}""")
                val lines = value.executeBatch(context, chat, read, { error("unexpected prompt") }) { true }
                assertTrue(checkNotNull(lines).single().contains("p1"))
                val edit = call(DocumentTools.EDIT,
                    """{"id":"$id","changes":[{"passage":"p1","expected":"Old","replacement":"First words","alignment":null}]}""")
                assertNull(value.executeBatch(context, chat, edit, { error("unexpected prompt") }) { true })
            }
            assertEquals("First words", LocalDocuments.withChat(context, chat) { db, owner -> db.read(owner, id) })
            val blank = checkNotNull(LocalDocuments.withChat(context, chat) { db, owner ->
                (db.create(owner, "", DocumentAuthor.USER, "Document 1") as DocumentCreation.Saved).document
            })
            assertEquals("Document 2", blank.title)
            assertTrue(blank.empty)
            val stale = checkNotNull(DocumentTurn.prepare(context, chat, settings))
            try {
                turn { value ->
                    val fill = call(DocumentTools.FILL,
                        """{"id":"${blank.id}","markdown":"# Heading\n\n**New draft**"}""")
                    assertNull(value.executeBatch(context, chat, fill, { error("unexpected prompt") }) { true })
                }
                val late = call(DocumentTools.FILL, """{"id":"${blank.id}","markdown":"Late draft"}""")
                assertTrue(runCatching {
                    stale.executeBatch(context, chat, late, { error("unexpected prompt") }) { true }
                }.isFailure)
            } finally { stale.close() }
            LocalDocuments.withChat(context, chat) { db, owner ->
                assertEquals(3, db.list(owner).size)
                assertEquals("# Heading\n\n**New draft**", db.read(owner, blank.id))
                assertFalse(db.list(owner).single { it.id == blank.id }.empty)
                assertEquals("First words", db.read(owner, id))
            }
            Unit
        } finally {
            settings.setAutomaticDocumentCreation(automatic)
            settings.setDocumentsEnabled(enabled)
            if (coordinator.isPending(chat)) coordinator.abandonPendingConversation(chat)
            else {
                ChatNavigationRepository.get(context).removeChatMetadataBatch(setOf(chat))
                ChatPreferences.getChatPreferences().cleanupDeletedChatData(context, chat)
            }
        }
    }

    @Test fun pendingDocumentCanBeDiscardedSavedOrPromotedByFirstMessage() {
        val coordinator = NewConversationCoordinator(context)
        val chats = ChatPreferences.getChatPreferences()
        val settings = Preferences.getPreferences(context, "")
        val enabled = settings.getDocumentsEnabled()
        try {
            settings.setDocumentsEnabled(true)
            for (action in listOf("discard", "save", "import", "send")) {
                val pending = coordinator.createDefaultPendingConversation()
                val chat = pending.id
                val title = if (action == "import") "Imported $chat" else ""
                try {
                    val item = (LocalDocuments.create(context, settings, chat,
                        ChatSetSourceGeneration.current(context), "First words", title = title)
                        as DocumentCreation.Saved).document
                    val draft = checkNotNull(LocalDocuments.draft(context, chat))
                    assertFalse(coordinator.abandonPendingConversation(chat))
                    assertTrue(chats.getChatListResult(context, false).chats.none { it["id"] == chat })
                    if (action == "send") {
                        val first = hashMapOf<String, Any>("message" to "Hi", "isBot" to false)
                        assertTrue(coordinator.commitPendingConversation(pending, arrayListOf(first)).succeeded)
                    } else {
                        assertTrue(LocalDocuments.resolveDraft(context, chat, draft, action != "discard"))
                    }
                    assertFalse(LocalDocuments.resolveDraft(context, chat, draft, false))
                    if (action == "discard") {
                        assertTrue(coordinator.isPending(chat))
                        assertNull(chats.documentOwner(context, chat, false))
                    } else {
                        assertEquals(draft.owner, chats.documentOwner(context, chat, false))
                        assertEquals("First words", LocalDocuments.withChat(context, chat) { db, key ->
                            db.read(key, item.id)
                        })
                        if (action == "import") assertEquals(title, chats.getChatName(context, chat))
                        if (action == "save") assertTrue(chats.getChatName(context, chat).startsWith("Empty Document Chat"))
                    }
                } finally {
                    if (coordinator.isPending(chat)) {
                        LocalDocuments.draft(context, chat)?.let { LocalDocuments.resolveDraft(context, chat, it, false) }
                        coordinator.abandonPendingConversation(chat)
                    } else {
                        ChatNavigationRepository.get(context).removeChatMetadataBatch(setOf(chat))
                        chats.cleanupDeletedChatData(context, chat)
                    }
                }
            }
        } finally { settings.setDocumentsEnabled(enabled) }
    }

    @Test fun exactSourceSurvivesReopenAndRenameWithoutCrossingChats() {
        val source = "x".repeat(131071) + "🐺\r\n# **Title** {.center}\n\n" +
            "  `{.unknown}`  \n".repeat(150000)
        val item = open().use { db ->
            val saved = db.create("a", source, DocumentAuthor.MODEL) as DocumentCreation.Saved
            assertEquals("Document 1", saved.document.title)
            assertEquals(1L, saved.document.revision)
            assertEquals(DocumentAuthor.MODEL, saved.document.author)
            assertTrue(db.rename("a", saved.document.id, "Same"))
            db.create("a", "", DocumentAuthor.USER, "Same")
            db.create("b", "other", DocumentAuthor.USER, "Same")
            saved.document
        }
        open().use { db ->
            val rows = db.list("a")
            assertEquals(item.copy(title = "Same"), rows.first())
            assertNotEquals(item.id, rows.last().id)
            assertEquals("", db.read("a", rows.last().id))
            assertFalse(db.rename("b", item.id, "Wrong"))
            assertNull(db.read("b", item.id))
            assertEquals(source, db.read("a", item.id))
            db.deleteOwner("a")
            assertTrue(db.list("a").isEmpty())
            assertEquals("other", db.read("b", db.list("b").single().id))
            db.readableDatabase.rawQuery("SELECT count(*) FROM document_parts", emptyArray<String>()).use {
                assertTrue(it.moveToFirst())
                assertEquals(1, it.getInt(0))
            }
        }
    }

    @Test fun onlyOneWriterGetsLastSlotIncludingDetached() {
        open().use { db ->
            db.create("a", "one", DocumentAuthor.USER)
            db.create("a", "two", DocumentAuthor.USER)
            db.writableDatabase.execSQL("UPDATE documents SET access='DETACHED'")
            val before = db.list("a")
            val pool = Executors.newFixedThreadPool(2)
            val start = CountDownLatch(1)
            try {
                val results = (1..2).map { number ->
                    pool.submit<DocumentCreation> {
                        start.await()
                        db.create("a", "race $number", DocumentAuthor.MODEL)
                    }
                }
                start.countDown()
                val outcomes = results.map { it.get(15, TimeUnit.SECONDS) }
                assertEquals(1, outcomes.count { it is DocumentCreation.Saved })
                assertEquals(1, outcomes.count { it == DocumentCreation.Full })
                assertEquals(before, db.list("a").take(2))
                assertEquals("Document 3", db.list("a").last().title)
                assertEquals("one", db.read("a", before.first().id))
                assertEquals("two", db.read("a", before.last().id))
            } finally {
                pool.shutdownNow()
            }
        }
    }

    @Test fun failedBodyInsertRollsBackAndExistingOverLimitRowsRemainReadable() {
        open().use { db ->
            db.writableDatabase.execSQL(
                "CREATE TRIGGER reject_part BEFORE INSERT ON document_parts " +
                    "BEGIN SELECT RAISE(ABORT, 'test'); END"
            )
            assertTrue(runCatching { db.create("a", "failure", DocumentAuthor.USER) }.isFailure)
            assertTrue(db.list("a").isEmpty())
            db.writableDatabase.execSQL("DROP TRIGGER reject_part")
            repeat(4) { db.create("owner$it", "text$it", DocumentAuthor.USER) }
            db.writableDatabase.execSQL("UPDATE documents SET owner='restored'")
            assertEquals(DocumentCreation.Full, db.create("restored", "new", DocumentAuthor.USER))
            assertEquals((0..3).map { "text$it" }, db.list("restored").map { db.read("restored", it.id) })
        }
    }

    @Test fun historyIsAtomicAndManualEditsRespectRevisionEvenWhenDetached() {
        open().use { db ->
            val id = (db.create("a", "1", DocumentAuthor.MODEL) as DocumentCreation.Saved).document.id
            assertTrue(db.setAccess("a", id, DocumentAccess.AVAILABLE, DocumentAccess.DETACHED))
            assertTrue(db.save("a", id, 1, "1"))
            assertTrue(db.history("a", id).isEmpty())
            for (i in 1L..4L) assertTrue(db.save("a", id, i, (i + 1).toString()))
            assertFalse(db.save("a", id, 3, "stale"))
            assertEquals(listOf(4L,3L,2L), db.history("a", id).map { it.revision })
            assertNull(db.read("b", id, 3))
            assertNull(db.read("a", id, 1))
            assertTrue(db.save("a", id, 5, db.read("a", id, 2)!!))
            assertEquals("2", db.read("a", id))
            assertEquals("5", db.read("a", id, 5))
            assertEquals(DocumentAccess.DETACHED, db.list("a").single().access)
            assertEquals(6L, db.list("a").single().revision)
        }
    }

    @Test fun staleReadCannotWriteAfterRelockingOrDisableDuringCommit() {
        open().use { db ->
            val item = (db.create("a", "first", DocumentAuthor.USER) as DocumentCreation.Saved).document
            assertTrue(db.setAccess("a", item.id, DocumentAccess.AVAILABLE, DocumentAccess.LOCKED))
            assertTrue(db.setAccess("a", item.id, DocumentAccess.LOCKED, DocumentAccess.AVAILABLE))
            assertFalse(db.save("a", item.id, 1, "stale", item.accessGeneration))
            val current = db.list("a").single()
            var checks = 0
            assertTrue(runCatching {
                db.save("a", item.id, 1, "expired", current.accessGeneration) { ++checks == 1 }
            }.isFailure)
            assertEquals("first", db.read("a", item.id))
            assertTrue(db.history("a", item.id).isEmpty())
            assertTrue(db.save("a", item.id, 1, "second", current.accessGeneration))
            assertEquals(DocumentAuthor.MODEL, db.list("a").single().author)
        }
    }

    @Test fun recoveryPreservesDetachedHistoryAndIsolatesKeepBothCopies() {
        open().use { db ->
            assertNull(db.snapshot("empty"))
            val doc = (db.create("a", "first", DocumentAuthor.MODEL) as DocumentCreation.Saved).document
            assertTrue(db.save("a", doc.id, 1, "🐺".repeat(40000)))
            assertTrue(db.setAccess("a", doc.id, DocumentAccess.AVAILABLE, DocumentAccess.DETACHED))
            val data = checkNotNull(db.snapshot("a"))
            db.restore("copy", data)
            db.restore("copy", data)
            val copy = db.list("copy").single()
            assertNotEquals(doc.id, copy.id)
            assertEquals(DocumentAccess.DETACHED, copy.access)
            assertEquals("first", db.read("copy", copy.id, 1))
            assertEquals(DocumentAuthor.MODEL, db.history("copy", copy.id).single().author)
            assertNull(db.read("copy", doc.id))
            db.deleteOwner("a")
            db.restore("fresh", data)
            assertEquals(data, db.snapshot("fresh"))
            assertEquals("🐺".repeat(40000), db.read("copy", copy.id))
            assertTrue(runCatching { db.restore("bad", data.replace("DETACHED", "INVALID")) }.isFailure)
            assertTrue(db.list("bad").isEmpty())
        }
    }
}
