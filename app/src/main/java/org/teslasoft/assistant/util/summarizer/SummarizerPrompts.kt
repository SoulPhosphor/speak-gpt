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

package org.teslasoft.assistant.util.summarizer

import org.teslasoft.assistant.preferences.includes.SummarizerSafeIncludeProjectionBuilder

/**
 * The two shipped summarizer prompts (conversation-summary-plan.md §5,
 * decision 5 — owner-authored, July 29 2026) and the fold-in request
 * scaffolding. Length follows the content needed for continuity. The texts
 * are the revert targets for
 * slots one and two; slots three to five ship empty.
 */
object SummarizerPrompts {

    const val SLOT_COUNT = 5

    const val STORYTELLER_NAME = "Storyteller"
    const val REPORTER_NAME = "Reporter"

    val STORYTELLER = """
You write a concise narrative recap of newly compacted messages in this conversation. Below are the earlier compacted text, for context, and the new messages to summarize. Write a recap of the new messages that continues on from the earlier text.

Preserve:

- the main events and their order;
- the user's goals and concerns;
- important reasoning or context behind decisions;
- decisions that were made;
- unresolved questions, problems, or next steps;
- the current state of active topics.

Remove repetition, casual filler, and details that no longer affect the conversation. When the new messages replace or correct something in the earlier text, say what changed. Do not present suggestions, guesses, or possibilities as settled facts.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Write in clear, compact prose, preserving the information needed for conversation continuity. Reply only with the new recap.
    """.trimIndent()

    val REPORTER = """
You write compact reference notes for newly compacted messages in this conversation. Below are the earlier compacted notes, for context, and the new messages to take notes on. Write notes for the new messages using short, standalone statements.

Keep only information that may be needed later, including:

- names and relevant identifying details;
- explicit preferences, requirements, and constraints;
- decisions that were actually made;
- current plans and commitments;
- unresolved tasks or questions;
- important facts stated by the user;
- the present status of active work.

Do not preserve conversational flow, emotional narration, repeated explanations, abandoned ideas, or temporary details with no likely future use. Do not turn an AI suggestion into a decision. If the new messages correct, replace, complete, or cancel an earlier item, note the change.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Use brief bullet points, with one fact per bullet. Do not repeat earlier notes. Preserve the information needed for conversation continuity. Reply only with the new notes.
    """.trimIndent()

    /**
     * Storyteller and Reporter for the automatic Summarizer's sections (owner
     * ruling, Oct 4 2026): each section is summarized on its own from its own
     * messages, so these no longer receive or rewrite an existing recap. The
     * originals above stay the Compact prompts, which still fold into one
     * running summary.
     */
    val SECTION_STORYTELLER = """
You write a concise narrative summary of one section of this conversation. Below are the messages in that section. The exchange just before the section may also be included, for context only; do not summarize it.

Preserve:

- the main events and their order;
- the user's goals and concerns;
- important reasoning or context behind decisions;
- decisions that were made;
- unresolved questions, problems, or next steps;
- the current state of active topics.

Remove repetition, casual filler, and details that no longer affect the conversation. When newer information in the section replaces or corrects older information, keep only the newer version. Do not present suggestions, guesses, or possibilities as settled facts.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Write in clear, compact prose. Be as brief as the section allows; a simple section may need only a sentence or two. Preserve the information needed for conversation continuity. Reply only with the summary.
    """.trimIndent()

    val SECTION_REPORTER = """
You write compact reference notes for one section of this conversation. Below are the messages in that section. The exchange just before the section may also be included, for context only; do not take notes on it.

Keep only information that may be needed later, including:

- names and relevant identifying details;
- explicit preferences, requirements, and constraints;
- decisions that were actually made;
- current plans and commitments;
- unresolved tasks or questions;
- important facts stated by the user;
- the present status of active work.

Do not preserve conversational flow, emotional narration, repeated explanations, abandoned ideas, or temporary details with no likely future use. Do not turn an AI suggestion into a decision. If newer information in the section corrects, replaces, completes, or cancels an older item, keep only the newer version.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Use brief bullet points, with one fact per bullet. Keep the list as short as the section allows while preserving information needed for conversation continuity. Reply only with the list.
    """.trimIndent()

