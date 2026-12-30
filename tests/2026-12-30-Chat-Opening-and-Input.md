# Chat Opening and Input · December 30, 2026

Keep database activation off. Encrypted preferences remain authoritative. All measurements here use disposable, synthetic Android 15 x86_64 GitHub emulators. No personal device, existing installation or live provider was used.

## Integration and Corrections

[PR #400](https://github.com/SoulPhosphor/speak-gpt/pull/400) originally diverged before [#402](https://github.com/SoulPhosphor/speak-gpt/pull/402). [66393b4](https://github.com/SoulPhosphor/speak-gpt/commit/66393b4) resolves the conflicts in ChatActivity and LocalDocuments. It keeps the detached layout and checked document connection, removes the retired panel and test exercise, and checks chat identity, transcript and composer visibility in each ordinary visit. Experimental mode is unchanged. The two retired private field exclusions in settings export remain. No conversion path was introduced.

[Android Checks #4231](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52682889233) passed storage but initially failed the [summarizer timeout check](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52682889233/job/163043041453). Android did not stop the service within 60 seconds. The aggregate check failed and publication was skipped on attempt one. The failed jobs passed on [retry](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52682889233/job/163096336996), including the UI shard. The [publication job](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52682889233/job/163100100807) correctly left the newer Beta in place because main had advanced. The retry did not publish a standalone 1aa5b53 build. [#4236](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52693538511/job/163084030567) successfully published the side-by-side Phosphor Shines Beta at eccf4cf, confirmed by the live beta-latest ref. It includes #402, #399 and #403.

[PR checks #4232](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52684796243) and [isolated storage run 1](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52684928990) passed. [Review](https://github.com/SoulPhosphor/speak-gpt/pull/400#discussion_r5094577330) then found that one valid legacy JSON null could make a migrated history fail as a whole. [cf052d3](https://github.com/SoulPhosphor/speak-gpt/commit/cf052d3) integrates eccf4cf and skips explicit nulls in the screen projection while leaving all stored rows intact. The test checks both neighbors, the stored null and rejection of trailing content. [Codex cleared this revision](https://github.com/SoulPhosphor/speak-gpt/pull/400#issuecomment-8213175110). [Android Checks #4237](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52699964581) passed unit, build, Android 16 and all five emulator shards, including the [null migration regression](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52699964581/job/163099372494). Beta publication is a main-branch job. No playback of old modes, database activation, production migration, history limits or scrolling changes.

## First Repeat After Panel Removal

[Raw output with all 2,108 storage records](2026-12-30-Storage-Integration-Run-1.txt) · [Previous study](2026-12-29-Chat-Database-Performance.md) · [Readiness history](2026-12-27-Large-Posts-and-Backup-Recovery.md#storage-integration).

The test branch used the same application and test sources as 66393b4. A branch-only workflow ran the full storage shard with the stress flag, including the large recovery ceiling, opening and storage cycle. The PR has the standard workflows. These results precede the null correction. Do not assign the difference from #4227 to the removed panel alone. Hosted emulator timing varies between runs.

Times are milliseconds. Each size includes an extra visible marker. P is encrypted preferences and D is the warm encrypted database. Input means verified editor insertion via InputConnection. The draw listener observes the latest text in the view before frame completion. Paired change is the median of D minus P for matching rounds. It can differ from subtracting separate medians. Negative favors D.

| History | Draw P / D | Input P / D | Paired Input Change | D Faster |
| --- | ---: | ---: | ---: | ---: |
| 40 short | 546 / 606.5 | 746.5 / 1089.5 | +173 | 2/6 |
| 400 short | 542 / 612 | 819.5 / 932 | +15.5 | 5/12 |
| 400 long | 650.5 / 544.5 | 980 / 770.5 | −211 | 4/6 |
| 4,000 short | 687 / 621 | 981 / 873 | −126.5 | 4/6 |
| Mixed | 976 / 967 | 1256.5 / 1121 | −128.5 | 3/6 |
| 10,000 short | 713 / 845.5 | 836.5 / 931 | +208.5 | 1/6 |
| Editable documents | 953 / 939 | 1261 / 1237.5 | −32 | 4/6 |

At 4,000, the median paired draw-to-input difference was −123.5 ms. The previous run showed the opposite direction. The four standalone reads per store had medians of 25 and 33.5 ms. Main thread CPU changed by just −2.15 ms per pair at the median. The largest early frame changed by −81.5 ms, layout by −50.5 ms and command issue by −34 ms. These maxima can come from different frames and overlap. In round zero, activity creation alone took 591 versus 191 ms on D versus P. The database still won the interval from draw to input by 187 ms that round. Keeping the outlier is important for interpreting what changes from visit to visit.

The 400-message drawer switch took 1,302.5 ms on P versus 1,224.5 ms on D by separate medians. Its clock starts before the tap and includes old-screen retirement, focus and verification. Direct launches have a different start and end condition.

### Same-Driver Engine Controls

Each row gives the median of eight encrypted minus unkeyed SQLCipher pairs, in milliseconds. Warmup round −1 is excluded. Both used version 3.53.3, WAL, 4 KiB pages, synchronous 1, foreign keys and the same ordered index plan. Initial access includes connecting and touching the schema. The first read follows that step. Warm reads include complete JSON map creation.

| Fixture | Initial Access | First Read | Warm Read |
| --- | ---: | ---: | ---: |
| 400 × 200 | +316.912 | +1.365 | +0.042 |
| 400 × 2,000 | +315.785 | +10.765 | −0.182 |
| 4,000 × 200 | +307.757 | +12.346 | −2.215 |
| 10,000 × 200 | +304.728 | +30.372 | +32.659 |

Initial access was slower in 32/32 pairs. At 4,000 only three warm reads were slower. At 10,000 all eight were slower. The installed chat connection took 337 ms at first open. These are incremental costs including the encryption layer, page authentication, caching and driver behavior. They do not isolate cryptographic instructions. See [SQLCipher design](https://www.zetetic.net/sqlcipher/design/). No change to key interpretation, encryption settings or WAL.

The full cycle decoded 71,906,842 bytes in each store. Creating the fixture package took 37,094 ms on P and 29,963 ms on D. Migration took 18,296 ms. Restoring a clean database took 60,197 ms and replacing existing preferences took 119,150 ms. This older fixture is highly compressible and uses an unprotected package. Its clean database case retains the original preference files. See the [independent loss audit](2026-12-30-Data-Loss-and-Recovery.md) for separate tests.

## Full Storage Repeat After the Null Fix

[Run 2](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52700040434/job/163099707101) passed using the reviewed application at cf052d3 and the same storage suite with stress enabled, including the recovery ceiling, interruption and both storage paths. An extra standalone test class exercised permanent key loss in a separate job. [All 2,108 raw records](2026-12-30-Storage-Integration-Run-2.txt) · [Workflow at the tested revision](https://github.com/SoulPhosphor/speak-gpt/blob/13cc3147fceea3b579a66e3c5d4eda3222871956/.github/workflows/storage-investigation.yml). The only subsequent main change integrated here is the [approved hint correction](https://github.com/SoulPhosphor/speak-gpt/pull/404).

| History | Draw P / D | Input P / D | Paired Input Change | D Faster |
| --- | ---: | ---: | ---: | ---: |
| 40 short | 1149.5 / 846 | 1352.5 / 1383 | −133 | 4/6 |
| 400 short | 867.5 / 1109 | 1106 / 1503 | +302 | 3/12 |
| 400 long | 1059.5 / 923 | 1386.5 / 1145 | −301 | 4/6 |
| 4,000 short | 1155 / 1280.5 | 1291.5 / 1515.5 | +244.5 | 2/6 |
| Mixed | 1388.5 / 1400.5 | 1699.5 / 1783 | +65.5 | 3/6 |
| 10,000 short | 1132.5 / 1221 | 1434 / 1349 | −98 | 4/6 |
| Editable documents | 1477 / 1468.5 | 1610 / 1586.5 | −117 | 4/6 |

The second host was slower on both stores, including unrelated setup. Standalone first connection took 532 ms. At 4,000, reads were 38 / 76 ms and main CPU 238.22 / 231.91 ms. The six input differences were +179, −110, −365, +310, +467 and +369 ms. Paired draw-to-input change was −9 ms, activity creation −108.5 ms and created-to-draw +159.5 ms. The individual intervals do not add at their medians. The 400-message drawer switch took 2,011 / 1,912 ms. These comparisons change the whole storage path. Both paths are encrypted.

| Eight Same-Driver Pairs | Initial Access | First Read | Warm Read |
| --- | ---: | ---: | ---: |
| 400 × 200 | +490.013 | +2.374 | +0.264 |
| 400 × 2,000 | +488.999 | +20.046 | +0.461 |
| 4,000 × 200 | +486.913 | +24.408 | +5.102 |
| 10,000 × 200 | +486.499 | +55.330 | +50.348 |

All 32 opens were slower with encryption again. At 10,000 all eight warm reads were slower and raw retrieval alone added 49.8 ms. The earlier approximately 323 ms initial and 31 ms large-read costs describe one host, not constants.

For 71,906,842 decoded bytes, backups took 71,454 / 57,102 ms, migration 34,136 ms, clean database restore 112,458 ms and existing preferences restore 220,210 ms. During the corrected 4,001-message export contention check the synchronous writer took 195,267 microseconds including 16,585 microseconds of observed overlap. The smaller regular recovery check with 4,001 messages measured 178,418 and 22,906 microseconds respectively. The previous artificial probe in #4227 remains excluded.

### Repeatability and Improvement Decisions

Pooling matched differences from [#4227](2026-12-29-Opening-and-Recovery-4227.txt) and the two integration runs gives a descriptive check across revisions and runner speeds. Match by case and round within each run, never across hosts. Exclude warmups. This is not a randomized comparison of revisions.

* At 4,000 short messages D reached input faster in 8/18 pairs. Paired median +109 ms, range −506 to +753 ms. At 400 short it was 17/36, median +13.5 ms. The earlier 4,000 slowdown cannot be dismissed or explained by a stable read cost.
* Retained document headers improved isolated header time in 24/24 pairs by median 779 ms. The newest text appeared sooner in 24/24 by median 389 ms. Input improved in 18/24 by median 186.5 ms despite 25.2 ms more main CPU at the median. Keep key, owner, file identity and recovery checks on reuse.
* Overlapping detached layout with history improved input in 16/24 at 400 by median 134 ms. At 4,000 only 11/24 benefited and the median was 20 ms slower. This is not a general solution for large chats.
* Ordered export was faster in 17/18 by median 31 ms. At 4,000 the complete read cost median 22 ms more and append saved median 16.5 ms, each consistent in 12/12. At 10,000 complete reads cost median 44 ms more. Edits were near parity. Keep the ordered path and preservation of unchanged messages. Avoid claims of uniform speedup.

## What the Screen Test Measures

[Attempt 3](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52700407493/job/163100901627) timed out at the setup barrier in ChatSearchIndexManager.awaitIdleForTest after 30 seconds. The worker had to drain the initial search refreshes before migration. No measured screen visits resulted. [Attempt 5](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52701866743) allows up to 180 seconds in that harness and records setup separately. There is no change to production timeouts. [Test source](https://github.com/SoulPhosphor/speak-gpt/blob/e48a9c9be99026665363fd97c731c965b199c619/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ScreenPairsTest.kt) · [Temporary tracing changes](https://github.com/SoulPhosphor/speak-gpt/compare/cf052d3620ad1c93225f07527bf155ca1ac91747...e48a9c9be99026665363fd97c731c965b199c619). No unkeyed screen path, tracing or audit workflow ships in #400.

* **Controls.** Same emulator, same process, same chat IDs, contents and layouts. Copy all six logical tables into separate keyed and unkeyed SQLCipher test files. Check integrity and file headers, compare full decoded histories before and after visits. Both paths check the installed key. The plain control uses an empty passphrase only when constructing its synthetic helper. Encrypted preferences use the regular screen path. Rotate the six possible store orders. Reverse size order on alternate rounds. Exclude warmup visits.
* **Connection.** A cold visit drops the helper before launch. A warm visit opens the helper and reads the store ID first. This warms the connection without pre-reading the conversation. The larger integration tests separately assert identity across repeated visits. Neither test flushes OS caches or measures a cold app process. App-level tracing cannot time individual decryption instructions. Same-driver differences include page authentication, cache effects and differences in work outside the cipher.
* **Display and editor.** Start before launching the activity. Check full adapter count, visible bounds, expected latest text, editor availability and closed drawer on draw. Post to the main queue immediately, insert a character via InputConnection and verify it in the editor. Remove it, observe the next animation callback, request input focus and the software keyboard, then verify a second insertion after active focus and visible IME insets. Negative times mean missing observations. The second probe includes the first probe. It is not a measured touch on a software key.
* **Rendering.** The draw listener runs before the frame is presented. The [frame commit callback](https://developer.android.com/reference/android/view/ViewTreeObserver#registerFrameCommitCallback(java.lang.Runnable)) is a submission signal and can refer to a subsequent frame. Frame records contain up to 12 reports in arrival order, including potential keyboard frames. Columns in ms are total, layout and measure, draw, sync, command issue and swap. Maxima need not occur together. GPU display latency and actual photons are unobserved.
* **Resources.** Wall times in open and stats are in ms from launch. Main thread CPU starts at the created callback and ends at verified first insertion. ART counters are process-wide deltas from before launch through first insertion, including probes and background work, after a requested collection before each visit. Allocated bytes are cumulative churn, distinct from sampled peak heap or native memory. GC time can overlap work. A blocking collection counter is not a direct measure of the main thread’s pause.
* **Trace key.** Concatenate lines with the same visit label. Each event carries elapsed microseconds followed by calling-thread CPU microseconds. Subtract CPU readings only within a thread. The history interval includes authority checks and revision validation. Rows to decoded includes fetching, reading every payload, and parsing maps. Process to header includes identity, repair and usage checks. Inflate runs on the main thread and overlaps worker time. Settings to bound includes reconciliation, projection, media, adapter and screen setup. Row and bind pairs are for the views created before first insertion. Draw to posted includes main queue and rendering delays. Posted to accepted isolates executing the editor probe.

### First Screen Experiment

[Raw run 5](2026-12-30-Screen-Pairs-Run-5.txt). Index drain took 26,024 ms this time. The test completed 102 measured direct visits, with active keyboard, visible IME and callback observations for all. Each visit verified the complete adapter count and both character insertions. Separate drawer observations follow. P is preferences, U is unkeyed SQLCipher, D is keyed SQLCipher. Durations are ms. Each delta is a paired D minus U median.

| Connection and Size | Rounds | Latest P / U / D | First Input P / U / D | First Input Delta | D Slower | IME and Second Input P / U / D | IME Delta |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Warm 400 | 12 | 684 / 601.5 / 517.5 | 863 / 779 / 922 | −11.5 | 5 | 1491.5 / 1479 / 1590 | −35.5 |
| Warm 4,000 | 12 | 653 / 805.5 / 565.5 | 814 / 1005 / 836 | −148.5 | 3 | 1494.5 / 1642.5 / 1533.5 | −78 |
| Warm 10,000 | 6 | 810 / 938 / 752 | 1056.5 / 989 / 903.5 | −62 | 3 | 1686.5 / 1724 / 1547.5 | −206.5 |
| Cold 4,000 | 6 | — / 647 / 1157.5 | — / 802 / 1330.5 | +552 | 6 | — / 1409 / 2044.5 | +611 |

A cold connection delayed accepted input by 208 to 772 ms in every pair. Constructing either helper took about 0.02 ms. The first state query, which forces the actual open, took 1.3 ms on U and 834.3 ms on D. The whole history step used an extra 450.7 ms of paired thread CPU. Background work and layout overlap, so adding isolated costs overstates the screen penalty. One helper was constructed per cold visit and none during the warm visits.

Warm results have an important confound. At 4,000, D reached the activity-created callback sooner in **all 12 rounds** with a median paired lead of 156.5 ms. This preceded most measured storage work. Its history CPU was actually higher in all 12 pairs. Pre-opening D before starting the clock gives the prior screen more time to settle than pre-opening U does. Rotating store order did not remove this difference. D led first input by 151.5 ms when tested earlier than U and 136 ms when tested later. Treat that apparent win as suspect. The matched D minus P difference was −8 ms, split 6/12 either way.

### Where the 4,000-Message Delay Occurred

Warm medians. Use the raw trace to inspect individual visits. Rows and nested intervals overlap. Preference inflation occurs inside attachment. The key checks include six calls on the D path across startup workers, potentially overlapping. Deltas for rows and history include first reads of conversation pages on an already open connection.

| Stage | P | U | D |
| --- | ---: | ---: | ---: |
| Activity created | 94 | 178 | 27.5 |
| Startup worker total | 236.25 | 353.63 | 313.55 |
| Key lookup intervals, summed | — | 8.83 | 8.48 |
| State query | — | 0.33 | 0.48 |
| Rows and decoding | — | 239.07 | 291.38 |
| History call, wall / CPU | 205.81 / 33.44 | 243.79 / 52.63 | 294.97 / 74.80 |
| After history through recovery and usage checks | 10.52 | 18.27 | 8.37 |
| Header through worker exit | 1.39 | 1.87 | 1.29 |
| Detached layout inflation | — | 174.38 | 66.82 |
| Attach to settings | 121.56 | 28.72 | 22.39 |
| Settings to bound | 39.93 | 47.31 | 55.75 |
| Reconcile / project / media | 1.67 / 5.81 / 1.30 | 2.13 / 5.62 / 2.35 | 4.30 / 6.82 / 2.03 |
| View creation / binding, four visible rows | 65.80 / 13.82 | 46.97 / 14.74 | 43.12 / 11.11 |
| Largest frame / layout / draw | 420 / 126 / 2.5 | 386.5 / 126 / 3 | 412 / 108 / 3 |
| Largest sync / command issue / swap | 2 / 103 / 102 | 2.5 / 84.5 / 103 | 3 / 130 / 109 |
| Qualifying draw to queued editor work | 90.62 | 136.68 | 209.30 |
| Editor work, wall / CPU | 39.42 / 3.41 | 29.62 / 2.20 | 54.31 / 2.98 |
| Created to first input, main CPU | 171.98 | 158.45 | 161.50 |
| Allocated MiB / observed GC count across 12 visits | 27.19 / 9 | 20.86 / 0 | 20.84 / 0 |
| Active editor to visible keyboard and second input | 595.5 | 600 | 677 |

The shortest and longest D draw-to-input gaps were 74 and 665 ms. Their history calls took 264.6 and 256.9 ms respectively. Main queue delay grew from 53.8 to 586 ms while peak frame command issue grew from 23 to 501 ms. Across the 12 D visits, Pearson correlation with the gap was 0.96 for peak command issue and 0.07 for layout. Correlation of total time to first input with history duration was −0.18. These descriptive correlations cover a small sample and frame maxima can include later frames. They do not establish the GPU as the cause. The largest gap also occurred without an observed GC. At 10,000, allocation medians were 60.19 / 44.74 / 44.72 MiB, with median one collection per visit and 402 / 296.5 / 208 ms of GC time. Median blocking GC time was zero. Cumulative allocation budget and scheduling both matter as histories grow.

### Drawer Selection and Keyboard

From an already open 40-message conversation, six rounds per store timed the target click through previous activity destruction, new window focus, closed drawer, expected latest text, active input service, visible software keyboard and a system X key event. The final check verified the editor contents after synchronous key dispatch. This includes dispatch return and waiting for the main thread. The earlier direct probe starts at launch and can insert before keyboard startup.

| Event Since Tap | P | U | D | Paired D Minus U |
| --- | ---: | ---: | ---: | ---: |
| Focused screen and visible marker | 1559.5 | 1637 | 1640 | +4.5 |
| Active input service | 1592.5 | 1656.5 | 1664 | −22 |
| Visible keyboard | 2076 | 2208 | 2345 | +69.5 |
| Verified system character | 2442 | 2649.5 | 2710.5 | +182.5 |

The D minus U key differences were +190, +263, +273, −274, −402 and +175 ms. The keyboard phase and dispatch dominate some visits. The final check lagged the send by a median of 349 ms on D. The drawer result and warm launch point in different directions. A second experiment equalizes preparation time and observes the text change inside the editor to separate insertion from the return of the test call.

### Repeat With Equal Preparation and Direct Insertion Timing

[Run 8](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52704625000/job/163113930491) · [Test](https://github.com/SoulPhosphor/speak-gpt/blob/df7490393d7a4b2b7a0ad17aa054abe9b0533cce/app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ScreenPairsTest.kt) · [Raw records](2026-12-30-Screen-Pairs-Run-8.txt). Setup drained in 27,464 ms. Each preparation slot, including helper setup when applicable, was at least 1,500 ms followed by an idle barrier. Observed range was 1,500 to 1,534 ms. This is an experimental control outside the measurement, never an app delay. The drawer test now timestamps the text change from inside the editor. All 84 direct launches and 36 drawer switches completed. All direct keyboard and frame callback timestamps were present.

| Connection and Size | Rounds | Latest P / U / D | First Input P / U / D | First Input Delta | D Slower | IME and Second Input P / U / D | IME Delta |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: |
| Warm 400 | 6 | 542.5 / 526 / 487.5 | 921.5 / 928.5 / 848.5 | −39 | 2 | 1649.5 / 1677 / 1496 | −111.5 |
| Warm 4,000 | 12 | 532 / 521.5 / 550.5 | 729.5 / 740 / 794 | +27.5 | 8 | 1424.5 / 1459 / 1535 | +67 |
| Warm 10,000 | 6 | 730.5 / 680 / 789.5 | 861 / 1297.5 / 1252.5 | −57 | 2 | 1545 / 1902 / 1955.5 | −12 |
| Cold 4,000 | 6 | — / 581.5 / 1025.5 | — / 1167 / 1285.5 | +269.5 | 5 | — / 1904 / 2096.5 | +276 |

At 4,000 warm, the paired creation lead fell from 156.5 ms to 4 ms. The apparent 148.5 ms advantage to first input disappeared. Paired differences ranged from −321 to +377 ms. D went first in six comparisons with a median of +119.5 ms and later in six with −49 ms. The history CPU increase persisted in all 12 pairs at +21.8 ms median. Wall time for history was split 6/12 with a paired median of −2.9 ms. In both repeats the extra CPU was more consistent than end-to-end timing. There is no basis for calling encryption a warm speedup. Nor do these samples show a stable large warm penalty at this size.

The D main thread consumed 146.8 ms of CPU from creation to first input. The median gap from draw to input was 274 ms. The posted task waited 218 ms and its execution took 29.1 ms of wall time but only 2.17 ms of thread CPU. The longest gap (678 ms) followed a 139.8 ms history call. The shortest (108 ms) followed a 405.2 ms history call. Command issue again tracked the gap (r = 0.92) and layout did not (r = 0.07). Neither D nor U reported a GC in these 24 visits. D allocated 20.86 MiB versus 27.11 on P. At 10,000, D allocated 44.71 MiB and showed median 324 ms GC time, against 60.18 MiB and 496.5 ms on P. U also allocated 44.70 MiB. The D history call was slower than U in all six 10,000-message pairs, by 138.6 ms at the median. The latest draw was 76 ms later. Against P the D median paired time to first input was +252.5 ms. Keep the largest case open as a risk.

In cold visits the first query took 861.2 ms on D and 1.1 ms on U. D took a paired 498.4 ms more history CPU. The one reversal on first input occurred when D drew 399 ms later but its draw-to-input wait was 445 ms shorter. Across both experiments D drew later and reached the keyboard probe later in 12/12 cold pairs. First input was later in 11/12. This is the strongest evidence for keeping the checked connection alive.

| From Drawer Tap, 4,000 | P | U | D | Paired D Minus U | D Slower |
| --- | ---: | ---: | ---: | ---: | ---: |
| Focused screen and visible marker | 1652.5 | 1604.5 | 1555.5 | −89.5 | 5/12 |
| Active input service | 1665.5 | 1644 | 1618 | −30 | 5/12 |
| Keyboard visible | 2304 | 2257.5 | 2231.5 | −95.5 | 4/12 |
| Dispatch started | 2307.5 | 2266.5 | 2232.5 | −97 | 5/12 |
| First actual X in editor | 2403 | 2428.5 | 2424.5 | −20.5 | 5/12 |
| Checked after dispatch returned | 2573.5 | 2627.5 | 2657.5 | +21 | 6/12 |

The paired actual insertion differences ranged from −272 to +667 ms against U and −564 to +431 ms against P. D minus P median was −32.5 ms. D took median 591 ms from active input service to visible keyboard, 160 ms from dispatch to insertion, then another 205 ms to the final assertion. Returning from the automation call overstated user-visible delay. These values include window transitions and polling. Android delivered the key through the system event path on a software-keyboard-visible emulator. Keyboard suggestion processing, actual taps on an IME key, cold process launch and physical-device display time remain unmeasured.

### Decision

Keep the retained encrypted connection, full ordered reads, validated writes, document connection checks and recovery boundaries. Preserve encrypted preferences as production authority. Leave [migration disabled](../app/src/main/java/org/teslasoft/assistant/app/ChatMigrationStartup.kt). The [test branch was returned to the reviewed tree](https://github.com/SoulPhosphor/speak-gpt/commit/ba1d3ed7b7d90525cd2f6503f3fab5353e750741) after collecting the experiments. All historical test revisions remain addressable.

Encryption materially affects initial opens and has measurable CPU and very large read costs. Removing it would not explain the repeated long waits after messages draw. A better next experiment is to trace main-thread scheduling and RenderThread frame submission around navigation, together with the first editor event and IME transitions. Compare identical full histories, hold preparation constant and verify the actual inserted character. Keep first-open, drawer and 10,000-message results separate. Emulated rendering is too variable to justify changing scrolling, display behavior, backup policy or encryption. Recovery access gaps in the [independent audit](2026-12-30-Data-Loss-and-Recovery.md) also preclude recommending activation.
