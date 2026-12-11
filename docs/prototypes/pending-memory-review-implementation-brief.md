# Coding Assignment: Pending Memory Editing and Review Picker

**Status:** Owner-approved implementation handoff. Build the native Android feature, test it, obtain Codex review for the code PR, and merge to `main` after required checks are green and final review findings are addressed. If a genuine product decision is missing, ask the owner immediately, before dependent coding.

**Base branch:** latest `origin/main` only. **Reference-only design branch:** `origin/design/pending-memory-review-picker`. Never base implementation on old `beta/new-branch`, `archive/old-main`, or the reference prototype branch.

**Visual and interaction reference:** `docs/prototypes/pending-memory-review.html` on `design/pending-memory-review-picker`  
**Agreed behavior and constraints:** `docs/prototypes/pending-memory-review.md` on the same branch.  
**This brief:** `docs/prototypes/pending-memory-review-implementation-brief.md`.

Read `CLAUDE.md`, `ui-style-guide.md`, `ui-style-adoption.md`, the relevant parts of `conversation_recall_plan.md`, and CURRENT `main` implementation/tests. This current assignment approves the redesign described here; do not treat older proposed roadmap items as additional work.

## 1. Deliverables and scope

Deliver a coherent **native Kotlin/XML Pending Memory redesign** with:

1. A complete inline editable **Pending Memory** card; no separate screen required to change its standard fields.
2. The compact empty state **Compare Existing Memories** with **+ Add**.
3. An expandable **Memories in Review (N)** area for related existing memories, automatically found by the scanner and/or added by the user; editable text/title and independent Keep / Retire / Delete choices.
4. A **Select Memories for Review** full-screen multi-select picker that scales to a large library, supports checking AND unchecking automatically or manually included memories, with fixed header and fixed bottom Cancel / Add N to Review or Update Review actions.
5. **Durable staged review state** and an **atomic, revalidated approval operation** that can apply mixed outcomes to several memories, while keeping originals untouched until approval.
6. The correct location for **Save** and **Discard**: **right after the Pending Memory's editable fields, before the related-memory section**. Those controls belong to that specific Pending card, never to a global action footer for the entire Memories list.

**Not this assignment:** Redesigning normal Active/Archived Memories browsing, building a general knowledge graph or permanent "related to" associations, Always/Dates/Fading features, changing regular memory selection limits, or changing unrelated model/voice/recall features. Existing roleplay-specific Pending and paired-Pending workflows must keep their functionality and safety. If their integration requires a behavior choice not approved here, ask the owner; never silently force them into the Active-memory Keep/Retire/Delete rules.

## 2. The full Pending Memory card

Use the prototype's actual field order, not an abbreviated preview. There are **two dropdowns at the top on one row: Scope and Type**, then any applicable **Associated With** target control, then **Title directly under those dropdowns**, **Memory** (full visible, editable content), **Tags** (individual removable chips plus Add), **Vibe** (one-line initially; grows to five lines then internally scrolls), and a compact **Importance** control on the **Vibe heading row**. Importance choices are exactly `-2, -1, 0, +1, +2, +3`; obey the existing Use Importance Ratings setting, including hiding the control and preserving its value when disabled. Read Types dynamically from the user's existing and custom type records. Preserve all existing scope/target validation, multiple applicable targets, and applicable roleplay/lore-card linking rules.

**No visible word count or token count**, although full-input token validation and refusal of over-limit saves still run. Never truncate the actual memory content on the Pending card. Changing fields stays editable on the card; preserve unsaved Pending edits if the user navigates away and returns. Show the Pending card's icon-only **Restore** after its proposed values have been changed, with confirmation; restore its proposed fields, not related-memory choices. Use title caps for control labels; use ordinary sentence case in explanation text.

**Save** and **Discard** are immediately after these fields, then the divider, then the review section. When any related memories exist, show one quiet hint: "Save also applies the review decisions below." This is one combined transaction, not a separate "save new memory only" button. If the owner uses "Accept" as an action synonym, preserve the prototype's agreed onscreen **Save** wording unless the owner explicitly changes it. Discard confirms and removes only the new Pending proposal and its staged review state; it never writes or deletes a related existing memory.

## 3. Review section: zero, one, or many

**Zero associated memories:** show only a compact row:
`Compare Existing Memories                         + Add`
No empty accordion, no vacant panels.

**One or more associated memories:** show **Memories in Review (N)** with a collapsible section, a slightly contrasted neutral surface for each child card, and an always-available **Add to Review** button. Newly added memories expand the section immediately. The user can later collapse/expand without losing any work. A default-expansion preference was discussed but its exact setting/placement was not approved; ask if it is necessary for this task rather than inventing a setting.

