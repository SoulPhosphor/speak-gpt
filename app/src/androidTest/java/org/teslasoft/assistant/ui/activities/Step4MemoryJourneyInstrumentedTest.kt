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

import android.content.Context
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
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.time.Duration.Companion.seconds
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.PersonaPreferences
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.LoreBook
import org.teslasoft.assistant.preferences.dto.LoreBookEntry
import org.teslasoft.assistant.preferences.dto.PersonaObject
import org.teslasoft.assistant.preferences.lorebook.LoreBookStore
import org.teslasoft.assistant.preferences.lorebook.LorebookLimits
import org.teslasoft.assistant.preferences.memory.ActiveMemoryAttribution
import org.teslasoft.assistant.preferences.memory.ActiveMemoryReference
import org.teslasoft.assistant.preferences.memory.MemoryCompanionSync
import org.teslasoft.assistant.preferences.memory.MemoryId
import org.teslasoft.assistant.preferences.memory.MemoryRecord
import org.teslasoft.assistant.preferences.memory.MemoryStore
import org.teslasoft.assistant.preferences.memory.MemoryDate
import org.teslasoft.assistant.preferences.memory.MemorySeedCodec
import org.teslasoft.assistant.preferences.memory.MemoryPortableGroup
import org.teslasoft.assistant.preferences.memory.MemoryPortableRowFormat
import org.teslasoft.assistant.preferences.memory.RepeatDate
import org.teslasoft.assistant.preferences.memory.MentionDate
import org.teslasoft.assistant.preferences.memory.MemoryTargetRules
import org.teslasoft.assistant.preferences.memory.PendingPairAction
import org.teslasoft.assistant.preferences.memory.PendingReviewStorage
import org.teslasoft.assistant.preferences.memory.RetrievalScope
import org.teslasoft.assistant.preferences.memory.ReviewDecision
import org.teslasoft.assistant.preferences.memory.context.SubjectStore
import org.teslasoft.assistant.preferences.memory.enforcer.AssemblyLog
import org.teslasoft.assistant.preferences.memory.enforcer.Enforcer
import org.teslasoft.assistant.preferences.memory.enforcer.SavedMemoryDelivery
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter

/**
 * Step 4 end-to-end Android verification (project-plan.md #saved-memory-and-recall):
 * real encrypted MemoryStore, PendingReviewStorage, Enforcer, LoreBookStore, and
 * ChatSession sending to an in-process mock HTTP endpoint.
 */
