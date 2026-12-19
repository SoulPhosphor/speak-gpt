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

package org.teslasoft.assistant.util

import android.content.Context
import android.os.Bundle
import android.os.Debug
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.preferences.ChatPreferences
import org.teslasoft.assistant.preferences.ChatHistoryWriteOrder
import org.teslasoft.assistant.preferences.ChatStorageHealth
import org.teslasoft.assistant.preferences.Logger
import org.teslasoft.assistant.preferences.MessageIdentity
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.preferences.SecurePrefs
import org.teslasoft.assistant.preferences.chatstore.ChatStorageAuthority
import org.teslasoft.assistant.stt.SileroVad
import org.teslasoft.assistant.stt.SileroVadRuntime
import org.teslasoft.assistant.stt.VadTuning
import org.teslasoft.assistant.conversation.ExperimentalMode
import org.teslasoft.assistant.preferences.includes.CanonicalConversationMessage
import org.teslasoft.assistant.ui.activities.ChatActivity
import org.teslasoft.assistant.ui.activities.ChatSession
import org.teslasoft.assistant.stt.RecordingSamples
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.withContext
import kotlinx.coroutines.runBlocking
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Measures the memory the app's own voice-session work uses on Android, for
 * the remaining-allocation investigation (whisper-memory-and-voice-handoff).
 * Each measurement is reported through the instrumentation status as
 * `allocation_footprint_*`; the assertions only check that each piece of
 * work really ran, never a memory threshold.
 *
 * Java numbers are bytes the operation's own thread allocated (ART's
 * allocation counters), plus the highest Java heap in use sampled while it
 * ran. Native numbers are live native heap allocations and process PSS.
 */
@RunWith(AndroidJUnit4::class)
@Suppress("DEPRECATION") // ART still implements Debug's allocation counters.
class AllocationFootprintInstrumentedTest {

    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val chatIds = ArrayList<String>()
    private val sessions = ArrayList<ChatSession>()
    private val kb = 1024L
    private val mb = 1024L * 1024L

    @After
    fun cleanup() {
        InstrumentationRegistry.getInstrumentation().runOnMainSync { sessions.forEach { it.close() } }
        chatIds.forEach {
            SecurePrefs.get(context, "chat_$it").edit().clear().commit()
            SecurePrefs.get(context, "settings.$it").edit().clear().commit()
        }
        Logger.clearEventLog(context)
    }

    /** Isolate the stop work after AudioRecord shutdown. Alternate order on the same emulator. */
    @Test
    fun compareRecordingCopies() {
        val count = 420 * 16_000
        fun sample(i: Int) = (i * 31 + i / 4096).toShort()
        runBlocking { RecordingSamples().consolidate() } // warm the worker pool
        repeat(3) { trial ->
            for (worker in listOf(trial % 2 == 1, trial % 2 == 0)) {
                val blocks = ArrayList<ShortArray>()
                val audio = RecordingSamples()
                val buffer = ShortArray(4093)
                for (start in 0 until count step buffer.size) {
                    val read = minOf(buffer.size, count - start)
                    for (i in 0 until read) buffer[i] = sample(start + i)
                    if (worker) audio.append(buffer, read) else blocks.add(buffer.copyOf(read))
                }
                var mainUs = 0L
                var readyUs = 0L
                lateinit var result: ShortArray
                val (allocated, peak) = measureAllThreads {
                    runBlocking {
                        withContext(Dispatchers.Main) {
                            val start = System.nanoTime()
                            val copy = async(start = CoroutineStart.UNDISPATCHED) {
                                if (worker) audio.consolidate() else {
                                    val out = ShortArray(count)
                                    var offset = 0
                                    for (block in blocks) {
                                        System.arraycopy(block, 0, out, offset, block.size)
                                        offset += block.size
                                    }
                                    blocks.clear()
                                    out
                                }
                            }
                            mainUs = (System.nanoTime() - start) / 1000
                            result = copy.await()
                            readyUs = (System.nanoTime() - start) / 1000
                        }
                    }
                }
                assertEquals(count, result.size)
                for (i in result.indices) if (result[i] != sample(i)) error("Wrong sample at $i")
                report("recording_copy", "worker=$worker trial=$trial main_us=$mainUs ready_us=$readyUs " +
                    "allocated_bytes=$allocated peak_rise_bytes=$peak")
            }
        }
    }

