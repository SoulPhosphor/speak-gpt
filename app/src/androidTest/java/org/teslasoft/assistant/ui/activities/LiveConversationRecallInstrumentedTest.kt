/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import android.os.Debug
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.aallam.openai.api.http.Timeout
import com.aallam.openai.client.OpenAI
import com.aallam.openai.client.OpenAIConfig
import com.aallam.openai.client.OpenAIHost
import com.aallam.openai.client.RetryStrategy
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.utils.io.ByteReadChannel
import java.io.File
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.AfterClass
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.BeforeClass
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.index.ConversationIndexAccess
import org.teslasoft.assistant.conversation.index.ConversationIndexRuntime
import org.teslasoft.assistant.conversation.index.ConversationIndexSetting
import org.teslasoft.assistant.conversation.index.ConversationIndexStore
import org.teslasoft.assistant.conversation.recall.LiveConversationRecall
import org.teslasoft.assistant.conversation.recall.PreSendDeadline
import org.teslasoft.assistant.conversation.recall.RecallAssembly
import org.teslasoft.assistant.conversation.recall.RecallContext
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.MessageVisibility
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.memory.ActiveMemoryAttribution
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryConfiguration
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModelStorage
import org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModels
import org.teslasoft.assistant.preferences.memory.librarian.Librarian
import org.teslasoft.assistant.preferences.memory.read
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter

/**
 * Live conversation recall in the real app on a device (memory development
 * plan, "Live Conversation Recall Integration"): the real chat session sends
 * typed and hands-free messages through its own request builders to a fake AI
 * server in this process. The chats are saved through the app's own storage
 * and indexed by the app's own background indexing with the real
 * EmbeddingGemma model; nothing about recall is replaced. The test checks what
 * the AI actually received, what the reply's memory viewer shows, and what
 * edits, hiding and deletion do, and records recall's time and memory use in
 * `live-recall-report.json` (Android Checks collects it). Emulator timings are
 * not phone timings.
 */
