package org.teslasoft.assistant.preferences.backup

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.FrameMetrics
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.TextView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.google.gson.Gson
import java.io.File
import java.util.UUID
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.conversation.ConversationMode
import org.teslasoft.assistant.preferences.ApiEndpointPreferences
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.backup.portable.ResponseGroupAttachmentBackup
import org.teslasoft.assistant.preferences.chatsearch.ChatSearchIndexManager
import org.teslasoft.assistant.preferences.chatstore.ChatSources
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority.Authority
import org.teslasoft.assistant.preferences.damaged.DamagedChatOperation
import org.teslasoft.assistant.preferences.documents.LocalDocuments
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.includes.ImageImporter
import org.teslasoft.assistant.preferences.includes.PdfAttachmentStore
import org.teslasoft.assistant.preferences.memory.DatabaseKeys
import org.teslasoft.assistant.ui.activities.ChatActivity

/** Matched offline reopenings. Time the first qualifying draw even if launch() returns later. */
@RunWith(AndroidJUnit4::class)
class ChatOpeningInstrumentedTest {
    private lateinit var app: Context
    private val storage = ChatPreferences.getChatPreferences()
    private val runner get() = StorageRehearsal.runner
    private val endpoint = UUID.randomUUID().toString()

    private class Sample(val count: Int, val width: Int, val mixed: Boolean = false) {
        val id = UUID.randomUUID().toString()
        val last = "Latest $count by $width."
        val label = if (mixed) "mixed" else "${count}x$width"
        val text = "a short sentence. ".repeat(width / 18 + 1).take(width)
    }

    private val owner = UUID.randomUUID().toString()
    private val assets = mutableMapOf<File, ByteArray>()
    private fun asset(name: String) = runner.context.assets.open("response-groups/$name").use { it.readBytes() }

