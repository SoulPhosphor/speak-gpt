# Pending Memory Review and Existing Memory Picker

**Status:** Interactive design reference for discussion, **not production implementation**.  
**Base:** `origin/main`. No application code or behavior changes in this branch.  
**Prototype:** [`pending-memory-review.html`](pending-memory-review.html). All demonstration data is invented and nothing writes to SpeakGPT's databases.
**Coding bot implementation assignment:** [`pending-memory-review-implementation-brief.md`](pending-memory-review-implementation-brief.md). It includes the current approved placement, staging, persistence, existing styles, test matrix, review, and merge requirements.

## Main idea

A new Pending Memory is a complete inline editable form. Existing memories can be **added to the Pending Memory's review** for comparison. That association is a durable **review association**, not a permanent semantic link or knowledge graph edge. Only the **Retire** choice creates a historical supersession link when the Pending Memory is accepted. **Keep** leaves the existing memory independent; **Delete** permanently deletes it after confirmation. Each related memory has its own choice, defaulting to **Keep**. There is no double-tap-to-unselect rule: switching to **Keep** is the neutral choice.

## Pending card without related memories

Keep the two scope/type dropdowns at the top. Put the title directly underneath them. Show the full editable content, removable/addable tag chips, Vibe expanding from one line up to five lines then scrolling, and compact Importance on the Vibe heading row, with the exact signed range `-2`, `-1`, `0`, `+1`, `+2`, `+3`. Respect the existing **Use Importance Ratings** setting when rendering. Show applicable associated target(s), including multi-target selection, when scope requires them, and other fields already supported by the real editor. Fetch the real user-owned memory types, not only the prototype's sample list.

Do not display word or token counts in this Pending view. Internal validation and size checks still apply. Keep the original proposed data available for restoring unsaved draft changes. Do not truncate the full Pending memory content.

When no existing memories are in review, show **one compact row**:

> **Compare Existing Memories**  **+ Add**

Do not show an empty accordion or vacant related-memory panels.

## Pending card with related memories

Replace the compact row with **Memories in Review (N)**, collapsed or expanded as an accordion. New additions auto-expand. The app may provide a preference for default expansion; an individual collapse does not discard drafts. Always provide **Add to Review**, whether the related memories were found by the scanner or manually added.

Place each related memory in a slightly contrasted neutral panel, **without large indentation or colored vertical stripes**. Show status, editable **Title**, editable **Memory** (whole text), and the compact **Keep | Retire | Delete** capsule with an explanation immediately beneath the selected choice. Do not show keywords, tags, vibe, scope/type controls, word count or token count on these related cards. Place an icon-only pencil in the upper right to open a **staged full editor** for other fields. When inline title/body changes, reveal an icon-only Restore immediately **left** of the pencil. Restore confirms and resets **only the title and text** to the version captured at the start of this review; it does not reset other staged fields or the Keep/Retire/Delete decision. A separate broken-link icon offers **Remove From Review**, never Delete.

Recommended one-line capsule explanations:

- **Keep:** "Stays active as its own memory. No lasting link to the new memory is created."
- **Retire:** "Choose when the new memory replaces older information. The old version stays in history, but leaves regular chat retrieval."
- **Delete:** "Permanently deletes this memory."

On a phone, display the explanation under the selected segment, not only on hover. A small information icon may be used, but must not be the only way to learn what a destructive choice does.

## Selecting existing memories from a large library

**+ Add / Add to Review** opens a full-screen **Select Memories for Review** picker instead of nesting the entire library inside the Pending card.

- Search memory **title and full text**, using the existing browser behavior as a starting point. Search must operate across the eligible library, not just records loaded on screen.
- Scope and Type filters are visible. Pull Type choices dynamically from user-owned memory types. Only eligible existing **Active** memories are selectable in the initial design; Pending pairs require their existing specialized handling.
- Show each candidate's **Scope · Type**, title (or visual-only "Untitled Memory" placeholder when absent), **complete memory text**, and one checkbox. No word/token meters, no tag clutter, no unrelated card actions.
- Multiple memories can be checked; the picker has a **stationary header** and a **stationary bottom action bar** with **Cancel** and **Add N to Review**. Only the picker content between them scrolls, so the user can confirm a memory immediately after finding it, even in a huge library. The buttons must remain visible above Android's bottom safe area and while search/filter results change. **Add N to Review** updates its count (including **Add 1 to Review**), and is disabled when nothing new is selected. Closing the picker without adding does not alter the pending review.
- **Already-associated memories, whether discovered by the scanner or manually added, appear checked and can be unchecked.** The picker begins with the Pending Memory's full current review selection, even across filters. Unchecking marks the memory for removal from this review only, never deletion from the memory library. Checking it again cancels that removal. The bottom action says **Add N to Review** when only new memories were selected, **Update Review** when any existing review memory was unchecked, and is disabled when no changes were made. **Cancel / Back** preserves the prior review selection and all staged edits. Applying changes preserves staged edits and Keep/Retire/Delete choices for memories that stay checked; it must not duplicate already-associated records.
- When an automatically found memory is removed from this Pending review, record that **user exclusion** with its Pending Memory ID so refreshing the scanner's match suggestions cannot silently reattach the same result. This exclusion affects the *review UI only*: it cannot bypass the independent Possible Match conflict checks, eligibility rules or save-time revalidation. A genuinely changed match may need a fresh user review.
- The picker also shows **In Review · Uncheck to Remove** for included candidates, and **Marked for Removal · Check to Keep** for unchecked ones. No separate irreversible unlink happens during selection.
- Search, filters and paging must handle large libraries without requiring scrolling through hundreds of full cards. The current browser uses `browseMemories(null, true, 1000)` and applies filters in memory, so blindly reusing that strategy would silently omit records beyond the first thousand. Provide a scalable query/paging strategy in production.
- The existing `ManualMemorySelection` has a **five-item limit for a different workflow**. Do not reuse that cap for the review picker. Any review-specific resource limit must be explicitly designed and approved, not silently imposed.
- When a user adds records, return to the same Pending Memory and automatically expand **Memories in Review**.

