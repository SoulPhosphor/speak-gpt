package org.teslasoft.assistant.ui.activities

import org.teslasoft.assistant.ui.chat.ChatMarkdownRenderer
import android.text.Spanned
import android.text.style.ClickableSpan
import android.text.style.ImageSpan
import android.text.style.TtsSpan
import io.noties.markwon.core.spans.CodeBlockSpan
import org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
import org.teslasoft.assistant.ui.adapters.chat.CopyCodeSpan
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.widget.ImageView
import androidx.test.runner.lifecycle.ActivityLifecycleCallback
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import org.teslasoft.assistant.preferences.GlobalPreferences
import org.teslasoft.assistant.preferences.chatsearch.SearchTargetResolver
import org.teslasoft.assistant.preferences.profileimages.ProfileImageStore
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

    @Test fun density() {
        codeControlsFollowTheirBlocksAcrossRebinds()
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val chat = save(listOf(Post("Question.", false), Post("Initial reply.", true)))
        val intent = Intent(app, ChatActivity::class.java).putExtra("chatId", chat.id).putExtra("name", "Display test")
        ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
            awaitTranscript(scenario, chat)
            for ((i,n) in listOf(3, 0, 3, 25, 100, 250, 250, 100, 25, 3, 0, 0, 3, 25, 100, 250, 250, 100, 25, 3, 0).withIndex()) for (old in listOf(i % 2 == 0, i % 2 != 0)) {
                scenario.onActivity { activity ->
                    val list = activity.findViewById<RecyclerView>(R.id.messages)
                    val adapter = list.adapter as org.teslasoft.assistant.ui.adapters.chat.ChatAdapter
                    val row = adapter.onCreateViewHolder(list, adapter.getItemViewType(1)) as org.teslasoft.assistant.ui.adapters.chat.ChatAdapter.ViewHolder
                    val src = (0 until n).joinToString("") { "**Step**\n\n- A\n\n```kt\nf($it)\n```\n\n" }.let {
                        it + "Lake 🌙 你好 مرحبا. ".repeat(700).take(9750 - it.length)
                    }
                    val data = HashMap(activity.messages[1])
                    data["message"] = src
                    data["old"] = old
                    val a = System.nanoTime()
                    row.bind(data, 1)
                    val b = System.nanoTime()
                    row.itemView.measure(android.view.View.MeasureSpec.makeMeasureSpec(list.width, android.view.View.MeasureSpec.EXACTLY), 0)
                    val d = System.nanoTime()
                    android.util.Log.i("P4", "old=$old n=$n bind=${(b-a)/1000000.0} measure=${(d-b)/1000000.0}")
                }
            }
        }
    }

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

    @Test fun idleChatAndStopDuringFirstDeviceRead() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val chat = save(listOf(Post("Question", false), Post("Reply", true)))
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
            awaitTranscript(scenario, chat)
            scenario.onActivity {
                val session = it.session
                assertTrue(session.tts == null && session.pendingSpeak == null)
                val selected = session.preferences!!.getSelectedTtsVoice()!!
                assertEquals(org.teslasoft.assistant.preferences.tts.TtsVoiceKind.DEVICE, selected.kind)
                session.speak("Cancelled", selected = selected)
                assertEquals("Cancelled", session.pendingSpeak)
                session.stopReadback()
                assertTrue(session.pendingSpeak == null && session.tts == null)
            }
            instrumentation.waitForIdleSync()
            scenario.onActivity { assertEquals(0L, it.session.ttsUtteranceCounter) }
        }
    }

    @Test fun firstOfflineDevicePlaybackTiming() {
        // Use only an installed offline voice and synthetic text. The probe
        // warms the system service, but the chat starts without an engine.
        val result = java.util.concurrent.LinkedBlockingQueue<Int>()
        val probe = android.speech.tts.TextToSpeech(app) { result.offer(it) }
        val voice = try {
            if (result.poll(20, TimeUnit.SECONDS) != android.speech.tts.TextToSpeech.SUCCESS) null
            else probe.voices?.firstOrNull { !it.isNetworkConnectionRequired &&
                it.locale == java.util.Locale.US && "notInstalled" !in it.features.orEmpty() }
        } finally {
            probe.shutdown()
        }
        if (voice == null) {
            instrumentation.sendStatus(0, Bundle().apply { putString("deviceSpeech", "No offline US voice") })
            org.junit.Assume.assumeNotNull(voice)
            return
        }
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val chat = save(listOf(Post("Question", false), Post("Reply", true)))
        val prefs = Preferences.getPreferences(app, chat.id)
        val previous = prefs.getSelectedTtsVoice()!!
        assertEquals(org.teslasoft.assistant.preferences.tts.TtsVoiceKind.DEVICE, previous.kind)
        try {
            assertTrue(prefs.saveSelectedTtsVoice(previous.copy(voiceId = voice.name)))
            val intent = Intent(app, ChatActivity::class.java)
                .putExtra("chatId", chat.id).putExtra("name", "Display test")
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                awaitTranscript(scenario, chat)
                lateinit var session: ChatSession
                scenario.onActivity {
                    session = it.session
                    assertTrue(session.tts == null && session.pendingSpeak == null)
                    session.autoLangDetect = false
                }
                for (label in listOf("first", "warm")) {
                    val start = SystemClock.elapsedRealtime()
                    scenario.onActivity { session.speak("One two three. Testing device playback.") }
                    while (!session.lastTtsUtteranceStarted && SystemClock.elapsedRealtime() - start < 25_000) {
                        Thread.sleep(10)
                    }
                    val elapsed = SystemClock.elapsedRealtime() - start
                    assertTrue("No device playback start", session.lastTtsUtteranceStarted)
                    instrumentation.sendStatus(0, Bundle().apply {
                        putString("deviceSpeech", "$label requestToStartMs=$elapsed")
                    })
                    scenario.onActivity {
                        assertEquals(voice.name, session.tts?.voice?.name)
                        assertEquals(if (label == "first") 1L else 2L, session.ttsUtteranceCounter)
                        session.stopReadback()
                        session.lastTtsUtteranceStarted = false
                    }
                }
            }
        } finally {
            assertTrue(prefs.saveSelectedTtsVoice(previous))
        }
    }

    @Test fun firstDrawUsesTheRequestedRowsAndOnlyResolvedPortraits() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val global = GlobalPreferences.getPreferences(app)
        val previousUser = global.getDefaultUserImageRef()
        val previousBot = global.getGlobalDefaultImageRef()
        val prefs = Preferences.getPreferences(app, "")
        val showImages = prefs.getShowChatProfileImages()
        val store = ProfileImageStore.getInstance(app)
        val images = mutableListOf<ProfileImageStore.ImportedImage>()
        fun portrait(color: Int): String {
            val bitmap = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            bitmap.eraseColor(color)
            val bytes = java.io.ByteArrayOutputStream()
            check(bitmap.compress(Bitmap.CompressFormat.JPEG, 92, bytes))
            return checkNotNull(store.importEncodedImage(bytes.toByteArray())).also { images.add(it) }.hash
        }
        try {
            prefs.setShowChatProfileImages(true)
            global.setDefaultUserImageRef(portrait(Color.MAGENTA))
            global.setGlobalDefaultImageRef(portrait(Color.GREEN))
            val posts = List(72) { Post("Turn $it. A walk around the lake.", it % 2 == 1) }
            val ordinary = save(posts)
            inspectOpening(ordinary)
            inspectOpening(ordinary, target = 34)
            inspectOpening(save(posts.dropLast(1) + Post("Tall last reply. ".repeat(500), true)), tall = true)
            global.setDefaultUserImageRef("")
            global.setGlobalDefaultImageRef("")
            inspectOpening(save(posts.take(2)), defaults = true)
        } finally {
            global.setDefaultUserImageRef(previousUser)
            global.setGlobalDefaultImageRef(previousBot)
            prefs.setShowChatProfileImages(showImages)
            images.forEach { store.removeRestoredImage(it.hash, it.fileWasNew, it.catalogWasNew) }
        }
    }

    // ActivityScenario.onActivity can already be too late. Install the observer
    // during creation and keep evidence of every wrong draw even if it recovers.
    private fun inspectOpening(chat: Chat, target: Int? = null, defaults: Boolean = false, tall: Boolean = false) {
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        if (target != null) intent.putExtra(SearchTargetResolver.EXTRA_MESSAGE_ID, chat.posts[target].id)
        val errors = mutableSetOf<String>()
        val seen = mutableSetOf<Boolean>()
        var frames = 0
        val callback = ActivityLifecycleCallback { activity, stage ->
            if (stage == Stage.CREATED && activity is ChatActivity && activity.intent.getStringExtra("chatId") == chat.id) {
                activity.window.decorView.viewTreeObserver.addOnDrawListener {
                    val list = activity.findViewById<RecyclerView>(R.id.messages) ?: return@addOnDrawListener
                    if (!list.isShown || list.childCount == 0) return@addOnDrawListener
                    val manager = list.layoutManager as LinearLayoutManager
                    val first = manager.findFirstVisibleItemPosition()
                    val last = manager.findLastVisibleItemPosition()
                    frames++
                    val correct = when {
                        target != null -> target in first..last
                        defaults -> first == 0 && manager.findViewByPosition(0)?.let {
                            manager.getDecoratedTop(it) == list.paddingTop
                        } == true
                        else -> last == chat.posts.lastIndex &&
                            manager.findViewByPosition(last)?.bottom == list.height - list.paddingBottom
                    }
                    if (!correct) {
                        errors += "draw $frames showed $first..$last at bottom " +
                            "${manager.findViewByPosition(last)?.bottom} of ${list.height - list.paddingBottom}"
                    }
                    for (index in first.coerceAtLeast(0)..last) {
                        val row = manager.findViewByPosition(index) ?: continue
                        val icon = row.findViewById<ImageView>(R.id.icon)
                        if (!icon.isShown || icon.drawable == null) continue
                        val bot = chat.posts[index].bot
                        val bitmap = (icon.drawable as? BitmapDrawable)?.bitmap
                        if (defaults) {
                            if (bitmap != null) errors += "unexpected photo at $index"
                        } else {
                            val pixel = bitmap?.getPixel(bitmap.width / 2, bitmap.height / 2)
                            if (pixel == null || (Color.green(pixel) > 128) != bot ||
                                (Color.red(pixel) > 128) == bot || (Color.blue(pixel) > 128) == bot
                            ) errors += "wrong portrait at $index on draw $frames"
                        }
                        seen += bot
                    }
                }
            }
        }
        val monitor = ActivityLifecycleMonitorRegistry.getInstance()
        instrumentation.runOnMainSync { monitor.addLifecycleCallback(callback) }
        try {
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                awaitTranscript(scenario, chat)
                val deadline = SystemClock.elapsedRealtime() + 15_000
                var done = false
                do {
                    scenario.onActivity {
                        done = seen.contains(true) && (tall || seen.contains(false))
                    }
                    if (!done) Thread.sleep(30)
                } while (!done && SystemClock.elapsedRealtime() < deadline)
                instrumentation.waitForIdleSync()
                scenario.onActivity {
                    assertTrue("Expected portraits missing in $frames draws, saw $seen", done)
                    assertTrue(errors.joinToString(), errors.isEmpty())
                    verifyRows(chat, it.messages)
                }
            }
        } finally {
            instrumentation.runOnMainSync { monitor.removeLifecycleCallback(callback) }
        }
        verifyStored(chat)
    }

    @Test fun wrappedWidthTracksContentAndAvailableSpace() {
        instrumentation.runOnMainSync {
            val context = android.view.ContextThemeWrapper(app, android.R.style.Theme_Material_Light)
            val body = org.teslasoft.assistant.ui.chat.PortraitAwareMessageTextView(context)
            body.layoutParams = android.view.ViewGroup.LayoutParams(
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT,
                android.view.ViewGroup.LayoutParams.WRAP_CONTENT
            )
            body.setTextIsSelectable(true)
            fun measure(width: Int): Pair<Int, Int> {
                body.forceLayout()
                body.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.AT_MOST),
                    View.MeasureSpec.makeMeasureSpec(0, View.MeasureSpec.UNSPECIFIED))
                val layout = checkNotNull(body.layout)
                assertEquals(body.text.length, layout.getLineEnd(layout.lineCount - 1))
                return body.measuredWidth to layout.lineCount
            }
            body.text = "A lake. 你好 مرحبا שלום 🌙 ".repeat(200)
            val wide = measure(850)
            assertEquals(850, wide.first)
            assertEquals(wide, measure(850))
            val narrow = measure(420)
            assertEquals(420, narrow.first)
            assertTrue(narrow.second > wide.second)
            assertEquals(wide, measure(850))
            body.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, body.textSize * 1.5f)
            assertTrue(measure(850).second > wide.second)
            body.text = "A\nB"
            val short = measure(850)
            assertTrue(short.first < 850)
            assertEquals(2, short.second)
        }
    }

    @Test fun selectionAndThinkingSurviveTranscriptRemeasurement() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val prefs = Preferences.getPreferences(app, "")
        val portraits = prefs.getShowChatProfileImages()
        val names = prefs.getShowChatNames()
        val models = prefs.getShowModelNames()
        val thinking = prefs.getShowThinking()
        try {
            prefs.setShowChatProfileImages(true)
            prefs.setShowChatNames(true)
            prefs.setShowModelNames(true)
            prefs.setShowThinking(true)
            val chat = save(listOf(Post("A question.", false), Post("First answer.", true)))
            val intent = Intent(app, ChatActivity::class.java)
                .putExtra("chatId", chat.id).putExtra("name", "Display test")
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                awaitTranscript(scenario, chat)
                val positions = mutableSetOf<Int>()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<RecyclerView>(R.id.messages)
                    list.viewTreeObserver.addOnDrawListener {
                        val row = list.findViewHolderForAdapterPosition(1)?.itemView
                        val header = row?.findViewById<View>(R.id.reasoning_header)
                        if (header != null && header.isShown) {
                            val xy = IntArray(2)
                            header.getLocationInWindow(xy)
                            positions.add(xy[0])
                        }
                    }
                    activity.messages[1]["responseModel"] = "Lantern"
                    activity.messages[1]["reasoningText"] = "Look at the lake."
                    list.adapter!!.notifyItemChanged(1)
                }
                awaitTranscript(scenario, chat)
                scenario.onActivity { activity ->
                    val list = activity.findViewById<RecyclerView>(R.id.messages)
                    val row = checkNotNull(list.findViewHolderForAdapterPosition(1)).itemView
                    assertTrue(row.findViewById<View>(R.id.message_meta).isShown)
                    assertTrue(row.findViewById<View>(R.id.reasoning_header).performClick())
                }
                awaitTranscript(scenario, chat)
                scenario.onActivity { activity ->
                    val list = activity.findViewById<RecyclerView>(R.id.messages)
                    val row = checkNotNull(list.findViewHolderForAdapterPosition(1)).itemView
                    assertTrue(row.findViewById<View>(R.id.reasoning_text).isShown)
                    assertEquals("Thinking moved horizontally: $positions", 1, positions.size)
                    for (index in 0..1) {
                        val item = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
                        val body = item.findViewById<TextView>(R.id.message)
                        assertTrue(body.isTextSelectable)
                        val buffer = body.text as android.text.Spannable
                        val word = if (index == 0) "question" else "answer"
                        val start = buffer.indexOf(word)
                        assertTrue(start >= 0)
                        android.text.Selection.setSelection(buffer, start, start + word.length)
                        body.requestLayout()
                    }
                }
                instrumentation.waitForIdleSync()
                scenario.onActivity { activity ->
                    val list = activity.findViewById<RecyclerView>(R.id.messages)
                    for (index in 0..1) {
                        val item = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
                        val body = item.findViewById<TextView>(R.id.message)
                        assertTrue(body.selectionStart >= 0)
                        assertEquals(if (index == 0) "question" else "answer",
                            body.text.subSequence(body.selectionStart, body.selectionEnd).toString())
                        android.text.Selection.removeSelection(body.text as android.text.Spannable)
                    }
                }
            }
        } finally {
            prefs.setShowChatProfileImages(portraits)
            prefs.setShowChatNames(names)
            prefs.setShowModelNames(models)
            prefs.setShowThinking(thinking)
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
        val replies = save(pieces.map { Post(it, true) })
        visit(control, "cold_control")
        visit(control, "warm_control")
        visit(single, "single")
        visit(many, "many")
        visit(reply, "reply")
        visit(replies, "replies")
        visit(replies, "replies_reopen")
        visit(many, "many_reopen")
        visit(single, "single_reopen")
        visit(reply, "reply_reopen")
        visit(control, "control_reopen")
        listOf(control, single, many, reply, replies).forEach(::verifyStored)
    }

    private fun usedHeap() = Runtime.getRuntime().run { totalMemory() - freeMemory() }

    private fun visit(chat: Chat, label: String, formatted: Boolean = false) {
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        measure(label) { markReady ->
            ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
                awaitTranscript(scenario, chat)
                markReady()
                scenario.onActivity {
                    verifyRows(chat, it.messages)
                    checkEdge(it, chat, atEnd = true)
                }
                scrollAndCheck(scenario, chat, atEnd = false)
                if (chat.posts.size > 2) checkMiddle(scenario, chat, formatted)
                scrollAndCheck(scenario, chat, atEnd = true)
            }
        }
        verifyStored(chat)
    }

    private fun measure(label: String, action: (() -> Unit) -> Unit) {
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
        val sampler = Executors.newSingleThreadScheduledExecutor()
        sampler.scheduleAtFixedRate({
            peak.set(maxOf(peak.get(), usedHeap()))
            nativePeak.set(maxOf(nativePeak.get(), Debug.getNativeHeapAllocatedSize()))
            val now = SystemClock.uptimeMillis()
            if (pending.compareAndSet(0, now)) {
                main.post {
                    maxDelay.set(maxOf(maxDelay.get(), SystemClock.uptimeMillis() - now))
                    pending.set(0)
                }
            }
        }, 0, 20, TimeUnit.MILLISECONDS)
        val start = SystemClock.elapsedRealtime()
        var ready = start
        val finished: Long
        try {
            action { ready = SystemClock.elapsedRealtime() }
            finished = SystemClock.elapsedRealtime()
        } finally {
            sampler.shutdownNow()
            check(sampler.awaitTermination(5, TimeUnit.SECONDS))
        }
        instrumentation.waitForIdleSync()
        Runtime.getRuntime().gc()
        instrumentation.sendStatus(0, Bundle().apply {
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

    private fun checkMiddle(scenario: ActivityScenario<ChatActivity>, chat: Chat, formatted: Boolean) {
        val index = chat.posts.size / 2
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            (list.layoutManager as LinearLayoutManager).scrollToPositionWithOffset(index, 0)
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
            val body = row.findViewById<TextView>(R.id.message)
            assertTrue(body.getLocalVisibleRect(Rect()))
            val rendered = body.text.toString().filterNot { c -> c in '\u2066'..'\u2069' }
            val post = chat.posts[index]
            if (formatted) {
                assertTrue(post.bot)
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
            val before = row.top
            list.scrollBy(0, list.height / 3)
            assertTrue("middle row did not scroll", row.top < before)
        }
        instrumentation.waitForIdleSync()
        scenario.onActivity {
            val list = it.findViewById<RecyclerView>(R.id.messages)
            val row = checkNotNull(list.findViewHolderForAdapterPosition(index)).itemView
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

    @Test fun codeControlsFollowTheirBlocksAcrossRebinds() {
        ApiEndpointPreferences.getApiEndpointPreferences(app).setApiEndpoint(app,
            ApiEndpointObject("Display test", "https://fixture.invalid/v1", "synthetic", id = endpoint))
        val chat = save(listOf(Post("Question.", false), Post("Initial reply.", true)))
        val intent = Intent(app, ChatActivity::class.java)
            .putExtra("chatId", chat.id).putExtra("name", "Display test")
        ActivityScenario.launch<ChatActivity>(intent).use { scenario ->
            awaitTranscript(scenario, chat)
            scenario.onActivity { activity ->
                val list = activity.findViewById<RecyclerView>(R.id.messages)
                val adapter = list.adapter as ChatAdapter
                val row = adapter.onCreateViewHolder(list, adapter.getItemViewType(1)) as ChatAdapter.ViewHolder
                val body = row.itemView.findViewById<TextView>(R.id.message)
                fun bind(source: String): Spanned {
                    val data = HashMap(activity.messages[1])
                    data["message"] = source
                    row.bind(data, 1)
                    assertTrue(body.isTextSelectable)
                    return body.text as Spanned
                }

                // The portrait view isolates paragraphs whose direction differs from the
                // margin. Ignore only those display markers, never alter the copy payload.
                fun visible(value: CharSequence) = value.toString().filterNot { it in '\u2066'..'\u2069' }

                for (count in listOf(250, 3)) {
                    val expected = List(count) { "print(\"你好 🌙 $count/$it\")\n# مرحبا" }
                    val source = "**Examples**\n\n" + expected.joinToString("\n\n") { "```python\n$it\n```" }
                    // Copy exactly the rendered range, including Markwon's padding, as before P4.
                    ChatMarkdownRenderer.builder(activity, body.textSize).build()
                        .setMarkdown(body, ChatMarkdownRenderer.prepare(source))
                    val reference = body.text as Spanned
                    val original = reference.getSpans(0, reference.length, CodeBlockSpan::class.java)
                        .sortedBy { reference.getSpanStart(it) }
                    val text = bind(source)
                    val display = text.toString()
                    assertEquals(visible(reference), visible(display).replace("\uFFFC\n", ""))
                    val blocks = text.getSpans(0, text.length, CodeBlockSpan::class.java)
                        .sortedBy { text.getSpanStart(it) }
                    assertEquals(count, blocks.size)
                    assertEquals(count, text.getSpans(0, text.length, CopyCodeSpan::class.java).size)
                    blocks.forEachIndexed { index, block ->
                        val start = text.getSpanStart(block)
                        val end = text.getSpanEnd(block)
                        assertEquals("\uFFFC\n", text.subSequence(start, start + 2).toString())
                        val before = reference.toString().substring(reference.getSpanStart(original[index]),
                            reference.getSpanEnd(original[index]))
                        assertTrue(visible(before).contains(expected[index]))
                        assertEquals(visible(before), visible(display.substring(start + 2, end)))
                        val action = text.getSpans(start, start + 1, CopyCodeSpan::class.java).single()
                        assertEquals(before.trim('\n'), action.code)
                        assertEquals(start, text.getSpanStart(action))
                        assertEquals(start + 1, text.getSpanEnd(action))
                        assertEquals(1, text.getSpans(start, start + 1, ImageSpan::class.java).size)
                        assertEquals(1, text.getSpans(start, start + 1, TtsSpan::class.java).size)
                    }
                    val target = expected.last()
                    val offset = display.indexOf(target.substringBefore('\n'))
                    val lastLine = target.substringAfter('\n')
                    val selectionEnd = display.indexOf(lastLine, offset) + lastLine.length
                    android.text.Selection.setSelection(text as android.text.Spannable, offset, selectionEnd)
                    assertEquals(target, visible(text.subSequence(body.selectionStart, body.selectionEnd)))
                }
                val plain = bind("Short.")
                assertTrue(plain.getSpans(0, plain.length, ClickableSpan::class.java).isEmpty())
                assertTrue(body.selectionEnd <= plain.length)
            }
        }
        verifyStored(chat)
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
        visit(mixed, "markdown", formatted = true)
        visit(boundary, "unicode")
        visit(mixed, "markdown_reopen", formatted = true)
        measure("drawer") { markReady -> switchFromDrawer(boundary, mixed, markReady) }
    }

    private fun switchFromDrawer(from: Chat, to: Chat, markReady: () -> Unit) {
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
            lateinit var source: ChatActivity
            val monitor = instrumentation.addMonitor(ChatActivity::class.java.name, null, false)
            try {
                scenario.onActivity {
                    source = it
                    it.findViewById<View>(R.id.btn_back).performClick()
                }
                val device = UiDevice.getInstance(instrumentation)
                val target = checkNotNull(device.wait(Until.findObject(By.text(title(to))), 15_000))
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
