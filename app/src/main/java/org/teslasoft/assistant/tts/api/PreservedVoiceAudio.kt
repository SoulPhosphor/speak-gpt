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
        val positionMs: Int
    ) {
        fun encode(): String = JSONObject().apply {
            put("version", VERSION)
            put("chatId", owner.chatId)
            put("messageId", owner.messageId)
            put("textFingerprint", textFingerprint)
            put("speechFingerprint", speechFingerprint)
            put("extension", extension)
            put("positionMs", positionMs)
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
                        positionMs = root.optInt("positionMs").coerceAtLeast(0)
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
        try { Record.decode(File(dir(context), RECORD).takeIf { it.isFile }?.readText()) } catch (_: Exception) { null }
    }

    /** The kept audio file for [record], when it is on disk. */
    fun audioFile(context: Context, record: Record): File? =
        File(dir(context), "audio.${record.extension}").takeIf { it.isFile && it.length() > 0 }

    /** The kept audio when it is [owner]'s reply spoken from [text] with [speech]; null otherwise. */
    fun matching(context: Context, owner: Owner, text: String, speech: String): Pair<Record, File>? = synchronized(lock) {
        val record = record(context)?.takeIf { it.matches(owner, text, speech) } ?: return null
        val file = audioFile(context, record) ?: return null
        record to file
    }

    /**
     * Keeps [bytes] as the most recent audio, replacing the previous one.
     * Written to a new file first, so a failure leaves the previous audio as
     * it was. Returns the kept file, or null when it could not be kept.
     */
    fun keep(context: Context, owner: Owner, text: String, speech: String, extension: String, bytes: ByteArray): File? =
        synchronized(lock) {
            try {
                val ext = extension.removePrefix(".").ifBlank { "audio" }
                val folder = dir(context).apply { mkdirs() }
                val staged = File(folder, "audio.$ext.new")
                staged.writeBytes(bytes)
                folder.listFiles()?.forEach { if (it.name.startsWith("audio.") && it != staged) it.delete() }
                val target = File(folder, "audio.$ext")
                if (!staged.renameTo(target)) { staged.delete(); return null }
                val record = Record(owner, fingerprint(text), speech, ext, 0)
                writeRecord(context, record)
                target
            } catch (_: Exception) {
                null
            }
        }

    /** How far the kept audio was played, for an interrupted readback to continue from. */
    fun savePosition(context: Context, owner: Owner, positionMs: Int) = synchronized(lock) {
        val record = record(context)?.takeIf { it.owner == owner } ?: return
        if (record.positionMs == positionMs) return
        writeRecord(context, record.copy(positionMs = positionMs.coerceAtLeast(0)))
    }

    /** Chats were deleted: their kept audio goes with them. */
    fun chatsDeleted(context: Context, chatIds: Set<String>) = synchronized(lock) {
        val record = record(context) ?: return
        if (record.owner.chatId in chatIds) dir(context).deleteRecursively()
    }

    private fun writeRecord(context: Context, record: Record) {
        val folder = dir(context).apply { mkdirs() }
        val staged = File(folder, "$RECORD.new")
        staged.writeText(record.encode())
        if (!staged.renameTo(File(folder, RECORD))) staged.delete()
    }
}
