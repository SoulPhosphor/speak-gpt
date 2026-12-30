# Playground Removal · December 29, 2026

[PR #402](https://github.com/SoulPhosphor/speak-gpt/pull/402) · [Base eafa9cb](https://github.com/SoulPhosphor/speak-gpt/commit/eafa9cb152eb67919dfdf9e6793f9cfe085bba40) · [Tested code edaf77a](https://github.com/SoulPhosphor/speak-gpt/commit/edaf77aa5c5d31b528e63208568053cedcf23c35)

## What Changed

Every ordinary chat used to create a hidden panel when it opened. The cleanup removes that panel, the separate request path, input and output storage, selector and mode fields. There is no conversion or reopening path for retired chats. The two existing exclusions for private text in app settings exports remain in place. Experimental mode keeps its own setup and defaults.

## Local Verification

| Check | Result |
| --- | --- |
| Android XML | All 870 remaining XML files parsed. |
| Removed resources | No dangling direct references to 30 removed view IDs or 21 removed named resources. |
| Chat creation | Checked that the first save still journals the request, writes history, clears the pending flag, publishes the row and removes the journal in that order. |
| Experimental mode | No changes to the setup model, setup UI, request filter or Preferences.kt compared with the base. |
| Source scan | The production source has no remaining Playground implementation. Only the app settings export exclusions mention the name. |

## Android Checks and Review

[Run #4229](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52679478492) was superseded when the restoration fix landed. Its final check rejected canceled jobs. It is excluded from the pass count.

[Review finding](https://github.com/SoulPhosphor/speak-gpt/pull/402#discussion_r5094313412) · Android could recreate the hidden panel from an ordinary chat's saved task after an update. The fix discards missing fragment classes during task restoration. Other fragments retain their saved state. The follow-up review of edaf77a reported no further findings.

[ChatFragmentRestoreTest](../app/src/test/java/org/teslasoft/assistant/ui/activities/ChatFragmentRestoreTest.kt) simulates a missing class while restoring a saved Android task. It checks that another fragment keeps its draft argument, the original factory is restored and unrelated construction failures still propagate. This is a simulated lifecycle test. No physical phone or in-place APK update was used.

## Verified Results

[Android Checks #4230](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990) passed on edaf77a. The six Android emulator jobs reported **386 passing test executions** in their JUnit output. This total excludes native and JVM tests.

| Job | Result |
| --- | --- |
| [Unit tests and debug builds](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163033190824) | Passed. Both debug APKs compiled. Native ownership tests also passed with 17 tests and 263 checks. |
| [Emulator APK build](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163033274332) | Passed |
| [Storage](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591502) | 126 passed |
| [Index](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591402) | 128 passed |
| [UI](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591395) | 108 passed |
| [Recall](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591479) | 16 passed |
| [Voice](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591543) | 5 passed |
| [Android 16 hands-free notifications](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163035591256) | 3 passed |
| [Recovery instrumentation and fault matrix](https://github.com/SoulPhosphor/speak-gpt/actions/runs/52680441990/job/163040055191) | All required jobs passed. |

Beta publication runs after merge on main. This pull request run did not publish a Beta or run the separate manual database performance suite.

## Separate Storage Evidence

The [December 29 chat database report](https://github.com/SoulPhosphor/speak-gpt/blob/a403fa1bc6031b1bcec8b7e2773a590ea67d9864/tests/2026-12-29-Chat-Database-Performance.md) and raw data for [#4225](https://github.com/SoulPhosphor/speak-gpt/blob/a403fa1bc6031b1bcec8b7e2773a590ea67d9864/tests/2026-12-29-Engine-Samples-4225.csv) and [#4227](https://github.com/SoulPhosphor/speak-gpt/blob/a403fa1bc6031b1bcec8b7e2773a590ea67d9864/tests/2026-12-29-Engine-Samples-4227.csv) belong to [PR #400](https://github.com/SoulPhosphor/speak-gpt/pull/400). Those runs predate this cleanup.

Recalculating the paired differences from both CSVs with warmups excluded showed a slower encrypted database open in all 64 comparisons. In #4227 the median cost of opening and first accessing the schema was 322–325 ms higher across the four fixtures. With the connection already open, the median extra full read time was 0.045 ms for 400 short messages and 30.975 ms for 10,000. These are storage measurements. The effect of removing the panel on time to type remains unmeasured.

A local integration rehearsal with #400 at a403fa1 found conflicts in ChatActivity.kt and LocalDocuments.kt and a removed-mode exercise in ChatOpeningInstrumentedTest.kt. The rehearsal preserved the document and chat performance work and removed the obsolete exercise. It did not update #400 or run the combined APK. Reconcile those changes and repeat matched opening and typing measurements before considering database activation. Encrypted preferences remain authoritative.
