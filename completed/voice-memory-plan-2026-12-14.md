# Voice Memory and Hands-Free Transcription Plan

Use the [work tracker](../project-plan.md#work-order) for the current step. If investigating a freeze, start with [Fix Screen Freezes](../project-plan.md#fix-screen-freezes) and the [backup evidence](#outstanding-backup-interference--december-16-2026). The cause remains open.

**Voice goal.** Start transcribing long recordings while the person speaks. When they stop, finish the remaining audio and return one complete message. Verify accuracy and delay before tuning punctuation. Recording ownership already merged in [#343](https://github.com/SoulPhosphor/speak-gpt/pull/343). Reuse that work.

### Transcribe While Speaking

**December 20 regression on `5a0ed51` · Step 2 remains open.** A 311.04-second turn accepted three windows, lost alignment on the fourth and fell back to whole audio. The app refused to decode after four retries at 599 MB available versus a 719 MB estimate. Android reported no low-memory warning. No backup was observed. This was an admission check before native decode. The reason available memory fell is unknown.

**Repair awaiting Android checks and phone verification.** Use estimates to defer early work and make search yield. After Stop, check Android pressure and search shutdown before loading and decoding. A missed join while recording can try a longer overlap once with the same word and time checks. Keep whole recovery for unresolved differences. Bound the native input copy to 4,096 samples. Defer automatic backup during hands-free readback as well as recording and transcription. An already running backup can still overlap.

**Two-window repair in #354.** A separate 204.48-second turn took 131.319 seconds after Stop. The second window missed alignment and whole decode took 130.569 seconds. No backup or memory wait was observed. On a failed shifted retry, decode the two original neighboring ranges together once, capped at 58 seconds. Require agreement on the earlier words and the later tail. Reject an unsafe splice or incomplete pair. At Stop skip a redundant pair if it would already be the whole recording. Test with continuing speech during the repair and compare end-to-text time on matched audio. The observed native fallback count does not measure window retries.

**Temporary recovery only.** In chat, keep a failed local turn in memory until retry or discard. Retry reuses the same audio and appends to the draft. A repeated failure keeps the choice available. No disk copies. Session or process loss can still lose audio. Verify screen-off return, retry, discard, cancellation, another chat taking the microphone and a nonempty draft. Revisit the temporary control after confirming reliability on long small.en turns with other apps open. Do not count manual retry as a successful first attempt.

**December 20 phone evidence.** On small.en beam 5, turns 7–9 all recovered from uncertain joins by decoding the full recording. Stop delays were 38.353, 91.537 and 72.365 seconds. A separate cold start failed before decoding with 1,093 MB available against a combined 1,162 MB estimate. A backup warning in the same minute does not establish causation. Check the separate load and decode readings, backup overlap, adjusted joins, quiet starts and whole-turn recovery rate before claiming a speedup. Keep the same speech and compare the delivered words in both modes.

**December 20 implementation and verification record.** Base `e2e5107`. Local capture retains the original PCM blocks. The worker starts at 29 seconds, prefers a quiet end between 26 and 29 seconds and rechecks four seconds of overlap using timed words. Single segment and previous context use whole turns. Uncertain joins discard the draft. The incremental path avoids the extra full PCM and float copies. Whole recovery still needs both. No change to idle release policy.

**Verification in progress.** Unit fixtures cover short, five and seven minute sample streams and scripted joins. Android coverage uses the pinned spoken clip with tiny.en, comparing whole and timed runs. These are not small.en measurements. Inspect the Android run and review before merging. Keep the phone comparison open for matched small.en speech, search contention, settled tokenizer memory, heat, battery, gaming and reload cost. Use the same audio for the later punctuation work. Do not infer a speedup from buffer sizes or count recovery as incremental success.

**Implement incremental local Whisper transcription as the normal path for long recordings.** Support manual dictation and hands free use. Keep short turns fast. A design note, benchmark or prototype alone leaves this item open. Do the following work together where it shares recordings, code and measurements.

**Establish the comparison.** Use the current whole recording path with the same model, settings, device and audio. Include small.en and short, five minute and seven minute speech. Reuse these recordings for accuracy, memory, timing and the later punctuation check. Start with local fixtures. A missing phone measurement limits a device claim and need not delay implementation.

**Protect recording and model access.** Before starting the first early decode, ensure the microphone can keep recording and Whisper can safely own the memory it needs. Verify the release path independently so a failure can be traced. Apply the same protections on fallback.

Check memory before Whisper preloads during recording and again before decoding. SearchModelVoiceYield currently checks at transcription start and uses a 690 MB working estimate for small.en. Account for cold weights, actual audio buffers and competing work without counting loaded weights twice.

Test a simultaneous Gemma load, a live search, manual dictation and hands-free. VoiceMemoryRelief currently loses the result of Librarian's ten-second release wait. Verify actual session closure, handle timeout and close failure explicitly, and keep native shutdown off the screen thread. Preserve captured speech and stop controls. Avoid a second model load while release is pending. Measure retained tokenizer memory separately and verify search returns after a hold.

**Process speech as it arrives.** Feed completed audio blocks to one decoder off the screen thread. Never block microphone reads on transcription. Start with windows around 30 seconds, prefer a nearby pause and cap the wait for a pause during continuous speech. Tune the window and short overlap using measured delay and accuracy. A pause inside a recording must not submit the message.

Track positions in the original samples. Keep the uncertain ending editable until the next window clarifies it. Reconcile only overlapping audio using position and matching words. Preserve intentional repetitions, corrections, names, numbers and negations. Respect previous context settings. Never feed tentative text into another turn. At Stop, include the last read, finish pending audio and reconcile the final words. Only the existing end of turn owner may deliver the completed text once. Preserve draft behavior and auto send settings. Cancel must invalidate queued and running results immediately.

**Bound the work.** Keep the original audio available in memory within existing recording limits for recovery. Queue references to audio ranges with a bounded backlog. Avoid making full copies per window. If decoding falls behind, the phone overheats or another app needs resources, pause new decoding and preserve all unprocessed audio. Resume from a verified boundary or discard tentative text and decode the original recording once if reconciliation is unsafe. Never submit partial results after failure. Release turn resources on completion or cancellation.

**Use the same runs for memory decisions.** Check whether the new path still makes a full extra 16 bit copy. At seven minutes that copy costs about 12.8 MiB and a full native float buffer costs 25.6 MiB. If the copy remains significant, compare feeding blocks directly into the native float buffer in phosphor_whisper_jni.cpp. Verify exact samples, transcript fidelity, peak memory and stop time before adopting it. Skip redundant changes if windowing already removes the cost. Keep native changes independently reviewable.

WhisperIdleRelease keeps weights during hands-free and normally waits five idle minutes afterward. Compare earlier pressure-triggered release after hands-free ends against current behavior. Measure any extra wait on the next turn. Leave active conversations alone. Check retained screens, readback buffers and overlapping work during these runs. Use the existing save benchmark. Investigate whole log reads in EncryptedLogStore only if measurements show a spike. Preserve saved messages and log history. Record negative findings and close those checks without creating extra repair projects.

**Verify the result before enabling it by default.**

| Question | Evidence |
| --- | --- |
| Is the wait shorter? | Time from end of speech to complete text, plus Stop to complete text. Separate silence detection, recorder shutdown, unfinished audio at Stop, decoding and final assembly. Compare typical and worst waits in seconds and percentage change against the same whole recordings. Exclude network reply time. |
| Is speech intact? | Compare both paths against known spoken text. Count missing, extra and replaced words, especially across joins. Include midword cuts, long pauses, uninterrupted speech, repeated phrases, quiet endings and a very short final piece. Inspect meaning changes separately. |
| Does interruption work? | Force cancellation during a window and during final assembly, immediate restart, decoder failure, overload and fallback. Verify no lost audio, duplicated joins, double sends, stale drafts or broken next turn. |
| Can the phone sustain it? | Compare peak and settled memory, search availability, heat, battery and game stutter. Try fewer worker threads under matched load. Repeat relevant [interruption checks](#interruption-checks) with Gemma idle, recalling and indexing. Report search delay, keyword fallback and reloads. |

**Decision.** Ship the faster path for long turns when it consistently reduces the wait without material accuracy or reliability loss. Keep whole recording recovery available. If a problem affects only one condition, limit fallback to that condition where safe. Before deferring implementation, try a targeted correction and retest. A valid blocker requires evidence such as reproducible speech loss, unsafe memory pressure, disrupted capture or no meaningful speed gain after tuning. Record the failing case, measurements, attempted fixes and next remedy. Keep transcription open if blocked. Defer purely cosmetic punctuation differences to the punctuation work. Resolve changes in meaning before closing transcription.

### Improve Punctuation

Reuse the recordings and results from transcription while speaking. Locate the first point where punctuation disappears, including joins between windows. Fix the demonstrated cause and rerun the affected accuracy and latency checks. Keep punctuation tuning out of the speed comparison so the cause of any change stays clear.

Compare the same consented test recordings before cleanup, after cleanup and in the submitted message without writing speech to routine logs. Check internal periods separately from final punctuation. Native segments are joined as returned. The cleanup filter removes bracketed material and normalizes whitespace. It does not generally strip periods.

Test conversational speech, pauses mid-sentence, questions, corrections, decimals, initials and long uninterrupted speech. Compare the current settings with a short punctuated example using the existing initial prompt option in a test build. Check for copied prompt words and changed meaning. Score missed and invented boundaries as well as lost words. Never add a period at every pause or chunk boundary.

### Interruption Checks

Use existing automated tests and ordinary use. No dedicated paid sessions. The comparisons below are engineering checks where feasible, not prerequisites for starting confirmed work.

First use the existing memory usage, Whisper performance, system, voice event and error records. Match the time of the interruption to the actual exit time, accounting for the next launch and the age of the last snapshot. Distinguish a missing reply, microphone stop, frozen screen and killed process. Check the existing two-second decode checkpoint in MainApplication. Avoid continuous extra logging, audio retention or collecting the names of other apps.

For a full voice performance study, select representative cases from short, five-minute and seven-minute turns with the app visible, a game on screen and the screen locked. Start with no embedding model. Include game launch during speech, switching back, repeated turns, readback, stopping mid-turn and idle time after hands-free ends. Compare cold and warm starts. Also open logs and long chats without voice to isolate unrelated peaks.

Record the longest and typical wait after speaking, dropped audio, game stutter, heat, battery use over equal sessions, peak and settled memory, and whether the next turn works. Separate the app heap, native allocations, physical footprint and remaining phone memory. If a peak still lacks an activity, propose a small event-based measurement before changing model settings. Android reports the [last sampled footprint](https://developer.android.com/reference/android/app/ApplicationExitInfo#getPss()), which can predate an exit.

## Working Instructions

**Group work by shared risk and evidence.** Continue related authorized work in the same session when practical. Separate commits or pull requests when native memory ownership, search release or transcription changes need independent diagnosis or rollback. Reuse the same baseline. A separate review does not require a new conversation. Check New Chat transitions alongside screen work, G for background overlap, K for storage costs and J after relevant fixes. Keep unrelated investigations off the critical path.

- Fetch the latest `origin/main` and read this file there. Read [the storage checkpoint](../chat-storage-and-backup-plan.md) when working with saves, backups or recovery. Verify symbols again and record any intervening fixes before editing. Paths below are relative to app/src/main/java/org/teslasoft/assistant unless stated otherwise.
- Keep each change focused. Reuse a relevant reproduction or baseline when available. Use synthetic chats, local audio, fake reply flows, dummy credentials and disposable test storage. Never send a paid request or exercise recovery on an owner's files. No additional production logging is assumed.
- Keep the current Beta identity, existing chat design, encryption, chat and message IDs, scanner evidence and correction protections, draft ownership, cancellation and restore guards. Avoid a bulk rewrite of ChatActivity or ChatSession. Extract a small helper only when the test demonstrates its responsibility.
- Verify the fix and the affected safeguards using the test scope rules below. List what actually ran, failures, unresolved risks and before/after measurements. Label each finding confirmed, disproved or still open and add the relevant commit. Keep the device, fixture and build comparable. A passing short emulator test cannot establish Pixel performance while gaming.

### Test Scope and Stop Rules

Choose checks for the behavior being changed. Reuse existing Whisper working memory, continuity, capture, idle release and search model yield coverage. Add missing cases for boundaries and fallback. Distinguish tests written, tests run, results and remaining device checks.

- **Start small.** State the symptom, the behavior that must remain intact and the smallest check that can distinguish success from failure. Reuse existing fixtures and results that still cover the code. Extend an existing test when it misses the actual failure. Avoid a second test harness or tests that only check spelling or source layout.
- **Keep the repair local.** Prefer the smallest change that fixes the cause and preserves existing behavior. Add an abstraction, cache, background worker, dependency or instrumentation only for a specific need demonstrated by the change. Record unrelated discoveries for separate work. An unsafe dependency in the current fix must still be handled.
- **Expand for a reason.** Run broader checks when a failure points outside the edited path, the changed code is shared, the evidence conflicts, or the consequence warrants it. Save ordering, deletion, encrypted storage, recovery, threading and native model ownership can justify broader failure and interruption tests up front. Preserve required checks and review. There is no fixed test count or time cutoff.
- **Avoid repeat runs.** Before repeating a check, identify what changed or which uncertainty another run can resolve. For a suspected race, control the event order. For a noisy benchmark, repeat comparable measurements until the decision is supported or report the uncertainty. Diagnose a failure before retrying. A documented infrastructure fault can justify rerunning the affected job. Never rerun an unexplained failure until it happens to pass.
- **Use GitHub once per ready revision.** Android Checks runs on pull requests into main and again on main after merge. A new push to the same pull request can cancel its current run. Batch related corrections. Use focused checks while editing and reuse the automated results for the final code. Avoid triggering a duplicate full run locally or manually on GitHub without a concrete reason. Let the existing review cover code changes. No Codex review for documentation alone.
- **Finish.** Diagnose failures on the current revision. Once affected safeguards, required checks and review pass, stop testing. Verify the merge and Beta identity for code changes. GitHub runs checks independently. Never start a session solely to watch a run or duplicate a running job.

| Example Change | Start With | Expand When |
| --- | --- | --- |
| Search fingerprint formatting | Exact output compatibility and the existing save benchmark | Encoded bytes differ or indexing behavior changes |
| Closing a chat during backup | Hold the lock and exercise unlink with no entry, then verify live reply ownership | Link, ownership, rename, deletion or backup consistency changes |
| Queued save and attachment cleanup | Delay a write, check recovery after interruption and verify successful completion | Shared ordering changes require coverage of retries, superseding saves and affected callers |
| Documentation only | Inspect the diff, links and preserved text | A referenced command or workflow also changed |

### Record Progress

Update the assigned entry in this document with the date, status, relevant PR or commit, what was verified and what remains uncertain. Keep results separate from proposed work. If the work is still pending, give the exact resume point. Do not mark it complete until verified.

Report the user visible result, measured tradeoffs and what remains in plain English. If work must pause, include the branch, revision, active run link if relevant, what passed and the next substantive action. When a coherent piece ends, give one ready-to-paste next assignment from the [work tracker](../project-plan.md#work-order). Never hand off a test wait.

### Outstanding Backup Interference — December 16, 2026

[PR #332](https://github.com/SoulPhosphor/speak-gpt/pull/332), merged at `c29082f`, removed a repeated staging-file scan and delayed automatic restarts of interrupted backups. It did not remove the shared storage lock across the complete history capture. Its recorded phone evidence included nine screen samples with backup active and a 250/256 MB heap peak; the allocator and cause of the observed disruption were not established. Backup-related chat disruption is still reported. Do not treat the prior merged fixes as proof of resolution.

Investigate the remaining interaction of backup capture, chat reads and writes, and memory pressure using existing disposable fixtures. Compare the same chat operations with and without backup activity; distinguish a lock wait from heap pressure or a screen lifecycle problem. Inspect the capture's lock lifetime and consistency requirements before proposing changes. Preserve backup integrity, original data, encryption and current behavior; do not introduce a migration or remove locking as an incidental fix. Reuse #327 and #332 protections and existing evidence. No new diagnostic logging or paid requests are required for the initial investigation.

## Original Evidence and Completed Work

These IDs refer to completed work and earlier investigations. Follow the [work tracker](../project-plan.md#work-order) for current assignments.

| Original ID | Work | Evidence and Decision |
| --- | --- | --- |
| 1 | [H — Chat close during backup](#h--chat-teardown-and-startup-can-wait-for-recovery-backup) | Complete in [PR #327](https://github.com/SoulPhosphor/speak-gpt/pull/327). |
| 2 | [I — Model picker freeze](#i--model-catalog-updates-return-to-the-screen-thread) | Complete in [PR #328](https://github.com/SoulPhosphor/speak-gpt/pull/328). See K for provider history measurements. |
| 3 | [Save completion and cleanup](#save-safety--a-queued-save-can-look-like-a-completed-save) | Complete in [PR #329](https://github.com/SoulPhosphor/speak-gpt/pull/329) at `6a5d0b2`. |
| 4 | A and B — Message display | Complete in [PR #330](https://github.com/SoulPhosphor/speak-gpt/pull/330) at `cca0a54`. A disappearing window remains a separate symptom. |
| 5 | C and D — Repeated history reads | Merged in [PR #331](https://github.com/SoulPhosphor/speak-gpt/pull/331) at `14bf951`. Names-only lookups and the combined drawer history snapshot were implemented; do not repeat this work. |
| 6 | Save benchmark, E and F — Repeated work | Save optimization merged in [#338](https://github.com/SoulPhosphor/speak-gpt/pull/338) at `ab02e1a`. Section E merged in [#339](https://github.com/SoulPhosphor/speak-gpt/pull/339) at `9b8bca2`. Section F merged in [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340) at `26ddd56`. |
| 7 | Recording ownership | Merged in [#343](https://github.com/SoulPhosphor/speak-gpt/pull/343) at `b563ab1`. This change still processes the full recording after Stop. |

### Recording Ownership Regression Coverage

For a related change, follow ChatSession.stopAndTranscribe into LocalWhisperEngine. Verify that a normal stop includes the final microphone read, preserves Bluetooth routing and assembles the recording off the screen thread. Measure recorder shutdown and audio copying separately. This repair alone still leaves Whisper processing the recording after Stop.

Use the tests already added in #343. Check the latest revision before acting on an earlier failure.

| Existing Test | What Must Be Verified |
| --- | --- |
| LocalWhisperWorkingMemoryInstrumentedTest | Reassembled samples match exactly. Verify transcript fidelity, repeated decoding, cancellation and memory release through the end of the test. |
| ChatSessionContinuityInstrumentedTest | Cancel and restart immediately. An old turn cannot close the new recorder, deliver stale words or send a message. |
| AllocationFootprintInstrumentedTest | Compare the paired seven minute recordings for screen thread time, time until audio is ready, allocation and peak heap. Report regressions as well as gains. |

If transcripts differ, repeat the unchanged input under matched settings to isolate decoder variability. Preserve exact audio checks. Report word changes and punctuation differences separately. Investigate changed meaning and never weaken an assertion just to obtain a pass. Identify physical Bluetooth behavior separately from simulated coverage.

December 14, 2026 · Based on main at `775ccb7` · Later checkpoints retain their own dates.

### Priority 6 Save Benchmark — December 18, 2026

**Verified.** [PR #338](https://github.com/SoulPhosphor/speak-gpt/pull/338) replaced 19,264 general formatting calls with direct lowercase hexadecimal conversion for 601 eligible messages and the final digest. The compatibility test covers all 256 byte values, Unicode text and the complete ordered projection against the previous format. Codex reviewed `4b32551`. Android Checks passed before and after merge, and the Beta tag was verified at `ab02e1a`. Storage, locking, recovery intervals and usage accounting are unchanged.

AllocationFootprintInstrumentedTest.savingALongChat used 601 messages and reported 967,283 JSON characters in each run.

| Build | Save Thread Allocation | Sampled Java Heap Rise |
| --- | ---: | ---: |
| [Parent 611029b](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50317954144/job/155212914731) | 34,340 KB | 19,604 KB |
| [PR 4b32551](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50318299687/job/155214114877) | 21,815 KB | 29,980 KB |
| [Main ab02e1a](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50324840786/job/155237654582) | 21,815 KB | 16,040 KB |

The save thread allocated 12,525 KB less (36.5%). The sampled process heap varied in both directions. No conclusion about peak memory, lock duration, phone latency or backup interference.

See Section F for the verified usage and reply measurements.

## Historical Repair Evidence

### H — Chat Teardown and Startup Can Wait for Recovery Backup

**December 14 — verified and merged on main at `0122d29`.** [84b1a63](https://github.com/SoulPhosphor/speak-gpt/commit/84b1a6373a9d7c43e55e31635e2d0e8920fe6c85) against main at `38e40e3`. The original close stall was observed. Both unlink and link acquired the backup lock unconditionally, including an empty registry. Fresh startup checks the read stamp and a continuing session uses its live rows. No separate phone trace established the opening delay.

- **Repair.** Screen attachment, detachment and idle withdrawal synchronize on the matching parallel chat scope. Rename uses that same scope. A detached write takes the storage lock first and publishes its group before releasing the scope. A backup takes no parallel scope. Withdrawal invalidates the read stamp before publishing absence. An older screen cannot detach its replacement. Deleted groups retain their original owner across hands-free handoff. Rendering lookup, background username registration, queued pending-chat cleanup, encrypted storage, recovery locking and Beta identity are unchanged.
- **Verification.** Extended ParallelReplyRunsTest with a worker holding the real storage monitor and a bounded release latch. The screen caller must finish before the holder releases, independently of backup duration. Cases cover absent and unrelated chats, live and unsaved targets, stale reads, replacement, retained ownership, deleted groups, rename and idle withdrawal. Reuse ParallelControllerInstrumentedTest for real controller saves, image approval, deletion and reopen. Local diff checks passed. Gradle distribution download was unreachable before any local tests ran. [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49276192371) passed on `e11d3f2`, including JVM tests, Beta build, hands-free notifications and recovery instrumentation. The emulator stopped responding during the initial run. Only the affected job was rerun, successfully, with unchanged code. All 15 parallel controller tests passed. Codex completed review with no findings.
- **Limits.** No device timing or before/after backup-duration measurement. A same-chat parallel write can still serialize with handoff. Startup's background markOpen and history read still use storage. The different New Chat launch flags and pre-launch storage work below are unchanged. This patch does not establish end-to-end opening time or resolve every possible stall.

**Original evidence and regression scope.** Rechecked against main at `775ccb7`. Do not repeat [PR #313](https://github.com/SoulPhosphor/speak-gpt/pull/313). ParallelReplyRuns.find now reads a CopyOnWriteArrayList without waiting for CHAT_LIST_LOCK. ParallelReplyLookupTest and ParallelReplyRunsTest already exercise find under contention. [PR #287](https://github.com/SoulPhosphor/speak-gpt/pull/287) handled a different close-time wait in DefaultUsernameFill. [PR #319](https://github.com/SoulPhosphor/speak-gpt/pull/319) concerns a drawer ignoring input while the main thread is responsive.

- Writer: ChatsArtifactWriter.write holds ChatPreferences.CHAT_LIST_LOCK across writeLocked. Automatic backup can invoke this during startup.
- Closing: ChatActivity.onDestroy calls parallelChat.close even when the user has no parallel request. ParallelChatController.close calls ParallelReplyRuns.unlink. That method enters the same synchronized block before filtering entries. An empty registry can therefore block closing a screen. The foreground screen can be a different activity by the time the old chat is destroyed.
- Opening: ChatActivity.initSettings calls attachRunning. ParallelReplyRuns.link takes the same lock even to determine there is no entry. Verify both fresh and continuing sessions. The opening risk is a source finding requiring its own test.

Use the existing lookup test's lock-holder pattern with deterministic latches, a separate test caller, bounded waits and guaranteed release in finally. Test unlink and link independently for no entries, an unrelated chat, same chat with a live reply, replacement screen, rename, withdrawal and retained hands-free ownership. Include a screen that keeps deleted rows until writes settle. Verify an unrelated or absent entry cannot stall the screen and that stale observations never install old rows or detach a newer screen. Use a disposable backup fixture and real activity transition if the isolated check leaves integration behavior uncertain. Measure lock wait separately from backup duration.

Do not remove backup consistency locking, move view callbacks blindly to a worker, or skip the readIsCurrent check. Preserve writtenWithoutScreen, unsaved targets, image approvals, old screen identity and closedScreens cleanup. A lookup fix alone does not address membership changes. Use ParallelControllerInstrumentedTest for controller changes and backup consistency tests when the backup or its locking guarantees are affected.

### I — Model Catalog Updates Return to the Screen Thread

**December 14 — verified and merged on main at `b391513` in [PR #328](https://github.com/SoulPhosphor/speak-gpt/pull/328).** Based on main at `8d72470`. See [worker and publication](https://github.com/SoulPhosphor/speak-gpt/commit/56e98f749dd5f5a794b3769eaaf3badcc5cf2330) and [mapping and regression coverage](https://github.com/SoulPhosphor/speak-gpt/commit/9629c1d1cb18eb51dd0d0da216bd252c21bd9b7d).

- **Confirmed.** Page parsing already left the screen thread. Page-one capability parsing, repeated per-model JSON map reconstruction, parameter serialization, profile lookup, complete endpoint save (including an unnecessary credential rewrite), generation validation, two commits on a new version, and a second profile/favorite reload could follow on main. A sample cannot attribute the entire pause.
- **Repair.** Register before network work. The view job owns cancellation and the latest request per profile wins. Map capabilities in batches, prepare parameters, verify the active profile and build the display index off main. Only the two non-secret metadata fields change. Compare the source generation, credential and request again before switching. A concurrent edit wins. A rejected change can use the verified active version for the same account. Identical state skips generation staging and activation. The parameter cache publishes only after validation. Inactive records remain immutable. Ordinary readers can verify a published version without taking the catalog writer lock. First migration and conflicting writes still serialize. Existing activation read-back and rollback records remain.
- **Display.** Only the current page installs its index and rows. Dismissal, tab changes and view destruction cancel requests. The visible list still filters, sorts, maps rows and updates views on main. Favorites and Recent reload on their existing selection/edit paths. Initial picker setup and separate feature-specific fetches are outside this page-one repair. No device frame-time claim.
- **Verified.** [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49301938993) passed on `d1cdfb6`, including Beta identity, Android 16 notifications and recovery instrumentation. Codex reported no findings. JVM results were 5,273 passed, one skipped. All 15 ModelEndpointStateGenerationStoreTest cases passed. The first run's four new cases used an unrecognized fake host. Normal saving correctly reset its identity. Corrected only the fixture to use a recognized URL and assert authority. No network client, paid calls or personal data.
- **Evidence and limits.** The reader finished while the activation commit was held. Rejecting the pointer write preserved the previous version and parameter cache. Controlled staging races covered edit and cancellation. Tests also covered rename, image edits, key and host changes, invalidated requests, late responses and repeated refreshes. Dialog dismissal was checked through cancellation, request invalidation and source inspection. No physical dialog, process-kill or Pixel timing benchmark. A commit already underway can finish after cancellation. Publication to a cancelled view is suppressed. No claim about other stalls or native memory.

**Original evidence and test scope.** AdvancedModelSelectorDialogFragment.configureCatalog passes viewLifecycleOwner.lifecycleScope. In ModelPickerCatalog.requestPage the page parser uses Dispatchers.Default, then page one can call onCatalogReceived back on the screen thread. refreshChatCatalogCapabilities parses capability data and may invoke ApiEndpointPreferences.setApiEndpoint when metadata changes. ModelEndpointStateGenerationStore.update reads, stages, hashes, commits, reads back and validates state under LOCK. activateLocked also reads the generation before and after switching. This is a separate path from encrypted chat-history reads.

Use a synthetic local catalog and test preferences. Compare unchanged metadata, changed metadata and repeated refreshes. Separate mapping, validation, writes and display work. Reuse this fixture for K's provider history check.

Keep expensive parsing and persistence off the main thread while rechecking endpoint identity and current metadata at commit time. Test a user edit, endpoint switch, credential change, dialog dismissal, old response arriving last and failed activation. Preserve read-back validation, credential isolation and recovery. Never log credentials or raw catalogs. Only update a still-current screen. A worker doing the write is insufficient if the screen immediately waits for the same lock.

### Save Safety — A Queued Save Can Look Like a Completed Save

**December 14 — verified and merged at `6a5d0b2` in [PR #329](https://github.com/SoulPhosphor/speak-gpt/pull/329).** [Android Checks on 58073cf](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49337239714) passed with assertions for the old failure. With retries refused in the same or another chat, encrypted history stayed unchanged while the pending document and memory selection disappeared. Sent removal and condensation deleted the PDF and fallback before the history changed. These are synthetic reproductions, with no evidence about any specific owner's chat.

The repair checks the winning committed rows before consuming a regular or parallel turn draft or releasing sent PDF bytes. A rename or withdrawal cancels old-id cleanup. Reopening while a write waits skips destructive reconciliation. This can retain files until a later open. Bookmark saves still acknowledge queue acceptance and carry the bookmark flag forward. The separate first-turn commit and provider dispatch waits are unchanged. No storage migration or Beta identity change.

**Verified.** Codex approved the repair and Android Checks passed, including fresh-process recovery. The two-process case checks pending recovery, not recovery of unsaved message text. Device timing and power loss remain unmeasured.

**Original investigation.** Read ui/activities/ChatSession.kt saveSettings (4968–5020) and preferences/ChatHistoryWriteOrder.kt hasBackgroundWork, saveInBackground, writeIfNewest, awaitSaved and historyWriter. The shared worker is single-threaded. A pending snapshot in any chat activates the queue branch. That branch returns WriteOutcome.OK after scheduling even when synchronous was requested. Retrying an in-memory snapshot protects a live process. A process exit can erase the queued snapshot.

**Trace consequences before fixing.**

- In an existing chat, parseMessage around 5171–5197 transfers pending includes, sees OK, completes the manual memory selection and may synchronously clear the pending includes. loadPendingIncludes can deduplicate by ID after a real history write. It cannot recover a missing draft from an unwritten history. A fresh conversation has a separate first-turn commit. Keep it as a control.
- ReplyRun.startLifecycle already waits for the chat save before provider dispatch. This protects dispatch, but it comes after the above cleanup. Preserve it.
- ChatActivity.commitPdfIncludeUpdate has separate pending and previously sent paths. On the sent path the caller can reach maybeDeletePdfBytes after OK. PdfAttachmentStore.deletePdfIfUnreferenced trusts the reference decision it receives. Check both removal without a reminder and condensation using fake results. Respect active request hashes, fallback files, other messages and parallel versions. Audit bookmark and parallel save consumers separately.
- Other early returns for deletion or handed-off replies have different ownership rules. Do not replace every OK or bypass the order queue.

**Deterministic regression test.**

1. Start from ChatHistoryWriteOrderTest and PdfRequestCancellationTest. In an isolated fixture hold A's writer before it succeeds, using a controllable scheduler or a retryable failed write. Keep the history lock free while the test triggers B. Verify hasBackgroundWork is true and B is an already-saved chat. Also test a pending save in B itself.
2. In B attach a synthetic document and select a memory, then exercise the actual transfer path with dispatch stopped before networking. Inspect durable history and pending storage while B is queued. Avoid getChatByIdResult as the durability oracle because beforeRead can retry a write or return the in-memory copy. Verify again in a fresh test process with no surviving queue. At least one recoverable representation must retain the attachment and selection. Verify a single sent copy after success.
3. Separately force B's sent PDF update to wait or fail. The last durable history must never reference missing bytes. Test writer failure, retry, replacement, cancellation, withdrawal, rename, simultaneous chats and a newer draft entered before completion. Never delete real files. Check the pre-fix behavior before implementing a change.
4. If reproduced, tie cleanup to successful persistence of the intended state, including replacement by a newer snapshot. Check current IDs again before clearing or deleting. Keep the main thread free. Do not block it on the shared lock, disable retries, or shorten the recovery window. Existing awaitSaved alone does not prove the intended mutation remains present after replacement.
5. Use ChatHistoryWriteOrderTest for queue semantics. Select PdfRequestCancellationTest and attachment storage tests for cleanup changes, ReplyHandOffInstrumentedTest or ChatSessionContinuityInstrumentedTest for ownership changes, and ChatMessageDeleteInstrumentedTest for deletion interactions. Reuse matching CI results. Report what establishes ordering and recovery separately.

## Chat Opening and Closing — Source Findings

Reviewed against main at `775ccb7`. [The earlier drawer plan](../drawer-and-chat-opening-plan.md#2-home-screen-flashing-when-a-chat-opens) describes a related flash. Its description predates the current drawer handoff. Avoid repeating that investigation or changing the shared transparent theme based on the older document alone.

| Route | What the Current Code Does |
| --- | --- |
| New or saved chat from the drawer | ChatDrawerController.openConversationFromDrawer removes the flags that clear the existing app screens. It keeps the previous screen behind the new one until the new drawer draws and starts to move. Verify this timing on screen. |
| New Chat inside a conversation | ChatActivity.openNewChat keeps both flags from rootIntent. The earlier screens can disappear before the new chat draws. The comment that it works like the drawer misses this difference. |
| Search results and gallery links | SearchActivity.openResult and the gallery's chat link in ImageGalleryActivity use rootIntent with the clearing flags. Check that the target message or image and Back behavior survive any future fix. |
| Deleting the open chat | replaceDeletedChatWithNewChat removes the flags but finishes the previous screen immediately after starting the new one. Check the first frame separately. |
| Leaving a chat | The in-app back button opens the drawer. System Back first handles open panels and selections. When it exits, finishActivity fades the root to transparent over 200 milliseconds. Distinguish that intended exit from losing the screen during a switch. |

ChatActivity uses a translucent window. Its normal startup prepares storage on a worker before installing the chat layout. A delay here can lengthen a visible gap if the previous screen has gone. The observed cause on a particular device is still unconfirmed.

### First Comparison — Does Saving One Chat Delay Another?

ChatPreferences.saveChatHistory holds CHAT_LIST_LOCK while computing search fingerprints, converting the history to text and committing changes when the searchable content changes. NewConversationCoordinator.createPendingConversation needs the same lock even for an empty chat. The shared wait is possible even though both operations can run away from the screen thread. The lock protects consistency during restore. Keep that protection.

Use the same synthetic 601-message fixture twice. First open a new chat when idle. Then start the same action during a save of a changed message in another chat. Measure time before acquiring the lock, time holding it, time until launch and time until the first usable frame. Compare both New Chat buttons. If only the pre-launch delay grows, look at save work and contention. If the old screen disappears after launch, check the handoff independently. Both can occur on the same tap. Reuse the existing benchmark and test harness. No live provider or new production logging is necessary for this comparison.

### Where Storage Can Add Delay

- Before either New Chat button launches the replacement, NewConversationCoordinator reads the encrypted chat list for the placeholder name and again for a unique identifier. Both reads skip individual histories. Initialization holds CHAT_LIST_LOCK while preparing settings and committing settings and an empty history. A slow save can contend for that lock. Separate the delay before launch from the gap after launch.
- Opening a saved chat can decrypt and parse its complete history in ChatPreferences.getChatByIdResult. ChatActivity.prepareChatStartup may also save a history requiring repairs. A continuing live session can bypass that reload. Compare a new chat, a saved long chat and a resumed session.
- SecurePrefs.get serializes handle lookup and opening. It caches handles by name without a general size limit. Measure waiting for shared locks, first open versus cached open, decryption, parsing, repairs, writes and time to first visible content separately. Use K for the cache comparison. Cached handles alone do not establish a leak.
- The 601-message benchmark below measures the entire save. It cannot assign the cost to encryption. The fingerprint comparison concerns search indexing. Never disable encryption or bypass locked-storage and recovery safeguards to speed up navigation.

### What Still Needs Verification

NewChatRevealContractTest checks source text for drawer protections. It cannot detect a blank frame. Use an emulator with synthetic chats and capture the transition from tap through the first usable frame. Compare cold and warm opening, repeated rapid switches, interrupted drawer movement, system Back and a running local voice session. Check for a visible launcher, an empty window, a stalled old screen or a process restart separately. Reuse existing freeze reports and exit records. A clean error log alone cannot exclude a brief visual gap.

Before accepting a change, verify the correct conversation ID, a single usable destination, no extra screens on Back, no lost drafts or interrupted replies, and intact locked-storage and restore handling. Compare time to first usable frame, peak memory and settled memory with the same fixtures.

## Completed Evidence Review — December 14, 2026

Reuse [Android Checks on main](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49230917469), including [the emulator measurements](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49230917469/job/151454401716). These are synthetic tests. No provider request or paid conversation is required. Reuse the same fixtures for before-and-after comparisons.

| Already Measured | Result | Remaining Question |
| --- | --- | --- |
| Save 601 messages, roughly 967,000 characters | 35,287 KB allocated over the save, 22,956 KB peak heap increase | How much can be removed while preserving search and saved data? |
| Prepare a 601-message request locally | 1,662 KB allocated, 1,732 KB peak increase | Lower priority than saving this fixture |
| Append to a full 1,000-entry voice log | 9 KB allocated | Opening and exporting a full log are separate paths |
| Silero speech detection | Native memory held at 23 MB after load and after six simulated minutes | Temporary allocations still occur |
| Whisper working memory | Tiny English passed repeated decode, cancellation and recovery checks | The short fixture does not measure long Small English turns alongside a game |

### Confirmed Code Findings

1. For save optimization, start with the existing benchmark. SearchableMessageProjection formats every byte of each search fingerprint separately. With 601 eligible rows plus the final fingerprint that means 19,264 formatting operations. An isolated Java 21 comparison of the formatting step produced identical text for all byte values and 602 test digests. It allocated 12,357,856 bytes with general formatting versus 149,296 with direct lowercase hexadecimal conversion. This is cumulative desktop allocation, not an Android savings claim. Test exact fingerprint compatibility and rerun the same Android save measurement before claiming any gain. Preserve encoding, ordering, identifiers, storage and indexing.
2. The recording copy on the screen thread and the ignored release timeout are confirmed in source. Both can be addressed independently of new phone logs. Neither finding identifies the cause of a particular exit.
3. The one-minute sampler keeps a latest snapshot even when the visible log stops after five idle minutes. It distinguishes listening, transcribing, generating a reply and readback. A long decode also schedules a checkpoint two seconds in. WhisperMemoryWorkTest simulates five minutes of status fields. It does not transcribe five minutes of audio. LoggerMemoryKillTest checks process identity and rejects future timestamps. A snapshot may still predate a change of activity.

## Cross-Feature Audit — December 14, 2026

Source checkpoint `775ccb7`. See [storage resume point](../chat-storage-and-backup-plan.md) before touching persistence. The cases below are independent, small work orders. Recheck symbols if lines move. These are findings from reading code. They establish operations and reachable risks, not the cause of a specific phone incident.

### A — Rendering Can Run Twice and Target an Old Row

**December 14 — verified and merged in #330 (`cca0a54`).** The 100 ms replay dates to `b090f383` (“Fixed chat messages”) with no documented layout requirement. Ordinary binds now call applyMarkdown once. PortraitAwareMessageTextView recalculates wrapping from current text after layout. The selected reply, image path, Markdown plugins and selection controls stay in place. [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49415578989) and Codex review passed, including Beta identity verification in the build. The emulator recorded zero late text writes on detached holders across recycling, a same-ID revision, user rows, a missing generated image and a parallel slot switch. Watching every write through the former timer window catches even a transient overwrite. Selectability and fenced code controls were checked. This counts late writes, not frames. No Pixel frame timing, full visual comparison or disappearance diagnosis.

**Original rendering test.** In ui/adapters/chat/ChatAdapter.kt, ViewHolder.bind around lines 1066–1075 runs applyMarkdown immediately for ordinary rows and schedules it again after 100 ms. The second callback retains the old display object. It has no binding check or cancellation on recycling. An assistant render builds a renderer, prepares all text, sets it and adds code controls. A user render also resets the text. A holder can already represent a different message when the old callback runs.

1. Bind row A, rebind the same holder to B after 50 ms, advance to 110 ms and inspect text, selection and code controls before B's own timer can hide the failure. Repeat across ordinary text, generated images, parallel variants, recycling, a new revision of the same ID and closing the screen.
2. Find out what rendering or layout behavior the second pass was intended to support. Prefer one correct render. If a delayed operation proves necessary, cancel it on rebind and recycle and check a per-bind generation. Comparing IDs alone misses changed variants and updates to the same message.
3. Preserve copy buttons, formatting, selectable text, scrolling, code fences, tables, fonts, themes and the existing chat design. Count actual renders and dropped frames. Do not infer that this explains the entire window disappearing.

### B — Incorrect List Update Counts

**December 14 — verified and merged in #330 (`cca0a54`).** Six sites use the adapter’s current count. Empty lists emit nothing, one or two rows retain the last-row refresh, and larger lists refresh exactly three. Retry removal includes the preceding neighbor. Drawer deletion updates only the remaining suffix. Both retain structural removal. The emulator observer covered sizes 0, 1, 2, 3, 4 and 601, a shorter list after retry removal, drawer middle and last removal, and the real cancellation path. The 60-row menu deletion and scroll tests passed, including a simulated streaming row. No live provider was used. The 601-row example now announces three rows instead of 600. Actual redraw savings depend on visibility.

**Original finding.** ChatSession.kt around 7336, 7354, 7513, 8476 and 8562 passes (size - 3, size - 1) to notifyItemRangeChanged. Argument two is a count. At size 601 this announces 600 rows starting at 598, with just three present. At size three it announces only two. Compare the existing (size - 3, 3) at line 1038. An oversized notification does not mean every announced row is actually drawn.

Test a recording adapter observer with 0, 1, 2, 3, 4 and 601 rows, completion, cancellation and a deletion during streaming. Require a valid range containing the final row whenever present. Check deletion notifications in ChatAdapter.deleteMessage and ChatListAdapter separately. After removal the remaining count from start is itemCount minus start. Verify those callers are live before editing. Keep structural removal notifications and neighbor updates.

### C — Looking Up Chat Names Reads Message Histories

ChatPreferences.getChatList calls getChatListResult with includeFirstMessage defaulting to true. That loop fetches whole histories to calculate previews. The following callers consume no preview data.

- Archivist.liveChatNamesById uses only names and stored IDs. analyzeChat calls the helper twice on the successful selection path. eligibleConversations then peeks at eligible histories separately to evaluate bookmarks. Keep that necessary second type of read.
- MemoryAssistantActivity loads names when reports or a rescan state exist. AdvancedMemorySettingsActivity.chatsChangedSince needs IDs and modification times.
- Use the existing getChatListResult(context, includeFirstMessage = false) for these lookups with appropriate handling of unreadable lists. Resolve the selected name once. Do not change the default for actual preview consumers. Check the side effect of damaged-history detection and keep the real scan's repair path. Preserve duplicate titles by ID, renamed chats, exclusions, damaged entries, paused runs and unknown states.

Count calls and bytes read using synthetic chats. A names-only operation should read no message bodies. Isolate this from scanner extraction and model behavior. Do not run a live scan.

### D — One Drawer Refresh Can Read the Same History Twice

After a successful ChatPreferences.saveChatHistory, ChatListIndex.contentChanged requests CONTENT and MEMORY together. Pending marks can coalesce. In ChatListIndex.ChatSource.read the content branch reads getChatByIdResult. With a provisioned memory store the memory branch calls readMemory then ChatScanSource.peek, which calls getChatByIdResult again. Each call may instead obtain a pending snapshot from ChatHistoryWriteOrder.beforeRead. Count logical reads separately from disk decryptions.

Reuse one authoritative snapshot for a combined update. First extract the exact read-only conversion in peek, including temporary unsaved IDs, into a testable helper. Calling fromMessages alone skips rows without IDs. Preserve memory-only requests, unprovisioned stores, retry on unreadable histories and pending marks for changes arriving mid-refresh. Compare bookmarks, participants, start dates, usage and scanner status. Do not cache decrypted histories globally.

### E — Different Reply Paths Save at Different Rates

**December 19, 2026 · Merged in [#339](https://github.com/SoulPhosphor/speak-gpt/pull/339) at `9b8bca2`.** Codex reviewed `0c7c455` without findings. [PR Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50458624062/job/155692802352) passed. [Merge checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50466633979) and publication of the latest main revision are separate release checks.

**Confirmed.** Both legacy CompletionRequest builders use ai.completions regardless of the regular streaming preference. The mock server received streaming requests for `ft:fixture` with a configured bias ID and streaming off, and `fixture:ft` with no ID and streaming on. The ID branches were preserved, including the existing lookup of the optional bias map in the unset branch. Live endpoint support was not tested. ReplyRun accepts text, usage and tool data before RequestRelay delivers each item through its 64 slot channel. The collector reads accumulated text, so several incoming pieces can already be represented by one change.

Previously each observed change called saveSettings, which can serialize and encrypt inline even when the final editor call is asynchronous. Legacy progress now calls saveStreamingProgress immediately. The ordered writer can replace waiting snapshots, retries failures and commits off the screen thread. The regular and detached two second gates, deletion hold, handoff to one row writer and separate terminal saves remain intact. No new loss interval was introduced. A queued copy alone cannot survive process death.

**Measured on the PR emulator.** StreamingReplySaveInstrumentedTest released four changes individually while holding the storage lock, then allowed a fifth after the first commit. The first commit contained all four changes. The next contained all five. Counts include terminal activity in the last three columns. Drawer reads are encrypted history reads on the drawer worker, not visible redraws. The success stream ends with an empty finish event. Handoff delivers additional text to the detached owner.

| Scenario | Provider Events | Screen Text Changes | Screen Partial Snapshots | Partial Commits From Screen | Total Commits | Async Applies | Drawer Reads |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Done | 6 | 5 | 5 | 2 | 3 | 1 | 5 |
| Stop | 5 | 5 | 5 | 2 | 3 | 1 | 4 |
| Unknown interruption | 5 | 5 | 5 | 2 | 3 | 1 | 4 |
| Withdraw before release | 4 | 4 | 4 | 0 | 0 | 0 | 0 |
| Handoff | 6 | 5 | 5 | 2 | 5 | 1 | 5 |

**Separate partial-only comparison.** Five changes at 2000, 2010, 2020, 2030 and 4030 ms with workers drained between changes yielded five inline applies, zero queued snapshots, zero explicit commits and five drawer reads through the old saveSettings path. Regular streaming took two snapshots, committed twice and had two drawer reads. The workloads differ. Do not infer a fixed reduction in physical writes or drawer reads. Search excludes streaming assistant rows, still computes the projection on save and schedules a new search revision only when it changes. A successful history save also marks drawer content and memory dirty.

**Remaining cost.** The 601 row fixture measured ID and number preparation, transient filtering and snapshot copying at 5.95 / 1.95 / 1.59 ms on the first pass and 1.46 / 0.37 / 1.31 ms on the next. These are individual emulator samples outside the guarded save. The caller still owns mutable rows and copies nested maps and lists while sharing immutable strings. Serialization, encryption and indexing were not timed individually. Fast storage can still write every observed change. No inference about Pixel latency, unpaced provider bursts, peak heap or backup interference.

### F — Repeated Usage Summaries and Long Replies

**Verified December 19, 2026.** [PR #340](https://github.com/SoulPhosphor/speak-gpt/pull/340) merged at `26ddd56`. Codex reviewed `58a524c` without findings. [PR checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50473644273/job/155740136766) and [main checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50476367414/job/155748602950) passed, including the parallel controller suite. Beta publication succeeded and beta-latest matched main at `26ddd56`.

**Confirmed duplicate work.** At `d3bb095`, ChatSession lines 5917/5920 (tool follow-up), 7472/7475 (fine tuned) and 8664/8669 (regular) each requested usage through syncChatProjection and again after saveSettings. All reached a third refresh in generateResponseUnsettled's finally at 7665. Saving can reconcile an attached reply and assign permanent IDs used by UsageLogStore.seed. Message numbers do not determine charges. Keep the final refresh after those changes and memory stamping. Cancellation and failure also use that final refresh. Stop callbacks at 4957–4958 and 5383–5384 retain their projection refresh, as does ChatActivity deletion at 8422/8429. Later terminal changes can still require another refresh. Handoff, image, regeneration, other projection and alert refreshes remain independent.

ChatActivity shares requests queued before snapshot capture. Later requests can overlap. Only the latest revision for the attached chat publishes sections, tokens, costs and alerts. The usage screen awaits the winning job. Durable log reconciliation and historical charges remain intact. A legacy estimate still needs the preceding text.

| 601 Rows | Separate / Shared Calculations and Peak Snapshots | CL100K Encodes | Input / Output | Known Cost |
| --- | ---: | ---: | ---: | ---: |
| 300 recorded replies | 3 / 1 | 0 / 0 | 3,000 / 600 | $6.00 |
| Same plus a final legacy reply | 3 / 1 | 1,803 / 601 | 3,600 / 601 | $6.00 |

ChatMessageDeleteInstrumentedTest replayed three separately started calculations, holding their snapshots simultaneously, then requested three in one main turn. Single-token rows isolate estimation. Both runs matched. With an older legacy snapshot held, a newer receipt finished first. After release, both waiters and the chat section reflected 301 receipts, 3,010 input, 602 output and $6.02. The test checks the total used for alerts. It does not exercise a warning dialog.

**Confirmed copying.** ReplyRun.accept now appends under a private lock and exposes an immutable string on demand, shared until the next change. Whole replies replace the text. ReplyHandOffInstrumentedTest compared the old concatenation with the new accept path, including lifecycle bookkeeping and a final read. Both Android runs reported identical thread allocations for 10,000 characters.

| Pieces | Old Prefix Characters | Old Bytes | New Bytes | Relay Changes (PR / Main) |
| ---: | ---: | ---: | ---: | ---: |
| 1 whole | 0 | 312 | 280 | 1 / 1 |
| 100 | 505,000 | 2,113,992 | 67,528 | 2 / 35 |
| 10,000 | 50,005,000 | 212,346,480 | 2,849,104 | 3,328 / 4,559 |

**Limits.** The separate 64-slot relay exercise observed 14,439,895 and 22,991,699 prefix characters at 10,000 pieces. Each observed change can still copy the entire prefix. Reading after every append can still be quadratic. The allocation window excludes relay observation, rendering, usage and storage. Cumulative allocation does not establish peak heap, frame counts, save counts or Pixel speedups. No collection rate or recovery interval changed.


### G — Startup, Voice and Backup Overlap

- Logger.isAbnormalExitReason includes low-memory exits. MainApplication invokes StartupHealth.shouldRunIntegrityCheck and can run StartupDatabaseCheck on the next launch. This checks applicable memory, lorebook and profile-image databases, not chat histories. Chat search and optional conversation indexing can already be scheduled. The startup worker later handles interrupted scan state and due backup work. Measure overlap before blaming encryption. Keep recovery and integrity checks.
- ChatsArtifactWriter.write holds CHAT_LIST_LOCK across the chats artifact. ChatHistoryWriteOrder.hasBackgroundWork only reports queued histories. It does not report a backup holding that lock. Compare idle, queued-save and backup-held cases separately. A lock wait on the main thread can freeze a screen even when a worker performs the backup.
- Local voice auto-send goes through ChatSession.processLocalWhisperTranscript, putMessage and saveSettings. A provisional chat can commit its first turn in putMessage and save again. Regular saves without queued work can take the shared lock on the caller's thread. Use synthetic transcripts with the reply transport stubbed. Preserve first-turn durability, drawer visibility and failure recovery.
- During ChatActivity.initSettings, after storage preparation, the screen still reconciles rows, builds model-facing messages, loads pending includes, prepares image and PDF reference sets and rebuilds selection state. Compare plain chats with attachment-heavy ones. File cleanup is separate from constructing reference sets. Never remove those checks to speed up opening.

### Reuse Existing Coverage

ChatMessageDeleteInstrumentedTest already launches a real ChatActivity and scrolls 60 short rows. Reuse its setup for the missing long-chat screen test. ChatStoreInstrumentedTest exercises large database payloads and paging in a separate store. It does not establish that the current live chat screen is paged. ChatListIndexTest uses a fake source, so a passing test there cannot count history reads inside production ChatSource.read. Add assertions at the correct boundary. No new Android tests were run as part of this source audit.

### J — Separate Slow Frames From Waits

Use local synthetic large text and log rows. Measure text layout, accessibility queries, pending writes while leaving an activity and the first usable frame independently. Compare a single large row with many short rows. Preserve accessibility and avoid inferring the cause of an entire pause from a single sampled frame. Measure native memory separately from the Java heap with both voice and embedding models unloaded. Do not assume a native allocation belongs to either model.

**When to revisit native memory.** After relevant changes ship, compare settled native allocations from similar ordinary sessions, with comparable uptime, activity and model state. Use available evidence first. A high reading alone cannot identify the owner or prove a leak. If comparable readings settle and interruptions stop, record the outcome and stop. If usage stays unusually high, rises across repeated cycles or coincides with continuing interruptions, isolate the growing component. Missing comparable evidence means unverified. Do not hold unrelated fixes for this check.

### K — Check Chat Cache and Provider History Separately

These are two different costs. Neither is proven to explain the native memory reading. Reuse work from C, D and I. No separate test campaign, API calls or production logging.

- **Chat files in a running app.** preferences/SecurePrefs.kt caches access objects by file name. These are not proof that decrypted transcripts stay resident. In the existing synthetic chat fixture, compare reopening the same chats with opening equally sized distinct chats. Check retained memory after closing screens and count cache entries if available in the test. Distinguish first-open cost from continued growth. A larger entry count alone does not justify eviction. Consider the cost of reopening files and preserve locked-state, repair and restore handling.
- **December 14 provider result, PR #328.** With 64 synthetic models, the disposable store began with 2 generations and 1,051 UTF-8 value bytes. First refresh produced 3 and 13,696 bytes. Three identical repeats added zero keys or bytes. Four distinct one-model changes brought the total to 7 and 64,296 bytes, an additional 50,600 bytes. The four refreshes together took 36.53 ms and credential ID discovery took 2.09 ms in one JVM run. These are in-memory preference values, excluding XML and key overhead. They do not measure device storage latency or establish a slowdown. Growth per distinct version is confirmed. Active readers may still be validating an earlier pointer, rollback needs complete versions, and credentialIdsForExport scans historical definitions for hidden IDs. Deletion could break all three. No cleanup, retention policy or migration in this repair.
- **Provider settings saved on disk.** preferences/ModelEndpointStateGenerationStore.kt stages a complete version before switching the active pointer so an interrupted update can leave a valid version. Identical encoded versions reuse a key. Distinct versions can accumulate in private preferences across restarts. API keys are stored separately. With the local catalog fixture, compare identical refreshes with actual changes. Count generation keys and stored bytes, and measure update or export time if growth is material. credentialIdsForExport reads older versions to discover IDs. Trace that dependency, active readers and recovery before proposing any deletion.
- **Decision.** If costs are small or stable, record the result and stop. If material growth is reproducible, report which resource grows, how much, and the expected performance and recovery tradeoffs of a targeted fix. This check does not authorize cleanup, migration or encryption changes.