@RunWith(AndroidJUnit4::class)
class LiveConversationRecallInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val chats get() = ChatPreferences.getChatPreferences()
    private val global get() = Preferences.getPreferences(app, "")
    private val chatIds = ArrayList<String>()
    private val sessions = ArrayList<ChatSession>()
    private val requests = CopyOnWriteArrayList<JSONObject>()
    private var screen: ActivityScenario<MemoryControlsActivity>? = null
    private val saved = HashMap<String, Any?>()

    @Before fun setUp() {
        ChatStorageAuthority.clearForTest(app)
        assertNotNull("the embedding model is installed", EmbeddingModelStorage.activeModel(app))
        saved["engine"] = global.getMemoryEngine()
        saved["recall"] = global.getConversationRecallEnabled()
        saved["exchanges"] = global.getConversationRecallMaximumExchanges()
        saved["characters"] = global.getConversationRecallCharacters()
        saved["helper"] = global.getMemoryContextHelperEnabled()
        saved["provisioned"] = MemoryStore.isProvisioned(app)
        // RAG on and conversation recall on, as a user turns them on. Context
        // assistance stays off, so recall searches with the message itself and
        // nothing calls a paid helper. No saved-memory scanner is configured.
        global.setMemoryContextHelperEnabled(false)
        global.setConversationRecallEnabled(true)
        global.setConversationRecallMaximumExchanges(3)
        global.setConversationRecallCharacters(6000)
        global.setMemoryEngine("associative")
        // The app is open: its own screen lets background indexing run.
        screen = ActivityScenario.launch(MemoryControlsActivity::class.java)
        waitFor("indexing is on") { ConversationIndexSetting.isOn(app) }
        waitFor("indexing may run while the app is open") { ConversationIndexRuntime.backgroundPermit.mayRun() }
    }

    @After fun tearDown() {
        onMain { sessions.forEach { if (!it.closed) { it.releaseConversation("test ended"); it.close() } } }
        // As the app's chat deletion does: the chats leave the index too.
        org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatsDeleted(app, chatIds)
        chatIds.forEach { id ->
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
        screen?.close()
        global.setConversationRecallEnabled(saved["recall"] as Boolean)
        global.setConversationRecallMaximumExchanges(saved["exchanges"] as Int)
        global.setConversationRecallCharacters(saved["characters"] as Int)
        global.setMemoryContextHelperEnabled(saved["helper"] as Boolean)
        global.setMemoryEngine(saved["engine"] as String)
    }

    // --- Chats -------------------------------------------------------------

    private fun row(text: String, bot: Boolean, time: Long) = hashMapOf<String, Any>(
        "message" to text, "isBot" to bot, MessageIdentity.KEY to UUID.randomUUID().toString(),
        "timestamp" to time
    ).apply { if (bot) put(MessageCompletionState.KEY_STATE, MessageCompletionState.DONE) }

    /**
     * A chat whose first [folded] messages were compacted into a summary, so
     * only the later messages are sent in full and the older exchanges can
     * only reach the AI through recall.
     */
    private fun storedChat(pairs: List<Pair<String, String>>, folded: Int): String {
        val id = UUID.randomUUID().toString().also(chatIds::add)
        val start = System.currentTimeMillis() - pairs.size * 120_000L
        val rows = ArrayList<HashMap<String, Any>>()
        pairs.forEachIndexed { i, (user, bot) ->
            rows.add(row(user, false, start + i * 120_000L))
            rows.add(row(bot, true, start + i * 120_000L + 30_000L))
        }
        val prefs = Preferences.getPreferences(app, id)
        prefs.setChatMemoryEnabled(true)
        if (folded > 0) {
            assertTrue(prefs.ensureSummarizerProjectionCompatibility())
            assertTrue(prefs.commitSummarizerSummaryEdit(SUMMARY))
            prefs.setSummarizerFoldedCount(folded)
            prefs.setManualCompactionBoundary(folded)
        }
        chats.saveChatHistory(app, id, rows, synchronous = true)
        return id
    }

    private fun stored(chatId: String) =
        ArrayList(chats.getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages.map { HashMap(it) })

    private fun save(chatId: String, rows: ArrayList<HashMap<String, Any>>) =
        chats.saveChatHistory(app, chatId, rows, synchronous = true)

    // --- The index, through the app's own background indexing --------------

    private val modelTag get() = EmbeddingModelStorage.activeModel(app)!!.embeddingTag
    private val modelDimensions get() = EmbeddingModelStorage.activeModel(app)!!.dimensions

    /** Waits until every eligible message of the chat as stored now is indexed with every vector made. */
    private fun waitUntilIndexed(chatId: String, timeoutMillis: Long = 300_000) {
        val started = System.nanoTime()
        waitFor("chat $chatId is indexed", timeoutMillis, { indexingState(chatId) }) {
            val wanted = eligible(chatId).map { it.messageId }.toSet()
            if (!ConversationIndexStore.exists(app)) return@waitFor false
            ConversationIndexAccess.shared {
                val store = ConversationIndexStore.get(app)
                val summary = store.chatSummaries(modelTag, modelDimensions)[chatId]
                summary != null && !summary.needsRefresh && summary.passages > 0 &&
                    summary.madePassages == summary.passages &&
                    store.indexedMessages(chatId).keys == wanted
            }
        }
        // Only the first wait measures indexing the chat; later waits are catch-ups after a change.
        if (chatId in indexMillis) return
        indexMillis[chatId] = (System.nanoTime() - started) / 1_000_000
        indexCounts[chatId] = JSONObject().put("eligible_messages", eligible(chatId).size).put("passages",
            ConversationIndexAccess.shared { ConversationIndexStore.get(app).chatSummaries(modelTag, modelDimensions)[chatId]?.passages ?: 0 })
    }

    private val indexCounts = HashMap<String, JSONObject>()

    /** What indexing was doing, for a wait that timed out. Holds no conversation text. */
    private fun indexingState(chatId: String): String = runCatching {
        val all = org.teslasoft.assistant.conversation.index.IndexSourceMessages.fromStored(app, stored(chatId))
        val wanted = eligible(chatId).map { it.messageId }.toSet()
        ConversationIndexAccess.shared {
            val store = ConversationIndexStore.get(app)
            val indexed = store.indexedMessages(chatId).keys
            "summary=${store.chatSummaries(modelTag, modelDimensions)[chatId]}; " +
                "missing=${all.filter { it.messageId in wanted - indexed }.map { "${if (it.isBot) "reply" else "message"} ${it.completionState}" }}; " +
                "extra=${all.filter { it.messageId in indexed - wanted }.map { "${if (it.isBot) "reply" else "message"} ${it.completionState} hidden=${it.hiddenFromAi}" }}; " +
                "waiting=${store.waitingPassages(modelTag, modelDimensions)}; " +
                "pending=${ConversationIndexRuntime.hasPendingWork()}; " +
                "vectorStop=${ConversationIndexRuntime.vectorStopFailure()}; " +
                "state=${ConversationIndexRuntime.stateForLog(app)}"
        }
    }.getOrElse { "not readable: $it" }

    private val indexMillis = HashMap<String, Long>()

    /** The messages the app's index takes from the chat as stored now, by its own rule. */
    private fun eligible(chatId: String) =
        org.teslasoft.assistant.conversation.index.IndexSourceMessages.fromStored(app, stored(chatId))
            .filter(org.teslasoft.assistant.conversation.index.IndexEligibility::isEligible)

    private fun fingerprintOf(chatId: String, messageId: String): String? =
        ConversationIndexAccess.shared { ConversationIndexStore.get(app).indexedMessages(chatId)[messageId]?.textFingerprint }

    // --- The chat session and a fake AI server -----------------------------

    private fun fakeServer() = OpenAI(OpenAIConfig(
        token = "test-key",
        host = OpenAIHost("https://recall-test.invalid/v1/"),
        timeout = Timeout(socket = 30.seconds),
        retry = RetryStrategy(maxRetries = 0),
        engine = MockEngine { request ->
            val body = JSONObject(request.body.toByteArray().decodeToString())
            requests.add(body)
            if (body.optBoolean("stream", false)) {
                val chunk = JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("delta", JSONObject().put("role", "assistant").put("content", REPLY))
                        .put("finish_reason", JSONObject.NULL)))
                val end = JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("delta", JSONObject()).put("finish_reason", "stop")))
                respond(ByteReadChannel("data: $chunk\n\ndata: $end\n\ndata: [DONE]\n\n"), HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "text/event-stream"))
            } else {
                val whole = JSONObject().put("id", "c").put("object", "chat.completion").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("message", JSONObject().put("role", "assistant").put("content", REPLY))
                        .put("finish_reason", "stop")))
                respond(whole.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    ))

    /** The chat as a chat screen opens it, with no screen attached. */
    private fun session(chatId: String): ChatSession = closeSessions(chatId).let { onMain {
        ChatSession(app).apply {
            this.chatId = chatId
            chatName = "Recall test"
            preferences = Preferences.getPreferences(app, chatId)
            model = MODEL
            ai = fakeServer()
            messages = stored(chatId)
        }.also(sessions::add)
    } }

    /**
     * A chat has one session; the open one is closed before the chat is changed
     * outside it (it could otherwise save its older copy over the change) and
     * before the chat is opened again.
     */
    private fun closeSessions(chatId: String) = onMain {
        sessions.filter { it.chatId == chatId && !it.closed }.forEach { it.releaseConversation("chat reopened"); it.close() }
    }

    /** Where [words] appear in what the AI received, for an assertion message. */
    private fun whereSent(request: JSONObject, words: String): String =
        messagesOf(request).withIndex().filter { contentOf(it.value).contains(words) }.joinToString { (i, m) ->
            "message $i (${m.optString("role")}${if (contentOf(m).startsWith(RecallAssembly.HEADER)) ", recall" else ""})"
        }

    private fun assertNotSent(request: JSONObject, words: String) =
        assertFalse("'$words' reached the AI in ${whereSent(request, words)}", everything(request).contains(words))

    private data class Sent(val request: JSONObject, val millis: Long, val reply: HashMap<String, Any>)

    private fun primaryRequest(question: String, before: Int): JSONObject = waitForValue("the request reaches the AI") {
        requests.drop(before).lastOrNull { request ->
            val messages = request.getJSONArray("messages")
            messages.length() > 0 && contentOf(messages.getJSONObject(messages.length() - 1)).contains(question)
        }
    }

    /**
     * The reply once its generation has ended and the finished reply is saved:
     * the session marks it done before its last save, so the in-memory state
     * alone is not the end of the turn.
     */
    private fun finishedReply(session: ChatSession): HashMap<String, Any> {
        val done = waitForValue("the reply is finished") {
            onMain {
                session.messages.lastOrNull()?.takeIf {
                    it["isBot"] == true && it[MessageCompletionState.KEY_STATE] == MessageCompletionState.DONE &&
                        it["message"].toString().contains(REPLY)
                }?.let { HashMap(it) }
            }
        }
        waitFor("the reply's generation has ended") { onMain { session.replyJob?.isActive != true } }
        // Read after the turn ended: a new reply's permanent ID is given when it is saved.
        val id = onMain { MessageIdentity.idOf(session.messages.last()) }
        return waitForValue("the finished reply is saved") {
            stored(session.chatId).lastOrNull()?.takeIf {
                MessageIdentity.idOf(it) == id && it[MessageCompletionState.KEY_STATE] == MessageCompletionState.DONE &&
                    it[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION] == done[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]
            }
        }
    }

    /** A typed message, through the composer's send path. */
    private fun sendTyped(session: ChatSession, question: String): Sent {
        val before = requests.size
        val started = System.nanoTime()
        onMain {
            session.heldComposerText = question
            session.prepareTypedTurn(question)
        }
        val request = primaryRequest(question, before)
        val millis = (System.nanoTime() - started) / 1_000_000
        return Sent(request, millis, finishedReply(session))
    }

    /** A spoken message while hands-free is engaged, through the same steps the voice path takes. */
    private fun sendHandsFree(session: ChatSession, question: String): Sent {
        val before = requests.size
        val started = System.nanoTime()
        onMain {
            session.setHandsFreeEngaged(true)
            session.putMessage(question, false)
            session.chatMessages.add(com.aallam.openai.api.chat.ChatMessage(
                role = com.aallam.openai.api.chat.ChatRole.User, content = question))
            session.saveSettings()
            CoroutineScope(Dispatchers.Main).launch { session.generateResponse(question, false) }
        }
        val request = primaryRequest(question, before)
        val millis = (System.nanoTime() - started) / 1_000_000
        val reply = finishedReply(session)
        onMain { session.setHandsFreeEngaged(false) }
        return Sent(request, millis, reply)
    }

    private fun contentOf(message: JSONObject): String = when (val c = message.opt("content")) {
        is String -> c
        is JSONArray -> (0 until c.length()).joinToString("") { c.getJSONObject(it).optString("text") }
        else -> ""
    }

    private fun messagesOf(request: JSONObject) = request.getJSONArray("messages").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }
    }

    /** The one historical-context message recall adds, or null. */
    private fun recallBlock(request: JSONObject): String? =
        messagesOf(request).map(::contentOf).singleOrNull { it.startsWith(RecallAssembly.HEADER) }

    private fun everything(request: JSONObject) = messagesOf(request).joinToString("\n") { contentOf(it) }

    private fun recalledReferences(reply: Map<String, Any>) =
        ActiveMemoryAttribution.decode(reply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]?.toString())
            .filter { it.source == ActiveMemoryReference.SOURCE_CONVERSATION }

    // --- Tests ---------------------------------------------------------------

    @Test fun aSummarizedChatSendsTheOlderExchangeWithTypedAndHandsFreeMessagesAndTheViewerShowsWhatWasSent() {
        val chatId = storedChat(PETS_CHAT, folded = 6)
        waitUntilIndexed(chatId)
        val session = session(chatId)

        val typed = sendTyped(session, QUESTION)
        val block = recallBlock(typed.request)
        assertNotNull("recall reached the AI: ${everything(typed.request)}", block)
        assertTrue(block!!.contains("named him Biscuit"))
        // Placed immediately before the newest message, after the summary.
        val messages = messagesOf(typed.request)
        assertEquals("system", messages[messages.size - 2].getString("role"))
        assertEquals(block, contentOf(messages[messages.size - 2]))
        assertTrue("the summary is still sent", everything(typed.request).contains(SUMMARY))
        // Messages sent in full are never recalled a second time.
        assertFalse(block.contains(PETS_CHAT[3].first))
        assertEquals(1, messagesOf(typed.request).count { contentOf(it).contains(PETS_CHAT[3].first) })
        // The stored conversation and summary are unchanged by recall.
        assertTrue(stored(chatId).none { it["message"].toString().startsWith(RecallAssembly.HEADER) })
        assertEquals(SUMMARY, Preferences.getPreferences(app, chatId).getSummarizerSummary())

        // The memory icon under the reply holds exactly the exchanges sent, and keeps them after saving.
        val savedReply = stored(chatId).last()
        val references = recalledReferences(savedReply)
        assertTrue("the reply records what recall sent", references.isNotEmpty())
        references.forEach { assertTrue("${it.sentText} was sent", block.contains(it.sentText!!)) }
        assertEquals(block, RecallAssembly.HEADER + "\n\n" + references.joinToString("\n\n") { it.sentText!! })
        val shown = viewerText(savedReply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION].toString())
        assertTrue(shown, shown.contains(app.getString(R.string.active_memories_section_conversation)))
        references.forEach { assertTrue(shown, shown.contains(it.sentText!!.lines().last())) }

        // Hands-free uses the same recall with its shorter time allowance. First at once,
        // while background indexing is reading the turn just saved (recorded, not asserted:
        // recall gives way when the shared model queue is busy past its allowance).
        val busy = ConversationIndexRuntime.hasPendingWork()
        val contended = sendHandsFree(session, SPOKEN_QUESTION)
        // Then with indexing idle.
        waitUntilIndexed(chatId)
        val spokenPrepare = measurePrepare(chatId, handsFree = true, warm = true, question = SPOKEN_QUESTION)
        val spoken = sendHandsFree(session, SPOKEN_QUESTION)
        val spokenBlock = recallBlock(spoken.request)
        report.put("summarized_chat", JSONObject()
            .put("index_ms", indexMillis[chatId])
            .put("index_counts", indexCounts[chatId])
            .put("typed_send_to_dispatch_ms", typed.millis)
            .put("typed_recalled_exchanges", references.size)
            .put("typed_recall_characters", block.length)
            .put("hands_free_while_indexing", JSONObject().put("indexing_busy_at_send", busy)
                .put("send_to_dispatch_ms", contended.millis).put("recalled", recallBlock(contended.request) != null))
            .put("hands_free_prepare_idle", spokenPrepare)
            .put("hands_free_send_to_dispatch_ms", spoken.millis)
            .put("hands_free_recalled", spokenBlock != null)
            .put("hands_free_recall_characters", spokenBlock?.length ?: 0))
        assertNotNull("hands-free recall reached the AI: ${everything(spoken.request)}", spokenBlock)
        assertTrue(spokenBlock!!.contains("named him Biscuit"))
        val spokenReferences = recalledReferences(stored(chatId).last())
        assertEquals(spokenBlock, RecallAssembly.HEADER + "\n\n" + spokenReferences.joinToString("\n\n") { it.sentText!! })
        // The earlier reply's viewer still shows what was sent with it.
        assertEquals(references, recalledReferences(stored(chatId).first { MessageIdentity.idOf(it) == MessageIdentity.idOf(savedReply) }))
    }

    @Test fun withoutASummaryEverythingIsAlreadySentAndNothingIsRecalledTwice() {
        val chatId = storedChat(PETS_CHAT, folded = 0)
        waitUntilIndexed(chatId)
        val typed = sendTyped(session(chatId), QUESTION)
        assertNull(recallBlock(typed.request))
        assertEquals(1, messagesOf(typed.request).count { contentOf(it).contains("named him Biscuit") })
        assertTrue(recalledReferences(typed.reply).isEmpty())
    }

    @Test fun editedHiddenAndDeletedMessagesAreNeverRecalledInWordsTheyNoLongerHave() {
        val chatId = storedChat(PETS_CHAT, folded = 6)
        waitUntilIndexed(chatId)
        val first = stored(chatId)[0]
        val firstId = MessageIdentity.idOf(first)
        val oldFingerprint = fingerprintOf(chatId, firstId)
        val edited = PETS_CHAT[0].first.replace("Biscuit", "Pancake")

        // Edited: sent at once, before the index has caught up with the edit.
        closeSessions(chatId)
        chats.editMessage(app, chatId, 0, edited)
        val beforeIndex = sendTyped(session(chatId), QUESTION)
        assertNotSent(beforeIndex.request, "named him Biscuit")
        recallBlock(beforeIndex.request)?.let { assertFalse(it.contains("named him Biscuit")) }

        // Once indexed again, the new words are recalled.
        waitFor("the edit is indexed") { fingerprintOf(chatId, firstId).let { it != null && it != oldFingerprint } }
        waitUntilIndexed(chatId)
        val afterIndex = sendTyped(session(chatId), QUESTION)
        val block = recallBlock(afterIndex.request)
        assertNotNull("the edited exchange is recalled: ${everything(afterIndex.request)}", block)
        assertTrue(block!!.contains("named him Pancake"))
        assertFalse(block.contains("named him Biscuit"))

        // Hidden from the AI: sent at once and after indexing, the message is never recalled.
        closeSessions(chatId)
        val hidden = stored(chatId).apply { first { MessageIdentity.idOf(it) == firstId }[MessageVisibility.KEY] = true }
        save(chatId, hidden)
        val hiddenAtOnce = sendTyped(session(chatId), QUESTION)
        assertNotSent(hiddenAtOnce.request, "named him Pancake")
        waitUntilIndexed(chatId)
        val hiddenIndexed = sendTyped(session(chatId), QUESTION)
        assertNotSent(hiddenIndexed.request, "named him Pancake")

        // Shown again, then deleted with its reply, as the app's deletion does.
        closeSessions(chatId)
        val shownAgain = stored(chatId).apply { first { MessageIdentity.idOf(it) == firstId }.remove(MessageVisibility.KEY) }
        save(chatId, shownAgain)
        waitUntilIndexed(chatId)
        closeSessions(chatId)
        val rows = stored(chatId)
        val index = rows.indexOfFirst { MessageIdentity.idOf(it) == firstId }
        rows.removeAt(index + 1)
        rows.removeAt(index)
        save(chatId, rows)
        Preferences.getPreferences(app, chatId).apply {
            setSummarizerFoldedCount(getSummarizerFoldedCount() - 2)
            setManualCompactionBoundary(getManualCompactionBoundary() - 2)
        }
        val deletedAtOnce = sendTyped(session(chatId), QUESTION)
        assertNotSent(deletedAtOnce.request, "named him Pancake")
        waitUntilIndexed(chatId)
        val deletedIndexed = sendTyped(session(chatId), QUESTION)
        assertNotSent(deletedIndexed.request, "named him Pancake")
        assertTrue(recalledReferences(deletedIndexed.reply).none { it.sentText!!.contains("Pancake") })
    }

    @Test fun ragKeepsIndexingOnWhileTheScannerAndSavedMemoriesAreNotNeeded() {
        // RAG alone requires the index: Index Conversations cannot be turned off.
        global.setConversationRecallEnabled(false)
        ConversationIndexRuntime.turnOff(app)
        assertTrue(ConversationIndexSetting.isOn(app))
        // An app start with RAG on and indexing off turns indexing back on.
        ConversationIndexSetting.set(app, false)
        ConversationIndexRuntime.appStarted(app)
        assertTrue(ConversationIndexSetting.isOn(app))
        // Recall alone (RAG engine off) also keeps it on.
        global.setConversationRecallEnabled(true)
        global.setMemoryEngine("lorebooks")
        ConversationIndexRuntime.turnOff(app)
        assertTrue(ConversationIndexSetting.isOn(app))
        global.setMemoryEngine("associative")

        // Recall works with no memory scanner and no saved-memory database, and changes neither.
        val chatId = storedChat(PETS_CHAT, folded = 6)
        waitUntilIndexed(chatId)
        val provisioned = MemoryStore.isProvisioned(app)
        val typed = sendTyped(session(chatId), QUESTION)
        assertNotNull(recallBlock(typed.request))
        assertEquals(provisioned, MemoryStore.isProvisioned(app))

        // Recall off: the same message is sent without it, and indexing stays on for RAG.
        global.setConversationRecallEnabled(false)
        val off = sendTyped(session(chatId), QUESTION)
        assertNull(recallBlock(off.request))
        assertTrue(recalledReferences(off.reply).isEmpty())
        assertTrue(ConversationIndexSetting.isOn(app))
        global.setConversationRecallEnabled(true)

        // The chat's own memory switch off: no recall for that chat.
        Preferences.getPreferences(app, chatId).setChatMemoryEnabled(false)
        val chatOff = sendTyped(session(chatId), QUESTION)
        assertNull(recallBlock(chatOff.request))
    }

    @Test fun aColdModelAfterARestartNeverDelaysTheSendAndALongChatIsRecalledWithinItsTime() {
        // A long chat: the detail is in the first of many exchanges, all but the last two compacted.
        val pairs = listOf(PETS_CHAT[0]) + (1..59).map { i ->
            "Note $i: the hallway shelf holds box number $i of old receipts and letters." to
                "Got it, box $i of receipts and letters is on the hallway shelf."
        } + listOf(PETS_CHAT[3])
        val chatId = storedChat(pairs, folded = pairs.size * 2 - 2)
        waitUntilIndexed(chatId, timeoutMillis = 600_000)
        val session = session(chatId)

        // Warm: the model is loaded by background indexing.
        val warm = sendTyped(session, QUESTION)
        assertNotNull("recall in a long chat: ${everything(warm.request)}", recallBlock(warm.request))
        assertTrue(recallBlock(warm.request)!!.contains("named him Biscuit"))

        // Recall's own cost, measured on the same live function the send uses.
        val measured = JSONArray()
        for (handsFree in listOf(false, true)) repeat(5) {
            measured.put(measurePrepare(chatId, handsFree, warm = true))
        }

        // As after a restart: the model is not loaded. Sending never waits for a load.
        // The turns just saved are indexed first, so no vector pass is using the model when it is unloaded.
        waitUntilIndexed(chatId)
        unloadModelAsAfterARestart()
        val coldMeasure = measurePrepare(chatId, handsFree = false, warm = false)
        unloadModelAsAfterARestart()
        val cold = sendTyped(session(chatId), QUESTION)
        report.put("long_chat", JSONObject()
            .put("messages", pairs.size * 2)
            .put("index_ms", indexMillis[chatId])
            .put("index_counts", indexCounts[chatId])
            .put("warm_typed_send_to_dispatch_ms", warm.millis)
            .put("cold_typed_send_to_dispatch_ms", cold.millis)
            .put("cold_recalled", recallBlock(cold.request) != null)
            .put("prepare", measured)
            .put("prepare_cold_model", coldMeasure))
        assertTrue("a send with no loaded model still reaches the AI", cold.request.has("messages"))
        val typedAllowance = MemoryConfiguration.read(app).processing.preSend.typedMillis
        assertTrue("recall with no loaded model ended within the pre-send time: $coldMeasure", coldMeasure.getLong("ms") <= typedAllowance)
    }

    /**
     * A new process has not loaded the model until background indexing or
     * saved-memory search needs it. The test only forgets the loaded model; it is
     * not a model change, so nothing is re-indexed.
     */
    private fun unloadModelAsAfterARestart() {
        val librarian = Librarian.getInstance(app)
        val field = Librarian::class.java.getDeclaredField("model").apply { isAccessible = true }
        val queue = Librarian::class.java.getDeclaredField("embeddingQueue").apply { isAccessible = true }
            .get(librarian) as org.teslasoft.assistant.preferences.memory.librarian.EmbeddingQueue
        // Closed between reads, so no read in progress uses it.
        queue.run(org.teslasoft.assistant.preferences.memory.librarian.EmbeddingQueue.Priority.LIVE) {
            (field.get(librarian) as? org.teslasoft.assistant.preferences.memory.librarian.EmbeddingModel)?.let { loaded ->
                field.set(librarian, null)
                loaded.close()
            }
        }
    }

    // --- Measurement ---------------------------------------------------------

    private fun measurePrepare(chatId: String, handsFree: Boolean, warm: Boolean, question: String = QUESTION): JSONObject {
        val stored = stored(chatId)
        val folded = Preferences.getPreferences(app, chatId).getSummarizerFoldedCount()
        val full = stored.drop(folded).map(MessageIdentity::idOf).toSet()
        val runtime = Runtime.getRuntime()
        System.gc()
        val heapBefore = runtime.totalMemory() - runtime.freeMemory()
        val nativeBefore = Debug.getNativeHeapAllocatedSize()
        val started = System.nanoTime()
        val delivery = LiveConversationRecall.prepare(app, chatId, question, full, null, handsFree, false,
            PreSendDeadline.start(handsFree, processing = MemoryConfiguration.read(app).processing.preSend),
            RecallContext()) { true }
        val millis = (System.nanoTime() - started) / 1_000_000
        val heapAfter = runtime.totalMemory() - runtime.freeMemory()
        val nativeAfter = Debug.getNativeHeapAllocatedSize()
        val pss = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss
        return JSONObject().put("hands_free", handsFree).put("model_loaded", warm).put("ms", millis)
            .put("exchanges", delivery.assembly.exchanges.size)
            .put("java_heap_change_kb", (heapAfter - heapBefore) / 1024)
            .put("native_heap_change_kb", (nativeAfter - nativeBefore) / 1024)
            .put("process_pss_kb", pss)
    }

    /**
     * What the reply's memory viewer shows for the saved attribution. It is
     * opened from an app screen, as the memory icon under a reply opens it,
     * and closed with the screen behind it still open.
     */
    private fun viewerText(attribution: String): String {
        val intent = Intent(app, ActiveMemoriesActivity::class.java)
            .putExtra(ActiveMemoriesActivity.EXTRA_ATTRIBUTION, attribution)
        screen!!.onActivity { it.startActivity(intent) }
        val viewer = waitForValue("the viewer opens") {
            onMain {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .filterIsInstance<ActiveMemoriesActivity>().firstOrNull()
            }
        }
        val text = waitForValue("the viewer shows its entries") {
            onMain {
                val content = viewer.findViewById<LinearLayout>(R.id.active_memories_content)
                if (content.childCount == 0) null else (0 until content.childCount).joinToString("\n") {
                    (content.getChildAt(it) as? TextView)?.text?.toString().orEmpty()
                }
            }
        }
        onMain { viewer.finish() }
        waitFor("the screen behind the viewer is shown again") {
            onMain {
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
                    .any { it is MemoryControlsActivity }
            }
        }
        assertTrue("indexing still runs while the app is open", ConversationIndexRuntime.backgroundPermit.mayRun())
        return text
    }

    // --- Helpers -------------------------------------------------------------

    private fun <T> onMain(block: () -> T): T {
        var result: Result<T>? = null
        instrumentation.runOnMainSync { result = runCatching(block) }
        return result!!.getOrThrow()
    }

    private fun waitFor(what: String, timeoutMillis: Long = 60_000, state: () -> String = { "" }, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            if (runCatching(condition).getOrDefault(false)) return
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for: $what ${state()}")
    }

    private fun <T : Any> waitForValue(what: String, timeoutMillis: Long = 60_000, value: () -> T?): T {
        val deadline = System.currentTimeMillis() + timeoutMillis
        while (System.currentTimeMillis() < deadline) {
            runCatching(value).getOrNull()?.let { return it }
            Thread.sleep(100)
        }
        throw AssertionError("Timed out waiting for: $what")
    }

    companion object {
        private const val MODEL = "recall-test-model"
        private const val REPLY = "Thanks, noted."
        private const val SUMMARY = "Earlier the user talked about family pets, the weather and dinner."
        private const val QUESTION = "What did my sister name her new kitten again?"
        private const val SPOKEN_QUESTION = "remind me what my sister called her kitten"
        private val PETS_CHAT = listOf(
            "My sister Marisol adopted a ginger Maine Coon kitten last weekend and named him Biscuit." to
                "Biscuit is a lovely name for a ginger Maine Coon. How is Marisol settling in with him?",
            "The weather has been rainy all week here and the gutters overflowed twice." to
                "Overflowing gutters are a pain; clearing out the leaves usually helps.",
            "For dinner I made lentil soup with smoked paprika and lemon." to
                "Smoked paprika and lemon sound wonderful in lentil soup.",
            "Can you suggest a good book for a quiet afternoon?" to
                "A gentle mystery novel would suit a quiet afternoon."
        )

        private val report = JSONObject()
        private val installed = ArrayList<File>()

        /** The CI job puts the pinned EmbeddingGemma files in the app's files; they are installed as a user's download is. */
        @BeforeClass @JvmStatic fun installModel() {
            val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            val catalog = EmbeddingModels.GEMMA_Q4
            val supplied = File(app.filesDir, "step2-model")
            val dir = EmbeddingModelStorage.modelDir(app, catalog)
            for (name in listOf("model.onnx", "model_q4.onnx_data", "tokenizer.json")) {
                val fixture = File(supplied, name)
                assertTrue("Missing model fixture $fixture", fixture.isFile && fixture.canRead())
                fixture.copyTo(File(dir, name), overwrite = true).also(installed::add)
            }
            assertEquals(catalog, EmbeddingModelStorage.activeModel(app))
            ConversationIndexSetting.set(app, true)
        }

        @AfterClass @JvmStatic fun removeModelAndIndex() {
            val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext
            File(app.getExternalFilesDir(null), "live-recall-report.json").writeText(report.toString(2))
            Preferences.getPreferences(app, "").setConversationRecallEnabled(false)
            val done = java.util.concurrent.CountDownLatch(1)
            ConversationIndexRuntime.deleteIndex(app) { done.countDown() }
            done.await(120, java.util.concurrent.TimeUnit.SECONDS)
            Librarian.getInstance(app).invalidateModel()
            EmbeddingModelStorage.delete(app, EmbeddingModels.GEMMA_Q4)
        }
    }
}
