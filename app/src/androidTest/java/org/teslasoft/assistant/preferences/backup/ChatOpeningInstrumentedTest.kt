package org.teslasoft.assistant.preferences.backup

import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeForm
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.FrameMetrics
import android.os.SystemClock
import android.view.View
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

    private class Sample(val count: Int, val width: Int, val mixed: Boolean = false, val drafts: Boolean = false) {
        val id = UUID.randomUUID().toString()
        val last = "Latest $count by $width."
        val label = if (drafts) "drafts" else if (mixed) "mixed" else "${count}x$width"
        val text = "a short sentence. ".repeat(width / 18 + 1).take(width)
    }

    private val draftOwner = UUID.randomUUID().toString()
    private val owner = UUID.randomUUID().toString()
    private val assets = mutableMapOf<File, ByteArray>()
    private fun asset(name: String) = runner.context.assets.open("response-groups/$name").use { it.readBytes() }

    private val draftAssets = mutableMapOf<File, String>()
    private fun hash(bytes: ByteArray) = MessageDigest.getInstance("SHA-256").digest(bytes)
        .joinToString("") { "%02x".format(it.toInt() and 255) }

    private fun buildFiles(index: Int): Pair<ByteArray, ByteArray> {
        val random = java.util.Random(231L + index)
        val bitmap = Bitmap.createBitmap(1280, 960, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(1280 * 960) { random.nextInt() or 0xff000000.toInt() }
        bitmap.setPixels(pixels, 0, 1280, 0, 0, 1280, 960)
        val image = ByteArrayOutputStream()
        check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, image))
        val pdf = ByteArrayOutputStream()
        val doc = PdfDocument()
        try {
            val paint = android.graphics.Paint().apply { textSize = 11f }
            repeat(12) { pageNo ->
                val page = doc.startPage(PdfDocument.PageInfo.Builder(612,792,pageNo+1).create())
                if (pageNo == 0) page.canvas.drawBitmap(bitmap, null, android.graphics.Rect(10,10,600,460), paint)
                repeat(if (pageNo == 0) 15 else 42) { line ->
                    page.canvas.drawText("Synthetic reference $index / $pageNo / $line. Notes and observations.",
                        30f, (if (pageNo == 0) 480f else 40f) + line*17f, paint)
                }
                doc.finishPage(page)
            }
            doc.writeTo(pdf)
        } finally { doc.close() }
        bitmap.recycle()
        return image.toByteArray() to pdf.toByteArray()
    }

    private fun seedDrafts(sample: Sample, files: List<Pair<ByteArray,ByteArray>>) {
        Preferences.getPreferences(app, sample.id).setApiEndpointId(endpoint)
        val messages = MutableList(sample.count + 1) { i ->
            hashMapOf<String, Any>("message" to if (i == sample.count) sample.last else
                if (i % 4 == 3) "**Answer** 🌙\n\n1. One\n2. Two\n\n~~~kotlin\nval n = $i\n~~~" else sample.text,
                "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        check(sample.drafts)
        for ((index, row) in listOf(0, 34, 66, 98).withIndex()) {
            val (image,pdf) = files[index]
            val ih = hash(image)
            val ph = hash(pdf)
            val picture = ChatInclude("inc-${UUID.randomUUID()}", "Photo$index.jpg", IncludeKind.JPEG,
                IncludeForm.FULL, "", imageFileHash = ih, imageMimeType = "image/jpeg", imageWidth = 1280, imageHeight = 960)
            val file = ChatInclude("inc-${UUID.randomUUID()}", "Paper$index.pdf", IncludeKind.PDF,
                IncludeForm.FULL, "", pdfFileHash = ph, pdfMimeType = "application/pdf", pdfByteSize = pdf.size.toLong(), pdfPageCount = 12)
            val imagePath = checkNotNull(ImageImporter.imageFile(app, sample.id, picture))
            val pdfPath = checkNotNull(PdfAttachmentStore.pdfFile(app, sample.id, file))
            imagePath.writeBytes(image)
            pdfPath.writeBytes(pdf)
            draftAssets[imagePath] = ih
            draftAssets[pdfPath] = ph
            messages[row]["includes"] = ChatInclude.listToJson(listOf(picture,file))
            val artifact = ChatInclude("inc-${UUID.randomUUID()}", "Draft$index.md", IncludeKind.MARKDOWN,
                IncludeForm.ARTIFACT, "", artifactLine = "Previous draft $index with revision notes")
            messages[listOf(2, 32, 64, 96)[index]]["includes"] = ChatInclude.listToJson(listOf(artifact))
            val doc = ChatInclude("inc-${UUID.randomUUID()}", "Report$index.docx", IncludeKind.DOCX,
                IncludeForm.FULL, "Section $index. Synthetic paragraphs for the report. ".repeat(1100).take(40000))
            messages[listOf(4, 36, 68, 94)[index]]["includes"] = ChatInclude.listToJson(listOf(doc))
        }
        save(sample, messages)
    }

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

    private fun visit(sample: Sample, authority: Authority, round: Int, mode: String = "") {
        val label = "$mode${authority.name}_${sample.label}_$round"
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", sample.id).putExtra("name", sample.label)
        val ready = CountDownLatch(1)
        var mainStart = 0L
        var mainCpu = 0L
        var start = 0L
        var latest = -1L
        var editable = -1L
        var created = -1L
        var committed = -1L
        var responsive = -1L
        val inputDone = CountDownLatch(1)
        val frames = mutableListOf<String>()
        val observer = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.PRE_ON_CREATE && activity is ChatActivity) {
                activity.measureSerialLayout = mode == "serial_"
            }
            if (stage == Stage.CREATED && activity is ChatActivity &&
                activity.intent.getStringExtra("chatId") == sample.id) {
                mainStart = android.os.Debug.threadCpuTimeNanos()
                created = SystemClock.elapsedRealtime() - start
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
                                mainCpu = (android.os.Debug.threadCpuTimeNanos() - mainStart) / 1000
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
                start = SystemClock.elapsedRealtime()
                ActivityScenario.launch<ChatActivity>(intent).use { scene ->
                    assertTrue("$label latest=$latest editable=$editable", ready.await(45, TimeUnit.SECONDS))
                    assertTrue(label, inputDone.await(45, TimeUnit.SECONDS))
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
                        if (mode == "serial_" || mode == "overlap_") {
                            check(activity.measuredOverlap == (mode == "overlap_"))
                        }
                        if (sample.drafts || sample.mixed) {
                            check(activity.findViewById<View>(R.id.btn_documents).isShown)
                        }
                        assertNull(activity.supportFragmentManager.findFragmentByTag("embedded-playground-${sample.id}"))
                    }
                    StorageRehearsal.report("open_$label latest=$latest editable=$editable edited=$edited " +
                        "created=$created committed=$committed responsive=$responsive mainUs=$mainCpu")
                    runner.waitForIdleSync()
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

    private fun <T> measured(label: String, work: () -> T): T {
        var cpu = 0L
        val result = StorageRehearsal.measure(label) {
            val start = android.os.Debug.threadCpuTimeNanos()
            work().also { cpu = (android.os.Debug.threadCpuTimeNanos() - start) / 1000 }
        }
        StorageRehearsal.report("cpu_$label us=$cpu")
        return result
    }

    private fun select(authority: Authority) {
        runner.waitForIdleSync()
        ChatSearchIndexManager.get(app).awaitIdleForTest()
        check(ChatStorageAuthority.setForTest(app, authority))
    }

    @Test fun compareSyntheticEngines() {
        check(androidx.test.platform.app.InstrumentationRegistry.getArguments().getString("disposableStorage") == "true")
        org.teslasoft.assistant.preferences.chatstore.ChatEngineComparison(runner.targetContext.applicationContext).run()
    }

    @Test fun compareMatchedReopensAndOfflineWrites() {
        app = StorageRehearsal.fresh()
        val warmup = Sample(4, 80)
        val cases = listOf(Sample(40, 200), Sample(400, 200), Sample(400, 2000), Sample(4000, 200),
            Sample(400, 200, true), Sample(10000, 200), Sample(99, 200, drafts = true))
        val editable = cases.single { it.drafts }
        val both = listOf(Authority.LEGACY, Authority.DATABASE)
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
                ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
            val rows = JSONArray()
            for (sample in cases + warmup) {
                rows.put(JSONObject().put("name", sample.label).put("id", sample.id).apply {
                    if (sample.mixed) put(LocalDocuments.OWNER, owner)
                    if (sample.drafts) put(LocalDocuments.OWNER, draftOwner)
                })
            }
            val drafts = JSONArray()
            repeat(2) { index ->
                val versions = JSONArray()
                for (rev in 3 downTo 1) versions.put(JSONObject().put("revision", rev).put("time", rev * 1000)
                    .put("author","USER").put("text","Draft $index, revision $rev. Synthetic editable text. ".repeat(1600).take(60000)))
                drafts.put(JSONObject().put("id",UUID.randomUUID().toString()).put("title","Draft $index")
                    .put("access","AVAILABLE").put("versions",versions))
            }
            check(SecurePrefs.get(app, "chat_list").edit().putString("data", rows.toString())
                .putString(LocalDocuments.stagedKey(draftOwner), drafts.toString())
                .putString(LocalDocuments.stagedKey(owner),
                    """[{"id":"${UUID.randomUUID()}","title":"Draft","access":"DETACHED","versions":[{"revision":1,"time":10,"author":"USER","text":"first"}]}]""").commit())
            (cases + warmup).filterNot { it.drafts }.forEach(::seed)
            seedDrafts(editable, List(4) { buildFiles(it) })
            fun snapshot() = checkNotNull(LocalDocuments.withChat(app, editable.id) { db, key ->
                check(db.list(key).size == 2)
                db.snapshot(key)
            })
            val originalDrafts = snapshot()
            check(JSONArray(originalDrafts).getJSONObject(0).getJSONArray("versions").length() == 3)
            ChatSearchIndexManager.get(app).awaitIdleForTest()
            val mixedCase = cases.single { it.mixed }
            check(LocalDocuments.withChat(app, mixedCase.id) { db, key -> db.list(key).size } == 1)
            StorageRehearsal.measure("migration") { ChatMigration(app).run() }
            select(Authority.DATABASE)
            ChatSources.invalidateInstalled()
            StorageRehearsal.measure("first_connection") { ChatSources.withInstalled(app) { checkNotNull(it.storeId()) } }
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
            // Keep the chat connection warm. Both stores pay for the first
            // document open. Measure retained headers separately below.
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
                        if (sample.drafts || sample.mixed) LocalDocuments.closeHeader()
                        visit(sample, store, round)
                        if (store == Authority.DATABASE) {
                            assertSame("Repeated opening replaced the keyed helper",
                                installed, ChatSources.withInstalled(app) { it })
                        }
                    }
                }
            }
            select(Authority.DATABASE)
            // Export controls read exactly the same inline payloads. Both take
            // the lock and validate the complete ordered result after timing.
            val exportSample = cases.single { it.count == 4000 }
            val expected = read(exportSample)
            val parser = Gson()
            ChatSources.withInstalled(app) { store ->
                repeat(6) { round ->
                    for (single in if (round % 2 == 0) listOf(true, false) else listOf(false, true)) {
                        val mode = if (single) "ordered" else "lookup"
                        val result = measured("export_${mode}_$round") {
                            val payloads = arrayListOf<String>()
                            if (single) store.visitExport(exportSample.id) { payloads.add(it.payloadJson()) }
                            else {
                                val db = store.readableDatabase
                                db.rawQuery("SELECT row_id,seq,message_id,is_bot FROM messages WHERE chat_id=? ORDER BY seq",
                                    arrayOf(exportSample.id)).use { cursor ->
                                    while (cursor.moveToNext()) {
                                        db.rawQuery("SELECT payload_json FROM messages WHERE row_id=?",
                                            arrayOf(cursor.getLong(0).toString())).use { row ->
                                            check(row.moveToFirst())
                                            payloads.add(row.getString(0))
                                        }
                                    }
                                }
                            }
                            payloads
                        }
                        assertEquals(expected, result.map { parser.fromJson(it, HashMap::class.java) })
                    }
                }
            }
            // Isolate layout scheduling with identical history and helper state.
            repeat(8) { round ->
                for (sample in listOf(cases[1], cases[3])) {
                    val order = listOf("serial_", "overlap_")
                    for (mode in if (round % 2 == 0) order else order.reversed()) {
                        visit(sample, Authority.DATABASE, round, mode)
                    }
                }
            }
            // Alternate helper state on the very same engine, chat and process.
            repeat(8) { round ->
                for (reuse in if (round % 2 == 0) listOf(true, false) else listOf(false, true)) {
                    val mode = if (reuse) "retained" else "rekeyed"
                    // Give both paths identical setup, then release the handle
                    // only for the reopen control. No priming inside visit().
                    check(LocalDocuments.headerForChat(app, editable.id).size == 2)
                    if (!reuse) LocalDocuments.closeHeader()
                    visit(editable, Authority.DATABASE, round, "${mode}_")
                    if (!reuse) LocalDocuments.closeHeader()
                    val summaries = StorageRehearsal.measure("header_${mode}_$round") {
                        LocalDocuments.headerForChat(app, editable.id)
                    }
                    check(summaries.size == 2)
                }
            }
            check(originalDrafts == snapshot())
            val docKey = checkNotNull(DatabaseKeys.readExisting(app, DatabaseKeys.KEY_DOCUMENTS))
            try {
                check(DatabaseKeys.clearExisting(app, DatabaseKeys.KEY_DOCUMENTS))
                check(runCatching { LocalDocuments.headerForChat(app, editable.id) }.isFailure)
            } finally {
                check(DatabaseKeys.replaceExisting(app, DatabaseKeys.KEY_DOCUMENTS, docKey))
                docKey.fill(0)
            }
            check(LocalDocuments.headerForChat(app, editable.id).size == 2)
            check(LocalDocuments.headerForChat(app, cases.first().id).isEmpty())
            check(originalDrafts == snapshot())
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
                        val history = measured("read_$label") { read(sample) }
                        // Nested reads must see the same history as an independent read.
                        if (store == Authority.DATABASE) {
                            ChatSources.withInstalled(app) { db ->
                                checkNotNull(db.storeId())
                                check(history == read(sample))
                                val newest = db.readBefore(sample.id, null, 32)
                                val older = db.readBefore(sample.id, newest.first().seq, 32)
                                val parser = Gson()
                                assertEquals(history.takeLast(64), (older + newest).map { parser.fromJson(it.payloadJson, HashMap::class.java) })
                                var rowsRead = 0
                                db.visitPayloads(sample.id) { rowsRead++ }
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
                        measured("append_$label") { save(sample, history) }
                        assertEquals("Offline", read(sample).last()["message"])
                        history.last()["message"] = "Edited"
                        ChatSearchIndexManager.get(app).awaitIdleForTest()
                        measured("edit_$label") { save(sample, history) }
                        assertEquals("Edited", read(sample).last()["message"])
                        if (original != null) check(original == firstRow()) { "Unchanged message was rewritten: $label" }
                        val changed = read(sample)
                        changed[changed.size / 2]["message"] = "Edited middle"
                        ChatSearchIndexManager.get(app).awaitIdleForTest()
                        measured("middle_$label") { save(sample, changed) }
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
            verifyExportDuringWrite(app, cases.first().id, cases.first().label)
            verifyExportDuringWrite(app, exportSample.id, exportSample.label)
            verifyReopen(cases.first())
            check(originalDrafts == snapshot())
            check(draftAssets.size == 8)
            draftAssets.forEach { (file, digest) -> check(hash(file.readBytes()) == digest) }
            assets.forEach { (file, bytes) -> assertArrayEquals(bytes, file.readBytes()) }
        } finally {
            ChatSources.invalidateInstalled()
            LocalDocuments.closeHeader()
            ChatStorageAuthority.clearForTest(app)
        }
    }
}

