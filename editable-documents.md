# Editable Documents in Chat

**Implementation handoff · December 20, 2026 · Planned, no app changes yet**

A writer can ask for a draft, edit it by hand, then ask for one paragraph to change. The next edit must use the writer’s saved wording. Everything outside the requested change stays intact. A question about the draft should get a chat answer without touching the document.

When assigned, start at **Save and Edit Locally** and work down this page. Start each change from the latest `origin/main`. Follow the [working rules](CLAUDE.md) and leave the [work order](project-plan.md#work-order) intact. Keep code changes covered by Codex review and relevant Android checks. Build Beta, never Pre-Release. Record the last verified result and next unfinished item here after each code change lands.

## Save and Edit Locally

### How Many Documents?

**Recommended first release limit — three saved documents per chat, including detached ones.** Put the limit in one creation policy so it can change later. A single count keeps the picker simple. Limiting what reaches the model is a separate job.

- Give every document a permanent ID tied to its chat ID. Titles are display text. Support renaming and use Document 1, Document 2 and Document 3 when titles are missing. Never use a title or list position to authorize a change.
- Enforce the limit atomically for every creation path. At capacity, explain the limit locally and keep all three intact. Never overwrite, detach or delete another document to make room. Keep existing documents readable if a restored chat exceeds a future limit.
- Keep current Markdown, revision, access state, edit time and author locally. Use a separate store with the same privacy protections as chats. Load titles and states for the picker without loading all text and history. Keep writes and rendering work off the main thread where practical.
- Reuse the chat response menu for **Save as Document**. This copies an existing answer locally without another model request. The original answer remains ordinary chat history. AI creation directly into a document is covered below.

### Settings and Navigation

Add **Documents** with Lucide `pencil-sparkles` directly below **Images** and above **Appearance** in [Settings](app/src/main/res/layout/activity_settings.xml). Update both neighboring constraints and [SettingsActivity](app/src/main/java/org/teslasoft/assistant/ui/activities/SettingsActivity.kt). Use existing switch rows. All three switches start off.

| Switch | Behavior |
| --- | --- |
| Enable Documents | Enables creation and AI document features. Turning it off preserves local access, manual edits, export and saved permission states. |
| Allow Automatic Creation | Off requires a request to create. On permits creating a standalone draft when appropriate. |
| Allow Automatic Editing | Off requires a request to edit. On still respects questions, explicit instructions, locks and detachment. |

Disable the two automatic options while the master switch is off. With both automatic switches off and documents enabled, a direct request still works in one interaction.

In the [chat header](app/src/main/res/layout/activity_chat.xml), insert the document button immediately left of `btn_chat_menu`. Move `btn_conversation_summary` one position left when needed and update the header barrier. Preserve summary, bookmark and other existing controls.

- No documents — hide the icon.
- One — show its state and open it directly.
- Two or three — open a list with each title and state icon, including detached documents. For the header, show the editable icon if any document is editable, otherwise the locked icon if any is readable, otherwise the detached icon. This describes saved access. The global switch always overrides AI permissions.
- Choosing a document opens it for the user. It never implicitly authorizes an AI write.

### Access and Reattachment

| State | Chat Icon (Lucide) | Editor Icon (Google Material) | AI Access When Enabled |
| --- | --- | --- | --- |
| Available | `file-text` | `lock_open` | Read and edit |
| Locked | `file-lock` | `lock` | Read only |
| Detached | `sticky-note-off` | `lock` | None, including discovery |

Use the requested icon designs. Verify asset availability and licensing before importing vectors. Icons show the current state. Give them accessible descriptions that distinguish locked from detached. The user can always read and edit all three states.

- Tap the lock in the editor to switch immediately between available and locked. No dialog. Never unlock from chat.
- Immediately above **Delete Document**, show **Remove AI Access**. Detaching keeps the same document, chat association, full text and history. Keep the document visible in the user’s picker. Replace the menu item with **Restore AI Access**.
- While detached, both the lock and **Restore AI Access** can reattach the same document. Use the standard confirmation **Allow AI Access?** with “Allow the AI to read and edit this document?” and **Cancel** / **OK**. Cancel preserves detachment. OK makes the latest saved revision available again without reimporting or resending it. Restoring access never revives an old pending edit.
- Keep **Delete Document** separate and use the existing destructive confirmation pattern. Never discard a document as a side effect of changing permissions.

### Editor and Save Feedback

Read the [style guide](ui-style-guide.md) and [adoption map](ui-style-adoption.md). Use the existing theme, header, button, field, dialog, typography, spacing and tint resources. Keep labels and titles in title case and ordinary prose in sentence case. Avoid hardcoded theme colors, including in formatted text.

Use an icon-only header with a back chevron on the left and lock, floppy-disc save and overflow on the right. Put **Rename**, **Version History**, **Export**, the access action and **Delete Document** in that order in overflow.

Open formatted, readable text immediately. Tap to type without an edit-mode switch. Keep the keyboard closed until requested. Offer headings, bold, italics, lists, quotes, links and undo/redo. Preserve Markdown for tables, fenced code, nested lists, significant whitespace and unsupported constructs. Markwon already renders Markdown. Test round trips through the editable representation before relying on it for saving. Opening and closing must never normalize the source.

- Follow [ConversationSummaryActivity](app/src/main/java/org/teslasoft/assistant/ui/activities/ConversationSummaryActivity.kt) and [SaveIconFlash](app/src/main/java/org/teslasoft/assistant/ui/util/SaveIconFlash.kt). Use `Widget.App.ActionBar.SaveButton` and the existing disc drawable. After a successful write call `SaveIconFlash.flash(button)` for the standard green feedback and show the existing short saved toast. Keep the editor open on ordinary Save. On failure use `flashError` and the standard error feedback. Keep the draft open and dirty.
- Compare the draft to the saved content. If unchanged, leave immediately. If changed, both the chevron and Android back navigation use the standard unsaved changes popup with [Cancel, Discard, Save](app/src/main/res/layout/dialog_cancel_discard_save_row.xml). Keep those labels in that order on one line when they fit. Let the shared row wrap at larger font sizes. Cancel stays, Discard leaves without writing, Save leaves only after success.
- Keep unsaved work separate from saved versions and model input. Preserve it across screen recreation. Never refresh an open dirty editor over the user’s typing.

### Version History and Export

Keep the current document plus the last **three previous saved versions**. Show time and author (user or model). Allow reading and restoring a previous version. Restoring different text creates a fresh revision and preserves the displaced current version. Leave current access permissions alone.

One changed manual save or one successful AI edit, even with several changes, creates one revision. Opening, reading, typing, undoing back to the original, discarding, saving unchanged text, renaming, changing permissions and failed operations create none. Advance the revision and trim history in the same transaction. A failed write must leave the previous state recoverable.

Export via Android’s file picker. Markdown (.md) preserves source, plain text (.txt) keeps readable paragraphs and lists without markup, and PDF (.pdf) renders formatting with margins and page breaks. Check multiline tables, long paragraphs, Unicode and clipped lines across page boundaries. Handle cancellation without changing the document.

Include current text, versions, IDs, access state and settings in the applicable [backup and restore paths](chat-storage-and-backup-plan.md). Test older backups with no documents, ID remapping, chat deletion, interrupted restore and restart. Never reconnect a detached document during restore or expose one chat’s text to another.

## Connect the AI

### Keep Discussion in Chat

| Request | Expected Result |
| --- | --- |
| “Does the opening work?” | Answer in chat. Leave the document alone. |
| “Give me two alternatives here in chat.” | Write just those alternatives in chat. |
| “Create a document with the draft.” | Create it directly and show a short result. |
| “Replace the last paragraph with a shorter ending.” | Apply the edit directly. No preliminary chat draft, approval step or repeated generation. |
| “Keep the wording for now. What’s missing?” | Discuss only, even with automatic editing on. |

Apply the same rules to typed and hands-free requests. Resolve the target by chat and document ID. If the request truly fits two documents, ask which one. Never silently pick the first or last opened. Keep ordinary discussion free of unintended writes. Do not add a paid classification call to every message.

### Send Only What the Request Needs

Start with [ChatSession](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt). At baseline `35cab03`, regular and legacy requests offer image tools and `handleAssistantToolCalls` rejects other names. Reuse streaming assembly, capability handling and usage accounting. Dispatch by tool name and keep image-specific restrictions and follow-ups scoped to images. Preserve image generation with both features on.

- Keep editable documents separate from [attachment bookmarks](document-includes-plan.md). Never insert document bodies or old versions into recurring chat history, folded attachments, summaries, memory scanning, search embeddings or diagnostic logs as a side effect of document work.
- With the feature off, send no document instructions, descriptors or tools. With it on, expose at most accessible IDs, titles, current revisions and permissions for the active chat. No automatic body, version history or outline. When there are no readable documents, omit read/edit tools. Keep creation available only where permitted.
- Support create, outline, scoped read, and targeted replacement, insertion or deletion. Fetch only relevant current passages and enough context. Read the full current document when genuinely needed. Use short results instead of echoing the whole draft. Count every model request, including tool continuations and retries. Avoid another generation solely to say “saved.”
- Do not retain retrieved passages in subsequent unrelated requests, including cached continuations. Recheck permission before sending a read result. Detachment excludes even the title from future AI discovery. It cannot retract text already sent or remove independent quotes in ordinary chat history.
- For providers without reliable tool support, preserve normal chat and manual Save as Document. Never interpret arbitrary prose as a write or claim an unsupported edit succeeded. Exercise streaming, non-streaming, retries, background completion and simultaneous model replies.

### Make Saved Changes Authoritative

A model remembering an older draft is never evidence of the current content. Supply the actual current target text before editing. Bind each read to its document ID, chat, content revision and access generation. A fresh revision number pasted onto stale text is insufficient.

- Validate the complete response before writing. Require an unambiguous target and matching expected text or stable passage identity. Apply all changes together or none. Reject partial streams, conflicting ranges, duplicate execution and unauthorized full replacements.
- In the write transaction, recheck identity, current revision, permissions, feature settings, access generation and restore generation. Invalidate pending work on lock, detach, deletion, disable or restore, even if access is later restored. Reject stale cached reads and cross-chat calls.
- If a manual save won the race, retrieve the new passage and re-evaluate the original instruction when still authorized. Never blindly replay the old replacement. If the target is no longer clear, leave the saved text intact. Preserve any unsaved local draft and prevent a stale manual save from overwriting newer work.
- Show success only after durable commit. One request must not produce duplicate versions after retries or screen changes.

## Verify Before Calling It Complete

Use disposable fixtures. Record automated results separately from physical phone and live provider checks.

| Test | Evidence to Collect |
| --- | --- |
| Manual edit wins | Save a unique phrase by hand, switch models, then edit a neighboring sentence. Inspect the actual model input for the new phrase and verify unchanged text survives byte for byte. Repeat with a delayed stale edit. |
| Reversible detachment | Detach, manually change text, restart, then try both reattachment paths. Confirm zero document metadata or text while detached, unchanged ID and history on reconnect, and latest text on the next read. |
| Permissions during a wait | Lock, detach, disable, restore or delete during a delayed read/write. Re-enable before completion. Verify no stale dispatch, write or success message. |
| Capacity and identity | Try simultaneous creates at two documents, duplicate titles, rename, mixed access, fourth creation and two chats with the same titles. Verify limits and exact targets. |
| History and recovery | Save four changes, restore an older revision, cancel, discard, undo, fail a save and rotate during editing. Check the three-version window and intact drafts. |
| Screen and export | Check shared green disc and toast, back gesture, button order, narrow display, large fonts, theme colors, header crowding and exported files opened independently. |
| Token use | Compare an unrelated turn, a targeted edit and a full rewrite on the same fixture. Inspect all outbound payloads and total input/output usage including retries. Separate measured results from estimates. |
| Regression checks | Verify old chats, backup recovery, image tools, chat summaries, memory, voice and provider switching. Check Beta installation and report anything still unverified. |
