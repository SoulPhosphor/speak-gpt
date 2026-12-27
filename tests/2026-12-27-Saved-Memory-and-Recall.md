# Saved Memory and Recall Checks · December 27, 2026

[Work Order](../project-plan.md#work-order) · Date in the title identifies this collection. Individual results retain their original dates.

## Saved Memory and Recall

**Saved memory** searches stored facts. **Conversation recall** finds earlier exchanges in the same chat. Both can supply context to a reply. Neither requires activating the new chat database.

| Evidence | What It Establishes |
| --- | --- |
| [#320](https://github.com/SoulPhosphor/speak-gpt/pull/320) | Companion ownership and sharing rules. Verify the original speaker and current listener separately when testing access. |
| [#321](https://github.com/SoulPhosphor/speak-gpt/pull/321) · [#324](https://github.com/SoulPhosphor/speak-gpt/pull/324) · [#325](https://github.com/SoulPhosphor/speak-gpt/pull/325) | Scanner response validation, evidence for corrections and protection against conflicting lore. Preserve these repairs. |
| [#289](https://github.com/SoulPhosphor/speak-gpt/pull/289) · [#292](https://github.com/SoulPhosphor/speak-gpt/pull/292) | Live recall is connected and was exercised on an emulator. The optional inspector remains separate. |
| [#293](https://github.com/SoulPhosphor/speak-gpt/pull/293) · [#295](https://github.com/SoulPhosphor/speak-gpt/pull/295) · [#299](https://github.com/SoulPhosphor/speak-gpt/pull/299) · [#301](https://github.com/SoulPhosphor/speak-gpt/pull/301) | More reliable retrieval, fewer repeated reads, current text checks and scoring changes. Use the [reliability record](../conversation_recall_reliability.md) for later adjustments. |

**Step 4 verification and repairs (December 25 · Automated Checks Passed · Phone Check Open).**

- **Edited carried memories:** `CodeBasedAssistant` now records each carried memory's anchor turn and re-scores carried memories whose searchable text changed (`content`, `embeddingText`, `tagsJson`); wording tweaks on the same topic stay carried with updated text while edits to an unrelated topic are dropped (`CodeBasedAssistantTest`).
- **Roleplay Unlinked targets and companion owner guards:** World, Campaign, and Roleplay Character forms require an explicit choice between linked targets and **Unlinked**; unlinked roleplay memories are clearly noted in Pending and Active views, filterable in Memory Browser Filters (`Roleplay Target`), and excluded from automatic search until linked. Companion memories require a real owner on every approval/status path, including secondary store doors (`MemoryTargetRulesTest`, `Step4MemoryJourneyInstrumentedTest`). Project memories remain unchanged per owner direction.
- **Wait-time safety and cancelled sends:** `SavedMemoryDelivery.revalidate` re-checks saved memories and live chat/companion settings right before dispatch (covering capacity/vision waits and tool-approval continuations). Manually attached retired (`superseded`) memories remain allowed per owner ruling; deleted/archived/draft manual attachments block dispatch. Topic tracking, injection cooldown records, `AssemblyLog`, and `LoreBookInjectionLog` defer until actual dispatch on both typed and hands-free/retry paths (`SavedMemoryDeliveryTest`, `ActiveMemoriesSourceContractTest`, `Step4MemoryJourneyInstrumentedTest`).
- **Search cost measurement and within-send reuse:** Measured `LiveRetrieval` across 50 / 500 / 5,000 entries (`Step4MemoryUpdateVerificationTest`): `50` entries (`index=14.47 ms`, `4× rebuild=15.69 ms` vs `4× reuse=6.22 ms`), `500` entries (`index=12.66 ms`, `47.44 ms` vs `39.40 ms`), `5,000` entries (`index=213.32 ms`, `338.85 ms` vs `104.12 ms`, 3.25× faster). `Librarian.Turn.searchAgain` now reuses the live corpus and `LiveRetrieval.Index` within one send without adding a persistent cache.
- **Multi-turn Lorebook persistence (owner request):** Triggered Lorebook entries stay active across follow-up turns (default **3 turns**, configurable 1–20 in Lorebook Settings), checking both user messages and AI replies so pronoun follow-ups keep context (`LoreBookTurnWindowTest`, `Step4MemoryJourneyInstrumentedTest`).
- **Remaining phone checks:** Confirm on Beta with disposable data: (1) approving a corrected fact, restarting, and seeing only the corrected fact reach the AI while unrelated replies and `None` companions stay clean; (2) creating/filtering an **Unlinked** roleplay memory and confirming it stays out of automatic search until linked; (3) verifying a Lorebook trigger stays active across pronoun follow-ups and respects the turn count setting in Lorebook Settings; (4) separate live-provider extraction quality testing remains outside automated mock tests.

**Start with one complete example.** Follow one invented conversation from scanner draft through approval, restart, retrieval and the actual outgoing request to a mock endpoint. Include a correction, a different speaker and a follow-up where nothing should be recalled. Check the source, wording, owner and current fact at each step. Compare the same input with memory off. Record the first point of failure. Keep this one investigation together.

The [recorded scanner cases](../memory%20baseline.md) test processing of saved model outputs. A new extraction from a configured provider and an assessment of its final answer require separate evidence and authorization for any paid calls. For conversation recall, use the app's fresh preference of **3 exchanges** first. Compare **8** on the same cases because the [evaluation](../conversation_recall_reliability.md) uses a different default. Preserve user settings.

**Additional checks when relevant.** These are risks from the [December audit](../memory-audit.md), not confirmed failures on the latest build. Start with a small synthetic case. Change behavior only after reproducing the problem and checking the intended rule.

- **Edits and relevance.** Change a carried memory to an unrelated subject. Check whether its previous score still selects it. Preserve genuine short follow-ups and current wording.
- **Missing targets.** Follow an unlinked suggestion through approval and search. Check that the user can find it again without widening its visibility.
- **What actually leaves the app.** Use a mock request to check disabled participation, speaker changes, edits or deletion while a send waits, and stale corrections. Compare the final request with the displayed source.
- **Search cost.** [#345](https://github.com/SoulPhosphor/speak-gpt/pull/345) removed unused live scoring. No measured speedup is claimed. Measure the same small and large collections before further optimization. Avoid adding a cache or paid calls without evidence.

Use [Part M](../conversation_recall_plan.md#part-m-roadmap-status-and-consolidation) for feature dependencies. The [scanner design](../Memory%20Scanner%20update%20proposal%20nov%2018.md), [saved memory measurements](../memory%20baseline.md) and [recall measurements](../conversation_recall_baseline.md) hold the details. The optional recall inspector stays deferred.
