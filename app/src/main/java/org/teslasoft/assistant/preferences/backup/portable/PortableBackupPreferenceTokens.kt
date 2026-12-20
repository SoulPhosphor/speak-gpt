/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.preferences.backup.portable

import android.content.Context
import org.teslasoft.assistant.conversation.blankChats
import com.google.gson.Gson
import com.google.gson.JsonElement
import com.google.gson.JsonParser
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import org.teslasoft.assistant.preferences.backup.companion.CompanionBackupExporter

/**
 * Fingerprints the exporters' logical projections, not the shared_prefs directory.
 * Runtime journals, encryption rewrites, disk-flush timing, credentials and
 * unknown files cannot change these tokens. A new exported field is watched
 * automatically because export and detection call the same capture methods.
 */
internal object PortableBackupPreferenceTokens {
    private val gson = Gson()
    fun read(context: Context): Map<String, String> {
        val settings = AppSettingsPortableStore.capture(context).getOrThrow()
        val models = ModelEndpointPortableBackup.capture(context)
        val companions = CompanionBackupExporter.capturePreferences(context)
        val names = requireNotNull(CompanionBackupExporter.captureLorebookNames(context, companions.personas))
        return linkedMapOf(
            "app_settings" to digestJson(AppSettingsPortableCodec.encode(settings)),
            "model_endpoints" to digestJson(ModelEndpointPortableCodec.encode(models)),
            "companion_preferences" to digest(gson.toJsonTree(mapOf(
                "profiles" to CompanionBackupExporter.profileEntries(companions.personas, names),
                "activation_prompts" to companions.activationPrompts,
                "system_prompts" to companions.systemPrompts,
                "selected_system_prompt_id" to companions.selectedSystemPromptId
            )))
        )
    }

    /** Called only inside the chat writer's existing CHAT_LIST_LOCK. */
    fun chatSettings(context: Context, chatIds: List<String>): Map<String, String>? {
        val result = LinkedHashMap<String, String>()
        for (id in chatIds) {
            blankChats.checkpoint()
            val settings = ChatLogicalSerializer.serializeSettings(context, id) ?: return null
            result[id] = digestJson(settings.toString())
        }
        return result
    }

    internal fun digestJson(json: String): String = digest(JsonParser.parseString(json))

    /** Sorted object keys; array order and value types remain significant. */
    private fun digest(element: JsonElement): String {
        val digest = MessageDigest.getInstance("SHA-256")
        // OutputStream.nullOutputStream requires Android 33; backups support 28.
        val sink = object : OutputStream() {
            override fun write(value: Int) = Unit
            override fun write(bytes: ByteArray, offset: Int, length: Int) = Unit
        }
        DigestOutputStream(sink, digest)
            .writer(Charsets.UTF_8).buffered().use { out ->
                fun write(value: JsonElement) {
                    when {
                        value.isJsonObject -> {
                            out.write("{")
                            value.asJsonObject.keySet().sorted().forEachIndexed { index, key ->
                                if (index > 0) out.write(",")
                                out.write(gson.toJson(key))
                                out.write(":")
                                write(value.asJsonObject.get(key))
                            }
                            out.write("}")
                        }
                        value.isJsonArray -> {
                            out.write("[")
                            value.asJsonArray.forEachIndexed { index, child ->
                                if (index > 0) out.write(",")
                                write(child)
                            }
                            out.write("]")
                        }
                        else -> out.write(value.toString())
                    }
                }
                write(element)
            }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }
}
