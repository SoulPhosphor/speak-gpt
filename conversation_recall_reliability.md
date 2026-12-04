# Conversation Recall Reliability

Built from PR #293, commit `0865d8861a9da01cc006d608f6edb2bd13a08e01`. Production changes are limited to conversation recall, its keyword-index refresh, model warm-up, and the existing memory diagnostics. Saved-memory keyword normalization and Beta identity are preserved.

## Changes

- **Word Forms:** Conversation passages and queries use the same Snowball English normalization. A narrow adjective rule joins `squeaky`, `squeakier`, and `squeaking`. Whole-term matching avoids arbitrary prefix collisions. Non-English words and internal apostrophes are preserved. Search-settings keyword version 2 refreshes existing passage keywords through normal background indexing; identical model inputs reuse their made vectors.
- **Changed Plans:** Ranking has a bounded recency multiplier (floor 0.65, half-life 30 days / 20 messages), measured against the newest relevant evidence. Relevance gates still run first. Explicit historical-date queries retain historical ranking. Topic-index lookahead can attach explicit later user corrections even when they fail standalone query retrieval. Repeated implicit corrections are followed within the existing budget; intermediate versions are marked `[Earlier Update]`. Corrections are prioritized ahead of their old plans for budgeting, then displayed chronologically with `[Earlier]`, `[Later Update]`, timestamps, and message numbers. A known old plan is withheld if its attached correction becomes unavailable before assembly.
- **Broad Questions:** Delivery allows eight snippets within the same 6,000-character total, framing included. Each snippet is capped at 1,200 characters and receives a fair share of the available space. Matching passage offsets guide excerpts; optional context is bounded to 120 characters. Short source passages stay intact when they fit. Long passages trim around actual matched terms rather than the start of a verbose answer. Code-based continuity retains up to eight delivered exchange IDs.
- **Startup:** A missing live query reader triggers immediate keyword-only retrieval. Missing query or passage vectors receive full-strength keyword scores, and keyword-qualified pieces can work without semantic scores. Query inference reserves time for keyword fallback. Opening an enabled chat requests background warm-up through the existing synchronized loader and repair executor; repeated requests collapse. Optional early warm-up skips Android's low-memory condition. The new eager trigger is chat entry, rather than every app launch, to limit unnecessary loading while viewing logs or settings. Keyword-only searches (no message vector) count a word the chat never used at 40% of a rarest word's weight instead of in full, so everyday words such as "going" or "getting" do not sink an ordinary question; the rarity check still applies. "Remind" is treated as retrieval framing, like "remember" and "recall".
- **Weak Extras:** The meaning score runs from 0 at similarity 0.40 to full strength at 0.80 (`RecallMeaningScore`); it reached full strength at 0.55 before, which scored every similarity above it the same. The minimum blended passage score is 0.16. A narrow question's candidates must reach 80% of the strongest evidence score within the same origin tier and scoring mode; a candidate newer than the strongest one whose opening message is worded as a correction is never cut by this. Pending-vector keyword scores cannot raise the cutoff for hybrid results. Broad and multi-section queries preserve independent matches. Broad keyword queries remove retrieval framing while retaining qualifiers, and incidental category words in an AI reply cannot qualify an unrelated opening question by keywords alone. Gates can still return an empty result.

## Memory Evidence

All additions reuse existing records and retention controls:

- Full memory samples now include current/selected embedding model, load state/duration, live native sessions and close failures, active input type and token count, largest input, completed/failed/cooperatively stopped reads, queue activity and pending priorities, tokenizer vocabulary retention, and vector-cache sizes/key lengths.
- RSS, peak RSS, anonymous/file-backed resident pages, and process swap complement existing PSS, Java/native heap, system pressure, thermal state, Whisper model, screen/service lifetimes, and active work.
- Whisper's compact timing tail includes embedding state and current read size.
- Model load, self-check, readiness, failure, and native release create lifecycle checkpoints. At most one read checkpoint pair per minute updates the saved kill sample without appending repeated read lines to the log. The ordinary chat-use sampling window remains in charge of heartbeat logging.
- Pressure callbacks use the existing sampler thread. The existing encrypted-log writer serializes checkpoints after previous-process exit reporting, preserving the old process's last sample during startup. Checkpoints retain capture time, and abnormal exits (including signals, native crashes, and ANRs) carry the same PID/time-checked memory evidence as low-memory kills. Diagnostic probes never load an embedding model or tokenizer.
- ONNX session options are closed after session creation. The model's existing read/close lifecycle remains authoritative; session counters decrement on actual successful native release.

These changes supply evidence for phone testing. They do not establish the cause of an earlier Android kill or measure the combined Whisper/Gemma footprint on the user's Pixel.

## Validation

The natural-text regression cases cover inflections in both directions, unrelated prefixes, changed decisions, eight distinct bug fixes beside huge replies, a match deep inside a long answer, cold/failed readers, reserved fallback time, short topic terms, weak extras, unrelated corrections, destination-based travel changes, refresh without discarding made vectors, and cooperative-stop diagnostics. Existing eligibility, source-change, continuity, passage, and assembly checks are also run.