    private fun seed(sample: Sample) {
        Preferences.getPreferences(app, sample.id).setApiEndpointId(endpoint)
        val messages = MutableList(sample.count + 1) { i ->
            hashMapOf<String, Any>("message" to if (i == sample.count) sample.last else sample.text,
                "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        if (sample.mixed) {
            val group = JSONArray(asset("history.json").toString(Charsets.UTF_8))
            for (i in 0..2) {
                @Suppress("UNCHECKED_CAST")
                val row = Gson().fromJson(group.getJSONObject(i).toString(), HashMap::class.java) as HashMap<String, Any>
                messages[i] = row
            }
            for (ref in ResponseGroupAttachmentBackup.attachments(group.getJSONObject(2))) {
                val pdf = ref.store == "pdf"
                val dir = if (pdf) PdfAttachmentStore.chatPdfsDir(app, sample.id)
                    else ImageImporter.chatImagesDir(app, sample.id)
                val bytes = asset(if (pdf) "document.pdf" else "image.png")
                val file = File(dir, ref.fileName)
                file.writeBytes(bytes)
                assets[file] = bytes
            }
            check(assets.size >= 2)
            for (i in 3 until sample.count step 4) {
                messages[i]["message"] = "**Answer** 🌙\n\n1. One\n2. Two\n\n~~~kotlin\nval n = $i\n~~~"
            }
        }
        save(sample, messages)
    }

    private fun save(sample: Sample, rows: List<HashMap<String, Any>>) {
        assertEquals(ChatStorageHealth.WriteOutcome.OK, storage.saveChatHistory(app, sample.id, rows, synchronous = true))
    }

    private fun read(sample: Sample) = storage.getChatByIdResult(app, sample.id,
        DamagedChatOperation.OPENING_A_CHAT).also { assertEquals(ChatStorageHealth.ReadState.OK, it.state) }.messages

    private fun visit(sample: Sample, authority: Authority, round: Int, skipEmpty: Boolean = false) {
        val label = "${authority.name}_${if (skipEmpty) "probe" else sample.label}_$round"
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", sample.id).putExtra("name", sample.label)
        val ready = CountDownLatch(1)
        var start = 0L
        var latest = -1L
        var editable = -1L
        var created = -1L
        var committed = -1L
        var responsive = -1L
        val inputDone = CountDownLatch(1)
        val peakDelay = AtomicLong()
        var skipped = 0
        var emptyFrames = 0
        val frames = mutableListOf<String>()
        val observer = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.CREATED && activity is ChatActivity &&
                activity.intent.getStringExtra("chatId") == sample.id) {
                created = SystemClock.elapsedRealtime() - start
                val decor = activity.window.decorView
                if (skipEmpty) decor.viewTreeObserver.addOnPreDrawListener(object : android.view.ViewTreeObserver.OnPreDrawListener {
                    override fun onPreDraw(): Boolean {
                        decor.viewTreeObserver.removeOnPreDrawListener(this)
                        val content = decor.findViewById<android.view.ViewGroup>(android.R.id.content)
                        if (content?.childCount != 0) return true
                        skipped++
                        return false
                    }
                })
                activity.window.addOnFrameMetricsAvailableListener({ _, frame, _ ->
                    if (frames.size < 6) {
                        frames.add(listOf(FrameMetrics.TOTAL_DURATION, FrameMetrics.LAYOUT_MEASURE_DURATION,
                            FrameMetrics.DRAW_DURATION, FrameMetrics.SYNC_DURATION, FrameMetrics.COMMAND_ISSUE_DURATION,
                            FrameMetrics.SWAP_BUFFERS_DURATION).joinToString(",") { (frame.getMetric(it)/1000000).toString() })
                    }
                }, Handler(Looper.getMainLooper()))
                activity.window.decorView.viewTreeObserver.addOnDrawListener {
                    if (ready.count == 0L) return@addOnDrawListener
                    val now = SystemClock.elapsedRealtime() - start
                    val input = activity.findViewById<EditText>(R.id.message_input)
                    if (input == null) emptyFrames++
                    val canEdit = input != null && input.isEnabled && input.isFocusable && input.keyListener != null &&
                        input.isShown && input.getLocalVisibleRect(Rect())
                    if (canEdit && editable < 0) editable = now
                    val list = activity.findViewById<RecyclerView>(R.id.messages) ?: return@addOnDrawListener
                    if (list.adapter?.itemCount != sample.count + 1) return@addOnDrawListener
                    val body = list.findViewHolderForAdapterPosition(sample.count)?.itemView
                        ?.findViewById<TextView>(R.id.message) ?: return@addOnDrawListener
                    if (body.isShown && body.getLocalVisibleRect(Rect()) && body.text.toString().contains(sample.last)) {
                        if (latest < 0) latest = now
                        if (canEdit && !activity.isChatDrawerVisible()) {
                            ready.countDown()
                            // Exercise the editor path as soon as it draws, independently
                            // of ActivityScenario's idle wait. No software keyboard startup.
                            input.post {
                                val original = input.text.toString()
                                input.setSelection(original.length)
                                val connection = checkNotNull(input.onCreateInputConnection(EditorInfo()))
                                check(connection.commitText("x", 1))
                                check(input.text.toString() == original + "x")
                                committed = SystemClock.elapsedRealtime() - start
                                input.text.delete(original.length, original.length + 1)
                                connection.closeConnection()
                                input.postOnAnimation {
                                    responsive = SystemClock.elapsedRealtime() - start
                                    inputDone.countDown()
                                }
                            }
                        }
                    }
                }
            }
        }
        val lifecycle = ActivityLifecycleMonitorRegistry.getInstance()
        runner.runOnMainSync { lifecycle.addLifecycleCallback(observer) }
        try {
            Runtime.getRuntime().gc()
            StorageRehearsal.measure("visit_$label") {
                val main = Handler(Looper.getMainLooper())
                val gc = Debug.getRuntimeStat("art.gc.blocking-gc-time")?.toLongOrNull() ?: 0L
                val running = AtomicBoolean(true)
                val outstanding = AtomicBoolean()
                val sampler = thread(name = "opening-queue") {
                    while (running.get()) {
                        if (outstanding.compareAndSet(false, true)) {
                            val sent = SystemClock.elapsedRealtime()
                            main.post {
                                if (running.get()) peakDelay.set(maxOf(peakDelay.get(), SystemClock.elapsedRealtime() - sent))
                                outstanding.set(false)
                            }
                        }
                        Thread.sleep(20)
                    }
                }
                try {
                    start = SystemClock.elapsedRealtime()
                    ActivityScenario.launch<ChatActivity>(intent).use { scene ->
                        assertTrue("$label latest=$latest editable=$editable", ready.await(45, TimeUnit.SECONDS))
                        assertTrue(label, inputDone.await(45, TimeUnit.SECONDS))
                        running.set(false)
                        val blocked = (Debug.getRuntimeStat("art.gc.blocking-gc-time")?.toLongOrNull() ?: gc) - gc
                        var edited = 0L
                        scene.onActivity { activity ->
                            StorageRehearsal.report("frames_$label " + frames.joinToString(" "))
                            val composer = activity.findViewById<EditText>(R.id.message_input)
                            val length = composer.length()
                            composer.text.append("x")
                            check(composer.length() == length + 1)
                            edited = SystemClock.elapsedRealtime() - start
                            composer.text.delete(length, length + 1)
                            assertEquals(sample.count + 1, activity.messages.size)
                        StorageRehearsal.report("phases_$label " + activity.openingTimes.entries.joinToString(" ") { "${it.key}=${it.value - start}" })
                            assertNull(activity.supportFragmentManager.findFragmentByTag("embedded-playground-${sample.id}"))
                        }
                        StorageRehearsal.report("open_$label latest=$latest editable=$editable edited=$edited " +
                            "skipped=$skipped emptyFrames=$emptyFrames created=$created committed=$committed responsive=$responsive queue=${peakDelay.get()} blockingGc=$blocked")
                        val settleStart = SystemClock.elapsedRealtime()
                        val cpu = android.os.Process.getElapsedCpuTime()
                        SystemClock.sleep(250)
                        runner.waitForIdleSync()
                        StorageRehearsal.report("settle_$label ms=${SystemClock.elapsedRealtime() - settleStart} cpu=${android.os.Process.getElapsedCpuTime() - cpu}")
                        if (round in 0..2) {
                            val jump = SystemClock.elapsedRealtime()
                            scene.onActivity {
                                val list = it.findViewById<RecyclerView>(R.id.messages)
                                (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(0, 0)
                            }
                            runner.waitForIdleSync()
                            scene.onActivity {
                                val list = it.findViewById<RecyclerView>(R.id.messages)
                                assertTrue(list.findViewHolderForAdapterPosition(0)?.itemView?.getLocalVisibleRect(Rect()) == true)
                            }
                            StorageRehearsal.report("jump_$label ms=${SystemClock.elapsedRealtime() - jump}")
                        }
                    }
                } finally {
                    running.set(false)
                    sampler.join()
                }
            }
        } finally {
            runner.runOnMainSync { lifecycle.removeLifecycleCallback(observer) }
        }
    }

