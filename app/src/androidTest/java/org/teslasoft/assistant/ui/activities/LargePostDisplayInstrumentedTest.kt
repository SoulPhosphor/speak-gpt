package org.teslasoft.assistant.ui.activities

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Bundle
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
import org.teslasoft.assistant.preferences.SecurePrefs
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
    private val chats = mutableListOf<String>()

    private data class Post(val text: String, val bot: Boolean, val id: String = UUID.randomUUID().toString())
    private data class Chat(val id: String, val posts: List<Post>)

    @After fun cleanUp() {
        for (id in chats) {
            SecurePrefs.get(app, "chat_$id").edit().clear().commit()
            SecurePrefs.get(app, "settings.$id").edit().clear().commit()
        }
        ApiEndpointPreferences.getApiEndpointPreferences(app).deleteApiEndpoint(app, endpoint)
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
        visit(control, "control")
        visit(single, "single")
        visit(many, "many")
        visit(reply, "reply")
        visit(single, "single_reopen")
        visit(many, "many_reopen")
        visit(reply, "reply_reopen")
        listOf(control, single, many, reply).forEach(::verifyStored)
    }

    private fun usedHeap() = Runtime.getRuntime().run { totalMemory() - freeMemory() }

    private fun visit(chat: Chat, label: String) {
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        // Sample off the UI thread, including while layout blocks it. These are
        // process observations, not performance thresholds or a leak assertion.
        Runtime.getRuntime().gc()
        val baseline = usedHeap()
        val peak = AtomicLong(baseline)
        val sampler = Executors.newSingleThreadScheduledExecutor()
        sampler.scheduleAtFixedRate({ peak.set(maxOf(peak.get(), usedHeap())) }, 0, 20, TimeUnit.MILLISECONDS)
        val start = SystemClock.elapsedRealtime()
        val ready: Long
        val scrolled: Long
        try {
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                awaitTranscript(scenario, chat)
                ready = SystemClock.elapsedRealtime()
                scenario.onActivity { verifyRows(chat, it.messages) }
                scrollAndCheck(scenario, chat, atEnd = false)
                scrollAndCheck(scenario, chat, atEnd = true)
                scrolled = SystemClock.elapsedRealtime()
            }
        } finally {
            sampler.shutdownNow()
        }
        instrumentation.waitForIdleSync()
        Runtime.getRuntime().gc()
        instrumentation.sendStatus(0, Bundle().apply {
            putString("display_$label", "readyMs=${ready - start} scrollAndCheckMs=${scrolled - ready} " +
                "peakDeltaBytes=${peak.get() - baseline} afterCloseDeltaBytes=${usedHeap() - baseline}")
        })
        verifyStored(chat)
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
            list.scrollBy(0, if (atEnd) Int.MAX_VALUE / 4 else -Int.MAX_VALUE / 4)
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val index = if (atEnd) chat.posts.lastIndex else 0
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            val body = row.findViewById<TextView>(R.id.message)
            // Portrait wrapping may add bidi isolates around this single paragraph.
            val display = body.text.toString().trim('\u2066', '\u2067', '\u2069')
            assertTrue("display changed in row $index", display == chat.posts[index].text)
            val bounds = Rect()
            assertTrue("message is off screen", body.getLocalVisibleRect(bounds))
            val layout = checkNotNull(body.layout)
            val line = if (atEnd) layout.lineCount - 1 else 0
            val y = body.totalPaddingTop + layout.getLineBaseline(line) - body.scrollY
            assertTrue("line $line at $y outside $bounds", y in bounds.top until bounds.bottom)
            assertEquals(body.text.length, layout.getLineEnd(layout.lineCount - 1))
            assertEquals(0, layout.getEllipsisCount(line))
        }
    }
}
