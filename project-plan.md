# Phosphor Shines Work Tracker

**December 20, 2026** · [Open Pull Requests](https://github.com/SoulPhosphor/speak-gpt/pulls) · [Merged Work](https://github.com/SoulPhosphor/speak-gpt/pulls?q=is%3Apr+is%3Amerged+sort%3Aupdated-desc) · [Document Guide](#document-guide) · [Chat Screen Performance Plan](#chat-screen-performance-plan) · [Deferred Work](#deferred-work)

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
| A · Long Message Display | [Expanded Android Checks Passed](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51926733847) | [#368](https://github.com/SoulPhosphor/speak-gpt/pull/368) covers initial position, warmed controls, middle rows, a 200,000 code point multilingual post, a formatted reply, mixed turns and a drawer switch. No storage migration. |
| B · Large Backup Restore | Deferred | Stage 3 writes and verifies large recovery packages. Restore can still reject the whole package when decoded chats exceed 64 MiB. Review §2A.9 and [duplicate prevention](duplicated-chats.md). Process data in bounded pieces through validation, merge, commit and rollback. Verify old and large backups, interrupted restores, locked keys, wrong passwords, low space and corruption. Preserve originals on failure. |
| C · Storage Integration | Deferred | Recheck Stage 2 foundations before use. Complete resumable migration and integration with all readers and writers, including outstanding readable export work from Stage 7. Verify exact copies, resume and rollback with activation off. |
| D · Verification and Activation | Deferred | Rehearse migration, backup, restore and rollback end to end. Keep originals and activation off until the readiness checks, phone recovery backup and separate activation approval are complete. |

**Original Plain Text Results.** [Run 1](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51906141874/job/160480588005) and [run 2](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51910795976/job/160495372697) preserved 198,581 characters, roles, order and IDs. One user post reopened in about 3.5 seconds, 199 rows with the same text in 1.2 to 2.4 seconds and one assistant reply in 2.5 to 3.3 seconds. The single user row used roughly 8 to 10 MiB more sampled peak Java heap than the 199 rows. Cold startup and jumps across the entire list skewed the original comparison.

**Assignment A follow-up.** Display coverage remains here. The timing investigation and proposed repairs continue in the [Chat Screen Performance Plan](#chat-screen-performance-plan). B stays deferred.

**Baseline at [207c98d](https://github.com/SoulPhosphor/speak-gpt/commit/207c98d114a3e9302b4536e0a91999cf2dafe91a).** Live chats still use encrypted preferences. [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) and [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340) changed display and copying. Neither establishes that a near-limit post works on screen. Keep large backup verification and successful restoration as separate results.

## Chat Screen Performance Plan

**Next · P1 · Investigate and Fix Startup Position and Avatar Flashes.** The [benchmark investigation](#chat-screen-performance-investigation) is complete. This independent work began with [long message display](#very-large-posts-and-chat-storage). It leaves the numbered work order and deferred storage assignments B through D unchanged. The active assignment determines repair authorization. New production logging and settings require separate approval.

### P1 · Investigate and Fix Startup Position and Avatar Flashes

**Observed on device.** A transient startup frame shows the chat controls, the opening exchange and fallback portraits before the expected end position. Prioritize the first visible transcript frame. The capture establishes an intermediate chat state. Timing, ordering and the reason for each fallback need verification.

**Likely sequence on 25e9ef79.** ChatActivity.initUI attaches the adapter to a normally top-aligned list, calls onAvatarTargetReady for two asynchronous lookups and posts positionInitialTranscript. Ordinary opens request the last row and correct its bottom on layout in ChatTranscriptRecyclerView.scrollToTranscriptEnd. The launch path hides the thread loader. ChatAdapter can display ic_user and a built-in companion image while files are unresolved. A posted action can run before or after a draw. Track positioning and portrait readiness independently. The #368 settled edge assertion cannot detect a transient wrong frame.

- Use a synthetic 72-message chat with distinctive first and last pairs and two custom portraits. Record visible row indices, bottom alignment, fallback versus resolved portraits and actual draw times from the first visible transcript frame through stabilization. Compare first bind with actual presentation. Count extra binds and text measurements. Repeat with a tall final row, a short chat, search targets, intentionally unset portraits and delayed image resolution.
- **Regression target.** On ordinary reopen the first visible transcript must already show the intended end with no flash of earlier messages or incorrect portraits. Preserve short-chat top alignment, explicit navigation targets, valid fallback images and user scrolling. Measure time to visible content and editable input to catch delays hidden behind a longer splash.

- Start from current origin/main and record its SHA. Launch through MainActivity on a disposable offline emulator with synthetic data. Compare fresh process and warm launches into a blank chat and a saved chat containing a visible user row. Repeat with default and custom portraits. Use direct chat launch as a control. Keep the animation settings consistent.
- Record from before the splash through the first stable, editable frame. Inspect consecutive frames around the flash. Match timestamps to window ownership, splash dismissal, first chat draw and portrait binding. Compare the visible image, position and size with the actual resources. A flash before any user row exists would redirect the investigation toward window or launch artwork.
- Repeat timing without video to estimate recording overhead. Trace speech initialization, language selection and voice lookup separately alongside frame and queue timing. Compare device speech, online speech and no playback without sending provider requests. Check whether the flash remains when speech setup finishes at a different time.
- **Baseline within P1.** Record the reproduction matrix, identified frame and owning view or window, elapsed visibility and supporting evidence here. If the emulator misses it, record the negative result and the precise Pixel 8 capture needed. Keep the cause open until verified. Carry the evidence directly into the authorized repair, then repeat the same capture and timings in this assignment.

### Proposed Repair Order

**Session handoff.** Start code work from freshly fetched origin/main. Until this plan lands, read project-plan.md on docs/chat-performance-study. Use the order below within this investigation only. The benchmark results are the baseline. Reuse the linked diagnostic harness in a disposable checkout and rerun only relevant cases. For each authorized stage, keep diagnosis, baseline, root repair, matched retest, permanent regression coverage and documentation together in one session and one code PR. P1 includes the capture above. Pause for unresolved product decisions. No merge is authorized by this plan.

| Stage | Work | Expected Benefit and Difficulty | Verification Before Closing |
| --- | --- | --- | --- |
| P1 · Next | Investigate and Fix Startup Position and Avatar Flashes | Establish the ordinary end position before first presentation. Trace portrait readiness separately. Avoid binding the first exchange just to jump away. Moderate, pending reproduction. | Compare recordings and bind counts. Show the bottom of a tall last message immediately. Preserve top alignment for short chats, the jump-to-start control, user scrolling, search and bookmark targets, drafts and keyboard behavior. Verify both chosen portraits and legitimate defaults. No fixed wait or longer splash to conceal the issue. |
| P2 | Initialize Device Speech on Demand | Reduce startup and closing work in ordinary chats. Moderate. Audit callers that assume an engine exists, including Stop, recovery and language detection. Evaluate the existing pending playback path and repeated voice lookups. | An idle text chat avoids unnecessary voice enumeration. First readback plays once with the selected voice. Stop during initialization stays stopped. Verify hands-free readiness, engine failure, settings changes and continued replies across screens. Measure time to first audio. |
| P3 | Reduce Repeated Text Layout | Improve very long messages. Moderate to high. Trace measurement widths and portrait wrapping before choosing what can be reused. | Compare single and split text for each role. Repeat #368 boundary, scrolling, multilingual and recycling checks. Verify selection separately. Preserve full messages and limits. |
| P4 | Reduce Formatted Reply Work | Improve replies with many code blocks. Moderate to high. Vary block count at fixed length and time copy controls separately from parsing. | Verify every copy target, selection, styling and recycled row. Keep #330 late-write coverage. |
| P5 | Isolate Document Opening Cost | Shorten waits for document owners. Moderate. Separate database opening, keying and query costs before proposing reuse. | Compare matched listed chats with and without a document. Check header freshness, owner isolation, restore and close during loading. Keep storage migration deferred. |
| P6 | Recheck Remaining Startup and Transition Delays | Moderate investigation. If empty chats or drawer changes still stall, isolate layout inflation, provider restoration, window transitions and rendering on hardware. | Compare tap to first editable frame and queue response on blank, saved and drawer routes. Preserve navigation, focus and draft. Record any unresolved device-only behavior. |

Use the [regression checks](#regression-checks) for each approved change. Record comparable before and after results, remaining uncertainty and the relevant PR here. Keep temporary probes and workflows off main. Confirm emulator findings on physical hardware before claiming a Pixel fix.

## Chat Screen Performance Investigation

**December 26, 2026 · Measurements only.** Independent of the numbered queue and large post storage assignments. No changes to Beta, limits, storage, logging or settings. The reference is the main tip at the start of the study. Later merges are outside this comparison.

### Historical Controls

| Central Date | Revision and Evidence | Reason |
| --- | --- | --- |
| Nov 24 | [42fbd88f](https://github.com/SoulPhosphor/speak-gpt/commit/42fbd88f622ce2577747a8ef6e010a3144659312) · [Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/45541860316) · [Beta](https://github.com/SoulPhosphor/speak-gpt/actions/runs/45541860496) | Green integration point before continuing replies across screens (#274), in-chat search (#308) and documents (#357). Same encrypted history API. |
| Dec 13 | [a9f5146d](https://github.com/SoulPhosphor/speak-gpt/commit/a9f5146daef0d7b114b718c3e9421b2c98bf770e) · [Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49096267968) | Thirteen days earlier, before backup contention repairs (#327), rendering changes (#330), and documents. |
| Dec 26 | [25e9ef79](https://github.com/SoulPhosphor/speak-gpt/commit/25e9ef791c360a9c921a5f72fedbcf6a18ed7caf) | Main after #368, including memory dates. |

**Recheck of the [original job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51932435563/job/160564273006)** and [phase test](https://github.com/SoulPhosphor/speak-gpt/tree/b101c8fc8370fbd0b56c993634709a79139a823a). The 14-character launch maxima were 1,302, 1,196 and 969 ms. For 10,000 characters the same reply gave 884 and 1,854 ms. The 198,581-character user post peaked at 1,902 ms during the layout wait (4,255 ms total to readiness), then 1,137 ms during launch on reopen. Its 199-piece counterpart peaked at 746 and 909 ms. The drawer switch peaked at 687 ms. Labels locate the test caller, not the executing method. That test forced collections, swept sizes forward and backward and included position checks. Its drawer source and target contained huge middle posts. Keep those observations separate from the new distributions.

### Measurement Protocol

The [disposable test harness](https://github.com/SoulPhosphor/speak-gpt/tree/d6d7d7f44567d3bdbbc5643bc7d90c468f4bbb5e/.github/probe) adapts the earlier encrypted fixture, ActivityScenario, queue sampler and real drawer handoff. [Workflow](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51936711155) uses separate fresh API 35 x86_64 emulators and debug builds. Only runner checkouts receive timing probes. November also exposes two private fields to tests and adds the same UI Automator dependency. Wi-Fi and mobile data disabled before the suite. Synthetic endpoint under .invalid, no send. Histories are saved synchronously, checked before use and checked again after closing for IDs, roles, order and full text. No personal data.

- First and second activity launches use the same 14-character control. Process, storage and instrumentation already exist. No cold disk or process claim. Six subsequent passes over the same histories use seed 368, offsets 0, 6 and 12 paired with reverse order, without forced collections. Caches and runtime compilation can carry across visits. Each revision gets a different host. Compare within-host contrasts before cross-host differences.
- Mixed rows alternate short questions and longer replies, rotating lists, bold, fenced code and prose. Single replies are plain prefixes of the same text. Split uses the identical user text in 199 rows. Rich repeats 250 Markdown blocks. Empty means a saved empty array, excluding blank creation. Drawer uses five fresh short sources and 10,000-character targets after the main sweep.
- Ready is wall time through launch, adapter count, visible settled children and idle synchronization (empty only requires the adapter count). Polls may sleep 30 ms. This excludes later integrity checks and includes framework scheduling. It does not establish first editable frame, loader fade completion or pixel correctness. The loader can schedule a fade after 50 ms. Drawer timing includes automation, source destruction, destination focus, 50 ms polling and verification.
- A worker attempts one main queue callback every 20 ms with at most one outstanding. Opening delay is the longest observed response starting during launch or the layout wait. It can include several messages, scheduling and cross-phase work. The sampler can miss stalls during process suspension. After 100 ms pending, sample main stacks roughly every 100 ms. These are clues, not percentages of CPU. Android FrameMetrics gives asynchronous per-window maxima and can miss late frames. ART collection time covers the process across the visit. It is not equivalent to stopped UI time.
- Worker preparation includes preference and endpoint lookup, read, decryption and JSON. Main completion includes layout inflation, settings, adapter creation, UI, client setup and initial padding. Binding can occur within frame layout. Timers overlap. Values truncate to whole milliseconds before aggregation. Zero can mean submillisecond work. A missing sample is not zero.

- The detail job repeats selected controls on a second current host with seed 736 and offsets 0, 4 and 8. It times whole UI initialization in wall and main thread CPU time, transcript measurement, text measurement, document access and session teardown. It adds equivalent split replies and two listed 14-character chats with documents enabled, one with a synthetic document and one without. Afterward, four separate trials start opening the listed control immediately after a worker acquires the chat list monitor for 600 ms. This artificial hold is a sensitivity test, not an observed backup.
- In the history comparison, histories are unlisted until the drawer test. SecurePrefs caches preference handles. ChatPreferences.getChatByIdResult checks pending writes before encrypted access. The file span times handle lookup, the decrypt span times getString, and JSON measures Gson parsing. None isolates physical disk latency. LocalDocuments.withChat returns before database open for an absent owner. The detail job also measures SQLCipher access for an existing owner. Actual attachment scans run on IO workers after main builds reference sets. No attachments, provider traffic, ongoing voice, live reply, migration or user backups are part of this sample.
- [First harness attempt](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51935703144) omitted two generated helper functions. All three test compilations failed before execution. The corrected generator verifies helper definitions and emits identical history test sources on all revisions.

### Interpretation and Priorities

**Longstanding main thread work, amplified by runner variability.** Each history job passed 104 direct visits and five drawer tests. The detail job passed 84 visits. Total 411. No consistent evidence of a general recent regression, and no basis for a new message limit. A single runner per historical revision cannot rule out a smaller regression. Main's 10k reply peak queue median was 772 ms versus 646.5 on the second host. The original 1,854 ms peak was not typical. The 14-character first launch stalled for 1,244, 1,286 and 1,028 ms in chronological order, before accounting for the rest of elapsed time.

| Job | Host CPU | Openings Sampled in Speech Setup | Openings Sampled in HardwareRenderer |
| --- | --- | --- | --- |
| [November](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51936711155/job/160577816716) | Xeon Platinum 8573C | 98/104 | 93/104 |
| [December 13](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51936711155/job/160577817070) | EPYC 9V74 | 91/104 | 92/104 |
| [Main](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51936711155/job/160577816948) | EPYC 7763 | 96/104 | 97/104 |
| [Main detail](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51936711155/job/160577817038) | EPYC 9V74 | 65/84 | 82/84 |

Counts are visits with at least one delayed opening sample in the named path. They overlap. Speech counts use the setLanguage and voices call sites in ttsPostInit. Graphics samples include synchronization, stop and draw. The emulator uses SwiftShader software rendering. Main detail UI setup took a median 348 ms wall versus 61 ms thread CPU across visits. Wall time includes waits and descheduling. The detail run also changed fixture order, document settings and probes. It is a replication of contrasts, not an exact hardware A/B.

**Benchmark findings by topic.** The [proposed repair order](#proposed-repair-order) supersedes the original ranking after the device capture.

- **Speech initialization on ordinary opens · medium difficulty.** High confidence that it occupies the main thread, uncertain exact share on Pixel. ChatActivity.initSettings calls initTTS on new sessions. Construction took only 7.5 ms median on the detail host. Its later success callback calls ChatSession.ttsPostInit, sets the language and fetches the voice catalog when automatic detection is off. Repeated Parcel and ObjectInputStream samples show voice data being decoded on main even without playback. The first main close recorded a 2,001 ms queue delay with this callback still running at 1,929 ms. Time both calls on device first. Then prototype serialized engine work away from main with engine and session identity checks, preserving speech readiness, pending playback, language, tuning and fallback. Expected benefit covers small chats and handoffs. Avoid delaying the first spoken word or shutting down a continuing session.
- **Giant text layout · medium to high.** High confidence. At all three revisions the single user row delayed the queue more than the split median. On the detail host a giant user row took 812 ms of text measurement (538–1,138) versus 22 (14–87) split, despite no assistant Markdown parsing. Giant reply versus split reply took 481 versus 16 ms. Single rows including the tiny control had six median text measurements. A measurement is not a fresh Markdown parse. Trace widths and portrait wrap invalidation, reuse stable measurements and evaluate precomputed text only where metrics and spans remain valid. Keep the original logical message, selection, copy, search, bidirectional wrapping, accessibility and end position. Expect fewer repeated long layouts.
- **Dense formatted replies · medium to high.** High confidence for the stress shape. The rich reply has 9,750 characters but 250 fenced blocks plus lists and bold. Main took 4,053.5 ms median binding, 4,045 inside applyMarkdown and 1,196.5 in setMarkdown. All six runs sampled repeated span edits in addCodeBlockCopyControls. The second host also saw them in all six. This points to code controls and styled layout in addition to parsing. Isolate controls with matched block counts and build spans in fewer passes while preserving copy targets. Prioritize alongside giant text if code-heavy use is common. This fixture is intentionally extreme. A plain 10k reply took 176 ms median binding on main.
- **Document header lookup · medium.** High confidence for this separate worker delay, unknown on real storage. On the detail host loadHeader took 1 ms (0–9) for a listed chat without a document versus 1,280.5 (999–1,968) with one. The database list operation including lazy readableDatabase access took 1,271 (995–1,886). Helper construction had a zero ms median. The query includes opening and keying costs. SQL execution alone was not isolated. Main queue delay was smaller with a document. Split first encrypted open, keying and query timing before considering safe reuse, preserving ownership, restore boundaries and fresh headers. Expected benefit is earlier content for document owners only.
- **Inflation, empty path and transitions · medium investigation.** First main setContentView took 619 of 1,020 ms UI setup. The warmed tiny median was 118 of 282. Empty was slower than tiny on every host, even with no binding. Check empty provider restoration, startup callbacks and window transitions against first editable frame. Every drawer switch on main sampled HardwareRenderer. Verify on hardware before touching layout or animations. The first main launch returned in 3,363 ms plus 1 ms of waiting, the second in 848 plus 2,546. The same elapsed wait can land on different sides of ActivityScenario.launch. Across main direct visits close elapsed was 1,103.5 ms median versus 293 ms queue delay. On the detail host onDestroy itself took 35.5 ms and session release 13 ms median. Treat these as separate intervals.

**Lower priority and limits.** Across main direct opens median create was 11 ms (2–208), worker preference and endpoint setup 10 (1–130), cached handle lookup 0 (0–0), decrypted getString 1 (0–164), Gson 3 (0–271), history 15 (1–279), adapter constructor 0 (0–60), initUI 51.5 (7–365), initLogic 26 (4–358), initAI 4 (0–184), initial padding 0 (0–0). At 1,000 rows decryption and JSON rose to 19 and 45 ms median. Detail main reconciliation and model projection were 0 and 7.5 ms median there. The same 1,000-row case was ready earlier than 50 rows on every host. Do not infer more rows make it faster. No keyboard was raised.

- Main ART GC time was 196 ms median per direct visit (0–1,425), blocking GC 0 (0–883). Only eight of 104 visits recorded positive blocking time. All six huge user openings had zero blocking GC. Two main visits sampled a BLOCKED thread. Neither observation explains the overall pattern. Artificial lock pressure raised median worker preparation from 25 to 337.5 ms, yet ready medians were 1,811 versus 1,804 ms. No evidence that a real backup was responsible. The precise waiting owner and scheduler split require a system trace. Voice callback overlap is confirmed. Recall warm-up scheduling had a zero median and does not measure completion of background work.
- Both historical adapters scheduled a second render after 100 ms. [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) removed it and corrected change counts. Rich readiness improved from 9,952 to 8,510 to 7,848 ms, but main peak queue delay was worse on that host and much lower on its repeat. Do not assign that difference to a single change. ChatMarkdownRenderer.prepare trims lines and adds a newline for rendering. PortraitAwareMessageTextView inserts direction markers when needed. Copy controls add a placeholder and newline per block. These display transformations differ from ChatSession completion paths that append a newline to the reply itself. No stored text change was detected during these visits. No send path was exercised.

### Regression Checks

Keep #368 integrity tests and #330 late-write coverage. For a candidate change, interleave baseline and candidate on the same device, separate process cold, activity first, warm and reopen, rotate order across independent boots and include repeated anchors. Compare paired differences, medians and worst runs. Increase repeats before estimating tails or establishing a threshold. Track editable frame, queue, frame timeline, speech readiness and close independently. Verify text and IDs, opening position, scrolling both ways, keyboard anchoring, drafts, copy, multilingual selection, code controls, accessibility, concurrent replies, voice settings changes, engine loss and backup contention. Repeat with and without an existing document, with distinct code-block counts at equal length, and with the same text split across rows. Never use production histories for the synthetic suite.

### Recorded Measurements

**Time to Readiness** in ms. Median (minimum–maximum) with single readings for first and second.

| Fixture | Nov 24 | Dec 13 | Dec 26 |
| --- | --- | --- | --- |
| First 14 | 3101 | 3837 | 3364 |
| Second 14 | 3705 | 1485 | 3394 |
| Empty | 3411 (2811–8228) | 3226 (2084–8648) | 3454.5 (2485–3633) |
| 14 control | 2132.5 (1752–2610) | 1969 (1407–2076) | 1746 (1617–2958) |
| 10 mixed | 2485 (2098–2913) | 2073 (1498–2269) | 2352.5 (1639–3067) |
| 50 mixed | 3054 (2230–3302) | 2429 (1579–2853) | 2738 (1748–3114) |
| 200 mixed | 2177 (1700–2249) | 1900 (1681–2117) | 2789 (1780–3229) |
| 600 mixed | 2472 (1991–3071) | 2034.5 (1801–2436) | 1960 (1797–2688) |
| 1,000 mixed | 2193.5 (1945–2609) | 1862.5 (1561–3159) | 1851 (1352–2123) |
| 1k reply | 2315 (2203–3014) | 2121 (1904–2521) | 2756.5 (1574–3167) |
| 5k reply | 2284.5 (1290–2741) | 2180 (1800–2871) | 2467.5 (2091–2864) |
| 10k reply | 2523.5 (2214–2863) | 2792.5 (1827–2968) | 2639 (1992–3012) |
| 25k reply | 2885.5 (2279–3335) | 2370.5 (1818–2986) | 2365.5 (1925–3201) |
| 50k reply | 3107.5 (2893–3293) | 2544 (1870–2910) | 2826.5 (1826–3064) |
| 100k reply | 3229 (2799–3501) | 2685 (2324–3141) | 2810 (1960–3405) |
| 198,581 reply | 4082.5 (3110–4831) | 3531 (3062–3973) | 3277.5 (3190–3784) |
| 198,581 user | 4126 (3212–4592) | 3602.5 (3391–4634) | 3441 (2885–4156) |
| 199 user rows | 2033.5 (1539–3410) | 1833.5 (1637–2431) | 2480 (1630–3193) |
| Rich reply | 9952 (7984–11002) | 8510 (6897–9609) | 7848 (6872–8358) |

**Peak Queue Delay During Opening** in ms. Median (minimum–maximum) with single readings for first and second.

| Fixture | Nov 24 | Dec 13 | Dec 26 |
| --- | --- | --- | --- |
| First 14 | 1244 | 1286 | 1028 |
| Second 14 | 1156 | 399 | 1146 |
| Empty | 881.5 (616–1099) | 781.5 (618–1303) | 1041.5 (753–1327) |
| 14 control | 637.5 (489–1101) | 596.5 (375–702) | 543.5 (447–634) |
| 10 mixed | 604.5 (481–753) | 649.5 (376–862) | 622 (423–874) |
| 50 mixed | 653.5 (535–827) | 545.5 (341–1075) | 682 (524–770) |
| 200 mixed | 605.5 (466–901) | 526.5 (293–720) | 667.5 (601–1224) |
| 600 mixed | 585 (450–804) | 591.5 (549–748) | 646 (496–847) |
| 1,000 mixed | 581.5 (448–687) | 664.5 (514–982) | 582.5 (370–733) |
| 1k reply | 616 (508–726) | 595 (401–804) | 777.5 (568–1250) |
| 5k reply | 598 (469–759) | 618.5 (506–767) | 803 (552–885) |
| 10k reply | 793 (683–991) | 627 (430–718) | 772 (396–839) |
| 25k reply | 707.5 (588–920) | 642.5 (481–733) | 759.5 (451–930) |
| 50k reply | 822.5 (516–890) | 780.5 (651–1093) | 806.5 (454–1461) |
| 100k reply | 1058.5 (836–1265) | 818 (387–1337) | 1090 (478–1341) |
| 198,581 reply | 1397 (1136–1625) | 1378.5 (1093–1630) | 1443 (1148–1971) |
| 198,581 user | 1209.5 (707–1817) | 1344.5 (886–1902) | 1317 (1180–1882) |
| 199 user rows | 512 (399–761) | 531.5 (443–621) | 746.5 (484–968) |
| Rich reply | 3516 (2653–3976) | 2816.5 (2285–3706) | 4111 (3869–4378) |

**Main opening medians** in ms. Frame columns are per-visit maxima. Bind includes text assignment. Markwon applies only to replies. Dots indicate no observation.

| Fixture | Create | Worker | History | UI Setup | Inflate | Settings | Bind | Markwon | Layout | Draw |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| First 14 | 208 | 226 | 1 | 1020 | 619 | 300 | 59 | · | 163 | 6 |
| Second 14 | 46 | 362 | 1 | 568 | 266 | 196 | 46 | · | 555 | 43 |
| Empty | 10 | 86.5 | 3 | 493 | 234 | 179 | · | · | 62 | 4.5 |
| 14 control | 12 | 31.5 | 11 | 282 | 118 | 99.5 | 4 | · | 84.5 | 1.5 |
| 10 mixed | 10.5 | 22 | 1.5 | 403.5 | 154.5 | 68 | 62 | 7 | 272 | 7 |
| 50 mixed | 7.5 | 74.5 | 3.5 | 493.5 | 163 | 164.5 | 57 | 8 | 227.5 | 9 |
| 200 mixed | 9 | 116.5 | 14.5 | 451 | 107.5 | 206 | 88 | 6 | 301 | 9.5 |
| 600 mixed | 21 | 261.5 | 159 | 477 | 197.5 | 116.5 | 47 | 4 | 131.5 | 4.5 |
| 1,000 mixed | 7 | 174.5 | 156.5 | 423.5 | 174 | 123.5 | 40 | 4 | 164 | 5.5 |
| 1k reply | 7 | 33 | 1.5 | 471 | 150.5 | 196.5 | 66.5 | 5.5 | 187 | 7.5 |
| 5k reply | 15.5 | 51.5 | 13.5 | 560.5 | 302.5 | 97 | 93 | 34.5 | 126.5 | 10.5 |
| 10k reply | 13 | 21.5 | 2.5 | 307 | 99.5 | 86.5 | 176 | 87 | 236.5 | 19.5 |
| 25k reply | 14 | 72 | 11 | 415.5 | 220 | 126.5 | 272 | 108.5 | 356 | 29 |
| 50k reply | 6 | 65 | 17.5 | 482 | 225 | 133 | 510 | 290.5 | 586 | 38 |
| 100k reply | 17.5 | 105.5 | 45 | 465 | 224.5 | 152.5 | 523.5 | 289 | 718.5 | 115 |
| 198,581 reply | 14.5 | 133 | 50.5 | 381 | 168 | 107.5 | 1035.5 | 557.5 | 1060.5 | 114.5 |
| 198,581 user | 28.5 | 51 | 28 | 392.5 | 207 | 81.5 | 712.5 | · | 947.5 | 171.5 |
| 199 user rows | 8.5 | 178.5 | 67.5 | 429 | 209.5 | 164 | 29 | · | 181.5 | 10 |
| Rich reply | 17.5 | 77.5 | 12.5 | 518.5 | 229 | 157.5 | 4053.5 | 1196.5 | 3604.5 | 105 |

**Main navigation medians and ranges** in ms. Scroll is a half-viewport programmatic request plus idle. Short content may stay in place. Jump goes to row zero. Close includes ActivityScenario teardown.

| Fixture | Scroll | Jump | Close | Close Queue |
| --- | --- | --- | --- | --- |
| Control | 52 (6–448) | · | 1268.5 (681–1439) | 408 (167–530) |
| 10 mixed | 50.5 (17–573) | 205 (160–621) | 989 (797–1184) | 330 (149–528) |
| 50 mixed | 106.5 (81–211) | 253.5 (166–432) | 942 (725–1479) | 284.5 (167–346) |
| 200 mixed | 138 (110–734) | 202.5 (164–465) | 978 (752–1199) | 377 (149–468) |
| 600 mixed | 219.5 (90–556) | 448 (266–676) | 1008.5 (757–1362) | 329.5 (241–631) |
| 1,000 mixed | 56.5 (3–376) | 181.5 (95–961) | 1065 (809–1216) | 232.5 (171–421) |
| Single user | 47.5 (17–122) | · | 970 (690–1232) | 271.5 (158–350) |
| Split user | 86 (26–699) | 225 (181–637) | 1276 (1075–1492) | 420 (253–502) |
| Single reply | 23.5 (4–73) | · | 1276.5 (1111–1388) | 286.5 (122–437) |
| Rich | 34.5 (11–61) | · | 978.5 (635–1315) | 184 (105–224) |

**Drawer** in ms. Five repetitions. The setup and source launch are excluded from these phases.

| Revision | Open Drawer | Switch | Switch Queue |
| --- | --- | --- | --- |
| Nov 24 | 1196 (989–1459) | 2915 (2750–3352) | 744 (542–794) |
| Dec 13 | 1283 (1043–1393) | 2144 (1836–2247) | 419 (413–623) |
| Dec 26 | 1229 (1126–1279) | 2577 (1964–3113) | 579 (364–683) |

**Second main host** in ms. Six visits per case except four held locks. Readiness and queue include ranges. Text is cumulative message TextView measurement. List is cumulative RecyclerView layout, including child work.

| Fixture | Ready | Opening Queue | History | UI Wall | UI CPU | Text | List |
| --- | --- | --- | --- | --- | --- | --- | --- |
| Control | 1697 (1504–1928) | 458.5 (421–654) | 5 | 129 | 48.5 | 1 | 79 |
| Empty | 3151.5 (2077–8570) | 788 (606–1271) | 1 | 452.5 | 78 | · | 0 |
| 50 mixed | 2097.5 (1797–3149) | 586.5 (428–1011) | 4.5 | 248.5 | 59 | 11.5 | 228.5 |
| 1,000 mixed | 1848.5 (1583–2106) | 747 (579–905) | 47 | 587.5 | 77 | 11.5 | 303.5 |
| 10k user | 1942 (1538–2701) | 579 (357–785) | 5 | 461 | 54.5 | 78 | 121.5 |
| 10k reply | 2208.5 (1758–2352) | 646.5 (459–797) | 1.5 | 483 | 63.5 | 67.5 | 222 |
| Huge user | 3179 (2762–3653) | 1277.5 (946–1667) | 13 | 348 | 62 | 812 | 970 |
| 199 user rows | 2086 (1750–2308) | 534 (456–735) | 15 | 451 | 64.5 | 22 | 161 |
| Huge reply | 2971 (2252–3309) | 918.5 (685–1094) | 28 | 352.5 | 65 | 481 | 817.5 |
| 199 reply rows | 2050 (1784–2674) | 604 (453–807) | 26.5 | 437 | 63.5 | 16 | 296 |
| Rich | 5765.5 (3980–6670) | 2867.5 (2108–3456) | 3.5 | 320.5 | 52.5 | 1011.5 | 4224.5 |
| Listed | 1811 (1455–2882) | 562.5 (389–876) | 2.5 | 251 | 52 | 1 | 59.5 |
| With document | 2290 (1864–2887) | 288 (116–306) | 4 | 41 | 35.5 | 1 | 10 |
| Held lock | 1804 (1525–2333) | 372.5 (261–692) | 25.5 | 261 | 55.5 | 9 | 78.5 |


### Pixel 8 Coverage

- MainApplication installs ScreenFreezeWatch. It probes every 500 ms visible and 1,000 ms hidden, starts sampling at 2,000 ms outstanding, writes early at 4,000 ms and refreshes other threads at 8,000 ms. Error Log can show lifecycle, queue, main and worker stacks, memory, trims and active work for a sustained freeze. All four reported preliminary pauses fall below its threshold. A responsive screen waiting on a worker may never trigger it.
- System Logs can show ChatScreen creation and destruction with memory, thermal, voice, backup, scanner and reply context. ResourceDiagnostics builds the snapshot before the logging preference check. The periodic memory sampler runs on a 60-second cadence when applicable. Neither times individual opening operations. Optional ResizeTrace keeps five qualifying keyboard or failure sequences with geometry and drift. It misses ordinary launches. No evidence here that an actual keyboard animation caused these delays.
- First use a disposable synthetic profile on a comparable Pixel build with Android System Tracing (scheduler, frame timeline, view, binder, memory and disk). Compare first and repeated saved opens, both New Chat routes, drawer, typing, keyboard close and Back. Repeat idle and during a controlled backup separately. Align tap, activity, first content, editable frame and completion. Check descheduling versus monitor owner, binder waits and collection pauses. Keep traces local. Existing freeze and backup records can corroborate overlap.
- If approved separately, add bounded opt-in timing to the existing diagnostics with monotonic durations, transient sequence number, route, size buckets, main queue peak, frame timing, worker spans, competing work flags and blocking collection deltas. Exclude text, IDs, paths, keys and endpoint details. Keep the existing freeze report intact. No new production instrumentation in this study.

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