    private fun switchFromDrawer(from: Sample, to: Sample, authority: Authority, round: Int) {
        val device = UiDevice.getInstance(runner)
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", from.id).putExtra("name", from.label)
        ActivityScenario.launch<ChatActivity>(intent).use { scene ->
            val deadline = SystemClock.elapsedRealtime() + 30_000
            var shown = false
            while (!shown && SystemClock.elapsedRealtime() < deadline) {
                scene.onActivity {
                    val list = it.findViewById<RecyclerView>(R.id.messages)
                    shown = list?.adapter?.itemCount == from.count + 1 && list.childCount > 0
                }
                if (!shown) Thread.sleep(25)
            }
            check(shown)
            lateinit var source: ChatActivity
            scene.onActivity {
                source = it
                check(it.findViewById<View>(R.id.btn_back).performClick())
            }
            val target = checkNotNull(device.wait(Until.findObject(By.text(to.label)), 30_000))
            val monitor = runner.addMonitor(ChatActivity::class.java.name, null, false)
            try {
                val started = SystemClock.elapsedRealtime()
                target.click()
                val next = checkNotNull(runner.waitForMonitorWithTimeout(monitor, 30_000)) as ChatActivity
                try {
                    var committed = -1L
                    while (committed < 0 && SystemClock.elapsedRealtime() - started < 30_000) {
                        runner.runOnMainSync {
                            if (!source.isDestroyed || !next.hasWindowFocus() || next.isChatDrawerVisible()) return@runOnMainSync
                            val list = next.findViewById<RecyclerView>(R.id.messages) ?: return@runOnMainSync
                            val body = list.findViewHolderForAdapterPosition(to.count)?.itemView
                                ?.findViewById<TextView>(R.id.message) ?: return@runOnMainSync
                            if (!body.isShown || !body.getLocalVisibleRect(Rect()) || !body.text.contains(to.last)) return@runOnMainSync
                            check(next.chatId == to.id)
                            val editor = next.findViewById<EditText>(R.id.message_input)
                            check(editor.isEnabled && editor.isShown && editor.text.isEmpty())
                            val connection = checkNotNull(editor.onCreateInputConnection(EditorInfo()))
                            check(connection.commitText("x", 1) && editor.text.toString() == "x")
                            committed = SystemClock.elapsedRealtime() - started
                            editor.text.clear()
                            connection.closeConnection()
                        }
                        if (committed < 0) Thread.sleep(16)
                    }
                    check(committed >= 0)
                    StorageRehearsal.report("switch_${authority.name}_${to.label}_$round ms=$committed")
                } finally {
                    runner.runOnMainSync { next.finish() }
                    runner.waitForIdleSync()
                }
            } finally { runner.removeMonitor(monitor) }
        }
    }

