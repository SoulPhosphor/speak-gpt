/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *  http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 **************************************************************************/

package org.teslasoft.assistant.ui.activities

import android.app.Notification
import kotlinx.coroutines.launch
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.FileInputStream
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeForm
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.includes.PdfIncludeLifecycle
import org.teslasoft.assistant.ui.chat.MemoryAttachmentController
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryRules
import org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryState
import org.teslasoft.assistant.conversation.voice.HandsFreeRecoveryStore
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.service.HandsFreeRecoveryNotice
import org.teslasoft.assistant.service.HandsFreeService

/**
 * A hands-free conversation keeps going with no chat screen: a screen
 * opened on its chat finds it again; Hang Up, deletion, a restore, the
 * service ending or the microphone used on another chat end it; and a
 * conversation Android ended is recovered once, without sending anything.
 */
@RunWith(AndroidJUnit4::class)
class ChatSessionContinuityInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val chats get() = ChatPreferences.getChatPreferences()
    private val ids = ArrayList<String>()
    private val sessions = ArrayList<ChatSession>()
    private val reply = "First sentence of the reply. Second sentence follows here. Third one ends it."

    @Before fun setUp() {
        ChatStorageAuthority.clearForTest(app)
        shell("pm grant ${app.packageName} android.permission.RECORD_AUDIO")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            shell("pm grant ${app.packageName} android.permission.POST_NOTIFICATIONS")
        }
        HandsFreeRecoveryStore.clear(app)
    }

    @After fun tearDown() {
        onMain { sessions.forEach { s -> if (!s.closed) { s.releaseConversation("test ended"); s.close() } } }
        onMain { sessions.forEach { HandsFreeService.stop(app, it.owner) } }
        waitFor("hands-free stops") { !HandsFreeService.isRunning }
        HandsFreeRecoveryStore.clear(app)
        HandsFreeRecoveryNotice.cancel(app)
        ids.forEach { id ->
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
    }

    private fun row(text: String, bot: Boolean) = hashMapOf<String, Any>(
        "message" to text, "isBot" to bot, MessageIdentity.KEY to UUID.randomUUID().toString()
    )

    private fun storedChat(): String {
        val id = UUID.randomUUID().toString().also(ids::add)
        chats.saveChatHistory(app, id, arrayListOf(row("Tell me a story", false), row(reply, true)), synchronous = true)
        return id
    }

    private fun stored(chatId: String) =
        chats.getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages

    /** The conversation as a chat screen sets it up, with no screen attached. */
    private fun session(chatId: String): ChatSession = onMain {
        ChatSession(app).apply {
            this.chatId = chatId
            chatName = "Story time"
            preferences = Preferences.getPreferences(app, chatId)
            messages = ArrayList(stored(chatId).map { HashMap(it) })
            listenForHangUp()
        }.also(sessions::add)
    }

    private fun historyJson(id: String) = SecurePrefs.get(app, "chat_$id").getString("chat", null)!!

    private fun pdf(id: String) = ChatInclude(
        id = id, fileName = "$id.pdf", kind = IncludeKind.PDF, form = IncludeForm.FULL,
        fullText = "", pdfFileHash = id, pdfPageCount = 1
    )

    // beforeRead can also try the writer, even with the executor stopped.
    private fun withWriterPaused(vararg chats: ChatSession, block: () -> Unit) {
        val paused = AtomicBoolean(true)
        chats.distinct().forEach { session ->
            val delegate = session.historyWriter
            session.historyWriter = ChatHistoryWriteOrder.Writer { id, rows, bookmark ->
                !paused.get() && delegate.write(id, rows, bookmark)
            }
        }
        try {
            block()
        } finally {
            paused.set(false)
        }
    }

    @Test fun queuedTurnKeepsRecoverableAttachmentsUntilHistoryLands() {
        val order = ChatHistoryWriteOrder.shared
        val drafts = app.getSharedPreferences("pending_memory_attachments", Context.MODE_PRIVATE)
        for (scenario in listOf("other", "same", "replace", "withdraw")) {
            val sameChat = scenario != "other"
            val id = storedChat()
            val b = session(id)
            val a = if (sameChat) b else session(storedChat())
            val original = historyJson(id)
            val historyFile = SecurePrefs.encryptedFile(app, "chat_$id")
            val disk = historyFile.readBytes()
            drafts.edit().putString(id, """["memory-one"]""").commit()
            try {
                withWriterPaused(a, b) {
                    onMain {
                        a.saveSettingsInBackground()
                        assertTrue(order.hasBackgroundWork())
                        b.pendingIncludes = arrayListOf(pdf("turn-document"))
                        assertTrue(b.savePendingIncludes(synchronous = true))
                        b.messages.add(row("read this", false))
                        b.saveTurnAttachments(true, listOf("memory-one"), null)
                        assertFalse(b.providerRequestDispatched)
                    }
                    assertTrue(order.hasPending(id))
                    assertEquals(original, historyJson(id))
                    assertTrue(disk.contentEquals(historyFile.readBytes()))
                    onMain { b.loadPendingIncludes() }
                    assertTrue(b.preferences!!.getPendingIncludes().contains("turn-document"))
                    assertEquals(listOf("memory-one"), MemoryAttachmentController.savedDraftIds(app, id))
                    if (scenario == "withdraw") {
                        order.discard(listOf(id))
                        val reopened = session(id)
                        onMain { reopened.loadPendingIncludes() }
                        assertEquals("turn-document", reopened.pendingIncludes.single().id)
                        assertEquals(original, historyJson(id))
                        assertEquals(listOf("memory-one"), MemoryAttachmentController.savedDraftIds(app, id))
                    } else if (scenario == "replace") {
                        onMain {
                            b.pendingIncludes.add(pdf("new-draft"))
                            assertTrue(b.savePendingIncludes(synchronous = true))
                            drafts.edit().putString(id, """["new-memory"]""").commit()
                            b.messages.add(row("next row", true))
                            b.saveSettingsInBackground()
                        }
                        assertTrue(b.preferences!!.getPendingIncludes().contains("turn-document"))
                    }
                }
                if (scenario != "withdraw") {
                    order.attemptNow(id)
                    waitFor("committed draft cleanup") {
                        !order.hasPending(id) && !b.preferences!!.getPendingIncludes().contains("turn-document") &&
                            "memory-one" !in MemoryAttachmentController.savedDraftIds(app, id)
                    }
                    val sent = stored(id).single { row -> b.includesOf(row).any { it.id == "turn-document" } }
                    assertEquals(listOf("memory-one"), MemoryAttachmentController.fromMessage(sent))
                    if (scenario == "replace") {
                        assertEquals(listOf("new-memory"), MemoryAttachmentController.savedDraftIds(app, id))
                        assertEquals("new-draft", ChatInclude.listFromJson(b.preferences!!.getPendingIncludes()).single().id)
                    }
                }
            } finally {
                drafts.edit().remove(id).commit()
                order.discard(listOf(id, a.chatId))
            }
        }
    }

    @Test fun queuedPdfChangeKeepsBytesUntilHistoryLands() {
        for (condense in listOf(false, true)) {
            val id = storedChat()
            val b = session(id)
            val doc = pdf("sent-document")
            val bytes = PdfAttachmentStore.pdfFile(app, id, doc)!!
            val fallback = PdfAttachmentStore.fallbackFile(app, id, doc.id)
            bytes.writeText("synthetic")
            fallback.writeText("fallback")
            try {
                onMain {
                    b.messages.first()[ChatActivity.INCLUDES_KEY] = ChatInclude.listToJson(listOf(doc))
                    b.saveSettings(synchronous = true)
                }
                val original = historyJson(id)
                val historyFile = SecurePrefs.encryptedFile(app, "chat_$id")
                val disk = historyFile.readBytes()
                assertTrue(original.contains(doc.id))
                withWriterPaused(b) {
                    onMain {
                        b.saveSettingsInBackground()
                        val changed = if (condense) PdfIncludeLifecycle.afterCondenseAttempt(doc, "short")
                            else PdfIncludeLifecycle.removePreviouslySent(doc, "removed")
                        assertTrue(b.commitSentPdfUpdate(changed))
                        b.maybeDeletePdfBytes(doc)
                    }
                    assertTrue(bytes.exists() && fallback.exists())
                    assertEquals(original, historyJson(id))
                    assertTrue(disk.contentEquals(historyFile.readBytes()))
                    assertTrue(ChatHistoryWriteOrder.shared.hasPending(id))
                    onMain { b.saveSettingsInBackground() }
                }
                ChatHistoryWriteOrder.shared.attemptNow(id)
                waitFor("committed PDF cleanup") { !bytes.exists() && !fallback.exists() }
                assertFalse(ChatHistoryWriteOrder.shared.hasPending(id))
                val persisted = b.includesOf(stored(id).first()).single()
                assertEquals(if (condense) IncludeForm.CONDENSED else IncludeForm.ARTIFACT, persisted.form)
                assertFalse(persisted.hasLivePdfBytes())
            } finally {
                ChatHistoryWriteOrder.shared.discard(listOf(id))
                PdfAttachmentStore.deleteChatPdfs(app, id)
            }
        }
    }

    /** Starts its hands-free conversation the way the loop does, while the app is in front. */
    private fun engage(session: ChatSession) {
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            onMain {
                ChatSessionRegistry.microphoneWanted(session)
                session.setHandsFreeEngaged(true)
                session.handsFreeStopped = false
                session.startHandsFreeService()
            }
            waitFor("hands-free starts") { HandsFreeService.isRunning }
        }
        waitFor("the conversation is saved for recovery") { HandsFreeRecoveryStore.read(app)?.chatId == session.chatId }
    }

    private fun continueWithoutScreen(session: ChatSession) = onMain {
        assertTrue(session.continuesWithoutScreen())
        ChatSessionRegistry.keep(session)
    }

    private fun hangUp() = app.sendBroadcast(onMain { ChatSessionRegistry.current()!!.owner.putInto(Intent(ChatActivity.ACTION_HANG_UP).setPackage(app.packageName)) })

    @Test fun aRunningConversationGoesOnWithoutItsScreenAndItsChatFindsItAgain() {
        val chat = storedChat()
        val session = session(chat)
        assertFalse("not a running conversation yet", onMain { session.continuesWithoutScreen() })
        engage(session)
        continueWithoutScreen(session)
        assertSame(session, onMain { ChatSessionRegistry.continuing(chat) })
        assertNull(onMain { ChatSessionRegistry.continuing("another chat") })
        assertTrue(HandsFreeService.isRunning)
        assertFalse(session.closed)
        // A chat being deleted is never kept going.
        onMain { session.deletingChat = true }
        assertFalse(onMain { session.continuesWithoutScreen() })
        onMain { session.deletingChat = false }
    }

    @Test fun hangUpEndsAConversationWithNoScreenAndLeavesNothingToRecover() {
        val chat = storedChat()
        val session = session(chat)
        engage(session)
        continueWithoutScreen(session)
        hangUp()
        waitFor("the conversation ends") { session.closed }
        waitFor("its service stops") { !HandsFreeService.isRunning }
        assertNull(onMain { ChatSessionRegistry.current() })
        assertFalse(onMain { session.handsFreeMode })
        waitFor("nothing is left to recover") { HandsFreeRecoveryStore.read(app) == null }
        assertEquals("the chat is unchanged", 2, stored(chat).size)
    }

    @Test fun anotherChatsScreenClosingNeverStopsTheRunningConversation() {
        val running = session(storedChat())
        engage(running)
        continueWithoutScreen(running)
        val other = session(storedChat())
        onMain { other.releaseConversation("chat screen destroyed"); other.close() }
        Thread.sleep(1_000)
        assertTrue(HandsFreeService.isRunning)
        assertFalse(running.closed)
        assertEquals(running.chatId, HandsFreeRecoveryStore.read(app)?.chatId)
    }

    @Test fun openingAnotherChatNeverDisengagesTheRunningConversation() {
        val running = session(storedChat())
        engage(running)
        continueWithoutScreen(running)
        val other = session(storedChat())
        // A chat screen opening starts its own conversation disengaged.
        onMain { other.setHandsFreeEngaged(false) }
        assertTrue(onMain { running.isHandsFreeEngaged() })
        assertTrue(onMain { running.continuesWithoutScreen() })
        assertTrue(Preferences.getPreferences(app, "").getHandsFreeMode())
    }

    @Test fun usingTheMicrophoneOnAnotherChatHangsUpTheRunningConversationFirst() {
        val running = session(storedChat())
        engage(running)
        continueWithoutScreen(running)
        val other = session(storedChat())
        onMain { ChatSessionRegistry.microphoneWanted(other) }
        waitFor("the running conversation ends") { running.closed }
        waitFor("its service stops") { !HandsFreeService.isRunning }
        assertFalse(other.closed)
    }

    @Test fun deletingTheChatEndsItsConversationAndNothingIsWrittenAfterwards() {
        val chat = storedChat()
        val session = session(chat)
        engage(session)
        continueWithoutScreen(session)
        ChatSessionRegistry.chatsDeleted(setOf(chat))
        HandsFreeRecoveryStore.chatsRemoved(app, setOf(chat))
        waitFor("the conversation ends") { session.closed }
        onMain {
            session.messages.add(row("written after deletion", false))
            session.saveSettings(synchronous = true)
        }
        assertEquals("nothing written after deletion", 2, stored(chat).size)
        assertNull(HandsFreeRecoveryStore.read(app))
    }

    @Test fun aRestoreEndsTheConversationAndItsRecovery() {
        val session = session(storedChat())
        engage(session)
        continueWithoutScreen(session)
        ChatSessionRegistry.chatSetReplaced()
        HandsFreeRecoveryStore.chatsRemoved(app, null)
        waitFor("the conversation ends") { session.closed }
        assertNull(HandsFreeRecoveryStore.read(app))
    }

    @Test fun theServiceEndingEndsAConversationWithNoScreen() {
        val session = session(storedChat())
        engage(session)
        continueWithoutScreen(session)
        onMain { sessions.forEach { HandsFreeService.stop(app, it.owner) } }
        waitFor("the conversation ends") { session.closed }
    }

    /**
     * What a conversation Android ended leaves behind (its saved state, with
     * the reply read up to the second sentence) is recovered once: the
     * notification is posted, the next opening goes to the chat, the reply
     * continues from the saved sentence, and nothing is sent.
     */
    @Test fun aConversationAndroidEndedIsRecoveredOnceFromTheSavedSentenceWithoutSendingAnything() {
        val chat = storedChat()
        val replyId = MessageIdentity.idOf(stored(chat).last())
        val offset = reply.indexOf("Second")
        HandsFreeRecoveryStore.started(app, chat, "Story time")
        HandsFreeRecoveryStore.reading(app, chat, HandsFreeRecoveryState.Readback(
            HandsFreeRecoveryState.Voice.DEVICE, replyId, HandsFreeRecoveryState.fingerprint(reply), offset))

        // Android starts the service again on its own: it only tells the user.
        HandsFreeRecoveryNotice.postIfDue(app, conversationRunning = false)
        val manager = app.getSystemService(NotificationManager::class.java)
        val notice = waitForValue("Conversation Interrupted") { manager.activeNotifications.firstOrNull { it.id == 9924 } }
        assertEquals("Conversation Interrupted", notice.notification.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertEquals("Tap to continue", notice.notification.extras.getCharSequence(Notification.EXTRA_TEXT)?.toString())
        assertNotNull(notice.notification.deleteIntent)
        assertFalse(HandsFreeService.isRunning)
        assertTrue(HandsFreeRecoveryStore.read(app)!!.notified)
        HandsFreeRecoveryNotice.postIfDue(app, conversationRunning = false)
        assertEquals("posted once", 1, manager.activeNotifications.count { it.id == 9924 })

        // The next opening goes to the chat.
        assertEquals(chat, HandsFreeRecoveryRules.launchChat(HandsFreeRecoveryStore.read(app)) { it == chat })

        // The chat opens in a new process: the conversation recovers.
        val before = stored(chat).map { it["message"] }
        val session = session(chat)
        val rest = reply.substring(offset)
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            onMain { session.recoverInterruptedHandsFree() }
            // Waiting for the voice to start, or already handed to it: only the unfinished part.
            waitFor("the rest of the reply is handed to the phone's voice") {
                onMain { session.pendingSpeak == rest || rest in session.ttsUtteranceText.values || session.ttsChunkBase == offset }
            }
        }
        assertEquals(reply, onMain { session.readbackSpoken })
        assertTrue(onMain { session.handsFreeMode })
        assertEquals("nothing sent or added", before, stored(chat).map { it["message"] })
        assertEquals(2, onMain { session.messages.size })
        waitFor("the notification goes") { manager.activeNotifications.none { it.id == 9924 } }
        // Recovered once: the interruption is used up. What is saved now is
        // the recovered conversation running again (not yet announced, and
        // no longer the old readback position).
        waitFor("the interruption is used up") {
            HandsFreeRecoveryStore.read(app)?.let { !it.notified && it.readback?.offset != offset } ?: true
        }
    }

    @Test fun dismissingTheNotificationWithdrawsTheRecoveryAndLeavesTheChatAlone() {
        val chat = storedChat()
        HandsFreeRecoveryStore.started(app, chat, "Story time")
        HandsFreeRecoveryNotice.postIfDue(app, conversationRunning = false)
        val state = HandsFreeRecoveryStore.read(app)!!
        HandsFreeRecoveryNotice.Dismissed().onReceive(app,
            org.teslasoft.assistant.conversation.voice.SessionOwner(state.chatId, state.interruptionId).putInto(Intent()))
        waitFor("dismissed") { HandsFreeRecoveryStore.read(app)?.dismissed == true }
        assertNull(HandsFreeRecoveryRules.launchChat(HandsFreeRecoveryStore.read(app)) { true })
        val session = session(chat)
        onMain { session.recoverInterruptedHandsFree() }
        assertFalse(onMain { session.handsFreeMode })
        assertNull(onMain { session.pendingSpeak })
        assertEquals(2, stored(chat).size)
    }

    @Test fun cancelledCollectionCannotCloseTheReplacementRecorderOrSubmit() {
        val running = session(storedChat())
        val engine = org.teslasoft.assistant.stt.LocalWhisperEngine.get()
        val delivered = AtomicBoolean()
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            try {
                val collection = onMain {
                    ChatSessionRegistry.microphoneWanted(running)
                    assertTrue(engine.startRecording(context = app))
                    // Enter shutdown now, then cancel and replace before Main can resume the join/copy.
                    val job = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch(
                        start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED
                    ) {
                        engine.stopAndTranscribe(app, "")
                        delivered.set(true)
                    }
                    running.cancelOwnedWhisper()
                    assertTrue(engine.startRecording(context = app))
                    job
                }
                waitFor("cancelled collection finishes") { collection.isCompleted }
                assertTrue(collection.isCancelled)
                assertFalse(delivered.get())
                assertTrue(engine.isRecording())
                assertTrue(onMain { ChatSessionRegistry.ownsMicrophone(running) })
            } finally {
                onMain { running.cancelOwnedWhisper() }
            }
        }
    }

    @Test fun stoppingAndClosingAnotherChatNeverCancelsTheOwnedWhisperCapture() {
        val running = session(storedChat()); engage(running); continueWithoutScreen(running)
        val engine = org.teslasoft.assistant.stt.LocalWhisperEngine.get()
        ActivityScenario.launch(MemoryControlsActivity::class.java).use {
            assertTrue(onMain { engine.startRecording(context = app) }); val other = session(storedChat())
            onMain { other.cancelAllAiActivity("test stop on another chat"); other.releaseConversation("other screen closed"); other.close() }
            assertTrue("the owner's real capture is still running", engine.isRecording()); assertTrue(onMain { ChatSessionRegistry.ownsMicrophone(running) })
        }
        onMain { running.cancelOwnedWhisper() }
    }
    @Test fun notificationHangUpLeavesAnotherChatsGenerationAndReadbackAlone() {
        val running = session(storedChat()); engage(running); continueWithoutScreen(running)
        val other = session(storedChat()); val job = kotlinx.coroutines.SupervisorJob()
        onMain { other.parseMessageScope = kotlinx.coroutines.CoroutineScope(job + kotlinx.coroutines.Dispatchers.Main); other.handsFreeReadbackExpected = true }
        ActivityScenario.launch(MemoryControlsActivity::class.java).use { foreground ->
            hangUp(); waitFor("only the owning conversation ends") { running.closed }
            foreground.onActivity { assertEquals("Hang Up leaves the foreground screen in place", androidx.lifecycle.Lifecycle.State.RESUMED, it.lifecycle.currentState) }
            assertTrue("unrelated preparation stays active", job.isActive); assertTrue("unrelated readback is not silenced", other.handsFreeReadbackExpected); assertFalse(other.closed)
        }
    }

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitFor(what: String, timeoutMillis: Long = 15_000, condition: () -> Boolean) {
        waitForValue(what, timeoutMillis) { if (condition()) Unit else null }
    }

    private fun <T : Any> waitForValue(what: String, timeoutMillis: Long = 15_000, value: () -> T?): T {
        val until = System.currentTimeMillis() + timeoutMillis
        while (true) {
            value()?.let { return it }
            if (System.currentTimeMillis() > until) throw AssertionError("Timed out waiting for: $what")
            Thread.sleep(100)
        }
    }

    private fun shell(command: String) {
        val output: ParcelFileDescriptor = instrumentation.uiAutomation.executeShellCommand(command)
        FileInputStream(output.fileDescriptor).use { it.readBytes() }
        output.close()
    }
}

