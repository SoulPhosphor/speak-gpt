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

package org.teslasoft.assistant.stt

import android.os.Bundle
import android.os.Debug
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.material.materialswitch.MaterialSwitch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.teslasoft.assistant.R
import org.teslasoft.assistant.preferences.Preferences
import org.teslasoft.assistant.ui.activities.ChatSession
import org.teslasoft.assistant.ui.activities.ChatSessionRegistry
import org.teslasoft.assistant.ui.activities.VoiceAdvancedSettingsActivity
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicLong

/**
 * Runs the real Whisper model through the app's own native library on
 * Android's allocator and measures what a transcription leaves behind.
 *
 * The weights stay loaded for the model's life; the working state
 * (attention caches and compute buffers) is built for each transcription and
 * freed before it returns. So after every transcription, including one that
 * was stopped, live native memory must be back where it was after loading,
 * while during a transcription it rises by the working state's size. A kept
 * working state would instead stay allocated between transcriptions.
 *
 * Android Checks provides the model and a recorded clip in
 * `files/whisper-validation`; a missing file fails the test.
 */
@RunWith(AndroidJUnit4::class)
class LocalWhisperWorkingMemoryInstrumentedTest {

    private val mb = 1024L * 1024L

    @Test
    fun theWorkingStateIsFreedAfterEveryTranscriptionIncludingAStoppedOne() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = File(context.filesDir, "whisper-validation")
        val modelFile = File(fixtures, MODEL_FILE)
        val clipFile = File(fixtures, CLIP_FILE)
        assertTrue("Missing model fixture $modelFile", modelFile.isFile && modelFile.canRead())
        assertTrue("Missing audio fixture $clipFile", clipFile.isFile && clipFile.canRead())
        assertTrue("The Whisper library did not load", LocalWhisperNative.ensureLoaded())

        val clip = readPcm16Wav(clipFile)
        val audio = RecordingSamples()
        for (at in clip.indices step 4093) {
            val block = clip.copyOfRange(at, minOf(at + 4093, clip.size))
            audio.append(block, block.size)
        }
        val rebuilt = kotlinx.coroutines.runBlocking { audio.consolidate() }
        org.junit.Assert.assertArrayEquals(clip, rebuilt)
        val longClip = clip + ShortArray(16_000) + clip
        val report = StringBuilder()

