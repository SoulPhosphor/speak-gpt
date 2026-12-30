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

## Matched Results and Verification

[Automatic checks #4226](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52638189027) and [manual readiness #4227](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52641023961) passed at 9637242. The manual [storage job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52641023961/job/162904466710) includes 1,080 engine samples, 1,012 further status records and 12 engine configuration lines. The full history was loaded for every visit. Emulator results vary considerably. Keep activation on hold.

* **Opening.** Across 12 matched pairs of 400 short messages plus a final visible message, the candidate took 660.5 ms versus 823.5 ms to verified input. It won nine pairs and missed the advisory 640 ms target. For 4,000 plus the final message it took 1,124.5 ms versus 815.5 ms, losing four of six pairs. The 40-message case also had a slower median. The 10,000-message result was close. Four drawer switches to the 400 case took 1,273 ms versus 1,417.5 ms by median.
* **Where the delay appears.** At 4,000, median isolated read time increased 13.5 ms. The median interval from visible text to committed input increased 283.5 ms. The largest early frame per visit had a median duration of 602 ms versus 326 ms. These independent medians do not add up to a timing trace. Investigate rendering and input scheduling before attributing the screen delay to SQLCipher. Overlapping layout work saved a paired median of 70.5 ms at 400 and cost 19 ms at 4,000. The latter was split evenly.
* **Documents.** Reusing the verified connection reduced the median isolated header read from 743.5 to 9.5 ms. The same 100-message chat reached input in 594 versus 793 ms with and without reuse. Six of eight input pairs improved. The first open still pays initialization costs.
* **Saves.** At 10,000, computing the search fingerprint took 63.18 ms versus 202.424 ms for the previous fixture control. The entire last-message edit still took 200.5 ms versus 201 ms on preferences. These controls measure different work. Do not translate component savings into a whole-save speedup.
* **Exports.** Across six alternating pairs, collecting 4,001 inline payloads took 10 ms with one ordered query versus 39.5 ms with repeated lookups. Median CPU times were 9.272 and 36.797 ms. These are collection costs, excluding archive creation. The separate concurrent save experiment is excluded below.
* **Recovery.** The 77,453,590-byte migration fixture took 28,708 ms with 40,365,600 sampled Java bytes. Legacy recovery peaked at 113,757,792 of 201,326,592 bytes. The 256 MiB storage cycle decoded exactly 71,906,842 bytes on each path. Backup took 38,510 ms on preferences and 29,947 ms on the database. Recovery to a clean database took 60,209 ms. The raw records also contain interrupted capture, historical packages and replacement of existing preferences.
* **Review correction.** [The review of 9637242](https://github.com/SoulPhosphor/speak-gpt/pull/400#discussion_r5092485063) found that a separate lock probe serialized the writer before the actual save. Discard both exportWait and exportWithWriter measurements from #4227 as evidence of save contention. The raw lines remain for provenance. The corrected test starts the real synchronous save inside the first export callback, observes it blocked inside the save path and checks both versions and restoration. The new saveUs includes the complete save. observedOverlapUs measures only the observed blocked interval through the end of the history visit. Regular storage checks now exercise the same assertion on 41 and 4,001 synthetic messages.

### Android Checks #4227

[Engine samples](2026-12-29-Engine-Samples-4227.csv) include the excluded warmups. Retained 960 operation measurements. Medians in ms.

* `android 3.44.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`
* `plain 3.53.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`
* `cipher 3.53.3 journal_mode=wal synchronous=1 page_size=4096 foreign_keys=1 cache_size=-2000 SEARCH messages USING INDEX sqlite_autoindex_messages_1 (chat_id=?)`

| Rows × Filler | Engine | Open | First Read | Raw | Warm Read | Append | Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | prefs | 7.125 | 2.207 | 0.751 | 1.988 | 3.066 | 2.92 |
| 400x200 | android | 1.105 | 2.76 | 0.879 | 3.093 | 0.764 | 0.091 |
| 400x200 | plain | 0.67 | 2.317 | 0.495 | 2.136 | 0.718 | 0.097 |
| 400x200 | cipher | 323.911 | 3.78 | 0.528 | 2.218 | 1.002 | 0.16 |
| 400x2000 | prefs | 6.107 | 9.835 | 6.229 | 9.759 | 15.588 | 12.66 |
| 400x2000 | android | 1.224 | 9.456 | 2.21 | 7.944 | 1.381 | 0.212 |
| 400x2000 | plain | 0.78 | 8.405 | 3.215 | 7.735 | 1.025 | 0.228 |
| 400x2000 | cipher | 325.514 | 19.689 | 1.664 | 8.213 | 4.144 | 0.243 |
| 4000x200 | prefs | 6.57 | 25.051 | 6.344 | 24.58 | 18.498 | 22.651 |
| 4000x200 | android | 1.259 | 22.016 | 4.873 | 25.315 | 1.012 | 0.303 |
| 4000x200 | plain | 0.832 | 22.908 | 4.186 | 29.279 | 1.06 | 0.317 |
| 4000x200 | cipher | 323.894 | 34.576 | 4.248 | 21.794 | 1.384 | 0.447 |
| 10000x200 | prefs | 5.595 | 53.725 | 13.954 | 54.77 | 47.281 | 46.763 |
| 10000x200 | android | 1.156 | 64.532 | 12.342 | 64.39 | 1.005 | 0.248 |
| 10000x200 | plain | 0.774 | 66.273 | 12.944 | 64.765 | 1.042 | 0.265 |
| 10000x200 | cipher | 323.245 | 96.846 | 43.209 | 96.03 | 1.35 | 0.399 |

Paired cipher minus unkeyed, ms. Counts in parentheses show how often the keyed library was slower. The control holds the SQL driver constant.

| Case | Open | First Read | Raw | Warm Read | Append | Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | 323.23 (8/8) | 1.484 (8/8) | 0.026 (5/8) | 0.045 (5/8) | 0.389 (6/8) | 0.048 (5/8) |
| 400x2000 | 324.734 (8/8) | 11.284 (8/8) | -1.466 (2/8) | 0.352 (6/8) | 3.072 (8/8) | -0.009 (4/8) |
| 4000x200 | 323.012 (8/8) | 11.853 (8/8) | -0.037 (4/8) | -5.222 (3/8) | 0.283 (5/8) | 0.159 (5/8) |
| 10000x200 | 322.464 (8/8) | 30.886 (8/8) | 30.273 (8/8) | 30.975 (8/8) | 0.285 (8/8) | 0.144 (8/8) |

Calling thread CPU in ms. Allocation and net native changes in KiB. Negative changes indicate memory released during the operation.

| Case | Engine | Open CPU | First CPU | Raw CPU | Warm CPU | Append CPU | Edit CPU | Native Open Δ | ART Warm | Native Warm Δ | ART Edit |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | prefs | 4.166 | 2.18 | 0.745 | 1.986 | 2.415 | 2.198 | 9.469 | 2112 | 5 | 1516.031 |
| 400x200 | android | 1.107 | 2.674 | 0.777 | 2.569 | 0.307 | 0.092 | 209.75 | 1696 | 0 | 0 |
| 400x200 | plain | 0.671 | 2.242 | 0.496 | 2.111 | 0.238 | 0.098 | 101.391 | 1712 | 0 | 0 |
| 400x200 | cipher | 322.638 | 3.641 | 0.53 | 2.178 | 0.516 | 0.162 | 101.391 | 1696 | 0 | 0 |
| 400x2000 | prefs | 3.873 | 9.777 | 4.774 | 9.676 | 12.46 | 11.709 | 9.625 | 16916 | 5 | 9504.031 |
| 400x2000 | android | 1.195 | 9.342 | 2.194 | 7.904 | 0.557 | 0.214 | 209.75 | 10392 | 1.945 | 0 |
| 400x2000 | plain | 0.772 | 8.352 | 2.469 | 7.725 | 0.428 | 0.23 | 101.391 | 10408 | 0 | 0 |
| 400x2000 | cipher | 323.516 | 19.578 | 1.666 | 8.163 | 1.43 | 0.244 | 97.352 | 10392 | 4.047 | 0 |
| 4000x200 | prefs | 4.078 | 20.723 | 6.29 | 19.63 | 17.835 | 18.093 | 9.656 | 0 | 4.211 | 13964.031 |
| 4000x200 | android | 1.262 | 21.819 | 4.813 | 23.058 | 0.462 | 0.307 | 209.75 | 17104 | 1.141 | 0 |
| 4000x200 | plain | 0.831 | 22.666 | 4.185 | 23.438 | 0.478 | 0.293 | 101.391 | 8560 | 1.086 | 0 |
| 4000x200 | cipher | 322.25 | 34.314 | 4.237 | 21.76 | 0.702 | 0.451 | 101.391 | 17128 | 0 | 0 |
| 10000x200 | prefs | 3.397 | 47.264 | 13.891 | 47.958 | 43.118 | 43.312 | 9.656 | 48940 | -6.797 | 34752.031 |
| 10000x200 | android | 1.155 | 57.787 | 12.183 | 57.423 | 0.473 | 0.25 | 209.75 | 432 | 3.797 | 0 |
| 10000x200 | plain | 0.776 | 59.612 | 12.896 | 58.445 | 0.485 | 0.267 | 101.391 | 0 | 3.797 | 0 |
| 10000x200 | cipher | 322.908 | 89.48 | 43.024 | 88.809 | 0.779 | 0.402 | 101.391 | 0 | 3.773 | 0 |

Common work in ms and KiB. The previous projection control reproduces the two UUID checks, intermediate list and digest creation on the known-valid fixture. It omits unrelated filtering. The adapter control uses the same Gson map parser and explicitly checks the end of each row.

| Case | Array Encode | Fingerprint | Previous Control | Fingerprint ART | Previous ART | Cipher Warm | Cached Adapter |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 400x200 | 3.922 | 2.447 | 8.514 | 872 | 1864 | 2.218 | 2.03 |
| 400x2000 | 11.78 | 5.691 | 12.293 | 5324 | 6294 | 8.213 | 7.53 |
| 4000x200 | 38.477 | 27.901 | 79.338 | 9188 | 19416 | 21.794 | 20.739 |
| 10000x200 | 104.721 | 63.18 | 202.424 | 22100 | 47824 | 96.03 | 90.38 |

### Screen and Storage Details

P means encrypted preferences and D means the candidate database. Values are medians in milliseconds unless labeled otherwise. D minus P uses the within-pair difference. Input means a character committed through the editor and checked in the field. The frame table uses each visit’s largest reported duration for each measure among the first six available frames. Frame counts vary. Heap means the sampled peak during the visit. The case label omits the final marker message.

[Opening and recovery samples](2026-12-29-Opening-and-Recovery-4227.txt)

| Case | Pairs | Latest P / D | Input P / D | D minus P (D slower) | Visible to Input P / D | Main CPU P / D | Heap MiB P / D |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 40x200 | 6 | 468 / 449 | 728 / 800.5 | 42 (3/6) | 196 / 242 | 94.852 / 91.833 | 28.87 / 30.683 |
| 400x200 | 12 | 553 / 489.5 | 823.5 / 660.5 | -155 (3/12) | 226.5 / 172.5 | 96.42 / 95.128 | 31.441 / 30.404 |
| 400x2000 | 6 | 580 / 525.5 | 902 / 660 | -188.5 (3/6) | 290 / 171 | 84.381 / 81.522 | 46.314 / 38.807 |
| 4000x200 | 6 | 641 / 696.5 | 815.5 / 1124.5 | 310.5 (4/6) | 142 / 425.5 | 111.709 / 108.244 | 51.453 / 46.637 |
| mixed | 6 | 880 / 872 | 1089 / 930 | -155.5 (2/6) | 195.5 / 72 | 64.466 / 75.633 | 35.259 / 38.546 |
| 10000x200 | 6 | 834 / 785.5 | 1007.5 / 994.5 | -52.5 (2/6) | 100.5 / 181 | 115.629 / 118.368 | 78.601 / 69.362 |
| drafts | 6 | 834.5 / 912 | 1036 / 984.5 | -96 (3/6) | 110 / 42 | 72.347 / 79.106 | 40.13 / 35.37 |

| Case | Read P / D | Append P / D | Edit P / D | Middle P / D | Jump P / D | Read CPU P / D | Edit CPU P / D |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 40x200 | 1 / 1 | 4 / 3 | 3 / 2.5 | 3 / 2.5 | 148 / 170 | 0.731 / 0.736 | 2.591 / 2.178 |
| 400x200 | 2.5 / 4 | 11.5 / 8 | 10.5 / 8.5 | 10 / 8.5 | 150 / 146 | 2.288 / 3.666 | 9.482 / 8.087 |
| 400x2000 | 9 / 20 | 32 / 20 | 29 / 20 | 29 / 24.5 | 136 / 142 | 8.946 / 19.297 | 27.431 / 19.452 |
| 4000x200 | 22.5 / 36 | 82.5 / 71.5 | 86 / 82 | 85 / 81.5 | 135 / 141 | 19.133 / 33.397 | 77.62 / 75.762 |
| mixed | 3 / 4.5 | 21 / 16.5 | 12 / 10.5 | 12.5 / 11 | 594 / 567 | 2.784 / 4.622 | 11.604 / 10.117 |
| 10000x200 | 52.5 / 95 | 213 / 181.5 | 201 / 200.5 | 205 / 201 | 147 / 197 | 47.868 / 89.578 | 191.991 / 188.919 |
| drafts | 2 / 4.5 | 10.5 / 7 | 13 / 7 | 9.5 / 6 | 252 / 271 | 2.538 / 4.151 | 7.636 / 5.995 |

| Case | Total Frame P / D | Layout P / D | Draw P / D | Issue P / D | Swap P / D |
| --- | ---: | ---: | ---: | ---: | ---: |
| 40x200 | 343 / 389 | 82.5 / 103.5 | 1.5 / 3 | 57 / 128.5 | 81.5 / 88.5 |
| 400x200 | 462.5 / 324 | 108 / 85.5 | 1 / 1 | 113 / 74 | 84.5 / 85.5 |
| 400x2000 | 426.5 / 297 | 136.5 / 89.5 | 2.5 / 1 | 187 / 61 | 118.5 / 83.5 |
| 4000x200 | 326 / 602 | 132 / 180.5 | 2 / 1.5 | 124 / 341 | 77.5 / 100.5 |
| mixed | 333.5 / 242 | 106 / 46 | 1.5 / 1 | 136.5 / 27.5 | 90.5 / 67 |
| 10000x200 | 385.5 / 317 | 72 / 81.5 | 1 / 1 | 87 / 104 | 85.5 / 94 |
| drafts | 242.5 / 217 | 72.5 / 64.5 | 0.5 / 2.5 | 47 / 22 | 72 / 74 |

### Paired Controls

Each comparison uses eight rounds on the database. Savings are the median of A minus B. Positive means B was faster. CPU covers activity creation through input. All values are milliseconds.

| Case | Measure | A | A Median | B | B Median | Paired Savings | B Faster |
| --- | --- | --- | ---: | --- | ---: | ---: | ---: |
| drafts | Latest text | rekeyed | 752 | retained | 388.5 | 344.5 | 8/8 |
| drafts | Input | rekeyed | 793 | retained | 594 | 209.5 | 6/8 |
| drafts | Visible to input | rekeyed | 43.5 | retained | 186.5 | -121.5 | 1/8 |
| drafts | Main CPU | rekeyed | 74.761 | retained | 95.077 | -22.572 | 0/8 |
| 400x200 | Latest text | serial | 525.5 | overlap | 501 | 31 | 4/8 |
| 400x200 | Input | serial | 702 | overlap | 661 | 70.5 | 6/8 |
| 400x200 | Visible to input | serial | 215.5 | overlap | 123 | 22.5 | 5/8 |
| 400x200 | Main CPU | serial | 86.709 | overlap | 87.803 | -2.061 | 4/8 |
| 4000x200 | Latest text | serial | 581 | overlap | 602.5 | 40.5 | 4/8 |
| 4000x200 | Input | serial | 738.5 | overlap | 787 | -19 | 4/8 |
| 4000x200 | Visible to input | serial | 151.5 | overlap | 201 | -70.5 | 2/8 |
| 4000x200 | Main CPU | serial | 102.539 | overlap | 103.728 | 0.748 | 5/8 |

## Corrected Export Verification

[Android Checks #4228](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52658259905) passed at [c347326](https://github.com/SoulPhosphor/speak-gpt/commit/c347326ac5ea3411f8b981e3a15263cf748ef224). [Codex reviewed that revision](https://github.com/SoulPhosphor/speak-gpt/pull/400) without further findings. The changes since #4227 are confined to Android tests and evidence. The production code measured in #4227 is unchanged. The manual suite itself ran on 9637242. Its original concurrent save result remains excluded.

The [regular storage job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52658259905/job/162961818465) ran exportKeepsOneVersionWhileARealSaveWaits inside the 32 passing foundation tests. Both cases observed the real save blocked during the export. Each export matched the complete earlier history. The next read showed both edits, and restoring the earlier history also passed.

| Messages | Export With Writer (ms) | Full Save (ms) | Observed Overlap (ms) |
| ---: | ---: | ---: | ---: |
| 41 | 3 | 16.869 | 0.280 |
| 4,001 | 31 | 179.144 | 25.527 |

Each row is a single correctness check with short synthetic messages, not a latency distribution. The overlap ends when the export finishes visiting the history. The save time includes its own processing. Neither field gives the exact time spent waiting for the lock.

The unresolved input slowdown has two distinct patterns. For 4,000 short messages plus the final marker, paired round 1 showed text 69 ms earlier but accepted input 338 ms later on the database. In round 4 the text itself appeared 253 ms later and input followed 283 ms later relative to preferences. In two of six rounds the database accepted input sooner. Separate startup, frame submission and editor scheduling when investigating these cases. No activation decision follows from passing recovery checks.
