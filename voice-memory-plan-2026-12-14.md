# Voice Memory and Hands-Free Transcription Plan

December 14, 2026 · Based on main at `775ccb7` · Investigation and proposed work

Support long hands-free turns while another app is on screen. Keep the microphone reliable, the foreground app responsive and the whole message intact. Reduce the wait after speech ends. Preserve the Beta build, existing stop controls, model settings and local processing. This proposal changes no behavior.

## Start Here — December 14, 2026

**Next task — Reproduce the disappearing screen and measure the delay when switching chats.** The source review is complete for the paths below. No app fix has shipped from this plan. A visual gap can happen within one running process. Treat it separately from a freeze or Android terminating the app.

1. Compare the two New Chat buttons first using local, synthetic data. Inspect the actual screen during the transition, including slow storage. Do not require live replies or a paid API call.
2. Time opening and saving separately. Reuse the existing save measurement and fingerprint investigation below. Keep encryption, recovery and data integrity intact.
3. Continue the confirmed recording-copy and model-coordination work in Phases 2 and 3. Phase 1 collects evidence during normal use and does not block those tasks.
4. Punctuation and transcription while listening remain separate experiments. No voice tuning is needed for the chat-opening checks.

## Chat Opening and Closing — Source Findings

Reviewed against main at `775ccb7`. [The earlier drawer plan](drawer-and-chat-opening-plan.md#2-home-screen-flashing-when-a-chat-opens) describes a related flash. Its description predates the current drawer handoff. Avoid repeating that investigation or changing the shared transparent theme based on the older document alone.

| Route | What the Current Code Does |
| --- | --- |
| New or saved chat from the drawer | ChatDrawerController.openConversationFromDrawer removes the flags that clear the existing app screens. It keeps the previous screen behind the new one until the new drawer draws and starts to move. Verify this timing on screen. |
| New Chat inside a conversation | ChatActivity.openNewChat keeps both flags from rootIntent. The earlier screens can disappear before the new chat draws. The comment that it works like the drawer misses this difference. |
| Search results and gallery links | SearchActivity.openResult and the gallery's chat link in ImageGalleryActivity use rootIntent with the clearing flags. Check that the target message or image and Back behavior survive any future fix. |
| Deleting the open chat | replaceDeletedChatWithNewChat removes the flags but finishes the previous screen immediately after starting the new one. Check the first frame separately. |
| Leaving a chat | The in-app back button opens the drawer. System Back first handles open panels and selections. When it exits, finishActivity fades the root to transparent over 200 milliseconds. Distinguish that intended exit from losing the screen during a switch. |

ChatActivity uses a translucent window. Its normal startup prepares storage on a worker before installing the chat layout. A delay here can lengthen a visible gap if the previous screen has gone. The observed cause on a particular device is still unconfirmed.

### First Comparison — Does Saving One Chat Delay Another?

ChatPreferences.saveChatHistory holds CHAT_LIST_LOCK while computing search fingerprints, converting the history to text and committing changes when the searchable content changes. NewConversationCoordinator.createPendingConversation needs the same lock even for an empty chat. The shared wait is possible even though both operations can run away from the screen thread. The lock protects consistency during restore. Keep that protection.

Use the same synthetic 601-message fixture twice. First open a new chat when idle. Then start the same action during a save of a changed message in another chat. Measure time before acquiring the lock, time holding it, time until launch and time until the first usable frame. Compare both New Chat buttons. If only the pre-launch delay grows, look at save work and contention. If the old screen disappears after launch, check the handoff independently. Both can occur on the same tap. Reuse the existing benchmark and test harness. No live provider or new production logging is necessary for this comparison.

### Where Storage Can Add Delay

- Before either New Chat button launches the replacement, NewConversationCoordinator reads the encrypted chat list for the placeholder name and again for a unique identifier. Both reads skip individual histories. Initialization holds CHAT_LIST_LOCK while preparing settings and committing settings and an empty history. A slow save can contend for that lock. Separate the delay before launch from the gap after launch.
- Opening a saved chat can decrypt and parse its complete history in ChatPreferences.getChatByIdResult. ChatActivity.prepareChatStartup may also save a history requiring repairs. A continuing live session can bypass that reload. Compare a new chat, a saved long chat and a resumed session.
- SecurePrefs.get serializes handle lookup and opening. It caches handles by name without a general size limit. Measure waiting for shared locks, first open versus cached open, decryption, parsing, repairs, writes and time to first visible content separately. Repeatedly open the same chats and then different chats to check retained memory. Cached handles alone do not establish a leak.
- The 601-message benchmark below measures the entire save. It cannot assign the cost to encryption. The fingerprint comparison concerns search indexing. Never disable encryption or bypass locked-storage and recovery safeguards to speed up navigation.

### What Still Needs Verification

NewChatRevealContractTest checks source text for drawer protections. It cannot detect a blank frame. Use an emulator with synthetic chats and capture the transition from tap through the first usable frame. Compare cold and warm opening, repeated rapid switches, interrupted drawer movement, system Back and a running local voice session. Check for a visible launcher, an empty window, a stalled old screen or a process restart separately. Reuse existing freeze reports and exit records. A clean error log alone cannot exclude a brief visual gap.

Before accepting a change, verify the correct conversation ID, a single usable destination, no extra screens on Back, no lost drafts or interrupted replies, and intact locked-storage and restore handling. Compare time to first usable frame, peak memory and settled memory with the same fixtures.

## Completed Evidence Review — December 14, 2026

Reuse [Android Checks on main](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49230917469), including [the emulator measurements](https://github.com/SoulPhosphor/speak-gpt/actions/runs/49230917469/job/151454401716). These are synthetic tests. No provider request or paid conversation is required. Reuse the same fixtures for before-and-after comparisons.

| Already Measured | Result | Remaining Question |
| --- | --- | --- |
| Save 601 messages, roughly 967,000 characters | 35,287 KB allocated over the save, 22,956 KB peak heap increase | How much can be removed while preserving search and saved data? |
| Prepare a 601-message request locally | 1,662 KB allocated, 1,732 KB peak increase | Lower priority than saving this fixture |
| Append to a full 1,000-entry voice log | 9 KB allocated | Opening and exporting a full log are separate paths |
| Silero speech detection | Native memory held at 23 MB after load and after six simulated minutes | Temporary allocations still occur |
| Whisper working memory | Tiny English passed repeated decode, cancellation and recovery checks | The short fixture does not measure long Small English turns alongside a game |

### Confirmed Code Findings

1. For save optimization, start with the existing benchmark. SearchableMessageProjection formats every byte of each search fingerprint separately. With 601 eligible rows plus the final fingerprint that means 19,264 formatting operations. An isolated Java 21 comparison of the formatting step produced identical text for all byte values and 602 test digests. It allocated 12,357,856 bytes with general formatting versus 149,296 with direct lowercase hexadecimal conversion. This is cumulative desktop allocation, not an Android savings claim. Test exact fingerprint compatibility and rerun the same Android save measurement before claiming any gain. Preserve encoding, ordering, identifiers, storage and indexing.
2. The recording copy on the screen thread and the ignored release timeout are confirmed in source. Phase 2 and Phase 3 can proceed independently of new phone logs. Neither finding identifies the cause of a particular exit.
3. The one-minute sampler keeps a latest snapshot even when the visible log stops after five idle minutes. It distinguishes listening, transcribing, generating a reply and readback. A long decode also schedules a checkpoint two seconds in. WhisperMemoryWorkTest simulates five minutes of status fields. It does not transcribe five minutes of audio. LoggerMemoryKillTest checks process identity and rejects future timestamps. A snapshot may still predate a change of activity.

## Phase 1 — Remaining Evidence for Interruptions

Use existing automated tests and ordinary use. No dedicated paid sessions. The comparisons below are engineering checks where feasible, not prerequisites for starting confirmed work.

First use the existing memory usage, Whisper performance, system, voice event and error records. Match the time of the interruption to the actual exit time, accounting for the next launch and the age of the last snapshot. Distinguish a missing reply, microphone stop, frozen screen and killed process. Check the existing two-second decode checkpoint in MainApplication. Avoid continuous extra logging, audio retention or collecting the names of other apps.

Compare repeated short, five-minute and seven-minute turns with the app visible, a game on screen and the screen locked. Start with no embedding model. Include game launch during speech, switching back, repeated turns, readback, stopping mid-turn and idle time after hands-free ends. Compare cold and warm starts. Also open logs and long chats without voice to isolate unrelated peaks.

Record the longest and typical wait after speaking, dropped audio, game stutter, heat, battery use over equal sessions, peak and settled memory, and whether the next turn works. Separate the app heap, native allocations, physical footprint and remaining phone memory. If a peak still lacks an activity, propose a small event-based measurement before changing model settings. Android reports the [last sampled footprint](https://developer.android.com/reference/android/app/ApplicationExitInfo#getPss()), which can predate an exit.

## Phase 2 — Remove Avoidable Work

- LocalWhisperEngine drains the recording on the screen thread through ChatSession. Detach each completed recording safely and move consolidation off that thread. Then test feeding recorded blocks directly into the single native float buffer in phosphor_whisper_jni.cpp. At seven minutes the extra contiguous 16-bit copy costs about 12.8 MiB. The native float buffer still costs 25.6 MiB. This will not remove the much larger decoder working state.
- Verify identical samples and transcripts, cancellation, immediate restart, Bluetooth routing and no stale sends. Compare time to stop recording and peak app heap before adopting either change.
- Use the measured chat-save case above. Investigate whole-log reads in EncryptedLogStore if measurements show a spike. Check retained screens, readback buffers and overlapping work. Preserve log history and saved messages.
- WhisperIdleRelease keeps weights during hands-free and normally waits five idle minutes afterward. Compare earlier pressure-triggered release after hands-free ends against current behavior. Measure any extra wait on the next turn. Leave active conversations alone.

## Phase 3 — Make Room for EmbeddingGemma

Check memory before Whisper preloads during recording and again before decoding. SearchModelVoiceYield currently checks at transcription start and uses a 690 MB working estimate for small.en. Account for cold weights, actual audio buffers and competing work without counting loaded weights twice.

Test a simultaneous Gemma load, a live search, manual dictation and hands-free. VoiceMemoryRelief currently loses the result of Librarian's ten-second release wait. Verify actual session closure, handle timeout and close failure explicitly, and keep native shutdown off the screen thread. Preserve captured speech and stop controls. Avoid a second model load while release is pending. Measure retained tokenizer memory separately and verify search returns after a hold.

Repeat Phase 1 with Gemma installed but idle, then with active recall and indexing. Report added wait for search, any keyword fallback and model reload frequency. Do not rely on the model picker's memory claim.

## Phase 4 — Investigate Missing Periods Independently

Compare the same consented test recordings before cleanup, after cleanup and in the submitted message without writing speech to routine logs. Check internal periods separately from final punctuation. Native segments are joined as returned. The cleanup filter removes bracketed material and normalizes whitespace. It does not generally strip periods.

Test conversational speech, pauses mid-sentence, questions, corrections, decimals, initials and long uninterrupted speech. Compare the current settings with a short punctuated example using the existing initial prompt option in a test build. Check for copied prompt words and changed meaning. Score missed and invented boundaries as well as lost words. Never add a period at every pause or chunk boundary.

## Phase 5 — Test Transcribing While Listening

Prototype a single decoder working behind the microphone. Try roughly 30–60 seconds at a time, preferring nearby pauses. Keep a short overlap and revise the unfinished ending using later speech. Join by audio position and matching words so intentional repetition survives. Only the existing end-of-turn logic may submit the complete message once.

Prioritize capture. If the game needs processing power or the phone gets hot, stop starting new chunks and finish pending audio after speech ends. Keep original audio available in memory for recovery within the existing recording limits. Isolate provisional text from future turns, preserve previous-context preferences and discard provisional results on cancellation. Never run a second decoder alongside the first.

Measure the remaining audio backlog at the end of speech. Overlap and repeated setup can add work. Earlier decoding can keep high memory use active longer and increase game stutter, heat and battery drain. Compare against whole-turn decoding and a lower worker count under identical game load. Report absolute seconds and percentage differences, including the worst run.

## Decision Before Release

Use the existing Whisper working-memory, continuity, capture, idle-release and search-model-yield tests alongside real phone comparisons. Reject any lost speech, duplicate submission, broken cancellation or regression in conversation continuity. Report any measurable quality or performance cost before changing defaults. Keep the whole-turn path available if the experiment fails. Address the memory protections independently of the speed experiment.
