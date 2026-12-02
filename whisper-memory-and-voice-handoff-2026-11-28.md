# Whisper Memory and Voice Handoff — 2026-11-28

## Assignment and Starting Point

Read `CLAUDE.md`, this handoff, current `origin/main`, and the current source/tests before changing anything. Work from `origin/main` on a feature branch and preserve the side-by-side Beta identity. The old implementation plan is archived at `legacy/whisper-local-plan.md`: it describes features already built and contains an unsafe simplification of the proposed memory change. It is not an active work order.

PR #274 protects replies when their chat screen closes. It does not implement a Whisper memory reduction or a hands-free session that continues after screen destruction. Finish and verify that repair before starting voice continuity work. Its live reply owns its state and persistence; reopening observes that owner rather than taking over its message objects or save retries.

This document hands off remaining work; it does not authorize the larger voice-continuity feature or changes to settings, transcription accuracy, logging, notifications, or controls. The owner's actual assignment determines which work begins.

## Evidence and Unresolved Questions

The supplied investigation reports approximately 1.17–1.21 GB retained by Whisper small.en with beam size 5, including approximately 473 MB of weights and 690–730 MB of working state. Its five-turn PC experiment found no turn-to-turn growth. These are reported measurements, not fresh measurements made by the PR #274 repair.

The investigation also reports substantial native allocations and temporary swings outside Whisper. Their sources remain unidentified. No embedding model was installed in the reported sessions. Do not blame an embedding model for those allocations or claim all leaks have been excluded.

The JNI decoder implementation on the audited main revision was last changed in June. Its longstanding footprint does not establish why the app began failing more recently. Whole-log append/trim/encryption and whole-chat serialization create temporary Java allocations; their role in the actual failures still needs measurement. A hypothesized Java-heap threshold crossing was not captured in the supplied logs.

Use the existing ProcessExit, Memory Usage, Whisper Performance and chat-destruction diagnostics. Distinguish Java heap use, live native allocations, process PSS/RSS, and system memory pressure. An allocation returning to its allocator is not a guarantee of an identical immediate RSS reduction.

## Next Memory Work: Reclaim Large Whisper Working Buffers

Goal: reduce retained working memory between transcriptions while preserving the installed model, quantization, decoder, beam size, temperature/fallback behavior, prompts, previous-context behavior, cancellation and transcript quality.

Relevant current files:

- `app/src/main/cpp/phosphor_whisper_jni.cpp`
- `app/src/main/cpp/CMakeLists.txt`
- `app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperNative.kt`
- `app/src/main/java/org/teslasoft/assistant/stt/LocalWhisperEngine.kt`
- `app/src/main/java/org/teslasoft/assistant/stt/WhisperModelContext.kt`
- Existing `WhisperModelContext` and voice tests.

The app pins whisper.cpp v1.7.4, commit `8a9ad7844d6e2a10cddf4b92de4089d7ac2b14a9`. Verify the pin before relying on source-specific behavior. Its public APIs include no-state context initialization, `whisper_init_state`, `whisper_full_with_state`, state-based segment access and `whisper_free_state`.

Do not implement an unconditional initialize/run/free recipe without addressing these source facts:

1. In v1.7.4 `src/whisper.cpp`, the self-attention-cache allocation failure inside `whisper_full_with_state` frees the supplied state before returning `-7`. Freeing the same pointer afterward can double-free it. The failure path and ownership rule need explicit protection and a test, especially in a memory-pressure repair.
2. `whisper_init_state` seeds decoder zero's random generator. The per-call decoder reset loop begins at decoder 1. A fresh state therefore does not necessarily reproduce all sampling behavior of a reused state. Temperature fallback may use sampling even when the initial configured temperature is zero. Do not change fallback settings to conceal a difference.
3. Previous text context lives in `prompt_past`. The existing implementation can retain the most recent turn's text even after a no-context transcription, then use it if the user enables previous context. Test the off-to-on transition as well as repeated turns with the switch on. Discarding state while the switch is off must not silently change this behavior.

Design explicit ownership for the model weights, large working buffers and small continuity state. If a narrowly scoped addition to the pinned native integration is needed to preserve continuity while releasing buffers, inspect and test it rather than approximating context from rendered transcripts. Keep initialization, inference, model switching and release under the existing handle/transcription locking rules; never free a handle/state while inference still uses it.

