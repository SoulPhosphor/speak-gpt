package org.teslasoft.assistant.preferences.backup

import org.teslasoft.assistant.preferences.includes.ChatInclude
import org.teslasoft.assistant.preferences.includes.IncludeKind
import org.teslasoft.assistant.preferences.includes.IncludeForm
import org.teslasoft.assistant.preferences.chatstore.Lab
import org.teslasoft.assistant.preferences.chatstore.ChatStore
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
import androidx.core.widget.doOnTextChanged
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
class ScreenPairsTest {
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
        val keyboardDone = CountDownLatch(1)
        var keyboard = -1L
        var activeAt = -1L
        var callback = -1L
        var allocated = -1L
        var gcCount = -1L
        var gcTime = -1L
        var blocking = -1L
        fun stat(key: String) = android.os.Debug.getRuntimeStat("art.gc.$key")?.toLongOrNull() ?: -1L
        fun markStats() {
            allocated = stat("bytes-allocated") - allocated
            gcCount = stat("gc-count") - gcCount
            gcTime = stat("gc-time") - gcTime
            blocking = stat("blocking-gc-time") - blocking
        }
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
                    if (frames.size < 12) {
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
                            if (input.isHardwareAccelerated) input.viewTreeObserver.registerFrameCommitCallback {
                                callback = SystemClock.elapsedRealtime() - start
                            }
                            Lab.mark("draw")
                            ready.countDown()
                            // Exercise the editor path as soon as it draws, independently
                            // of ActivityScenario's idle wait. No software keyboard startup.
                            input.post {
                                Lab.mark("posted")
                                val original = input.text.toString()
                                input.setSelection(original.length)
                                val connection = checkNotNull(input.onCreateInputConnection(EditorInfo()))
                                check(connection.commitText("x", 1))
                                check(input.text.toString() == original + "x")
                                mainCpu = (android.os.Debug.threadCpuTimeNanos() - mainStart) / 1000
                                committed = SystemClock.elapsedRealtime() - start
                                Lab.mark("accepted")
                                Lab.active = false
                                markStats()
                                input.text.delete(original.length, original.length + 1)
                                connection.closeConnection()
                                input.postOnAnimation {
                                    responsive = SystemClock.elapsedRealtime() - start
                                    inputDone.countDown()
                                    val imm = activity.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                                    val requested = SystemClock.elapsedRealtime()
                                    input.requestFocus()
                                    imm.showSoftInput(input, android.view.inputmethod.InputMethodManager.SHOW_IMPLICIT)
                                    fun verifyKeyboard() {
                                        val time = SystemClock.elapsedRealtime()
                                        if (activity.isDestroyed || time - requested > 2500) {
                                            keyboardDone.countDown()
                                            return
                                        }
                                        if (imm.isActive(input) && input.hasWindowFocus() && input.hasFocus() && activeAt < 0)
                                            activeAt = time - start
                                        if (activeAt >= 0 && input.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true) {
                                            val live = checkNotNull(input.onCreateInputConnection(EditorInfo()))
                                            check(live.commitText("q", 1))
                                            check(input.text.toString() == original + "q")
                                            keyboard = SystemClock.elapsedRealtime() - start
                                            input.text.delete(original.length, original.length + 1)
                                            live.closeConnection()
                                            keyboardDone.countDown()
                                        } else {
                                            if (time - requested > 400 && input.hasWindowFocus() && !imm.isActive(input)) {
                                                input.requestFocus()
                                                imm.showSoftInput(input,0)
                                            }
                                            input.postDelayed({ verifyKeyboard() },16)
                                        }
                                    }
                                    verifyKeyboard()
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
                Lab.marks.clear()
                allocated = stat("bytes-allocated")
                gcCount = stat("gc-count")
                gcTime = stat("gc-time")
                blocking = stat("blocking-gc-time")
                Lab.base = SystemClock.elapsedRealtimeNanos()
                Lab.active = true
                start = SystemClock.elapsedRealtime()
                ActivityScenario.launch<ChatActivity>(intent).use { scene ->
                    assertTrue("$label latest=$latest editable=$editable", ready.await(45, TimeUnit.SECONDS))
                    assertTrue(label, inputDone.await(45, TimeUnit.SECONDS))
                    check(keyboardDone.await(10,TimeUnit.SECONDS))
                    StorageRehearsal.report("stats_$label bytes=$allocated gc=$gcCount gcMs=$gcTime blockingMs=$blocking active=$activeAt ime=$keyboard callback=$callback")
                    Lab.marks.toList().chunked(34).forEach { StorageRehearsal.report("trace_$label " + it.joinToString(" ")) }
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
                        assertEquals(sample.id, activity.chatId)
                        assertTrue(activity.findViewById<RecyclerView>(R.id.messages).isShown)
                        assertTrue(composer.isShown && composer.isEnabled)
                    }
                    StorageRehearsal.report("open_$label latest=$latest editable=$editable edited=$edited " +
                        "created=$created committed=$committed responsive=$responsive mainUs=$mainCpu")
                    runner.waitForIdleSync()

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
                    var inserted = -1L
                    var visible = -1L
                    var active = -1L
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
                            val imm = next.getSystemService(android.view.inputmethod.InputMethodManager::class.java)
                            if (visible < 0) {
                                visible = SystemClock.elapsedRealtime() - started
                                editor.doOnTextChanged { text, _, _, _ ->
                                    if (inserted < 0 && text.toString().equals("x",true))
                                        inserted = SystemClock.elapsedRealtime() - started
                                }
                                check(editor.requestFocus())
                                imm.showSoftInput(editor, 0)
                            }
                            if (imm.isActive(editor) && editor.hasFocus()) {
                                if (active < 0) active = SystemClock.elapsedRealtime() - started
                                if (editor.rootWindowInsets?.isVisible(android.view.WindowInsets.Type.ime()) == true)
                                    committed = SystemClock.elapsedRealtime() - started
                            }
                            if (SystemClock.elapsedRealtime()-started-visible > 4000) {
                                committed = -2L
                            }
                        }
                        if (committed == -2L) break
                        if (committed < 0) Thread.sleep(16)
                    }
                    check(visible >= 0 && active >= 0)
                    val send = SystemClock.elapsedRealtime() - started
                    runner.sendKeyDownUpSync(android.view.KeyEvent.KEYCODE_X)
                    runner.runOnMainSync {
                        val editor = next.findViewById<EditText>(R.id.message_input)
                        check(editor.text.toString().equals("x",true))
                        val accepted = SystemClock.elapsedRealtime() - started
                        check(inserted in send..accepted)
                        StorageRehearsal.report("switch_${authority.name}_${to.label}_$round ms=$accepted visible=$visible active=$active ime=$committed send=$send inserted=$inserted")
                        editor.text.clear()
                    }
                } finally {
                    runner.runOnMainSync { next.finish() }
                    runner.waitForIdleSync()
                }
            } finally { runner.removeMonitor(monitor) }
        }
    }


    private fun select(authority: Authority) {
        runner.waitForIdleSync()
        ChatSearchIndexManager.get(app).awaitIdleForTest(180_000L)
        check(ChatStorageAuthority.setForTest(app, authority))
    }

    private fun cloneHistory(name: String, plain: Boolean) {
        val password = if (plain) byteArrayOf() else checkNotNull(DatabaseKeys.readExisting(app, DatabaseKeys.KEY_CHATS))
        check(!app.getDatabasePath(name).exists())
        ChatSources.withInstalled(app) { source ->
            ChatStore.open(app, password, ChatStore.CloseOnCorruption, name).use { target ->
                target.inTransaction { db ->
                    db.execSQL("DELETE FROM meta")
                    for (table in listOf("meta","chats","messages","message_parts","include_text_parts","list_state")) {
                        source.readableDatabase.rawQuery("SELECT * FROM $table ORDER BY rowid", null).use { c ->
                            val values = android.content.ContentValues()
                            while (c.moveToNext()) {
                                values.clear()
                                android.database.DatabaseUtils.cursorRowToContentValues(c, values)
                                db.insertOrThrow(table, null, values)
                            }
                        }
                    }
                }
                check(target.integrityOk())
            }
        }
        password.fill(0)
        val header = ByteArray(16)
        app.getDatabasePath(name).inputStream().use { check(it.read(header) == 16) }
        check(header.contentEquals("SQLite format 3\u0000".toByteArray()) == plain)
    }

    @Test fun screenPairs() {
        app = StorageRehearsal.fresh()
        val cases = listOf(Sample(400,200), Sample(4000,200), Sample(10000,200))
        val warm = Sample(40,200)
        val files = listOf("bench-plain.db","bench-keyed.db")
        try {
            ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
                ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
            val rows = JSONArray()
            for (sample in cases + warm) rows.put(JSONObject().put("name", sample.label).put("id",sample.id))
            check(SecurePrefs.get(app,"chat_list").edit().putString("data",rows.toString()).commit())
            (cases + warm).forEach(::seed)
            val queuedAt = SystemClock.elapsedRealtime()
            ChatSearchIndexManager.get(app).awaitIdleForTest(180_000L)
            StorageRehearsal.report("indexDrain ms=${SystemClock.elapsedRealtime()-queuedAt}")
            check(ChatMigration(app).run().unreadable == 0)
            select(Authority.DATABASE)
            val expected = cases.associateWith { read(it) }
            files.forEachIndexed { i,name -> cloneHistory(name,i==0) }
            fun prepare(engine: String, cold: Boolean) {
                val startPrepare = SystemClock.elapsedRealtime()
                val authority = if (engine == "prefs") Authority.LEGACY else Authority.DATABASE
                select(authority)
                synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                    ChatSources.invalidateInstalled()
                    Lab.file = when(engine) { "plain" -> files[0]; "cipher" -> files[1]; else -> null }
                    Lab.plain = engine == "plain"
                    if (!cold && authority == Authority.DATABASE) ChatSources.withInstalled(app) { checkNotNull(it.storeId()) }
                }
                val prep = SystemClock.elapsedRealtime() - startPrepare
                if (prep < 1500L) Thread.sleep(1500L - prep)
                runner.waitForIdleSync()
                StorageRehearsal.report("prepare engine=$engine cold=$cold spent=$prep total=${SystemClock.elapsedRealtime()-startPrepare}")
            }
            val orders = listOf(listOf("cipher","plain","prefs"), listOf("plain","prefs","cipher"),
                listOf("prefs","cipher","plain"), listOf("prefs","plain","cipher"),
                listOf("cipher","prefs","plain"), listOf("plain","cipher","prefs"))
            for (engine in orders.first()) {
                prepare(engine,false)
                cases.forEach { assertEquals(expected[it],read(it)) }
                visit(warm,ChatStorageAuthority.current(app),-1,"${engine}_")
            }
            for (round in 0..11) {
                for (sample in if (round%2==0) cases else cases.reversed()) {
                    if (sample.count != 4000 && round >= 6) continue
                    for (engine in orders[(round + cases.indexOf(sample))%6]) {
                        prepare(engine,false)
                        visit(sample,ChatStorageAuthority.current(app),round,"warm_${engine}_")
                    }
                }
                if (round < 6) {
                    for (engine in if (round%2==0) listOf("cipher","plain") else listOf("plain","cipher")) {
                        prepare(engine,true)
                        visit(cases[1], Authority.DATABASE,round,"cold_${engine}_")
                    }
                }
            }
            for (round in 0..11) for(engine in orders[round%6]) {
                prepare(engine,false)
                StorageRehearsal.report("drawer $engine $round")
                switchFromDrawer(warm,cases[1],ChatStorageAuthority.current(app),round)
            }
            for (engine in orders.first()) {
                prepare(engine,false)
                cases.forEach { assertEquals(expected[it],read(it)) }
            }
        } finally {
            Lab.active = false
            synchronized(ChatPreferences.CHAT_LIST_LOCK) {
                ChatSources.invalidateInstalled()
                Lab.file = null
                Lab.plain = false
                files.forEach { app.deleteDatabase(it) }
            }
            ChatStorageAuthority.clearForTest(app)
        }
    }
}
