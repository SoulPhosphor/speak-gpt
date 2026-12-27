/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at http://www.apache.org/licenses/LICENSE-2.0
 **************************************************************************/

package org.teslasoft.assistant.preferences.backup.portable

import org.teslasoft.assistant.preferences.documents.LocalDocuments
import org.teslasoft.assistant.preferences.documents.DocumentArchive
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import org.teslasoft.assistant.util.Hash
import java.util.UUID

/**
 * Reads a `chats.json` artifact produced by [ChatLogicalSerializer] and plans
 * the writes that would rebuild those chats in an empty destination. Pure — no
 * Android APIs, no I/O — so the whole parse/validate/plan contract is unit
 * tested on the JVM.
 *
 * This is the read side the app has never had. The restore manager refuses a
 * chats artifact outright, and [org.teslasoft.assistant.preferences.backup.ChatRestoreManager]
 * swaps raw Keystore-wrapped preference files, which cannot cross installations
 * at all. Neither is reused here, so nothing in this path can replace a live
 * chat set.
 *
 * Two rules shape everything below.
 *
 * **Source identity is verified before conversion.** Each entry carries the
 * `chat_id` the source app used. The plan first proves that the exported list
 * row resolves to that id through the app's compatibility rule. A genuine,
 * canonical UUID is then preserved; a legacy title hash (including an explicit
 * pre-UUID hash retained by a rename) is only a source lookup key and receives
 * a new UUID in the converted chat set.
 *
 * **Nothing is skipped quietly.** Every structural problem is a typed
 * rejection of the whole artifact. There is no partial plan.
 */
object ChatLogicalImportPlan {

    // A Keep Both copy receives a different ID and must never be mistaken for a conversion.
    internal const val CONVERSION_ID = "legacy_conversion_id"

    /** The one artifact format this converter accepts. */
    const val SUPPORTED_FORMAT = ChatLogicalSerializer.FORMAT

    /** A per-chat settings value, still type-tagged as the export wrote it. */
    data class SettingEntry(val key: String, val type: String, val value: Any)

    /**
     * One chat's complete rebuild instructions.
     *
     * [listRow] is the exact map that belongs in `chat_list`; [messagesJson] is
     * the history verbatim as the export carried it, never re-encoded, so the
     * conversion cannot alter message content by rewriting it.
     */
    data class ChatPlan(
        val chatId: String,
        val listRow: Map<String, String>,
        val messagesJson: String,
        val messageCount: Int,
        val settings: List<SettingEntry>,
        /** False only for a v3 chat whose history was never saved. */
        val historySaved: Boolean = true,
        val documents: String? = null,
        val storedHistory: StoredHistory? = null
    )

    /** Database-backed plans compare messages on demand. Inline plans still
     * use messagesJson. The reference survives row remapping and Keep Both. */
    interface StoredHistory {
        val digest: String
        val latest: Long
        fun visit(action: (JSONObject) -> Boolean): Unit = error("history unavailable")
        fun historyJson(): String = error("history unavailable")
        fun sameMessages(other: StoredHistory): Boolean
    }

    data class Plan(
        val chats: List<ChatPlan>,
        val duplicateRowsConsolidated: Int = 0
    ) {
        val chatCount: Int get() = chats.size
        val messageCount: Int get() = chats.sumOf { it.messageCount }
        val settingCount: Int get() = chats.sumOf { it.settings.size }
    }

    enum class Reason {
        /** The file is not a chat-logical artifact at all. */
        NOT_A_CHATS_ARTIFACT,

        /** A chats artifact, but a format version this build cannot read. */
        UNSUPPORTED_FORMAT,

        /** The source marked the artifact incomplete; it is not migration truth. */
        INCOMPLETE_ARTIFACT,

        /** Structurally broken: unparseable, or a required field is missing. */
        MALFORMED,

        /** A rebuilt row does not hash back to the id the export recorded. */
        IDENTITY_MISMATCH,

        /** Two entries claim one source id but carry different content. */
        DUPLICATE_CHAT_ID,

        /** A settings entry carries a type tag this build cannot restore. */
        UNSUPPORTED_SETTING_TYPE
    }

    sealed class Result {
        data class Ok(val plan: Plan) : Result()

        /** [detail] names the failing entry by stable id or index only — never
         *  a title, a message, or a settings value. */
        data class Rejected(val reason: Reason, val detail: String) : Result()
    }

