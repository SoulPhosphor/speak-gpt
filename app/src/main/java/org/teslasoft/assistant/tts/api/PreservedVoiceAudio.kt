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

import android.content.Context
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest

/**
 * The most recent paid API voice audio, kept so the same reply can be heard
 * again without another synthesis: when an interrupted hands-free readback
 * is recovered, or when the reply's speaker button is pressed.
 *
 * One file only, replaced by the next synthesis kept here and deleted with
 * its chat. It lives in the app's private internal storage (files/), which
 * Android keeps from other apps and encrypts with the device's storage
 * encryption; it is not encrypted by the app the way chat text is.
 *
 * It is reused only when it is proven to be the same speech: the same chat
 * and message, the same spoken text, and the same voice source, voice,
 * model, routing settings and speech endpoint address. No credential is
 * stored or part of the proof.
 */
object PreservedVoiceAudio {

    /** The reply the audio belongs to. */
    data class Owner(val chatId: String, val messageId: String)

    /** What the kept audio is: its owner and the proof that it is still the same speech. */
    data class Record(
        val owner: Owner,
        val textFingerprint: String,
        val speechFingerprint: String,
        val extension: String,
        val positionMs: Int,
        val audioId: String = "",
        val playbackId: String? = null
    ) {
        fun encode(): String = JSONObject().apply {
            put("version", VERSION)
            put("chatId", owner.chatId)
            put("messageId", owner.messageId)
            put("textFingerprint", textFingerprint)
            put("speechFingerprint", speechFingerprint)
            put("extension", extension)
            put("positionMs", positionMs)
            put("audioId", audioId)
        }.toString()

        /** Whether this audio is [owner]'s reply, spoken from [text] with the speech settings [speech]. */
        fun matches(owner: Owner, text: String, speech: String): Boolean =
            this.owner == owner && textFingerprint == fingerprint(text) && speechFingerprint == speech

        companion object {
            fun decode(raw: String?): Record? {
                if (raw.isNullOrBlank()) return null
                return try {
                    val root = JSONObject(raw)
                    if (root.optInt("version") != VERSION) return null
                    Record(
                        owner = Owner(root.getString("chatId"), root.getString("messageId")),
                        textFingerprint = root.getString("textFingerprint"),
                        speechFingerprint = root.getString("speechFingerprint"),
                        extension = root.getString("extension"),
                        positionMs = root.optInt("positionMs").coerceAtLeast(0),
                        audioId = root.optString("audioId")
                    )
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    private const val VERSION = 1
    private const val DIR = "preserved_voice_audio"
    private const val RECORD = "record.json"
    private val lock = Any()
    private var generation = 0L
    fun generation(): Long = synchronized(lock) { generation }
    private var playbackLease: Pair<String, String>? = null
    private val deletedChats = HashSet<String>()

    fun fingerprint(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    /**
     * What makes two syntheses of the same text the same speech: the voice
     * target (endpoint, model, routing settings, source and voice) and the
     * speech endpoint's address. The API key is never part of it.
     */
    fun speechFingerprint(source: ResolvedTtsSource): String =
        fingerprint(listOf(
            source.target.toString(),
            source.endpoint.id,
            source.endpoint.baseUrl,
            source.endpoint.speechPath
        ).joinToString("\u0000"))

    private fun dir(context: Context) = File(context.applicationContext.filesDir, DIR)

    fun record(context: Context): Record? = synchronized(lock) {
        try { Record.decode(android.util.AtomicFile(File(dir(context), RECORD)).openRead().bufferedReader().use { it.readText() }) } catch (_: Exception) { null }
    }

    /** The kept audio file for [record], when it is on disk. */
    fun audioFile(context: Context, record: Record): File? =
        File(dir(context), if (record.audioId.isEmpty()) "audio.${record.extension}" else "audio.${record.audioId}.${record.extension}").takeIf { it.isFile && it.length() > 0 }

    /** The kept audio when it is [owner]'s reply spoken from [text] with [speech]; null otherwise. */
    fun matching(context: Context, owner: Owner, text: String, speech: String): Pair<Record, File>? = synchronized(lock) {
        if (owner.chatId in deletedChats) return null
        val record = record(context)?.takeIf { it.matches(owner, text, speech) } ?: return null
        val file = audioFile(context, record) ?: return null
        record to file
    }

    /**
     * Keeps [bytes] as the most recent audio, replacing the previous one.
     * Written to a new file first, so a failure leaves the previous audio as
     * it was. Returns the kept file, or null when it could not be kept.
     */
    fun keep(context: Context, owner: Owner, text: String, speech: String, extension: String, bytes: ByteArray, expectedGeneration: Long = generation()): File? = synchronized(lock) {
        if (expectedGeneration != generation || owner.chatId in deletedChats) return null
        val folder = dir(context).apply { mkdirs() }
        val id = java.util.UUID.randomUUID().toString()
        val ext = extension.removePrefix(".").takeIf { it.matches(Regex("[a-zA-Z0-9]+")) } ?: "audio"
        val staged = File(folder, "audio.$id.$ext.new")
        val target = File(folder, "audio.$id.$ext")
        try {
            staged.writeBytes(bytes)
            java.nio.file.Files.move(staged.toPath(), target.toPath(), java.nio.file.StandardCopyOption.ATOMIC_MOVE)
            val next = Record(owner, fingerprint(text), speech, ext, 0, id)
            if (!writeRecord(context, next)) { target.delete(); return null }
            playbackLease = null
            folder.listFiles()?.forEach { if (it.name.startsWith("audio.") && it != target) it.delete() }
            target
        } catch (_: Exception) { staged.delete(); target.delete(); null }
    }
    /** Playback has immutable bytes even when another chat replaces the latest paid audio. */
    fun playbackCopy(context: Context, owner: Owner, text: String, speech: String, resume: Boolean, expectedGeneration: Long = generation()): Pair<Record, File>? = synchronized(lock) {
        if (generation != expectedGeneration) return null
        val (record, audio) = matching(context, owner, text, speech) ?: return null
        val copy = File.createTempFile("tts-playback-", ".${record.extension}", context.cacheDir)
        try {
            audio.copyTo(copy, overwrite = true)
            val lease = java.util.UUID.randomUUID().toString()
            playbackLease = record.audioId to lease
            val playing = record.copy(positionMs = if (resume) record.positionMs else 0, playbackId = lease)
            if (!resume) writeRecord(context, playing)
            playing to copy
        } catch (_: Exception) { copy.delete(); null }
    }
    fun savePosition(context: Context, owner: Owner, positionMs: Int, audioId: String? = null, playbackId: String? = null): Unit = synchronized(lock) {
        val record = record(context)?.takeIf { it.owner == owner && (audioId == null || it.audioId == audioId) } ?: return
        if (playbackId != null && playbackLease != (record.audioId to playbackId)) return
        if (record.positionMs == positionMs) return
        writeRecord(context, record.copy(positionMs = positionMs.coerceAtLeast(0)))
    }
    fun chatsDeleted(context: Context, chatIds: Set<String>) = synchronized(lock) {
        deletedChats.addAll(chatIds)
        val record = record(context) ?: return
        if (record.owner.chatId in chatIds) { playbackLease = null; dir(context).deleteRecursively() }
    }
    fun chatSetReplaced(context: Context) = synchronized(lock) {
        generation++
        playbackLease = null
        deletedChats.clear()
        dir(context).deleteRecursively()
        Unit
    }
    private fun writeRecord(context: Context, record: Record): Boolean {
        dir(context).mkdirs()
        val file = android.util.AtomicFile(File(dir(context), RECORD))
        var stream: java.io.FileOutputStream? = null
        return try {
            stream = file.startWrite()
            stream.write(record.encode().toByteArray(Charsets.UTF_8))
            file.finishWrite(stream)
            true
        } catch (_: Exception) { stream?.let { file.failWrite(it) }; false }
    }
}