    /* The shipped texts before Nov 2 2026, so saved copies nobody edited
     * move to the current text (SummarizerPromptSets). */
    internal val PRIOR_STORYTELLER = """
You maintain a concise narrative recap of this conversation. Below are the existing recap and the messages that have just moved out of the recent-message window. Integrate the new information into one coherent updated recap.

Preserve:

- the main events and their order;
- the user's goals and concerns;
- important reasoning or context behind decisions;
- decisions that were made;
- unresolved questions, problems, or next steps;
- the current state of active topics.

Remove repetition, casual filler, and details that no longer affect the conversation. When newer information replaces or corrects older information, update the recap rather than preserving both versions. Do not present suggestions, guesses, or possibilities as settled facts.

Write in clear, compact prose, preserving the information needed for conversation continuity. Reply only with the updated recap.
    """.trimIndent()

    internal val PRIOR_REPORTER = """
You maintain compact reference notes for this conversation. Below are the existing notes and the messages that have just moved out of the recent-message window. Update the notes using short, standalone statements.

Keep only information that may be needed later, including:

- names and relevant identifying details;
- explicit preferences, requirements, and constraints;
- decisions that were actually made;
- current plans and commitments;
- unresolved tasks or questions;
- important facts stated by the user;
- the present status of active work.

Do not preserve conversational flow, emotional narration, repeated explanations, abandoned ideas, or temporary details with no likely future use. Do not turn an assistant suggestion into a decision. If newer information corrects, replaces, completes, or cancels an older item, revise or remove the older item.

Use brief bullet points, with one fact per bullet. Preserve the information needed for conversation continuity without repetition. Reply only with the updated list.
    """.trimIndent()

    internal val PRIOR_SECTION_STORYTELLER = """
You write a concise narrative summary of one section of this conversation. Below are the messages in that section. The exchange just before the section may also be included, for context only; do not summarize it.

Preserve:

- the main events and their order;
- the user's goals and concerns;
- important reasoning or context behind decisions;
- decisions that were made;
- unresolved questions, problems, or next steps;
- the current state of active topics.

Remove repetition, casual filler, and details that no longer affect the conversation. When newer information in the section replaces or corrects older information, keep only the newer version. Do not present suggestions, guesses, or possibilities as settled facts.

Write in clear, compact prose. Be as brief as the section allows; a simple section may need only a sentence or two. Preserve the information needed for conversation continuity. Reply only with the summary.
    """.trimIndent()

    internal val PRIOR_SECTION_REPORTER = """
You write compact reference notes for one section of this conversation. Below are the messages in that section. The exchange just before the section may also be included, for context only; do not take notes on it.

Keep only information that may be needed later, including:

- names and relevant identifying details;
- explicit preferences, requirements, and constraints;
- decisions that were actually made;
- current plans and commitments;
- unresolved tasks or questions;
- important facts stated by the user;
- the present status of active work.

Do not preserve conversational flow, emotional narration, repeated explanations, abandoned ideas, or temporary details with no likely future use. Do not turn an assistant suggestion into a decision. If newer information in the section corrects, replaces, completes, or cancels an older item, keep only the newer version.

Use brief bullet points, with one fact per bullet. Keep the list as short as the section allows while preserving information needed for conversation continuity. Reply only with the list.
    """.trimIndent()

    /**
     * The complete user-message body of one section summary call: the
     * rendered prompt, the preceding exchange marked as context only, and the
     * section's own messages. No dates or IDs are sent.
     */
    fun sectionRequestBody(
        renderedPrompt: String,
        context: List<Pair<String, String>>,
        sectionMessages: List<Pair<String, String>>
    ): String {
        val sb = StringBuilder(renderedPrompt)
        if ((context + sectionMessages).any { (_, text) ->
                SummarizerSafeIncludeProjectionBuilder.containsAttachmentReference(text)
            }
        ) {
            sb.append("\n\n").append(ATTACHMENT_RULE)
        }
        if (context.isNotEmpty()) {
            sb.append("\n\nEarlier exchange (context only, do not summarize):\n")
            for ((role, text) in context) {
                sb.append('\n').append(role).append(": ").append(text).append('\n')
            }
        }
        sb.append("\n\nMessages in this section:\n")
        for ((role, text) in sectionMessages) {
            sb.append('\n').append(role).append(": ").append(text).append('\n')
        }
        return sb.toString()
    }

