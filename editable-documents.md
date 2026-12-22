# Editable Documents in Chat

**Implementation Checkpoint · December 21, 2026 · Beta Build Verified on GitHub**

The implementation branch `feature/local-editable-documents` starts at `a9701fd9` on main. The assigned [planning branch](https://github.com/SoulPhosphor/speak-gpt/blob/docs/document-tool-cache-reuse/editable-documents.md) remains read-only. The sections below describe the target, including work still open.

**Beta Corrections Awaiting Verification**

- A document can belong to a pending chat before the first message. Sending promotes its owner with the chat. Switching away prompts Save or Discard. Save uses the first imported title or Empty Document Chat. Discard removes only that pending chat’s documents.
- Keep the full assistant message through reads, continuations and writes. Show action errors separately. Validate all AI writes together and commit them atomically. Check both success and interrupted calls, including when the screen closes.
- Keystrokes record changed ranges. Android draws the text and maintains heading spans. A pause only separates undo groups when another edit arrives. Save and formatting commands resolve pending ranges against Markdown.
- Test typing with pauses, heading selection before and after typing, and reopening saved text with the minified beta.

**Implemented on this branch**

- Encrypted chat-owned documents, three previous versions, save from a response, settings, access controls, chat navigation, Android View editor and Lucide toolbar.
- Direct TXT, Markdown and DOCX import and export, Flexmark source mapping, targeted edits, lists, links, basic tables, inherited Word styles, explicit paragraph alignment, draft undo and redo.
- Attachment removal and text reattachment, portable chat recovery with separate owner identities, regular chat document tools and transient scoped reads. Image approval uses a separate copy of the original conversation without document results.

**Background Editing · December 21, 2026**

- Regular document reads, continuations and writes belong to the running reply. The original chat and a reopened chat share the operation. Stop and deletion still cancel the work. Process death does not trigger a replay.
- Reading an AI-editable passage temporarily makes that document read-only for the user until the exchange finishes. The editor shows a notice, allows reading and access changes, and reloads a clean draft on completion. A pre-existing unsaved draft vetoes the AI write. Since the model can decide whether to edit after reading, a discussion can also briefly pause editing.
- The owner deferred AI document tools for all Experimental Mode configurations, including Parallel Responses. Leave those tools unavailable. Manual access to saved documents remains independent.

**Verification**

[PR #357](https://github.com/SoulPhosphor/speak-gpt/pull/357) passed [Android Checks](https://github.com/SoulPhosphor/speak-gpt/actions/runs/50831433889) at `4d51ff6`. GitHub built and verified the side-by-side Beta, ran unit tests, and passed the Android 16 hands-free notification check and recovery fault matrix. Codex reported no further findings after fixes for escaped punctuation, split Word runs, divergent backup documents, rotation during save, table line breaks and styling before the first keystroke. Backup merge now requires a choice when saved documents differ. Manual phone and live-provider checks remain open.

Independent python-docx reads checked basic formatting, Unicode, numbering, indentation, superscript, underlining, captions, merged cells and alignment. Serialized request comparison covers the local request model.

The background editing change passed 30 focused document and request tests (including three new coordination tests), 17 existing reply tests, and resource compilation. A separate local harness exercised the reply exchange with synthetic provider responses and desktop SQLite. Streaming and non-streaming handoffs each produced one save. Stop, detach followed by reattachment, an open dirty draft, a stale revision, a partial response and switching to Experimental Mode prevented the write. This harness used stand-ins for Android and network services. Test the real screen and foreground service before release.

**Next Unfinished Work**

1. Verify editable-document recovery with real encrypted storage and interrupted restore on a device. The general recovery suite does not establish every document-specific scenario below.
2. Finish Document Format and Editing and Document Extensions. Check mixed paragraph justification, cross-format selections, empty paragraphs, tables, checklists and long-document performance on device. Add supported embedded images with revision and backup ownership, navigable heading targets and references. Word import currently warns about reduced content for pictures. The remaining extension list below is not a list of shipped features.
3. Exercise real chat delivery and the verification matrix below. Verify background completion, the read-only banner, reopening and rotation on Android. Check re-evaluation after a concurrent manual save. Keep Experimental Mode excluded. Verify attachment cleanup across restarts, voice, retries, per-provider serialization and revocation races before release. Keep DOC, ODT, RTF and Gander deferred.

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

### Import Editable Documents

In the chat plus menu, use **Create Document** (Lucide `file-pen-line`) for a blank draft and **Import Document** (`file-up`) for Android’s file picker. Import the selected file directly into the editor, without attaching it to an ordinary message, making a model request or creating a second attachment record. Defer **Convert to Artifact** from chat history. Keep the existing ordinary attachment action separate. Use text-only actions inside existing attachment menus.

| Source | Editable Copy |
| --- | --- |
| Plain text (`.txt`) | Preserve literal text, blank lines, spacing and Unicode. Escape Markdown where necessary so a line beginning with a number sign or asterisks remains literal. |
| Markdown (`.md`, including the existing `.markdown` alias) | Preserve the source, including supported attributes and unknown constructs. |
| Word (`.docx`) | Read paragraphs, character formatting, styles, headings, lists, links, tables and supported images from the file. Resolve direct alignment and inherited paragraph styles. Map supported structure directly to extended Markdown locally. |

The first production release supports editable import and export for TXT, Markdown and DOCX only. Keep PDF, legacy Word `.doc`, OpenDocument `.odt` and Rich Text `.rtf` outside this implementation. Existing ordinary chat attachment behavior is separate and remains unchanged.

#### Deferred Gander Formats

After the DOCX editor is working and verified, evaluate [Gander](https://github.com/mokshablr/gander) for `.doc`, `.odt` and possibly `.rtf`. Do not add those formats while building the first release.

- Gander is an Android viewer whose own readers separate file parsing from drawing. Its readers produce plain formatting objects for characters and paragraphs, including paragraph alignment. Adapt those readers to SpeakGPT's structured document model rather than embedding Gander's viewer as the editor.
- Gander is MIT licensed. Preserve its copyright and license notice if code is reused. Its license does not require SpeakGPT to use GPL.
- Treat Gander as a future importer, not as the saved document format, AI-facing format, editor or exporter. Flexmark remains responsible for SpeakGPT's extended Markdown. The AI continues to receive clean document content and the compact formatting vocabulary, never Gander internals or rendered HTML.
- Verify real Android fixtures, bounded memory, malformed and protected inputs, fidelity, security limits and round trips before enabling each additional format. Add a format only when its importer feeds the same editor, revision history, AI tools and exporters without weakening DOCX behavior.

**Separate licensing concern.** The repository's current `LICENSE.md` is Apache License 2.0. That license permits others to redistribute copies commercially. Changing distribution rights for the owner's original work requires a deliberate, separately reviewed licensing decision, including checking upstream and contributor rights. Do not relabel the existing Apache-licensed code or imply that adding a dependency changes its license.

#### Extend the Existing Word Reader

Start with [CompleteOfficeTextExtractor.extractDocx](app/src/main/java/org/teslasoft/assistant/preferences/includes/CompleteOfficeTextExtractor.kt). The existing reader already opens the Word archive, checks expansion limits and streams the main document through an XML parser. Its `WordHandler` extracts text, tabs and breaks, trims some whitespace and collapses repeated blank lines. By the time it returns a string, the styles and some spacing are gone.

1. Share the bounded archive and parsing routines. Keep the existing text handler for ordinary chat. For **Import Document**, route the original file through a formatting-aware handler before flattening. Avoid a second pass through the text extractor. Preserve cancellation, memory budgets, expansion accounting across all parts and existing error handling.
2. Read relevant styles, numbering and internal relationships when present. Resolve defaults and inherited styles with cycle protection, then apply direct paragraph and character overrides. Preserve explicit left alignment, bold or italic switched off, significant spaces, tabs, manual breaks and empty paragraphs. Map headings, lists, links, tables and supported embedded media while structure is available. Never fetch external resources automatically.
3. Write the supported extended Markdown and asset references locally. Escape literal syntax. Report unsupported content and material losses before saving a reduced copy. Never modify the original. Avoid an HTML intermediate or model request.
4. Test the same styled Word file through both production paths. Verify unchanged ordinary chat output and editable formatting separately, including a paragraph that inherits centering and one that overrides it. Cover missing optional parts, malformed files and resource limits. Add a new Word reading dependency only for a demonstrated gap in this approach.
5. Treat DOCX export separately. The current extractor reads files. Export needs a writer that maps supported formatting back to native Word properties. Verify output in an independent editor as well as by reimporting.

Save one extended Markdown body for the imported document and reference only its required assets. Reuse unchanged assets across versions. Clean up temporary files on success, cancellation or failure. Avoid a permanent DOCX copy, a second full plain-text version or rendered HTML. Generate exports on demand.

### Ordinary Chat Attachments

Keep the ordinary [DocumentImporter](app/src/main/java/org/teslasoft/assistant/preferences/includes/DocumentImporter.kt) path separate from editable imports. Store model-facing text for ordinary text-based attachments, including plain extracted DOCX. Preserve user-authored Markdown. Do not add editor markup, retain a formatted duplicate, parse Word again on send or reserve a document slot. To edit a file later, use **Import Document** with the original.

- **Condense** sends only the summary and retains the existing full text for **Reattach to Chat**. Offer that text-only menu action on condensed document rows with a usable full payload. Restore the same record for future turns without an immediate send. Preserve historical token counts, refresh future estimates and invalidate stale projections. Preserve existing image cleanup. Only offer reattachment for a reduced image if it still owns readable image bytes. Never retain extra images for this feature.
- **Remove** ends document attachment storage, from either full or condensed form. Use the existing action. Atomically replace the content with the existing short bookmark and minimal history metadata. Clear full text, condensed text, source references and cached representations. Release attachment-owned temporary files and unreferenced assets. Preserve the user’s original and independent editable documents. Never offer reattachment from leftovers, including on legacy removed rows.
- Keep removed content out of future requests and new backups. Invalidate stale work and prevent delayed callbacks from restoring content. Recheck chat, message, attachment identity and state before committing. Handle failures and restart cleanup. Keep **Edit** available for the reminder. Removing a chat attachment is distinct from **Remove AI Access** on a saved editable document.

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

Open formatted, readable text immediately. Tap to place the cursor, select text or type without an edit-mode switch. Keep the keyboard closed until requested. Hide formatting markers in the visual editor. Render the supported document extensions above. Test source preservation through the real editing and saving paths. Opening and closing must never normalize the source.

Provide one continuous formatting bar with two rows of seven icons that remains available while the user edits. Place it directly above the editor keyboard when the keyboard is open and at the bottom of the editor when the keyboard is closed, without covering document text. Use the existing themed icon-button components and accessible labels. The first release includes paragraph style, bold, italics, strikethrough, bulleted list, numbered list, quote, link, left/center/right/justify alignment, undo and redo. Add underline and text highlighting only when their saved syntax, DOCX import and DOCX export work end to end.

- Reflect the current cursor or selection in the toolbar. Highlight an active inline or paragraph button. Show a neutral mixed state when a selection contains different values. Disabled actions remain visibly disabled. Updating the toolbar must not move the cursor, clear the selection, close the keyboard or create a revision.
- Inline controls apply to the selected characters. With no selection, bold, italic and strikethrough stay visibly pressed and apply to new text across paragraphs until switched off. Applying a style to selected text does not turn on that typing mode. Block controls apply to the current paragraph when there is only a cursor and to every covered paragraph when text is selected. Alignment never applies to only the last word.
- Paragraph style is a labeled dropdown for normal text and supported heading levels. Link opens a small editor for the selected text or current link. Undo and redo cover typing and formatting in one ordered history and return the toolbar to the restored state.
- Keep the toolbar usable at large font sizes and in portrait orientation. Fit both rows to the available width without horizontal scrolling or individual button backgrounds. Preserve selection handles and ensure the toolbar stays attached to the keyboard as its height changes.

#### Editing Engine Choice

Do not add a third-party rich-text editor or toolbar dependency for the first release. Build the document editor with the app's existing Android View stack: an `AppCompatEditText`-based editing surface, Android `Spannable` formatting for the visual projection and a small app-owned toolbar made from existing themed controls. Flexmark parses and maps the canonical extended Markdown; toolbar and typing operations update only the affected source ranges. The visual spans are never the saved source of truth.

- Keep Markwon for chat rendering. Do not use `MarkwonEditor` for documents because it highlights raw Markdown punctuation instead of providing the required marker-free visual editor, and it does not correctly edit tables.
- Do not add a WebView or HTML-first editor such as RichEditor or Android-RTEditor. Their primary interchange format is HTML, which would add a lossy HTML-to-Markdown round trip and make exact preservation of unknown Markdown and alignment attributes unreliable.
- Do not add Compose solely for an editor dependency in this release. Compose Rich Editor supports paragraph alignment and common formatting, but SpeakGPT currently uses the Android View stack, its Markdown serializer does not preserve SpeakGPT's custom Flexmark attributes or untouched source byte for byte, and compatible library versions are tied to the project's Kotlin and Compose versions.
- Software Mansion Enriched Markdown's standalone Android package is currently a native renderer, not its rich-text input component. Do not import React Native to obtain the editor.
- Keep the toolbar separate from document semantics. Every button invokes the same app-owned edit command used by AI edits, validation, undo/redo and exporters. This prevents manual edits and model edits from producing different document formats.
- Reconsider a third-party editor only if the native implementation exposes a demonstrated blocker. Any replacement must support the existing Kotlin/Android build, native selection and accessibility, all four paragraph alignments, mixed-selection state, source-range operations, unknown-source preservation and no HTML conversion.

- Follow [ConversationSummaryActivity](app/src/main/java/org/teslasoft/assistant/ui/activities/ConversationSummaryActivity.kt) and [SaveIconFlash](app/src/main/java/org/teslasoft/assistant/ui/util/SaveIconFlash.kt). Use `Widget.App.ActionBar.SaveButton` and the existing disc drawable. After a successful write call `SaveIconFlash.flash(button)` for the standard green feedback and show the existing short saved toast. Keep the editor open on ordinary Save. On failure use `flashError` and the standard error feedback. Keep the draft open and dirty.
- Compare the draft to the saved content. If unchanged, leave immediately. If changed, both the chevron and Android back navigation use the standard unsaved changes popup with [Cancel, Discard, Save](app/src/main/res/layout/dialog_cancel_discard_save_row.xml). Keep those labels in that order on one line when they fit. Let the shared row wrap at larger font sizes. Cancel stays, Discard leaves without writing, Save leaves only after success.
- Keep unsaved work separate from saved versions and model input. Preserve it across screen recreation. Never refresh an open dirty editor over the user’s typing.

### Version History and Export

Keep the current document plus the last **three previous saved versions**. Show time and author (user or model). Allow reading and restoring a previous version. Restoring different text or formatting creates a fresh revision and preserves the displaced current version. Leave current access permissions alone.

A formatting change counts as an edit even when the wording is identical. One changed manual save or one successful AI edit, even with several changes, creates one revision. Opening, reading, typing, undoing back to the original, discarding, saving unchanged content, renaming, changing permissions and failed operations create none. Advance the revision and trim history in the same transaction. A failed write must leave the previous state recoverable.

Export via Android’s file picker. Markdown (.md) preserves extended source. Other readers may display unrecognized attributes literally. Plain text (.txt) keeps readable paragraphs and lists without formatting markers. Word (.docx) writes supported styles and paragraph alignment as native Word properties. Check multiline tables, long paragraphs, Unicode and clipped lines in all offered exports. Handle cancellation without changing the document.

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
- For providers without reliable tool support, preserve normal chat and manual Save as Document. Never interpret arbitrary prose as a write or claim an unsupported edit succeeded. Exercise streaming, non-streaming, retries and background completion. Verify simultaneous model replies omit document tools.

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
| Separate import paths | Attach DOC and DOCX separately, inspect text delivery and storage, then directly import each original and inspect formatting. Test MIME and extension mismatches, protected and corrupted files, Google-native export, cancellation, capacity, TXT, Markdown and excluded formats. Confirm the actual Android picker and displayed errors. |
| Attachment lifecycle | Condense, restart and reattach. Verify exactly one full payload on the next turn. Remove from full and condensed states, restart and verify no recoverable attachment content in storage, pending jobs, later requests or new backups. Check missing images, duplicate filenames, stale callbacks and retained bookmark editing. |
| Manual edit wins | Save a unique phrase by hand, switch models, then edit a neighboring sentence. Inspect the actual model input for the new phrase and verify unchanged text survives byte for byte. Repeat with a delayed stale edit. |
| Reversible detachment | Detach, manually change text, restart, then try both reattachment paths. Confirm zero document metadata or text while detached, unchanged ID and history on reconnect, and latest text on the next read. |
| Permissions during a wait | Lock, detach, disable, restore or delete during a delayed read/write. Re-enable before completion. Verify no stale dispatch, write or success message. |
| Capacity and identity | Try simultaneous creates at two documents, duplicate titles, rename, mixed access, fourth creation and two chats with the same titles. Verify limits and exact targets. |
| History and recovery | Save four changes, restore an older revision, cancel, discard, undo, fail a save and rotate during editing. Check the three-version window and intact drafts. |
| Screen and export | Check shared green disc and toast, back gesture, button order, narrow display, large fonts, theme colors, header crowding and exported files opened independently. |
| Cache reuse | Compare actual serialized provider inputs on two ordinary turns, then after a rename, a wording edit, an alignment change and a read followed by an edit. Verify identical tool definitions and leading messages while capabilities are unchanged. Check the first differing position. Exercise image tools, voice, retries, access changes and the disabled baseline. Check that later unrelated requests carry no tool passages. Distinguish prefix equality from provider-reported cached tokens and cost. Use synthetic data only. |
| Storage | Compare text-only, heavily styled and image-rich imports. Measure saved source, assets, history and backup sizes separately. Verify conversion once, cleanup of temporary input on success and failure, no duplicate body, no duplicated media across versions, faithful model text and cleanup after removal and restart. Delete one reference and verify remaining owners, then delete the final owner and check cleanup. |
| Token use | Compare an unrelated turn, a targeted edit and a full rewrite on the same fixture. Inspect all outbound payloads and total input/output usage including retries. Separate measured results from estimates. |
| Regression checks | Verify old chats, backup recovery, image tools, chat summaries, memory, voice and provider switching. Check Beta installation and report anything still unverified. |
