# Phosphor Shines Work Tracker

**December 27, 2026** · [Open Pull Requests](https://github.com/SoulPhosphor/speak-gpt/pulls) · [Merged Work](https://github.com/SoulPhosphor/speak-gpt/pulls?q=is%3Apr+is%3Amerged+sort%3Aupdated-desc) · [Document Guide](#document-guide) · [Chat Screen Performance Plan](#chat-screen-performance-plan) · [Deferred Work](#deferred-work)

## Work Order

**First Client Recovery · Unresolved.** Some conversations are still missing and earlier imports left [duplicate copies](duplicated-chats.md). Backup tests did not establish that these conversations were recovered. Compare a disposable copy of the first client export with a copy of the current collection before any live import or cleanup. Account for missing chats, exact copies and divergent versions. Preserve unique messages, documents and settings. No deletion is authorized.

**Resume Large Chat Storage at [Storage Integration](#very-large-posts-and-chat-storage) (C).** Backup recovery merged in [#375](https://github.com/SoulPhosphor/speak-gpt/pull/375). Integration is paused. When resumed, check the existing database support and connect the app’s readers and writers while keeping migration off. Verification and activation (D) follow separately.

[Chat performance](#proposed-repair-order) and the numbered voice and memory work are independent of storage. Neither is a prerequisite for resuming it. Use the assignment name in handoffs. If work pauses, update its resume point here.

### Voice and Memory

#### Phone Verification

Group steps 1 through 4 in one phone session when practical. Reuse the same long recordings for transcription and punctuation. Record freezes, speech accuracy, punctuation and memory updates separately so a failed check only reopens the affected behavior.

| Step | Work | Status | Finish When |
| --- | --- | --- | --- |
| 1 | [Fix Screen Freezes](#fix-screen-freezes) | Automated Checks Passed · Phone Check Open | The cause is isolated, the same action works after the fix and a regression test protects it. |
| 2 | [Transcribe While Speaking](completed/voice-memory-plan-2026-12-14.md#transcribe-while-speaking) | [Merged #354](https://github.com/SoulPhosphor/speak-gpt/pull/354) · Phone Check Open | Long turns finish faster without lost speech, duplicate words, broken cancellation or unsafe memory use. |
| 3 | [Improve Punctuation](completed/voice-memory-plan-2026-12-14.md#improve-punctuation) | Automated Checks Passed ([#364](https://github.com/SoulPhosphor/speak-gpt/pull/364)) · Phone Check Open | The same recordings demonstrate better sentence boundaries without changing meaning. |
| 4 | [Verify and Repair Memory Updates](#saved-memory-and-recall) | Automated Checks Passed ([#366](https://github.com/SoulPhosphor/speak-gpt/pull/366)) · Phone Check Open | A corrected fact survives review and restart, reaches the right conversation and stays out of unrelated replies. |

#### Memory Features

Scanner date suggestions, memory fading and always included memories remain planned. Fading still needs timing and default decisions.

Use the merged date support in step 5 for step 6. Include a date regression check with scanner verification. Steps 7 and 8 can share test data for memory selection, but each retains its own behavior and approval requirements.

| Step | Work | Status | Finish When |
| --- | --- | --- | --- |
| 5 | [Add Dates to Memories](#add-dates-to-memories) | [Merged #367](https://github.com/SoulPhosphor/speak-gpt/pull/367) | Dates work across midnight, time zones, edits and restore without requiring always included memories. |
| 6 | [Let the Scanner Suggest Dates](#let-the-scanner-suggest-dates) | Planned | Proposals use the original message date, handle uncertainty and can be reviewed before saving. |
| 7 | [Add Memory Fading](#add-memory-fading) | Planned | Retirement and reinstatement work as approved, with sources intact. |
| 8 | [Add Always Included Memories](#add-always-included-memories) | Planned | Selected memories respect permissions and appear once even if date or search also selects them. |

For an assigned step, read its linked instructions and the [working rules](CLAUDE.md). Keep diagnosis, repair and verification together. Check open work before editing. Resolve only the product decisions needed for that step. A plan entry alone does not authorize a change in app behavior.

Independent memory repairs can proceed with migration off.

## Fix Screen Freezes

[Open Fix Screen Freezes](tests/2026-12-27-Voice-and-Screen-Freezes.md#fix-screen-freezes)

## Transcribe While Speaking

[Open Transcribe While Speaking](tests/2026-12-27-Voice-and-Screen-Freezes.md#transcribe-while-speaking)
The long recording comparison remains unverified on a phone. Punctuation work merged separately in #364.

## Dates and Memory Behavior

### Add Dates to Memories

[Open Add Dates to Memories](planning/2026-12-25-Memory-Dates-and-Behavior.md#add-dates-to-memories)

### Let the Scanner Suggest Dates

[Open Let the Scanner Suggest Dates](planning/2026-12-25-Memory-Dates-and-Behavior.md#let-the-scanner-suggest-dates)

### Add Memory Fading

[Open Add Memory Fading](planning/2026-12-25-Memory-Dates-and-Behavior.md#add-memory-fading)

### Add Always Included Memories

[Open Add Always Included Memories](planning/2026-12-25-Memory-Dates-and-Behavior.md#add-always-included-memories)

## Completed Voice and Performance Work

[Open Completed Voice and Performance Work](completed/2026-12-27-Completed-Voice-and-Performance-Work.md#completed-voice-and-performance-work)

## Saved Memory and Recall

[Open Saved Memory and Recall](tests/2026-12-27-Saved-Memory-and-Recall.md#saved-memory-and-recall)

## App Memory and Backup

[Open App Memory and Backup](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#app-memory-and-backup)

## Deferred Work

| Item | Preserve for Later |
| --- | --- |
| **Very large posts** | [Track assignments A through D](#very-large-posts-and-chat-storage). This work stays outside the numbered queue. |
| Parallel responses | [#252](https://github.com/SoulPhosphor/speak-gpt/pull/252), [#341](https://github.com/SoulPhosphor/speak-gpt/pull/341) and [#342](https://github.com/SoulPhosphor/speak-gpt/pull/342) landed. The [acceptance record](parallel-experimental-mode-plan.md) distinguishes automated coverage from device and provider checks. |
| Appearance | Review [#302](https://github.com/SoulPhosphor/speak-gpt/pull/302) and [#304](https://github.com/SoulPhosphor/speak-gpt/pull/304) against the current [appearance audit](ui-theme-readiness-audit.md) before resuming. Keep palette redesign paused. |
| Other investigations | [Timeout reporting](N2%20Error%20Investigation.md) and [drawer observations](drawer-and-chat-opening-plan.md) are separate from the current priorities. |
| Later memory features and proposals | [Decisions and approval limits](planning/2026-12-25-Memory-Dates-and-Behavior.md#deferred-memory-features) |

### Very Large Posts and Chat Storage

| Work | Status |
| --- | --- |
| A · Long Message Display | [Display checks](https://github.com/SoulPhosphor/speak-gpt/pull/368) complete |
| B · Backup and Restore | Merged [B1](https://github.com/SoulPhosphor/speak-gpt/pull/373), [B2](https://github.com/SoulPhosphor/speak-gpt/pull/374) and [B3](https://github.com/SoulPhosphor/speak-gpt/pull/375) |
| C · Storage Integration | Deferred. Recheck Stage 2 foundations before use. Complete resumable migration and integration with all readers and writers, including outstanding readable export work from Stage 7. Verify exact copies, resume and rollback with activation off. |
| D · Verification and Activation | Deferred. Rehearse migration, backup, restore and rollback end to end. Keep originals and activation off until the readiness checks, phone recovery backup and separate activation approval are complete. |

**After Activation · Unscheduled.** The [original storage design](chat-storage-and-backup-plan.md#8-stage-dependencies) still calls for loading long chats in pages when reading and sending (10), processing search, lists and summaries in smaller batches (11), loading document text only when needed (12), and retiring original files only after a verified post-activation recovery backup and the separate safeguards (13). Check what integration actually delivered before scheduling anything. Activation alone does not complete these items.

[Results and requirements](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#very-large-posts-and-chat-storage) · [Storage design](chat-storage-and-backup-plan.md). Retain originals and keep activation off pending readiness, phone recovery and separate approval.

## Chat Screen Performance Plan

Separate from the numbered queue and A through D. Preserve outstanding phone checks. New production logging and settings require separate approval.

### Proposed Repair Order

| Work | Status |
| --- | --- |
| P0 · Investigation | [Measured](tests/2026-12-27-Chat-Screen-Performance.md#chat-screen-performance-investigation) |
| P1 · Investigate and Fix Startup Position and Avatar Flashes | [Merged #370](https://github.com/SoulPhosphor/speak-gpt/pull/370) |
| P2 · Initialize Device Speech on Demand | [Merged #372](https://github.com/SoulPhosphor/speak-gpt/pull/372) |
| P3 · Reduce Repeated Text Layout | [Merged #371](https://github.com/SoulPhosphor/speak-gpt/pull/371) |
| P4 · Reduce Formatted Reply Work | [In Review #376](https://github.com/SoulPhosphor/speak-gpt/pull/376) |
| P5 and P6 · Opening and Transition Delays | Proposed together. If assigned, compare opening the same chat with and without a document, then check empty chats and drawer transitions in the same run. Isolate only reproducible delays. |

Report the time from the tap until the app accepts input, visible stalls and regressions. Separate internal timings from end to end results. If user impact is unknown, say so. A faster internal operation alone does not establish that the app feels faster.

[Completion criteria](tests/2026-12-27-Chat-Screen-Performance.md#proposed-repair-order)

## Chat Screen Performance Investigation

[Historical controls, measurements and phone coverage](tests/2026-12-27-Chat-Screen-Performance.md#chat-screen-performance-investigation)

### Regression Checks

[Required comparisons](tests/2026-12-27-Chat-Screen-Performance.md#regression-checks)

<a name="voice-and-profile-repairs-during-step-1"></a>
[Voice and Profile Repairs During Step 1](tests/2026-12-27-Voice-and-Screen-Freezes.md#voice-and-profile-repairs-during-step-1)

<a name="p2--initialize-device-speech-on-demand"></a>
[P2 · Initialize Device Speech on Demand](tests/2026-12-27-Chat-Screen-Performance.md#p2--initialize-device-speech-on-demand)

<a name="p3--reduce-repeated-text-layout"></a>
[P3 · Reduce Repeated Text Layout](tests/2026-12-27-Chat-Screen-Performance.md#p3--reduce-repeated-text-layout)

<a name="p1--investigate-and-fix-startup-position-and-avatar-flashes"></a>
[P1 · Investigate and Fix Startup Position and Avatar Flashes](tests/2026-12-27-Chat-Screen-Performance.md#p1--investigate-and-fix-startup-position-and-avatar-flashes)

<a name="historical-controls"></a>
[Historical Controls](tests/2026-12-27-Chat-Screen-Performance.md#historical-controls)

<a name="measurement-protocol"></a>
[Measurement Protocol](tests/2026-12-27-Chat-Screen-Performance.md#measurement-protocol)

<a name="interpretation-and-priorities"></a>
[Interpretation and Priorities](tests/2026-12-27-Chat-Screen-Performance.md#interpretation-and-priorities)

<a name="recorded-measurements"></a>
[Recorded Measurements](tests/2026-12-27-Chat-Screen-Performance.md#recorded-measurements)

<a name="pixel-8-coverage"></a>
[Pixel 8 Coverage](tests/2026-12-27-Chat-Screen-Performance.md#pixel-8-coverage)

## Other Work to Verify When Assigned

- **Recovery.** Check the [old restore report](legacy/restore-handoff-2026-09-25.md) and [locked storage design](legacy/Stage%204%20Silent%20Audit%20Repair) against the current Beta before carrying forward an old defect. Keep the remaining device acceptance separate from the restore changes in [#123](https://github.com/SoulPhosphor/speak-gpt/pull/123). Never treat a failed read as an empty chat.
- **Attachments and images.** Check remaining image send, conversion and capability work against the [attachment plan](document-includes-plan.md). Confirm real image generation, profile image acceptance and speech playback separately from build results.
- **Older pull requests.** [Review outstanding branches](https://github.com/SoulPhosphor/speak-gpt/pulls) against current main before reusing work. Keep overlapping candidates separate until their differences are understood. Age alone never justifies closing or merging them.

## Document Guide

| Area | Where to Look |
| --- | --- |
| Working rules | [Branches, approvals, tests and review](CLAUDE.md) |
| Memory | [Development plan](conversation_recall_plan.md) · [Recall reliability](conversation_recall_reliability.md) · [Audit](memory-audit.md) · [Design reference](Memory%20System/dynamic_memory_plan.md) |
| Speech | [Completed Voice Plan](completed/voice-memory-plan-2026-12-14.md) · [Local STT benchmark (Whisper / Moonshine v2 / Parakeet)](local-stt-benchmark-2026-12-24.md) · [API dictation](api-voice-service-plan.md) · [Speech playback and model picker](tts-api-models-implementation-status.md) |
| Editable documents | [Editor, AI access and verification](editable-documents.md) · Beta corrections awaiting verification |
| Chat | [Chat design entry point](chat-redesign-handoff.md) · [Design](chat-redesign-plan.md) · [Implementation](chat-redesign-implementation-playbook.md) · [Keyboard](chat-keyboard-behavior.md) · [Parallel responses](parallel-experimental-mode-plan.md) |
| Context and costs | [Summary](conversation-summary-plan.md) · [Errors](conversation-summary-errors.md) · [Attachments](document-includes-plan.md) · [Usage and cost](usage-and-cost.md) |
| Backup and restore | [Storage](chat-storage-and-backup-plan.md) · [Companions](companion-roleplay-backup-plan.md) · [Portable settings](docs/portable-settings-audit.md) · [Approved wording](phase-11-backup-restore-copy.md) |
| Images and navigation | [Drawer](drawer-design-spec.md) · [Gallery](image-gallery-spec.md) · [Generation](image-generation-current-status.md) · [Profiles](profile-images-plan.md) |
| Interface | [Style guide](ui-style-guide.md) · [Adoption](ui-style-adoption.md) · [Redesign](ui-redesign-plan.md) · [Palette Designer](palette-designer.html) |
| Diagnostics | [Error codes](ERROR_CODES.md) · [N2 investigation](N2%20Error%20Investigation.md) |
| Historical records | [Legacy folder](legacy/) · [October roadmap](legacy/project-plan.md) · [Drawer and recovery rollout](legacy/drawer-image-gallery-implementation-plan.md) · [Restore test matrix](legacy/phase-12-backup-restore-integrity-audit-and-repair-plan.md) · [Old client restore concerns](legacy/restore-handoff-2026-09-25.md) |

## Keeping This Page Current

Keep `project-plan.md` to current status, next work, completion criteria and links. Put test reports and measurements in `tests/` with a descriptive Title Case topic and date in both filename and heading. Move superseded material to `legacy/` after preserving decisions and open checks. Update and verify links when moving content. Read only the linked material relevant to the assignment. Findings do not add work to the queue without owner approval.

Keep the step numbers stable. Update the affected row and mark work as next only when assigned. If a major defect interrupts the list, record the paused step and the precise place to resume. Return there after the repair. Link the pull request and record the remaining uncertainty in the same work. Keep measurements in their existing evidence files. Record progress and the exact resume point here or in the linked pull request so the owner can resume without reconstructing prior sessions. Give a handoff only for remaining assigned work. If the series is finished, say so. Keep the next action on this page or the pull request. A pending test alone never needs a handoff.

Archive a superseded work order only after preserving open risks, decisions and exact approved wording. Check references after moving it. Historical instructions never direct a new build, migration or merge. Keep existing acceptance requirements until they are verified or explicitly revised.