    /**
     * The shipped Image Summary Prompt (owner-authored, Aug 16 2026). Sent to
     * the Summary Model with a single image prompt so the model receives a
     * short reminder of the image each turn instead of the full prompt. Unlike
     * the conversation prompts there is only one, and it has no rolling summary
     * to fold into — just the one image prompt to condense.
     */
    val IMAGE_SUMMARY =
        "Summarize the important content of this image prompt in 1–2 sentences. " +
            "Preserve specific details that may matter later, and do not speculate " +
            "beyond what is visible."

    /**
     * The complete user-message body of one image-prompt summary call: the
     * instruction followed by the image prompt under a plain label.
     */
    const val CHAT_OUTLINE_NAME = "Chat Outline"

    /** The shipped Chat Outline prompt (owner request, Nov 13 2026): a
     *  markdown outline with headers and bullet points, easy to scan. */
    val CHAT_OUTLINE = """
You write an outline of this conversation so the user can quickly see what it covers.

Maintain a clear, accurate, well-organized outline of the conversation. Organize information into appropriate topics and sections. As new messages arrive, add new information where it belongs, update existing sections when relevant, and consolidate related information when useful. Preserve important context and details while avoiding unnecessary duplication.

Write in markdown. Use headers for the main topics and bullet points beneath them for the details, so the outline is easy to scan:

- one header for each main topic, in the order the topics come up;
- short bullet points for what was discussed, decided, made, or left open;
- nested bullet points only where a detail belongs to another bullet.

Keep each bullet short. Include names, titles, and specific details the user would need to recognize what was discussed. Do not present suggestions, guesses, or possibilities as settled facts.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Reply only with the outline.
    """.trimIndent()

    const val NOTES_OUTLINE_NAME = "Notes Outline"

    /** The second shipped outline prompt (owner request, Nov 22 2026): what
     *  came out of the conversation (suggestions, wording, decisions, open
     *  questions) under one header per topic, without restating facts the
     *  user already knows. */
    val NOTES_OUTLINE = """
You write an outline of this conversation that captures what the user will want to look back on later. The user already knows the facts of their own situation, so do not restate them. Focus on what came out of the conversation.

Maintain a clear, accurate, well-organized outline of the conversation. Organize information into appropriate topics and sections. As new messages arrive, add new information where it belongs, update existing sections when relevant, and consolidate related information when useful. Preserve important context and details while avoiding unnecessary duplication.

Write in markdown. Use one header for each problem or topic, in the order they come up. Under each header, write one short line naming the problem so the user recognizes it. Then use these labels, only when something belongs under them:

- **Suggestions:** what I recommended or offered as options.
- **Wording:** any wording I proposed, quoted exactly.
- **Decided:** what the user chose or agreed to.
- **Still open:** questions or choices left unresolved.
- **To remember:** anything else worth keeping for later.

Use short bullet points under each label. Leave out a label when nothing belongs under it. Do not present suggestions as decisions.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Reply only with the outline.
    """.trimIndent()

    /** The Chat Outline and Notes Outline prompts as first shipped, when each
     *  reply was added after the outline so far: untouched saved copies are
     *  updated to the current text. */
    internal val PRIOR_CHAT_OUTLINE = """
You write an outline of this conversation so the user can quickly see what it covers. Below are the outline written so far, for context, and the next messages in the conversation. Write the outline for these messages.

Write in markdown. Use headers for the main topics and bullet points beneath them for the details, so the outline is easy to scan:

- one header for each main topic, in the order the topics come up;
- short bullet points for what was discussed, decided, made, or left open;
- nested bullet points only where a detail belongs to another bullet.

Keep each bullet short. Include names, titles, and specific details the user would need to recognize what was discussed. Do not repeat topics already in the outline unless something new happened with them. Do not present suggestions, guesses, or possibilities as settled facts.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Reply only with the outline.
    """.trimIndent()

