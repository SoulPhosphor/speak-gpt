# Encryption Concerns · December 30, 2026

**Recommendation.** Continue evaluating the chat database with encryption enabled and activation on hold. Start the app memory review now. The strongest measured cost of encryption is opening a fresh connection. A large, persistent RAM penalty has yet to be demonstrated. The two storage findings below deserve targeted tests before activation even if encryption changes.

Reviewed [main at f162d09](https://github.com/SoulPhosphor/speak-gpt/commit/f162d092c3f97a9bd5ea5d34894754f98f1cd43c) after [PR #400](https://github.com/SoulPhosphor/speak-gpt/pull/400). This report combines source inspection with a new analysis of existing synthetic emulator records. No new device tests were run. [Startup migration remains disabled](../app/src/main/java/org/teslasoft/assistant/app/ChatMigrationStartup.kt#L21). Encrypted preferences still hold live chats. See the [activation checklist](../project-plan.md#chat-storage-activation-checklist) and the separate [key loss and recovery audit](2026-12-30-Data-Loss-and-Recovery.md). Suggested checks below are proposals.

## Two Findings Before Activation

### Missing Storage Selection Could Expose Older Chats

[ChatStorageAuthority](../app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatStorageAuthority.kt#L49) treats an unknown value as unreadable but a missing value as original storage. That default is expected on a fresh installation. After a completed migration, losing just this preference could select older histories even with a healthy database and a working key. [Startup recovery](../app/src/main/java/org/teslasoft/assistant/preferences/backup/DirectDatabaseRestoreCoordinator.kt#L131) can skip chats when there is no pending journal and the selection is legacy. [Migration](../app/src/main/java/org/teslasoft/assistant/preferences/backup/ChatMigration.kt#L80) refuses to overwrite an existing database. The remaining concern is showing stale data and accepting new writes into the wrong store.

**Proposed test.** Complete migration, clear the finished journal through normal completion, add a distinctive new message, remove just the selection in a disposable fixture and restart the process. Check what the drawer, search, send and export use. Verify that conflicting evidence blocks writes until resolved, preserves both copies and never silently treats old data as current. Include a fresh install and an interrupted migration as controls. This scenario has not been reproduced end to end.

### Integrity Checks Need to Distinguish Unavailable From Damaged

The [manual check](../app/src/main/java/org/teslasoft/assistant/ui/activities/MemoryBackupRestoreActivity.kt#L2248) calls [checkAll](../app/src/main/java/org/teslasoft/assistant/preferences/backup/DatabaseHealthChecker.kt#L48) for memory, lorebook and user images, then checks the conversation index separately. The chat database has a dedicated check that is deliberately outside this list while inactive.

The dedicated check already reports an unavailable initial key separately. Once past that check, [healthy](../app/src/main/java/org/teslasoft/assistant/preferences/backup/ChatDatabasePublication.kt#L13) returns false for both a failed integrity check and an exception while reopening. The caller maps false to damaged. The manual screen marks damaged stores as degraded. Simply adding chats to the list could therefore escalate a temporary access failure into a repair warning.

**Proposed test.** Compare a successful check, unavailable key, transient open failure after the first key lookup, incompatible file format and confirmed corruption. Verify the displayed result and repair eligibility for each. Include the active chat database in the manual check when appropriate. Preserve the file on inconclusive results.

## Encryption Costs and Future Features

| Concern | Evidence and Remaining Risk |
| --- | --- |
| Fresh connections | In [32 paired engine comparisons](2026-12-30-Chat-Opening-and-Input.md#same-driver-engine-controls), encrypted initial access was slower every time. Fixture medians added 305 to 317 ms. In the latest cold 4,000 message screen comparison, first input took an extra 270 ms by paired median. Cold here means a fresh database connection in a running process. |
| Repeated reads and large chats | Warm engine reads differed little at 400 and 4,000 short messages. At 10,000 the encrypted read cost about 33 ms more. The separate screen history measurement added 139 ms at 10,000 in Run 8. These measure different intervals. Rendering and keyboard delays also contribute. |
| Concurrent work and battery | [ChatSources](../app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatSources.kt) reuses a checked connection and serializes installed store access. A long scan can delay a save. Measure typing and sending during indexing, summaries, document retrieval and backup. Keep expensive processing outside the shared lock with revision checks before applying results. Extra CPU work is measured. Battery impact remains unmeasured. |
| Library and credential upgrades | [Dependencies](../app/build.gradle) include SQLCipher Android 4.17.0 and AndroidX Security Crypto 1.1.0. Google deprecated the latter APIs. Existing data may need compatibility handling even with valid keys. The [arm64 upgrade workflow](../.github/workflows/sqlcipher-arm64-upgrade.yml) provides a precedent. Include a populated authoritative chat database, settings and linked records in future upgrade checks. Verify opening, editing, reopening and recovery across releases. |
| Search, summaries and extensions | [Encrypted full text search](../app/src/main/java/org/teslasoft/assistant/preferences/chatsearch/ChatSearchStore.kt) already works through FTS5. Notes, bookmarks, branching and summaries can use normal queries. Check vector extensions and external tools for driver compatibility. Audit derived indexes, temporary files and caches for readable copies of private text. Sync and desktop clients need explicit transfer and credential designs. |
| Damage and repair | A shared database can make damage to a critical structure affect multiple conversations. Consolidation creates this exposure independently of encryption. SQLCipher checks individual pages for damage. Measure how many unaffected chats and attachments remain recoverable after targeted damage to data, index and metadata pages on disposable copies. |
| Future removal of encryption | Ordered message rows, indexes, transactions, preservation of unchanged messages, scrolling and protected portable backups can survive a change of storage encryption. Conversion, verification, rollback and key handling still need engineering. Removing SQLCipher protection from chats would expose copied chat database files and leave other encrypted stores dependent on their own credentials. |

## How Much RAM Did Encryption Add?

[Run 8](2026-12-30-Screen-Pairs-Run-8.txt) compared the same SQLCipher driver with and without encryption, plus the current encrypted preferences where available. Each message had 200 characters. Values are medians in MiB. **Managed growth** is the sampled high point of Android's managed heap minus its starting occupancy for each visit. **Native peak** covers the process's sampled native allocations, including other app work. The two peaks may occur at different times.

| Visit | Rounds | Managed Growth, Current | Managed Growth, Unkeyed DB | Managed Growth, Encrypted DB | Native Peak, Current | Native Peak, Unkeyed DB | Native Peak, Encrypted DB |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Warm 400 | 6 | 7.89 | 7.30 | 7.22 | 35.55 | 35.73 | 35.82 |
| Warm 4,000 | 12 | 27.00 | 21.31 | 21.31 | 34.79 | 37.64 | 37.55 |
| Warm 10,000 | 6 | 53.86 | 37.86 | 42.86 | 32.64 | 36.79 | 36.99 |
| Cold 4,000 | 6 | — | 21.41 | 21.39 | — | 37.64 | 37.68 |

**What repeated.** The database used less managed growth than preferences at 4,000 and 10,000, with higher native peaks for both database variants. Comparing encrypted with unkeyed within each round, warm 4,000 managed growth differed by −0.04 MiB in Run 8 and −0.01 MiB in [Run 5](2026-12-30-Screen-Pairs-Run-5.txt). Across the four cases in both runs, paired median native peak differences stayed within 0.32 MiB of zero. This describes the observed medians, not a ceiling.

**What varied.** At 10,000 messages the paired median difference in managed growth was +2.89 MiB in Run 8 and −0.23 MiB in Run 5. The difference between column medians can differ from the median of matched differences. Raw peaks can also mislead. In Run 8 cold visits, the encrypted managed peak was 4.05 MiB higher by paired median, but starting occupancy was already 4.03 MiB higher. Warm preparation opens the connection before measurement, so this analysis cannot price an idle retained connection.

**How to reproduce.** Use the [screen methodology](2026-12-30-Chat-Opening-and-Input.md#what-the-screen-test-measures) and [sampler](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L61). Select warm and cold `visit_` records, exclude round −1, compute `(peak - start) / 1048576` and `native / 1048576`, then group by run, temperature, size and engine. For paired differences subtract plain from cipher within the same round before taking the median. The 20 ms samples can miss brief spikes. The separate `stats_` bytes count cumulative allocations through first input. Neither measure establishes total resident RAM, long term retention or a per-database charge.

## Where to Spend the Memory Review

1. **Start with shared behavior now.** Repeat opening and closing chats, switching conversations, streaming long replies, attaching images and PDFs, recording voice and returning from the background. Compare settled memory after each cycle. Trace retained screens, buffers, decoded images, duplicate histories and caches before changing code.
2. **Keep the storage comparison small and repeatable.** Record the same workloads with current storage and disposable database fixtures. Use fresh processes to compare idle, first open, repeated visits and after closing. Record total proportional set size (PSS), managed and native heaps, graphics and retained objects. Include simultaneous chat, document and search activity.
3. **Recheck the changed paths before activation.** Repeat on physical hardware with large mixed histories, concurrent saves, migration and restart. Separate one-time conversion peaks from everyday usage. Defer extensive tuning of the outgoing preference reader unless a current failure warrants it.

## Technical References

1. Android Developers. [Security Crypto Release Notes](https://developer.android.com/jetpack/androidx/releases/security#security-crypto).
2. Zetetic. [SQLCipher Design](https://www.zetetic.net/sqlcipher/design/) and [SQLCipher Compatibility Settings](https://www.zetetic.net/sqlcipher/sqlcipher-api/#cipher_compatibility).
3. Android Developers. [Inspecting Memory With dumpsys](https://developer.android.com/tools/dumpsys#meminfo).
