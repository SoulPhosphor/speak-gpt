# Chat Opening and Storage Readiness · December 29, 2026

**The recovery checks passed. The candidate did not demonstrate consistently faster chat opening.** At 400 short messages, the database accepted input later in eight of twelve matched rounds. At 4,000 short messages, it won three rounds and lost three. The cost of encryption remains unmeasured. Both paths used encryption. Production continued to use preferences.

## Evidence and Scope

[PR #400](https://github.com/SoulPhosphor/speak-gpt/pull/400) was open and unmerged at verification. The tested head was [b729d8d](https://github.com/SoulPhosphor/speak-gpt/commit/b729d8df7c41cee3e71ff01df144870cdcb90590) on `perf/chat-opening-matched`, targeting `main` at [eafa9cb](https://github.com/SoulPhosphor/speak-gpt/commit/eafa9cb152eb67919dfdf9e6793f9cfe085bba40). The Codex review summary for that head reported no findings. The checks below cover that revision only. This report adds analysis of existing logs. It changes no application code, storage authority or release settings.

| Android Checks | Trigger | Extended storage | Storage tests | Outcome |
| --- | --- | --- | ---: | --- |
| [#4222](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52578057737) | Pull request | [Off](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52578057737/job/162690642952) | 126 | Passed |
| [#4223](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52579937321) | Manual | [On](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52579937321/job/162696850226) | 129 | Passed |

Both runs passed unit and build checks, Android 16 hands-free notification, the five Android emulator groups and the final recovery check. Beta publication was skipped. The manual storage log records `STRESS: true`, the extra backup ceiling case, [chat opening](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt) and [storage cycle](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt). The counts sum the storage job's successful test groups. The two runs overlap. Passing the timing harness confirms completion and assertions, without a speed threshold.

## Time Until the Chat Accepts Input

All values are milliseconds on the Android 15 emulator. P means encrypted preferences. D means the SQLCipher chat database. Short and long messages contain 200 and 2,000 characters respectively. Each case has one extra final marker. Mixed uses 400 rows with formatted text, a response group, small synthetic image and PDF assets, and an editable document. It differs from the earlier 100-message attachment experiment.

The harness alternated store order in a warm process. Two small warmups were excluded, leaving 72 visits in 36 pairs. At draw, it checked the final message, a usable editor and a closed drawer. It then posted an input callback, inserted a character through Android's input connection, verified the text, removed the character and recorded the next animation callback. The primary measure is launch to verified insertion (`committed`). Keyboard launch, real touch latency, physical display, process restart and network time are outside this measure.

| History | Pairs | P median | D median | D minus P | Change vs P | D faster | Paired median Δ |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| 40 short | 6 | 729 | 709.5 | -19.5 | -2.7% | 4/6 | -125 |
| 400 short | 12 | 765 | 839.5 | +74.5 | +9.7% | 4/12 | +78 |
| 400 long | 6 | 730.5 | 724 | -6.5 | -0.9% | 2/6 | +61.5 |
| 4,000 short | 6 | 699.5 | 926 | +226.5 | +32.4% | 3/6 | +83 |
| Mixed | 6 | 1026.5 | 928.5 | -98 | -9.5% | 3/6 | -4.5 |

The first difference subtracts the two column medians. The last column subtracts P from D within each round, then takes the median. A positive difference means a longer wait on D. For 400 long messages the column medians suggest a 6.5 ms gain, yet four of six pairs were slower on D. For mixed chats the nominal 98 ms gain falls to 4.5 ms using paired differences. The 4,000-message spread runs from 147 ms faster to 552 ms slower on D. These small samples do not establish stable tail latency or a universal percentage.

The advisory 640 ms goal was missed by every D median. The gaps in table order were 69.5, 199.5, 84, 286 and 288.5 ms. Neither that goal nor a 10% improvement estimates the best achievable result.

### Opening Stages

Each cell is the median P / D. The first four columns after history are elapsed from launch. The final column is the median of individual delays between the latest message appearing and the input being accepted. This interval includes scheduling and editor work.

| History | Activity created | Latest visible | Input accepted | Next callback | Visible to input |
| --- | ---: | ---: | ---: | ---: | ---: |
| 40 short | 60.5 / 128.5 | 548.5 / 449.5 | 729 / 709.5 | 749 / 716 | 216.5 / 204 |
| 400 short | 140 / 117 | 461.5 / 480 | 765 / 839.5 | 780.5 / 843.5 | 351.5 / 297.5 |
| 400 long | 120.5 / 165.5 | 539.5 / 591 | 730.5 / 724 | 742 / 734 | 203 / 183 |
| 4,000 short | 154.5 / 155.5 | 585.5 / 636 | 699.5 / 926 | 739.5 / 961.5 | 125 / 210 |
| Mixed | 54 / 129 | 872.5 / 811.5 | 1026.5 / 928.5 | 1031 / 931 | 116 / 87 |

At 4,000 messages the median delay after the latest message appeared was 125 / 210 ms. The separate full read took 24 / 34.5 ms. That read occurred outside launch. Subtracting it from the total would misattribute work. The log cannot separate scheduling, main thread work, lock contention, payload reconstruction or encryption during launch.

### Raw Input Samples

Each row follows the logged round order starting at zero. Same-position entries in the two columns belong together. All measured rounds are included.

| History | P input samples (ms) | D input samples (ms) |
| --- | ---: | ---: |
| 40 short | 984, 636, 585, 483, 822, 972 | 854, 410, 602, 784, 702, 717 |
| 400 short | 948, 1071, 512, 1121, 707, 714, 581, 1203, 751, 629, 779, 854 | 905, 1266, 848, 509, 741, 823, 999, 587, 831, 458, 939, 930 |
| 400 long | 598, 1089, 783, 900, 678, 514 | 1173, 634, 672, 925, 776, 672 |
| 4,000 short | 663, 667, 829, 1181, 732, 616 | 1215, 664, 682, 1072, 901, 951 |
| Mixed | 1389, 1228, 773, 773, 1192, 861 | 1378, 772, 1092, 775, 930, 927 |

## History Reads, Writes and Navigation

The first four timings are medians of four separate synchronous offline measurements per store per case. The jump is the median of three jumps to the oldest already loaded row. Peak memory is the median sampled Java heap peak through each visit, in MiB. Short peaks can escape sampling. These numbers exclude native memory from the heap column.

| History | Read P / D | Append P / D | Last edit P / D | Middle edit P / D | Jump P / D | Heap MiB P / D |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 40 short | 1 / 1 | 4 / 4 | 4 / 3 | 4 / 4 | 161 / 137 | 24.8 / 25.4 |
| 400 short | 2.5 / 4 | 18.5 / 21 | 15 / 13 | 15 / 13 | 172 / 142 | 27.6 / 26.9 |
| 400 long | 10 / 19 | 36.5 / 27.5 | 43.5 / 29.5 | 35.5 / 25 | 145 / 143 | 41.2 / 30.7 |
| 4,000 short | 24 / 34.5 | 136 / 119.5 | 133.5 / 125.5 | 132 / 128 | 144 / 162 | 42.6 / 41.9 |
| Mixed | 2.5 / 4 | 31 / 24.5 | 17.5 / 15.5 | 17 / 15 | 548 / 575 | 30.6 / 30.6 |

- With roughly equal text volume, reading 4,000 short rows took 34.5 ms on D versus 19 ms for 400 long rows. Appending took 119.5 versus 27.5 ms. Row count matters to this comparison. The logs do not isolate the contribution of each operation.
- Drawer switches from 40 to 400 short messages took P 1,455, 1,184, 1,300, 833 and D 1,116, 910, 1,307, 1,201. Medians were 1,242 / 1,158.5. Each path won two rounds. Direct launches bypass the drawer transition.
- The opening fixture migrated in 2,355 ms. The first installed connection took 308 ms in an already seeded process. Subsequent visits verified helper reuse. The export with a concurrent writer measured 6 ms.
- The test compared streamed and direct payloads, including split text, checked nested reads and two adjacent 32-row pages against complete history, verified edits and checked attachment bytes. The displayed transcript still loaded full history.

## Backup and Recovery

The [large backup suite](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt) passed all 17 cases including the previous size ceiling. The separate storage cycle measured 71,906,842 decoded bytes on each path, about 68.6 MiB. Package sizes were 781,348 bytes for P and 781,347 for D. Each timing below is a single observation in milliseconds.

| Operation | Time |
| --- | ---: |
| Fixture creation | 8,733 |
| Preferences backup | 35,840 |
| Migration | 17,137 |
| Migration comparison | 15,413 |
| Interruption check | 29 |
| Database backup | 28,641 |
| Older packages | 8,720 |
| Restore before migration | 56,681 |
| Clean database restore | 57,351 |
| Restore with existing preferences | 113,953 |

These operations used disposable data. No owner phone backup, live migration, physical device confirmation, postmerge result or activation is evidenced by these runs.

## Earlier Measurements and Open Questions

The [earlier investigation](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#matched-opening-investigation--december-29-2026) contains the original instrumentation and controls. Results below are from separate runs. Differences between hosts, workloads, probes and measurement boundaries prevent a controlled before-and-after claim.

- **Original delay.** In the [earlier everyday opening study](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/tests/2026-12-27-Large-Posts-and-Backup-Recovery.md#everyday-chat-opening), seven consecutive database visits following another database visit on main took 3,527–4,450 ms to draw the final message. The other nine took 1,248–1,797 ms. A 400-short read took 331 ms normally and 8 ms with an already-open database. In #4223 the helper remained open and every sampled warm input time was under 1,400 ms. That establishes what happened in this run. It does not establish a fixed 3.5-second baseline, a cold-launch improvement or a single cause.
- **Reversal across runs.** The [earlier instrumented WAL run](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52560928676) recorded 897.5 / 815 ms to input for 400 short and 992 / 973.5 for 4,000 short. Both differences reversed in #4223. WAL means write-ahead logging. Neither cross-run comparison isolates the effect of the journal or the helper.
- **Editable documents.** The [separate 100-message comparison](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52572278108) used larger files and different screen instrumentation. Adding extracted text gave 1,227 / 1,054.5 ms. With two editable drafts this rose to 1,603.5 / 1,899.5. Header preparation took 1,015.5 / 1,074 ms while isolated history reads took 5 / 7 ms. The header stage was expensive on both paths. These figures do not explain all 296 ms of the difference. #4223 did not repeat the 100-message experiment.
- **Full history.** The earlier WAL probe reported adjacent 32-row page medians of at most 1 ms. It excluded rendering, context building and scrolling. A page is incomplete. Treating it as the full mutable session could drop unseen rows on save or cause cleanup to remove historical attachments.
- **Scope.** No plain SQLite control, matched killed-process trial, on-device timing, 10,000-message interactive run or repeated real-world draft workload was included in #4223. The test does not measure provider requests or the cost of sustained streaming. No general chat size limit or best attainable latency follows from it.

### Code Associated With the Measurements

| Area | Files at the tested revision |
| --- | --- |
| Connection lifetime and ordered reads | [ChatSources.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatSources.kt), [ChatStore.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/main/java/org/teslasoft/assistant/preferences/chatstore/ChatStore.kt) |
| Complete history comparison and saves | [HistoryStorage.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/main/java/org/teslasoft/assistant/preferences/chatstore/HistoryStorage.kt) |
| Drawer and activity setup | [ChatNavigationRepository.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/main/java/org/teslasoft/assistant/preferences/chatnavigation/ChatNavigationRepository.kt), [ChatActivity.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt) |
| Recovery and replacement coverage | [ChatDatabaseRecoveryChecks.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatDatabaseRecoveryChecks.kt), [ChatStorageFoundationsInstrumentedTest.kt](https://github.com/SoulPhosphor/speak-gpt/blob/b729d8df7c41cee3e71ff01df144870cdcb90590/app/src/androidTest/java/org/teslasoft/assistant/preferences/chatstore/ChatStorageFoundationsInstrumentedTest.kt) |

The candidate retained the installed connection, used an ordered cursor for inline history, streamed split payloads and preserved unchanged rows during complete saves. Comparison, numbering and fingerprinting still scale with history. The earlier study identified shared work in activity setup, document ownership, initial layout and input scheduling. This run does not attribute specific delays to any single file.

## Published Comparisons

1. [SQLCipher Performance with Room, Android benchmark](https://github.com/sonique6784/SQLCipherPerformance). On one Nokia 6.1, 10,000 indexed selects took 3,711 ms without encryption and 3,836 ms with it. The corresponding unindexed totals were 75,462 and 450,329 ms. Those are **totals across operations** on another schema and device. The gap depends heavily on access pattern. The earlier SpeakGPT query plan already used an index for ordered history reads.
2. [Zetetic, SQLCipher performance](https://www.zetetic.net/sqlcipher/performance/). First access to a newly keyed connection can incur expensive initialization. A 308 ms first connection and a 34.5 ms warm read on different workloads cannot be subtracted to estimate encryption cost.
3. [Android, SQLite performance](https://developer.android.com/topic/performance/sqlite-performance-best-practices) and [Stream, Android message pagination](https://getstream.io/chat/docs/android/channel-pagination/). Selective reads and fetching adjacent history by message identity are established techniques. Stream describes a chat API. Its network latency is a different metric from time until verified local typing.
4. [Slack Engineering, client tracing](https://slack.engineering/client-tracing-understanding-mobile-and-desktop-application-performance-at-scale/) and [Meta Engineering, Messenger LightSpeed](https://engineering.fb.com/2020/03/02/data-infrastructure/messenger/). Slack describes measuring database work within a larger user interaction. Messenger describes consolidating filtering, caching and transactions in SQLite. Neither publishes a directly comparable warm Android input time for these fixtures.

These sources establish examples of database throughput and application design. They supply no defensible percentage for switching this app to plain SQLite. Existing preferences and the candidate both encrypt their data, with different formats and code paths.

## Separate Workflow Incident

The similarly timed [PR #399](https://github.com/SoulPhosphor/speak-gpt/pull/399) runs did not test chat storage readiness. “Optional” described the endpoint feature. [#4219](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52559791339) was cancelled after the unit test worker ran out of memory, [#4220](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52562422015) was cancelled, and [#4221](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52563438028/job/162636701595) failed with another test worker `OutOfMemoryError`. The [aggregate check](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52563438028/job/162646350440) propagated that failure. Its five emulator groups and Android 16 check passed. This is evidence about a separate test process. It does not establish a memory failure in a deployed chat screen.
