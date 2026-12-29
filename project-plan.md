# Phosphor Shines Work Tracker

Updated December 27, 2026

## Work Order

**Implemented** means the change is on main. Open phone checks stay in the last column. Each list keeps its original order. [Large Chat Storage](#very-large-posts-and-chat-storage) · [Chat Performance](#proposed-repair-order) · [First Client Recovery](#first-client-recovery)

### Summary Refinement

**In Review** · Verify automatic activation, redo from the original input, recovery after deletion, per-tab token estimates and editable copies of protected prompts.

### Voice and Memory

| Step | Work | Implementation | Verification and Remaining Work |
| --- | --- | --- | --- |
| 1 | [Fix Screen Freezes](#fix-screen-freezes) | **Implemented** | Automated Checks Passed · Phone Check Open. The cause is isolated, the same action works after the fix and a regression test protects it. |
| 2 | [Transcribe While Speaking](completed/voice-memory-plan-2026-12-14.md#transcribe-while-speaking) | **Implemented** | [Merged #354](https://github.com/SoulPhosphor/speak-gpt/pull/354) · Phone Check Open. Long turns finish faster without lost speech, duplicate words, broken cancellation or unsafe memory use. |
| 3 | [Improve Punctuation](completed/voice-memory-plan-2026-12-14.md#improve-punctuation) | **Implemented** | Automated Checks Passed ([#364](https://github.com/SoulPhosphor/speak-gpt/pull/364)) · Phone Check Open. The same recordings demonstrate better sentence boundaries without changing meaning. |
| 4 | [Verify and Repair Memory Updates](#saved-memory-and-recall) | **Implemented** | Automated Checks Passed ([#366](https://github.com/SoulPhosphor/speak-gpt/pull/366)) · Phone Check Open. A corrected fact survives review and restart, reaches the right conversation and stays out of unrelated replies. |
| 5 | [Add Dates to Memories](#add-dates-to-memories) | **Implemented** | [Merged #367](https://github.com/SoulPhosphor/speak-gpt/pull/367). Dates work across midnight, time zones, edits and restore without requiring always included memories. |
| 6 | [Let the Scanner Suggest Dates](#let-the-scanner-suggest-dates) | **Planned** | Proposals use the original message date, handle uncertainty and can be reviewed before saving. |
| 7 | [Add Memory Fading](#add-memory-fading) | **Planned** | Retirement and reinstatement work as approved, with sources intact. |
| 8 | [Add Always Included Memories](#add-always-included-memories) | **Planned** | Selected memories respect permissions and appear once even if date or search also selects them. |

Group steps 1 through 4 in one phone session when practical. Reuse the same long recordings for transcription and punctuation. Record freezes, speech accuracy, punctuation and memory updates separately so a failed check only reopens the affected behavior.
Use the merged date support in step 5 for step 6. Include a date regression check with scanner verification. Steps 7 and 8 can share test data for memory selection, but each retains its own behavior and approval requirements.

For an assigned step, read its linked instructions and the [working rules](CLAUDE.md). Keep diagnosis, repair and verification together. Check open work before editing. Resolve only the product decisions needed for that step. A plan entry alone does not authorize a change in app behavior.

Independent memory repairs can proceed with migration off.

## First Client Recovery

**Partially Implemented.** Repeat imports can match some earlier copies. Existing [duplicates](duplicated-chats.md) and missing chats remain unresolved.
Reproduce missing chats and repeat imports with disposable data. The [backup repair](https://github.com/SoulPhosphor/speak-gpt/pull/375) did not verify the owner’s collection.

**Finish when** every original conversation is accounted for, reimporting adds no duplicate copies, and existing duplicates are resolved without losing unique messages, attachments, settings or bookmarks. Preserve differing versions for review. Check copies of both collections before any live import. No deletion is authorized. If the files are unavailable, record what remains unverified.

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
| **Very large posts** | [Track assignments A through H](#very-large-posts-and-chat-storage). This work stays outside the numbered queue. |
| Parallel responses | [#252](https://github.com/SoulPhosphor/speak-gpt/pull/252), [#341](https://github.com/SoulPhosphor/speak-gpt/pull/341) and [#342](https://github.com/SoulPhosphor/speak-gpt/pull/342) landed. The [acceptance record](parallel-experimental-mode-plan.md) distinguishes automated coverage from device and provider checks. |
| Appearance | Review [#302](https://github.com/SoulPhosphor/speak-gpt/pull/302) and [#304](https://github.com/SoulPhosphor/speak-gpt/pull/304) against the current [appearance audit](ui-theme-readiness-audit.md) before resuming. The color theme picker is in review with Rhubarb Dark as the initial palette. Check the glow and dashed active model border on a phone. |
| Other investigations | [Timeout reporting](N2%20Error%20Investigation.md) and [drawer observations](drawer-and-chat-opening-plan.md) are separate from the current priorities. |
| Later memory features and proposals | [Decisions and approval limits](planning/2026-12-25-Memory-Dates-and-Behavior.md#deferred-memory-features) |

### Very Large Posts and Chat Storage

**C · Storage Integration** is implemented. **D · Activation remains disabled.** Encrypted preferences stay authoritative until a separate approved migration. Keep original files. The first client recovery issue remains separate.

| Step | Work | Implementation | Verification and Remaining Work |
| --- | --- | --- | --- |
| A | Long Message Display | **Implemented** | [#368](https://github.com/SoulPhosphor/speak-gpt/pull/368) · Display checks passed. |
| B1 | Database Restore Foundations | **Implemented** | [#373](https://github.com/SoulPhosphor/speak-gpt/pull/373) · Staged restore checks passed. |
| B2 | Database Restoration and Repair | **Implemented** | [#374](https://github.com/SoulPhosphor/speak-gpt/pull/374) · Database recovery checks passed. |
| B3 | Existing Storage Recovery | **Implemented** | [#375](https://github.com/SoulPhosphor/speak-gpt/pull/375) · Large restore rehearsal passed. Phone recovery check remains open. |
| C1 | Storage Foundations | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/378)** | Isolate metadata reads, distinguish unsaved histories, verify row consistency and read large document state. [Audit and checks](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#storage-integration) |
| C2 | Staging and Verification | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/380)** | Separate and reconstruct attachment text, stream exact comparisons and resume one conversation at a time. Preserve distinct IDs and damaged originals. |
| C3 | Storage Compatibility | **Implemented** | Route foreground, background, recovery and backup access by authority. Verify both stores, including pending chats and repaired histories. |
| C3a | Backup Capture | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/382)** | Capture the authoritative source and matching receipt. Verify outline settings survive staging. |
| C3b | Chat Operations | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/383)** | Route histories, metadata, pending chats, background access and repair. |
| C3c | Restore Compatibility | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/385)** | Route restore transactions and verify replacement and rollback on both stores. |
| C4 | Migration and Recovery | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/387)** | Startup, writer gating, publication and rollback verified with activation off. [Results](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#c4-migration-and-recovery--december-28-2026) |
| C5 | Readable Export | **[Implemented](https://github.com/SoulPhosphor/speak-gpt/pull/389)** | [Viewer format](docs/readable-chat-format.md) · [Results](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#c5-readable-export--december-28-2026) |
| D | Verification and Activation | **Original Checks Passed** | Verify the retained chat connection against the [activation checklist](#chat-storage-activation-checklist). [Original recovery results](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#d-verification-and-activation-readiness) apply to the earlier implementation. |
| E | Open and Send Without Loading the Entire Chat | **Screen Changes Deferred** | Keep continuous scrolling and complete histories. Revisit the existing paging tools only if representative chats show a serious need. |
| F | Limit History Reads in Search, Lists and Summaries | **Partially Implemented** | Search revision tracking is implemented. Replace remaining full history reads with smaller batches. Verify matching results. |
| G | Load Document Text Only When Needed | **Partially Implemented** | Separate document text storage is implemented. Connect the screen and request builder so opening a chat skips unused document text. Verify included text reaches the request. |
| H | Retire Original Storage Files | **Pending** | Require a verified recovery backup from the active database and a matching receipt before removal. Preserve damaged files and verify interrupted cleanup resumes safely. |

#### Database Design Decisions

Future features should reuse an existing appropriate encrypted database by default. A new database requires a documented architectural justification, a managed connection lifecycle and measured startup performance. Existing databases should remain separate unless consolidation offers a demonstrated benefit.

Keep SQLCipher and WAL. Defer raw-key conversion and preserve key interpretation. Keep complete histories and continuous scrolling. Defer selective loading and new limits. Next, investigate [editable document header startup](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#100-message-comparison-with-attachments-and-editable-documents) in a separate PR after the chat connection change merges. This is independent of E and G.

#### Chat Storage Activation Checklist

- Compare matched cold starts, warm reopens and drawer switches against preferences. Measure latest visible text and actual typing separately. Require no repeatable material regression in representative use. The 640 ms emulator goal is advisory. Confirm responsiveness on physical hardware.
- Verify ordinary and mixed chats, images, PDFs, artifacts and editable drafts. Keep continuous scrolling, bookmarks, search, folders, pins, sends, edits, deletions, regeneration, variants and background replies intact. Check unfinished edits, keyboard input, returning to the app and process restart.
- Pass current Android Checks and manual storage readiness on the candidate. Verify both stores, older backups, recovery over 64 MiB, interrupted migration, locked or damaged data, low space, replacement and rollback. Compare ordered messages, IDs, numbering, relationships, settings, attachments and exports.
- Keep database authority confined to disposable emulator tests until separately authorized. Require owner confirmation of a fresh successful recovery backup on current phone data, explicit activation approval and a separate reviewed, green activation PR. Verify postmerge checks, side-by-side Beta publication and on-device behavior. Keep original-file removal separate under H.

<a name="after-activation"></a>

E through H correspond to [original storage stages 10 through 13](chat-storage-and-backup-plan.md#8-stage-dependencies), respectively. If an earlier change finishes a later row, mark it Implemented with its evidence in the same update. Skip completed work.

[Results and requirements](tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#very-large-posts-and-chat-storage) · [Storage design](chat-storage-and-backup-plan.md). Retain originals and keep activation off pending readiness, phone recovery and separate approval.

## Chat Screen Performance Plan

Separate from the numbered queue and A through H. Preserve outstanding phone checks. New production logging and settings require separate approval.

### Proposed Repair Order

| Step | Work | Implementation | Verification and Remaining Work |
| --- | --- | --- | --- |
| P0 | Investigation | **Completed** | [Measured](tests/2026-12-27-Chat-Screen-Performance.md#chat-screen-performance-investigation) |
| P1 | Investigate and Fix Startup Position and Avatar Flashes | **Implemented** | [Merged #370](https://github.com/SoulPhosphor/speak-gpt/pull/370) |
| P2 | Initialize Device Speech on Demand | **Implemented** | [Merged #372](https://github.com/SoulPhosphor/speak-gpt/pull/372) |
| P3 | Reduce Repeated Text Layout | **Implemented** | [Merged #371](https://github.com/SoulPhosphor/speak-gpt/pull/371) |
| P4 | Reduce Formatted Reply Work | **Implemented** | [Merged #376](https://github.com/SoulPhosphor/speak-gpt/pull/376) · [Results and phone checks](tests/2026-12-27-Chat-Screen-Performance.md#p4--reduce-formatted-reply-work) |
| P5 | Isolate Document Opening Cost | **Proposed** | Compare the same chat with and without a document. |
| P6 | Recheck Remaining Startup and Transition Delays | **Proposed** | If assigned, reuse the P5 run for empty chats and drawer transitions. |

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

[Open Pull Requests](https://github.com/SoulPhosphor/speak-gpt/pulls) · [Merged Work](https://github.com/SoulPhosphor/speak-gpt/pulls?q=is%3Apr+is%3Amerged+sort%3Aupdated-desc)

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
| Interface | [Style guide](ui-style-guide.md) · [Adoption](ui-style-adoption.md) · [Redesign](ui-redesign-plan.md) · [Palette Designer](design/themes/palette-designer.html) |
| Diagnostics | [Error codes](ERROR_CODES.md) · [N2 investigation](N2%20Error%20Investigation.md) |
| Historical records | [Legacy folder](legacy/) · [October roadmap](legacy/project-plan.md) · [Drawer and recovery rollout](legacy/drawer-image-gallery-implementation-plan.md) · [Restore test matrix](legacy/phase-12-backup-restore-integrity-audit-and-repair-plan.md) · [Old client restore concerns](legacy/restore-handoff-2026-09-25.md) |

## Keeping This Page Current

Keep `project-plan.md` to current status, next work, completion criteria and links. Put test reports and measurements in `tests/` with a descriptive Title Case topic and date in both filename and heading. Move superseded material to `legacy/` after preserving decisions and open checks. Update and verify links when moving content. Read only the linked material relevant to the assignment. Findings do not add work to the queue without owner approval.

Keep every step in its original order, including completed steps. On merge, mark the row Implemented and link the PR. Keep pending checks in the verification column. Preserve reference numbers and update the affected status in the same edit. If a major defect interrupts the list, record the paused step and the precise place to resume. Return there after the repair. Link the pull request and record the remaining uncertainty in the same work. Keep measurements in their existing evidence files. Record progress and the exact resume point here or in the linked pull request so the owner can resume without reconstructing prior sessions. Give a handoff only for remaining assigned work. If the series is finished, say so. Keep the next action on this page or the pull request. A pending test alone never needs a handoff.

Archive a superseded work order only after preserving open risks, decisions and exact approved wording. Check references after moving it. Historical instructions never direct a new build, migration or merge. Keep existing acceptance requirements until they are verified or explicitly revised.
