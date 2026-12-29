# CI and Instrumentation Speed Audit · December 29, 2026

Read-only audit of [`.github/workflows/android-checks.yml`](../.github/workflows/android-checks.yml), [`.github/scripts/emulator-suite.sh`](../.github/scripts/emulator-suite.sh), [`app/build.gradle`](../app/build.gradle), [`gradle.properties`](../gradle.properties), `app/src/androidTest/`, `tests/`, and 6 completed GitHub Actions runs (`52458446688`, `52422962557`, `52420029339`, `52415106374`, `52407559464`, `52346520220`). Findings only—no code or workflow changes were made, and findings do not add work to the queue without owner approval.

---

## 1. Time Breakdown & Top 10 Slowest Tests

### A. Job-Level Breakdown in [`android-checks.yml`](../.github/workflows/android-checks.yml)

Measured across 6 completed runs (Dec 28–29, 2026):

| Job (`android-checks.yml`) | Line | Typical Duration | Range Across 6 Runs | Primary Cost Drivers |
| --- | --- | ---: | ---: | --- |
| `test` | [L22](../.github/workflows/android-checks.yml#L22) | **~25 min** | 22.0 – 34.0 min | `testDebugUnitTest` (7.4–12.6m), `assembleDebug` w/ R8 (4.9–7.4m), `assembleBeta` w/ R8 (6.5–10.1m), `assembleDebugAndroidTest` (0.9–1.4m), host Whisper C++ test (0.8–1.3m) |
| `recovery-instrumentation` | [L177](../.github/workflows/android-checks.yml#L177) | **52 – 87 min** | 38.5 – 87.0 min | Setup + x86_64 APK build (5.2–7.6m) + **56 sequential `am instrument` invocations (33.1–79.2m)** |
| `hands-free-notification` | [L460](../.github/workflows/android-checks.yml#L460) | **~8.5 min** | 6.3 – 9.1 min | SDK/AVD setup + boot (1.7–2.3m) + **duplicate x86_64 APK build (3.7–6.3m)** for **24–29s** of tests |
| `publish-beta` (`main` push only) | [L586](../.github/workflows/android-checks.yml#L586) | **~0.4 min** | 22 – 26 s | Artifact download + GitHub prerelease update |

**Why runs jumped from ~39m to 52–87m:**
1. PR #392 appended two Phase D readiness marathons—[`ChatOpeningInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L41) and [`StorageCycleInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L92)—at [android-checks.yml:382-383](../.github/workflows/android-checks.yml#L382-L383), adding **+9.5 to +17.6 min**.
2. GitHub `ubuntu-latest` host CPU variance (`EPYC 7763` / `EPYC 9V74` / `Xeon 8573C`, previously recorded in [2026-12-27-Chat-Screen-Performance.md](2026-12-27-Chat-Screen-Performance.md#L145-L148)) creates a **~1.75× swing** across the identical suite (`2,743s` on run `52420029339` vs. `4,752s` on run `52458446688`).

### B. Top 10 Slowest Instrumentation Classes & Bottleneck Methods

Exact timings from `suite-summary.tsv` (median / min–max across 4–7 runs) and per-method `TestRunner: started/finished` logcat timestamps from fast host (`52420029339`) vs. slow host (`52458446688`):

| Rank | Test Class | Class Median (Min–Max) | Dominant Method(s) & Exact Runtime | Share of Class |
| --- | --- | ---: | --- | ---: |
| 1 | [`LargeChatBackupInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L70) (16 tests) | **758s** (716–1,344s) | [`chatSetOverTheOldCeilingBacksUpAndVerifies`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L159): **501–938s**; [`databaseInterruptionsAndRollbackKeepExactContent`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L307): 85–140s | **67–70%** |
| 2 | [`StorageCycleInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L92) (1 test) | **684s** (372–738s) | [`migrationAndBothRestoreTargetsPreserveOriginals`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L380): **371–735s** | **100%** |
| 3 | [`ChatOpeningInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L41) (1 test) | **299s** (198–321s) | [`compareMatchedReopensAndOfflineWrites`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L140): **177–280s** (+ 21–41s Android framework restart) | **100%** |
| 4 | [`Step2RecallInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L48) (16 tests) | **263s** (246–466s) | [`realAndroidModelReferenceAndMeasuredSectionLatency`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L393): **239–416s** (other 15 tests total ~22–34s) | **92–93%** |
| 5 | [`PassageEmbeddingInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/conversation/index/PassageEmbeddingInstrumentedTest.kt#L35) (9 tests) | **221s** (209–400s) | [`theRealModelMakesTheVectorsThroughTheQueueAndNeverCutsAnInput`](../app/src/androidTest/java/org/teslasoft/assistant/conversation/index/PassageEmbeddingInstrumentedTest.kt#L267): **215–394s** (other 8 tests: 0.3–1.1s each) | **98.6%** |
| 6 | [`LocalWhisperWorkingMemoryInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L58) (5 tests) | **136s** (130–282s) | [`recordedSpeechThroughTimedWindowsAndWholeTurn`](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L234): **76–157s**; [`theWorkingStateIsFreedAfterEveryTranscriptionIncludingAStoppedOne`](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L63): **54–116s** | **97%** |
| 7 | [`LiveConversationRecallInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LiveConversationRecallInstrumentedTest.kt#L87) (5 tests) | **97s** (92–144s) | [`aColdModelAfterARestartNeverDelaysTheSendAndALongChatIsRecalledWithinItsTime`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LiveConversationRecallInstrumentedTest.kt#L544): **46–79s**; `editedHiddenAndDeletedMessages...`: 21–26s | **50–55%** |
| 8 | [`LargePostDisplayInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LargePostDisplayInstrumentedTest.kt#L63) (8 tests) | **91s** (62–127s) | [`nearLimitPostsAndEquivalentShortRowsSurviveSwitchAndReopen`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LargePostDisplayInstrumentedTest.kt#L421): **39s+**; [`boundaryAndFormattedPostsRecycleBetweenShortTurns`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LargePostDisplayInstrumentedTest.kt#L699): **20s+** | **66%** |
| 9 | [`ChatStorageFoundationsInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/chatstore/ChatStorageFoundationsInstrumentedTest.kt#L64) (31 tests) | **44s** (41–74s) | `migrationRestartsOnEitherSideOfAuthorityCommit`: 8–14s; `interruptedMigrationReopensAndRechecksEveryRecord`: 7–11s | Spread across 31 tests |
| 10 | [`EditableDocumentStoreTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/documents/EditableDocumentStoreTest.kt#L36) (14 tests) | **39s** (34–64s) | [`typePauseChooseHeadingSaveAndReopenBeforeFirstMessage`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/documents/EditableDocumentStoreTest.kt#L202): 13–18s; `pendingDocumentCanBeDiscarded...`: 6–13s | 34% |

- **Concentration:** The **Top 3 classes alone** (`LargeChatBackup`, `StorageCycle`, `ChatOpening`) consume **1,741s median / 2,403s max (~50–56% of the entire 56-invocation suite)**, and the **Top 8 classes consume ~86%** of all instrumentation time.
- **Hidden JVM `test` job bottleneck:** In `jvm-test-results` (run `52458446688`, 729 classes / 5,497 tests, `356.0s` summed suite time), **3 Gemma tokenizer tests consume 259.4s (73% of all unit-test execution)**: [`PassageEmbeddingGemmaTest`](../app/src/test/java/org/teslasoft/assistant/conversation/index/PassageEmbeddingGemmaTest.kt#L23) (**179.1s**, 2 tests), [`PassageSearchTextGemmaTest`](../app/src/test/java/org/teslasoft/assistant/conversation/index/PassageSearchTextGemmaTest.kt#L26) (**57.7s**, 1 test), and [`ScannerQueryWindowsGemmaTest`](../app/src/test/java/org/teslasoft/assistant/preferences/memory/matching/ScannerQueryWindowsGemmaTest.kt#L31) (**22.6s**, 3 tests).

---

## 2. Emulator & Runner Bottlenecks

### A. KVM Hardware Acceleration
- **KVM is enabled and active.** [`emulator-suite.sh:111`](../.github/scripts/emulator-suite.sh#L111) runs `sudo chmod 666 /dev/kvm`, and `recovery-emulator.log` confirms `Boot completed in 37179 ms` (total boot step: **31–43s** on Android 15, **42–61s** on Android 16).
- **Remaining emulator drag:** [`emulator-suite.sh:84-87`](../.github/scripts/emulator-suite.sh#L84-L87) launches QEMU with `-gpu swiftshader_indirect` (CPU Vulkan/GLES rendering) and no explicit `-cores`/`-memory`/`-no-snapshot-save`/`-no-metrics` tuning. Diagnostics (`state.txt`) show `qemu-system-x86_64-headless` at **147–175% CPU** and host load average **4.74** on 4-vCPU runners, contending with SQLCipher, ONNX, and Whisper CPU workloads.

### B. Setup / Build / Caching vs. Actual Test Execution

| Phase | `recovery-instrumentation` | `hands-free-notification` | `test` |
| --- | ---: | ---: | ---: |
| Gradle/Robolectric library cache restore | 8–12s | 8–14s | 14–21s |
| Android SDK + uncached `sdkmanager` (emulator, image, NDK r26d, CMake 3.22) | **56–76s** | **55–92s** | 22–36s |
| AVD create + cold boot (`-wipe-data`) | **31–43s** | **42–61s** | — |
| APK build (Gradle + CMake native + R8 where enabled) | **3.3–5.8 min** (x86_64, no R8) | **3.7–6.3 min** (identical x86_64 build!) | **12.3–18.9 min** (arm64 Debug w/ R8 + Beta w/ R8 + androidTest) |
| APK install + model staging (EmbeddingGemma q4 + Whisper) | 5–9s | 1–2s | — |
| **Actual test execution** | **33.1–79.2 min** | **24–29s** (**~5%** of job!) | **8.4–13.9 min** (JVM + native Whisper) |

**Build & Caching Gaps:**
1. **Duplicate x86_64 APK builds:** [android-checks.yml:251-255](../.github/workflows/android-checks.yml#L251-L255) and [android-checks.yml:536-540](../.github/workflows/android-checks.yml#L536-L540) compile the exact same `x86_64` debug + androidTest APKs twice (~4–6 min wasted per run, and would multiply across shards unless factored into one shared build job).
2. **R8 runs twice on every PR inside `test`:** [app/build.gradle:145-158](../app/build.gradle#L145-L158) sets `minifyEnabled true` and `shrinkResources true` for both `debug` (when `instrumentationAbi == null`) and `beta`. That costs **4.9–7.4 min (`assembleDebug`) + 6.5–10.1 min (`assembleBeta`) = 11.4–17.5 min** on every PR, even though Beta is only published on `push` to `main`.
3. **4 cold Gradle JVMs + single-worker tests + no Gradle build cache:** [android-checks.yml:112-134](../.github/workflows/android-checks.yml#L112-L134) runs 4 separate `./gradlew --no-daemon` commands (`testDebugUnitTest --max-workers=1`, `assembleDebug`, `assembleBeta`, `assembleDebugAndroidTest`), and [`gradle.properties`](../gradle.properties) does not enable `org.gradle.caching=true`.
4. **Uncached SDK/NDK/system-image downloads:** `sdkmanager --install` re-downloads NDK r26d, CMake 3.22, emulator, and API 35/36.1 x86_64 system images on every job (45–85s each).

### C. Android Test Orchestrator (`clearPackageData`) & Per-Invocation Overhead
- **Android Test Orchestrator is NOT configured** (zero occurrences in [`app/build.gradle`](../app/build.gradle), [`gradle.properties`](../gradle.properties), or `.github/`).
- **What runs instead:** [`emulator-suite.sh:392`](../.github/scripts/emulator-suite.sh#L392) spawns **56 separate `adb shell am instrument -w -r -e class ...` processes** (one per entry in [android-checks.yml:328-383](../.github/workflows/android-checks.yml#L328-L383)), wrapping each in 3 `device_healthy` adb probes, `adb logcat -c`, a fresh app/runner VM launch, and a full `adb logcat -d -v threadtime` dump.
- **Quantified overhead (`suite-summary.tsv` wall seconds minus JUnit `Time:`):**
  - **Per-class invocation overhead:** **~1.3–1.9s/class**, totaling **~70s** (fast host `52420029339`) to **~102s** (slow host `52458446688`) across 55 classes. **This is minor (~2–3% of suite runtime)—not the cause of 42–84 min runs.**
  - **Framework/zygote reboot for Phase D benchmarks:** [`prepare_storage_rehearsal()`](../.github/scripts/emulator-suite.sh#L301-L327) runs `adb root` → `setprop dalvik.vm.heapgrowthlimit 256m` → `adb shell stop && adb shell start` → `pm clear`, adding **21–41s** before `ChatOpeningInstrumentedTest`.
  - **Flaky `adb logcat -d` disconnects:** In 4 of 6 runs (`recovery-events.txt`), `adb logcat -d` after a class dropped `adbd` offline (`could not save its logcat`), triggering `recover_emulator` reconnects (and hitting `MAX_RECOVERIES=2` in run `52415106374`).

---

## 3. Fixture & Duplication Bloat

1. **77+ MiB synthetic chat sets rebuilt & re-verified 14× across two marathon classes (~18–28 min total):**
   - [`LargeChatBackupInstrumentedTest.chatSetOverTheOldCeilingBacksUpAndVerifies`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L159-L249) (**501–938s**): Seeds 36 chats × 20 × ~100 KB (+ one 3.6 MB message) = **77.45 MiB** into `EncryptedSharedPreferences`, then executes **7 full 77.45 MiB passes sequentially**: (1) `PortableRecoveryWriter.createPackage` + decode/extract/scan/validate; (2) `ChatDatabaseRestoreStage.build` + 720-message comparison; (3–4) [`ChatDatabaseRecoveryChecks.largeRoundTrip`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatDatabaseRecoveryChecks.kt#L72-L91) running full SQLCipher restore + compare **twice** (`REPLACE` and `MERGE`); (5) [`LegacyRecoveryChecks.exercise`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LegacyRecoveryChecks.kt#L115-L217) running full `ChatMigrationStage` + compare; (6–7) `LegacyRecoveryChecks` running full encrypted-prefs restore, per-chat [`publishedValues()`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LegacyRecoveryChecks.kt#L31-L46) (copying and opening a brand-new `EncryptedSharedPreferences` XML per chat), and rollback **twice** (`REPLACE` and `MERGE`).
   - [`StorageCycleInstrumentedTest.migrationAndBothRestoreTargetsPreserveOriginals`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L92-L436) (**372–738s**): **Rebuilds a second >64 MiB fixture from scratch** (`37 chats`, 34 × 16 × 132 KB ≈ **72+ MiB**, [L96](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L96), [L148-L183](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L148-L183)) and runs **7 more full >64 MiB passes** (`legacy_backup` → `ChatMigration` + compare → `interruptedCapture` → `database_backup` → `pre_migration_restore` → `clean_database_restore` → `existing_preferences_restore`). Also **duplicates v1/v2/v3 format tests** ([`olderPackages`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L328-L354)) already verified by [`LargeChatBackupInstrumentedTest.stageReadsAllFormatsIncludingSplitMessagesAndRejectsTruncation`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L319-L344) (which itself builds a 1.1 MB message × 3 formats × both DB & legacy = 25–48s).
2. **Phase D latency benchmark running 34 `ChatActivity` launches per PR (~3.3–5.4 min):**
   - [`ChatOpeningInstrumentedTest.compareMatchedReopensAndOfflineWrites`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L140-L199) (**198–321s**) is an A/B latency benchmark (`storage_d` status telemetry), not a functional regression test: seeds up to 4,000 messages, migrates, and launches `ChatActivity` **34 times** (`2 warmups + 4 rounds × 4 cases × 2 authorities`), calling `Runtime.getRuntime().gc()` before every launch ([L102](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L102)) and waiting for search indexing between every switch.
3. **Production $O(N^2)$ BPE tokenizer bug blowing up BOTH instrumentation & JVM tests (~7–11 min combined):**
   - [`HfTokenizer.BpeModel.encodePiece`](../app/src/main/java/org/teslasoft/assistant/preferences/memory/librarian/HfTokenizer.kt#L129-L147) runs a naive $O(N^2)$ merge loop allocating `symbols[i] + " " + symbols[i + 1]` on every inner pair check, while [`Metaspace`](../app/src/main/java/org/teslasoft/assistant/preferences/memory/librarian/HfTokenizer.kt#L258) passes multi-thousand-codepoint inputs as one piece.
   - In [`PassageEmbeddingInstrumentedTest.theRealModelMakesTheVectorsThroughTheQueueAndNeverCutsAnInput`](../app/src/androidTest/java/org/teslasoft/assistant/conversation/index/PassageEmbeddingInstrumentedTest.kt#L306-L309), `"word ".repeat(3_000)` (15,000 chars) is tokenized **twice**, triggering **565+ consecutive 45 MB GC cycles (~25 GB allocation churn)** in logcat and burning **215–394s** (98.6% of class runtime) just to assert `InputTooLongException`.
   - The identical loop causes [`PassageEmbeddingGemmaTest`](../app/src/test/java/org/teslasoft/assistant/conversation/index/PassageEmbeddingGemmaTest.kt#L73-L75) (`"x7".repeat(6_000)`, CJK `repeat(300)`), [`PassageSearchTextGemmaTest`](../app/src/test/java/org/teslasoft/assistant/conversation/index/PassageSearchTextGemmaTest.kt#L46-L48), and [`ScannerQueryWindowsGemmaTest`](../app/src/test/java/org/teslasoft/assistant/preferences/memory/matching/ScannerQueryWindowsGemmaTest.kt#L31) to burn **259.4s (73%) of `testDebugUnitTest`**.
4. **Measurement-only ONNX evaluation sweeps & 4× 200 MB model copying (~5–9 min):**
   - [`Step2RecallInstrumentedTest.realAndroidModelReferenceAndMeasuredSectionLatency`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L393-L461) (**239–416s**) runs real 300M-param EmbeddingGemma CPU inference over **4 full datasets**, including [`recordAndroidSimilarities`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L470-L532) on `recall_carryover_set` and `recall_carryover_holdout`, whose docstring states: *"Measurement only... It decides nothing and checks no result."*
   - [`RecallEvaluationInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/conversation/recall/RecallEvaluationInstrumentedTest.kt#L84-L157) (**37–72s**) runs a full tuning sweep (`RecallTuningCandidates.all`) to emit `recall-step14-report.json` (*"Quality is measured, not asserted"*).
   - [`LiveConversationRecallInstrumentedTest.aColdModelAfterARestart...`](../app/src/androidTest/java/org/teslasoft/assistant/ui/activities/LiveConversationRecallInstrumentedTest.kt#L544-L584) (**46–79s**) indexes 122 messages on CPU and runs `measurePrepare` **10× (`2 × repeat(5)`) with `System.gc()`** purely for `live-recall-report.json`.
   - Four separate test classes each copy the ~200 MB `step2-model` files into private temp directories (and `Step2Recall` re-SHA-256 hashes them even though [android-checks.yml:286-290](../.github/workflows/android-checks.yml#L286-L290) already verified device hashes).
5. **Duplicate Whisper & uninvoked `androidTest` coverage:**
   - [`LocalWhisperWorkingMemoryInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L63-L146) (**130–282s**) runs **10+ CPU neural decodes** (`TURNS = 4` + 2× clip + 3× 35s clip), overlapping with the host C++ `whisper_continuity_equivalence_test` ([android-checks.yml:90-106](../.github/workflows/android-checks.yml#L90-L106), 50–79s). Reducing `TURNS` from `4` to `2` still proves peak build, post-turn release, and zero turn-to-turn growth while cutting ~25–30% off that method.
   - 11 compiled `androidTest` classes (58 `@Test` methods, e.g., `ConversationPolicyStorageInstrumentedTest`, `ChatDeletionRecoveryInstrumentedTest`, `MemoryProvenanceInstrumentedTest`, `GeneratedImageCatalogInstrumentedTest`) are **never invoked** in [`android-checks.yml`](../.github/workflows/android-checks.yml).

---

## 4. Tests That Belong in Fast JVM Unit Tests (`app/src/test/` or Robolectric)

The repo already configures `org.robolectric:robolectric:4.16` and `unitTests.includeAndroidResources = true` ([app/build.gradle:55,286](../app/build.gradle#L55)). These emulator classes do **not** require SQLCipher JNI, ONNX JNI, Whisper JNI, MLKit/PDF rendering, or real Android FGS/KeyStore behavior and can run in milliseconds on JVM/Robolectric:

| `androidTest` Class (or Methods) | Current CI Time | Why It Belongs in `app/src/test/` (JVM / Robolectric) |
| --- | ---: | --- |
| [`ConversationIndexingIconInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/conversationindex/ConversationIndexingIconInstrumentedTest.kt#L36) (4 tests) | 15–21s | Pure `ImageButton` + `MutableStateFlow` + fake `IndexingControls` + dialog string assertions; zero DB/ONNX. |
| [`MemoryTokenMeterTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/widgets/MemoryTokenMeterTest.kt#L20) (4 tests) | 7–14s | Custom `View` + reflection-injected fake `measure` lambda; zero ONNX or storage. |
| [`PromptLibrarySearchInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/util/PromptLibrarySearchInstrumentedTest.kt#L19) (2 tests) | 4–10s | `ActivityScenario` + `recreate()` + `LayoutInflater` across 5 XML layouts; standard Robolectric UI contract. |
| [`ParallelResponseUiInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/chat/parallel/ParallelResponseUiInstrumentedTest.kt#L34) (6 tests) | 4–9s | `LayoutInflater`, `BackgroundColorSpan`, `TextView`, `MaterialSwitch` + plain `SharedPreferences`. |
| [`SummarizerResultTrackingInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/util/summarizer/SummarizerResultTrackingInstrumentedTest.kt#L30) (5 tests) | 1–3s | Plain `SharedPreferences` (`summarizer_run_records`), JSON, and `SummarizerController` state transitions with injected `sectionRequestForTest`. |
| [`CompanionBackupExporterImageValidationInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/companion/CompanionBackupExporterImageValidationInstrumentedTest.kt#L30) (3 tests) | 1–2s | Plain `SharedPreferences` (`personas`), `File`, SHA-256, `ZipFile`; zero encryption/SQLCipher. |
| [`ConversationPolicyStorageInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/ConversationPolicyStorageInstrumentedTest.kt#L36) (3 tests) | uninvoked | Plain `SharedPreferences` default & round-trip getter/setter checks. |
| [`PdfAttachmentStoreInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/includes/PdfAttachmentStoreInstrumentedTest.kt#L22) (3–5 tests) | 1–2s | Content-addressed file hashing, ref-counted deletion, header-offset validation, staged tree swap (replace `PdfTestDocuments` with a static minimal PDF byte fixture). |
| [`ParallelPreparationInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/ui/chat/parallel/ParallelPreparationInstrumentedTest.kt#L24) (1 test) | 1–2s | Pure JSON prompt-layer freezing, routing, and credential exclusion; only touches `SecurePrefs` for setup (injectable/Robolectric). |
| **Partial splits inside heavy classes:** | | |
| • `LocalWhisperWorkingMemoryInstrumentedTest` ([L186-L232](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L186-L232), [L296-L331](../app/src/androidTest/java/org/teslasoft/assistant/stt/LocalWhisperWorkingMemoryInstrumentedTest.kt#L296-L331)) | 4–8s | 3 of 5 tests (`retryNeverTakesOver...`, `failedRetryReturns...`, `punctuationGuidanceToggle...`) touch zero Whisper JNI. |
| • `Step2RecallInstrumentedTest.resourcesRenderSingularPlural...` ([L686-L692](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L686-L692)) | ~1s | Pure Android string/plural resource formatting. |

**Must stay on emulator:** SQLCipher DB tests (`ChatStore`, `ChatStorageFoundations`, `MemoryStore`, `ConversationIndexStore`, `EditableDocumentStore`, `DirectDatabaseRestore`, `EncryptedLogStorage`), real `AndroidKeyStore`/`EncryptedSharedPreferences` recovery (`LargeChatBackup`, `PortableRecoveryMatrix`, `ResponseGroupStorage`), ONNX Android JNI parity/smoke (`Step2Recall` reference check, `PassageEmbedding` smoke, `LiveConversationRecall`), Whisper Android JNI (`LocalWhisperWorkingMemory`), MLKit OCR + `PdfRenderer` (`PdfFallbackExtractor`), Android 15/16 FGS/notification contracts (`DataSyncTimeout`, `RestoreServiceStart`, `HandsFreeNotification`), and real RecyclerView/layout/TTS display checks (`LargePostDisplay`).

---

## 5. Concrete Speedup Plan (Before vs. After Estimates)

### A. Path-Gating That Respects Branch Protection (Job-Level `if:`)

Do **not** use workflow-level `on.pull_request.paths:` (skipped workflows never post check runs, deadlocking required checks). Instead, add a ~5-second `changes` job using `git diff --name-only` (or `dorny/paths-filter@v3`) and gate heavy jobs with a **job-level `if:`**—GitHub treats jobs skipped via job-level `if:` as **satisfied** for required status checks:

```yaml
jobs:
  changes:
    runs-on: ubuntu-latest
    outputs:
      run_emulator: ${{ steps.filter.outputs.run_emulator }}
      run_hands_free: ${{ steps.filter.outputs.run_hands_free }}
      run_native_whisper: ${{ steps.filter.outputs.run_native_whisper }}
      run_beta_r8: ${{ steps.filter.outputs.run_beta_r8 }}
    steps:
      - uses: actions/checkout@v4
        with: { fetch-depth: 0 }
      - id: filter
        run: |
          if [ "${{ github.event_name }}" != "pull_request" ]; then
            echo "run_emulator=true" >> "$GITHUB_OUTPUT"
            echo "run_hands_free=true" >> "$GITHUB_OUTPUT"
            echo "run_native_whisper=true" >> "$GITHUB_OUTPUT"
            echo "run_beta_r8=true" >> "$GITHUB_OUTPUT"
            exit 0
          fi
          FILES=$(git diff --name-only "${{ github.event.pull_request.base.sha }}...${{ github.sha }}")
          match() { grep -Eq "$1" <<<"$FILES" && echo true || echo false; }
          # Any storage, backup, memory, recall, indexing, voice, service, native, manifest, or build change
          EMU_RE='^(app/build\.gradle|build\.gradle|settings\.gradle|gradle\.properties|app/src/main/AndroidManifest\.xml|app/src/main/cpp/|app/src/androidTest/|\.github/|app/src/main/java/org/teslasoft/assistant/(preferences|conversation|service|stt|runtime|app|util/summarizer)/|app/src/main/java/org/teslasoft/assistant/ui/(activities/Chat|activities/memory|chat/parallel|conversationindex)/)'
          HF_RE='^(app/build\.gradle|app/src/main/AndroidManifest\.xml|app/src/main/java/org/teslasoft/assistant/(service|stt|ui/activities/ChatSession|ui/activities/HandsFree)|app/src/androidTest/.*/HandsFreeNotification)'
          CPP_RE='^(app/src/main/cpp/|app/src/test/cpp/|app/src/main/java/org/teslasoft/assistant/stt/|app/build\.gradle)'
          R8_RE='^(app/build\.gradle|app/proguard-rules\.pro|app/src/main/AndroidManifest\.xml|app/src/beta/)'
          echo "run_emulator=$(match "$EMU_RE")" >> "$GITHUB_OUTPUT"
          echo "run_hands_free=$(match "$HF_RE")" >> "$GITHUB_OUTPUT"
          echo "run_native_whisper=$(match "$CPP_RE")" >> "$GITHUB_OUTPUT"
          echo "run_beta_r8=$(match "$R8_RE")" >> "$GITHUB_OUTPUT"
```

- **`publish-beta` safety:** Because `publish-beta` ([android-checks.yml:590-594](../.github/workflows/android-checks.yml#L590-L594)) uses `needs: [test, recovery-instrumentation, hands-free-notification]`, on `push` to `main` `changes` emits `true` for all gates so `publish-beta` still requires every suite to pass before publishing.
- **How UI / theme / non-storage PRs reach <10–12 min:** Skipping `recovery-instrumentation` and `hands-free-notification` alone still leaves `test` at **22–34 min** unless four fixes land inside `test`:
  1. **Fix `HfTokenizer.BpeModel.encodePiece` $O(N^2)$ loop** (priority queue + doubly-linked list) → cuts `testDebugUnitTest` by **~4 min** (259s → <5s).
  2. **Gate `assembleBeta` (R8, 6.5–10.1m) & R8 on PR `assembleDebug` (5–7.4m)** to `main` pushes + `run_beta_r8 == 'true'` PRs (compile unminified `assembleDebug` + `assembleDebugAndroidTest` on routine PRs) → saves **~10–14 min**.
  3. **Keep the Gradle daemon alive within the job** (instead of 4× `--no-daemon`) + raise `--max-workers=1` → `--max-workers=2` + enable `org.gradle.caching=true` → saves **~2–4 min**.
  4. **Gate host C++ `whisper_continuity_equivalence_test`** (50–79s) on `run_native_whisper == 'true'`.
  - **Result for UI/theme/non-storage PRs:** `test` drops from **22–34 min → ~7–10 min** (end-to-end PR wall clock: **~8–11 min**, down from **81–87 min** on color-theme PR #394).

### B. Separate Heavy Stress / Benchmark Marathons into `workflow_dispatch`

Create `.github/workflows/storage-readiness-benchmarks.yml` triggered by `workflow_dispatch` (and optional nightly `schedule`), moving these non-PR marathon/measurement suites out of `android-checks.yml`:

1. [`StorageCycleInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/StorageCycleInstrumentedTest.kt#L92) (**372–738s**) — Phase D >64 MiB migration/restore marathon.
2. [`ChatOpeningInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/ChatOpeningInstrumentedTest.kt#L41) (**198–321s** + 21–41s zygote restart) — Phase D 34-launch latency benchmark.
3. [`LargeChatBackupInstrumentedTest#chatSetOverTheOldCeilingBacksUpAndVerifies`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/backup/LargeChatBackupInstrumentedTest.kt#L159) (**501–938s**) — keep a **compact ~4–8 MiB round-trip + all 15 non-marathon recovery methods** on PRs, and run the 77.45 MiB >64 MiB ceiling proof in the manual/nightly workflow.
4. Measurement-only ONNX sweeps: [`recordAndroidSimilarities`](../app/src/androidTest/java/org/teslasoft/assistant/preferences/memory/Step2RecallInstrumentedTest.kt#L475) (`recall_carryover_set` + `recall_carryover_holdout`), [`RecallEvaluationInstrumentedTest`](../app/src/androidTest/java/org/teslasoft/assistant/conversation/recall/RecallEvaluationInstrumentedTest.kt#L62) (`37–72s`), and the 10× `measurePrepare` benchmark loop in `LiveConversationRecallInstrumentedTest`.

> **Data-safety coverage preserved on every storage PR:** Every real SQLCipher migration, rollback, interruption, corruption, key-lock, PDF/asset closure, legacy-pref restore, and v1/v2/v3 format check still runs automatically on every storage PR—only the 72–77 MiB size-scale repetitions and pure latency/similarity telemetry move to manual/nightly runs.

### C. Shared APK Build + Runtime-Balanced 3-Shard Matrix for Storage/Core PRs (~15–22 min)

1. **`build-x86-apks` job** (`if: needs.changes.outputs.run_emulator == 'true' || needs.changes.outputs.run_hands_free == 'true'`): Runs in parallel with `test`, builds `x86_64` `assembleDebug assembleDebugAndroidTest` **once** (**~3.5–5.5 min**), uploads `x86-test-apks` artifact. Both `hands-free-notification` (drops from **6.3–9.1m → ~2.5m**) and all instrumentation shards download the prebuilt APKs instead of rebuilding them.
2. **Cache Android SDK/system-image/NDK** (`actions/cache@v4` keyed on image tag), pass `-no-metrics -no-snapshot-save` to the emulator, and dump `adb logcat -d` only on test failure (avoiding the 56× full logcat dumps that trigger `adbd` offline disconnects).
3. **3 Runtime-Balanced Shards** (`strategy.matrix.shard: [storage, ai-recall, ui-voice-services]`, gated by `if: needs.changes.outputs.run_emulator == 'true'`):

| Shard | Assigned Classes | Est. Test Exec (Fast–Slow Host, Before `HfTokenizer` Fix) | Est. Test Exec (After `HfTokenizer` Fix) | Est. Shard Total (incl. ~2m boot/install) |
| --- | --- | ---: | ---: | ---: |
| **`storage`** | `LargeChatBackupInstrumentedTest` (15 methods + compact ~4–8 MiB round-trip), `ChatStorageFoundations`, `EditableDocumentStoreTest`, `DirectDatabaseRestore`, `ChatStore`, `ResponseGroupStorage`, `GeneratedImageCatalogRecovery`, `PortableRecoveryMatrix`, `EncryptedLogStorage` | ~6.5–11.5 min | ~6.5–11.5 min | **~9–14 min** |
| **`ai-recall`** | `Step2Recall` (core parity, w/o carryover measurement-only), `PassageEmbedding`, `LiveConversationRecall`, `ConversationIndexingService`, `PendingPairReview`, `ConversationIndexSettings`, `PendingReview`, `RuleBooks`, + remaining memory/index classes | ~9.5–16.0 min *(use 4th shard if `HfTokenizer` not fixed first)* | ~5.0–8.5 min | **~7–11 min** *(~12–18m pre-fix)* |
| **`ui-voice-services`** | `LocalWhisperWorkingMemory` (`TURNS=2`), `LargePostDisplay`, `ChatSessionContinuity` + `QueuedTurnProcess`, `ParallelController`, `PdfFallbackExtractor`, `ChatMessageDelete`, `DataSyncTimeout`, `PendingReviewUi`, `StreamingReplySave`, `RestoreServiceStart`, `ParallelUsageScreen`, `AllocationFootprint`, `ReplyHandOff` *(after moving JVM/Robolectric tests to `app/src/test/`)* | ~5.5–9.5 min | ~5.5–9.5 min | **~8–12 min** |

- **End-to-end Storage PR wall clock:** `changes` (0.1m) → `build-x86-apks` (~4.5m) → parallel 3-shard emulator matrix (~9–14m) = **~14–19 min** (or **~17–23 min** on slow hosts before the `HfTokenizer` fix), down from **52–87 min**.

---

## Summary Table (Before vs. After)

| Area | Current State (Measured) | Root Cause | Recommended Fix | Estimated After |
| --- | --- | --- | --- | --- |
| **UI / Theme / Non-Storage PR** | **52 – 87 min** (e.g., #394 Color Themes: 81m PR / 87m main) | Runs full 56-class emulator suite + dual R8 builds (`debug` & `beta`) + 4m BPE unit-test churn | Job-level `if:` path-gating (`changes` job) + skip PR R8/Beta + fix `HfTokenizer` $O(N^2)$ + keep Gradle daemon | **~8 – 11 min** (**-85%**) |
| **Storage / Core PR** | **52 – 87 min** | 3 sequential >64 MiB / 34-launch Phase D marathons (18–33m) + 1 unsharded emulator + `HfTokenizer` $O(N^2)$ (3.6–6.6m) | Move 3 Phase D marathons + measurement-only sweeps to `workflow_dispatch`; build x86_64 APKs once; 3-shard runtime-balanced matrix | **~14 – 22 min** (**-70%**) |
| **`test` Job (JVM + APKs)** | **22 – 34 min** | `HfTokenizer` $O(N^2)$ (259s = 73% of unit tests), `--max-workers=1`, 4× `--no-daemon`, dual R8 (`assembleDebug` + `assembleBeta` = 11–18m) | $O(N \log N)$ BPE merge, `--max-workers=2`, single daemon + `org.gradle.caching=true`, Beta/R8 only on `main` or R8-touching PRs | **~7 – 10 min** (PR) / **~14 – 18 min** (`main`) |
| **`hands-free-notification`** | **6.3 – 9.1 min** (24–29s tests) | Rebuilds identical x86_64 APKs from scratch (3.7–6.3m) on every PR | Reuse `build-x86-apks` artifact + path-gate to notification/service/voice changes | **0 min** (skipped on unrelated PRs) / **~2.5 min** (when triggered) |
| **Emulator & Orchestrator Overhead** | KVM **ON** (31–43s boot); Orchestrator **OFF**; ~1.5–2.4m wrapper + 21–41s zygote reboot | 56× `am instrument` + 56× `adb logcat -d` (causes `adbd` offline retries in 4/6 runs) + Phase D `adb stop/start` | Dump logcat only on failure; move Phase D zygote-reboot tests to manual workflow; cache SDK/AVD image | Saves **~1.5 – 3 min** & eliminates `adbd` flakes |
| **JVM-Movable `androidTest`** | **9 classes + 4 partial methods** (~45–80s + launch overhead) | Pure UI/Robolectric, plain `SharedPreferences`, JSON/ZIP tests running on emulator | Move to `app/src/test/` under existing Robolectric 4.16 | **<2s** on JVM |
| **Heavy Stress / Benchmarks** | **~22 – 38 min** per PR | `LargeChatBackup#chatSetOverTheOldCeiling` (501–938s), `StorageCycle` (372–738s), `ChatOpening` (198–321s), ONNX carryover/Step14 telemetry sweeps | Dedicated `workflow_dispatch` (+ optional nightly) workflow; keep compact ~4–8 MiB round-trip + all functional recovery tests on PRs | **0 min** on PRs; full coverage on demand / nightly |

---

## Automatic vs. Manual Execution Matrix

| Tier | Trigger & Gating Mechanism | What Runs | Target Wall Time | Data-Safety & Release Guarantee |
| --- | --- | --- | ---: | --- |
| **1. Always-On Fast PR Checks** | Every `pull_request` and `push` to `main` (never skipped) | • `changes` path-classifier job<br>• Full JVM + Robolectric `testDebugUnitTest` (5,497+ tests, including the 9 migrated `androidTest` classes & 4 partial splits)<br>• Native Whisper ownership unit test (`loaded_whisper_model_test` w/ ASan/UBSan, ~10s)<br>• `assembleDebug` (unminified on routine PRs) + `assembleDebugAndroidTest` compile check<br>• `assembleBeta` + R8 + side-by-side Beta identity verification on `push` to `main` (and PRs touching Gradle/ProGuard/Manifest/Beta) | **~7 – 10 min** on routine PRs (**~14 – 18 min** on `main`) | Catches Kotlin/Java/XML/resource/compile regressions, Robolectric UI contracts, and AndroidTest bit-rot on every commit without booting an emulator. |
| **2. Path-Gated + Sharded Emulator Tests (Automatic)** | Automatic on `pull_request` via job-level `if:` when relevant paths change (skipped cleanly for branch protection on unrelated PRs); **always runs on `push` to `main`** before `publish-beta` | • `build-x86-apks` (builds `x86_64` APKs once and uploads artifact)<br>• **Shard `storage`:** `LargeChatBackup` (15 recovery methods + compact ~4–8 MiB round-trip), `ChatStorageFoundations`, `EditableDocumentStoreTest`, `DirectDatabaseRestore`, `ChatStore`, `ResponseGroupStorage`, `GeneratedImageCatalogRecovery`, `PortableRecoveryMatrix`, `EncryptedLogStorage`<br>• **Shard `ai-recall`:** `Step2Recall` (core parity, without measurement-only carryover sweeps), `PassageEmbedding`, `LiveConversationRecall` (functional assertions, without 10× benchmark loop), `ConversationIndexingService`, `PendingPairReview`, `ConversationIndexSettings`, `PendingReview`, `RuleBooks`, and remaining memory/index tests<br>• **Shard `ui-voice-services`:** `LocalWhisperWorkingMemory` (`TURNS=2`), `LargePostDisplay`, `ChatSessionContinuity` + `QueuedTurnProcess`, `ParallelController`, `PdfFallbackExtractor`, `ChatMessageDelete`, `DataSyncTimeout`, `PendingReviewUi`, `StreamingReplySave`, `RestoreServiceStart`, `ParallelUsageScreen`, `AllocationFootprint`, `ReplyHandOff`<br>• **`hands-free-notification` (Android 16):** gated on service/voice/notification/manifest paths; reuses `build-x86-apks` artifact<br>• Host C++ `whisper_continuity_equivalence_test`: gated on `cpp/` & `stt/` paths | **~14 – 22 min** end-to-end when triggered (**~2.5 min** for `hands-free-notification`) | Preserves 100% of real SQLCipher, `AndroidKeyStore`, `EncryptedSharedPreferences`, ONNX JNI, Whisper JNI, MLKit/PDF, and Android 15/16 FGS functional coverage on every relevant PR and every `main` merge/Beta publish. |
| **3. Manual-Only Stress Marathons & Benchmarks** | `workflow_dispatch` in dedicated `.github/workflows/storage-readiness-benchmarks.yml` (plus optional nightly `schedule`; never blocks PRs) | • `StorageCycleInstrumentedTest` (72+ MiB 7-pass Phase D migration/backup/restore marathon, 372–738s)<br>• `ChatOpeningInstrumentedTest` (Phase D 34-launch `ChatActivity` latency benchmark + 256m zygote restart, 198–321s)<br>• `LargeChatBackupInstrumentedTest#chatSetOverTheOldCeilingBacksUpAndVerifies` (77.45 MiB >64 MiB ceiling 7-pass stress proof, 501–938s)<br>• Measurement-only ONNX sweeps: `Step2RecallInstrumentedTest` `recordAndroidSimilarities` (`recall_carryover_set` + `recall_carryover_holdout`), `RecallEvaluationInstrumentedTest` (`recall-step14-report.json` tuning sweep, 37–72s), and `LiveConversationRecallInstrumentedTest` 10× `measurePrepare` telemetry loop<br>• Existing hardware-only [`sqlcipher-arm64-upgrade.yml`](../.github/workflows/sqlcipher-arm64-upgrade.yml) (self-hosted arm64 device proof) | **~25 – 45 min** on demand / nightly | Retains full >64 MiB ceiling verification, 256 MB heap-pressure rehearsals, latency benchmarks, and ONNX similarity telemetry without taxing every PR. |