## Staging, persistence and safety

- A Pending Memory owns a persistent review draft, keyed to its memory ID. Store **manual and scanner suggestions** in the same durable review UI without misrepresenting automatic matches as user selections. Save attached memory IDs, source/identity, individual decisions, staged inline/full-editor edits, and accordion state. Leaving the page, opening the editor, navigating to another chat or restarting the app must not lose the review.
- **Do not write staged edits to saved active memories immediately.** The associated existing memories remain untouched until the parent Pending Memory is accepted. Full-editor changes also remain staged. If a user discards the Pending Memory, discard its review draft and leave existing memories untouched.
- On final Save, revalidate all involved records and relevant scope/target relationships within a safe atomic resolution. Apply distinct Keep, Retire and Delete actions to each chosen memory. Keep may apply its approved staged edits while leaving the record active and independent; Retire preserves version history and removes the old record from ordinary chat retrieval; Delete requires the existing destructive confirmation.
- A review association is **not** a long-term memory-to-memory relationship. Keep must not create one. Retire creates supersession history using the existing data model. The code currently provides multi-memory supersession and deletion **in separate whole-group operations**, so mixed per-memory outcomes plus staged edits require new safe transaction logic, not just new buttons.
- The existing Possible Match check can be Loading, None, Conflict, or Failed. Never bypass it or its stale-data safeguards just because the new UI is inline. The existing dedicated Pending-pair logic must also be preserved or consciously integrated.
- If a related record is edited or deleted elsewhere while a review is open, show the change, keep the rest of the review safe, and require a deliberate revalidation/review before committing stale decisions.
- **Remove From Review** only removes the review relationship. It must not modify the existing memory, and a mistaken removal should be reversible or confirmable.

**Scope boundary:** This picker is only opened from the **Add** action of a Pending Memory for comparing existing memories. It does **not** replace or redesign the ordinary Memories browser. After choosing memories, return to the same Pending card, preserve its in-progress edits and review decisions, and leave the ordinary browser unchanged.

## Pending Save and Discard placement: approved

**Owner decision:** Put the Pending Memory's **Discard** and **Save** actions immediately after its complete editable fields (Scope, Type, optional Associated With, Title, Memory, Tags, Vibe, Importance), **before** the compact Compare Existing Memories row or expanded Memories in Review accordion. Do not force the user to scroll past dozens of related cards to save a Pending Memory. These actions apply to **the whole Pending Memory and every staged Keep, Retire, Delete, and text/title/full-editor edit** in its review. When the review is nonempty, show a concise inline hint: "Save also applies the review decisions below." Destructive deletion still requires confirmation. Place these actions **inside their specific Pending card**, not as a global sticky footer on the Memories list.

In the separate full-screen **Select Memories for Review** picker, keep **Cancel** and **Add N to Review / Update Review** stationary at the **bottom of that picker screen**. The picker action row is not the Pending card's Save/Discard row, and the two must not be confused.

## Normal Memories browser: follow-up design

The screenshot of today's Memories list has words and tokens as a prominent first row, a tiny scope icon, often no title, and a chevron into the separate editor. A reasonable separate redesign is to replace the word/token header with **Scope and Type**, display Title when present (the existing browser deliberately hides an empty title), retain full Memory text, and preserve a simple edit entry point. This is **not** identical to the picker: the picker adds selection checkboxes and intentionally omits editing actions. Do not let the Pending redesign silently change normal Memories behavior before that separate UI is approved.

## What the prototype demonstrates

- Preview toggle: **No Matches** to see the compact row; **With Matches** to see an expanded review with two example memories.
- **+ Add / Add to Review** opens the full-screen multi-select picker, with working search, scope/type filters, checkboxes, already-in-review state, and an Add count.
- Adding returns to the Pending card and reveals the editable related cards. Every added card starts **Keep**.
- Changing a related title or text reveals Restore. Keep/Retire/Delete changes the explanation. Pencil opens a sample staged full editor. Unlink confirms removal.
- No prototype Save/Discard changes actual memory data, and no selection is committed to the repo's app databases.

## Implementation note

The prototype is a visual interaction reference, not the app's architecture. App behavior must follow the real `origin/main` `MemoryBrowserActivity`, `MemoryRowAdapter`, `MemoryStore`, `PendingMatchPresentation`, `MemoryPossibleMatchReviewActivity`, and `PendingPairReviewController`, while preserving existing safety checks and tests. Avoid implementing test-only or mocked behavior as a silent production fallback.