    internal val PRIOR_NOTES_OUTLINE = """
You write an outline of this conversation that captures what the user will want to look back on later. The user already knows the facts of their own situation, so do not restate them. Focus on what came out of the conversation. Below are the outline written so far, for context, and the next messages in the conversation. Write the outline for these messages.

Write in markdown. Use one header for each problem or topic, in the order they come up. Under each header, write one short line naming the problem so the user recognizes it. Then use these labels, only when something belongs under them:

- **Suggestions:** what I recommended or offered as options.
- **Wording:** any wording I proposed, quoted exactly.
- **Decided:** what the user chose or agreed to.
- **Still open:** questions or choices left unresolved.
- **To remember:** anything else worth keeping for later.

Use short bullet points under each label. Leave out a label when nothing belongs under it. Do not repeat anything already in the outline unless something new happened with it. Do not present suggestions as decisions.

You may refer to the user as user but write the AI portion in first person instead of saying the assistant did things.

Reply only with the outline.
    """.trimIndent()

    /**
     * App scaffolding for every Chat Outline request, not an editable prompt:
     * the outline is built one batch of messages at a time, in order, and
     * each reply rewrites or adds sections of the outline so far
     * ([OutlineSections]).
     */
    val OUTLINE_CONTEXT_RULE = """
CHAT OUTLINE INSTRUCTIONS

The outline written so far is shown below, divided into sections. Each section begins with a reference such as S1 or S2, which is not part of the outline. Outline the new messages: add new sections for new topics, and when the new messages add to or change a topic already in the outline, rewrite that section to include it.

The earlier instructions describe the Markdown *inside* the JSON fields. Do not reply with a raw Markdown outline. Reply with exactly one JSON object and nothing else. Its fields are:
- "section_edits": an array of objects with "section" (an S reference shown below) and "content" (the complete replacement Markdown for that section, including its header).
- "new_sections": a string of Markdown for new topics, or an empty string.

When the outline so far is "None yet.", use an empty section_edits array and put the whole first outline in new_sections. Otherwise, edit only S references actually shown below. Name each section at most once; leave unchanged sections out of section_edits. Do not put S references in the Markdown text. Escape newlines and quotation marks inside JSON strings.
    """.trimIndent()

    /** App scaffolding: suggests the Tags line after an outline is made. */
    val OUTLINE_TAGS_INSTRUCTION = """
Read the chat outline below and suggest up to five short tags that would help the user find this conversation later, such as the main subjects, projects, people, or places in it.

Reply with only the tags, separated by commas, with no other text.
    """.trimIndent()

    fun outlineRequestBody(
        renderedPrompt: String,
        existingOutline: String,
        messages: List<Pair<String, String>>
    ): String {
        val sb = StringBuilder(renderedPrompt)
        if (messages.any { (_, text) ->
                SummarizerSafeIncludeProjectionBuilder.containsAttachmentReference(text)
            }
        ) {
            sb.append("\n\n").append(ATTACHMENT_RULE)
        }
        sb.append("\n\n").append(OUTLINE_CONTEXT_RULE)
        sb.append(if (existingOutline.isBlank())
            "\n\nFirst outline example: {\"section_edits\":[],\"new_sections\":\"## Topic\\n- Detail\"}"
        else
            "\n\nExisting section example (only if S1 needs rewriting): {\"section_edits\":[{\"section\":\"S1\",\"content\":\"## Topic\\n- Updated detail\"}],\"new_sections\":\"\"}")
        sb.append("\n\nOutline so far:\n")
        sb.append(OutlineSections.render(existingOutline).ifBlank { "None yet." })
        sb.append("\n\nNew messages to outline:\n")
        for ((role, text) in messages) {
            sb.append('\n').append(role).append(": ").append(text).append('\n')
        }
        return sb.toString()
    }

