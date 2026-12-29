package org.teslasoft.assistant.preferences.backup

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.SystemClock
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority.Authority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.ui.activities.ChatActivity

/** Matched offline reopenings. Time the first qualifying draw even if launch() returns later. */
@RunWith(AndroidJUnit4::class)
class ChatOpeningInstrumentedTest {
    private lateinit var app: Context
    private val storage = ChatPreferences.getChatPreferences()
    private val runner get() = StorageRehearsal.runner
    private val endpoint = UUID.randomUUID().toString()

    private class Sample(val count: Int, val width: Int) {
        val id = UUID.randomUUID().toString()
        val last = "Latest $count by $width."
        val label = "${count}x$width"
        val text = "a short sentence. ".repeat(width / 18 + 1).take(width)
    }

    private fun seed(sample: Sample) {
        Preferences.getPreferences(app, sample.id).setApiEndpointId(endpoint)
        val messages = List(sample.count + 1) { i ->
            hashMapOf<String, Any>("message" to if (i == sample.count) sample.last else sample.text,
                "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        save(sample, messages)
    }

    private fun save(sample: Sample, rows: List<HashMap<String, Any>>) {
        assertEquals(ChatStorageHealth.WriteOutcome.OK, storage.saveChatHistory(app, sample.id, rows, synchronous = true))
    }

    private fun read(sample: Sample) = storage.getChatByIdResult(app, sample.id,
        DamagedChatOperation.OPENING_A_CHAT).also { assertEquals(ChatStorageHealth.ReadState.OK, it.state) }.messages

    private fun visit(sample: Sample, authority: Authority, round: Int) {
        val label = "${authority.name}_${sample.label}_$round"
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", sample.id).putExtra("name", sample.label)
        val ready = CountDownLatch(1)
        var start = 0L
        var created = -1L
        val calls = AtomicLong()
        val reopened = AtomicLong()
        val waited = AtomicLong()
        val held = AtomicLong()
        val sites = ConcurrentHashMap<String, AtomicLong>()
        var latest = -1L
        var editable = -1L
        val observer = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.CREATED && activity is ChatActivity &&
                activity.intent.getStringExtra("chatId") == sample.id) {
                created = SystemClock.elapsedRealtime() - start
                activity.window.decorView.viewTreeObserver.addOnDrawListener {
                    if (ready.count == 0L) return@addOnDrawListener
                    val now = SystemClock.elapsedRealtime() - start
                    val input = activity.findViewById<EditText>(R.id.message_input)
                    val canEdit = input != null && input.isEnabled && input.isFocusable && input.keyListener != null &&
                        input.isShown && input.getLocalVisibleRect(Rect())
                    if (canEdit && editable < 0) editable = now
                    val list = activity.findViewById<RecyclerView>(R.id.messages) ?: return@addOnDrawListener
                    if (list.adapter?.itemCount != sample.count + 1) return@addOnDrawListener
                    val body = list.findViewHolderForAdapterPosition(sample.count)?.itemView
                        ?.findViewById<TextView>(R.id.message) ?: return@addOnDrawListener
                    if (body.isShown && body.getLocalVisibleRect(Rect()) && body.text.toString().contains(sample.last)) {
                        if (latest < 0) latest = now
                        if (canEdit) ready.countDown()
                    }
                }
            }
        }
        val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
        runner.runOnMainSync { lifecycle.addLifecycleCallback(observer) }
        try {
            Runtime.getRuntime().gc()
            StorageRehearsal.measure("visit_$label") {
                ChatSources.visitTiming = { wait, elapsed, opened ->
                    calls.incrementAndGet()
                    waited.addAndGet(wait)
                    held.addAndGet(elapsed)
                    val site = Thread.currentThread().stackTrace.asSequence()
                        .filter { it.className.startsWith("org.teslasoft.assistant.") &&
                            !it.className.contains("ChatOpeningInstrumentedTest") &&
                            !it.className.contains("ChatSources") }
                        .take(4).joinToString(">") { it.className.substringAfterLast('.') + "." + it.methodName }
                    sites.computeIfAbsent(site) { AtomicLong() }.addAndGet(elapsed)
                    if (opened) reopened.incrementAndGet()
                }
                start = SystemClock.elapsedRealtime()
                ActivityScenario.launch<ChatActivity>(intent).use { scene ->
                    assertTrue("$label latest=$latest editable=$editable", ready.await(45, TimeUnit.SECONDS))
                    ChatSources.visitTiming = null
                    StorageRehearsal.report("opening_trace_$label created=$created calls=${calls.get()} " +
                        "opens=${reopened.get()} waitedMs=${waited.get() / 1000000} heldMs=${held.get() / 1000000}")
                    for ((site, elapsed) in sites.entries.sortedByDescending { it.value.get() }.take(5)) {
                        StorageRehearsal.report("opening_site_$label ms=${elapsed.get() / 1000000} $site")
                    }
                    var edited = 0L
                    scene.onActivity { activity ->
                        val composer = activity.findViewById<EditText>(R.id.message_input)
                        val length = composer.length()
                        composer.text.append("x")
                        check(composer.length() == length + 1)
                        edited = SystemClock.elapsedRealtime() - start
                        composer.text.delete(length, length + 1)
                        assertEquals(sample.count + 1, activity.messages.size)
                    }
                    StorageRehearsal.report("open_$label latest=$latest editable=$editable edited=$edited")
                    if (round == 0) {
                        scene.onActivity {
                            val list = it.findViewById<RecyclerView>(R.id.messages)
                            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(0, 0)
                        }
                        runner.waitForIdleSync()
                        scene.onActivity {
                            val list = it.findViewById<RecyclerView>(R.id.messages)
                            assertTrue(list.findViewHolderForAdapterPosition(0)?.itemView?.getLocalVisibleRect(Rect()) == true)
                        }
                    }
                }
            }
        } finally {
            ChatSources.visitTiming = null
            runner.runOnMainSync { lifecycle.removeLifecycleCallback(observer) }
        }
    }