@RunWith(AndroidJUnit4::class)
class Step4MemoryJourneyInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val chats get() = ChatPreferences.getChatPreferences()
    private val global get() = Preferences.getPreferences(app, "")
    private val requests = CopyOnWriteArrayList<JSONObject>()
    private val sessions = ArrayList<ChatSession>()
    private val chatIds = ArrayList<String>()
    private val createdMemoryIds = ArrayList<String>()
    private val createdCompanionIds = ArrayList<String>()
    private val createdPersonaIds = ArrayList<String>()
    private val createdBookIds = ArrayList<String>()
    private var savedActiveTurns: Int = LorebookLimits.DEFAULT_ACTIVE_TURNS
    private var savedHelperEnabled: Boolean = false
    private var savedRecallEnabled: Boolean = false
    private var savedIndexOn: Boolean = false

    @Before
    fun setUp() {
        ChatStorageAuthority.clearForTest(app)
        savedActiveTurns = global.getLorebookLimitSettings().activeTurns
        savedHelperEnabled = global.getMemoryContextHelperEnabled()
        savedRecallEnabled = global.getConversationRecallEnabled()
        savedIndexOn = org.teslasoft.assistant.conversation.index.ConversationIndexSetting.isOn(app)
        org.teslasoft.assistant.conversation.index.ConversationIndexSetting.set(app, false)
        global.setMemoryContextHelperEnabled(false)
        global.setConversationRecallEnabled(false)
        global.setLorebookActiveTurns(LorebookLimits.DEFAULT_ACTIVE_TURNS)
        SubjectStore.shared.clear()
    }

    @After
    fun tearDown() {
        onMain { sessions.forEach { if (!it.closed) { it.releaseConversation("test ended"); it.close() } } }
        org.teslasoft.assistant.conversation.index.ConversationIndexHooks.chatsDeleted(app, chatIds)
        if (org.teslasoft.assistant.conversation.index.ConversationIndexStore.exists(app)) {
            val drained = java.util.concurrent.CountDownLatch(1)
            org.teslasoft.assistant.conversation.index.ConversationIndexRuntime.onIndexThread { drained.countDown() }
            drained.await(5, java.util.concurrent.TimeUnit.SECONDS)
        }
        chatIds.forEach { id ->
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
        if (MemoryStore.isProvisioned(app)) {
            val store = MemoryStore.getInstance(app)
            createdMemoryIds.forEach { runCatching { store.deleteMemory(it) } }
            createdCompanionIds.forEach { runCatching { store.deleteCompanion(it, deleteMemories = true) } }
        }
        val personaPrefs = PersonaPreferences.getPersonaPreferences(app)
        createdPersonaIds.forEach { runCatching { personaPrefs.deletePersona(it) } }
        val loreStore = LoreBookStore.getInstance(app)
        createdBookIds.forEach { id -> runCatching { loreStore.deleteBook(id) } }
        org.teslasoft.assistant.conversation.index.ConversationIndexSetting.set(app, savedIndexOn)
        global.setMemoryContextHelperEnabled(savedHelperEnabled)
        global.setConversationRecallEnabled(savedRecallEnabled)
        global.setLorebookActiveTurns(savedActiveTurns)
        SubjectStore.shared.clear()
    }

    private fun <T> onMain(block: () -> T): T {
        var result: T? = null
        var error: Throwable? = null
        instrumentation.runOnMainSync {
            try { result = block() } catch (t: Throwable) { error = t }
        }
        error?.let { throw it }
        @Suppress("UNCHECKED_CAST")
        return result as T
    }

    private fun fakeServer(replyText: String = "Acknowledged.") = OpenAI(OpenAIConfig(
        token = "test-key",
        host = OpenAIHost("https://step4-test.invalid/v1/"),
        timeout = Timeout(socket = 30.seconds),
        retry = RetryStrategy(maxRetries = 0),
        engine = MockEngine { request ->
            val body = JSONObject(request.body.toByteArray().decodeToString())
            requests.add(body)
            if (body.optBoolean("stream", false)) {
                val chunk = JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("delta", JSONObject().put("role", "assistant").put("content", replyText))
                        .put("finish_reason", JSONObject.NULL)))
                val end = JSONObject().put("id", "c").put("object", "chat.completion.chunk").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("delta", JSONObject()).put("finish_reason", "stop")))
                respond(ByteReadChannel("data: $chunk\n\ndata: $end\n\ndata: [DONE]\n\n"), HttpStatusCode.OK,
                    headersOf(HttpHeaders.ContentType, "text/event-stream"))
            } else {
                val whole = JSONObject().put("id", "c").put("object", "chat.completion").put("created", 1)
                    .put("model", body.getString("model")).put("choices", JSONArray().put(JSONObject().put("index", 0)
                        .put("message", JSONObject().put("role", "assistant").put("content", replyText))
                        .put("finish_reason", "stop")))
                respond(whole.toString(), HttpStatusCode.OK, headersOf(HttpHeaders.ContentType, "application/json"))
            }
        }
    ))

    private fun waitFor(label: String, timeoutMs: Long = 30_000L, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            if (condition()) return
            Thread.sleep(40)
        }
        throw AssertionError("Timed out waiting for: $label")
    }

    private fun createPersonaAndCompanion(name: String, participation: String): Pair<String, String> {
        val personaId = "step4_persona_${UUID.randomUUID()}".also(createdPersonaIds::add)
        PersonaPreferences.getPersonaPreferences(app).setPersona(
            PersonaObject(label = name, prompt = "You are $name.", id = personaId)
        )
        val store = MemoryStore.getInstance(app)
        val companion = requireNotNull(MemoryCompanionSync.ensureCompanionForPersona(app, personaId))
        createdCompanionIds.add(companion.companionId)
        store.updateCompanionParticipation(companion.companionId, participation)
        return personaId to companion.companionId
    }

    private fun makeRecord(
        scope: String,
        content: String,
        status: String = "active",
        companionIds: List<String> = emptyList(),
        worldIds: List<String> = emptyList()
    ): MemoryRecord {
        val id = MemoryId.generate(MemoryId.Type.ASSOCIATIVE).also(createdMemoryIds::add)
        return MemoryRecord(
            memoryId = id,
            scope = scope,
            content = content,
            embeddingText = null,
            tagsJson = "[]",
            importance = 0,
            worldIds = worldIds,
            roleplayCharacterIds = emptyList(),
            campaignIds = emptyList(),
            projectIds = emptyList(),
            protectionJson = null,
            modeHintsJson = "[]",
            createdAt = MemoryStore.nowIso(),
            updatedAt = null,
            status = status,
            supersedes = null,
            companionIds = companionIds,
            entityRefs = emptyList(),
            changeLog = emptyList(),
            origin = "learned"
        )
    }

    private fun newSession(chatId: String, personaId: String, replyText: String = "Acknowledged."): ChatSession {
        val prefs = Preferences.getPreferences(app, chatId)
        prefs.setPersonaId(personaId)
        prefs.setChatMemoryEnabled(true)
        return onMain {
            ChatSession(app).apply {
                this.chatId = chatId
                chatName = "Step 4 Test"
                preferences = prefs
                model = "step4-mock-model"
                ai = fakeServer(replyText)
                messages = ArrayList(chats.getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages.map { HashMap(it) })
            }.also(sessions::add)
        }
    }

    private fun sendTyped(session: ChatSession, text: String, expectedReply: String = "Acknowledged."): Pair<JSONObject, HashMap<String, Any>> {
        val before = requests.size
        val prevCount = onMain { session.messages.size }
        onMain {
            session.heldComposerText = text
            session.prepareTypedTurn(text)
        }
        waitFor("outgoing request for '$text'") {
            requests.drop(before).any { req ->
                val arr = req.getJSONArray("messages")
                arr.length() > 0 && arr.getJSONObject(arr.length() - 1).optString("content").contains(text)
            }
        }
        val req = requests.drop(before).last { r ->
            val arr = r.getJSONArray("messages")
            arr.length() > 0 && arr.getJSONObject(arr.length() - 1).optString("content").contains(text)
        }
        waitFor("reply finished for '$text'") {
            onMain {
                session.replyJob?.isActive != true &&
                    session.messages.size >= prevCount + 2 &&
                    session.messages.lastOrNull()?.get("isBot") == true &&
                    session.messages.lastOrNull()?.get(MessageCompletionState.KEY_STATE) == MessageCompletionState.DONE &&
                    session.messages.lastOrNull()?.get("message").toString().contains(expectedReply)
            }
        }
        val reply = onMain { HashMap(session.messages.last()) }
        val replyId = MessageIdentity.idOf(reply)
        waitFor("reply saved to storage for '$text'") {
            val saved = chats.getChatByIdResult(app, session.chatId, DamagedChatOperation.OPENING_A_CHAT).messages
            saved.lastOrNull()?.let {
                MessageIdentity.idOf(it) == replyId &&
                    it[MessageCompletionState.KEY_STATE] == MessageCompletionState.DONE
            } == true
        }
        return req to reply
    }

    private fun requestText(req: JSONObject): String {
        val arr = req.getJSONArray("messages")
        return (0 until arr.length()).joinToString("\n") { arr.getJSONObject(it).optString("content") }
    }

    private fun systemRequestText(req: JSONObject): String {
        val arr = req.getJSONArray("messages")
        return (0 until arr.length())
            .map { arr.getJSONObject(it) }
            .filter { it.optString("role") == "system" }
            .joinToString("\n") { it.optString("content") }
    }

    @Test
    fun dateUpgradeRestartAndPortableRestore() {
        val name = "date-${UUID.randomUUID()}.db"
        fun open() = MemoryStore.openForTest(app, name, "calendar-test".toByteArray())
        val original = makeRecord("global", "Calendar migration")
        val day = MemoryDate(java.time.LocalDate.of(2028, 2, 29), RepeatDate.YEARLY,
            before = 8, after = 2, remind = false, mention = MentionDate.USER_FIRST)
        var db = open()
        try {
            db.insertMemory(original)
            db.writableDatabase.execSQL("ALTER TABLE memories DROP COLUMN important_date")
            db.writableDatabase.execSQL("ALTER TABLE memory_handling_preferences DROP COLUMN date_reminders")
            db.writableDatabase.version = 42
            db.close()
            db = open()
            val migrated = requireNotNull(db.getMemory(original.memoryId))
            assertNull(migrated.importantDate)
            assertTrue(db.getMemoryHandlingPreferences().dateReminders)
            db.updateMemory(migrated.copy(importantDate = day), null)
            db.setMemoryHandlingPreferences(db.getMemoryHandlingPreferences().copy(dateReminders = false))
            db.close()
            db = open()
            assertEquals(day, db.getMemory(original.memoryId)?.importantDate)
            val export = MemorySeedCodec.parse(MemorySeedCodec.serialize(db.exportData()))
            assertEquals(day, export.memories.single().importantDate)
            assertEquals(false, export.memoryHandlingPreferences?.dateReminders)
            val group = MemoryPortableGroup.MEMORIES
            val json = MemoryPortableRowFormat.toJson(group, db.exportPortableRows(group))
            db.updateMemory(migrated, null)
            assertNull(db.getMemory(original.memoryId)?.importantDate)
            assertTrue(db.replacePortableRows(group, requireNotNull(MemoryPortableRowFormat.parse(json, group))))
            assertEquals(day, db.getMemory(original.memoryId)?.importantDate)
            assertEquals(migrated.createdAt, db.getMemory(original.memoryId)?.createdAt)
            assertFalse(db.getMemoryHandlingPreferences().dateReminders)
        } finally {
            db.close()
            app.deleteDatabase(name)
        }
    }

    @Test
    fun importantDatePrecedesFirstUserMessageAndRespectsChatControls() {
        val store = MemoryStore.getInstance(app)
        val oldHandling = store.getMemoryHandlingPreferences()
        val oldShare = global.getShareToday()
        val today = java.time.LocalDate.now()
        val date = org.teslasoft.assistant.preferences.memory.MemoryDate(today.plusDays(3))
        val item = makeRecord("real_life", "Dentist appointment").copy(importantDate = date)
        try {
            global.setShareToday(true)
            store.setMemoryHandlingPreferences(oldHandling.copy(dateReminders = true))
            store.insertMemory(item)
            val id = UUID.randomUUID().toString().also(chatIds::add)
            val session = newSession(id, "")
            val (request, reply) = sendTyped(session, "Tell me about polar bears.")
            val messages = request.getJSONArray("messages")
            val firstUser = (0 until messages.length()).first { messages.getJSONObject(it).optString("role") == "user" }
            val expected = org.teslasoft.assistant.preferences.memory.MemoryDate.header(today) +
                "\n[In 3 days] Dentist appointment"
            assertTrue((0 until firstUser).any { messages.getJSONObject(it).optString("content").contains(expected) })
            assertEquals(1, systemRequestText(request).split("Dentist appointment").size - 1)
            val refs = ActiveMemoryAttribution.decode(reply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]?.toString())
            assertEquals(1, refs.count { it.id == item.memoryId })
            val prefs = Preferences.getPreferences(app, id)
            prefs.setChatWorldId("date-test-world")
            val roleplay = SavedMemoryDelivery(chatId = id, watchDates = true).revalidate(app)
            assertTrue(roleplay is SavedMemoryDelivery.Revalidation.Unchanged)
            prefs.setChatWorldId("")
            store.updateMemory(item.copy(importantDate = date.copy(remind = false)), "date")
            global.setShareToday(false)
            val (off, _) = sendTyped(session, "How fast can arctic foxes run?")
            assertFalse(systemRequestText(off).contains("Dentist appointment"))
            assertFalse(systemRequestText(off).contains(org.teslasoft.assistant.preferences.memory.MemoryDate.header(today)))
        } finally {
            global.setShareToday(oldShare)
            store.setMemoryHandlingPreferences(oldHandling)
        }
    }

    @Test
    fun correctedFactSurvivesReviewRestartAndReachesOnlyEligibleOutgoingRequests() {
        val store = MemoryStore.getInstance(app)
        val (ashPersona, ashComp) = createPersonaAndCompanion("Ash", "full")
        val (bluePersona, _) = createPersonaAndCompanion("Blue", "full")
        val (silentPersona, _) = createPersonaAndCompanion("Silent", "none")

        // 1. Existing active fact + scanner draft correcting it + Ash-owned companion draft.
        val oldFact = makeRecord("real_life", "The studio ceramic firing is scheduled for Tuesday at 10.", status = "active")
        val correctionDraft = makeRecord("real_life", "The studio ceramic firing moved from Tuesday to Thursday at 2.", status = "draft")
        val ashDraft = makeRecord("companion", "Ash calls the user Kestrel during studio check-ins.", status = "draft", companionIds = listOf(ashComp))
        store.insertMemory(oldFact)
        store.insertPendingMemory(correctionDraft, generated = true)
        store.insertPendingMemory(ashDraft, generated = true)

        // 2. Review & approve the correction (retiring the old Tuesday fact) and Ash's memory.
        val reviews = PendingReviewStorage(store)
        val opened = requireNotNull(reviews.open(correctionDraft.memoryId))
        val withMatch = reviews.includeSuggestions(correctionDraft.memoryId, listOf(store.getMemory(oldFact.memoryId)!!))
        val staged = reviews.write(withMatch.copy(members = withMatch.members.map {
            if (it.id == oldFact.memoryId) it.copy(decision = ReviewDecision.RETIRE) else it
        }))
        val applied = store.resolvePendingReview(staged, reviews.libraryVersion(), setOf(oldFact.memoryId), emptySet(), fits = { true })
        assertTrue(applied is MemoryStore.ResolutionResult.Applied)
        assertEquals("active", store.getMemory(correctionDraft.memoryId)!!.status)
        assertEquals("superseded", store.getMemory(oldFact.memoryId)!!.status)

        val ashOpened = requireNotNull(reviews.open(ashDraft.memoryId))
        assertTrue(store.resolvePendingReview(ashOpened, reviews.libraryVersion(), emptySet(), emptySet(), fits = { true }) is MemoryStore.ResolutionResult.Applied)

        // 3. Simulate restart (clear in-memory subject tracking).
        SubjectStore.shared.clear()

        // 4. Send with Ash -> corrected Thursday fact reaches the mock endpoint and ActiveMemoryAttribution.
        val ashChatId = UUID.randomUUID().toString().also(chatIds::add)
        val ashSession = newSession(ashChatId, ashPersona)
        val (ashReq, ashReply) = sendTyped(ashSession, "When is the studio ceramic firing?")
        val ashSystem = systemRequestText(ashReq)
        assertTrue("Corrected fact must reach AI: $ashSystem", ashSystem.contains("Thursday at 2"))
        assertFalse("Superseded Tuesday fact must stay out: $ashSystem", ashSystem.contains("scheduled for Tuesday at 10"))
        val refs = ActiveMemoryAttribution.decode(ashReply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]?.toString())
        assertTrue("ActiveMemoryAttribution must record the corrected memory",
            refs.any { it.source == ActiveMemoryReference.SOURCE_MEMORY && it.id == correctionDraft.memoryId && it.sentText?.contains("Thursday at 2") == true })

        // 5. Unrelated follow-up -> no saved memory injected (earlier user turn text in history is separate).
        val (unrelatedReq, unrelatedReply) = sendTyped(ashSession, "Explain how ocean tides relate to lunar gravity.")
        val unrelatedSystem = systemRequestText(unrelatedReq)
        assertFalse("Unrelated reply must not inject studio firing memory: $unrelatedSystem", unrelatedSystem.contains("ceramic firing"))
        assertFalse("Unrelated reply must not inject Thursday fact: $unrelatedSystem", unrelatedSystem.contains("Thursday at 2"))
        assertTrue("Unrelated reply must record no saved memories",
            ActiveMemoryAttribution.decode(unrelatedReply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]?.toString())
                .none { it.source == ActiveMemoryReference.SOURCE_MEMORY })

        // 6. Memory OFF -> same question sends no saved memory.
        Preferences.getPreferences(app, ashChatId).setChatMemoryEnabled(false)
        val (offReq, offReply) = sendTyped(ashSession, "When is the studio ceramic firing?")
        assertFalse("Memory off must send no saved memory", systemRequestText(offReq).contains("Thursday at 2"))
        assertTrue("Memory off must record no saved memories",
            ActiveMemoryAttribution.decode(offReply[ChatAdapter.KEY_ACTIVE_MEMORY_ATTRIBUTION]?.toString())
                .none { it.source == ActiveMemoryReference.SOURCE_MEMORY })

        // 7. Companion with participation "none" -> receives no saved memory.
        val silentChatId = UUID.randomUUID().toString().also(chatIds::add)
        val silentSession = newSession(silentChatId, silentPersona)
        val (silentReq, _) = sendTyped(silentSession, "When is the studio ceramic firing?")
        assertFalse("Participation None must block saved memory", requestText(silentReq).contains("Thursday at 2"))

        // 8. Different companion (Blue) -> Ash's unshared companion memory stays out.
        val blueChatId = UUID.randomUUID().toString().also(chatIds::add)
        val blueSession = newSession(blueChatId, bluePersona)
        val (blueReq, _) = sendTyped(blueSession, "What nickname do you call me during studio check-ins?")
        assertFalse("Unshared companion memory must not leak to Blue", requestText(blueReq).contains("Kestrel"))
    }

    @Test
    fun unlinkedRoleplayStaysIsolatedOwnerGuardsHoldWaitRevalidationWorksAndLorebookPersistsAcrossTurns() {
        val store = MemoryStore.getInstance(app)

        // 1. Unlinked world memory stays active & filterable without leaking into automatic retrieval.
        val unlinkedWorld = makeRecord("world", "The sunken citadel floods every dusk.", status = "active", worldIds = emptyList())
        store.insertMemory(unlinkedWorld)
        assertTrue(MemoryTargetRules.isUnlinkedRoleplay(store.getMemory(unlinkedWorld.memoryId)!!))
        assertTrue(MemoryTargetRules.matchesTargetLinkFilter(store.getMemory(unlinkedWorld.memoryId)!!, MemoryTargetRules.FILTER_UNLINKED))
        assertTrue("Unlinked world memory must not appear in ordinary search",
            store.activeMemoriesForScope(RetrievalScope.NONE).none { it.memoryId == unlinkedWorld.memoryId })
        assertTrue("Unlinked world memory must not appear in unrelated world search",
            store.activeMemoriesForScope(RetrievalScope(null, "some-world-id", null, null)).none { it.memoryId == unlinkedWorld.memoryId })

        // 2. Companion draft without an owner is blocked from activation on secondary store doors too.
        val ownerlessComp = makeRecord("companion", "Orphan companion fact.", status = "draft", companionIds = emptyList())
        val otherDraft = makeRecord("real_life", "Sibling draft.", status = "draft")
        store.insertPendingMemory(ownerlessComp, generated = true)
        store.insertPendingMemory(otherDraft, generated = true)
        var statusRejected = false
        try {
            store.setMemoryStatus(ownerlessComp.memoryId, "active", "test")
        } catch (_: IllegalArgumentException) {
            statusRejected = true
        }
        assertTrue("setMemoryStatus must reject activating ownerless companion memory", statusRejected)
        val pair = requireNotNull(store.capturePendingPair(ownerlessComp.memoryId, otherDraft.memoryId))
        val pairResult = store.resolvePendingPair(pair, PendingPairAction.SAVE, ownerlessComp.memoryId)
        assertFalse("resolvePendingPair must not activate ownerless companion memory", pairResult is MemoryStore.ResolutionResult.Applied)
        assertEquals("draft", store.getMemory(ownerlessComp.memoryId)!!.status)

        // 3. Wait-time saved-memory revalidation + cancelled send leaves no AssemblyLog record.
        val liveMem = makeRecord("real_life", "The cabin key sits under the blue flowerpot.", status = "active")
        store.insertMemory(liveMem)
        val waitChatId = UUID.randomUUID().toString().also(chatIds::add)
        Preferences.getPreferences(app, waitChatId).setChatMemoryEnabled(true)
        val logBefore = AssemblyLog.getRecords().size
        var deferredCommit: (() -> Unit)? = null
        val assembled = requireNotNull(Enforcer.getInstance(app).assembleTurnWithAttribution(
            Enforcer.TurnInput(
                chatId = waitChatId,
                personaId = "",
                userMessage = "Where is the cabin key?",
                recentContext = "",
                modelTag = "test",
                sentLore = emptyList(),
                worldId = null,
                campaignId = null,
                roleplayCharacterId = null,
                userPersonaId = null,
                projectId = null,
                deferContextCommit = { deferredCommit = it }
            )
        ))
        assertNotNull(deferredCommit)
        assertEquals("Cancelled/uncommitted send must not write AssemblyLog", logBefore, AssemblyLog.getRecords().size)
        assertTrue(assembled.prompt.contains("blue flowerpot"))

        // Same-topic edit during wait -> passes relevance re-check and refreshes the prompt.
        store.updateMemory(store.getMemory(liveMem.memoryId)!!.copy(content = "The cabin key moved to the porch lockbox."), "edit")
        val afterEdit = assembled.delivery.revalidate(app) as SavedMemoryDelivery.Revalidation.Updated
        assertTrue(afterEdit.prompt!!.contains("porch lockbox"))
        assertFalse(afterEdit.prompt!!.contains("blue flowerpot"))

        // Rewriting the automatic memory to unrelated private text during a wait -> fails relevance re-check and is dropped.
        store.updateMemory(store.getMemory(liveMem.memoryId)!!.copy(content = "My private bank safe combination is 9142."), "unrelated rewrite")
        val afterUnrelated = afterEdit.delivery.revalidate(app) as SavedMemoryDelivery.Revalidation.Updated
        assertNull("Unrelated rewrite during wait must not leak into prompt", afterUnrelated.prompt)
        assertTrue("Unrelated rewrite during wait must clear attribution", afterUnrelated.memoryReferences.isEmpty())

        // Delete during wait -> revalidation from original delivery strips it completely too.
        store.deleteMemory(liveMem.memoryId)
        val afterDelete = assembled.delivery.revalidate(app) as SavedMemoryDelivery.Revalidation.Updated
        assertNull(afterDelete.prompt)
        assertTrue(afterDelete.memoryReferences.isEmpty())

        // 4. Multi-turn Lorebook ("Slate -> she") persists across follow-up turns in real ChatSession.
        val loreStore = LoreBookStore.getInstance(app)
        val bookId = "step4-book-${UUID.randomUUID()}".also(createdBookIds::add)
        loreStore.saveBook(LoreBook(id = bookId, name = "Step 4 Lore"))
        loreStore.saveEntry(LoreBookEntry(
            id = "entry-slate-${UUID.randomUUID()}",
            lorebookId = bookId,
            label = "Slate",
            content = "Slate is a sharp-eyed scout who carries a silver dagger.",
            triggers = arrayListOf("Slate"),
            enabled = true
        ))
        val loreChatId = UUID.randomUUID().toString().also(chatIds::add)
        val lorePrefs = Preferences.getPreferences(app, loreChatId)
        lorePrefs.setChatLoreBooksEnabled(true)
        lorePrefs.setActiveLoreBookIds(arrayListOf(bookId))
        lorePrefs.setChatMemoryEnabled(false)
        val loreReply = "She is keeping watch near the arch."
        val loreSession = newSession(loreChatId, "", replyText = loreReply)
        val (turn1Req, _) = sendTyped(loreSession, "How is Slate doing?", expectedReply = loreReply)
        assertTrue("Turn 1 must inject Slate lorebook entry", requestText(turn1Req).contains("silver dagger"))
        val (turn2Req, _) = sendTyped(loreSession, "Does she seem ready to move?", expectedReply = loreReply)
        assertTrue("Turn 2 pronoun follow-up must still inject Slate lorebook entry", requestText(turn2Req).contains("silver dagger"))
    }
}
