# Chat Database Performance · December 29, 2026

## Starting Point

Continues [#400](https://github.com/SoulPhosphor/speak-gpt/pull/400) at b729d8d, including main eafa9cb. [#401](https://github.com/SoulPhosphor/speak-gpt/pull/401/files) adds one report, no code. Both were open. The diagnostic branch at 9004ecf has the same chat store, history and installed helper as b729d8d. Its main source differences are navigation and activity instrumentation. The f51fc1c candidate predates the full comparison and unchanged-row work. Keep complete histories, original files, continuous scrolling and encrypted preferences in production. No activation or release changes.

[Previous Android measurements](https://github.com/SoulPhosphor/speak-gpt/blob/a0ed415d8ed9372f0f20d7422272f3348d0871d4/tests/2026-12-29-Chat-Opening-and-Storage-Readiness.md) found 765 vs 839.5 ms to input for 400 short messages and 24 vs 34.5 ms isolated full reads for 4,000. Both paths used encryption. [Earlier traces](2026-12-27-Large-Posts-and-Backup-Recovery.md#matched-opening-investigation--december-29-2026) show large activity and frame costs and an expensive independent document header. The local worker lacks Android virtualization and its Gradle distribution download failed before compilation. Android evidence comes from GitHub runners.

## Published Evidence

* [Android Room benchmark, Nokia 6.1](https://github.com/sonique6784/SQLCipherPerformance). Across 10,000 operations plain vs encrypted totals were 443 vs 453 ms for inserts, 3,711 vs 3,836 for indexed lookups and 75,462 vs 450,329 without an index. These are different queries on another device. Check the actual query plan.
* [Android Room experiment and Zetetic response, June 2025](https://discuss.zetetic.net/t/spiking-sqlcipher-for-room-surprising-benchmark-results/6961). Three 250-operation runs even favored encrypted reads, 179.12 vs 245.58 ms. The vendor questioned sample size and configuration. Its 5–15% estimate concerns optimized commercial packages. Neither number is a target for this app.
* [Zetetic performance notes](https://www.zetetic.net/sqlcipher/performance/) and [Android 4.7 changes](https://www.zetetic.net/blog/2025/03/25/sqlcipher-4.7.0-release/). First keyed access can dominate. Driver cursor and connection pool behavior also changed across versions. This project uses sqlcipher-android 4.17.0. Compare the same library with and without a key, plus Android's actual SQLite.
* [Android SQLite guidance](https://developer.android.com/topic/performance/sqlite-performance-best-practices) covers indexes, transactions and WAL. Preserve durability settings and record effective settings. [Meta Messenger](https://engineering.fb.com/2020/03/02/data-infrastructure/messenger/) describes consolidating SQLite work on iOS. [Slack](https://slack.engineering/client-tracing-understanding-mobile-and-desktop-application-performance-at-scale/) traces channel switches on mobile through smaller operations. Neither supplies a comparable Android full-history input target.

## Android Engine Experiment

[ChatEngineComparison](../app/src/androidTest/java/org/teslasoft/assistant/preferences/chatstore/ChatEngineComparison.kt) uses disposable random names and deterministic Unicode rows. The SQL stores share ChatStore's DDL and the same statements. Plain means the unkeyed SQLCipher library, Android means the framework SQLite driver. Check file headers, WAL, foreign keys and identical ordered results. Preferences use SecurePrefs with the equivalent JSON array. Each run includes a warmup (-1), then eight rotations per case. Labels specify message count and filler length. Compare within rounds. No owner data.

Each engine status line gives fixture, round, engine, operation, wall and calling-thread CPU microseconds, ART bytes allocated and net native heap bytes. Memory counters cover the process and can include GC or unrelated work. Open includes first schema access on an existing file. Preferences evict the app handle but the OS may cache XML. First and warm include all message decoding. Raw collects JSON strings. Append and middle edit use prepared payloads and synchronous writes to measure the storage floor. They omit app reconciliation, journal, numbering, search and backup. Common encoding and projection run separately. A helper reopen in a running process differs from app launch. Report screen measurements separately.

## Source Audit and Candidate Experiments

* **Reads and locks.** The installed helper remains under CHAT_LIST_LOCK, with file identity, key, recovery and revision checks. Read only readable status, revision and saved state for ordinary opens and exports. Pull the full row for original-file recovery. Compare complete JSON decoding with a cached Gson map adapter on the same rows before deciding whether to change decoding. Keep split-message reconstruction.
* **Saves.** The previous insert wrote an empty parent and then updated every inline payload. Insert inline data once, and create split parents before their first part. Do the negative position check in the ordered comparison and skip deletes for absent positions. Preserve full-map comparison, ordering, revision, pending state and repair verification. Search previously parsed and rendered UUIDs twice, obtained a new digest per row and built Projected objects for a joined string. Count IDs including excluded rows, validate canonical IDs once, reuse one digest per operation and write the identical separator format directly. Compare against a fixture-specific control and verify exact output.
* **Exports.** One query returned metadata followed by one lookup per inline message while a writer could be waiting. Compare a single ordered query with a lookup control on 4,001 rows. Check all results against the original maps and measure a writer waiting behind an export. Preserve streaming of split attachments and the revision check.
* **Document header.** The separate documents database was opened and closed for every header. On the inactive database path only, retain one synchronized helper. Check identity and key, hydrate staged records, query current summaries and recheck owner. Keep the existing editor, deletion and backup handles independent. Compare retained and newly keyed opens on the same 100-message chat with four images, four PDFs, four artifacts, four extracted texts and two editable documents with three versions each. Verify key removal and recovery, original snapshots, header visibility and asset hashes.
* **Main thread.** Reconcile image and PDF references in one pass. An unknown response group still blocks both sweeps. Avoid an extra attachment pass when no pending draft exists. Test detached layout inflation on the main thread while the worker reads complete history. Keep the previous attach point, reply check and configuration fallback. Alternate serial and overlapping setup in the same app. Record the first six reported frames, activity-created to verified input main CPU, draw, input and next callback. No production telemetry.
* **Verification.** Android Checks #4225 runs the initial engine comparison as an ordinary instrumented check. Move the expensive comparison into the existing manual readiness class for subsequent revisions. Local shell syntax and the two CI classification tests passed. Manual check selection uses the repository's existing controls. No workflow edit is required.

## Initial Comparison

[Storage job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52635549088/job/162886799510) passed at 3dc53ce. This baseline used a random UUID string for the encrypted fixture. The follow-up uses the same 32-byte key generation as the app. It also measures the revised projection and adapter controls. Results below predate the new optimizations.

Opening and keying an existing SQLCipher file cost an extra 311 to 319 ms by paired median over the same unkeyed driver. All 32 measured comparisons were slower. Most of that time was CPU work. Reuse the verified connection. At 400 short messages, a full warm read took 2.550 ms encrypted and 2.588 ms unkeyed. At 10,000 it took 87.566 and 57.018 ms respectively. The largest case also had a raw read penalty in every round. The common 2,000 KiB cache setting and larger data size suggest checking page traffic. These measurements alone cannot assign a cause. Fingerprinting 10,000 messages took 190.210 ms and accounted for about 47 MiB of ART allocations. Neither engine timings nor the fingerprint total measure when a user can type.

For the next matched visits, the chat helper stays warm and both paths start without a retained document connection. A separate experiment primes both document paths identically and closes just the control before timing. This avoids crediting the candidate for moving the initial header open outside its measured interval.

### Android Checks #4225

[Engine samples](2026-12-29-Engine-Samples-4225.csv) include the excluded warmups. Retained 832 operation measurements. Medians in ms.

* `android 3.44.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`
* `plain 3.53.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`
* `cipher 3.53.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`

| Rows × Filler | Engine | Open | First Read | Raw | Warm Read | Append | Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | prefs | 7.192 | 2.418 | 0.931 | 3.005 | 6.128 | 3.04 |
| 400x200 | android | 1.232 | 3.15 | 0.891 | 3.108 | 1.226 | 0.173 |
| 400x200 | plain | 0.806 | 2.629 | 0.661 | 2.588 | 0.889 | 0.148 |
| 400x200 | cipher | 319.819 | 3.866 | 0.708 | 2.55 | 1.144 | 0.196 |
| 400x2000 | prefs | 6.295 | 11.973 | 4.275 | 9.847 | 13.108 | 13.537 |
| 400x2000 | android | 1.051 | 8.349 | 1.845 | 7.943 | 0.994 | 0.17 |
| 400x2000 | plain | 0.819 | 7.984 | 1.737 | 7.584 | 0.947 | 0.267 |
| 400x2000 | cipher | 314.743 | 19.949 | 1.97 | 7.5 | 1.254 | 0.392 |
| 4000x200 | prefs | 6.545 | 21.343 | 5.915 | 20.213 | 17.268 | 17.593 |
| 4000x200 | android | 1.06 | 21.049 | 4.851 | 20.045 | 0.932 | 0.229 |
| 4000x200 | plain | 0.837 | 22.94 | 3.93 | 19.288 | 0.937 | 0.246 |
| 4000x200 | cipher | 312.281 | 35.489 | 4.024 | 19.733 | 1.16 | 0.291 |
| 10000x200 | prefs | 6.676 | 47.388 | 13.77 | 46.632 | 45.583 | 45.039 |
| 10000x200 | android | 1.212 | 58.335 | 12.236 | 57.24 | 1.059 | 0.258 |
| 10000x200 | plain | 0.912 | 58.022 | 12.861 | 57.018 | 1.136 | 0.28 |
| 10000x200 | cipher | 313.683 | 86.745 | 41.513 | 87.566 | 1.433 | 0.43 |

Paired cipher minus unkeyed, ms. Counts in parentheses show how often the keyed library was slower. The control holds the SQL driver constant.

| Case | Open | First Read | Raw | Warm Read | Append | Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | 318.942 (8/8) | 1.256 (8/8) | 0.067 (8/8) | -0.068 (4/8) | 0.233 (7/8) | 0.037 (7/8) |
| 400x2000 | 313.944 (8/8) | 12.149 (8/8) | 0.033 (4/8) | -0.068 (3/8) | 0.287 (5/8) | 0.083 (7/8) |
| 4000x200 | 311.316 (8/8) | 12.111 (8/8) | 0.077 (6/8) | 0.388 (5/8) | 0.206 (8/8) | 0.032 (8/8) |
| 10000x200 | 312.713 (8/8) | 28.915 (8/8) | 28.336 (8/8) | 30.385 (8/8) | 0.296 (7/8) | 0.15 (8/8) |

Calling thread CPU in ms. Allocation and net native changes in KiB. Negative changes indicate memory released during the operation.

| Case | Engine | Open CPU | First CPU | Raw CPU | Warm CPU | Append CPU | Edit CPU | Native Open Δ | ART Warm | Native Warm Δ | ART Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | prefs | 4.647 | 2.391 | 0.933 | 2.654 | 3.138 | 2.524 | 9.625 | 2112 | 5.516 | 1516.031 |
| 400x200 | android | 1.116 | 3.031 | 0.81 | 3.11 | 0.402 | 0.175 | 209.75 | 1712 | 0.258 | 0 |
| 400x200 | plain | 0.808 | 2.518 | 0.661 | 2.555 | 0.376 | 0.149 | 101.391 | 1696 | 0 | 0 |
| 400x200 | cipher | 314.769 | 3.739 | 0.691 | 2.489 | 0.609 | 0.198 | 101.391 | 1728 | 0.078 | 0 |
| 400x2000 | prefs | 4.13 | 10.303 | 4.239 | 9.363 | 11.753 | 12.027 | 9.656 | 16912 | 6.117 | 15758.031 |
| 400x2000 | android | 1.052 | 8.298 | 1.847 | 7.917 | 0.442 | 0.171 | 209.75 | 10392 | 0.461 | 0 |
| 400x2000 | plain | 0.794 | 7.953 | 1.679 | 7.563 | 0.431 | 0.269 | 101.391 | 10392 | 0 | 0 |
| 400x2000 | cipher | 314.149 | 19.821 | 1.917 | 7.502 | 0.754 | 0.395 | 101.391 | 10392 | 0 | 0 |
| 4000x200 | prefs | 4.261 | 19.419 | 5.86 | 18.37 | 16.548 | 16.947 | 9.625 | 20788 | -4.898 | 32284.031 |
| 4000x200 | android | 1.062 | 20.838 | 4.793 | 19.931 | 0.42 | 0.231 | 209.75 | 17128 | 4.016 | 0 |
| 4000x200 | plain | 0.839 | 21.41 | 3.921 | 19.066 | 0.454 | 0.248 | 101.391 | 17128 | 1.398 | 0 |
| 4000x200 | cipher | 311.258 | 33.096 | 3.994 | 19.64 | 0.677 | 0.293 | 101.391 | 17128 | 0 | 0 |
| 10000x200 | prefs | 4.378 | 44.867 | 13.764 | 44.261 | 41.346 | 42.769 | 9.656 | 48868 | 0.188 | 34752.031 |
| 10000x200 | android | 1.216 | 54.595 | 12.111 | 54.808 | 0.492 | 0.261 | 209.75 | 42920 | 0 | 0 |
| 10000x200 | plain | 0.914 | 54.573 | 12.813 | 54.392 | 0.512 | 0.283 | 101.391 | 42944 | -0.023 | 0 |
| 10000x200 | cipher | 312.864 | 84.534 | 41.409 | 84.998 | 0.821 | 0.433 | 101.344 | 42952 | -0.047 | 0 |

Common work before the candidate changes, in ms and KiB.

| Case | Array Encode | Fingerprint | Fingerprint ART |
| --- | ---: | ---: | ---: |
| 400x200 | 6.363 | 10.793 | 1892.0 |
| 400x2000 | 12.445 | 11.431 | 6276.0 |
| 4000x200 | 39.633 | 75.640 | 19452.0 |
| 10000x200 | 96.937 | 190.210 | 47938.0 |