Required verification:

- Compare old and new behavior using identical recorded audio, the same model file, settings and the app's actual runtime. Include multiple consecutive turns, prompts, silence, abort, temperature/fallback cases and previous-context off/on transitions.
- Test allocation failure, ordinary inference failure, cancellation, repeated release and a model switch/release requested during loading or transcription. Each resource must be freed exactly once.
- Measure retained native memory between turns and peak memory during capture, decode, reply generation and readback. Confirm a real reduction rather than only a change in accounting.
- Measure added latency on the phone. A reported PC rebuild time of 29–36 ms and an estimated phone delay of 0.1 seconds are not measured phone results.
- Do not claim identical transcription or a particular RAM saving until the actual checks support it.

Unloading all weights while idle is a separate behavior/performance tradeoff, not an automatic extension of this assignment.

### Status: built in PR #275, verified afterwards

PR #275 built the per-transcription working state (`loaded_whisper_model.cpp`, the patch in `app/src/main/cpp/whisper-patches`) and tested its ownership against a fake backend. The checks below were added afterwards and run in Android Checks on every commit.

- **Identical transcription.** `app/src/test/cpp/real-whisper` runs the real pinned, patched whisper.cpp on the host. It sends the same recorded clip (the pinned source's `samples/jfk.wav`, plus silence, noise, half and doubled versions) through one working state kept for the model's life (the old behavior) and through `LoadedWhisperModel`. The script has 17 turns: consecutive turns, silence, noise, an initial prompt, previous context off→on and on→off, forced temperature fallback (beam and greedy, which samples with decoder zero's generator), a starting temperature of 0.4, a run stopped part way, and the turn after it. Every turn produced the same return code, the same tokens and the same text, for tiny.en in CI and for small.en in a one-off run.
- **Memory between turns (host, glibc).** small.en, beam 5: live heap between turns 1,164 MB with the kept state, 476 MB per transcription (weights only), so the freed working state is about 690 MB. Resident memory between turns was about 890–920 MB with the kept state and 499 MB per transcription. Peak resident memory during a transcription is unchanged (919 MB vs 936 MB): the working state still exists while it runs.
- **Memory between turns (Android emulator, the app's own native library).** `LocalWhisperWorkingMemoryInstrumentedTest`, tiny.en, beam 5, x86_64 emulator: native heap 87 MB after loading, 527 MB at the peak of each turn, 88 MB after every turn including a stopped one. PSS 194 MB after loading, 200–208 MB after each turn. Releasing the model returned native heap to 7 MB. No growth across turns. So on Android's allocator the freed memory really leaves the process; it is not only an accounting change.
- **Added latency.** Building the working state took 5–13 ms (tiny.en, emulator) and 27–55 ms (small.en, a 4-core x86 host shared with other work). Not measured on a phone; the app reports `stateBuild` in its Whisper failure details.
- **Failure paths.** Allocation failure (`-7`), ordinary failure, abort, repeated release and release during loading or transcription are covered by the fake-backend tests in `app/src/test/cpp/loaded_whisper_model_test.cpp` under address and undefined-behavior sanitizers. A real allocation failure on a phone was not reproduced.

## Remaining Allocation Investigation

After the measured Whisper reduction, attribute the remaining native allocations using the same runtime and representative sessions. Check audio/model/session lifetimes and simultaneous work without assuming a small model file implies a small runtime footprint. Silero's per-frame tensors are closed in the current source; that does not measure the retained ONNX session/allocator footprint.

Measure temporary Java peaks around log appends, chat saving and request construction. Reducing allocations must preserve encryption, complete logs and their approved retention, durability, attachments, full conversation content and responsiveness. Moving identical work off main alone does not reduce its memory footprint. Avoid a broad chat-storage rewrite without evidence that it is necessary.

Validate the future overlap with a loaded embedding model once available. An absent model cannot be part of the current measurement; a future loaded model will need additional memory.

### Findings (Android emulator, `AllocationFootprintInstrumentedTest`)

These measurements come from an x86_64 emulator, not a phone. The test reports them on every Android Checks run as `allocation_footprint_*` instrumentation status lines.

- **Silero voice detection.** Loading the session: native heap +16 MB, PSS +28 MB, no new threads. Six minutes of frames: native heap flat (no per-frame native growth), PSS +7 MB, and about 18 MB of short-lived Java allocations per minute of audio (per-frame arrays and tensor wrappers, collected normally). Silero is not a meaningful part of the large native footprint.
- **Voice Debug Log append at its full 1,000 entries** (about 190,000 characters; `logs.xml` 264 KB): about 7 MB of Java allocations per appended line, with a 3 MB peak rise in Java heap. The whole log is decrypted, concatenated, re-parsed, trimmed, re-encrypted and written for every line, and all logs share one encrypted preferences file. This is Java garbage, not native memory, and only happens while the corresponding logging is on.
- **Saving a long chat** (601 messages, about 970,000 characters of JSON): about 35 MB of Java allocations per save, with a 28 MB peak rise in Java heap, about 37 bytes allocated per stored character. The cost scales with the whole chat, not the new message, and replies are saved repeatedly while streaming. A chat several times larger would make each save's temporary peak a significant share of the Java heap limit. The planned move of chat storage to `chats.db` (`ChatStorageAuthority`, still not activated) is the existing path that removes whole-chat serialization; no storage change was made here.
- **Request construction** was not measured. It is built inside `ChatActivity` from the in-memory messages and cannot be run on its own without restructuring that screen, which was not authorized. Its size was not estimated.
- **Not measured:** peaks during capture, reply generation and readback in a real hands-free session on a phone, and overlap with a loaded embedding model, which has not been installed on the owner's phone.

**Attribution so far.** The largest retained native allocation was Whisper's working state, now freed between turns. What stays loaded between turns is the Whisper weights (about 476 MB for small.en) plus the Silero session (about 16 MB native). The remaining large swings are Java-heap temporaries from whole-chat saves and whole-log appends, which grow with chat and log size. No leak was found in the measured paths.

## Later Feature: Hands-Free Continuity After Screen Destruction

This is larger than PR #274 and requires its own explicit assignment and any necessary product decisions.

Currently the chat screen owns the listening/transcription/send/readback/re-arm loop. Saving a reply after screen destruction does not keep that loop going, and in-process ownership does not survive a whole-process kill.

If assigned, move the loop into a suitable service-owned session. The screen should observe the session and expose its existing controls. Reuse the reply owner; do not create a second provider request or reconstruct an unsaved original tool request. Request construction must preserve the prompt, memory/lore selection, attachments, routing, reasoning and accounting contracts.

Before implementing user-visible differences, resolve notification behavior, Hang Up, reopening during listening/readback and saved image approval. Preserve existing Bluetooth routing, wake-lock rules, watchdogs and spoken confirmation. Test close/reopen during every phase, configuration changes, Stop, Hang Up, deletion, restore, delayed storage and process death. Prove no duplicate sends, charges, image jobs or readback.

### Status: built in PR #277

The conversation, its request state and the voice loop live in `ChatSession`; the chat screen observes it. A running hands-free conversation continues when its screen closes, and reopening the chat attaches to it without reloading or restarting anything. Bluetooth routing, watchdogs and spoken confirmation moved with the loop unchanged; the hands-free service holds the wake locks.

- **Notification (owner's decision).** One call-style notification: its title is the state (Listening, Generating Response, Reading Reply Aloud), the line under it the chat, and a Hang Up button. Pulling down the shade must show all three without expanding it. Android 16 keeps a promoted ongoing call notification open; promotion needs a title, `setRequestPromotedOngoing(true)` and the `POST_PROMOTED_NOTIFICATIONS` permission. Android 15 and older cannot promote it, and their collapsed call layout has no buttons. `HandsFreeNotificationInstrumentedTest` checks the shade on an Android 16 (QPR1) emulator, before and after collapsing.
- **Hang Up** ends only its own conversation. Its broadcast carries the owner's `conversation://hang-up/…` data, so the receiver's filter must name that data (`SessionOwner.filterFor`); a filter without it never receives the broadcast.
- **Recovery after Android ends the app** shows Conversation Interrupted. It never resends a request or pays for new audio; it replays only the preserved audio of the last reply.
- **Covered by tests:** close and reopen while running, Stop, Hang Up, another chat taking the microphone, deletion, restore, a delayed or stale service start, process death and recovery, held dialogs, and no duplicate sends, audio charges, image jobs or readback.
- **Not verified on a phone:** a real process kill followed by Android's restart of the service, and the notification on the owner's device.