    @Test
    fun sileroSessionFootprintAndPerFrameGrowth() {
        settle()
        val nativeBefore = Debug.getNativeHeapAllocatedSize()
        val pssBefore = Debug.getPss()
        val threadsBefore = Thread.getAllStackTraces().size
        val tasksBefore = nativeThreadCount()
        assertTrue(SileroVadRuntime.ensureLoaded(context))
        settle()
        val nativeLoaded = Debug.getNativeHeapAllocatedSize()
        val pssLoaded = Debug.getPss()
        val tasksLoaded = nativeThreadCount()

        val vad = SileroVad.createIfLoaded(VadTuning(), SileroVadRuntime.SAMPLE_RATE)
        assertNotNull(vad)
        val frame = ShortArray(SileroVadRuntime.FRAME_SAMPLES)
        var phase = 0.0
        fun fill() {
            for (i in frame.indices) {
                frame[i] = (Math.sin(phase) * 8000).toInt().toShort()
                phase += 0.07
            }
        }
        // One minute of audio, then five more, to show any per-frame growth.
        val framesPerMinute = 60 * SileroVadRuntime.SAMPLE_RATE / SileroVadRuntime.FRAME_SAMPLES
        repeat(framesPerMinute) { fill(); vad!!.accept(frame, frame.size) }
        settle()
        val nativeOneMinute = Debug.getNativeHeapAllocatedSize()
        val (javaAllocated, _) = measure {
            repeat(5 * framesPerMinute) { fill(); vad!!.accept(frame, frame.size) }
        }
        settle()
        val nativeSixMinutes = Debug.getNativeHeapAllocatedSize()
        val pssSixMinutes = Debug.getPss()

        report("allocation_footprint_silero",
            "native_before=${nativeBefore / mb}MB native_loaded=${nativeLoaded / mb}MB " +
                "native_after_1min=${nativeOneMinute / mb}MB native_after_6min=${nativeSixMinutes / mb}MB " +
                "pss_before=${pssBefore / kb}MB pss_loaded=${pssLoaded / kb}MB pss_after_6min=${pssSixMinutes / kb}MB " +
                "native_threads_before=$tasksBefore native_threads_loaded=$tasksLoaded java_threads_before=$threadsBefore " +
                "java_allocated_per_minute_of_audio=${javaAllocated / 5 / kb}KB")
        assertTrue(nativeLoaded > nativeBefore)
    }

    @Test
    fun appendingToAFullVoiceDebugLog() {
        Logger.clearEventLog(context)
        val line = "turn=12 phase=readback route=bluetooth vad=silero rms=812 floor=233 " +
            "speech_ms=4210 decode_ms=2210 heap=48/256MB native=512MB avail=2210MB low=false"
        // The Voice Debug Log keeps its newest 1,000 entries.
        repeat(1_000) { Logger.log(context, "event", "VoiceDebug", "info", "$it $line") }
        val logChars = Logger.getEventLog(context).length
        val file = org.teslasoft.assistant.preferences.logstore.DiagnosticLogs.fileOf(context, "event")

        val (allocated, peak) = measure { Logger.log(context, "event", "VoiceDebug", "info", "next $line") }
        assertEquals(1_000, Regex("VoiceDebug").findAll(Logger.getEventLog(context)).count())

        report("allocation_footprint_log_append",
            "voice_log_chars=$logChars logs_file=${file.length() / kb}KB " +
                "java_allocated_per_append=${allocated / kb}KB java_heap_peak_rise=${peak / kb}KB " +
                "allocated_per_log_char=${"%.1f".format(allocated.toDouble() / logChars)}B")
    }

