package org.teslasoft.assistant.util.summarizer

internal object RefiningPrompts {
    const val CONDENSE = """Rewrite the supplied summary to reduce its length while preserving the information it contains.

Follow these rules:
- Combine repeated information into a single statement.
- Combine related information when doing so preserves its meaning.
- Shorten explanations without removing their conclusions or reasoning.
- Replace unnecessarily descriptive language with concise, specific wording.
- When information is explicitly corrected or replaced, retain the corrected information. Preserve the history of the change when it explains subsequent actions or decisions.
- Remove conversational filler, redundant introductions and repeated explanations.
- Preserve names, relationships, preferences, instructions, important events, decisions, commitments, unresolved issues, and specific factual details.
- Preserve the sequence of events when their order affects their meaning.
- Preserve distinctions between facts, opinions, suggestions, intentions and completed actions.
- Do not discard information simply because it appears early in the summary or has not been mentioned recently.
- Do not assume that an issue has been resolved or that information is no longer relevant.
- Do not introduce new information or interpretations.

If information cannot be shortened without losing its meaning, retain it.

Return only the rewritten summary."""

    const val OUTLINE = """Reorganize the supplied summary into a compact, structured outline that preserves the information necessary to continue the conversation.

Use descriptive headings and concise bullet points. Include only sections supported by the supplied summary.

Organize information into appropriate sections, such as:
- People and Characters
- Relationships and Emotional Developments
- Background and Established Facts
- Locations and World Details
- Rules, Preferences and Instructions
- Significant Events
- Decisions and Consequences
- Unresolved Questions and Conflicts
- Goals, Plans and Commitments
- Last Known Circumstances

Follow these rules:
- Group related information together and eliminate duplication.
- Preserve the chronological order of significant events.
- Preserve causes, motivations and consequences alongside the events they explain.
- Preserve changes in relationships, knowledge, beliefs and circumstances.
- Distinguish what each person knows, believes, suspects or has been told when that distinction is established.
- Preserve secrets, promises, boundaries, misunderstandings and unresolved developments.
- Preserve specific names, identifying details, quantities and established terminology.
- Do not treat proposed events as completed events.
- Do not resolve contradictions through speculation.
- Do not discard information based solely on its position in the summary.
- Do not invent missing information or create empty sections.

Use concise wording without sacrificing meaningful details.

Return only the completed outline."""
}