/** Shared by the regular recovery suite and the full opening benchmark. */
internal fun verifyExportDuringWrite(app: Context, chatId: String, label: String) {
    val storage = ChatPreferences.getChatPreferences()
    fun read() = storage.getChatByIdResult(app, chatId, DamagedChatOperation.OPENING_A_CHAT)
        .also { assertEquals(ChatStorageHealth.ReadState.OK, it.state) }.messages
    fun save(rows: List<HashMap<String, Any>>) {
        assertEquals(ChatStorageHealth.WriteOutcome.OK,
            storage.saveChatHistory(app, chatId, rows, synchronous = true))
    }

    ChatSearchIndexManager.get(app).awaitIdleForTest()
    val before = read()
    check(before.size >= 2)
    val after = before.map { HashMap(it) }
    after.first()["message"] = "Changed first"
    after.last()["message"] = "Changed last"
    val task = java.util.concurrent.FutureTask<Long> {
        val started = SystemClock.elapsedRealtimeNanos()
        save(after)
        (SystemClock.elapsedRealtimeNanos() - started) / 1000
    }
    val writer = Thread(task, "synthetic-save")
    var blockedAt = 0L
    var overlapUs = 0L
    val captured = try {
        StorageRehearsal.measure("exportWithWriter_$label") {
            ChatSources.export(app) { source ->
                val payloads = arrayListOf<String>()
                val state = source.readHistory(chatId, DamagedChatOperation.OPENING_A_CHAT) { row ->
                    payloads.add(row.payloadJson)
                    if (payloads.size == 1) {
                        // Only the real save acquires the monitor. A latch before
                        // save() would not prove the writer actually reached it.
                        check(Thread.holdsLock(ChatPreferences.CHAT_LIST_LOCK))
                        writer.start()
                        val deadline = SystemClock.elapsedRealtime() + 5000
                        while (writer.state != Thread.State.BLOCKED ||
                            writer.stackTrace.none { it.className == ChatPreferences::class.java.name }) {
                            check(!task.isDone) { "Save finished inside export" }
                            check(SystemClock.elapsedRealtime() < deadline) { "Save did not block during export" }
                            Thread.sleep(1)
                        }
                        blockedAt = SystemClock.elapsedRealtimeNanos()
                    }
                    true
                }
                check(state == ChatStorageHealth.ReadState.OK && payloads.size == before.size)
                check(writer.state == Thread.State.BLOCKED && !task.isDone)
                overlapUs = (SystemClock.elapsedRealtimeNanos() - blockedAt) / 1000
                payloads
            }
        }
    } finally {
        // Join only after the production export has released the lock, even on failure.
        writer.join(60_000)
        check(!writer.isAlive) { "Save failed to finish after export" }
    }
    val saveUs = task.get(1, TimeUnit.SECONDS)
    StorageRehearsal.report("exportWriter_$label saveUs=$saveUs observedOverlapUs=$overlapUs")
    val parser = Gson()
    assertEquals(before, checkNotNull(captured).map { parser.fromJson(it, HashMap::class.java) })
    assertEquals(after, read())
    save(before)
    assertEquals(before, read())
    ChatSearchIndexManager.get(app).awaitIdleForTest()
}