        settle()
        val beforeLoad = Debug.getNativeHeapAllocatedSize()
        val pssBeforeLoad = Debug.getPss()
        val handle = LocalWhisperNative.initContextNative(modelFile.absolutePath)
        assertNotEquals("The model did not load", 0L, handle)
        try {
            settle()
            val loaded = Debug.getNativeHeapAllocatedSize()
            val pssLoaded = Debug.getPss()
            report.append("model=$MODEL_FILE native_before_load=${beforeLoad / mb}MB ")
                .append("native_loaded=${loaded / mb}MB pss_before_load=${pssBeforeLoad / 1024}MB ")
                .append("pss_loaded=${pssLoaded / 1024}MB")

            val afterTurns = ArrayList<Long>()
            var reference: String? = null
            for (turn in 1..TURNS) {
                val noContext = turn % 2 == 1
                val run = transcribe(handle, if (turn <= 2) clip else rebuilt, noContext = noContext, stopAfterMs = null)
                assertEquals("turn $turn", WhisperNativeResult.Status.SUCCESS, run.result.status)
                assertTrue("turn $turn transcribed \"${run.result.text}\"",
                    normalized(run.result.text).contains(EXPECTED_WORDS))
                if (noContext) {
                    // Whisper can insert commas between words even with sample-identical input.
                    // Keep the raw fixture output visible and compare the entire transcript.
                    val transcript = requireNotNull(run.result.text)
                    report.append("\nturn=$turn fixture_transcript=$transcript")
                    val comparable = transcript.replace(", ", " ")
                    if (reference == null) reference = comparable
                    else assertEquals("Same speech without previous context", reference, comparable)
                }
                afterTurns += run.nativeAfter
                report.append("\nturn=$turn context=${!noContext} build_ms=${run.result.stateBuildMs} ")
                    .append("inference_ms=${run.result.inferenceMs} native_peak=${run.nativePeak / mb}MB ")
                    .append("native_after=${run.nativeAfter / mb}MB pss_after=${run.pssAfterKb / 1024}MB")
                assertTrue("turn $turn: the working state was never built (peak ${run.nativePeak / mb}MB)",
                    run.nativePeak - loaded >= MIN_WORKING_STATE)
                assertTrue("turn $turn kept ${(run.nativeAfter - loaded) / mb}MB after it finished",
                    run.nativeAfter - loaded <= TOLERANCE)
            }
            assertTrue("native memory grew from turn to turn: ${afterTurns.map { it / mb }}",
                afterTurns.last() - afterTurns.first() <= TOLERANCE)

            val stopped = transcribe(handle, longClip, noContext = false, stopAfterMs = STOP_AFTER_MS)
            assertEquals(WhisperNativeResult.Status.ABORTED, stopped.result.status)
            report.append("\nstopped build_ms=${stopped.result.stateBuildMs} native_peak=${stopped.nativePeak / mb}MB ")
                .append("native_after=${stopped.nativeAfter / mb}MB")
            assertTrue("the stopped transcription kept ${(stopped.nativeAfter - loaded) / mb}MB",
                stopped.nativeAfter - loaded <= TOLERANCE)

            val afterStop = transcribe(handle, clip, noContext = false, stopAfterMs = null)
            assertEquals(WhisperNativeResult.Status.SUCCESS, afterStop.result.status)
            assertTrue(normalized(afterStop.result.text).contains(EXPECTED_WORDS))
        } finally {
            LocalWhisperNative.releaseContextNative(handle)
        }
        settle()
        val released = Debug.getNativeHeapAllocatedSize()
        report.append("\nnative_after_release=${released / mb}MB pss_after_release=${Debug.getPss() / 1024}MB")
        InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
            putString("whisper_working_memory", report.toString())
        })
        assertTrue("releasing the model kept ${(released - beforeLoad) / mb}MB",
            released - beforeLoad <= TOLERANCE)
    }

    private class Run(val result: WhisperNativeResult, val nativePeak: Long, val nativeAfter: Long, val pssAfterKb: Long)

    /** One transcription with the app's default decoding, sampling live native memory throughout. */
    private fun transcribe(handle: Long, pcm: ShortArray, noContext: Boolean, stopAfterMs: Long?): Run {
        val peak = AtomicLong(Debug.getNativeHeapAllocatedSize())
        val running = AtomicBoolean(true)
        val sampler = Thread {
            while (running.get()) {
                peak.accumulateAndGet(Debug.getNativeHeapAllocatedSize(), ::maxOf)
                Thread.sleep(SAMPLE_MS)
            }
        }.apply { start() }
        val out = WhisperNativeResult.newOutArray()
        LocalWhisperNative.clearAbortNative()
        val stopper = stopAfterMs?.let { delay ->
            Thread { Thread.sleep(delay); LocalWhisperNative.signalAbortNative() }.apply { start() }
        }
        val text = LocalWhisperNative.transcribeNative(handle, pcm, 16_000, "en", true, 5, 0f,
            true, false, noContext, "", out)
        stopper?.join()
        LocalWhisperNative.clearAbortNative()
        running.set(false)
        sampler.join()
        settle()
        val result = WhisperNativeResult.read(out, text)
        val perf = result.performance
        for ((name, value) in listOf(
            "mel" to perf.melMs, "encode" to perf.encodeMs, "tokenDecode" to perf.tokenDecodeMs,
            "batchDecode" to perf.batchDecodeMs, "promptDecode" to perf.promptDecodeMs,
            "search" to perf.searchMs, "fallbackRetries" to perf.fallbackRetries, "processCpu" to perf.processCpuMs
        )) {
            assertTrue("JNI did not return a valid $name measurement", value != null && value >= 0)
        }
        return Run(result, peak.get(),
            Debug.getNativeHeapAllocatedSize(), Debug.getPss())
    }

    /** Lets Java-side garbage that holds native memory go before a reading. */
    @Test fun retryNeverTakesOverAnotherRecordingOrTranscription() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        instrumentation.runOnMainSync {
            val owner = ChatSession(instrumentation.targetContext).apply { chatId = "voice-owner" }
            val retry = ChatSession(instrumentation.targetContext).apply { chatId = "voice-retry" }
            try {
                ChatSessionRegistry.microphoneWanted(owner)
                owner.isRecording = true
                org.junit.Assert.assertFalse(ChatSessionRegistry.claimForRetry(retry))
                owner.isRecording = false
                owner.transcriptionInProgress = true
                org.junit.Assert.assertFalse(ChatSessionRegistry.claimForRetry(retry))
                assertTrue(ChatSessionRegistry.ownsMicrophone(owner))
                owner.transcriptionInProgress = false
                assertTrue(ChatSessionRegistry.claimForRetry(retry))
                retry.transcriptionInProgress = true
                org.junit.Assert.assertFalse(ChatSessionRegistry.claimForRetry(retry))
                retry.close()
                org.junit.Assert.assertFalse(ChatSessionRegistry.claimForRetry(retry))
            } finally {
                owner.close()
                retry.close()
            }
        }
    }

    @Test fun failedRetryReturnsTheSameAudioAndDoesNotOpenTheMicrophone() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val engine = LocalWhisperEngine.get()
        val input = ShortArray(16_001) { it.toShort() }
        val blocks = RecordingSamples().apply { append(input, input.size) }
        val recording = StoppedRecording(blocks, 2, 0)
        kotlinx.coroutines.runBlocking {
            repeat(2) {
                val result = engine.retryTranscription(context, "missing-test-model", recording) {
                    error("A missing model should not start decoding")
                }
                assertTrue(result is LocalWhisperTranscription.Failed)
                val failure = result as LocalWhisperTranscription.Failed
                assertEquals("unknown-model", failure.failure.outcome)
                org.junit.Assert.assertSame(recording, failure.recording)
                org.junit.Assert.assertArrayEquals(input, recording.samples())
                org.junit.Assert.assertFalse(engine.isRecording())
                org.junit.Assert.assertFalse(WhisperActivity.shared.whisperActive)
            }
        }
    }

    @Test fun recordedSpeechThroughTimedWindowsAndWholeTurn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val fixtures = File(context.filesDir, "whisper-validation")
        assertTrue(LocalWhisperNative.ensureLoaded())
        val clip = readPcm16Wav(File(fixtures, CLIP_FILE))
        val pcm = clip + ShortArray(16000) + clip + ShortArray(16000) + clip
        val handle = LocalWhisperNative.initContextNative(File(fixtures, MODEL_FILE).absolutePath)
        assertNotEquals(0L, handle)
        try {
            LocalWhisperNative.clearAbortNative()
            fun decode(samples: ShortArray, tokens: IntArray?): String {
                val out = WhisperNativeResult.newOutArray()
                val text = LocalWhisperNative.transcribeNative(handle, samples, 16000, "en",
                    true, 5, 0f, true, false, true, "", out, tokens)
                assertEquals(WhisperNativeResult.Status.SUCCESS, WhisperNativeResult.read(out, text).status)
                return requireNotNull(text)
            }
            val start = android.os.SystemClock.elapsedRealtime()
            val whole = decode(pcm, null)
            val baseline = android.os.SystemClock.elapsedRealtime() - start
            assertTrue(normalized(whole).contains(EXPECTED_WORDS))
            val audio = RecordingSamples()
            val windows = SpeechWindows()
            val timed: suspend (ShortArray, Int) -> SpeechWindows.Piece = { samples, offset ->
                val tokens = IntArray(2048)
                val text = decode(samples, tokens)
                checkNotNull(SpeechWindows.Piece.from(text, tokens, offset)) { "Missing window token times" }
            }
            kotlinx.coroutines.runBlocking {
                // Combined retries cross Whisper's internal 30-second boundary.
                // Their word positions must still use one original sample clock.
                val pairStart = 7 * SpeechWindows.SECOND
                val combined = timed(pcm, pairStart)
                assertTrue(combined.marks.first().sample >= pairStart)
                assertTrue("Combined decode lost its final timestamps",
                    combined.marks.last().sample > pairStart + SpeechWindows.WINDOW)
                assertTrue(normalized(combined.text).contains(EXPECTED_WORDS))
                audio.append(pcm, SpeechWindows.WINDOW)
                windows.process(audio, false, timed)
                assertEquals(1, windows.windows)
                val tail = pcm.copyOfRange(SpeechWindows.WINDOW, pcm.size)
                audio.append(tail, tail.size)
                val stop = android.os.SystemClock.elapsedRealtime()
                val joined = windows.process(audio, true, timed)
                val delivered = joined ?: decode(audio.consolidate(), null)
                val elapsed = android.os.SystemClock.elapsedRealtime() - stop
                val words = normalized(delivered)
                assertTrue(words.contains(EXPECTED_WORDS))
                if (joined != null) {
                    assertEquals("Lost or repeated phrase at a join",
                        normalized(whole).split(EXPECTED_WORDS).size, words.split(EXPECTED_WORDS).size)
                }
                InstrumentationRegistry.getInstrumentation().sendStatus(0, Bundle().apply {
                    putString("whisper_windows", "wholeMs=$baseline stopMs=$elapsed windows=${windows.windows} " +
                        "recovery=${windows.failure} whole=${normalized(whole)} delivered=$words")
                })
            }
        } finally {
            LocalWhisperNative.releaseContextNative(handle)
        }
    }

    @Test fun punctuationGuidanceToggleInflatesAndPersistsInAdvancedVoiceSettings() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val prefs = Preferences.getPreferences(context, "")
        val original = prefs.getWhisperPunctuationGuidance()
        try {
            prefs.setWhisperPunctuationGuidance(true)
            ActivityScenario.launch(VoiceAdvancedSettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val toggle = activity.findViewById<MaterialSwitch>(R.id.switch_punctuation_guidance)
                    assertNotNull("switch_punctuation_guidance did not inflate", toggle)
                    assertTrue("Punctuation guidance should start checked", toggle.isChecked)
                    toggle.performClick()
                    assertFalse("Toggling off should uncheck the switch", toggle.isChecked)
                }
            }
            assertFalse(
                "Toggling off should persist whisper_punctuation_guidance=false",
                prefs.getWhisperPunctuationGuidance()
            )
            ActivityScenario.launch(VoiceAdvancedSettingsActivity::class.java).use { scenario ->
                scenario.onActivity { activity ->
                    val toggle = activity.findViewById<MaterialSwitch>(R.id.switch_punctuation_guidance)
                    assertNotNull("switch_punctuation_guidance did not inflate on reopen", toggle)
                    assertFalse("Reopening should preserve unchecked state", toggle.isChecked)
                    toggle.performClick()
                    assertTrue("Toggling back on should re-check the switch", toggle.isChecked)
                }
            }
            assertTrue(
                "Toggling back on should persist whisper_punctuation_guidance=true",
                prefs.getWhisperPunctuationGuidance()
            )
        } finally {
            prefs.setWhisperPunctuationGuidance(original)
        }
    }

    private fun settle() {
        repeat(2) { Runtime.getRuntime().gc(); System.runFinalization() }
    }

    private fun normalized(text: String?): String =
        (text ?: "").lowercase().replace(Regex("[^a-z ]"), "").replace(Regex(" +"), " ")

    private fun readPcm16Wav(file: File): ShortArray {
        val bytes = ByteBuffer.wrap(file.readBytes()).order(ByteOrder.LITTLE_ENDIAN)
        var at = 12
        while (at + 8 <= bytes.limit()) {
            val id = String(ByteArray(4) { bytes.get(at + it) }, Charsets.US_ASCII)
            val size = bytes.getInt(at + 4)
            if (id == "data") return ShortArray(size / 2) { bytes.getShort(at + 8 + it * 2) }
            at += 8 + size
        }
        error("No audio data in $file")
    }

    private companion object {
        const val MODEL_FILE = "ggml-tiny.en.bin"
        const val CLIP_FILE = "jfk.wav"
        const val EXPECTED_WORDS = "ask not what your country can do for you"
        const val TURNS = 4
        const val SAMPLE_MS = 5L
        const val STOP_AFTER_MS = 400L
        // Smaller than any working state of a beam-5 run, larger than allocator noise.
        const val MIN_WORKING_STATE = 32L * 1024 * 1024
        const val TOLERANCE = 12L * 1024 * 1024
    }
}