// Android Checks runs these methods in separate instrumentation processes.
// Keep the writer refusing all attempts until the first process exits.
@RunWith(AndroidJUnit4::class)
@org.junit.FixMethodOrder(org.junit.runners.MethodSorters.NAME_ASCENDING)
class QueuedTurnProcessTest {
    private val runner = InstrumentationRegistry.getInstrumentation()
    private val app = runner.targetContext.applicationContext
    private val marker = app.getSharedPreferences("queued_turn_test", Context.MODE_PRIVATE)
    private val drafts = app.getSharedPreferences("pending_memory_attachments", Context.MODE_PRIVATE)

    @Test fun prepareQueuedTurn() {
        val id = UUID.randomUUID().toString()
        val original = hashMapOf<String, Any>("message" to "original", "isBot" to false)
        ChatPreferences.getChatPreferences().saveChatHistory(app, id, arrayListOf(original), synchronous = true)
        assertTrue(drafts.edit().putString(id, """["memory-one"]""").commit())
        runner.runOnMainSync {
            val chat = ChatSession(app)
            chat.chatId = id
            chat.preferences = Preferences.getPreferences(app, id)
            chat.messages = arrayListOf(original)
            chat.historyWriter = ChatHistoryWriteOrder.Writer { _, _, _ -> false }
            chat.saveSettingsInBackground()
            chat.pendingIncludes.add(ChatInclude(id = "draft", fileName = "draft.pdf",
                kind = IncludeKind.PDF, form = IncludeForm.FULL, fullText = "", pdfFileHash = "draft", pdfPageCount = 1))
            assertTrue(chat.savePendingIncludes(synchronous = true))
            chat.messages.add(hashMapOf<String, Any>("message" to "queued", "isBot" to false))
            chat.saveTurnAttachments(true, listOf("memory-one"), null)
            assertFalse(chat.providerRequestDispatched)
        }
        assertTrue(ChatHistoryWriteOrder.shared.hasPending(id))
        assertTrue(marker.edit().putString("id", id).commit())
    }

    @Test fun recoverQueuedTurn() {
        val id = requireNotNull(marker.getString("id", null))
        try {
            // A single local invocation of the whole class also works.
            if (ChatHistoryWriteOrder.shared.hasPending(id)) ChatHistoryWriteOrder.shared.discard(listOf(id))
            val rows = ChatPreferences.getChatPreferences()
                .getChatByIdResult(app, id, DamagedChatOperation.OPENING_A_CHAT).messages
            assertEquals("original", rows.single()["message"])
            assertEquals(listOf("memory-one"), MemoryAttachmentController.savedDraftIds(app, id))
            runner.runOnMainSync {
                val chat = ChatSession(app)
                chat.chatId = id
                chat.preferences = Preferences.getPreferences(app, id)
                chat.messages = ArrayList(rows.map { HashMap(it) })
                chat.loadPendingIncludes()
                assertEquals("draft", chat.pendingIncludes.single().id)
                chat.close()
            }
        } finally {
            marker.edit().clear().commit()
            drafts.edit().remove(id).commit()
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
    }
}
