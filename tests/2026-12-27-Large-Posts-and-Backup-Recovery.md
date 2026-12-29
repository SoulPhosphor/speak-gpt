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

The 400-short-message database visits ranged from 0.613 to 1.183 seconds. The median must beat current storage and stay below 0.640 seconds. No activation recommendation. Profile shared screen preparation, layout and first draw on matched hardware before expanding scope. SQLCipher 4.17.0 and the existing password encoding remain unchanged. Changing key interpretation could make existing encrypted stores unreadable.
