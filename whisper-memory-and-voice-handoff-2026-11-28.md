# Whisper Memory and Voice Handoff — 2026-11-28

## Assignment and Starting Point

Read `CLAUDE.md`, this handoff, current `origin/main`, and the current source/tests before changing anything. Work from `origin/main` on a feature branch and preserve the side-by-side Beta identity. The old implementation plan is archived at `legacy/whisper-local-plan.md`: it describes features already built and contains an unsafe simplification of the proposed memory change. It is not an active work order.

PR #274 protects replies when their chat screen closes: its live reply owns its state and persistence, and reopening observes that owner rather than taking over its message objects or save retries. PR #275 built the Whisper working-memory reduction and PR #277 the hands-free conversation that continues after its screen closes; both are described below.

This document hands off remaining work; it does not authorize changes to settings, transcription accuracy, logging, notifications, or controls. The owner's actual assignment determines which work begins.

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

After the Whisper reduction, the remaining allocations were attributed with the app's own code on Android: the retained Silero session and its per-frame growth, and the temporary Java peaks of log appends, chat saving and request construction. The findings are below. A small model file does not imply a small runtime footprint, so each was measured rather than inferred.

Any later reduction of these allocations must preserve encryption, complete logs and their approved retention, durability, attachments, full conversation content and responsiveness. Moving identical work off main alone does not reduce its memory footprint. Avoid a broad chat-storage rewrite without evidence that it is necessary.

The overlap with a loaded embedding model is deferred (see Still deferred below).

### Findings (Android emulator, `AllocationFootprintInstrumentedTest`)

These measurements come from an x86_64 emulator, not a phone. The test reports them on every Android Checks run as `allocation_footprint_*` instrumentation status lines. The request-construction figures were taken on an Android 15 x86_64 emulator without hardware acceleration; allocation counts do not depend on CPU speed.

- **Silero voice detection.** Loading the session: native heap +16 MB, PSS +28 MB, no new threads. Six minutes of frames: native heap flat (no per-frame native growth), PSS +7 MB, and about 18 MB of short-lived Java allocations per minute of audio (per-frame arrays and tensor wrappers, collected normally). Silero is not a meaningful part of the large native footprint.
- **Voice Debug Log append at its full 1,000 entries** (about 190,000 characters; `logs.xml` 264 KB): about 7 MB of Java allocations per appended line, with a 3 MB peak rise in Java heap. The whole log is decrypted, concatenated, re-parsed, trimmed, re-encrypted and written for every line, and all logs share one encrypted preferences file. This is Java garbage, not native memory, and only happens while the corresponding logging is on. Since the log storage change, each log has its own file and a line is encrypted and appended on its own (`preferences/logstore`); the same test now measures that path.
- **Saving a long chat** (601 messages, about 970,000 characters of JSON): about 35 MB of Java allocations per save, with a 28 MB peak rise in Java heap, about 37 bytes allocated per stored character. The cost scales with the whole chat, not the new message, and replies are saved repeatedly while streaming. A chat several times larger would make each save's temporary peak a significant share of the Java heap limit. The planned move of chat storage to `chats.db` (`ChatStorageAuthority`, still not activated) is the existing path that removes whole-chat serialization; no storage change was made here.
- **Building a request for the same long chat** (601 messages, about 940,000 characters; the request about 959,000 characters, 936 KB as UTF-8): about 1.6 MB of Java allocations per request, with a 1.7 MB peak rise in Java heap, about 1.8 bytes allocated per character of history. The finished request keeps about 520 KB alive until it is sent. `buildingTheRequestForALongChat` runs the send's own steps through `ChatSession` with no screen attached, in the send's order: the stored messages become the canonical snapshot plus the new message, `freezeConversationProjection` resolves it, `ChatSession.buildFrozenRegularRequest` builds the provider request, and `RequestCapacity.measure` sizes its payload. Allocations are counted on every thread, because the projection moves to the IO dispatcher. Building it costs about a twentieth of saving the same chat, so it is not a meaningful temporary peak. This run had text only, with memory and Lorebooks off and no attachments. An image or PDF adds its base64 encoding to the request; that is the attachment's own size, and the request's size check (`RequestCapacity`) already guards it.

