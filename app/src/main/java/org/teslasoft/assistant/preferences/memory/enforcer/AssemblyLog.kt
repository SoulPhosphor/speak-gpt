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

package org.teslasoft.assistant.preferences.memory.enforcer

import org.teslasoft.assistant.preferences.memory.MemoryConfiguration

/**
 * Process-local record of the enforcer's per-turn assemblies for the debug
 * view: what was injected, why, with what score, and what was cut and why.
 * Same shape and lifetime as LoreBookInjectionLog — a debugging aid, never
 * persisted, cleared on process death.
 */
object AssemblyLog {

    /** One labelled line of the assembly ("memory", "cut", ...). */
    data class Line(
        val label: String,
        val detail: String
    )

    data class Record(
        val timestamp: Long,
        val userMessage: String,
        val companionName: String?,
        /** The room this turn stood in (Stage 3.1): ordinary vs roleplay, which
         *  targets were selected, and which door companion memories came
         *  through — so a "why didn't X inject?" is answerable from the log. */
        val eligibility: String?,
        val injected: List<Line>,
        /** Everything that did NOT inject and why: over budget, near-duplicate
         *  of a lore note, or freshness cooldown (§10). */
        val cut: List<Line>,
        val loreNotes: List<String>,
        val scene: String?,
        /** Degradations worth seeing: keyword fallback, cooldown failures, ... */
        val notes: List<String>
    )

    private val MAX_RECORDS get() = MemoryConfiguration.EMBEDDING_GEMMA.processing.diagnostics.maxAssemblyRecords

    private val records = ArrayList<Record>()

    @Synchronized
    fun record(record: Record, maximumRecords: Int = MAX_RECORDS) {
        records.add(0, record)
        while (records.size > maximumRecords.coerceAtLeast(0)) records.removeAt(records.size - 1)
    }

    @Synchronized
    fun getRecords(): List<Record> = ArrayList(records)

    @Synchronized
    fun clear() {
        records.clear()
    }
}