    private fun select(authority: Authority) {
        runner.waitForIdleSync()
        ChatSearchIndexManager.get(app).awaitIdleForTest()
        check(ChatStorageAuthority.setForTest(app, authority))
    }

    @Test fun compareMatchedReopensAndOfflineWrites() {
        app = StorageRehearsal.fresh()
        val warmup = Sample(4, 80)
        val cases = listOf(Sample(40, 200), Sample(400, 200), Sample(400, 2000), Sample(4000, 200))
        val both = listOf(Authority.LEGACY, Authority.DATABASE)
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
                ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
            val rows = JSONArray()
            for (sample in cases + warmup) {
                rows.put(JSONObject().put("name", sample.label).put("id", sample.id))
            }
            check(SecurePrefs.get(app, "chat_list").edit().putString("data", rows.toString()).commit())
            (cases + warmup).forEach(::seed)
            ChatSearchIndexManager.get(app).awaitIdleForTest()
            ChatMigration(app).run()
            for (store in both) {
                select(store)
                visit(warmup, store, -1)
            }
            // Warm database and preferences in the same process. The database
            // helper must survive independent calls and consecutive visits.
            val installed = ChatSources.withInstalled(app) { it }
            assertSame(installed, ChatSources.withInstalled(app) { it })
            ChatSources.withInstalled(app) { store ->
                store.readableDatabase.rawQuery("PRAGMA journal_mode", null).use {
                    assertTrue(it.moveToFirst())
                    assertNotEquals("wal", it.getString(0).lowercase())
                }
            }
            repeat(6) { round ->
                val order = if (round % 2 == 0) cases else cases.reversed()
                order.forEachIndexed { index, sample ->
                    val pair = if ((round / 2 + index) % 2 == 0) both else both.reversed()
                    for (store in pair) {
                        select(store)
                        visit(sample, store, round)
                        if (store == Authority.DATABASE) {
                            assertSame("Repeated opening replaced the keyed helper",
                                installed, ChatSources.withInstalled(app) { it })
                        }
                    }
                }
            }
            // Compare the page-prefetch reader against the streaming reader
            // with short, long and split payloads before touching storage.
            select(Authority.DATABASE)
            val sample = cases.first()
            val mixed = read(sample)
            mixed.add(hashMapOf<String, Any>("message" to "🌙".repeat(3000),
                "isBot" to false, MessageIdentity.KEY to UUID.randomUUID().toString()))
            mixed.add(hashMapOf<String, Any>("message" to "a".repeat(140000),
                "isBot" to false, MessageIdentity.KEY to UUID.randomUUID().toString()))
            save(sample, mixed)
            ChatSources.withInstalled(app) { store ->
                fun payloads(prefetch: Boolean) = buildList {
                    store.forEachMessageRef(sample.id, prefetchShortPayloads = prefetch) {
                        add(it.payloadJson())
                        true
                    }
                }
                assertEquals(payloads(false), payloads(true))
            }
            save(sample, mixed.dropLast(2))
            // Time storage separately, after the matched UI measurements. Exercise the
            // persistence part of sending and editing, without contacting a provider.
            for (store in both) {
                select(store)
                for (sample in cases) {
                    val label = "${store.name}_${sample.label}"
                    ChatSearchIndexManager.get(app).awaitIdleForTest()
                    val history = StorageRehearsal.measure("read_$label") { read(sample) }
                    // Isolate opening SQLCipher from reconstructing rows. Borrow the
                    // existing handle only inside this synchronous diagnostic read.
                    if (store == Authority.DATABASE) {
                        ChatSources.withInstalled(app) { db ->
                            checkNotNull(db.storeId())
                            val opened = StorageRehearsal.measure("already_open_$label") { read(sample) }
                            check(history == opened)
                        }
                    }
                    assertEquals(sample.count + 1, history.size)
                    assertEquals(sample.last, history.last()["message"])
                    history.add(hashMapOf<String, Any>("message" to "Offline", "isBot" to false,
                        MessageIdentity.KEY to UUID.randomUUID().toString()))
                    StorageRehearsal.measure("append_$label") { save(sample, history) }
                    assertEquals("Offline", read(sample).last()["message"])
                    history.last()["message"] = "Edited"
                    StorageRehearsal.measure("edit_$label") { save(sample, history) }
                    assertEquals("Edited", read(sample).last()["message"])
                }
            }
        } finally {
            ChatSources.invalidateInstalled()
            ChatStorageAuthority.clearForTest(app)
        }
    }
}
