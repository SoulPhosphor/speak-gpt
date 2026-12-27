# Voice and Screen Freeze Checks · December 27, 2026

[Work Order](../project-plan.md#work-order) · Date in the title identifies this collection. Individual results retain their original dates.

## Fix Screen Freezes

**Repairs merged. Phone confirmation remains open.** On `280d9f9`, both New Chat buttons wait for blank creation before launch. A backup can hold the same monitor through both settings passes and all histories. The repair lets the lock owner initialize an unlisted blank between records. First sends, saved histories and restore still use normal storage exclusion. Drawer reveal now survives a replacement list commit.

- The five retained reports predate the latest repairs. Two show parallel lookup or close blocked during backup. Those paths and the model picker write have since changed. The remaining traces sample layout and stop work, and Android content capture during log viewing. They do not establish a common cause, GC pause or backup failure.
- [#347](https://github.com/SoulPhosphor/speak-gpt/pull/347) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50574279078). The local monitor comparison blocked in 30 of 30 baseline runs and completed blank initialization at the first checkpoint in 30 of 30 repaired runs. Regression coverage includes drawer reveal, failure handling and a 601-message encrypted history. This measures readiness before launch, not the first editable frame.
- Next, compare both buttons on Beta while idle, during a changed-message save and during capture. Time tap to launch separately from launch to editable frame. Type a draft, open and close the drawer, return and check draft and saved history. If stalled, match the time to a current ScreenFreeze trace and AutoBackup outcome. The current phone symptom and the separate backup-start error remain unconfirmed. December 20 review found no newer trace for the repaired build. Reuse the automated results above and proceed with Step 2 in parallel with phone confirmation per owner direction.

**Investigation instructions.** The earlier fixes below covered specific cases. Start from current `origin/main`. Check existing traces and reports first. Use the [screen and storage investigation](../completed/voice-memory-plan-2026-12-14.md#chat-opening-and-closing--source-findings) for earlier evidence.

- **Reproduce.** Identify the screen, action and last visible change. Distinguish a frozen screen from a disappearing window, slow reply or slow transcription. Start with existing reports. If the trigger is unclear, compare opening, switching and closing the same disposable chat while idle and during a save or backup. Add voice and indexing only where relevant.
- **Isolate.** Compare the same action with one condition changed. Inspect the screen thread during the stall, frame timing, lock ownership, memory pressure and garbage collection. Use [backup evidence](../project-plan.md#app-memory-and-backup) as a lead. A backup running at the same time does not establish the cause.
- **Fix and verify.** Reproduce the delay or capture a blocking trace before choosing the fix. Compare the same case before and after. Verify input responds, screen and draft survive, and saves and backups stay consistent. Preserve encryption and recovery. Use disposable data. Keep unrelated migration and large post work deferred.
- **If still open.** Record what was ruled out, the missing evidence and one next diagnostic action. A successful build alone cannot close this report. Request phone evidence only for a gap that cannot be resolved from available tests or traces.

### Voice and Profile Repairs During Step 1

- [#348](https://github.com/SoulPhosphor/speak-gpt/pull/348) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50576558895). Verify actual headset pickup before Record and when connecting mid-turn, then disconnect, reconnect and stop. Check the next turn. New hands-free stop details belong only in Voice Debug.
- [#349](https://github.com/SoulPhosphor/speak-gpt/pull/349) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50580366493). Every Choose Provider screen now shows API Endpoint. Save pairs the profile and route. Verify with two disposable profiles, including changing only the endpoint, canceling, saving and reopening. Check both Quick Settings and the picker. Direct endpoints omit OpenRouter-only controls. All three code reviews passed. These phone checks remain open.

## Transcribe While Speaking

December 20 · A 311-second turn on `5a0ed51` stopped before the final decode. [Repair and temporary recovery](../completed/voice-memory-plan-2026-12-14.md#transcribe-while-speaking) landed in [#354](https://github.com/SoulPhosphor/speak-gpt/pull/354). The long recording comparison with other apps open remains unverified. A manual retry alone does not verify it.

December 20 · Both local recording modes share one window worker and keep the existing end-of-turn owner. Verify the [voice comparison](../completed/voice-memory-plan-2026-12-14.md#transcribe-while-speaking) before closing this step. Use Whisper Performance to compare pending audio, stop delay, join recovery, thermal status and window cost. Punctuation changes subsequently merged in #364.