    private fun verifyPlayground(sample: Sample) {
        val settings = SecurePrefs.get(app, "settings.${sample.id}")
        check(settings.edit().putString(ConversationMode.MODE_KEY, ConversationMode.PLAYGROUND.storedValue).commit())
        try {
            val intent = Intent(app, ChatActivity::class.java)
                .putExtra("chatId", sample.id).putExtra("name", sample.label)
            ActivityScenario.launch<ChatActivity>(intent).use { scene ->
                val device = UiDevice.getInstance(runner)
                check(device.wait(Until.hasObject(By.res(app.packageName, "editTextIn")), 30_000))
                scene.onActivity {
                    check(it.findViewById<View>(R.id.playground_panel).isShown)
                    check(!it.findViewById<View>(R.id.messages).isShown)
                }
            }
        } finally { check(settings.edit().remove(ConversationMode.MODE_KEY).commit()) }
    }

    /** An export can delay a save, but the export must never mix versions. */
    private fun verifyExportDuringWrite(sample: Sample) {
        ChatSearchIndexManager.get(app).awaitIdleForTest()
        val before = read(sample)
        val after = before.map { HashMap(it) }
        after.first()["message"] = "Changed first"
        after.last()["message"] = "Changed last"
        val writing = CountDownLatch(1)
        val saveTask = java.util.concurrent.FutureTask<Unit> {
            writing.countDown()
            save(sample, after)
        }
        val captured = StorageRehearsal.measure("exportWithWriter") {
            ChatSources.export(app) { source ->
                val payloads = arrayListOf<String>()
                val state = source.readHistory(sample.id, DamagedChatOperation.OPENING_A_CHAT) { row ->
                    payloads.add(row.payloadJson)
                    if (payloads.size == 1) {
                        Thread(saveTask, "synthetic-save").start()
                        check(writing.await(5, TimeUnit.SECONDS))
                    }
                    true
                }
                check(state == ChatStorageHealth.ReadState.OK)
                payloads
            }
        }
        saveTask.get(30, TimeUnit.SECONDS)
        val parser = Gson()
        assertEquals(before, checkNotNull(captured).map { parser.fromJson(it, HashMap::class.java) })
        assertEquals(after, read(sample))
        save(sample, before)
        assertEquals(before, read(sample))
    }

