# Large Posts and Backup Recovery · December 27, 2026

[Work Order](../project-plan.md#work-order) · Date in the title identifies this collection. Individual results retain their original dates.

## App Memory and Backup

- **Backup interference.** Compare the same disposable chat operations with and without capture. Separate time waiting for storage from heap pressure and a disappearing screen. Preserve encrypted snapshots, consistent writes and recovery. See [Outstanding Backup Interference](../completed/voice-memory-plan-2026-12-14.md#outstanding-backup-interference--december-16-2026).
- **Voice and search together.** Include model loading, release failure, fallback and search recovery when testing transcription while speaking. Reuse the [earlier measurements](../legacy/whisper-memory-and-voice-handoff-2026-11-28.md). Report physical phone limits separately.
- **Storage and restore.** The current backup writer creates and verifies packages. B3 replaces the whole-collection reader and its 64 MiB refusal. See [the storage checkpoint](../chat-storage-and-backup-plan.md) and [duplicate prevention](../duplicated-chats.md). Keep existing originals and activation gates intact. Readable export passed C5 verification.

### Very Large Posts and Chat Storage

As of December 26, 2026, A has emulator results in [PR #368](https://github.com/SoulPhosphor/speak-gpt/pull/368). The December 26 owner decision supersedes the earlier 4a-first proposal in the storage handoff. B1, B2 and B3 landed in order, one reviewed pull request each. Use disposable data and compare conversation contents throughout. Defer the phone backup check to readiness. Letters identify separate assignments. Each can pause at its own verified checkpoint. See the [storage handoff](../chat-storage-and-backup-plan.md) for the original stages, approvals and recovery requirements.

| Assignment | Status | Work and Completion Check |
| --- | --- | --- |
| A · Long Message Display | [Expanded Android Checks Passed](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51926733847) | [#368](https://github.com/SoulPhosphor/speak-gpt/pull/368) covers initial position, warmed controls, middle rows, a 200,000 code point multilingual post, a formatted reply, mixed turns and a drawer switch. No storage migration. |
| B1 · Database Restore Foundations | [#373](https://github.com/SoulPhosphor/speak-gpt/pull/373) · [Android Checks Passed](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52036497012) | Build an isolated encrypted database from v1, v2 and v3 chats. Compare full histories and preserve settings, folders, documents and unsaved histories. Give old conversations repeatable IDs across conversions. Prevent repeat imports without cleaning up existing copies. |
| B2 · Database Restoration and Repair | [Merged #374](https://github.com/SoulPhosphor/speak-gpt/pull/374) · [Android Checks Passed](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52044509446) | Test replace, merge, repair, interruption, insufficient space, locked keys, wrong passwords and corrupted backups against disposable databases. Keep live storage unchanged. |
| B3 · Existing Storage Recovery | [#375](https://github.com/SoulPhosphor/speak-gpt/pull/375) · [Large Restore Passed](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52080614499) | Staged replace and merge restored 77,453,590 decoded bytes to encrypted preferences. Full history hashes and original file hashes matched after simulated interruption and rollback. The package gate now uses the shared archive bounds. Keep migration and activation off. |
| C · Storage Integration | Implemented | C1 through C5 merged with activation disabled. |
| D · Verification and Activation | Verification Complete | [Readiness report](#d-verification-and-activation-readiness). Activation held. |

**Original Plain Text Results.** [Run 1](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51906141874/job/160480588005) and [run 2](https://github.com/SoulPhosphor/speak-gpt/actions/runs/51910795976/job/160495372697) preserved 198,581 characters, roles, order and IDs. One user post reopened in about 3.5 seconds, 199 rows with the same text in 1.2 to 2.4 seconds and one assistant reply in 2.5 to 3.3 seconds. The single user row used roughly 8 to 10 MiB more sampled peak Java heap than the 199 rows. Cold startup and jumps across the entire list skewed the original comparison.

**Assignment A follow-up.** Display coverage remains here. The timing investigation and proposed repairs continue in the [Chat Screen Performance Plan](../project-plan.md#chat-screen-performance-plan).

**Baseline at [207c98d](https://github.com/SoulPhosphor/speak-gpt/commit/207c98d114a3e9302b4536e0a91999cf2dafe91a).** Live chats still use encrypted preferences. [#330](https://github.com/SoulPhosphor/speak-gpt/pull/330) and [#340](https://github.com/SoulPhosphor/speak-gpt/pull/340) changed display and copying. Neither establishes that a near-limit post works on screen. Keep large backup verification and successful restoration as separate results.

## Storage Integration

At main `9576916`, [B3 post-merge Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52112346374) passed the test, Android 16 notification, recovery matrix and verified Beta publishing jobs. The earlier B3 collection measurement applies to restore only.

### Storage Access Inventory

Search production sources for ChatPreferences, ChatSource, ChatStore, ChatStorageAuthority, chat and list preference names, shared_prefs, encryptedFile, chatFile, list locks and capture calls. Trace through the following boundaries when reviewing integration.

* ChatPreferences handles list rows, previews, pins, dates, document ownership, history, edits, rename and deletion. Follow its users through ChatActivity, ChatSession, chat adapters and drawer, detached and parallel replies, response groups, image jobs, summaries, bookmarks, transcript and catalog backfills, memory scan, Archivist, source lines and username fill.
* NewConversationCoordinator creates and abandons pending files. ChatNavigationRepository commits rows and folders together. MainActivity initializes the list. LocalDocuments reads pending histories and staged versions from preferences. EditableDocumentStore has a separate key and retains version ownership. Message includes carry nested JSON including PDF fallback text.
* ChatSearchIndexManager reads revision directly. SavedChatIndexSource uses file size and time. AdvancedMemorySettingsActivity reads modification dates. Derived stores must observe replacement, rename and repair.
* ChatRenameTransaction, RenameJournal, deletion recovery, SecurePrefs, SnapshotRegistry, OutageReconciler and DamagedChatRepair need explicit separation of legacy file repair from migrated reads. Preserve journal exclusions and rollback bytes.
* Manual and automatic recovery use ChatsArtifactWriter, portable capture tokens and receipts. ChatSources currently refuses database authority. DirectDatabaseRestoreCoordinator and ChatDatabasePublication require database authority during installation. Migration needs a journaled transition with no premature authority change. Keep B1 reference matching, B2 forward comparison and asset durability, and B3 isolated restore reads.
* ReadableChatBackup still collects histories. MemoryExporter streams its file but materializes each history. Retain response group sanitization, folder options and generated image assets.
* MainApplication settles recovery, pending conversations and folder schema before search. Check earlier steps actually settled before migration and gate entry points and workers.

### C1 Coverage

ChatStorageFoundationsInstrumentedTest checks isolated typed metadata, cache retention, saved versus missing histories and a Unicode character split across the hash encoder buffer. ChatStoreInstrumentedTest checks contradictory history flags and exact reopened document and settings values larger than a cursor window. [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52155422690) passed on e43f404. The disposable recovery matrix passed 360 tests. The 77,453,590 byte legacy restore sampled 129,190,832 of 201,326,592 Java heap bytes. Two EndpointMaxTokensAndCapabilitiesTest cases failed in the first unit job and passed on an unchanged rerun. The cause remains unconfirmed. Eight local SQLite substring probes covered empty, boundary, multilingual and supplementary character cases.

### C2 Coverage

The staged copy uses the existing recovery and chat locks. It has no production caller. The attachment field is stored as one ordered stream per message in include_text_parts. This preserves nested JSON exactly, including PDF fallback and unknown fields. Individual attachment loading is deferred to G. Editable document versions use their existing owner and separate database. C3 must still route live writes, repair and backup. C4 must settle pending operations, gate all entry points, check disk and key availability, recheck under the same lock and publish through the recovery journal.

The emulator cases exercise interrupted transactions and reopen, repeat runs, changed or deleted sources, damaged list and history preservation, a 20,000 message conversation, large text and attachment reconstruction and cold staging with the B3 fixture. Reopening after injected failure simulates a restart without killing the instrumentation process. [C1 after merge](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52165824368) lost emulator availability for seven classes and skipped publication. [C2 at 36edbbe](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52166363770) passed 366 recovery tests. The 77,453,590 byte artifact fixture took 28,256 ms for migration and independent comparison. Progress samples reached 42,426,064 Java bytes against 201,326,592 available. This is not a continuous peak measurement. Review added zero-length and malformed encrypted XML cases plus an unresolved backup guard.

The [final C2 pull request run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52200314853) passed 367 recovery tests. The [merged run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52207151990) passed Android Checks and published the verified Beta. Both runs staged and compared the 77,453,590 byte fixture with 201,326,592 Java heap bytes available.

| C2 Run | Elapsed Milliseconds | Highest Sampled Java Bytes |
| --- | ---: | ---: |
| Final pull request | 40,635 | 41,258,096 |
| Merged main | 34,799 | 50,584,672 |

### C3 Compatibility

Rechecked the inventory at e6a2df0 including summary refinement. Outlines and tags still belong to encrypted per-chat settings. Migration checks their original bytes and the associated chat and message identifiers. The database backup case keeps different legacy content on disk, compares the receipt to the installed store and restores the package after replacing the database. The shared portable writer serves both automatic and manual capture. C3a restricted unified restore to legacy storage pending C3c.

[C3a Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52229754674) passed all 368 recovery tests, unit and Beta build checks and the Android 16 notification job. Staging and comparison took 50,923 ms for the same fixture and sampled 41,262,208 Java bytes. Codex cleared the revised restore guard.

C3b keeps provisional conversations outside the visible list using order -1. First save retains the pending journal until publication. Folder deletion and document cleanup tokens share the list transaction. The database lifecycle case exercises abandonment, publication, identical first messages with distinct IDs, saving and reopening split attachment text, variants and unknown fields, bookmarks, preview, stable rename, folders, pins, deletion and refusal of stale writes. The recovered history case checks import of typed metadata and messages and independence from later legacy changes.

Review added a simulated interruption between deleting the provisional row and clearing the startup pointer. The lifecycle case reopens that same ID and saves the first turn. The repair case keeps a truncated original and an earlier saved copy, checks both messages and typed metadata, then deletes one message and repeats repair to check that consumed snapshots stay consumed.

The missing-original case requires normal reads and writes to refuse the unreadable row. Explicit replacement from backup must restore the messages and retain typed row values without creating a legacy file.

[C3b at 9b4ba9b](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52240979212) passed all 372 recovery tests including the four new database cases. The same fixture took 51,484 ms and sampled 41,488,832 Java bytes. Six unit assertions expected preference writes inside the old callers. The revised checks follow initialization, abandonment, startup reuse, first commit, list indexing and search revisions into the shared functions and check both paths. The [C3a main run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52238163370) lost the emulator during three search and memory checks. The failed job passed on retry and the verified Beta was published.

The [final C3b run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52250327915) passed 372 recovery tests, unit tests, side-by-side Beta verification and Android 16 checks. Migration and comparison of the 77,453,590 byte fixture took 50,561 ms. Java heap samples reached 41,344,560 of 201,326,592 available bytes. Codex cleared the revision. The [merged run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52260172427) passed all four jobs and published the verified Beta.

### C3c Restore Compatibility

The Stage 6 callers use HistoryStorage for pending conversations and search revisions, ChatListStorage for initialization and navigation, and ChatSources for portable capture. Original encrypted files remain available for damaged history repair. Per-chat settings stay encrypted separately. Unified restore uses the selected-category journal for rollback and the direct database journal for each swap. The new disposable checks exercise a later category failure, Keep Both, interrupted PDF replacement, settings recovery, a concurrent outline edit and unavailable sources. Database activation remains disabled.

[PR #385](https://github.com/SoulPhosphor/speak-gpt/pull/385) completed C3. Review caught empty folders missing from merge planning. The revised test retains a pinned empty folder and separately stored document text. The [first completed suite](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52285368180) caught a legacy capture guard regression. The original assertion remains intact. Unified restore now selects its own authority-aware entry point.

[Final Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52294853345) at 28014c9 passed all 375 recovery tests, unit tests, side-by-side Beta verification and Android 16 checks. Codex cleared the revision. Migration and comparison of the 77,453,590 byte fixture took 35,443 ms and sampled 41,377,312 of 201,326,592 Java heap bytes. Legacy recovery sampled 131,993,184 bytes. The new database transaction cases used small synthetic chats and simulated interruption with a fresh participant. These measurements do not establish a phone or large unified database restore peak. The [merged run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52304347098) passed all 375 recovery tests and published the verified Beta. The same migration fixture took 34,916 ms and sampled 41,373,264 Java heap bytes.

### C4 Migration and Recovery · December 28, 2026

Activation stays disabled. The startup worker reaches the migration hook after folder checks and before search. The activity factory holds chat entry behind Updating Chat Storage during a rehearsal. Automatic backups defer. The recovery gate serializes backup and restore with migration. The chat list lock serializes history, pending publication, metadata, folder and background writes. Retained navigation objects resolve authority at use. The write queue checks for pending saves under its own lock at commit.

The direct journal records the closed stage and key identity before the same-directory rename. An existing database or sidecar blocks installation. The reopened database must pass integrity and exact comparison against the current list and each history. Settings, original histories, documents and memory links stay in place. The source generation changes before the authority commit to invalidate search. After interruption, legacy authority returns the matching file to staging for resume. Database authority requires verified evidence and a healthy reopen. Ambiguous evidence retains the journal.

Disposable coverage in ChatStorageFoundationsInstrumentedTest exercises startup routing, interrupted publication and restart, queued folder writes, changed sources, mismatched staged rows, missing keys, existing damaged databases, pending work and low space. [PR checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52320059641) at bb7e67c and [merged checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52328605865) at 937d41b passed all 380 recovery tests, unit tests, Beta identity verification and Android 16 checks. Codex cleared the code revision. The merged run published the verified side-by-side Beta.

The 77,453,590 byte staging and comparison fixture took 28,755 ms before merge and 28,329 ms after merge. Sampled Java heap reached 41,369,120 and 40,853,040 bytes respectively out of 201,326,592. These figures cover staging and comparison only. The publication tests used small synthetic chats, injected interruptions and reopened storage. The progress test checked routing and layout inflation. Physical process death, full UI lifecycle and phone recovery remain unverified.

### C5 Readable Export · December 28, 2026

ChatStorageFoundationsInstrumentedTest exercises the outer ZIP on encrypted preferences and a disposable migrated database with a deliberately stale original. Check repeated titles and messages, Unicode, attachment text, grouped and regenerated replies, thinking, stable identifiers, timestamps, memory links and empty histories. The candidate baseline stays private until Save As verifies the destination. A username edit selects one chat and a thinking option change selects all. A second unchanged export produces no archive.

The large case writes 24 histories of 1 MiB each in both formats and checks the final pair. Legacy decryption still requires one whole source string. Rendering holds one message plus list, filename, asset and fingerprint metadata. Both formats together use one chat of temporary text on disk. MemoryExportStreamTest simulates a full destination during streaming. Damaged history, missing authoritative database and staging failure must leave no partial ZIP or advanced baseline.

[PR #389](https://github.com/SoulPhosphor/speak-gpt/pull/389) merged as `84b76323e4d1f6c7941c1d5f597ee8f3f5c770bf`. The [first run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52338210831) rejected the synthetic unversioned folder list. The corrected fixture uses a versioned catalog and checks the exported folder. Two document follow-up cases in EndpointMaxTokensAndCapabilitiesTest also failed, then passed without changes to those tests or their request path. The cause remains unconfirmed.

Codex cleared both revisions. The [corrected PR run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52346520220) at `ac64d6c` and [merged run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52354119884) each passed 383 recovery tests, unit checks, Beta identity and Android 16. Verified Beta publication succeeded. These are disposable emulator results. Peak export heap and physical phone opening latency were not measured. Activation remains disabled.

### D Verification and Activation Readiness

December 28, 2026 · [PR #392](https://github.com/SoulPhosphor/speak-gpt/pull/392) · **Keep activation disabled.** The recovery rehearsal passed. Everyday opening regressed even on short histories. Investigate that delay before recommending activation. Encrypted preferences remain authoritative in shipped builds.

[PR checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52407559464) and [main checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52420029339) passed all 385 recovery tests, unit tests, Beta identity and Android 16 checks. Codex cleared the final code revision `8679c74`. The [publication job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52420029339/job/162177114014) published the side-by-side Beta and the live beta-latest tag matched `f41e406` at verification. The PR recovery job approached its 90-minute timeout. Allow for runner variation.

#### Recovery Evidence

- StorageCycleInstrumentedTest used 37 synthetic chats on an unlocked disposable x86_64 emulator. It backed up encrypted preferences, ran the real migration, reloaded authority, checked SQLCipher integrity, verified the database backup and checked both receipts including database identity and generation. Both decoded chat artifacts were 71,906,842 bytes. The main database package compressed to 781,353 bytes. This exercises the old decoded 64 MiB boundary. Large incompressible archives remain a separate risk.
- Restored the earlier backup after migration, the database backup into a clean chat database with its key and generated assets removed, and into deliberately changed existing preferences. The clean target retained original preference files so their hashes could be checked. It simulates a clean database, not a full device reinstall. AndroidX can create keysets on first read of an unsaved conversation. The test checks that it contains no app values and freezes that file alongside the existing originals before migration.
- Compared ordered IDs, saved versus unsaved histories, complete message payloads and roles, same-title chats, metadata, folders, settings, document versions, response groups, PNG/PDF bytes and memory source relationships against the fixture. Document ownership survives migration and is remapped on restore. Checked earlier logical formats V1–V3 and interrupted capture with unchanged receipt. Reused the preceding B and C tests for older packages, legitimate duplicates, incremental operations, interruption and resume, damaged or locked data, space failures, concurrent changes and rollback. Those fault cases run separately from the large cycle.

#### Cycle Timing and Memory

Times in milliseconds. Java columns give sampled peak / remaining heap in MiB under a verified 256 MiB limit. Native allocations are separate. Sampling every 20 ms can miss brief peaks. These measurements describe the emulator, not guaranteed free phone memory.

| Phase | PR ms | Main ms | PR Java | Main Java | Main Native MiB |
|---|---:|---:|---:|---:|---:|
| seed | 18835 | 9254 | 71.9 / 184.1 | 74.7 / 181.3 | 8.9 |
| legacy backup | 74771 | 38801 | 54.5 / 201.5 | 57.9 / 198.1 | 10.2 |
| migration | 31924 | 18594 | 60.2 / 195.8 | 60.0 / 196.0 | 13.4 |
| migration compare | 35785 | 17609 | 26.6 / 229.4 | 27.4 / 228.6 | 12.7 |
| interruption | 555 | 354 | 13.1 / 242.9 | 18.9 / 237.1 | 8.3 |
| database backup | 60803 | 31724 | 20.5 / 235.5 | 18.9 / 237.1 | 12.7 |
| older packages | 16145 | 10627 | 9.6 / 246.4 | 9.8 / 246.2 | 8.6 |
| pre migration restore | 122901 | 62089 | 26.6 / 229.4 | 27.9 / 228.1 | 13.3 |
| clean database restore | 121789 | 59890 | 26.7 / 229.3 | 36.0 / 220.0 | 13.3 |
| existing preferences restore | 228501 | 120311 | 64.3 / 191.7 | 67.8 / 188.2 | 18.1 |

The separate 77,453,590-byte legacy recovery case used a 192 MiB heap. Peak Java usage was 139.2 MiB on the PR and 158.9 MiB on main, leaving about 33.1 MiB on main. Keep this tighter margin in view.

#### Everyday Chat Opening

ChatOpeningInstrumentedTest launched ChatActivity in a warm process with matched synthetic conversations, one extra final marker, a warm-up excluded and four rounds varying order. Each pair below is **preferences / database**, in milliseconds. Opening medians measure launch to the first draw with the last message visible. The visible, enabled, editable composer appeared on that same draw in every measured visit. Edit confirmation includes scheduling a programmatic insertion and undoing it after the timestamp. Keyboard startup, app cold start and network time are outside this measurement. The last three columns are single storage operations on main.

| Messages × Characters | PR Open | Main Open | Main Edit Confirmed | Read | Append | Edit History |
|---|---:|---:|---:|---:|---:|---:|
| 40x200 | 1103.5 / 1860.5 | 763 / 1609 | 1245.5 / 2200.5 | 1 / 322 | 532 / 336 | 41 / 332 |
| 400x200 | 1228 / 4045.5 | 636.5 / 2662 | 1220.5 / 3269 | 2 / 331 | 19 / 386 | 19 / 367 |
| 400x2000 | 1222 / 3828 | 811.5 / 2775.5 | 1372.5 / 3598 | 9 / 347 | 38 / 404 | 60 / 419 |
| 4000x200 | 1050 / 4368.5 | 763.5 / 2755.5 | 1261.5 / 3265.5 | 25 / 402 | 157 / 658 | 186 / 1447 |

Database opening was slower in all 16 matched pairs on each run. The seven database visits immediately following another database visit took 3,527–4,450 ms on main and 5,647–6,698 ms on the PR. The other nine took 1,248–1,797 ms and 1,777–2,196 ms respectively. This order effect skews individual medians. With the database already open, the 400 × 200 read took 8 ms on main versus 331 ms normally. Profile repeated opens and activity teardown before changing architecture. The experiment does not isolate a single cause.

**Conversation limits.** No defensible hard cutoff emerged. At roughly 800,000 text characters, 400 long and 4,000 short messages opened similarly, while the latter cost more to read and edit. Even 40 short messages showed a delay. The earlier 20,000-message staging test establishes no interactive speed guarantee. Measure longer real-world shapes on representative hardware before setting a policy. No limit introduced.

**Activation hold.** Keep Section 5 checks green on the candidate, review the opening regression, obtain owner confirmation of a successful new recovery backup on current phone data before installation, and require an explicit owner decision and separate reviewed activation PR. Confirm on device after installation. Original-file retirement requires separate work and a verified post-activation backup.

#### Chat Opening Follow-Up · December 29, 2026

**Performance gate missed.** [Targeted run 52504540797](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52504540797) tested 042e4d5 on the disposable emulator. [Candidate f51fc1c](https://github.com/SoulPhosphor/speak-gpt/commit/f51fc1ce9f78fab85a49b461c98e9df5c3da223a) carries the same changed Kotlin files on d1f9eb3 without workflow changes. The candidate remains unmerged and needs review and recovery validation. Earlier recovery results apply to #392 only.

Six warm visits per cell, alternating order, plus a final marker message. Times are medians in seconds to draw the latest message and an enabled editable composer together. Edit confirmation was programmatic. These timings exclude keyboard startup. Isolated reads were measured separately after the screen visits.

| Messages × Characters | Current Storage | Database Candidate | Isolated Read ms, Current / Database |
|---|---:|---:|---:|
| 40 × 200 | 0.765 | 0.532 | 1 / 1 |
| 400 × 200 | 0.794 | 0.8685 | 3 / 6 |
| 400 × 2,000 | 0.8515 | 0.8365 | 13 / 27 |
| 4,000 × 200 | 0.814 | 0.9445 | 37 / 54 |

The candidate reuses the keyed helper under the chat lock, disables pooled WAL reads for this installed helper and closes it for physical replacement. A single ordered cursor reads inline payloads and reconstructs split messages on demand. The test checked helper identity, journal mode and exact agreement with the streaming reader. [Diagnostic run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52478865897) observed zero new helper creations across 24 measured database visits. The final comparison removed profiling overhead. Helper counts do not directly measure native key operations.

The 400-short-message database visits ranged from 0.613 to 1.183 seconds. The original target was to beat current storage and stay below 0.640 seconds. The [current checklist](../project-plan.md#chat-storage-activation-checklist) supersedes that absolute gate. No activation recommendation. Profile shared screen preparation, layout and first draw on matched hardware before expanding scope. SQLCipher 4.17.0 and the existing password encoding remain unchanged. Changing key interpretation could make existing encrypted stores unreadable.

#### Matched Opening Investigation · December 29, 2026

**Activation stays off.** This investigation starts from eafa9cb and incorporates the Kotlin changes in f51fc1c. The existing perf/chats-db-open branch runs just ChatOpeningInstrumentedTest. Its workflow stays on that branch. The manual storage_readiness input on main adds the cycle and ceiling cases to the ordinary suites, so it is unsuitable for iteration.

##### Opening Path

| Stage | Work and dependency | What can affect the first interaction |
| --- | --- | --- |
| Saved chat selection | ChatDrawerController checks unfinished document edits, records drawer position and starts a new activity over the old one. The old activity retires during the drawer reveal. | Selection includes the reveal and old screen teardown. A direct launch bypasses both. |
| Main thread creation | ChatSessionRegistry reattaches a continuing session or creates a session. ResourceDiagnostics, window, theme and lifecycle run before worker dispatch. | Session ownership and current theme are needed. A continuing voice or reply session must retain its live state. |
| Startup worker | Portable restore and locked storage gates, settings, endpoint, bias, reply stamp, pending writes and history. Legacy decrypts an entire preference value and Gson parses the array. Database reads validate authority, file, key, readability and revision, then decode each ordered payload. | Gating prevents false empty chats. A changed reply stamp forces a fresh read. Database callbacks hold CHAT_LIST_LOCK, including decoding. A backup can block an open on that lock. |
| Worker after read | Date backfill if needed, pending first commit, reasoning repair, IDs, permanent numbers, username fill, interrupted regeneration, usage seed and document header. | Repairs can cause real saves. The normal numbered path still scans the list. LocalDocuments checks ownership across list metadata and independently opens editable_documents.db when an owner exists. Header lookup precedes display. |
| Main thread setup | Recheck reply, inflate activity and drawer, register controls and audio, reconcile unfinished rows and response groups, build model messages, collect attachment references, build selection maps, bind controls, initialize clients and model. | The main thread cannot accept input during this work. The legacy and database paths share it. Ordinary chats also built an invisible Playground fragment, its input/output state, worker threads and another client. |
| First layout and interaction | Position the transcript at the newest row or resolved search target before layout. RecyclerView inflates visible holders and binds variants, controls, Markdown, spans and portraits. Text measurement, layout, rendering and main queue work follow. | The [earlier study](2026-12-27-Chat-Screen-Performance.md) separates speech, dense markup, text layout and avatar fixes. A draw callback alone does not prove typing or physical display. |
| Concurrent work and close | Drawer list preparation, folder expansion, companion images, identity, search refresh on writes, index upkeep, recall warmup when enabled and image/PDF cleanup can overlap. On destroy, continuing sessions detach, others cancel work and release screen resources. | Database list reads compete for the same lock. Session teardown and queued work can affect the next visit. Neither automatic memory scans nor full summary generation are prerequisites for a normal saved chat. |

##### Storage Decisions

- Retain one installed helper under the existing lock. Recheck key availability and file identity on each outer operation. A nested operation borrows the active handle. Close and clear key bytes for replacement, recovery and failure. Keep stage and verification helpers scoped. Production authority and original files are unchanged.
- [Android guidance](https://developer.android.com/topic/performance/sqlite-performance-best-practices) favors narrow projections and WAL. [SQLite](https://sqlite.org/wal.html) documents its concurrent reader benefits and sidecar requirements. Ordinary chat access is already serialized. The [4.17.0 pool](https://github.com/sqlcipher/sqlcipher-android/blob/v4.17.0/sqlcipher/src/main/java/net/zetetic/database/sqlcipher/SQLiteConnectionPool.java) permits additional handles under WAL. The previous candidate forced rollback journaling for the installed helper. The final candidate keeps the original WAL configuration. The [driver's acquisition path](https://github.com/sqlcipher/sqlcipher-android/blob/v4.17.0/sqlcipher/src/main/java/net/zetetic/database/sqlcipher/SQLiteConnectionPool.java#L620-L639) explicitly favors the idle primary connection for initial reads. See the paired measurements below. Keep the existing close, checkpoint and sidecar checks before any file copy or swap. WAL permits concurrent readers but does not remove the application lock.
- [SQLCipher guidance](https://www.zetetic.net/sqlcipher/performance/) supports reuse. The [Android connection](https://github.com/sqlcipher/sqlcipher-android/blob/v4.17.0/sqlcipher/src/main/java/net/zetetic/database/sqlcipher/SQLiteConnection.java) keys each native connection and queries the schema. The random 32 bytes go through the passphrase API, distinct from [raw key syntax](https://www.zetetic.net/sqlcipher/sqlcipher-api/). Keep derivation, key interpretation and version unchanged. No controlled evidence establishes a dependency regression.
- Keep the unique chat and sequence index. Inline rows need one ordered cursor. Split payloads use indexed piece lookups and feed Gson directly through PieceReader. Metadata-only list calls can skip typed preferences, previews and history. The preview path still fetches first messages and error flags separately.
- A normal full save previously removed and reinserted every row, including all parts, advancing the revision for each insert. Compare a complete snapshot against stored positions, IDs, roles and decoded payloads in the existing transaction. Close the scan before modifying rows. Retain equal rows and use the existing streaming writer for changes. Explicit repair still replaces and verifies everything. The normal save advances the revision once through the metadata write, including for empty saves. Staging and repair retain their existing revision handling. Comparison, numbering and fingerprinting are still linear. Reordering or deleting near the beginning can change many positions.

##### Selective Loading Decision

The storage primitives already exist. Use readBefore(chat, null, count) and then the oldest loaded sequence as an exclusive boundary. The 32-row probe below tests the mechanism only. A display window needs a measured viewport buffer, an anchor for prepends, stable identities, and a store ID and revision fence across waits. A second window around findByMessageId or a validated legacy target can support jumps. Retry after a changed revision or replacement.

**Keep a page out of full-history APIs.** ChatSession.messages is a mutable, authoritative list today. Replacing it with the last page would let saveSettings delete earlier rows and attachment cleanup remove their files. Do not use a flag on that same list. Separate the display window type from a complete snapshot or a transaction-scoped ordered reader before changing behavior.

| Consumers | Required protection before a windowed screen |
| --- | --- |
| Send, history, context selection, memory scan and recall | Preserve canonical versus displayed variants, hidden slots, active memory references, attachments and original model input. Compare actual complete outbound requests against the full-history path. |
| Summary, outlines, compaction, usage | Preserve permanent numbers, coverage IDs, fold boundaries, usage seed and complete totals. Keep separate settings storage. |
| Edit, delete, regeneration, parallel groups, interrupted and background replies | Mutate by chat, identity and revision. Retain group ownership, immutable snapshots, retry state and pending writer precedence across navigation or process death. |
| Bookmarks, search, highlights, selection, speech and read-aloud | Resolve targets globally. Translate global positions to loaded rows and preserve scroll offsets, ranges and playback identity through prepends. |
| Documents, images and PDFs | Verify full reference closure including pending and historical group attachments before cleanup. Preserve editor ownership and exact include bytes. |
| Pending, missing, empty, duplicate and restored chats | Keep provisional order, publication journal, duplicate multiplicity, independent owners, IDs and read states. Never infer absence from a window. |
| Backup, readable export, indexing and restore | Keep ordered authoritative readers, capture tokens, receipts and rollback independent of the UI. Prove equality for edits outside the visible window and replacement during a read. |

This requires a separate screen and session change. Keep full histories through this investigation. Avoid a second cache or deferring an unbounded reload until Send.

##### Matched Measurement Protocol

Offline API 35 x86_64, 256 MiB ART heap, disposable instrumentation only. All numbers below are milliseconds unless stated otherwise. P means encrypted preferences. D means the database. Use adjacent P and D visits on the same runner with the order alternating. Medians are per column. Differences of medians can differ from medians of paired differences. Separate hosts are evidence of variability, never a paired effect. No failed visit is counted as a fast one.

- The four original histories use 200 or 2,000 characters per message plus one final marker. Stress uses 10,000 short messages. Mixed uses 400 rows plus the marker, formatting, a parallel response group, a real synthetic PNG and PDF, and a restored editable document. Assets and group are early in history. Jumping to the first row exercises their display. There is no provider call.
- Direct launch starts just before ActivityScenario.launch. Find the actual last holder and its text at draw. Require visible enabled input and a closed drawer. Post an InputConnection commit from that draw, check the resulting text, remove the character and record the next animation callback. This measures editor acceptance and another main-loop opportunity. It excludes software keyboard launch, display scan-out and hardware touch latency. An additional edit after ActivityScenario returns includes framework idle waits. Older draw-only benchmarks and these measures are not interchangeable.
- Probe the main queue every 20 ms with at most one outstanding callback. Record ART blocking GC deltas, process CPU over a subsequent 250 ms plus idle wait, and a jump to the oldest message on the first three passes. Visit memory is the sampled peak through close including transient garbage, the jump when applicable and both seeded stores. Native heap is separate. The sampler can miss short peaks. Neither peak measures retained size or device-wide free memory.
- Use the same seed for migration, document hydration and both storage paths. Exclude one small warmup per store. The first helper open after invalidation includes key retrieval, initialization and store identification. The instrumentation process already seeded the data. This cannot measure a killed process, launcher startup or first-ever Keystore access. Those need a separate process driver.
- Measure full reads, raw cursor traversal, two adjacent pages of 32, and synchronous offline whole-snapshot saves separately. Wait for search activity before each timed write. Verify persisted edits and undo changes. The closer to zero a page time, the greater the effect of millisecond clock resolution. Page times exclude UI and context construction.

##### First Instrumented Candidate

[Run 52520795665](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52520795665) passed. Six visits per cell. Values are P / D. Synchronous writes and isolated reads here are single observations. Keep them separate from the repeated series.

| History | Latest | Editor commit | Next callback | Peak ART MiB | Isolated read | Append | Last edit |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 40 short | 421.5 / 504.5 | 641 / 725 | 675 / 736.5 | 29.8 / 28.7 | 1 / 2 | 5 / 6 | 5 / 5 |
| 400 short | 482 / 517.5 | 650.5 / 937.5 | 659 / 941 | 32.8 / 31.4 | 2 / 4 | 19 / 16 | 32 / 24 |
| 400 long | 528 / 586 | 946.5 / 929 | 953 / 953 | 46.2 / 36.4 | 10 / 20 | 39 / 27 | 56 / 43 |
| 4,000 short | 642.5 / 700 | 824 / 917 | 830.5 / 927.5 | 51.9 / 45.9 | 21 / 33 | 143 / 127 | 168 / 153 |
| Mixed | 1124.5 / 882.5 | 1448.5 / 960.5 | 1454.5 / 972 | 37.9 / 38.9 | 3 / 5 | 28 / 26 | 23 / 29 |
| 10,000 short | 668.5 / 750 | 962.5 / 964 | 971 / 967.5 | 81.1 / 63.7 | 50 / 99 | 364 / 302 | 420 / 342 |

Migration took 5,237 and the first keyed connection took 344. EXPLAIN QUERY PLAN selected sqlite_autoindex_messages_1 for both chat_id equality and the older-page sequence bound. The ordered read needed no temporary sort. The earlier [candidate](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52504540797) took 552 / 615 for database append / edit at 4,000 rows versus 215 / 282 on preferences. The newer comparison avoided replacing every unchanged row. It still reads and decodes each old row, and may conservatively rewrite rows whose live value types differ from Gson's decoded values.

At 400 short, the database won 2 of 6 editor pairs. Median paired penalty 103. Worker history time under launch load was 20.5 / 19, dispatch to UI 74 / 181, activity inflation 63.5 / 71 and peak main queue lag 252 / 473. Median blocking GC was zero on both paths. Mixed document preparation alone took 641 / 627.5 versus 1 / 1 without a document. The original query regression is insufficient to explain these results.

##### Paired Controls and Repeated Writes

[Run 52522836432](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52522836432) compiled both APKs. ADB disconnected at emulator setup before instrumentation. Zero observations. [Run 52557704857](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52557704857) passed with split reading and single-revision normal saves. It still used rollback journaling on the installed chat helper. There were 12 pairs for 400 short and six elsewhere. The additional hidden Playground controls are separate. This run tested a primary transaction for the mixed document header on both paths. That experiment was discarded.

| History | Latest P / D | Editor P / D | Next callback P / D | Queue P / D | Peak ART MiB P / D | Headroom MiB P / D | Native MiB P / D |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 40x200 | 491.5 / 546 | 653.5 / 693.5 | 705 / 705 | 290.5 / 296.5 | 27.8 / 27.8 | 228.2 / 228.2 | 31.7 / 32.3 |
| 400x200 | 520.5 / 500.5 | 781 / 744.5 | 785.5 / 782.5 | 308.5 / 360 | 30.4 / 29.1 | 225.6 / 226.9 | 32.6 / 31.9 |
| 400x2000 | 515.5 / 497 | 735.5 / 690 | 782 / 695 | 313.5 / 215 | 45.3 / 35.1 | 210.7 / 220.9 | 33.3 / 32.3 |
| 4000x200 | 640 / 588.5 | 907.5 / 811 | 922.5 / 820.5 | 270 / 228 | 51.8 / 45.7 | 204.2 / 210.3 | 33.9 / 32.1 |
| mixed | 887 / 970.5 | 1100 / 1203.5 | 1108.5 / 1216.5 | 198.5 / 166 | 40.7 / 37.7 | 215.3 / 218.3 | 35.8 / 36 |
| 10000x200 | 812.5 / 809 | 929 / 876.5 | 933.5 / 879.5 | 204.5 / 143.5 | 79.8 / 68.6 | 176.2 / 187.4 | 34.8 / 35.2 |

| History | Read P / D | Append P / D | Last edit P / D | Middle edit P / D | Jump P / D | Subsequent CPU P / D |
| --- | --- | --- | --- | --- | --- | --- |
| 40x200 | 1 / 1 | 5 / 5.5 | 4.5 / 4.5 | 4 / 6 | 47 / 50 | 34 / 33.5 |
| 400x200 | 3 / 4 | 17 / 15.5 | 16 / 15.5 | 16.5 / 15.5 | 40 / 53 | 50 / 40.5 |
| 400x2000 | 10.5 / 20 | 37 / 33.5 | 34 / 32 | 35 / 27 | 44 / 38 | 44.5 / 41.5 |
| 4000x200 | 26.5 / 32.5 | 139 / 122 | 141.5 / 137.5 | 141 / 136 | 56 / 51 | 37 / 49.5 |
| mixed | 2.5 / 5 | 30 / 32 | 18.5 / 16 | 18 / 17.5 | 490 / 508 | 63 / 44.5 |
| 10000x200 | 53.5 / 93 | 357 / 310.5 | 331.5 / 333.5 | 327.5 / 336.5 | 59 / 49 | 36.5 / 50 |

- At 400 short, the database won 7 of 12 editor pairs with a median paired advantage of 24. Nearest-rank p90 for latest, editor and next callback was 715 / 659, 1032 / 1104 and 1067 / 1112. Twelve visits give a rough slow tail only. The four real drawer clicks per store from 40 to 400 short, through focus, prior-screen retirement, closed drawer, latest text and actual input, took 1340.5 / 1284.5. Two wins each.
- History under launch load took 15.5 / 17.5. Main dispatch lag was 67.5 / 76.5, activity inflation 52.5 / 57, drawer installation 12.5 / 18 and draw callback to input 258 / 237.5. All 24 blocking GC deltas were zero. The software renderer sometimes spent over 370 ms issuing frame commands. Measurements overlap and medians cannot be added. Idle input confirmation came at 1229 / 1179.5.
- Each operation had four samples per store. Raw database cursor traversal at 400 short, 400 long, 4,000 and 10,000 took 1, 2, 5.5 and 30. Differences from full reads include Gson, allocation and validation. Both 32-row page medians stayed at or below 1. The user still waits for full reconstruction. Migration took 4428. The first installed open took 341.
- Six same-run paired controls per store forced construction of the invisible Playground. The mode setup span fell from 9 / 14.5 to 0 / 0 without it. Editor medians in that subset moved from 783.5 / 1144 to 810.5 / 891. This proves removal of real work, without a consistent end-to-end gain across stores. Ordinary chats had no embedded fragment and an actual Playground still showed its editor.
- Four alternating WAL-on and WAL-off cold helper pairs on the same installed synthetic database took 320.5 and 319 respectively to open. The initial and next store-ID reads were 0 to 1 in both modes. There is no measured case for reducing concurrency. Keep WAL. Six paired document lookups using the primary transaction versus ordinary reads took 314 versus 315. Keep ordinary reads. Most of this isolated time is consistent with a fresh keyed open. During actual mixed startup, document preparation reached 607.5 / 578. A document helper retained past its current operation would need its own independent replacement, backup and recovery guarantees.
- The test verified equal pages and original message order, split and inline payloads, append, end and middle edits, reversal, persistent row identity for an untouched message, and unchanged PNG and PDF bytes. Removing or changing the synthetic chat key closed the retained database and refused the read. Restoring the key, dropping cached authority and reopening reproduced the complete result. This is logical reopen coverage, not process death.

##### Candidate With Original WAL Settings

[Run 52560928676](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52560928676) passed. [Candidate code](https://github.com/SoulPhosphor/speak-gpt/commit/6de1b53b953008eb623a87db6a717d9ddf08719d) and [diagnostic build](https://github.com/SoulPhosphor/speak-gpt/commit/2ddf79af9b0f61decbd54e2021d28aa9ec0b5c40) use the same installed helper, existing WAL settings, ordinary document reads and single chat-screen condition. Temporary frame observations, phase timestamps and alternate blank-frame trials stay off the candidate. The navigation unit test is on the candidate only. No changes to CI, activation, key interpretation or Beta configuration.

| History | Latest P / D | Editor P / D | Next callback P / D | Queue P / D | Peak ART MiB P / D | Headroom MiB P / D | Native MiB P / D |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 40x200 | 682.5 / 691.5 | 889 / 844 | 892.5 / 848.5 | 368.5 / 291.5 | 28.1 / 28.2 | 227.9 / 227.8 | 31.7 / 32.7 |
| 400x200 | 712.5 / 552 | 897.5 / 815 | 902.5 / 821 | 337.5 / 278 | 29.7 / 28.9 | 226.3 / 227.1 | 32.2 / 31.6 |
| 400x2000 | 571 / 632.5 | 841.5 / 780 | 843.5 / 786.5 | 272 / 218.5 | 42.6 / 37.8 | 213.4 / 218.2 | 32.7 / 32.7 |
| 4000x200 | 814.5 / 863 | 992 / 973.5 | 997.5 / 984 | 346.5 / 197.5 | 51.1 / 45.3 | 204.9 / 210.7 | 32 / 32.9 |
| mixed | 1202.5 / 1196.5 | 1338.5 / 1318.5 | 1344 / 1324 | 198 / 202 | 37.3 / 37.9 | 218.7 / 218.1 | 34.9 / 33.3 |
| 10000x200 | 885 / 864 | 991.5 / 910.5 | 993.5 / 923.5 | 224.5 / 187 | 79.9 / 65.5 | 176.1 / 190.5 | 33.7 / 32.1 |

| History | Read P / D | Append P / D | Last edit P / D | Middle edit P / D | Jump P / D | Subsequent CPU P / D |
| --- | --- | --- | --- | --- | --- | --- |
| 40x200 | 1 / 1 | 5.5 / 5 | 5 / 4.5 | 5 / 6 | 88 / 69 | 43 / 45.5 |
| 400x200 | 3 / 5.5 | 22 / 19 | 20.5 / 18.5 | 21.5 / 18 | 61 / 80 | 52 / 53 |
| 400x2000 | 12 / 28 | 54.5 / 41 | 50 / 37 | 50 / 39.5 | 67 / 49 | 68.5 / 68 |
| 4000x200 | 31.5 / 46 | 181 / 159.5 | 184 / 177 | 184 / 179.5 | 68 / 68 | 49.5 / 60 |
| mixed | 3 / 6 | 35 / 31 | 24 / 21 | 24.5 / 21.5 | 570 / 493 | 51.5 / 38.5 |
| 10000x200 | 61 / 124.5 | 456.5 / 430 | 451 / 455 | 461 / 461.5 | 78 / 67 | 54.5 / 46 |

**This run missed the original timing objective.** The 400-short medians favor the database by 82.5 for editor input, but it won only 7 of 12 pairs. The median paired improvement was 50.5. Only 1 of 12 database visits and 2 of 12 preference visits accepted input in under 640. Nearest-rank p90 for latest, editor and next callback was 949 / 769, 1363 / 1172 and 1393 / 1175. Six pairs in each other case are too few for a useful percentile. The four real drawer switches per store took 1570 / 1267 through confirmed input, database faster in three. A direct launch is optimistic for drawer users. No physical-device timing claim.

**Where time went at 400 short.** Start to activity entry took 134 / 69. Worker history took 16.5 / 19.5. Main-thread handoff after worker completion took 91 / 83 and activity inflation 126 / 83.5. Drawer installation took 15.5 / 15, message projection 2.5 / 1.5, selection 1 / 2 and provider initialization 2 / 2.5. Final setup marker to qualifying draw took 88.5 / 61, followed by 165.5 / 221.5 to input. All 24 blocking GC deltas were zero. Across the first six reported frames per visit, the medians of each visit's largest frame, layout, command issue and swap spans were 462.5 / 391.5, 125.5 / 108.5, 95 / 85.5 and 109 / 92.5. These spans can overlap each other and worker activity.

**Sanity check.** Subtracting each visit's entire measured history interval from its editor time leaves medians of 820.5 / 796. Even subtracting the entire startup worker interval leaves 771 / 733. This arithmetic illustrates scale, not a prediction of a different schedule. A faster query alone cannot explain the gap. A diagnostic listener skipped one entirely empty draw when possible, never a populated frame. Across 12 additional pairs, editor medians moved to 965 / 698, with paired changes versus normal of +20.5 / −123.5. The database still missed 640 and preferences regressed. Discard that change. Leave window timing and presentation intact.

**Scaling.** Initial migration 7585 and first installed opening 391 are distinct from warm reopening. Measured cursor traversal for the six cases in table order took 0, 1, 3, 7.5, 1 and 44. The corresponding full database reads were 1, 5.5, 28, 46, 6 and 124.5. These differences approximate reconstruction plus authority, key and revision checks. No per-row probes were inserted. During launch the history spans reached 138 / 296.5 for 400 long, 248 / 358 for 4,000 short and 362 / 432.5 at 10,000. The mixed document header reached 772 / 750. Adjacent 32-row page medians were at most 1. The screen still holds the full history. Jumps measure rendering already loaded messages, not incremental UI scrolling.

**Safety and remaining verification.** This run repeated the integrity, key-loss and reopen checks above with WAL enabled. An export started a competing synchronous edit of both ends after observing the first row. The export captured the complete old history in 151, the next read returned the complete new version and restoration matched the original. This exercises the export reader and serialization lock, not a complete recovery package. The previous D runs cover the original implementation. Before merging retained handles, rerun the storage cycle, interrupted restore, physical replacement, rollback, damaged and locked stores, process death, pending and duplicate chats, real backup and readable export, navigation and UI regressions on the candidate. Also require a reviewed green revision and postmerge Beta checks. The subsequent decision permits an optimization PR with activation off. Matched comparisons and phone verification supersede the absolute emulator gate.

##### Limits and Next Decision

- Recommend no new count or cumulative size limit. At similar character totals, 4,000 short messages cost more heap and save time than 400 long messages. At 10,000 short messages, peak ART fell by 14.4 MiB on the WAL run, but editing still took about 455 ms. Extra rows cost objects, numbering, search fingerprints and comparison work. Larger bodies and complex visible content add separate parsing, layout and rendering costs. Mixed fixtures show a header and rendering penalty without isolating each asset. These tests cannot establish a safe maximum for every device.
- Keep existing safeguards. Bound display work with a rolling window and use complete ordered readers for integrity-sensitive work. Page size alone cannot bound a large individual rendered reply, decoded image, outbound request or backup. Verify realistic combinations at low headroom before proposing any user-facing policy.
- The owner prefers continuous scrolling with the whole history available. Defer display paging and session changes unless representative use shows a serious constraint. The 10,000-row stress case is outside the current routine comparison. Independently measure a real phone's tap through focus and first input with synthetic data before considering changes to how the app creates and retires chat screens. Preserve active reply ownership, unfinished edits, search targets, keyboard state and presentation. Do not broaden the current screen edit into a rewrite.

##### 100-Message Comparison With Attachments and Editable Documents

[Targeted run 52572278108](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52572278108) passed on [9004ecf](https://github.com/SoulPhosphor/speak-gpt/commit/9004ecf9df56864a3965ef8905b8e236ffebb35a). The earlier [build attempt](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52570802330) stopped before tests because the synthetic PDF generator required explicit close. The benchmark branch alone carries this focused fixture. Both paths use the chat screen and navigation implementation on eafa9cb, with matching temporary timing probes. This isolates the storage choice without relying on the candidate's separate shared UI optimizations. All chats load in full and scroll continuously. The 10,000-message stress fixture was excluded.

The prior mixed fixture had a 1×1 PNG, a 45-byte PDF and a detached five-character draft. It exercised response-group retention, not everyday attachment volume. Here each step retains the previous categories. Each history has exactly 100 messages including the latest marker. All have Markdown and code. Files are ordinary user includes at positions 0, 34, 66 and 98.

- Four synthetic 1280×960 JPEGs total 3,812,403 bytes. Four generated 12-page PDFs total 14,874,765 bytes. The app stores those binaries separately.
- Four short reminder lines use IncludeForm.ARTIFACT. Four additional full DOCX includes contain 40,000 characters of extracted text each. Extraction occurs outside the opening path.
- Two available editable documents each have three versions of 60,000 characters. Their bodies and revisions live in editable_documents.db. Header preparation includes ownership lookup, store opening and a metadata query, without loading every version into the editor.
- Eight alternating pairs per case, 80 measured direct launches, four isolated reads per store per case. Times in milliseconds are medians, P / D. P uses current encrypted preferences. D uses the optimized encrypted database. No keyboard startup, sends, file preview, OCR, typing inside the document editor or real phone timing. No stable percentile claim from eight observations.

| Cumulative case | Latest P / D | Input P / D | Next callback P / D | Isolated read P / D | Header stage P / D | Peak ART MiB P / D |
| --- | --- | --- | --- | --- | --- | --- |
| Formatted text | 927 / 808 | 1084.5 / 1085.5 | 1087.5 / 1094.5 | 2 / 3 | 2 / 1 | 41.2 / 41.3 |
| Add images and PDFs | 860 / 814.5 | 1054.5 / 1097 | 1072.5 / 1119.5 | 2.5 / 4 | 2 / 2.5 | 42.5 / 41.5 |
| Add artifact reminders | 889 / 799.5 | 1112 / 974 | 1115.5 / 1038 | 2.5 / 5 | 6 / 2 | 41.7 / 41.8 |
| Add document text | 895 / 823 | 1227 / 1054.5 | 1245.5 / 1063 | 5 / 8 | 1.5 / 1 | 47 / 44.4 |
| Add editable drafts | 1420.5 / 1573 | 1603.5 / 1899.5 | 1610 / 1904 | 5 / 7 | 1015.5 / 1074 | 48 / 44.8 |

Database input was faster in 5, 5, 6, 5 and 3 of the eight pairs respectively. With editable documents it ranged from 1451 to 2208 versus 1127 to 2523 on preferences. The median difference between the two columns was 296 slower on D. That result matters for this workload, although this sample cannot assign the entire difference to the storage choice. The header stage is substantial on both. Photos, PDFs and short reminder lines alone did not produce a consistent large cost. Verify header initialization separately from history before considering changes to document lifetime or caching.

The test verified all five histories, six editable versions through complete archive comparison and all 32 file copies by digest. It measured two encrypted message paths, so it cannot give an exact plaintext speedup. Keep encryption and continuous scrolling. No production changes or activation.