    fun parse(
        json: String,
        idFactory: (() -> String)? = null
    ): Result {
        val root = try {
            JSONObject(json)
        } catch (_: JSONException) {
            return Result.Rejected(Reason.MALFORMED, "the artifact is not readable JSON")
        }

        val format = root.optString("format", "")
        if (format.isEmpty()) {
            return Result.Rejected(Reason.NOT_A_CHATS_ARTIFACT, "no format marker")
        }
        if (format != SUPPORTED_FORMAT) {
            return Result.Rejected(Reason.UNSUPPORTED_FORMAT, "format $format")
        }
        if (!root.has("complete")) {
            return Result.Rejected(Reason.MALFORMED, "no completeness marker")
        }
        if (!root.optBoolean("complete", false)) {
            return Result.Rejected(
                Reason.INCOMPLETE_ARTIFACT,
                "the source marked this artifact incomplete"
            )
        }

        val chats = root.optJSONArray("chats")
            ?: return Result.Rejected(Reason.MALFORMED, "no chats array")

        val bySourceId = LinkedHashMap<String, ChatPlan>()
        var duplicateRowsConsolidated = 0
        for (index in 0 until chats.length()) {
            val entry = chats.optJSONObject(index)
                ?: return Result.Rejected(Reason.MALFORMED, "entry $index is not an object")
            val plan = when (val planned = planChat(entry, index)) {
                is Result.Rejected -> return planned
                is Result.Ok -> planned.plan.chats.single()
            }
            val previous = bySourceId[plan.chatId]
            if (previous != null) {
                if (previous.documents != plan.documents || previous.messagesJson != plan.messagesJson || previous.settings != plan.settings) {
                    return Result.Rejected(
                        Reason.DUPLICATE_CHAT_ID,
                        "id ${plan.chatId} appears twice with different content"
                    )
                }
                // Both list rows addressed the same one history/settings store
                // in the legacy app. They are duplicate aliases, not two
                // independently recoverable conversations.
                duplicateRowsConsolidated++
                continue
            }
            bySourceId[plan.chatId] = plan
        }

        return Result.Ok(convert(bySourceId.values, duplicateRowsConsolidated, idFactory))
    }

    internal fun convert(
        source: Collection<ChatPlan>, duplicateRowsConsolidated: Int, idFactory: (() -> String)? = null
    ): Plan {
        val plans = ArrayList<ChatPlan>(source.size)
        val usedDestinationIds = source.filter { it.listRow["id"] == it.chatId && isCanonicalUuid(it.chatId) }
            .mapTo(HashSet()) { it.chatId }
        // Allocate in source-key order so the outcome of any collision cannot depend
        // on export order. Keep presentation order unchanged in the returned plan.
        val converted = LinkedHashMap<String, String>()
        for (plan in source.sortedBy { it.chatId }) {
            if (plan.listRow["id"] == plan.chatId && isCanonicalUuid(plan.chatId)) continue
            val id = allocateUuid(legacyAnchor(plan), idFactory, usedDestinationIds)
            usedDestinationIds.add(id)
            converted[plan.chatId] = id
        }
        for (plan in source) {
            val destinationId = converted[plan.chatId] ?: plan.chatId
            val destinationRow = LinkedHashMap(plan.listRow)
            destinationRow["id"] = destinationId
            if (destinationId != plan.chatId) destinationRow[CONVERSION_ID] = destinationId
            plans.add(plan.copy(chatId = destinationId, listRow = destinationRow))
        }
        return Plan(plans, duplicateRowsConsolidated)
    }

    // The source key distinguishes two chats with identical content even when
    // only one appears in a later export. A stored old key survives a rename.
    // Only the opening message contributes, so appending replies is harmless.
    private fun legacyAnchor(plan: ChatPlan): String {
        val first = if (plan.storedHistory == null) JSONArray(plan.messagesJson).optJSONObject(0)
        else {
            var opening: JSONObject? = null
            plan.storedHistory.visit { opening = it; false }
            opening
        }
        // Reading a conversation can backfill created_at or refresh its list
        // timestamp. Neither belongs in the identity of a recorded history.
        val anchor = JSONArray().put(plan.chatId)
        if (first == null) return anchor.put(plan.messagesJson).toString()
        return anchor.put(first.optLong("messageTime", 0L))
            .put(first.optBoolean("isBot", false))
            .put(first.optString("message", ""))
            .toString()
    }

