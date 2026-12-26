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

/**
 * Renders the enforcer's per-turn memory message from parsed
 * [AssemblyComponents]. Pure Kotlin, unit-tested; the Android side
 * ([Enforcer]) parses the store's JSON into these inputs.
 *
 * The section text is intentionally hardcoded here rather than in string
 * resources: it is a protocol artifact the model receives, not UI copy —
 * localizing it would change what the model reads.
 *
 * Stage 3.4 layout (owner_approved_rules): retrieved memories ("Things you
 * know"), Instruction memories rendered as context rules right after them
 * (law 5 — they activate only because their topic surfaced in retrieval),
 * the user's hand-written lore notes (which outrank everything above), and
 * the scene. Empty sections are omitted entirely — no placeholder text ever
 * reaches the model.
 */
object PromptAssembler {

    // Kept in sync with the lorebook tier's own budget; retrieval_policy may
    // override via "memory_char_budget".
    const val DEFAULT_CHAR_BUDGET = 6000

    /**
     * The atomic budget cost of one memory: content + protection handling +
     * never-assume lines (titles are retired, §3.1). A memory that does not fit
     * the budget
     * is skipped WHOLE by the enforcer's backfill walk — handling is never
     * sheared off a protected memory, and no memory is ever truncated.
     */
    fun memoryCost(m: AssembledMemory): Int =
        (if (m.isInsideJoke) INSIDE_JOKE_LABEL.length else 0) + m.content.length +
            (vibeText(m)?.let { VIBE_LABEL.length + it.length } ?: 0) +
            m.handling.sumOf { it.length } + m.neverAssume.sumOf { it.length }

    /** Marks an Inside Joke memory for the AI (owner-approved wording,
     *  November 10 2026), so it knows the memory is a shared joke. */
    const val INSIDE_JOKE_LABEL = "Inside joke: "

    /** Starts the line under a memory that carries its vibe (owner-approved
     *  wording, November 10 2026). */
    const val VIBE_LABEL = "Vibe: "

    /** The vibe as one line (line breaks become spaces, so it can never look
     *  like a separate memory), or null when the memory has none. */
    private fun vibeText(m: AssembledMemory): String? =
        m.vibe.trim().replace(LINE_BREAK, " ").takeIf { it.isNotEmpty() }

    private val LINE_BREAK = Regex("\\s*\\n\\s*")

    /** The single memory-line renderer. There is deliberately no other place
     *  that turns an [AssembledMemory] into prompt text: a protected memory
     *  can therefore never appear without its HANDLE WITH CARE line. */
    fun renderMemoryLine(m: AssembledMemory): String {
        val sb = StringBuilder()
        // Plain memory text (Phase 2 review): no (told)/(observed)/(guessed)
        // provenance marker is ever rendered.
        sb.append(m.dateTag?.let { "$it " } ?: "- ")
        if (m.isInsideJoke) sb.append(INSIDE_JOKE_LABEL)
        sb.append(m.content.trim())
        vibeText(m)?.let { sb.append("\n  ").append(VIBE_LABEL).append(it) }
        if (m.isProtected) {
            sb.append("\n  HANDLE WITH CARE")
            if (m.handling.isNotEmpty()) {
                sb.append(": ").append(m.handling.joinToString("; "))
            }
            sb.append(".")
            if (m.neverAssume.isNotEmpty()) {
                sb.append(" Never assume: ").append(m.neverAssume.joinToString("; ")).append(".")
            }
        }
        return sb.toString()
    }

    /** Renders the enforcer's system message. Empty string = nothing to inject.
     *
     *  Section order (3.6d, cache-aware): the scene — persona presentation +
     *  the always-active Zone 1 cores — renders FIRST because it is the
     *  stable part of this turn-variable message (providers cache up to the
     *  first divergent token, so stable-first extends the reusable prefix);
     *  retrieved memories, rules, lore notes and fired card entries follow. */
    fun render(c: AssemblyComponents): String {
        val sections = ArrayList<String>()

        if (!c.scene.isEmpty) {
            val sb = StringBuilder("## The scene")
            c.scene.userPersonaPresentation?.takeIf { it.isNotBlank() }?.let {
                sb.append("\nYou are appearing to them as they've chosen: ").append(it.trim())
            }
            // Zone 1 cores in the FIXED work-order sequence (the Enforcer
            // builds the list in that order; this renderer never reorders).
            for (core in c.scene.cores) {
                sb.append("\n").append(core.heading)
                for (f in core.fields) {
                    sb.append("\n  ").append(f.label).append(": ").append(f.value.trim())
                }
            }
            c.scene.rosterLine?.takeIf { it.isNotBlank() }?.let { sb.append("\n").append(it) }
            if (c.scene.hasRoleplayCards) {
                sb.append(
                    "\nRemember: the player is still the same person — the character is costume, the fiction stays fiction."
                )
            }
            sections.add(sb.toString())
        }

        // One list in, split here (law 5): an Instruction memory is a context
        // rule the model must follow now that its topic has come up, so it is
        // rendered as a rule, not filed among the facts. The split living in
        // the renderer means the enforcer can never route one to the wrong
        // section.
        val (rules, known) = c.memories.partition { it.isInstruction }

        if (known.isNotEmpty()) {
            val sb = StringBuilder("## Things you know")
            for (m in known) sb.append("\n").append(renderMemoryLine(m))
            sections.add(sb.toString())
        }

        if (rules.isNotEmpty()) {
            val sb = StringBuilder(
                "## Handling rules from the user\nThese apply because their topic has come up — follow them now:"
            )
            for (m in rules) sb.append("\n").append(renderMemoryLine(m))
            sections.add(sb.toString())
        }

        if (c.loreNotes.isNotEmpty()) {
            val sb = StringBuilder(
                "## Hand-written notes from the user (these outrank anything above that disagrees)"
            )
            for (note in c.loreNotes) {
                sb.append("\n- ")
                if (note.label.isNotBlank()) sb.append(note.label.trim()).append(": ")
                sb.append(note.content.trim())
            }
            sections.add(sb.toString())
        }

        if (c.cardEntries.isNotEmpty()) {
            val sb = StringBuilder(
                "## From the story's cards (user-written; these outrank memories that disagree)"
            )
            for (e in c.cardEntries) {
                sb.append("\n- ").append(e.sectionLabel).append(" — ").append(e.name.trim())
                if (e.body.isNotBlank()) sb.append(": ").append(e.body.trim())
                if (e.connectedTo.isNotEmpty()) {
                    sb.append("\n  connected to: ").append(e.connectedTo.joinToString(", "))
                }
            }
            sections.add(sb.toString())
        }

        return sections.joinToString("\n\n")
    }
}
