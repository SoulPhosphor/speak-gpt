package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import android.widget.TextView
import androidx.core.widget.doOnTextChanged
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.util.UUID
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.teslasoft.assistant.usage.TokenCountSource
import org.teslasoft.assistant.usage.TokenCounts
import org.teslasoft.assistant.usage.TokenPricingSnapshot
import org.teslasoft.assistant.usage.TokenUsageAccounting
import org.teslasoft.assistant.usage.UsageLogStore
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupCodec
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupEdits
import org.teslasoft.assistant.conversation.responsegroups.ResponseGroupRead
import org.teslasoft.assistant.preferences.MessageCompletionState
import org.teslasoft.assistant.ui.adapters.ChatListAdapter
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
import org.teslasoft.assistant.ui.chat.CancelledReplyTerminal
import org.teslasoft.assistant.ui.chat.parallel.parallelFixtureRow
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject

/**
 * Deleting a message from its menu removes it from the list on screen at
 * once, so scrolling afterwards never asks for a row that no longer exists
 * (the "Inconsistency detected. Invalid view holder adapter position" crash).
 */
@RunWith(AndroidJUnit4::class)
class ChatMessageDeleteInstrumentedTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val device = UiDevice.getInstance(instrumentation)
    private val chatId = UUID.randomUUID().toString()
    private val endpointId = "delete-test-${UUID.randomUUID()}"

    @After fun tearDown() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).deleteApiEndpoint(app, endpointId)
        SecurePrefs.get(app, "chat_$chatId").edit().clear().commit()
        SecurePrefs.get(app, "settings.$chatId").edit().clear().commit()
    }

    private fun storedChat(count: Int) {
        val endpoint = ApiEndpointObject("Delete test", "https://fixture.invalid/v1", "synthetic-not-a-credential", id = endpointId)
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app, endpoint)
        Preferences.getPreferences(app, chatId).setApiEndpointId(endpointId)
        val rows = ArrayList<HashMap<String, Any>>()
        for (i in 0 until count) {
            rows += hashMapOf("message" to "Message number $i", "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        ChatPreferences.getChatPreferences().saveChatHistory(app, chatId, rows, synchronous = true)
    }

    private fun stored() = ChatPreferences.getChatPreferences()
        .getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT).messages

    private fun deleteThroughTheMenu(scenario: ActivityScenario<ChatActivity>, position: Int, buttonId: String) {
        scenario.onActivity { it.onMessageDeleteRequested(position) }
        val button = device.wait(Until.findObject(By.res(app.packageName, buttonId)), 10_000)
        assertNotNull("the delete choice $buttonId is shown", button)
        button.click()
    }

    private fun scrollThroughEveryRow(scenario: ActivityScenario<ChatActivity>, expected: Int) {
        scenario.onActivity { activity ->
            val list = activity.findViewById<RecyclerView>(R.id.messages)
            assertEquals(expected, list.adapter!!.itemCount)
            // Before the fix these scrolls threw IndexOutOfBoundsException
            // for a row past the shortened list.
            list.scrollToPosition(0)
            list.scrollBy(0, Int.MAX_VALUE / 4)
            list.scrollBy(0, -Int.MAX_VALUE / 4)
            list.scrollBy(0, Int.MAX_VALUE / 4)
            for (i in 0 until list.childCount) {
                val position = list.getChildAdapterPosition(list.getChildAt(i))
                assertTrue("row $position is inside the $expected messages", position < expected)
            }
        }
        instrumentation.waitForIdleSync()
    }

    private fun launch(): ActivityScenario<ChatActivity> {
        val scenario = ActivityScenario.launch<ChatActivity>(
            Intent(app, ChatActivity::class.java).putExtra("chatId", chatId).putExtra("name", "Delete test")
        )
        val until = System.currentTimeMillis() + 20_000
        while (true) {
            var shown = 0
            scenario.onActivity { shown = it.findViewById<RecyclerView>(R.id.messages)?.adapter?.itemCount ?: 0 }
            if (shown > 0) return scenario
            if (System.currentTimeMillis() > until) throw AssertionError("Timed out waiting for the chat's messages to show")
            Thread.sleep(100)
        }
    }

    private class Updates : RecyclerView.AdapterDataObserver() {
        val events = mutableListOf<String>()
        override fun onItemRangeChanged(positionStart: Int, itemCount: Int) {
            events += "change $positionStart $itemCount"
        }
        override fun onItemRangeRemoved(positionStart: Int, itemCount: Int) {
            events += "remove $positionStart $itemCount"
        }
    }

    @Test fun usageRefreshesShareOneSnapshotAndOnlyTheNewestCanPublish() {
        storedChat(2)
        launch().use { scenario ->
            lateinit var screen: ChatActivity
            scenario.onActivity { screen = it }
            val record = TokenUsageAccounting.createRecord(
                "fixture", "fixture", null, TokenCounts(10, 2, 12), TokenCountSource.PROVIDER_REPORTED,
                TokenPricingSnapshot(0.001, 0.005, cachingOffered = false)
            )
            val records = TokenUsageAccounting.encodeRecords(listOf(record))
            // Same alternating 600 rows plus one as savingALongChat. Single-token
            // text makes the legacy prefix and output independently checkable.
            val rows = ArrayList<HashMap<String, Any>>()
            repeat(601) { i ->
                val row = hashMapOf<String, Any>("message" to "x", "isBot" to (i % 2 == 1))
                if (i % 2 == 1) row[ChatAdapter.KEY_TOKEN_USAGE_RECORDS] = records
                rows.add(row)
            }
            MessageIdentity.ensure(rows)
            runBlocking {
                withTimeout(60_000) {
                    val original = withContext(Dispatchers.Main) {
                        screen.awaitConversationUsage()
                        screen.messages.also { screen.messages = rows }
                    }
                    val release = CompletableDeferred<Unit>()
                    val held = CompletableDeferred<Unit>()
                    val order = java.util.concurrent.CopyOnWriteArrayList<Int>()
                    try {
                        suspend fun measure(legacy: Boolean) = withContext(Dispatchers.Main) {
                            rows.last()["isBot"] = legacy
                            // Force three independent captures as in the original
                            // projection, post-save and finally sequence. Hold all
                            // three until we have counted their distinct snapshots.
                            val gate = CompletableDeferred<Unit>()
                            val ready = kotlinx.coroutines.channels.Channel<Int>(3)
                            screen.usageSnapshotProbe = { snapshot, encoded ->
                                ready.send(encoded)
                                gate.await()
                                check(snapshot.size == 601)
                            }
                            var before = 0
                            val separate = try {
                                List(3) {
                                    async { screen.awaitConversationUsage() }.also { before += ready.receive() }
                                }
                            } finally {
                                gate.complete(Unit)
                            }
                            val baseline = separate.map { it.await() }
                            val counts = java.util.concurrent.CopyOnWriteArrayList<Int>()
                            screen.usageSnapshotProbe = { snapshot, encoded ->
                                check(snapshot.size == 601)
                                counts.add(encoded)
                            }
                            screen.calculateCost()
                            screen.calculateCost()
                            val result = checkNotNull(screen.awaitConversationUsage())
                            assertTrue(baseline.all { it == result })
                            val tokens = counts.single()
                            assertEquals(if (legacy) 601 else 0, tokens)
                            assertEquals(3 * tokens, before)
                            assertEquals(legacy, result.groups.any { it.containsEstimatedTokens })
                            assertEquals(if (legacy) 3600 else 3000, result.totalInputTokens)
                            assertEquals(if (legacy) 601 else 600, result.totalOutputTokens)
                            assertEquals(6.0, result.totalCost, 0.00001)
                            instrumentation.sendStatus(0, android.os.Bundle().apply {
                                putString("usage_legacy_$legacy", "held=${separate.size} shared=${counts.size} encoded=$before/$tokens " +
                                    "in=${result.totalInputTokens} out=${result.totalOutputTokens} cost=${result.totalCost}")
                            })
                        }
                        measure(false)
                        measure(true)
                        val older = async(Dispatchers.Main) {
                            screen.usageSnapshotProbe = { snapshot, encoded ->
                                check(encoded == 601)
                                held.complete(Unit)
                                release.await()
                                check(snapshot.last()[ChatAdapter.KEY_TOKEN_USAGE_RECORDS] == null)
                                order.add(1)
                            }
                            screen.awaitConversationUsage()
                        }
                        held.await()
                        val newer = withContext(Dispatchers.Main) {
                            rows.last()[ChatAdapter.KEY_TOKEN_USAGE_RECORDS] = records
                            screen.usageSnapshotProbe = { _, encoded -> check(encoded == 0); order.add(2) }
                            checkNotNull(screen.awaitConversationUsage())
                        }
                        release.complete(Unit)
                        assertEquals(newer, older.await())
                        assertEquals(listOf(2, 1), order.toList())
                        withContext(Dispatchers.Main) {
                            assertEquals(3010, screen.session.usageIn)
                            assertEquals(602, screen.session.usageOut)
                            assertEquals(6.02, newer.totalCost, 0.00001)
                            assertEquals(newer, screen.session.conversationUsageSections.single().summary)
                        }
                        assertEquals(301, UsageLogStore.read(Preferences.getPreferences(app, chatId)).entries.size)
                    } finally {
                        release.complete(Unit)
                        withContext(Dispatchers.Main + kotlinx.coroutines.NonCancellable) {
                            screen.usageSnapshotProbe = null
                            screen.messages = original
                        }
                    }
                }
            }
        }
    }

    @Test fun replyAndRemovalNotificationsFollowTheCurrentList() {
        storedChat(4)
        launch().use { scenario ->
            scenario.onActivity { activity ->
                val rows = arrayListOf<HashMap<String, Any>>()
                val adapter = ChatAdapter(rows, arrayListOf(), activity, Preferences.getPreferences(app, chatId), chatId)
                val updates = Updates()
                adapter.registerAdapterDataObserver(updates)
                for ((size, expected) in listOf(0 to null, 1 to "change 0 1", 2 to "change 1 1",
                    3 to "change 0 3", 4 to "change 1 3", 601 to "change 598 3")) {
                    while (rows.size < size) rows.add(hashMapOf())
                    adapter.notifyReplyChanged()
                    assertEquals("size $size", listOfNotNull(expected), updates.events)
                    updates.events.clear()
                }
                // Remove a row during updates, then finish against the shorter list.
                adapter.removeMessageForRetry(600)
                adapter.notifyReplyChanged()
                assertEquals(listOf("remove 600 1", "change 599 1", "change 597 3"), updates.events)

                val drawer = ChatListAdapter(ArrayList(List(4) { hashMapOf<String, String>() }),
                    arrayListOf(), androidx.fragment.app.Fragment(), false)
                updates.events.clear()
                drawer.registerAdapterDataObserver(updates)
                drawer.deleteItemAtPosition(1)
                drawer.deleteItemAtPosition(2)
                assertEquals(listOf("remove 1 1", "change 1 2", "remove 2 1"), updates.events)
                drawer.dispose()

                val live = activity.findViewById<RecyclerView>(R.id.messages).adapter!!
                updates.events.clear()
                live.registerAdapterDataObserver(updates)
                activity.messages.last()[MessageCompletionState.KEY_STATE] = MessageCompletionState.STREAMING
                activity.applyCancelledReplyPlan(CancelledReplyTerminal.plan(true, false, true, true, ""))
                live.unregisterAdapterDataObserver(updates)
                assertTrue("stop updates the reply and neighbours: ${updates.events}", "change 1 3" in updates.events)
            }
        }
    }

    @Test fun reboundMessagesReceiveNoLateTextWritesEvenAfterClose() {
        storedChat(4)
        val lateWrites = java.util.concurrent.atomic.AtomicInteger()
        val drained = java.util.concurrent.CountDownLatch(1)
        launch().use { scenario ->
            scenario.onActivity { activity ->
                val list = activity.findViewById<RecyclerView>(R.id.messages)
                val adapter = list.adapter as ChatAdapter
                // Detached holders isolate bind writes from layout and RecyclerView refreshes.
                fun holder(index: Int) = adapter.onCreateViewHolder(list, adapter.getItemViewType(index)) as ChatAdapter.ViewHolder
                fun watch(holder: ChatAdapter.ViewHolder): TextView {
                    val view = holder.itemView.findViewById<TextView>(R.id.message)
                    view.doOnTextChanged { _, _, _, _ -> lateWrites.incrementAndGet() }
                    return view
                }
                val bot = holder(1)
                bot.bind(activity.messages[1], 1)
                adapter.onViewRecycled(bot)
                val revised = HashMap(activity.messages[3])
                bot.bind(revised, 3)
                val code = "**Current**\n\n```\nanswer()\n```\n\n| A | B |\n| --- | --- |\n| 1 | 2 |"
                bot.bind(HashMap(revised).apply { put("message", code) }, 3)
                val body = watch(bot)
                assertTrue(body.isTextSelectable)
                val spans = body.text as android.text.Spanned
                assertTrue(spans.contains("answer()"))
                assertEquals(1, spans.getSpans(0, spans.length, android.text.style.ImageSpan::class.java).size)
                assertEquals(1, spans.getSpans(0, spans.length, android.text.style.ClickableSpan::class.java).size)

                val user = holder(0)
                user.bind(activity.messages[0], 0)
                user.bind(activity.messages[2], 2)
                assertTrue(watch(user).text.contains("Message number 2"))

                val image = holder(1)
                image.bind(activity.messages[1], 1)
                image.bind(HashMap(revised).apply { put("message", "~file:missing") }, 3)
                assertEquals(android.view.View.GONE, watch(image).visibility)

                val parallel = holder(1)
                val row = parallelFixtureRow()
                val group = (ResponseGroupCodec.read(row) as ResponseGroupRead.Valid).group
                val next = group.slots[1].let { slot ->
                    slot.copy(versions = slot.versions.map { it.copy(fields = it.fields + ("message" to "Second response")) })
                }
                parallel.bind(row, 1)
                val browsed = ResponseGroupEdits.browse(
                    group.copy(slots = group.slots.map { if (it.slotId == next.slotId) next else it }),
                    next.slotId, next.foregroundVersionId
                )
                parallel.bind(ResponseGroupEdits.install(row, browsed), 1)
                assertTrue(watch(parallel).text.contains("Second response"))
                // Observe every write, including a stale pass later masked by a newer pass.
                android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ drained.countDown() }, 150)
            }
        }
        assertTrue(drained.await(10, java.util.concurrent.TimeUnit.SECONDS))
        assertEquals(0, lateWrites.get())
    }

    @Test fun deletingOneMessageNearTheEndLeavesTheListScrollable() {
        storedChat(60)
        launch().use { scenario ->
            scenario.onActivity {
                it.messages.last()[MessageCompletionState.KEY_STATE] = MessageCompletionState.STREAMING
                it.adapter!!.notifyReplyChanged()
                it.findViewById<RecyclerView>(R.id.messages).scrollToPosition(59)
            }
            instrumentation.waitForIdleSync()
            deleteThroughTheMenu(scenario, 58, "message_delete_keep")
            instrumentation.waitForIdleSync()
            scrollThroughEveryRow(scenario, 59)
        }
        assertEquals(59, stored().size)
    }

    @Test fun deletingAMessageAndEverythingAfterItLeavesTheListScrollable() {
        storedChat(60)
        launch().use { scenario ->
            scenario.onActivity { it.findViewById<RecyclerView>(R.id.messages).scrollToPosition(59) }
            instrumentation.waitForIdleSync()
            deleteThroughTheMenu(scenario, 30, "message_delete_all")
            instrumentation.waitForIdleSync()
            scrollThroughEveryRow(scenario, 30)
        }
        assertEquals(30, stored().size)
    }
}