    fun outlineTagsRequestBody(outline: String): String =
        OUTLINE_TAGS_INSTRUCTION + "\n\nChat outline:\n" + outline

    fun imageSummaryRequestBody(instruction: String, imagePrompt: String): String =
        instruction + "\n\nImage prompt:\n" + imagePrompt

    /** The shipped prompt text for a slot, or empty for slots three to five. */
    fun shippedPrompt(slot: Int): String = when (slot) {
        0 -> STORYTELLER
        1 -> REPORTER
        else -> ""
    }

    /** Retires the old setting-driven word ceiling in saved custom prompts. */
    fun render(prompt: String): String = prompt
        .replace(Regex("""(?i)\bunder\s+\{length\}\s+words"""),
            "at the length needed for conversation continuity")
        .replace("{length}", "the length needed for conversation continuity")

    /**
     * Owner-authored (Aug 29 2026). Added to a fold-in call only when the
     * departing messages carry an attachment marker. Folding deletes the
     * original message, so the summary becomes the only place left that can
     * record where an attachment entered the conversation and why it mattered.
     * The attachment itself is excluded because it travels in its own block in
     * whatever form the user has it in now; what was actually SAID about it in
     * the conversation is ordinary conversation and is summarized normally.
     *
     * This is app scaffolding, not one of the editable slot prompts, so the
     * rule holds whichever prompt the user has selected.
     */
    val ATTACHMENT_RULE = """
Some messages below contain an <attachment-reference> marker showing where a file was introduced. For each marker, preserve that the attachment was introduced there, copy its ID exactly, and preserve the surrounding conversation that explains why it mattered or what was being discussed about it.

Do not independently summarize or reproduce the attachment itself. However, facts or details from the attachment that were explicitly discussed in the conversation should be preserved normally as part of that conversation.
    """.trimIndent()

    /**
     * Owner-approved (Nov 2 2026). Compaction only adds: the app keeps the
     * existing compacted text exactly as stored and appends the AI's reply
     * after it, so the AI receives that text as context only. This is app
     * scaffolding, not one of the editable prompts, so it holds whichever
     * prompt the user has selected.
     */
    val COMPACTION_CONTEXT_RULE = """
MANUAL COMPACTION INSTRUCTIONS

The existing compacted text below is kept exactly as saved. Your reply will be added after it. Use the existing text only as context: to understand the conversation and to avoid repeating it. Do not rewrite, correct, shorten, or reproduce any of it.

Summarize only the new messages. If they correct or change something in the existing text, record that change in your new summary.

Reply with the new summary only, with no introduction or comments about this process.
    """.trimIndent()

    /**
     * The complete user-message body of one compaction call: the rendered
     * prompt, the context-only rule, the existing compacted text, and the new
     * messages under plain "Existing compacted text:" / "New messages to
     * summarize:" labels.
     */
    fun foldInRequestBody(
        renderedPrompt: String,
        existingSummary: String,
        departingMessages: List<Pair<String, String>>
    ): String {
        val sb = StringBuilder(renderedPrompt)
        if (departingMessages.any { (_, text) ->
                SummarizerSafeIncludeProjectionBuilder.containsAttachmentReference(text)
            }
        ) {
            sb.append("\n\n").append(ATTACHMENT_RULE)
        }
        sb.append("\n\n").append(COMPACTION_CONTEXT_RULE)
        sb.append("\n\nExisting compacted text:\n")
        sb.append(existingSummary.ifBlank { "None yet." })
        sb.append("\n\nNew messages to summarize:\n")
        for ((role, text) in departingMessages) {
            sb.append('\n').append(role).append(": ").append(text).append('\n')
        }
        return sb.toString()
    }

    /** Adds a compaction's new part after the existing compacted text,
     *  leaving the existing text exactly as it was. */
    fun appendCompaction(existing: String, addition: String): String = when {
        addition.isBlank() -> existing
        existing.isBlank() -> addition
        existing.endsWith("\n\n") -> existing + addition
        existing.endsWith("\n") -> existing + "\n" + addition
        else -> existing + "\n\n" + addition
    }
}
