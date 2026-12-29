package org.teslasoft.assistant.preferences.backup

import android.content.Context
import android.content.Intent
import android.graphics.Rect
import android.os.Debug
import android.os.Handler
import android.os.Looper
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
import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeForm
import android.graphics.Bitmap
import android.graphics.pdf.PdfDocument
import java.security.MessageDigest
import java.io.ByteArrayOutputStream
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

    private class Sample(val label: String, val count: Int = 99) {
        val id = UUID.randomUUID().toString()
        val owner = UUID.randomUUID().toString()
        val last = "Latest message."
        val text = "a short sentence. ".repeat(12).take(200)
    }

    // Deterministic synthetic test files. All encoding and file reads for verification
    // are outside the timed UI work. Images and PDFs are referenced on ordinary user rows.
    private val assets = mutableMapOf<File, String>()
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

    private fun seed(sample: Sample, files: List<Pair<ByteArray,ByteArray>>) {
        Preferences.getPreferences(app, sample.id).setApiEndpointId(endpoint)
        val messages = MutableList(sample.count + 1) { i ->
            hashMapOf<String, Any>("message" to if (i == sample.count) sample.last else
                if (i % 4 == 3) "**Answer** 🌙\n\n1. One\n2. Two\n\n~~~kotlin\nval n = $i\n~~~" else sample.text,
                "isBot" to (i % 2 == 1), MessageIdentity.KEY to UUID.randomUUID().toString())
        }
        if (sample.label !in listOf("warmup", "text")) {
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
                assets[imagePath] = ih
                assets[pdfPath] = ph
                messages[row]["includes"] = ChatInclude.listToJson(listOf(picture,file))
                if (sample.label == "media") continue
                val artifact = ChatInclude("inc-${UUID.randomUUID()}", "Draft$index.md", IncludeKind.MARKDOWN,
                    IncludeForm.ARTIFACT, "", artifactLine = "Previous draft $index with revision notes")
                messages[listOf(2, 32, 64, 96)[index]]["includes"] = ChatInclude.listToJson(listOf(artifact))
                if (sample.label == "artifacts") continue
                val doc = ChatInclude("inc-${UUID.randomUUID()}", "Report$index.docx", IncludeKind.DOCX,
                    IncludeForm.FULL, "Section $index. Synthetic paragraphs for the report. ".repeat(1100).take(40000))
                messages[listOf(4, 36, 68, 94)[index]]["includes"] = ChatInclude.listToJson(listOf(doc))
            }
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
        var latest = -1L
        var editable = -1L
        var created = -1L
        var committed = -1L
        var responsive = -1L
        val inputDone = CountDownLatch(1)
        val peakDelay = AtomicLong()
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
                            val composer = activity.findViewById<EditText>(R.id.message_input)
                            val length = composer.length()
                            composer.text.append("x")
                            check(composer.length() == length + 1)
                            edited = SystemClock.elapsedRealtime() - start
                            composer.text.delete(length, length + 1)
                            assertEquals(sample.count + 1, activity.messages.size)
                        StorageRehearsal.report("phases_$label " + activity.openingTimes.entries.joinToString(" ") { "${it.key}=${it.value - start}" })
                            assertNotNull(activity.supportFragmentManager.findFragmentByTag("embedded-playground-${sample.id}"))
                        }
                        StorageRehearsal.report("open_$label latest=$latest editable=$editable edited=$edited " +
                            "created=$created committed=$committed responsive=$responsive queue=${peakDelay.get()} blockingGc=$blocked")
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

    private fun select(authority: Authority) {
        runner.waitForIdleSync()
        ChatSearchIndexManager.get(app).awaitIdleForTest()
        check(ChatStorageAuthority.setForTest(app, authority))
    }

    @Test fun compareMatchedReopensAndOfflineWrites() {
        app = StorageRehearsal.fresh()
        val warmup = Sample("warmup", 4)
        val cases = listOf("text","media","artifacts","documents","editable").map { Sample(it) }
        val editable = cases.last()
        val both = listOf(Authority.LEGACY, Authority.DATABASE)
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
                ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
            val rows = JSONArray()
            for (sample in cases + warmup) {
                rows.put(JSONObject().put("name", sample.label).put("id", sample.id).apply {
                    if (sample === editable) put(LocalDocuments.OWNER, sample.owner)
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
                .putString(LocalDocuments.stagedKey(editable.owner), drafts.toString()).commit())
            val files = List(4) { buildFiles(it) }
            StorageRehearsal.report("attachments images=${files.sumOf { it.first.size }} pdfs=${files.sumOf { it.second.size }}")
            (cases + warmup).forEach { seed(it,files) }
            files.forEach { it.first.fill(0); it.second.fill(0) }
            ChatSearchIndexManager.get(app).awaitIdleForTest()
            fun snapshot() = checkNotNull(LocalDocuments.withChat(app, editable.id) { db, key ->
                check(db.list(key).size == 2)
                checkNotNull(db.snapshot(key))
            })
            val original = snapshot()
            check(JSONArray(original).getJSONObject(0).getJSONArray("versions").length() == 3)
            val histories = cases.associateWith { read(it) }
            for (sample in cases) {
                val refs = histories.getValue(sample).flatMap { ChatInclude.listFromJson(it["includes"] as? String) }
                StorageRehearsal.report("seed_${sample.label} rows=${histories.getValue(sample).size} files=${refs.size} text=${refs.sumOf { it.fullText.length }} artifacts=${refs.count { it.form == IncludeForm.ARTIFACT }}")
            }
            ChatMigration(app).run()
            select(Authority.DATABASE)
            assertEquals(original,snapshot())
            cases.forEach { assertEquals(histories[it],read(it)) }
            for (store in both) {
                select(store)
                visit(warmup,store,-1)
            }
            repeat(8) { round ->
                val order = (if (round % 2 == 0) cases else cases.reversed())
                for (sample in order) {
                    for (store in if ((round + cases.indexOf(sample)) % 2 == 0) both else both.reversed()) {
                        select(store)
                        visit(sample,store,round)
                    }
                }
            }
            repeat(4) { round ->
                for (store in if (round % 2 == 0) both else both.reversed()) {
                    select(store)
                    for (sample in cases) {
                        val saved = StorageRehearsal.measure("read_${store.name}_${sample.label}_$round") { read(sample) }
                        assertEquals(histories[sample],saved)
                    }
                    assertEquals(original,snapshot())
                }
            }
            check(assets.size == 32)
            assets.forEach { (file,digest) -> check(hash(file.readBytes()) == digest) }
            StorageRehearsal.report("checked assets=${assets.size} histories=${histories.size} versions=6")
        } finally {
            ChatSources.invalidateInstalled()
            ChatStorageAuthority.clearForTest(app)
        }
    }
}