No colored vertical stripes, excessive horizontal indentation, or irrelevant metadata. Each related memory card shows its current status, editable **Title** and **Memory** text (full contents), and **Keep | Retire | Delete** on a single compact segmented capsule. **Keep** is preselected for every newly added memory, including scanner-suggested Active matches. Include a short explanation below the currently selected segment on mobile:

- **Keep:** "Stays active as its own memory. No lasting link to the new memory is created."
- **Retire:** "Choose when the new memory replaces older information. The old version stays in history, but leaves regular chat retrieval."
- **Delete:** "Permanently deletes this memory."

One tap switches choices. No double tap or option-unselect requirement. No extra permanent association is created by Keep. Retire marks the older memory superseded and records the historical replacement link; Delete permanently removes only that selected older memory after the existing confirmation. **The choice applies per related memory**, not to all memories in the review.

Each related card has an **icon-only pencil** at top right to open the complete memory editor for other fields. It **must edit a review draft** and return to the same card without prematurely changing the original active record. The Title and Memory fields are editable immediately without the pencil. When either differs from the saved original snapshot, reveal **Restore icon immediately left of the pencil**. Confirm Restore; it resets **only that memory's staged title and text**, leaving its other staged full-editor changes and Keep/Retire/Delete choice untouched. A separate **Remove From Review** (broken-link) action does not delete or alter the memory. Make accidental removal reversible or confirm it, as in the prototype.

Associated memories are a **review list, not a mind map**. Their temporary review association must be stored while the Pending Memory is unresolved, including changes to titles/text and choices. **Keep** results in two independently Active memories with no permanent link. **Retire** creates the existing durable supersession-history relationship. **Delete** removes the chosen existing memory, but must never cascade-delete unrelated memories.

## 4. Select Memories for Review picker

Open this **separate screen** from both the empty-state + Add and the populated review's Add to Review. It does **not** replace the normal Memories screen, and it is not the existing manual attach-to-chat selector.

- Use a stationary **Select Memories for Review** header and a stationary **bottom action row**. The search/filters/results list between them must scroll independently. Account for Android navigation bars, keyboard insets, and small screens.
- Search **titles and full memory text** across the entire eligible library. Expose **Scope** and **Type** filters with live user-defined type options. The initial design permits selecting existing **Active** memories; Pending/Pending paired alternatives keep their special handling.
- Results show concise `Scope · Type`, Title (use display-only "Untitled Memory" when the actual title is blank), the **complete memory text**, and a checkbox. No word/token meters, tag clutter, or edit controls in the selection list.
- Opening the picker starts with **every currently reviewed memory checked**, whether scanner-found or user-added. **Every one can be unchecked.** If a memory is unchecked, indicate that it will be removed **from this Pending review only**. Checking again cancels that removal. **Cancel and Back are non-mutating**.
- Selections remain stable through searches, filter changes, pagination, scrolling, orientation changes, and, where applicable, interrupted/recreated picker state. A previously included memory must not vanish from the selection just because it is outside the current search results.
- **Add N to Review** shows how many NEW memories are being added and is disabled when there is no change; **Update Review** is used when removing previously included memories (whether or not other memories are added). Applying changes returns to the same Pending card and preserves remaining cards' draft edits and decisions. Prevent duplicate review associations. Empty selection can legitimately remove all reviewed memories and return to the compact Compare Existing Memories row.
- Search/paging must scale beyond the current browser's `browseMemories(null, true, 1000)` in-memory cap. The existing `ManualMemorySelection.MAX_COUNT = 5` belongs to another feature and **must not limit this review picker**. Do not invent an arbitrary cap.
- Scanner-suggested matches that the user unchecks must **not be silently reattached on the next refresh**. Persist the user's per-Pending review exclusion/choice appropriately. However, that UI exclusion **must never suppress mandatory Possible Match conflict checks or silently bypass safe save-time validation**; ask the owner about any genuine conflict between those requirements before encoding a behavior.

## 5. Persistence, edits, and atomic resolution

This is the most important implementation responsibility. Do not simulate it with transient Activity state, save an Active memory whenever a text field changes, or rely on the HTML's in-memory sample state.

