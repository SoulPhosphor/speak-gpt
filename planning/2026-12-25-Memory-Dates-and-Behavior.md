# Memory Dates and Behavior · December 25, 2026

[Work Order](../project-plan.md#work-order) · Date in the title identifies this collection. Individual results retain their original dates.

## Dates and Memory Behavior

Read the [memory design](../conversation_recall_plan.md#remaining-memory-work) for approval details. Existing decisions stand. Recommendations below guide implementation discussions.

### Add Dates to Memories

[Step 5 implementation](https://github.com/SoulPhosphor/speak-gpt/pull/367). These December 25 decisions replace the older date proposals.

- Keep one important date separate from source dates. Offer One-Time (3 days before, 2 after), Monthly (2 before, 1 after) and Yearly (7 before, 0 after). Use the last available day in shorter months and preserve the original day for later occurrences.
- Put date controls inside full details. Use Has Date in both browser and Pending filters. Leave browsing cards alone until their separate redesign. No Dates view.
- Automatic reminders start on globally and per date. Turning them off preserves search and relative timing. Bringing It Up offers When It Fits, Only if I Bring It Up and Other.
- Share Today’s Date starts on in Chat Behaviors. Keep the header and reminders before chat history, without bullets. Exclude both from roleplay. Skip event states, follow-up labels, discussion tracking and elapsed time since the last conversation.

### Let the Scanner Suggest Dates

Use the original message's local day for “tomorrow,” even if the scan runs weeks later. Test a conversation crossing midnight and an unknown time zone. Leave ambiguous dates for review. Split temporary plans from lasting preferences. A rescheduled event must reach review as a change.

### Add Memory Fading

Keep time since discussion separate from the event date. Confirm timing and defaults before implementation. Verify long gaps, retirement, reinstatement and preservation of sources. Sending a memory automatically must never count as renewed interest.

### Add Always Included Memories

Reuse the approved permission controls. Test overlap with dated, searched and manually selected memories. Preserve scope, access and the user's choices.

## Deferred Memory Features

| Item | Preserve for Later |
| --- | --- |
| Later memory features | Preserve the [approved specifications](planning/project-plan_2026-08-03_feature-specs.md) for the budget calculator, computer review and auditor, in that order. No change to their approval gates. Computer review must keep proposals under phone validation and Pending review. |
| Context Helper future ideas *(proposed — not approved to build yet)* | (1) Optional **topic + situation/cue** lookup mode (still 1–2 short lines) so behavioral/interaction pattern memories can be found when a moment fits even if the topic words don't match, without loading the whole profile on casual messages. (2) Optional **skip-when-unneeded** cost saver so the API helper only runs when free on-device search needs help (short/ambiguous turns or no strong local match), paired with a separate fast/budget or free-tier model. |