    private fun verifyReopen(sample: Sample) {
        val expected = read(sample)
        val key = checkNotNull(DatabaseKeys.readExisting(app, DatabaseKeys.KEY_CHATS))
        try {
            for (missing in listOf(true, false)) {
                val retained = ChatSources.withInstalled(app) { it.readableDatabase }
                try {
                    if (missing) check(DatabaseKeys.clearExisting(app, DatabaseKeys.KEY_CHATS))
                    else check(DatabaseKeys.replaceExisting(app, DatabaseKeys.KEY_CHATS,
                        key.copyOf().also { it[0] = (it[0].toInt() xor 1).toByte() }))
                    val result = storage.getChatByIdResult(app, sample.id, DamagedChatOperation.OPENING_A_CHAT)
                    check(result.state == ChatStorageHealth.ReadState.FAILED && result.messages.isEmpty())
                    check(!retained.isOpen)
                } finally { check(DatabaseKeys.replaceExisting(app, DatabaseKeys.KEY_CHATS, key)) }
                assertEquals(expected, read(sample))
            }
        } finally { key.fill(0) }
        ChatSources.invalidateInstalled()
        ChatStorageAuthority.forgetCachedForTest()
        assertEquals(expected, read(sample))
    }

    private fun select(authority: Authority) {
        runner.waitForIdleSync()
        ChatSearchIndexManager.get(app).awaitIdleForTest()
        check(ChatStorageAuthority.setForTest(app, authority))
    }

