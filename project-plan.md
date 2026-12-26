# Phosphor Shines Work Tracker

**December 20, 2026** · [Open Pull Requests](https://github.com/SoulPhosphor/speak-gpt/pulls) · [Merged Work](https://github.com/SoulPhosphor/speak-gpt/pulls?q=is%3Apr+is%3Amerged+sort%3Aupdated-desc) · [Document Guide](#document-guide) · [Deferred Work](#deferred-work)

## Work Order

**Start with the row marked Next.** Follow the list in order. A serious defect can interrupt this order. Record the interrupted step so work resumes in the right place. The numbers here are the only sequence to use in handoffs. Older numbers in technical files identify evidence and requirements.

| Step | Work | Status | Finish When |
| --- | --- | --- | --- |
| 1 | [Fix Screen Freezes](#fix-screen-freezes) | Automated Checks Passed · Phone Check Open | The cause is isolated, the same action works after the fix and a regression test protects it. |
| 2 | [Transcribe While Speaking](voice-memory-plan-2026-12-14.md#transcribe-while-speaking) | **Next** · Verification in Progress | Long turns finish faster without lost speech, duplicate words, broken cancellation or unsafe memory use. |
| 3 | [Improve Punctuation](voice-memory-plan-2026-12-14.md#improve-punctuation) | Automated Checks Passed ([#364](https://github.com/SoulPhosphor/speak-gpt/pull/364)) · Phone Check Open | The same recordings demonstrate better sentence boundaries without changing meaning. |
| 4 | [Verify and Repair Memory Updates](#saved-memory-and-recall) | Automated Checks Passed ([#366](https://github.com/SoulPhosphor/speak-gpt/pull/366)) · Phone Check Open | A corrected fact survives review and restart, reaches the right conversation and stays out of unrelated replies. |
| 5 | [Add Dates to Memories](#add-dates-to-memories) | Planned | Dates work across midnight, time zones, edits and restore without requiring always included memories. |
| 6 | [Let the Scanner Suggest Dates](#let-the-scanner-suggest-dates) | Planned | Proposals use the original message date, handle uncertainty and can be reviewed before saving. |
| 7 | [Add Memory Fading](#add-memory-fading) | Planned | Retirement and reinstatement work as approved, with sources intact. |
| 8 | [Add Always Included Memories](#add-always-included-memories) | Planned | Selected memories respect permissions and appear once even if date or search also selects them. |

For an assigned step, read its linked instructions and the [working rules](CLAUDE.md). Keep diagnosis, repair and verification together. Check open work before editing. Resolve only the product decisions needed for that step. A plan entry alone does not authorize a change in app behavior.

## Fix Screen Freezes

**Repairs merged. Phone confirmation remains open.** On `280d9f9`, both New Chat buttons wait for blank creation before launch. A backup can hold the same monitor through both settings passes and all histories. The repair lets the lock owner initialize an unlisted blank between records. First sends, saved histories and restore still use normal storage exclusion. Drawer reveal now survives a replacement list commit.

- The five retained reports predate the latest repairs. Two show parallel lookup or close blocked during backup. Those paths and the model picker write have since changed. The remaining traces sample layout and stop work, and Android content capture during log viewing. They do not establish a common cause, GC pause or backup failure.
- [#347](https://github.com/SoulPhosphor/speak-gpt/pull/347) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50574279078). The local monitor comparison blocked in 30 of 30 baseline runs and completed blank initialization at the first checkpoint in 30 of 30 repaired runs. Regression coverage includes drawer reveal, failure handling and a 601-message encrypted history. This measures readiness before launch, not the first editable frame.
- Next, compare both buttons on Beta while idle, during a changed-message save and during capture. Time tap to launch separately from launch to editable frame. Type a draft, open and close the drawer, return and check draft and saved history. If stalled, match the time to a current ScreenFreeze trace and AutoBackup outcome. The current phone symptom and the separate backup-start error remain unconfirmed. December 20 review found no newer trace for the repaired build. Reuse the automated results above and proceed with Step 2 in parallel with phone confirmation per owner direction.

**Investigation instructions.** The earlier fixes below covered specific cases. Start from current `origin/main`. Check existing traces and reports first. Use the [screen and storage investigation](voice-memory-plan-2026-12-14.md#chat-opening-and-closing--source-findings) for earlier evidence.

- **Reproduce.** Identify the screen, action and last visible change. Distinguish a frozen screen from a disappearing window, slow reply or slow transcription. Start with existing reports. If the trigger is unclear, compare opening, switching and closing the same disposable chat while idle and during a save or backup. Add voice and indexing only where relevant.
- **Isolate.** Compare the same action with one condition changed. Inspect the screen thread during the stall, frame timing, lock ownership, memory pressure and garbage collection. Use [backup evidence](#app-memory-and-backup) as a lead. A backup running at the same time does not establish the cause.
- **Fix and verify.** Reproduce the delay or capture a blocking trace before choosing the fix. Compare the same case before and after. Verify input responds, screen and draft survive, and saves and backups stay consistent. Preserve encryption and recovery. Use disposable data. Keep unrelated migration and large post work deferred.
- **If still open.** Record what was ruled out, the missing evidence and one next diagnostic action. A successful build alone cannot close this report. Request phone evidence only for a gap that cannot be resolved from available tests or traces.

### Voice and Profile Repairs During Step 1

- [#348](https://github.com/SoulPhosphor/speak-gpt/pull/348) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50576558895). Verify actual headset pickup before Record and when connecting mid-turn, then disconnect, reconnect and stop. Check the next turn. New hands-free stop details belong only in Voice Debug.
- [#349](https://github.com/SoulPhosphor/speak-gpt/pull/349) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50580366493). Every Choose Provider screen now shows API Endpoint. Save pairs the profile and route. Verify with two disposable profiles, including changing only the endpoint, canceling, saving and reopening. Check both Quick Settings and the picker. Direct endpoints omit OpenRouter-only controls. All three code reviews passed. These phone checks remain open.

## Transcribe While Speaking

December 20 · A 311-second turn on `5a0ed51` stopped before the final decode. [Repair and temporary recovery](voice-memory-plan-2026-12-14.md#transcribe-while-speaking) await automated checks and a long-turn comparison with other apps open. Keep Step 2 open even if manual retry works.

December 20 · Both local recording modes share one window worker and keep the existing end-of-turn owner. Verify the [voice comparison](voice-memory-plan-2026-12-14.md#transcribe-while-speaking) before closing this step. Use Whisper Performance to compare pending audio, stop delay, join recovery, thermal status and window cost. Keep Step 3 on hold.

## Dates and Memory Behavior

Read the [memory design](conversation_recall_plan.md#remaining-memory-work) for approval details. Existing decisions stand. Recommendations below guide implementation discussions.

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

## Completed Voice and Performance Work

- [x] Chat closing and model picker freezes [#327](https://github.com/SoulPhosphor/speak-gpt/pull/327) [#328](https://github.com/SoulPhosphor/speak-gpt/pull/328), save safety [#329](https://github.com/SoulPhosphor/speak-gpt/pull/329), message display and history reads [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) [#331](https://github.com/SoulPhosphor/speak-gpt/pull/331), save and reply efficiency [#338](https://github.com/SoulPhosphor/speak-gpt/pull/338) [#339](https://github.com/SoulPhosphor/speak-gpt/pull/339) [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340).
- [x] **Recording ownership.** [#343](https://github.com/SoulPhosphor/speak-gpt/pull/343) merged at `b563ab1`. Preserve final microphone reads, Bluetooth routing, cancellation and immediate restart. Decoding still starts after Stop.

The [voice plan](voice-memory-plan-2026-12-14.md) preserves the original tests and measurements. Keep these repairs closed unless new evidence identifies a regression.

## Saved Memory and Recall

**Saved memory** searches stored facts. **Conversation recall** finds earlier exchanges in the same chat. Both can supply context to a reply. Neither requires activating the new chat database.

| Evidence | What It Establishes |
| --- | --- |
| [#320](https://github.com/SoulPhosphor/speak-gpt/pull/320) | Companion ownership and sharing rules. Verify the original speaker and current listener separately when testing access. |
| [#321](https://github.com/SoulPhosphor/speak-gpt/pull/321) · [#324](https://github.com/SoulPhosphor/speak-gpt/pull/324) · [#325](https://github.com/SoulPhosphor/speak-gpt/pull/325) | Scanner response validation, evidence for corrections and protection against conflicting lore. Preserve these repairs. |
| [#289](https://github.com/SoulPhosphor/speak-gpt/pull/289) · [#292](https://github.com/SoulPhosphor/speak-gpt/pull/292) | Live recall is connected and was exercised on an emulator. The optional inspector remains separate. |
| [#293](https://github.com/SoulPhosphor/speak-gpt/pull/293) · [#295](https://github.com/SoulPhosphor/speak-gpt/pull/295) · [#299](https://github.com/SoulPhosphor/speak-gpt/pull/299) · [#301](https://github.com/SoulPhosphor/speak-gpt/pull/301) | More reliable retrieval, fewer repeated reads, current text checks and scoring changes. Use the [reliability record](conversation_recall_reliability.md) for later adjustments. |

**Step 4 verification and repairs (December 25 · Automated Checks Passed · Phone Check Open).**

- **Edited carried memories:** `CodeBasedAssistant` now records each carried memory's anchor turn and re-scores carried memories whose searchable text changed (`content`, `embeddingText`, `tagsJson`); wording tweaks on the same topic stay carried with updated text while edits to an unrelated topic are dropped (`CodeBasedAssistantTest`).
- **Roleplay Unlinked targets and companion owner guards:** World, Campaign, and Roleplay Character forms require an explicit choice between linked targets and **Unlinked**; unlinked roleplay memories are clearly noted in Pending and Active views, filterable in Memory Browser Filters (`Roleplay Target`), and excluded from automatic search until linked. Companion memories require a real owner on every approval/status path, including secondary store doors (`MemoryTargetRulesTest`, `Step4MemoryJourneyInstrumentedTest`). Project memories remain unchanged per owner direction.
- **Wait-time safety and cancelled sends:** `SavedMemoryDelivery.revalidate` re-checks saved memories and live chat/companion settings right before dispatch (covering capacity/vision waits and tool-approval continuations). Manually attached retired (`superseded`) memories remain allowed per owner ruling; deleted/archived/draft manual attachments block dispatch. Topic tracking, injection cooldown records, `AssemblyLog`, and `LoreBookInjectionLog` defer until actual dispatch on both typed and hands-free/retry paths (`SavedMemoryDeliveryTest`, `ActiveMemoriesSourceContractTest`, `Step4MemoryJourneyInstrumentedTest`).
- **Search cost measurement and within-send reuse:** Measured `LiveRetrieval` across 50 / 500 / 5,000 entries (`Step4MemoryUpdateVerificationTest`): `50` entries (`index=14.47 ms`, `4× rebuild=15.69 ms` vs `4× reuse=6.22 ms`), `500` entries (`index=12.66 ms`, `47.44 ms` vs `39.40 ms`), `5,000` entries (`index=213.32 ms`, `338.85 ms` vs `104.12 ms`, 3.25× faster). `Librarian.Turn.searchAgain` now reuses the live corpus and `LiveRetrieval.Index` within one send without adding a persistent cache.
- **Multi-turn Lorebook persistence (owner request):** Triggered Lorebook entries stay active across follow-up turns (default **3 turns**, configurable 1–20 in Lorebook Settings), checking both user messages and AI replies so pronoun follow-ups keep context (`LoreBookTurnWindowTest`, `Step4MemoryJourneyInstrumentedTest`).
- **Remaining phone checks:** Confirm on Beta with disposable data: (1) approving a corrected fact, restarting, and seeing only the corrected fact reach the AI while unrelated replies and `None` companions stay clean; (2) creating/filtering an **Unlinked** roleplay memory and confirming it stays out of automatic search until linked; (3) verifying a Lorebook trigger stays active across pronoun follow-ups and respects the turn count setting in Lorebook Settings; (4) separate live-provider extraction quality testing remains outside automated mock tests.

**Start with one complete example.** Follow one invented conversation from scanner draft through approval, restart, retrieval and the actual outgoing request to a mock endpoint. Include a correction, a different speaker and a follow-up where nothing should be recalled. Check the source, wording, owner and current fact at each step. Compare the same input with memory off. Record the first point of failure. Keep this one investigation together.

The [recorded scanner cases](memory%20baseline.md) test processing of saved model outputs. A new extraction from a configured provider and an assessment of its final answer require separate evidence and authorization for any paid calls. For conversation recall, use the app's fresh preference of **3 exchanges** first. Compare **8** on the same cases because the [evaluation](conversation_recall_reliability.md) uses a different default. Preserve user settings.

**Additional checks when relevant.** These are risks from the [December audit](memory-audit.md), not confirmed failures on the latest build. Start with a small synthetic case. Change behavior only after reproducing the problem and checking the intended rule.

- **Edits and relevance.** Change a carried memory to an unrelated subject. Check whether its previous score still selects it. Preserve genuine short follow-ups and current wording.
- **Missing targets.** Follow an unlinked suggestion through approval and search. Check that the user can find it again without widening its visibility.
- **What actually leaves the app.** Use a mock request to check disabled participation, speaker changes, edits or deletion while a send waits, and stale corrections. Compare the final request with the displayed source.
- **Search cost.** [#345](https://github.com/SoulPhosphor/speak-gpt/pull/345) removed unused live scoring. No measured speedup is claimed. Measure the same small and large collections before further optimization. Avoid adding a cache or paid calls without evidence.

Use [Part M](conversation_recall_plan.md#part-m-roadmap-status-and-consolidation) for feature dependencies. The [scanner design](Memory%20Scanner%20update%20proposal%20nov%2018.md), [saved memory measurements](memory%20baseline.md) and [recall measurements](conversation_recall_baseline.md) hold the details. The optional recall inspector stays deferred.

## App Memory and Backup

- **Backup interference.** Compare the same disposable chat operations with and without capture. Separate time waiting for storage from heap pressure and a disappearing screen. Preserve encrypted snapshots, consistent writes and recovery. See [Outstanding Backup Interference](voice-memory-plan-2026-12-14.md#outstanding-backup-interference--december-16-2026).
- **Voice and search together.** Include model loading, release failure, fallback and search recovery when testing transcription while speaking. Reuse the [earlier measurements](legacy/whisper-memory-and-voice-handoff-2026-11-28.md). Report physical phone limits separately.
- **Storage and restore.** The current backup writer creates and verifies packages. The current restore limit on the decoded chats file can block all categories above 64 MiB. Read [the storage checkpoint](chat-storage-and-backup-plan.md) and §2A.9 before changing restore. Resolve streaming restore scope and [duplicate prevention](duplicated-chats.md) first. Keep existing originals and activation gates intact. Readable export is only partly complete.

## Deferred Work

| Item | Preserve for Later |
| --- | --- |
| **Very large posts** | [Track assignments A through D](#very-large-posts-and-chat-storage). This work stays outside the numbered queue. |
| Parallel responses | [#252](https://github.com/SoulPhosphor/speak-gpt/pull/252), [#341](https://github.com/SoulPhosphor/speak-gpt/pull/341) and [#342](https://github.com/SoulPhosphor/speak-gpt/pull/342) landed. The [acceptance record](parallel-experimental-mode-plan.md) distinguishes automated coverage from device and provider checks. |
| Appearance | Review [#302](https://github.com/SoulPhosphor/speak-gpt/pull/302) and [#304](https://github.com/SoulPhosphor/speak-gpt/pull/304) against the current [appearance audit](ui-theme-readiness-audit.md) before resuming. Keep palette redesign paused. |
| Other investigations | [Timeout reporting](N2%20Error%20Investigation.md), [duplicate cleanup](duplicated-chats.md) and [drawer observations](drawer-and-chat-opening-plan.md) are separate from the current priorities. |
| Later memory features | Preserve the [approved specifications](planning/project-plan_2026-08-03_feature-specs.md) for the budget calculator, computer review and auditor, in that order. No change to their approval gates. Computer review must keep proposals under phone validation and Pending review. |
| Context Helper future ideas *(proposed — not approved to build yet)* | (1) Optional **topic + situation/cue** lookup mode (still 1–2 short lines) so behavioral/interaction pattern memories can be found when a moment fits even if the topic words don't match, without loading the whole profile on casual messages. (2) Optional **skip-when-unneeded** cost saver so the API helper only runs when free on-device search needs help (short/ambiguous turns or no strong local match), paired with a separate fast/budget or free-tier model. |

### Very Large Posts and Chat Storage

As of December 26, 2026, A has emulator results in [PR #368](https://github.com/SoulPhosphor/speak-gpt/pull/368). Letters identify separate assignments. Each can pause at its own verified checkpoint. See the [storage handoff](chat-storage-and-backup-plan.md) for the original stages, approvals and recovery requirements.

| Assignment | Status | Work and Completion Check |
| --- | --- | --- |
| A · Long Message Display | Plain Text Passed · Expanded Checks in [#368](https://github.com/SoulPhosphor/speak-gpt/pull/368) | Check the latest Android Checks result on the PR for the expanded test. It covers initial position, warmed controls, middle rows, a 200,000 code point multilingual post, a formatted reply, mixed turns and a drawer switch. No storage migration. |
| B · Large Backup Restore | Deferred | Stage 3 writes and verifies large recovery packages. Restore can still reject the whole package when decoded chats exceed 64 MiB. Review §2A.9 and [duplicate prevention](duplicated-chats.md). Process data in bounded pieces through validation, merge, commit and rollback. Verify old and large backups, interrupted restores, locked keys, wrong passwords, low space and corruption. Preserve originals on failure. |
| C · Storage Integration | Deferred | Recheck Stage 2 foundations before use. Complete resumable migration and integration with all readers and writers, including outstanding readable export work from Stage 7. Verify exact copies, resume and rollback with activation off. |
| D · Verification and Activation | Deferred | Rehearse migration, backup, restore and rollback end to end. Keep originals and activation off until the readiness checks, phone recovery backup and separate activation approval are complete. |

**Original Plain Text Results.** [Run 1](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51906141874/job/160480588005) and [run 2](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51910795976/job/160495372697) preserved 198,581 characters, roles, order and IDs. One user post reopened in about 3.5 seconds, 199 rows with the same text in 1.2 to 2.4 seconds and one assistant reply in 2.5 to 3.3 seconds. The single user row used roughly 8 to 10 MiB more sampled peak Java heap than the 199 rows. Cold startup and jumps across the entire list skewed the original comparison.

**Resume A.** Look for display_ entries in the recovery instrumentation job. The expanded checks sample Java and native allocations and main queue delays. They check layout and text, not rendered pixels, graphics memory or phone frame rates. Navigation checks include programmatic jumps and assertions. If delays persist, trace startup, encrypted reads, rendering and layout separately on the affected device before changing production code. B stays separate and deferred.

**Baseline at [207c98d](https://github.com/SoulPhosphor/speak-gpt/commit/207c98d114a3e9302b4536e0a91999cf2dafe91a).** Live chats still use encrypted preferences. [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) and [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340) changed display and copying. Neither establishes that a near-limit post works on screen. Keep large backup verification and successful restoration as separate results.

## Other Work to Verify When Assigned

- **Recovery.** Check the [old restore report](legacy/restore-handoff-2026-09-25.md) and [locked storage design](legacy/Stage%204%20Silent%20Audit%20Repair) against the current Beta before carrying forward an old defect. Keep the remaining device acceptance separate from the restore changes in [#123](https://github.com/SoulPhosphor/speak-gpt/pull/123). Never treat a failed read as an empty chat.
- **Attachments and images.** Check remaining image send, conversion and capability work against the [attachment plan](document-includes-plan.md). Confirm real image generation, profile image acceptance and speech playback separately from build results.
- **Older pull requests.** [Review outstanding branches](https://github.com/SoulPhosphor/speak-gpt/pulls) against current main before reusing work. Keep overlapping candidates separate until their differences are understood. Age alone never justifies closing or merging them.

## Document Guide

| Area | Where to Look |
| --- | --- |
| Working rules | [Branches, approvals, tests and review](CLAUDE.md) |
| Memory | [Development plan](conversation_recall_plan.md) · [Recall reliability](conversation_recall_reliability.md) · [Audit](memory-audit.md) · [Design reference](Memory%20System/dynamic_memory_plan.md) |
| Speech | [Local Whisper](voice-memory-plan-2026-12-14.md) · [Local STT benchmark (Whisper / Moonshine v2 / Parakeet)](local-stt-benchmark-2026-12-24.md) · [API dictation](api-voice-service-plan.md) · [Speech playback and model picker](tts-api-models-implementation-status.md) |
| Editable documents | [Editor, AI access and verification](editable-documents.md) · Beta corrections awaiting verification |
| Chat | [Chat design entry point](chat-redesign-handoff.md) · [Design](chat-redesign-plan.md) · [Implementation](chat-redesign-implementation-playbook.md) · [Keyboard](chat-keyboard-behavior.md) · [Parallel responses](parallel-experimental-mode-plan.md) |
| Context and costs | [Summary](conversation-summary-plan.md) · [Errors](conversation-summary-errors.md) · [Attachments](document-includes-plan.md) · [Usage and cost](usage-and-cost.md) |
| Backup and restore | [Storage](chat-storage-and-backup-plan.md) · [Companions](companion-roleplay-backup-plan.md) · [Portable settings](docs/portable-settings-audit.md) · [Approved wording](phase-11-backup-restore-copy.md) |
| Images and navigation | [Drawer](drawer-design-spec.md) · [Gallery](image-gallery-spec.md) · [Generation](image-generation-current-status.md) · [Profiles](profile-images-plan.md) |
| Interface | [Style guide](ui-style-guide.md) · [Adoption](ui-style-adoption.md) · [Redesign](ui-redesign-plan.md) · [Palette Designer](palette-designer.html) |
| Diagnostics | [Error codes](ERROR_CODES.md) · [N2 investigation](N2%20Error%20Investigation.md) |
| Historical records | [Legacy folder](legacy/) · [October roadmap](legacy/project-plan.md) · [Drawer and recovery rollout](legacy/drawer-image-gallery-implementation-plan.md) · [Restore test matrix](legacy/phase-12-backup-restore-integrity-audit-and-repair-plan.md) · [Old client restore concerns](legacy/restore-handoff-2026-09-25.md) |

## Keeping This Page Current

Keep the step numbers stable. Update the affected row and move the “Next” marker when the work is verified. If a major defect interrupts the list, record the paused step and the precise place to resume. Return there after the repair. Link the pull request and record the remaining uncertainty in the same work. Keep measurements in their existing evidence files. At a logical stopping point, tell the owner what finished and give one ready-to-paste next assignment with its starting point and completion check. If the series is finished, say so. Keep the next action on this page or the pull request. A pending test alone never needs a handoff.

Archive a superseded work order only after preserving open risks, decisions and exact approved wording. Check references after moving it. Historical instructions never direct a new build, migration or merge. Keep existing acceptance requirements until they are verified or explicitly revised.