    @Test
    fun savingALongChat() {
        ChatStorageAuthority.clearForTest(context)
        val id = UUID.randomUUID().toString().also(chatIds::add)
        val paragraph = "A long hands-free conversation reply with a few sentences in it. ".repeat(24) // ~1.6 KB
        val messages = ArrayList<HashMap<String, Any>>()
        repeat(MESSAGES) { i ->
            messages += hashMapOf("message" to "$i $paragraph", "isBot" to (i % 2 == 1))
        }
        val prefs = ChatPreferences.getChatPreferences()
        assertEquals(ChatStorageHealth.WriteOutcome.OK, prefs.saveChatHistory(context, id, messages, synchronous = true))
        val jsonChars = SecurePrefs.get(context, "chat_$id").getString("chat", "")!!.length

        messages += hashMapOf("message" to "one more $paragraph", "isBot" to false)
        val (allocated, peak) = measure {
            assertEquals(ChatStorageHealth.WriteOutcome.OK,
                prefs.saveChatHistory(context, id, messages, synchronous = true))
        }
        // Separate the caller-side work from the guarded save measured above.
        // The first pass assigns missing IDs, the next uses the same live rows.
        repeat(2) { pass ->
            val start = System.nanoTime()
            prefs.prepareForSave(context, id, messages)
            val prepared = System.nanoTime()
            val rows = messages.filterNot { it["imageConfirmationCard"] == true || it["imageProgressCard"] == true }
            val filtered = System.nanoTime()
            val snapshot = ChatHistoryWriteOrder.snapshotOf(rows)
            val copied = System.nanoTime()
            assertEquals(messages.size, snapshot.size)
            report("stream_snapshot_$pass", "prepareNs=${prepared - start} filterNs=${filtered - prepared} copyNs=${copied - filtered}")
        }
        report("allocation_footprint_chat_save",
            "messages=${messages.size} chat_json_chars=$jsonChars " +
                "java_allocated_per_save=${allocated / kb}KB java_heap_peak_rise=${peak / kb}KB " +
                "allocated_per_json_char=${"%.1f".format(allocated.toDouble() / jsonChars)}B")
    }

    /**
     * Request construction through the conversation's own code, as a send
     * runs it with no screen attached: the stored messages become the
     * canonical snapshot plus the new message, the conversation projection is
     * frozen, [ChatSession.buildFrozenRegularRequest] builds the provider
     * request, and its payload is measured for capacity. Text only, with
     * memory and lorebooks off and no attachments, so this is the cost of the
     * conversation itself.
     */
    @Test
    fun buildingTheRequestForALongChat() {
        val id = UUID.randomUUID().toString().also(chatIds::add)
        val paragraph = "A long hands-free conversation reply with a few sentences in it. ".repeat(24) // ~1.6 KB
        lateinit var session: ChatSession
        InstrumentationRegistry.getInstrumentation().runOnMainSync {
            session = ChatSession(context).apply {
                chatId = id
                preferences = Preferences.getPreferences(context, id)
                repeat(MESSAGES) { i ->
                    messages += hashMapOf<String, Any>(
                        "message" to "$i $paragraph",
                        "isBot" to (i % 2 == 1),
                        MessageIdentity.KEY to UUID.randomUUID().toString()
                    )
                }
            }.also(sessions::add)
        }
        val newMessage = "one more $paragraph"
        val model = "gpt-4o"

        // The same steps, in the same order, as the regular send.
        fun build() = runBlocking {
            val fullConversation = ArrayList(session.canonicalConversationSnapshot())
            fullConversation += CanonicalConversationMessage(isBot = false, text = newMessage)
            val experimental = session.experimentalModeOn()
            val canonical = ArrayList(ExperimentalMode.requestConversation(fullConversation, experimental))
            val summarizerState = session.experimentalSummarizerState(experimental)
            session.protectRequestImagePayloads(canonical)
            val projection = session.freezeConversationProjection(canonical, summarizerState, model)
            val frozen = session.buildFrozenRegularRequest(
                conversationProjection = projection,
                loreQuery = newMessage,
                selectedModel = model,
                maximumResponseTokens = 1_024
            )
            frozen to RequestCapacity.measure(frozen.payload)
        }
        build() // the first build loads classes and preferences; measure the second
        session.releaseRequestImagePayloads()
        val historyChars = session.messages.sumOf { it["message"].toString().length.toLong() } + newMessage.length
        var built: Pair<ChatActivity.FrozenRegularRequest, SerializedRequestMeasurement>? = null
        val (allocated, peak) = measureAllThreads { built = build() }
        val retained = heapInUseAfterSettling() - lastBase
        val (frozen, measurement) = built!!
        session.releaseRequestImagePayloads()
        // Every stored message and the new one reached the request, newest last.
        assertTrue(frozen.request.messages.size >= MESSAGES + 1)
        assertEquals(frozen.request.messages.size, frozen.payload.frozenMessages.size)
        assertEquals(newMessage, frozen.request.messages.last().content)

        report("allocation_footprint_request_build",
            "messages=${frozen.request.messages.size} history_chars=$historyChars " +
                "request_chars=${measurement.requestCharacters} request_utf8=${measurement.serializedUtf8Bytes / kb}KB " +
                "java_allocated_per_request=${allocated / kb}KB java_heap_peak_rise=${peak / kb}KB " +
                "java_heap_retained_by_request=${retained / kb}KB " +
                "allocated_per_history_char=${"%.1f".format(allocated.toDouble() / historyChars)}B")
    }