**Attribution.** The largest retained native allocation was Whisper's working state, now freed between turns. What stays loaded between turns is the Whisper weights (about 476 MB for small.en) plus the Silero session (about 16 MB native). The remaining large swings are Java-heap temporaries from whole-chat saves and whole-log appends, which grow with chat and log size. Request construction is small next to them. No leak was found in the measured paths.

**Still deferred.**

- **Overlap with a loaded embedding model.** The model is not installed on the owner's phone, so the combined footprint of Whisper, Silero and the embedding model could not be measured. A loaded model will add its own memory on top of the figures above. This does not block the other findings.
- **A real hands-free session on a phone.** Peaks during capture, reply generation and readback were measured only piece by piece on an emulator.

## Hands-Free Continuity After Screen Destruction (PR #277)

A hands-free conversation no longer depends on its chat screen staying open. The pieces, as built:

- **`ChatSession` owns the conversation.** It holds the chat's messages and request state, builds every provider request (`freezeConversationProjection`, `buildFrozenRegularRequest`), owns the reply, and runs the voice loop: listening, transcription, send, readback and re-arm. It lives on the application context, not on a screen. The prompt, memory and Lorebook selection, attachments, routing, reasoning and accounting are built there by the same code the screen used to run, so there is one provider request per turn and no reconstruction of an unsaved tool request.
- **`ChatActivity` shows a session.** On opening, it asks `ChatSessionRegistry.continuing(chatId)` for a conversation of that chat still running without a screen. If there is one, the screen attaches to it as it is (`attachScreen(…, alreadyRunning = true)`), without reloading the chat or restarting anything; otherwise it makes a new session. The screen's own request and voice entry points delegate to its session. Closing the screen detaches it; the session continues only while hands-free is engaged and its service runs, or a held dialog keeps it.
- **`ChatSessionRegistry` keeps the live sessions and the one microphone owner** (`SessionOwner`: the chat and the session's own ID). A conversation starting the microphone hangs up the one that held it. Deleting a chat, or a restore replacing the chat set, blocks the affected sessions' writes at once and then ends them. When the hands-free service ends, a session with no screen ends with it.
- **`HandsFreeService` keeps the conversation alive in the background.** It holds the wake locks and shows the call-style notification described below. Bluetooth routing, watchdogs and spoken confirmation moved with the loop unchanged.
- **`HandsFreeRecoveryStore` covers Android ending the process.** It keeps the recovery state in the app's encrypted preferences, so the next start can show Conversation Interrupted without resending anything.

### Behavior and verification

- **Notification (owner's decision).** One call-style notification: its title is the state (Listening, Generating Response, Reading Reply Aloud), the line under it the chat, and a Hang Up button. Pulling down the shade must show all three without expanding it. Android 16 keeps a promoted ongoing call notification open; promotion needs a title, `setRequestPromotedOngoing(true)` and the `POST_PROMOTED_NOTIFICATIONS` permission. Android 15 and older cannot promote it, and their collapsed call layout has no buttons. `HandsFreeNotificationInstrumentedTest` checks the shade on an Android 16 (QPR1) emulator, before and after collapsing.
- **Hang Up** ends only its own conversation. Its broadcast carries the owner's `conversation://hang-up/…` data, so the receiver's filter must name that data (`SessionOwner.filterFor`); a filter without it never receives the broadcast.
- **Recovery after Android ends the app** shows Conversation Interrupted. It never resends a request or pays for new audio; it replays only the preserved audio of the last reply.
- **Covered by tests:** close and reopen while running, Stop, Hang Up, another chat taking the microphone, deletion, restore, a delayed or stale service start, process death and recovery, held dialogs, and no duplicate sends, audio charges, image jobs or readback.
- **Not verified on a phone:** a real process kill followed by Android's restart of the service, and the notification on the owner's device.