    @Test fun compareMatchedReopensAndOfflineWrites() {
        app = StorageRehearsal.fresh()
        val warmup = Sample(4, 80)
        val cases = listOf(Sample(40, 200), Sample(400, 200), Sample(400, 2000), Sample(4000, 200), Sample(400, 200, true), Sample(10000, 200))
        val both = listOf(Authority.LEGACY, Authority.DATABASE)
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
                ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
            val rows = JSONArray()
            for (sample in cases + warmup) {
                rows.put(JSONObject().put("name", sample.label).put("id", sample.id).apply {
                    if (sample.mixed) put(LocalDocuments.OWNER, owner)
                })
            }
            check(SecurePrefs.get(app, "chat_list").edit().putString("data", rows.toString())
                .putString(LocalDocuments.stagedKey(owner),
                    """[{"id":"${UUID.randomUUID()}","title":"Draft","access":"DETACHED","versions":[{"revision":1,"time":10,"author":"USER","text":"first"}]}]""").commit())
            (cases + warmup).forEach(::seed)
            ChatSearchIndexManager.get(app).awaitIdleForTest()
            val mixedCase = cases.single { it.mixed }
            check(LocalDocuments.withChat(app, mixedCase.id) { db, key -> db.list(key).size } == 1)
            StorageRehearsal.measure("migration") { ChatMigration(app).run() }
            select(Authority.DATABASE)
            ChatSources.invalidateInstalled()
            StorageRehearsal.measure("first_connection") { ChatSources.withInstalled(app) { checkNotNull(it.storeId()) } }
            ChatSources.withInstalled(app) { db ->
                for (sql in listOf("SELECT row_id, payload_json FROM messages WHERE chat_id = ? ORDER BY seq",
                    "SELECT * FROM messages WHERE chat_id = ? AND seq < 400 ORDER BY seq DESC LIMIT 32")) {
                    db.readableDatabase.rawQuery("EXPLAIN QUERY PLAN $sql", arrayOf(mixedCase.id)).use { c ->
                        while (c.moveToNext()) StorageRehearsal.report("plan=${c.getString(3)}")
                    }
                }
            }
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
                    assertEquals("wal", it.getString(0).lowercase())
                }
            }
            repeat(12) { round ->
                val order = when {
                    round >= 6 -> listOf(cases[1])
                    round % 2 == 0 -> cases
                    else -> cases.reversed()
                }
                order.forEach { sample ->
                    val pair = if ((round + cases.indexOf(sample)) % 2 == 0) both else both.reversed()
                    for (store in pair) {
                        select(store)
                        val paired = sample === cases[1]
                        val first = (round / 2 + store.ordinal) % 2 == 0
                        if (paired && first) visit(sample, store, round, true)
                        visit(sample, store, round)
                        if (paired && !first) visit(sample, store, round, true)
                        if (store == Authority.DATABASE) {
                            assertSame("Repeated opening replaced the keyed helper",
                                installed, ChatSources.withInstalled(app) { it })
                        }
                    }
                }
            }
            assets.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
            // Compare the direct screen cursor against the streaming reader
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
                val streamed = buildList {
                    store.forEachMessageRef(sample.id) { add(it.payloadJson()); true }
                }
                val direct = buildList { store.visitPayloads(sample.id) { add(it.readText()) } }
                assertEquals(streamed, direct)
            }
            save(sample, mixed.dropLast(2))
            // Time storage separately, after the matched UI measurements. Exercise the
            // persistence part of sending and editing, without contacting a provider.
            repeat(4) { round ->
                for (sample in if (round % 2 == 0) cases else cases.reversed()) {
                    for (store in if ((round + cases.indexOf(sample)) % 2 == 0) both else both.reversed()) {
                        select(store)
                        val label = "${store.name}_${sample.label}_$round"
                        val history = StorageRehearsal.measure("read_$label") { read(sample) }
                        // Isolate opening SQLCipher from reconstructing rows. Borrow the
                        // existing handle only inside this synchronous diagnostic read.
                        if (store == Authority.DATABASE) {
                            ChatSources.withInstalled(app) { db ->
                                checkNotNull(db.storeId())
                                val opened = StorageRehearsal.measure("already_open_$label") { read(sample) }
                                check(history == opened)
                                val newest = StorageRehearsal.measure("newest32_$label") { db.readBefore(sample.id, null, 32) }
                                val older = StorageRehearsal.measure("older32_$label") { db.readBefore(sample.id, newest.first().seq, 32) }
                                val parser = Gson()
                                assertEquals(history.takeLast(64), (older + newest).map { parser.fromJson(it.payloadJson, HashMap::class.java) })
                                var rowsRead = 0
                                StorageRehearsal.measure("cursor_$label") { db.visitPayloads(sample.id) { rowsRead++ } }
                                check(rowsRead == history.size)
                            }
                        }
                        assertEquals(sample.count + 1, history.size)
                        assertEquals(sample.last, history.last()["message"])
                        fun firstRow() = ChatSources.withInstalled(app) { db ->
                            db.readableDatabase.rawQuery("SELECT row_id FROM messages WHERE chat_id = ? ORDER BY seq LIMIT 1",
                                arrayOf(sample.id)).use { check(it.moveToFirst()); it.getLong(0) }
                        }
                        val original = if (store == Authority.DATABASE) firstRow() else null
                        val before = history.toList()
                        history.add(hashMapOf<String, Any>("message" to "Offline", "isBot" to false,
                            MessageIdentity.KEY to UUID.randomUUID().toString()))
                        ChatSearchIndexManager.get(app).awaitIdleForTest()
                        StorageRehearsal.measure("append_$label") { save(sample, history) }
                        assertEquals("Offline", read(sample).last()["message"])
                        history.last()["message"] = "Edited"
                        ChatSearchIndexManager.get(app).awaitIdleForTest()
                        StorageRehearsal.measure("edit_$label") { save(sample, history) }
                        assertEquals("Edited", read(sample).last()["message"])
                        if (original != null) check(original == firstRow()) { "Unchanged message was rewritten: $label" }
                        val changed = read(sample)
                        changed[changed.size / 2]["message"] = "Edited middle"
                        ChatSearchIndexManager.get(app).awaitIdleForTest()
                        StorageRehearsal.measure("middle_$label") { save(sample, changed) }
                        assertEquals(changed, read(sample))
                        save(sample, before)
                        assertEquals(before, read(sample))
                    }
                }
            }
            repeat(4) { round ->
                for (store in if (round % 2 == 0) both else both.reversed()) {
                    select(store)
                    switchFromDrawer(cases[0], cases[1], store, round)
                }
            }
            select(Authority.LEGACY)
            verifyPlayground(warmup)
            select(Authority.DATABASE)
            verifyExportDuringWrite(cases.first())
            verifyReopen(cases.first())
            assets.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        } finally {
            ChatSources.invalidateInstalled()
            ChatStorageAuthority.clearForTest(app)
        }
    }
}
