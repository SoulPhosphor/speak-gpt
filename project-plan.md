# Phosphor Shines Work Tracker

**December 19, 2026** · [Open Pull Requests](https://github.com/SoulPhosphor/speak-gpt/pulls) · [Merged Work](https://github.com/SoulPhosphor/speak-gpt/pulls?q=is%3Apr+is%3Amerged+sort%3Aupdated-desc) · [Document Guide](#document-guide) · [Deferred Work](#deferred-work)

Use this page for priorities and unfinished work. Open a linked pull request to see its latest state. A link records work on an item. Only a merge puts that change on `main`. Product decisions and test details stay in the linked plans.

## Current Priorities

| Work | Where It Stands | Next Useful Action |
| --- | --- | --- |
| **Voice and transcription** | Steps 1–7 merged. [#343](https://github.com/SoulPhosphor/speak-gpt/pull/343) covers recording ownership. [#344](https://github.com/SoulPhosphor/speak-gpt/pull/344) revises the [voice plan](voice-memory-plan-2026-12-14.md). | Next is 8, transcription while speaking. Punctuation follows in 9. |
| **Saved memory and recall** | Three audit repairs merged. [#345](https://github.com/SoulPhosphor/speak-gpt/pull/345) covers wasted search work and the historical November notes (`rag alteration notes November 14.md`, moving to `legacy/`). | Verify the remaining [retrieval risks](#saved-memory-and-recall) against current code. |
| **App memory and responsiveness** | Backup interference remains open after [#327](https://github.com/SoulPhosphor/speak-gpt/pull/327) and [#332](https://github.com/SoulPhosphor/speak-gpt/pull/332). Whisper and search can also compete for memory. | Separate [backup delays](#app-memory-and-backup) from voice model use. Coordinate model release with voice step 8. |

Independent work can proceed together. Before editing, check the affected files, shared behavior and open changes. Keep one implementer responsible for each change. If two tasks depend on the same model lifetime or storage operation, agree on the boundary before editing it. The owner chooses what starts.

## Voice

- [x] Chat closing and model picker freezes [#327](https://github.com/SoulPhosphor/speak-gpt/pull/327) [#328](https://github.com/SoulPhosphor/speak-gpt/pull/328), save safety [#329](https://github.com/SoulPhosphor/speak-gpt/pull/329), message display and history reads [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) [#331](https://github.com/SoulPhosphor/speak-gpt/pull/331), save and reply efficiency [#338](https://github.com/SoulPhosphor/speak-gpt/pull/338) [#339](https://github.com/SoulPhosphor/speak-gpt/pull/339) [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340).
- [x] **7. Recording ownership.** [#343](https://github.com/SoulPhosphor/speak-gpt/pull/343) merged at `b563ab1`. Preserve final microphone reads, Bluetooth routing, cancellation and immediate restart. Decoding still starts after Stop.
- [ ] **8. Transcribe while speaking.** Keep capturing during decoding. Compare identical recordings for lost or repeated words, delay after Stop, memory and recovery on the next turn. Preserve the whole recording fallback.
- [ ] **9. Improve punctuation.** Reuse the same audio. Locate where punctuation changes before adjusting transcription.

Use the [December work order](voice-memory-plan-2026-12-14.md). Until [#344](https://github.com/SoulPhosphor/speak-gpt/pull/344) lands, its proposed numbering above distinguishes the remaining work from the older phases. Check the actual merge state before resuming. Never start a separate session to watch checks.

## Saved Memory and Recall

**Saved memory** searches stored facts. **Conversation recall** finds earlier exchanges in the same chat. Both can supply context to a reply. Neither requires activating the new chat database.

| Evidence | What It Establishes |
| --- | --- |
| [#320](https://github.com/SoulPhosphor/speak-gpt/pull/320) | Companion ownership and sharing rules. Verify the original speaker and current listener separately when testing access. |
| [#321](https://github.com/SoulPhosphor/speak-gpt/pull/321) · [#324](https://github.com/SoulPhosphor/speak-gpt/pull/324) · [#325](https://github.com/SoulPhosphor/speak-gpt/pull/325) | Scanner response validation, evidence for corrections and protection against conflicting lore. Preserve these repairs. |
| [#289](https://github.com/SoulPhosphor/speak-gpt/pull/289) · [#292](https://github.com/SoulPhosphor/speak-gpt/pull/292) | Live recall is connected and was exercised on an emulator. The optional inspector remains separate. |
| [#293](https://github.com/SoulPhosphor/speak-gpt/pull/293) · [#295](https://github.com/SoulPhosphor/speak-gpt/pull/295) · [#299](https://github.com/SoulPhosphor/speak-gpt/pull/299) · [#301](https://github.com/SoulPhosphor/speak-gpt/pull/301) | More reliable retrieval, fewer repeated reads, current text checks and scoring changes. Use the [reliability record](conversation_recall_reliability.md) for later adjustments. |

**Recommended first check when assigned.** Follow one invented conversation from scanner draft through approval, restart, retrieval and the actual outgoing request to a mock endpoint. Include a correction, a different speaker and a follow-up where nothing should be recalled. Check the source, wording, owner and current fact at each step. Compare the same input with memory off. Record the first point of failure. Keep this one investigation together.

The [recorded scanner cases](memory%20baseline.md) test processing of saved model outputs. A new extraction from a configured provider and an assessment of its final answer require separate evidence and authorization for any paid calls. For conversation recall, use the app's fresh preference of **3 exchanges** first. Compare **8** on the same cases because the [evaluation](conversation_recall_reliability.md) uses a different default. Preserve user settings.

**Additional checks when relevant.** These are risks from the [December audit](memory-audit.md), not confirmed failures on the latest build. Start with a small synthetic case. Change behavior only after reproducing the problem and checking the intended rule.

- [ ] **Edits and relevance.** Change a carried memory to an unrelated subject. Check whether its previous score still selects it. Preserve genuine short follow-ups and current wording.
- [ ] **Missing targets.** Follow an unlinked suggestion through approval and search. Check that the user can find it again without widening its visibility.
- [ ] **What actually leaves the app.** Use a mock request to check disabled participation, speaker changes, edits or deletion while a send waits, and stale corrections. Compare the final request with the displayed source.
- [ ] **Search cost.** Confirm the outcome of [#345](https://github.com/SoulPhosphor/speak-gpt/pull/345). Measure the same small and large collections before further optimization. Avoid adding a cache or paid calls without evidence.

Use [Part M](conversation_recall_plan.md#part-m-roadmap-status-and-consolidation) for feature dependencies. The [scanner design](Memory%20Scanner%20update%20proposal%20nov%2018.md), [saved memory measurements](memory%20baseline.md) and [recall measurements](conversation_recall_baseline.md) hold the details. Dates, fading, always included memories and the recall inspector remain separate product decisions.

## App Memory and Backup

- [ ] **Backup interference.** Compare the same disposable chat operations with and without capture. Separate time waiting for storage from heap pressure and a disappearing screen. Preserve encrypted snapshots, consistent writes and recovery. See [Outstanding Backup Interference](voice-memory-plan-2026-12-14.md#outstanding-backup-interference--december-16-2026).
- [ ] **Voice and search together.** Include model loading, release failure, fallback and search recovery in voice step 8. Reuse the [earlier measurements](legacy/whisper-memory-and-voice-handoff-2026-11-28.md). Report physical phone limits separately.
- [ ] **Storage and restore.** Stage 3 writes and verifies backups. The current restore limit on the decoded chats file can block all categories above 64 MiB. Read [the storage checkpoint](chat-storage-and-backup-plan.md) and §2A.9 before work on stage 4. Resolve streaming restore scope and [duplicate prevention](duplicated-chats.md) first. Keep existing originals and activation gates intact. Stage 7 readable export is only partly complete.

## Deferred Work

| Item | Preserve for Later |
| --- | --- |
| **Very large posts** | Unfinished and lower priority. Reproduce one near-limit post versus many shorter messages of similar total size. Open, scroll, switch and reopen. Check exact text and message IDs. [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) and [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340) do not establish that this works. See [the display checkpoint](chat-storage-and-backup-plan.md). |
| Parallel responses | [#252](https://github.com/SoulPhosphor/speak-gpt/pull/252), [#341](https://github.com/SoulPhosphor/speak-gpt/pull/341) and [#342](https://github.com/SoulPhosphor/speak-gpt/pull/342) landed. The [acceptance record](parallel-experimental-mode-plan.md) distinguishes automated coverage from device and provider checks. |
| Appearance | Review [#302](https://github.com/SoulPhosphor/speak-gpt/pull/302) and [#304](https://github.com/SoulPhosphor/speak-gpt/pull/304) against the current [appearance audit](ui-theme-readiness-audit.md) before resuming. Keep palette redesign paused. |
| Other investigations | [Timeout reporting](N2%20Error%20Investigation.md), [duplicate cleanup](duplicated-chats.md) and [drawer observations](drawer-and-chat-opening-plan.md) are separate from the current priorities. |
| Later memory features | Preserve the [approved specifications](planning/project-plan_2026-08-03_feature-specs.md) for the budget calculator, computer review and auditor, in that order. No change to their approval gates. Computer review must keep proposals under phone validation and Pending review. |

## Other Work to Verify When Assigned

- **Recovery.** Check the [old restore report](legacy/restore-handoff-2026-09-25.md) and [locked storage design](legacy/Stage%204%20Silent%20Audit%20Repair) against the current Beta before carrying forward an old defect. Keep the Phase 12 device acceptance separate from the implementation through 12.9 in [#123](https://github.com/SoulPhosphor/speak-gpt/pull/123). Never treat a failed read as an empty chat.
- **Attachments and images.** Check remaining image send, conversion and capability work against the [attachment plan](document-includes-plan.md). Confirm real image generation, profile image acceptance and speech playback separately from build results.
- **Older pull requests.** [Review outstanding branches](https://github.com/SoulPhosphor/speak-gpt/pulls) against current main before reusing work. Keep overlapping candidates separate until their differences are understood. Age alone never justifies closing or merging them.

## Document Guide

| Area | Where to Look |
| --- | --- |
| Working rules | [Branches, approvals, tests and review](CLAUDE.md) |
| Memory | [Development plan](conversation_recall_plan.md) · [Recall reliability](conversation_recall_reliability.md) · [Audit](memory-audit.md) · [Design reference](Memory%20System/dynamic_memory_plan.md) |
| Speech | [Local Whisper](voice-memory-plan-2026-12-14.md) · [API dictation](api-voice-service-plan.md) · [Speech playback and model picker](tts-api-models-implementation-status.md) |
| Chat | [Chat design entry point](chat-redesign-handoff.md) · [Design](chat-redesign-plan.md) · [Implementation](chat-redesign-implementation-playbook.md) · [Keyboard](chat-keyboard-behavior.md) · [Parallel responses](parallel-experimental-mode-plan.md) |
| Context and costs | [Summary](conversation-summary-plan.md) · [Errors](conversation-summary-errors.md) · [Attachments](document-includes-plan.md) · [Usage and cost](usage-and-cost.md) |
| Backup and restore | [Storage](chat-storage-and-backup-plan.md) · [Companions](companion-roleplay-backup-plan.md) · [Portable settings](docs/portable-settings-audit.md) · [Approved wording](phase-11-backup-restore-copy.md) |
| Images and navigation | [Drawer](drawer-design-spec.md) · [Gallery](image-gallery-spec.md) · [Generation](image-generation-current-status.md) · [Profiles](profile-images-plan.md) |
| Interface | [Style guide](ui-style-guide.md) · [Adoption](ui-style-adoption.md) · [Redesign](ui-redesign-plan.md) · [Palette Designer](palette-designer.html) |
| Diagnostics | [Error codes](ERROR_CODES.md) · [N2 investigation](N2%20Error%20Investigation.md) |
| Historical records | [Legacy folder](legacy/) · [October roadmap](legacy/project-plan.md) · [Drawer and recovery rollout](legacy/drawer-image-gallery-implementation-plan.md) · [Restore test matrix](legacy/phase-12-backup-restore-integrity-audit-and-repair-plan.md) · [Old client restore concerns](legacy/restore-handoff-2026-09-25.md) |

## Keeping This Page Current

Update the affected row when its priority, dependency or outcome changes. Link the pull request and record the remaining uncertainty in the same work. Keep measurements in their existing evidence files. At a logical stopping point, tell the owner what finished and give one ready-to-paste next assignment with its starting point and completion check. If the series is finished, say so. Keep the next action on this page or the pull request. A pending test alone never needs a handoff.

Archive a superseded work order only after preserving open risks, decisions and exact approved wording. Check references after moving it. Historical instructions never direct a new build, migration or merge. Keep existing acceptance requirements until they are verified or explicitly revised.
