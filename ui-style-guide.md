# UI Style Guide

This is the single appearance reference for the app: shared visual definitions, their use, screen coverage, and verification status.

Appearance values belong in `app/src/main/res/values/themes.xml`, `dimens.xml`, and `colors.xml`, with shared drawable/state resources where needed. Layouts retain structure and content; screen code retains behavior. Git history preserves earlier rollout notes.

## Appearance Preservation Contract

- Move the current values unchanged. Never round, normalize, resize, reposition, reorder, add, or remove UI as part of style extraction.
- Distinct existing values remain distinct named values. Share a value only when both its current value and the kind of element agree. A visual similarity is not evidence of equivalence.
- Preserve the chat message input area and its controls, keyboard behavior, speech/transcription code, and all AMOLED code and resources. Do not restore wallpaper colors.
- A central style owns the complete appearance of its component family. Document genuine existing variants and their consumers; do not hide remaining local overrides behind a claim of full adoption.
- Future themes must implement the same complete set of appearance roles. The intended minimum is eight complete themes; their design and implementation are separate work. Shared surfaces and outlines must remain suitable for future textures and glowing edges without screen-local patches. No glow, texture, or new theme is introduced by this extraction.
- New elements must use the documented component family, theme roles, and named dimensions. An existing difference in values requires a preservation variant, not an invented compromise.
- Conversion is complete only after the appearance build check passes, values are verified unchanged, and before/after emulator screenshots of each converted screen match. A source audit or successful build alone does not establish a visual match.

## Current Appearance Base

One static dark base applies everywhere, independently of the phone's
light/dark setting and wallpaper colors. Existing AMOLED code and resources
are kept unchanged and inactive only for possible later reuse; they are not a
wanted feature and must not be updated. Saved legacy settings must not
override the base. New palettes
will define complete appearances, including restrained and decorative
options. Do not revive the old light/dark/mono choices. A new color-management
screen and possible user theme editor are separate future work.

## Terms

### Shared style

A shared style is the CSS-like layer. It controls repeated visual properties such as color, typography, shape, size, spacing, and component geometry.

Examples: `AppButton.Primary`, `Widget.App.Field.Label`, and `Widget.App.ActionBar.Title`.

### Shared layout or scaffold

A shared layout or scaffold is a reusable XML template that supplies an arrangement of views for more than one screen.

Changing it may change every screen that uses the template. Before editing one, identify all current users and explain the visible effect on each.

### Shared behavior

Shared behavior is reusable Kotlin or another shared code path used by more than one screen. It is not the same as a shared visual style or shared layout.

### Do not say only "the screen is shared"

State exactly what is shared:

- a visual style;
- an XML layout or scaffold;
- behavior;
- data;
- or some combination.

A screen may use shared styles while retaining its own layout. It may also use a shared layout while adding local controls or behavior.

## Label capitalization (owner ruling, July 29 2026)

Labels are written in Title Caps. This applies to every label-like string:
button and action labels, row and tile titles, dialog and screen titles,
section headings, toggle names, log entry titles and field labels, and
status/outcome values, plus accessibility and control-naming strings such as
`contentDescription` values, tooltip text, and similar labels when they name a
control or action.

Examples: Edit Prompt, Change Settings, Image Request Completed, Provider
Request ID, Maximum Logs Saved.

Short connecting words (a, an, and, the, of, to, for, or) stay lowercase
inside a title unless they are the first word. Literal command names such as
`/imagine` keep their exact form.

Sentence case is for explanatory prose: subtitles, hints, messages, body
text, and spoken announcements — anything that explains rather than names.

Inside a sentence, the name of a screen, setting, or control is written in
lowercase like ordinary words, even though its own title or label is in Title
Caps (owner ruling, Nov 18 2026). Example: "…inside of the create outline
screen."

When writing or proposing any new label, apply this rule. Do not carry
sentence case from drafts, examples, or upstream strings into a label.

## Core rule

Reuse shared visual rules for repeated components. Do not force screens to have identical structure when the approved product needs differ.

Before creating or changing UI:

1. inspect the target screen;
2. check this guide and `themes.xml` for an existing style family;
3. check the screen coverage section of this guide before treating another screen as a reference;
4. use the existing family when it matches;
5. ask the owner before inventing a new shared pattern or changing an existing one.

Do not hardcode repeated colors, sizes, typography, shapes, spacing, or geometry in Kotlin or XML when a shared resource should control them.

If an existing shared style cannot represent the approved design, stop before copying attributes. Explain the missing shared variant and obtain approval for the shared solution.

### Reuse supports the product

A shared layout is not a reason to reject a needed control or force it onto every related screen.

When one screen needs an element that the others do not:

- keep it local while using shared visual styles when it is genuinely unique;
- add an optional slot or approved variant when the pattern is reusable but not universal;
- extend the shared layout only when every user should receive the change;
- split the screen into its own layout when its structure has genuinely diverged.

Do not make an entire screen or behavior shared merely because it is new. Share stable repeated patterns.

## Theme and palette contract

The palette contract consists of independently named visual zones; `ui-redesign-plan.md` Section 4.5 records the existing zone names. A palette is one complete appearance, without mandatory light/dark variants. A palette — whether a compiled preset overlay or a future user-saved custom theme — defines values for those zones. A future saved custom palette may apply at startup and require a restart; shared styles must keep that route open.

Shared styles resolve repeated colors through theme attributes (zone attributes or mapped Material roles), never through palette-specific `@color/` values that a palette cannot override. New custom-drawn backgrounds — including the future outline-gradient and glow treatments — must read theme attributes, and exceptional visuals (bubbles, button state lists, icon tints, dialogs) get their colors from shared drawables or one shared code path, never from color-handling code copied into individual screens.

The shared typography scale and semantic component size aliases live in
`dimens.xml`. `appFontFamily` selects the UI font. Typography-only
`TextAppearance.App.Body`, `.BodySmall`, `.BodyMedium`, `.Caption`, and
`.ListTitle` cover labels built in code without setting numeric font sizes.
Keep explicit user-selected chat signature fonts and sizes independent.

Additional independent zones are `appPageBackgroundColor`,
`appInputBackgroundColor` / `appInputTextColor`,
`appUserMessageBackgroundColor` / `appUserMessageTextColor`, and
`appAssistantMessageBackgroundColor` / `appAssistantMessageTextColor`.
The composer uses `Widget.App.Chat.ComposerInput` and `bg_input_surface`;
message bubbles use their own zones. Similar current values do not make
those zones interchangeable.

The existing text-zone attributes, which every palette must define:

- `appRowTitleColor` — shared row titles and chevrons
- `appRowSubtitleColor` — shared row subtitles
- `appTextColor` — default text (dropdown/tile values, number fields, attachment names)
- `appSubtleTextColor` — muted secondary text (field hints, section explanations, size readouts)
- `appTitleTextColor` — screen and header titles, screen intro paragraphs

Every theme that defines one of these must define all of them, including the base theme and every palette overlay — a style resolving an attribute that no theme layer carries crashes at inflation. They are the pattern the remaining zones follow when theme work resumes.

Full-screen settings activities color their window and `Widget.App.ActionBar` header by calling `ScreenChrome.apply(activity, actionBar, backButton, ...headerButtons)` (`org.teslasoft.assistant.ui.util`); trailing header icons such as Save are passed after the back button. It is the one place those colors are set, so moving them onto theme attributes later is a change to that file alone. Do not copy `SurfaceColors` window/header code into a screen. Current users: Appearance, Name Style, Chat Settings, Summarizer Prompts, and the Logs viewer; the other settings screens still carry their own copy until they are moved over.

### Icons have no background of their own (owner ruling, Oct 9 2026)

An icon or icon button shows only the icon: no filled shape, tonal circle,
or colored background behind it, unless the owner has specified one for that
control. The touch ripple is allowed. Use a borderless icon style such as
`Widget.App.QuickTile.EditButton`. Existing icons that already have a
background are not to be changed on sight; each needs the owner's decision.

A change to a shared style or shared layout may alter every screen using it. Treat that as an app-wide visual decision, not a local cleanup.

Legacy per-screen AMOLED recoloring is not part of the future theme system. Its current status is recorded in the screen coverage section of this guide.

## Buttons

### Button meaning and button size are separate

Choose the semantic role first:

- primary;
- secondary;
- destructive.

Then use the size or placement variant required by the screen:

- ordinary screen or section button;
- inline button sized to its label;
- single dialog action;
- two-button dialog action row.

Button text is always centered within the button, whatever the button's
size or position (owner ruling, Oct 9 2026). `AppButton.Primary`, which every
semantic button style inherits, sets this; never left- or right-align a
button's text. The owner generally prefers label-sized buttons to buttons that
stretch across the screen; ask before making a new button full width.

A button does not become secondary or destructive because it is shorter, narrower, beside another button, or inside a dialog. Size variants must inherit the semantic style.

Do not create a new appearance merely to obtain a different button width or length.

### Default button

`App.Button`

Use as the app-wide default `MaterialButton` appearance when no explicit semantic button style is assigned. It supplies the shared semi-square button shape.

New UI should prefer a named semantic style when the role is known.

### Primary action

`AppButton.Primary`

Use for the main affirmative or committing action on a screen, dialog, or section, such as Save, Import, Export, Continue, Create, or Confirm.

A group should normally have one clearly primary action.

### Secondary action

`AppButton.Secondary`

Use for a neutral alternative action that is not the main commitment and is not Cancel, Discard, Remove, Reset, Revert, or Delete.

Possible uses include Preview, Test, Learn More, or Choose Another Source when appropriate to the feature.

No distinct visual treatment for Secondary is approved yet (owner ruling, July 29 2026). Ignore that gap: reference `AppButton.Primary` directly (and its `Dialog`/`DialogAction`/`Inline` variants for sizing) for any secondary-role button. Do not invent a new appearance and do not block on the missing style. This is deliberately temporary — a distinct Secondary look can be designed and swapped in later without new decisions about which buttons are secondary, since the role is already correctly assigned by meaning.

### Destructive, cancel, or back-out action

`AppButton.Destructive`

Use for Cancel and other actions that back out of a pending operation, as well as Remove, Reset, Revert, Discard, or Delete.

The style does not authorize destructive behavior. The wording and consequence still determine whether confirmation is required.

No distinct visual treatment for Destructive is approved yet either (owner ruling, July 29 2026): it renders identically to `AppButton.Primary` — same fill, shape, and text appearance, inherited directly. It keeps its own style name rather than being replaced with direct `AppButton.Primary` references in layouts, so it can be redesigned app-wide later by changing one style instead of every layout that uses a destructive button. Changeable later; that is the point of the ruling.

### Single dialog action

`AppButton.Primary.Dialog`

Use for one centered filled primary action inside a custom dialog.

Required shared layout: `layout/dialog_single_action.xml`.

This style requires a `ConstraintLayout` parent because its width is percentage-based.

### Two dialog actions

`AppButton.Primary.DialogAction`

`AppButton.Destructive.DialogAction`

Two-button dialog actions should be centered as a pair by default.

Button order is fixed by role, not by feature wording (owner ruling,
September 5 2026): the affirmative / action button is always on the RIGHT, and
the Cancel or back-out action is always on the LEFT. This holds for every
two-button dialog, including a system `MaterialAlertDialog` (its negative button
is the left one, its positive button the right — so Cancel is the negative
button and the action is the positive button). Cancel/back-out actions use the
Destructive style; affirmative actions use the Primary style.

Use `layout/dialog_two_actions_cancel_first.xml` for this cancel-left,
action-right order. `layout/dialog_two_actions.xml` (action-first) predates this
ruling and has no current callers. All confirmation dialogs previously using
it now use the shared cancel-first layout, including discard changes and the
prompt editor's Rename, Copy From, Clear, and Delete confirmations.

### Three dialog actions

Pop-up buttons sit side by side, never stacked on top of each other (owner
ruling, Nov 8 2026). Three actions use one right-aligned row of
`AppButton.*.Inline` buttons built on `Widget.App.Dialog.Actions.EndRow` /
`EndRowFlow`; an action that does not fit moves to the next line, still on
the right.

- `layout/dialog_three_actions_row.xml`: cancel/back-out first
  (`AppButton.Destructive.Inline`), then the alternate commitment
  (`AppButton.Primary.Inline`), then the final commitment
  (`AppButton.Destructive.Inline`), in the caller's approved order. Users:
  the chat/image deletion choice (**Cancel**, **Delete Chat Only**,
  **Delete All**), and leaving Memory Scanner Tool API with unsaved Memory
  Scanner parameters (**Discard Changes?** / "You have unsaved parameter
  changes." with **Cancel** (stay), **Save & Exit**, **Okay** (leave without
  saving)).
- `layout/dialog_cancel_discard_save_row.xml`: Cancel (stay,
  `AppButton.Destructive.Inline`), then leave without saving
  (`AppButton.Destructive.Inline`), then save and leave
  (`AppButton.Primary.Inline`). User: Chat Bookmarks' Go to Bookmark with
  unsaved text (**Save Text Before Leaving?** with **Cancel**, **No**,
  **Yes**).
- `layout/dialog_cancel_two_choices_row.xml`: Cancel
  (`AppButton.Destructive.Inline`), then two equal, non-destructive choices
  (`AppButton.Primary.Inline`). User: Choose Memory Scanner Type from the chat
  menu's Scan for Memories (**Cancel**, **RAG Active**, **Lorebook**).
- `layout/dialog_three_choices_row.xml`: three equal, non-destructive choices
  with no Cancel, all `AppButton.Primary.Inline`. User: the on-device Whisper
  missing-model pop-up (**Download Whisper**, **Google Dictation**, **API**).

An owner-approved single action centered beneath a row
(`AppButton.Primary.Inline.Centered.BelowDialogRow`) is the only exception to
side-by-side actions.

### Inline actions

`AppButton.Primary.Inline`

`AppButton.Destructive.Inline`

Use when actions should size to their labels rather than fill the available width.

`AppButton.Primary.Inline.Centered` is the same label-sized button centered on
its line, for vertical (LinearLayout) hosts. In a ConstraintLayout, center
`AppButton.Primary.Inline` with start and end constraints instead.

`AppButton.Primary.Inline.Centered.BelowIntro` is the same centered
label-sized button placed on its own line directly beneath a screen's intro
text (`Widget.App.Screen.Intro`); it adds only the gap above it
(`screen_intro_action_gap`). First user: **Recompact Messages from Scratch** on
the Compaction Summary screen.

`AppButton.Primary.Inline.End` is the same label-sized button on the end
(right) side of its line, for vertical (LinearLayout) hosts. Current user: the
per-entry Copy under each log entry (`view_log_entry.xml`).

Two-button dialogs use a centered shared layout by default. The existing
right-aligned Cancel-then-Save row uses `layout/dialog_two_actions_end.xml`
only where that arrangement is explicitly approved by the feature spec; it is
not the general default.

`AppButton.Destructive.Inline.Centered` is the label-sized destructive button
centered on its own line, for vertical (LinearLayout) hosts.
`AppButton.Destructive.Inline.Centered.BelowStatus` places it beneath a
section's status line (`Widget.App.Section.Status`), adding only the gap above
it (`section_status_action_gap`). First user: **Delete Conversation Index** in
RAG Active Memory Settings.

A future inline secondary button should inherit `AppButton.Secondary` and change only its geometry.

## Actionable error snackbars

Use Material `Snackbar` with the existing Material 3 theme appearance. For a
failure explanation that needs more than two lines, opt in locally with
`ThemeOverlay.App.Snackbar.Error` through `ContextThemeWrapper`. Its
`Widget.App.Snackbar.Error.Text` inherits `Widget.Material3.Snackbar.TextView`
and only removes the line limit and ellipsis. Colors, typography, spacing,
and shape remain inherited; no app-wide snackbar defaults change.

An actionable failure remains visible (`LENGTH_INDEFINITE`) with **Okay** to
dismiss. Reuse the same snackbar for that operation rather than stacking
notices. First user: failed **Delete Conversation Index** in RAG Active Memory
Settings. The section's counts and ongoing condition keep using
`Widget.App.Section.Status`.

## Phone notifications

Android draws notifications and decides most of their look; a notification
only supplies text. A line in a notification that reports a temporary
problem (for example the Hands-Free notification's "Memory Functions Limited
Due to Low Memory") asks for `@color/notification_error_text` through a text
colour span. Android may ignore the colour, especially in call-style or
promoted notifications, so the wording alone must make the problem clear.
Android 16 does ignore it in the Hands-Free call notification (checked on
the Android 16 emulator), and shows at most two text lines under the state
there, so a two-line notice hides the line after it until the notice ends.

## Dialogs

### Standard dialog theme

`App.MaterialAlertDialog`

Use for every `MaterialAlertDialogBuilder` unless an approved feature-specific dialog requires a different theme.

This theme supplies the standard dialog appearance and centers dialog titles
(the title panel is centered too, `App.MaterialAlertDialog.TitlePanel`, since
the title text is only as wide as its words).

Pop-up alignment (owner ruling, Oct 30 2026): titles are always centered;
explanatory text beneath them is always left-aligned; action buttons are
right-aligned unless an approved design says otherwise. Every action is a real
button (an `AppButton.*` style), never a bare text link.

A row of label-sized actions that may not fit on one line uses a
`DialogActionRow` (`org.teslasoft.assistant.ui.widgets`, styled
`Widget.App.Dialog.Actions.EndRow`) holding a `Flow` (`flow_wrapMode="chain"`,
all horizontal biases `1`) of `AppButton.*.Inline` buttons. When the buttons do
not fit at their normal text size, the row shrinks every button's text by the
same amount until they fit, never below `dialog_action_min_text_size` (the
chat's message information text size, `chat_message_metadata_text_size`);
past that, the last action drops to the next line, still on the right (owner
ruling, Nov 8 2026). Every pop-up button row uses `DialogActionRow`. Current users: Summarizer Errors (`dialog_summarizer_errors.xml`, with
Summarizer Settings centered beneath as an approved exception),
the Compaction error pop-up (`dialog_compaction_error_actions.xml`, with
Summarizer Settings centered beneath as an approved exception), and Backup
Attempts Failed (`dialog_backup_failed_actions.xml`, Cancel then Retry, with
Change Backup Folder centered beneath as an approved exception). The shared
Retry / Okay row for an error pop-up is `dialog_retry_okay_actions.xml` (two
`AppButton.Primary.Inline` buttons, Retry then Okay); current user: the Chat
Outline error pop-up.

The styled form of that action area is `Widget.App.Dialog.Actions` (the
container, inset from the dialog's rounded corners), `Widget.App.Dialog.Actions.EndRow`
with `Widget.App.Dialog.Actions.EndRowFlow` (the right-aligned wrapping row;
the layout lists only the row's button ids), and
`AppButton.Primary.Inline.Centered.BelowDialogRow` for a centered action on
its own line beneath the row. Spacing lives in `dialog_actions_*` and
`dialog_action_*` dimensions. Summarizer Errors, the Compaction error pop-up
and Backup Attempts Failed all use these styles. A pop-up's own scrolling
content column (the Summarizer Errors list) uses `Widget.App.Dialog.Content`.

### Error report

`Widget.App.ErrorReport.Heading`

`Widget.App.ErrorReport.Body`

`Widget.App.ErrorReport.Details`

An error pop-up that follows the app's error-detail standard (a failure
category, its plain explanation, then the actual sanitized provider or
technical error) puts its content in a `Widget.App.Dialog.Content` column:
the category in `ErrorReport.Heading`, each explanation line in
`ErrorReport.Body`, and the technical details in `ErrorReport.Details`
(smaller, selectable). Spacing lives in the `error_report_*` dimensions. The
actions are a `DialogActionRow` of `AppButton.Primary.Inline` buttons. Current
user: the Memory Context Helper error pop-up (`dialog_context_helper_error.xml`,
**Copy** and **Okay**).

Parameter information boxes use `ParameterInfoDialog` and the shared
`view_parameter_info_title.xml` heading, styled by `Widget.App.ParameterInfo.*`.
The ordinary title TextView inherits the standard dialog title typography and
centering, uses the space beside the information icon, and wraps without a
line limit. It does not use Android's `DialogTitle`, which can shrink a longer
heading during measurement and retain that smaller size. Keep the body and
Close action in the standard Material dialog; do not special-case individual
parameter headings or set their text size in Kotlin.

### Progress bars

Every progress bar in the app is one continuous track with the filled part
merged into it (owner ruling, Nov 18 2026). Never Material's split look,
where the filled part and the rest of the track are two separate pills with
a gap between them, and no end dot. `Widget.App.ProgressBar` sets this
(`progress_bar_track_gap` and `progress_bar_stop_indicator`, both 0). Every
`Theme.App` variant makes it the default `linearProgressIndicatorStyle`, and
every bar style inherits it (`Widget.App.ProgressDialog.Bar`,
`Widget.App.MemoryTokens.Bar`). A new bar style must also inherit it. Bars in
phone notifications are drawn by Android, and the app cannot style them.

### Progress pop-up

Use `Widget.App.ProgressDialog.*` for a pop-up that shows real progress:
`Content` (the column), `HeaderRow` with `Title` and `Percent` on one line,
`Bar` (a `LinearProgressIndicator` filled to the percentage), and `StatusRow`
with `Status` and `Dots` (the three looping dots). `Model` is an optional
line under the status row naming the model doing the work ("Using Summarizer
Model: <model>", model name only, no provider) at the smallest text size the
app allows (`progress_dialog_model_size`, the message information size); it
stays hidden when there is no model to name. Compaction and Chat Outline add a
secondary `StatusRow` underneath the primary processing label: `Stage` uses the
model line typography with a weighted width, and `StepTime` keeps its timer at
the trailing edge. A second `Model` line under the model name shows total elapsed
time. These additions leave the existing header, bar, primary label, dots and
actions unchanged. Their timestamps belong to the running operation; dialog
callbacks only refresh the display and stop when the view is dismissed.
`Explanation` is an optional
sentence under the status line explaining the work, left-aligned in the
dialog's main text color (`progress_dialog_explanation_*`). The title is left-aligned
beside the percentage by the owner's design (Nov 2 2026), an approved
exception to centered dialog titles. The percentage must come from work
actually done, never a guess; before a total exists the percentage is left
empty and the bar is indeterminate. Spacing and sizes live in `progress_dialog_*`
dimensions, and the dots' step time in `progress_dialog_dots_step_ms`. Current
users: the compaction pop-up (`dialog_compaction_progress.xml`), the Chat
Outline screen, which shows the same layout with its own title and completion
text, and Indexing Conversations (`dialog_conversation_indexing.xml`, Step 12),
which adds `Explanation` and a `DialogActionRow` of Pause or Resume and Close.

### Title and explanatory text

Use `setTitle` for the dialog heading or its single short question.

Use `setMessage` only for separate explanatory text beneath the title.

A dialog containing only a short question should place that question in the title and omit the message.

### Save confirmation on a header Save icon

All header save discs use `Widget.App.ActionBar.SaveButton`, which inherits the standard header geometry and supplies a neutral borderless background plus the shared normal/disabled tint (`color/save_icon_tint`). Per-screen chrome and `ScreenChrome` must not recolor their backgrounds. This applies to every header save disc, including both API Endpoint layouts.

Use `SaveIconFlash.flash(button)` after a successful save and `flashError(button)` when validation or a reported save failure blocks it. Feedback colors come only from `Widget.App.SaveIcon.Success` and `.Error`; the helper changes only the drawable tint. Red lasts five seconds; success lasts 2.5 seconds. Both durations live in shared integer resources. Screens that keep a saved indicator until the next edit use `markSaved` and `reset`. Repeated feedback retains the original normal tint, including when switching between failure and success.

### Confirmation with a "hide this hint" switch

Use `HintConfirmDialog.show(...)` (`org.teslasoft.assistant.ui.util`) for an explanatory, non-destructive confirmation that the user may choose to stop seeing. Title and message use the standard dialog, the actions use `dialog_two_actions_cancel_first.xml` (Cancel left, Okay right), and the shared `layout/view_dialog_hint_toggle.xml` puts the hide switch on its own line beneath the buttons in ordinary body text (`Widget.App.CheckOption.Label`), on by default (owner ruling, Oct 3 2026). Current users: the Conversation Summary / Compaction Summary screen's Unsummarize/Uncompact and Resummarize/Recompact.

### Standard discard-changes dialog

Use `DiscardChangesDialog.show(context) { onDiscard }` for a full-screen editor with unsaved changes.

Do not rebuild or reword this dialog at individual call sites.

### Ordinary text-button dialogs

Ordinary Yes/No or similar dialogs may use the text action buttons supplied by `App.MaterialAlertDialog`.

Use the custom button layouts above when the approved design calls for filled, outlined, or specially arranged actions.

### The affirmative word is always "Okay", never "OK" (owner ruling, Aug 26 2026)

Every affirmative confirmation label in the app is spelled out as **Okay**.
The two-letter form **OK** is never used, anywhere — dialog buttons, banners,
toasts, helper text, or any other user-facing string, in any language.

Use the shared `@string/btn_ok` string (its value is `Okay`) for affirmative
dialog buttons rather than the platform `android.R.string.ok`, so a single
resource carries the approved spelling everywhere. Do not hardcode the literal
`OK` in a layout, a Kotlin string, or a translation.

## Conversation navigation motion

New Chat and saved-chat selections in the drawer share
`ChatDrawerController.openConversationFromDrawer`: suppress the activity's
window animation and reveal the conversation by closing its drawer. Selecting
the currently open conversation only closes the existing drawer.

Settings and its internal destination pages inherit `SettingsPageActivity`
(directly or through `MemoryScreenActivity` / `TtsPickerActivity`).
They enter from the right and leave toward the right, keeping the underlying
screen still. Both directions use the shared `settings_slide_*` XML resources
and `settings_page_slide_duration` in `values/integers.xml` (600 ms). Adjust this
one token to change both speeds; do not hard-code per-page timing. The chat
drawer keeps its independent `drawer_slide_duration`.

The policy follows the navigation stack rooted at Settings, including Companions,
Activation Prompts, Glamour Studio, their editors, and nested memory, roleplay,
model, voice, appearance, image, backup, and diagnostics pages. Internal explicit
activity launches inherit the policy through the shared base, including Activity
Result launchers. Quick Settings launches do not opt in; their managers, editors,
and filter panels keep the existing transitions. Legacy filter animation overrides
must only run outside the Settings stack so they cannot replace the shared timing.
Do not change external document/image picker or other system-window transitions.

Returning to Chat must retain
the current activity, transcript, composer, and loaded presentation; do not
recreate it from a Settings result callback. Resume refreshes changed request
settings and presentation in place. Unchanged row appearance, avatars, and
identity styles must not trigger full message rebinds.

## Navigation and settings rows

A navigation row is assembled from shared pieces. Do not copy a completed row's raw XML into another screen.

### Title-only navigation row

Use these pieces in order:

1. `Widget.App.Row.TitleOnly`
2. optional `Widget.App.Row.Icon` or `Widget.App.Row.ProfileImage`
3. `Widget.App.Row.TextColumn`
4. `Widget.App.Row.Title`
5. `Widget.App.Row.Chevron`

Use when the row opens another screen and needs no explanatory subtitle.

### Stacked selector

A setting whose choice is a dropdown placed beneath its own title and
explanation, rather than beside them:

1. `Widget.App.StackedSelector` (the block), holding a `Widget.App.Row.Title`
   and `Widget.App.Row.Subtitle`;
2. the dropdown: `Widget.App.StackedSelector.Value.Full` on its own line, or,
   when a trailing gear shares the line, a `Widget.App.StackedSelector.ValueLine`
   holding `Widget.App.StackedSelector.Value` and `Widget.App.StackedSelector.Gear`;
3. optional `Widget.App.StackedSelector.Action` for a full-width button beneath.

`Widget.App.StackedSelector.Group` wraps a block that is shown or hidden as a
whole; a dropdown directly under a `Section.Hint` uses
`Widget.App.StackedSelector.Value.AfterHint`. Spacing lives in
`stacked_selector_*` dimensions. Current user: Memory Scanner Tool API
(endpoint, model with View All Models, and provider routing).

### Downloadable model list

`Widget.App.ModelDownloadList` holds one `layout/view_embedding_model_row.xml`
per downloadable on-device model, added from code; spacing lives in
`model_download_list_gap`. Current user: Embedding Model, where an explanation
in `Screen.Intro` sits above the list and the keyword-search-only line
(`Section.Hint`) below it while no model is installed. The row layout itself
has not been audited against this guide.

### Navigation row with subtitle

Use these pieces in order:

1. `Widget.App.Row.WithSubtitle`
2. optional `Widget.App.Row.Icon` or `Widget.App.Row.ProfileImage`
3. `Widget.App.Row.TextColumn`
4. `Widget.App.Row.Title`
5. `Widget.App.Row.Subtitle`
6. `Widget.App.Row.Chevron`

Use when the row opens another screen and the subtitle helps explain the destination or current state.

`Widget.App.Row.Subtitle` always wraps to show its full text. Subtext is never truncated (owner ruling, Oct 12 2026): do not set `maxLines` or `ellipsize` on it or on styles that inherit from it, in XML or in code.

### Leading image choices

`Widget.App.Row.Icon`

Use for a normal leading glyph or small image. The style does not apply a tint; set tint on the individual vector icon when needed.

`Widget.App.Row.ProfileImage`

Use for a larger identity or profile picture in the same leading slot.

### Toggle row

Use these pieces in order:

1. `Widget.App.Row.Toggle`
2. `Widget.App.Row.TextColumn`
3. `Widget.App.Row.Title`
4. `Widget.App.Row.Subtitle` (left out of a title-only toggle)
5. `Widget.App.Row.Switch`

Use for a setting that changes a Boolean value directly instead of navigating to another screen.

A toggle row has no chevron. The row container is not the tap target; the switch is.

The parallel-model settings control uses `Widget.App.ParallelModels.AllowImages`, an appearance-preserving alias of `Widget.App.Row.Toggle`, with the normal TextColumn/Title/Subtitle/Switch children. Its reusable layout is `view_parallel_model_image_policy.xml`; the title is **Allow Image Generation**, the switch defaults on, and the subtitle is “When turned on, models will follow global image generation rules.” It is prepared for the later model-settings page and does not expose parallel mode.

A toggle may exist on only one screen. Its use of shared row and switch styling does not require adding the toggle to other screens.

### Number row

Use these pieces in order:

1. `Widget.App.Row.Number`
2. `Widget.App.Row.TextColumn`
3. `Widget.App.Row.Title`
4. `Widget.App.Row.Subtitle`
5. `Widget.App.Row.Number.Field`

Use for a setting whose value is a whole number typed into a small field at the end of the row. The title and subtitle are the same as a toggle row's; the subtitle is left out of a title-only number row. Set `android:ems` and `android:maxLength` on each field for the digits it accepts. A number row that depends on a toggle sits directly beneath that toggle row and is shown only while the toggle is on. `NumberSettingField` (`org.teslasoft.assistant.ui.util`) wires a field to its stored value: a field with a default restores it when left invalid, a field without one starts empty. Current users: Complete Messages and Compaction Average Token Amount (Summarizer Settings); Maximum Lorebook Entries and Maximum Lorebook Characters (Lorebook Settings); Maximum Lorebook Entries (RAG Active Memory Settings).

### Title information icons

When an information icon explains a title, label, or setting name, it appears
immediately after that text. The title and icon are one left-aligned unit; the
icon must not be pushed to the opposite side of the row or separated from the
words it defines unless an approved design explicitly requires another
placement.

Use `ParameterSectionHeader` for the standard title-and-information pairing.
Its icon opens the shared information dialog. The host supplies only the title
and explanation strings; it must not reproduce the icon, spacing, dialog, or
placement locally.

The icon itself is `Widget.App.InfoButton`. Where a label cannot be a
`ParameterSectionHeader` title (a different text style, or a dialog heading that
differs from the label), place a `Widget.App.InfoButton` directly after the
label and open `ParameterInfoDialog` from it. Usage & Cost's Conversation Total
does this: its icon opens **Best Estimated Usage** (owner wording, Oct 9 2026).

## Selector rows and pick-list rows

### Selector row

`Widget.App.Row.Selector`

`Widget.App.Row.Selector.Label`

`Widget.App.Row.Selector.Value`

`Widget.App.Row.Selector.VoiceLanguage`

`Widget.App.Row.Selector.Flush`

`Widget.App.Row.Selector.Label.Flush`

Use for a row that shows the current value of a setting and opens a picker (a dialog or another screen) when tapped. The current value sits at the end, ellipsizing with a marquee. There is no chevron — the value itself is the affordance. The label's typography depends on the variant: the base `Widget.App.Row.Selector.Label` is bold `colorPrimary`, reserved for the Quick Settings card where the compact surface needs the accent; `.Label.Flush` uses ordinary row-title typography (normal weight, `appRowTitleColor`, matching `Widget.App.Row.Title`).

Use the `.Flush` row style (with `.Label.Flush` for its label) on a plain settings screen where the selector should read as an ordinary row rather than a card tile: it drops the tonal pill background and the label's leading inset, and the label matches the screen's other row titles in weight and color, so the row does not stand out mid-list. The screen still supplies its own horizontal padding to match its rows. The base `Widget.App.Row.Selector` (indented, pill-backed, bold-accent label) stays reserved for the Quick Settings card. Current `.Flush` examples: the AI Model row on Select API Voice Models and the language selectors on Voice & Speech.

Distinct from the Dropdown family, which opens an anchored inline menu in place rather than a separate picker.

The container's default background is the tonal pill (`@drawable/btn_accent_tonal`, tinted `colorSecondaryContainer`). Voice Language uses `Widget.App.Row.Selector.VoiceLanguage`: the same geometry and typography with its distinct background resolved through `colorSurfaceContainerHigh`. A screen may still override `android:background` for placement — Quick Settings keeps `@drawable/btn_accent_top` so AI Model reads as the top of that settings card.

Current examples: the AI Model row in Quick Settings, and the Voice Language row on the Voice & Speech screen. Adopting this style must never change what opens when the row is tapped, or the shape/corners of an existing background — only the label/value typography and color resolution.

### Pick-list row

`Widget.App.PickList.Row`

`TextAppearance.App.PickList.Unselected`

`TextAppearance.App.PickList.Selected`

Use for each row of a single-select list where the current selection is shown as a "checked tile" (a filled pill on the selected row, an outline-less tonal pill on the rest) — currently the Select Language dialog's list of languages. `Widget.App.PickList.Title` themes the custom dialog title without changing its geometry. `Widget.App.PickList.Row` carries only the shared geometry (height, padding, typography size) and does not force truncation; the two selection states are applied per-row by whatever code owns the rows (an adapter, or direct view lookups), since only that code knows which item is currently selected:

- unselected: `android:background = @drawable/btn_accent_tonal_selector_v3`, text appearance `TextAppearance.App.PickList.Unselected`;
- selected: `android:background = @drawable/btn_accent_tonal_selector_v4`, text appearance `TextAppearance.App.PickList.Selected`.

The selected and unselected text appearances define color only, preserving the RadioButton's existing typography. Apply them with `view.setTextAppearance(...)` rather than resolving `?attr/colorOnPrimary` (or any other Material color-role attribute) directly from `com.google.android.material.R.attr` in Kotlin — that lookup path has a known CI resolution failure in this project (see `ProfileImageGalleryAdapter.kt` / `MemoryScreenActivity.kt`). Resolving the same attribute through an XML text appearance instead avoids it entirely.

Neither background drawable needs a runtime tint: both already resolve their fill from a theme attribute (`colorSurfaceContainerHigh` / `colorPrimary`). Tinting them again in Kotlin with a hard-coded color is the mistake this family exists to prevent — it is what made the Select Language pop-up (and, separately, the still-unconverted Select AI Model list) render a fixed color instead of following the active theme/palette.

This style does not change a picker's presentation (dialog vs. full screen, search box, button layout) — only how each row's checked/unchecked state resolves its color. The Select AI Model list (`view_model.xml`) still uses its own pre-existing local version of this same pattern and has not been migrated onto this shared family — see the screen coverage section of this guide.

## Screen headers

### Header container

`Widget.App.ActionBar`

Use as the shared visual container for a full-screen activity or panel header.

Using this style does not require several screens to share the same XML layout.

### Simple screen header

Use:

- `Widget.App.ActionBar.BackButton`
- `Widget.App.ActionBar.Title`

Use when the header contains only a back button and centered title.

The back button style expects the view id `btn_back`.

### Header title fitting

Every non-chat screen and panel header title uses the shared `Widget.App.HeaderTitle` typography, through its appropriate `ActionBar.Title` placement variant. Android automatically chooses the largest size that fits a bounded two-line area, with no ellipsis. The maximum stays at the title's previous default: 24sp for ordinary headers, 20sp for compact headers and close panels. The minimum is the standard in-screen section heading size, 18sp, shared through `section_title_text_size`. Sizing steps, title height and placement gaps live in `dimens.xml`; screens do not calculate font sizes or override these settings.

Centered titles reserve shared space on both sides for header controls. Titles before measured actions use `ActionBar.Title.BeforeAction`; those following Back use `ActionBar.Title.NearBack` with an end constraint to the nearest action. Older 20sp centered titles use `ActionBar.Title.Compact`. Standalone page headers use `HeaderTitle.Floating`. Gallery selection counts remain at their existing 18sp floor and wrap to two lines through `HeaderTitle.Selection`.

The chat header uses its independent `Widget.App.Chat.HeaderTitle` family. Its title is hidden for now (owner ruling, Nov 18 2026; rename is in the chat menu), and the style is kept for its return. Lorebook screens use the generic Edit Lorebook header; the Logit Bias editor uses Logit Bias instead of a configuration name.

### Header joined to the top edge

Every full-screen page's `Widget.App.ActionBar` header reaches the top edge of
the screen, with no gap above it (owner ruling, Oct 31 2026). Call
`ScreenChrome.fitSystemBars(root, header, content)`
(`org.teslasoft.assistant.ui.util`) after `ScreenChrome.apply`: on Android 15
and later it extends the header's background up behind the status bar with
its contents below it, ends the scrolling content above the navigation bar,
and keeps the page clear of side insets and cutouts. The layout supplies only
the ids `root`, `action_bar` and `scroll`. Do not fit the page root inside the
system bars instead; that leaves a gap above the header. Current users:
BackUp Options, Restore Options, Embedding Model, and Folders (whose list
uses `Widget.App.Folders.List`, the space below the header with its padding
left scrollable).

A page the user types into calls `ScreenChrome.fitSystemBarsAndKeyboard`
instead: the same, plus the page ends at the top of an open keyboard (the
chat composer's max(navigation bar, keyboard) measure), so every part of a
long field can be scrolled into view above it. Current users: Summarizer
Prompts, the Summary / Compaction review screen, Summarizer Settings, System
Prompt editor, Activation Prompt, Lore Book, User Persona, Memory editor,
Model Rule editor, Campaign and World details, Possible Match review, API
endpoint editor, Advanced Memory Settings, Memory Assistant Advanced
Settings, Memory Scanner Tool API, Voice Settings, Voice Advanced Settings, and the alert debug menu. Edit Companion
and the chat keep their own handling.

### Header with one trailing action icon

Use:

- `Widget.App.ActionBar.BackButton`
- `Widget.App.ActionBar.Title.NearBack`
- `Widget.App.ActionBar.SecondaryButton`

Use when the header contains one trailing Save, Delete, Help, Debug, Edit, or similar icon action.

`Title.NearBack` is left-aligned after the back button and fits within two lines before the trailing icon. The layout must set the title's end constraint to that icon.

`Widget.App.ActionBar.SecondaryButton` is a positional header-icon style. It is unrelated to the semantic `AppButton.Secondary` role.

### Header with two or more trailing action icons

Use:

- `Widget.App.ActionBar.SecondaryButton` for the last icon, anchored to the bar's end
- `Widget.App.ActionBar.ChainedButton` for every additional icon before it (owner approval, July 30 2026)

`ChainedButton` supplies the same geometry and background as `SecondaryButton` but bakes in no end anchor. Each instance sets `app:layout_constraintEnd_toStartOf` pointing at its right-hand neighbor, and keeps its own icon, content description, tooltip, and visibility.

Do not hand-copy the icon geometry; that is what this style exists to prevent.

`Widget.App.ActionBar.ChainedButton.Plain` is the same chained icon with no
background and the Save disc's tint (`color/save_icon_tint`), for an action
that confirms the way Save does: `SaveIconFlash.flash` turns the icon itself
green for the shared success time. Current user: Restore Default Settings
(`ic_reset_settings`) to the left of Save on the Model Settings screen.

### Header search panel

A header search icon (`ic_search`, using the header icon styles above) opens
`Widget.App.ActionBar.SearchPanel`: a strip directly beneath the header, in the
header's own color (`ScreenChrome.applyHeaderPanel`), that slides down from
behind it and back up (`header_search_panel_slide_duration`). Declare the panel
before the header in the layout so the header draws over it, and constrain the
page content below the panel. It holds a search-only
`Widget.App.SearchPill.InPanel` (`SearchPill.Icon` and `SearchPill.Field`).
Spacing lives in `header_search_panel_*`. Current user: every log viewer screen
(`LogSearchBar`).

### Close-panel header

Use:

- `Widget.App.ActionBar.Title.LeftAligned`
- `Widget.App.ActionBar.CloseButton`

Use for a slide-out or modal-style panel that closes with an X rather than navigating back.

The close button must use the id `btn_close` because the title style constrains itself to that id.

## Form fields

### Standard label-above-box field

Use these pieces in order:

1. `Widget.App.Field.Label`
2. optional `Widget.App.Field.Hint`
3. `Widget.App.Field.Box`

Use for editable text fields with a visible label above the input.

When the field follows a control row or another field on a page, use
`Widget.App.Field.Label.AfterRow` for the label: it adds
`field_label_after_row_gap` above it, matching the space between control rows.

Do not replace the separate label with a floating `TextInputLayout` hint when using this pattern.

Keep field-specific behavior on the individual input, including:

- `inputType`;
- line count;
- gravity;
- character limits;
- spacing unique to that field.

### Field error and counter lines

`Widget.App.Field.Error`

`Widget.App.Field.Counter`

Use `Field.Error` for an inline validation or warning line directly under a field's box, and `Field.Counter` for a live character count right-aligned under the box. Both own their color (`colorError` / `appSubtleTextColor`), text size, and top spacing, so a theme or font change reaches every field at once. The instance sets only its text, visibility, width/margins, and constraints; Kotlin sets text and visibility only, never color. Current example: Edit Glamour (`activity_edit_user_persona.xml`).

### Capped lists

`Widget.App.Field.Counter.Limit` is the counter for a list with a maximum:
code sets only `isActivated`, and at the cap it takes the error color.
`Widget.App.Field.Error.Notice` is the red notice line under a capped list's
entry field, in ordinary body size. Current example: API Voice Service custom
vocabulary.

### Removable-entry list

`Widget.App.RemovableList.Box` (a `MaxHeightScrollView` with the
`bg_field_box` skin, about ten rows tall before it scrolls), with rows from
`layout/view_removable_list_row.xml` (`Widget.App.RemovableList.Row`,
`.Label`, `.Remove`). Current example: API Voice Service custom vocabulary.

### Page body and control rows

`Widget.App.Page.Content` is a plain page body with the standard side gutter;
`Widget.App.Page.ControlRow` is one label-and-control line in it. A dropdown
value after its label uses `Widget.App.Dropdown.CanonicalValue.Trailing`, or `Widget.App.Dropdown.CanonicalValue.Trailing.Fill` to fill the rest of the line (the canonical labeled-row placement; a `Widget.App.InfoButton` may sit between the label and the value); when
there is only one choice, `Widget.App.Dropdown.StaticValue` shows it as plain
text. A label-sized action after a field on the same line uses
`AppButton.Primary.Inline.Trailing`.

### Dialog checkbox line

`layout/view_dialog_check_option.xml` (`Widget.App.CheckOption.Row.Dialog`)
places one checkbox beneath a dialog's action buttons. Current example: the
custom vocabulary removal confirmation's "Do not show this warning for the
rest of this session."

### Bounded, internally-scrolling variant

Set `minLines`/`maxLines` and `android:scrollbars="vertical"` (plus `android:isScrollContainer="true"`, or the field never actually scrolls) on the individual `Widget.App.Field.Box` input to pin it to a fixed number of visible lines instead of letting it grow the dialog taller — the same bounded-height-scrolls-past-that idea as the Prompt Editor's `field_prompt`/`bg_prompt_editor` skin above, applied here to the standard `bg_field_box` skin instead. Current examples: `dialog_edit_chat_title.xml` (ChatActivity's title-edit dialog, opened by tapping the chat header title) — a 4-line field, since an AI-generated chat title can run far longer than the header ever shows; and the Chat Outline Tags box (1 to 10 lines). When the field sits inside a scrolling page, attach `org.teslasoft.assistant.ui.util.BoundedFieldScroll` so a drag inside the full box scrolls the box rather than the page.

### Expandable text box

Use for a long free-text field the user may want more room to write in:

1. `Widget.App.Field.Label` (or `Widget.App.Field.Label.PageTop` when it is the first thing below the header, which adds `field_label_page_top_gap` above it);
2. `Widget.App.Field.ExpandableBox` (the `bg_field_box` skin; it never changes on focus) holding `Widget.App.Field.ExpandableBox.Input` and `Widget.App.Field.ExpandableBox.Toggle`.

The input keeps the field's normal size: three lines, growing with the text. The toggle is the Expand Content icon in the box's lower-right corner (`Widget.App.Chat.ComposerContentToggle` geometry). Tapping it shows `Widget.App.Field.ExpandedPanel` inside a transparent `Widget.App.Field.ExpandedPanel.Holder` that fills the page below the header (keyboard spacing comes from the screen's shared `ScreenChrome.fitSystemBarsAndKeyboard` handling, not from the panel). The panel has the look of the expanded chat message box by owner ruling (Nov 3 2026): `Widget.App.Chat.ComposerSurface` with the composer's margins, and `Widget.App.Field.ExpandedPanel.Input` with the composer editor's padding and text size, scrolling with its own scroll bar. `Widget.App.Field.ExpandedPanel.Toggle` is the Collapse Content icon in its upper-right corner and returns to the small box. Sizes live in `field_expandable_*` and `field_expanded_*`. Current user: the Memory editor's Memory box (`activity_memory_editor.xml`).

### Field boxes never lose their outline

`Widget.App.Field.Box` has no outside margin, so its whole outline, bottom line
included, stays inside whatever row or column holds it. The space between a
field's label or hint and its box comes from `Widget.App.Field.Label` and
`Widget.App.Field.Hint` (`field_label_box_gap` below them). A horizontal row
holding a box beside a label, unit, dropdown or button uses
`Widget.App.Field.InlineRow`, which turns off baseline alignment so text
alignment can never push the box out of the row. `FieldBoxOutlineTest` lays out
every layout at several font sizes and fails if any field box is cut off.

### Small inline number field

`Widget.App.Field.NumberBlank`

Use for a short whole-number input that sits on the same line as its label.

Set `android:ems` and `android:maxLength` on the individual field according to the digits it must accept.

### Editable sampling slider

Use `SamplingParameterControl` for model sampling values that need both direct
numeric entry and slider adjustment. It renders the slider and editable value
box on the same line; typing a valid number moves the slider, and sliding
updates the box.
Direct input is normalized on Done or focus loss and cannot leave the control
outside its parameter's supported range.

The shared appearance family is:

- `Widget.App.SamplingSlider.Container`
- `Widget.App.SamplingSlider.Value`
- `Widget.App.SamplingSlider.Control`

The component skin lives in `values/themes.xml`; its reusable width, height,
spacing, and text-size tokens live together under `sampling_slider_*` in
`values/dimens.xml`. The value box inherits the canonical `Field.Box` outline,
uses `appTextColor`, and the Material slider continues to resolve its colors
from the active theme. Screens must not restate those dimensions, colors,
padding, slider label behavior, even guide-line treatment, end-stop treatment,
or field typography.

Parameter ranges and numeric precision are behavior, not appearance. They live
in `SamplingParameterSpec` / `SamplingParameterValuePolicy`: Temperature
0–2, Top P 0–1, both penalties -2–2, with 0.01 steps and at most two displayed
decimal places. Memory Search Test’s Minimum Spread uses 0.001 steps and up to
three decimal places; other specs keep their existing precision. Add or reuse a spec there rather than multiplying values in a
screen controller or placing range/default numbers in layout XML.

The slider precedes its compact editable value field: the value stays on the
right, with a shared horizontal inset keeping its outline inside the card.
The field reserves the full signed range at the supported decimal precision
using its styled font metrics; do not use a wide fixed box or size it only for
the current value. This shared control intentionally retains left-to-right
placement so the value remains on the right.

`SamplingRulerSlider` draws 21 evenly spaced guide lines below the actual
track, with longer endpoint and quarter marks. Its geometry and mark counts
come from shared dimens/integers; its contrast comes from
`colorOnSurfaceVariant`. These are visual guides, independent of the numeric
step. Do not use a stretched vector background or faint per-step dots.

Current canonical uses are the four model controls in Quick Settings and both
API Endpoint editor layouts. Each host supplies only a view id, the shared
container style, constraints if required, and an accessibility description;
its controller calls `configure(spec, initialValue, onValueChanged)`.

## Removable form chips

`Widget.App.Chip.Removable`

Use for a selected form value that appears as a chip and can be removed
individually with its trailing X. Inflate `layout/view_app_removable_chip.xml`
through `AppRemovableChip` so programmatically generated chips keep this shared
geometry instead of copying padding and height in Kotlin.

The chip may add a leading semantic status icon when the feature requires one.
That status icon does not replace the trailing removal control.

## Prompt tabs

Used on the Edit Companion screen for the multiple-prompt variant feature. Each companion can have several named prompt variants displayed as wrapping tabs above the prompt editor. Shape and color reworked per owner design, Aug 16 2026: tabs now read as angled file tabs, and the active tab's fill matches the prompt editor frame instead of standing out as a bright accent block.

### Angled file-tab shape

`PromptTabBackground` (`org.teslasoft.assistant.ui.util`)

A plain XML `<shape>` cannot draw a non-rectangular edge, so both the inactive and active tab backgrounds are drawn by this small `Drawable` class instead of a drawable resource: vertical left edge, horizontal top/bottom edges, and a fixed-width diagonal cut on the trailing edge (narrower at the top, full width at the bottom) so every tab reads as an angled file tab regardless of its own text width. The cut width comes from `@dimen/prompt_tab_slant_width` (10dp) and the stroke width from `@dimen/prompt_tab_stroke_width` (1dp) — both shared dimens, not inline numbers. The fill and stroke colors are never hardcoded in the drawable itself; the caller resolves them from theme attributes (`colorOutline`, `colorSurfaceContainerHigh`) and passes them in, so the shape stays theme/palette-ready. Corners are sharp by design (no rounding), matching the requested "edgy" look.

### Inactive prompt tab

`Widget.App.PromptTab`

36dp tall, 14dp horizontal padding, 14sp `appTextColor` text, 160dp max width then ellipsizes. Background: `PromptTabBackground` with a transparent fill and `colorOutline` stroke.

### Active prompt tab

`Widget.App.PromptTab.Active`

Inherits all sizing from the inactive tab. Background: `PromptTabBackground` with a `colorSurfaceContainerHigh` fill (the same tone as `bg_prompt_editor`, so the selected tab visually continues into the prompt box beneath it) and a `colorOutline` stroke. Text is `appTitleTextColor` and bold — the bright/bold text carries the "this one's selected" signal now that the fill is a muted surface tone rather than a bright accent color.

### Add-tab button

`Widget.App.PromptTab.Add`

Fixed 36x36dp square, centered "+" label. Outlined box (`bg_prompt_tab` drawable, plain rectangle) — intentionally kept as a plain square rather than the angled tab shape, since it's a small icon control and not a labeled file tab. Always placed at the end of the wrapping row.

### Unused tab

`Widget.App.PromptTab.Unused`

Same sizing and text as the inactive tab. Its `PromptTabBackground` outline is drawn in `?attr/colorError` (red), resolved by the caller like every tab color. Used for a compaction version that is no longer in use; the tab's label is "Unused" before its number (owner ruling, Nov 2 2026).

### Compaction version tabs

On the Compaction Summary screen, one prompt tab per saved compaction version, titled with the number of the last message it covers, above a frame holding that version's text (owner design, Nov 2 2026; `compaction-versions-plan.md`). The app adds tabs; there is no add-tab button.

- `Widget.App.VersionTabs.Row` — the wrapping `ChipGroup` of tabs (`version_tab_spacing`, `version_tabs_top_gap`).
- `Widget.App.VersionTabs.Frame` — the frame beneath the tabs, on `bg_prompt_editor` so the shown tab continues into it.
- `Widget.App.VersionTabs.Menu` — the three-dot menu at the frame's top end (`version_tab_menu_size`, `version_tab_menu_inset`).
- `Widget.App.VersionTabs.Field` — the version's text, transparent inside the frame (`version_tab_field_padding`).

The shown tab uses `Widget.App.PromptTab.Active`; other tabs use `Widget.App.PromptTab`, or `Widget.App.PromptTab.Unused` when Unused.

### Chat Outline screen

The Chat Outline screen (`activity_chat_outline.xml`, owner design Nov 13 2026) is laid out like the Compaction Summary screen from shared families: the header (`ActionBar`, `BackButton`, `Title.NearBack`, a `ChainedButton` trash can, `SaveButton`), `Widget.App.Page.Content`, the chat's title centered as `Widget.App.ChatOutline.ChatTitle` (a centered `Widget.App.Section.Title`, owner ruling Nov 18 2026), the Outline Prompt line (a `Widget.App.Page.ControlRow` holding `Widget.App.Dropdown.CanonicalLabel`, `Widget.App.Dropdown.CanonicalValue.Trailing.Fill` and `Widget.App.Dropdown.TrailingGear`), Generate New Outline as `AppButton.Primary.Inline.Centered.BelowIntro`, and the outline tabs on the `VersionTabs` family with `PromptTab` / `PromptTab.Active`. It adds only:

- `Widget.App.ChatOutline.Text` — a tab's outline shown as formatted markdown inside `VersionTabs.Frame` (`version_tab_field_padding`, `chat_outline_text_size`).
- `Widget.App.ChatOutline.Field` — the same tab's raw markdown while Edit is on (`VersionTabs.Field` with the outline text size and color).
- `Widget.App.ChatOutline.ScanProgress` — the centered "Memory Scan Progress: …" line under the chat's title (`Widget.App.Screen.Intro`, `chat_outline_scan_progress_gap`), shown while App Appearance's Show Chat Memory Scan Status is on.
- `Widget.App.ChatOutline.StatusSpinner` — the small spinner before the "Creating outline…" status, which uses `Widget.App.Screen.Intro` (`chat_outline_status_spinner_gap`).

Its Tags box is the standard label-above-box field (`Widget.App.Field.Label.AfterRow`, then `Widget.App.Field.Box`) in the bounded, internally-scrolling form: one line tall, growing with the tags up to ten lines, then scrolling inside the box (`BoundedFieldScroll` lets it scroll inside the page).

Its run progress uses the shared progress pop-up (`dialog_compaction_progress.xml`) with the outline's title and completion text.

Its pop-ups use shared families: Outline Number Reached is a standard dialog with `dialog_single_action.xml`; Rename is the name-entry dialog (`dialog_name_entry.xml`); Redo This Outline (`dialog_outline_redo.xml`) is a standard dialog whose custom view holds a `Widget.App.Dialog.DropdownLine` (a `Widget.App.Dropdown.CanonicalValue.Fill` and a `Widget.App.Dropdown.TrailingGear`) above `dialog_two_actions_cancel_first.xml`; Delete This Outline uses the same cancel-first confirmation as the header trash can. A failed outline run shows a standard dialog (title, then its explanation) with `dialog_retry_okay_actions.xml`.

### Prompt tab row

A `ChipGroup` with `singleLine="false"` and `chipSpacingHorizontal/Vertical="10dp"`. The tabs are plain `TextView` views constructed in code with the style passed as the `defStyleRes` constructor argument (`TextView(context, null, 0, styleRes)`), not `setTextAppearance` — `setTextAppearance` only applies text color/size/weight and was silently dropping the style's padding, gravity, maxWidth, maxLines, ellipsize, clickable and focusable. The `ChipGroup` provides only the wrapping-row layout; it does not use Material `Chip` widgets. Do not duplicate style properties (dimensions, padding, gravity, maxLines, ellipsize, maxWidth) in Kotlin; the styles own those values, and the background/colors are resolved once per render pass and handed to `PromptTabBackground`.

### Prompt editor frame

The tab row and editor frame are one shared layout, `layout/view_prompt_variant_editor.xml`, driven by one shared controller, `PromptVariantEditor` (`org.teslasoft.assistant.ui.util`). Edit Companion and Summarizer Prompts include the layout; do not copy its XML or menu code into a screen.

The frame is a `ConstraintLayout` containing:

1. **Tab name** — a `TextView` showing the active variant's name, left-aligned. The default prompt's name is prefixed with a green dot (`light_green`).
2. **Three-dot menu** — an `ImageButton` (36x36dp, `ic_more_vert`) anchored to the trailing edge, opening a `PopupMenu` with: Make Default, Rename, Copy From…, Duplicate, Copy, Clear, Revert, Delete. Revert returns only the open prompt's text to its text at the last save (owner ruling, Oct 3 2026). A screen may mark prompts that cannot be deleted; Delete is disabled while one of them is open.
3. **Text field** — the `field_prompt` `TextInputEditText`, `minLines="8"` and `maxLines="8"` with `scrollbars="vertical"`, transparent background, bordered by `bg_prompt_editor`: a `colorSurfaceContainerHigh` fill (matching the active tab) with a 1dp `colorOutline` stroke and 4dp corners. The bounded height makes the field scroll internally when content overflows.

## Screen sections

### Section title

`Widget.App.Section.Title`

Use for the heading of a settings-style screen section.

`Widget.App.Section.Title.BeforeField` adds a small centralized gap when a
section heading leads directly into a field label. Chat Settings uses this
for Identity; toggle rows already provide their own spacing.

### Section explanation

`Widget.App.Section.Hint`

Use for plain-language explanation or warnings belonging to that section.

The required order is:

1. section title;
2. all section explanation or warning text;
3. the section's controls.

The user must receive the explanation before reaching the control that depends on it. Do not place explanatory text beneath the button, switch, field, or other control it explains.

### Section status line

`Widget.App.Section.Status`

Use for a live status line that reports a section's current state beneath its
controls, such as the Conversation Index counts and its ongoing condition
(rebuilding, paused, stopped). It has the section explanation's typography and
is a separate name so status lines can be restyled on their own. It is not
explanatory text and does not replace `Widget.App.Section.Hint` above a control.

## Summary sections

`Widget.App.SummarySection.Header` — a summary section's protected, generated date/time header on the Conversation Summary screen: left-aligned text in a quiet rounded surface (`bg_summary_section_header`, theme colors only), tappable to open the conversation preview. It is metadata, not a button, and never looks disabled.

`Widget.App.SummarySection.Flag` — the Material bookmark flag (`ic_bookmark_flag`) beside the header of the section reached from the chat, and in the conversation preview at a section's starting point. In the chat it sits directly right of a reply's info button (`btn_summary_bookmark`) on the reply that opens a section.

Each section is `layout/view_summary_section.xml`; the shared editing behaviors (Save disc, Revert, read-only lock, Unsummarize/Resummarize) are the screen's existing ones. The conversation preview is `layout/sheet_conversation_preview.xml`, a nearly full-height bottom sheet closed by the double chevron down or a swipe.

## Screen intro text

### Standalone top-of-screen paragraph

`Widget.App.Screen.Intro`

Use for a plain explanatory paragraph at the top of a screen that has no title of its own above it. 14sp, regular weight, full-strength `text_title` color.

Distinct from `Widget.App.Section.Title`/`Widget.App.Section.Hint`, which are a heading-plus-explanation pair belonging to one section within a screen, and from `Widget.App.Row.Subtitle`, which is muted 13sp text describing a single row. Use `Screen.Intro` only when the text is not paired with a heading directly above it.

`Widget.App.Screen.Intro.PageTop` is the same paragraph as the first item of a
`Widget.App.Page.Content` body, which has no top padding of its own; the gap
below the header is `screen_intro_page_top_gap`. Current user: Memory Context
Helper Settings.

## Multiple-choice dropdowns

### Canonical dropdown control

`Widget.App.Dropdown.CanonicalLabel`

`Widget.App.Dropdown.CanonicalValue`

Every dropdown in the app uses this one visual family. A screen may arrange the
control differently when its context requires it, but it must not fork the
dropdown's border, background, height, typography, spacing, chevron, open-state
geometry, disabled treatment, or interaction feedback.

`Widget.App.Dropdown.CanonicalValue` is the closed control and tap target. It uses the
shared dropdown background drawable and opens the shared anchored dropdown
menu behavior. `Widget.App.Dropdown.CanonicalLabel` is the optional field label.

Migration is deliberately screen-by-screen. The older
`Widget.App.Dropdown.Label` and `Widget.App.Dropdown.Value` names temporarily
preserve the existing appearance on screens that have not yet been reviewed.
Do not use those legacy styles for new work. Once every dropdown has been
reviewed and migrated, remove the legacy definitions and give the canonical
styles the short names.

#### Closed control

- Draw one static, faint 1dp border around the complete control, including the
  value and chevron. The border color must come from the canonical dropdown
  theme role; never hardcode a light/dark color in a layout or screen.
- Use the app's default background color through a theme role. All dropdowns
  use the same background; do not derive it from the surrounding card, row, or
  tile.
- Use one shared height everywhere.
- Left-align the value with deliberate internal breathing room on the left.
  Reserve separate space on the right for the chevron so text can never overlap
  it.
- Use a downward-facing V chevron. Do not use a filled triangle or the Material
  `arrow_drop_down` glyph.
- Provide no ripple, pressed color, row highlight, selection flash, or other
  touch feedback.
- In a labeled row, let the label use its natural width, leave the shared gap,
  and make the control fill the remaining row width up to the trailing edit
  action or the row's proper outer edge. This gives every option a stable,
  predictable text area. Memory Backup & Repair's Backup Style, Format, and
  Backup Frequency use this placement.
- Only a standalone dropdown with no label sizes itself to the longest available
  option plus the shared internal padding and chevron space. Cap that measured
  width at the available screen width and ellipsize an option that cannot fit.
- Show the actual current value. When the field has a default, show that default
  from the beginning. Never invent a placeholder in place of a default.
- Use `Select` only when a single-choice field is genuinely neutral until the
  user chooses an option. A multi-select dropdown may keep `Select` as its
  permanent closed-control text.

#### Placement

- When a label is present, keep the label and dropdown on the same line. Align
  the label to the left, leave the shared gap after it, and fill the rest of the
  line with the dropdown up to a trailing edit action or the proper right edge.
- When no label belongs on the line, center the correctly measured dropdown.
  Choose Provider is an example of this standalone arrangement.
- A standalone dropdown may also sit inside a plain dialog's custom view when the
  choice is dialog-scoped rather than screen-scoped — Quick Settings' required
  companion-recovery picker (shown when the chat's active companion no longer
  exists) is the current example: a `Widget.App.Dropdown.CanonicalValue` control
  sized with `AppDropdown.sizeToOptions`, opened with `AppDropdown.show`, no
  dropdown label since the dialog's title supplies the context.
- A form screen may explicitly approve a full-width stacked-field dropdown.
  Keep its existing label and help text above the control, then fill the form's
  content column between its standard left and right margins. Edit Companion's
  Activation Prompt and Core Lorebook fields, plus Choose Provider's Routing
  Type and Choose Model fields, and Memory Backup & Repair's Recovery Type and
  Database Type to Restore fields are canonical examples. This is a placement
  exception only, not permission to make unrelated dropdowns full width.
- A managed stacked field may place its dropdown on the line beneath its title
  and help text, filling the space up to a trailing management icon. The
  dropdown changes the selection in place; the icon alone opens the selected
  item's editor or the broader management picker. Memory Assistant Advanced
  Settings uses this arrangement for Endpoint and Model.
- Layout containers may differ to support a trailing edit action or other
  approved screen structure. Those differences are placement only; the control
  must still inherit the canonical dropdown appearance and behavior.
- The profile-image gallery filter is a compact, fixed-width exception. Use
  `Widget.App.Dropdown.GalleryFilter` so its floating `Filter` label may remain
  inside the outline while its faint 1dp box, background, text, V chevron, and
  disabled colors use the canonical dropdown theme roles. Preserve the
  gallery's approved width; do not expand this filter to fill its row. The same
  shared gallery layout serves Default AI Avatar, Default Personal Avatar, and
  Avatar Image Gallery, so this variant must not be copied into separate
  screen-specific styles.

#### Open control

The anchor and its option list read as one continuous outlined rectangle:

- while open, remove the anchor's bottom stroke and bottom corner rounding;
- attach the option list directly beneath the anchor with no visual gap;
- continue the same 1dp border down the menu's left and right sides;
- draw the bottom stroke and bottom corners only beneath the final option;
- do not draw borders or divider lines between individual options;
- give options the same background as the closed control;
- keep the currently selected value in the anchor as the top option, render it
  with slightly bolder text and no background highlight, and do not repeat it
  in the attached option list or treat it as a field label;
- keep every option on one line; ellipsize only when the available row width is
  genuinely too narrow;
- provide no ripple, pressed color, highlight flash, or other touch feedback on
  menu options.

#### Disabled control

Keep the same size, border shape, and background so disabling a field never
shifts the layout. Mute the value text, chevron, and border through canonical
disabled theme roles. A disabled control is not clickable and provides no touch
feedback.

#### Theme contract

Dropdown border, background, value/chevron, label, and disabled colors are
semantic theme roles. Every base theme and every palette overlay must define
them. Dropdown drawables and styles resolve only those roles; layouts and Kotlin
must not supply local dropdown colors. This is what allows a palette to restyle
every closed dropdown and open menu without editing individual screens.

#### Dropdown with a trailing gear

When a dropdown chooses an item that can also be opened to read or edit, a
gear may follow it on the same line: `Widget.App.Dropdown.TrailingGear` (a
borderless `ic_settings` icon, `dropdown_trailing_gear_gap` after the
dropdown, flush with the line's end). The dropdown only selects; the gear
alone opens the selected item. In a page row the dropdown is
`Widget.App.Dropdown.CanonicalValue.Trailing.Fill` after its label; inside a
pop-up the line is `Widget.App.Dialog.DropdownLine` (inset like the pop-up's
message, `dialog_dropdown_line_gap` above it) holding
`Widget.App.Dropdown.CanonicalValue.Fill`. Current users: Chat Outline's
Outline Prompt line and its Redo This Outline pop-up.

#### Selected model picker card

`Widget.App.ModelPicker.Card` draws `bg_saved_model_card`. Every card, selected
or not, uses the `colorSurfaceContainerHigh` fill. The selected (activated)
card adds only a dashed outline, like a coupon's cut line, in the Quick Settings
outline color (`colorOutlineVariant`). Its thickness, dash and gap are the chat Selection Mode outline's
(`chat_selection_outline_width`, `chat_selection_outline_dash_length` and
`chat_selection_outline_dash_gap`, owner direction), so both cut lines share one
pattern.

#### Compact provider dropdown in a model picker card

`Widget.App.ModelPicker.SubtitleLine` holds a saved model card's subtitle:
`Widget.App.ModelPicker.SubtitleText` for "API profile ·" and, when the card
has providers to choose from, `Widget.App.ModelPicker.ProviderDropdown` for the
provider (owner request, Nov 7 2026). The compact dropdown keeps the
subtitle's own text size and color and adds the small V chevron
(`ic_chevron_down_compact`), with no border or box, so the card keeps its
height. It opens the shared `AppDropdown` menu. When there is nothing to
choose, the same line shows the provider as plain `SubtitleText`. Favorites
cards list the model's favorite providers; Recent cards list the last five
providers used with the model.

#### Search pill (dropdown joined to a search field)

`Widget.App.SearchPill` joins a search scope dropdown and its search field in
one fully rounded outline (`bg_search_pill`, `?attr/colorOutline`), every part
the same height (`search_pill_height`) by owner request (Nov 14 2026). It is
the one place a dropdown is drawn this way. Inside it, in order:
`Widget.App.SearchPill.Scope` (the dropdown's value and chevron in the
dropdown text color, no box of its own; it opens the shared `AppDropdown`
menu), `Widget.App.SearchPill.Divider` (a thin vertical line), then
`Widget.App.SearchPill.Icon` and `Widget.App.SearchPill.Field`. When there is
no scope to choose, the code hides the scope and the divider together and the
pill holds only the search. Sizes live in `search_pill_*`. Current user: the
full model list's Model/Provider search (`view_model_browser_controls.xml`). The scope opens with
`AppDropdown.show(..., outlineAnchor = false)` so opening and closing never
replace its background with a dropdown box.

#### Font previews in a dropdown

`AppDropdown.show(..., optionTypeface = ...)` renders each option in its own typeface, so a font picker previews every font. Omitting it keeps the shared option typography, so no other dropdown changes. The screen may also set the closed control's typeface to the chosen font. Current example: Name Style's Font dropdown.

### Summoning Circle placement

`Widget.App.QuickTile.Label`

`Widget.App.QuickTile.Value`

`Widget.App.QuickTile.EditButton`

`Widget.App.QuickSettings.Segment.Top`

`Widget.App.QuickSettings.Segment.Middle`

`Widget.App.QuickSettings.Segment.Bottom`

`Widget.App.QuickSettings.Segment.Standalone`

The Summoning Circle has an approved separate edit button that opens the manager
for that category. Its label, dropdown, and edit button therefore need local
layout constraints, but this is not a separate dropdown design.

`Widget.App.QuickTile.Label` and `Widget.App.QuickTile.Value` must inherit the
canonical `Widget.App.Dropdown` label and value appearance. They may contain
only placement differences required by the edit-button column. Never duplicate
or override dropdown colors, border, background, height, internal padding,
chevron, sizing rules, open-state behavior, disabled treatment, or touch
feedback in the QuickTile family.

Every Quick Settings group follows the connected structure established by the
Companion / Glamour / Activation / System Prompt block. The first visible row
uses `Segment.Top`, internal rows use `Segment.Middle`, and the last row uses
`Segment.Bottom`. A separate outlined card uses `Segment.Standalone`. These
styles and their shared drawables own the surface, outline, corner geometry,
horizontal margins, vertical padding, and gaps. Do not put a local background,
background tint, border color, corner size, or copied segment spacing into a
Quick Settings layout or its Kotlin controller.

The segment fill is `?attr/colorSurfaceContainerHigh`, the neutral elevated
surface role, for every group and the standalone card (owner correction,
Oct 8 2026). Do not use `colorSecondaryContainer`: that accent role produced
the unwanted olive-green backgrounds when the connected groups were redone.
Keep the fill in the shared segment drawables; do not restore the old
per-view Kotlin surface tints or hardcode a blue for one palette.

The current vertical order is intentional: identity and character choices;
this chat's Always Speak Responses, a self-contained `Segment.Standalone`
toggle (owner ruling, Oct 9 2026; it becomes a connected group if more rows
join it); model/provider/endpoint routing; memory controls; independent roleplay context;
this chat's Experimental Mode, a self-contained `Segment.Standalone` toggle
(owner ruling, Nov 10 2026);
the summarizer and its Summary, Compaction, and Image prompts (owner ruling,
Oct 3 2026); generation parameters; Logit Bias and Seed; usage/cost; Save to Profile. Keep
that order unless the owner explicitly changes it.

A Quick Settings switch with a title and subtext (Experimental Mode) uses
`Widget.App.QuickSettings.ToggleRow` holding `Widget.App.Row.TextColumn`
with `Widget.App.QuickSettings.ToggleRow.Title` (the same look as the other
Quick Settings labels) and `Widget.App.Row.Subtitle`, then
`Widget.App.QuickSettings.Switch`. The row's start inset is
`quick_settings_segment_padding_horizontal`.

The Lorebooks segment may expand internally. While lorebooks are enabled, its
centered **Add Lorebook** action is always available. That action opens a pure
selection list: rows select books and do not expose edit/open actions. Books
added there are temporary chat-level specialty books; they never change the
selected companion's permanent links. Do not impose an arbitrary book-count
maximum.

When the selected companion has multiple available books—or the chat has added
a specialty book—the segment contains one regular-sized heading and one
switch-and-gear row for the companion's default book, that companion's linked
books, and the chat's added books only. Every row starts on when first added;
the switch controls use in this chat and the gear opens that exact book. Those
rows remain inside the Lorebooks segment and never receive separate segment
backgrounds. With only the companion's default/core book, no redundant toggle
list is shown, but Add Lorebook remains visible. Turning the master Lorebooks
switch off hides both the list and Add Lorebook.

## Voice Browser

The full-screen Voice Browser composes the existing `Widget.App.ActionBar`,
`Widget.App.Dropdown.CanonicalLabel`/`.CanonicalValue`, `Widget.App.Section.*`,
and `Widget.App.Row.*` families. Its provider and metadata filters use the
canonical dropdown behavior; no provider owns a separate selector layout.

The few controls unique to browsing voices use one documented family:

- `Widget.App.VoiceBrowser.Segment` — the equal-width All / On-device / Network
  single-choice group. Checked and unchecked colors come from theme roles via
  `voice_browser_segment_*` state lists.
- `Widget.App.VoiceBrowser.Row` — the selectable voice row container and its
  minimum accessible height.
- `Widget.App.VoiceBrowser.SelectedIcon` — the independent selected-state mark.
- `Widget.App.VoiceBrowser.Action` — the independent 56dp Preview or Download
  action target. Selection never replaces or absorbs this control.
- `Widget.App.VoiceBrowser.Remove` — the small X shown immediately before
  Preview only on a manually saved Voice ID row. Every other row keeps it
  `gone`, so ordinary rows are unchanged and Preview stays at the right edge.

The manual Voice ID entry (shown only for an API source with no usable voice
list) is the standard label-above-box field with an `AppButton.Primary.Inline`
Add action beside the box, placed below the long-press hint and above Voices.

These styles deliberately contain no screenshot-derived literal colors. New
provider metadata may add canonical dropdown fields without adding another
Voice Browser style or provider-specific screen.

## Provider chart

`Widget.App.Chart.Row`

`Widget.App.Chart.HeaderCell`

`Widget.App.Chart.Cell`

Use for the horizontally scrollable provider table on the Choose Provider screen (and any future tabular data chart).

Composition:

1. a `HorizontalScrollView` holding a vertical `LinearLayout`;
2. one `Chart.Row` of `Chart.HeaderCell` views for the column labels;
3. one `Chart.Row` per data row of `Chart.Cell` views, built in code.

The header and data rows must take their cell widths from one shared column table in the owning activity so the columns stay aligned. Values render in the default text color (`appTextColor`); unknown values render as `?`. The chart is theme-ready: all colors resolve through theme attributes, so per-column value colors can be added later by extending the cell styles, not by hardcoding colors in code.

A provider the user marked Favorite uses `Widget.App.Chart.Cell.Favorite`
for every cell on its line (`appTitleTextColor`), so the line stands out
without changing its height. When the model is a favorite, each line starts
(after the Only/Preferred control) with `Widget.App.Chart.RowMenu`, a ⋮ icon
sized by `provider_chart_menu_width` / `provider_chart_menu_height`, whose
`CompactActionPopup` offers Make Favorite or Unfavorite.

The Ignore control at a row's end uses `bg_ignore_square_off` / `bg_ignore_square_on` with `ic_ignore_x`, tinted at runtime via `appSubtleTextColor` (unmarked) and `colorError`/`colorOnError` (marked).

## Plain checkbox option row

`Widget.App.CheckOption.Row`

`Widget.App.CheckOption.Label`

Use for a checkbox option where the whole line is the tap target but must read as a normal line of text — no background, no tile or button look (owner spec, Aug 2 2026; first use: the provider Filters panel's capability checkboxes).

Distinct from `Widget.App.Row.Toggle`, which is a switch row with a subtitle.

## Stacked single-choice radio row

`Widget.App.Row.Radio`

Use for a stacked, single-choice list of options shown as radio buttons on a
settings screen — the whole row is a tappable `RadioButton` whose label matches
the shared row-title typography (16sp, `appRowTitleColor`) and whose control
tint resolves from the theme (`colorPrimary`). Put the `RadioButton`s directly
in a vertical `RadioGroup` so it manages single-selection; the group supplies
the horizontal padding that aligns the rows with the screen's other rows. All
size, color, and geometry live in the style, never in the layout or Kotlin.
First use: the Voice Input engine choice on Voice & Speech.

`Widget.App.Row.RadioGroup` is that vertical group; it adds no inset of its
own, so the page content's gutter aligns it with the screen's other rows.

This is for a persistent on-screen choice. It is not the "checked tile"
pick-list (`Widget.App.PickList.Row`) used inside a Select pop-up, and it is
not the equal-width horizontal segmented control
(`Widget.App.VoiceBrowser.Segment`).

### Radio row states and trailing controls

Approved October 9 2026 for the Voice Input choice:

- `Widget.App.Row.Radio.Flaggable` — an option that can be selected before it
  is usable. Code sets only `isActivated`; while activated, the label takes
  the theme's error color (`@color/row_radio_flag_text`).
- `Widget.App.Row.Radio.Unavailable` — an option this device cannot use: red
  label and a red X in place of the radio circle, so rows stay aligned. The
  instance is disabled.
- `Widget.App.Row.TrailingStatus.Error` — a short red status word at the
  row's end, where its gear would sit (for example "Unavailable").
- `Widget.App.Row.Cog` — the trailing settings gear that opens the option's
  own screen without selecting it. While the option is flagged, an
  `AppButton.Primary.Inline` action (Install, Set Up) replaces the gear.

## List tools line

`Widget.App.ListTools.*` is the memory browser's line under the header (owner design, Nov 3 2026): `Container` (the line plus the pending-count line beneath, aligned left), `Row`, `Action` (the search icon, which opens and closes the search field, and the filter-menu kebab; both on the borderless `Widget.App.QuickTile.EditButton` icon style), `Spacer` (keeps the view dropdown on the left and the search/filter icons on the right), and `FilteredIcon` (the Material `filter_list` icon, shown directly after the view dropdown, `list_tools_filtered_icon_gap` from it, only while a filter narrows the current view). Sizes live in `list_tools_*` dimensions. `ViewSelector` is the view dropdown (memory plan Phase 2: Memories, Pending, Archived): a standalone canonical dropdown (`Widget.App.Dropdown.CanonicalValue`, placement only) sized to its longest view with `AppDropdown.sizeToOptions` and opened with `AppDropdown.show`; it is hidden when a screen offers only one view, as when choosing memories to attach. `PendingCount` is the count line beneath.

## Chat composer host and surface

### Chat composer host and surface

Use:

- `Widget.App.Chat.ComposerHost` on the outer bottom composer host. It keeps the space behind the floating oblong transparent.
- `Widget.App.Chat.ComposerSurface` on the live composer surface. It uses `@drawable/bubble_in`, so the editor and its controls resolve the same app-owned theme surface as the incoming AI bubble.
- `Widget.App.Chat.ComposerAction` on bare primary composer actions such as Add and the conditional conversation-tools gear. It owns their 48dp geometry, transparent background, centered icon, and theme-resolved tint.
- `Widget.App.Chat.ComposerAction.Includes` on the persistent Includes paperclip. It is a bare composer action (icon only, no background). While Chat Settings' Highlight Icon for Full Size Attachments is on and any sent image or document is still full size, code sets only the view's activated state, and `bg_chat_composer_includes_action` draws a thin ring around the icon in `?attr/colorPrimary`, the same color as settings section titles. Ring width and inset live in `chat_composer_includes_highlight_*` dimensions.
- `Widget.App.Chat.ComposerContentToggle` on both Expand Content and Collapse Content. It owns their 48dp icon-button geometry, transparent background, centered icon, and theme-resolved tint. The layout owns only their different placement and visibility. Do not replace this background in Kotlin, including legacy theme handling.

The initial empty composer keeps the one-row editor between the bottom controls. Focusing it moves that same editor above the controls and allows natural growth up to eight lines. The expand control is shown only for an active non-empty draft; expanded mode uses the bounded space below the app header and the collapse control restores the previous mode. In expanded mode the text starts on the line below the Collapse Content icon in the upper-right corner, never under it; the gap is taken from that icon's own placement and size. Keep the controls in this order: Add, conditional conversation tools, conditional persistent Includes, Expand content, microphone, Send.

While the chat's Experimental Mode is on, the empty editor's "Message" placeholder starts with the Lucide atom icon (owner ruling, Nov 10 2026). The icon is part of the placeholder only: it is sized to the editor's own text size and takes the placeholder's color, and it never changes the editor's line height, the composer's size, or the control row. It is not a button; the mode is turned off from Quick Settings.

Do not assign phone/dynamic-system colors or a second local composer palette in XML or Kotlin. The host remains transparent and the surface resolves through the shared drawable/theme roles.

### Chat action pop-ups

Use the complete `Widget.App.Chat.ActionMenu.*` family for the labeled action pop-ups above the composer:

- `Popup` for placement and elevation;
- `Card` and `Surface` for the rounded transparent/blurred container;
- `Content` for the vertical action stack;
- `Row`, `Icon`, and `Label` for every available action.

Camera/Image/Document and the conditional Compact/Create Image menu share this family. Availability and click behavior remain in the owning chat screen; appearance must not be restated or recolored there.

Their shared runtime blur radius is `@dimen/chat_action_menu_blur_radius`; keep it centralized with this family rather than placing a numeric radius in `ChatActivity`.

### Chat background-work icon and popover

`Widget.App.Chat.HeaderAction.Activity` is the Material Symbols
`manufacturing` icon (`ic_manufacturing`) on the chat header's left, directly
after the drawer icon (owner design, Nov 18 2026). It shows while a memory
scan or summarizing runs, and in every open chat while a memory scan is
paused (Stage 6A). It is the glyph alone on a clear background
(borderless ripple only), tinted with the chat title's color
(`?attr/appTitleTextColor`) instead of the header actions' `colorPrimary`
(owner ruling, Nov 18 2026). The right-side actions keep their places.

Tapping it opens the popover, `layout/view_chat_activity_popover.xml`: a
`PopupWindow` below the header holding `Widget.App.Chat.ActivityPopover.Holder`
(transparent, full width) and `Widget.App.Chat.ActivityPopover` (the rounded
`bg_chat_activity_popover` surface across the message bubbles' area, from
`chat_message_speaker_inset` to `chat_message_ai_right_inset`). Each activity
is one centered `Widget.App.Chat.ActivityPopover.Line`, except the memory
scan's line, which is a `Widget.App.Chat.ActivityPopover.Row`: its
`Widget.App.Chat.ActivityPopover.Row.Text` on the left and its Pause or Resume
button (`Widget.App.Chat.ActivityPopover.Row.Action`, a label-sized
`AppButton.Primary.Inline` with `chat_activity_popover_row_gap` before it) on
the right. The gap between lines is `divider_chat_activity_popover`, so it
appears only between lines that show. It closes on a tap elsewhere, follows
progress while open, and closes with the icon when the work ends. Sizes live
in `chat_activity_popover_*` dimensions. Owner: `ui.chat.ChatBackgroundActivity`.

### Chat conversation-indexing icon

The conversation-indexing icon (G.16a; Owner, Nov 24 2026, Step 12) is the
Material Symbols `sync` icon (`ic_sync`) in the same
`Widget.App.Chat.HeaderAction.Activity` style as the background-work icon,
directly after it, or after the drawer icon when that one is hidden. It shows
only while conversation indexing catches up or is paused by the user. While
indexing runs it turns, one full turn every `chat_indexing_icon_turn_ms`;
paused, or with the phone's animations off, it is still. Tapping it opens the
Indexing Conversations progress pop-up (Progress pop-up, above). Owner:
`ui.conversationindex.ConversationIndexingIcon`.

### Error log chat links

A chat named in an error log entry is a tappable link that opens that chat
(owner design, Nov 18 2026). The entry stores the chat as
`"Chat name" [chat:ID]`; `ErrorLogChatLinks` shows only the quoted name, as a
`ClickableSpan` in the log text view's own theme link color. Nothing about its
look is set in code. A chat deleted since is not opened.

### Chat message action icons

`Widget.App.Chat.MessageAction` is one icon in a message's action row (Copy,
Edit, More, and the rest): `chat_message_action_size` square, spaced by
`chat_message_action_gap`, glyph only. It sets no tint and no background; the
chat adapter colors every action icon with the bubble's foreground in one
place, so the icons contrast with any bubble. The row sits in the bottom corner
opposite the speaker's name.

### Chat bookmarks

Icons on the chat screen (the bookmark bar, Chat Bookmarks and anything else
inflated by the chat) set their picture with `android:src`. The chat screen
is a plain `FragmentActivity`, which ignores `app:srcCompat`, so an icon given
only `app:srcCompat` shows nothing there (`ChatBookmarkLayoutTest`).

The bookmark bar (`view_bookmark_navigation.xml`) uses `Widget.App.Bookmark.*`.
Its counter (`Widget.App.Bookmark.Counter`) is a tap target that opens Chat
Bookmarks: at least `bookmark_action_size` tall, padded by
`bookmark_counter_padding_horizontal`, with the standard ripple.

**Bookmark titles and notes pop-up** (`dialog_bookmark_details.xml`): a
`Widget.App.BookmarkDetails.Frame` holding a `Widget.App.BookmarkDetails.Content`
column with a `Widget.App.Field.Label` (Title), a one-line
`Widget.App.BookmarkDetails.TitleField` whose dimmed hint is the default
title, a `Widget.App.Field.Label.AfterRow` (Notes) and a
`Widget.App.BookmarkDetails.NotesField` box of `bookmark_details_notes_lines`
lines that scrolls past that, then the shared cancel-first two-action row.
The read-only pop-up shown by tapping a message's bookmark star is a standard
dialog: the title as its title, the notes as its message, and one centered
**Edit** button (`dialog_single_action.xml`); tapping outside closes it.

**Chat Bookmarks page** (`view_chat_bookmarks.xml`): a full page laid over the
chat (`Widget.App.ChatBookmarks.Page`) with the header with one trailing
action icon (Back, `Title.NearBack`, the Save disc with `SaveIconFlash`), its
header colored by `ScreenChrome.applyHeader`. Below it a
`Widget.App.ChatBookmarks.Scroll` holds the `Widget.App.ChatBookmarks.List`
of entries (`view_chat_bookmark_entry.xml`): a `Widget.App.ChatBookmarks.Row`
with the bookmark icon (`Widget.App.ChatBookmarks.Icon`), the editable title
(`Widget.App.ChatBookmarks.TitleField`) and the Go to Bookmark button
(`Widget.App.Bookmark.Action`, `ic_bookmark_double_arrow_right`), then the
notes box (`Widget.App.ChatBookmarks.NotesField`, at least
`chat_bookmarks_notes_min_lines` lines, growing with the text). Each entry
(`Widget.App.ChatBookmarks.Entry`) ends with `chat_bookmarks_entry_gap`, one
blank line before the next title. Spacing lives in `chat_bookmarks_*`.

### Chat Jump to Top / Bottom

`view_chat_jump_buttons.xml` lays a narrow rail (`Widget.App.Chat.JumpRail`)
over the message list's side margin, from the top of the message area to its
bottom, so it follows the message area when the keyboard opens. It holds two
tiny arrows (Material Symbols `keyboard_double_arrow_up` / `_down`):
`Widget.App.Chat.JumpButton.Top` at the top and `.Bottom` at the bottom. Each
is exactly as wide as the narrowest bubble margin (`chat_jump_rail_width`), with
a small centered icon (`chat_jump_icon_size`), so it touches neither a bubble nor
the screen edge. The rail draws above message rows (portraits pass under it)
and above the floating Includes strip (`chat_jump_rail_elevation`). The arrows
use the chat icons' accent, `colorPrimary`, slightly subdued
(`chat_jump_tint`, `chat_jump_icon_alpha`); there is no background, only the
borderless ripple. Chat Settings' Show Chat Scrolling Navigation (on by
default) turns the rail on or off, and its Left Side / Right Side choice
(default Right Side) places it in the left or right margin.

### Chat Selection Mode

`Widget.App.Chat.SelectionBar.*` is the Selection Mode area beneath the chat
header (`view_chat_selection_bar.xml`): `SelectionBar` is the rounded surface
in the header's own color (`bg_chat_header_rounded`), `Count` the bold
"N Selected" line, `Hint` the small explanation beneath it (inherits
`Widget.App.Row.Subtitle`), and `Action` the Copy, Share, Delete, Export
(Material Symbols `file_save`) and more-options icons (borderless, inherits
`Widget.App.QuickTile.EditButton`). `Action` tints through
`chat_selection_action_tint`, which fades an icon while it is turned off;
Copy, Share, Delete and Export are off while nothing is selected. Sizes live
in `chat_selection_*` dimensions. The header itself does not change in
Selection Mode.

`bg_chat_selection_outline` is the dashed cut-line outline drawn around each
selected message's bubble area, whether or not bubbles are shown. It replaces
the old background highlight. Its color is `?attr/colorPrimary`; its width,
dash, gap and corner live in `chat_selection_outline_*` dimensions, and
`chat_selection_outline_offset` keeps it clear of the bubble's edge.

### Chat message text highlighting

Highlighting words inside chat message text (and the Thinking text) is drawn by
the chat itself (`ui.chat.MessageTextHighlight`), so the chat can keep
scrolling while a handle is held near its top or bottom edge. It takes every
part of its look from Android's own highlighting, so it matches the rest of
the app and follows the theme: the highlight color is the text view's
`highlightColor` (`?android:attr/textColorHighlight`), the handles are the
theme's `textSelectHandleLeft` / `textSelectHandleRight`, the magnifier is
Android's `Magnifier`, and the pop-up is Android's floating text pop-up
(Copy, Share, Select All and other apps' text actions). Behavior sizes live in
`chat_text_highlight_*` dimensions: the edge area that starts scrolling, the
fastest scrolling speed (per second), and the handles' minimum touch size.
Nothing about its appearance is set in code.

### Manual compaction marker

`Widget.App.Chat.CompactionMarker` is the centered **Compacted** title between message units. It inherits the shared section-title typography and owns its spacing and alignment. Both user and assistant row layouts carry the same normally hidden marker slot; the adapter shows exactly one slot at the persisted manual boundary without inserting a synthetic conversation message.

### Result notices

`Widget.App.ResultNotice.Holder` holds a group of
`Widget.App.ResultNotice` lines: one sentence each about what happened to a
named item in the last run, in the screen's title text color, as a tappable
line that opens where the details are. Sizes live in `result_notice_*`
dimensions. First user: the Memory Scanner Tool's damaged-chat results
(Stage 6A), each opening the Damaged Chat Log.
`Widget.App.ResultNotice.Static` is the same line when it opens nothing
(the Memory Scanner Tool's rescan notices).

### Failure detail text

`Widget.App.FailureDetail` is the small italic accent-colored text that shows a failure's cause and provider details: the status marker under a failed or incomplete assistant reply, and the details at the bottom of the Condense/Reduce result pop-up. It owns color, size and style only; each layout keeps its own spacing.

## Chat Thinking disclosure

Use the complete `Widget.App.Chat.Thinking.*` family for the provider-supplied Thinking disclosure on assistant replies:

- `Container` for the disclosure block;
- `Header` for the tappable label/chevron row;
- `Label` for the bold Thinking label;
- `Chevron` for its outline expand/collapse glyph;
- `Body` for the selectable reasoning text.

The family owns the component's size, spacing, typography, default theme colors, and borderless header interaction. Message layouts must not repeat those attributes inline. `ChatAdapter` may recolor the label, body, and chevron together through its single bubble-foreground path so they retain contrast when bubble appearance changes; that path resolves semantic theme attributes rather than fixed palette colors. Expanded/collapsed rotation and visibility remain behavior owned by `ChatAdapter`.

## Attached-document strip

`Widget.App.Include.Container`

Use for the attachment tile above the chat message box. Its
`bg_attachment_tile` background uses the canonical
`@dimen/button_corner_radius` (4dp), matching the app's semi-square buttons.
Use the same background for the pending image preview.

Use these pieces in order for each attachment shown above the chat message box:

1. `Widget.App.Include.Row`
2. `Widget.App.Include.Label`
3. `Widget.App.Include.Icon`
4. `Widget.App.Include.Name`
5. `Widget.App.Include.Weight`
6. `Widget.App.Include.Action`

The composer strip contains unsent attachments only. Its action is a direct X
whose only action is Remove. Sent attachments move to
`view_include_summary_item.xml`, where the three-dots menu exposes post-send
actions and a direct X removes that individual image or document. Sent-row
text and actions follow the message foreground so they remain readable inside
the bubble. Removed items retain their original row with `(removed)` after the
filename; their removal controls are hidden. Removal confirmation uses
`App.MaterialAlertDialog` with a title, explanatory message, and
`dialog_two_actions_cancel_first.xml` labeled Cancel and Okay. Do not offer Condense, Reduce to Text Only, or Edit in the composer.

When at least one pending item is a document, the strip shows the persistent
document-cost helper above the rows. It uses `Widget.App.Include.Notice` with
the strip's 12dp leading inset; image-only pending state does not show it.

Use `Widget.App.Include.Notice` for persistent explanatory or size-warning text beneath the row.

Shared layouts:

- `layout/view_include_row.xml`
- `layout/view_include_collapsed.xml`
- `layout/view_include_summary.xml`
- `layout/view_include_summary_item.xml`
- `layout/dialog_include_condense_hint.xml`
- `layout/dialog_include_condense_progress.xml`

Do not assign an id to an XML `<include>` tag that includes these layouts. Android replaces the included root id with the `<include>` id, which breaks code expecting the root's original id.

## Usage & Cost cards

`Widget.App.Usage.SectionPill`, `Widget.App.Usage.ModelCard`,
`Widget.App.Usage.ModelHeader`, `Widget.App.Usage.ModelHeaderRow`,
`Widget.App.Usage.ModelName`, `Widget.App.Usage.ModelTotal`,
`Widget.App.Usage.ModelMeta`, `Widget.App.Usage.ModelFunctions`,
`Widget.App.Usage.ProviderGap`, `Widget.App.Usage.Stack`

Screen frame: `Widget.App.Usage.Header`, `HeaderBar`, `HeaderTitle`,
`Scroll`, `Content`, `TotalBlock`, `TotalLabel`, `TotalCost`, `TotalMeta`,
`Sections`. Only the header bar stays fixed; the conversation total block
scrolls with the sections (owner ruling, Oct 9 2026). `TotalLabelRow` centers
"Conversation Total" and its information button as one unit.

The screen header must inherit `Widget.App.ActionBar` and its shared title/back
button styles, with `ScreenChrome.apply` supplying the same header chrome as
Settings. Do not override it with a Usage-specific accent background or title
color. Conversation total spacing uses `usage_total_top_gap` and
`usage_total_bottom_gap`: move space from below the total to above it, keeping
the summary area's overall height unchanged.

Section title pills alone use a solid `colorSurfaceContainerHigh` fill (the
Quick Settings panel surface), `colorOnSurface` text, and a `colorOutlineVariant`
outline with the shared `quick_settings_segment_stroke_width`. No gradient or
lighter accent-container fill behind these titles. This rule does not change
the separate card-zone color roles described below.

Provider block: `Widget.App.Usage.ProviderHeader`, `ProviderNameColumn`,
`ProviderName`, `ProviderMeta`, `ProviderTotalColumn`, `ProviderTotal`,
`ProviderTotalLabel`; chart `Table`, `TableHeader`, `TableHeaderLabel`,
`TableHeaderQuantity`, `TableHeaderCost`, `TableRow`, `TableLabel`,
`TableQuantity`, `TableCost`, `TableDivider`; `CacheRate`, `CacheRateLabel`,
`CacheRateValue`; pricing footer `PricingFooter`, `PriceFacts`, `PriceFact`,
`PriceFactLabel`, `PriceFactValue`, `PriceCaption`.

Use only on the Usage & Cost screen (owner ruling, October 6 2026).

Every layout on this screen holds structure only (owner ruling, October 7
2026): no size, spacing, text size, color, alignment, or background is written
on a view. Every provider block in every section (Chat, Summarizing, TTS, and
the rest) is built from the same styles, so they always match. Shared
measurements are dimens: `usage_card_corner_radius`, `usage_pill_corner_radius`,
`usage_cache_rate_corner_radius`, `usage_card_padding`,
`usage_quantity_column_width`, `usage_cost_column_width`,
`usage_table_divider_height`.

Composition, top to bottom, per section:

1. one centered `SectionPill` (`view_usage_section_pill.xml`) holding only the
   section title;
2. one `ModelCard` per model (`view_usage_model_section.xml`): the model header
   (`view_usage_model_summary.xml`, rich solid accent surface) with name and total on one
   line, the request count below, and, in Summarizing only, the
   `ModelFunctions` line;
3. inside that card, one provider block per provider
   (`view_usage_provider_block.xml`), separated by a `ProviderGap` that is hidden
   above the first. Only the last provider's pricing footer uses the rounded
   `bg_usage_pricing_footer`; the others use `bg_usage_pricing_footer_inner`.

Chat alone uses `view_usage_chat_table`: retain Usage / Tokens / Cost columns,
show Input tokens as the inclusive total, then indent Cached, Not cached, and
Cache Hit Rate beneath it; Output is a separate top-level row. Indent only the
labels, so token and cost columns stay aligned. Child separators are partial
lines starting at `usage_chat_detail_indent`; group separators span the padded
table. Cache Hit Rate is an ordinary child row with a percentage in the quantity
column and no cost; hide the separate cache pill only in Chat. Preserve the
existing table layouts of all other categories. Use the stored input total and
its known/unknown flags, rather than relabeling uncached input as total input.

Card zones are centrally mapped in `Theme.App` and every palette overlay:
`appUsageModelBackgroundColor` defaults to `colorPrimaryContainer`, with
`appUsageModelTextColor` mapped to `colorOnPrimaryContainer`. Model headers
and Cache Hit Rate use this exact same solid fill and matching text role.
`appUsageProviderBackgroundColor` defaults to `colorSurfaceContainerHigh` for
provider headers. Pricing footers instead share `appUsageModelBackgroundColor`
and `appUsageModelTextColor` with the model headers in every section. These roles provide a richer model zone
against a quieter provider zone without fixing a literal purple or green color.

The model card perimeter and `Widget.App.Usage.ZoneDivider` use
`colorOutlineVariant` and `quick_settings_segment_stroke_width`, matching the
Quick Settings section outlines. Full-width dividers sit below the model header,
below each provider header, and above each provider's pricing footer. Keep them
outside the padded content so they meet the perimeter. The section title pills
also match Quick Settings' solid fill, outline color, and stroke width exactly.

Theme readiness: every color in these styles and in `bg_usage_section_pill`,
`bg_usage_model_header`, `bg_usage_provider_header`, and the two pricing
footers is a theme role (`colorPrimaryContainer`, `colorSecondaryContainer`,
`colorSurfaceContainerHigh`, and so on). Corner radii are dimens. Recoloring
or resizing the screen is a change to these styles, dimens and drawables
only; nothing is colored or sized in code.

## Maintaining this guide

## Conversation mode segmented selector

`Widget.App.ConversationModeSelector`

Use this named style with `ConversationModeSelector` for a mutually exclusive
Chat / Playground choice on an unsaved conversation. Do not recreate its pill,
capsule, text colors, spacing, or animation in an activity layout.

The complete theme/palette mapping is:

- outer pill: `colorSurfaceContainerHigh`;
- selected capsule: `colorSecondaryContainer`;
- selected label: `colorOnSecondaryContainer`;
- unselected label: `colorOnSurfaceVariant`.

Geometry and motion are centralized in
`conversation_mode_selector_*` resources in `dimens.xml` and `integers.xml`.
The custom view owns the sliding/resizing selected capsule and exposes the two
labels as mutually exclusive accessible choices. A host supplies only current
mode, visibility, and a selection listener.

## Segmented pill (sliding one-choice row)

`Widget.App.SegmentedPill` with `org.teslasoft.assistant.ui.widgets.SegmentedPill`
holds a row of `Widget.App.SegmentedPill.Option` words of which exactly one is
chosen. The chosen word sits on a highlight capsule that slides over to the
next word chosen (owner request, Nov 14 2026, in the look of the blank chat's
Chat / Playground selector). The words share the width equally; a hidden word
takes no space and the capsule stays on the chosen visible word.

- track: `bg_segmented_pill` (`colorSurfaceContainerHigh`);
- capsule: `segmentThumbColor` (`colorSecondaryContainer`);
- chosen word: `colorOnSecondaryContainer`; other words:
  `colorOnSurfaceVariant` (`color/segmented_pill_text`).

Sizes live in `segmented_pill_*` and the slide time in
`segmented_pill_animation_ms`. Layouts declare the words; code only calls
`select(word, animate)` and shows or hides words. Each word is announced as a
radio choice. Current user: the full model list's All / New / Free filter
(`Widget.App.ModelPicker.FilterPill`, `view_model_browser_controls.xml`). On
the model picker the capsule and chosen word match the chosen Favorites /
Recent / View All tab (owner direction): `FilterPill` sets `segmentThumbColor`
to `colorPrimaryContainer`, and its words use `Widget.App.ModelPicker.FilterOption`
(`color/model_picker_filter_text`: chosen `colorOnPrimaryContainer`, others
`colorOnSurfaceVariant`).

## Text link

`Widget.App.TextLink` is a full-width line of `colorPrimary` text with no
button box, for an action that should read as a link. After a successful save,
`SaveIconFlash.flashText` turns its words green for the shared success time.
`Widget.App.QuickSettings.TextLink` aligns it with the Quick Settings card
segments. Current users: Save Parameters to Favorite / Recent Model Settings
above Streaming in Quick Settings, the same link above the parameters on
Summarizer Settings and Memory Scanner Tool API, and Reset to Recommended
below them on Memory Scanner Tool API (`Widget.App.PlainParameter.TextLink`).

## Source lines

Read-only labeled lines that say where something came from, one group per
source: `Widget.App.SourceLines` holds the groups, `Widget.App.SourceLines.Group`
is the first group and `Widget.App.SourceLines.Group.Following` each later one
(it adds the gap between sources). Each line is "Label: value" in
`Widget.App.SourceLine`, with the label and its colon in
`TextAppearance.App.SourceLine.Label`. The line that opens the source uses
`Widget.App.SourceLine.Link` (primary-colored text, a full touch-height line,
no button box). A source that cannot be opened reads Deleted or Unavailable in
the plain line style. Spacing and text size live in `source_*`. Current user:
the memory editor's User, Companion, Date, Last Message Date and Source
Conversation lines under Tags.

## Clean Up Models result sections

Each result section on Clean Up Models is a `Widget.App.Section.Title` heading,
a `Widget.App.ModelCleanup.Results` list, a `Widget.App.ModelCleanup.None`
"None" line, and (where items can be deleted) a `Widget.App.ModelCleanup.DeleteAll`
button. Cleared Selected Models lists one `Widget.App.ModelCleanup.ClearedLine`
per cleared job model. Spacing lives in `model_cleanup_*`.

## Plain parameter list

Model parameters shown on an ordinary settings screen are plain: each
`ParameterSectionHeader` title and its control sit on the screen background,
with no card box around them (owner ruling, Nov 8 2026).

- `Widget.App.PlainParameter.Header` on each `ParameterSectionHeader`;
- `Widget.App.PlainParameter.CheckRow` for the Streaming checkbox line (a
  `Widget.App.CheckOption.Row` with the list's inset);
- `SamplingParameterControl` with `Widget.App.SamplingSlider.Container` for
  each sampling value;
- `Widget.App.PlainParameter.TextLink` for a link above the list.

`plain_parameter_inset` matches the slider's own inset, so titles, checkbox
and link line up with the slider. Spacing lives in `plain_parameter_*`.
Current users: Model Settings (the model name uses
`Widget.App.ModelParameters.ModelName`), and the Summarizer's and Memory
Scanner's parameters, which share `layout/view_dedicated_model_parameters.xml`
on Summarizer Settings and Memory Scanner Tool API. Quick Settings keeps its
card segments.

A control that cannot be used yet is faded to `disabled_control_alpha`.

## Compact action popup

Use `CompactActionPopup` for small anchored management menus. It applies
`Widget.App.CompactActionPopup`, which owns the shared surface treatment.
Callers provide only ordered actions and enabled state; they must not set a
screen-local popup background, palette, spacing, or typography. Generated
Image Gallery long-press actions are the reference composition, and the drawer
chat/folder menus reuse the same component.

Keep this file as a current reference, not a development log.

## Flat chat identity row

Use the complete `Widget.App.FlatChatRow*` family with
`layout/view_flat_chat_row.xml` for drawer chat rows and Search results:

- `Widget.App.FlatChatRow` owns the flat, card-free row spacing and touch target;
- `.Title` owns the one-line chat/folder identity;
- `.Metadata` owns optional model, memory-state, and date lines;
- `.Snippet` owns Search's matching-context line only.

The shared layout has optional leading icon, companion-image, pinned-chat overlay,
message-bookmark indicator beside the title,
chevron, metadata, snippet, and date slots. Every adapter bind must reset every
slot. When companion images are disabled the image frame is `GONE`, so the row
reserves no empty column. Folder children add only the centralized
`drawer_nested_indent`; they do not create a second row style.
A pinned chat is marked with the filled bookmark `ic_bookmark_filled`, both as
the leading icon and as the companion-image overlay.

## Name-entry dialog

Use `layout/dialog_name_entry.xml` with `Widget.App.NameEntry.Layout` and
`Widget.App.NameEntry.Field` for simple Add/Rename name dialogs. The family owns
outlined-field geometry, text appearance, padding, and inline error placement.
The dialog host owns the title, current value, validation policy, and cancel-first
actions. Add Folder and Rename Folder must use this one composition.

## Name Style

The header uses `Widget.App.ActionBar` and `ScreenChrome`. Dropdowns remain
available in any order. Before a name is chosen, typography edits stay in an
unassigned preview draft; the Name dropdown can list names grouped by Type.
Each selected name keeps its own draft. Nothing writes to preferences or the
identity store until Save. The centered fixed-bottom `NameStyle.SaveButton`
inherits `AppButton.Primary`; back navigation offers saving all assigned drafts,
discarding, or keeping editing. Unassigned edits require selecting a name first.
Drafts and selection survive activity recreation through saved instance state.

`Widget.App.NameStyle.SavedPanel` sits directly below Name and stays visible
before selection. Its fill and outline match Quick Settings
(`colorSurfaceContainerHigh`, `colorOutlineVariant`,
`quick_settings_segment_stroke_width`); its corners use the same
`dropdown_corner_radius` as the dropdowns. `NameStyle.SavedValues` uses normal
body text and shows the last saved values, not the preview draft. It reserves
no blank lines: the box is as tall as its text plus the button (owner ruling,
Oct 9 2026). Labels are Default Companion Style, Default User Style, and
Custom Settings. Companions inherit the companion default; Glamour and
Roleplay inherit the user default. For custom settings, also show the
matching default values for comparison.

`NameStyle.RestoreOriginal`, labeled **Restore Original Style**, is a normal
label-sized primary button centered at the bottom of the saved-style box
(`AppButton.Primary.Inline.Centered`; owner ruling, Oct 9 2026, replacing the
earlier text-only treatment). It has no confirmation popup. Clicking restores
the selected name's last saved overrides into its draft and preview; empty
overrides retain true inheritance from the appropriate default. It does not
save, reset to factory values, or replace custom saved settings with defaults.
Before a name is selected, the button's space is kept but the button is
hidden.

`Widget.App.NameStyle.Preview` is the centered live preview under the controls.
Typography comes from `ChatNameStyle.apply`, the same resolver used by chat.
All placement, text appearance, shapes, and spacing belong to XML styles/dimens.

## Chat Signature Style

One shared section, `layout/view_chat_signature.xml` driven by
`ChatSignatureSection` (`org.teslasoft.assistant.ui.util`), used on Edit
Companion (under Companion Name), Edit Glamour (under Display Name), and the
Roleplay Character card (under Name, above Species; hidden for party members).
Owner rulings, Oct 9 2026. Do not copy its XML into a screen; include it and
set only the include's width and placement.

In order: the **Chat Signature Style** heading (`Widget.App.Section.Title`);
the name centered in `Widget.App.Signature.Preview`; and the **Change Chat
Name Style** button, `Widget.App.Signature.ChangeButton`, a label-sized
primary button centered on the screen (`AppButton.Primary.Inline.Centered`).
The preview inherits `Widget.App.NameStyle.Preview`; its typography comes from
`ChatNameStyle.apply` with that identity's saved Name Style override over the
right default (companion default for companions, user default for Glamours
and Roleplay Characters) — exactly what chat shows. The preview text is the
name chat shows: the Companion Name, the Glamour's Display Name (not its
Name), or the Roleplay Character's Name. The button opens Name Style with
that identity already chosen; back returns to the editor. Name Style lists
only saved identities, so the button is hidden until the identity has been
saved once; the heading and preview always show. Editors have no
font or size controls of their own, and saving an editor never rewrites the
Name Style override. Spacing lives in `signature_gap` and `signature_host_inset`.

## Edit Companion: linked lorebooks

Each linked (additional) lorebook is a `Widget.App.CompanionEditor.LoreBookCard`:
the Quick Settings standalone segment surface and outline
(`bg_quick_settings_segment_standalone`: `colorSurfaceContainerHigh` fill,
`colorOutlineVariant` stroke). Never use `colorSecondaryContainer` or the
device accent for this card. The book name uses `LoreBookName` (normal app
text color, bold); the count/tag/description line uses `LoreBookDetails`
(the shared row subtitle color). The gear, unlink, and delete actions use
`LoreBookAction`, a bare borderless icon inheriting `Widget.App.QuickTile.EditButton`
(no background shape). Spacing lives in the `companion_editor_*` and
`companion_lorebook_*` dimens.

The activation prompt and core lorebook dropdowns on Edit Companion use `Widget.App.CompanionEditor.LinkedFieldRow` and `Widget.App.Dropdown.CanonicalValue.Fill`, followed by the existing `Widget.App.Row.Cog` gear. The gear opens the selected item's editor with the shared right-edge motion; returning keeps the companion's pending edits. Gears are disabled when no existing item is selected. These shortcuts do not save the companion profile.

## Message Details popup

The ⓘ message action opens `layout/view_details_popup.xml`:
`Widget.App.MessageDetails.Popup` (rounded dialog surface), with bare values in
`MessageDetails.FirstValue` / `MessageDetails.Value` and the empty line in
`MessageDetails.Empty`. The box is as wide as its longest line plus its
padding, with no minimum width (owner ruling, Oct 9 2026). Token values use
Title Case: "1,234 Tokens", "512 Reasoning Tokens". With Appearance → Show
User Tokens on, the user's own text messages show "About 42 Tokens", counted on
the device because no service reports one message's tokens (owner ruling,
Oct 9 2026).

## Search status

`Widget.App.Search.Status` is the centered subordinate status text used for
preparing, incomplete, unavailable, and empty Search states. It resolves through
the shared subtle-text theme role and must not carry query text or snippets.

## Drawer surface

`Widget.App.DrawerSurface` gives the drawer its opaque surface
(`?attr/colorSurface`). The drawer panel uses it, and so does the locked
Folders container that Lock Folder Location holds at the top of the list, so the
chats scrolling beneath that container never show through. Anything else drawn over
the drawer's scrolling list uses this style rather than its own background.

The locked container uses the same flat rows as the unlocked hierarchy. Its
heading stays visible. It grows to show every chat of each expanded folder;
only when that is taller than the whole middle list area do its folders and
chats scroll in their own RecyclerView. A matching space in the main list keeps the first main chat reachable
below it. This is a layout relationship, not a new visual style. With locking
off the original single scrolling hierarchy is used unchanged.

## Drawer bottom actions

`Widget.App.DrawerBottomAction` is the drawer's fixed-bottom action. Three of
them sit across one row — Settings, New Folder, New Chat — each taking an equal
share of the drawer width.

It inherits `Widget.App.FlatChatRow.Title`, so all three read at the same size
as the single Settings action the drawer used before, and it supplies the equal
weight, centred gravity, single line, and the shared selectable-item touch
feedback. These actions are deliberately text-only; do not add a start drawable
or any other icon to them.

Use it only for the drawer's fixed-bottom row. A full-width bottom row is what
makes three equal actions legible; do not reuse it for narrow containers.

For each style family, document only:

- the exact style name;
- what visual or structural role it controls;
- when to use it;
- required composition or parent-layout constraints;
- at most one useful current example when the pattern would otherwise be unclear.

Do not add:

- rollout histories;
- dated corrections;
- old bugs;
- lists of converted or unconverted screens;
- superseded decisions;
- branch names or commit narratives;
- feature behavior unrelated to choosing and composing the style.

When this guide and current style definitions disagree, inspect `themes.xml`, verify the intended behavior, and correct the stale documentation before using it as authority.

## Chat bookmarks

`Widget.App.Bookmark.*` owns the fixed bookmark navigation strip, centered
counter, borderless navigation controls, expandable search field, and
speaker-marker spacing. The strip's row has Search toggle at the start and
Close (`ic_close`) at the end. The counter is centered on the whole row, not
on the space between those buttons, with Previous and Next (Material Symbols
`keyboard_double_arrow_left` / `_right`) directly beside it. Previous and
Next show only while there are at least two bookmarks or results to move
between. The speaker marker spacing also
places the hidden-from-AI marker (`ic_visibility_off`, sized by
`bookmark_icon_size`) on the other side of the name; with names off, the same
line keeps the markers in the name's place. `AppButton.Primary.Inline.BookmarkSearch`
inherits the shared label-sized Search button. Measurements live in `dimens.xml`;
Every icon on the strip (`Widget.App.Bookmark.Action`) is tinted with the
counter's own text color, `?attr/appTextColor`, so the icons always match the
text beside them.
The strip is part of the chat layout beneath its header and above the transcript;
it reserves space rather than covering messages or portraits. It is independent
of the existing summarizer section flags. The bookmark-star and double-arrow
glyphs come from Google Material Symbols Outlined.

## App Appearance

The App Appearance destination at the top of Appearance uses the existing
`Widget.App.Row.TitleOnly` navigation row, `Row.Icon` palette glyph, and
`Row.Chevron`. Its page uses `Widget.App.ActionBar`, `Widget.App.Page.Content`,
`Widget.App.Section.Title`, and the existing `Row.Toggle` / `TextColumn` /
`Title` / `Subtitle` / `Switch` family.

Chat-list display choices are separate from message appearance. The optional
message-bookmark star uses `Widget.App.FlatChatRow.BookmarkIndicator` immediately
before the title, without changing the companion-image slot. Date and model
share the existing `.Metadata` line. Search retains its separate result date
and leaves the new message-bookmark slot hidden.

## Backup status and history

Backup-status headings use `Widget.App.Section.Title`; status and history
lines use `Widget.App.Section.Hint`. They share the app's section typography
and spacing, without backup-specific size or gap overrides.

`TextAppearance.App.BackupStatus.Failed` uses the theme's error color and bold
text. `BackupStatusText.set` applies that appearance only to the word Failed
and replaces the text on each update, so a later pass removes the emphasis.

## Restore Options

Restore categories use `Widget.App.CheckOption.Row` and `CheckOption.CheckBox`,
a shared `Widget.App.Row.TextColumn` containing `Row.Title` and `Row.Subtitle`,
and the canonical dropdown's
`CanonicalValue.Trailing` / `StaticValue.Wrap` controls. `StaticValue.Wrap`
makes the fixed value size to its text without claiming a share of the
title/description column. The credential explanation
uses `Widget.App.Section.Hint`. Restore actions use
`AppButton.Primary.Inline.Centered`, matching the backup actions.

The database-type label stays above its full-width canonical dropdown so long
labels do not squeeze the options. The progress line uses
`Widget.App.Page.ControlRow`, the Material extra-small indicator and `Widget.App.Row.Subtitle`
in a `Row.TextColumn`, as on Automatic Backups.

BackUp Options and Restore Options use the simple screen header and
`ScreenChrome.fitSystemBars` (see Screen headers).


### Prompt library search

Companions, Glamour Studio, Activation Prompts and System Prompts use the
existing `ActionBar.Title.NearBack` and `ActionBar.SecondaryButton` styles,
with a magnifying glass as the trailing action. The title text is unchanged.
Search opens immediately beneath the header; closing it clears the query and
restores the full list. Glamour Studio no longer shows its always-visible
Search memories field.

`view_search_controls.xml` supplies the same input for those lists and app
search. It extracts the existing app-search field markup and assets into one shared
layout, preserving its tonal background and geometry. The options use
existing `Row.Toggle` / `TextColumn` / `Title` / `Switch` styles. It adds no
style definitions.
Select Whole Words Only is off by default. The individual lists search titles
and prompt content (including every companion prompt variant), with the same
Unicode word matching as app search. App search also retains Match Case.

Glamour Studio opts into `activity_prompt_memory_list.xml` and
`PromptLibrarySearch`; other memory-list screens keep their current layouts
and search controls.

## Memory Search Test

The Memory Search Test screen (owner request, Nov 8 2026) is built from
existing families: the simple screen header, `Page.Content`,
`Section.Title`/`Section.Hint`, a canonical dropdown row, a `Field.Box`
message field, the plain parameter list for its decimal numbers, and
`Row.Number` for its whole numbers. Its own family, `Widget.App.SearchTest.*`,
covers only what had no shared style:

- `SearchTest.Card`: one memory's result. It inherits
  `Widget.App.MemoryBrowser.Card`, because it shows a memory, and changes only
  its margins and inner padding to sit inside the page gutter.
- `SearchTest.MemoryText` (inherits `Row.Title`), `SearchTest.Outcome`
  (bold, inherits `Row.Subtitle`) and `SearchTest.Detail` (inherits
  `Row.Subtitle`): the memory text, whether it would be sent, and the numbers
  behind that.
- `SearchTest.GroupTitle` (inherits `Field.Label`): the Would Be Sent,
  Closest Memories Not Sent, and What the AI Would Receive headings.
- `SearchTest.Preview` (inherits `Field.Box`): the read-only, selectable
  memory text the AI would receive.
- `SearchTest.ActionRow`, `AppButton.Primary.Inline.SearchTest` (Test, with a
  gap above) and `AppButton.Destructive.Inline.SearchTestPair` (Reset to
  Defaults, with a gap after Use in Chats).

Sizes live in `search_test_*` dimensions. The memory-search number ranges are
`SamplingParameterSpec` entries named `MEMORY_*`.

## Memory browser cards and settings

`Widget.App.MemoryBrowser.Card` supplies the browser card background: the same
`colorSurfaceContainerHigh` fill and `colorOutlineVariant` border (using
`quick_settings_segment_stroke_width`) as chat Quick Settings sections. Its
16dp corner radius preserves the previous memory-card shape. Ordinary manager
lists retain `view_memory_row.xml`; browser rows use `view_memory_browser_row.xml`
with a collapsible vertical body and a trailing memory-scope image above the
chevron. With image hints off, the same chevron centers vertically. Pending
review cards share the browser background and visibility settings while keeping
their review controls.

Memory Browser Settings uses the simple `Widget.App.ActionBar` header with back
navigation and no action buttons, `Widget.App.Page.Content`, and the standard
`Widget.App.Row.Toggle`/TextColumn/Title/Subtitle/Switch family. Both settings
default on. The optional editor Title follows Memory, using Field.Label, Hint,
and a two-line Field.Box. A blank title collapses its browser label entirely.

The optional editor Vibe follows Importance, using `Field.Label.AfterRow`,
`Field.Hint`, and `Widget.App.Field.Box.MemoryVibe`, which inherits the Title's
two-line box so the memory's two short notes always match. On browser and
pending cards, a memory's vibe shows under its text as
`Widget.App.MemoryBrowser.Vibe` (the metadata text size, with
`memory_browser_vibe_gap` above it), only while memory text is shown. A blank
vibe shows nothing.

The map action opens a read-only Icon Legend using `App.MaterialAlertDialog`,
shared Row.Icon/Title typography, and a single right-aligned
`AppButton.Primary.DialogAction` in `Widget.App.Dialog.Actions.EndRow`.

### Memory token usage

`Widget.App.MemoryTokens` is the shared vertical word/token/bar meter.
`MemoryTokens.Page` pins it below the memory editor header using shared page
insets; the compact variant sits at the top of browser, Pending and review
cards. The same pinned meter remains visible above the expanded editor.

`MemoryTokens.Row`, `.Words`, `.Tokens` and `.Bar` own geometry, typography,
spacing and theme colors (`memory_token_meter_*` dimensions). The word count
is informational, e.g. "348 Words". Tokens show complete retrieval-input usage
against the current embedding model, e.g. "1,042 / 2,048 Tokens". The number
uses the existing activated counter color at capacity; no word-limit warning
is displayed. The bar uses theme roles and caps its fill at full capacity.
Pending measurements use ellipses; unavailable counts use em dashes and hide
the bar rather than showing a false zero.

`MemoryTokenMeter` performs local token counting off the UI thread, cancels
obsolete results and is rebound for edited text/tags or a model change. The
save failure uses `App.MaterialAlertDialog` and `dialog_single_action.xml`:
**Memory Cannot Be Saved**, "This memory exceeds the embedding model's
reading limit.", **Okay**. It contains no advice and preserves all input.

### Manual memory attachments

The chat Add menu's Add Memory row uses the existing Chat.ActionMenu row/icon/label
styles and Google's Material Symbols `memory` icon. The unsent count row uses
Include.Container/Row/Name/Action, stacked above the existing image/document strip;
its right-hand actions are Remove then Settings. Expanded composer height reserves
both attachment strips, including their measured margins, and updates when the
memory strip is laid out. Keyboard and transcript anchoring rules are unchanged.

Selection mode adds the existing Page.ControlRow with Row.Title and
AppButton.Primary.Inline for the instruction/Okay row. Browser cards expose a
CheckOption.CheckBox in their leading slot. Selection is capped at five and
survives filtering and recreation. The approved Memories view is used, with
Pending hidden. The missing-model warning is an optional header icon in this mode too; it never opens automatically.

Cancel/Okay confirmations use `dialog_two_actions_cancel_first.xml`. The back
confirmation deliberately uses `dialog_two_actions.xml` for Attach on the left
and Discard on the right. Memory/memories labels use quantity resources.

`MemorySelectionController` owns browser selection and its result contract.
`MemoryAttachmentController` owns the pending chat draft and attachment row.
`ManualMemoryPriority` resolves selected ids directly at Send and reserves their
count/character room before automatic recall. It needs no embeddings and works
with automatic recall disabled. Explicit memories bypass automatic scope,
relevance, cooldown and lore-overlap exclusions for that turn; the complete
request still passes the existing capacity check. The normal memory count is
shared with automatic recall, retaining its existing Essential-count exception.
The pending strip is visible only in Chat; Playground preserves the draft for switching back.
Sent ids use message metadata for retries, and final response attribution uses
the same Active Memories indicator as automatically chosen memories. They never
become persistent paperclip Includes. Unsent drafts clear only after successful
message storage; an image-generation command leaves them for the next chat turn.

### Missing embedding model warning

The browser header orders the conditional warning icon before Companions,
then Icon Legend, then Add. Warning uses Google Material Symbols `warning` and
the existing chained header-button family with theme tint. It is visible only
while no complete embedding model is installed; returning from Embedding Model
refreshes it. Opening the browser never opens this dialog automatically.
The popup keeps its explanation and uses Dialog.Actions/EndRow/EndRowFlow with
standard primary action buttons: Add Embedding Model on the left, Okay on the
right. Add opens Embedding Model (AI Settings).

MemoryBrowser card typography, spacing, checkbox and icon geometry are owned
by the stylesheet, with dimensions in `dimens.xml`. The trailing icon/chevron
uses a vertical spread-inside constraint chain: top/bottom with the hint shown,
centered with the hint gone. Kotlin only changes content and visibility.

### Related-memory preview and match details

A Pending card with Possible Matches shows its closest related memory below
the memory text and vibe, above the action row (`view_pending_related_match.xml`).
`Widget.App.MemoryMatch.Related` is the tappable block (theme ripple, a gap
above it); `MemoryMatch.Heading` (inherits `Field.Label`) is the Related Memory
heading; `MemoryMatch.Preview` (inherits `Field.Hint`) is the related memory's
text, two lines then an ellipsis; `MemoryMatch.Detail` (inherits `Field.Hint`
at the small detail size) is the status and match line, e.g. "Active ·
Similarity Match · 0.91 Similarity"; `MemoryMatch.Additional` (inherits
`Field.Label`, with a minimum touch height) is the tappable Additional Matches
count. Possible Match Review cards use `MemoryMatch.Detail` for the same line
above the memory's full text. Sizes live in `memory_match_*` dimensions.

### Pending-pair review actions

Stage 6D adds `view_pending_pair_actions.xml` directly beneath each of the two
opened Pending cards. `Widget.App.MemoryPair.Column` owns the vertical action
host; the editor uses `Field.Label` and `MemoryPair.Field` (inherits `Field.Box`).
The field's complete-input token meter is the card's existing `MemoryTokenMeter`.
`AppButton.Primary.Inline.MemoryPair` and `.Destructive.Inline.MemoryPair` keep
the established roles and label-sized widths, adding only the shared
`memory_pair_action_gap`. `MemoryPair.Page` inherits `Page.Content` for the
explanation and Keep Both Pending block before Additional Matches. The link
explanation appears only for a reciprocal linked pair; ordinary Pending matches
are not falsely described as having a stored link.

Additional Pending cards expose Review This Pair using the same inline action
family. Save confirmation uses `dialog_two_actions.xml`; Discard and Cancel
both use destructive-role inline buttons in `Dialog.Actions`
(`dialog_pending_pair_discard.xml`). Existing legacy card appearance is not
converted by this addition. New layouts contain structure/content references;
all appearance comes from shared styles and dimensions.

### Model-rule cards

`view_model_rule_row.xml` uses `MemoryBrowser.Card` for the Quick Settings
surface and outline, `Row.Title` for normal rule text, and `Row.Subtitle` for
its smaller model details. `Widget.App.ModelRules.OpenButton` inherits
`MemoryBrowser.OpenButton`, uses `colorOutlineVariant` for the border-matching
chevron, and removes the image-hint top gap so it centers vertically.
`Widget.App.ModelRules.Body` reuses the shared 12dp vertical-padding token
for its start and end gaps too; the body centers within the minimum-height card. The Model Rules screen opts into this
layout; other manager lists retain their existing rows. Its Add action uses
the existing far-right header button.

### Model-rule form and tag entry

The model-rule editor uses `Page.Content`, existing field/section/dropdown and
primary-button families, with `Widget.App.ModelRuleEditor.*` and
`AppButton.Primary.ModelRule*` only for its form spacing and alignments.
`ModelRuleEditor.RuleText` owns the rule box's minimum height, and
`ModelRuleEditor.Counter` takes the error color from the shared field-counter
color when code sets it activated at the size warning.
`Widget.App.Chip.Group` supplies a wrapping chip group's full width and top gap;
individual chips still use `Widget.App.Chip.Removable`.

`Widget.App.TagEntry.Row` contains a weighted `TagEntry.Frame` and
`AppButton.Primary.TagEntry`. The frame inherits the standard `Field.Box`
outline; its `TagEntry.Input` child has no background, retains the normal field
padding, and grows with font size above its minimum height. Keeping the outline
on the frame prevents the editable text's scroll from moving the border. The
row supplies the gap above the entry (`tag_entry_row_gap`); the frame and the
Add button have no top margin, because a vertically centered row adds a child's
top margin after centering and would push the frame's bottom edge outside the
row. Place the selected chip group below the entry row. Other tag editors have different
compositions and do not yet use this family.

Below the Applied Models hint, `ModelRuleEditor.CurrentModel` holds the
Current Chat Model label (`ModelRuleEditor.CurrentModelLabel`, the field label
with the editor's control gap) and a `RemovableList.Row` with the model's
`Row.Title`, its connection's `Row.Subtitle`, and a trailing
`AppButton.Primary.ModelRuleCurrentAdd`. The section is hidden when there is no
current chat model, and Add is disabled once that model is on the rule. The
full-width `AppButton.Primary.ModelRuleChoose` follows it.
`view_model_rule_target_row.xml` composes `RemovableList.Row`, a weighted
`Row.TextColumn` with `Row.Title` and `Row.Subtitle`, and `RemovableList.Remove`.
`ModelRuleEditor.TargetList` stacks these rows vertically. Model names and
endpoint labels wrap, and the remove action remains at the trailing edge.

## Experimental Mode Setup

The setup page uses `ActionBar` / `BackButton` / `Title.NearBack` / `SaveButton`, `Page.Content`, `Row.RadioGroup` / `Row.Radio`, `Row.Toggle` / `TextColumn` / `Title` / `Switch`, `Row.TitleOnly` / `RemovableList.Remove` for removable model assignments, the existing `ParallelModels.AllowImages` row and `Field.Error`. `Widget.App.ExperimentalSetup.Scroll` supplies only the bounded scrolling geometry. `Widget.App.ExperimentalSetup.WeightedSubtitle` adds only LinearLayout weight to the existing wrapping subtitle for the multi-select picker count. Ordinary model pickers keep their existing list/header behavior; the selection count and Done row are shown only for parallel selection. Quick Settings prepares its Setup/status row on `QuickSettings.ToggleRow`, with the compact parallel-model summary on `Segment.Standalone`; Stage 4 exposes them alongside owned dispatch and response tabs.


## Parallel response tabs

`view_parallel_response_controls.xml` and `ParallelResponseTabs` bind one assistant group's model tabs, individual completion states, the selected model's regeneration versions, and Stop This Model / Stop All. `Widget.App.ParallelResponse.Controls` owns the vertical host; `Widget.App.ParallelResponse.Tab` inherits `Row.Subtitle` and owns touch geometry, wrapping, truncation, selected text color and ripple. The primary star uses `appRowSubtitleColor`; active text uses `colorPrimary`. Status uses `Row.Subtitle`, and stop actions use `AppButton.Destructive.Inline`. Tabs scroll horizontally on narrow screens. Browsing never changes canonical history; Send adopts the selected answer under existing branch protections. No Make Primary control is added. Device acceptance remains pending.

## Image Generation settings

The Model row opens the shared Favorites / Recent / View All selector with
image-generation-only catalogs and independent saved lists. The API profile is
chosen in View All. Model cards retain shared pin, favorite and delete actions;
text sampling, reasoning and chat-provider routing controls are not applicable.

`Widget.App.ImageGeneration.InputFrame` owns the standard `Field.Box` outline
for the number and text controls. The transparent `Input` / `NumberInput` child
retains standard padding. The frame has no top margin and the horizontal row
has baseline alignment disabled, keeping the full border inside the row even
while text scrolls or font size changes.

### Log Export

Export Logs uses the simple Back/title header, `ScreenChrome`, `Page.Content`,
`Section.Title`/`Section.Hint`, shared radio rows, the canonical dropdown, and
primary buttons. The `Widget.App.LogExport` styles in `values/log_export.xml`
extend the existing checkbox, field, dropdown and page styles for full-width
checkbox tap targets, the inline duration/unit controls, and the bounded,
scrollable summary/footer. Prepared-file actions use `Dialog.Content` and
`Dialog.Actions` with `DialogActionRow`/`EndRowFlow` and primary inline buttons.


## Foundation Verification

The following records the earlier foundation work; it does not certify the current extraction or replace before/after screenshots.


- `Base.Theme.App` supplies the complete shared static dark base.
  `Theme.App` adds only API-specific splash configuration on Android 12+;
  the translucent-window theme inherits the same base rather than a separate
  color set. Android night and wallpaper resource overrides are removed.
- `MainApplication` no longer registers wallpaper-driven dynamic colors.
  Both legacy AMOLED preference getters return false without modifying the
  stored value. Its definitions are retained for possible future palettes.
- The temporary palette is `ThemeOverlay.Phosphor.Base`. The old Violet
  resource name remains only as an inheritance alias for existing callers.
- The 68 literal shared text sizes now use semantic dimension aliases over
  a common typography scale. Shared text styles resolve `appFontFamily`;
  runtime-created labels use shared text appearances instead of numeric
  text sizes. Existing size values are preserved, including distinct
  display sizes; this is not approval to resize all text indiscriminately.
- Direct body/title/subtitle color references in 65 layouts now resolve the
  existing equivalent palette attributes. Selector resources such as
  `dropdown_text` are intentionally retained: their enabled/disabled colors
  already resolve semantic attributes.
- Input, user-message, and assistant-message surfaces/foregrounds have
  separate palette zones. The composer no longer reuses the assistant
  message drawable. `ScreenChrome` reads the page-background zone.
- Legacy system-version header fill differences have been removed: the
  shared tonal header drawable now works on every supported Android version.

These changes do not make an entire screen Shared. Existing partial or
unconverted entries in the screen coverage section of this guide remain partial or unconverted.



## Screen Coverage and Verification

## Status meanings

### Shared

Every repeated visual component on the screen uses the appropriate approved shared style or shared layout.

This includes applicable headers, action icons, buttons, fields, hints, validation text, counters, image treatments, rows, sections, selectors, switches, checkboxes, dialogs, loading states, and spacing patterns.

Feature-specific content and behavior may remain local. A genuinely unique control may remain local while using shared visual styles. A screen does not need to share its whole XML layout to be theme-ready.

### Partial

The screen uses some shared styles but still contains copied visual attributes, an old component pattern, a repeated element with no shared style, or a mixture of shared and local implementations.

A Partial screen must not be copied as a whole-screen reference.

### Unconverted

The screen still uses local or copied visual definitions for repeated components that already have an approved shared style.

### Custom approved

The screen intentionally uses a different approved pattern because its function or structure is materially different.

Custom approved does not mean it should become the reference for ordinary screens.

### Legacy / remove

The component or mechanism is scheduled for removal or replacement.

Do not preserve, expand, restyle, repair for appearance, or create new dependencies on it unless the owner explicitly approves a temporary safety fix.

### Unaudited

The current implementation has not yet been checked against `ui-style-guide.md`, `themes.xml`, and any shared layouts it should use.

Do not guess its status from appearance or old documentation.

## Rules for maintaining this map

- Verify the current XML and relevant code before assigning or changing a status.
- Audit the whole screen, not only the component named in the current task.
- Update this map in the same approved change that converts or intentionally exempts a screen.
- Record the current state only. Do not add dates, rollout stories, old bugs, branches, or completed-work narratives.
- Keep notes limited to the remaining shared-style gap or the reason for an approved exception.
- Do not call a screen Shared merely because it looks similar to another screen or because several shared styles appear in its XML.
- Do not use a Partial, Unconverted, Legacy / remove, or Unaudited screen as a visual template.
- When the owner asks one screen to match another, decompose both screens by component and use the approved shared style for each component.
- If a repeated component has no adequate shared style, stop before copying attributes. Explain the missing style family and obtain approval for the shared solution.
- Do not force a unique product requirement onto every screen that shares a style, layout, scaffold, or code path.
- When a shared layout blocks an approved screen-specific control, record whether the solution is a local addition, optional variant, shared-layout extension, or separate layout. Shared implementation is not a veto.

## Shared Foundation Coverage

The static base, semantic text colors, and shared typography roles described
in the foundation verification section of this guide apply to the existing components. A color
reference or text-size extraction alone does not complete a screen conversion;
the Partial, Unconverted and Unaudited entries below retain their meaning.
Per-screen geometry, local styling, dialogs and programmatic components still
need the audit before any status is promoted.

## Current verified entries

| Screen | Layout | Header | Repeated body components | Status | Current gap or exception |
|---|---|---|---|---|---|
| Edit Companion | `activity_edit_persona.xml` | Shared | Field labels, hints, boxes, the main Add button, and the prompt-tab area (`Widget.App.PromptTab` / `.Active` / `.Add`, tab row, editor frame, counter) use shared styles | Partial | The 96dp editor image treatment and inline field-error text remain local repeated patterns. The "last-used lorebooks" checkbox was removed (owner ruling, Oct 9 2026); it had no effect. The linked-lorebook cards (`view_persona_lorebook_row.xml`) and the shared Chat Signature Style section (`view_chat_signature.xml`) use the styles described in `ui-style-guide.md`; the "no additional lorebooks" empty-state line is still styled in Kotlin. The prompt tabs (inactive and active) draw their angled file-tab shape via the `PromptTabBackground` Drawable class rather than a drawable resource — see `ui-style-guide.md`'s "Prompt tabs" section — since a plain XML `<shape>` cannot express the diagonal cut; its colors are still resolved from theme attributes, not hardcoded. `bg_prompt_editor` now fills with `colorSurfaceContainerHigh` (matching the active tab) instead of transparent. The Add button (`bg_prompt_tab`) keeps the plain outlined-box pattern. The tab row and editor frame are the shared `view_prompt_variant_editor.xml` layout driven by `PromptVariantEditor` (shared with Summarizer Prompts); the Save icon confirms through `SaveIconFlash`. Do not copy this screen as a complete style reference. |
| Edit Glamour | `activity_edit_user_persona.xml` | Shared | Field labels, hints, and boxes use shared styles; inline errors and the Short Description over-limit warning use `Widget.App.Field.Error`; the Presentation character count uses `Widget.App.Field.Counter` | Partial | The 96dp editor image treatment remains a local repeated pattern. Header coloring is still local because it is tied to the legacy AMOLED branch. Do not copy this screen as a complete reference. The Chat Signature Style section under Display Name is the shared `view_chat_signature.xml`. |
| BackUp Options | `activity_backup_options.xml`, `section_automatic_backups.xml` | Shared (simple screen header: back button and title, reaching the top edge) | Existing section title/hint, toggle row, canonical dropdowns, subtitle status, Material extra-small progress, centered inline primary actions | Shared | Source audit; device review pending. Automatic, manual recovery, and human-readable backup controls moved from Backup & Restore. Human-readable categories use shared toggle rows with the restore labels and subtitles. |
| Restore Options | `activity_restore_options.xml`, `view_restore_category.xml` | Shared (simple screen header: back button and title, reaching the top edge) | Section title/hint, shared toggle rows, CheckOption rows with shared title/subtitle text columns, canonical dropdown controls, centered inline primary actions and Material extra-small progress | Shared | Existing category/default/confirmation/coordinator behavior retained. Source audit; device review pending. |
| Backup & Restore | `activity_memory_backup_restore.xml` | Shared | Section titles/hints, BackUp Options and Restore Options navigation rows, shared section typography for backup status/history, word-level failure emphasis, and shared recovery action buttons | Partial | Status and history use the shared section styles. Health results (including the conversation index's line, Step 11) and progress use shared hint/subtitle, control-row and Material extra-small indicator styles; visible action buttons use centered inline primary styles. Hidden migration markup and legacy per-screen color handling remain; the whole screen has not been converted. Source audit; device review pending. |
| Legacy Chat Converter | `activity_legacy_chat_converter.xml` | Shared | Intro, section title/hint, primary action, progress indicator, and status use shared styles | Shared | Temporary migration screen. It is intentionally separate from the permanent Restore From Backup flow and will be removed from every build after migration. |
| API Endpoint Editor | `activity_api_endpoint_editor.xml` (edit); `activity_api_endpoint_editor_new.xml` (add new) | Shared | Text fields use `Widget.App.Field.Label`/`.Hint`/`.Box` (the Provider box was removed); the four model sampling sections use `Widget.App.Section.Title`/`.Hint` plus the shared editable `SamplingParameterControl` / `Widget.App.SamplingSlider.*` family; Context Window uses `Section.Title`/`.Hint`; image-capability rows use `Widget.App.Dropdown.Label`/`.Value`; the capability/tool reset buttons use `AppButton.Destructive`; delete confirmation uses the shared two-button dialog shape (`dialog_two_actions.xml`); header fully shared (`ActionBar`/`BackButton`/`Title.NearBack`/`ChainedButton` Delete/`SecondaryButton` Save) | Shared | Two layouts, one activity, identical view ids and shared styles — they differ only in field order (the add-new layout leads with the connection details before Model); both use the longer `api_endpoint_host_full` Base URL label (the plain `api_endpoint_host` stays for the legacy in-chat dialog); keep the two in step when a field changes. Two screen-local pieces: (1) the inline field-error text under Profile Name and Base URL uses the same local `?attr/colorError` 13sp pattern as Edit Activation Prompt / Edit System Prompt (not yet moved onto `Widget.App.Field.Error`); (2) each box shows its field name as placeholder while empty and toggles its `Widget.App.Field.Label` title in only once the box has text — a screen-local behaviour replacing Material's floating hint. The Context Window box relies on its section title instead of a field label and no longer shows the Material "tokens" suffix (its section hint already explains tokens). |
| Choose Provider | `activity_choose_provider.xml` | Shared | Header uses `ActionBar`/`BackButton`/`Title.NearBack`/`SecondaryButton` (Save); intro uses `Screen.Intro`; routing/order sections use `Section.Title`/`.Hint`; the routing and model chooser boxes use `Field.Box`; toggles use the shared `Row.Toggle` pieces; View All Models and Filters use `AppButton.Primary`(/.Inline); the provider table uses the `Widget.App.Chart.*` family with the Ignore drawables, the `Chart.RowMenu` ⋮ (Make Favorite / Unfavorite) and `Chart.Cell.Favorite` for favorite provider lines | Shared | OpenRouter-only screen reached from the endpoint editor's Choose Provider row. The chart's per-column widths live in one column table in `ChooseProviderActivity` (documented in the style guide's Provider chart section); the preferred-order box reuses `bg_field_box` locally as a display (not input) box. |
| Experimental Mode Setup | `fragment_experimental_setup.xml`, `view_experimental_primary_model.xml` | Shared | Shared page, radio, switch, section, image-policy and inline-error styles; geometry-only scroll wrapper | Shared | Source inspection only; Stage 4 connects the public entry to owned dispatch; device review pending. Multi-select picker count/actions use existing shared subtitle/button/control-row styles; ordinary selection remains unchanged. |
| Select AI Model | `fragment_model_selector.xml` | Shared | Full-screen `UI.Material` window with `ActionBar`/`BackButton`/`Title`; View All uses `AppButton.Primary`; favorites-first and provider-wide all-models purposes share the same search/list presentation and endpoint catalog fetch | Partial | Search is still a local outlined `TextInputLayout`, and the model/favorite row layouts (`view_model.xml`) still use their own pre-existing local "checked tile" code, not yet migrated onto the `Widget.App.PickList.Row` family introduced for the Select Language dialog (`ui-style-guide.md`, "Selector rows and pick-list rows"). This screen's own full-screen presentation is not a pattern to copy onto other pickers without an explicit owner decision to do so. |
| Provider Filters Panel | `activity_provider_filter_panel.xml` | Shared (close-panel header: `Title.LeftAligned` + `CloseButton`) | Sort/quantization rows use the canonical `Widget.App.Dropdown.CanonicalLabel`/`.CanonicalValue` on one line (value fills the row, matching `view_memory_filter_dropdown.xml`) and open the shared `AppDropdown` border-continuous menu; capability rows use `Widget.App.CheckOption.Row`/`.Label` (whole-line tap, deliberately no background); Reset Filters uses `AppButton.Destructive` | Shared | Same slide-in/auto-apply pull-out mechanism as Memory Filters (`ProviderFilterState` edited in place, chart re-applies on resume). Uses the canonical dropdown family and the shared `AppDropdown` menu, not the memory panel's local styles. |
| Quick Settings (Summoning Circle) | `fragment_quick_settings.xml`, `view_quick_settings_*` | N/A (bottom sheet, no ActionBar header) | Every functional block uses the shared `Widget.App.QuickSettings.Segment.*` family and theme-resolved segment drawables; dropdowns inherit the canonical QuickTile family; parameter explanations use the adjacent shared `ParameterSectionHeader`; sampling values use the shared `SamplingParameterControl` with the compact value on the right and `SamplingRulerSlider` guide marks; parameter info boxes use the shared wrapping `ParameterInfoDialog` heading; toggles use `MaterialSwitch`; provider and endpoint management use the shared gear action; usage/cost uses the standalone segment | Shared | The Lorebooks segment expands internally into ordinary switch-and-gear rows for the active companion's books plus chat-only specialty books. Add Lorebook is a selection-only action that remains visible whenever the master toggle is on. Its internal rows do not become separate card segments. Save to Profile has been removed; the Save Parameters to Favorite / Recent Model Settings link above Streaming uses `Widget.App.QuickSettings.TextLink` and shows only while Enable Model Settings is on. The summarizer has its own block above the generation parameters: Use Summarizer (with Complete Messages), then Summary, Compaction, and Image prompt rows built from the canonical QuickTile label/value and the shared gear. |
| RAG Active Memory Settings (formerly Memory Controls) | `activity_memory_controls.xml` | Shared | All: action bar (`ActionBar`/`BackButton`/`Title`), intro (`Screen.Intro`), four section titles (`Section.Title`), Memory Defaults toggles + card suggestions toggle (`Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`), the lorebook entry limit toggle and its title-only `Row.Number` field, Memory Engine row (`Row.WithSubtitle`/`Dropdown.Value`), engine-needs-model guidance (`Section.Hint` with intentional colorPrimary/bold overrides), the Conversation Index section (`view_conversation_index_section.xml`: `Section.Title`, the Index Conversations `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`, two `Section.Status` lines, Delete Conversation Index `AppButton.Destructive.Inline.Centered.BelowStatus`; its pop-ups use `App.MaterialAlertDialog` with the shared `dialog_two_actions_cancel_first.xml`; a deletion failure uses the existing Material 3 snackbar with the local wrapping-only `ThemeOverlay.App.Snackbar.Error` variant and Okay action), Conversation Recall toggle and two required number fields (`Row.Toggle`/`Row.Number`/`Row.Number.Field`, existing NumberSettingField validation; source audited, device verification pending), indexing-required hint (`Section.Hint`), Memory Search Test row last (`Row.WithSubtitle`/`TextColumn`/`Title`/`Subtitle`/`Chevron`) | Shared | None. The engine-needs-model text overrides `Section.Hint` color and weight for emphasis per owner ruling — this is an approved local override, not a gap. The Conversation Index section (Step 11) is a source audit only; device review pending. |
| Memory Scanner Tool Settings (formerly Advanced Memory Scanner Settings) | `activity_memory_assistant_advanced_settings.xml` | Partial | Action bar, intro, max suggestions toggle + number box (`Field.NumberBlank`), Memory Scanner Average Token Amount, Maximum Memory Scanner Token Amount, Earlier Context Average Token Amount and Maximum Earlier Context Token Amount number rows (`Row.Number`/`TextColumn`/`Title`/`Subtitle`/`Number.Field`), min importance row, reset buttons, save button | Partial | The Memory Scanner's endpoint, model, routing and parameters moved to Memory Scanner Tool API (Nov 16 2026). One remaining gap: the Extraction Prompt box still uses Material's default outlined text field instead of the app's own field style — not converted yet. The header title is long enough to run under the back button under the shared centered-title style, so this screen locally reserves a margin on both sides of the title (matching the back button's footprint) — a one-screen override, not a shared-style change. |
| Activation Prompts List | `activity_activation_prompt_list.xml` | Shared | Manager-mode row (`view_activation_prompt_item_row.xml`): `Row.TitleOnly`/`TextColumn`/`Title`/`Chevron` | Shared | None for the header or the manager-mode row. The separate pick-mode tile (`view_activation_prompt_item.xml`, used only when choosing a prompt from Quick Settings) intentionally keeps its own "checked tile" look, matching the same owner-approved pattern used by Quick Settings pick tiles elsewhere — not audited as part of this row style. |
| Edit Activation Prompt | `activity_edit_activation_prompt.xml` | Partial | Field labels and boxes (`Field.Label`/`Field.Box`), inline field error, save/discard flow all use shared styles and the same house header as Edit Companion | Shared | None. Uses `ic_delete` (trash can) for its header Delete icon rather than Edit Companion/Edit Persona's `ic_remove_moderator`, matching API Endpoint Editor — an accepted icon choice, not a gap. No hint text under either field (owner ruling, July 28 2026). |
| Edit System Prompt | `activity_system_prompt_editor.xml` | Partial | Field labels and boxes (`Field.Label`/`Field.Box`), inline field error, header Save/Delete icons | Shared | None. Uses `ic_delete`, same as Edit Activation Prompt. The old bottom Save/Delete buttons are removed; both actions now live only in the header. No hint text under either field. |
| Edit Lorebook | `activity_edit_lorebook.xml` | Shared | Header fully shared (`ActionBar`/`BackButton`/`Title.NearBack`/`ChainedButton` Delete (`ic_delete` trashcan)/`SecondaryButton` Save); the name/description/tag fields use `Widget.App.Field.Label`/`.Hint`/`.Box` (Title/Subtext/Box, matching Edit Companion); green save-flash + `DiscardChangesDialog` back-out; delete confirm uses the shared two-button dialog (`dialog_two_actions.xml`) with Delete in the destructive slot and Cancel in the primary slot | Shared | Replaced the old `fragment_edit_lorebook.xml` pop-up (owner ruling, Aug 3 2026); one activity serves edit ("Edit {name}") and create ("Create Lorebook", no trashcan). One screen-local piece: the inline name-error text uses the same local `?attr/colorError` 13sp pattern as Edit Companion / Edit Activation Prompt (not yet moved onto `Widget.App.Field.Error`). |
| System Prompts List | `activity_system_prompts_list.xml` | Shared | Manager-mode row (`view_system_prompt_item_row.xml`): `Row.TitleOnly`/`TextColumn`/`Title`/`Chevron` | Shared | None for the header or the manager-mode row. The separate pick-mode tile (`view_system_prompt_item.xml`, used only when choosing a prompt from Quick Settings) intentionally keeps its own "checked tile" look, the same owner-approved pattern as the Activation Prompts and Personas pickers — not audited as part of this row style. |
| Characters Hub | `activity_characters.xml` | Shared | Three navigation rows (`Row.WithSubtitle`/`TextColumn`/`Title`/`Subtitle`/`Chevron`) | Shared | None. Full layout read: every view uses a shared style. |
| Default Images | `activity_default_images.xml` | Shared | Two navigation rows | Shared | None. Full structure verified: header and rows only, all shared. |
| Summarizer Settings | `activity_summarizer_settings.xml` | Shared | `Screen.Intro`, Use Summarizer for Titles (default off) above the new-chat toggle, both using `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`, Complete Messages, Compaction Average Token Amount and Maximum Compaction Token Amount fields through `Row.Number`/`TextColumn`/`Title`/`Subtitle`/`Number.Field`, section titles and hints, endpoint/model selectors (`CanonicalValue`), model `View All Models` (`AppButton.Primary`), provider-routing dropdown (`Section.Title`/`Section.Hint`/`CanonicalValue`), the Customize Prompt Summaries navigation row (`Row.WithSubtitle`/`TextColumn`/`Title`/`Subtitle`/`Chevron`) above the Summary Model section, and the Summarizer's parameters through the shared `view_dedicated_model_parameters.xml` plain parameter list (`Widget.App.PlainParameter.*`); its dialogs use `App.MaterialAlertDialog` and shared-styled dialog layouts | Shared | The model rows use the Summarizer's own favorites and routing: the dropdown lists its favorites on the selected profile, View All Models opens Select Summarizer Model on its View All tab, and routing appears only for routing-capable endpoints. Prompt editing moved to Summarizer Prompts (owner ruling, Oct 3 2026). |
| Summarizer Prompts | `activity_summarizer_prompts.xml` | Shared | Header (`ActionBar`/`BackButton`/`Title.NearBack`/`SecondaryButton` Save, colored through `ScreenChrome`), Edit Prompt label and dropdown on one line (`Dropdown.CanonicalLabel`/`.CanonicalValue`) with a trailing Go (`AppButton.Primary.Inline`), `Section.Title`/`Section.Hint` for the open collection, and the shared multiple-prompt editor (`view_prompt_variant_editor.xml` + `PromptVariantEditor`); save confirmation through `SaveIconFlash`; unsaved changes through `DiscardChangesDialog` | Shared | The prompt editor is the same shared component as Edit Companion, not a copy of that screen. |
| Conversation Summary / Compaction Summary | `activity_conversation_summary.xml` | Shared | Header (`ActionBar`/`BackButton`/`Title.NearBack`/`ChainedButton` Unsummarize/Uncompact–Resummarize/Recompact/`SecondaryButton` Save, colored through `ScreenChrome`), `Screen.Intro`, status line (Material3 `CircularProgressIndicator.ExtraSmall` + `Screen.Intro`), `Section.Hint`, compaction version tabs (`VersionTabs.Row`/`.Frame`/`.Menu`/`.Field` with `PromptTab`/`.Active`/`.Unused`), `AppButton.Primary.Inline.Centered.BelowIntro` Recompact Messages from Scratch, `AppButton.Destructive.Inline` Revert; `SaveIconFlash`, `DiscardChangesDialog`, and `HintConfirmDialog` | Shared | One screen in summarizer or compaction wording, opened from the chat top bar once a summary has been saved or a compaction has completed. It replaced the summary view pop-up. In summarizer wording it lists the summary sections (`view_summary_section.xml`: `SummarySection.Header`/`.Flag`, `Field.Box`, `AppButton.Destructive.Inline` Revert) and opens the conversation preview sheet (`sheet_conversation_preview.xml`: `Section.Title`, `Screen.Intro`, `Section.Hint`, `Field.Label`, shared gear-size close button). |
| Chat Outline | `activity_chat_outline.xml` | Shared | Header (`ActionBar`/`BackButton`/`Title.NearBack`/`ChainedButton` Delete Outlines/`SaveButton`, colored through `ScreenChrome`), `Page.Content`, centered `ChatOutline.ChatTitle` chat title with the `ChatOutline.ScanProgress` line beneath it, Outline Prompt line (`Page.ControlRow`, `Dropdown.CanonicalLabel`, `Dropdown.CanonicalValue.Trailing.Fill`, `Dropdown.TrailingGear`), `AppButton.Primary.Inline.Centered.BelowIntro` Generate New Outline, `Page.ControlRow` status line, `Field.Label.AfterRow`/`Field.Box` Tags box (bounded, 1 to 10 lines), `VersionTabs` tabs with `PromptTab`/`.Active`, the `Widget.App.ChatOutline.*` additions, the shared progress pop-up, `DiscardChangesDialog`, `SaveIconFlash`, `dialog_two_actions_cancel_first.xml` confirmations, the Outline Number Reached pop-up (`dialog_single_action.xml`), the error pop-up (Retry / Okay, `dialog_retry_okay_actions.xml`), Rename (`dialog_name_entry.xml`), and the Redo This Outline pop-up (`dialog_outline_redo.xml`: `Dialog.DropdownLine`, `Dropdown.CanonicalValue.Fill`, `Dropdown.TrailingGear`) | Shared | Opened from the chat menu (Create Outline / View Outline). No device check has been done yet. |
| Profile Image Properties | `activity_profile_image_properties.xml` | Shared | Three navigation rows, all shared | Partial | The screen itself is fully shared; its Default Shape and Fine Rotation dialogs (`dialog_default_shape.xml`, `dialog_fine_rotation.xml`) are unconverted local layouts. |
| Memory Filters Panel | `activity_memory_filter_panel.xml` | Shared | Close-panel header (`Title.LeftAligned`/`CloseButton`); every filter row (Sort, Source, Superseded Memories, and the multi-select Scope/Type/Tags) uses the same-line `Widget.App.Dropdown.CanonicalLabel`/`.CanonicalValue` placement and shared `AppDropdown` menu behavior (built in code from `view_memory_filter_dropdown.xml`); Reset Filters is `AppButton.Destructive`. | Partial | The selection chips below the multi-select rows are still a local Chip look (`accent_100`, 10dp corners), not a shared style — the one remaining local element. Multi-select options absent from the loaded set use the shared disabled option treatment. |
| Memory Manager | `activity_memory_manager.xml` | Shared | Navigation rows use the shared row family throughout; the Settings section heading uses `Section.Title` | Shared | The Settings section ends with Memory Context Helper Settings and Memory Handling Preferences (`Row.WithSubtitle`), Memory Repair Settings, then Lorebook Settings (`Row.TitleOnly`, placed last by the owner). |
| Memory Context Helper Settings | `activity_memory_context_helper_settings.xml` | Shared simple header (`ActionBar`/`BackButton`/`Title`), `ScreenChrome` | `Page.Content`; intro `Screen.Intro.PageTop`; `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`; Helper Method on `Page.ControlRow` with `Dropdown.CanonicalLabel` and `Dropdown.CanonicalValue.Trailing.Fill` (`AppDropdown`); its explanation `Section.Hint`; Number of Past Messages to Send on `Row.Number`/`Number.Field` (`NumberSettingField`) while API AI is chosen; the no-model pop-up uses `dialog_two_actions_cancel_first.xml` | Shared | Built from shared styles; not yet inspected on a device. |
| Memory Handling Preferences | `activity_memory_handling_preferences.xml` | Shared simple header (`ActionBar`/`BackButton`/`Title`), `ScreenChrome` | `Page.Content` and one standard `Row.Toggle`/TextColumn/Title/Subtitle/Switch row (Delete Moves to Archived) | Shared | Source audit; device review pending. |
| Lorebook Settings | `activity_lorebook_settings.xml` | Shared simple header (`ActionBar`/`BackButton`/`Title`), `ScreenChrome` | `Page.Content`; title-only `Row.Number` rows with `Row.Number.Field`; `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch` | Shared | Built from shared styles; not yet inspected on a device. |
| Roleplay Hub | `activity_roleplay_hub.xml` | Shared | `Screen.Intro` and navigation rows are shared | Shared | None. |
| AI System Settings | `activity_ai_system_settings.xml` | Shared | Navigation rows (including the title-only Memory Scanner Tool API, Memory Context Helper Tool API and Embedding Model rows), toggle rows, and the `Screen.Intro` paragraph are shared | Shared | None. |
| Memory Scanner Tool API | `activity_memory_scanner_tool_api.xml` | Shared | Header with `Title.NearBack` and the `ActionBar.SaveButton` disc (`SaveIconFlash`, toast), `Page.Content`, `Section.Title`/`Section.Hint`, endpoint/model/routing on the shared `StackedSelector` family, the shared `view_dedicated_model_parameters.xml` parameter list and its `PlainParameter.TextLink` reset, `ScreenChrome` | Shared | Built from shared styles on Nov 16 2026; not yet inspected on a device. |
| Memory Context Helper Tool API | `activity_memory_context_helper_tool_api.xml` | Shared | Same arrangement and shared components as Memory Scanner Tool API (owner-authorized reuse): header with `Title.NearBack` and the `ActionBar.SaveButton` disc, `Page.Content`, `Section.Title`/`Section.Hint`, the `StackedSelector` family, the shared parameter list and its `PlainParameter.TextLink` reset, `ScreenChrome` | Shared | Built from shared styles on Nov 17 2026; not yet inspected on a device. |
| Memory Context Helper error pop-up | `dialog_context_helper_error.xml` | Shared | `Dialog.Content` with `ErrorReport.Heading`/`Body`/`Details`, `DialogActionRow` of `AppButton.Primary.Inline` (Copy, Okay) | Shared | Built from shared styles on Nov 17 2026; not yet inspected on a device. |
| Model Cleanup | `activity_model_cleanup.xml` | Shared | `Screen.Intro`, `Section.Title`/`Section.Hint`, endpoint/result `Row.Title`/`Row.Subtitle`, result sections through `Widget.App.ModelCleanup.*` (Cleared Selected Models, Favorites, Recent Models, Model Rules, TTS), primary Check action, destructive Delete All actions, and Material loading indicator | Shared | Endpoint/result rows are generated locally because the report groups a variable set of endpoint identities, but every repeated visual component uses the shared style family. The final Unavailable TTS Models category uses those same heading, result and destructive-action styles; its Cancel / Okay confirmation uses `dialog_two_actions_cancel_first`. |
| Logs viewer | `activity_logs.xml` | Shared | Two header variants selected per log: the Voice Debug log uses the icon header (`Title.NearBack`/`SecondaryButton`), every other log the plain centered header (`Title`); header colored through `ScreenChrome` and extended under the status bar like the other settings screens; bottom actions are `AppButton.Destructive` (Clear) and `AppButton.Primary` (Copy All) side by side; the Newest First ordering line uses the `Widget.App.Row.Toggle`/`TextColumn`/`Title`/`Switch` family (title only, no subtitle) | Shared | Two placement-only locals: the Clear/Copy pair is split across one line by screen constraints (each half width, the destructive on the left per owner ruling), and the header shows one of its two shared title styles per log. Each log entry is its own selectable text (`view_log_entry.xml`) with a right-aligned `AppButton.Primary.Inline.End` Copy that copies every entry of that log written in the same minute, shown while Show Copy Button on Logs is on. When Copy All does not fit on the clipboard, the Export Log pop-up (`dialog_log_export.xml`: `Screen.Intro`, `Row.Radio` TXT/JSON, `dialog_two_actions_cancel_first` Cancel/Okay) opens the system save screen. |
| Lorebook Entries | `activity_lorebook_entries.xml` | Shared | Header `Title.NearBack` plus `ChainedButton` and end icon | Partial | The description text is local 14sp; list item layout unconverted. |
| Lorebooks List | `activity_lorebooks_list.xml` | Shared | Header shared | Partial | List item layout and the add/search controls have not been audited. |
| Logit Bias Profiles | `activity_logit_bias_config_list.xml` | Shared | Header with trailing icon | Partial | List item layout unconverted. The floating Add button has no approved shared style family (none exists yet for FABs). |
| Logit Bias Entries | `activity_logit_bias_list.xml` | Shared | Header with trailing icon | Partial | Entry input fields and item layout not audited; same FAB note. |
| Personas List | `activity_persona_list.xml` | Shared | Header shared | Partial | List item layout unconverted; same FAB note. |
| Local Whisper Models | `activity_local_whisper_models.xml`; rows `item_local_whisper_model.xml` | Shared | Header shared and edge-to-edge | Partial | Row action buttons use `AppButton.Primary.Inline` (Download / Make active / Cancel) and `AppButton.Destructive.Inline` (Uninstall). Row card, row text, and labels still carry hardcoded attributes; not yet audited. |
| Local Whisper Storage | `activity_local_whisper_manage.xml` | Shared | Header shared | Partial | Body not audited. |
| Voice Settings | `activity_voice_settings.xml` | Shared | Header, shared toggle rows, the Voice Language selector, and a `Widget.App.Row.WithSubtitle` Voice navigation row opening the full-screen Voice Browser | Partial | The Select API Voice Models entry uses TitleOnly/TextColumn/Title/Chevron and sits in the Text to Speech section beneath the Voice Picker row. Section headings use `Widget.App.Section.Title`. Remaining tile-grid body components (TTS engine, STT engine, Hands-Free Timing, VAD Method) not audited; a few local attributes remain. |
| API Voice Models | `activity_api_voice_models.xml` | Shared | Simple ActionBar, canonical Endpoint/mode dropdowns, Quick Settings selector styles, Section title/hint, primary Add Model, Chart rows/cells and shared error dialogs | Shared | One outer vertical scroll contains form and table; table header/body share column widths and horizontal scrolling. Local width/height constraints keep text wrapping and row actions accessible. No existing shared styles changed. Code audit only; device review pending. |
| TTS Model Picker | Reuses `fragment_model_selector.xml` and `view_model.xml` | Shared | Existing View All search/model-row presentation with favorite/reasoning/routing controls hidden; shared section-hint status and shared error actions | Partial | Search and model-row styling intentionally remain the existing local presentation; no whole-screen conversion or device review is claimed. |
| TTS Provider Picker | `activity_tts_provider_picker.xml`, `view_tts_chart_row.xml`, `view_tts_preferred_order.xml` | Shared | Shared section/intro text, canonical routing dropdown, toggle row, chart rows/cells, inline icon actions (`Include.Action`), Filters button and shared error dialogs | Shared | Table widths are local composition shared by header/body; cells wrap to retain billing components and long identifiers. Radio/checkbox controls use Material theme defaults. Code audit only; device review pending. |
| TTS Provider Filters | `activity_tts_provider_filters.xml` | Shared | Close-panel header, four canonical dropdown rows, destructive Reset Filters | Shared | Local layout contains only TTS sorting choices; no shared text-filter state or privacy filters. Code audit only; device review pending. |
| API Voice Service | `activity_api_voice_service.xml`; rows `view_removable_list_row.xml` | Shared | Simple header via `ScreenChrome` | Shared | New screen built only from shared styles: canonical dropdowns, the shared selector row for AI Model, toggle row, section title/hint, standard field box, capped-list counter/notice, removable-entry list, and shared dialogs. Device review pending. |
| Voice Browser | `activity_voice_browser.xml`; rows `view_voice.xml`; dynamic filters `view_voice_filter.xml` | Shared | Shared simple header, canonical Provider/metadata dropdowns, theme-routed segmented location control, provider-neutral voice rows with separate selection and Preview/Download targets, and shared loading/empty/error treatments | Shared | Provider adapters own data/actions; the screen renders only normalized metadata. Saved API sources reuse the same dropdown, rows, filters, preview/editor controls and shared TTS error actions; the obsolete engine tile is removed from Voice & Speech. Device review of the API integration is pending. The manual Voice ID field and the manual-row remove control use the standard field, inline button and `Widget.App.VoiceBrowser.Remove`; device review pending. `fragment_select_voice.xml` remains because the advanced favorite-model picker still reuses that legacy generic list body; it is no longer the TTS voice selector. |
| Select Language (dialog) | `fragment_select_language.xml` | N/A (pop-up dialog, no ActionBar) | Same `MaterialAlertDialogBuilder` pop-up as before, unchanged presentation (title, RadioGroup list, Save/Cancel buttons); the custom title uses `Widget.App.PickList.Title`, and the RadioButton rows use `Widget.App.PickList.Row`/`TextAppearance.App.PickList.Unselected`/`.Selected` instead of a runtime-tinted hard-coded color for the checked-tile highlight | Partial | Only the row coloring was converted (owner ruling, Aug 13 2026: keep the dialog's look/interaction unchanged). The dialog chrome (title text style, Save/Cancel buttons) is still local/unaudited. |
| Advanced Voice Settings | `activity_voice_advanced.xml` | Shared | Header shared | Partial | Deliberately plain row structure is kept by design; ~48 local text attributes remain — convert gently without changing the row structure or removing any control. |
| Control Center | `activity_settings.xml` | Shared | Extensive shared row adoption (largest shared-style user in the app) | Partial | A handful of local hardcoded attributes remain; full component audit pending. |
| Audio Debugging | `activity_audio_debugging.xml` | Shared | Header shared | Partial | Body largely local. Debug-only screen, low priority. |
| Memory list scaffold (Worlds, User Personas, Roleplay Characters, Campaigns, Party Members, Tags) | `activity_memory_list_simple.xml` | Shared | One shared list scaffold reused by six list screens | Partial | Scaffold header is shared; list item layouts and the search field have not been audited. |
| Character Card | `activity_character_card.xml` | Partial | Many shared field/section styles | Partial | Header only partially on shared styles; several local attributes; needs a full component audit. The name and prompt validation lines share `Widget.App.Field.Error.PageInset`; activation prompt and core lorebook dropdown rows use `CompanionEditor.LinkedFieldRow`, `Dropdown.CanonicalValue.Fill`, and the existing `Row.Cog` gear. The Chat Signature Style section under Name is the shared `view_chat_signature.xml` (hidden for party members); the Memories button is the centered label-sized primary button with no icon (owner ruling, Oct 9 2026). |
| Campaign Detail | `activity_campaign_detail.xml` | Partial | A few shared pieces | Partial | Fields and buttons largely local. |
| World Detail | `activity_world_detail.xml` | Partial | A few shared pieces | Partial | Fields largely local. |
| Recovery Backup | `activity_recovery_backup.xml` | Unconverted | Shared button variants are present | Partial | No shared header; many local attributes remain. |
| Profile Images | `activity_profile_images.xml` | Unconverted | A couple of shared references | Partial | Mostly local; grid and controls not audited. |
| Chat | `activity_chat.xml`; message rows `view_assistant_user_message.xml` and `view_assistant_bot_message.xml` | Unconverted | Attachment strip and sent attachment rows use the shared `Include` family; sent rows expose direct removal and follow the message foreground; composer host/surface/bare actions (including the persistent Includes paperclip and its full-size highlight ring, `Widget.App.Chat.ComposerAction.Includes`) and Expand/Collapse controls use `Widget.App.Chat.Composer*`; both labeled composer pop-ups use `Widget.App.Chat.ActionMenu.*`; the bookmark strip, search field, counter, speaker-marker spacing, and user overflow control use the centralized `Widget.App.Bookmark.*` family; the bookmark titles and notes pop-up uses `Widget.App.BookmarkDetails.*` and the Chat Bookmarks page laid over the chat uses `Widget.App.ActionBar.*` and `Widget.App.ChatBookmarks.*`; the manual boundary uses `Widget.App.Chat.CompactionMarker`; the header bar, title (hidden for now), action icons, background-work icon (`Widget.App.Chat.HeaderAction.Activity`) with its `Widget.App.Chat.ActivityPopover` popover (the memory scan's Pause/Resume row uses `Widget.App.Chat.ActivityPopover.Row*`), the conversation-indexing icon (the same `Widget.App.Chat.HeaderAction.Activity` style, `ic_sync`; Step 12) with the shared Progress pop-up (`dialog_conversation_indexing.xml`: `Widget.App.ProgressDialog.*` including the new `Explanation`, `Widget.App.Dialog.Actions` with a `DialogActionRow` of `AppButton.Primary.Inline` Pause or Resume and Close), and error badge use the `Widget.App.Chat.Header*` family, with the tonal surface drawn in XML by `bg_surface_level4*` (no header color is set from code outside the paused AMOLED branch); the Thinking disclosure uses the complete `Widget.App.Chat.Thinking.*` family; blank conversations use `Widget.App.ConversationModeSelector` with centralized theme-role colors, dimensions, and animation | Partial | The named components are centralized and theme-ready, but the rest of the chat screen and message presentation still await the dedicated chat restyle phase with its view-ID contracts. Do not treat this partial conversion as a whole-screen reference. |
| Usage & Cost | `activity_token_pricing_details.xml`, `view_usage_section_pill.xml`, `view_usage_model_section.xml`, `view_usage_model_summary.xml`, `view_usage_provider_block.xml`, `view_usage_table_header.xml`, `view_usage_table_row.xml`, `view_usage_table_divider.xml`, `view_usage_price_fact.xml` | Custom approved | Shared back button and title typography; centered section pills (Chat, Image Generations, Summarizing, STT, TTS); one card per model holding its provider blocks (owner ruling, October 6 2026, replacing the separate provider cards); three-column usage/cost chart, cache-hit row, and three-column frozen pricing footer; every element through the `Widget.App.Usage.*` styles, dimens and theme roles, with no visual value written on any view (converted October 7 2026; before that the provider block, chart, price boxes and header carried inline values) | Custom approved | The section/model/provider hierarchy and compact accounting chart are unique to this screen. The pricing caption intentionally sits centered below Input, Output, and Cached. |
| Chat Drawer | `activity_chat_drawer.xml`, `view_flat_chat_row.xml`, `dialog_name_entry.xml` | N/A (fixed drawer rows) | Full-width fixed/scroll/fixed structure; flat identity rows use `Widget.App.FlatChatRow*`; folder Add/Rename uses `Widget.App.NameEntry.*`; management uses `CompactActionPopup` | Shared | The drawer deliberately overlays the existing live Chat view rather than restyling or reparenting its composer. With Lock Folder Location on, the complete expanded Folders container is held at the top on `Widget.App.DrawerSurface`, growing to show every expanded folder's chats (scrolling only when taller than the list area) with its heading always visible. With Pinned Chats Act Like Folders on, Pinned Chats is a collapsible row with the folder chevron. Unlocked folders retain the single scrolling hierarchy. |
| Folders | `activity_folders.xml`, `view_flat_chat_row.xml` | Shared (title only; back chevron) | `Widget.App.ActionBar`/`BackButton`/`Title`, `ScreenChrome` with the header joined to the top edge (`fitSystemBars`), `Widget.App.Folders.List`, and the same `DrawerHierarchyAdapter`/`Widget.App.FlatChatRow*` used in the drawer | Shared | Optional separate area opened from the drawer. Unrestricted scrolling, identical folder/chat indentation and management actions; Back returns to the open drawer. Source audited; on-device review pending. |
| App Appearance | `activity_app_appearance.xml` | Shared | `ActionBar`, `Page.Content`, `Section.Title`, `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`; header through `ScreenChrome` | Complete | Opened by the palette row at the top of Appearance. Chat-list image, bookmark, model, start-date, Show Memory Status on Chat List, Lock Folder Location, Open Folders in Separate Screen and Pinned Chats Act Like Folders under Folder Options, then Show Copy Button on Logs, Client Opens With Last Used Chat Open, Show Chat Memory Scan Status, Model Picker Recently Used and Enable Model Settings under Other Appearance Options. |
| Chat Settings | `activity_chat_settings.xml` | Shared | Toggle rows (`Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`); Chat Appearance, Chat Information, Chat Interface, and Identity sections; Show Chat Scrolling Navigation's Left Side / Right Side choice uses `Row.RadioGroup`/`Row.Radio`; `Section.Title.BeforeField` gap before the username label; header through `ScreenChrome` | Partial | The Rebuild Search Index button still uses the stock Material text-button style rather than an `AppButton` family. Opened from Appearance. |
| Chat Behaviors | `activity_chat_behaviors.xml` | Shared (simple screen header: back button and title, reaching the top edge) | `Page.Content`; Allow Message Visibility, Bookmark Titles and Notes, and Automatically Insert Second Asterisk toggle rows (`Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch`); header through `ScreenChrome` | Shared | Source audit; device review pending. Opened by the Chat Behaviors row under Chat Settings in Appearance & Behaviors. |
| Name Style | `activity_name_style.xml` | Shared | ActionBar via ScreenChrome; canonical dropdown rows; NameStyle saved-style panel and live preview; centered fixed-bottom SaveButton inheriting AppButton.Primary | Custom approved | Restore Original Style is intentionally a bold text-only button inside the saved-style box, without border, separate fill, checkbox, or popup. Reserved blank space before selection. Draft editing with explicit Save. Source audit; device review pending. |
| Search | `activity_search.xml`, `view_flat_chat_row.xml` | Shared (title only; no visual buttons) | Search uses `view_search_controls.xml`, preserving the existing search-field markup and assets; options use `Widget.App.Row.Toggle` / `Row.Switch`; results use `Widget.App.FlatChatRow*`; state text uses `Widget.App.Search.Status` | Shared | Search results extend the flat identity row only with verified match context and its stored date. |
| Memory Browser Settings | `activity_memory_browser_settings.xml` | Shared simple header (back navigation, no action buttons), `ScreenChrome` | `Page.Content` and the two standard `Row.Toggle`/TextColumn/Title/Subtitle/Switch rows | Shared | Source audit; device review pending. Both presentation settings default on. |
| Memory Browser (layout also used by Memory Companions, Model Rules, Model Rule Tags, and the RP tag and Model Rule tag views) | `activity_memory_list.xml` | Header with trailing action icons: `Widget.App.ActionBar.*` (`ChainedButton` for the secondary icon, `SecondaryButton` for the primary); the browser's primary icon is + (Add memory), replacing its floating button | Each memory card has the shared `Widget.App.MemoryTokens` word/token/bar meter at its top. The tools line uses `Widget.App.ListTools.*`; browser cards use `Widget.App.MemoryBrowser.Card` for the Quick Settings surface/outline with existing 16dp corners | Partial | Model Rules uses a local `view_model_rule_row.xml` with the shared Quick Settings card surface, normal `Row.Title`/`Row.Subtitle` text, and an outline-colored chevron; Add Rule is the far-right header action. The header and tools line are converted; the view dropdown (Memories, Pending, Archived) is `ListTools.ViewSelector` on the canonical dropdown, search field remains local; browser card typography and geometry use `Widget.App.MemoryBrowser.*` and existing field/icon families. The map legend uses shared dialog, row typography and a single trailing action style. The optional embedding warning precedes Companions and opens only on tap. |
| Memory Assistant | `activity_memory_assistant.xml` | Unconverted | The scan results area (Stage 6A) uses the shared `Widget.App.ResultNotice` family | Unconverted | Header, buttons, and rows local. |
| Memory Editor | `activity_memory_editor.xml` | Header with one trailing action icon (Save) | Header uses `Widget.App.ActionBar.*`; the Memory box uses `Widget.App.Field.Label.PageTop` and the `Widget.App.Field.ExpandableBox` / `ExpandedPanel` family; Scope, Type and Importance are `Widget.App.Page.ControlRow` lines with `Widget.App.Dropdown.CanonicalLabel`, `Widget.App.InfoButton` and `Widget.App.Dropdown.CanonicalValue.Trailing.Fill`; the Vibe field uses `Widget.App.Field.Label.AfterRow`, `Widget.App.Field.Hint` and `Widget.App.Field.Box.MemoryVibe`; the pinned complete-input token meter uses `Widget.App.MemoryTokens.Page` / `.Row` / `.Words` / `.Tokens` / `.Bar` (also visible in the expanded editor); the source lines under Tags use the `Widget.App.SourceLines` / `Widget.App.SourceLine` family | Partial | The associated-target and Lore Card pickers, Tags field and bottom buttons remain local. |
| Pending related memory and match details | `view_pending_related_match.xml` (in `view_memory_pending_card.xml`), match line in `view_review_memory_card.xml` | Shared component only | `Widget.App.MemoryMatch.Related`/`.Heading`/`.Preview`/`.Detail`/`.Additional` | Partial screens | New block uses only shared styles; the surrounding Pending card and Possible Match Review cards and headers keep their existing legacy components. Source audit; device review pending. |
| Pending-pair review actions | `view_pending_pair_actions.xml`, `view_pending_pair_intro.xml`, `view_pending_pair_keep.xml`, `view_pending_pair_open.xml`, `dialog_pending_pair_discard.xml` | Shared components only | `MemoryPair.*`, `Field.Label`/`Field.Box`, `Page.Content`, label-sized primary/destructive actions and `Dialog.Actions` | Partial screen | New components use shared appearance; existing comparison cards/header remain legacy. Source audit complete; ordinary CI inflates the actual controls. Physical-phone appearance/review effort remain unverified. |
| Memory length meter and save error | `view_memory_token_meter.xml`, `activity_memory_editor.xml`, `view_memory_browser_row.xml`, `view_memory_pending_card.xml`, `view_review_memory_card.xml` | Shared component only | `Widget.App.MemoryTokens` and `.Page` with shared row/counter/bar styles; save error on `App.MaterialAlertDialog` and `dialog_single_action.xml` | Partial screens | Token meter added to both editor modes and reading/review cards. Existing Pending/review and editor legacy components remain unchanged. Device visual review pending. |
| Memory Repair Settings (formerly Advanced Memory Settings) | `activity_advanced_memory_settings.xml` | Unconverted | None | Unconverted | Fields, headings and buttons are local. The embedding model downloads moved to Embedding Model and the Memory Search Test row to RAG Active Memory Settings, the former Memory Controls screen (Nov 16 2026); Rebuild Memory Index and its status line stay here. |
| Embedding Model | `activity_embedding_model.xml` | Shared | Simple header, `ScreenChrome`, `Page.Content`, `Screen.Intro`, `ModelDownloadList`, `Section.Hint` | Partial | Built from shared styles on Nov 16 2026; not yet inspected on a device. Each model row reuses `view_embedding_model_row.xml`, which has not been audited. |
| Memory Search Test | `activity_memory_search_test.xml`, `view_memory_search_result.xml` | Shared simple header (back button and title), `ScreenChrome` | `Page.Content`; `Section.Title`/`Section.Hint`; Test As canonical dropdown row (`Page.ControlRow`, `Dropdown.CanonicalLabel`, `Dropdown.CanonicalValue.Trailing.Fill`); message `Field.Box`; Test, Use in Chats and Reset to Defaults buttons (`AppButton.Primary.Inline*`, `AppButton.Destructive.Inline*`); search numbers as the plain parameter list (`PlainParameter.Header` on `ParameterSectionHeader`, `SamplingParameterControl`) and number rows (`Row.Number`); result cards and preview use the `Widget.App.SearchTest.*` family; the shared discard-changes dialog | Shared | Source audit; device review pending. Opened from Advanced Memory Settings → Debug. |
| Model Rule Editor | `activity_model_rule_editor.xml` | Shared | Header uses `ActionBar`/`BackButton`/`Title.NearBack`/`SaveButton`; rule field (`Field.Label`/`.Box`/`.Hint`), Applied Models/Add Model/Tags sections (`Section.Title`/`.Hint`), Current Chat Model row (`ModelRuleEditor.CurrentModel`/`CurrentModelLabel`, `RemovableList.Row`, `AppButton.Primary.ModelRuleCurrentAdd`), full-width Choose AI Model (`AppButton.Primary.ModelRuleChoose`), selected-model rows (`RemovableList.Row`, `Row.TextColumn`/`Title`/`Subtitle`, `RemovableList.Remove`), primary actions, and removable tag chips (`Widget.App.Chip.Removable`), and the shared discard-changes dialog | Shared | Current Chat Model shows the chat's current model and connection; its Add button adds that exact endpoint/model pair and is disabled once it is on the rule, and the section is hidden when there is no current chat model. Choose AI Model becomes Add Another AI while targets exist and opens the shared Favorites / Recent / View All picker in a return-only mode. Every target has its own model/endpoint row with a trailing remove X; unavailable targets retain their warning. The editor has no separate endpoint or Add Model step. Tag entry uses `TagEntry.Row`/`Frame`/`Input` and `AppButton.Primary.TagEntry`; the stationary frame owns the outline independently of editable-text scrolling. Selected tag chips follow the entry row. Page gutters, control spacing, rule-text alignment and size-counter alignment are stylesheet-owned; existing legacy palette code remains. Device visual verification pending. |
| Card Entry Editor | `activity_card_entry_editor.xml` | Unconverted | None | Unconverted | Large editor (30+ inputs), all local field styling. |
| Companion Detail | `activity_companion_detail.xml` | Unconverted | None | Unconverted | Buttons and image treatment local. |
| API Endpoints List | `activity_api_endpoint_list.xml` | Shared | Each row (`view_api_endpoint_item.xml`) uses `Widget.App.Row.WithSubtitle`/`TextColumn`/`Title`/`Subtitle`/`Chevron` (profile name as title, provider as subtitle, no leading icon) | Shared | None. The FAB has no approved shared style family (none exists yet for FABs). |
| About | `activity_about_new.xml` | Unconverted | None | Unconverted | Buttons rely on the theme-default `App.Button` shape only. |
| Documentation | `activity_documentation.xml` | Unconverted | None | Unconverted | Header local. |
| Lorebook Debug | `activity_lorebook_debug.xml` | Unconverted | None | Unconverted | Debug-only screen, low priority. |
| Main launcher/router | No layout; `MainActivity` is a startup gate only | N/A | No visible components | Retired surface | The old Chats/Playground tab host and bottom navigation were removed at the drawer activation gate. Ordinary launch replaces the task with one blank Chat-mode conversation. |
| Onboarding (Welcome, Purpose, Activation, Terms) | `activity_welcome.xml`, `activity_purpose.xml`, `activity_activation.xml`, `activity_terms.xml` | Unconverted | None | Unconverted | Keep the flow and manifest entries intact when converting. |
| Crash Reporter | `activity_crash.xml` | Unconverted | None | Unconverted | Buttons rely on the theme default only. |
| Chat Storage Locked | `activity_chat_storage_locked.xml` | Unconverted | None | Unconverted | Buttons rely on the theme default only. |
| Translator | `activity_translator.xml` | Unconverted | None | Unconverted | — |
| Image Browser | `activity_imageview.xml` | N/A | Minimal viewer UI | Unconverted | — |
| AI Photo Editor | `activity_ai_photo_editor.xml` | Unconverted | None | Unconverted | — |
| Photo Variations | `activity_variations.xml` | Unconverted | None | Unconverted | — |
| Fine-tune (Jobs, New Job, Job Info) | `activity_fine_tune_jobs.xml`, `activity_fine_tune_new_job.xml`, `activity_fine_tune_job_info.xml` | Unconverted | None | Unconverted | — |
| Profile Image Framing | `activity_profile_image_framing.xml` | Unconverted | None | Unconverted | Its rotation dialog is also unconverted. |
| Generated Image Gallery | `activity_image_gallery.xml`, `view_generated_image_gallery_tile.xml` | Shared | `ActionBar`, canonical gallery dropdowns, compact Show Labels switch, Profile Images selection vocabulary, `CompactActionPopup`, shared cancel-first confirmation | Shared | Drawer navigation is intentionally deferred to drawer implementation Phase 6. |
| Component gallery (developer) | `activity_material.xml` | Custom approved | Developer-only Material component gallery | Custom approved | Redesign plan §7.3: leave untouched. |
| Chats List tab | `fragment_chats_list.xml` | N/A | Chat rows (`view_chat_name*.xml`), search, FABs | Unconverted | Row design is reused by the future drawer — convert together with the drawer work. |
| Playground tab / embedded panel | `fragment_playground.xml` | N/A | The same fragment and shared request runner serve both hosts; mode-selector appearance belongs to `Widget.App.ConversationModeSelector` in the Chat host | Unconverted | Playground fields and action controls retain their existing local appearance; Phase 5 changes hosting and request reuse, not their visual system. |
| Settings tile | `fragment_tile.xml` | N/A | The tile component used by tile grids | Unconverted | The redesign plan replaces tiles with rows/cards in its Phase 5; convert or retire with that decision. |
| Add Chat dialog | `fragment_add_chat.xml` | N/A | Fields, action buttons | Unconverted | — |
| Message Edit dialog | `fragment_message_edit.xml` | N/A | Field, action buttons | Unconverted | — |
| Report Content sheet | `fragment_report_content.xml` | N/A | Five stock-styled buttons, field | Unconverted | — |
| Edit API Endpoint sheet | `fragment_edit_api_endpoint.xml` | N/A | Large floating-hint field set | Unconverted | Possibly superseded by the API Endpoint Editor screen — confirm which is live before converting. |
| Edit Lorebook Entry sheet | `fragment_edit_lorebook_entry.xml` | N/A | Fields | Unconverted | The Edit Lorebook sheet became the full-screen `activity_edit_lorebook.xml` (see above); this entry sheet is still a pop-up. |
| Edit Bias Config sheet | `fragment_edit_bias_config.xml` | N/A | Fields | Unconverted | — |
| Picker sheets (Favorite Model, Activation Prompt, System) | `fragment_select_voice.xml`, `fragment_activation_prompt.xml`, `fragment_system.xml` | N/A | Pick tiles / option lists | Unconverted | `fragment_select_voice.xml` has a legacy name but is still used by the advanced favorite-model picker; the TTS Voice Browser no longer uses it. The owner-approved "checked tile" pick pattern exists for some pickers; audit each against it before converting. |
| Card dialogs | `dialog_add_to_card.xml`, `dialog_delete_companion.xml` | N/A | Dialog bodies | Unconverted | — |
| List item layouts (`view_*_item*.xml` and similar) | various | N/A | Rows rendered inside list screens | Unconverted | 26 of 34 item layouts contain no shared styles; convert each together with its parent list screen (gaps noted per screen above). |
| Image Generation | `activity_image_generation_settings.xml`, `view_image_setting_dropdown.xml`, `view_image_setting_text.xml`, `view_image_setting_number.xml` | Shared | Shared action bar and ScreenChrome, toggle rows first, Image Generation Options section, model navigation row and fetched model controls; canonical dropdowns with AppDropdown; labels inherit Row.Title to match toggles; numeric/text inputs use stationary Field.Box frames; composition dimensions and appearance live in Widget.App.ImageGeneration styles | Shared | Provider/model scoped settings replace fixed shape/quality lists. The Model row opens the shared tabs with separate image favorites, recents and pins; View All chooses the API profile and reads only confirmed image catalogs. Device visual verification pending. Values and bounds come from authoritative runtime metadata. No screen-local colors, text sizes, or dp values. |
| Chat/Image Deletion (dialog) | `dialog_two_actions_cancel_first.xml`, `dialog_three_actions_row.xml` | N/A | `App.MaterialAlertDialog`; ordinary and keep-images states use the shared centered cancel-first two-action layout; the explicit Cancel / Delete Chat Only / Delete All state uses the shared side-by-side three-action row and shared dialog-action style families | Shared | One coordinator supplies policy and wording to current-chat, edit-dialog, legacy swipe, bulk, and future folder callers; no caller owns a local destructive bypass. |
| Image Confirmation Card (in-chat) | `view_image_confirmation_card.xml` | N/A (inline chat row, no header) | Title (`Row.Title`), collapsed prompt (`Row.Subtitle`, shown in full when expanded), Create (`AppButton.Primary.Inline`), Cancel (`AppButton.Destructive.Inline`), View Prompt (`AppButton.Primary.Inline`) | Shared | None. View Prompt is a secondary-role action correctly using `AppButton.Primary.Inline` per the standing rule that Secondary defers to Primary until a distinct style is approved (owner ruling, July 29 2026 — see `ui-style-guide.md`). |
| Creating Image Row (in-chat) | `view_image_progress_card.xml` | N/A (inline chat row, no header) | Title (`Row.Title`), Cancel (`AppButton.Destructive.Inline`); container reuses the assistant bubble background drawable, the same composition as the confirmation card | Shared | None. Transient row — shown only while a generation is running, never persisted. |
| Generated Image Prompt (dialog) | `dialog_generated_image_prompt.xml` | N/A (dialog, header is a `Row.Title` + close button) | Image Prompt heading (`Row.Title`) with a borderless close button, read-only prompt and summary `TextView`s, `Widget.App.Section.Title` for the Summarized Image Text heading, `Widget.App.Field.Box` for the edit field, Edit/Save (`AppButton.Primary.Inline`) and Cancel (`AppButton.Destructive.Inline`) | Shared | The two body `TextView`s are plain read-only text (selectable provenance), matching the prior read-only dialog; only the summary field and the Edit/Save/Cancel row are new, all shared styles. |
| Logging Preferences (was Alerts, Errors & Logs) | `activity_alert_debug_menu.xml` | Partial | Most toggle rows, section headings, log rows, and chevrons use the page's own local composition (it predates the shared row styles); the System Logs toggle and its retention rows use the shared `Row.Toggle` and `Row.Number` styles; the retention inputs — including the new Image Generation Log pair — use the shared `Widget.App.Field.NumberBlank`; the over-ceiling notice uses the shared single-action dialog; the title-only Keyboard Chat Interaction Debugging switch uses the shared `Row.Toggle`/`TextColumn`/`Title`/`Switch` styles; the conversation indexing log switches (Indexing Error Details, Indexing Activity, Detailed Indexing Diagnostics) use the shared `Row.Toggle` styles and the Indexing Log's retention rows the shared `Row.Number` styles, shown only while either Indexing Log switch is on | Partial | The image-generation additions deliberately mirror the page's established local toggle/retention/row composition so the page stays uniform; converting the whole page to `Row.Toggle`/`Row.TitleOnly`/`Section.Title` is a separate audit-and-convert pass, not something one feature's rows should do alone. |
| Log viewer header and search | `activity_logs.xml` (header and search panel only) | Shared | Header uses `ActionBar.Title.NearBack`, `ActionBar.ChainedButton` (Voice Debug log jump and Export Logs) and `ActionBar.SecondaryButton` (Search); the search strip uses `ActionBar.SearchPanel` and `SearchPill.InPanel` | Partial | The Clear/Copy buttons and scroll area keep their earlier local layout values; only the header and search strip were converted. No device check done yet. |
| Export Logs | `activity_log_export.xml`, `view_log_export_choice.xml`, `dialog_log_export_ready.xml` | Shared | Simple header, page/section styles, radio rows, canonical field/dropdown, `LogExport` checkbox/footer styles, primary buttons and wrapping dialog actions | Shared | Source audit and layout-inflation coverage added; phone appearance and save/share app interaction remain unverified. |

| Alert Sounds | `activity_alert_sounds.xml` | Shared | Shared action bar with ScreenChrome and fitSystemBars; `Page.Content` body; the Sound Alert for Model Errors switch uses `Row.Toggle`/`TextColumn`/`Title`/`Subtitle`/`Switch` | Shared | No device check done yet. |

All screens or layouts not listed above are **Unaudited** in this map until their current layouts and relevant code are checked. Note on buttons: `MaterialButton`s without an explicit style still inherit the shared semi-square `App.Button` default from the theme; "Unconverted" rows above mean no explicit shared-style adoption, not that buttons render with the old pill shape.

## Shared header-title fitting

Non-chat screen and panel header titles now share the `Widget.App.HeaderTitle` two-line sizing policy, including older headers whose other elements remain unconverted. Compact titles keep their previous 20sp maximum; ordinary titles keep 24sp, and the shared minimum is the 18sp section-heading size. Centered, trailing-action, close-panel, standalone-page, and gallery selection-count variants preserve their different positions. This title-only change does not convert the rest of any legacy header or screen. Chat's header remains independent and unchanged.

## Orphaned and unreachable code

The orphaned layouts, dead screens, and unused wiring identified by the audit (old About layout, data-sources screens, hollow debug activity, Remove Ads, thanks/donation screen, legacy API host dialogs, network-error dialog, web-view dialog, the PWA theme and colors, the Tips screen and tab, the Tools tab, the store-reviewer instructions screen, and the unused beta bottom menu) were removed with owner approval. Git history preserves them. No orphaned candidates are currently known; add any newly discovered ones here as a pending owner decision before deleting anything.

## Retained Inactive Display Code

| Component or mechanism | Status | Direction |
|---|---|---|
| Legacy per-screen AMOLED recoloring and its dedicated control | Legacy / remove | Existing code does not make this mechanism a requirement. It is not part of the future shared theme architecture. Do not spend work preserving, expanding, restyling, repairing for appearance, or routing new shared components through it. The replacement theme system should use shared semantic colors, styles, and theme or palette definitions instead of per-screen recoloring. |

## Audit record format

Add one concise row per screen or genuinely shared layout family:

| Screen | Layout | Header | Repeated body components | Status | Current gap or exception |
|---|---|---|---|---|---|
| Screen name | `layout_name.xml` | Shared / Partial / Unconverted / Custom approved / N/A | Short component summary | Status | Only the current gap or approved exception |


Prompt library search (Nov 6 2026): Companions (`activity_persona_list.xml`),
Activation Prompts and System Prompts use the existing trailing-action header
styles (`Title.NearBack` / `SecondaryButton`). Glamour Studio alone opts into
`activity_prompt_memory_list.xml`, replacing its always-visible memory search
field. These four screens and app Search share `view_search_controls.xml`,
preserving the existing search-field appearance and using existing toggle styles. No new visual
style definitions were introduced. Other memory-list layouts are unchanged.

Parallel-model Allow Image Generation control: `view_parallel_model_image_policy.xml` uses `Widget.App.ParallelModels.AllowImages` (shared Row.Toggle alias), Row.TextColumn/Title/Subtitle/Switch. Prepared, unexposed component only; no setup/settings page or device visual audit is claimed.

Parallel response group controls: `view_parallel_response_controls.xml` uses `Widget.App.ParallelResponse.Controls` / `.Tab`, Row.Subtitle status, subtitle-color primary star, and shared destructive inline stop buttons. The selected answer retains the ordinary text, reasoning, image and action rendering. Source inspection only; instrumentation and device acceptance pending.


## Preserved Layout Variants

These variants lift existing layout attributes into the shared stylesheet without changing values. They preserve the original parent style. Identical attribute sets are shared only by the same widget class. Dimension names identify the widget class, property, and exact former value; different properties and different classes stay independent.

This is an extraction checkpoint, not a claim of completed screen conversion. Runtime styling and rendered verification are still required. Do not use these variants to invent new UI; use the semantic component families documented above. A preserved difference remains a variant until an explicit design change authorizes changing it.

`python3 .github/scripts/verify-appearance-extraction.py` expands the lifted attributes and checks them against the pre-extraction layout contract. It also checks that every extracted dimension retains its exact number and unit. This check does not replace emulator screenshots.

The complete style and named-value index appears at the end of this document.

## Rendered Preservation Checks

The **Appearance Preservation** workflow builds the recorded original production source and the proposed source as separate debug APKs. It injects the same debug-only screenshot host and layout catalog into the original tree. Both APKs render every converted layout on the same Android 15 emulator at 360 × 800dp with normal and 150% text. Missing images, failed inflation, different dimensions, or any changed pixel fail the comparison; the workflow archives both image sets and differences.

The harness also renders 32 programmatic component states: crop images and rotation dials, parameter headers, conversation-mode choices, normal/error/disabled fields, determinate progress indicators, both existing dialog variants, and the production dropdown with a disabled option. These exercise production constructors and state methods. They do not establish complete live navigation or every data-populated screen and hidden state; that coverage remains unverified. No final screenshot pass is claimed until the latest workflow succeeds. The snapshot host adds no production screen or navigation route.


## Remaining Layout Color Roles

These independent roles retain the exact existing color-resource targets. Complete themes must define each role. They control the preserved layout variants; transparent backgrounds and theme-aware dropdown state lists remain shared immutable/state resources. Decorative wash colors retain their current static values; wallpaper-driven coloring is not restored.

| Theme Role | Current Exact Target |
|---|---|
| `appBackdropColor` | `@color/black` |
| `appFieldAccentTextColor` | `@color/button` |
| `appErrorIndicatorColor` | `@color/error` |
| `appDecorativePanelBackgroundColor` | `@color/harmonized_blur_background` |
| `appDecorativeWashStartColor` | `@color/harmonized_blur_foreground1` |
| `appDecorativeWashEndColor` | `@color/harmonized_blur_foreground2` |
| `appTextMarkerColor` | `@color/marker` |
| `appMemorySearchHintColor` | `@color/memory_hint_soft` |
| `appDecorativeTextColor` | `@color/on_blur_monotone` |
| `appDecorativeSecondaryTextColor` | `@color/on_blur_monotone_secondary` |
| `appSuccessTextColor` | `@color/success` |
| `appPlainFieldTextColor` | `@color/text_field` |
| `appMaterialFieldTextColor` | `@color/text_hint` |
| `appDecorativeTintColor` | `@color/tint_on_blur_monotone` |
| `appWarningBackgroundColor` | `@color/warn_bg` |

### Base Theme Component Defaults

These aliases inherit the pinned Material library’s current defaults without changing a property. The centered explicit `App.MaterialAlertDialog` remains a distinct existing variant; assigning it to the one currently default-style dialog would change that dialog’s alignment. Plain `EditText` defaults remain untouched because the composer uses them.

| Theme Setting | Shared Style | Unchanged Parent |
|---|---|---|
| `materialAlertDialogTheme` | `ThemeOverlay.App.AlertDialog.Default` | `ThemeOverlay.Material3.MaterialAlertDialog` |
| `popupMenuStyle` | `Widget.App.PopupMenu.Default` | `Widget.Material3.PopupMenu` |
| `listPopupWindowStyle` | `Widget.App.PopupMenu.List.Default` | `Widget.Material3.PopupMenu.ListPopupWindow` |
| `circularProgressIndicatorStyle` | `Widget.App.ProgressCircular.Default` | `Widget.Material3.CircularProgressIndicator` |
| `textInputStyle` | `Widget.App.TextInput.Default` | `Widget.Material3.TextInputLayout.OutlinedBox` |


## Runtime Color Roles

`UiAppearance.color` and `.colors` read colors and state lists from the current context’s theme. They contain no fixed palette fallback. Runtime binders and state changes keep their original conditions and data. The runtime extraction catalog records each replaced color read, its unchanged default target, and a checksum proving that reversing those reads recovers the original implementation.

| Theme Role | Unchanged Default Target |
|---|---|
| `appAccentForegroundColor` | `@color/accent_900` |
| `appDefaultPromptMarkerColor` | `@color/light_green` |
| `appDisabledIconColor` | `@color/disabled_icon` |
| `appLogErrorHighlightColor` | `@color/light_red` |
| `appModelSelectedTextColor` | `@color/accent_250` |
| `appSelectedTileSubtitleColor` | `@color/text_subtitle_inv` |
| `appSelectedTileTitleColor` | `@color/text_title_inv` |
| `appSubtleTextColor` | `@color/text_subtitle` |
| `appSwipeDeleteActiveBackgroundColor` | `@color/delete_tint_active` |
| `appSwipeDeleteBackgroundColor` | `@color/delete_tint` |
| `appSwipePinActiveBackgroundColor` | `@color/pin_tint_active` |
| `appSwipePinBackgroundColor` | `@color/pin_tint` |
| `appTextColor` | `@color/text` |
| `appTitleTextColor` | `@color/text_title` |
| `appTransparentColor` | `@color/transparent` |
| `appWindowBackgroundColor` | `@color/window_background` |

The platform small-spinner variant keeps its `?android:attr/progressBarStyleSmall` reference, so Android retains its API-specific appearance. Its existing 22dp width and height now come from separately named shared dimensions; there is no new fixed parent substituting for the platform theme.


## Programmatic Appearance Values

UiAppearance reads runtime colors, dimensions, opacity and typography from shared resources and the current theme. Its pixels method preserves truncation toward zero. Raw pixels remain pixels. Logical dp calculations retain their original integer arithmetic, including summing chart widths before conversion. The drawer system-default font marker preserves its former null typeface. A complete future theme may supply a font resource or family instead. That choice is independent from the existing Noto Sans UI family because those current fonts differ.

## Complete Resource Index

This is the single generated resource index. Every style is listed with its exact
parent and item values; every named dimension and color is listed unchanged.
Read the component guidance above before adding an element. Preserve existing
variants rather than making different current numbers equal.

Shared drawables and color state lists are stylesheet assets. Android vector
path data describes icon artwork, and layout constraints describe structure.
User-selected signature fonts and sizes remain user settings. Document-export
formatting belongs to the exported document, rather than the screen theme.

The build requires Python 3 and runs the UI appearance guard before preBuild.
The guard has no per-line suppression list. Owner-frozen chat input, keyboard,
speech and AMOLED files and branches are outside the editable migration scope.
The source preservation check and paired screenshots are separate checks.

### Shared Styles

| Style | Exact Parent | Items |
|---|---|---|
| `App.Button` | `Widget.Material3.Button` | shapeAppearanceOverlay = @style/ShapeAppearance.App.Button |
| `App.ExposedTextField` | `Widget.Material3.TextInputLayout.OutlinedBox.ExposedDropdownMenu` | materialThemeOverlay = @style/ThemeOverlay.Material3.TextInputEditText.OutlinedBox |
| `App.MaterialAlertDialog` | `MaterialAlertDialog.Material3` | buttonBarNegativeButtonStyle = @style/App.NegativeButtonStyle; buttonBarPositiveButtonStyle = @style/App.PositiveButtonStyle; materialAlertDialogTitleTextStyle = @style/App.MaterialAlertDialog.Title; materialAlertDialogTitlePanelStyle = @style/App.MaterialAlertDialog.TitlePanel |
| `App.MaterialAlertDialog.Title` | `MaterialAlertDialog.Material3.Title.Text` | android:gravity = center; android:textAlignment = center |
| `App.MaterialAlertDialog.TitlePanel` | `MaterialAlertDialog.Material3.Title.Panel` | android:gravity = center |
| `App.NegativeButtonStyle` | `Widget.Material3.Button.TextButton.Dialog` | android:textColor = ?attr/colorAccent |
| `App.PositiveButtonStyle` | `Widget.Material3.Button.TextButton.Dialog` | android:textColor = ?attr/colorAccent |
| `App.VoiceIdentityDialog` | `App.MaterialAlertDialog` |  |
| `AppButton.Destructive` | `AppButton.Primary` |  |
| `AppButton.Destructive.DialogAction` | `AppButton.Destructive` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.42 |
| `AppButton.Destructive.Inline` | `AppButton.Destructive` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `AppButton.Destructive.Inline.Centered` | `AppButton.Destructive.Inline` | android:layout_gravity = center_horizontal |
| `AppButton.Destructive.Inline.Centered.BelowStatus` | `(implicit)` | android:layout_marginTop = @dimen/section_status_action_gap |
| `AppButton.Destructive.Inline.MemoryPair` | `AppButton.Destructive.Inline` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `AppButton.Destructive.Inline.SearchTestPair` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/search_test_action_pair_gap |
| `AppButton.Primary` | `Widget.Material3.Button` | shapeAppearanceOverlay = @style/ShapeAppearance.AppButton; android:textAppearance = @style/TextAppearance.App.Button; android:gravity = center |
| `AppButton.Primary.Dialog` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.6; layout_constraintStart_toStartOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent; layout_constraintBottom_toBottomOf = parent |
| `AppButton.Primary.DialogAction` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.42 |
| `AppButton.Primary.Inline` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `AppButton.Primary.Inline.BookmarkSearch` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/bookmark_search_gap |
| `AppButton.Primary.Inline.Centered` | `AppButton.Primary.Inline` | android:layout_gravity = center_horizontal |
| `AppButton.Primary.Inline.Centered.BelowDialogRow` | `(implicit)` | android:layout_marginTop = @dimen/dialog_action_line_gap |
| `AppButton.Primary.Inline.Centered.BelowIntro` | `(implicit)` | android:layout_marginTop = @dimen/screen_intro_action_gap |
| `AppButton.Primary.Inline.End` | `AppButton.Primary.Inline` | android:layout_gravity = end |
| `AppButton.Primary.Inline.MemoryPair` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `AppButton.Primary.Inline.SearchTest` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/search_test_action_gap |
| `AppButton.Primary.Inline.Trailing` | `(implicit)` | android:layout_marginStart = 8dp |
| `AppButton.Primary.ModelRuleAccept` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/field_label_page_top_gap |
| `AppButton.Primary.ModelRuleChoose` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/model_rule_editor_control_gap |
| `AppButton.Primary.ModelRuleCurrentAdd` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = @dimen/tag_entry_action_gap |
| `AppButton.Primary.TagEntry` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:layout_marginStart = @dimen/tag_entry_action_gap; android:layout_marginTop = 0dp |
| `AppButton.Secondary` | `AppButton.Primary` |  |
| `AssistantWindowAnimation` | `android:Animation` | android:windowEnterAnimation = @anim/assistant_entry; android:windowExitAnimation = @anim/assistant_exit; android:activityOpenEnterAnimation = @anim/assistant_entry; android:activityOpenExitAnimation = @anim/assistant_exit; android:activityCloseEnterAnimation = @anim/assistant_entry; android:activityCloseExitAnimation = @anim/assistant_exit; android:inAnimation = @anim/assistant_entry; android:outAnimation = @anim/assistant_exit; android:fragmentOpenEnterAnimation = @anim/assistant_entry; android:fragmentOpenExitAnimation = @anim/assistant_exit; android:fragmentCloseEnterAnimation = @anim/assistant_entry; android:fragmentCloseExitAnimation = @anim/assistant_exit |
| `AssistantWindowStyle` | `Widget.Design.BottomSheet.Modal` | android:background = @android:color/transparent |
| `AssistantWindowTheme` | `Theme.Design.BottomSheetDialog` | appFontFamily = @font/default_font; bottomSheetStyle = @style/AssistantWindowStyle; colorPrimary = @color/accent_500; colorOnPrimary = @color/white; colorSecondary = @color/accent_100; colorOnSecondary = @color/black; colorAccent = @color/accent_900; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border; android:windowAnimationStyle = @style/AssistantWindowAnimation; android:typeface = sans; android:fontFamily = ?attr/appFontFamily; android:backgroundDimAmount = 0.4; android:windowIsFloating = false |
| `Base.Theme.App` | `Theme.Material3.Dark.NoActionBar` | appCropScrimColor = @color/preserved_crop_scrim; appApiEndpointEditorActivityPreservedAppearance2 = 1; appApiEndpointEditorActivityPreservedAppearance3 = 180; appApiEndpointEditorActivityPreservedAppearance4 = 0; appApiEndpointEditorActivityPreservedAppearance5 = 0; appApiEndpointEditorActivityPreservedAppearance6 = 16; appChooseProviderActivityPreservedAppearance2 = 1; appChooseProviderActivityPreservedAppearance9 = 180; appChooseProviderActivityPreservedAppearance10 = 0; appChooseProviderActivityPreservedAppearance11 = 0; appChooseProviderActivityPreservedAppearance12 = 16; appChooseProviderActivityPreservedAppearance13 = 0; appChooseProviderActivityPreservedAppearance14 = 16; appChooseProviderActivityPreservedAppearance15 = 0; appChooseProviderActivityPreservedAppearance16 = 16; appLoreBooksListActivityPreservedAppearance9 = 1; appMemoryBackupRestoreActivityPreservedAppearance8 = 1; appCampaignDetailActivityPreservedAppearance2 = 1; appMemoryFilterPanelActivityPreservedAppearance4 = 1; appModelRuleTagsActivityPreservedAppearance2 = 8388611; appModelRuleTagsActivityPreservedAppearance3 = 1; appFavoriteModelListAdapterPreservedAppearance1 = 1; appFavoriteModelListAdapterPreservedAppearance2 = 1; appFavoriteModelListAdapterPreservedAppearance3 = 0.82; appFavoriteModelListAdapterPreservedAppearance4 = 0.82; appModelListAdapterPreservedAppearance1 = 0.82; appModelListAdapterPreservedAppearance2 = 0.82; appConversationModeSelectorPreservedAppearance5 = 0; appConversationModeSelectorPreservedAppearance6 = 8388627; appConversationModeSelectorPreservedAppearance7 = 0; appConversationModeSelectorPreservedAppearance8 = 16; appConversationModeSelectorPreservedAppearance9 = 17; appConversationIndexingIconPreservedAppearance1 = 0; appConversationPreviewSheetPreservedAppearance1 = 0.92; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3 = 1; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4 = 1; appChatsListFragmentPreservedAppearance1 = 0; appChangeUsernameDialogPreservedAppearance1 = 1; appChatExportDialogPreservedAppearance1 = 1; appEditChatTitleDialogPreservedAppearance1 = 1; appHintConfirmDialogPreservedAppearance1 = 1; appIncludeEditDialogPreservedAppearance1 = 1; appPromptVariantEditorPreservedAppearance1 = 0; appPromptVariantEditorPreservedAppearance2 = 1; appCropWindowFraction = 0.82; appCropCornerGuideFraction = 0.12; appParameterSectionHeaderPreservedAppearance1 = 16; appDrawerFontFamily = system-default; appSearchResultAdapterBoldTextStyle = 1; appDrawerRegularTextStyle = 0; appDrawerEmphasisTextStyle = 1; appActiveMemoriesActivityBoldTextStyle = 1; appRotationMajorTickHeight = 0.5; appRotationMinorTickHeight = 0.3; appRotationPointerTop = 0.15; appRotationPointerBottom = 0.85; appAppDropdownNormalTextStyle = 0; appAppDropdownBoldTextStyle = 1; appMemoryPossibleMatchReviewActivityBoldTextStyle = 1; appWorldDetailActivityBoldTextStyle = 1; appSelectedChatBackgroundColor = @color/accent_300; appAvatarEpicBackgroundColor = @color/tint_epic; appAvatarEpicForegroundColor = @color/gpt_icon_epic; appAvatarRedBackgroundColor = @color/tint_red; appAvatarRedForegroundColor = @color/gpt_icon_red; appAvatarYellowBackgroundColor = @color/tint_yellow; appAvatarYellowForegroundColor = @color/gpt_icon_yellow; appAvatarPurpleBackgroundColor = @color/tint_purple; appAvatarPurpleForegroundColor = @color/gpt_icon_purple; appAvatarGreenBackgroundColor = @color/tint_green; appAvatarGreenForegroundColor = @color/gpt_icon_green; appAvatarOrangeBackgroundColor = @color/tint_orange; appAvatarOrangeForegroundColor = @color/gpt_icon_orange; appAvatarBlueBackgroundColor = @color/tint_blue; appAvatarBlueForegroundColor = @color/gpt_icon_blue; appAvatarCyanBackgroundColor = @color/tint_cyan; appAvatarCyanForegroundColor = @color/gpt_icon_cyan; appCategoryMusicSampleColor = @color/tint_cat_music; appCategoryDevelopmentSampleColor = @color/tint_cat_development; appCategoryProductivitySampleColor = @color/tint_cat_productivity; appCategoryGamingSampleColor = @color/tint_cat_gaming; appCategoryEducationSampleColor = @color/tint_cat_education; appCategoryArtSampleColor = @color/tint_cat_art; appCategoryBusinessSampleColor = @color/tint_cat_business; appCropGuideColor = @color/white; appCropCanvasBackgroundColor = @color/black; appCardWordCountAlertColor = @color/card_count_alert; appTagChipBackgroundColor = @color/accent_100; appGalleryBadgeIconColor = @color/white; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1 = 1; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55 = 0.55; appPreservedChatListAdapterItemViewAlphaOpacity1 = 1; appPreservedLoreBookItemAdapterUiAlphaOpacity1p0 = 1.0; appPreservedLoreBookItemAdapterUiAlphaOpacity0p5 = 0.5; appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55 = 0.55; appPreservedMaterialAdapterColorDrawableAlphaOpacity150 = 150; appPreservedChooseProviderActivityAlphaOpacity0p3 = 0.3; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1 = 1; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5 = 0.5; appPreservedRotationDialViewAlphaOpacity160 = 160; appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1 = 1; appPreservedDedicatedModelRowsViewAllAlphaOpacity1 = 1; appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity0p38 = 0.38; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1 = 1; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5 = 0.5; appPreservedExperimentalModelBlockAlphaOpacity1 = 1; appPreservedExperimentalModelBlockAlphaOpacity0p5 = 0.5; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1 = 1; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity1 = 1; appModelSelectedTextColor = @color/accent_250; appAccentForegroundColor = @color/accent_900; appSwipeDeleteBackgroundColor = @color/delete_tint; appSwipeDeleteActiveBackgroundColor = @color/delete_tint_active; appDisabledIconColor = @color/disabled_icon; appDefaultPromptMarkerColor = @color/light_green; appLogErrorHighlightColor = @color/light_red; appSwipePinBackgroundColor = @color/pin_tint; appSwipePinActiveBackgroundColor = @color/pin_tint_active; appSelectedTileSubtitleColor = @color/text_subtitle_inv; appSelectedTileTitleColor = @color/text_title_inv; appTransparentColor = @color/transparent; appWindowBackgroundColor = @color/window_background; materialAlertDialogTheme = @style/ThemeOverlay.App.AlertDialog.Default; popupMenuStyle = @style/Widget.App.PopupMenu.Default; listPopupWindowStyle = @style/Widget.App.PopupMenu.List.Default; circularProgressIndicatorStyle = @style/Widget.App.ProgressCircular.Default; textInputStyle = @style/Widget.App.TextInput.Default; appBackdropColor = @color/black; appFieldAccentTextColor = @color/button; appErrorIndicatorColor = @color/error; appDecorativePanelBackgroundColor = @color/harmonized_blur_background; appDecorativeWashStartColor = @color/harmonized_blur_foreground1; appDecorativeWashEndColor = @color/harmonized_blur_foreground2; appTextMarkerColor = @color/marker; appMemorySearchHintColor = @color/memory_hint_soft; appDecorativeTextColor = @color/on_blur_monotone; appDecorativeSecondaryTextColor = @color/on_blur_monotone_secondary; appSuccessTextColor = @color/success; appPlainFieldTextColor = @color/text_field; appMaterialFieldTextColor = @color/text_hint; appDecorativeTintColor = @color/tint_on_blur_monotone; appWarningBackgroundColor = @color/warn_bg; appPageBackgroundColor = ?attr/colorSurface; appInputBackgroundColor = ?attr/colorSurfaceContainerHigh; appInputTextColor = ?attr/appTextColor; appUserMessageBackgroundColor = ?attr/colorPrimary; appUserMessageTextColor = ?attr/colorSurface; appAssistantMessageBackgroundColor = ?attr/colorSurfaceContainerHigh; appAssistantMessageTextColor = ?attr/colorPrimary; appFontFamily = @font/default_font; appUsageModelBackgroundColor = ?attr/colorPrimaryContainer; appUsageModelTextColor = ?attr/colorOnPrimaryContainer; appUsageProviderBackgroundColor = ?attr/colorSurfaceContainerHigh; colorPrimary = @color/accent_900; colorOnPrimary = @color/window_background; colorSecondary = @color/accent_900; colorOnSecondary = @color/window_background; colorAccent = @color/accent_900; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border; android:windowContentTransitions = true; android:statusBarColor = @color/window_background; android:windowLightStatusBar = false; android:navigationBarColor = @color/window_background; android:windowBackground = @color/window_background; android:typeface = sans; android:fontFamily = ?attr/appFontFamily; bottomSheetDialogTheme = @style/ThemeOverlay.App.BottomSheetDialog; materialButtonStyle = @style/App.Button; linearProgressIndicatorStyle = @style/Widget.App.ProgressBar |
| `BottomNavigationView.ActiveIndicator` | `Widget.Material3.BottomNavigationView.ActiveIndicator` | android:color = ?attr/colorAccent |
| `ShapeAppearance.App.Button` | `` | cornerFamily = rounded; cornerSize = 4dp |
| `ShapeAppearance.AppButton` | `` | cornerFamily = rounded; cornerSize = @dimen/button_corner_radius |
| `TextAppearance.App.BackupStatus.Failed` | `` | android:textColor = ?attr/colorError; android:textStyle = bold |
| `TextAppearance.App.Body` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body |
| `TextAppearance.App.BodyMedium` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body_medium |
| `TextAppearance.App.BodySmall` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body_small |
| `TextAppearance.App.Button` | `TextAppearance.Material3.LabelLarge` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily |
| `TextAppearance.App.Caption` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_caption |
| `TextAppearance.App.ListTitle` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_list_title |
| `TextAppearance.App.PickList.Selected` | `` | android:textColor = ?attr/colorOnPrimary |
| `TextAppearance.App.PickList.Unselected` | `` | android:textColor = ?attr/appRowTitleColor |
| `TextAppearance.App.SourceLine.Label` | `` | android:textStyle = bold |
| `Theme.Anim.Fade.Material` | `@style/Theme.AppCompat` | android:windowEnterAnimation = @anim/fade_in; android:windowExitAnimation = @anim/fade_out; android:activityOpenEnterAnimation = @anim/fade_in; android:activityOpenExitAnimation = @anim/fade_out; android:activityCloseEnterAnimation = @anim/fade_in; android:activityCloseExitAnimation = @anim/fade_out |
| `Theme.Anim.Material` | `@style/Theme.Material3.Dark.NoActionBar` | android:activityOpenEnterAnimation = @anim/mtrl_activity_open_enter; android:activityOpenExitAnimation = @anim/mtrl_activity_open_exit; android:activityCloseEnterAnimation = @anim/mtrl_activity_close_enter; android:activityCloseExitAnimation = @anim/mtrl_activity_close_exit |
| `Theme.App` | `Base.Theme.App` |  |
| `Theme.Preview` | `Theme.App` | android:windowBackground = @color/transparent; android:windowNoTitle = true; android:windowIsTranslucent = true; android:windowContentTransitions = true; android:windowDrawsSystemBarBackgrounds = true; android:statusBarColor = @color/transparent |
| `Theme.Transparent` | `Theme.App` | android:windowBackground = @color/shadow; android:windowNoTitle = true; android:windowIsTranslucent = true; android:windowContentTransitions = true; android:windowDrawsSystemBarBackgrounds = true; android:statusBarColor = @color/shadow |
| `ThemeOverlay.App.AlertDialog.Default` | `ThemeOverlay.Material3.MaterialAlertDialog` |  |
| `ThemeOverlay.App.BottomSheetDialog` | `ThemeOverlay.Material3.BottomSheetDialog` | android:navigationBarColor = @android:color/transparent; android:statusBarColor = @android:color/transparent |
| `ThemeOverlay.App.Snackbar.Error` | `` | snackbarTextViewStyle = @style/Widget.App.Snackbar.Error.Text |
| `ThemeOverlay.Phosphor.Base` | `` | appCropScrimColor = @color/preserved_crop_scrim; appApiEndpointEditorActivityPreservedAppearance2 = 1; appApiEndpointEditorActivityPreservedAppearance3 = 180; appApiEndpointEditorActivityPreservedAppearance4 = 0; appApiEndpointEditorActivityPreservedAppearance5 = 0; appApiEndpointEditorActivityPreservedAppearance6 = 16; appChooseProviderActivityPreservedAppearance2 = 1; appChooseProviderActivityPreservedAppearance9 = 180; appChooseProviderActivityPreservedAppearance10 = 0; appChooseProviderActivityPreservedAppearance11 = 0; appChooseProviderActivityPreservedAppearance12 = 16; appChooseProviderActivityPreservedAppearance13 = 0; appChooseProviderActivityPreservedAppearance14 = 16; appChooseProviderActivityPreservedAppearance15 = 0; appChooseProviderActivityPreservedAppearance16 = 16; appLoreBooksListActivityPreservedAppearance9 = 1; appMemoryBackupRestoreActivityPreservedAppearance8 = 1; appCampaignDetailActivityPreservedAppearance2 = 1; appMemoryFilterPanelActivityPreservedAppearance4 = 1; appModelRuleTagsActivityPreservedAppearance2 = 8388611; appModelRuleTagsActivityPreservedAppearance3 = 1; appFavoriteModelListAdapterPreservedAppearance1 = 1; appFavoriteModelListAdapterPreservedAppearance2 = 1; appFavoriteModelListAdapterPreservedAppearance3 = 0.82; appFavoriteModelListAdapterPreservedAppearance4 = 0.82; appModelListAdapterPreservedAppearance1 = 0.82; appModelListAdapterPreservedAppearance2 = 0.82; appConversationModeSelectorPreservedAppearance5 = 0; appConversationModeSelectorPreservedAppearance6 = 8388627; appConversationModeSelectorPreservedAppearance7 = 0; appConversationModeSelectorPreservedAppearance8 = 16; appConversationModeSelectorPreservedAppearance9 = 17; appConversationIndexingIconPreservedAppearance1 = 0; appConversationPreviewSheetPreservedAppearance1 = 0.92; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3 = 1; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4 = 1; appChatsListFragmentPreservedAppearance1 = 0; appChangeUsernameDialogPreservedAppearance1 = 1; appChatExportDialogPreservedAppearance1 = 1; appEditChatTitleDialogPreservedAppearance1 = 1; appHintConfirmDialogPreservedAppearance1 = 1; appIncludeEditDialogPreservedAppearance1 = 1; appPromptVariantEditorPreservedAppearance1 = 0; appPromptVariantEditorPreservedAppearance2 = 1; appCropWindowFraction = 0.82; appCropCornerGuideFraction = 0.12; appParameterSectionHeaderPreservedAppearance1 = 16; appDrawerFontFamily = system-default; appSearchResultAdapterBoldTextStyle = 1; appDrawerRegularTextStyle = 0; appDrawerEmphasisTextStyle = 1; appActiveMemoriesActivityBoldTextStyle = 1; appRotationMajorTickHeight = 0.5; appRotationMinorTickHeight = 0.3; appRotationPointerTop = 0.15; appRotationPointerBottom = 0.85; appAppDropdownNormalTextStyle = 0; appAppDropdownBoldTextStyle = 1; appMemoryPossibleMatchReviewActivityBoldTextStyle = 1; appWorldDetailActivityBoldTextStyle = 1; appSelectedChatBackgroundColor = @color/accent_300; appAvatarEpicBackgroundColor = @color/tint_epic; appAvatarEpicForegroundColor = @color/gpt_icon_epic; appAvatarRedBackgroundColor = @color/tint_red; appAvatarRedForegroundColor = @color/gpt_icon_red; appAvatarYellowBackgroundColor = @color/tint_yellow; appAvatarYellowForegroundColor = @color/gpt_icon_yellow; appAvatarPurpleBackgroundColor = @color/tint_purple; appAvatarPurpleForegroundColor = @color/gpt_icon_purple; appAvatarGreenBackgroundColor = @color/tint_green; appAvatarGreenForegroundColor = @color/gpt_icon_green; appAvatarOrangeBackgroundColor = @color/tint_orange; appAvatarOrangeForegroundColor = @color/gpt_icon_orange; appAvatarBlueBackgroundColor = @color/tint_blue; appAvatarBlueForegroundColor = @color/gpt_icon_blue; appAvatarCyanBackgroundColor = @color/tint_cyan; appAvatarCyanForegroundColor = @color/gpt_icon_cyan; appCategoryMusicSampleColor = @color/tint_cat_music; appCategoryDevelopmentSampleColor = @color/tint_cat_development; appCategoryProductivitySampleColor = @color/tint_cat_productivity; appCategoryGamingSampleColor = @color/tint_cat_gaming; appCategoryEducationSampleColor = @color/tint_cat_education; appCategoryArtSampleColor = @color/tint_cat_art; appCategoryBusinessSampleColor = @color/tint_cat_business; appCropGuideColor = @color/white; appCropCanvasBackgroundColor = @color/black; appCardWordCountAlertColor = @color/card_count_alert; appTagChipBackgroundColor = @color/accent_100; appGalleryBadgeIconColor = @color/white; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1 = 1; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55 = 0.55; appPreservedChatListAdapterItemViewAlphaOpacity1 = 1; appPreservedLoreBookItemAdapterUiAlphaOpacity1p0 = 1.0; appPreservedLoreBookItemAdapterUiAlphaOpacity0p5 = 0.5; appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55 = 0.55; appPreservedMaterialAdapterColorDrawableAlphaOpacity150 = 150; appPreservedChooseProviderActivityAlphaOpacity0p3 = 0.3; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1 = 1; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5 = 0.5; appPreservedRotationDialViewAlphaOpacity160 = 160; appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1 = 1; appPreservedDedicatedModelRowsViewAllAlphaOpacity1 = 1; appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity0p38 = 0.38; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1 = 1; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5 = 0.5; appPreservedExperimentalModelBlockAlphaOpacity1 = 1; appPreservedExperimentalModelBlockAlphaOpacity0p5 = 0.5; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1 = 1; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity1 = 1; appModelSelectedTextColor = @color/accent_250; appAccentForegroundColor = @color/accent_900; appSwipeDeleteBackgroundColor = @color/delete_tint; appSwipeDeleteActiveBackgroundColor = @color/delete_tint_active; appDisabledIconColor = @color/disabled_icon; appDefaultPromptMarkerColor = @color/light_green; appLogErrorHighlightColor = @color/light_red; appSwipePinBackgroundColor = @color/pin_tint; appSwipePinActiveBackgroundColor = @color/pin_tint_active; appSelectedTileSubtitleColor = @color/text_subtitle_inv; appSelectedTileTitleColor = @color/text_title_inv; appTransparentColor = @color/transparent; appWindowBackgroundColor = @color/window_background; appBackdropColor = @color/black; appFieldAccentTextColor = @color/button; appErrorIndicatorColor = @color/error; appDecorativePanelBackgroundColor = @color/harmonized_blur_background; appDecorativeWashStartColor = @color/harmonized_blur_foreground1; appDecorativeWashEndColor = @color/harmonized_blur_foreground2; appTextMarkerColor = @color/marker; appMemorySearchHintColor = @color/memory_hint_soft; appDecorativeTextColor = @color/on_blur_monotone; appDecorativeSecondaryTextColor = @color/on_blur_monotone_secondary; appSuccessTextColor = @color/success; appPlainFieldTextColor = @color/text_field; appMaterialFieldTextColor = @color/text_hint; appDecorativeTintColor = @color/tint_on_blur_monotone; appWarningBackgroundColor = @color/warn_bg; appPageBackgroundColor = ?attr/colorSurface; appInputBackgroundColor = ?attr/colorSurfaceContainerHigh; appInputTextColor = ?attr/appTextColor; appUserMessageBackgroundColor = ?attr/colorPrimary; appUserMessageTextColor = ?attr/colorSurface; appAssistantMessageBackgroundColor = ?attr/colorSurfaceContainerHigh; appAssistantMessageTextColor = ?attr/colorPrimary; appFontFamily = @font/default_font; appUsageModelBackgroundColor = ?attr/colorPrimaryContainer; appUsageModelTextColor = ?attr/colorOnPrimaryContainer; appUsageProviderBackgroundColor = ?attr/colorSurfaceContainerHigh; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border |
| `ThemeOverlay.Phosphor.Violet` | `ThemeOverlay.Phosphor.Base` |  |
| `UI.Fade` | `Theme.App` | android:windowAnimationStyle = @style/Theme.Anim.Fade.Material |
| `UI.Material` | `Theme.App` | android:windowAnimationStyle = @style/Theme.Anim.Fade.Material |
| `Widget.App.ActionBar` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.BackButton` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginStart = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; android:contentDescription = @string/go_back; android:src = @drawable/ic_back; android:tooltipText = @string/go_back; srcCompat = @drawable/ic_back; layout_constraintBottom_toBottomOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.ChainedButton` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; layout_constraintBottom_toBottomOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.ChainedButton.Plain` | `(implicit)` | android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/save_icon_tint |
| `Widget.App.ActionBar.ChainedButton.Primary` | `Widget.App.ActionBar.ChainedButton` | android:tint = ?attr/colorPrimary |
| `Widget.App.ActionBar.CloseButton` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; android:contentDescription = @string/btn_close; android:src = @drawable/ic_close; android:tooltipText = @string/btn_close; srcCompat = @drawable/ic_close; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.SaveButton` | `Widget.App.ActionBar.SecondaryButton` | android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/save_icon_tint |
| `Widget.App.ActionBar.SearchPanel` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; android:orientation = vertical; android:paddingStart = @dimen/header_search_panel_padding_horizontal; android:paddingEnd = @dimen/header_search_panel_padding_horizontal; android:paddingBottom = @dimen/header_search_panel_padding_bottom; android:visibility = gone; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.ActionBar.SecondaryButton` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.Title` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_centered_inset; android:gravity = center; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.Title.BeforeAction` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_back_gap; android:gravity = center; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent; layout_constraintBottom_toBottomOf = parent |
| `Widget.App.ActionBar.Title.BeforeAction.Compact` | `Widget.App.ActionBar.Title.BeforeAction` | android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.Compact` | `Widget.App.ActionBar.Title` | android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.LeftAligned` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_panel_start_inset; android:layout_marginEnd = @dimen/header_title_back_gap; android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toStartOf = @+id/btn_close; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.NearBack` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_back_gap; layout_constraintBottom_toBottomOf = parent; layout_constraintHorizontal_bias = 0.0; layout_constraintStart_toEndOf = @+id/btn_back; layout_constraintTop_toTopOf = parent |
| `Widget.App.Bookmark.Action` | `` | android:layout_width = @dimen/bookmark_action_size; android:layout_height = @dimen/bookmark_action_size; android:padding = @dimen/bookmark_action_padding; android:scaleType = fitCenter; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/appTextColor |
| `Widget.App.Bookmark.Counter` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_counter_text_size; android:minHeight = @dimen/bookmark_action_size; android:paddingStart = @dimen/bookmark_counter_padding_horizontal; android:paddingEnd = @dimen/bookmark_counter_padding_horizontal; android:background = ?attr/selectableItemBackground; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Bookmark.Panel` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/bookmark_panel_side_padding; android:paddingEnd = @dimen/bookmark_panel_side_padding; android:background = ?attr/colorSurface |
| `Widget.App.Bookmark.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = @dimen/bookmark_action_size |
| `Widget.App.Bookmark.SearchBox` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_marginTop = 0dp; android:padding = 0dp; android:minHeight = @dimen/bookmark_action_size |
| `Widget.App.Bookmark.SearchField` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:minHeight = @dimen/bookmark_action_size; android:background = @android:color/transparent; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/bookmark_counter_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Bookmark.SearchIcon` | `Widget.App.Bookmark.Action` | android:background = @android:color/transparent; android:tint = ?attr/appSubtleTextColor; android:importantForAccessibility = no |
| `Widget.App.Bookmark.SpeakerMarker` | `` | android:drawablePadding = @dimen/bookmark_marker_gap |
| `Widget.App.BookmarkDetails.Content` | `Widget.App.Dialog.Content` | android:paddingTop = @dimen/bookmark_details_content_padding_top |
| `Widget.App.BookmarkDetails.Frame` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.BookmarkDetails.NotesField` | `Widget.App.Field.Box` | android:inputType = textCapSentences&#124;textMultiLine; android:gravity = top&#124;start; android:minLines = @integer/bookmark_details_notes_lines; android:maxLines = @integer/bookmark_details_notes_lines; android:scrollbars = vertical; android:isScrollContainer = true; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.BookmarkDetails.TitleField` | `Widget.App.Field.Box` | android:inputType = textCapSentences; android:singleLine = true; android:maxLines = 1; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Cell` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:ellipsize = end; android:maxLines = 1; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chart_cell_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Cell.Favorite` | `(implicit)` | android:textColor = ?attr/appTitleTextColor |
| `Widget.App.Chart.HeaderCell` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:ellipsize = end; android:maxLines = 1; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chart_cell_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Row` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.Chart.RowMenu` | `` | android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/provider_chart_menu_padding; android:scaleType = fitCenter; android:src = @drawable/ic_more_vert; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Chat.ActionMenu.Card` | `` | android:layout_width = match_parent; android:layout_height = match_parent; cardBackgroundColor = @color/transparent; cardCornerRadius = 24dp; strokeWidth = 0dp |
| `Widget.App.Chat.ActionMenu.Content` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:orientation = vertical; android:paddingVertical = 6dp |
| `Widget.App.Chat.ActionMenu.Icon` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 12dp; android:importantForAccessibility = no; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ActionMenu.Label` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_action_menu_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ActionMenu.Popup` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 12dp; android:layout_marginBottom = 12dp; android:elevation = 12dp; android:orientation = vertical |
| `Widget.App.Chat.ActionMenu.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = 48dp; android:orientation = horizontal; android:paddingHorizontal = 16dp |
| `Widget.App.Chat.ActionMenu.Surface` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; blurOverlayColor = @color/blur_background |
| `Widget.App.Chat.ActivityPopover` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/chat_activity_popover_margin_start; android:layout_marginEnd = @dimen/chat_activity_popover_margin_end; android:layout_marginTop = @dimen/chat_activity_popover_margin_top; android:paddingStart = @dimen/chat_activity_popover_padding_horizontal; android:paddingEnd = @dimen/chat_activity_popover_padding_horizontal; android:paddingTop = @dimen/chat_activity_popover_padding_vertical; android:paddingBottom = @dimen/chat_activity_popover_padding_vertical; android:background = @drawable/bg_chat_activity_popover; android:elevation = @dimen/chat_activity_popover_elevation; android:orientation = vertical; android:divider = @drawable/divider_chat_activity_popover; android:showDividers = middle |
| `Widget.App.Chat.ActivityPopover.Holder` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingBottom = @dimen/chat_activity_popover_elevation |
| `Widget.App.Chat.ActivityPopover.Line` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center; android:textAlignment = center; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/chat_activity_popover_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ActivityPopover.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.Chat.ActivityPopover.Row.Action` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/chat_activity_popover_row_gap |
| `Widget.App.Chat.ActivityPopover.Row.Text` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:gravity = start&#124;center_vertical; android:textAlignment = viewStart; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/chat_activity_popover_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.CompactionMarker` | `Widget.App.Section.Title` | android:layout_width = 0dp; android:gravity = center; android:paddingTop = 12dp; android:paddingBottom = 12dp |
| `Widget.App.Chat.ComposerAction` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = @color/transparent; android:scaleType = center; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ComposerAction.Includes` | `(implicit)` | android:background = @drawable/bg_chat_composer_includes_action |
| `Widget.App.Chat.ComposerContentToggle` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = @color/transparent; android:scaleType = center; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ComposerHost` | `` | android:background = @color/transparent |
| `Widget.App.Chat.ComposerInput` | `` | android:background = @android:color/transparent; android:gravity = top&#124;start; android:paddingLeft = @dimen/chat_composer_input_padding_horizontal; android:paddingRight = @dimen/chat_composer_input_padding_horizontal; android:paddingTop = @dimen/chat_composer_input_padding_vertical; android:paddingBottom = @dimen/chat_composer_input_padding_vertical; android:textColor = ?attr/appInputTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/typography_body; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ComposerSurface` | `` | android:background = @drawable/bg_input_surface |
| `Widget.App.Chat.HeaderAction` | `` | android:layout_width = @dimen/chat_header_action_size; android:layout_height = @dimen/chat_header_action_size; android:layout_marginEnd = @dimen/chat_header_action_gap; android:background = @drawable/btn_chat_header_action; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.HeaderAction.Activity` | `(implicit)` | android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = 0dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/appTitleTextColor |
| `Widget.App.Chat.HeaderAction.Leading` | `(implicit)` | android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = 0dp |
| `Widget.App.Chat.HeaderBadge` | `` | android:layout_width = @dimen/chat_header_badge_size; android:layout_height = @dimen/chat_header_badge_size; android:background = @drawable/bg_summarizer_badge; android:gravity = center; android:textColor = ?attr/colorOnPrimary; android:textSize = @dimen/chat_header_badge_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.HeaderBar` | `` | android:background = @drawable/bg_chat_header |
| `Widget.App.Chat.HeaderTitle` | `` | android:layout_height = @dimen/chat_header_title_height; android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = @dimen/chat_header_action_gap; android:background = @drawable/bg_chat_header; android:ellipsize = end; android:gravity = center_vertical; android:singleLine = true; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/chat_header_title_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.JumpButton` | `` | android:layout_width = @dimen/chat_jump_rail_width; android:layout_height = @dimen/chat_jump_button_height; android:scaleType = center; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/chat_jump_tint |
| `Widget.App.Chat.JumpButton.Bottom` | `(implicit)` | android:layout_gravity = bottom; android:layout_marginBottom = @dimen/chat_jump_bottom_gap |
| `Widget.App.Chat.JumpButton.Top` | `(implicit)` | android:layout_gravity = top; android:layout_marginTop = @dimen/chat_jump_edge_gap |
| `Widget.App.Chat.JumpRail` | `` | android:layout_width = wrap_content; android:layout_height = match_parent; android:elevation = @dimen/chat_jump_rail_elevation |
| `Widget.App.Chat.MessageAction` | `` | android:layout_width = @dimen/chat_message_action_size; android:layout_height = @dimen/chat_message_action_size; android:layout_marginStart = @dimen/chat_message_action_gap; android:background = @android:color/transparent; android:descendantFocusability = blocksDescendants |
| `Widget.App.Chat.SelectionBar` | `` | android:layout_marginStart = @dimen/chat_selection_bar_margin_horizontal; android:layout_marginEnd = @dimen/chat_selection_bar_margin_horizontal; android:layout_marginTop = @dimen/chat_selection_bar_margin_top; android:paddingStart = @dimen/chat_selection_bar_padding_start; android:paddingEnd = @dimen/chat_selection_bar_padding_end; android:paddingTop = @dimen/chat_selection_bar_padding_vertical; android:paddingBottom = @dimen/chat_selection_bar_padding_vertical; android:background = @drawable/bg_chat_header_rounded |
| `Widget.App.Chat.SelectionBar.Action` | `Widget.App.QuickTile.EditButton` | android:layout_marginEnd = @dimen/chat_selection_action_gap; android:tint = @color/chat_selection_action_tint |
| `Widget.App.Chat.SelectionBar.Count` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/chat_selection_count_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.SelectionBar.Hint` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/chat_selection_hint_margin_top |
| `Widget.App.Chat.SummaryMarker` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:gravity = center; android:paddingTop = 12dp; android:paddingBottom = 12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_summary_marker_text_size; android:textStyle = normal; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.Thinking.Body` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_thinking_body_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.Thinking.Chevron` | `` | android:layout_width = 18dp; android:layout_height = 18dp; android:layout_marginStart = 4dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.Thinking.Container` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginBottom = 6dp; android:orientation = vertical |
| `Widget.App.Chat.Thinking.Header` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center_vertical; android:minHeight = 32dp; android:orientation = horizontal |
| `Widget.App.Chat.Thinking.Label` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_thinking_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatBookmarks.Entry` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingBottom = @dimen/chat_bookmarks_entry_gap |
| `Widget.App.ChatBookmarks.Icon` | `` | android:layout_width = @dimen/bookmark_icon_size; android:layout_height = @dimen/bookmark_icon_size; android:layout_marginEnd = @dimen/chat_bookmarks_row_gap; android:tint = ?attr/appTextColor; android:importantForAccessibility = no |
| `Widget.App.ChatBookmarks.List` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/chat_bookmarks_side_padding; android:paddingEnd = @dimen/chat_bookmarks_side_padding; android:paddingTop = @dimen/chat_bookmarks_entry_gap |
| `Widget.App.ChatBookmarks.NotesField` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/chat_bookmarks_row_gap; android:inputType = textCapSentences&#124;textMultiLine; android:gravity = top&#124;start; android:minLines = @integer/chat_bookmarks_notes_min_lines; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatBookmarks.Page` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:background = ?android:attr/colorBackground; android:clickable = true; android:focusable = true; android:elevation = @dimen/chat_bookmarks_page_elevation |
| `Widget.App.ChatBookmarks.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.ChatBookmarks.Scroll` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:fillViewport = true |
| `Widget.App.ChatBookmarks.TitleField` | `Widget.App.BookmarkDetails.TitleField` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.ChatOutline.ChatTitle` | `Widget.App.Section.Title` | android:gravity = center_horizontal; android:textAlignment = center |
| `Widget.App.ChatOutline.Field` | `Widget.App.VersionTabs.Field` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_outline_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatOutline.ScanProgress` | `Widget.App.Screen.Intro` | android:layout_marginTop = @dimen/chat_outline_scan_progress_gap; android:gravity = center_horizontal; android:textAlignment = center |
| `Widget.App.ChatOutline.StatusSpinner` | `Widget.Material3.CircularProgressIndicator.ExtraSmall` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginEnd = @dimen/chat_outline_status_spinner_gap; android:indeterminate = true |
| `Widget.App.ChatOutline.Text` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:padding = @dimen/version_tab_field_padding; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_outline_text_size; android:textIsSelectable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.CheckBox` | `Widget.Material3.CompoundButton.CheckBox` | android:minHeight = 40dp; android:paddingVertical = 4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/check_option_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.Label` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/check_option_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingVertical = 6dp |
| `Widget.App.CheckOption.Row.Dialog` | `(implicit)` | android:paddingHorizontal = 24dp; android:paddingBottom = 8dp |
| `Widget.App.Chip.Group` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/tag_entry_chip_gap |
| `Widget.App.Chip.Removable` | `Widget.Material3.Chip.Input` | android:layout_width = wrap_content; android:layout_height = wrap_content; chipMinHeight = 40dp; chipStartPadding = 8dp; chipEndPadding = 8dp; textStartPadding = 4dp; textEndPadding = 4dp |
| `Widget.App.CompactActionPopup` | `` | android:popupBackground = ?attr/colorSurfaceContainerHigh |
| `Widget.App.CompanionEditor.LinkedFieldRow` | `Widget.App.Page.ControlRow` | android:layout_width = 0dp; android:layout_marginTop = @dimen/companion_editor_linked_field_top_gap; android:layout_marginStart = @dimen/companion_editor_field_inset; android:layout_marginEnd = @dimen/companion_editor_field_inset |
| `Widget.App.CompanionEditor.LoreBookAction` | `Widget.App.QuickTile.EditButton` | android:layout_marginEnd = @dimen/companion_lorebook_action_gap |
| `Widget.App.CompanionEditor.LoreBookCard` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginBottom = @dimen/companion_lorebook_card_gap; android:background = @drawable/bg_quick_settings_segment_standalone; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal; android:paddingEnd = @dimen/companion_lorebook_card_padding_end; android:paddingTop = @dimen/companion_lorebook_card_padding_vertical; android:paddingBottom = @dimen/companion_lorebook_card_padding_vertical |
| `Widget.App.CompanionEditor.LoreBookDetails` | `Widget.App.Row.Subtitle` | android:layout_width = 0dp; android:layout_marginTop = @dimen/companion_lorebook_details_gap; android:layout_marginEnd = @dimen/companion_lorebook_text_action_gap |
| `Widget.App.CompanionEditor.LoreBookName` | `Widget.App.Row.Title` | android:layout_width = 0dp; android:layout_marginEnd = @dimen/companion_lorebook_text_action_gap; android:ellipsize = end; android:lines = 1; android:textColor = ?attr/appTextColor; android:textStyle = bold |
| `Widget.App.ConversationModeSelector` | `` | android:layout_width = wrap_content; android:layout_height = @dimen/conversation_mode_selector_height; android:layout_gravity = center_horizontal |
| `Widget.App.Dialog.Actions` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/dialog_actions_padding_horizontal; android:paddingEnd = @dimen/dialog_actions_padding_horizontal; android:paddingTop = @dimen/dialog_actions_padding_top; android:paddingBottom = @dimen/dialog_actions_padding_bottom |
| `Widget.App.Dialog.Actions.EndRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content |
| `Widget.App.Dialog.Actions.EndRowFlow` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; flow_wrapMode = chain; flow_horizontalStyle = packed; flow_horizontalBias = 1; flow_firstHorizontalBias = 1; flow_lastHorizontalBias = 1; flow_horizontalGap = @dimen/dialog_action_gap; flow_verticalGap = @dimen/dialog_action_line_gap; layout_constraintStart_toStartOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.Dialog.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/dialog_content_padding_horizontal; android:paddingEnd = @dimen/dialog_content_padding_horizontal |
| `Widget.App.Dialog.DropdownLine` | `Widget.App.Dialog.Content` | android:orientation = horizontal; android:gravity = center_vertical; android:paddingTop = @dimen/dialog_dropdown_line_gap |
| `Widget.App.DrawerBottomAction` | `Widget.App.FlatChatRow.Title` | android:layout_width = 0dp; android:layout_height = match_parent; android:layout_weight = 1; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:gravity = center; android:maxLines = 1; android:paddingStart = 4dp; android:paddingEnd = 4dp |
| `Widget.App.DrawerSurface` | `` | android:background = ?attr/colorSurface |
| `Widget.App.Dropdown.CanonicalLabel` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appDropdownLabelColor; android:textSize = @dimen/dropdown_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.CanonicalValue` | `` | android:layout_width = wrap_content; android:layout_height = 40dp; android:background = @drawable/bg_dropdown_closed; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down; android:drawableTint = @color/dropdown_text; android:drawablePadding = 6dp; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = 12dp; android:paddingEnd = 8dp; android:textColor = @color/dropdown_text; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.CanonicalValue.Fill` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Dropdown.CanonicalValue.Trailing` | `(implicit)` | android:layout_marginStart = 16dp |
| `Widget.App.Dropdown.CanonicalValue.Trailing.Fill` | `(implicit)` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Dropdown.GalleryFilter` | `App.ExposedTextField` | boxBackgroundColor = ?attr/appDropdownBackgroundColor; boxCornerRadiusBottomEnd = 5dp; boxCornerRadiusBottomStart = 5dp; boxCornerRadiusTopEnd = 5dp; boxCornerRadiusTopStart = 5dp; boxStrokeColor = @color/gallery_dropdown_stroke; boxStrokeWidth = 1dp; boxStrokeWidthFocused = 1dp; endIconDrawable = @drawable/ic_chevron_down; endIconTint = @color/dropdown_text; hintTextColor = ?attr/appDropdownLabelColor; android:textColorHint = ?attr/appDropdownLabelColor |
| `Widget.App.Dropdown.Label` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/dropdown_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.Option` | `` | android:layout_width = match_parent; android:layout_height = 40dp; android:background = ?attr/appDropdownBackgroundColor; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = 12dp; android:paddingEnd = 38dp; android:textColor = ?attr/appDropdownTextColor; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.StaticValue` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:layout_marginStart = 16dp; android:ellipsize = end; android:maxLines = 1; android:textColor = ?attr/appTextColor; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.StaticValue.Wrap` | `(implicit)` | android:layout_width = wrap_content; android:layout_weight = 0 |
| `Widget.App.Dropdown.TrailingGear` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/dropdown_trailing_gear_gap; android:layout_marginEnd = 0dp; android:src = @drawable/ic_settings |
| `Widget.App.Dropdown.Value` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_arrow_drop_down; android:drawableTint = ?attr/appTextColor; android:drawablePadding = 2dp; android:ellipsize = end; android:maxLines = 1; android:paddingVertical = 6dp; android:paddingStart = 4dp; android:textColor = ?attr/appTextColor |
| `Widget.App.ErrorReport.Body` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/error_report_body_padding_top |
| `Widget.App.ErrorReport.Details` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/error_report_details_padding_top; android:textIsSelectable = true |
| `Widget.App.ErrorReport.Heading` | `Widget.App.Section.Title` | android:paddingTop = @dimen/error_report_heading_padding_top |
| `Widget.App.ExperimentalSetup.Scroll` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:fillViewport = true |
| `Widget.App.ExperimentalSetup.WeightedSubtitle` | `Widget.App.Row.Subtitle` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.FailureDetail` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/failure_detail_text_size; android:textStyle = italic; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Box` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_field_box; android:padding = 12dp |
| `Widget.App.Field.Box.MemoryTitle` | `Widget.App.Field.Box` | android:gravity = top&#124;start; android:minLines = 2; android:maxLines = 2; android:scrollbars = vertical; android:isScrollContainer = true; android:textColor = ?attr/appTextColor |
| `Widget.App.Field.Box.MemoryVibe` | `Widget.App.Field.Box.MemoryTitle` |  |
| `Widget.App.Field.Counter` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:gravity = end; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/field_counter_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Counter.Limit` | `(implicit)` | android:textColor = @color/field_counter_limit_text |
| `Widget.App.Field.Error` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:textColor = ?attr/colorError; android:textSize = @dimen/field_error_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Error.Notice` | `(implicit)` | android:textSize = @dimen/field_error_notice_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Error.PageInset` | `Widget.App.Field.Error` | android:layout_width = 0dp; android:layout_marginStart = @dimen/field_error_page_inset; android:layout_marginEnd = @dimen/field_error_page_inset |
| `Widget.App.Field.ExpandableBox` | `Widget.App.Field.Box` | android:padding = 0dp |
| `Widget.App.Field.ExpandableBox.Input` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @null; android:padding = @dimen/field_expandable_padding; android:paddingEnd = @dimen/field_expandable_toggle_size; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:minLines = 3; android:scrollbars = vertical |
| `Widget.App.Field.ExpandableBox.Toggle` | `Widget.App.Chat.ComposerContentToggle` | android:layout_gravity = bottom&#124;end; android:src = @drawable/ic_expand_content; android:contentDescription = @string/expand_content; android:tooltipText = @string/expand_content |
| `Widget.App.Field.ExpandedPanel` | `Widget.App.Chat.ComposerSurface` | android:layout_width = match_parent; android:layout_height = match_parent; android:layout_marginStart = @dimen/field_expanded_panel_margin_horizontal; android:layout_marginEnd = @dimen/field_expanded_panel_margin_horizontal; android:layout_marginTop = @dimen/field_expanded_panel_margin_vertical; android:layout_marginBottom = @dimen/field_expanded_panel_margin_vertical |
| `Widget.App.Field.ExpandedPanel.Holder` | `` | android:layout_width = 0dp; android:layout_height = 0dp |
| `Widget.App.Field.ExpandedPanel.Input` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:background = @android:color/transparent; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:isScrollContainer = true; android:overScrollMode = ifContentScrolls; android:scrollbars = vertical; android:paddingStart = @dimen/field_expanded_input_padding_horizontal; android:paddingEnd = @dimen/field_expandable_toggle_size; android:paddingTop = @dimen/field_expanded_input_padding_vertical; android:paddingBottom = @dimen/field_expanded_input_padding_vertical; android:textSize = @dimen/field_expanded_input_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.ExpandedPanel.Toggle` | `Widget.App.Chat.ComposerContentToggle` | android:layout_gravity = top&#124;end; android:layout_marginTop = @dimen/field_expanded_toggle_margin; android:layout_marginEnd = @dimen/field_expanded_toggle_margin; android:src = @drawable/ic_collapse_content; android:contentDescription = @string/collapse_content; android:tooltipText = @string/collapse_content |
| `Widget.App.Field.Hint` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:layout_marginBottom = @dimen/field_label_box_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/field_hint_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.InlineRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.Field.Label` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/field_label_text_size; android:textStyle = bold; android:layout_marginBottom = @dimen/field_label_box_gap; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Label.AfterRow` | `(implicit)` | android:layout_marginTop = @dimen/field_label_after_row_gap |
| `Widget.App.Field.Label.PageTop` | `(implicit)` | android:layout_marginTop = @dimen/field_label_page_top_gap |
| `Widget.App.Field.NumberBlank` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/bg_field_box; android:paddingHorizontal = 10dp; android:paddingVertical = 8dp; android:gravity = center; android:inputType = number; android:textColor = ?attr/appTextColor; android:textSize = @dimen/field_number_blank_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow` | `` | android:gravity = center_vertical; android:minHeight = 56dp; android:paddingStart = 20dp; android:paddingTop = 10dp; android:paddingEnd = 20dp; android:paddingBottom = 10dp; android:clickable = true; android:focusable = true; android:background = ?attr/selectableItemBackground |
| `Widget.App.FlatChatRow.BookmarkIndicator` | `` | android:layout_width = @dimen/chat_list_bookmark_size; android:layout_height = @dimen/chat_list_bookmark_size; android:layout_marginEnd = @dimen/bookmark_marker_gap; android:tint = ?attr/colorPrimary |
| `Widget.App.FlatChatRow.Metadata` | `` | android:layout_marginTop = 2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/flat_chat_row_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow.Snippet` | `Widget.App.FlatChatRow.Metadata` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/flat_chat_row_snippet_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow.Title` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/flat_chat_row_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Folders.List` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false |
| `Widget.App.HeaderTitle` | `` | android:layout_width = 0dp; android:layout_height = @dimen/header_title_text_height; android:gravity = center_vertical; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/header_title_default_size; android:textStyle = bold; android:singleLine = false; android:maxLines = 2; android:ellipsize = none; android:autoSizeTextType = uniform; android:autoSizeMinTextSize = @dimen/section_title_text_size; android:autoSizeMaxTextSize = @dimen/header_title_default_size; android:autoSizeStepGranularity = @dimen/header_title_size_step; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.HeaderTitle.Floating` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_centered_inset; android:layout_marginTop = @dimen/header_title_floating_top_gap; android:gravity = center |
| `Widget.App.HeaderTitle.Selection` | `Widget.App.HeaderTitle` | android:autoSizeTextType = none; android:textSize = @dimen/section_title_text_size; android:gravity = center; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ImageGeneration.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = @dimen/image_settings_content_padding |
| `Widget.App.ImageGeneration.Input` | `Widget.App.Field.Box` | android:layout_marginTop = 0dp; android:background = @null; android:backgroundTint = @null; backgroundTint = @null; android:minLines = 1; android:maxLines = 1; android:inputType = text |
| `Widget.App.ImageGeneration.InputFrame` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:padding = 0dp |
| `Widget.App.ImageGeneration.InputRow` | `Widget.App.ImageGeneration.Options` | android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.ImageGeneration.Label` | `Widget.App.Row.Title` | android:layout_width = wrap_content; android:layout_marginEnd = @dimen/image_settings_field_gap |
| `Widget.App.ImageGeneration.NumberInput` | `Widget.App.ImageGeneration.Input` | android:inputType = numberDecimal&#124;numberSigned |
| `Widget.App.ImageGeneration.Options` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ImageGeneration.Root` | `` | android:layout_width = match_parent; android:layout_height = match_parent |
| `Widget.App.ImageGeneration.Scroll` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:paddingBottom = @dimen/image_settings_bottom_padding |
| `Widget.App.ImageGeneration.SettingRow` | `Widget.App.Row` | android:background = @android:color/transparent; android:clickable = false; android:focusable = false |
| `Widget.App.ImageGeneration.Value` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Include.Action` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary; android:scaleType = centerInside |
| `Widget.App.Include.Container` | `` | android:background = @drawable/bg_attachment_tile |
| `Widget.App.Include.Icon` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 10dp |
| `Widget.App.Include.Label` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginEnd = 6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/include_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.Name` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:maxLines = 1; android:ellipsize = middle; android:textColor = ?attr/appTextColor; android:textSize = @dimen/include_name_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.Notice` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingStart = 46dp; android:paddingEnd = 12dp; android:paddingBottom = 6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/include_notice_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.PendingMemoryStrip` | `Widget.App.Include.Container` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginHorizontal = @dimen/memory_attachment_strip_horizontal_margin; android:layout_marginBottom = @dimen/memory_attachment_strip_bottom_gap; android:elevation = @dimen/memory_attachment_strip_elevation |
| `Widget.App.Include.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:minHeight = 44dp; android:paddingStart = 12dp; android:paddingEnd = 4dp; android:paddingTop = 4dp; android:paddingBottom = 4dp |
| `Widget.App.Include.Weight` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:maxLines = 1; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/include_weight_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.InfoButton` | `` | android:layout_width = @dimen/info_button_size; android:layout_height = @dimen/info_button_size; android:layout_gravity = center_vertical; android:layout_marginStart = @dimen/info_button_gap; android:background = ?attr/selectableItemBackgroundBorderless; android:contentDescription = @string/parameter_info_button_desc; android:padding = @dimen/info_button_padding; android:src = @drawable/ic_info |
| `Widget.App.ListTools.Action` | `Widget.App.QuickTile.EditButton` |  |
| `Widget.App.ListTools.Container` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginTop = @dimen/list_tools_row_margin_top; android:gravity = start; android:orientation = vertical; android:paddingStart = @dimen/list_tools_row_padding_horizontal; android:paddingEnd = @dimen/list_tools_row_padding_horizontal |
| `Widget.App.ListTools.FilteredIcon` | `` | android:layout_width = @dimen/list_tools_filtered_icon_size; android:layout_height = @dimen/list_tools_filtered_icon_size; android:layout_marginStart = @dimen/list_tools_filtered_icon_gap; android:src = @drawable/ic_filter_list; android:tint = ?attr/colorPrimary; android:contentDescription = @string/mem_filtered_indicator; android:visibility = gone |
| `Widget.App.ListTools.PendingCount` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/list_tools_pending_count_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ListTools.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ListTools.Spacer` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:layout_weight = 1 |
| `Widget.App.ListTools.ViewSelector` | `Widget.App.Dropdown.CanonicalValue` |  |
| `Widget.App.MemoryBrowser.Badge` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/memory_browser_badge_horizontal_padding; android:paddingVertical = @dimen/memory_browser_badge_vertical_padding; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/memory_browser_metadata_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Body` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/memory_browser_content_vertical_padding; android:paddingBottom = @dimen/memory_browser_content_vertical_padding; android:layout_marginStart = @dimen/memory_browser_content_start; android:layout_marginEnd = @dimen/memory_browser_content_end |
| `Widget.App.MemoryBrowser.Card` | `` | android:background = @drawable/bg_memory_browser_card; android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginHorizontal = @dimen/memory_browser_card_horizontal_margin; android:layout_marginVertical = @dimen/memory_browser_card_vertical_margin; android:minHeight = @dimen/memory_browser_card_min_height |
| `Widget.App.MemoryBrowser.DialogContent` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.MemoryBrowser.ImageHint` | `Widget.App.Row.Icon` | android:layout_width = @dimen/memory_browser_hint_size; android:layout_height = @dimen/memory_browser_hint_size; android:layout_marginTop = @dimen/memory_browser_content_vertical_padding; android:layout_marginEnd = @dimen/memory_browser_hint_margin_end; android:tint = ?attr/colorPrimary |
| `Widget.App.MemoryBrowser.LegendScroll` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_weight = 1; android:fillViewport = false |
| `Widget.App.MemoryBrowser.Note` | `Widget.App.Field.Hint` | android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.MemoryBrowser.OpenButton` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/memory_browser_open_size; android:layout_height = @dimen/memory_browser_open_size; android:padding = @dimen/memory_browser_open_padding; android:layout_marginEnd = @dimen/memory_browser_open_margin_end; android:tint = ?attr/appRowSubtitleColor; android:layout_marginTop = @dimen/memory_browser_hint_action_gap; tint = ?attr/appRowSubtitleColor; layout_goneMarginTop = 0dp |
| `Widget.App.MemoryBrowser.PendingAction` | `Widget.App.Field.Label` | android:layout_width = wrap_content; android:paddingVertical = @dimen/memory_browser_action_vertical_padding; android:paddingEnd = @dimen/memory_browser_action_end_padding; android:textSize = @dimen/memory_browser_action_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.PendingAction.Last` | `Widget.App.MemoryBrowser.PendingAction` | android:paddingEnd = 0dp |
| `Widget.App.MemoryBrowser.PendingActions` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal |
| `Widget.App.MemoryBrowser.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content |
| `Widget.App.MemoryBrowser.SelectionCheckBox` | `Widget.App.CheckOption.CheckBox` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `Widget.App.MemoryBrowser.Tags` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_browser_tags_gap; android:ellipsize = end; android:maxLines = 1; android:textSize = @dimen/memory_browser_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Title` | `Widget.App.Field.Label` | android:ellipsize = end; android:maxLines = 2; android:textSize = @dimen/memory_browser_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Vibe` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_browser_vibe_gap; android:textSize = @dimen/memory_browser_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Additional` | `Widget.App.Field.Label` | android:layout_width = wrap_content; android:minHeight = @dimen/memory_match_additional_min_height; android:gravity = center_vertical; android:textSize = @dimen/memory_match_detail_text_size; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Detail` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_match_detail_gap; android:textSize = @dimen/memory_match_detail_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Heading` | `Widget.App.Field.Label` | android:textSize = @dimen/memory_match_heading_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Preview` | `Widget.App.Field.Hint` | android:ellipsize = end; android:maxLines = 2 |
| `Widget.App.MemoryMatch.Related` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/memory_match_related_gap; android:paddingVertical = @dimen/memory_match_related_vertical_padding; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true |
| `Widget.App.MemoryPair.Column` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/memory_pair_action_gap |
| `Widget.App.MemoryPair.Field` | `Widget.App.Field.Box` | android:textColor = ?attr/appTextColor; android:gravity = top; android:minLines = 3 |
| `Widget.App.MemoryPair.Page` | `Widget.App.Page.Content` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `Widget.App.MemoryTokens` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingVertical = @dimen/memory_token_meter_gap |
| `Widget.App.MemoryTokens.Bar` | `Widget.App.ProgressBar` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/memory_token_meter_gap; trackThickness = @dimen/memory_token_meter_track; trackCornerRadius = @dimen/memory_token_meter_track; indicatorColor = ?attr/colorPrimary; trackColor = ?attr/colorSurfaceContainerHighest |
| `Widget.App.MemoryTokens.Page` | `Widget.App.MemoryTokens` | android:layout_width = 0dp; android:layout_marginHorizontal = @dimen/memory_token_meter_page_inset |
| `Widget.App.MemoryTokens.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.MemoryTokens.Tokens` | `Widget.App.Field.Counter.Limit` | android:layout_width = wrap_content; android:layout_marginTop = 0dp |
| `Widget.App.MemoryTokens.Words` | `Widget.App.Field.Counter` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:gravity = start |
| `Widget.App.MessageDetails.Empty` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/message_details_text_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MessageDetails.FirstValue` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textIsSelectable = true; android:textSize = @dimen/message_details_text_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MessageDetails.Popup` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/ui_dialog_rounded; android:orientation = vertical; android:paddingStart = @dimen/message_details_padding_horizontal; android:paddingEnd = @dimen/message_details_padding_horizontal; android:paddingTop = @dimen/message_details_padding_vertical; android:paddingBottom = @dimen/message_details_padding_vertical |
| `Widget.App.MessageDetails.Value` | `Widget.App.MessageDetails.FirstValue` | android:layout_marginTop = @dimen/message_details_line_gap |
| `Widget.App.ModelCleanup.ClearedLine` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/model_cleanup_cleared_line_gap |
| `Widget.App.ModelCleanup.DeleteAll` | `AppButton.Destructive` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = end; android:layout_marginTop = @dimen/model_cleanup_delete_gap |
| `Widget.App.ModelCleanup.None` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/model_cleanup_none_gap |
| `Widget.App.ModelCleanup.Results` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ModelDownloadList` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/model_download_list_gap |
| `Widget.App.ModelParameters.ModelName` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/model_parameters_model_name_padding_top; android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/model_parameters_model_name_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ModelPicker.Action` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/model_picker_action_size; android:layout_height = @dimen/model_picker_action_size; android:layout_marginEnd = 0dp; android:padding = @dimen/model_picker_card_padding; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.ModelPicker.Action.Indicator` | `(implicit)` | android:background = @android:color/transparent; android:alpha = 0.55; android:scaleX = 0.82; android:scaleY = 0.82 |
| `Widget.App.ModelPicker.Action.Pin` | `(implicit)` | android:tint = ?attr/colorPrimary |
| `Widget.App.ModelPicker.Card` | `Widget.App.VoiceBrowser.Row` | android:background = @drawable/bg_saved_model_card; android:gravity = center_vertical; android:minHeight = @dimen/model_picker_card_height; android:padding = @dimen/model_picker_card_padding |
| `Widget.App.ModelPicker.CardInset` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingHorizontal = @dimen/model_picker_gutter |
| `Widget.App.ModelPicker.CatalogControls` | `Widget.App.ModelPicker.CardInset` | android:orientation = vertical |
| `Widget.App.ModelPicker.ControlRow` | `Widget.App.Page.ControlRow` | android:layout_marginTop = @dimen/model_picker_section_gap |
| `Widget.App.ModelPicker.FilterOption` | `Widget.App.SegmentedPill.Option` | android:textColor = @color/model_picker_filter_text |
| `Widget.App.ModelPicker.FilterPill` | `Widget.App.SegmentedPill` | android:layout_marginTop = @dimen/model_picker_section_gap; segmentThumbColor = ?attr/colorPrimaryContainer |
| `Widget.App.ModelPicker.List` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:layout_marginTop = @dimen/model_picker_section_gap; android:clipToPadding = false; android:divider = @android:color/transparent; android:dividerHeight = @dimen/model_picker_section_gap; android:listSelector = @android:color/transparent; android:paddingBottom = @dimen/model_picker_gutter |
| `Widget.App.ModelPicker.ModelName` | `Widget.App.Row.Title` | android:textStyle = bold |
| `Widget.App.ModelPicker.Progress` | `Widget.Material3.LoadingIndicator` | android:layout_width = wrap_content; android:layout_height = wrap_content; indicatorSize = @dimen/model_picker_progress_size |
| `Widget.App.ModelPicker.ProviderDropdown` | `Widget.App.ModelPicker.SubtitleText` | android:layout_width = 0dp; android:layout_weight = 1; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down_compact; android:drawablePadding = @dimen/model_picker_provider_chevron_gap; android:drawableTint = ?attr/appRowSubtitleColor |
| `Widget.App.ModelPicker.Screen` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:focusableInTouchMode = true |
| `Widget.App.ModelPicker.SearchBox` | `Widget.App.Bookmark.SearchBox` | android:layout_marginHorizontal = @dimen/model_picker_gutter; android:layout_marginTop = @dimen/model_picker_section_gap |
| `Widget.App.ModelPicker.SearchField` | `Widget.App.Bookmark.SearchField` | android:paddingEnd = @dimen/model_picker_search_padding_end; android:singleLine = true |
| `Widget.App.ModelPicker.SubtitleLine` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ModelPicker.SubtitleText` | `Widget.App.Row.Subtitle` | android:layout_width = wrap_content |
| `Widget.App.ModelPicker.Tab` | `Widget.App.VoiceBrowser.Segment` | android:minWidth = 0dp; android:paddingHorizontal = 0dp; android:checkable = true |
| `Widget.App.ModelPicker.Tab.Spaced` | `(implicit)` | android:layout_marginStart = @dimen/model_picker_tab_gap |
| `Widget.App.ModelPicker.Tabs` | `Widget.App.ListTools.Container` | android:layout_marginHorizontal = @dimen/model_picker_gutter; android:layout_marginTop = @dimen/model_picker_section_gap; android:orientation = horizontal |
| `Widget.App.ModelRuleEditor.Counter` | `Widget.App.Field.Hint` | android:gravity = end; android:textColor = @color/field_counter_limit_text |
| `Widget.App.ModelRuleEditor.CurrentModel` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ModelRuleEditor.CurrentModelLabel` | `Widget.App.Field.Label` | android:layout_marginTop = @dimen/model_rule_editor_control_gap |
| `Widget.App.ModelRuleEditor.RuleText` | `Widget.App.Field.Box` | android:gravity = top; android:minLines = 4 |
| `Widget.App.ModelRuleEditor.Scroll` | `` | android:clipToPadding = false |
| `Widget.App.ModelRuleEditor.TargetList` | `Widget.App.Chip.Group` | android:orientation = vertical |
| `Widget.App.ModelRuleEditor.TargetWarning` | `Widget.App.Row.Icon` | android:src = @drawable/ic_report; android:tint = ?attr/colorError |
| `Widget.App.ModelRules.Body` | `Widget.App.MemoryBrowser.Body` | android:layout_marginStart = @dimen/memory_browser_content_vertical_padding; android:layout_marginEnd = @dimen/memory_browser_content_vertical_padding |
| `Widget.App.ModelRules.OpenButton` | `Widget.App.MemoryBrowser.OpenButton` | android:layout_marginTop = 0dp; android:tint = ?attr/colorOutlineVariant; tint = ?attr/colorOutlineVariant |
| `Widget.App.NameEntry.Field` | `Widget.Material3.TextInputEditText.OutlinedBox` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/name_entry_field_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.NameEntry.Layout` | `Widget.Material3.TextInputLayout.OutlinedBox` | android:layout_marginStart = 24dp; android:layout_marginTop = 8dp; android:layout_marginEnd = 24dp; boxCornerRadiusTopStart = 12dp; boxCornerRadiusTopEnd = 12dp; boxCornerRadiusBottomStart = 12dp; boxCornerRadiusBottomEnd = 12dp |
| `Widget.App.NameStyle.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = @dimen/name_style_content_inset; android:paddingTop = @dimen/name_style_small_gap; android:paddingBottom = @dimen/name_style_section_gap |
| `Widget.App.NameStyle.Preview` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 24dp; android:gravity = center; android:textColor = ?attr/appTextColor |
| `Widget.App.NameStyle.RestoreOriginal` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/name_style_small_gap |
| `Widget.App.NameStyle.SaveBar` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:gravity = center_horizontal; android:paddingHorizontal = @dimen/name_style_content_inset; android:paddingTop = @dimen/name_style_small_gap; android:paddingBottom = @dimen/name_style_small_gap; android:background = ?attr/colorSurface |
| `Widget.App.NameStyle.SaveButton` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = center_horizontal; android:singleLine = false; android:textAllCaps = false |
| `Widget.App.NameStyle.SavedPanel` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/name_style_small_gap; android:background = @drawable/bg_name_style_saved_panel; android:padding = @dimen/name_style_panel_padding |
| `Widget.App.NameStyle.SavedValues` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textSize = @dimen/name_style_body_text_size; android:textStyle = normal; android:textColor = ?attr/appTextColor; android:gravity = top&#124;start; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.NameStyle.Scroll` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false |
| `Widget.App.NameStyle.SectionLabel` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_marginTop = @dimen/name_style_section_gap |
| `Widget.App.Page.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = 24dp; android:paddingBottom = 24dp |
| `Widget.App.Page.ControlRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 16dp; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ParallelModels.AllowImages` | `Widget.App.Row.Toggle` |  |
| `Widget.App.ParallelResponse.Controls` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ParallelResponse.Tab` | `Widget.App.Row.Subtitle` | android:layout_width = wrap_content; android:minHeight = @dimen/parallel_response_tab_touch_target; android:maxWidth = @dimen/parallel_response_tab_max_width; android:padding = @dimen/parallel_response_tab_padding; android:gravity = center; android:maxLines = 2; android:ellipsize = end; android:background = ?attr/selectableItemBackground; android:textColor = @color/parallel_response_tab_text; android:clickable = true; android:focusable = true |
| `Widget.App.ParameterInfo.Icon` | `MaterialAlertDialog.Material3.Title.Icon` | android:src = @drawable/ic_info; android:importantForAccessibility = no |
| `Widget.App.ParameterInfo.Title` | `App.MaterialAlertDialog.Title` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_height = wrap_content; android:singleLine = false; android:ellipsize = none; android:autoSizeTextType = none; android:gravity = center; android:accessibilityHeading = true |
| `Widget.App.ParameterInfo.TitleRow` | `MaterialAlertDialog.Material3.Title.Panel` | android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.PickList.Row` | `` | android:layout_width = match_parent; android:layout_height = 56dp; android:gravity = center_vertical; android:paddingStart = 8dp; android:paddingEnd = 8dp; android:textSize = @dimen/pick_list_row_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PickList.Title` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/pick_list_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PlainParameter.CheckRow` | `Widget.App.CheckOption.Row` | android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset |
| `Widget.App.PlainParameter.Header` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/plain_parameter_gap; android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset |
| `Widget.App.PlainParameter.TextLink` | `Widget.App.TextLink` | android:layout_marginStart = @dimen/plain_parameter_inset; android:layout_marginEnd = @dimen/plain_parameter_inset; android:layout_marginTop = @dimen/plain_parameter_link_gap |
| `Widget.App.PopupMenu.Default` | `Widget.Material3.PopupMenu` |  |
| `Widget.App.PopupMenu.List.Default` | `Widget.Material3.PopupMenu.ListPopupWindow` |  |
| `Widget.App.Preserved.AutoCompleteTextView.ActivityImageGallery_ColumnsDropdown` | `` | android:gravity = center; android:textColor = @color/dropdown_text |
| `Widget.App.Preserved.AutoCompleteTextView.ActivityImageGallery_SortDropdown` | `` | android:textColor = @color/dropdown_text |
| `Widget.App.Preserved.BlurView.ActivityAboutNew_ForegroundBlur` | `` | blurOverlayColor = @color/transparent |
| `Widget.App.Preserved.BottomSheetDragHandleView.BottomSheetProfileImageDetail_DragHandle` | `` | android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Preserved.CheckBox.DialogDeleteCompanion_CheckDeleteMemories` | `` | android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.CheckBox.FragmentAddChat_AutoName` | `` | android:layout_width = @dimen/preserved_check_box_layout_width_0dp; android:layout_marginStart = @dimen/preserved_check_box_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_check_box_layout_margin_end_24dp; android:paddingVertical = @dimen/preserved_check_box_padding_vertical_16dp |
| `Widget.App.Preserved.CheckBox.FragmentEditLorebookEntry_FieldEnabled` | `` | android:layout_width = @dimen/preserved_check_box_layout_width_0dp; android:layout_marginStart = @dimen/preserved_check_box_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_check_box_layout_margin_end_24dp; android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_8dp; android:layout_marginBottom = @dimen/preserved_check_box_layout_margin_bottom_24dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.ChipGroup.ActivityCardEntryEditor_ChipsEntryTags` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_chip_chip_group_layout_margin_top_8dp |
| `Widget.App.Preserved.ChipGroup.ViewCardEntry_EntryTags` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_chip_chip_group_layout_margin_top_6dp; chipSpacingHorizontal = @dimen/preserved_com_google_android_material_chip_chip_group_chip_spacing_horizontal_20dp; chipSpacingVertical = @dimen/preserved_com_google_android_material_chip_chip_group_chip_spacing_vertical_6dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityActivation_CircularProgressIndicator` | `` | indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_40dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityConversationSummary_SpinnerCondensed` | `Widget.Material3.CircularProgressIndicator.ExtraSmall` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_end_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityImageview_ProgressBar2` | `Widget.Material3.CircularProgressIndicator` | android:background = @drawable/btn_accent_tonal_v2; android:padding = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_padding_36dp; indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp; trackCornerRadius = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp; trackThickness = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityLegacyChatConverter_ConversionProgress` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_40dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_40dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityLogitBiasList_LogitBiasLoading` | `Widget.Material3.CircularProgressIndicator` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_32dp; indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp; trackThickness = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp; trackCornerRadius = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityMemoryBackupRestore_CompanionBackupSpinner` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_18dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_18dp |
| `Widget.App.Preserved.CircularProgressIndicator.DialogIncludeCondenseProgress_IncludeCondenseProgress` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_48dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_48dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp |
| `Widget.App.Preserved.CircularProgressIndicator.ViewAssistantBotMessage_16` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_24dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_BackgroundDecoration` | `` | android:background = ?attr/appDecorativePanelBackgroundColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Scrollable` | `` | android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tl` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tl_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tr` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tr_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_DebugFeatures` | `` | android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_Tl_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_Tr_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityAdvancedMemorySettings_ActionBar` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.ConstraintLayout.ActivityImageview_1` | `` | android:background = #000000 |
| `Widget.App.Preserved.ConstraintLayout.ActivityLogitBiasList_ConstraintLayout14` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:background = @drawable/bt_top |
| `Widget.App.Preserved.ConstraintLayout.ActivityPurpose_Tl_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityPurpose_Tr_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivitySearch_1` | `` | android:background = ?attr/colorSurface |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_ConstraintLayout16` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_8dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_ConstraintLayout8` | `` | android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_TileDocumentation` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityTerms_Tl_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityTerms_Tr_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityWelcome_Tl_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityWelcome_Tr_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_2` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #FF0000 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_3` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #00FF00 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_4` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #0000FF |
| `Widget.App.Preserved.ConstraintLayout.DialogEditChatTitle_1` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp |
| `Widget.App.Preserved.ConstraintLayout.DialogSingleAction_1` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_16dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentChatsList_BgSearch` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ConstraintLayout.FragmentChatsList_BulkActionsContainer` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal_unmodifiable; android:elevation = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_elevation_6dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentPlayground_6` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentPlayground_LayoutBottom` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp; android:background = @drawable/playground_bottom |
| `Widget.App.Preserved.ConstraintLayout.FragmentTile_3` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_16dp |
| `Widget.App.Preserved.ConstraintLayout.SheetConversationPreview_2` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_8dp |
| `Widget.App.Preserved.ConstraintLayout.ViewActivationPromptItem_Ui` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantBotMessage_BubbleBg` | `` | android:layout_marginTop = @dimen/chat_portrait_vertical_offset; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp; android:background = @drawable/bubble_in; android:padding = @dimen/chat_message_content_padding |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantBotMessage_Ui` | `` | android:paddingTop = @dimen/chat_message_leading_spacing; android:paddingBottom = @dimen/chat_message_unit_spacing |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantUserMessage_BubbleBg` | `` | android:layout_marginTop = @dimen/chat_portrait_vertical_offset; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp; android:background = @drawable/bubble_out; android:gravity = end; android:padding = @dimen/chat_message_content_padding |
| `Widget.App.Preserved.ConstraintLayout.ViewLogitBiasConfigItem_Ui` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_12dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_6dp; android:background = @drawable/btn_accent_tonal_selector_v7; android:backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.ConstraintLayout.ViewLogitBiasItem_Ui` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_24dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3 |
| `Widget.App.Preserved.ConstraintLayout.ViewModel_1` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp |
| `Widget.App.Preserved.ConstraintLayout.ViewModel_VoiceBg` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.ConstraintLayout.ViewPromptVariantEditor_PromptEditorFrame` | `` | android:background = @drawable/bg_prompt_editor; android:padding = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_0dp |
| `Widget.App.Preserved.ConstraintLayout.ViewSearchControls_BgSearch` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ConstraintLayout.ViewSystemPromptItem_Ui` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:minHeight = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_min_height_56dp |
| `Widget.App.Preserved.EditText.ActivityAlertDebugMenu_FieldMemoryMaxLogs` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/preserved_edit_text_layout_margin_start_12dp |
| `Widget.App.Preserved.EditText.ActivityChatOutline_FieldOutlineTags` | `Widget.App.Field.Box` | android:gravity = top&#124;start |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditConfirmCode` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_16dp; android:fontFamily = monospace; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditPassword` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditPasswordConfirm` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_8dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.FragmentChatsList_FieldSearch` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:layout_marginEnd = @dimen/preserved_edit_text_layout_margin_end_4dp; android:background = @color/transparent; android:paddingStart = @dimen/preserved_edit_text_padding_start_16dp; android:paddingEnd = @dimen/preserved_edit_text_padding_end_16dp; android:textColor = ?attr/appPlainFieldTextColor; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.EditText.FragmentPlayground_EditTextIn` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:layout_marginEnd = @dimen/preserved_edit_text_layout_margin_end_36dp; android:background = @color/transparent; android:gravity = start&#124;top; android:padding = @dimen/preserved_edit_text_padding_24dp; android:paddingHorizontal = @dimen/preserved_edit_text_padding_horizontal_16dp; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.EditText.ViewSearchControls_FieldSearch` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:background = @android:color/transparent; android:paddingStart = @dimen/preserved_edit_text_padding_start_16dp; android:paddingEnd = @dimen/preserved_edit_text_padding_end_8dp; android:textColor = ?attr/appPlainFieldTextColor; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityActivationPromptList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityApiEndpointList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLogitBiasConfigList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLorebookEntries_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLorebooksList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityMemoryListSimple_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityMemoryList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityPersonaList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityPromptMemoryList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivitySystemPromptsList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.FragmentChatsList_BtnAdd` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.ActivityImageview_BtnDownload` | `Widget.Material3.FloatingActionButton.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.FloatingActionButton.ActivityImageview_BtnShare` | `Widget.Material3.FloatingActionButton.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentChatsList_BtnImport` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_20dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnRun` | `Widget.Material3.FloatingActionButton.Large.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnStop` | `Widget.Material3.FloatingActionButton.Large.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnTokenize` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_144dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FrameLayout.ActivityChatDrawer_6` | `` | android:layout_height = @dimen/preserved_frame_layout_layout_height_0dp |
| `Widget.App.Preserved.FrameLayout.ActivityProfileImageFraming_FramingRoot` | `` | android:background = @android:color/black |
| `Widget.App.Preserved.FrameLayout.ActivityProfileImages_SelectAllContainer` | `` | android:layout_marginEnd = @dimen/preserved_frame_layout_layout_margin_end_4dp |
| `Widget.App.Preserved.FrameLayout.BottomSheetProfileImageDetail_4` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_200dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_200dp |
| `Widget.App.Preserved.FrameLayout.ViewFlatChatRow_FlatChatImageFrame` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_48dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_frame_layout_layout_margin_end_12dp |
| `Widget.App.Preserved.FrameLayout.ViewGeneratedImageGalleryTile_BadgeContainer` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_32dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_32dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_6dp |
| `Widget.App.Preserved.FrameLayout.ViewProfileImageTile_BadgeContainer` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_26dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_26dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_4dp |
| `Widget.App.Preserved.FrameLayout.ViewProfileImageTile_BadgeDefaultContainer` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_22dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_22dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_4dp |
| `Widget.App.Preserved.FrameLayout.ViewShapeOption_2` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_64dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_64dp |
| `Widget.App.Preserved.FrameLayout.ViewShapeOption_OptionBadge` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_22dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_22dp |
| `Widget.App.Preserved.HorizontalScrollView.ActivityChooseProvider_ChartScroll` | `` | android:layout_marginTop = @dimen/preserved_horizontal_scroll_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_horizontal_scroll_view_layout_margin_bottom_16dp; android:paddingStart = @dimen/preserved_horizontal_scroll_view_padding_start_24dp; android:paddingEnd = @dimen/preserved_horizontal_scroll_view_padding_end_24dp |
| `Widget.App.Preserved.HorizontalScrollView.ActivityMemoryList_FilterBar` | `` | android:layout_width = @dimen/preserved_horizontal_scroll_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_horizontal_scroll_view_layout_margin_top_6dp; android:paddingHorizontal = @dimen/preserved_horizontal_scroll_view_padding_horizontal_16dp |
| `Widget.App.Preserved.ImageButton.ActivityAboutNew_BtnBack` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent; android:backgroundTint = ?attr/appDecorativeTintColor; android:tint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.ImageButton.ActivityAdvancedMemorySettings_BtnBack` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_8dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_8dp; android:background = @drawable/btn_accent_icon_large_100 |
| `Widget.App.Preserved.ImageButton.ActivityDocumentation_BtnBack` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent_icon_large |
| `Widget.App.Preserved.ImageButton.ActivityProfileImageFraming_BtnFlip` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ActivityProfileImageFraming_BtnRotate` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ActivityProfileImages_BtnSelectAllOverflow` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @drawable/btn_accent_icon_large_100 |
| `Widget.App.Preserved.ImageButton.ActivitySummarizerSettings_BtnEditSummarizerEndpoint` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_0dp |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkDelete` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkDeselectAll` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_10dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_10dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkEdit` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkSelectAll` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_4dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnSearch` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnSettings` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_56dp; android:layout_height = @dimen/preserved_image_button_layout_height_56dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ImageButton.FragmentPlayground_BtnReportPlaygroundAbuse` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_56dp; android:layout_height = @dimen/preserved_image_button_layout_height_56dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ImageButton.FragmentPlayground_ClearIn` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_16dp; android:background = @drawable/mtrl_shape_clover; android:backgroundTint = ?attr/appWarningBackgroundColor; android:tint = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.ImageButton.SheetConversationPreview_BtnClosePreview` | `Widget.App.QuickTile.EditButton` | android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_0dp |
| `Widget.App.Preserved.ImageButton.ViewActivationPromptItem_BtnEditActivationPrompt` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnActiveMemories` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginLeft = @dimen/preserved_image_button_layout_margin_left_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnSpeakTop` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_4dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnVersionPromote` | `Widget.App.ResponseVersion.Chevron` | android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_2dp |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnCopy` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnEdit` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnPersistentIncludes` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewIncludesPopupItem_IncludesPopupItemAction` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/preserved_image_button_padding_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewLogitBiasItem_BtnDeleteLogitBias` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_36dp; android:layout_height = @dimen/preserved_image_button_layout_height_36dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewLorebookBook_BtnEditBook` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewLorebookCheckRow_RowBtnEdit` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_8dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingDiscard` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_44dp; android:layout_height = @dimen/preserved_image_button_layout_height_44dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingInfo` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingSave` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_44dp; android:layout_height = @dimen/preserved_image_button_layout_height_44dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryRow_BtnRowAction` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewModel_BtnReasoningSettings` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @color/transparent; android:padding = @dimen/preserved_image_button_padding_12dp |
| `Widget.App.Preserved.ImageButton.ViewModel_BtnRoutingSettings` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewPromptVariantEditor_BtnAddPrompt` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_36dp; android:layout_height = @dimen/preserved_image_button_layout_height_36dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_2dp; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; tint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.ImageButton.ViewSearchControls_BtnSearch` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = @android:color/transparent |
| `Widget.App.Preserved.ImageView.ActivityAboutNew_AppIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_150dp; android:layout_height = @dimen/preserved_image_view_layout_height_150dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_48dp; android:background = @drawable/btn_accent_50; android:backgroundTint = ?attr/appDecorativeTintColor; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ActivityActivation_Logo` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_60dp; android:layout_height = @dimen/preserved_image_view_layout_height_60dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_36dp; android:tint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.ImageView.ActivityAlertDebugMenu_141` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:tint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditorNew_ImageCapabilityChevron_Appearance` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary; android:rotation = 0 |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditor_ImageCapabilityChevron` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditor_ImageCapabilityChevron_Appearance` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary; android:rotation = 0 |
| `Widget.App.Preserved.ImageView.ActivityAppearance_9` | `Widget.App.Row.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ActivityCharacterCard_ImgCardAvatar` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_96dp; android:layout_height = @dimen/preserved_image_view_layout_height_96dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_24dp; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ActivityImageview_Image` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_0dp; android:layout_height = @dimen/preserved_image_view_layout_height_0dp; android:adjustViewBounds = true; android:scaleType = fitCenter |
| `Widget.App.Preserved.ImageView.BottomSheetProfileImageDetail_ImgDetailMissingIcon` | `` | android:padding = @dimen/preserved_image_view_padding_64dp; android:tint = ?attr/colorOnSurfaceVariant |
| `Widget.App.Preserved.ImageView.BottomSheetProfileImageDetail_ImgDetailPreview` | `` | android:background = @drawable/bg_gallery_tile_placeholder; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.FragmentTile_TileIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_16dp |
| `Widget.App.Preserved.ImageView.MaterialItem_Image` | `` | android:foreground = @drawable/ripple_transparent; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_GeneratedImage` | `` | android:adjustViewBounds = true; android:scaleType = fitCenter |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_Icon` | `` | android:layout_marginStart = @dimen/chat_portrait_edge_inset; android:layout_marginTop = @dimen/chat_portrait_top_offset; android:background = @drawable/btn_accent_tonal; android:padding = @dimen/preserved_image_view_padding_6dp |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_ReasoningIndicator` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_32dp; android:layout_height = @dimen/preserved_image_view_layout_height_32dp; android:layout_marginLeft = @dimen/preserved_image_view_layout_margin_left_8dp; android:background = @color/transparent; android:scaleType = center |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_ArtifactBookmark` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_4dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_CondensedBookmark` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_GeneratedImage` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_240dp; android:layout_height = @dimen/preserved_image_view_layout_height_240dp |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_Icon` | `` | android:layout_marginTop = @dimen/chat_portrait_top_offset; android:layout_marginEnd = @dimen/chat_portrait_edge_inset; android:background = @drawable/btn_accent_tonal; android:padding = @dimen/preserved_image_view_padding_6dp |
| `Widget.App.Preserved.ImageView.ViewChatNameMin_ChatIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_52dp; android:layout_height = @dimen/preserved_image_view_layout_height_54dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_image_view_layout_margin_bottom_12dp; android:background = @drawable/mtrl_shape_clover; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ViewChatName_ChatIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_64dp; android:layout_height = @dimen/preserved_image_view_layout_height_64dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_image_view_layout_margin_bottom_12dp; android:background = @drawable/mtrl_shape_clover; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ViewChatName_PinMarker` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_8dp; android:padding = @dimen/preserved_image_view_padding_4dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatBookmarkOverlay` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_16dp; android:layout_height = @dimen/preserved_image_view_layout_height_16dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatChevron` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatImage` | `` | android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatLeadingIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_6dp |
| `Widget.App.Preserved.ImageView.ViewGeneratedImageGalleryTile_BadgeIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp |
| `Widget.App.Preserved.ImageView.ViewGeneratedImageGalleryTile_ImgThumbnail` | `` | android:adjustViewBounds = true; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewIncludeCollapsed_IncludeCollapsedChevron` | `Widget.App.Include.Icon` | android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_12dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludeRow_IncludeIcon` | `Widget.App.Include.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludeSummary_IncludeSummaryChevron` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_18dp; android:layout_height = @dimen/preserved_image_view_layout_height_18dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_4dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludesPopupItem_IncludesPopupItemIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewMemoryPendingCard_PendingCaution` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; tint = ?attr/colorError |
| `Widget.App.Preserved.ImageView.ViewMemoryPendingCard_PendingIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_36dp; android:layout_height = @dimen/preserved_image_view_layout_height_36dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_12dp; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewMemoryRow_RowIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_36dp; android:layout_height = @dimen/preserved_image_view_layout_height_36dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_14dp; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewModel_ModelUnavailableWarning` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_16dp; tint = ?attr/colorError |
| `Widget.App.Preserved.ImageView.ViewProfileImageTile_10` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_14dp; android:layout_height = @dimen/preserved_image_view_layout_height_14dp; android:tint = @android:color/white |
| `Widget.App.Preserved.ImageView.ViewProfileImageTile_ImgMissingIcon` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_32dp; android:layout_height = @dimen/preserved_image_view_layout_height_32dp; android:tint = ?attr/colorOnSurfaceVariant |
| `Widget.App.Preserved.ImageView.ViewRoleplayCharacterRow_PersonaMenu` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_48dp; android:layout_height = @dimen/preserved_image_view_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/preserved_image_view_padding_12dp; android:scaleType = center; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Preserved.LinearLayout.ActivityAboutNew_ConstraintLayout` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_32dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityAboutNew_ConstraintLayoutiufthkjbl` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_20dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityActiveMemories_ActiveMemoriesContent` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityAdvancedMemorySettings_6` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityAiSystemSettings_RowApiProfiles` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityAiSystemSettings_RowModelCleanup` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_13` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_4dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_14` | `` | android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_17` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_10dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_8` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_9` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_RowAudioDebugging` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_28dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_13` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_67` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_9` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityBody` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityHeader` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityRows` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_RowChooseProvider` | `Widget.App.Row.WithSubtitle` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_RowStreaming` | `Widget.App.CheckOption.Row` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityAudioDebugging_18` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityAudioDebugging_9` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCampaignDetail_16` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCampaignDetail_RowCampaignStatus` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCardEntryEditor_39` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:baselineAligned = false; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCardEntryEditor_RowEntryKind` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCharacters_6` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityCharacters_RowPersonas` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatDrawer_11` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_64dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatDrawer_2` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_64dp; android:gravity = center_vertical; android:paddingStart = @dimen/preserved_linear_layout_padding_start_20dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatStorageLocked_2` | `` | android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_32dp |
| `Widget.App.Preserved.LinearLayout.ActivityChooseProvider_BoxPreferredOrder` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:background = @drawable/bg_field_box; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityChooseProvider_RowAllowFallbacks` | `Widget.App.Row.Toggle` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityCompanionDetail_DraftContainer` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCompanionDetail_RowParticipation` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityConversationSummary_9` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityConversationSummary_RowCondensedStatus` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityEditPersona_AdditionalLorebooksList` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_BottomBar` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_GalleryControls` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_12dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_ShowLabelsRow` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = end&#124;center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageview_LayoutLoading` | `` | android:background = ?attr/appBackdropColor; android:elevation = @dimen/preserved_linear_layout_elevation_10dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityLogCabin_RowCrashLog` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogCabin_RowEventLog` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogitBiasList_LinearLayout24` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogs_LogEntries` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogs_RowNewestFirst` | `Widget.App.Row.Toggle` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLorebooksList_FilterBar` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityLorebooksList_ModeToggleContainer` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp; android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistantAdvancedSettings_RowMinImportance` | `Widget.App.Row.WithSubtitle` | android:background = @null |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_26` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_6` | `` | android:padding = @dimen/preserved_linear_layout_padding_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_AnalysisProgressContainer` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_14dp; android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_NotReadyContainer` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_RowAnalysisType` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_20dp; android:background = @null; android:gravity = top |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryEditor_41` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryEditor_SectionLinkCard` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryPossibleMatchReview_ReviewResolution` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImageFraming_FramingBottom` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImageFraming_FramingTopControls` | `` | android:padding = @dimen/preserved_linear_layout_padding_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_BottomBar` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_16dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_ContentFrame` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_EmptyState` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_32dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_48dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_LabelsFilterRow` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_6` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_7` | `` | android:gravity = center_vertical; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_6dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_RowToolSupport` | `Widget.App.CheckOption.Row` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityReasoningSettings_RowThinking` | `Widget.App.Row.Toggle` | android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_6` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_BtnChoiceProtected` | `` | android:background = @drawable/expandable_window_background_16; android:padding = @dimen/preserved_linear_layout_padding_18dp |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_BtnChoiceUnencrypted` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_14dp; android:background = @drawable/expandable_window_background_16; android:padding = @dimen/preserved_linear_layout_padding_18dp |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_ExpandableWindow` | `` | android:background = @drawable/expandable_window_background |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_ThreadLoading` | `` | android:background = ?attr/colorSurface; android:elevation = @dimen/preserved_linear_layout_elevation_10dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_TileCharacters` | `Widget.App.Row.WithSubtitle` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivitySummarizerSettings_RowSummarizerEndpoint` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityWelcome_Logo` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_160dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_160dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_120dp; android:background = @drawable/assistant |
| `Widget.App.Preserved.LinearLayout.BottomSheetProfileImageDetail_2` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_24dp |
| `Widget.App.Preserved.LinearLayout.BottomSheetProfileImageDetail_ContainerDetailIdentityList` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_4dp |
| `Widget.App.Preserved.LinearLayout.DialogBackupUnlockField_1` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.DialogChatExport_ChatExportRowIncludeCompanionTokens` | `Widget.App.Row.Toggle` | android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.DialogChatExport_ChatExportRowIncludeThinking` | `Widget.App.Row.Toggle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.LinearLayout.DialogChatRestoreConflict_2` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_24dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogDefaultShape_ContainerShapeOptions` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_8dp |
| `Widget.App.Preserved.LinearLayout.DialogGeneratedImagePrompt_1` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_16dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogGeneratedImagePrompt_11` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.DialogIncludeCondenseProgress_1` | `` | android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.DialogMessageDeleteActions_1` | `` | android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogTwoActionsEnd_1` | `` | android:gravity = end; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.FragmentAddChat_NameFieldsGroup` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:baselineAligned = false |
| `Widget.App.Preserved.LinearLayout.FragmentPlayground_5` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.MaterialItem_CarouselItemBackground` | `` | android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.LinearLayout.SheetConversationPreview_PreviewStartRow` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewActivationPromptItemRow_Ui` | `Widget.App.Row.TitleOnly` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ViewArchivistRunRow_1` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_10dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_10dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_GeneratedImageActions` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_ImageFrame` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_LinearLayout3` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/chat_message_speaker_inset; android:layout_marginEnd = @dimen/chat_message_ai_right_inset |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_VersionNav` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_4dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_ImageFrame` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_8dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_LinearLayout3` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/chat_message_user_left_inset; android:layout_marginEnd = @dimen/chat_message_speaker_inset; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_MessageActionsRow` | `` | android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ViewCardEntry_EntryRoot` | `` | android:background = ?attr/selectableItemBackground; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_6dp |
| `Widget.App.Preserved.LinearLayout.ViewCardSection_1` | `` | android:paddingTop = @dimen/card_section_gap |
| `Widget.App.Preserved.LinearLayout.ViewChatNameMin_LinearLayout27` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_12dp |
| `Widget.App.Preserved.LinearLayout.ViewChatName_LinearLayout27` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_12dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ViewConversationPreviewMarker_1` | `` | android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewConversationPreviewMessage_1` | `` | android:background = ?attr/selectableItemBackground; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_10dp |
| `Widget.App.Preserved.LinearLayout.ViewDamagedChatDetection_1` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ViewDamagedChatEntry_1` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ViewDialogHintToggle_1` | `Widget.App.CheckOption.Row` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ViewGeneratedImageGalleryTile_1` | `` | android:layout_margin = @dimen/preserved_linear_layout_layout_margin_4dp; android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ViewGeneratedImageGalleryTile_LabelBlock` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_4dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_1` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_12dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_32dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_2` | `` | android:background = @drawable/bubble_in; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_5` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.LinearLayout.ViewImageSettingBoolean_2` | `Widget.App.ImageGeneration.Options` | android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewIncludeCollapsed_IncludeCollapsedRow` | `Widget.App.Include.Row` | android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ViewIncludeSummary_IncludeSummaryHeader` | `` | android:background = @drawable/bg_field_box; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_32dp; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp |
| `Widget.App.Preserved.LinearLayout.ViewIncludeSummary_IncludeSummaryList` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_8dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewIncludesPopupItem_IncludesPopupItemRow` | `` | android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_44dp; android:paddingStart = @dimen/preserved_linear_layout_padding_start_4dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_0dp |
| `Widget.App.Preserved.LinearLayout.ViewLoreSuggestion_5` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ViewLoreSuggestion_Ui` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:padding = @dimen/preserved_linear_layout_padding_16dp |
| `Widget.App.Preserved.LinearLayout.ViewMemoryFilterDropdown_1` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_6dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewMemoryPendingCard_PendingActions` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = end&#124;center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewMemoryPendingCard_Ui` | `Widget.App.MemoryBrowser.Card` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_8dp; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_14dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ViewMemoryRow_RowPendingActions` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_14dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_10dp |
| `Widget.App.Preserved.LinearLayout.ViewParallelResponseControls_ParallelResponseTabs` | `` | android:paddingBottom = @dimen/parallel_response_tab_padding |
| `Widget.App.Preserved.LinearLayout.ViewQuickSettingsSummarizerBlock_RowSummarizerWindow` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewQuickSettingsSummarizerBlock_RowUseSummarizer` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewRegenerateUnavailablePopup_1` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_300dp; android:background = @drawable/ui_dialog_rounded; android:paddingStart = @dimen/preserved_linear_layout_padding_start_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.ViewReviewMemoryCard_1` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_6dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_14dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ViewReviewMemoryCard_ReviewEditSection` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp |
| `Widget.App.Preserved.LinearLayout.ViewSearchControls_SearchControls` | `Widget.App.Page.Content` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_0dp |
| `Widget.App.Preserved.LinearLayout.ViewShapeOption_OptionRoot` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/selectableItemBackground; android:gravity = center; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_8dp |
| `Widget.App.Preserved.LinearLayout.ViewSummarySection_1` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:padding = @dimen/preserved_linear_layout_padding_4dp |
| `Widget.App.Preserved.LinearLayout.ViewSummarySection_2` | `` | android:gravity = center_vertical&#124;start |
| `Widget.App.Preserved.LinearProgressIndicator.ActivityMemoryAssistant_AnalysisBar` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_10dp |
| `Widget.App.Preserved.LinearProgressIndicator.ViewEmbeddingModelRow_ModelRowProgress` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_4dp |
| `Widget.App.Preserved.ListView.ActivityActivationPromptList_ListView` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:paddingVertical = @dimen/preserved_list_view_padding_vertical_8dp |
| `Widget.App.Preserved.ListView.ActivityLogitBiasConfigList_ListView` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_6dp |
| `Widget.App.Preserved.ListView.ActivityLogitBiasList_ListView` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_8dp |
| `Widget.App.Preserved.ListView.FragmentModelSelector_VoicesList` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_12dp; android:elevation = @dimen/preserved_list_view_elevation_1dp; android:paddingBottom = @dimen/preserved_list_view_padding_bottom_24dp |
| `Widget.App.Preserved.LoadingIndicator.ActivityModelCleanup_ModelCleanupProgress` | `Widget.Material3.LoadingIndicator` | android:layout_width = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_width_40dp; android:layout_height = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_height_40dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_top_8dp |
| `Widget.App.Preserved.LoadingIndicator.ActivitySettings_ProgressBar4` | `Widget.Material3.LoadingIndicator` | indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp |
| `Widget.App.Preserved.LoadingIndicator.FragmentModelSelector_ProgressBar` | `Widget.Material3.LoadingIndicator` | android:layout_margin = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_64dp; indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp |
| `Widget.App.Preserved.LoadingIndicator.FragmentPlayground_RunLoader` | `Widget.Material3.LoadingIndicator` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_bottom_16dp; android:elevation = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_elevation_1dp; indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_56dp |
| `Widget.App.Preserved.MaskableFrameLayout.MaterialItem_CarouselItemContainer` | `` | android:layout_width = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_width_250dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_end_8dp; android:foreground = ?attr/selectableItemBackground |
| `Widget.App.Preserved.MaterialButton.ActivityAboutNew_BtnGithub` | `Widget.Material3.Button.TonalButton` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_horizontal_8dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_20dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_8dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconPadding = @dimen/preserved_com_google_android_material_button_material_button_icon_padding_12dp; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityActivation_BtnNext` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_36dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityAdvancedMemorySettings_BtnRebuildIndex` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityApiEndpointEditor_BtnClearImageCapability` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityApiEndpointEditor_BtnClearToolCapability` | `AppButton.Destructive` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCampaignDetail_BtnCampaignMemories` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.ActivityCampaignDetail_BtnCampaignTeardown` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntryPromote` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntrySave` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntryTagAdd` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCharacterCard_BtnCardMemories` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityChatStorageLocked_BtnStorageLockedRetry` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_32dp |
| `Widget.App.Preserved.MaterialButton.ActivityChooseProvider_BtnProviderFilters` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_18dp |
| `Widget.App.Preserved.MaterialButton.ActivityChooseProvider_BtnViewAllModels` | `AppButton.Primary` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityCompanionDetail_BtnMemories` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityConversationSummary_BtnRevertCondensed` | `AppButton.Destructive.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityEditPersona_BtnAddLorebooks` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/companion_editor_bottom_gap |
| `Widget.App.Preserved.MaterialButton.ActivityLegacyChatConverter_BtnChooseLegacyPackage` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLogitBiasList_BtnAddPair` | `Widget.Material3.Button.TonalButton` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp; backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.MaterialButton.ActivityLogs_BtnClearLog` | `AppButton.Destructive` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_6dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLogs_BtnCopyLog` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_6dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLorebookDebug_BtnClear` | `` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityLorebooksList_BtnFilterTag` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp; android:maxWidth = @dimen/preserved_com_google_android_material_button_material_button_max_width_160dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistantAdvancedSettings_BtnResetPrompt` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistantAdvancedSettings_BtnSave` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnAnalyze` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_16sp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnCancel` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_16sp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnDegradedRepair` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnDegradedRevert` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnSetup` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryBackupRestore_BtnChangeManualLocation` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryBackupRestore_BtnMemoryReset` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryFilterPanel_BtnResetFilters` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryList_PendingBanner` | `Widget.Material3.Button.TonalButton` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_horizontal_16dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_6dp; android:gravity = start&#124;center_vertical |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryPossibleMatchReview_BtnReviewReplace` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryPossibleMatchReview_BtnReviewSupersede` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityPurpose_BtnNext` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityRecoveryBackup_BtnSetupContinue` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivitySummarizerPrompts_BtnGo` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityTerms_BtnNext` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_36dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityTerms_BtnViewPrivacy` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_10dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold |
| `Widget.App.Preserved.MaterialButton.ActivityWelcome_BtnNext` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_48dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityWorldDetail_BtnWorldMemories` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.BottomSheetProfileImageDetail_BtnDetailDeletePermanently` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.DialogChatRestoreConflict_ChatRestoreKeepCurrent` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.DialogChatRestoreConflict_ChatRestorePreviewCurrent` | `AppButton.Secondary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.DialogMessageDeleteActions_MessageDeleteCancel` | `AppButton.Destructive` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp |
| `Widget.App.Preserved.MaterialButton.DialogMessageDeleteActions_MessageDeleteKeep` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActionsCancelFirst_BtnDialogDestructiveAction` | `AppButton.Destructive.DialogAction` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActionsEnd_BtnDialogEndCancel` | `AppButton.Destructive.Inline` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActions_BtnDialogPrimaryAction` | `AppButton.Primary.DialogAction` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.FragmentModelSelector_BtnUseCurrentModel` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp |
| `Widget.App.Preserved.MaterialButton.FragmentModelSelector_BtnViewAll` | `AppButton.Primary` | android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_BtnCancel` | `Widget.Material3.Button` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_bottom; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp; android:textColor = ?attr/colorPrimary; backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_BtnSend` | `Widget.Material3.Button` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_top; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_GroqConsole` | `Widget.Material3.Button` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_OpenrouterDiscord` | `Widget.Material3.Button` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp |
| `Widget.App.Preserved.MaterialButton.ViewArchivistRunRow_BtnRerun` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_14dp; android:minWidth = @dimen/preserved_com_google_android_material_button_material_button_min_width_0dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_13sp |
| `Widget.App.Preserved.MaterialButton.ViewEmbeddingModelRow_ModelRowAction` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_12dp |
| `Widget.App.Preserved.MaterialButton.ViewImageConfirmationCard_BtnConfirmationCancel` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ViewLogEntry_BtnLogEntryCopy` | `AppButton.Primary.Inline.End` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ViewLogitBiasConfigItem_BtnEditBiases` | `Widget.Material3.Button.TextButton` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_4dp |
| `Widget.App.Preserved.MaterialButton.ViewLoreSuggestion_BtnApprove` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_4dp |
| `Widget.App.Preserved.MaterialButton.ViewMemoryPendingCard_PendingImportance` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp; android:minHeight = @dimen/preserved_com_google_android_material_button_material_button_min_height_32dp |
| `Widget.App.Preserved.MaterialButton.ViewSummarySection_SummarySectionRewrite` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialCardView.ViewChatNameMin_Root` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp; strokeColor = @color/transparent; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCardView.ViewChatName_Root` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp; cardElevation = @dimen/preserved_com_google_android_material_card_material_card_view_card_elevation_3dp; strokeColor = @color/transparent; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCardView.ViewIncludesPopup_1` | `` | android:minWidth = @dimen/preserved_com_google_android_material_card_material_card_view_min_width_300dp; cardBackgroundColor = ?attr/colorSurfaceContainerHigh; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_16dp; cardElevation = @dimen/preserved_com_google_android_material_card_material_card_view_card_elevation_8dp; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCheckBox.DialogIncludeCondenseHint_IncludeCondenseNeverShow` | `` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.MaterialCheckBox.ViewDialogResummarizeSection_CheckResummarizeRemember` | `Widget.App.CheckOption.CheckBox` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_12dp |
| `Widget.App.Preserved.MaterialCheckBox.ViewLorebookBook_CheckPick` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialCheckBox.ViewReviewMemoryCard_ReviewCheck` | `` | android:minWidth = @dimen/preserved_com_google_android_material_checkbox_material_check_box_min_width_0dp; android:minHeight = @dimen/preserved_com_google_android_material_checkbox_material_check_box_min_height_0dp |
| `Widget.App.Preserved.MaterialSwitch.ActivityAlertDebugMenu_SwitchMemoryDebug` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_12dp |
| `Widget.App.Preserved.MaterialSwitch.ActivityImageGallery_SwitchShowLabels` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_4dp |
| `Widget.App.Preserved.MessageMetadataView.ViewAssistantBotMessage_MessageMeta` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_width_0dp; android:layout_marginBottom = @dimen/preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_margin_bottom_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_message_metadata_text_size |
| `Widget.App.Preserved.NestedScrollView.DialogGeneratedImagePrompt_5` | `` | android:layout_marginTop = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_margin_top_8dp; android:maxHeight = @dimen/preserved_androidx_core_widget_nested_scroll_view_max_height_380dp; android:paddingEnd = @dimen/preserved_androidx_core_widget_nested_scroll_view_padding_end_8dp |
| `Widget.App.Preserved.ParameterSectionHeader.ActivityApiEndpointEditor_HeaderStreaming` | `` | android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_16dp; android:paddingTop = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_padding_top_24dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsLogitSeedBlock_HeaderLogitBias` | `` | android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsModelSettingsBlock_HeaderTemperature` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp; android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_8dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsSummarizerBlock_4` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp; android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp |
| `Widget.App.Preserved.PortraitAwareMessageTextView.ViewAssistantBotMessage_Message` | `` | android:minWidth = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_min_width_50dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp |
| `Widget.App.Preserved.PortraitAwareMessageTextView.ViewAssistantUserMessage_Message` | `` | android:textColor = ?attr/colorSurface; android:textSize = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp |
| `Widget.App.Preserved.RadioButton.FragmentReportContent_OptionMessageOnly` | `` | android:paddingVertical = @dimen/preserved_radio_button_padding_vertical_16dp |
| `Widget.App.Preserved.RadioGroup.DialogLogExport_LogExportFormat` | `` | android:paddingHorizontal = @dimen/preserved_radio_group_padding_horizontal_20dp |
| `Widget.App.Preserved.RadioGroup.FragmentReportContent_RadioGroup3` | `` | android:layout_width = @dimen/preserved_radio_group_layout_width_0dp; android:layout_marginStart = @dimen/preserved_radio_group_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_radio_group_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_radio_group_layout_margin_end_24dp |
| `Widget.App.Preserved.RadioGroup.FragmentSelectLanguage_5` | `` | android:paddingStart = @dimen/preserved_radio_group_padding_start_24dp; android:paddingEnd = @dimen/preserved_radio_group_padding_end_24dp; android:paddingBottom = @dimen/preserved_radio_group_padding_bottom_84dp |
| `Widget.App.Preserved.RecyclerView.ActivityChatDrawer_DrawerHierarchy` | `` | android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_4dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_4dp |
| `Widget.App.Preserved.RecyclerView.ActivityImageGallery_RecyclerGallery` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:padding = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_4dp |
| `Widget.App.Preserved.RecyclerView.ActivityMaterial_Carousel2_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:layout_marginStart = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_bottom_24dp |
| `Widget.App.Preserved.RecyclerView.ActivityMaterial_Carousel_Appearance` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_250dp; android:layout_marginStart = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp |
| `Widget.App.Preserved.RecyclerView.ActivityProfileImages_RecyclerGallery` | `` | android:paddingHorizontal = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_horizontal_8dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_16dp |
| `Widget.App.Preserved.RecyclerView.ActivitySearch_SearchResults` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp |
| `Widget.App.Preserved.RecyclerView.FragmentChatsList_Chats` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_minus_24dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_40dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_20dp |
| `Widget.App.Preserved.RecyclerView.SheetConversationPreview_PreviewMessages` | `` | android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp |
| `Widget.App.Preserved.ResponsiveMessageActionsLayout.ViewAssistantBotMessage_AssistantActionRow` | `` | android:layout_marginTop = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.RotationDialView.ActivityProfileImageFraming_RotationDial` | `` | android:layout_height = @dimen/preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_height_64dp; android:layout_marginTop = @dimen/preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_margin_top_4dp |
| `Widget.App.Preserved.SamplingParameterControl.ViewQuickSettingsModelSettingsBlock_TemperatureSlider` | `Widget.App.SamplingSlider.Container` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_sampling_parameter_control_layout_width_0dp |
| `Widget.App.Preserved.ScrollView.ActivityActivation_8` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityActiveMemories_Scroll` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_scroll_view_padding_bottom_24dp |
| `Widget.App.Preserved.ScrollView.ActivityEditActivationPrompt_Scroll` | `` | android:paddingBottom = @dimen/page_scroll_end_gap_compact; android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityLogExport_Scroll` | `` | android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityLogs_14` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_scroll_view_layout_margin_top_16dp; android:layout_marginBottom = @dimen/preserved_scroll_view_layout_margin_bottom_16dp |
| `Widget.App.Preserved.ScrollView.ActivityLorebookDebug_Scroll` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:padding = @dimen/preserved_scroll_view_padding_16dp |
| `Widget.App.Preserved.ScrollView.ActivityModelRuleEditor_Scroll` | `Widget.App.ModelRuleEditor.Scroll` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivitySystemPromptEditor_Scroll` | `` | android:paddingBottom = @dimen/page_scroll_end_gap; android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.FragmentSelectLanguage_3` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_scroll_view_layout_margin_top_24dp |
| `Widget.App.Preserved.Slider.ActivityProfileImageFraming_FramingZoomSlider` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_top_4dp |
| `Widget.App.Preserved.Slider.FragmentEditApiEndpoint_SliderTemperature` | `` | android:layout_width = @dimen/preserved_com_google_android_material_slider_slider_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_start_20dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_end_20dp |
| `Widget.App.Preserved.Space.ActivityCharacterCard_14` | `` | android:layout_height = @dimen/preserved_space_layout_height_12dp |
| `Widget.App.Preserved.Space.ViewAssistantBotMessage_21` | `` | android:layout_width = @dimen/preserved_space_layout_width_0dp; android:layout_height = @dimen/preserved_space_layout_height_1dp |
| `Widget.App.Preserved.SquareFrameLayout.ViewProfileImageTile_TileRoot` | `` | android:layout_margin = @dimen/preserved_org_teslasoft_assistant_ui_views_square_frame_layout_layout_margin_4dp; android:background = @drawable/bg_gallery_tile_placeholder; android:foreground = ?attr/selectableItemBackground |
| `Widget.App.Preserved.TextInputEditText.ActivityActivation_Password` | `` | android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityApiEndpointEditor_FieldContextWindow` | `Widget.App.Field.Box` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:textColorHint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityApiEndpointEditor_FieldLabel` | `Widget.App.Field.Box` | android:textColorHint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityCampaignDetail_FieldCampaignQuestAnchor` | `` | android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.ActivityCharacterCard_FieldCardSpecies` | `Widget.App.Field.Box` | android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.ActivityEditActivationPrompt_FieldPrompt` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ActivityEditActivationPrompt_FieldTitle` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp |
| `Widget.App.Preserved.TextInputEditText.ActivityEditLorebook_FieldDescription` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ActivityEditLorebook_FieldTag` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp |
| `Widget.App.Preserved.TextInputEditText.ActivityMemoryAssistantAdvancedSettings_FieldMaxSuggestions` | `Widget.App.Field.NumberBlank` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp |
| `Widget.App.Preserved.TextInputEditText.ActivityMemoryList_FieldSearch` | `` | android:textColorHint = ?attr/appMemorySearchHintColor |
| `Widget.App.Preserved.TextInputEditText.DialogEditChatTitle_ChatTitleEditText` | `Widget.App.Field.Box` | android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.DialogGeneratedImagePrompt_SummaryDialogField` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_4dp; android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.DialogIncludeEdit_IncludeEditText` | `Widget.App.Field.Box` | android:gravity = top; android:maxHeight = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_max_height_260dp |
| `Widget.App.Preserved.TextInputEditText.FragmentActivationPrompt_PromptInput` | `` | android:gravity = top&#124;start; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentAddChat_FieldName` | `` | android:backgroundTint = ?attr/appFieldAccentTextColor; android:textColor = ?attr/colorPrimary; android:textColorHighlight = ?attr/colorSurfaceContainerHigh; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentEditApiEndpoint_FieldApiKey` | `` | android:textColorLink = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentReportContent_FieldAdditionalInfo` | `` | android:gravity = start&#124;top |
| `Widget.App.Preserved.TextInputEditText.ViewPromptVariantEditor_FieldPrompt` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:background = @android:color/transparent; android:padding = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_padding_12dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ViewQuickSettingsSummarizerBlock_FieldSummarizerWindow` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_12dp |
| `Widget.App.Preserved.TextInputEditText.ViewSummarySection_SummarySectionText` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp; android:gravity = top |
| `Widget.App.Preserved.TextInputLayout.ActivityActivation_TextInputLayout` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp; boxStrokeColor = @drawable/box_stroke_color |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_10` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_12` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_14` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryCastStatus` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryChanges` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryCondition` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryDescription` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryDisposition` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryHolder` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryIdentity` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryName` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryQuantity` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntrySignificance` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryTagInput` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_4dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_4dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_4dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_4dp |
| `Widget.App.Preserved.TextInputLayout.ActivityImageGallery_ColumnsDropdownLayout` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_84dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp |
| `Widget.App.Preserved.TextInputLayout.ActivityImageGallery_SortDropdownLayout` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_11` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_9` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_TextInputLayout13` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLorebooksList_TextInputLayoutSearch` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryAssistantAdvancedSettings_41` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryAssistantAdvancedSettings_46` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryEditor_44` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryListSimple_SearchBar` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_16dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:textColorHint = ?attr/appMemorySearchHintColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryList_SearchBar` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:textColorHint = ?attr/appMemorySearchHintColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityProfileImages_FilterDropdownLayout` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_130dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_10` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_12` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_14` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_16` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.DialogFineRotation_FineRotationInputLayout` | `Widget.Material3.TextInputLayout.OutlinedBox` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.TextInputLayout.FragmentActivationPrompt_PromptInputLayout` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_24dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_24dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_24dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_24dp |
| `Widget.App.Preserved.TextInputLayout.FragmentAddChat_4` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:textColor = ?attr/colorPrimary; android:textColorHint = ?attr/appMaterialFieldTextColor; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp; boxStrokeColor = @drawable/box_stroke_color; boxStrokeErrorColor = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.TextInputLayout.FragmentEditApiEndpoint_TextInputLayout10` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.FragmentReportContent_TextInputLayout2` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ViewReviewMemoryCard_18` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ActivityAboutNew_AppVer` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_8dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityAboutNew_TextView78` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_28sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView2` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView21` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:background = @drawable/btn_tip2; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appErrorIndicatorColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView3` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView47` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:textColor = ?attr/colorPrimary |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_7` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_8` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_24dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_TextIndexStatus` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_TextMemoryStatus` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityAiSystemSettings_7` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_10` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_11` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_15` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_43` | `Widget.App.Section.Title` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_44` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_72` | `Widget.App.Section.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_ImageCapabilityEmpty` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_TextFieldLabelError` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_10` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_12` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_13` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_28dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_31` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_20dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_9` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCampaignStatusValue` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCardWarning` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCardWordCount` | `` | android:background = @drawable/bg_card_count; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_10dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextSaveFirst` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityCardEntryEditor_37` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCardEntryEditor_LabelEntryKind` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityCharacterCard_11` | `Widget.App.Field.Label` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivityChatDrawer_3` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_22sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityChatStorageLocked_StorageLockedBody` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/colorOnSurfaceVariant; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivityChatStorageLocked_StorageLockedTitle` | `` | android:textColor = ?attr/colorOnSurface; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_8` | `Widget.App.Screen.Intro` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_FieldRoutingType` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextPreferredOrder` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextProviderStatus` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextProviderWarning` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCompanionDetail_8` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCompanionDetail_TextCompanionName` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_22sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityConversationSummary_TextCondensedStatus` | `Widget.App.Screen.Intro` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_LabelFieldPrompt` | `Widget.App.Field.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_LabelFieldTitle` | `Widget.App.Field.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_TextFieldTitleError` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityEditLorebook_HintFieldName` | `Widget.App.Field.Hint` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPersonaNameError` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPresentationCounter` | `Widget.App.Field.Counter` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPresentationError` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextShortDescriptionWarning` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:gravity = end |
| `Widget.App.Preserved.TextView.ActivityImageGallery_BtnSelect` | `` | android:layout_height = @dimen/preserved_text_view_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityImageGallery_EmptyState` | `` | android:gravity = center; android:padding = @dimen/preserved_text_view_padding_32dp; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ActivityImageGallery_TextInlineStatus` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:padding = @dimen/preserved_text_view_padding_12dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ActivityImageGallery_TextShowLabels` | `` | android:background = ?attr/selectableItemBackground; android:padding = @dimen/preserved_text_view_padding_4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityLegacyChatConverter_TextConversionStatus` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivityLogCabin_13` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityLorebookDebug_DebugText` | `` | android:fontFamily = monospace; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityLorebookEntries_BookDescription` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityLorebooksList_9` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp |
| `Widget.App.Preserved.TextView.ActivityLorebooksList_BtnModeLorebooks` | `` | android:padding = @dimen/preserved_text_view_padding_8dp; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistantAdvancedSettings_44` | `Widget.App.Section.Title` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_13` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_16` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_22` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_23` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_AnalysisHeading` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp; android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_AnalysisPercent` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_FactPending` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_FactSinceRun` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_LinkViewPending` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:gravity = center; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_NotReadyLabel` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_RecentHeader` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_StatusDetails` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_StatusLabel` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_14dp; android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_TextHint` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryBackupRestore_CompanionBackupProgressText` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryBackupRestore_TextManualLocation` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryControls_TextEngineNeedsModel` | `Widget.App.Section.Hint` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryControls_TextMemoryEngineValue` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_DropdownTargets` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:background = @drawable/bg_dropdown_box; android:padding = @dimen/preserved_text_view_padding_10dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_TextNeedsTarget` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_TextTargetsHeading` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryList_EmptyView` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_32dp; android:gravity = center; android:paddingTop = @dimen/preserved_text_view_padding_top_48dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryPossibleMatchReview_ReviewSelectHint` | `` | android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityModelCleanup_TextReportGenerated` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityModelCleanup_TextUncheckedEndpoints` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/colorError |
| `Widget.App.Preserved.TextView.ActivityProfileImageFraming_13` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:gravity = center; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ActivityProfileImageFraming_FineRotationReadout` | `` | android:layout_height = @dimen/preserved_text_view_layout_height_48dp; android:background = ?attr/selectableItemBackground; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_72dp; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_BtnSelect` | `` | android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:minHeight = @dimen/preserved_text_view_min_height_48dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextEmptyBody` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextEmptyTitle` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextInlineStatus` | `` | android:background = ?attr/colorSurfaceContainerHigh; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_10dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextSelectAllShown` | `` | android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:minHeight = @dimen/preserved_text_view_min_height_48dp; android:maxWidth = @dimen/preserved_text_view_max_width_140dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextSelectionCount` | `Widget.App.HeaderTitle.Selection` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_4dp |
| `Widget.App.Preserved.TextView.ActivityProviderFilterPanel_ValueAlphabetical` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView2` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView4` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityReasoningSettings_TextThinkingValue` | `` | android:gravity = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_10` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_15` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_30` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_9` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextPasswordError` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextRecoveryCode` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:background = @drawable/expandable_window_background_16; android:fontFamily = monospace; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextResultDetail` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityRoleplayHub_7` | `Widget.App.Screen.Intro` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivitySearch_SearchStatus` | `Widget.App.Search.Status` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerEndpointValue` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerModelValue` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerRoutingValue` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp |
| `Widget.App.Preserved.TextView.ActivitySystemPromptsList_EmptyView` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_32dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityTerms_TextView4` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityWelcome_TextView` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:gravity = center; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityWelcome_TextView2` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_32dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_32dp; android:gravity = center; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailDateAdded` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:gravity = center_horizontal; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailStatus` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:gravity = center_horizontal; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailUsageTotal` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.DialogChatExport_4` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.DialogChatRestoreConflict_7` | `Widget.App.Row.Title` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.DialogGeneratedImagePrompt_PromptDialogTitle` | `Widget.App.Row.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.DialogGeneratedImagePrompt_SummaryDialogText` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseHint_2` | `` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseProgress_IncludeCondenseStatus` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseProgress_IncludeFailureDetail` | `Widget.App.FailureDetail` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp |
| `Widget.App.Preserved.TextView.DialogLogExport_2` | `Widget.App.Screen.Intro` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp |
| `Widget.App.Preserved.TextView.FragmentActivationPrompt_PromptDesc` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.FragmentActivationPrompt_TextView6` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentChatsList_ActivityChatsTitle` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_ApiNote` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_8dp; android:background = @drawable/btn_tip1; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appSuccessTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_LabelTemperature` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_28dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_LabelTopP` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_28dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_TextDialogTitle` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView13` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView16` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView28` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:background = @drawable/btn_tip2; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView45` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView48` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentTile_TileSubtitle` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.SheetConversationPreview_PreviewStartTime` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_0dp |
| `Widget.App.Preserved.TextView.ViewActivationPromptItem_ActivationLabel` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewActivationPromptItem_ActivationPrompt` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewApiEndpointItem_EndpointHost` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp |
| `Widget.App.Preserved.TextView.ViewArchivistRunRow_RunBadge` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewArchivistRunRow_RunStatus` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_17` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_BubbleName` | `` | android:layout_marginBottom = @dimen/chat_name_body_gap; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_GeneratedImageError` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_220dp; android:gravity = center; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_StatusMarker` | `Widget.App.FailureDetail` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:paddingTop = @dimen/preserved_text_view_padding_top_2dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_2dp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_Username` | `Widget.App.Bookmark.SpeakerMarker` | android:layout_marginStart = @dimen/chat_name_portrait_edge_inset; android:layout_marginTop = @dimen/chat_name_portrait_top; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_VersionCount` | `Widget.App.ResponseVersion.Count` | android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.TextView.ViewAssistantUserMessage_Username` | `Widget.App.Bookmark.SpeakerMarker` | android:layout_marginTop = @dimen/chat_name_portrait_top; android:layout_marginEnd = @dimen/chat_name_portrait_edge_inset; android:textColor = ?attr/colorSurface; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryBadge` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/preserved_text_view_text_size_11sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryDesc` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryName` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewChatNameMin_ModelName` | `` | android:alpha = 0.5; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_ChatFirstMessage` | `` | android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_MemoryMarker` | `` | android:alpha = 0.7; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ViewChatName_ModelName` | `` | android:alpha = 0.7; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_Name` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ViewChatName_TextModel` | `` | android:alpha = 0.5; android:textColor = ?attr/appTextMarkerColor; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewChatSelectionBar_ChatSelectionCount` | `Widget.App.Chat.SelectionBar.Count` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewChatSelectionBar_ChatSelectionHint` | `Widget.App.Chat.SelectionBar.Hint` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewConversationPreviewMessage_PreviewText` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/preserved_text_view_padding_top_4dp |
| `Widget.App.Preserved.TextView.ViewDialogHintToggle_TextHintToggle` | `Widget.App.CheckOption.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_0dp |
| `Widget.App.Preserved.TextView.ViewEmbeddingModelRow_ModelRowProgressLabel` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ViewExperimentalPrimaryModel_ExperimentalModelRemove` | `Widget.App.QuickSettings.Segment.Bottom` | android:textColor = ?attr/colorPrimary; android:gravity = center; android:minHeight = @dimen/parallel_response_tab_touch_target |
| `Widget.App.Preserved.TextView.ViewFlatChatRow_FlatChatTitle` | `Widget.App.FlatChatRow.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewGeneratedImageGalleryTile_TextChatName` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewGeneratedImageGalleryTile_TextCreatedDate` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewImageConfirmationCard_ConfirmationPrompt` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ViewImageSettingBoolean_ImageSettingLabel` | `Widget.App.ImageGeneration.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewImageSettingStatus_ImageSettingValue` | `Widget.App.Row.Subtitle` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:gravity = end |
| `Widget.App.Preserved.TextView.ViewIncludeCollapsed_IncludeCollapsedText` | `Widget.App.Include.Name` | android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewIncludeSummaryItem_SummaryItemFormat` | `Widget.App.Include.Weight` | android:gravity = start |
| `Widget.App.Preserved.TextView.ViewIncludeSummaryItem_SummaryItemName` | `Widget.App.Include.Name` | android:gravity = start |
| `Widget.App.Preserved.TextView.ViewIncludeSummary_IncludeSummaryLabel` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemName` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemNotice` | `` | android:paddingStart = @dimen/preserved_text_view_padding_start_36dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_12dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemWeight` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopup_IncludesPopupTitle` | `` | android:paddingStart = @dimen/preserved_text_view_padding_start_8dp; android:paddingTop = @dimen/preserved_text_view_padding_top_4dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_8dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLogitBiasConfigItem_ConfigLabel` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLogitBiasConfigItem_TokensCount` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewLogitBiasItem_TextToken` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLoreSuggestion_SuggestionAssign` | `Widget.App.Dropdown.Value` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp |
| `Widget.App.Preserved.TextView.ViewLoreSuggestion_SuggestionTriggers` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLorebookBook_BookCount` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewLorebookBook_BookDescription` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewLorebookCheckRow_RowDescription` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewLorebookCheckRow_RowName` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLorebookItem_MemoryTriggers` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingContent` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingTags` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingTitle` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_ActionAccept` | `` | android:paddingVertical = @dimen/preserved_text_view_padding_vertical_6dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_18dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_ActionAddCard` | `` | android:paddingVertical = @dimen/preserved_text_view_padding_vertical_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowBadge` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/preserved_text_view_text_size_11sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowNote` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowSubtitle` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowTags` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowTitle` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemorySectionHeader_RowHeader` | `` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_20dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewModelProviderControls_TextModel` | `Widget.App.QuickTile.Value` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewModel_VoiceName` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; layout_goneMarginStart = @dimen/preserved_text_view_layout_gone_margin_start_16dp |
| `Widget.App.Preserved.TextView.ViewParameterSectionHeader_ParameterTitle` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewProfileImageTile_TextStatusLabel` | `` | android:layout_margin = @dimen/preserved_text_view_layout_margin_4dp; android:background = @drawable/bg_gallery_tile_label; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_6dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewPromptVariantEditor_PromptTabName` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:paddingStart = @dimen/preserved_text_view_padding_start_12dp; android:paddingTop = @dimen/preserved_text_view_padding_top_10dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewRegenerateUnavailablePopup_2` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewRegenerateUnavailablePopup_RegenerateUnavailableBody` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ViewShapeOption_OptionLabel` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewSummarizerErrorEntry_SummarizerErrorEntryText` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp |
| `Widget.App.Preserved.TextView.ViewSystemPromptItem_SystemPromptTitle` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.View.ActivityMemoryAssistant_41` | `` | android:layout_height = @dimen/preserved_view_layout_height_1dp; android:layout_marginTop = @dimen/preserved_view_layout_margin_top_8dp; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.View.ActivityProfileImages_14` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:layout_height = @dimen/preserved_view_layout_height_0dp |
| `Widget.App.Preserved.View.ViewMemoryPendingCard_6` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:layout_height = @dimen/preserved_view_layout_height_1dp |
| `Widget.App.Preserved.View.ViewParallelResponseControls_ParallelResponseIndicator` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:background = ?attr/colorPrimary |
| `Widget.App.Preserved.View.ViewProfileImageTile_BadgeBackground` | `` | android:background = @drawable/bg_gallery_selected_badge |
| `Widget.App.Preserved.WebView.ActivityDocumentation_Webview` | `` | android:layout_width = @dimen/preserved_web_view_layout_width_0dp; android:layout_height = @dimen/preserved_web_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_web_view_layout_margin_top_16dp |
| `Widget.App.Preserved.include.ActivityActivationPromptList_SearchControls` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivityEditPersona_ChatSignature` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/signature_host_inset; android:layout_marginEnd = @dimen/signature_host_inset |
| `Widget.App.Preserved.include.ActivityEditPersona_PromptVariantEditor` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/preserved_include_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_include_layout_margin_top_10dp; android:layout_marginEnd = @dimen/preserved_include_layout_margin_end_24dp |
| `Widget.App.Preserved.include.ActivityEditUserPersona_ChatSignature` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/signature_host_inset; android:layout_marginEnd = @dimen/signature_host_inset |
| `Widget.App.Preserved.include.ActivityPersonaList_SearchControls` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivityPromptMemoryList_SearchControls` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivitySearch_SearchControls` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivitySummarizerPrompts_PromptVariantEditor` | `` | android:layout_marginTop = @dimen/preserved_include_layout_margin_top_12dp |
| `Widget.App.Preserved.include.ActivitySystemPromptsList_SearchControls` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ViewAssistantBotMessage_5` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ViewAssistantUserMessage_29` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.ProgressBar` | `Widget.Material3.LinearProgressIndicator` | indicatorTrackGapSize = @dimen/progress_bar_track_gap; trackStopIndicatorSize = @dimen/progress_bar_stop_indicator |
| `Widget.App.ProgressCircular.Default` | `Widget.Material3.CircularProgressIndicator` |  |
| `Widget.App.ProgressDialog.Bar` | `Widget.App.ProgressBar` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_bar_gap; android:max = 100; android:indeterminate = false; indicatorColor = ?attr/colorAccent; trackThickness = @dimen/progress_dialog_bar_thickness; trackCornerRadius = @dimen/progress_dialog_bar_radius |
| `Widget.App.ProgressDialog.Content` | `Widget.App.Dialog.Content` | android:paddingTop = @dimen/progress_dialog_padding_top |
| `Widget.App.ProgressDialog.Dots` | `Widget.App.ProgressDialog.Status` | android:importantForAccessibility = no |
| `Widget.App.ProgressDialog.Explanation` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_explanation_gap; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/progress_dialog_explanation_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.HeaderRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.ProgressDialog.Model` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_model_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_model_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.Percent` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = @dimen/progress_dialog_percent_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_percent_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.Stage` | `Widget.App.ProgressDialog.Model` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:visibility = visible |
| `Widget.App.ProgressDialog.Status` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_status_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.StatusRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_status_gap; android:orientation = horizontal |
| `Widget.App.ProgressDialog.StepTime` | `Widget.App.ProgressDialog.Stage` | android:layout_width = wrap_content; android:layout_weight = 0; android:layout_marginStart = @dimen/progress_dialog_percent_gap; android:gravity = end |
| `Widget.App.ProgressDialog.Title` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/progress_dialog_title_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptEditor.Menu` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/prompt_editor_action_size; android:layout_height = @dimen/prompt_editor_action_size; android:layout_marginTop = @dimen/prompt_editor_action_top_gap; android:layout_marginEnd = @dimen/prompt_editor_action_end_inset; android:padding = @dimen/prompt_editor_action_no_inset; android:scaleType = centerInside |
| `Widget.App.PromptTab` | `` | android:layout_width = wrap_content; android:layout_height = 36dp; android:maxWidth = 160dp; android:gravity = center; android:paddingHorizontal = 14dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/prompt_tab_text_size; android:maxLines = 1; android:ellipsize = end; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptTab.Active` | `Widget.App.PromptTab` | android:textColor = ?attr/appTitleTextColor; android:textStyle = bold |
| `Widget.App.PromptTab.Add` | `` | android:layout_width = 36dp; android:layout_height = 36dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:textColor = ?attr/appTextColor; android:textSize = @dimen/prompt_tab_add_text_size; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptTab.Unused` | `Widget.App.PromptTab` |  |
| `Widget.App.QuickSettings.ActionValue` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:layout_marginEnd = 16dp; android:gravity = end&#124;center_vertical; android:maxLines = 1; android:ellipsize = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/quick_settings_action_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.QuickSettings.AddLorebook` | `Widget.Material3.Button.TextButton` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = @dimen/quick_settings_segment_gap; android:layout_marginBottom = @dimen/quick_settings_segment_gap; android:textColor = ?attr/colorPrimary; iconTint = ?attr/colorPrimary |
| `Widget.App.QuickSettings.Gear` | `Widget.App.QuickTile.EditButton` | android:src = @drawable/ic_settings |
| `Widget.App.QuickSettings.LorebookHeading` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal; android:paddingEnd = @dimen/quick_settings_segment_padding_horizontal; android:paddingTop = 8dp; android:paddingBottom = 4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/quick_settings_lorebook_heading_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.QuickSettings.LorebookRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = @dimen/quick_settings_lorebook_row_min_height; android:gravity = center_vertical; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal |
| `Widget.App.QuickSettings.SeedField` | `Widget.App.Field.NumberBlank` | android:layout_width = @dimen/quick_settings_seed_width; android:layout_marginStart = 8dp; android:layout_marginEnd = 16dp; android:inputType = numberSigned; android:maxLength = 11; android:singleLine = true |
| `Widget.App.QuickSettings.Segment` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/quick_settings_horizontal_margin; android:layout_marginEnd = @dimen/quick_settings_horizontal_margin; android:paddingTop = @dimen/quick_settings_segment_padding_vertical; android:paddingBottom = @dimen/quick_settings_segment_padding_vertical; android:background = @drawable/bg_quick_settings_segment_middle |
| `Widget.App.QuickSettings.Segment.Bottom` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_segment_gap; android:background = @drawable/bg_quick_settings_segment_bottom |
| `Widget.App.QuickSettings.Segment.Middle` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_segment_gap |
| `Widget.App.QuickSettings.Segment.Standalone` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_section_gap; android:background = @drawable/bg_quick_settings_segment_standalone |
| `Widget.App.QuickSettings.Segment.Top` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_section_gap; android:background = @drawable/bg_quick_settings_segment_top |
| `Widget.App.QuickSettings.Switch` | `Widget.App.Row.Switch` | android:layout_marginEnd = 10dp |
| `Widget.App.QuickSettings.TextLink` | `Widget.App.TextLink` | android:layout_width = match_parent; android:layout_marginStart = @dimen/quick_settings_horizontal_margin; android:layout_marginEnd = @dimen/quick_settings_horizontal_margin; android:layout_marginTop = @dimen/quick_settings_section_gap |
| `Widget.App.QuickSettings.ToggleRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal |
| `Widget.App.QuickSettings.ToggleRow.Title` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_width = match_parent |
| `Widget.App.QuickTile.EditButton` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:layout_marginEnd = 10dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = 8dp; android:scaleType = fitCenter; android:src = @drawable/ic_edit; android:tint = ?attr/colorPrimary |
| `Widget.App.QuickTile.Label` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_marginStart = 16dp |
| `Widget.App.QuickTile.Value` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = 8dp; android:layout_marginEnd = 4dp |
| `Widget.App.RemovableList.Box` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 8dp; android:background = @drawable/bg_field_box; android:padding = 4dp; scrollMaxHeight = @dimen/removable_list_max_height |
| `Widget.App.RemovableList.Label` | `Widget.App.Include.Name` | android:ellipsize = end |
| `Widget.App.RemovableList.Remove` | `Widget.App.VoiceBrowser.Remove` |  |
| `Widget.App.RemovableList.Row` | `Widget.App.Include.Row` | android:minHeight = @dimen/removable_list_row_height |
| `Widget.App.ResponseVersion.Chevron` | `` | android:layout_width = 28dp; android:layout_height = 28dp; android:background = @color/transparent; android:padding = 2dp; android:scaleType = centerInside; android:tint = ?attr/colorPrimary |
| `Widget.App.ResponseVersion.Count` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center; android:minWidth = 40dp; android:paddingStart = 2dp; android:paddingEnd = 2dp; android:paddingTop = 4dp; android:paddingBottom = 4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/response_version_count_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ResultNotice` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/result_notice_padding_vertical; android:paddingBottom = @dimen/result_notice_padding_vertical; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/result_notice_text_size; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ResultNotice.Holder` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/result_notice_holder_gap |
| `Widget.App.ResultNotice.Static` | `(implicit)` | android:background = @null; android:clickable = false; android:focusable = false |
| `Widget.App.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:gravity = center_vertical; android:minHeight = 56dp; android:orientation = horizontal; android:paddingVertical = 12dp |
| `Widget.App.Row.Chevron` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginStart = 12dp; android:src = @drawable/ic_chevron_right; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Row.Cog` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = ?attr/selectableItemBackgroundBorderless; android:src = @drawable/ic_settings; android:tint = ?attr/colorControlNormal |
| `Widget.App.Row.Icon` | `` | android:layout_width = 36dp; android:layout_height = 36dp; android:layout_marginEnd = 16dp; android:scaleType = centerCrop |
| `Widget.App.Row.Icon.Primary` | `Widget.App.Row.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Row.Number` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingTop = @dimen/row_number_padding_top |
| `Widget.App.Row.Number.Field` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/row_number_field_gap; android:singleLine = true |
| `Widget.App.Row.ProfileImage` | `Widget.App.Row.Icon` | android:layout_width = @dimen/row_profile_image_size; android:layout_height = @dimen/row_profile_image_size |
| `Widget.App.Row.Radio` | `Widget.Material3.CompoundButton.RadioButton` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = 48dp; android:paddingTop = 8dp; android:paddingBottom = 8dp; android:buttonTint = ?attr/colorPrimary; android:textColor = ?attr/appRowTitleColor; android:textSize = @dimen/row_radio_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Radio.Flaggable` | `(implicit)` | android:textColor = @color/row_radio_flag_text |
| `Widget.App.Row.Radio.Unavailable` | `(implicit)` | android:textColor = ?attr/colorError; android:button = @drawable/ic_close; buttonTint = ?attr/colorError |
| `Widget.App.Row.RadioGroup` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Row.Selector` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/btn_accent_tonal; android:backgroundTint = ?attr/colorSecondaryContainer; android:clickable = true; android:focusable = true; android:paddingTop = 14dp; android:paddingBottom = 14dp |
| `Widget.App.Row.Selector.Flush` | `Widget.App.Row.Selector` | android:background = @null |
| `Widget.App.Row.Selector.Label` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/row_selector_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Selector.Label.Flush` | `Widget.App.Row.Selector.Label` | android:layout_marginStart = 0dp; android:textColor = ?attr/appRowTitleColor; android:textStyle = normal |
| `Widget.App.Row.Selector.Value` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 16dp; android:layout_marginEnd = 16dp; android:ellipsize = marquee; android:focusable = true; android:focusableInTouchMode = true; android:freezesText = true; android:gravity = end; android:marqueeRepeatLimit = marquee_forever; android:scrollHorizontally = true; android:singleLine = true; android:textColor = ?attr/appTextColor |
| `Widget.App.Row.Selector.VoiceLanguage` | `Widget.App.Row.Selector` | android:backgroundTint = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Row.Subtitle` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appRowSubtitleColor; android:textSize = @dimen/row_subtitle_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Switch` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 12dp |
| `Widget.App.Row.TextColumn` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:orientation = vertical |
| `Widget.App.Row.Title` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appRowTitleColor; android:textSize = @dimen/row_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Title.Fill` | `Widget.App.Row.Title` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Row.TitleOnly` | `Widget.App.Row` |  |
| `Widget.App.Row.Toggle` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingTop = 20dp |
| `Widget.App.Row.TrailingStatus.Error` | `` | android:layout_width = wrap_content; android:layout_height = 48dp; android:gravity = center_vertical&#124;end; android:paddingHorizontal = 12dp; android:textColor = ?attr/colorError; android:textSize = @dimen/row_trailing_status_error_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.WithSubtitle` | `Widget.App.Row` |  |
| `Widget.App.SamplingSlider.Container` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/sampling_slider_section_gap; android:gravity = center_vertical; android:orientation = horizontal; android:paddingHorizontal = @dimen/quick_settings_segment_padding_horizontal; android:layoutDirection = ltr |
| `Widget.App.SamplingSlider.Control` | `Widget.Material3.Slider` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_height = wrap_content; android:layout_marginStart = @dimen/sampling_slider_horizontal_margin; android:layout_marginEnd = @dimen/sampling_slider_horizontal_margin; labelBehavior = gone; tickVisible = false; trackHeight = @dimen/sampling_slider_track_height; thumbRadius = @dimen/sampling_slider_thumb_radius; trackCornerRadius = @dimen/sampling_slider_track_height; trackColorActive = ?attr/colorPrimary; trackColorInactive = ?attr/colorSurfaceVariant; thumbColor = ?attr/colorPrimary; haloColor = ?attr/colorPrimary; trackStopIndicatorSize = 0dp |
| `Widget.App.SamplingSlider.Value` | `Widget.App.Field.Box` | android:layout_width = wrap_content; android:minWidth = 0dp; android:layout_height = wrap_content; android:layout_marginTop = 0dp; android:layout_marginStart = @dimen/sampling_slider_inline_gap; android:minHeight = @dimen/sampling_slider_value_min_height; android:paddingHorizontal = @dimen/sampling_slider_value_padding_horizontal; android:paddingVertical = @dimen/sampling_slider_value_padding_vertical; android:gravity = center; android:inputType = numberDecimal&#124;numberSigned; android:maxLines = 1; android:selectAllOnFocus = true; android:singleLine = true; android:textColor = ?attr/appTextColor; android:textSize = @dimen/sampling_slider_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SaveIcon.Error` | `` | android:tint = ?attr/colorError |
| `Widget.App.SaveIcon.Success` | `` | android:tint = @color/light_green |
| `Widget.App.Screen.Intro` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/screen_intro_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Screen.Intro.PageTop` | `(implicit)` | android:paddingTop = @dimen/screen_intro_page_top_gap |
| `Widget.App.Search.Status` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/search_status_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchPill` | `` | android:layout_width = match_parent; android:layout_height = @dimen/search_pill_height; android:layout_marginTop = @dimen/model_picker_section_gap; android:background = @drawable/bg_search_pill |
| `Widget.App.SearchPill.Divider` | `` | android:layout_width = @dimen/search_pill_divider_width; android:layout_height = 0dp; android:layout_marginTop = @dimen/search_pill_divider_inset; android:layout_marginBottom = @dimen/search_pill_divider_inset; android:background = ?attr/colorOutline |
| `Widget.App.SearchPill.Field` | `` | android:layout_width = 0dp; android:layout_height = match_parent; android:background = @android:color/transparent; android:paddingEnd = @dimen/search_pill_field_padding_end; android:singleLine = true; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/search_pill_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchPill.Icon` | `` | android:layout_width = @dimen/search_pill_icon_size; android:layout_height = @dimen/search_pill_icon_size; android:padding = @dimen/search_pill_icon_padding; android:scaleType = fitCenter; android:tint = ?attr/appSubtleTextColor; android:importantForAccessibility = no |
| `Widget.App.SearchPill.InPanel` | `Widget.App.SearchPill` | android:layout_marginTop = 0dp; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.SearchPill.Scope` | `` | android:layout_width = wrap_content; android:layout_height = match_parent; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down; android:drawableTint = @color/dropdown_text; android:drawablePadding = @dimen/search_pill_scope_chevron_gap; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = @dimen/search_pill_scope_padding_start; android:paddingEnd = @dimen/search_pill_scope_padding_end; android:textColor = @color/dropdown_text; android:textSize = @dimen/search_pill_scope_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchTest.ActionRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/search_test_action_gap; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.SearchTest.Card` | `Widget.App.MemoryBrowser.Card` | android:layout_marginHorizontal = @dimen/search_test_card_margin_horizontal; android:orientation = vertical; android:padding = @dimen/search_test_card_padding |
| `Widget.App.SearchTest.Detail` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/search_test_card_line_gap |
| `Widget.App.SearchTest.GroupTitle` | `Widget.App.Field.Label` | android:paddingTop = @dimen/search_test_group_gap |
| `Widget.App.SearchTest.MemoryText` | `Widget.App.Row.Title` |  |
| `Widget.App.SearchTest.Outcome` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/search_test_card_line_gap; android:textStyle = bold |
| `Widget.App.SearchTest.Preview` | `Widget.App.Field.Box` | android:textColor = ?attr/appTextColor; android:textIsSelectable = true; android:textSize = @dimen/search_test_preview_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Hint` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = 8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/section_hint_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Status` | `Widget.App.Section.Hint` |  |
| `Widget.App.Section.Title` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = 24dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/section_title_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Title.BeforeField` | `Widget.App.Section.Title` | android:paddingBottom = @dimen/section_title_field_gap |
| `Widget.App.SegmentedPill` | `` | android:layout_width = match_parent; android:layout_height = @dimen/segmented_pill_height; android:background = @drawable/bg_segmented_pill; android:padding = @dimen/segmented_pill_inset; android:orientation = horizontal; segmentThumbColor = ?attr/colorSecondaryContainer; segmentAnimationMs = @integer/segmented_pill_animation_ms |
| `Widget.App.SegmentedPill.Option` | `` | android:layout_width = 0dp; android:layout_height = match_parent; android:layout_weight = 1; android:gravity = center; android:maxLines = 1; android:ellipsize = end; android:paddingHorizontal = @dimen/segmented_pill_option_padding; android:textColor = @color/segmented_pill_text; android:textSize = @dimen/segmented_pill_text_size; android:background = @android:color/transparent; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Signature` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Signature.ChangeButton` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/signature_gap |
| `Widget.App.Signature.Preview` | `Widget.App.NameStyle.Preview` | android:layout_marginTop = @dimen/signature_gap |
| `Widget.App.Snackbar.Error.Text` | `Widget.Material3.Snackbar.TextView` | android:maxLines = 2147483647; android:ellipsize = none |
| `Widget.App.SourceLine` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/source_line_gap; android:textColor = ?attr/appTextColor; android:textSize = @dimen/source_line_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SourceLine.Link` | `(implicit)` | android:minHeight = @dimen/source_link_min_height; android:gravity = center_vertical&#124;start; android:textColor = ?attr/colorPrimary; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true |
| `Widget.App.SourceLines` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/source_lines_top_gap |
| `Widget.App.SourceLines.Group` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.SourceLines.Group.Following` | `(implicit)` | android:layout_marginTop = @dimen/source_group_gap |
| `Widget.App.StackedSelector` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/stacked_selector_padding_vertical; android:paddingBottom = @dimen/stacked_selector_padding_vertical |
| `Widget.App.StackedSelector.Action` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/stacked_selector_action_gap |
| `Widget.App.StackedSelector.Gear` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/stacked_selector_gear_gap; android:layout_marginEnd = 0dp; android:src = @drawable/ic_settings |
| `Widget.App.StackedSelector.Group` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.StackedSelector.Value` | `Widget.App.Dropdown.CanonicalValue.Fill` |  |
| `Widget.App.StackedSelector.Value.AfterHint` | `Widget.App.StackedSelector.Value.Full` | android:layout_marginTop = @dimen/stacked_selector_action_gap |
| `Widget.App.StackedSelector.Value.Full` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = match_parent; android:layout_marginTop = @dimen/stacked_selector_value_gap |
| `Widget.App.StackedSelector.ValueLine` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/stacked_selector_value_gap; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.SummarySection.Flag` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 8dp; android:src = @drawable/ic_bookmark_flag |
| `Widget.App.SummarySection.Header` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/bg_summary_section_header; android:clickable = true; android:focusable = true; android:paddingStart = 12dp; android:paddingEnd = 12dp; android:paddingTop = 6dp; android:paddingBottom = 6dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/summary_section_header_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.TagEntry.Frame` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_weight = 3; android:layout_marginTop = 0dp; android:padding = 0dp |
| `Widget.App.TagEntry.Input` | `Widget.App.Field.Box` | android:layout_marginTop = 0dp; android:background = @null; android:backgroundTint = @null; backgroundTint = @null; android:minHeight = @dimen/tag_entry_min_height; android:gravity = center_vertical; android:includeFontPadding = true |
| `Widget.App.TagEntry.Row` | `Widget.App.Page.ControlRow` | android:layout_marginTop = @dimen/tag_entry_row_gap; android:baselineAligned = false |
| `Widget.App.TextInput.Default` | `Widget.Material3.TextInputLayout.OutlinedBox` |  |
| `Widget.App.TextLink` | `Widget.Material3.Button.TextButton` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical&#124;start; android:minHeight = @dimen/quick_settings_text_link_min_height; android:paddingStart = 0dp; android:paddingEnd = 0dp; android:textAllCaps = false; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/text_link_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.CacheRate` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/usage_card_padding; android:layout_marginEnd = @dimen/usage_card_padding; android:layout_marginBottom = 10dp; android:background = @drawable/bg_usage_cache_rate; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = 11dp; android:paddingEnd = 11dp; android:paddingTop = 9dp; android:paddingBottom = 9dp |
| `Widget.App.Usage.CacheRateLabel` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_cache_rate_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.CacheRateValue` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_cache_rate_value_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ChatDetailDivider` | `Widget.App.Usage.TableDivider` | android:layout_marginStart = @dimen/usage_chat_detail_indent |
| `Widget.App.Usage.ChatDetailLabel` | `Widget.App.Usage.TableLabel` | android:paddingStart = @dimen/usage_chat_detail_indent |
| `Widget.App.Usage.ChatTotalLabel` | `Widget.App.Usage.TableLabel` | android:textStyle = bold |
| `Widget.App.Usage.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Usage.Header` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.Usage.HeaderBar` | `Widget.App.ActionBar` |  |
| `Widget.App.Usage.HeaderTitle` | `Widget.App.ActionBar.Title` |  |
| `Widget.App.Usage.ModelCard` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginBottom = 20dp; cardBackgroundColor = ?attr/colorSurface; cardCornerRadius = @dimen/usage_card_corner_radius; cardElevation = 0dp; strokeColor = ?attr/colorOutlineVariant; strokeWidth = @dimen/quick_settings_segment_stroke_width |
| `Widget.App.Usage.ModelFunctions` | `Widget.App.Usage.ModelMeta` | android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_functions_text_size; android:textStyle = bold; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelHeader` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:background = @drawable/bg_usage_model_header; android:paddingStart = 14dp; android:paddingTop = 14dp; android:paddingEnd = 14dp; android:paddingBottom = 12dp |
| `Widget.App.Usage.ModelHeaderRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.Usage.ModelMeta` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 3dp; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_meta_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelName` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_name_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelTotal` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_total_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceCaption` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 8dp; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_caption_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFact` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:gravity = center; android:orientation = vertical |
| `Widget.App.Usage.PriceFactLabel` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_fact_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFactValue` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_fact_value_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFacts` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal |
| `Widget.App.Usage.PricingFooter` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_usage_pricing_footer; android:orientation = vertical; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 11dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 13dp |
| `Widget.App.Usage.ProviderGap` | `` | android:layout_width = match_parent; android:layout_height = 6dp; android:background = ?android:attr/colorBackground |
| `Widget.App.Usage.ProviderHeader` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_usage_provider_header; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 13dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 11dp |
| `Widget.App.Usage.ProviderMeta` | `Widget.App.Row.Subtitle` | android:layout_marginTop = 3dp; android:textSize = @dimen/usage_provider_meta_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ProviderName` | `Widget.App.Row.Title` | android:textStyle = bold |
| `Widget.App.Usage.ProviderNameColumn` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:orientation = vertical |
| `Widget.App.Usage.ProviderTotal` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_provider_total_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ProviderTotalColumn` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = end; android:orientation = vertical |
| `Widget.App.Usage.ProviderTotalLabel` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 3dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_provider_total_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.Scroll` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:paddingBottom = 24dp; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.Usage.SectionPill` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = center_horizontal; android:layout_marginTop = 8dp; android:layout_marginBottom = 14dp; android:background = @drawable/bg_usage_section_pill; android:gravity = center; android:paddingStart = 28dp; android:paddingEnd = 28dp; android:paddingTop = 9dp; android:paddingBottom = 9dp; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/usage_section_pill_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.Sections` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = 16dp; android:paddingEnd = 16dp; android:paddingTop = 16dp |
| `Widget.App.Usage.Stack` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Usage.Table` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 12dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 8dp |
| `Widget.App.Usage.TableCost` | `Widget.App.Usage.TableQuantity` | android:layout_width = @dimen/usage_cost_column_width |
| `Widget.App.Usage.TableDivider` | `` | android:layout_width = match_parent; android:layout_height = @dimen/usage_table_divider_height; android:background = ?attr/colorOutlineVariant |
| `Widget.App.Usage.TableHeader` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:paddingBottom = 5dp |
| `Widget.App.Usage.TableHeaderCost` | `Widget.App.Usage.TableHeaderQuantity` | android:layout_width = @dimen/usage_cost_column_width |
| `Widget.App.Usage.TableHeaderLabel` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_table_header_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableHeaderQuantity` | `` | android:layout_width = @dimen/usage_quantity_column_width; android:layout_height = wrap_content; android:gravity = end; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_table_header_quantity_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableLabel` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_table_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableQuantity` | `` | android:layout_width = @dimen/usage_quantity_column_width; android:layout_height = wrap_content; android:gravity = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_table_quantity_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableRow` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:minHeight = 39dp; android:orientation = horizontal; android:paddingTop = 9dp; android:paddingBottom = 9dp |
| `Widget.App.Usage.TotalBlock` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Usage.TotalCost` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_cost_text_size; android:textStyle = bold; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TotalLabel` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TotalLabelRow` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = @dimen/usage_total_top_gap; android:gravity = center_vertical; android:orientation = horizontal; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.Usage.TotalMeta` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 6dp; android:layout_marginBottom = @dimen/usage_total_bottom_gap; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_meta_text_size; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ZoneDivider` | `` | android:layout_width = match_parent; android:layout_height = @dimen/quick_settings_segment_stroke_width; android:background = ?attr/colorOutlineVariant |
| `Widget.App.VersionTabs.Field` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = @android:color/transparent; android:padding = @dimen/version_tab_field_padding; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:minLines = 10 |
| `Widget.App.VersionTabs.Frame` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_prompt_editor |
| `Widget.App.VersionTabs.Menu` | `` | android:layout_width = @dimen/version_tab_menu_size; android:layout_height = @dimen/version_tab_menu_size; android:layout_marginTop = @dimen/version_tab_menu_inset; android:layout_marginEnd = @dimen/version_tab_menu_inset; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; android:tint = ?attr/appSubtleTextColor |
| `Widget.App.VersionTabs.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/version_tabs_top_gap; singleLine = false; chipSpacingHorizontal = @dimen/version_tab_spacing; chipSpacingVertical = @dimen/version_tab_spacing |
| `Widget.App.VoiceBrowser.Action` | `Widget.Material3.Button.TextButton` | android:layout_width = wrap_content; android:layout_height = 56dp; android:minWidth = 72dp; android:paddingHorizontal = 8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/voice_browser_action_text_size; iconTint = ?attr/colorPrimary; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceBrowser.Remove` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:padding = 8dp; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; android:src = @drawable/ic_close; android:tint = ?attr/colorPrimary |
| `Widget.App.VoiceBrowser.Row` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:minHeight = 72dp; android:paddingStart = 20dp; android:paddingEnd = 12dp; android:paddingVertical = 8dp |
| `Widget.App.VoiceBrowser.Segment` | `Widget.Material3.Button.OutlinedButton` | android:layout_width = 0dp; android:layout_height = 48dp; android:layout_weight = 1; android:backgroundTint = @color/voice_browser_segment_background; android:textColor = @color/voice_browser_segment_text; android:textSize = @dimen/voice_browser_segment_text_size; strokeColor = ?attr/appDropdownBorderColor; strokeWidth = 1dp; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceBrowser.SelectedIcon` | `` | android:layout_width = 28dp; android:layout_height = 28dp; android:layout_marginEnd = 32dp; android:tint = ?attr/colorPrimary |
| `Widget.App.VoiceIdentityDialog.Content` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = 24dp; android:paddingTop = 20dp; android:paddingEnd = 24dp; android:paddingBottom = 20dp |
| `Widget.App.VoiceIdentityDialog.IdentifierValue` | `Widget.App.Row.Title` | android:layout_width = match_parent; android:layout_marginTop = 20dp |
| `Widget.App.VoiceIdentityDialog.Name` | `Widget.App.Field.Box` | android:minHeight = 56dp; android:gravity = center_vertical&#124;start |
| `Widget.App.VoiceIdentityDialog.Preview` | `Widget.Material3.Button.TextButton` | android:layout_width = 56dp; android:layout_height = 56dp; android:layout_marginStart = 12dp; android:minWidth = 56dp; android:minHeight = 56dp; android:padding = 0dp; android:insetTop = 0dp; android:insetBottom = 0dp; iconPadding = 0dp; iconTint = ?attr/colorPrimary |
| `Widget.App.VoiceIdentityDialog.RadioButton` | `Widget.Material3.CompoundButton.RadioButton` | android:layout_width = 0dp; android:layout_height = 48dp; android:layout_weight = 1; android:buttonTint = ?attr/colorPrimary; android:textColor = ?attr/appTextColor; android:textSize = @dimen/voice_identity_dialog_radio_button_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceIdentityDialog.SectionLabel` | `Widget.App.Field.Label` | android:layout_marginTop = 20dp |

### Named Dimensions

| Name | Exact Value or Format |
|---|---|
| `bookmark_action_padding` | `12dp` |
| `bookmark_action_size` | `48dp` |
| `bookmark_counter_padding_horizontal` | `8dp` |
| `bookmark_counter_text_size` | `14sp` |
| `bookmark_details_content_padding_top` | `16dp` |
| `bookmark_details_text_size` | `16sp` |
| `bookmark_icon_size` | `24dp` |
| `bookmark_marker_gap` | `6dp` |
| `bookmark_panel_side_padding` | `8dp` |
| `bookmark_search_gap` | `8dp` |
| `button_corner_radius` | `4dp` |
| `card_section_gap` | `12dp` |
| `chart_cell_text_size` | `@dimen/typography_caption` |
| `chat_action_menu_blur_radius` | `16dp` |
| `chat_action_menu_label_text_size` | `@dimen/typography_body` |
| `chat_activity_popover_corner_radius` | `16dp` |
| `chat_activity_popover_elevation` | `4dp` |
| `chat_activity_popover_line_gap` | `4dp` |
| `chat_activity_popover_margin_end` | `@dimen/chat_message_ai_right_inset` |
| `chat_activity_popover_margin_start` | `@dimen/chat_message_speaker_inset` |
| `chat_activity_popover_margin_top` | `8dp` |
| `chat_activity_popover_padding_horizontal` | `16dp` |
| `chat_activity_popover_padding_vertical` | `12dp` |
| `chat_activity_popover_row_gap` | `12dp` |
| `chat_activity_popover_text_size` | `15sp` |
| `chat_bookmarks_entry_gap` | `22dp` |
| `chat_bookmarks_page_elevation` | `24dp` |
| `chat_bookmarks_row_gap` | `8dp` |
| `chat_bookmarks_side_padding` | `16dp` |
| `chat_composer_includes_highlight_inset` | `6dp` |
| `chat_composer_includes_highlight_stroke` | `1.5dp` |
| `chat_composer_input_padding_horizontal` | `8dp` |
| `chat_composer_input_padding_vertical` | `13dp` |
| `chat_header_action_gap` | `8dp` |
| `chat_header_action_size` | `48dp` |
| `chat_header_badge_size` | `16dp` |
| `chat_header_badge_text_size` | `10sp` |
| `chat_header_title_height` | `64dp` |
| `chat_header_title_text_size` | `16sp` |
| `chat_jump_bottom_gap` | `0dp` |
| `chat_jump_button_height` | `24dp` |
| `chat_jump_edge_gap` | `4dp` |
| `chat_jump_icon_size` | `13dp` |
| `chat_jump_rail_elevation` | `12dp` |
| `chat_jump_rail_width` | `@dimen/chat_message_speaker_inset` |
| `chat_list_bookmark_size` | `16dp` |
| `chat_message_action_gap` | `8dp` |
| `chat_message_action_size` | `32dp` |
| `chat_message_ai_right_inset` | `28dp` |
| `chat_message_content_padding` | `14dp` |
| `chat_message_leading_spacing` | `22dp` |
| `chat_message_metadata_text_size` | `12sp` |
| `chat_message_speaker_inset` | `25dp` |
| `chat_message_unit_spacing` | `22dp` |
| `chat_message_user_left_inset` | `49dp` |
| `chat_name_body_gap` | `9dp` |
| `chat_name_bubble_edge_offset` | `1dp` |
| `chat_name_portrait_edge_inset` | `127dp` |
| `chat_name_portrait_top` | `10dp` |
| `chat_outline_scan_progress_gap` | `4dp` |
| `chat_outline_status_spinner_gap` | `8dp` |
| `chat_outline_text_size` | `16sp` |
| `chat_portrait_edge_inset` | `17dp` |
| `chat_portrait_name_gap` | `14dp` |
| `chat_portrait_size` | `96dp` |
| `chat_portrait_text_clearance` | `0dp` |
| `chat_portrait_text_gap` | `9dp` |
| `chat_portrait_top_offset` | `-20dp` |
| `chat_portrait_vertical_offset` | `0dp` |
| `chat_reading_surface_corner_radius` | `16dp` |
| `chat_selection_action_gap` | `4dp` |
| `chat_selection_bar_margin_horizontal` | `12dp` |
| `chat_selection_bar_margin_top` | `8dp` |
| `chat_selection_bar_padding_end` | `8dp` |
| `chat_selection_bar_padding_start` | `16dp` |
| `chat_selection_bar_padding_vertical` | `12dp` |
| `chat_selection_count_text_size` | `20sp` |
| `chat_selection_hint_margin_top` | `2dp` |
| `chat_selection_outline_corner_radius` | `21dp` |
| `chat_selection_outline_dash_gap` | `6dp` |
| `chat_selection_outline_dash_length` | `10dp` |
| `chat_selection_outline_offset` | `5dp` |
| `chat_selection_outline_width` | `3dp` |
| `chat_summary_marker_text_size` | `@dimen/typography_body_small` |
| `chat_text_highlight_edge_zone` | `56dp` |
| `chat_text_highlight_handle_min_touch` | `48dp` |
| `chat_text_highlight_scroll_speed_max` | `1600dp` |
| `chat_thinking_body_text_size` | `@dimen/typography_body_small` |
| `chat_thinking_label_text_size` | `@dimen/typography_caption` |
| `check_option_text_size` | `@dimen/typography_body_medium` |
| `companion_editor_bottom_gap` | `24dp` |
| `companion_editor_field_inset` | `24dp` |
| `companion_editor_linked_field_top_gap` | `0dp` |
| `companion_lorebook_action_gap` | `0dp` |
| `companion_lorebook_card_gap` | `8dp` |
| `companion_lorebook_card_padding_end` | `4dp` |
| `companion_lorebook_card_padding_vertical` | `10dp` |
| `companion_lorebook_details_gap` | `2dp` |
| `companion_lorebook_text_action_gap` | `8dp` |
| `conversation_mode_selector_choice_min_width` | `104dp` |
| `conversation_mode_selector_choice_padding` | `22dp` |
| `conversation_mode_selector_height` | `56dp` |
| `conversation_mode_selector_inset` | `4dp` |
| `conversation_mode_selector_radius` | `28dp` |
| `dialog_action_gap` | `12dp` |
| `dialog_action_line_gap` | `8dp` |
| `dialog_action_min_text_size` | `@dimen/chat_message_metadata_text_size` |
| `dialog_action_text_shrink_step` | `0.5sp` |
| `dialog_actions_padding_bottom` | `16dp` |
| `dialog_actions_padding_horizontal` | `24dp` |
| `dialog_actions_padding_top` | `8dp` |
| `dialog_content_padding_horizontal` | `24dp` |
| `dialog_dropdown_line_gap` | `8dp` |
| `drawer_nested_indent` | `20dp` |
| `drawer_row_padding_start` | `20dp` |
| `dropdown_corner_radius` | `5dp` |
| `dropdown_label_text_size` | `@dimen/typography_body` |
| `dropdown_trailing_gear_gap` | `8dp` |
| `dropdown_value_text_size` | `@dimen/typography_body_small` |
| `error_report_body_padding_top` | `8dp` |
| `error_report_details_padding_top` | `16dp` |
| `error_report_heading_padding_top` | `4dp` |
| `failure_detail_text_size` | `@dimen/typography_metadata` |
| `field_counter_text_size` | `@dimen/typography_caption` |
| `field_error_notice_text_size` | `@dimen/typography_body_medium` |
| `field_error_page_inset` | `24dp` |
| `field_error_text_size` | `@dimen/typography_caption` |
| `field_expandable_padding` | `12dp` |
| `field_expandable_toggle_size` | `48dp` |
| `field_expanded_input_padding_horizontal` | `8dp` |
| `field_expanded_input_padding_vertical` | `13dp` |
| `field_expanded_input_text_size` | `16sp` |
| `field_expanded_panel_margin_horizontal` | `12dp` |
| `field_expanded_panel_margin_vertical` | `8dp` |
| `field_expanded_toggle_margin` | `8dp` |
| `field_hint_text_size` | `@dimen/typography_caption` |
| `field_label_after_row_gap` | `16dp` |
| `field_label_box_gap` | `6dp` |
| `field_label_page_top_gap` | `16dp` |
| `field_label_text_size` | `@dimen/typography_body` |
| `field_number_blank_text_size` | `@dimen/typography_body` |
| `flat_chat_row_metadata_text_size` | `@dimen/typography_caption` |
| `flat_chat_row_snippet_text_size` | `@dimen/typography_body_small` |
| `flat_chat_row_title_text_size` | `@dimen/typography_list_title` |
| `header_icon_size` | `24dp` |
| `header_search_panel_padding_bottom` | `12dp` |
| `header_search_panel_padding_horizontal` | `16dp` |
| `header_title_back_gap` | `8dp` |
| `header_title_centered_inset` | `64dp` |
| `header_title_compact_size` | `20sp` |
| `header_title_default_size` | `24sp` |
| `header_title_floating_top_gap` | `8dp` |
| `header_title_panel_start_inset` | `20dp` |
| `header_title_size_step` | `1sp` |
| `header_title_text_height` | `64sp` |
| `image_settings_bottom_padding` | `24dp` |
| `image_settings_content_padding` | `20dp` |
| `image_settings_field_gap` | `12dp` |
| `include_label_text_size` | `@dimen/typography_caption` |
| `include_name_text_size` | `@dimen/typography_body_small` |
| `include_notice_text_size` | `@dimen/typography_caption` |
| `include_weight_text_size` | `@dimen/typography_metadata` |
| `includes_popup_max_height` | `400dp` |
| `includes_popup_side_margin` | `16dp` |
| `info_button_gap` | `2dp` |
| `info_button_padding` | `8dp` |
| `info_button_size` | `40dp` |
| `list_tools_filtered_icon_gap` | `8dp` |
| `list_tools_filtered_icon_size` | `18dp` |
| `list_tools_pending_count_text_size` | `13sp` |
| `list_tools_row_margin_top` | `10dp` |
| `list_tools_row_padding_horizontal` | `12dp` |
| `memory_attachment_strip_bottom_gap` | `8dp` |
| `memory_attachment_strip_elevation` | `10dp` |
| `memory_attachment_strip_horizontal_margin` | `12dp` |
| `memory_browser_action_end_padding` | `18dp` |
| `memory_browser_action_text_size` | `15sp` |
| `memory_browser_action_vertical_padding` | `6dp` |
| `memory_browser_badge_horizontal_padding` | `8dp` |
| `memory_browser_badge_vertical_padding` | `2dp` |
| `memory_browser_card_corner_radius` | `16dp` |
| `memory_browser_card_horizontal_margin` | `16dp` |
| `memory_browser_card_min_height` | `64dp` |
| `memory_browser_card_vertical_margin` | `8dp` |
| `memory_browser_content_end` | `8dp` |
| `memory_browser_content_start` | `14dp` |
| `memory_browser_content_vertical_padding` | `12dp` |
| `memory_browser_hint_action_gap` | `12dp` |
| `memory_browser_hint_margin_end` | `24dp` |
| `memory_browser_hint_size` | `24dp` |
| `memory_browser_metadata_text_size` | `11sp` |
| `memory_browser_open_margin_end` | `12dp` |
| `memory_browser_open_padding` | `4dp` |
| `memory_browser_open_size` | `48dp` |
| `memory_browser_tags_gap` | `4dp` |
| `memory_browser_title_text_size` | `17sp` |
| `memory_browser_vibe_gap` | `4dp` |
| `memory_match_additional_min_height` | `40dp` |
| `memory_match_detail_gap` | `4dp` |
| `memory_match_detail_text_size` | `11sp` |
| `memory_match_heading_text_size` | `13sp` |
| `memory_match_related_gap` | `10dp` |
| `memory_match_related_vertical_padding` | `4dp` |
| `memory_pair_action_gap` | `8dp` |
| `memory_token_meter_gap` | `4dp` |
| `memory_token_meter_page_inset` | `20dp` |
| `memory_token_meter_track` | `4dp` |
| `message_details_line_gap` | `6dp` |
| `message_details_padding_horizontal` | `20dp` |
| `message_details_padding_vertical` | `16dp` |
| `message_details_text_size` | `15sp` |
| `model_cleanup_cleared_line_gap` | `8dp` |
| `model_cleanup_delete_gap` | `12dp` |
| `model_cleanup_none_gap` | `8dp` |
| `model_download_list_gap` | `8dp` |
| `model_parameters_model_name_padding_top` | `20dp` |
| `model_parameters_model_name_text_size` | `20sp` |
| `model_picker_action_size` | `36dp` |
| `model_picker_card_height` | `72dp` |
| `model_picker_card_padding` | `8dp` |
| `model_picker_card_radius` | `16dp` |
| `model_picker_gutter` | `16dp` |
| `model_picker_icon_size` | `20dp` |
| `model_picker_progress_size` | `72dp` |
| `model_picker_provider_chevron_gap` | `2dp` |
| `model_picker_provider_chevron_size` | `16dp` |
| `model_picker_search_padding_end` | `12dp` |
| `model_picker_section_gap` | `12dp` |
| `model_picker_tab_gap` | `4dp` |
| `model_rule_editor_control_gap` | `12dp` |
| `name_entry_field_text_size` | `@dimen/typography_body` |
| `name_style_body_text_size` | `16sp` |
| `name_style_content_inset` | `20dp` |
| `name_style_panel_padding` | `12dp` |
| `name_style_section_gap` | `20dp` |
| `name_style_small_gap` | `8dp` |
| `page_scroll_end_gap` | `24dp` |
| `page_scroll_end_gap_compact` | `12dp` |
| `parallel_response_tab_max_width` | `180dp` |
| `parallel_response_tab_padding` | `8dp` |
| `parallel_response_tab_touch_target` | `48dp` |
| `pick_list_row_text_size` | `@dimen/typography_body` |
| `pick_list_title_text_size` | `@dimen/typography_page_title` |
| `plain_parameter_gap` | `24dp` |
| `plain_parameter_inset` | `@dimen/quick_settings_segment_padding_horizontal` |
| `plain_parameter_link_gap` | `12dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_elevation_6dp` | `6dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp` | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp` | `1000dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp` | `56dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp` | `64dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp` | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp` | `-200dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp` | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp` | `-275dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_12dp` | `12dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_8dp` | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp` | `-275dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_8dp` | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp` | `-200dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_6dp` | `6dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp` | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp` | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp` | `300dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp` | `64dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_min_height_56dp` | `56dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_0dp` | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_16dp` | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_8dp` | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_20dp` | `20dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp` | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp` | `8dp` |
| `preserved_androidx_core_widget_nested_scroll_view_layout_margin_top_8dp` | `8dp` |
| `preserved_androidx_core_widget_nested_scroll_view_max_height_380dp` | `380dp` |
| `preserved_androidx_core_widget_nested_scroll_view_padding_end_8dp` | `8dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp` | `0dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_height_250dp` | `250dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_bottom_24dp` | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp` | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp` | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp` | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_minus_24dp` | `-24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp` | `0dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_4dp` | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_16dp` | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_20dp` | `20dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp` | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_4dp` | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_horizontal_8dp` | `8dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_40dp` | `40dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_4dp` | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp` | `8dp` |
| `preserved_check_box_layout_margin_bottom_24dp` | `24dp` |
| `preserved_check_box_layout_margin_end_24dp` | `24dp` |
| `preserved_check_box_layout_margin_start_24dp` | `24dp` |
| `preserved_check_box_layout_margin_top_16dp` | `16dp` |
| `preserved_check_box_layout_margin_top_8dp` | `8dp` |
| `preserved_check_box_layout_width_0dp` | `0dp` |
| `preserved_check_box_padding_vertical_16dp` | `16dp` |
| `preserved_com_google_android_material_button_material_button_icon_padding_12dp` | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp` | `20dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp` | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp` | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_12dp` | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_4dp` | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_6dp` | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_horizontal_16dp` | `16dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_horizontal_8dp` | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_12dp` | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_14dp` | `14dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_24dp` | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_4dp` | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_6dp` | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_8dp` | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_12dp` | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_16dp` | `16dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_18dp` | `18dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_20dp` | `20dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_24dp` | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_2dp` | `2dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_32dp` | `32dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_36dp` | `36dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_48dp` | `48dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_4dp` | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_6dp` | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_8dp` | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_width_0dp` | `0dp` |
| `preserved_com_google_android_material_button_material_button_max_width_160dp` | `160dp` |
| `preserved_com_google_android_material_button_material_button_min_height_32dp` | `32dp` |
| `preserved_com_google_android_material_button_material_button_min_width_0dp` | `0dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_20dp` | `20dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_24dp` | `24dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_48dp` | `48dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_10dp` | `10dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_12dp` | `12dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_16dp` | `16dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_8dp` | `8dp` |
| `preserved_com_google_android_material_button_material_button_text_size_13sp` | `13sp` |
| `preserved_com_google_android_material_button_material_button_text_size_16sp` | `16sp` |
| `preserved_com_google_android_material_card_material_card_view_card_corner_radius_16dp` | `16dp` |
| `preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp` | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_card_elevation_3dp` | `3dp` |
| `preserved_com_google_android_material_card_material_card_view_card_elevation_8dp` | `8dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp` | `1dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp` | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp` | `1dp` |
| `preserved_com_google_android_material_card_material_card_view_min_width_300dp` | `300dp` |
| `preserved_com_google_android_material_card_material_card_view_stroke_width_0dp` | `0dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_end_8dp` | `8dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_start_8dp` | `8dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_width_250dp` | `250dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_12dp` | `12dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_16dp` | `16dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp` | `24dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_start_8dp` | `8dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_min_height_0dp` | `0dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_min_width_0dp` | `0dp` |
| `preserved_com_google_android_material_chip_chip_group_chip_spacing_horizontal_20dp` | `20dp` |
| `preserved_com_google_android_material_chip_chip_group_chip_spacing_vertical_6dp` | `6dp` |
| `preserved_com_google_android_material_chip_chip_group_layout_margin_top_6dp` | `6dp` |
| `preserved_com_google_android_material_chip_chip_group_layout_margin_top_8dp` | `8dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp` | `6dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp` | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp` | `6dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_144dp` | `144dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_20dp` | `20dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp` | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_elevation_1dp` | `1dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_56dp` | `56dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp` | `72dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_height_40dp` | `40dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_64dp` | `64dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_bottom_16dp` | `16dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_end_16dp` | `16dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_top_8dp` | `8dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_width_40dp` | `40dp` |
| `preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_12dp` | `12dp` |
| `preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_4dp` | `4dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_40dp` | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp` | `72dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_18dp` | `18dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_24dp` | `24dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_40dp` | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_48dp` | `48dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_end_8dp` | `8dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp` | `16dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_32dp` | `32dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_18dp` | `18dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_24dp` | `24dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_40dp` | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_48dp` | `48dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_padding_36dp` | `36dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp` | `8dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp` | `8dp` |
| `preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_10dp` | `10dp` |
| `preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_4dp` | `4dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_end_20dp` | `20dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_start_20dp` | `20dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_top_4dp` | `4dp` |
| `preserved_com_google_android_material_slider_slider_layout_width_0dp` | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_12dp` | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_12dp` | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_4dp` | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp` | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp` | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_max_height_260dp` | `260dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_padding_12dp` | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_4dp` | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_4dp` | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_4dp` | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_4dp` | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp` | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp` | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp` | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp` | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_16dp` | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp` | `20dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp` | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp` | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_130dp` | `130dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_84dp` | `84dp` |
| `preserved_edit_text_layout_height_0dp` | `0dp` |
| `preserved_edit_text_layout_margin_end_36dp` | `36dp` |
| `preserved_edit_text_layout_margin_end_4dp` | `4dp` |
| `preserved_edit_text_layout_margin_start_12dp` | `12dp` |
| `preserved_edit_text_layout_margin_top_16dp` | `16dp` |
| `preserved_edit_text_layout_margin_top_8dp` | `8dp` |
| `preserved_edit_text_layout_width_0dp` | `0dp` |
| `preserved_edit_text_padding_24dp` | `24dp` |
| `preserved_edit_text_padding_end_16dp` | `16dp` |
| `preserved_edit_text_padding_end_8dp` | `8dp` |
| `preserved_edit_text_padding_horizontal_16dp` | `16dp` |
| `preserved_edit_text_padding_start_16dp` | `16dp` |
| `preserved_frame_layout_layout_height_0dp` | `0dp` |
| `preserved_frame_layout_layout_height_200dp` | `200dp` |
| `preserved_frame_layout_layout_height_22dp` | `22dp` |
| `preserved_frame_layout_layout_height_26dp` | `26dp` |
| `preserved_frame_layout_layout_height_32dp` | `32dp` |
| `preserved_frame_layout_layout_height_48dp` | `48dp` |
| `preserved_frame_layout_layout_height_64dp` | `64dp` |
| `preserved_frame_layout_layout_margin_4dp` | `4dp` |
| `preserved_frame_layout_layout_margin_6dp` | `6dp` |
| `preserved_frame_layout_layout_margin_end_12dp` | `12dp` |
| `preserved_frame_layout_layout_margin_end_4dp` | `4dp` |
| `preserved_frame_layout_layout_width_200dp` | `200dp` |
| `preserved_frame_layout_layout_width_22dp` | `22dp` |
| `preserved_frame_layout_layout_width_26dp` | `26dp` |
| `preserved_frame_layout_layout_width_32dp` | `32dp` |
| `preserved_frame_layout_layout_width_48dp` | `48dp` |
| `preserved_frame_layout_layout_width_64dp` | `64dp` |
| `preserved_horizontal_scroll_view_layout_margin_bottom_16dp` | `16dp` |
| `preserved_horizontal_scroll_view_layout_margin_top_12dp` | `12dp` |
| `preserved_horizontal_scroll_view_layout_margin_top_6dp` | `6dp` |
| `preserved_horizontal_scroll_view_layout_width_0dp` | `0dp` |
| `preserved_horizontal_scroll_view_padding_end_24dp` | `24dp` |
| `preserved_horizontal_scroll_view_padding_horizontal_16dp` | `16dp` |
| `preserved_horizontal_scroll_view_padding_start_24dp` | `24dp` |
| `preserved_image_button_layout_height_32dp` | `32dp` |
| `preserved_image_button_layout_height_36dp` | `36dp` |
| `preserved_image_button_layout_height_40dp` | `40dp` |
| `preserved_image_button_layout_height_42dp` | `42dp` |
| `preserved_image_button_layout_height_44dp` | `44dp` |
| `preserved_image_button_layout_height_48dp` | `48dp` |
| `preserved_image_button_layout_height_56dp` | `56dp` |
| `preserved_image_button_layout_margin_bottom_10dp` | `10dp` |
| `preserved_image_button_layout_margin_bottom_4dp` | `4dp` |
| `preserved_image_button_layout_margin_bottom_8dp` | `8dp` |
| `preserved_image_button_layout_margin_end_0dp` | `0dp` |
| `preserved_image_button_layout_margin_end_12dp` | `12dp` |
| `preserved_image_button_layout_margin_end_16dp` | `16dp` |
| `preserved_image_button_layout_margin_end_24dp` | `24dp` |
| `preserved_image_button_layout_margin_end_4dp` | `4dp` |
| `preserved_image_button_layout_margin_end_8dp` | `8dp` |
| `preserved_image_button_layout_margin_left_8dp` | `8dp` |
| `preserved_image_button_layout_margin_start_16dp` | `16dp` |
| `preserved_image_button_layout_margin_start_24dp` | `24dp` |
| `preserved_image_button_layout_margin_start_2dp` | `2dp` |
| `preserved_image_button_layout_margin_start_4dp` | `4dp` |
| `preserved_image_button_layout_margin_start_8dp` | `8dp` |
| `preserved_image_button_layout_margin_top_10dp` | `10dp` |
| `preserved_image_button_layout_margin_top_16dp` | `16dp` |
| `preserved_image_button_layout_margin_top_2dp` | `2dp` |
| `preserved_image_button_layout_margin_top_4dp` | `4dp` |
| `preserved_image_button_layout_margin_top_8dp` | `8dp` |
| `preserved_image_button_layout_width_32dp` | `32dp` |
| `preserved_image_button_layout_width_36dp` | `36dp` |
| `preserved_image_button_layout_width_40dp` | `40dp` |
| `preserved_image_button_layout_width_42dp` | `42dp` |
| `preserved_image_button_layout_width_44dp` | `44dp` |
| `preserved_image_button_layout_width_48dp` | `48dp` |
| `preserved_image_button_layout_width_56dp` | `56dp` |
| `preserved_image_button_padding_12dp` | `12dp` |
| `preserved_image_button_padding_8dp` | `8dp` |
| `preserved_image_view_layout_height_0dp` | `0dp` |
| `preserved_image_view_layout_height_14dp` | `14dp` |
| `preserved_image_view_layout_height_150dp` | `150dp` |
| `preserved_image_view_layout_height_16dp` | `16dp` |
| `preserved_image_view_layout_height_18dp` | `18dp` |
| `preserved_image_view_layout_height_20dp` | `20dp` |
| `preserved_image_view_layout_height_240dp` | `240dp` |
| `preserved_image_view_layout_height_24dp` | `24dp` |
| `preserved_image_view_layout_height_32dp` | `32dp` |
| `preserved_image_view_layout_height_36dp` | `36dp` |
| `preserved_image_view_layout_height_48dp` | `48dp` |
| `preserved_image_view_layout_height_54dp` | `54dp` |
| `preserved_image_view_layout_height_60dp` | `60dp` |
| `preserved_image_view_layout_height_64dp` | `64dp` |
| `preserved_image_view_layout_height_96dp` | `96dp` |
| `preserved_image_view_layout_margin_bottom_12dp` | `12dp` |
| `preserved_image_view_layout_margin_end_12dp` | `12dp` |
| `preserved_image_view_layout_margin_end_6dp` | `6dp` |
| `preserved_image_view_layout_margin_end_8dp` | `8dp` |
| `preserved_image_view_layout_margin_left_8dp` | `8dp` |
| `preserved_image_view_layout_margin_start_12dp` | `12dp` |
| `preserved_image_view_layout_margin_start_14dp` | `14dp` |
| `preserved_image_view_layout_margin_start_16dp` | `16dp` |
| `preserved_image_view_layout_margin_start_4dp` | `4dp` |
| `preserved_image_view_layout_margin_start_8dp` | `8dp` |
| `preserved_image_view_layout_margin_top_12dp` | `12dp` |
| `preserved_image_view_layout_margin_top_24dp` | `24dp` |
| `preserved_image_view_layout_margin_top_2dp` | `2dp` |
| `preserved_image_view_layout_margin_top_36dp` | `36dp` |
| `preserved_image_view_layout_margin_top_48dp` | `48dp` |
| `preserved_image_view_layout_margin_top_8dp` | `8dp` |
| `preserved_image_view_layout_width_0dp` | `0dp` |
| `preserved_image_view_layout_width_14dp` | `14dp` |
| `preserved_image_view_layout_width_150dp` | `150dp` |
| `preserved_image_view_layout_width_16dp` | `16dp` |
| `preserved_image_view_layout_width_18dp` | `18dp` |
| `preserved_image_view_layout_width_20dp` | `20dp` |
| `preserved_image_view_layout_width_240dp` | `240dp` |
| `preserved_image_view_layout_width_24dp` | `24dp` |
| `preserved_image_view_layout_width_32dp` | `32dp` |
| `preserved_image_view_layout_width_36dp` | `36dp` |
| `preserved_image_view_layout_width_48dp` | `48dp` |
| `preserved_image_view_layout_width_52dp` | `52dp` |
| `preserved_image_view_layout_width_60dp` | `60dp` |
| `preserved_image_view_layout_width_64dp` | `64dp` |
| `preserved_image_view_layout_width_96dp` | `96dp` |
| `preserved_image_view_padding_12dp` | `12dp` |
| `preserved_image_view_padding_4dp` | `4dp` |
| `preserved_image_view_padding_64dp` | `64dp` |
| `preserved_image_view_padding_6dp` | `6dp` |
| `preserved_include_layout_margin_end_24dp` | `24dp` |
| `preserved_include_layout_margin_start_24dp` | `24dp` |
| `preserved_include_layout_margin_top_10dp` | `10dp` |
| `preserved_include_layout_margin_top_12dp` | `12dp` |
| `preserved_include_layout_width_0dp` | `0dp` |
| `preserved_linear_layout_elevation_10dp` | `10dp` |
| `preserved_linear_layout_layout_height_0dp` | `0dp` |
| `preserved_linear_layout_layout_height_160dp` | `160dp` |
| `preserved_linear_layout_layout_height_64dp` | `64dp` |
| `preserved_linear_layout_layout_margin_4dp` | `4dp` |
| `preserved_linear_layout_layout_margin_bottom_10dp` | `10dp` |
| `preserved_linear_layout_layout_margin_bottom_12dp` | `12dp` |
| `preserved_linear_layout_layout_margin_bottom_6dp` | `6dp` |
| `preserved_linear_layout_layout_margin_bottom_8dp` | `8dp` |
| `preserved_linear_layout_layout_margin_end_12dp` | `12dp` |
| `preserved_linear_layout_layout_margin_end_14dp` | `14dp` |
| `preserved_linear_layout_layout_margin_end_16dp` | `16dp` |
| `preserved_linear_layout_layout_margin_end_24dp` | `24dp` |
| `preserved_linear_layout_layout_margin_end_8dp` | `8dp` |
| `preserved_linear_layout_layout_margin_horizontal_16dp` | `16dp` |
| `preserved_linear_layout_layout_margin_horizontal_24dp` | `24dp` |
| `preserved_linear_layout_layout_margin_start_12dp` | `12dp` |
| `preserved_linear_layout_layout_margin_start_16dp` | `16dp` |
| `preserved_linear_layout_layout_margin_start_24dp` | `24dp` |
| `preserved_linear_layout_layout_margin_start_4dp` | `4dp` |
| `preserved_linear_layout_layout_margin_top_10dp` | `10dp` |
| `preserved_linear_layout_layout_margin_top_120dp` | `120dp` |
| `preserved_linear_layout_layout_margin_top_12dp` | `12dp` |
| `preserved_linear_layout_layout_margin_top_14dp` | `14dp` |
| `preserved_linear_layout_layout_margin_top_16dp` | `16dp` |
| `preserved_linear_layout_layout_margin_top_18dp` | `18dp` |
| `preserved_linear_layout_layout_margin_top_20dp` | `20dp` |
| `preserved_linear_layout_layout_margin_top_24dp` | `24dp` |
| `preserved_linear_layout_layout_margin_top_28dp` | `28dp` |
| `preserved_linear_layout_layout_margin_top_32dp` | `32dp` |
| `preserved_linear_layout_layout_margin_top_4dp` | `4dp` |
| `preserved_linear_layout_layout_margin_top_8dp` | `8dp` |
| `preserved_linear_layout_layout_margin_vertical_6dp` | `6dp` |
| `preserved_linear_layout_layout_margin_vertical_8dp` | `8dp` |
| `preserved_linear_layout_layout_width_0dp` | `0dp` |
| `preserved_linear_layout_layout_width_160dp` | `160dp` |
| `preserved_linear_layout_layout_width_300dp` | `300dp` |
| `preserved_linear_layout_min_height_32dp` | `32dp` |
| `preserved_linear_layout_min_height_44dp` | `44dp` |
| `preserved_linear_layout_min_height_56dp` | `56dp` |
| `preserved_linear_layout_padding_12dp` | `12dp` |
| `preserved_linear_layout_padding_16dp` | `16dp` |
| `preserved_linear_layout_padding_18dp` | `18dp` |
| `preserved_linear_layout_padding_20dp` | `20dp` |
| `preserved_linear_layout_padding_32dp` | `32dp` |
| `preserved_linear_layout_padding_4dp` | `4dp` |
| `preserved_linear_layout_padding_8dp` | `8dp` |
| `preserved_linear_layout_padding_bottom_0dp` | `0dp` |
| `preserved_linear_layout_padding_bottom_10dp` | `10dp` |
| `preserved_linear_layout_padding_bottom_12dp` | `12dp` |
| `preserved_linear_layout_padding_bottom_16dp` | `16dp` |
| `preserved_linear_layout_padding_bottom_24dp` | `24dp` |
| `preserved_linear_layout_padding_bottom_4dp` | `4dp` |
| `preserved_linear_layout_padding_bottom_8dp` | `8dp` |
| `preserved_linear_layout_padding_end_0dp` | `0dp` |
| `preserved_linear_layout_padding_end_16dp` | `16dp` |
| `preserved_linear_layout_padding_end_20dp` | `20dp` |
| `preserved_linear_layout_padding_end_24dp` | `24dp` |
| `preserved_linear_layout_padding_end_32dp` | `32dp` |
| `preserved_linear_layout_padding_end_8dp` | `8dp` |
| `preserved_linear_layout_padding_horizontal_12dp` | `12dp` |
| `preserved_linear_layout_padding_horizontal_14dp` | `14dp` |
| `preserved_linear_layout_padding_horizontal_16dp` | `16dp` |
| `preserved_linear_layout_padding_horizontal_20dp` | `20dp` |
| `preserved_linear_layout_padding_horizontal_24dp` | `24dp` |
| `preserved_linear_layout_padding_horizontal_32dp` | `32dp` |
| `preserved_linear_layout_padding_horizontal_4dp` | `4dp` |
| `preserved_linear_layout_padding_horizontal_8dp` | `8dp` |
| `preserved_linear_layout_padding_start_12dp` | `12dp` |
| `preserved_linear_layout_padding_start_20dp` | `20dp` |
| `preserved_linear_layout_padding_start_24dp` | `24dp` |
| `preserved_linear_layout_padding_start_4dp` | `4dp` |
| `preserved_linear_layout_padding_start_8dp` | `8dp` |
| `preserved_linear_layout_padding_top_10dp` | `10dp` |
| `preserved_linear_layout_padding_top_12dp` | `12dp` |
| `preserved_linear_layout_padding_top_16dp` | `16dp` |
| `preserved_linear_layout_padding_top_20dp` | `20dp` |
| `preserved_linear_layout_padding_top_48dp` | `48dp` |
| `preserved_linear_layout_padding_top_8dp` | `8dp` |
| `preserved_linear_layout_padding_vertical_10dp` | `10dp` |
| `preserved_linear_layout_padding_vertical_12dp` | `12dp` |
| `preserved_linear_layout_padding_vertical_16dp` | `16dp` |
| `preserved_linear_layout_padding_vertical_6dp` | `6dp` |
| `preserved_linear_layout_padding_vertical_8dp` | `8dp` |
| `preserved_list_view_elevation_1dp` | `1dp` |
| `preserved_list_view_layout_height_0dp` | `0dp` |
| `preserved_list_view_layout_margin_top_12dp` | `12dp` |
| `preserved_list_view_layout_margin_top_6dp` | `6dp` |
| `preserved_list_view_layout_margin_top_8dp` | `8dp` |
| `preserved_list_view_layout_width_0dp` | `0dp` |
| `preserved_list_view_padding_bottom_24dp` | `24dp` |
| `preserved_list_view_padding_vertical_8dp` | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_margin_bottom_6dp` | `6dp` |
| `preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_width_0dp` | `0dp` |
| `preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_min_width_50dp` | `50dp` |
| `preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp` | `16sp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_bottom_8dp` | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_end_8dp` | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_top_8dp` | `8dp` |
| `preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_height_64dp` | `64dp` |
| `preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_margin_top_4dp` | `4dp` |
| `preserved_org_teslasoft_assistant_ui_views_square_frame_layout_layout_margin_4dp` | `4dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_16dp` | `16dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_8dp` | `8dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp` | `16dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_24dp` | `24dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp` | `0dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_padding_top_24dp` | `24dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_sampling_parameter_control_layout_width_0dp` | `0dp` |
| `preserved_progress_bar_layout_height_22dp` | `22dp` |
| `preserved_progress_bar_layout_width_22dp` | `22dp` |
| `preserved_radio_button_padding_vertical_16dp` | `16dp` |
| `preserved_radio_group_layout_margin_end_24dp` | `24dp` |
| `preserved_radio_group_layout_margin_start_24dp` | `24dp` |
| `preserved_radio_group_layout_margin_top_16dp` | `16dp` |
| `preserved_radio_group_layout_width_0dp` | `0dp` |
| `preserved_radio_group_padding_bottom_84dp` | `84dp` |
| `preserved_radio_group_padding_end_24dp` | `24dp` |
| `preserved_radio_group_padding_horizontal_20dp` | `20dp` |
| `preserved_radio_group_padding_start_24dp` | `24dp` |
| `preserved_runtime_activation_prompts_list_activity_appearance_1` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_2` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_3` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_4` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_5` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_6` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_7` | `0px` |
| `preserved_runtime_activation_prompts_list_activity_spacing_1` | `8dp` |
| `preserved_runtime_active_memories_activity_appearance_1` | `0px` |
| `preserved_runtime_active_memories_activity_appearance_2` | `0px` |
| `preserved_runtime_active_memories_activity_appearance_3` | `0px` |
| `preserved_runtime_active_memories_activity_appearance_4` | `0px` |
| `preserved_runtime_active_memories_activity_appearance_5` | `0px` |
| `preserved_runtime_active_memories_activity_appearance_6` | `0px` |
| `preserved_runtime_active_memories_activity_spacing_1` | `16dp` |
| `preserved_runtime_active_memories_activity_spacing_2` | `24dp` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_1` | `0px` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_2` | `0px` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_3` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_1` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_2` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_3` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_4` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_5` | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_6` | `0px` |
| `preserved_runtime_ai_system_settings_activity_spacing_1` | `24dp` |
| `preserved_runtime_api_endpoint_editor_activity_appearance_1` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_1` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_2` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_3` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_4` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_5` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_6` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_7` | `0px` |
| `preserved_runtime_api_endpoints_list_activity_spacing_1` | `8dp` |
| `preserved_runtime_app_dropdown_appearance_1` | `0px` |
| `preserved_runtime_appearance_activity_appearance_1` | `0px` |
| `preserved_runtime_appearance_activity_appearance_2` | `0px` |
| `preserved_runtime_appearance_activity_appearance_3` | `0px` |
| `preserved_runtime_appearance_activity_appearance_4` | `0px` |
| `preserved_runtime_appearance_activity_appearance_5` | `0px` |
| `preserved_runtime_appearance_activity_appearance_6` | `0px` |
| `preserved_runtime_appearance_activity_dimension_1` | `24dp` |
| `preserved_runtime_audio_debugging_activity_appearance_1` | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_2` | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_3` | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_4` | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_5` | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_6` | `0px` |
| `preserved_runtime_audio_debugging_activity_spacing_1` | `24dp` |
| `preserved_runtime_campaign_detail_activity_appearance_1` | `0px` |
| `preserved_runtime_campaign_detail_activity_dimension_1` | `20dp` |
| `preserved_runtime_card_entry_editor_activity_appearance_1` | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_2` | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_3` | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_4` | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_5` | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_6` | `0px` |
| `preserved_runtime_card_entry_editor_activity_dimension_1` | `24dp` |
| `preserved_runtime_character_card_activity_appearance_1` | `0px` |
| `preserved_runtime_character_card_activity_appearance_2` | `0px` |
| `preserved_runtime_character_card_activity_appearance_3` | `0px` |
| `preserved_runtime_character_card_activity_appearance_4` | `0px` |
| `preserved_runtime_character_card_activity_appearance_5` | `0px` |
| `preserved_runtime_character_card_activity_appearance_6` | `0px` |
| `preserved_runtime_character_card_activity_dimension_1` | `24dp` |
| `preserved_runtime_characters_activity_appearance_1` | `0px` |
| `preserved_runtime_characters_activity_appearance_2` | `0px` |
| `preserved_runtime_characters_activity_appearance_3` | `0px` |
| `preserved_runtime_chat_drawer_controller_appearance_1` | `0px` |
| `preserved_runtime_chat_drawer_controller_appearance_2` | `0px` |
| `preserved_runtime_chat_export_dialog_dimension_1` | `64dp` |
| `preserved_runtime_chat_settings_activity_appearance_1` | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_2` | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_3` | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_4` | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_5` | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_6` | `0px` |
| `preserved_runtime_chat_settings_activity_dimension_1` | `24dp` |
| `preserved_runtime_chats_list_fragment_spacing_1` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_10` | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_11` | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_12` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_13` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_2` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_3` | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_4` | `128dp` |
| `preserved_runtime_chats_list_fragment_spacing_5` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_6` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_7` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_8` | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_9` | `-16dp` |
| `preserved_runtime_choose_provider_activity_appearance_1` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_3` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_4` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_5` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_6` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_7` | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_8` | `0px` |
| `preserved_runtime_choose_provider_activity_spacing_1` | `6dp` |
| `preserved_runtime_choose_provider_activity_spacing_10` | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_11` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_12` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_13` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_14` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_15` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_16` | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_17` | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_18` | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_19` | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_2` | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_20` | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_21` | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_22` | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_3` | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_4` | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_5` | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_6` | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_7` | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_8` | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_9` | `32dp` |
| `preserved_runtime_companion_detail_activity_appearance_1` | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_2` | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_3` | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_4` | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_5` | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_6` | `0px` |
| `preserved_runtime_companion_detail_activity_spacing_1` | `24dp` |
| `preserved_runtime_conversation_mode_selector_appearance_1` | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_2` | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_3` | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_4` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_1` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_2` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_3` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_4` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_5` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_6` | `0px` |
| `preserved_runtime_damaged_chat_log_activity_dimension_1` | `24dp` |
| `preserved_runtime_debug_material_appearance_1` | `0px` |
| `preserved_runtime_debug_material_appearance_2` | `0px` |
| `preserved_runtime_default_images_activity_appearance_1` | `0px` |
| `preserved_runtime_default_images_activity_appearance_2` | `0px` |
| `preserved_runtime_default_images_activity_appearance_3` | `0px` |
| `preserved_runtime_default_images_activity_appearance_4` | `0px` |
| `preserved_runtime_default_images_activity_appearance_5` | `0px` |
| `preserved_runtime_default_images_activity_appearance_6` | `0px` |
| `preserved_runtime_default_images_activity_spacing_1` | `24dp` |
| `preserved_runtime_edit_persona_activity_appearance_1` | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_2` | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_3` | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_4` | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_5` | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_6` | `0px` |
| `preserved_runtime_edit_persona_activity_spacing_1` | `2dp` |
| `preserved_runtime_edit_persona_activity_spacing_2` | `2dp` |
| `preserved_runtime_edit_persona_activity_spacing_3` | `12dp` |
| `preserved_runtime_framing_view_spacing_1` | `1dp` |
| `preserved_runtime_framing_view_spacing_2` | `3dp` |
| `preserved_runtime_image_gallery_activity_appearance_1` | `0px` |
| `preserved_runtime_image_gallery_activity_appearance_2` | `0px` |
| `preserved_runtime_image_gallery_activity_appearance_3` | `0px` |
| `preserved_runtime_image_gallery_activity_spacing_1` | `12dp` |
| `preserved_runtime_includes_popup_controller_dimension_2` | `8dp` |
| `preserved_runtime_includes_popup_controller_popup_spacing_1` | `48dp` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_1` | `0px` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_2` | `0px` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_3` | `0px` |
| `preserved_runtime_logs_activity_appearance_1` | `0px` |
| `preserved_runtime_logs_activity_appearance_2` | `0px` |
| `preserved_runtime_logs_activity_appearance_3` | `0px` |
| `preserved_runtime_logs_activity_dimension_1` | `24dp` |
| `preserved_runtime_lore_book_debug_activity_appearance_1` | `0px` |
| `preserved_runtime_lore_book_debug_activity_appearance_2` | `0px` |
| `preserved_runtime_lore_book_debug_activity_appearance_3` | `0px` |
| `preserved_runtime_lore_book_debug_activity_spacing_1` | `24dp` |
| `preserved_runtime_lore_book_entries_activity_appearance_1` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_2` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_3` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_4` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_5` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_6` | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_7` | `0px` |
| `preserved_runtime_lore_book_entries_activity_spacing_1` | `8dp` |
| `preserved_runtime_lore_books_list_activity_appearance_1` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_2` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_3` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_4` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_5` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_6` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_7` | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_8` | `0px` |
| `preserved_runtime_lore_books_list_activity_dimension_2` | `16dp` |
| `preserved_runtime_lore_books_list_activity_spacing_1` | `8dp` |
| `preserved_runtime_memory_assistant_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_assistant_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_assistant_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_4` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_5` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_6` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_7` | `0px` |
| `preserved_runtime_memory_backup_restore_activity_dimension_2` | `20dp` |
| `preserved_runtime_memory_backup_restore_activity_padding_10` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_11` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_12` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_13` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_14` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_15` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_16` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_17` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_18` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_3` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_4` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_5` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_6` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_7` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_8` | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_9` | `48px` |
| `preserved_runtime_memory_backup_restore_activity_spacing_1` | `24dp` |
| `preserved_runtime_memory_controls_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_4` | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_5` | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_6` | `0px` |
| `preserved_runtime_memory_controls_activity_spacing_1` | `24dp` |
| `preserved_runtime_memory_editor_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_editor_activity_dimension_1` | `10dp` |
| `preserved_runtime_memory_editor_activity_dimension_2` | `20dp` |
| `preserved_runtime_memory_filter_panel_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_filter_panel_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_filter_panel_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_filter_panel_activity_spacing_1` | `6dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_2` | `4dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_3` | `4dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_4` | `8dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_5` | `10dp` |
| `preserved_runtime_memory_manager_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_4` | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_5` | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_6` | `0px` |
| `preserved_runtime_memory_manager_activity_spacing_1` | `24dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_1` | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_2` | `4dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_3` | `12dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_4` | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_5` | `12dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_6` | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_7` | `4dp` |
| `preserved_runtime_memory_screen_activity_appearance_1` | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_2` | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_3` | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_4` | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_5` | `0px` |
| `preserved_runtime_memory_screen_activity_spacing_1` | `8dp` |
| `preserved_runtime_model_cleanup_activity_appearance_1` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_2` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_3` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_4` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_5` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_6` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_7` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_8` | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_9` | `0px` |
| `preserved_runtime_model_cleanup_activity_spacing_1` | `16dp` |
| `preserved_runtime_model_cleanup_activity_spacing_2` | `4dp` |
| `preserved_runtime_model_cleanup_activity_spacing_3` | `12dp` |
| `preserved_runtime_model_cleanup_activity_spacing_4` | `5dp` |
| `preserved_runtime_model_cleanup_activity_spacing_5` | `5dp` |
| `preserved_runtime_model_cleanup_activity_spacing_6` | `24dp` |
| `preserved_runtime_model_parameters_activity_appearance_1` | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_2` | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_3` | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_4` | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_5` | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_6` | `0px` |
| `preserved_runtime_model_rule_tags_activity_appearance_1` | `0px` |
| `preserved_runtime_model_rule_tags_activity_dimension_1` | `20dp` |
| `preserved_runtime_personas_list_activity_appearance_1` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_2` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_3` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_4` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_5` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_6` | `0px` |
| `preserved_runtime_personas_list_activity_appearance_7` | `0px` |
| `preserved_runtime_personas_list_activity_spacing_1` | `8dp` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_appearance_1` | `0px` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_appearance_2` | `0px` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_dimension_1` | `4dp` |
| `preserved_runtime_profile_image_framing_activity_appearance_1` | `0px` |
| `preserved_runtime_profile_image_framing_activity_spacing_1` | `8dp` |
| `preserved_runtime_profile_image_properties_activity_appearance_1` | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_2` | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_3` | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_4` | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_5` | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_6` | `0px` |
| `preserved_runtime_profile_image_properties_activity_spacing_1` | `24dp` |
| `preserved_runtime_profile_images_activity_appearance_1` | `0px` |
| `preserved_runtime_profile_images_activity_appearance_2` | `0px` |
| `preserved_runtime_profile_images_activity_appearance_3` | `0px` |
| `preserved_runtime_profile_images_activity_spacing_1` | `16dp` |
| `preserved_runtime_profile_images_activity_spacing_2` | `12dp` |
| `preserved_runtime_prompt_variant_editor_dimension_5` | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_1` | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_2` | `16dp` |
| `preserved_runtime_prompt_variant_editor_spacing_3` | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_4` | `8dp` |
| `preserved_runtime_provider_filter_panel_activity_appearance_1` | `0px` |
| `preserved_runtime_provider_filter_panel_activity_appearance_2` | `0px` |
| `preserved_runtime_provider_filter_panel_activity_appearance_3` | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_appearance_1` | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_appearance_2` | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_1` | `20dp` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_2` | `24dp` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_3` | `48dp` |
| `preserved_runtime_reasoning_settings_activity_appearance_1` | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_2` | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_3` | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_4` | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_5` | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_6` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_1` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_2` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_3` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_4` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_5` | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_6` | `0px` |
| `preserved_runtime_recovery_backup_activity_dimension_1` | `24dp` |
| `preserved_runtime_responsive_message_actions_layout_dimension_1` | `2dp` |
| `preserved_runtime_roleplay_hub_activity_appearance_1` | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_2` | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_3` | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_4` | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_5` | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_6` | `0px` |
| `preserved_runtime_roleplay_hub_activity_spacing_1` | `24dp` |
| `preserved_runtime_rotation_dial_view_spacing_1` | `6dp` |
| `preserved_runtime_rotation_dial_view_spacing_2` | `1dp` |
| `preserved_runtime_rotation_dial_view_spacing_3` | `1.5dp` |
| `preserved_runtime_rotation_dial_view_spacing_4` | `2dp` |
| `preserved_runtime_settings_activity_dimension_1` | `48dp` |
| `preserved_runtime_system_prompts_list_activity_appearance_1` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_2` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_3` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_4` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_5` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_6` | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_7` | `0px` |
| `preserved_runtime_system_prompts_list_activity_spacing_1` | `8dp` |
| `preserved_runtime_token_pricing_details_activity_appearance_1` | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_2` | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_3` | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_4` | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_5` | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_6` | `0px` |
| `preserved_runtime_world_detail_activity_appearance_1` | `0px` |
| `preserved_runtime_world_detail_activity_appearance_2` | `0px` |
| `preserved_runtime_world_detail_activity_appearance_3` | `0px` |
| `preserved_runtime_world_detail_activity_dimension_1` | `24dp` |
| `preserved_scroll_view_layout_height_0dp` | `0dp` |
| `preserved_scroll_view_layout_margin_bottom_16dp` | `16dp` |
| `preserved_scroll_view_layout_margin_top_16dp` | `16dp` |
| `preserved_scroll_view_layout_margin_top_24dp` | `24dp` |
| `preserved_scroll_view_layout_width_0dp` | `0dp` |
| `preserved_scroll_view_padding_16dp` | `16dp` |
| `preserved_scroll_view_padding_bottom_24dp` | `24dp` |
| `preserved_space_layout_height_12dp` | `12dp` |
| `preserved_space_layout_height_1dp` | `1dp` |
| `preserved_space_layout_width_0dp` | `0dp` |
| `preserved_tag_chip_corner_radius` | `4dp` |
| `preserved_tag_chip_stroke_width` | `1dp` |
| `preserved_text_view_layout_gone_margin_start_16dp` | `16dp` |
| `preserved_text_view_layout_height_48dp` | `48dp` |
| `preserved_text_view_layout_margin_4dp` | `4dp` |
| `preserved_text_view_layout_margin_bottom_12dp` | `12dp` |
| `preserved_text_view_layout_margin_bottom_16dp` | `16dp` |
| `preserved_text_view_layout_margin_bottom_24dp` | `24dp` |
| `preserved_text_view_layout_margin_bottom_6dp` | `6dp` |
| `preserved_text_view_layout_margin_bottom_8dp` | `8dp` |
| `preserved_text_view_layout_margin_end_12dp` | `12dp` |
| `preserved_text_view_layout_margin_end_16dp` | `16dp` |
| `preserved_text_view_layout_margin_end_24dp` | `24dp` |
| `preserved_text_view_layout_margin_end_28dp` | `28dp` |
| `preserved_text_view_layout_margin_end_32dp` | `32dp` |
| `preserved_text_view_layout_margin_end_4dp` | `4dp` |
| `preserved_text_view_layout_margin_end_8dp` | `8dp` |
| `preserved_text_view_layout_margin_horizontal_24dp` | `24dp` |
| `preserved_text_view_layout_margin_horizontal_32dp` | `32dp` |
| `preserved_text_view_layout_margin_start_0dp` | `0dp` |
| `preserved_text_view_layout_margin_start_12dp` | `12dp` |
| `preserved_text_view_layout_margin_start_16dp` | `16dp` |
| `preserved_text_view_layout_margin_start_24dp` | `24dp` |
| `preserved_text_view_layout_margin_start_28dp` | `28dp` |
| `preserved_text_view_layout_margin_start_32dp` | `32dp` |
| `preserved_text_view_layout_margin_start_4dp` | `4dp` |
| `preserved_text_view_layout_margin_start_8dp` | `8dp` |
| `preserved_text_view_layout_margin_top_10dp` | `10dp` |
| `preserved_text_view_layout_margin_top_12dp` | `12dp` |
| `preserved_text_view_layout_margin_top_14dp` | `14dp` |
| `preserved_text_view_layout_margin_top_16dp` | `16dp` |
| `preserved_text_view_layout_margin_top_18dp` | `18dp` |
| `preserved_text_view_layout_margin_top_20dp` | `20dp` |
| `preserved_text_view_layout_margin_top_24dp` | `24dp` |
| `preserved_text_view_layout_margin_top_28dp` | `28dp` |
| `preserved_text_view_layout_margin_top_2dp` | `2dp` |
| `preserved_text_view_layout_margin_top_36dp` | `36dp` |
| `preserved_text_view_layout_margin_top_4dp` | `4dp` |
| `preserved_text_view_layout_margin_top_6dp` | `6dp` |
| `preserved_text_view_layout_margin_top_8dp` | `8dp` |
| `preserved_text_view_layout_width_0dp` | `0dp` |
| `preserved_text_view_layout_width_220dp` | `220dp` |
| `preserved_text_view_max_width_140dp` | `140dp` |
| `preserved_text_view_min_height_48dp` | `48dp` |
| `preserved_text_view_min_width_48dp` | `48dp` |
| `preserved_text_view_min_width_72dp` | `72dp` |
| `preserved_text_view_padding_10dp` | `10dp` |
| `preserved_text_view_padding_12dp` | `12dp` |
| `preserved_text_view_padding_16dp` | `16dp` |
| `preserved_text_view_padding_32dp` | `32dp` |
| `preserved_text_view_padding_4dp` | `4dp` |
| `preserved_text_view_padding_8dp` | `8dp` |
| `preserved_text_view_padding_bottom_2dp` | `2dp` |
| `preserved_text_view_padding_bottom_4dp` | `4dp` |
| `preserved_text_view_padding_bottom_6dp` | `6dp` |
| `preserved_text_view_padding_bottom_8dp` | `8dp` |
| `preserved_text_view_padding_end_12dp` | `12dp` |
| `preserved_text_view_padding_end_18dp` | `18dp` |
| `preserved_text_view_padding_end_8dp` | `8dp` |
| `preserved_text_view_padding_horizontal_10dp` | `10dp` |
| `preserved_text_view_padding_horizontal_16dp` | `16dp` |
| `preserved_text_view_padding_horizontal_24dp` | `24dp` |
| `preserved_text_view_padding_horizontal_6dp` | `6dp` |
| `preserved_text_view_padding_horizontal_8dp` | `8dp` |
| `preserved_text_view_padding_start_12dp` | `12dp` |
| `preserved_text_view_padding_start_36dp` | `36dp` |
| `preserved_text_view_padding_start_8dp` | `8dp` |
| `preserved_text_view_padding_top_0dp` | `0dp` |
| `preserved_text_view_padding_top_10dp` | `10dp` |
| `preserved_text_view_padding_top_12dp` | `12dp` |
| `preserved_text_view_padding_top_16dp` | `16dp` |
| `preserved_text_view_padding_top_20dp` | `20dp` |
| `preserved_text_view_padding_top_24dp` | `24dp` |
| `preserved_text_view_padding_top_28dp` | `28dp` |
| `preserved_text_view_padding_top_2dp` | `2dp` |
| `preserved_text_view_padding_top_48dp` | `48dp` |
| `preserved_text_view_padding_top_4dp` | `4dp` |
| `preserved_text_view_padding_top_6dp` | `6dp` |
| `preserved_text_view_padding_top_8dp` | `8dp` |
| `preserved_text_view_padding_vertical_10dp` | `10dp` |
| `preserved_text_view_padding_vertical_2dp` | `2dp` |
| `preserved_text_view_padding_vertical_4dp` | `4dp` |
| `preserved_text_view_padding_vertical_6dp` | `6dp` |
| `preserved_text_view_padding_vertical_8dp` | `8dp` |
| `preserved_text_view_text_size_11sp` | `11sp` |
| `preserved_text_view_text_size_12sp` | `12sp` |
| `preserved_text_view_text_size_13sp` | `13sp` |
| `preserved_text_view_text_size_14sp` | `14sp` |
| `preserved_text_view_text_size_15sp` | `15sp` |
| `preserved_text_view_text_size_16sp` | `16sp` |
| `preserved_text_view_text_size_17sp` | `17sp` |
| `preserved_text_view_text_size_18sp` | `18sp` |
| `preserved_text_view_text_size_21sp` | `21sp` |
| `preserved_text_view_text_size_22sp` | `22sp` |
| `preserved_text_view_text_size_24sp` | `24sp` |
| `preserved_text_view_text_size_28sp` | `28sp` |
| `preserved_view_layout_height_0dp` | `0dp` |
| `preserved_view_layout_height_1dp` | `1dp` |
| `preserved_view_layout_margin_top_8dp` | `8dp` |
| `preserved_view_layout_width_0dp` | `0dp` |
| `preserved_web_view_layout_height_0dp` | `0dp` |
| `preserved_web_view_layout_margin_top_16dp` | `16dp` |
| `preserved_web_view_layout_width_0dp` | `0dp` |
| `profile_images_horizontal_allowance` | `16dp` |
| `profile_images_min_tile_width` | `110dp` |
| `progress_bar_stop_indicator` | `0dp` |
| `progress_bar_track_gap` | `0dp` |
| `progress_dialog_bar_gap` | `16dp` |
| `progress_dialog_bar_radius` | `4dp` |
| `progress_dialog_bar_thickness` | `8dp` |
| `progress_dialog_explanation_gap` | `16dp` |
| `progress_dialog_explanation_size` | `15sp` |
| `progress_dialog_model_gap` | `4dp` |
| `progress_dialog_model_size` | `@dimen/chat_message_metadata_text_size` |
| `progress_dialog_padding_top` | `24dp` |
| `progress_dialog_percent_gap` | `12dp` |
| `progress_dialog_percent_size` | `18sp` |
| `progress_dialog_status_gap` | `12dp` |
| `progress_dialog_status_size` | `15sp` |
| `progress_dialog_title_size` | `20sp` |
| `prompt_editor_action_end_inset` | `4dp` |
| `prompt_editor_action_no_inset` | `0dp` |
| `prompt_editor_action_size` | `36dp` |
| `prompt_editor_action_top_gap` | `2dp` |
| `prompt_tab_add_text_size` | `@dimen/typography_title` |
| `prompt_tab_slant_width` | `10dp` |
| `prompt_tab_stroke_width` | `1dp` |
| `prompt_tab_text_size` | `@dimen/typography_body_small` |
| `provider_chart_column_cache_width` | `60dp` |
| `provider_chart_column_caching_width` | `64dp` |
| `provider_chart_column_ignore_width` | `52dp` |
| `provider_chart_column_latency_width` | `64dp` |
| `provider_chart_column_price_width` | `84dp` |
| `provider_chart_column_provider_width` | `120dp` |
| `provider_chart_column_quant_width` | `56dp` |
| `provider_chart_column_tools_width` | `48dp` |
| `provider_chart_column_uptime_width` | `60dp` |
| `provider_chart_column_zdr_width` | `44dp` |
| `provider_chart_lead_control_width` | `40dp` |
| `provider_chart_menu_height` | `32dp` |
| `provider_chart_menu_padding` | `6dp` |
| `provider_chart_menu_width` | `32dp` |
| `provider_chart_spacer_height` | `1px` |
| `quick_settings_action_value_text_size` | `@dimen/typography_body_medium` |
| `quick_settings_horizontal_margin` | `24dp` |
| `quick_settings_lorebook_heading_text_size` | `@dimen/typography_body_medium` |
| `quick_settings_lorebook_row_min_height` | `48dp` |
| `quick_settings_section_gap` | `16dp` |
| `quick_settings_seed_width` | `132dp` |
| `quick_settings_segment_gap` | `2dp` |
| `quick_settings_segment_inner_radius` | `4dp` |
| `quick_settings_segment_outer_radius` | `24dp` |
| `quick_settings_segment_padding_horizontal` | `16dp` |
| `quick_settings_segment_padding_vertical` | `8dp` |
| `quick_settings_segment_stroke_width` | `1dp` |
| `quick_settings_text_link_min_height` | `40dp` |
| `removable_list_max_height` | `448dp` |
| `removable_list_row_height` | `44dp` |
| `response_version_count_text_size` | `@dimen/typography_caption` |
| `result_notice_holder_gap` | `12dp` |
| `result_notice_padding_vertical` | `6dp` |
| `result_notice_text_size` | `14sp` |
| `row_number_field_gap` | `12dp` |
| `row_number_padding_top` | `20dp` |
| `row_profile_image_size` | `48dp` |
| `row_radio_text_size` | `@dimen/typography_body` |
| `row_selector_label_text_size` | `@dimen/typography_body` |
| `row_subtitle_text_size` | `@dimen/typography_caption` |
| `row_title_text_size` | `@dimen/typography_body` |
| `row_trailing_status_error_text_size` | `@dimen/typography_body_small` |
| `sampling_slider_horizontal_margin` | `0dp` |
| `sampling_slider_inline_gap` | `8dp` |
| `sampling_slider_major_tick_height` | `8dp` |
| `sampling_slider_section_gap` | `12dp` |
| `sampling_slider_thumb_radius` | `9dp` |
| `sampling_slider_tick_gap` | `3dp` |
| `sampling_slider_tick_height` | `5dp` |
| `sampling_slider_tick_width` | `1dp` |
| `sampling_slider_track_height` | `6dp` |
| `sampling_slider_value_gap` | `6dp` |
| `sampling_slider_value_min_height` | `36dp` |
| `sampling_slider_value_padding_horizontal` | `4dp` |
| `sampling_slider_value_padding_vertical` | `4dp` |
| `sampling_slider_value_text_size` | `15sp` |
| `screen_intro_action_gap` | `12dp` |
| `screen_intro_page_top_gap` | `16dp` |
| `screen_intro_text_size` | `@dimen/typography_body_small` |
| `search_pill_corner_radius` | `24dp` |
| `search_pill_divider_inset` | `10dp` |
| `search_pill_divider_width` | `1dp` |
| `search_pill_field_padding_end` | `16dp` |
| `search_pill_height` | `48dp` |
| `search_pill_icon_padding` | `12dp` |
| `search_pill_icon_size` | `48dp` |
| `search_pill_scope_chevron_gap` | `6dp` |
| `search_pill_scope_padding_end` | `10dp` |
| `search_pill_scope_padding_start` | `16dp` |
| `search_pill_scope_text_size` | `14sp` |
| `search_pill_stroke_width` | `1dp` |
| `search_pill_text_size` | `14sp` |
| `search_status_text_size` | `@dimen/typography_body_small` |
| `search_test_action_gap` | `16dp` |
| `search_test_action_pair_gap` | `12dp` |
| `search_test_card_line_gap` | `4dp` |
| `search_test_card_margin_horizontal` | `0dp` |
| `search_test_card_padding` | `12dp` |
| `search_test_group_gap` | `16dp` |
| `search_test_preview_text_size` | `14sp` |
| `section_hint_text_size` | `@dimen/typography_caption` |
| `section_status_action_gap` | `16dp` |
| `section_title_field_gap` | `8dp` |
| `section_title_text_size` | `18sp` |
| `segmented_pill_height` | `48dp` |
| `segmented_pill_inset` | `4dp` |
| `segmented_pill_option_padding` | `12dp` |
| `segmented_pill_radius` | `24dp` |
| `segmented_pill_text_size` | `14sp` |
| `signature_gap` | `12dp` |
| `signature_host_inset` | `24dp` |
| `source_group_gap` | `12dp` |
| `source_line_gap` | `2dp` |
| `source_line_text_size` | `14sp` |
| `source_lines_top_gap` | `16dp` |
| `source_link_min_height` | `48dp` |
| `stacked_selector_action_gap` | `12dp` |
| `stacked_selector_gear_gap` | `8dp` |
| `stacked_selector_padding_vertical` | `12dp` |
| `stacked_selector_value_gap` | `8dp` |
| `summary_section_header_text_size` | `@dimen/typography_caption` |
| `tag_entry_action_gap` | `8dp` |
| `tag_entry_chip_gap` | `8dp` |
| `tag_entry_min_height` | `48dp` |
| `tag_entry_row_gap` | `6dp` |
| `text_link_text_size` | `@dimen/typography_body_small` |
| `tts_manager_action_height` | `48dp` |
| `typography_body` | `16sp` |
| `typography_body_medium` | `15sp` |
| `typography_body_small` | `14sp` |
| `typography_caption` | `13sp` |
| `typography_fine_print` | `11sp` |
| `typography_list_title` | `17sp` |
| `typography_metadata` | `12sp` |
| `typography_page_title` | `24sp` |
| `typography_section_title` | `18sp` |
| `typography_title` | `20sp` |
| `typography_usage_total` | `31sp` |
| `usage_cache_rate_corner_radius` | `10dp` |
| `usage_cache_rate_label_text_size` | `@dimen/typography_caption` |
| `usage_cache_rate_value_text_size` | `@dimen/typography_caption` |
| `usage_card_corner_radius` | `16dp` |
| `usage_card_padding` | `14dp` |
| `usage_chat_detail_indent` | `24dp` |
| `usage_cost_column_width` | `82dp` |
| `usage_model_functions_text_size` | `@dimen/typography_metadata` |
| `usage_model_meta_text_size` | `@dimen/typography_fine_print` |
| `usage_model_name_text_size` | `@dimen/typography_title` |
| `usage_model_total_text_size` | `@dimen/typography_section_title` |
| `usage_pill_corner_radius` | `999dp` |
| `usage_price_caption_text_size` | `@dimen/typography_fine_print` |
| `usage_price_fact_label_text_size` | `@dimen/typography_fine_print` |
| `usage_price_fact_value_text_size` | `@dimen/typography_metadata` |
| `usage_provider_meta_text_size` | `@dimen/typography_fine_print` |
| `usage_provider_total_label_text_size` | `@dimen/typography_fine_print` |
| `usage_provider_total_text_size` | `@dimen/typography_body` |
| `usage_quantity_column_width` | `88dp` |
| `usage_section_pill_text_size` | `@dimen/typography_title` |
| `usage_table_divider_height` | `1dp` |
| `usage_table_header_label_text_size` | `@dimen/typography_fine_print` |
| `usage_table_header_quantity_text_size` | `@dimen/typography_fine_print` |
| `usage_table_label_text_size` | `@dimen/typography_body_small` |
| `usage_table_quantity_text_size` | `@dimen/typography_body_small` |
| `usage_total_bottom_gap` | `14dp` |
| `usage_total_cost_text_size` | `@dimen/typography_usage_total` |
| `usage_total_label_text_size` | `@dimen/typography_metadata` |
| `usage_total_meta_text_size` | `@dimen/typography_metadata` |
| `usage_total_top_gap` | `12dp` |
| `version_tab_field_padding` | `12dp` |
| `version_tab_menu_inset` | `2dp` |
| `version_tab_menu_size` | `36dp` |
| `version_tab_spacing` | `10dp` |
| `version_tabs_top_gap` | `16dp` |
| `voice_browser_action_text_size` | `@dimen/typography_metadata` |
| `voice_browser_segment_text_size` | `@dimen/typography_body_small` |
| `voice_identity_dialog_radio_button_text_size` | `@dimen/typography_body_small` |

### Named Colors

| Name | Exact Value or Format |
|---|---|
| `accent_100` | `#2d2b36` |
| `accent_100x2` | `#302f36` |
| `accent_200` | `#424250` |
| `accent_250` | `#424250` |
| `accent_250_static` | `#424250` |
| `accent_300` | `#424250` |
| `accent_400` | `#424250` |
| `accent_50` | `#26262A` |
| `accent_500` | `#a895e9` |
| `accent_600` | `#a895e9` |
| `accent_900` | `#d7d0f2` |
| `amoled_accent_100` | `#191919` |
| `amoled_accent_200` | `#1E1E1E` |
| `amoled_accent_250` | `#242424` |
| `amoled_accent_300` | `#323232` |
| `amoled_accent_400` | `#292929` |
| `amoled_accent_50` | `#121212` |
| `amoled_accent_500` | `#3F3F3F` |
| `amoled_accent_600` | `#3F3F3F` |
| `amoled_accent_900` | `#CECECE` |
| `amoled_bottom_navbar` | `@color/accent_50` |
| `amoled_button` | `@color/accent_100` |
| `amoled_window_background` | `#000000` |
| `bg_cat_art` | `#1D1D21` |
| `bg_cat_business` | `#1F1D21` |
| `bg_cat_culture` | `#1C1F1C` |
| `bg_cat_development` | `#211E1D` |
| `bg_cat_education` | `#1D2121` |
| `bg_cat_entertainment` | `#23211D` |
| `bg_cat_food` | `#231F1F` |
| `bg_cat_gaming` | `#1D1F1B` |
| `bg_cat_health` | `#1E211F` |
| `bg_cat_history` | `#1C1F1E` |
| `bg_cat_music` | `#211D1D` |
| `bg_cat_productivity` | `#21211A` |
| `bg_cat_sport` | `#1E211E` |
| `bg_cat_tools` | `#1A1D23` |
| `bg_cat_tourism` | `#242024` |
| `bg_grey` | `#1B1B1B` |
| `black` | `#ff000000` |
| `blur_background` | `#12FFFFFF` |
| `border` | `#38FFFFFF` |
| `bottom_navbar` | `@color/accent_900` |
| `button` | `@color/accent_900` |
| `card_count_alert` | `#E53935` |
| `cat_art` | `#B4C1FF` |
| `cat_business` | `#E7CBFF` |
| `cat_culture` | `#BBFFC2` |
| `cat_development` | `#FFE0C5` |
| `cat_education` | `#B3FBFF` |
| `cat_entertainment` | `#FFDDB4` |
| `cat_food` | `#FDBFEF` |
| `cat_gaming` | `#CEFFBA` |
| `cat_health` | `#B0FFD3` |
| `cat_history` | `#AFFFD4` |
| `cat_music` | `#FFDDDD` |
| `cat_productivity` | `#F6FFB3` |
| `cat_sport` | `#C0FFB5` |
| `cat_tools` | `#B8D0FF` |
| `cat_tourism` | `#FFC1D2` |
| `colorSurface` | `#424250` |
| `delete` | `#FFE3E0` |
| `delete_active` | `#FF5647` |
| `delete_tint` | `#55884C46` |
| `delete_tint_active` | `#22FF4333` |
| `disabled` | `#DD666666` |
| `disabled_background` | `#66999999` |
| `disabled_icon` | `#FF999999` |
| `dropdown_border` | `#26FFFFFF` |
| `dropdown_disabled_border` | `#14FFFFFF` |
| `error` | `#FF6060` |
| `fab` | `@color/accent_100` |
| `gpt_icon_blue` | `#B4BFCC` |
| `gpt_icon_cyan` | `#B4CCCC` |
| `gpt_icon_epic` | `#BE9AFF` |
| `gpt_icon_green` | `#C2CCB4` |
| `gpt_icon_orange` | `#CCBEB4` |
| `gpt_icon_purple` | `#C2B4CC` |
| `gpt_icon_red` | `#CCB4B4` |
| `gpt_icon_yellow` | `#D0C9BC` |
| `gray` | `#99999999` |
| `green` | `#FF00FF00` |
| `grey` | `#E2E2E2` |
| `hands_free_active_red` | `#8B1A1A` |
| `harmonized_blur_background` | `#091928` |
| `harmonized_blur_foreground1` | `#FF8B25` |
| `harmonized_blur_foreground2` | `#EB022D` |
| `hint` | `#aaffffff` |
| `icon_100` | `@color/purple_100` |
| `icon_150` | `@color/purple_150` |
| `icon_50` | `@color/purple_50` |
| `icon_500` | `@color/purple_500` |
| `icon_700` | `@color/purple_700` |
| `icon_900` | `@color/purple_900` |
| `icon_background` | `@color/accent_100` |
| `icon_foreground` | `@color/accent_900` |
| `light_1` | `#05FFFFFF` |
| `light_2` | `#12FFFFFF` |
| `light_blue` | `#9592E4` |
| `light_green` | `#AADC79` |
| `light_red` | `#E83A3A` |
| `marker` | `#15FFFFFF` |
| `memory_hint_soft` | `#88FFFFFF` |
| `mic_listening_green` | `#4CBB17` |
| `mtrl_textinput_default_box_stroke_color` | `@color/accent_900` |
| `neutral_200` | `#ddd9e6` |
| `notification_error_text` | `@color/error` |
| `on_blur_monotone` | `#FFFFFF` |
| `on_blur_monotone_secondary` | `#CCFFFFFF` |
| `pin` | `#C4CEFF` |
| `pin_active` | `#4E6AFF` |
| `pin_tint` | `#554C579C` |
| `pin_tint_active` | `#222544FF` |
| `preserved_crop_scrim` | `#99000000` |
| `purple_100` | `#F3EBFF` |
| `purple_150` | `#E7D6FF` |
| `purple_200` | `#DAB8FF` |
| `purple_50` | `#F7F6F8` |
| `purple_500` | `#ff6200ee` |
| `purple_700` | `#ff3700b3` |
| `purple_800` | `#FF240077` |
| `purple_900` | `#FF0C1350` |
| `quick_tile_border` | `#26FFFFFF` |
| `ripple` | `#32FFFFFF` |
| `ripple_bg` | `#AAFFFFFF` |
| `shadow` | `#99000000` |
| `shadow_assistant` | `#e3dfec` |
| `success` | `#DFFFDA` |
| `system_bars` | `@color/accent_100` |
| `text` | `#eeffffff` |
| `text_field` | `#DEFFFFFF` |
| `text_hint` | `#EEFFFFFF` |
| `text_subtitle` | `#99FFFFFF` |
| `text_subtitle_inv` | `#99000000` |
| `text_title` | `#FFFFFFFF` |
| `text_title_inv` | `#FF000000` |
| `tint2_cat_art` | `#147C83AA` |
| `tint2_cat_business` | `#148A759E` |
| `tint2_cat_culture` | `#14617E65` |
| `tint2_cat_development` | `#14B19284` |
| `tint2_cat_education` | `#1486B0B3` |
| `tint2_cat_entertainment` | `#14B39C84` |
| `tint2_cat_food` | `#14B686AC` |
| `tint2_cat_gaming` | `#148EAA82` |
| `tint2_cat_health` | `#1488BFA3` |
| `tint2_cat_history` | `#1482AE97` |
| `tint2_cat_music` | `#14A17878` |
| `tint2_cat_productivity` | `#14A5AA7C` |
| `tint2_cat_sport` | `#148CB884` |
| `tint2_cat_tools` | `#148390AE` |
| `tint2_cat_tourism` | `#14B37387` |
| `tint2_grey` | `#149C9C9C` |
| `tint_blue` | `#30627797` |
| `tint_cat_art` | `#257C83AA` |
| `tint_cat_art_active` | `#50b5c1ff` |
| `tint_cat_business` | `#258A759E` |
| `tint_cat_business_active` | `#50e0c3fa` |
| `tint_cat_culture` | `#25617E65` |
| `tint_cat_culture_active` | `#50b9fac1` |
| `tint_cat_development` | `#25B19284` |
| `tint_cat_development_active` | `#50ffddad` |
| `tint_cat_education` | `#2586B0B3` |
| `tint_cat_education_active` | `#50caf9fc` |
| `tint_cat_entertainment` | `#25B39C84` |
| `tint_cat_entertainment_active` | `#50ffe6cc` |
| `tint_cat_food` | `#25B686AC` |
| `tint_cat_food_active` | `#50fccaf1` |
| `tint_cat_gaming` | `#258EAA82` |
| `tint_cat_gaming_active` | `#50daffcc` |
| `tint_cat_health` | `#2588BFA3` |
| `tint_cat_health_active` | `#50CCFFE5` |
| `tint_cat_history` | `#2582AE97` |
| `tint_cat_history_active` | `#50cafce2` |
| `tint_cat_music` | `#25A17878` |
| `tint_cat_music_active` | `#50ffadad` |
| `tint_cat_productivity` | `#25A5AA7C` |
| `tint_cat_productivity_active` | `#50faffcc` |
| `tint_cat_sport` | `#258CB884` |
| `tint_cat_sport_active` | `#50d5ffcc` |
| `tint_cat_tools` | `#258390AE` |
| `tint_cat_tools_active` | `#50ccddff` |
| `tint_cat_tourism` | `#25B37387` |
| `tint_cat_tourism_active` | `#50FFD6E3` |
| `tint_cyan` | `#30639797` |
| `tint_epic` | `#29BC9FD1` |
| `tint_green` | `#297F9F73` |
| `tint_grey` | `#259C9C9C` |
| `tint_on_blur_monotone` | `#12FFFFFF` |
| `tint_orange` | `#30977563` |
| `tint_purple` | `#307F6298` |
| `tint_red` | `#309C5E5E` |
| `tint_yellow` | `#308E7B57` |
| `tip` | `#15E4FFD6` |
| `tip1` | `#F3FFED` |
| `transparent` | `#00000000` |
| `warn_bg` | `#1F994444` |
| `warning` | `#ffff3d00` |
| `white` | `#ffffffff` |
| `window_background` | `#1b1b1e` |

### Theme Roles

| Name | Exact Value or Format |
|---|---|
| `appAccentForegroundColor` | `color&#124;reference` |
| `appActiveMemoriesActivityBoldTextStyle` | `integer` |
| `appApiEndpointEditorActivityPreservedAppearance2` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance3` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance4` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance5` | `integer` |
| `appApiEndpointEditorActivityPreservedAppearance6` | `integer` |
| `appAppDropdownBoldTextStyle` | `integer` |
| `appAppDropdownNormalTextStyle` | `integer` |
| `appAssistantMessageBackgroundColor` | `color` |
| `appAssistantMessageTextColor` | `color` |
| `appAvatarBlueBackgroundColor` | `color&#124;reference` |
| `appAvatarBlueForegroundColor` | `color&#124;reference` |
| `appAvatarCyanBackgroundColor` | `color&#124;reference` |
| `appAvatarCyanForegroundColor` | `color&#124;reference` |
| `appAvatarEpicBackgroundColor` | `color&#124;reference` |
| `appAvatarEpicForegroundColor` | `color&#124;reference` |
| `appAvatarGreenBackgroundColor` | `color&#124;reference` |
| `appAvatarGreenForegroundColor` | `color&#124;reference` |
| `appAvatarOrangeBackgroundColor` | `color&#124;reference` |
| `appAvatarOrangeForegroundColor` | `color&#124;reference` |
| `appAvatarPurpleBackgroundColor` | `color&#124;reference` |
| `appAvatarPurpleForegroundColor` | `color&#124;reference` |
| `appAvatarRedBackgroundColor` | `color&#124;reference` |
| `appAvatarRedForegroundColor` | `color&#124;reference` |
| `appAvatarYellowBackgroundColor` | `color&#124;reference` |
| `appAvatarYellowForegroundColor` | `color&#124;reference` |
| `appBackdropColor` | `color&#124;reference` |
| `appCampaignDetailActivityPreservedAppearance2` | `integer` |
| `appCardWordCountAlertColor` | `color&#124;reference` |
| `appCategoryArtSampleColor` | `color&#124;reference` |
| `appCategoryBusinessSampleColor` | `color&#124;reference` |
| `appCategoryDevelopmentSampleColor` | `color&#124;reference` |
| `appCategoryEducationSampleColor` | `color&#124;reference` |
| `appCategoryGamingSampleColor` | `color&#124;reference` |
| `appCategoryMusicSampleColor` | `color&#124;reference` |
| `appCategoryProductivitySampleColor` | `color&#124;reference` |
| `appChangeUsernameDialogPreservedAppearance1` | `integer` |
| `appChatExportDialogPreservedAppearance1` | `integer` |
| `appChatsListFragmentPreservedAppearance1` | `integer` |
| `appChooseProviderActivityPreservedAppearance10` | `float` |
| `appChooseProviderActivityPreservedAppearance11` | `integer` |
| `appChooseProviderActivityPreservedAppearance12` | `integer` |
| `appChooseProviderActivityPreservedAppearance13` | `integer` |
| `appChooseProviderActivityPreservedAppearance14` | `integer` |
| `appChooseProviderActivityPreservedAppearance15` | `integer` |
| `appChooseProviderActivityPreservedAppearance16` | `integer` |
| `appChooseProviderActivityPreservedAppearance2` | `float` |
| `appChooseProviderActivityPreservedAppearance9` | `float` |
| `appConversationIndexingIconPreservedAppearance1` | `float` |
| `appConversationModeSelectorPreservedAppearance5` | `integer` |
| `appConversationModeSelectorPreservedAppearance6` | `integer` |
| `appConversationModeSelectorPreservedAppearance7` | `integer` |
| `appConversationModeSelectorPreservedAppearance8` | `integer` |
| `appConversationModeSelectorPreservedAppearance9` | `integer` |
| `appConversationPreviewSheetPreservedAppearance1` | `float` |
| `appCropCanvasBackgroundColor` | `color&#124;reference` |
| `appCropCornerGuideFraction` | `float` |
| `appCropGuideColor` | `color&#124;reference` |
| `appCropScrimColor` | `color&#124;reference` |
| `appCropWindowFraction` | `float` |
| `appDecorativePanelBackgroundColor` | `color&#124;reference` |
| `appDecorativeSecondaryTextColor` | `color&#124;reference` |
| `appDecorativeTextColor` | `color&#124;reference` |
| `appDecorativeTintColor` | `color&#124;reference` |
| `appDecorativeWashEndColor` | `color&#124;reference` |
| `appDecorativeWashStartColor` | `color&#124;reference` |
| `appDefaultPromptMarkerColor` | `color&#124;reference` |
| `appDisabledIconColor` | `color&#124;reference` |
| `appDrawerEmphasisTextStyle` | `integer` |
| `appDrawerFontFamily` | `reference&#124;string` |
| `appDrawerRegularTextStyle` | `integer` |
| `appDropdownBackgroundColor` | `color` |
| `appDropdownBorderColor` | `color` |
| `appDropdownDisabledBorderColor` | `color` |
| `appDropdownDisabledTextColor` | `color` |
| `appDropdownLabelColor` | `color` |
| `appDropdownTextColor` | `color` |
| `appEditChatTitleDialogPreservedAppearance1` | `integer` |
| `appErrorIndicatorColor` | `color&#124;reference` |
| `appFavoriteModelListAdapterPreservedAppearance1` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance2` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance3` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance4` | `float` |
| `appFieldAccentTextColor` | `color&#124;reference` |
| `appFontFamily` | `reference&#124;string` |
| `appGalleryBadgeIconColor` | `color&#124;reference` |
| `appHintConfirmDialogPreservedAppearance1` | `integer` |
| `appIncludeEditDialogPreservedAppearance1` | `integer` |
| `appInputBackgroundColor` | `color` |
| `appInputTextColor` | `color` |
| `appLogErrorHighlightColor` | `color&#124;reference` |
| `appLoreBooksListActivityPreservedAppearance9` | `integer` |
| `appMaterialFieldTextColor` | `color&#124;reference` |
| `appMemoryBackupRestoreActivityPreservedAppearance8` | `integer` |
| `appMemoryFilterPanelActivityPreservedAppearance4` | `integer` |
| `appMemoryPossibleMatchReviewActivityBoldTextStyle` | `integer` |
| `appMemorySearchHintColor` | `color&#124;reference` |
| `appModelListAdapterPreservedAppearance1` | `float` |
| `appModelListAdapterPreservedAppearance2` | `float` |
| `appModelRuleTagsActivityPreservedAppearance2` | `integer` |
| `appModelRuleTagsActivityPreservedAppearance3` | `integer` |
| `appModelSelectedTextColor` | `color&#124;reference` |
| `appPageBackgroundColor` | `color` |
| `appParameterSectionHeaderPreservedAppearance1` | `integer` |
| `appPlainFieldTextColor` | `color&#124;reference` |
| `appPreservedAppDropdownTextViewAlphaOpacity0p38` | `float` |
| `appPreservedAppDropdownTextViewAlphaOpacity1` | `float` |
| `appPreservedChatListAdapterItemViewAlphaOpacity1` | `float` |
| `appPreservedChooseProviderActivityAlphaOpacity0p3` | `float` |
| `appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1` | `float` |
| `appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1` | `float` |
| `appPreservedDedicatedModelRowsViewAllAlphaOpacity1` | `float` |
| `appPreservedExperimentalModelBlockAlphaOpacity0p5` | `float` |
| `appPreservedExperimentalModelBlockAlphaOpacity1` | `float` |
| `appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55` | `float` |
| `appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1` | `float` |
| `appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6` | `float` |
| `appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1` | `float` |
| `appPreservedLoreBookItemAdapterUiAlphaOpacity0p5` | `float` |
| `appPreservedLoreBookItemAdapterUiAlphaOpacity1p0` | `float` |
| `appPreservedMaterialAdapterColorDrawableAlphaOpacity150` | `integer` |
| `appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55` | `float` |
| `appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6` | `float` |
| `appPreservedProfileImageGalleryAdapterRootAlphaOpacity1` | `float` |
| `appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5` | `float` |
| `appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1` | `float` |
| `appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5` | `float` |
| `appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1` | `float` |
| `appPreservedRotationDialViewAlphaOpacity160` | `integer` |
| `appPromptVariantEditorPreservedAppearance1` | `integer` |
| `appPromptVariantEditorPreservedAppearance2` | `integer` |
| `appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3` | `integer` |
| `appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4` | `integer` |
| `appRotationMajorTickHeight` | `float` |
| `appRotationMinorTickHeight` | `float` |
| `appRotationPointerBottom` | `float` |
| `appRotationPointerTop` | `float` |
| `appRowSubtitleColor` | `color` |
| `appRowTitleColor` | `color` |
| `appSearchResultAdapterBoldTextStyle` | `integer` |
| `appSelectedChatBackgroundColor` | `color&#124;reference` |
| `appSelectedTileSubtitleColor` | `color&#124;reference` |
| `appSelectedTileTitleColor` | `color&#124;reference` |
| `appSubtleTextColor` | `color` |
| `appSuccessTextColor` | `color&#124;reference` |
| `appSwipeDeleteActiveBackgroundColor` | `color&#124;reference` |
| `appSwipeDeleteBackgroundColor` | `color&#124;reference` |
| `appSwipePinActiveBackgroundColor` | `color&#124;reference` |
| `appSwipePinBackgroundColor` | `color&#124;reference` |
| `appTagChipBackgroundColor` | `color&#124;reference` |
| `appTextColor` | `color` |
| `appTextMarkerColor` | `color&#124;reference` |
| `appTitleTextColor` | `color` |
| `appTransparentColor` | `color&#124;reference` |
| `appUsageModelBackgroundColor` | `color` |
| `appUsageModelTextColor` | `color` |
| `appUsageProviderBackgroundColor` | `color` |
| `appUserMessageBackgroundColor` | `color` |
| `appUserMessageTextColor` | `color` |
| `appWarningBackgroundColor` | `color&#124;reference` |
| `appWindowBackgroundColor` | `color&#124;reference` |
| `appWorldDetailActivityBoldTextStyle` | `integer` |

Runtime values preserve their original units, including raw pixels. Truncating dp conversions still truncate; rounded conversions still round. The drawer retains its original system-default font. A new palette must supply a complete set of theme roles and must be verified across all component families. Glows, textures and the future theme editor are separate work.