    // Keep the namespace stable across conversions. Reserve modern IDs first.
    private fun allocateUuid(source: String, factory: (() -> String)?, used: Set<String>): String {
        repeat(100) { attempt ->
            val candidate = factory?.invoke() ?: UUID.nameUUIDFromBytes(
                "speak-gpt/legacy-chat/v1\u0000$source\u0000$attempt".toByteArray(Charsets.UTF_8)
            ).toString()
            if (isCanonicalUuid(candidate) && candidate !in used) return candidate
        }
        throw IllegalStateException("unable to allocate a unique chat UUID")
    }

    internal fun isCanonicalUuid(value: String?): Boolean {
        if (value == null) return false
        return try {
            UUID.fromString(value).toString() == value
        } catch (_: IllegalArgumentException) {
            false
        }
    }

    internal fun documentPayload(entry: JSONObject): String? {
        if (!entry.has(DocumentArchive.KEY)) return null
        val payload = entry.get(DocumentArchive.KEY) as String
        DocumentArchive.decode(payload)
        return payload
    }

    private fun planChat(entry: JSONObject, index: Int): Result {
        val declaredId = entry.optString("chat_id", "")
        if (declaredId.isEmpty()) {
            return Result.Rejected(Reason.MALFORMED, "entry $index has no chat id")
        }

        // The stored name travels as-is. JSON null means the source row had no
        // name at all, which the app hashes as the literal string "null" — so
        // the key is omitted here rather than set to an invented empty string.
        val listRow = LinkedHashMap<String, String>()
        if (!entry.isNull("name")) listRow["name"] = entry.optString("name")
        val keys = entry.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            if (!key.startsWith("list_")) continue
            listRow[key.removePrefix("list_")] = entry.optString(key)
        }

        listRow.remove(LocalDocuments.OWNER)
        val documents = try { documentPayload(entry) } catch (_: Exception) {
            return Result.Rejected(Reason.MALFORMED, "invalid editable documents")
        }
        val rebuiltId = listRow["id"] ?: Hash.hash(listRow["name"].toString())
        if (rebuiltId != declaredId) {
            return Result.Rejected(
                Reason.IDENTITY_MISMATCH,
                "entry $index rebuilds as $rebuiltId but was exported as $declaredId"
            )
        }

        val messages = entry.optJSONArray("messages")
            ?: return Result.Rejected(Reason.MALFORMED, "chat $declaredId has no messages array")

        val settingsArray = entry.optJSONArray("settings")
            ?: return Result.Rejected(Reason.MALFORMED, "chat $declaredId has no settings array")
        val settings = ArrayList<SettingEntry>(settingsArray.length())
        for (position in 0 until settingsArray.length()) {
            val raw = settingsArray.optJSONObject(position)
                ?: return Result.Rejected(
                    Reason.MALFORMED, "chat $declaredId has a malformed settings entry"
                )
            val key = raw.optString("k", "")
            if (key.isEmpty()) {
                return Result.Rejected(
                    Reason.MALFORMED, "chat $declaredId has a settings entry with no key"
                )
            }
            val type = raw.optString("t", "")
            val value: Any = when (type) {
                "s" -> raw.optString("v")
                "b" -> raw.optBoolean("v")
                "i" -> raw.optInt("v")
                "l" -> raw.optLong("v")
                "f" -> raw.optDouble("v").toFloat()
                "ss" -> {
                    val set = raw.optJSONArray("v")
                        ?: return Result.Rejected(
                            Reason.MALFORMED, "chat $declaredId has a malformed string-set setting"
                        )
                    (0 until set.length()).mapTo(LinkedHashSet()) { set.optString(it) }
                }
                else -> return Result.Rejected(
                    Reason.UNSUPPORTED_SETTING_TYPE,
                    "chat $declaredId carries setting type '$type'"
                )
            }
            settings.add(SettingEntry(key, type, value))
        }

        return Result.Ok(
            Plan(
                listOf(
                    ChatPlan(
                        chatId = declaredId,
                        listRow = listRow,
                        messagesJson = messages.toString(),
                        messageCount = messages.length(),
                        settings = settings,
                        documents = documents
                    )
                )
            )
        )
    }
}

/** Materialize only the selected legacy preference value, never cache it. */
internal fun ChatLogicalImportPlan.ChatPlan.historyJson(): String =
    storedHistory?.historyJson() ?: messagesJson

internal fun ChatLogicalImportPlan.ChatPlan.visitMessages(action: (JSONObject) -> Boolean) {
    if (storedHistory != null) return storedHistory.visit(action)
    val rows = JSONArray(messagesJson)
    for (index in 0 until rows.length()) {
        if (!action(rows.getJSONObject(index))) break
    }
}