The retrieval-only evaluator now counts already-read exchanges from the request input even when they never pass a search gate. Its previous result-based counting could label an already-present correction as missed. Expected answers are unchanged.

The real-model comparison uses the pinned EmbeddingGemma q4 files and ONNX Runtime 1.20.0, the app's tokenizer and passage builder, the existing frozen questions/additions and their existing holdout. Native Android behavior is checked separately by Android Checks. The existing holdout was inspected during this repair, so these are regressions on known cases, not a new blind quality estimate. Desktop results are not phone latency or peak-memory measurements.

| Delivery Measure | PR #293 | This Change |
| --- | ---: | ---: |
| Original/additional question answers delivered | 53 | 62 |
| Original/additional answers missed | 23 | 14 |
| Original/additional irrelevant additions | 19 | 19 |
| Held-out question answers delivered | 8 | 10 |
| Held-out answers missed | 2 | 0 |
| Held-out irrelevant additions | 3 | 3 |
| Latest correction available in six changed-plan contexts | 4/6 | 6/6 |

An expected answer already in the request is counted separately, not as retrieved or missed. The six-context result means the latest correction is recalled or already present; it does not mean every old version is returned or that an AI response was judged correct. Two changed-plan cases still miss their older version. The broad bug and screen questions deliver all five expected exchanges each; the house-leak question still fails retrieval before formatting. The latter needs better handling of scope wording, rather than a larger delivery budget.

Run the normal targeted Gradle tests and Android Checks for the current code. The existing `RecallEvaluationDesktopTest` writes current delivery evidence to `delivery-current.json`; set `RECALL_EVAL_COMPARE_SETTINGS=1` only when intentionally comparing parameter/limit alternatives. No fixture expectations were rewritten to fit these changes.

## Further Issues Found

1. **Shared native memory policy:** Whisper and the embedding model have independent retained lifecycles. There is no coordinated budget or pressure-triggered policy for keeping both models resident. This is the next phone measurement to prioritize using the new checkpoints.
2. **History-sized working sets:** Preparation, the engine and assembly now share one read per send (`OneSendChatReads`): a repeat read returns the copy already read while the chat's stored version (or the save number of its copy waiting to be saved), change count and pending saves show no change, and reads again otherwise. While a save is still on its way to storage, recall reads that waiting copy instead of skipping the chat. Similarities and rank maps still grow with passage count and query sections; reducing retained intermediate maps could lower peak Java memory further in long chats.
3. **Retained tokenizer:** Resolved. `EmbeddingTokenCounter.invalidate()` (model download or removal) now releases the cached tokenizer; a load still running at that moment serves its caller but is not kept.
4. **Saturated semantic ranking:** Resolved; see Meaning Scale below.
5. **Experimental sends:** `LiveConversationRecall.prepare` explicitly bypasses experimental/parallel requests. Those sends require a separate integration task.

## Meaning Scale

Measured with the same desktop run (pinned q4 files, ONNX Runtime 1.20.0, `RecallEvaluationDesktopTest`, which now also writes `similarities-desktop.json`, `delivery-keywords-only.json` and, on request, `meaning-sweep-desktop.json` and `keywords-only-sweep.json`). Raw similarities of each question's exchanges: correct ones span about 0.30–0.81 (median 0.58), others mostly fall below 0.46 (90th percentile), maximum 0.69. Above 0.55 the correct share rises sharply (66 correct and 43 others at 0.55 or more; 49 and 11 at 0.60; 33 and 1 at 0.65), which the old full-strength point flattened. With full strength at 0.55, no minimum score or cutoff ratio removed more than three of the 22 tuning-set irrelevant additions without losing an expected exchange.

The full-strength point, minimum score and cutoff were chosen together from the middle of the range that lost no expected exchange on the tuning set (full strength 0.75–0.85, minimum 0.14–0.18, cutoff 75–85%); minimum 0.20 or a 90% cutoff starts losing exchanges. The holdout was looked at only after choosing, and it was already inspected during the earlier repair, so it is not a blind estimate.

| Delivery (normal search) | Before | After |
| --- | ---: | ---: |
| Questions: expected delivered / missed | 62 / 14 | 62 / 14 |
| Questions: irrelevant additions (of them must-not) | 19 (5) | 9 (2) |
| Follow-ups: irrelevant additions | 3 | 1 |
| Held-out questions: delivered / missed / irrelevant | 10 / 0 / 3 | 10 / 0 / 2 |

Every expected exchange delivered before is delivered after; every change is a removed addition.

| Delivery (keywords only) | Before | After |
| --- | ---: | ---: |
| Questions: expected delivered / missed / irrelevant | 51 / 25 / 10 | 55 / 21 / 11 |
| Follow-ups: delivered / missed / irrelevant | 9 / 6 / 0 | 11 / 4 / 2 |
| Held-out questions: delivered / missed / irrelevant | 7 / 3 / 2 | 10 / 0 / 2 |

Changed plans are unchanged: the latest decision is available in all six contexts. Two still miss the older version (garden steel: the older plan's stand-out is 2.05, under the 2.53 gate; trip car: the newer decision is already in the request and the older plan does not pass the gate). Reaching them would need a backward link from a correction to the plan it replaced.