- Store review state under the **Pending Memory ID** in the existing encrypted-memory architecture. Store included record IDs and provenance (scanner suggestion/manual selection where relevant), user exclusions, **original versions/fingerprints**, each member's Keep/Retire/Delete decision, staged title/text/full-editor changes, and enough expanded state to restore the experience. The exact schema and persistence mechanism should follow the existing data design and migration/backup rules.
- Leaving the Pending screen, scrolling, opening the pencil editor, leaving the app, rotating, or process death must preserve the review. Reopening shows the **same decisions and same unsaved staged content**. No related Active record is changed merely because someone edited its review card.
- Saving a Pending proposal applies the new-memory edits and **all remaining selected-memory actions as one atomic, revalidated operation**. Keep preserves Active status and applies authorized staged edits; Retire changes status, retains history, and creates supersession links using the existing many-to-many model; Delete physically removes only its selected record after confirmation. Follow the app's deletion preference/confirmation requirements where appropriate; never silently convert one semantic choice into another. All constraints, token limits, scopes, target IDs, and status eligibility must be checked before committing.
- Recheck source records, statuses, fingerprints and relationship changes **inside the transaction**; show an informative stale-state/review action instead of overwriting external edits or applying an old Delete/Retire choice. Detect deletion, archiving, restored records, changed matching text, and simultaneous edits. A failed or cancelled operation must not partially activate/retire/delete records.
- On success, update any needed embeddings/search index and refresh Pending counts/matches. On Discard, leave all related saved memories exactly as they were and clean the review draft. Securely handle migrations, backups/imports/restores and cleanup for associated Pending deletes. Do not leak memory contents through error logs or telemetry.

**Existing behavior to preserve:** `PendingMatchPresentation`, `PendingMatchLoader` and `MemoryRowAdapter` distinguish Loading, None, Conflict and Failed (Failed is not None); scanner comparison evidence; existing Pending-pair behavior; transactional stale checks in `MemoryStore.resolveSaveAndEditOld`, `resolveSupersede`, `resolveReplace` and `resolvePendingPair`. These are useful references, **not** support for mixed outcomes as they exist today. Implement safe mixed actions instead of chaining old whole-group operations in separate transactions.

## 6. Native styles, visuals, and accessibility

**Reuse established app styles wherever they already reproduce the intended look.** Read `ui-style-guide.md`, `ui-style-adoption.md` and actual `app/src/main/res/values/themes.xml` before introducing new resources.

Relevant existing families to inspect/reuse:
- `Widget.App.MemoryBrowser.Card`, `Widget.App.MemoryBrowser.*` for card treatment, headings and rows.
- `Widget.App.Field.Label`, `Widget.App.Field.Box`, `Widget.App.Field.Box.MemoryTitle`, `Widget.App.Field.Box.MemoryVibe` for editable fields.
- `Widget.App.Dropdown.CanonicalLabel` / `Widget.App.Dropdown.CanonicalValue` for Scope/Type/Importance controls as appropriate.
- `Widget.App.Chip.Removable` and `Widget.App.Chip.Group` for tag entry/removal.
- **`Widget.App.SegmentedPill` and `org.teslasoft.assistant.ui.widgets.SegmentedPill`** for the existing one-choice sliding capsule; adapt its layout to Keep/Retire/Delete rather than recreating an unrelated hardcoded widget.
- `AppButton.Primary` / `AppButton.Primary.Inline` for Save and positive confirmation, `AppButton.Destructive` / its sizing variants for Discard, Cancel, Remove and Delete where those roles apply; existing shared dialog buttons/layouts for confirmations.
- Borderless icon button patterns such as `Widget.App.QuickTile.EditButton` for pencil, Restore and Remove From Review. Icons have no filled circles/backgrounds unless already approved.
- Shared section hints/surfaces and theme attributes for the nested neutral Memory Review panels.

If an existing style **does not adequately express the approved design**, **create a properly named new shared style/variant** instead of shoehorning the control into the wrong component or copying ad hoc sizes/colors. The owner explicitly authorizes necessary new styles for this design. Reuse theme attributes and dimens; no hardcoded prototype hex colors, fonts, or CSS geometries in Android source. Keep standard button typography and shape, proper title-cap labels, consistent touch targets and content descriptions, field focus/keyboard navigation, text wrapping, screen-reader readout of selection and per-memory status, and layout on the Pixel 8 screen size. Test long labels, custom types, large text, one-line vs five-line Vibe, and active/inactive Importance control.

The HTML is the **design behavior reference**, not production code to paste into a WebView. The Android implementation must use native UI and actual store queries.

## 7. Verification and regression matrix

Make a focused test plan before coding, then implement and run relevant JVM unit tests, Android instrumented tests, and UI checks. Minimum coverage:

1. Pending full form: field order; title under Scope/Type; full text; custom types; target selection; tags; Vibe growth/cap; all six Importance values and off-state; no visible word/token meters; Restore.
2. Zero reviews shows only the compact **Compare Existing Memories · + Add** row; one/many reviews show correctly shaded collapsible panels and an always-visible Add to Review. Adding expands; collapsing keeps edits and choices.
3. **Save and Discard are after the Pending form and BEFORE related cards** for both zero and nonzero review counts, inside the correct Pending card. No duplicate action row and no global cross-card Save.
4. Every related card defaults Keep; Retire/Delete are independent across three or more cards; dynamic explanations correct; text/title inline editing, pencil full edit, conditional Restore only title/text; Remove From Review leaves original memory untouched.
5. Picker: header and bottom action row stationary while results scroll; check/uncheck preselected **scanner and manual** associations; Cancel/Back truly non-mutating; Update Review can remove all; mixed add/remove; no duplicates; preserved edits/decisions of remaining cards; selection survives searching/filtering/paging/rotation.
6. Large data: correct search beyond 1,000 records; no unrelated five-item ceiling; empty search results; no missing selected items hidden by filters.
7. Durable process/app return: staged pending changes, member text/title/full-editor edits, selections, decisions, removals and accordion state survive reopening. Before the final save, ordinary Active-memory retrieval still sees **original** contents.
8. Atomic Save: mixed Keep+edited, Retire, Delete; multi-supersession; exact history links; confirmations; rollback on cancellation/error; correct reindex; no history link for Keep; no Active changes on Discard.
9. Safety: Loading/Conflict/Failed matches; stale snapshot/record/target/relationship; deleted or edited member during wait; Pending pairs; roleplay; archived/superseded records; scanner refresh after a user exclusion; restore/import/migration; concurrent operations. No failure reinterpreted as "no match".
10. Android layouts: narrow phone viewport, IME and navigation bar insets, accessibility/readability, scroll/focus behavior, long related lists, night/base theme. Avoid unnecessary rebind that resets focus/cursor or typed text.

Existing test/reference areas include `MemoryStoreInstrumentedTest`, `PendingPairReviewInstrumentedTest`, `MemoryBrowserActivity`, `MemoryRowAdapter`, `MemoryPossibleMatchReviewActivity` and the app's UI style/test conventions. Update deterministic tests for changed approved behavior and document why. Do not weaken tests to reach green.

Run the repository's appropriate local checks when available, then CI/Android Checks including emulator coverage and `assembleBeta` (with its correct Beta application ID/name). Compare actual results to requirements; fix failures and re-run applicable checks. Do not state that physical-device visual review passed unless it was actually performed.

## 8. Work process, review, and merge

1. **Immediately inspect for true unresolved product decisions** (especially new durable review storage, conflicts with existing scanner mandatory review, Pending-pair/roleplay integration, and any changes to destructive confirmations). Ask focused questions right away **only when existing owner decisions and the cited prototype/brief do not resolve them**; do not ask the owner to redesign a field already agreed on.
2. Fetch current `origin/main`, verify its HEAD, then create a **new implementation branch from that HEAD**. Read the reference files *from the separate design branch* with GitHub or `git show origin/design/pending-memory-review-picker:docs/prototypes/pending-memory-review.html` (and companion Markdown files). Do not merge the design branch as a shortcut, and do not build on it.
3. Trace the existing Pending/Active browser, editor, memory database, scanner matching and current tests, and draft the changed-data/state collision table required by `CLAUDE.md` before committing. Make the smallest coherent implementation; avoid unrelated changes or design drift.
4. Build all approved behavior, including persistence, styling, UI and tests. Keep `origin/main` as the only PR target.
5. Open **one actual code-change PR** with the technical summary, style reuse/new variants, migration/backup behavior, verification evidence, the cases covered, and any remaining limitations. Codex reviews **code PRs only**; request/obtain its review according to the repo's current automatic-review flow, address applicable findings, and ensure the final code changes have been reviewed.
6. When relevant tests, the Beta build and required CI are green and all material review findings resolved, **merge to `main`** as authorized. Do not merge with unresolved required failures, silently missing behavior, or a pending owner decision. Report the merged PR, tests actually run, and remaining real-world phone checks.
7. Preserve the **Beta** app identity (`assembleBeta`, `com.soulphosphor.phosphorshines.beta`, `Phosphor Shines Beta`). Never ship the old pre-release client by accident.
8. Follow repository privacy/metadata rules: no conversation links, private chat excerpts, personal data, or AI co-author/attribution trailers in commits or PR descriptions. Refer to the repo files and technical checks instead.

## 9. Quick Acceptance Definition

From Pending, I can edit the entire new memory **without navigating away**. If I tap Add, I can search thousands of existing Active memories, uncheck scanner-suggested ones, choose more, and apply the selection without losing anything. I can adjust each related memory's title, body, other fields through its pencil, and Keep/Retire/Delete independently. I can leave for an hour, reopen, and see my exact unfinished review while all existing Active memories remain untouched. **Save and Discard are right below the main Pending form, above the review.** Saving commits the entire review safely; Discard leaves existing memories alone. Normal Memories browsing, Pending-pair safety, RAG retrieval and Beta identity still work.

**Visual precedence:** Follow the updated HTML prototype for field order, compact empty state, nested card hierarchy, capsule actions, and picker layout; follow this brief for durable behavior/safety and the latest explicitly agreed changes; follow current Android shared-style conventions for actual colors, typography, components and interaction safety. If the three truly conflict, ask the owner before guessing.
