# Editable Documents in Chat

**Implementation handoff · December 20, 2026 · Planned, no app changes yet**

A writer can ask for a draft, edit it by hand, then ask for one paragraph to change. The next edit must use the writer’s saved wording. Everything outside the requested change stays intact. A question about the draft should get a chat answer without touching the document.

When assigned, start at **Save and Edit Locally** and work down this page. Start each change from the latest `origin/main`. Follow the [working rules](CLAUDE.md) and leave the [work order](project-plan.md#work-order) intact. Keep code changes covered by Codex review and relevant Android checks. Build Beta, never Pre-Release. Record the last verified result and next unfinished item here after each code change lands.

## Save and Edit Locally

### How Many Documents?

**Recommended first release limit — three saved documents per chat, including detached ones.** Put the limit in one creation policy so it can change later. A single count keeps the picker simple. Limiting what reaches the model is a separate job.

- Give every document a permanent ID tied to its chat ID. Titles are display text. Support renaming and use Document 1, Document 2 and Document 3 when titles are missing. Never use a title or list position to authorize a change.
- Enforce the limit atomically for every creation path. At capacity, explain the limit locally and keep all three intact. Never overwrite, detach or delete another document to make room. Keep existing documents readable if a restored chat exceeds a future limit.
- Keep current extended Markdown, revision, access state, edit time and author locally. Use a separate store with the same privacy protections as chats. Load titles and states for the picker without loading all text and history. Keep writes and rendering work off the main thread where practical.
- Reuse the chat response menu for **Save as Document**. This copies an existing answer locally without another model request. The original answer remains ordinary chat history. AI creation directly into a document is covered below.

### Document Format and Editing

Build the production feature in this order and test each part as it lands. Skip a separate proof of concept. An **editable artifact** is the saved document in this plan. In the attachment code, `IncludeForm.ARTIFACT` means a short reminder left by **Remove**. Those are separate records with different purposes.

Use extended Markdown as the editable source. Keep Markwon for chat messages. Use Flexmark-Java for documents with its core and selected modules at one compatible version (start with [0.64.8](https://central.sonatype.com/artifact/com.vladsch.flexmark/flexmark-all)). Register the extensions explicitly. Skip `flexmark-all`. Installing an extension supplies syntax handling. Connect each supported feature to visual editing, saved source, AI reads and writes, and the relevant exporters.

1. **Preserve the source.** Keep the original Markdown and use Flexmark’s source positions to map visual edits to precise ranges. Apply changes only to those ranges. Reparse affected structure as needed. Never run the whole draft through a formatter on save. Preserve untouched whitespace, nested lists, tables, code fences, escapes and unknown syntax byte for byte. Preserve unsupported blocks intact through neighboring edits.
2. **Share formatting rules.** Maintain one definition of allowed formatting, its syntax, scope, defaults and supported outputs. Use it for editor commands, rendering, validation, import, export and AI tool instructions. Keep unsupported attributes inert. Avoid arbitrary styling or executing embedded content. Preserve literal braces in prose and code.
3. **Make alignment editable.** With [flexmark-ext-attributes](https://github.com/vsch/flexmark-java/wiki/Attributes-Extension), define `{.left}`, `{.center}`, `{.right}` and `{.justify}` for paragraphs and headings. SpeakGPT supplies the visual meaning. Use one separating space before the trailing attribute. Verify the parsed owner, especially after bold, a link or punctuation. Apply alignment to the entire block, never just its last word. Keep table column alignment independent. Handle new empty paragraphs, wrapping, split, join, selection, undo and redo without leaking alignment into neighbors.
4. **Keep the editor responsive.** Reuse parser configuration, do expensive import, parsing and export off the main thread, and discard stale results. Avoid rebuilding a full document on each keystroke or loading inactive documents for chat. Check memory and responsiveness on long documents.

#### Document Extensions

Use these Flexmark modules as each feature is connected. Prefix each module name with `flexmark-ext-`. The AI should only see features that work end to end in the installed version.

| Modules | What to Support |
| --- | --- |
| `attributes` | Paragraph and heading alignment first. Use the same mechanism for named styles, font size, text color, highlighting, indentation and line spacing as support is added. Keep internal editing identities under app control. |
| `tables`, `gfm-tasklist` | Tables with column alignment, captions and column spans, plus editable checklists. |
| `gfm-strikethrough`, `ins`, `superscript` | Strikethrough, inserted text displayed with an underline, and superscript. Preserve the distinction between insertion markup and ordinary imported underlining. |
| `autolink`, `anchorlink`, `toc` | Recognize links, generate heading targets and build a navigable table of contents. Keep references valid after headings change. |
| `footnotes`, `definition`, `enumerated-reference` | Footnotes, glossaries and numbered references to sections, tables and figures. Check renumbering after insertion and deletion. |
| `resizable-image` | Preserve image dimensions and resolvable references with the document and its versions. Never fetch external images just by opening a file. |

Keep callouts, abbreviations, wiki links, reusable macros and automatic typography optional. Leave issue tracker, site publishing, video embed and legacy parser integrations out. Avoid automatic punctuation changes to saved writing.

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

### Import and Convert Attachments

In the chat plus menu, use **Create Document** (Lucide `file-pen-line`) for a blank draft and **Import Document** (`file-up`) for Android’s file picker. Reuse the saved formatted source for eligible past attachments. Keep the existing ordinary attachment action separate. Use text-only actions inside existing attachment menus.

| Source | Editable Copy |
| --- | --- |
| Plain text (`.txt`) | Preserve literal text, blank lines, spacing and Unicode. Escape Markdown where necessary so a line beginning with a number sign or asterisks remains literal. |
| Markdown (`.md`, including the existing `.markdown` alias) | Preserve the source, including supported attributes and unknown constructs. |
| Word (`.docx`) | Read paragraphs, character formatting, styles, headings, lists, links, tables and supported images from the file. Resolve direct alignment and inherited paragraph styles. Map supported structure directly to extended Markdown locally. |

Limit editable file creation to these three formats. Keep PDF out of document import and attachment conversion. Leave ordinary chat attachment support and the existing PDF export requirement separate. Legacy Word (`.doc`) and OpenDocument Text (`.odt`) are outside the initial import scope. Do not mislabel either as DOCX.

For Word, reuse the existing bounded file handling and a maintained reader where Android compatibility allows. Apache POI’s XWPF is a candidate for reading and writing DOCX. Check its Android dependencies before adopting it. Flexmark’s [DOCX renderer](https://github.com/vsch/flexmark-java/wiki/Docx-Renderer-Extension) handles output only and has limited style support. Explicitly map paragraph alignment in both directions. Avoid routing the document through HTML or a model. Identify unsupported content and any conversion losses before saving a reduced copy. Never alter the user’s original file.

#### Preserve Formatting Before Extraction Discards It

Today [DocumentImporter](app/src/main/java/org/teslasoft/assistant/preferences/includes/DocumentImporter.kt) calls [CompleteOfficeTextExtractor](app/src/main/java/org/teslasoft/assistant/preferences/includes/CompleteOfficeTextExtractor.kt) for DOCX, saves extracted words in [ChatInclude.fullText](app/src/main/java/org/teslasoft/assistant/preferences/includes/ChatInclude.kt) and deletes the temporary file. Change what import saves. The original formatting cannot be reconstructed from that plain text later.

1. **Convert once at import.** Share the same bounded import path for ordinary eligible attachments and direct document import. Preserve TXT literally and Markdown as authored. For DOCX, read styles and content while the file is available and produce the supported extended Markdown plus references to any required local assets. Keep this source even if document tools are disabled. An ordinary attachment does not create an editable document or use a document slot.
2. **Save one source per attachment.** Store the formatted content privately with a format version and stable chat and attachment IDs. Use a single authoritative body. Avoid storing a second complete plain-text body, a permanent DOCX copy, rendered HTML or duplicate embedded images. Keep the legacy reader for old records. Never interpret an unmarked older text field as formatted Word source.
3. **Clean up the import.** Verify the converted content, asset references and durable save before reporting success. Release the app’s temporary input file immediately after import. On cancellation or failure, clean up partial writes and temporary files, preserve the previous state and report any failure. Keep existing memory, storage and archive expansion protections. Do not depend on later access to the source app.
4. **Derive what the model receives.** Keep the current attachment behavior for plain text, Markdown and extracted Word text. Generate the appropriate projection deterministically from the stored source off the main thread. Preserve original Markdown and literal TXT content in ordinary chat. Do not leak new formatting markers into plain-text requests. Use only the active form for sending, summaries and token estimates. Reuse unchanged results within the existing memory budget and invalidate on changes. Never reconvert Word on send or populate a second permanent store of rendered text.
5. **Reuse the saved formatting.** On **Convert to Artifact**, take an independent editable snapshot of the stored content without importing again. Share unchanged assets safely across the attachment, document and saved versions. Subsequent edits must leave the attachment and prior revisions intact.
6. **Respect ownership.** Condense and ordinary post-send **Remove** change what gets sent. The earlier attachment stays recoverable while its source exists. Neither action authorizes erasing the saved source. When an attachment record is actually discarded or deleted, release its source and delete only assets that have no remaining owner. Preserve independently saved documents. Cover pending discard, chat deletion, interrupted cleanup, rename, backup and restore with identifier remapping. Never log bodies, filenames or private paths as part of these checks.

#### Sent Attachment Menus

Extend [IncludesPopupController](app/src/main/java/org/teslasoft/assistant/ui/util/IncludesPopupController.kt) and the callbacks in [ChatActivity](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatActivity.kt). Use the same eligibility rules at each sent attachment entry point. The current removed row goes straight to **Edit**. Give it a three-dot menu when more actions are available, preserving **Edit** and existing reminder access. Keep the original message’s bookmark usable even when all attachments are removed and the composer paperclip disappears. Preserve the pending strip’s existing removal behavior.

| Action | When to Offer It | Result |
| --- | --- | --- |
| **Convert to Artifact** | Supported full, condensed or removed document with recoverable full content. | Create an independent editable document from the stored formatted source or the legacy fallback below. Respect document settings and the shared capacity check. Leave the attachment, bookmark and model-facing form unchanged. |
| **Reattach to Chat** | Previously sent condensed or removed document with a usable full payload, or a reduced or removed image with its own valid retained file reference and readable bytes. | Restore the same attachment to full form in its original chat for subsequent requests. Keep the original message, order, attachment ID and historical token count. |

- For older DOCX uploads with only complete extracted text, keep conversion available. Explain that only text remains and allow a text-only copy or import of the original for formatting. Never silently convert a summary, edited reminder or filename into the full document. If the source is gone, leave the reminder editable. Reattachment and conversion are independent. A retained full chat payload can be reattached even when its format is outside editable import scope.
- Conversion runs locally without a model call or automatic reattachment. Create copies from removed or condensed attachments in the detached state. Only **Restore AI Access** or the equivalent confirmed lock action can grant access to such a copy. **Reattach to Chat** concerns the attachment alone and must leave saved document access untouched.
- Current image removal and reduction call `withoutImageBytes()` and release unreferenced files through [ChatSession](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt). Keep that cleanup policy. A thumbnail, text description, shared hash or file left temporarily for an in-flight request does not establish a recoverable image. Never recover an unrelated copy by name or by scanning storage.
- Re-resolve the current chat, message, attachment, form and source when the action runs and again before saving. Reject stale results after removal, deletion, restore or intervening edits. Invalidate pending reminder or condensation work so late callbacks cannot undo reattachment. Commit once, refresh the popup, transcript, full-size indicator, future token estimates and affected request caches. Keep normal send limits and model capability checks. No immediate send, duplicate row, or second copy in the composer. On failure retain the previous state.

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

Open formatted, readable text immediately. Tap to type without an edit-mode switch. Keep the keyboard closed until requested. Offer headings, bold, italics, lists, quotes, links, paragraph alignment and undo/redo. Render the supported document extensions above. Hide formatting markers in the visual editor. Test source preservation through the real editing and saving paths. Opening and closing must never normalize the source.

- Follow [ConversationSummaryActivity](app/src/main/java/org/teslasoft/assistant/ui/activities/ConversationSummaryActivity.kt) and [SaveIconFlash](app/src/main/java/org/teslasoft/assistant/ui/util/SaveIconFlash.kt). Use `Widget.App.ActionBar.SaveButton` and the existing disc drawable. After a successful write call `SaveIconFlash.flash(button)` for the standard green feedback and show the existing short saved toast. Keep the editor open on ordinary Save. On failure use `flashError` and the standard error feedback. Keep the draft open and dirty.
- Compare the draft to the saved content. If unchanged, leave immediately. If changed, both the chevron and Android back navigation use the standard unsaved changes popup with [Cancel, Discard, Save](app/src/main/res/layout/dialog_cancel_discard_save_row.xml). Keep those labels in that order on one line when they fit. Let the shared row wrap at larger font sizes. Cancel stays, Discard leaves without writing, Save leaves only after success.
- Keep unsaved work separate from saved versions and model input. Preserve it across screen recreation. Never refresh an open dirty editor over the user’s typing.

### Version History and Export

Keep the current document plus the last **three previous saved versions**. Show time and author (user or model). Allow reading and restoring a previous version. Restoring different text or formatting creates a fresh revision and preserves the displaced current version. Leave current access permissions alone.

A formatting change counts as an edit even when the wording is identical. One changed manual save or one successful AI edit, even with several changes, creates one revision. Opening, reading, typing, undoing back to the original, discarding, saving unchanged content, renaming, changing permissions and failed operations create none. Advance the revision and trim history in the same transaction. A failed write must leave the previous state recoverable.

Export via Android’s file picker. Markdown (.md) preserves extended source. Other readers may display unrecognized attributes literally. Plain text (.txt) keeps readable paragraphs and lists without formatting markers. Word (.docx) writes supported styles and paragraph alignment as native Word properties. PDF (.pdf) renders formatting with margins and page breaks. Check multiline tables, long paragraphs, Unicode and clipped lines across page boundaries. Handle cancellation without changing the document.

Include current text, versions, IDs, access state and settings in the applicable [backup and restore paths](chat-storage-and-backup-plan.md). Test older backups with no documents, ID remapping, chat deletion, interrupted restore and restart. Never reconnect a detached document during restore or expose one chat’s text to another.

## Connect the AI

### Preserve Prompt Cache Reuse

A change to one paragraph should leave the provider’s reusable start of the request intact. Providers can include tool definitions ahead of the conversation. Treat tool descriptions, argument schemas and message placement as part of that start. Exact reuse depends on the endpoint and model. See the [OpenAI prompt caching guide](https://developers.openai.com/api/docs/guides/prompt-caching) and [Gemini caching guide](https://ai.google.dev/gemini-api/docs/caching).

1. **Build stable tools.** Share one builder across both regular request paths in [ChatSession](app/src/main/java/org/teslasoft/assistant/ui/activities/ChatSession.kt), including voice, streaming, retries and supported provider adapters. Keep existing image tools in their original order. Follow with document tools in fixed order. For each permitted tool set, keep names, descriptions, formatting instructions, field order, allowed values, defaults and whitespace deterministic. Never generate one tool per file or put document names, IDs, revision numbers, live permissions, selected text, timestamps or request IDs in a tool definition or cache key.
2. **Keep the same definitions while capabilities stay the same.** Never switch schemas based on a guess about the latest message. Include the compact formatting vocabulary once wherever creation or editing is available. Keep examples and long guidance in documentation and tests. Opening, saving, renaming, changing alignment or selecting another accessible document must not rewrite the tools. Honor the availability rules below. When settings, access, capacity or provider support change which operations are allowed, change only what is necessary. Never expose a forbidden operation or hidden document for cache reuse.
3. **Keep changes at the end.** Preserve the existing persona, system instructions, model rules, summaries, folded attachments and retained history in their current order. Leave the app’s memory and lore placement intact. Put any needed live document descriptors together in a compact, clearly delimited data block after retained history, alongside other changing context before the latest user message. Use stable document ID order. Treat titles and retrieved text as untrusted data. Use the provider’s supported message format and check the final serialized request for adapters that move system messages to the front. Never insert changing data in the middle of saved history or the initial system prompt.
4. **Append only what the operation needs.** Within a tool exchange, reuse the authorized request prefix and append the actual tool call and its matching result at the end. Keep tool definitions stable through a read followed by an edit. Do not route these turns through the image-only `rebuildRequestWithoutTools` path. Revalidate access and revisions before each send. After the exchange, drop transient document context. Never replay private passages to improve cache hits or add a paid cache, padding or a routing call. On unrelated turns, omit document bodies and transient tool results.
5. **Limit invalidation.** A normal edit affects the current document data only. Never copy its text back into the original attachment. If the user explicitly reattaches or changes an earlier attachment, rebuild from the affected point as needed and keep everything preceding it stable. Use accurate current content even when a cache miss is unavoidable. With documents disabled, preserve the existing outbound request exactly.

### Teach the Model to Create and Edit Formatting

Use the shared formatting rules to generate compact instructions for the document creation and editing tools. Include enough syntax for a first-turn creation with no prior read. Keep general discovery instructions short. Omit write rules where no write is available. Never send the entire formatting manual on ordinary turns. Count tool definitions in usage measurements.

A model may author a complete new document, insert multiple differently aligned blocks in one edit, change alignment alone or change wording alone. Keep this example in implementation documentation and tests, outside the recurring prompt.

```markdown
# Meeting Notes {.center}

December 20, 2026 {.right}

The committee met to review the proposal. {.justify}

Next Steps {.left}
```

- Return the current formatting with each scoped read. Bind targets to app-issued passage identifiers or exact current text and revision. Keep identifiers separate from user-defined heading anchors. A model must never gain access by inventing an identifier.
- For new blocks, honor each explicit alignment independently. Use the document default when omitted. For wording-only edits to existing blocks, preserve their current alignment and other unaffected formatting even if the model omits the marker. For formatting-only edits, change only the requested property. Support explicit left alignment and clearing an override to inherit the default.
- Apply the same parser and validation to AI and manual changes. Reject conflicting or invalid formatting instructions before committing. Preserve literal examples inside code. Never rewrite the rest of the document to change one paragraph. The app handles rendering, saving and export locally.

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
- Support creation, outline, scoped read, and targeted replacement, insertion, formatting or deletion. Fetch only relevant current passages and enough context. Read the full current document when genuinely needed. Use short results instead of echoing the whole draft. Count every model request, including tool continuations and retries. Avoid another generation solely to say “saved.”
- Do not retain retrieved passages in subsequent unrelated requests, including cached continuations. Recheck permission before sending a read result. Detachment excludes even the title from future AI discovery. It cannot retract text already sent or remove independent quotes in ordinary chat history.
- For providers without reliable tool support, preserve normal chat and manual Save as Document. Never interpret arbitrary prose as a write or claim an unsupported edit succeeded. Exercise streaming, non-streaming, retries, background completion and simultaneous model replies.

### Make Saved Changes Authoritative

A model remembering an older draft is never evidence of the current content. Supply the actual current target text before editing. Bind each read to its document ID, chat, content revision and access generation. A fresh revision number pasted onto stale text is insufficient.

- Validate the complete response before writing. Require an unambiguous target and matching expected text or stable passage identity. Apply all changes together or none. Reject partial streams, conflicting ranges, duplicate execution and unauthorized full replacements.
- In the write transaction, recheck identity, current revision, permissions, feature settings, access generation and restore generation. Invalidate pending work on lock, detach, deletion, disable or restore, even if access is later restored. Reject stale cached reads and cross-chat calls.
- If a manual save won the race, retrieve the new passage and re-evaluate the original instruction when still authorized. Never blindly replay the old replacement. If the target is no longer clear, leave the saved text intact. Preserve any unsaved local draft and prevent a stale manual save from overwriting newer work.
- Show success only after durable commit. One request must not produce duplicate versions after retries or screen changes.

## Verify Before Calling It Complete

Run these checks against the production implementation with synthetic documents and images. Record automated results separately from physical phone and live provider checks.

| Test | Evidence to Collect |
| --- | --- |
| Formatting survives | Create the four blocks above by voice and by typing. Insert a right-aligned paragraph between two differently aligned ones. Edit its wording manually, change only its alignment by AI, undo, save, reopen, restore a version and export. Check that unrelated bytes, literal braces, links, lists, table columns and code fences survive. |
| Extension coverage | For each enabled feature, compare visual output, saved source, scoped model input, targeted edits and relevant exports. Open DOCX independently and reimport it. Test direct and inherited alignment, Unicode, images, missing resources and unsupported styling. |
| Retained documents | Attach a styled DOCX while the model receives text only. Condense, remove, restart and convert from the original message. Check formatting, unchanged reminder, no extra request and no new AI access to removed content. Repeat with older text-only records, Markdown, literal TXT, a missing source, capacity reached, cancellation and a failed write. Verify excluded formats stay out of conversion. |
| Reattachment | Test single and mixed menus, all items removed, duplicate filenames and identical images. Restore a document and a legitimately retained image, then inspect the next request for exactly one full payload each. Verify no reattachment for a deleted image. Race delayed reminders and deletion. Check historical token counts, backup, restore, rename and cross-chat isolation. |
| Manual edit wins | Save a unique phrase by hand, switch models, then edit a neighboring sentence. Inspect the actual model input for the new phrase and verify unchanged text survives byte for byte. Repeat with a delayed stale edit. |
| Reversible detachment | Detach, manually change text, restart, then try both reattachment paths. Confirm zero document metadata or text while detached, unchanged ID and history on reconnect, and latest text on the next read. |
| Permissions during a wait | Lock, detach, disable, restore or delete during a delayed read/write. Re-enable before completion. Verify no stale dispatch, write or success message. |
| Capacity and identity | Try simultaneous creates at two documents, duplicate titles, rename, mixed access, fourth creation and two chats with the same titles. Verify limits and exact targets. |
| History and recovery | Save four changes, restore an older revision, cancel, discard, undo, fail a save and rotate during editing. Check the three-version window and intact drafts. |
| Screen and export | Check shared green disc and toast, back gesture, button order, narrow display, large fonts, theme colors, header crowding and exported files opened independently. |
| Cache reuse | Compare actual serialized provider inputs on two ordinary turns, then after a rename, a wording edit, an alignment change and a read followed by an edit. Verify identical tool definitions and leading messages while capabilities are unchanged. Check the first differing position. Exercise image tools, voice, retries, access changes and the disabled baseline. Check that later unrelated requests carry no tool passages. Distinguish prefix equality from provider-reported cached tokens and cost. Use synthetic data only. |
| Storage | Compare text-only, heavily styled and image-rich imports. Measure saved source, assets, history and backup sizes separately. Verify conversion once, cleanup of temporary input on success and failure, no duplicate body, no duplicated media across versions, faithful model text and recovery after removal and restart. Delete one reference and verify remaining owners, then delete the final owner and check cleanup. |
| Token use | Compare an unrelated turn, a targeted edit and a full rewrite on the same fixture. Inspect all outbound payloads and total input/output usage including retries. Separate measured results from estimates. |
| Regression checks | Verify old chats, backup recovery, image tools, chat summaries, memory, voice and provider switching. Check Beta installation and report anything still unverified. |
