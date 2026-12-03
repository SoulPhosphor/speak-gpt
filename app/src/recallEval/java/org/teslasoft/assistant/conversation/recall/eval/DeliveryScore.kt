/**************************************************************************
 * Copyright (c) 2023-2026 Dmytro Ostapenko. All rights reserved.
 * Licensed under the Apache License, Version 2.0.
 **************************************************************************/
package org.teslasoft.assistant.conversation.recall.eval

import org.json.JSONArray
import org.json.JSONObject
import org.teslasoft.assistant.conversation.recall.RecallAssemblyResult

/**
 * One question scored on what assembly actually hands the AI, not on what retrieval found.
 * An expected exchange the AI already reads in full is neither found nor missed; one that
 * retrieval found but a delivery limit left out is missed and counted under [cutByLimit].
 */
class DeliveryScore(
    val id: String,
    val set: String,
    val kind: String,
    val expect: List<String>,
    val mustNot: List<String>,
    val delivered: List<String>,
    val alreadyRead: List<String>,
    val omitted: List<Pair<String, String>>,
    val characters: Int,
    /** Delivered exchanges shortened to an excerpt to fit the recall space. */
    val excerpted: List<String> = emptyList(),
    /** The recall text exactly as it would be handed to the AI, for reading excerpts in the report. */
    val text: String? = null
) {
    val found get() = expect.filter { it in delivered }
    val missed get() = expect.filter { it !in delivered && it !in alreadyRead }
    val wrong get() = delivered.filter { it !in expect }
    val mustNotDelivered get() = delivered.filter { it in mustNot }
    val cutByLimit get() = missed.filter { exp -> omitted.any { it.first == exp && it.second in LIMIT_REASONS } }

    fun json(): JSONObject = JSONObject()
        .put("id", id).put("set", set).put("kind", kind)
        .put("expect", JSONArray(expect)).put("delivered", JSONArray(delivered))
        .put("found", JSONArray(found)).put("missed", JSONArray(missed)).put("wrong", JSONArray(wrong))
        .put("must_not_delivered", JSONArray(mustNotDelivered)).put("already_read", JSONArray(alreadyRead))
        .put("cut_by_limit", JSONArray(cutByLimit))
        .put("omitted", JSONArray(omitted.map { JSONObject().put("exchange", it.first).put("reason", it.second) }))
        .put("characters", characters).put("excerpted", JSONArray(excerpted))
        .put("text", text ?: JSONObject.NULL)

    companion object {
        /** Assembly's reasons that come from the two delivery settings. */
        val LIMIT_REASONS = setOf("Exchange limit", "Recall space")

        /** How assembly marks an exchange it shortened (RecallAssembly.render). */
        const val EXCERPT_NOTE = "Excerpt — the rest of this exchange was left out."

        fun of(
            id: String, set: String, kind: String, expect: List<String>, mustNot: List<String>,
            alreadyRead: Set<String>, assembly: RecallAssemblyResult
        ): DeliveryScore {
            val delivered = assembly.exchanges.map { it.exchangeId }
            return DeliveryScore(id, set, kind, expect, mustNot, delivered,
                expect.filter { it in alreadyRead }, assembly.excluded,
                assembly.text?.length ?: 0,
                assembly.exchanges.filter { it.text.startsWith(EXCERPT_NOTE) }.map { it.exchangeId }, assembly.text)
        }

        /** "chosen" is the Step 6 set plus the Step 14 additions; "holdout" was never used to choose a value. */
        fun setGroup(set: String) = if (set == "holdout") "holdout" else "chosen"

        /** Totals by set group and kind: found, missed (of which cut by a limit), wrong (of which must-not), characters. */
        fun totals(rows: List<DeliveryScore>): JSONArray {
            val out = JSONArray()
            rows.groupBy { setGroup(it.set) to it.kind }.toSortedMap(compareBy({ it.first }, { it.second })).forEach { (key, list) ->
                out.put(JSONObject().put("set", key.first).put("kind", key.second).put("questions", list.size)
                    .put("expected", list.sumOf { it.expect.size }).put("found", list.sumOf { it.found.size })
                    .put("missed", list.sumOf { it.missed.size }).put("cut_by_limit", list.sumOf { it.cutByLimit.size })
                    .put("already_read", list.sumOf { it.alreadyRead.size })
                    .put("wrong", list.sumOf { it.wrong.size }).put("must_not", list.sumOf { it.mustNotDelivered.size })
                    .put("excerpted", list.sumOf { it.excerpted.size })
                    .put("max_characters", list.maxOfOrNull { it.characters } ?: 0)
                    .put("total_characters", list.sumOf { it.characters }))
            }
            return out
        }
    }
}
