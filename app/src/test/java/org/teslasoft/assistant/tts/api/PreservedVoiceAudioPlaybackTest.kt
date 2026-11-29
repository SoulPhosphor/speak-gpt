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

package org.teslasoft.assistant.tts.api

import android.app.Application
import android.content.Context
import android.media.MediaPlayer
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import org.teslasoft.assistant.preferences.dto.ApiEndpointObject
import org.teslasoft.assistant.preferences.tts.SavedTtsSource
import org.teslasoft.assistant.preferences.tts.TtsRoutingSettings
import java.io.File

/**
 * The most recent paid API voice audio is kept for its reply and played
 * again without another synthesis or charge while it is still the same
 * speech; recovery plays only that audio, from where it stopped.
 */
@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [28], application = Application::class)
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
class PreservedVoiceAudioPlaybackTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val endpoint = ApiEndpointObject("Speech", "https://speech.example/v1/", "key", id = "ep")
    private var source = SavedTtsSource("saved", "ep", "model", TtsRoutingSettings())
    private val requests = mutableListOf<okhttp3.Request>()
    private val charges = mutableListOf<TtsBilledSynthesis>()
    private val players = mutableListOf<Player>()
    private val playbacks = mutableListOf<TtsPlayback>()
    private val reply = PreservedVoiceAudio.Owner("chat-" + java.util.UUID.randomUUID(), "reply-1")

    @Before fun clean() { File(context.filesDir, "preserved_voice_audio").deleteRecursively() }
    @After fun shutdown() { playbacks.forEach { it.shutdown() } }

    private fun playback() = TtsPlayback(context,
        TtsSourceResolver({ Result.success(listOf(source)) }, { listOf(endpoint) }),
        TtsSpeechTransport(object : TtsHttpExecutor {
            override fun execute(endpoint: TtsEndpoint, target: TtsTarget, operation: TtsOperation,
                request: okhttp3.Request, token: TtsRequestToken): TtsHttpResponse {
                requests += request
                return TtsHttpResponse(200, byteArrayOf(73, 68, 51, 4, requests.size.toByte()), "audio/mpeg", "gen-${requests.size}")
            }
        }), Dispatchers.Unconfined, Dispatchers.Unconfined,
        { Player().also(players::add) }).also(playbacks::add)

    private fun play(
        playback: TtsPlayback, text: String, owner: PreservedVoiceAudio.Owner? = reply,
        onlyPreserved: Boolean = false, unavailable: () -> Unit = {}
    ) = playback.play(source.sourceId, "voice", text, TtsOperation.SPEECH,
        onFailure = { throw AssertionError("failed: $it") }, onSynthesized = { charges += it },
        preserveFor = owner, onlyPreserved = onlyPreserved, onUnavailable = unavailable)

    @Test fun theSpeakerButtonReplaysTheSameReplyFromThePreservedAudioWithoutAnotherCharge() {
        val playback = playback()
        play(playback, "The reply.")
        assertEquals(1, requests.size)
        val kept = PreservedVoiceAudio.audioFile(context, PreservedVoiceAudio.record(context)!!)!!
        val firstCopy = players.single().path
        assertFalse(firstCopy.contains("preserved_voice_audio"))
        play(playback, "The reply.")
        assertEquals("no second synthesis", 1, requests.size)
        assertEquals("no second charge", 1, charges.size)
        assertNotEquals(firstCopy, players.last().path)
        assertTrue("the preserved audio is kept after playing", kept.isFile)
    }

    @Test fun aChangedReplyOrVoiceSynthesizesAgainAndReplacesTheOlderAudio() {
        val playback = playback()
        play(playback, "The reply.")
        val first = File(players.last().path)
        play(playback, "The reply, edited.")
        assertEquals(2, requests.size)
        source = SavedTtsSource("saved", "ep", "another-model", TtsRoutingSettings())
        play(playback, "The reply, edited.")
        assertEquals("another model is another speech", 3, requests.size)
        val files = File(context.filesDir, "preserved_voice_audio").listFiles()!!.filter { it.name.startsWith("audio.") }
        assertEquals("only the newest audio is kept", 1, files.size)
        assertEquals(PreservedVoiceAudio.fingerprint("The reply, edited."), PreservedVoiceAudio.record(context)!!.textFingerprint)
        assertTrue(first.path == files.single().path || !first.exists() || first.readBytes().last() == 3.toByte())
    }

    @Test fun speechThatIsNotAReplysIsNeverKept() {
        play(playback(), "An announcement.", owner = null)
        assertNull(PreservedVoiceAudio.record(context))
        assertFalse(File(players.single().path).path.contains("preserved_voice_audio"))
    }

    @Test fun recoveryPlaysOnlyThePreservedAudioFromWhereItStopped() {
        val playback = playback()
        play(playback, "The reply.")
        PreservedVoiceAudio.savePosition(context, reply, 2_400)
        play(playback, "The reply.", onlyPreserved = true)
        val player = players.last()
        player.prepared!!.onPrepared(player)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(2_400, player.seekedTo)
        assertEquals(1, requests.size)
        assertEquals(1, charges.size)
    }

    @Test fun recoveryWithoutMatchingAudioSkipsTheReadbackAndNeverPaysForANewOne() {
        val playback = playback()
        var skipped = 0
        play(playback, "Never synthesized.", onlyPreserved = true, unavailable = { skipped++ })
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals(1, skipped)
        assertTrue(requests.isEmpty())
        assertTrue(charges.isEmpty())
        play(playback, "The reply.")
        source = SavedTtsSource("saved", "ep", "another-model", TtsRoutingSettings())
        play(playback, "The reply.", onlyPreserved = true, unavailable = { skipped++ })
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        assertEquals("the voice settings changed: skipped", 2, skipped)
        assertEquals(1, requests.size)
    }

    @Test fun deletingTheChatDeletesItsPreservedAudio() {
        play(playback(), "The reply.")
        val kept = PreservedVoiceAudio.audioFile(context, PreservedVoiceAudio.record(context)!!)!!
        PreservedVoiceAudio.chatsDeleted(context, setOf("another-chat"))
        assertTrue(kept.isFile)
        PreservedVoiceAudio.chatsDeleted(context, setOf(reply.chatId))
        assertFalse(kept.exists())
        assertNull(PreservedVoiceAudio.record(context))
    }

    @Test fun theApiKeyIsNeverPartOfWhatIsKept() {
        play(playback(), "The reply.")
        val record = File(context.filesDir, "preserved_voice_audio/record.json").readText()
        assertFalse(record.contains("key"))
        assertNotEquals("", record)
    }

    @Test fun anotherChatsNewAudioCannotChangeBytesAlreadyHandedToPlayback() {
        val owner = PreservedVoiceAudio.Owner("first", "reply")
        PreservedVoiceAudio.keep(context, owner, "text", "voice", "mp3", byteArrayOf(1, 2, 3))
        val playing = PreservedVoiceAudio.playbackCopy(context, owner, "text", "voice", false)!!
        PreservedVoiceAudio.keep(context, PreservedVoiceAudio.Owner("second", "reply"), "different", "voice", "mp3", byteArrayOf(7, 8, 9))
        assertTrue(playing.second.readBytes().contentEquals(byteArrayOf(1, 2, 3))); playing.second.delete()
    }
    @Test fun anOlderPlaybackCannotOverwriteTheNewPlaybacksRecoveryPosition() {
        PreservedVoiceAudio.keep(context, reply, "text", "voice", "mp3", byteArrayOf(1))
        val first = PreservedVoiceAudio.playbackCopy(context, reply, "text", "voice", false)!!
        val next = PreservedVoiceAudio.playbackCopy(context, reply, "text", "voice", false)!!
        PreservedVoiceAudio.savePosition(context, reply, 50, next.first.audioId, next.first.playbackId)
        PreservedVoiceAudio.savePosition(context, reply, 800, first.first.audioId, first.first.playbackId)
        assertEquals(50, PreservedVoiceAudio.record(context)!!.positionMs); first.second.delete(); next.second.delete()
    }
    @Test fun aSynthesisThatStartedBeforeRestoreCannotRecreateTheOldAudio() {
        val generation = PreservedVoiceAudio.generation(); PreservedVoiceAudio.chatSetReplaced(context)
        assertNull(PreservedVoiceAudio.keep(context, reply, "old", "voice", "mp3", byteArrayOf(1), generation)); assertNull(PreservedVoiceAudio.record(context))
    }

    private class Player : MediaPlayer() {
        var path = ""
        var prepared: OnPreparedListener? = null
        var seekedTo = -1
        override fun setDataSource(path: String) { this.path = path }
        override fun prepareAsync() = Unit
        override fun start() = Unit
        override fun release() = Unit
        override fun isPlaying(): Boolean = false
        override fun getDuration(): Int = 10_000
        override fun seekTo(msec: Int) { seekedTo = msec }
        override fun setOnErrorListener(listener: OnErrorListener?) = Unit
        override fun setOnPreparedListener(listener: OnPreparedListener?) { prepared = listener }
        override fun setOnCompletionListener(listener: OnCompletionListener?) = Unit
    }
}
