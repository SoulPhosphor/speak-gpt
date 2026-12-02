/*
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 */

package org.teslasoft.assistant.preferences.memory

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken

/**
 * Durable, version-local references to the Memory and Lorebook entries that
 * reached one assistant response's final request. New memory and recall entries retain request-text snapshots. Legacy id-only
 * entries still resolve against their stores.
 */
data class ActiveMemoryReference(
    val source: String,
    val id: String,
    /** Exact request text for new records; old id-only records remain readable. */
    val sentLabel: String? = null,
    val sentText: String? = null
) {
    companion object {
        const val SOURCE_MEMORY = "memory"
        const val SOURCE_LOREBOOK = "lorebook"
        const val SOURCE_CONVERSATION = "conversation"
    }
}

object ActiveMemoryAttribution {
    /** The chat message field holding a reply's encoded record. */
    const val MESSAGE_KEY = "activeMemoryAttribution"

    fun encode(references: List<ActiveMemoryReference>): String? {
        val valid = references.filter {
            it.id.isNotBlank() &&
                (it.source == ActiveMemoryReference.SOURCE_MEMORY ||
                    it.source == ActiveMemoryReference.SOURCE_LOREBOOK ||
                    it.source == ActiveMemoryReference.SOURCE_CONVERSATION)
        }
        return valid.takeIf { it.isNotEmpty() }?.let(Gson()::toJson)
    }

    fun decode(json: String?): List<ActiveMemoryReference> {
        if (json.isNullOrBlank()) return emptyList()
        return try {
            val type = object : TypeToken<List<ActiveMemoryReference>>() {}.type
            Gson().fromJson<List<ActiveMemoryReference>>(json, type).orEmpty()
                .filter {
                    it.id.isNotBlank() &&
                        (it.source == ActiveMemoryReference.SOURCE_MEMORY ||
                            it.source == ActiveMemoryReference.SOURCE_LOREBOOK ||
                    it.source == ActiveMemoryReference.SOURCE_CONVERSATION)
                }
        } catch (_: Exception) {
            emptyList()
        }
    }

    fun fromFinalSelection(memoryIds: List<String>, lorebookIds: List<String>): List<ActiveMemoryReference> =
        memoryIds.map { ActiveMemoryReference(ActiveMemoryReference.SOURCE_MEMORY, it) } +
            lorebookIds.map { ActiveMemoryReference(ActiveMemoryReference.SOURCE_LOREBOOK, it) }
}