    /**
     * Like [measure], but counts every thread's allocations, because request
     * construction moves to the IO dispatcher part way. Other threads of the
     * test process are counted too; they are idle during the measurement.
     */
    private fun measureAllThreads(work: () -> Unit): Pair<Long, Long> {
        settle()
        val runtime = Runtime.getRuntime()
        val base = runtime.totalMemory() - runtime.freeMemory()
        lastBase = base
        val peak = AtomicLong(base)
        val running = AtomicBoolean(true)
        val sampler = Thread {
            while (running.get()) {
                peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory(), ::maxOf)
                Thread.sleep(1)
            }
        }.apply { start() }
        Debug.startAllocCounting()
        Debug.resetGlobalAllocSize()
        try {
            work()
        } finally {
            lastAllocated = Debug.getGlobalAllocSize().toLong()
            Debug.stopAllocCounting()
            running.set(false)
            sampler.join()
        }
        return lastAllocated to (peak.get() - base)
    }

    private var lastBase = 0L

    private fun heapInUseAfterSettling(): Long {
        settle()
        val runtime = Runtime.getRuntime()
        return runtime.totalMemory() - runtime.freeMemory()
    }

    /** Bytes this thread allocated during [work], and the highest rise in Java heap in use. */
    private fun measure(work: () -> Unit): Pair<Long, Long> {
        settle()
        val runtime = Runtime.getRuntime()
        val base = runtime.totalMemory() - runtime.freeMemory()
        val peak = AtomicLong(base)
        val running = AtomicBoolean(true)
        val sampler = Thread {
            while (running.get()) {
                peak.accumulateAndGet(runtime.totalMemory() - runtime.freeMemory(), ::maxOf)
                Thread.sleep(1)
            }
        }.apply { start() }
        Debug.startAllocCounting()
        Debug.resetThreadAllocSize()
        try {
            work()
        } finally {
            val allocated = Debug.getThreadAllocSize().toLong()
            Debug.stopAllocCounting()
            running.set(false)
            sampler.join()
            lastAllocated = allocated
        }
        return lastAllocated to (peak.get() - base)
    }

    private var lastAllocated = 0L

    private fun nativeThreadCount(): Int =
        File("/proc/self/task").list()?.size ?: -1

    private fun settle() {
        repeat(2) { Runtime.getRuntime().gc(); System.runFinalization() }
    }

    private fun report(key: String, value: String) {
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply { putString(key, value) })
    }

    private companion object {
        const val MESSAGES = 600
    }
}
