package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.view.View
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationRepository
import org.teslasoft.assistant.preferences.chatnavigation.ChatNavigationResult
import android.os.SystemClock
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.util.MessageLengthLimit

/** Exercise the live encrypted history and real transcript, without sending a turn. */
@RunWith(AndroidJUnit4::class)
class LargePostDisplayInstrumentedTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentation.targetContext.applicationContext
    private val storage = ChatPreferences.getChatPreferences()
    private val endpoint = UUID.randomUUID().toString()
    private val listed = mutableSetOf<String>()
    private val chats = mutableListOf<String>()

    private data class Post(val text: String, val bot: Boolean, val id: String = UUID.randomUUID().toString())
    private data class Chat(val id: String, val posts: List<Post>)

    @After fun cleanUp() {
        try {
            if (listed.isNotEmpty()) {
                check(ChatNavigationRepository.get(app).removeChatMetadataBatch(listed) is ChatNavigationResult.Success)
            }
            chats.map { storage.cleanupDeletedChatData(app, it) }.also { check(it.all { ok -> ok }) }
        } finally {
            ApiEndpointPreferences.getApiEndpointPreferences(app).deleteApiEndpoint(app, endpoint)
        }
    }

    private fun save(posts: List<Post>): Chat {
        val id = UUID.randomUUID().toString()
        chats += id
        Preferences.getPreferences(app, id).setApiEndpointId(endpoint)
        val rows = posts.mapTo(arrayListOf()) {
            hashMapOf<String, Any>("message" to it.text, "isBot" to it.bot, MessageIdentity.KEY to it.id)
        }
        assertEquals(ChatStorageHealth.WriteOutcome.OK,
            storage.saveChatHistory(app, id, rows, synchronous = true))
        return Chat(id, posts).also(::verifyStored)
    }

    private fun verifyStored(chat: Chat) {
        val read = storage.getChatByIdResult(app, chat.id, DamagedChatOperation.OPENING_A_CHAT)
        assertEquals(ChatStorageHealth.ReadState.OK, read.state)
        verifyRows(chat, read.messages)
    }

    private fun verifyRows(chat: Chat, rows: List<Map<String, Any>>) {
        assertEquals(chat.posts.size, rows.size)
        chat.posts.forEachIndexed { index, post ->
            val row = rows[index]
            assertEquals(post.id, row[MessageIdentity.KEY])
            assertEquals(post.bot, row["isBot"])
            assertTrue("text changed in row $index", post.text == row["message"])
        }
    }

    @Test fun nearLimitPostsAndEquivalentShortRowsSurviveSwitchAndReopen() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val pieces = List(199) { i ->
            "Start $i " + "the lantern by the lake ".repeat(42).take(980) + " end $i."
        }
        val text = pieces.joinToString("")
        assertTrue(MessageLengthLimit.characterCount(text) in 195_000..MessageLengthLimit.MAX_CHARACTERS)
        val control = save(listOf(Post("Small control.", false)))
        val single = save(listOf(Post(text, false)))
        val many = save(pieces.map { Post(it, false) })
        val reply = save(listOf(Post(text, true)))
        visit(control, "cold_control")
        visit(control, "warm_control")
        visit(single, "single")
        visit(many, "many")
        visit(reply, "reply")
        visit(many, "many_reopen")
        visit(single, "single_reopen")
        visit(reply, "reply_reopen")
        visit(control, "control_reopen")
        val sizes = listOf(1000, 5000, 10000, 25000, 50000, 100000)
        val samples = sizes.associateWith { save(listOf(Post(text.take(it), true))) }
        for (size in sizes + sizes.reversed()) {
            visit(samples.getValue(size), "size_$size")
        }
        listOf(control, single, many, reply).forEach(::verifyStored)
    }

    private fun usedHeap() = Runtime.getRuntime().run { totalMemory() - freeMemory() }

    private fun visit(chat: Chat, label: String) {
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        measure(label) { markReady, phase ->
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                phase("awaitLayout")
                awaitTranscript(scenario, chat)
                markReady()
                phase("verify")
                scenario.onActivity {
                    verifyRows(chat, it.messages)
                    checkEdge(it, chat, atEnd = true)
                }
                phase("jumpStart")
                scrollAndCheck(scenario, chat, atEnd = false)
                if (chat.posts.size > 2) {
                    phase("jumpMiddle")
                    checkMiddle(scenario, chat, phase)
                }
                phase("jumpEnd")
                scrollAndCheck(scenario, chat, atEnd = true)
                phase("close")
            }
        }
        verifyStored(chat)
    }

    private fun measure(label: String, action: (() -> Unit, (String) -> Unit) -> Unit) {
        // Sample off the UI thread, including while layout blocks it. These are
        // process observations, not performance thresholds or a leak assertion.
        Runtime.getRuntime().gc()
        val baseline = usedHeap()
        val peak = AtomicLong(baseline)
        val nativeStart = Debug.getNativeHeapAllocatedSize()
        val nativePeak = AtomicLong(nativeStart)
        val main = Handler(Looper.getMainLooper())
        val pending = AtomicLong()
        val maxDelay = AtomicLong()
        val phase = java.util.concurrent.atomic.AtomicReference("launch")
        val delays = linkedMapOf<String, Long>()
        val sampler = Executors.newSingleThreadScheduledExecutor()
        sampler.scheduleAtFixedRate({
            peak.set(maxOf(peak.get(), usedHeap()))
            nativePeak.set(maxOf(nativePeak.get(), Debug.getNativeHeapAllocatedSize()))
            val posted = phase.get()
            val now = SystemClock.uptimeMillis()
            if (pending.compareAndSet(0, now)) {
                main.post {
                    val delay = SystemClock.uptimeMillis() - now
                    val end = phase.get()
                    val key = if (posted == end) posted else "$posted->$end"
                    delays[key] = maxOf(delays[key] ?: 0L, delay)
                    maxDelay.set(maxOf(maxDelay.get(), delay))
                    pending.set(0)
                }
            }
        }, 0, 20, TimeUnit.MILLISECONDS)
        val start = SystemClock.elapsedRealtime()
        var ready = start
        val finished: Long
        try {
            action({ ready = SystemClock.elapsedRealtime() }, { phase.set(it) })
            finished = SystemClock.elapsedRealtime()
        } finally {
            sampler.shutdownNow()
            check(sampler.awaitTermination(5, TimeUnit.SECONDS))
        }
        instrumentation.waitForIdleSync()
        instrumentation.runOnMainSync {
            android.util.Log.i("PauseTrace", "$label $delays")
        }
        Runtime.getRuntime().gc()
        instrumentation.sendStatus(0, Bundle().apply {
            putString("phases_$label", delays.toString())
            putString("display_$label", "readyMs=${ready - start} navigationChecksMs=${finished - ready} " +
                "maxMainDelayMs=${maxDelay.get()} sampledNativeDeltaBytes=${nativePeak.get() - nativeStart} " +
                "sampledJavaDeltaBytes=${peak.get() - baseline} afterCloseDeltaBytes=${usedHeap() - baseline}")
        })
        assertTrue("$label main queue stalled for ${maxDelay.get()} ms", maxDelay.get() < 5_000)
    }

    private fun awaitTranscript(scenario: ActivityScenario<ChatActivity>, chat: Chat) {
        val deadline = SystemClock.elapsedRealtime() + 30_000
        do {
            var shown = false
            scenario.onActivity { activity ->
                val list = activity.findViewById<RecyclerView>(R.id.messages)
                shown = list?.adapter?.itemCount == chat.posts.size && list.childCount > 0 &&
                    list.isShown && !list.isLayoutRequested && !list.hasPendingAdapterUpdates()
            }
            if (shown) {
                instrumentation.waitForIdleSync()
                return
            }
            Thread.sleep(30)
        } while (SystemClock.elapsedRealtime() < deadline)
        throw AssertionError("Transcript never laid out for ${chat.posts.size} rows")
    }

    private fun scrollAndCheck(scenario: ActivityScenario<ChatActivity>, chat: Chat, atEnd: Boolean) {
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val manager = list.layoutManager as LinearLayoutManager
            val index = if (atEnd) chat.posts.lastIndex else 0
            manager.scrollToPositionWithOffset(index, 0)
        }
        instrumentation.waitForIdleSync()
        if (atEnd) {
            scenario.onActivity {
                val list = it.findViewById<RecyclerView>(R.id.messages)
                val last = checkNotNull(list.findViewHolderForAdapterPosition(chat.posts.lastIndex))
                val overflow = last.itemView.bottom - (list.height - list.paddingBottom)
                if (overflow > 0) list.scrollBy(0, overflow)
            }
            instrumentation.waitForIdleSync()
        }
        scenario.onActivity { checkEdge(it, chat, atEnd) }
    }

    private fun checkEdge(activity: ChatActivity, chat: Chat, atEnd: Boolean) {
        val list = activity.findViewById<RecyclerView>(R.id.messages)
        val index = if (atEnd) chat.posts.lastIndex else 0
        val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
        val body = row.findViewById<TextView>(R.id.message)
        // Portrait wrapping may add bidi isolates around this single paragraph.
        val display = body.text.toString().trim('\u2066', '\u2067', '\u2069')
        assertTrue("display changed in row $index", display == chat.posts[index].text)
        checkLine(body, atEnd)
    }

    private fun checkLine(body: TextView, atEnd: Boolean) {
        val bounds = Rect()
        assertTrue("message is off screen", body.getLocalVisibleRect(bounds))
        val layout = checkNotNull(body.layout)
        val line = if (atEnd) layout.lineCount - 1 else 0
        val y = body.totalPaddingTop + layout.getLineBaseline(line) - body.scrollY
        assertTrue("line $line at $y outside $bounds", y in bounds.top until bounds.bottom)
        assertEquals(body.text.length, layout.getLineEnd(layout.lineCount - 1))
        assertEquals(0, layout.getEllipsisCount(line))
    }

    private fun checkMiddle(scenario: ActivityScenario<ChatActivity>, chat: Chat, phase: (String) -> Unit) {
        val index = chat.posts.size / 2
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, 0)
        }
        instrumentation.waitForIdleSync()
        phase("verifyMiddle")
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            val body = row.findViewById<TextView>(R.id.message)
            assertTrue(body.getLocalVisibleRect(Rect()))
            val rendered = body.text.toString().filterNot { c -> c in '\u2066'..'\u2069' }
            val post = chat.posts[index]
            if (post.bot) {
                val spans = body.text as android.text.Spanned
                // Table cells and the copy icon are replacement spans. Check the
                // surrounding prose and every numbered line after the table.
                val normalized = rendered.splitToSequence(' ', '\n', '\t')
                    .filter { it.isNotEmpty() }.joinToString(" ")
                val header = normalized.substringBefore("Section 0.")
                    .filterNot { it == '\uFFFC' || it == '\u00a0' }
                assertTrue(header.startsWith("Lantern heading Bold and link"))
                assertTrue(header.contains("first") && header.contains("second") && header.contains("answer()"))
                val expected = (0 until 965).joinToString(" ") {
                    "Section $it. " + "The lantern on the lake. ".repeat(7).trimEnd() + " A lantern glows."
                } + " End of reply."
                assertTrue("formatted body changed", normalized.substringAfter("Section 0.", "") ==
                    expected.removePrefix("Section 0."))
                assertTrue(spans.getSpans(0, spans.length, android.text.style.ClickableSpan::class.java).isNotEmpty())
                assertTrue(spans.getSpans(0, spans.length, android.text.style.ImageSpan::class.java).isNotEmpty())
            } else {
                assertTrue("wrong recycled body at $index", rendered == post.text)
            }
            assertTrue(body.isTextSelectable)
            checkLine(body, atEnd = false)
            phase("scrollMiddle")
            val before = row.top
            list.scrollBy(0, list.height / 3)
            assertTrue("middle row did not scroll", row.top < before)
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            phase("jumpMiddleBottom")
            val overflow = row.bottom - (list.height - list.paddingBottom)
            if (overflow > 0) list.scrollBy(0, overflow)
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            checkLine(row.findViewById(R.id.message), atEnd = true)
        }
    }

    @Test fun boundaryAndFormattedPostsRecycleBetweenShortTurns() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val limit = MessageLengthLimit.MAX_CHARACTERS
        val prefix = "Opening 🌙 你好 مرحبا שלום\n"
        val user = prefix + "lake ".repeat(limit / 5).take(limit - MessageLengthLimit.characterCount(prefix) - 2) + "🌙終"
        assertEquals(limit, MessageLengthLimit.characterCount(user))
        val header = "# Lantern heading\n\n**Bold** and [link](https://fixture.invalid)\n\n" +
            "- first\n- second\n\n```\nanswer()\n```\n\n| A | B |\n| --- | --- |\n| 1 | 2 |\n\n"
        val reply = header + (0 until 965).joinToString("\n") {
            "Section $it. " + "The lantern on the lake. ".repeat(7).trimEnd() + " A lantern glows."
        } + "\nEnd of reply."
        assertTrue(MessageLengthLimit.characterCount(reply) in 195_000..limit)
        val mixed = save(listOf(Post("Question.", false), Post(reply, true), Post("Last turn.", false)))
        val boundary = save(listOf(Post("A short reply.", true), Post(user, false), Post("Answer.", true)))
        visit(mixed, "markdown")
        visit(boundary, "unicode")
        visit(mixed, "markdown_reopen")
        measure("drawer") { markReady, phase -> switchFromDrawer(boundary, mixed, markReady, phase) }
    }

    private fun switchFromDrawer(from: Chat, to: Chat, markReady: () -> Unit, phase: (String) -> Unit) {
        fun title(chat: Chat) = "Post " + chat.id.take(8)
        for (chat in listOf(from, to)) {
            val rows = storage.getChatByIdResult(app, chat.id, DamagedChatOperation.OPENING_A_CHAT)
            assertEquals(ChatStorageHealth.ReadState.OK, rows.state)
            check(storage.commitPendingConversation(app, chat.id, title(chat), ConversationMode.CHAT, rows.messages).succeeded)
            listed += chat.id
        }
        assertEquals(ChatStorageHealth.ReadState.OK, storage.getChatListResult(app, includeFirstMessage = true).state)
        val intent = Intent(app, ChatActivity::class.java).putExtra("chatId", from.id).putExtra("name", title(from))
        ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
            awaitTranscript(scenario, from)
            markReady()
            phase("openDrawer")
            lateinit var source: ChatActivity
            val monitor = instrumentation.addMonitor(ChatActivity::class.java.name, null, false)
            try {
                scenario.onActivity {
                    source = it
                    it.findViewById<View>(R.id.btn_back).performClick()
                }
                val device = UiDevice.getInstance(instrumentation)
                val target = checkNotNull(device.wait(Until.findObject(By.text(title(to))), 15_000))
                phase("switchChat")
                target.click()
                val next = checkNotNull(instrumentation.waitForMonitorWithTimeout(monitor, 20_000)) as ChatActivity
                try {
                    val deadline = SystemClock.elapsedRealtime() + 20_000
                    var ready = false
                    while (!ready && SystemClock.elapsedRealtime() < deadline) {
                        instrumentation.runOnMainSync {
                            val list = next.findViewById<RecyclerView>(R.id.messages)
                            ready = list?.adapter?.itemCount == to.posts.size && list.childCount > 0 &&
                                list.isShown && next.hasWindowFocus() && source.isDestroyed &&
                                next.findViewById<View>(R.id.drawer_hierarchy)?.isShown == false
                        }
                        if (!ready) Thread.sleep(50)
                    }
                    assertTrue("drawer handoff did not finish", ready)
                    instrumentation.waitForIdleSync()
                    instrumentation.runOnMainSync {
                        assertEquals(to.id, next.chatId)
                        verifyRows(to, next.messages)
                        checkEdge(next, to, atEnd = true)
                    }
                } finally {
                    phase("close")
                    instrumentation.runOnMainSync { next.finish() }
                    instrumentation.waitForIdleSync()
                }
            } finally {
                instrumentation.removeMonitor(monitor)
            }
        }
        verifyStored(from)
        verifyStored(to)
    }
}
