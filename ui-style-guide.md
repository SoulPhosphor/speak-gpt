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

## Frozen and Unconverted Areas

The chat message box (the `keyboard_input` and `include_strip` parts of `activity_chat.xml`, `ChatComposerLayout.kt`, its input-surface drawables, and the chat screen's microphone and send button functions), keyboard behavior (`KeyboardPositionHold.kt`, `WindowInsetsUtil.kt`), speech engine code (the `stt`, `tts`, `conversation/voice` and `preferences/tts` packages and native code), and AMOLED definitions remain unchanged under the owner's hard limits. The existing crash screen also retains its AMOLED resources. Direct values in those frozen areas were not converted; the build checks their recorded integrity instead. Every other screen is converted, including the voice and speech settings screens, the rest of the chat screen, the message bubbles, Quick Settings and the rest of the crash screen. The crash screen layout and `CrashHandler.kt` remain recorded as frozen files because their only remaining direct colors are those existing resources. User-selected signature fonts and sizes remain user settings. PDF paper formatting remains part of document export rather than the app-screen stylesheet. Cropped images retain their fixed black export matte from the shared export_image_matte color resource; screen theme changes must never recolor exported image content.

## Current Appearance Base

This document is the authoritative current appearance contract. Earlier redesign plans remain historical context; new UI work follows the component guidance and complete resource index here.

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

Tab labels keep their existing two-line limit with an ending ellipsis. This is an owner-approved exception to the rule that subtitle text is never cut off; it stays until the owner revisits the tab design.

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

The orphaned layouts, dead screens, and unused wiring identified by the audit (old About layout, data-sources screens, hollow debug activity, Remove Ads, thanks/donation screen, legacy API host dialogs, network-error dialog, web-view dialog, the PWA theme and colors, the Tips screen and tab, the Tools tab, the store-reviewer instructions screen, and the unused beta bottom menu) were removed with owner approval. Git history preserves them. Add any newly discovered ones here as a pending owner decision before deleting anything.

Pending owner decision: these layouts are not used by any screen, code or other layout. They were converted to the shared stylesheet like every other layout and nothing has been removed.

| Layout | Apparent purpose |
|---|---|
| `debug_activity_assistant_fs_overlay.xml` | Old full-screen assistant overlay from the debug tools |
| `dialog_delete_companion.xml` | Delete-companion confirmation dialog |
| `dialog_log_export.xml` | Log export dialog (the screen now uses `dialog_log_export_ready.xml`) |
| `view_lorebook_check_row.xml` | Lorebook checkbox row |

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

The harness also renders 32 programmatic component states: crop images and rotation dials, parameter headers, conversation-mode choices, normal/error/disabled fields, determinate progress indicators, both existing dialog variants, and the production dropdown with a disabled option. These exercise production constructors and state methods. The live-activity harness opens all 84 registered screen cases in its catalog with fixed sample records at both text scales. It captures actual window contents after database, image and ordinary UI bindings settle. It also captures the populated provider chart's right edge. These comparisons remain pending until the latest workflow passes; unlisted hidden or interactive states are not claimed as verified. Four exported-image comparisons separately check image content. No final screenshot pass is claimed until the latest workflow succeeds. The snapshot host adds no production screen or navigation route.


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
| `appChatLaunchShadowColor` | `@color/shadow` |
| `appSummarizerBadgeAlertTextColor` | `@color/light_red` |
| `appChatReadbackActiveIconColor` | `@color/mic_listening_green` |
| `appChatActionIconFallbackColor` | `@color/text` |
| `appChatThemeColorFallbackColor` | `@color/text` |
| `appChatBuiltinAvatarTintColor` | `@color/accent_900` |
| `appVoicePreviewLoadingColor` | `@color/mic_listening_green` |

Roles that share a target color stay separate when they color different kinds of elements, so a future theme can change one without the other.

The platform small-spinner variant keeps its `?android:attr/progressBarStyleSmall` reference, so Android retains its API-specific appearance. Its existing 22dp width and height now come from separately named shared dimensions; there is no new fixed parent substituting for the platform theme.


## Programmatic Appearance Values

UiAppearance reads runtime colors, dimensions, opacity and typography from shared resources and the current theme. Its pixels method preserves truncation toward zero. Raw pixels remain pixels. Logical dp calculations retain their original integer arithmetic, including summing chart widths before conversion. The drawer system-default font marker preserves its former null typeface. A complete future theme may supply a font resource or family instead. That choice is independent from the existing Noto Sans UI family because those current fonts differ.

## Complete Resource Index

This generated index is part of this document. Run
python3 .github/scripts/update-ui-style-guide.py after changing a shared
resource. The build rejects a stale index. API-qualified definitions remain
qualified; their exact existing values are listed separately.

Read the component guidance above before adding an element. Choose the existing
component family, theme role and named dimension. Preserve current variants;
never make different approved numbers equal. New palettes must define the
complete theme-role contract. The intended eight themes and later glows,
textures and a theme editor are separate work.

Shared drawables and color state lists are stylesheet assets. Vector path data
describes artwork; layout constraints describe structure. Dynamic geometry,
gesture calculations and user-selected signature fonts remain behavior or user
settings. They are not fixed appearance defaults.

The build requires Python 3. The guard has no per-line suppression list.
Owner-frozen chat input, keyboard, speech and AMOLED code is recorded separately
and must remain unchanged during this extraction, including the existing crash
screen that uses AMOLED resources. Future work explicitly authorized to change
one of those areas must update its preservation record with its own validation.

The checksum and original-layout fixtures record this migration's preservation
contract. An authorized future behavior or appearance change must update the
affected contract deliberately. Keep the build guard and documentation checks
enabled; do not add a suppression to work around them.

### Shared Styles

| Style | Definition | Exact Parent | Items |
|---|---|---|---|
| `App.Button` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | shapeAppearanceOverlay = @style/ShapeAppearance.App.Button |
| `App.ExposedTextField` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.ExposedDropdownMenu` | materialThemeOverlay = @style/ThemeOverlay.Material3.TextInputEditText.OutlinedBox |
| `App.MaterialAlertDialog` | `app/src/main/res/values/themes.xml` | `MaterialAlertDialog.Material3` | buttonBarNegativeButtonStyle = @style/App.NegativeButtonStyle; buttonBarPositiveButtonStyle = @style/App.PositiveButtonStyle; materialAlertDialogTitleTextStyle = @style/App.MaterialAlertDialog.Title; materialAlertDialogTitlePanelStyle = @style/App.MaterialAlertDialog.TitlePanel |
| `App.MaterialAlertDialog.Title` | `app/src/main/res/values/themes.xml` | `MaterialAlertDialog.Material3.Title.Text` | android:gravity = center; android:textAlignment = center |
| `App.MaterialAlertDialog.TitlePanel` | `app/src/main/res/values/themes.xml` | `MaterialAlertDialog.Material3.Title.Panel` | android:gravity = center |
| `App.NegativeButtonStyle` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton.Dialog` | android:textColor = ?attr/colorAccent |
| `App.PositiveButtonStyle` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton.Dialog` | android:textColor = ?attr/colorAccent |
| `App.VoiceIdentityDialog` | `app/src/main/res/values/themes.xml` | `App.MaterialAlertDialog` |  |
| `AppButton.Destructive` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` |  |
| `AppButton.Destructive.DialogAction` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.42 |
| `AppButton.Destructive.Inline` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `AppButton.Destructive.Inline.Centered` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_gravity = center_horizontal |
| `AppButton.Destructive.Inline.Centered.BelowStatus` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/section_status_action_gap |
| `AppButton.Destructive.Inline.MemoryPair` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `AppButton.Destructive.Inline.SearchTestPair` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/search_test_action_pair_gap |
| `AppButton.Primary` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | shapeAppearanceOverlay = @style/ShapeAppearance.AppButton; android:textAppearance = @style/TextAppearance.App.Button; android:gravity = center |
| `AppButton.Primary.Dialog` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.6; layout_constraintStart_toStartOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent; layout_constraintBottom_toBottomOf = parent |
| `AppButton.Primary.DialogAction` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; layout_constraintWidth_default = percent; layout_constraintWidth_percent = 0.42 |
| `AppButton.Primary.Inline` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `AppButton.Primary.Inline.BookmarkSearch` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/bookmark_search_gap |
| `AppButton.Primary.Inline.Centered` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_gravity = center_horizontal |
| `AppButton.Primary.Inline.Centered.BelowDialogRow` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/dialog_action_line_gap |
| `AppButton.Primary.Inline.Centered.BelowIntro` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/screen_intro_action_gap |
| `AppButton.Primary.Inline.End` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_gravity = end |
| `AppButton.Primary.Inline.MemoryPair` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `AppButton.Primary.Inline.SearchTest` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/search_test_action_gap |
| `AppButton.Primary.Inline.Trailing` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginStart = 8dp |
| `AppButton.Primary.ModelRuleAccept` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/field_label_page_top_gap |
| `AppButton.Primary.ModelRuleChoose` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/model_rule_editor_control_gap |
| `AppButton.Primary.ModelRuleCurrentAdd` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = @dimen/tag_entry_action_gap |
| `AppButton.Primary.TagEntry` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:layout_marginStart = @dimen/tag_entry_action_gap; android:layout_marginTop = 0dp |
| `AppButton.Secondary` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` |  |
| `AssistantWindowAnimation` | `app/src/main/res/values/themes.xml` | `android:Animation` | android:windowEnterAnimation = @anim/assistant_entry; android:windowExitAnimation = @anim/assistant_exit; android:activityOpenEnterAnimation = @anim/assistant_entry; android:activityOpenExitAnimation = @anim/assistant_exit; android:activityCloseEnterAnimation = @anim/assistant_entry; android:activityCloseExitAnimation = @anim/assistant_exit; android:inAnimation = @anim/assistant_entry; android:outAnimation = @anim/assistant_exit; android:fragmentOpenEnterAnimation = @anim/assistant_entry; android:fragmentOpenExitAnimation = @anim/assistant_exit; android:fragmentCloseEnterAnimation = @anim/assistant_entry; android:fragmentCloseExitAnimation = @anim/assistant_exit |
| `AssistantWindowStyle` | `app/src/main/res/values/themes.xml` | `Widget.Design.BottomSheet.Modal` | android:background = @android:color/transparent |
| `AssistantWindowTheme` | `app/src/main/res/values/themes.xml` | `Theme.Design.BottomSheetDialog` | appFontFamily = @font/default_font; bottomSheetStyle = @style/AssistantWindowStyle; colorPrimary = @color/accent_500; colorOnPrimary = @color/white; colorSecondary = @color/accent_100; colorOnSecondary = @color/black; colorAccent = @color/accent_900; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border; android:windowAnimationStyle = @style/AssistantWindowAnimation; android:typeface = sans; android:fontFamily = ?attr/appFontFamily; android:backgroundDimAmount = 0.4; android:windowIsFloating = false |
| `Base.Theme.App` | `app/src/main/res/values/themes.xml` | `Theme.Material3.Dark.NoActionBar` | appMemoryFilterPanelWidthDivisor = 3; appCropScrimColor = @color/preserved_crop_scrim; appApiEndpointEditorActivityPreservedAppearance2 = 1; appApiEndpointEditorActivityPreservedAppearance3 = 180; appApiEndpointEditorActivityPreservedAppearance4 = 0; appApiEndpointEditorActivityPreservedAppearance5 = 0; appApiEndpointEditorActivityPreservedAppearance6 = 16; appChooseProviderActivityPreservedAppearance2 = 1; appChooseProviderActivityPreservedAppearance9 = 180; appChooseProviderActivityPreservedAppearance10 = 0; appChooseProviderActivityPreservedAppearance11 = 0; appChooseProviderActivityPreservedAppearance12 = 16; appChooseProviderActivityPreservedAppearance13 = 0; appChooseProviderActivityPreservedAppearance14 = 16; appChooseProviderActivityPreservedAppearance15 = 0; appChooseProviderActivityPreservedAppearance16 = 16; appLoreBooksListActivityPreservedAppearance9 = 1; appMemoryBackupRestoreActivityPreservedAppearance8 = 1; appCampaignDetailActivityPreservedAppearance2 = 1; appMemoryFilterPanelActivityPreservedAppearance4 = 1; appModelRuleTagsActivityPreservedAppearance2 = 8388611; appModelRuleTagsActivityPreservedAppearance3 = 1; appFavoriteModelListAdapterPreservedAppearance1 = 1; appFavoriteModelListAdapterPreservedAppearance2 = 1; appFavoriteModelListAdapterPreservedAppearance3 = 0.82; appFavoriteModelListAdapterPreservedAppearance4 = 0.82; appModelListAdapterPreservedAppearance1 = 0.82; appModelListAdapterPreservedAppearance2 = 0.82; appConversationModeSelectorPreservedAppearance5 = 0; appConversationModeSelectorPreservedAppearance6 = 8388627; appConversationModeSelectorPreservedAppearance7 = 0; appConversationModeSelectorPreservedAppearance8 = 16; appConversationModeSelectorPreservedAppearance9 = 17; appConversationIndexingIconPreservedAppearance1 = 0; appConversationPreviewSheetPreservedAppearance1 = 0.92; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3 = 1; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4 = 1; appChatsListFragmentPreservedAppearance1 = 0; appChangeUsernameDialogPreservedAppearance1 = 1; appChatExportDialogPreservedAppearance1 = 1; appEditChatTitleDialogPreservedAppearance1 = 1; appHintConfirmDialogPreservedAppearance1 = 1; appIncludeEditDialogPreservedAppearance1 = 1; appPromptVariantEditorPreservedAppearance1 = 0; appPromptVariantEditorPreservedAppearance2 = 1; appCropWindowFraction = 0.82; appCropCornerGuideFraction = 0.12; appParameterSectionHeaderPreservedAppearance1 = 16; appDrawerFontFamily = system-default; appSearchResultAdapterBoldTextStyle = 1; appDrawerRegularTextStyle = 0; appDrawerEmphasisTextStyle = 1; appActiveMemoriesActivityBoldTextStyle = 1; appRotationMajorTickHeight = 0.5; appRotationMinorTickHeight = 0.3; appRotationPointerTop = 0.15; appRotationPointerBottom = 0.85; appAppDropdownNormalTextStyle = 0; appAppDropdownBoldTextStyle = 1; appMemoryPossibleMatchReviewActivityBoldTextStyle = 1; appWorldDetailActivityBoldTextStyle = 1; appSelectedChatBackgroundColor = @color/accent_300; appAvatarEpicBackgroundColor = @color/tint_epic; appAvatarEpicForegroundColor = @color/gpt_icon_epic; appAvatarRedBackgroundColor = @color/tint_red; appAvatarRedForegroundColor = @color/gpt_icon_red; appAvatarYellowBackgroundColor = @color/tint_yellow; appAvatarYellowForegroundColor = @color/gpt_icon_yellow; appAvatarPurpleBackgroundColor = @color/tint_purple; appAvatarPurpleForegroundColor = @color/gpt_icon_purple; appAvatarGreenBackgroundColor = @color/tint_green; appAvatarGreenForegroundColor = @color/gpt_icon_green; appAvatarOrangeBackgroundColor = @color/tint_orange; appAvatarOrangeForegroundColor = @color/gpt_icon_orange; appAvatarBlueBackgroundColor = @color/tint_blue; appAvatarBlueForegroundColor = @color/gpt_icon_blue; appAvatarCyanBackgroundColor = @color/tint_cyan; appAvatarCyanForegroundColor = @color/gpt_icon_cyan; appCategoryMusicSampleColor = @color/tint_cat_music; appCategoryDevelopmentSampleColor = @color/tint_cat_development; appCategoryProductivitySampleColor = @color/tint_cat_productivity; appCategoryGamingSampleColor = @color/tint_cat_gaming; appCategoryEducationSampleColor = @color/tint_cat_education; appCategoryArtSampleColor = @color/tint_cat_art; appCategoryBusinessSampleColor = @color/tint_cat_business; appCropGuideColor = @color/white; appCardWordCountAlertColor = @color/card_count_alert; appTagChipBackgroundColor = @color/accent_100; appGalleryBadgeIconColor = @color/white; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1 = 1; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55 = 0.55; appPreservedChatListAdapterItemViewAlphaOpacity1 = 1; appPreservedLoreBookItemAdapterUiAlphaOpacity1p0 = 1.0; appPreservedLoreBookItemAdapterUiAlphaOpacity0p5 = 0.5; appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55 = 0.55; appPreservedMaterialAdapterColorDrawableAlphaOpacity150 = 150; appPreservedChooseProviderActivityAlphaOpacity0p3 = 0.3; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1 = 1; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5 = 0.5; appPreservedRotationDialViewAlphaOpacity160 = 160; appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1 = 1; appPreservedDedicatedModelRowsViewAllAlphaOpacity1 = 1; appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity0p38 = 0.38; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1 = 1; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5 = 0.5; appPreservedExperimentalModelBlockAlphaOpacity1 = 1; appPreservedExperimentalModelBlockAlphaOpacity0p5 = 0.5; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1 = 1; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity1 = 1; appModelSelectedTextColor = @color/accent_250; appAccentForegroundColor = @color/accent_900; appSwipeDeleteBackgroundColor = @color/delete_tint; appSwipeDeleteActiveBackgroundColor = @color/delete_tint_active; appDisabledIconColor = @color/disabled_icon; appDefaultPromptMarkerColor = @color/light_green; appLogErrorHighlightColor = @color/light_red; appSwipePinBackgroundColor = @color/pin_tint; appSwipePinActiveBackgroundColor = @color/pin_tint_active; appSelectedTileSubtitleColor = @color/text_subtitle_inv; appSelectedTileTitleColor = @color/text_title_inv; appTransparentColor = @color/transparent; appWindowBackgroundColor = @color/window_background; materialAlertDialogTheme = @style/ThemeOverlay.App.AlertDialog.Default; popupMenuStyle = @style/Widget.App.PopupMenu.Default; listPopupWindowStyle = @style/Widget.App.PopupMenu.List.Default; circularProgressIndicatorStyle = @style/Widget.App.ProgressCircular.Default; textInputStyle = @style/Widget.App.TextInput.Default; appBackdropColor = @color/black; appFieldAccentTextColor = @color/button; appErrorIndicatorColor = @color/error; appDecorativePanelBackgroundColor = @color/harmonized_blur_background; appDecorativeWashStartColor = @color/harmonized_blur_foreground1; appDecorativeWashEndColor = @color/harmonized_blur_foreground2; appTextMarkerColor = @color/marker; appMemorySearchHintColor = @color/memory_hint_soft; appDecorativeTextColor = @color/on_blur_monotone; appDecorativeSecondaryTextColor = @color/on_blur_monotone_secondary; appSuccessTextColor = @color/success; appPlainFieldTextColor = @color/text_field; appMaterialFieldTextColor = @color/text_hint; appDecorativeTintColor = @color/tint_on_blur_monotone; appWarningBackgroundColor = @color/warn_bg; appPageBackgroundColor = ?attr/colorSurface; appInputBackgroundColor = ?attr/colorSurfaceContainerHigh; appInputTextColor = ?attr/appTextColor; appUserMessageBackgroundColor = ?attr/colorPrimary; appUserMessageTextColor = ?attr/colorSurface; appAssistantMessageBackgroundColor = ?attr/colorSurfaceContainerHigh; appAssistantMessageTextColor = ?attr/colorPrimary; appFontFamily = @font/default_font; appUsageModelBackgroundColor = ?attr/colorPrimaryContainer; appUsageModelTextColor = ?attr/colorOnPrimaryContainer; appUsageProviderBackgroundColor = ?attr/colorSurfaceContainerHigh; colorPrimary = @color/accent_900; colorOnPrimary = @color/window_background; colorSecondary = @color/accent_900; colorOnSecondary = @color/window_background; colorAccent = @color/accent_900; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border; android:windowContentTransitions = true; android:statusBarColor = @color/window_background; android:windowLightStatusBar = false; android:navigationBarColor = @color/window_background; android:windowBackground = @color/window_background; android:typeface = sans; android:fontFamily = ?attr/appFontFamily; bottomSheetDialogTheme = @style/ThemeOverlay.App.BottomSheetDialog; materialButtonStyle = @style/App.Button; linearProgressIndicatorStyle = @style/Widget.App.ProgressBar; appChatLaunchShadowColor = @color/shadow; appSummarizerBadgeAlertTextColor = @color/light_red; appChatReadbackActiveIconColor = @color/mic_listening_green; appChatActionIconFallbackColor = @color/text; appChatThemeColorFallbackColor = @color/text; appChatBuiltinAvatarTintColor = @color/accent_900; appVoicePreviewLoadingColor = @color/mic_listening_green; appTtsManagerChartRowGravity = 48; appTtsManagerRemoveCellTextStyle = 1; appSttVocabularyRemoveDialogOrientation = 1; appTtsModelPickerEmptyGravity = 17; appVoiceBrowserFilterRowOrientation = 0; appVoiceBrowserFilterSpacerWeight = 1; appChatTopBarRestoredOpacity = 1; appChatVersionPickerOrientation = 1; appChatVersionPickerItemGravity = 17; appChatMessageMetaOpacity = 0.7; appChatMessageSwipeRestoredOpacity = 1 |
| `BottomNavigationView.ActiveIndicator` | `app/src/main/res/values/themes.xml` | `Widget.Material3.BottomNavigationView.ActiveIndicator` | android:color = ?attr/colorAccent |
| `ShapeAppearance.App.Button` | `app/src/main/res/values/themes.xml` | `` | cornerFamily = rounded; cornerSize = 4dp |
| `ShapeAppearance.AppButton` | `app/src/main/res/values/themes.xml` | `` | cornerFamily = rounded; cornerSize = @dimen/button_corner_radius |
| `TextAppearance.App.BackupStatus.Failed` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorError; android:textStyle = bold |
| `TextAppearance.App.Body` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body |
| `TextAppearance.App.BodyMedium` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body_medium |
| `TextAppearance.App.BodySmall` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_body_small |
| `TextAppearance.App.Button` | `app/src/main/res/values/themes.xml` | `TextAppearance.Material3.LabelLarge` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily |
| `TextAppearance.App.Caption` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_caption |
| `TextAppearance.App.ListTitle` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = ?attr/appFontFamily; fontFamily = ?attr/appFontFamily; android:textSize = @dimen/typography_list_title |
| `TextAppearance.App.PickList.Selected` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorOnPrimary |
| `TextAppearance.App.PickList.Unselected` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appRowTitleColor |
| `TextAppearance.App.SourceLine.Label` | `app/src/main/res/values/themes.xml` | `` | android:textStyle = bold |
| `Theme.Anim.Fade.Material` | `app/src/main/res/values/themes.xml` | `@style/Theme.AppCompat` | android:windowEnterAnimation = @anim/fade_in; android:windowExitAnimation = @anim/fade_out; android:activityOpenEnterAnimation = @anim/fade_in; android:activityOpenExitAnimation = @anim/fade_out; android:activityCloseEnterAnimation = @anim/fade_in; android:activityCloseExitAnimation = @anim/fade_out |
| `Theme.Anim.Material` | `app/src/main/res/values/themes.xml` | `@style/Theme.Material3.Dark.NoActionBar` | android:activityOpenEnterAnimation = @anim/mtrl_activity_open_enter; android:activityOpenExitAnimation = @anim/mtrl_activity_open_exit; android:activityCloseEnterAnimation = @anim/mtrl_activity_close_enter; android:activityCloseExitAnimation = @anim/mtrl_activity_close_exit |
| `Theme.App` | `app/src/main/res/values-v31/themes.xml` | `Base.Theme.App` | android:windowSplashScreenBackground = @color/window_background; android:windowSplashScreenAnimatedIcon = @drawable/ic_launcher_foreground; android:windowSplashScreenAnimationDuration = @integer/splash_animation_duration_ms; android:windowSplashScreenIconBackgroundColor = @android:color/transparent |
| `Theme.App` | `app/src/main/res/values/themes.xml` | `Base.Theme.App` |  |
| `Theme.Preview` | `app/src/main/res/values/themes.xml` | `Theme.App` | android:windowBackground = @color/transparent; android:windowNoTitle = true; android:windowIsTranslucent = true; android:windowContentTransitions = true; android:windowDrawsSystemBarBackgrounds = true; android:statusBarColor = @color/transparent |
| `Theme.Transparent` | `app/src/main/res/values/themes.xml` | `Theme.App` | android:windowBackground = @color/shadow; android:windowNoTitle = true; android:windowIsTranslucent = true; android:windowContentTransitions = true; android:windowDrawsSystemBarBackgrounds = true; android:statusBarColor = @color/shadow |
| `ThemeOverlay.App.AlertDialog.Default` | `app/src/main/res/values/themes.xml` | `ThemeOverlay.Material3.MaterialAlertDialog` |  |
| `ThemeOverlay.App.BottomSheetDialog` | `app/src/main/res/values/themes.xml` | `ThemeOverlay.Material3.BottomSheetDialog` | android:navigationBarColor = @android:color/transparent; android:statusBarColor = @android:color/transparent |
| `ThemeOverlay.App.Snackbar.Error` | `app/src/main/res/values/themes.xml` | `` | snackbarTextViewStyle = @style/Widget.App.Snackbar.Error.Text |
| `ThemeOverlay.Phosphor.Base` | `app/src/main/res/values/themes.xml` | `` | appMemoryFilterPanelWidthDivisor = 3; appCropScrimColor = @color/preserved_crop_scrim; appApiEndpointEditorActivityPreservedAppearance2 = 1; appApiEndpointEditorActivityPreservedAppearance3 = 180; appApiEndpointEditorActivityPreservedAppearance4 = 0; appApiEndpointEditorActivityPreservedAppearance5 = 0; appApiEndpointEditorActivityPreservedAppearance6 = 16; appChooseProviderActivityPreservedAppearance2 = 1; appChooseProviderActivityPreservedAppearance9 = 180; appChooseProviderActivityPreservedAppearance10 = 0; appChooseProviderActivityPreservedAppearance11 = 0; appChooseProviderActivityPreservedAppearance12 = 16; appChooseProviderActivityPreservedAppearance13 = 0; appChooseProviderActivityPreservedAppearance14 = 16; appChooseProviderActivityPreservedAppearance15 = 0; appChooseProviderActivityPreservedAppearance16 = 16; appLoreBooksListActivityPreservedAppearance9 = 1; appMemoryBackupRestoreActivityPreservedAppearance8 = 1; appCampaignDetailActivityPreservedAppearance2 = 1; appMemoryFilterPanelActivityPreservedAppearance4 = 1; appModelRuleTagsActivityPreservedAppearance2 = 8388611; appModelRuleTagsActivityPreservedAppearance3 = 1; appFavoriteModelListAdapterPreservedAppearance1 = 1; appFavoriteModelListAdapterPreservedAppearance2 = 1; appFavoriteModelListAdapterPreservedAppearance3 = 0.82; appFavoriteModelListAdapterPreservedAppearance4 = 0.82; appModelListAdapterPreservedAppearance1 = 0.82; appModelListAdapterPreservedAppearance2 = 0.82; appConversationModeSelectorPreservedAppearance5 = 0; appConversationModeSelectorPreservedAppearance6 = 8388627; appConversationModeSelectorPreservedAppearance7 = 0; appConversationModeSelectorPreservedAppearance8 = 16; appConversationModeSelectorPreservedAppearance9 = 17; appConversationIndexingIconPreservedAppearance1 = 0; appConversationPreviewSheetPreservedAppearance1 = 0.92; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3 = 1; appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4 = 1; appChatsListFragmentPreservedAppearance1 = 0; appChangeUsernameDialogPreservedAppearance1 = 1; appChatExportDialogPreservedAppearance1 = 1; appEditChatTitleDialogPreservedAppearance1 = 1; appHintConfirmDialogPreservedAppearance1 = 1; appIncludeEditDialogPreservedAppearance1 = 1; appPromptVariantEditorPreservedAppearance1 = 0; appPromptVariantEditorPreservedAppearance2 = 1; appCropWindowFraction = 0.82; appCropCornerGuideFraction = 0.12; appParameterSectionHeaderPreservedAppearance1 = 16; appDrawerFontFamily = system-default; appSearchResultAdapterBoldTextStyle = 1; appDrawerRegularTextStyle = 0; appDrawerEmphasisTextStyle = 1; appActiveMemoriesActivityBoldTextStyle = 1; appRotationMajorTickHeight = 0.5; appRotationMinorTickHeight = 0.3; appRotationPointerTop = 0.15; appRotationPointerBottom = 0.85; appAppDropdownNormalTextStyle = 0; appAppDropdownBoldTextStyle = 1; appMemoryPossibleMatchReviewActivityBoldTextStyle = 1; appWorldDetailActivityBoldTextStyle = 1; appSelectedChatBackgroundColor = @color/accent_300; appAvatarEpicBackgroundColor = @color/tint_epic; appAvatarEpicForegroundColor = @color/gpt_icon_epic; appAvatarRedBackgroundColor = @color/tint_red; appAvatarRedForegroundColor = @color/gpt_icon_red; appAvatarYellowBackgroundColor = @color/tint_yellow; appAvatarYellowForegroundColor = @color/gpt_icon_yellow; appAvatarPurpleBackgroundColor = @color/tint_purple; appAvatarPurpleForegroundColor = @color/gpt_icon_purple; appAvatarGreenBackgroundColor = @color/tint_green; appAvatarGreenForegroundColor = @color/gpt_icon_green; appAvatarOrangeBackgroundColor = @color/tint_orange; appAvatarOrangeForegroundColor = @color/gpt_icon_orange; appAvatarBlueBackgroundColor = @color/tint_blue; appAvatarBlueForegroundColor = @color/gpt_icon_blue; appAvatarCyanBackgroundColor = @color/tint_cyan; appAvatarCyanForegroundColor = @color/gpt_icon_cyan; appCategoryMusicSampleColor = @color/tint_cat_music; appCategoryDevelopmentSampleColor = @color/tint_cat_development; appCategoryProductivitySampleColor = @color/tint_cat_productivity; appCategoryGamingSampleColor = @color/tint_cat_gaming; appCategoryEducationSampleColor = @color/tint_cat_education; appCategoryArtSampleColor = @color/tint_cat_art; appCategoryBusinessSampleColor = @color/tint_cat_business; appCropGuideColor = @color/white; appCardWordCountAlertColor = @color/card_count_alert; appTagChipBackgroundColor = @color/accent_100; appGalleryBadgeIconColor = @color/white; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1 = 1; appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55 = 0.55; appPreservedChatListAdapterItemViewAlphaOpacity1 = 1; appPreservedLoreBookItemAdapterUiAlphaOpacity1p0 = 1.0; appPreservedLoreBookItemAdapterUiAlphaOpacity0p5 = 0.5; appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55 = 0.55; appPreservedMaterialAdapterColorDrawableAlphaOpacity150 = 150; appPreservedChooseProviderActivityAlphaOpacity0p3 = 0.3; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1 = 1; appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5 = 0.5; appPreservedRotationDialViewAlphaOpacity160 = 160; appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1 = 1; appPreservedDedicatedModelRowsViewAllAlphaOpacity1 = 1; appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity1 = 1; appPreservedAppDropdownTextViewAlphaOpacity0p38 = 0.38; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1 = 1; appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5 = 0.5; appPreservedExperimentalModelBlockAlphaOpacity1 = 1; appPreservedExperimentalModelBlockAlphaOpacity0p5 = 0.5; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1 = 1; appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6 = 0.6; appPreservedProfileImageGalleryAdapterRootAlphaOpacity1 = 1; appModelSelectedTextColor = @color/accent_250; appAccentForegroundColor = @color/accent_900; appSwipeDeleteBackgroundColor = @color/delete_tint; appSwipeDeleteActiveBackgroundColor = @color/delete_tint_active; appDisabledIconColor = @color/disabled_icon; appDefaultPromptMarkerColor = @color/light_green; appLogErrorHighlightColor = @color/light_red; appSwipePinBackgroundColor = @color/pin_tint; appSwipePinActiveBackgroundColor = @color/pin_tint_active; appSelectedTileSubtitleColor = @color/text_subtitle_inv; appSelectedTileTitleColor = @color/text_title_inv; appTransparentColor = @color/transparent; appWindowBackgroundColor = @color/window_background; appBackdropColor = @color/black; appFieldAccentTextColor = @color/button; appErrorIndicatorColor = @color/error; appDecorativePanelBackgroundColor = @color/harmonized_blur_background; appDecorativeWashStartColor = @color/harmonized_blur_foreground1; appDecorativeWashEndColor = @color/harmonized_blur_foreground2; appTextMarkerColor = @color/marker; appMemorySearchHintColor = @color/memory_hint_soft; appDecorativeTextColor = @color/on_blur_monotone; appDecorativeSecondaryTextColor = @color/on_blur_monotone_secondary; appSuccessTextColor = @color/success; appPlainFieldTextColor = @color/text_field; appMaterialFieldTextColor = @color/text_hint; appDecorativeTintColor = @color/tint_on_blur_monotone; appWarningBackgroundColor = @color/warn_bg; appPageBackgroundColor = ?attr/colorSurface; appInputBackgroundColor = ?attr/colorSurfaceContainerHigh; appInputTextColor = ?attr/appTextColor; appUserMessageBackgroundColor = ?attr/colorPrimary; appUserMessageTextColor = ?attr/colorSurface; appAssistantMessageBackgroundColor = ?attr/colorSurfaceContainerHigh; appAssistantMessageTextColor = ?attr/colorPrimary; appFontFamily = @font/default_font; appUsageModelBackgroundColor = ?attr/colorPrimaryContainer; appUsageModelTextColor = ?attr/colorOnPrimaryContainer; appUsageProviderBackgroundColor = ?attr/colorSurfaceContainerHigh; appRowTitleColor = @color/text; appRowSubtitleColor = @color/text_subtitle; appTextColor = @color/text; appSubtleTextColor = @color/text_subtitle; appTitleTextColor = @color/text_title; appDropdownBorderColor = @color/dropdown_border; appDropdownBackgroundColor = @color/window_background; appDropdownTextColor = @color/text; appDropdownLabelColor = ?attr/colorPrimary; appDropdownDisabledTextColor = @color/text_subtitle; appDropdownDisabledBorderColor = @color/dropdown_disabled_border; appChatLaunchShadowColor = @color/shadow; appSummarizerBadgeAlertTextColor = @color/light_red; appChatReadbackActiveIconColor = @color/mic_listening_green; appChatActionIconFallbackColor = @color/text; appChatThemeColorFallbackColor = @color/text; appChatBuiltinAvatarTintColor = @color/accent_900; appVoicePreviewLoadingColor = @color/mic_listening_green; appTtsManagerChartRowGravity = 48; appTtsManagerRemoveCellTextStyle = 1; appSttVocabularyRemoveDialogOrientation = 1; appTtsModelPickerEmptyGravity = 17; appVoiceBrowserFilterRowOrientation = 0; appVoiceBrowserFilterSpacerWeight = 1; appChatTopBarRestoredOpacity = 1; appChatVersionPickerOrientation = 1; appChatVersionPickerItemGravity = 17; appChatMessageMetaOpacity = 0.7; appChatMessageSwipeRestoredOpacity = 1 |
| `ThemeOverlay.Phosphor.Violet` | `app/src/main/res/values/themes.xml` | `ThemeOverlay.Phosphor.Base` |  |
| `UI.Fade` | `app/src/main/res/values/themes.xml` | `Theme.App` | android:windowAnimationStyle = @style/Theme.Anim.Fade.Material |
| `UI.Material` | `app/src/main/res/values-v33/themes.xml` | `Theme.App` | android:windowAnimationStyle = @style/Theme.Anim.Material |
| `UI.Material` | `app/src/main/res/values/themes.xml` | `Theme.App` | android:windowAnimationStyle = @style/Theme.Anim.Fade.Material |
| `Widget.App.ActionBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.BackButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginStart = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; android:contentDescription = @string/go_back; android:src = @drawable/ic_back; android:tooltipText = @string/go_back; srcCompat = @drawable/ic_back; layout_constraintBottom_toBottomOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.ChainedButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; layout_constraintBottom_toBottomOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.ChainedButton.Plain` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/save_icon_tint |
| `Widget.App.ActionBar.ChainedButton.Primary` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar.ChainedButton` | android:tint = ?attr/colorPrimary |
| `Widget.App.ActionBar.CloseButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; android:contentDescription = @string/btn_close; android:src = @drawable/ic_close; android:tooltipText = @string/btn_close; srcCompat = @drawable/ic_close; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.SaveButton` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar.SecondaryButton` | android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/save_icon_tint |
| `Widget.App.ActionBar.SearchPanel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; android:orientation = vertical; android:paddingStart = @dimen/header_search_panel_padding_horizontal; android:paddingEnd = @dimen/header_search_panel_padding_horizontal; android:paddingBottom = @dimen/header_search_panel_padding_bottom; android:visibility = gone; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.ActionBar.SecondaryButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:layout_marginEnd = 8dp; android:layout_marginTop = 8dp; android:layout_marginBottom = 8dp; android:background = @drawable/btn_accent_icon_large_100; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.Title` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_centered_inset; android:gravity = center; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.ActionBar.Title.BeforeAction` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_back_gap; android:gravity = center; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent; layout_constraintBottom_toBottomOf = parent |
| `Widget.App.ActionBar.Title.BeforeAction.Compact` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar.Title.BeforeAction` | android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.Compact` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar.Title` | android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.LeftAligned` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_panel_start_inset; android:layout_marginEnd = @dimen/header_title_back_gap; android:textSize = @dimen/header_title_compact_size; android:autoSizeMaxTextSize = @dimen/header_title_compact_size; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toStartOf = @+id/btn_close; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ActionBar.Title.NearBack` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_back_gap; layout_constraintBottom_toBottomOf = parent; layout_constraintHorizontal_bias = 0.0; layout_constraintStart_toEndOf = @+id/btn_back; layout_constraintTop_toTopOf = parent |
| `Widget.App.Bookmark.Action` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/bookmark_action_size; android:layout_height = @dimen/bookmark_action_size; android:padding = @dimen/bookmark_action_padding; android:scaleType = fitCenter; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/appTextColor |
| `Widget.App.Bookmark.Counter` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_counter_text_size; android:minHeight = @dimen/bookmark_action_size; android:paddingStart = @dimen/bookmark_counter_padding_horizontal; android:paddingEnd = @dimen/bookmark_counter_padding_horizontal; android:background = ?attr/selectableItemBackground; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Bookmark.Panel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/bookmark_panel_side_padding; android:paddingEnd = @dimen/bookmark_panel_side_padding; android:background = ?attr/colorSurface |
| `Widget.App.Bookmark.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = @dimen/bookmark_action_size |
| `Widget.App.Bookmark.SearchBox` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_marginTop = 0dp; android:padding = 0dp; android:minHeight = @dimen/bookmark_action_size |
| `Widget.App.Bookmark.SearchField` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:minHeight = @dimen/bookmark_action_size; android:background = @android:color/transparent; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/bookmark_counter_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Bookmark.SearchIcon` | `app/src/main/res/values/themes.xml` | `Widget.App.Bookmark.Action` | android:background = @android:color/transparent; android:tint = ?attr/appSubtleTextColor; android:importantForAccessibility = no |
| `Widget.App.Bookmark.SpeakerMarker` | `app/src/main/res/values/themes.xml` | `` | android:drawablePadding = @dimen/bookmark_marker_gap |
| `Widget.App.BookmarkDetails.Content` | `app/src/main/res/values/themes.xml` | `Widget.App.Dialog.Content` | android:paddingTop = @dimen/bookmark_details_content_padding_top |
| `Widget.App.BookmarkDetails.Frame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.BookmarkDetails.NotesField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:inputType = textCapSentences&#124;textMultiLine; android:gravity = top&#124;start; android:minLines = @integer/bookmark_details_notes_lines; android:maxLines = @integer/bookmark_details_notes_lines; android:scrollbars = vertical; android:isScrollContainer = true; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.BookmarkDetails.TitleField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:inputType = textCapSentences; android:singleLine = true; android:maxLines = 1; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Cell` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:ellipsize = end; android:maxLines = 1; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chart_cell_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Cell.Favorite` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:textColor = ?attr/appTitleTextColor |
| `Widget.App.Chart.HeaderCell` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:ellipsize = end; android:maxLines = 1; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chart_cell_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chart.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.Chart.RowMenu` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/provider_chart_menu_padding; android:scaleType = fitCenter; android:src = @drawable/ic_more_vert; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Chat.ActionMenu.Card` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = match_parent; cardBackgroundColor = @color/transparent; cardCornerRadius = 24dp; strokeWidth = 0dp |
| `Widget.App.Chat.ActionMenu.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:orientation = vertical; android:paddingVertical = 6dp |
| `Widget.App.Chat.ActionMenu.Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 12dp; android:importantForAccessibility = no; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ActionMenu.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:paddingEnd = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_action_menu_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ActionMenu.Popup` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 12dp; android:layout_marginBottom = 12dp; android:elevation = 12dp; android:orientation = vertical |
| `Widget.App.Chat.ActionMenu.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = 48dp; android:orientation = horizontal; android:paddingHorizontal = 16dp |
| `Widget.App.Chat.ActionMenu.Surface` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; blurOverlayColor = @color/blur_background |
| `Widget.App.Chat.ActivityPopover` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/chat_activity_popover_margin_start; android:layout_marginEnd = @dimen/chat_activity_popover_margin_end; android:layout_marginTop = @dimen/chat_activity_popover_margin_top; android:paddingStart = @dimen/chat_activity_popover_padding_horizontal; android:paddingEnd = @dimen/chat_activity_popover_padding_horizontal; android:paddingTop = @dimen/chat_activity_popover_padding_vertical; android:paddingBottom = @dimen/chat_activity_popover_padding_vertical; android:background = @drawable/bg_chat_activity_popover; android:elevation = @dimen/chat_activity_popover_elevation; android:orientation = vertical; android:divider = @drawable/divider_chat_activity_popover; android:showDividers = middle |
| `Widget.App.Chat.ActivityPopover.Holder` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingBottom = @dimen/chat_activity_popover_elevation |
| `Widget.App.Chat.ActivityPopover.Line` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center; android:textAlignment = center; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/chat_activity_popover_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ActivityPopover.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.Chat.ActivityPopover.Row.Action` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/chat_activity_popover_row_gap |
| `Widget.App.Chat.ActivityPopover.Row.Text` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:gravity = start&#124;center_vertical; android:textAlignment = viewStart; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/chat_activity_popover_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.CompactionMarker` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_width = 0dp; android:gravity = center; android:paddingTop = 12dp; android:paddingBottom = 12dp |
| `Widget.App.Chat.ComposerAction` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = @color/transparent; android:scaleType = center; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ComposerAction.Includes` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:background = @drawable/bg_chat_composer_includes_action |
| `Widget.App.Chat.ComposerContentToggle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = @color/transparent; android:scaleType = center; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.ComposerHost` | `app/src/main/res/values/themes.xml` | `` | android:background = @color/transparent |
| `Widget.App.Chat.ComposerInput` | `app/src/main/res/values/themes.xml` | `` | android:background = @android:color/transparent; android:gravity = top&#124;start; android:paddingLeft = @dimen/chat_composer_input_padding_horizontal; android:paddingRight = @dimen/chat_composer_input_padding_horizontal; android:paddingTop = @dimen/chat_composer_input_padding_vertical; android:paddingBottom = @dimen/chat_composer_input_padding_vertical; android:textColor = ?attr/appInputTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/typography_body; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.ComposerSurface` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_input_surface |
| `Widget.App.Chat.HeaderAction` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/chat_header_action_size; android:layout_height = @dimen/chat_header_action_size; android:layout_marginEnd = @dimen/chat_header_action_gap; android:background = @drawable/btn_chat_header_action; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.HeaderAction.Activity` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = 0dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/appTitleTextColor |
| `Widget.App.Chat.HeaderAction.Leading` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = 0dp |
| `Widget.App.Chat.HeaderBadge` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/chat_header_badge_size; android:layout_height = @dimen/chat_header_badge_size; android:background = @drawable/bg_summarizer_badge; android:gravity = center; android:textColor = ?attr/colorOnPrimary; android:textSize = @dimen/chat_header_badge_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.HeaderBar` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_chat_header |
| `Widget.App.Chat.HeaderTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/chat_header_title_height; android:layout_marginStart = @dimen/chat_header_action_gap; android:layout_marginEnd = @dimen/chat_header_action_gap; android:background = @drawable/bg_chat_header; android:ellipsize = end; android:gravity = center_vertical; android:singleLine = true; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/chat_header_title_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.JumpButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/chat_jump_rail_width; android:layout_height = @dimen/chat_jump_button_height; android:scaleType = center; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = @color/chat_jump_tint |
| `Widget.App.Chat.JumpButton.Bottom` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_gravity = bottom; android:layout_marginBottom = @dimen/chat_jump_bottom_gap |
| `Widget.App.Chat.JumpButton.Top` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_gravity = top; android:layout_marginTop = @dimen/chat_jump_edge_gap |
| `Widget.App.Chat.JumpRail` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = match_parent; android:elevation = @dimen/chat_jump_rail_elevation |
| `Widget.App.Chat.MessageAction` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/chat_message_action_size; android:layout_height = @dimen/chat_message_action_size; android:layout_marginStart = @dimen/chat_message_action_gap; android:background = @android:color/transparent; android:descendantFocusability = blocksDescendants |
| `Widget.App.Chat.SelectionBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/chat_selection_bar_margin_horizontal; android:layout_marginEnd = @dimen/chat_selection_bar_margin_horizontal; android:layout_marginTop = @dimen/chat_selection_bar_margin_top; android:paddingStart = @dimen/chat_selection_bar_padding_start; android:paddingEnd = @dimen/chat_selection_bar_padding_end; android:paddingTop = @dimen/chat_selection_bar_padding_vertical; android:paddingBottom = @dimen/chat_selection_bar_padding_vertical; android:background = @drawable/bg_chat_header_rounded |
| `Widget.App.Chat.SelectionBar.Action` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginEnd = @dimen/chat_selection_action_gap; android:tint = @color/chat_selection_action_tint |
| `Widget.App.Chat.SelectionBar.Count` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/chat_selection_count_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.SelectionBar.Hint` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/chat_selection_hint_margin_top |
| `Widget.App.Chat.SummaryMarker` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:gravity = center; android:paddingTop = 12dp; android:paddingBottom = 12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_summary_marker_text_size; android:textStyle = normal; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.Thinking.Body` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_thinking_body_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Chat.Thinking.Chevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 18dp; android:layout_height = 18dp; android:layout_marginStart = 4dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Chat.Thinking.Container` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginBottom = 6dp; android:orientation = vertical |
| `Widget.App.Chat.Thinking.Header` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center_vertical; android:minHeight = 32dp; android:orientation = horizontal |
| `Widget.App.Chat.Thinking.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_thinking_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatBookmarks.Entry` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingBottom = @dimen/chat_bookmarks_entry_gap |
| `Widget.App.ChatBookmarks.Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/bookmark_icon_size; android:layout_height = @dimen/bookmark_icon_size; android:layout_marginEnd = @dimen/chat_bookmarks_row_gap; android:tint = ?attr/appTextColor; android:importantForAccessibility = no |
| `Widget.App.ChatBookmarks.List` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/chat_bookmarks_side_padding; android:paddingEnd = @dimen/chat_bookmarks_side_padding; android:paddingTop = @dimen/chat_bookmarks_entry_gap |
| `Widget.App.ChatBookmarks.NotesField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/chat_bookmarks_row_gap; android:inputType = textCapSentences&#124;textMultiLine; android:gravity = top&#124;start; android:minLines = @integer/chat_bookmarks_notes_min_lines; android:textColor = ?attr/appTextColor; android:textSize = @dimen/bookmark_details_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatBookmarks.Page` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:background = ?android:attr/colorBackground; android:clickable = true; android:focusable = true; android:elevation = @dimen/chat_bookmarks_page_elevation |
| `Widget.App.ChatBookmarks.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.ChatBookmarks.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:fillViewport = true |
| `Widget.App.ChatBookmarks.TitleField` | `app/src/main/res/values/themes.xml` | `Widget.App.BookmarkDetails.TitleField` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.ChatOutline.ChatTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:gravity = center_horizontal; android:textAlignment = center |
| `Widget.App.ChatOutline.Field` | `app/src/main/res/values/themes.xml` | `Widget.App.VersionTabs.Field` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_outline_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ChatOutline.ScanProgress` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:layout_marginTop = @dimen/chat_outline_scan_progress_gap; android:gravity = center_horizontal; android:textAlignment = center |
| `Widget.App.ChatOutline.StatusSpinner` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator.ExtraSmall` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginEnd = @dimen/chat_outline_status_spinner_gap; android:indeterminate = true |
| `Widget.App.ChatOutline.Text` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:padding = @dimen/version_tab_field_padding; android:textColor = ?attr/appTextColor; android:textSize = @dimen/chat_outline_text_size; android:textIsSelectable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.CheckBox` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CompoundButton.CheckBox` | android:minHeight = 40dp; android:paddingVertical = 4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/check_option_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/check_option_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.CheckOption.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingVertical = 6dp |
| `Widget.App.CheckOption.Row.Dialog` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:paddingHorizontal = 24dp; android:paddingBottom = 8dp |
| `Widget.App.Chip.Group` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/tag_entry_chip_gap |
| `Widget.App.Chip.Removable` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Chip.Input` | android:layout_width = wrap_content; android:layout_height = wrap_content; chipMinHeight = 40dp; chipStartPadding = 8dp; chipEndPadding = 8dp; textStartPadding = 4dp; textEndPadding = 4dp |
| `Widget.App.CompactActionPopup` | `app/src/main/res/values/themes.xml` | `` | android:popupBackground = ?attr/colorSurfaceContainerHigh |
| `Widget.App.CompanionEditor.LinkedFieldRow` | `app/src/main/res/values/themes.xml` | `Widget.App.Page.ControlRow` | android:layout_width = 0dp; android:layout_marginTop = @dimen/companion_editor_linked_field_top_gap; android:layout_marginStart = @dimen/companion_editor_field_inset; android:layout_marginEnd = @dimen/companion_editor_field_inset |
| `Widget.App.CompanionEditor.LoreBookAction` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginEnd = @dimen/companion_lorebook_action_gap |
| `Widget.App.CompanionEditor.LoreBookCard` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginBottom = @dimen/companion_lorebook_card_gap; android:background = @drawable/bg_quick_settings_segment_standalone; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal; android:paddingEnd = @dimen/companion_lorebook_card_padding_end; android:paddingTop = @dimen/companion_lorebook_card_padding_vertical; android:paddingBottom = @dimen/companion_lorebook_card_padding_vertical |
| `Widget.App.CompanionEditor.LoreBookDetails` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_width = 0dp; android:layout_marginTop = @dimen/companion_lorebook_details_gap; android:layout_marginEnd = @dimen/companion_lorebook_text_action_gap |
| `Widget.App.CompanionEditor.LoreBookName` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = 0dp; android:layout_marginEnd = @dimen/companion_lorebook_text_action_gap; android:ellipsize = end; android:lines = 1; android:textColor = ?attr/appTextColor; android:textStyle = bold |
| `Widget.App.ConversationModeSelector` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = @dimen/conversation_mode_selector_height; android:layout_gravity = center_horizontal |
| `Widget.App.Dialog.Actions` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/dialog_actions_padding_horizontal; android:paddingEnd = @dimen/dialog_actions_padding_horizontal; android:paddingTop = @dimen/dialog_actions_padding_top; android:paddingBottom = @dimen/dialog_actions_padding_bottom |
| `Widget.App.Dialog.Actions.EndRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content |
| `Widget.App.Dialog.Actions.EndRowFlow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; flow_wrapMode = chain; flow_horizontalStyle = packed; flow_horizontalBias = 1; flow_firstHorizontalBias = 1; flow_lastHorizontalBias = 1; flow_horizontalGap = @dimen/dialog_action_gap; flow_verticalGap = @dimen/dialog_action_line_gap; layout_constraintStart_toStartOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.Dialog.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/dialog_content_padding_horizontal; android:paddingEnd = @dimen/dialog_content_padding_horizontal |
| `Widget.App.Dialog.DropdownLine` | `app/src/main/res/values/themes.xml` | `Widget.App.Dialog.Content` | android:orientation = horizontal; android:gravity = center_vertical; android:paddingTop = @dimen/dialog_dropdown_line_gap |
| `Widget.App.DrawerBottomAction` | `app/src/main/res/values/themes.xml` | `Widget.App.FlatChatRow.Title` | android:layout_width = 0dp; android:layout_height = match_parent; android:layout_weight = 1; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:gravity = center; android:maxLines = 1; android:paddingStart = 4dp; android:paddingEnd = 4dp |
| `Widget.App.DrawerSurface` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurface |
| `Widget.App.Dropdown.CanonicalLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appDropdownLabelColor; android:textSize = @dimen/dropdown_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.CanonicalValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = 40dp; android:background = @drawable/bg_dropdown_closed; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down; android:drawableTint = @color/dropdown_text; android:drawablePadding = 6dp; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = 12dp; android:paddingEnd = 8dp; android:textColor = @color/dropdown_text; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.CanonicalValue.Fill` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Dropdown.CanonicalValue.Trailing` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginStart = 16dp |
| `Widget.App.Dropdown.CanonicalValue.Trailing.Fill` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Dropdown.GalleryFilter` | `app/src/main/res/values/themes.xml` | `App.ExposedTextField` | boxBackgroundColor = ?attr/appDropdownBackgroundColor; boxCornerRadiusBottomEnd = 5dp; boxCornerRadiusBottomStart = 5dp; boxCornerRadiusTopEnd = 5dp; boxCornerRadiusTopStart = 5dp; boxStrokeColor = @color/gallery_dropdown_stroke; boxStrokeWidth = 1dp; boxStrokeWidthFocused = 1dp; endIconDrawable = @drawable/ic_chevron_down; endIconTint = @color/dropdown_text; hintTextColor = ?attr/appDropdownLabelColor; android:textColorHint = ?attr/appDropdownLabelColor |
| `Widget.App.Dropdown.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/dropdown_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.Option` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = 40dp; android:background = ?attr/appDropdownBackgroundColor; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = 12dp; android:paddingEnd = 38dp; android:textColor = ?attr/appDropdownTextColor; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.StaticValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:layout_marginStart = 16dp; android:ellipsize = end; android:maxLines = 1; android:textColor = ?attr/appTextColor; android:textSize = @dimen/dropdown_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Dropdown.StaticValue.Wrap` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_width = wrap_content; android:layout_weight = 0 |
| `Widget.App.Dropdown.TrailingGear` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/dropdown_trailing_gear_gap; android:layout_marginEnd = 0dp; android:src = @drawable/ic_settings |
| `Widget.App.Dropdown.Value` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_arrow_drop_down; android:drawableTint = ?attr/appTextColor; android:drawablePadding = 2dp; android:ellipsize = end; android:maxLines = 1; android:paddingVertical = 6dp; android:paddingStart = 4dp; android:textColor = ?attr/appTextColor |
| `Widget.App.ErrorReport.Body` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/error_report_body_padding_top |
| `Widget.App.ErrorReport.Details` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/error_report_details_padding_top; android:textIsSelectable = true |
| `Widget.App.ErrorReport.Heading` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:paddingTop = @dimen/error_report_heading_padding_top |
| `Widget.App.ExperimentalSetup.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:fillViewport = true |
| `Widget.App.ExperimentalSetup.WeightedSubtitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.FailureDetail` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/failure_detail_text_size; android:textStyle = italic; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Box` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_field_box; android:padding = 12dp |
| `Widget.App.Field.Box.MemoryTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top&#124;start; android:minLines = 2; android:maxLines = 2; android:scrollbars = vertical; android:isScrollContainer = true; android:textColor = ?attr/appTextColor |
| `Widget.App.Field.Box.MemoryVibe` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box.MemoryTitle` |  |
| `Widget.App.Field.Counter` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:gravity = end; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/field_counter_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Counter.Limit` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:textColor = @color/field_counter_limit_text |
| `Widget.App.Field.Error` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 4dp; android:textColor = ?attr/colorError; android:textSize = @dimen/field_error_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Error.Notice` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:textSize = @dimen/field_error_notice_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Error.PageInset` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Error` | android:layout_width = 0dp; android:layout_marginStart = @dimen/field_error_page_inset; android:layout_marginEnd = @dimen/field_error_page_inset |
| `Widget.App.Field.ExpandableBox` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:padding = 0dp |
| `Widget.App.Field.ExpandableBox.Input` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @null; android:padding = @dimen/field_expandable_padding; android:paddingEnd = @dimen/field_expandable_toggle_size; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:minLines = 3; android:scrollbars = vertical |
| `Widget.App.Field.ExpandableBox.Toggle` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.ComposerContentToggle` | android:layout_gravity = bottom&#124;end; android:src = @drawable/ic_expand_content; android:contentDescription = @string/expand_content; android:tooltipText = @string/expand_content |
| `Widget.App.Field.ExpandedPanel` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.ComposerSurface` | android:layout_width = match_parent; android:layout_height = match_parent; android:layout_marginStart = @dimen/field_expanded_panel_margin_horizontal; android:layout_marginEnd = @dimen/field_expanded_panel_margin_horizontal; android:layout_marginTop = @dimen/field_expanded_panel_margin_vertical; android:layout_marginBottom = @dimen/field_expanded_panel_margin_vertical |
| `Widget.App.Field.ExpandedPanel.Holder` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp |
| `Widget.App.Field.ExpandedPanel.Input` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:background = @android:color/transparent; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:isScrollContainer = true; android:overScrollMode = ifContentScrolls; android:scrollbars = vertical; android:paddingStart = @dimen/field_expanded_input_padding_horizontal; android:paddingEnd = @dimen/field_expandable_toggle_size; android:paddingTop = @dimen/field_expanded_input_padding_vertical; android:paddingBottom = @dimen/field_expanded_input_padding_vertical; android:textSize = @dimen/field_expanded_input_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.ExpandedPanel.Toggle` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.ComposerContentToggle` | android:layout_gravity = top&#124;end; android:layout_marginTop = @dimen/field_expanded_toggle_margin; android:layout_marginEnd = @dimen/field_expanded_toggle_margin; android:src = @drawable/ic_collapse_content; android:contentDescription = @string/collapse_content; android:tooltipText = @string/collapse_content |
| `Widget.App.Field.Hint` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:layout_marginBottom = @dimen/field_label_box_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/field_hint_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.InlineRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.Field.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/field_label_text_size; android:textStyle = bold; android:layout_marginBottom = @dimen/field_label_box_gap; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Field.Label.AfterRow` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/field_label_after_row_gap |
| `Widget.App.Field.Label.PageTop` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/field_label_page_top_gap |
| `Widget.App.Field.NumberBlank` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/bg_field_box; android:paddingHorizontal = 10dp; android:paddingVertical = 8dp; android:gravity = center; android:inputType = number; android:textColor = ?attr/appTextColor; android:textSize = @dimen/field_number_blank_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:minHeight = 56dp; android:paddingStart = 20dp; android:paddingTop = 10dp; android:paddingEnd = 20dp; android:paddingBottom = 10dp; android:clickable = true; android:focusable = true; android:background = ?attr/selectableItemBackground |
| `Widget.App.FlatChatRow.BookmarkIndicator` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/chat_list_bookmark_size; android:layout_height = @dimen/chat_list_bookmark_size; android:layout_marginEnd = @dimen/bookmark_marker_gap; android:tint = ?attr/colorPrimary |
| `Widget.App.FlatChatRow.Metadata` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = 2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/flat_chat_row_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow.Snippet` | `app/src/main/res/values/themes.xml` | `Widget.App.FlatChatRow.Metadata` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/flat_chat_row_snippet_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.FlatChatRow.Title` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/flat_chat_row_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Folders.List` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false |
| `Widget.App.HeaderTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = @dimen/header_title_text_height; android:gravity = center_vertical; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/header_title_default_size; android:textStyle = bold; android:singleLine = false; android:maxLines = 2; android:ellipsize = none; android:autoSizeTextType = uniform; android:autoSizeMinTextSize = @dimen/section_title_text_size; android:autoSizeMaxTextSize = @dimen/header_title_default_size; android:autoSizeStepGranularity = @dimen/header_title_size_step; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.HeaderTitle.Floating` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:layout_marginStart = @dimen/header_title_centered_inset; android:layout_marginEnd = @dimen/header_title_centered_inset; android:layout_marginTop = @dimen/header_title_floating_top_gap; android:gravity = center |
| `Widget.App.HeaderTitle.Selection` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle` | android:autoSizeTextType = none; android:textSize = @dimen/section_title_text_size; android:gravity = center; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ImageGeneration.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = @dimen/image_settings_content_padding |
| `Widget.App.ImageGeneration.Input` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginTop = 0dp; android:background = @null; android:backgroundTint = @null; backgroundTint = @null; android:minLines = 1; android:maxLines = 1; android:inputType = text |
| `Widget.App.ImageGeneration.InputFrame` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:padding = 0dp |
| `Widget.App.ImageGeneration.InputRow` | `app/src/main/res/values/themes.xml` | `Widget.App.ImageGeneration.Options` | android:orientation = horizontal; android:gravity = center_vertical; android:baselineAligned = false |
| `Widget.App.ImageGeneration.Label` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = wrap_content; android:layout_marginEnd = @dimen/image_settings_field_gap |
| `Widget.App.ImageGeneration.NumberInput` | `app/src/main/res/values/themes.xml` | `Widget.App.ImageGeneration.Input` | android:inputType = numberDecimal&#124;numberSigned |
| `Widget.App.ImageGeneration.Options` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ImageGeneration.Root` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = match_parent |
| `Widget.App.ImageGeneration.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:paddingBottom = @dimen/image_settings_bottom_padding |
| `Widget.App.ImageGeneration.SettingRow` | `app/src/main/res/values/themes.xml` | `Widget.App.Row` | android:background = @android:color/transparent; android:clickable = false; android:focusable = false |
| `Widget.App.ImageGeneration.Value` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Include.Action` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary; android:scaleType = centerInside |
| `Widget.App.Include.Container` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_attachment_tile |
| `Widget.App.Include.Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 10dp |
| `Widget.App.Include.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginEnd = 6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/include_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.Name` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:maxLines = 1; android:ellipsize = middle; android:textColor = ?attr/appTextColor; android:textSize = @dimen/include_name_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.Notice` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingStart = 46dp; android:paddingEnd = 12dp; android:paddingBottom = 6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/include_notice_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Include.PendingMemoryStrip` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Container` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginHorizontal = @dimen/memory_attachment_strip_horizontal_margin; android:layout_marginBottom = @dimen/memory_attachment_strip_bottom_gap; android:elevation = @dimen/memory_attachment_strip_elevation |
| `Widget.App.Include.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical; android:minHeight = 44dp; android:paddingStart = 12dp; android:paddingEnd = 4dp; android:paddingTop = 4dp; android:paddingBottom = 4dp |
| `Widget.App.Include.Weight` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:maxLines = 1; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/include_weight_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.InfoButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/info_button_size; android:layout_height = @dimen/info_button_size; android:layout_gravity = center_vertical; android:layout_marginStart = @dimen/info_button_gap; android:background = ?attr/selectableItemBackgroundBorderless; android:contentDescription = @string/parameter_info_button_desc; android:padding = @dimen/info_button_padding; android:src = @drawable/ic_info |
| `Widget.App.ListTools.Action` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` |  |
| `Widget.App.ListTools.Container` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginTop = @dimen/list_tools_row_margin_top; android:gravity = start; android:orientation = vertical; android:paddingStart = @dimen/list_tools_row_padding_horizontal; android:paddingEnd = @dimen/list_tools_row_padding_horizontal |
| `Widget.App.ListTools.FilteredIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/list_tools_filtered_icon_size; android:layout_height = @dimen/list_tools_filtered_icon_size; android:layout_marginStart = @dimen/list_tools_filtered_icon_gap; android:src = @drawable/ic_filter_list; android:tint = ?attr/colorPrimary; android:contentDescription = @string/mem_filtered_indicator; android:visibility = gone |
| `Widget.App.ListTools.PendingCount` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/list_tools_pending_count_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ListTools.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ListTools.Spacer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:layout_weight = 1 |
| `Widget.App.ListTools.ViewSelector` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` |  |
| `Widget.App.LogExport.CheckBox` | `app/src/main/res/values/log_export.xml` | `Widget.App.CheckOption.CheckBox` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = 48dp; android:paddingVertical = 8dp; android:buttonTint = ?attr/colorPrimary |
| `Widget.App.LogExport.Duration` | `app/src/main/res/values/log_export.xml` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginHorizontal = 8dp; android:minHeight = 48dp |
| `Widget.App.LogExport.Footer` | `app/src/main/res/values/log_export.xml` | `Widget.App.Page.Content` | android:background = ?attr/colorSurface; android:paddingTop = 8dp; android:paddingBottom = 12dp |
| `Widget.App.LogExport.Period` | `app/src/main/res/values/log_export.xml` | `Widget.App.Field.InlineRow` |  |
| `Widget.App.LogExport.SummaryTitle` | `app/src/main/res/values/log_export.xml` | `Widget.App.Row.Title` | android:textStyle = bold |
| `Widget.App.LogExport.Unit` | `app/src/main/res/values/log_export.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_height = wrap_content; android:minHeight = 48dp; android:maxLines = 2 |
| `Widget.App.MemoryBrowser.Badge` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/memory_browser_badge_horizontal_padding; android:paddingVertical = @dimen/memory_browser_badge_vertical_padding; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/memory_browser_metadata_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Body` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/memory_browser_content_vertical_padding; android:paddingBottom = @dimen/memory_browser_content_vertical_padding; android:layout_marginStart = @dimen/memory_browser_content_start; android:layout_marginEnd = @dimen/memory_browser_content_end |
| `Widget.App.MemoryBrowser.Card` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_memory_browser_card; android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginHorizontal = @dimen/memory_browser_card_horizontal_margin; android:layout_marginVertical = @dimen/memory_browser_card_vertical_margin; android:minHeight = @dimen/memory_browser_card_min_height |
| `Widget.App.MemoryBrowser.DialogContent` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.MemoryBrowser.ImageHint` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Icon` | android:layout_width = @dimen/memory_browser_hint_size; android:layout_height = @dimen/memory_browser_hint_size; android:layout_marginTop = @dimen/memory_browser_content_vertical_padding; android:layout_marginEnd = @dimen/memory_browser_hint_margin_end; android:tint = ?attr/colorPrimary |
| `Widget.App.MemoryBrowser.LegendScroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_weight = 1; android:fillViewport = false |
| `Widget.App.MemoryBrowser.Note` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.MemoryBrowser.OpenButton` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/memory_browser_open_size; android:layout_height = @dimen/memory_browser_open_size; android:padding = @dimen/memory_browser_open_padding; android:layout_marginEnd = @dimen/memory_browser_open_margin_end; android:tint = ?attr/appRowSubtitleColor; android:layout_marginTop = @dimen/memory_browser_hint_action_gap; tint = ?attr/appRowSubtitleColor; layout_goneMarginTop = 0dp |
| `Widget.App.MemoryBrowser.PendingAction` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_width = wrap_content; android:paddingVertical = @dimen/memory_browser_action_vertical_padding; android:paddingEnd = @dimen/memory_browser_action_end_padding; android:textSize = @dimen/memory_browser_action_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.PendingAction.Last` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryBrowser.PendingAction` | android:paddingEnd = 0dp |
| `Widget.App.MemoryBrowser.PendingActions` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal |
| `Widget.App.MemoryBrowser.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content |
| `Widget.App.MemoryBrowser.SelectionCheckBox` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.CheckBox` | android:layout_width = wrap_content; android:layout_height = wrap_content |
| `Widget.App.MemoryBrowser.Tags` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_browser_tags_gap; android:ellipsize = end; android:maxLines = 1; android:textSize = @dimen/memory_browser_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Title` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:ellipsize = end; android:maxLines = 2; android:textSize = @dimen/memory_browser_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryBrowser.Vibe` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_browser_vibe_gap; android:textSize = @dimen/memory_browser_metadata_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Additional` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_width = wrap_content; android:minHeight = @dimen/memory_match_additional_min_height; android:gravity = center_vertical; android:textSize = @dimen/memory_match_detail_text_size; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Detail` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:layout_marginTop = @dimen/memory_match_detail_gap; android:textSize = @dimen/memory_match_detail_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Heading` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:textSize = @dimen/memory_match_heading_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MemoryMatch.Preview` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:ellipsize = end; android:maxLines = 2 |
| `Widget.App.MemoryMatch.Related` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/memory_match_related_gap; android:paddingVertical = @dimen/memory_match_related_vertical_padding; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true |
| `Widget.App.MemoryPair.Column` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/memory_pair_action_gap |
| `Widget.App.MemoryPair.Field` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:textColor = ?attr/appTextColor; android:gravity = top; android:minLines = 3 |
| `Widget.App.MemoryPair.Page` | `app/src/main/res/values/themes.xml` | `Widget.App.Page.Content` | android:layout_marginTop = @dimen/memory_pair_action_gap |
| `Widget.App.MemoryTokens` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingVertical = @dimen/memory_token_meter_gap |
| `Widget.App.MemoryTokens.Bar` | `app/src/main/res/values/themes.xml` | `Widget.App.ProgressBar` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/memory_token_meter_gap; trackThickness = @dimen/memory_token_meter_track; trackCornerRadius = @dimen/memory_token_meter_track; indicatorColor = ?attr/colorPrimary; trackColor = ?attr/colorSurfaceContainerHighest |
| `Widget.App.MemoryTokens.Page` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryTokens` | android:layout_width = 0dp; android:layout_marginHorizontal = @dimen/memory_token_meter_page_inset |
| `Widget.App.MemoryTokens.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.MemoryTokens.Tokens` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Counter.Limit` | android:layout_width = wrap_content; android:layout_marginTop = 0dp |
| `Widget.App.MemoryTokens.Words` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Counter` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:gravity = start |
| `Widget.App.MessageDetails.Empty` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/message_details_text_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MessageDetails.FirstValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textIsSelectable = true; android:textSize = @dimen/message_details_text_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.MessageDetails.Popup` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/ui_dialog_rounded; android:orientation = vertical; android:paddingStart = @dimen/message_details_padding_horizontal; android:paddingEnd = @dimen/message_details_padding_horizontal; android:paddingTop = @dimen/message_details_padding_vertical; android:paddingBottom = @dimen/message_details_padding_vertical |
| `Widget.App.MessageDetails.Value` | `app/src/main/res/values/themes.xml` | `Widget.App.MessageDetails.FirstValue` | android:layout_marginTop = @dimen/message_details_line_gap |
| `Widget.App.ModelCleanup.ClearedLine` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/model_cleanup_cleared_line_gap |
| `Widget.App.ModelCleanup.DeleteAll` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = end; android:layout_marginTop = @dimen/model_cleanup_delete_gap |
| `Widget.App.ModelCleanup.None` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/model_cleanup_none_gap |
| `Widget.App.ModelCleanup.Results` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ModelDownloadList` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/model_download_list_gap |
| `Widget.App.ModelParameters.ModelName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/model_parameters_model_name_padding_top; android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/model_parameters_model_name_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ModelPicker.Action` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/model_picker_action_size; android:layout_height = @dimen/model_picker_action_size; android:layout_marginEnd = 0dp; android:padding = @dimen/model_picker_card_padding; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.ModelPicker.Action.Indicator` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:background = @android:color/transparent; android:alpha = 0.55; android:scaleX = 0.82; android:scaleY = 0.82 |
| `Widget.App.ModelPicker.Action.Pin` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:tint = ?attr/colorPrimary |
| `Widget.App.ModelPicker.Card` | `app/src/main/res/values/themes.xml` | `Widget.App.VoiceBrowser.Row` | android:background = @drawable/bg_saved_model_card; android:gravity = center_vertical; android:minHeight = @dimen/model_picker_card_height; android:padding = @dimen/model_picker_card_padding |
| `Widget.App.ModelPicker.CardInset` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingHorizontal = @dimen/model_picker_gutter |
| `Widget.App.ModelPicker.CatalogControls` | `app/src/main/res/values/themes.xml` | `Widget.App.ModelPicker.CardInset` | android:orientation = vertical |
| `Widget.App.ModelPicker.ControlRow` | `app/src/main/res/values/themes.xml` | `Widget.App.Page.ControlRow` | android:layout_marginTop = @dimen/model_picker_section_gap |
| `Widget.App.ModelPicker.FilterOption` | `app/src/main/res/values/themes.xml` | `Widget.App.SegmentedPill.Option` | android:textColor = @color/model_picker_filter_text |
| `Widget.App.ModelPicker.FilterPill` | `app/src/main/res/values/themes.xml` | `Widget.App.SegmentedPill` | android:layout_marginTop = @dimen/model_picker_section_gap; segmentThumbColor = ?attr/colorPrimaryContainer |
| `Widget.App.ModelPicker.List` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:layout_marginTop = @dimen/model_picker_section_gap; android:clipToPadding = false; android:divider = @android:color/transparent; android:dividerHeight = @dimen/model_picker_section_gap; android:listSelector = @android:color/transparent; android:paddingBottom = @dimen/model_picker_gutter |
| `Widget.App.ModelPicker.ModelName` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:textStyle = bold |
| `Widget.App.ModelPicker.Progress` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | android:layout_width = wrap_content; android:layout_height = wrap_content; indicatorSize = @dimen/model_picker_progress_size |
| `Widget.App.ModelPicker.ProviderDropdown` | `app/src/main/res/values/themes.xml` | `Widget.App.ModelPicker.SubtitleText` | android:layout_width = 0dp; android:layout_weight = 1; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down_compact; android:drawablePadding = @dimen/model_picker_provider_chevron_gap; android:drawableTint = ?attr/appRowSubtitleColor |
| `Widget.App.ModelPicker.Screen` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = match_parent; android:focusableInTouchMode = true |
| `Widget.App.ModelPicker.SearchBox` | `app/src/main/res/values/themes.xml` | `Widget.App.Bookmark.SearchBox` | android:layout_marginHorizontal = @dimen/model_picker_gutter; android:layout_marginTop = @dimen/model_picker_section_gap |
| `Widget.App.ModelPicker.SearchField` | `app/src/main/res/values/themes.xml` | `Widget.App.Bookmark.SearchField` | android:paddingEnd = @dimen/model_picker_search_padding_end; android:singleLine = true |
| `Widget.App.ModelPicker.SubtitleLine` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ModelPicker.SubtitleText` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_width = wrap_content |
| `Widget.App.ModelPicker.Tab` | `app/src/main/res/values/themes.xml` | `Widget.App.VoiceBrowser.Segment` | android:minWidth = 0dp; android:paddingHorizontal = 0dp; android:checkable = true |
| `Widget.App.ModelPicker.Tab.Spaced` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginStart = @dimen/model_picker_tab_gap |
| `Widget.App.ModelPicker.Tabs` | `app/src/main/res/values/themes.xml` | `Widget.App.ListTools.Container` | android:layout_marginHorizontal = @dimen/model_picker_gutter; android:layout_marginTop = @dimen/model_picker_section_gap; android:orientation = horizontal |
| `Widget.App.ModelRuleEditor.Counter` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:gravity = end; android:textColor = @color/field_counter_limit_text |
| `Widget.App.ModelRuleEditor.CurrentModel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ModelRuleEditor.CurrentModelLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginTop = @dimen/model_rule_editor_control_gap |
| `Widget.App.ModelRuleEditor.RuleText` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top; android:minLines = 4 |
| `Widget.App.ModelRuleEditor.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:clipToPadding = false |
| `Widget.App.ModelRuleEditor.TargetList` | `app/src/main/res/values/themes.xml` | `Widget.App.Chip.Group` | android:orientation = vertical |
| `Widget.App.ModelRuleEditor.TargetWarning` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Icon` | android:src = @drawable/ic_report; android:tint = ?attr/colorError |
| `Widget.App.ModelRules.Body` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryBrowser.Body` | android:layout_marginStart = @dimen/memory_browser_content_vertical_padding; android:layout_marginEnd = @dimen/memory_browser_content_vertical_padding |
| `Widget.App.ModelRules.OpenButton` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryBrowser.OpenButton` | android:layout_marginTop = 0dp; android:tint = ?attr/colorOutlineVariant; tint = ?attr/colorOutlineVariant |
| `Widget.App.NameEntry.Field` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputEditText.OutlinedBox` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/name_entry_field_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.NameEntry.Layout` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox` | android:layout_marginStart = 24dp; android:layout_marginTop = 8dp; android:layout_marginEnd = 24dp; boxCornerRadiusTopStart = 12dp; boxCornerRadiusTopEnd = 12dp; boxCornerRadiusBottomStart = 12dp; boxCornerRadiusBottomEnd = 12dp |
| `Widget.App.NameStyle.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = @dimen/name_style_content_inset; android:paddingTop = @dimen/name_style_small_gap; android:paddingBottom = @dimen/name_style_section_gap |
| `Widget.App.NameStyle.Preview` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 24dp; android:gravity = center; android:textColor = ?attr/appTextColor |
| `Widget.App.NameStyle.RestoreOriginal` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/name_style_small_gap |
| `Widget.App.NameStyle.SaveBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:orientation = vertical; android:gravity = center_horizontal; android:paddingHorizontal = @dimen/name_style_content_inset; android:paddingTop = @dimen/name_style_small_gap; android:paddingBottom = @dimen/name_style_small_gap; android:background = ?attr/colorSurface |
| `Widget.App.NameStyle.SaveButton` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = center_horizontal; android:singleLine = false; android:textAllCaps = false |
| `Widget.App.NameStyle.SavedPanel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/name_style_small_gap; android:background = @drawable/bg_name_style_saved_panel; android:padding = @dimen/name_style_panel_padding |
| `Widget.App.NameStyle.SavedValues` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textSize = @dimen/name_style_body_text_size; android:textStyle = normal; android:textColor = ?attr/appTextColor; android:gravity = top&#124;start; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.NameStyle.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false |
| `Widget.App.NameStyle.SectionLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_marginTop = @dimen/name_style_section_gap |
| `Widget.App.Page.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingHorizontal = 24dp; android:paddingBottom = 24dp |
| `Widget.App.Page.ControlRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 16dp; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.ParallelModels.AllowImages` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` |  |
| `Widget.App.ParallelResponse.Controls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.ParallelResponse.Tab` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_width = wrap_content; android:minHeight = @dimen/parallel_response_tab_touch_target; android:maxWidth = @dimen/parallel_response_tab_max_width; android:padding = @dimen/parallel_response_tab_padding; android:gravity = center; android:maxLines = 2; android:ellipsize = end; android:background = ?attr/selectableItemBackground; android:textColor = @color/parallel_response_tab_text; android:clickable = true; android:focusable = true |
| `Widget.App.ParameterInfo.Icon` | `app/src/main/res/values/themes.xml` | `MaterialAlertDialog.Material3.Title.Icon` | android:src = @drawable/ic_info; android:importantForAccessibility = no |
| `Widget.App.ParameterInfo.Title` | `app/src/main/res/values/themes.xml` | `App.MaterialAlertDialog.Title` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_height = wrap_content; android:singleLine = false; android:ellipsize = none; android:autoSizeTextType = none; android:gravity = center; android:accessibilityHeading = true |
| `Widget.App.ParameterInfo.TitleRow` | `app/src/main/res/values/themes.xml` | `MaterialAlertDialog.Material3.Title.Panel` | android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.PickList.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = 56dp; android:gravity = center_vertical; android:paddingStart = 8dp; android:paddingEnd = 8dp; android:textSize = @dimen/pick_list_row_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PickList.Title` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/pick_list_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PlainParameter.CheckRow` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.Row` | android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset |
| `Widget.App.PlainParameter.Header` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/plain_parameter_gap; android:paddingStart = @dimen/plain_parameter_inset; android:paddingEnd = @dimen/plain_parameter_inset |
| `Widget.App.PlainParameter.TextLink` | `app/src/main/res/values/themes.xml` | `Widget.App.TextLink` | android:layout_marginStart = @dimen/plain_parameter_inset; android:layout_marginEnd = @dimen/plain_parameter_inset; android:layout_marginTop = @dimen/plain_parameter_link_gap |
| `Widget.App.PopupMenu.Default` | `app/src/main/res/values/themes.xml` | `Widget.Material3.PopupMenu` |  |
| `Widget.App.PopupMenu.List.Default` | `app/src/main/res/values/themes.xml` | `Widget.Material3.PopupMenu.ListPopupWindow` |  |
| `Widget.App.Preserved.AutoCompleteTextView.ActivityImageGallery_ColumnsDropdown` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:textColor = @color/dropdown_text |
| `Widget.App.Preserved.AutoCompleteTextView.ActivityImageGallery_SortDropdown` | `app/src/main/res/values/themes.xml` | `` | android:textColor = @color/dropdown_text |
| `Widget.App.Preserved.BlurView.ActivityAboutNew_ForegroundBlur` | `app/src/main/res/values/themes.xml` | `` | blurOverlayColor = @color/transparent |
| `Widget.App.Preserved.BottomSheetDragHandleView.BottomSheetProfileImageDetail_DragHandle` | `app/src/main/res/values/themes.xml` | `` | android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Preserved.BottomSheetDragHandleView.FragmentQuickSettings_DragHandle` | `app/src/main/res/values/themes.xml` | `` | android:alpha = 1.0 |
| `Widget.App.Preserved.ChatTranscriptRecyclerView.ActivityChat_Messages` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_org_teslasoft_assistant_ui_chat_chat_transcript_recycler_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_org_teslasoft_assistant_ui_chat_chat_transcript_recycler_view_padding_bottom_12dp |
| `Widget.App.Preserved.CheckBox.DialogDeleteCompanion_CheckDeleteMemories` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.CheckBox.FragmentAddChat_AutoName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_check_box_layout_width_0dp; android:layout_marginStart = @dimen/preserved_check_box_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_check_box_layout_margin_end_24dp; android:paddingVertical = @dimen/preserved_check_box_padding_vertical_16dp |
| `Widget.App.Preserved.CheckBox.FragmentEditLorebookEntry_FieldEnabled` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_check_box_layout_width_0dp; android:layout_marginStart = @dimen/preserved_check_box_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_check_box_layout_margin_end_24dp; android:layout_marginTop = @dimen/preserved_check_box_layout_margin_top_8dp; android:layout_marginBottom = @dimen/preserved_check_box_layout_margin_bottom_24dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.ChipGroup.ActivityCardEntryEditor_ChipsEntryTags` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_chip_chip_group_layout_margin_top_8dp |
| `Widget.App.Preserved.ChipGroup.ViewCardEntry_EntryTags` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_chip_chip_group_layout_margin_top_6dp; chipSpacingHorizontal = @dimen/preserved_com_google_android_material_chip_chip_group_chip_spacing_horizontal_20dp; chipSpacingVertical = @dimen/preserved_com_google_android_material_chip_chip_group_chip_spacing_vertical_6dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityActivation_CircularProgressIndicator` | `app/src/main/res/values/themes.xml` | `` | indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_40dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityChat_SummarizerOperationSpinner` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_20dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_20dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityConversationSummary_SpinnerCondensed` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator.ExtraSmall` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_end_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityImageview_ProgressBar2` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator` | android:background = @drawable/btn_accent_tonal_v2; android:padding = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_padding_36dp; indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp; trackCornerRadius = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp; trackThickness = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityLegacyChatConverter_ConversionProgress` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_40dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_40dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityLogitBiasList_LogitBiasLoading` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_32dp; indicatorSize = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp; trackThickness = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp; trackCornerRadius = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp |
| `Widget.App.Preserved.CircularProgressIndicator.ActivityMemoryBackupRestore_CompanionBackupSpinner` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_18dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_18dp |
| `Widget.App.Preserved.CircularProgressIndicator.DialogIncludeCondenseProgress_IncludeCondenseProgress` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_48dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_48dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp |
| `Widget.App.Preserved.CircularProgressIndicator.ViewAssistantBotMessage_16` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_24dp; android:layout_height = @dimen/preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_BackgroundDecoration` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/appDecorativePanelBackgroundColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Scrollable` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tl` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tl_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tr` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor |
| `Widget.App.Preserved.ConstraintLayout.ActivityAboutNew_Tr_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_DebugFeatures` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_Tl_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityActivation_Tr_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityAdvancedMemorySettings_ActionBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.ConstraintLayout.ActivityApiVoiceModels_TtsModelRow` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector.Flush` | android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityCrash_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_24dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_48dp; android:background = @drawable/ui_dialog_rounded; android:elevation = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_elevation_6dp; android:gravity = bottom&#124;center_horizontal |
| `Widget.App.Preserved.ConstraintLayout.ActivityImageview_1` | `app/src/main/res/values/themes.xml` | `` | android:background = #000000 |
| `Widget.App.Preserved.ConstraintLayout.ActivityLogitBiasList_ConstraintLayout14` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:background = @drawable/bt_top |
| `Widget.App.Preserved.ConstraintLayout.ActivityPurpose_Tl_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityPurpose_Tr_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivitySearch_1` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurface |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_ConstraintLayout16` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_8dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_ConstraintLayout8` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.ConstraintLayout.ActivitySettings_TileDocumentation` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityTerms_Tl_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityTerms_Tr_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityVoiceBrowser_VoiceBrowserRoot` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/expandable_window_background |
| `Widget.App.Preserved.ConstraintLayout.ActivityVoiceSettings_RowVoiceLanguage` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector.Flush` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.ConstraintLayout.ActivityWelcome_Tl_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp; android:background = ?attr/appDecorativeWashStartColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.ActivityWelcome_Tr_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp; android:background = ?attr/appDecorativeWashEndColor; android:rotation = -22.5 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #FF0000 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #00FF00 |
| `Widget.App.Preserved.ConstraintLayout.DebugActivityAssistantFsOverlay_4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp; android:background = #0000FF |
| `Widget.App.Preserved.ConstraintLayout.DialogEditChatTitle_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp |
| `Widget.App.Preserved.ConstraintLayout.DialogSingleAction_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_16dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentChatsList_BgSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ConstraintLayout.FragmentChatsList_BulkActionsContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal_unmodifiable; android:elevation = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_elevation_6dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentPlayground_6` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp |
| `Widget.App.Preserved.ConstraintLayout.FragmentPlayground_LayoutBottom` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp; android:background = @drawable/playground_bottom |
| `Widget.App.Preserved.ConstraintLayout.FragmentTile_3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_16dp |
| `Widget.App.Preserved.ConstraintLayout.SheetConversationPreview_2` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_8dp |
| `Widget.App.Preserved.ConstraintLayout.ViewActivationPromptItem_Ui` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantBotMessage_BubbleBg` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/chat_portrait_vertical_offset; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp; android:background = @drawable/bubble_in; android:padding = @dimen/chat_message_content_padding |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantBotMessage_Ui` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/chat_message_leading_spacing; android:paddingBottom = @dimen/chat_message_unit_spacing |
| `Widget.App.Preserved.ConstraintLayout.ViewAssistantUserMessage_BubbleBg` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/chat_portrait_vertical_offset; android:layout_marginBottom = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp; android:background = @drawable/bubble_out; android:gravity = end; android:padding = @dimen/chat_message_content_padding |
| `Widget.App.Preserved.ConstraintLayout.ViewLogitBiasConfigItem_Ui` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_12dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_6dp; android:background = @drawable/btn_accent_tonal_selector_v7; android:backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.ConstraintLayout.ViewLogitBiasItem_Ui` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_24dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3 |
| `Widget.App.Preserved.ConstraintLayout.ViewModel_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp |
| `Widget.App.Preserved.ConstraintLayout.ViewModel_VoiceBg` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp; android:layout_marginStart = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.ConstraintLayout.ViewPromptVariantEditor_PromptEditorFrame` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_prompt_editor; android:padding = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_padding_0dp |
| `Widget.App.Preserved.ConstraintLayout.ViewSearchControls_BgSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp; android:layout_marginTop = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ConstraintLayout.ViewSystemPromptItem_Ui` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:minHeight = @dimen/preserved_androidx_constraintlayout_widget_constraint_layout_min_height_56dp |
| `Widget.App.Preserved.CoordinatorLayout.ActivityChat_ExpandableWindowRoot` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/expandable_window_background_24 |
| `Widget.App.Preserved.EditText.ActivityAlertDebugMenu_FieldMemoryMaxLogs` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/preserved_edit_text_layout_margin_start_12dp |
| `Widget.App.Preserved.EditText.ActivityChatOutline_FieldOutlineTags` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top&#124;start |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditConfirmCode` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_16dp; android:fontFamily = monospace; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditPassword` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.ActivityRecoveryBackup_EditPasswordConfirm` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_edit_text_layout_margin_top_8dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.EditText.FragmentChatsList_FieldSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:layout_marginEnd = @dimen/preserved_edit_text_layout_margin_end_4dp; android:background = @color/transparent; android:paddingStart = @dimen/preserved_edit_text_padding_start_16dp; android:paddingEnd = @dimen/preserved_edit_text_padding_end_16dp; android:textColor = ?attr/appPlainFieldTextColor; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.EditText.FragmentPlayground_EditTextIn` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:layout_marginEnd = @dimen/preserved_edit_text_layout_margin_end_36dp; android:background = @color/transparent; android:gravity = start&#124;top; android:padding = @dimen/preserved_edit_text_padding_24dp; android:paddingHorizontal = @dimen/preserved_edit_text_padding_horizontal_16dp; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.EditText.ViewSearchControls_FieldSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_edit_text_layout_width_0dp; android:layout_height = @dimen/preserved_edit_text_layout_height_0dp; android:background = @android:color/transparent; android:paddingStart = @dimen/preserved_edit_text_padding_start_16dp; android:paddingEnd = @dimen/preserved_edit_text_padding_end_8dp; android:textColor = ?attr/appPlainFieldTextColor; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityActivationPromptList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityApiEndpointList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLogitBiasConfigList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLorebookEntries_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityLorebooksList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityMemoryListSimple_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityMemoryList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityPersonaList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivityPromptMemoryList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.ActivitySystemPromptsList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.ExtendedFloatingActionButton.FragmentChatsList_BtnAdd` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.ActivityImageview_BtnDownload` | `app/src/main/res/values/themes.xml` | `Widget.Material3.FloatingActionButton.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.FloatingActionButton.ActivityImageview_BtnShare` | `app/src/main/res/values/themes.xml` | `Widget.Material3.FloatingActionButton.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentChatsList_BtnImport` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_20dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnRun` | `app/src/main/res/values/themes.xml` | `Widget.Material3.FloatingActionButton.Large.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnStop` | `app/src/main/res/values/themes.xml` | `Widget.Material3.FloatingActionButton.Large.Primary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FloatingActionButton.FragmentPlayground_BtnTokenize` | `app/src/main/res/values/themes.xml` | `Widget.Material3.ExtendedFloatingActionButton.Icon.Tertiary` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_144dp; elevation = @dimen/preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp |
| `Widget.App.Preserved.FragmentContainerView.ActivityChat_PlaygroundPanel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_fragment_app_fragment_container_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_fragment_app_fragment_container_view_layout_height_0dp |
| `Widget.App.Preserved.FrameLayout.ActivityChatDrawer_6` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_frame_layout_layout_height_0dp |
| `Widget.App.Preserved.FrameLayout.ActivityProfileImageFraming_FramingRoot` | `app/src/main/res/values/themes.xml` | `` | android:background = @android:color/black |
| `Widget.App.Preserved.FrameLayout.ActivityProfileImages_SelectAllContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginEnd = @dimen/preserved_frame_layout_layout_margin_end_4dp |
| `Widget.App.Preserved.FrameLayout.ActivityVoiceBrowser_26` | `app/src/main/res/values/themes.xml` | `` | android:minHeight = @dimen/preserved_frame_layout_min_height_240dp |
| `Widget.App.Preserved.FrameLayout.BottomSheetProfileImageDetail_4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_200dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_200dp |
| `Widget.App.Preserved.FrameLayout.ViewFlatChatRow_FlatChatImageFrame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_48dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_frame_layout_layout_margin_end_12dp |
| `Widget.App.Preserved.FrameLayout.ViewGeneratedImageGalleryTile_BadgeContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_32dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_32dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_6dp |
| `Widget.App.Preserved.FrameLayout.ViewProfileImageTile_BadgeContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_26dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_26dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_4dp |
| `Widget.App.Preserved.FrameLayout.ViewProfileImageTile_BadgeDefaultContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_22dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_22dp; android:layout_margin = @dimen/preserved_frame_layout_layout_margin_4dp |
| `Widget.App.Preserved.FrameLayout.ViewShapeOption_2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_64dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_64dp |
| `Widget.App.Preserved.FrameLayout.ViewShapeOption_OptionBadge` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_frame_layout_layout_width_22dp; android:layout_height = @dimen/preserved_frame_layout_layout_height_22dp |
| `Widget.App.Preserved.HorizontalScrollView.ActivityApiVoiceModels_20` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_horizontal_scroll_view_layout_margin_top_12dp |
| `Widget.App.Preserved.HorizontalScrollView.ActivityChooseProvider_ChartScroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_horizontal_scroll_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_horizontal_scroll_view_layout_margin_bottom_16dp; android:paddingStart = @dimen/preserved_horizontal_scroll_view_padding_start_24dp; android:paddingEnd = @dimen/preserved_horizontal_scroll_view_padding_end_24dp |
| `Widget.App.Preserved.HorizontalScrollView.ActivityMemoryList_FilterBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_horizontal_scroll_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_horizontal_scroll_view_layout_margin_top_6dp; android:paddingHorizontal = @dimen/preserved_horizontal_scroll_view_padding_horizontal_16dp |
| `Widget.App.Preserved.ImageButton.ActivityAboutNew_BtnBack` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent; android:backgroundTint = ?attr/appDecorativeTintColor; android:tint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.ImageButton.ActivityAdvancedMemorySettings_BtnBack` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_8dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_8dp; android:background = @drawable/btn_accent_icon_large_100 |
| `Widget.App.Preserved.ImageButton.ActivityChat_ActionSources` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @drawable/btn_accent_50_v2 |
| `Widget.App.Preserved.ImageButton.ActivityDocumentation_BtnBack` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent_icon_large |
| `Widget.App.Preserved.ImageButton.ActivityProfileImageFraming_BtnFlip` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ActivityProfileImageFraming_BtnRotate` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ActivityProfileImages_BtnSelectAllOverflow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @drawable/btn_accent_icon_large_100 |
| `Widget.App.Preserved.ImageButton.ActivitySummarizerSettings_BtnEditSummarizerEndpoint` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_0dp |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkDelete` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkDeselectAll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_10dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_10dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkEdit` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnBulkSelectAll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_4dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_4dp; android:layout_marginBottom = @dimen/preserved_image_button_layout_margin_bottom_4dp; android:background = @drawable/btn_accent_tonal_unmodifiable |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.FragmentChatsList_BtnSettings` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_56dp; android:layout_height = @dimen/preserved_image_button_layout_height_56dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ImageButton.FragmentPlayground_BtnReportPlaygroundAbuse` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_56dp; android:layout_height = @dimen/preserved_image_button_layout_height_56dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:background = @drawable/btn_accent_tonal |
| `Widget.App.Preserved.ImageButton.FragmentPlayground_ClearIn` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_16dp; android:background = @drawable/mtrl_shape_clover; android:backgroundTint = ?attr/appWarningBackgroundColor; android:tint = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.ImageButton.SheetConversationPreview_BtnClosePreview` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_0dp |
| `Widget.App.Preserved.ImageButton.ViewActivationPromptItem_BtnEditActivationPrompt` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnActiveMemories` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginLeft = @dimen/preserved_image_button_layout_margin_left_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnSpeakTop` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_4dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantBotMessage_BtnVersionPromote` | `app/src/main/res/values/themes.xml` | `Widget.App.ResponseVersion.Chevron` | android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_2dp |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnCopy` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnEdit` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewAssistantUserMessage_BtnPersistentIncludes` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_32dp; android:layout_height = @dimen/preserved_image_button_layout_height_32dp; android:layout_marginStart = @dimen/preserved_image_button_layout_margin_start_8dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewIncludesPopupItem_IncludesPopupItemAction` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/preserved_image_button_padding_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewLogitBiasItem_BtnDeleteLogitBias` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_36dp; android:layout_height = @dimen/preserved_image_button_layout_height_36dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewLorebookBook_BtnEditBook` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewLorebookCheckRow_RowBtnEdit` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_8dp; android:background = @drawable/btn_accent_tonal_selector_v7 |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingDiscard` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_44dp; android:layout_height = @dimen/preserved_image_button_layout_height_44dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingInfo` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_40dp; android:layout_height = @dimen/preserved_image_button_layout_height_40dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryPendingCard_PendingSave` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_44dp; android:layout_height = @dimen/preserved_image_button_layout_height_44dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewMemoryRow_BtnRowAction` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_42dp; android:layout_height = @dimen/preserved_image_button_layout_height_42dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageButton.ViewModel_BtnReasoningSettings` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @color/transparent; android:padding = @dimen/preserved_image_button_padding_12dp |
| `Widget.App.Preserved.ImageButton.ViewModel_BtnRoutingSettings` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:background = @color/transparent |
| `Widget.App.Preserved.ImageButton.ViewPromptVariantEditor_BtnAddPrompt` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_36dp; android:layout_height = @dimen/preserved_image_button_layout_height_36dp; android:layout_marginTop = @dimen/preserved_image_button_layout_margin_top_2dp; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; tint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.ImageButton.ViewSearchControls_BtnSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_button_layout_width_48dp; android:layout_height = @dimen/preserved_image_button_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_image_button_layout_margin_end_4dp; android:background = @android:color/transparent |
| `Widget.App.Preserved.ImageButton.ViewTtsPreferredOrder_TtsOrderUp` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Action` | android:rotation = 180 |
| `Widget.App.Preserved.ImageView.ActivityAboutNew_AppIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_150dp; android:layout_height = @dimen/preserved_image_view_layout_height_150dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_48dp; android:background = @drawable/btn_accent_50; android:backgroundTint = ?attr/appDecorativeTintColor; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ActivityActivation_Logo` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_60dp; android:layout_height = @dimen/preserved_image_view_layout_height_60dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_36dp; android:tint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.ImageView.ActivityAlertDebugMenu_141` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:tint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditorNew_ImageCapabilityChevron_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary; android:rotation = 0 |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditor_ImageCapabilityChevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ActivityApiEndpointEditor_ImageCapabilityChevron_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:tint = ?attr/colorPrimary; android:rotation = 0 |
| `Widget.App.Preserved.ImageView.ActivityAppearance_9` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ActivityCharacterCard_ImgCardAvatar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_96dp; android:layout_height = @dimen/preserved_image_view_layout_height_96dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_24dp; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ActivityChat_SummarizerOperationSuccess` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp |
| `Widget.App.Preserved.ImageView.ActivityImageview_Image` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_0dp; android:layout_height = @dimen/preserved_image_view_layout_height_0dp; android:adjustViewBounds = true; android:scaleType = fitCenter |
| `Widget.App.Preserved.ImageView.BottomSheetProfileImageDetail_ImgDetailMissingIcon` | `app/src/main/res/values/themes.xml` | `` | android:padding = @dimen/preserved_image_view_padding_64dp; android:tint = ?attr/colorOnSurfaceVariant |
| `Widget.App.Preserved.ImageView.BottomSheetProfileImageDetail_ImgDetailPreview` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_gallery_tile_placeholder; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.FragmentTile_TileIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_16dp |
| `Widget.App.Preserved.ImageView.MaterialItem_Image` | `app/src/main/res/values/themes.xml` | `` | android:foreground = @drawable/ripple_transparent; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_GeneratedImage` | `app/src/main/res/values/themes.xml` | `` | android:adjustViewBounds = true; android:scaleType = fitCenter |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/chat_portrait_edge_inset; android:layout_marginTop = @dimen/chat_portrait_top_offset; android:background = @drawable/btn_accent_tonal; android:padding = @dimen/preserved_image_view_padding_6dp |
| `Widget.App.Preserved.ImageView.ViewAssistantBotMessage_ReasoningIndicator` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_32dp; android:layout_height = @dimen/preserved_image_view_layout_height_32dp; android:layout_marginLeft = @dimen/preserved_image_view_layout_margin_left_8dp; android:background = @color/transparent; android:scaleType = center |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_ArtifactBookmark` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_4dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_CondensedBookmark` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:background = ?attr/selectableItemBackgroundBorderless; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_GeneratedImage` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_240dp; android:layout_height = @dimen/preserved_image_view_layout_height_240dp |
| `Widget.App.Preserved.ImageView.ViewAssistantUserMessage_Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/chat_portrait_top_offset; android:layout_marginEnd = @dimen/chat_portrait_edge_inset; android:background = @drawable/btn_accent_tonal; android:padding = @dimen/preserved_image_view_padding_6dp |
| `Widget.App.Preserved.ImageView.ViewChatNameMin_ChatIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_52dp; android:layout_height = @dimen/preserved_image_view_layout_height_54dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_image_view_layout_margin_bottom_12dp; android:background = @drawable/mtrl_shape_clover; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ViewChatName_ChatIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_64dp; android:layout_height = @dimen/preserved_image_view_layout_height_64dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_image_view_layout_margin_bottom_12dp; android:background = @drawable/mtrl_shape_clover; android:padding = @dimen/preserved_image_view_padding_12dp |
| `Widget.App.Preserved.ImageView.ViewChatName_PinMarker` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_8dp; android:padding = @dimen/preserved_image_view_padding_4dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatBookmarkOverlay` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_16dp; android:layout_height = @dimen/preserved_image_view_layout_height_16dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatChevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatImage` | `app/src/main/res/values/themes.xml` | `` | android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewFlatChatRow_FlatChatLeadingIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_6dp |
| `Widget.App.Preserved.ImageView.ViewGeneratedImageGalleryTile_BadgeIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp |
| `Widget.App.Preserved.ImageView.ViewGeneratedImageGalleryTile_ImgThumbnail` | `app/src/main/res/values/themes.xml` | `` | android:adjustViewBounds = true; android:scaleType = centerCrop |
| `Widget.App.Preserved.ImageView.ViewIncludeCollapsed_IncludeCollapsedChevron` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Icon` | android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_12dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludeRow_IncludeIcon` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludeSummary_IncludeSummaryChevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_18dp; android:layout_height = @dimen/preserved_image_view_layout_height_18dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_4dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewIncludesPopupItem_IncludesPopupItemIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_8dp; android:tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewMemoryPendingCard_PendingCaution` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_24dp; android:layout_height = @dimen/preserved_image_view_layout_height_24dp; tint = ?attr/colorError |
| `Widget.App.Preserved.ImageView.ViewMemoryPendingCard_PendingIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_36dp; android:layout_height = @dimen/preserved_image_view_layout_height_36dp; android:layout_marginTop = @dimen/preserved_image_view_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_image_view_layout_margin_end_12dp; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewMemoryRow_RowIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_36dp; android:layout_height = @dimen/preserved_image_view_layout_height_36dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_14dp; tint = ?attr/colorPrimary |
| `Widget.App.Preserved.ImageView.ViewModel_ModelUnavailableWarning` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_20dp; android:layout_height = @dimen/preserved_image_view_layout_height_20dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_16dp; tint = ?attr/colorError |
| `Widget.App.Preserved.ImageView.ViewProfileImageTile_10` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_14dp; android:layout_height = @dimen/preserved_image_view_layout_height_14dp; android:tint = @android:color/white |
| `Widget.App.Preserved.ImageView.ViewProfileImageTile_ImgMissingIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_32dp; android:layout_height = @dimen/preserved_image_view_layout_height_32dp; android:tint = ?attr/colorOnSurfaceVariant |
| `Widget.App.Preserved.ImageView.ViewRoleplayCharacterRow_PersonaMenu` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_image_view_layout_width_48dp; android:layout_height = @dimen/preserved_image_view_layout_height_48dp; android:layout_marginStart = @dimen/preserved_image_view_layout_margin_start_8dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = @dimen/preserved_image_view_padding_12dp; android:scaleType = center; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Preserved.LinearLayout.ActivityAboutNew_ConstraintLayout` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_32dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityAboutNew_ConstraintLayoutiufthkjbl` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_20dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityActiveMemories_ActiveMemoriesContent` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityAdvancedMemorySettings_6` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityAiSystemSettings_RowApiProfiles` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityAiSystemSettings_RowModelCleanup` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_13` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_4dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_14` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_17` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_10dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_8` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_9` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityAlertDebugMenu_RowAudioDebugging` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_28dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_13` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_67` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_9` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityBody` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityHeader` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_ImageCapabilityRows` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_RowChooseProvider` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiEndpointEditor_RowStreaming` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.Row` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiVoiceModels_5` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityApiVoiceModels_6` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityApiVoiceModels_TtsProviderRow` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityAudioDebugging_18` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityAudioDebugging_9` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCampaignDetail_16` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCampaignDetail_RowCampaignStatus` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCardEntryEditor_39` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:baselineAligned = false; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCardEntryEditor_RowEntryKind` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCharacters_6` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityCharacters_RowPersonas` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatDrawer_11` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_64dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatDrawer_2` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_64dp; android:gravity = center_vertical; android:paddingStart = @dimen/preserved_linear_layout_padding_start_20dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityChatStorageLocked_2` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_32dp |
| `Widget.App.Preserved.LinearLayout.ActivityChat_21` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_40dp; android:gravity = center_vertical; android:paddingStart = @dimen/preserved_linear_layout_padding_start_12dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_4dp |
| `Widget.App.Preserved.LinearLayout.ActivityChat_43` | `app/src/main/res/values/themes.xml` | `` | android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ActivityChat_HealthBanner` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurfaceContainerHigh; android:paddingStart = @dimen/preserved_linear_layout_padding_start_16dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_10dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityChat_ThreadLoader` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_0dp; android:elevation = @dimen/preserved_linear_layout_elevation_10dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityChooseProvider_BoxPreferredOrder` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:background = @drawable/bg_field_box; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityChooseProvider_RowAllowFallbacks` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityCompanionDetail_DraftContainer` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityCompanionDetail_RowParticipation` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityConversationSummary_9` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityConversationSummary_RowCondensedStatus` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_0` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_14` | `app/src/main/res/values/themes.xml` | `` | android:paddingLeft = @dimen/preserved_linear_layout_padding_left_18dp; android:paddingRight = @dimen/preserved_linear_layout_padding_right_18dp |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_19` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_3` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_72dp; android:gravity = right&#124;center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_4` | `app/src/main/res/values/themes.xml` | `` | android:gravity = left&#124;center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_72dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_72dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_6` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_36dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_36dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_8` | `app/src/main/res/values/themes.xml` | `` | android:gravity = left&#124;center_vertical; android:padding = @dimen/preserved_linear_layout_padding_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_LikeIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_85dp |
| `Widget.App.Preserved.LinearLayout.ActivityCrash_LinearLayout2` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_linear_layout_layout_height_84dp; android:paddingStart = @dimen/preserved_linear_layout_padding_start_12dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityEditPersona_AdditionalLorebooksList` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_BottomBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_GalleryControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_12dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageGallery_ShowLabelsRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = end&#124;center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityImageview_LayoutLoading` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/appBackdropColor; android:elevation = @dimen/preserved_linear_layout_elevation_10dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivityLocalWhisperModels_Footer` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityLocalWhisperModels_ModelsContainer` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogCabin_RowCrashLog` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogCabin_RowEventLog` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_56dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogitBiasList_LinearLayout24` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogs_LogEntries` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLogs_RowNewestFirst` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityLorebooksList_FilterBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityLorebooksList_ModeToggleContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp; android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistantAdvancedSettings_RowMinImportance` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:background = @null |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_26` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_6` | `app/src/main/res/values/themes.xml` | `` | android:padding = @dimen/preserved_linear_layout_padding_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_AnalysisProgressContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_14dp; android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_NotReadyContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryAssistant_RowAnalysisType` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_20dp; android:background = @null; android:gravity = top |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryEditor_41` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryEditor_SectionLinkCard` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityMemoryPossibleMatchReview_ReviewResolution` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImageFraming_FramingBottom` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImageFraming_FramingTopControls` | `app/src/main/res/values/themes.xml` | `` | android:padding = @dimen/preserved_linear_layout_padding_8dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_BottomBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_16dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_ContentFrame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_EmptyState` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_32dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_48dp |
| `Widget.App.Preserved.LinearLayout.ActivityProfileImages_LabelsFilterRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_6` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_7` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_6dp |
| `Widget.App.Preserved.LinearLayout.ActivityProviderFilterPanel_RowToolSupport` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.Row` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityReasoningSettings_RowThinking` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_6` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_BtnChoiceProtected` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/expandable_window_background_16; android:padding = @dimen/preserved_linear_layout_padding_18dp |
| `Widget.App.Preserved.LinearLayout.ActivityRecoveryBackup_BtnChoiceUnencrypted` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_14dp; android:background = @drawable/expandable_window_background_16; android:padding = @dimen/preserved_linear_layout_padding_18dp |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_ExpandableWindow` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/expandable_window_background |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_ThreadLoading` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurface; android:elevation = @dimen/preserved_linear_layout_elevation_10dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ActivitySettings_TileCharacters` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivitySummarizerSettings_RowSummarizerEndpoint` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ActivityTtsProviderFilters_6` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_6dp |
| `Widget.App.Preserved.LinearLayout.ActivityTtsProviderPicker_RowAllowFallbacks` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceAdvanced_10` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceAdvanced_26` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceAdvanced_5` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceAdvanced_9` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceBrowser_23` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceBrowser_FilterGrid` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_20dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceBrowser_ManualVoiceEntry` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceBrowser_VoiceState` | `app/src/main/res/values/themes.xml` | `` | android:minHeight = @dimen/preserved_linear_layout_min_height_240dp; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceSettings_21` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceSettings_58` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_20dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_20dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceSettings_RowApiVoiceModels` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.TitleOnly` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceSettings_RowVoiceBrowser` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.WithSubtitle` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ActivityVoiceSettings_Scrollable` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_24dp |
| `Widget.App.Preserved.LinearLayout.ActivityWelcome_Logo` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_160dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_160dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_120dp; android:background = @drawable/assistant |
| `Widget.App.Preserved.LinearLayout.BottomSheetProfileImageDetail_2` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_24dp |
| `Widget.App.Preserved.LinearLayout.BottomSheetProfileImageDetail_ContainerDetailIdentityList` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_4dp |
| `Widget.App.Preserved.LinearLayout.DialogBackupUnlockField_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.DialogChatExport_ChatExportRowIncludeCompanionTokens` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.DialogChatExport_ChatExportRowIncludeThinking` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Toggle` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.LinearLayout.DialogChatRestoreConflict_2` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_24dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogDefaultShape_ContainerShapeOptions` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_8dp |
| `Widget.App.Preserved.LinearLayout.DialogGeneratedImagePrompt_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_16dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogGeneratedImagePrompt_11` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.DialogIncludeCondenseProgress_1` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_horizontal |
| `Widget.App.Preserved.LinearLayout.DialogMessageDeleteActions_1` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.DialogTwoActionsEnd_1` | `app/src/main/res/values/themes.xml` | `` | android:gravity = end; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.FragmentAddChat_NameFieldsGroup` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_24dp; android:baselineAligned = false |
| `Widget.App.Preserved.LinearLayout.FragmentPlayground_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_height = @dimen/preserved_linear_layout_layout_height_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ItemLocalWhisperModel_8` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_12dp; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ItemLocalWhisperModel_DownloadProgressContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp |
| `Widget.App.Preserved.LinearLayout.ItemLocalWhisperModel_RowRoot` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_6dp; android:background = @drawable/tile_inactive; android:padding = @dimen/preserved_linear_layout_padding_16dp |
| `Widget.App.Preserved.LinearLayout.MaterialItem_CarouselItemBackground` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.LinearLayout.SheetConversationPreview_PreviewStartRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewActivationPromptItemRow_Ui` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.TitleOnly` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp |
| `Widget.App.Preserved.LinearLayout.ViewArchivistRunRow_1` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_10dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_10dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_GeneratedImageActions` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingTop = @dimen/preserved_linear_layout_padding_top_8dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_ImageFrame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_LinearLayout3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/chat_message_speaker_inset; android:layout_marginEnd = @dimen/chat_message_ai_right_inset |
| `Widget.App.Preserved.LinearLayout.ViewAssistantBotMessage_VersionNav` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_4dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_ImageFrame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:gravity = center; android:padding = @dimen/preserved_linear_layout_padding_8dp |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_LinearLayout3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/chat_message_user_left_inset; android:layout_marginEnd = @dimen/chat_message_speaker_inset; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ViewAssistantUserMessage_MessageActionsRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.LinearLayout.ViewCardEntry_EntryRoot` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_6dp |
| `Widget.App.Preserved.LinearLayout.ViewCardSection_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/card_section_gap |
| `Widget.App.Preserved.LinearLayout.ViewChatNameMin_LinearLayout27` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_12dp |
| `Widget.App.Preserved.LinearLayout.ViewChatName_LinearLayout27` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_12dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_12dp |
| `Widget.App.Preserved.LinearLayout.ViewConversationPreviewMarker_1` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewConversationPreviewMessage_1` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_10dp |
| `Widget.App.Preserved.LinearLayout.ViewDamagedChatDetection_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_20dp |
| `Widget.App.Preserved.LinearLayout.ViewDamagedChatEntry_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp |
| `Widget.App.Preserved.LinearLayout.ViewDialogHintToggle_1` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.Row` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_24dp |
| `Widget.App.Preserved.LinearLayout.ViewGeneratedImageGalleryTile_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_margin = @dimen/preserved_linear_layout_layout_margin_4dp; android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ViewGeneratedImageGalleryTile_LabelBlock` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_4dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_1` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_12dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_12dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_32dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_2` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bubble_in; android:padding = @dimen/preserved_linear_layout_padding_12dp |
| `Widget.App.Preserved.LinearLayout.ViewImageConfirmationCard_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.LinearLayout.ViewImageSettingBoolean_2` | `app/src/main/res/values/themes.xml` | `Widget.App.ImageGeneration.Options` | android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewIncludeCollapsed_IncludeCollapsedRow` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Row` | android:background = ?attr/selectableItemBackground |
| `Widget.App.Preserved.LinearLayout.ViewIncludeSummary_IncludeSummaryHeader` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_field_box; android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_32dp; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_8dp |
| `Widget.App.Preserved.LinearLayout.ViewIncludeSummary_IncludeSummaryList` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_linear_layout_padding_start_8dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_8dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_4dp |
| `Widget.App.Preserved.LinearLayout.ViewIncludesPopupItem_IncludesPopupItemRow` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical; android:minHeight = @dimen/preserved_linear_layout_min_height_44dp; android:paddingStart = @dimen/preserved_linear_layout_padding_start_4dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_0dp |
| `Widget.App.Preserved.LinearLayout.ViewLoreSuggestion_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = end |
| `Widget.App.Preserved.LinearLayout.ViewLoreSuggestion_Ui` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_8dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:padding = @dimen/preserved_linear_layout_padding_16dp |
| `Widget.App.Preserved.LinearLayout.ViewMemoryFilterDropdown_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_6dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewMemoryPendingCard_PendingActions` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp; android:gravity = end&#124;center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewMemoryPendingCard_Ui` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryBrowser.Card` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_8dp; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_14dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ViewMemoryRow_RowPendingActions` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_14dp; android:layout_marginBottom = @dimen/preserved_linear_layout_layout_margin_bottom_10dp |
| `Widget.App.Preserved.LinearLayout.ViewParallelResponseControls_ParallelResponseTabs` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/parallel_response_tab_padding |
| `Widget.App.Preserved.LinearLayout.ViewQuickSettingsSummarizerBlock_RowSummarizerWindow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_linear_layout_layout_margin_end_16dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewQuickSettingsSummarizerBlock_RowUseSummarizer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:gravity = center_vertical |
| `Widget.App.Preserved.LinearLayout.ViewRegenerateUnavailablePopup_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_300dp; android:background = @drawable/ui_dialog_rounded; android:paddingStart = @dimen/preserved_linear_layout_padding_start_20dp; android:paddingTop = @dimen/preserved_linear_layout_padding_top_16dp; android:paddingEnd = @dimen/preserved_linear_layout_padding_end_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_16dp |
| `Widget.App.Preserved.LinearLayout.ViewReviewMemoryCard_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_16dp; android:layout_marginVertical = @dimen/preserved_linear_layout_layout_margin_vertical_6dp; android:background = @drawable/btn_accent_tonal_selector_v3; android:backgroundTint = ?attr/colorSecondaryContainer; android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_14dp; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_12dp |
| `Widget.App.Preserved.LinearLayout.ViewReviewMemoryCard_ReviewEditSection` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_10dp |
| `Widget.App.Preserved.LinearLayout.ViewSearchControls_SearchControls` | `app/src/main/res/values/themes.xml` | `Widget.App.Page.Content` | android:paddingHorizontal = @dimen/preserved_linear_layout_padding_horizontal_20dp; android:paddingBottom = @dimen/preserved_linear_layout_padding_bottom_0dp |
| `Widget.App.Preserved.LinearLayout.ViewShapeOption_OptionRoot` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:background = ?attr/selectableItemBackground; android:gravity = center; android:paddingVertical = @dimen/preserved_linear_layout_padding_vertical_8dp |
| `Widget.App.Preserved.LinearLayout.ViewSummarySection_1` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp; android:padding = @dimen/preserved_linear_layout_padding_4dp |
| `Widget.App.Preserved.LinearLayout.ViewSummarySection_2` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center_vertical&#124;start |
| `Widget.App.Preserved.LinearLayout.ViewTtsChartRow_0` | `app/src/main/res/values/themes.xml` | `Widget.App.Chart.Row` | android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_16dp |
| `Widget.App.Preserved.LinearLayout.ViewVoiceFilter_0` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_linear_layout_layout_margin_horizontal_4dp; android:layout_marginTop = @dimen/preserved_linear_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.LinearLayout.ViewVoice_VoiceText` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_linear_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_linear_layout_layout_margin_start_24dp |
| `Widget.App.Preserved.LinearProgressIndicator.ActivityMemoryAssistant_AnalysisBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_10dp |
| `Widget.App.Preserved.LinearProgressIndicator.ItemLocalWhisperModel_DownloadProgress` | `app/src/main/res/values/themes.xml` | `` | trackThickness = @dimen/preserved_com_google_android_material_progressindicator_linear_progress_indicator_track_thickness_6dp |
| `Widget.App.Preserved.LinearProgressIndicator.ViewEmbeddingModelRow_ModelRowProgress` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_4dp |
| `Widget.App.Preserved.ListView.ActivityActivationPromptList_ListView` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:paddingVertical = @dimen/preserved_list_view_padding_vertical_8dp |
| `Widget.App.Preserved.ListView.ActivityLogitBiasConfigList_ListView` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_6dp |
| `Widget.App.Preserved.ListView.ActivityLogitBiasList_ListView` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_8dp |
| `Widget.App.Preserved.ListView.FragmentModelSelector_VoicesList` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_height = @dimen/preserved_list_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_12dp; android:elevation = @dimen/preserved_list_view_elevation_1dp; android:paddingBottom = @dimen/preserved_list_view_padding_bottom_24dp |
| `Widget.App.Preserved.ListView.FragmentSelectVoice_VoicesList` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_list_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_list_view_layout_margin_top_16dp; android:elevation = @dimen/preserved_list_view_elevation_1dp; android:paddingBottom = @dimen/preserved_list_view_padding_bottom_150dp |
| `Widget.App.Preserved.LoadingIndicator.ActivityModelCleanup_ModelCleanupProgress` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | android:layout_width = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_width_40dp; android:layout_height = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_height_40dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_top_8dp |
| `Widget.App.Preserved.LoadingIndicator.ActivitySettings_ProgressBar4` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp |
| `Widget.App.Preserved.LoadingIndicator.FragmentModelSelector_ProgressBar` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | android:layout_margin = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_64dp; indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp |
| `Widget.App.Preserved.LoadingIndicator.FragmentPlayground_RunLoader` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_bottom_16dp; android:elevation = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_elevation_1dp; indicatorSize = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_56dp |
| `Widget.App.Preserved.LoadingIndicator.FragmentSelectVoice_ProgressBar` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LoadingIndicator` | android:layout_margin = @dimen/preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_64dp |
| `Widget.App.Preserved.MaskableFrameLayout.MaterialItem_CarouselItemContainer` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_width_250dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_end_8dp; android:foreground = ?attr/selectableItemBackground |
| `Widget.App.Preserved.MaterialButton.ActivityAboutNew_BtnGithub` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_horizontal_8dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_20dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_8dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconPadding = @dimen/preserved_com_google_android_material_button_material_button_icon_padding_12dp; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityActivation_BtnNext` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_36dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityAdvancedMemorySettings_BtnRebuildIndex` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityApiEndpointEditor_BtnClearImageCapability` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityApiEndpointEditor_BtnClearToolCapability` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityApiVoiceModels_TtsAddModel` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityCampaignDetail_BtnCampaignMemories` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.ActivityCampaignDetail_BtnCampaignTeardown` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntryPromote` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntrySave` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.ActivityCardEntryEditor_BtnEntryTagAdd` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCharacterCard_BtnCardMemories` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityChatStorageLocked_BtnStorageLockedRetry` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_32dp |
| `Widget.App.Preserved.MaterialButton.ActivityChat_SummarizerOperationCancel` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_height = @dimen/preserved_com_google_android_material_button_material_button_layout_height_40dp; android:minWidth = @dimen/preserved_com_google_android_material_button_material_button_min_width_0dp |
| `Widget.App.Preserved.MaterialButton.ActivityChooseProvider_BtnProviderFilters` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_18dp |
| `Widget.App.Preserved.MaterialButton.ActivityChooseProvider_BtnViewAllModels` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityCompanionDetail_BtnMemories` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityConversationSummary_BtnRevertCondensed` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityCrash_BtnCopy` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityCrash_BtnRestart` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityEditPersona_BtnAddLorebooks` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/companion_editor_bottom_gap |
| `Widget.App.Preserved.MaterialButton.ActivityLegacyChatConverter_BtnChooseLegacyPackage` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLogitBiasList_BtnAddPair` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp; backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.MaterialButton.ActivityLogs_BtnClearLog` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_6dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLogs_BtnCopyLog` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_6dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityLorebookDebug_BtnClear` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityLorebooksList_BtnFilterTag` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp; android:maxWidth = @dimen/preserved_com_google_android_material_button_material_button_max_width_160dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistantAdvancedSettings_BtnResetPrompt` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistantAdvancedSettings_BtnSave` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnAnalyze` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_16sp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnCancel` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_16sp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnDegradedRepair` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnDegradedRevert` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryAssistant_BtnSetup` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryBackupRestore_BtnChangeManualLocation` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryBackupRestore_BtnMemoryReset` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryFilterPanel_BtnResetFilters` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryList_PendingBanner` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_horizontal_16dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_6dp; android:gravity = start&#124;center_vertical |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryPossibleMatchReview_BtnReviewReplace` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityMemoryPossibleMatchReview_BtnReviewSupersede` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityPurpose_BtnNext` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityRecoveryBackup_BtnSetupContinue` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_24dp |
| `Widget.App.Preserved.MaterialButton.ActivitySummarizerPrompts_BtnGo` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ActivityTerms_BtnNext` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_36dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityTerms_BtnViewPrivacy` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_10dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold |
| `Widget.App.Preserved.MaterialButton.ActivityTtsProviderPicker_BtnProviderFilters` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_18dp |
| `Widget.App.Preserved.MaterialButton.ActivityVoiceAdvanced_BtnResetVad` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.ActivityVoiceBrowser_ManualVoiceAdd` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_12dp |
| `Widget.App.Preserved.MaterialButton.ActivityVoiceBrowser_ResetFilters` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp |
| `Widget.App.Preserved.MaterialButton.ActivityWelcome_BtnNext` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_48dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp; android:background = @drawable/btn_accent_tonal; android:paddingHorizontal = @dimen/preserved_com_google_android_material_button_material_button_padding_horizontal_48dp; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_12dp; android:textColor = ?attr/appDecorativeTextColor; android:textStyle = bold; backgroundTint = ?attr/appDecorativeTintColor; iconTint = ?attr/appDecorativeTextColor |
| `Widget.App.Preserved.MaterialButton.ActivityWorldDetail_BtnWorldMemories` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp |
| `Widget.App.Preserved.MaterialButton.BottomSheetProfileImageDetail_BtnDetailDeletePermanently` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.DialogChatRestoreConflict_ChatRestoreKeepCurrent` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_20dp |
| `Widget.App.Preserved.MaterialButton.DialogChatRestoreConflict_ChatRestorePreviewCurrent` | `app/src/main/res/values/themes.xml` | `AppButton.Secondary` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.DialogMessageDeleteActions_MessageDeleteCancel` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp |
| `Widget.App.Preserved.MaterialButton.DialogMessageDeleteActions_MessageDeleteKeep` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActionsCancelFirst_BtnDialogDestructiveAction` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.DialogAction` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActionsEnd_BtnDialogEndCancel` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.DialogTwoActions_BtnDialogPrimaryAction` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.DialogAction` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_12dp |
| `Widget.App.Preserved.MaterialButton.FragmentModelSelector_BtnUseCurrentModel` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp |
| `Widget.App.Preserved.MaterialButton.FragmentModelSelector_BtnViewAll` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_marginBottom = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_BtnCancel` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_bottom; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp; android:textColor = ?attr/colorPrimary; backgroundTint = ?attr/colorSecondaryContainer |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_BtnSend` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | android:layout_width = @dimen/preserved_com_google_android_material_button_material_button_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_24dp; android:background = @drawable/btn_accent_top; android:paddingVertical = @dimen/preserved_com_google_android_material_button_material_button_padding_vertical_16dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_GroqConsole` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.FragmentReportContent_OpenrouterDiscord` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_12dp |
| `Widget.App.Preserved.MaterialButton.ItemLocalWhisperModel_ModelActionButton` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:minWidth = @dimen/preserved_com_google_android_material_button_material_button_min_width_100dp |
| `Widget.App.Preserved.MaterialButton.ItemLocalWhisperModel_ModelUninstallButton` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_2dp; android:minWidth = @dimen/preserved_com_google_android_material_button_material_button_min_width_100dp |
| `Widget.App.Preserved.MaterialButton.ViewArchivistRunRow_BtnRerun` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_14dp; android:minWidth = @dimen/preserved_com_google_android_material_button_material_button_min_width_0dp; android:textSize = @dimen/preserved_com_google_android_material_button_material_button_text_size_13sp |
| `Widget.App.Preserved.MaterialButton.ViewEmbeddingModelRow_ModelRowAction` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_12dp |
| `Widget.App.Preserved.MaterialButton.ViewImageConfirmationCard_BtnConfirmationCancel` | `app/src/main/res/values/themes.xml` | `AppButton.Destructive.Inline` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialButton.ViewLogEntry_BtnLogEntryCopy` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline.End` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_8dp |
| `Widget.App.Preserved.MaterialButton.ViewLogitBiasConfigItem_BtnEditBiases` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_end_4dp |
| `Widget.App.Preserved.MaterialButton.ViewLoreSuggestion_BtnApprove` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TonalButton` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_start_4dp |
| `Widget.App.Preserved.MaterialButton.ViewMemoryPendingCard_PendingImportance` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp; android:minHeight = @dimen/preserved_com_google_android_material_button_material_button_min_height_32dp |
| `Widget.App.Preserved.MaterialButton.ViewSummarySection_SummarySectionRewrite` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline` | android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_layout_margin_top_4dp |
| `Widget.App.Preserved.MaterialButtonToggleGroup.ActivityVoiceBrowser_LocationSegments` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_end_24dp |
| `Widget.App.Preserved.MaterialCardView.ActivityChat_SummarizerOperationChip` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_start_12dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_6dp; android:elevation = @dimen/preserved_com_google_android_material_card_material_card_view_elevation_4dp |
| `Widget.App.Preserved.MaterialCardView.ViewChatNameMin_Root` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp; strokeColor = @color/transparent; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCardView.ViewChatName_Root` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp; cardElevation = @dimen/preserved_com_google_android_material_card_material_card_view_card_elevation_3dp; strokeColor = @color/transparent; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCardView.ViewIncludesPopup_1` | `app/src/main/res/values/themes.xml` | `` | android:minWidth = @dimen/preserved_com_google_android_material_card_material_card_view_min_width_300dp; cardBackgroundColor = ?attr/colorSurfaceContainerHigh; cardCornerRadius = @dimen/preserved_com_google_android_material_card_material_card_view_card_corner_radius_16dp; cardElevation = @dimen/preserved_com_google_android_material_card_material_card_view_card_elevation_8dp; strokeWidth = @dimen/preserved_com_google_android_material_card_material_card_view_stroke_width_0dp |
| `Widget.App.Preserved.MaterialCheckBox.DialogIncludeCondenseHint_IncludeCondenseNeverShow` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_16dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.MaterialCheckBox.ViewDialogResummarizeSection_CheckResummarizeRemember` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.CheckBox` | android:layout_marginHorizontal = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_12dp |
| `Widget.App.Preserved.MaterialCheckBox.ViewLorebookBook_CheckPick` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_checkbox_material_check_box_layout_margin_start_8dp |
| `Widget.App.Preserved.MaterialCheckBox.ViewReviewMemoryCard_ReviewCheck` | `app/src/main/res/values/themes.xml` | `` | android:minWidth = @dimen/preserved_com_google_android_material_checkbox_material_check_box_min_width_0dp; android:minHeight = @dimen/preserved_com_google_android_material_checkbox_material_check_box_min_height_0dp |
| `Widget.App.Preserved.MaterialSwitch.ActivityAlertDebugMenu_SwitchMemoryDebug` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_12dp |
| `Widget.App.Preserved.MaterialSwitch.ActivityImageGallery_SwitchShowLabels` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_4dp |
| `Widget.App.Preserved.MaterialSwitch.ActivityVoiceAdvanced_SwitchEnergyGate` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_12dp |
| `Widget.App.Preserved.MessageMetadataView.ViewAssistantBotMessage_MessageMeta` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_width_0dp; android:layout_marginBottom = @dimen/preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_margin_bottom_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/chat_message_metadata_text_size |
| `Widget.App.Preserved.NestedScrollView.ActivityApiVoiceService_ApiSttScroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.NestedScrollView.ActivityVoiceBrowser_VoiceBrowserContent` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_androidx_core_widget_nested_scroll_view_padding_bottom_12dp |
| `Widget.App.Preserved.NestedScrollView.DialogGeneratedImagePrompt_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_androidx_core_widget_nested_scroll_view_layout_margin_top_8dp; android:maxHeight = @dimen/preserved_androidx_core_widget_nested_scroll_view_max_height_380dp; android:paddingEnd = @dimen/preserved_androidx_core_widget_nested_scroll_view_padding_end_8dp |
| `Widget.App.Preserved.ParameterSectionHeader.ActivityApiEndpointEditor_HeaderStreaming` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_16dp; android:paddingTop = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_padding_top_24dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsLogitSeedBlock_HeaderLogitBias` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsModelSettingsBlock_HeaderTemperature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp; android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_8dp |
| `Widget.App.Preserved.ParameterSectionHeader.ViewQuickSettingsSummarizerBlock_4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp; android:layout_marginStart = @dimen/preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp |
| `Widget.App.Preserved.PortraitAwareMessageTextView.ViewAssistantBotMessage_Message` | `app/src/main/res/values/themes.xml` | `` | android:minWidth = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_min_width_50dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp |
| `Widget.App.Preserved.PortraitAwareMessageTextView.ViewAssistantUserMessage_Message` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorSurface; android:textSize = @dimen/preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp |
| `Widget.App.Preserved.RadioButton.ActivityVoiceAdvanced_RadioDecoderBeam` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_radio_button_text_size_15sp |
| `Widget.App.Preserved.RadioButton.ActivityVoiceSettings_RadioVoiceInputWhisperCloud` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Radio.Flaggable` | android:layout_width = @dimen/preserved_radio_button_layout_width_0dp |
| `Widget.App.Preserved.RadioButton.ActivityVoiceSettings_RadioVoiceInputWhisperLocalUnavailable` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Radio.Unavailable` | android:layout_width = @dimen/preserved_radio_button_layout_width_0dp |
| `Widget.App.Preserved.RadioButton.FragmentReportContent_OptionMessageOnly` | `app/src/main/res/values/themes.xml` | `` | android:paddingVertical = @dimen/preserved_radio_button_padding_vertical_16dp |
| `Widget.App.Preserved.RadioGroup.ActivityVoiceSettings_GroupVoiceInput` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_radio_group_padding_horizontal_20dp |
| `Widget.App.Preserved.RadioGroup.DialogLogExport_LogExportFormat` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_radio_group_padding_horizontal_20dp |
| `Widget.App.Preserved.RadioGroup.FragmentReportContent_RadioGroup3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_radio_group_layout_width_0dp; android:layout_marginStart = @dimen/preserved_radio_group_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_radio_group_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_radio_group_layout_margin_end_24dp |
| `Widget.App.Preserved.RadioGroup.FragmentSelectLanguage_5` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_radio_group_padding_start_24dp; android:paddingEnd = @dimen/preserved_radio_group_padding_end_24dp; android:paddingBottom = @dimen/preserved_radio_group_padding_bottom_84dp |
| `Widget.App.Preserved.RecyclerView.ActivityChatDrawer_DrawerHierarchy` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_4dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_4dp |
| `Widget.App.Preserved.RecyclerView.ActivityImageGallery_RecyclerGallery` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:padding = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_4dp |
| `Widget.App.Preserved.RecyclerView.ActivityMaterial_Carousel2_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:layout_marginStart = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_bottom_24dp |
| `Widget.App.Preserved.RecyclerView.ActivityMaterial_Carousel_Appearance` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_250dp; android:layout_marginStart = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp |
| `Widget.App.Preserved.RecyclerView.ActivityProfileImages_RecyclerGallery` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_horizontal_8dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_16dp |
| `Widget.App.Preserved.RecyclerView.ActivitySearch_SearchResults` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp |
| `Widget.App.Preserved.RecyclerView.ActivityVoiceBrowser_VoicesList` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp |
| `Widget.App.Preserved.RecyclerView.FragmentChatsList_Chats` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp; android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_minus_24dp; android:paddingTop = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_top_40dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_20dp |
| `Widget.App.Preserved.RecyclerView.SheetConversationPreview_PreviewMessages` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp |
| `Widget.App.Preserved.ResponsiveMessageActionsLayout.ViewAssistantBotMessage_AssistantActionRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_bottom_8dp |
| `Widget.App.Preserved.RotationDialView.ActivityProfileImageFraming_RotationDial` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_height_64dp; android:layout_marginTop = @dimen/preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_margin_top_4dp |
| `Widget.App.Preserved.SamplingParameterControl.ViewQuickSettingsModelSettingsBlock_TemperatureSlider` | `app/src/main/res/values/themes.xml` | `Widget.App.SamplingSlider.Container` | android:layout_width = @dimen/preserved_org_teslasoft_assistant_ui_widgets_sampling_parameter_control_layout_width_0dp |
| `Widget.App.Preserved.ScrollView.ActivityActivation_8` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityActiveMemories_Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_scroll_view_padding_bottom_24dp |
| `Widget.App.Preserved.ScrollView.ActivityApiVoiceModels_TtsManagerScroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:paddingBottom = @dimen/preserved_scroll_view_padding_bottom_24dp |
| `Widget.App.Preserved.ScrollView.ActivityEditActivationPrompt_Scroll` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/page_scroll_end_gap_compact; android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityLocalWhisperModels_ModelsScroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_scroll_view_layout_margin_top_8dp |
| `Widget.App.Preserved.ScrollView.ActivityLogExport_Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityLogs_14` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_scroll_view_layout_margin_top_16dp; android:layout_marginBottom = @dimen/preserved_scroll_view_layout_margin_bottom_16dp |
| `Widget.App.Preserved.ScrollView.ActivityLorebookDebug_Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp; android:padding = @dimen/preserved_scroll_view_padding_16dp |
| `Widget.App.Preserved.ScrollView.ActivityModelRuleEditor_Scroll` | `app/src/main/res/values/themes.xml` | `Widget.App.ModelRuleEditor.Scroll` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivitySystemPromptEditor_Scroll` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/page_scroll_end_gap; android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.ActivityVoiceSettings_Root` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_scroll_view_layout_height_0dp |
| `Widget.App.Preserved.ScrollView.FragmentSelectLanguage_3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_scroll_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_scroll_view_layout_margin_top_24dp |
| `Widget.App.Preserved.Slider.ActivityProfileImageFraming_FramingZoomSlider` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_top_4dp |
| `Widget.App.Preserved.Slider.FragmentEditApiEndpoint_SliderTemperature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_slider_slider_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_start_20dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_slider_slider_layout_margin_end_20dp |
| `Widget.App.Preserved.Space.ActivityApiVoiceService_16` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_space_layout_width_0dp; android:layout_height = @dimen/preserved_space_layout_height_0dp |
| `Widget.App.Preserved.Space.ActivityCharacterCard_14` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_space_layout_height_12dp |
| `Widget.App.Preserved.Space.ViewAssistantBotMessage_21` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_space_layout_width_0dp; android:layout_height = @dimen/preserved_space_layout_height_1dp |
| `Widget.App.Preserved.SquareFrameLayout.ViewProfileImageTile_TileRoot` | `app/src/main/res/values/themes.xml` | `` | android:layout_margin = @dimen/preserved_org_teslasoft_assistant_ui_views_square_frame_layout_layout_margin_4dp; android:background = @drawable/bg_gallery_tile_placeholder; android:foreground = ?attr/selectableItemBackground |
| `Widget.App.Preserved.TextInputEditText.ActivityActivation_Password` | `app/src/main/res/values/themes.xml` | `` | android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityApiEndpointEditor_FieldContextWindow` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:textColorHint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityApiEndpointEditor_FieldLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:textColorHint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityApiVoiceService_ApiSttVocabularyField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:textColorHint = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityCampaignDetail_FieldCampaignQuestAnchor` | `app/src/main/res/values/themes.xml` | `` | android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.ActivityCharacterCard_FieldCardSpecies` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.ActivityEditActivationPrompt_FieldPrompt` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ActivityEditActivationPrompt_FieldTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp |
| `Widget.App.Preserved.TextInputEditText.ActivityEditLorebook_FieldDescription` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ActivityEditLorebook_FieldTag` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp |
| `Widget.App.Preserved.TextInputEditText.ActivityMemoryAssistantAdvancedSettings_FieldMaxSuggestions` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.NumberBlank` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp |
| `Widget.App.Preserved.TextInputEditText.ActivityMemoryList_FieldSearch` | `app/src/main/res/values/themes.xml` | `` | android:textColorHint = ?attr/appMemorySearchHintColor |
| `Widget.App.Preserved.TextInputEditText.ActivityVoiceAdvanced_FieldInitialPrompt` | `app/src/main/res/values/themes.xml` | `` | android:gravity = top&#124;start; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.ActivityVoiceBrowser_ManualVoiceId` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp |
| `Widget.App.Preserved.TextInputEditText.ActivityVoiceBrowser_VoicePreviewText` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.DialogEditChatTitle_ChatTitleEditText` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.DialogGeneratedImagePrompt_SummaryDialogField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_4dp; android:gravity = top |
| `Widget.App.Preserved.TextInputEditText.DialogIncludeEdit_IncludeEditText` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:gravity = top; android:maxHeight = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_max_height_260dp |
| `Widget.App.Preserved.TextInputEditText.DialogVoiceIdentity_VoiceIdentityName` | `app/src/main/res/values/themes.xml` | `Widget.App.VoiceIdentityDialog.Name` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp |
| `Widget.App.Preserved.TextInputEditText.FragmentActivationPrompt_PromptInput` | `app/src/main/res/values/themes.xml` | `` | android:gravity = top&#124;start; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentAddChat_FieldName` | `app/src/main/res/values/themes.xml` | `` | android:backgroundTint = ?attr/appFieldAccentTextColor; android:textColor = ?attr/colorPrimary; android:textColorHighlight = ?attr/colorSurfaceContainerHigh; android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentEditApiEndpoint_FieldApiKey` | `app/src/main/res/values/themes.xml` | `` | android:textColorLink = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.FragmentReportContent_FieldAdditionalInfo` | `app/src/main/res/values/themes.xml` | `` | android:gravity = start&#124;top |
| `Widget.App.Preserved.TextInputEditText.FragmentSelectVoice_FieldSearchText` | `app/src/main/res/values/themes.xml` | `` | android:textColorHint = ?attr/appMaterialFieldTextColor |
| `Widget.App.Preserved.TextInputEditText.ViewPromptVariantEditor_FieldPrompt` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp; android:background = @android:color/transparent; android:padding = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_padding_12dp; android:gravity = top&#124;start |
| `Widget.App.Preserved.TextInputEditText.ViewQuickSettingsSummarizerBlock_FieldSummarizerWindow` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_12dp |
| `Widget.App.Preserved.TextInputEditText.ViewSummarySection_SummarySectionText` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp; android:gravity = top |
| `Widget.App.Preserved.TextInputLayout.ActivityActivation_TextInputLayout` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp; boxStrokeColor = @drawable/box_stroke_color |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_10` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_12` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCampaignDetail_14` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryCastStatus` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryChanges` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryCondition` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryDescription` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryDisposition` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryHolder` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryIdentity` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryName` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryQuantity` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntrySignificance` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityCardEntryEditor_LayoutEntryTagInput` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_4dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_4dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_4dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_4dp |
| `Widget.App.Preserved.TextInputLayout.ActivityImageGallery_ColumnsDropdownLayout` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_84dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp |
| `Widget.App.Preserved.TextInputLayout.ActivityImageGallery_SortDropdownLayout` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_11` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_9` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLogitBiasList_TextInputLayout13` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityLorebooksList_TextInputLayoutSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryAssistantAdvancedSettings_41` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryAssistantAdvancedSettings_46` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryEditor_44` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryListSimple_SearchBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_16dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:textColorHint = ?attr/appMemorySearchHintColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityMemoryList_SearchBar` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:textColorHint = ?attr/appMemorySearchHintColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.ActivityProfileImages_FilterDropdownLayout` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.GalleryFilter` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_130dp |
| `Widget.App.Preserved.TextInputLayout.ActivityVoiceAdvanced_LayoutInitialPrompt` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_10` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_12` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_14` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.ActivityWorldDetail_16` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp |
| `Widget.App.Preserved.TextInputLayout.DialogFineRotation_FineRotationInputLayout` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox` | android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp |
| `Widget.App.Preserved.TextInputLayout.FragmentActivationPrompt_PromptInputLayout` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_24dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_24dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_24dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_24dp |
| `Widget.App.Preserved.TextInputLayout.FragmentAddChat_4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:textColor = ?attr/colorPrimary; android:textColorHint = ?attr/appMaterialFieldTextColor; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp; boxStrokeColor = @drawable/box_stroke_color; boxStrokeErrorColor = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.TextInputLayout.FragmentEditApiEndpoint_TextInputLayout10` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.FragmentReportContent_TextInputLayout2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; boxCornerRadiusBottomEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp; boxCornerRadiusBottomStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp; boxCornerRadiusTopEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp; boxCornerRadiusTopStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp |
| `Widget.App.Preserved.TextInputLayout.FragmentSelectVoice_FieldSearch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp; android:layout_marginStart = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp; android:textColorHint = ?attr/appMaterialFieldTextColor; boxStrokeColor = @drawable/box_stroke_color |
| `Widget.App.Preserved.TextInputLayout.ViewReviewMemoryCard_18` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox.Dense` | android:layout_marginTop = @dimen/preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ActivityAboutNew_AppVer` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_8dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityAboutNew_TextView78` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_28sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView21` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:background = @drawable/btn_tip2; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appErrorIndicatorColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityActivation_TextView47` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:textColor = ?attr/colorPrimary |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_7` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_8` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_24dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_TextIndexStatus` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAdvancedMemorySettings_TextMemoryStatus` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityAiSystemSettings_7` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_10` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_11` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAlertDebugMenu_15` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_43` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_44` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_72` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_ImageCapabilityEmpty` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp |
| `Widget.App.Preserved.TextView.ActivityApiEndpointEditor_TextFieldLabelError` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityApiVoiceModels_TtsEndpoint` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp |
| `Widget.App.Preserved.TextView.ActivityApiVoiceModels_TtsProviderValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector.Value` | android:minHeight = @dimen/tts_manager_action_height; android:gravity = center_vertical&#124;end |
| `Widget.App.Preserved.TextView.ActivityApiVoiceService_ApiSttVocabularyCount` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Counter.Limit` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_10` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_12` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityAudioDebugging_13` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_28dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_31` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_20dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_9` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCampaignStatusValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCardWarning` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextCardWordCount` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_card_count; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_10dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCampaignDetail_TextSaveFirst` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityCardEntryEditor_37` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCardEntryEditor_LabelEntryKind` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityCharacterCard_11` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivityChatDrawer_3` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_22sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityChatStorageLocked_StorageLockedBody` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/colorOnSurfaceVariant; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivityChatStorageLocked_StorageLockedTitle` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorOnSurface; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivityChat_ChatActivityTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.HeaderTitle` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityChat_HealthBannerText` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityChat_SummarizerOperationText` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:maxWidth = @dimen/preserved_text_view_max_width_260dp; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_8` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_FieldRoutingType` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextPreferredOrder` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextProviderStatus` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityChooseProvider_TextProviderWarning` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCompanionDetail_8` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityCompanionDetail_TextCompanionName` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_22sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityConversationSummary_TextCondensedStatus` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivityCrash_10` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_text_view_layout_height_30dp; android:gravity = left&#124;center_vertical; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityCrash_TextError` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_LabelFieldPrompt` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_18dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_LabelFieldTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditActivationPrompt_TextFieldTitleError` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityEditLorebook_HintFieldName` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Hint` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPersonaNameError` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPresentationCounter` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Counter` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextPresentationError` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_24dp |
| `Widget.App.Preserved.TextView.ActivityEditUserPersona_TextShortDescriptionWarning` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Error` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:gravity = end |
| `Widget.App.Preserved.TextView.ActivityImageGallery_BtnSelect` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_text_view_layout_height_48dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityImageGallery_EmptyState` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:padding = @dimen/preserved_text_view_padding_32dp; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ActivityImageGallery_TextInlineStatus` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:background = ?attr/colorSurfaceContainerHigh; android:padding = @dimen/preserved_text_view_padding_12dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ActivityImageGallery_TextShowLabels` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackground; android:padding = @dimen/preserved_text_view_padding_4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityLegacyChatConverter_TextConversionStatus` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivityLocalWhisperModels_ActiveModelLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityLocalWhisperModels_StorageUsedLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityLogCabin_13` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityLorebookDebug_DebugText` | `app/src/main/res/values/themes.xml` | `` | android:fontFamily = monospace; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityLorebookEntries_BookDescription` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityLorebooksList_9` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp |
| `Widget.App.Preserved.TextView.ActivityLorebooksList_BtnModeLorebooks` | `app/src/main/res/values/themes.xml` | `` | android:padding = @dimen/preserved_text_view_padding_8dp; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistantAdvancedSettings_44` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_13` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_16` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_22` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_23` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_AnalysisHeading` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp; android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_AnalysisPercent` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_FactPending` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_FactSinceRun` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_LinkViewPending` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:gravity = center; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_NotReadyLabel` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_RecentHeader` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_StatusDetails` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_StatusLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_14dp; android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryAssistant_TextHint` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryBackupRestore_CompanionBackupProgressText` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityMemoryBackupRestore_TextManualLocation` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryControls_TextEngineNeedsModel` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryControls_TextMemoryEngineValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_DropdownTargets` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:background = @drawable/bg_dropdown_box; android:padding = @dimen/preserved_text_view_padding_10dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_TextNeedsTarget` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityMemoryEditor_TextTargetsHeading` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryList_EmptyView` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_32dp; android:gravity = center; android:paddingTop = @dimen/preserved_text_view_padding_top_48dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityMemoryPossibleMatchReview_ReviewSelectHint` | `app/src/main/res/values/themes.xml` | `` | android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityModelCleanup_TextReportGenerated` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityModelCleanup_TextUncheckedEndpoints` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/colorError |
| `Widget.App.Preserved.TextView.ActivityProfileImageFraming_13` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:gravity = center; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ActivityProfileImageFraming_FineRotationReadout` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_text_view_layout_height_48dp; android:background = ?attr/selectableItemBackground; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_72dp; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_BtnSelect` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:minHeight = @dimen/preserved_text_view_min_height_48dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextEmptyBody` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextEmptyTitle` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextInlineStatus` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/colorSurfaceContainerHigh; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_16dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_10dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextSelectAllShown` | `app/src/main/res/values/themes.xml` | `` | android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:minWidth = @dimen/preserved_text_view_min_width_48dp; android:minHeight = @dimen/preserved_text_view_min_height_48dp; android:maxWidth = @dimen/preserved_text_view_max_width_140dp; android:padding = @dimen/preserved_text_view_padding_8dp; android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityProfileImages_TextSelectionCount` | `app/src/main/res/values/themes.xml` | `Widget.App.HeaderTitle.Selection` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_4dp |
| `Widget.App.Preserved.TextView.ActivityProviderFilterPanel_ValueAlphabetical` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityPurpose_TextView4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityReasoningSettings_TextThinkingValue` | `app/src/main/res/values/themes.xml` | `` | android:gravity = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_10` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_15` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_30` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_9` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextPasswordError` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextRecoveryCode` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:background = @drawable/expandable_window_background_16; android:fontFamily = monospace; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityRecoveryBackup_TextResultDetail` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityRoleplayHub_7` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.ActivitySearch_SearchStatus` | `app/src/main/res/values/themes.xml` | `Widget.App.Search.Status` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerEndpointValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerModelValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ActivitySummarizerSettings_TextSummarizerRoutingValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp |
| `Widget.App.Preserved.TextView.ActivitySystemPromptsList_EmptyView` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginHorizontal = @dimen/preserved_text_view_layout_margin_horizontal_32dp; android:gravity = center; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityTerms_TextView4` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityTtsProviderFilters_TtsSortAlphabetical` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp |
| `Widget.App.Preserved.TextView.ActivityTtsProviderPicker_TextProviderPickerIntro` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_11` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_12` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_41` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_28dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_43` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_6` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_7` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_24dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_8` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ActivityVoiceAdvanced_LabelMinRms` | `app/src/main/res/values/themes.xml` | `` | android:paddingTop = @dimen/preserved_text_view_padding_top_20dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_15` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_17` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_0dp; android:gravity = center_horizontal |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_24` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_0dp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_6` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_20dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_7` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_ProviderDropdown` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityVoiceBrowser_VoiceStateMessage` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:gravity = center |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_19` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_4dp; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_20dp |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_34` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_20dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_20dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_51` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_20dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_20dp |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_57` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_20dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_20dp |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_59` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_12dp |
| `Widget.App.Preserved.TextView.ActivityVoiceSettings_6` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.ActivityWelcome_TextView` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:gravity = center; android:textColor = ?attr/appDecorativeTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ActivityWelcome_TextView2` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_32dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_36dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_32dp; android:gravity = center; android:textColor = ?attr/appDecorativeSecondaryTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailDateAdded` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:gravity = center_horizontal; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailStatus` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:gravity = center_horizontal; android:textColor = ?attr/colorError; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.BottomSheetProfileImageDetail_TextDetailUsageTotal` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.DialogChatExport_4` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.DialogChatRestoreConflict_7` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp |
| `Widget.App.Preserved.TextView.DialogGeneratedImagePrompt_PromptDialogTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.DialogGeneratedImagePrompt_SummaryDialogText` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseHint_2` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_8dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseProgress_IncludeCondenseStatus` | `app/src/main/res/values/themes.xml` | `` | android:gravity = center; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_16dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.DialogIncludeCondenseProgress_IncludeFailureDetail` | `app/src/main/res/values/themes.xml` | `Widget.App.FailureDetail` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp |
| `Widget.App.Preserved.TextView.DialogLogExport_2` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp |
| `Widget.App.Preserved.TextView.FragmentActivationPrompt_PromptDesc` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.FragmentActivationPrompt_TextView6` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentChatsList_ActivityChatsTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_ApiNote` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_8dp; android:background = @drawable/btn_tip1; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appSuccessTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_LabelTemperature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_28dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_LabelTopP` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_28dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_28dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentEditApiEndpoint_TextDialogTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentQuickSettings_TextView65` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_8dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView13` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView16` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView28` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp; android:background = @drawable/btn_tip2; android:padding = @dimen/preserved_text_view_padding_16dp; android:textColor = ?attr/appErrorIndicatorColor |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView45` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentReportContent_TextView48` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_24dp |
| `Widget.App.Preserved.TextView.FragmentSelectVoice_TtsSelectorTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_24dp; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_24sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.FragmentTile_TileSubtitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ItemLocalWhisperModel_DownloadProgressLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ItemLocalWhisperModel_ModelDescription` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ItemLocalWhisperModel_ModelMeta` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ItemLocalWhisperModel_ModelName` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.SheetConversationPreview_PreviewStartTime` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_0dp |
| `Widget.App.Preserved.TextView.ViewActivationPromptItem_ActivationLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewActivationPromptItem_ActivationPrompt` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewApiEndpointItem_EndpointHost` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp |
| `Widget.App.Preserved.TextView.ViewArchivistRunRow_RunBadge` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewArchivistRunRow_RunStatus` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_17` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_BubbleName` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginBottom = @dimen/chat_name_body_gap; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_GeneratedImageError` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_220dp; android:gravity = center; android:textColor = ?attr/appTextColor |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_StatusMarker` | `app/src/main/res/values/themes.xml` | `Widget.App.FailureDetail` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:paddingTop = @dimen/preserved_text_view_padding_top_2dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_2dp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_Username` | `app/src/main/res/values/themes.xml` | `Widget.App.Bookmark.SpeakerMarker` | android:layout_marginStart = @dimen/chat_name_portrait_edge_inset; android:layout_marginTop = @dimen/chat_name_portrait_top; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewAssistantBotMessage_VersionCount` | `app/src/main/res/values/themes.xml` | `Widget.App.ResponseVersion.Count` | android:background = ?attr/selectableItemBackgroundBorderless |
| `Widget.App.Preserved.TextView.ViewAssistantUserMessage_Username` | `app/src/main/res/values/themes.xml` | `Widget.App.Bookmark.SpeakerMarker` | android:layout_marginTop = @dimen/chat_name_portrait_top; android:layout_marginEnd = @dimen/chat_name_portrait_edge_inset; android:textColor = ?attr/colorSurface; android:textSize = @dimen/preserved_text_view_text_size_21sp |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryBadge` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/preserved_text_view_text_size_11sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryDesc` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp |
| `Widget.App.Preserved.TextView.ViewCardEntry_EntryName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewChatNameMin_ModelName` | `app/src/main/res/values/themes.xml` | `` | android:alpha = 0.5; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_ChatFirstMessage` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_MemoryMarker` | `app/src/main/res/values/themes.xml` | `` | android:alpha = 0.7; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ViewChatName_ModelName` | `app/src/main/res/values/themes.xml` | `` | android:alpha = 0.7; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewChatName_Name` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/preserved_text_view_text_size_18sp |
| `Widget.App.Preserved.TextView.ViewChatName_TextModel` | `app/src/main/res/values/themes.xml` | `` | android:alpha = 0.5; android:textColor = ?attr/appTextMarkerColor; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewChatSelectionBar_ChatSelectionCount` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.SelectionBar.Count` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewChatSelectionBar_ChatSelectionHint` | `app/src/main/res/values/themes.xml` | `Widget.App.Chat.SelectionBar.Hint` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewConversationPreviewMessage_PreviewText` | `app/src/main/res/values/themes.xml` | `Widget.App.Screen.Intro` | android:paddingTop = @dimen/preserved_text_view_padding_top_4dp |
| `Widget.App.Preserved.TextView.ViewDialogHintToggle_TextHintToggle` | `app/src/main/res/values/themes.xml` | `Widget.App.CheckOption.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_0dp |
| `Widget.App.Preserved.TextView.ViewEmbeddingModelRow_ModelRowProgressLabel` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_12sp |
| `Widget.App.Preserved.TextView.ViewExperimentalPrimaryModel_ExperimentalModelRemove` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickSettings.Segment.Bottom` | android:textColor = ?attr/colorPrimary; android:gravity = center; android:minHeight = @dimen/parallel_response_tab_touch_target |
| `Widget.App.Preserved.TextView.ViewFlatChatRow_FlatChatTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.FlatChatRow.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewGeneratedImageGalleryTile_TextChatName` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewGeneratedImageGalleryTile_TextCreatedDate` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewImageConfirmationCard_ConfirmationPrompt` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_8dp |
| `Widget.App.Preserved.TextView.ViewImageSettingBoolean_ImageSettingLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.ImageGeneration.Label` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewImageSettingStatus_ImageSettingValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:gravity = end |
| `Widget.App.Preserved.TextView.ViewIncludeCollapsed_IncludeCollapsedText` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Name` | android:textColor = ?attr/colorPrimary; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewIncludeSummaryItem_SummaryItemFormat` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Weight` | android:gravity = start |
| `Widget.App.Preserved.TextView.ViewIncludeSummaryItem_SummaryItemName` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Name` | android:gravity = start |
| `Widget.App.Preserved.TextView.ViewIncludeSummary_IncludeSummaryLabel` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemNotice` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_text_view_padding_start_36dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_12dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopupItem_IncludesPopupItemWeight` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewIncludesPopup_IncludesPopupTitle` | `app/src/main/res/values/themes.xml` | `` | android:paddingStart = @dimen/preserved_text_view_padding_start_8dp; android:paddingTop = @dimen/preserved_text_view_padding_top_4dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_8dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLogitBiasConfigItem_ConfigLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLogitBiasConfigItem_TokensCount` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor |
| `Widget.App.Preserved.TextView.ViewLogitBiasItem_TextToken` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLoreSuggestion_SuggestionAssign` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.Value` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_10dp |
| `Widget.App.Preserved.TextView.ViewLoreSuggestion_SuggestionTriggers` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLorebookBook_BookCount` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_14sp |
| `Widget.App.Preserved.TextView.ViewLorebookBook_BookDescription` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewLorebookCheckRow_RowDescription` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewLorebookCheckRow_RowName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewLorebookItem_MemoryTriggers` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_12sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingContent` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingTags` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewMemoryPendingCard_PendingTitle` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_ActionAccept` | `app/src/main/res/values/themes.xml` | `` | android:paddingVertical = @dimen/preserved_text_view_padding_vertical_6dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_18dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_ActionAddCard` | `app/src/main/res/values/themes.xml` | `` | android:paddingVertical = @dimen/preserved_text_view_padding_vertical_6dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_15sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowBadge` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:background = @drawable/memory_badge_bg; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_8dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = ?attr/colorOnTertiaryContainer; android:textSize = @dimen/preserved_text_view_text_size_11sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowNote` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_13sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowSubtitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_2dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_12dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowTags` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewMemoryRow_RowTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_12dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_12dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_17sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewMemorySectionHeader_RowHeader` | `app/src/main/res/values/themes.xml` | `` | android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_24dp; android:paddingTop = @dimen/preserved_text_view_padding_top_20dp; android:paddingBottom = @dimen/preserved_text_view_padding_bottom_4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_14sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewModelProviderControls_TextModel` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.Value` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewModel_VoiceName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_8dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_12dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; layout_goneMarginStart = @dimen/preserved_text_view_layout_gone_margin_start_16dp |
| `Widget.App.Preserved.TextView.ViewParameterSectionHeader_ParameterTitle` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewProfileImageTile_TextStatusLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_margin = @dimen/preserved_text_view_layout_margin_4dp; android:background = @drawable/bg_gallery_tile_label; android:paddingHorizontal = @dimen/preserved_text_view_padding_horizontal_6dp; android:paddingVertical = @dimen/preserved_text_view_padding_vertical_2dp; android:textColor = @android:color/white; android:textSize = @dimen/preserved_text_view_text_size_11sp |
| `Widget.App.Preserved.TextView.ViewPromptVariantEditor_PromptTabName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:paddingStart = @dimen/preserved_text_view_padding_start_12dp; android:paddingTop = @dimen/preserved_text_view_padding_top_10dp; android:paddingEnd = @dimen/preserved_text_view_padding_end_8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewRegenerateUnavailablePopup_2` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_16sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewRegenerateUnavailablePopup_RegenerateUnavailableBody` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/preserved_text_view_text_size_15sp |
| `Widget.App.Preserved.TextView.ViewShapeOption_OptionLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_6dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/preserved_text_view_text_size_13sp |
| `Widget.App.Preserved.TextView.ViewSummarizerErrorEntry_SummarizerErrorEntryText` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` | android:paddingTop = @dimen/preserved_text_view_padding_top_16dp |
| `Widget.App.Preserved.TextView.ViewSystemPromptItem_SystemPromptTitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp; android:layout_marginStart = @dimen/preserved_text_view_layout_margin_start_16dp; android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_16dp; android:layout_marginEnd = @dimen/preserved_text_view_layout_margin_end_16dp; android:layout_marginBottom = @dimen/preserved_text_view_layout_margin_bottom_16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/preserved_text_view_text_size_18sp; android:textStyle = bold |
| `Widget.App.Preserved.TextView.ViewTtsPreferredOrder_TtsOrderName` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = @dimen/preserved_text_view_layout_width_0dp |
| `Widget.App.Preserved.TextView.ViewVoiceFilter_FilterValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginTop = @dimen/preserved_text_view_layout_margin_top_4dp |
| `Widget.App.Preserved.View.ActivityCrash_Divider3` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_view_layout_height_1dp; android:background = ?android:attr/listDivider |
| `Widget.App.Preserved.View.ActivityMemoryAssistant_41` | `app/src/main/res/values/themes.xml` | `` | android:layout_height = @dimen/preserved_view_layout_height_1dp; android:layout_marginTop = @dimen/preserved_view_layout_margin_top_8dp; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Preserved.View.ActivityProfileImages_14` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:layout_height = @dimen/preserved_view_layout_height_0dp |
| `Widget.App.Preserved.View.ViewMemoryPendingCard_6` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:layout_height = @dimen/preserved_view_layout_height_1dp |
| `Widget.App.Preserved.View.ViewParallelResponseControls_ParallelResponseIndicator` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_view_layout_width_0dp; android:background = ?attr/colorPrimary |
| `Widget.App.Preserved.View.ViewProfileImageTile_BadgeBackground` | `app/src/main/res/values/themes.xml` | `` | android:background = @drawable/bg_gallery_selected_badge |
| `Widget.App.Preserved.WebView.ActivityDocumentation_Webview` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_web_view_layout_width_0dp; android:layout_height = @dimen/preserved_web_view_layout_height_0dp; android:layout_marginTop = @dimen/preserved_web_view_layout_margin_top_16dp |
| `Widget.App.Preserved.include.ActivityActivationPromptList_SearchControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivityEditPersona_ChatSignature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/signature_host_inset; android:layout_marginEnd = @dimen/signature_host_inset |
| `Widget.App.Preserved.include.ActivityEditPersona_PromptVariantEditor` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/preserved_include_layout_margin_start_24dp; android:layout_marginTop = @dimen/preserved_include_layout_margin_top_10dp; android:layout_marginEnd = @dimen/preserved_include_layout_margin_end_24dp |
| `Widget.App.Preserved.include.ActivityEditUserPersona_ChatSignature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp; android:layout_marginStart = @dimen/signature_host_inset; android:layout_marginEnd = @dimen/signature_host_inset |
| `Widget.App.Preserved.include.ActivityPersonaList_SearchControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivityPromptMemoryList_SearchControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivitySearch_SearchControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ActivitySummarizerPrompts_PromptVariantEditor` | `app/src/main/res/values/themes.xml` | `` | android:layout_marginTop = @dimen/preserved_include_layout_margin_top_12dp |
| `Widget.App.Preserved.include.ActivitySystemPromptsList_SearchControls` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ViewAssistantBotMessage_5` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.Preserved.include.ViewAssistantUserMessage_29` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/preserved_include_layout_width_0dp |
| `Widget.App.ProgressBar` | `app/src/main/res/values/themes.xml` | `Widget.Material3.LinearProgressIndicator` | indicatorTrackGapSize = @dimen/progress_bar_track_gap; trackStopIndicatorSize = @dimen/progress_bar_stop_indicator |
| `Widget.App.ProgressCircular.Default` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CircularProgressIndicator` |  |
| `Widget.App.ProgressDialog.Bar` | `app/src/main/res/values/themes.xml` | `Widget.App.ProgressBar` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_bar_gap; android:max = 100; android:indeterminate = false; indicatorColor = ?attr/colorAccent; trackThickness = @dimen/progress_dialog_bar_thickness; trackCornerRadius = @dimen/progress_dialog_bar_radius |
| `Widget.App.ProgressDialog.Content` | `app/src/main/res/values/themes.xml` | `Widget.App.Dialog.Content` | android:paddingTop = @dimen/progress_dialog_padding_top |
| `Widget.App.ProgressDialog.Dots` | `app/src/main/res/values/themes.xml` | `Widget.App.ProgressDialog.Status` | android:importantForAccessibility = no |
| `Widget.App.ProgressDialog.Explanation` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_explanation_gap; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/progress_dialog_explanation_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.HeaderRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.ProgressDialog.Model` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_model_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_model_size; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.Percent` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = @dimen/progress_dialog_percent_gap; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_percent_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.Stage` | `app/src/main/res/values/themes.xml` | `Widget.App.ProgressDialog.Model` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_marginTop = 0dp; android:visibility = visible |
| `Widget.App.ProgressDialog.Status` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/progress_dialog_status_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ProgressDialog.StatusRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/progress_dialog_status_gap; android:orientation = horizontal |
| `Widget.App.ProgressDialog.StepTime` | `app/src/main/res/values/themes.xml` | `Widget.App.ProgressDialog.Stage` | android:layout_width = wrap_content; android:layout_weight = 0; android:layout_marginStart = @dimen/progress_dialog_percent_gap; android:gravity = end |
| `Widget.App.ProgressDialog.Title` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/progress_dialog_title_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptEditor.Menu` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_width = @dimen/prompt_editor_action_size; android:layout_height = @dimen/prompt_editor_action_size; android:layout_marginTop = @dimen/prompt_editor_action_top_gap; android:layout_marginEnd = @dimen/prompt_editor_action_end_inset; android:padding = @dimen/prompt_editor_action_no_inset; android:scaleType = centerInside |
| `Widget.App.PromptTab` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = 36dp; android:maxWidth = 160dp; android:gravity = center; android:paddingHorizontal = 14dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/prompt_tab_text_size; android:maxLines = 1; android:ellipsize = end; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptTab.Active` | `app/src/main/res/values/themes.xml` | `Widget.App.PromptTab` | android:textColor = ?attr/appTitleTextColor; android:textStyle = bold |
| `Widget.App.PromptTab.Add` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 36dp; android:layout_height = 36dp; android:background = ?attr/selectableItemBackgroundBorderless; android:gravity = center; android:textColor = ?attr/appTextColor; android:textSize = @dimen/prompt_tab_add_text_size; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.PromptTab.Unused` | `app/src/main/res/values/themes.xml` | `Widget.App.PromptTab` |  |
| `Widget.App.QuickSettings.ActionValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 8dp; android:layout_marginEnd = 16dp; android:gravity = end&#124;center_vertical; android:maxLines = 1; android:ellipsize = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/quick_settings_action_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.QuickSettings.AddLorebook` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = @dimen/quick_settings_segment_gap; android:layout_marginBottom = @dimen/quick_settings_segment_gap; android:textColor = ?attr/colorPrimary; iconTint = ?attr/colorPrimary |
| `Widget.App.QuickSettings.Gear` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:src = @drawable/ic_settings |
| `Widget.App.QuickSettings.LorebookHeading` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal; android:paddingEnd = @dimen/quick_settings_segment_padding_horizontal; android:paddingTop = 8dp; android:paddingBottom = 4dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/quick_settings_lorebook_heading_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.QuickSettings.LorebookRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = @dimen/quick_settings_lorebook_row_min_height; android:gravity = center_vertical; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal |
| `Widget.App.QuickSettings.SeedField` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.NumberBlank` | android:layout_width = @dimen/quick_settings_seed_width; android:layout_marginStart = 8dp; android:layout_marginEnd = 16dp; android:inputType = numberSigned; android:maxLength = 11; android:singleLine = true |
| `Widget.App.QuickSettings.Segment` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/quick_settings_horizontal_margin; android:layout_marginEnd = @dimen/quick_settings_horizontal_margin; android:paddingTop = @dimen/quick_settings_segment_padding_vertical; android:paddingBottom = @dimen/quick_settings_segment_padding_vertical; android:background = @drawable/bg_quick_settings_segment_middle |
| `Widget.App.QuickSettings.Segment.Bottom` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_segment_gap; android:background = @drawable/bg_quick_settings_segment_bottom |
| `Widget.App.QuickSettings.Segment.Middle` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_segment_gap |
| `Widget.App.QuickSettings.Segment.Standalone` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_section_gap; android:background = @drawable/bg_quick_settings_segment_standalone |
| `Widget.App.QuickSettings.Segment.Top` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickSettings.Segment` | android:layout_marginTop = @dimen/quick_settings_section_gap; android:background = @drawable/bg_quick_settings_segment_top |
| `Widget.App.QuickSettings.Switch` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Switch` | android:layout_marginEnd = 10dp |
| `Widget.App.QuickSettings.TextLink` | `app/src/main/res/values/themes.xml` | `Widget.App.TextLink` | android:layout_width = match_parent; android:layout_marginStart = @dimen/quick_settings_horizontal_margin; android:layout_marginEnd = @dimen/quick_settings_horizontal_margin; android:layout_marginTop = @dimen/quick_settings_section_gap |
| `Widget.App.QuickSettings.ToggleRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = @dimen/quick_settings_segment_padding_horizontal |
| `Widget.App.QuickSettings.ToggleRow.Title` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_width = match_parent |
| `Widget.App.QuickTile.EditButton` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:layout_marginEnd = 10dp; android:background = ?attr/selectableItemBackgroundBorderless; android:padding = 8dp; android:scaleType = fitCenter; android:src = @drawable/ic_edit; android:tint = ?attr/colorPrimary |
| `Widget.App.QuickTile.Label` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalLabel` | android:layout_marginStart = 16dp |
| `Widget.App.QuickTile.Value` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_marginStart = 8dp; android:layout_marginEnd = 4dp |
| `Widget.App.RemovableList.Box` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 8dp; android:background = @drawable/bg_field_box; android:padding = 4dp; scrollMaxHeight = @dimen/removable_list_max_height |
| `Widget.App.RemovableList.Label` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Name` | android:ellipsize = end |
| `Widget.App.RemovableList.Remove` | `app/src/main/res/values/themes.xml` | `Widget.App.VoiceBrowser.Remove` |  |
| `Widget.App.RemovableList.Row` | `app/src/main/res/values/themes.xml` | `Widget.App.Include.Row` | android:minHeight = @dimen/removable_list_row_height |
| `Widget.App.ResponseVersion.Chevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 28dp; android:layout_height = 28dp; android:background = @color/transparent; android:padding = 2dp; android:scaleType = centerInside; android:tint = ?attr/colorPrimary |
| `Widget.App.ResponseVersion.Count` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = center; android:minWidth = 40dp; android:paddingStart = 2dp; android:paddingEnd = 2dp; android:paddingTop = 4dp; android:paddingBottom = 4dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/response_version_count_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ResultNotice` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = @dimen/result_notice_padding_vertical; android:paddingBottom = @dimen/result_notice_padding_vertical; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/result_notice_text_size; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.ResultNotice.Holder` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/result_notice_holder_gap |
| `Widget.App.ResultNotice.Static` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:background = @null; android:clickable = false; android:focusable = false |
| `Widget.App.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:gravity = center_vertical; android:minHeight = 56dp; android:orientation = horizontal; android:paddingVertical = 12dp |
| `Widget.App.Row.Chevron` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginStart = 12dp; android:src = @drawable/ic_chevron_right; android:tint = ?attr/appRowSubtitleColor |
| `Widget.App.Row.Cog` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 48dp; android:layout_height = 48dp; android:background = ?attr/selectableItemBackgroundBorderless; android:src = @drawable/ic_settings; android:tint = ?attr/colorControlNormal |
| `Widget.App.Row.Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 36dp; android:layout_height = 36dp; android:layout_marginEnd = 16dp; android:scaleType = centerCrop |
| `Widget.App.Row.Icon.Primary` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Icon` | android:tint = ?attr/colorPrimary |
| `Widget.App.Row.Number` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingTop = @dimen/row_number_padding_top |
| `Widget.App.Row.Number.Field` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.NumberBlank` | android:layout_marginStart = @dimen/row_number_field_gap; android:singleLine = true |
| `Widget.App.Row.ProfileImage` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Icon` | android:layout_width = @dimen/row_profile_image_size; android:layout_height = @dimen/row_profile_image_size |
| `Widget.App.Row.Radio` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CompoundButton.RadioButton` | android:layout_width = match_parent; android:layout_height = wrap_content; android:minHeight = 48dp; android:paddingTop = 8dp; android:paddingBottom = 8dp; android:buttonTint = ?attr/colorPrimary; android:textColor = ?attr/appRowTitleColor; android:textSize = @dimen/row_radio_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Radio.Flaggable` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:textColor = @color/row_radio_flag_text |
| `Widget.App.Row.Radio.Unavailable` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:textColor = ?attr/colorError; android:button = @drawable/ic_close; buttonTint = ?attr/colorError |
| `Widget.App.Row.RadioGroup` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Row.Selector` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/btn_accent_tonal; android:backgroundTint = ?attr/colorSecondaryContainer; android:clickable = true; android:focusable = true; android:paddingTop = 14dp; android:paddingBottom = 14dp |
| `Widget.App.Row.Selector.Flush` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector` | android:background = @null |
| `Widget.App.Row.Selector.Label` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 16dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/row_selector_label_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Selector.Label.Flush` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector.Label` | android:layout_marginStart = 0dp; android:textColor = ?attr/appRowTitleColor; android:textStyle = normal |
| `Widget.App.Row.Selector.Value` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_marginStart = 16dp; android:layout_marginEnd = 16dp; android:ellipsize = marquee; android:focusable = true; android:focusableInTouchMode = true; android:freezesText = true; android:gravity = end; android:marqueeRepeatLimit = marquee_forever; android:scrollHorizontally = true; android:singleLine = true; android:textColor = ?attr/appTextColor |
| `Widget.App.Row.Selector.VoiceLanguage` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Selector` | android:backgroundTint = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Row.Subtitle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appRowSubtitleColor; android:textSize = @dimen/row_subtitle_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Switch` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginStart = 12dp |
| `Widget.App.Row.TextColumn` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:orientation = vertical |
| `Widget.App.Row.Title` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appRowTitleColor; android:textSize = @dimen/row_title_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.Title.Fill` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = 0dp; android:layout_weight = 1 |
| `Widget.App.Row.TitleOnly` | `app/src/main/res/values/themes.xml` | `Widget.App.Row` |  |
| `Widget.App.Row.Toggle` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal; android:paddingTop = 20dp |
| `Widget.App.Row.TrailingStatus.Error` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = 48dp; android:gravity = center_vertical&#124;end; android:paddingHorizontal = 12dp; android:textColor = ?attr/colorError; android:textSize = @dimen/row_trailing_status_error_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Row.WithSubtitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Row` |  |
| `Widget.App.SamplingSlider.Container` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/sampling_slider_section_gap; android:gravity = center_vertical; android:orientation = horizontal; android:paddingHorizontal = @dimen/quick_settings_segment_padding_horizontal; android:layoutDirection = ltr |
| `Widget.App.SamplingSlider.Control` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Slider` | android:layout_width = 0dp; android:layout_weight = 1; android:layout_height = wrap_content; android:layout_marginStart = @dimen/sampling_slider_horizontal_margin; android:layout_marginEnd = @dimen/sampling_slider_horizontal_margin; labelBehavior = gone; tickVisible = false; trackHeight = @dimen/sampling_slider_track_height; thumbRadius = @dimen/sampling_slider_thumb_radius; trackCornerRadius = @dimen/sampling_slider_track_height; trackColorActive = ?attr/colorPrimary; trackColorInactive = ?attr/colorSurfaceVariant; thumbColor = ?attr/colorPrimary; haloColor = ?attr/colorPrimary; trackStopIndicatorSize = 0dp |
| `Widget.App.SamplingSlider.Value` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = wrap_content; android:minWidth = 0dp; android:layout_height = wrap_content; android:layout_marginTop = 0dp; android:layout_marginStart = @dimen/sampling_slider_inline_gap; android:minHeight = @dimen/sampling_slider_value_min_height; android:paddingHorizontal = @dimen/sampling_slider_value_padding_horizontal; android:paddingVertical = @dimen/sampling_slider_value_padding_vertical; android:gravity = center; android:inputType = numberDecimal&#124;numberSigned; android:maxLines = 1; android:selectAllOnFocus = true; android:singleLine = true; android:textColor = ?attr/appTextColor; android:textSize = @dimen/sampling_slider_value_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SaveIcon.Error` | `app/src/main/res/values/themes.xml` | `` | android:tint = ?attr/colorError |
| `Widget.App.SaveIcon.Success` | `app/src/main/res/values/themes.xml` | `` | android:tint = @color/light_green |
| `Widget.App.Screen.Intro` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:textColor = ?attr/appTitleTextColor; android:textSize = @dimen/screen_intro_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Screen.Intro.PageTop` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:paddingTop = @dimen/screen_intro_page_top_gap |
| `Widget.App.Search.Status` | `app/src/main/res/values/themes.xml` | `` | android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/search_status_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchPill` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = @dimen/search_pill_height; android:layout_marginTop = @dimen/model_picker_section_gap; android:background = @drawable/bg_search_pill |
| `Widget.App.SearchPill.Divider` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/search_pill_divider_width; android:layout_height = 0dp; android:layout_marginTop = @dimen/search_pill_divider_inset; android:layout_marginBottom = @dimen/search_pill_divider_inset; android:background = ?attr/colorOutline |
| `Widget.App.SearchPill.Field` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = match_parent; android:background = @android:color/transparent; android:paddingEnd = @dimen/search_pill_field_padding_end; android:singleLine = true; android:textColor = ?attr/appTextColor; android:textColorHint = ?attr/appSubtleTextColor; android:textSize = @dimen/search_pill_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchPill.Icon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/search_pill_icon_size; android:layout_height = @dimen/search_pill_icon_size; android:padding = @dimen/search_pill_icon_padding; android:scaleType = fitCenter; android:tint = ?attr/appSubtleTextColor; android:importantForAccessibility = no |
| `Widget.App.SearchPill.InPanel` | `app/src/main/res/values/themes.xml` | `Widget.App.SearchPill` | android:layout_marginTop = 0dp; android:orientation = horizontal; android:gravity = center_vertical |
| `Widget.App.SearchPill.Scope` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = match_parent; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:drawableEnd = @drawable/ic_chevron_down; android:drawableTint = @color/dropdown_text; android:drawablePadding = @dimen/search_pill_scope_chevron_gap; android:ellipsize = end; android:gravity = center_vertical&#124;start; android:maxLines = 1; android:paddingStart = @dimen/search_pill_scope_padding_start; android:paddingEnd = @dimen/search_pill_scope_padding_end; android:textColor = @color/dropdown_text; android:textSize = @dimen/search_pill_scope_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SearchTest.ActionRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/search_test_action_gap; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.SearchTest.Card` | `app/src/main/res/values/themes.xml` | `Widget.App.MemoryBrowser.Card` | android:layout_marginHorizontal = @dimen/search_test_card_margin_horizontal; android:orientation = vertical; android:padding = @dimen/search_test_card_padding |
| `Widget.App.SearchTest.Detail` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/search_test_card_line_gap |
| `Widget.App.SearchTest.GroupTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:paddingTop = @dimen/search_test_group_gap |
| `Widget.App.SearchTest.MemoryText` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` |  |
| `Widget.App.SearchTest.Outcome` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:paddingTop = @dimen/search_test_card_line_gap; android:textStyle = bold |
| `Widget.App.SearchTest.Preview` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:textColor = ?attr/appTextColor; android:textIsSelectable = true; android:textSize = @dimen/search_test_preview_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Hint` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = 8dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/section_hint_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Status` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Hint` |  |
| `Widget.App.Section.Title` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:paddingTop = 24dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/section_title_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Section.Title.BeforeField` | `app/src/main/res/values/themes.xml` | `Widget.App.Section.Title` | android:paddingBottom = @dimen/section_title_field_gap |
| `Widget.App.SegmentedPill` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = @dimen/segmented_pill_height; android:background = @drawable/bg_segmented_pill; android:padding = @dimen/segmented_pill_inset; android:orientation = horizontal; segmentThumbColor = ?attr/colorSecondaryContainer; segmentAnimationMs = @integer/segmented_pill_animation_ms |
| `Widget.App.SegmentedPill.Option` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = match_parent; android:layout_weight = 1; android:gravity = center; android:maxLines = 1; android:ellipsize = end; android:paddingHorizontal = @dimen/segmented_pill_option_padding; android:textColor = @color/segmented_pill_text; android:textSize = @dimen/segmented_pill_text_size; android:background = @android:color/transparent; android:clickable = true; android:focusable = true; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Signature` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Signature.ChangeButton` | `app/src/main/res/values/themes.xml` | `AppButton.Primary.Inline.Centered` | android:layout_marginTop = @dimen/signature_gap |
| `Widget.App.Signature.Preview` | `app/src/main/res/values/themes.xml` | `Widget.App.NameStyle.Preview` | android:layout_marginTop = @dimen/signature_gap |
| `Widget.App.Snackbar.Error.Text` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Snackbar.TextView` | android:maxLines = 2147483647; android:ellipsize = none |
| `Widget.App.SourceLine` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/source_line_gap; android:textColor = ?attr/appTextColor; android:textSize = @dimen/source_line_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.SourceLine.Link` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:minHeight = @dimen/source_link_min_height; android:gravity = center_vertical&#124;start; android:textColor = ?attr/colorPrimary; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true |
| `Widget.App.SourceLines` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:layout_marginTop = @dimen/source_lines_top_gap |
| `Widget.App.SourceLines.Group` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.SourceLines.Group.Following` | `app/src/main/res/values/themes.xml` | `(implicit)` | android:layout_marginTop = @dimen/source_group_gap |
| `Widget.App.StackedSelector` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingTop = @dimen/stacked_selector_padding_vertical; android:paddingBottom = @dimen/stacked_selector_padding_vertical |
| `Widget.App.StackedSelector.Action` | `app/src/main/res/values/themes.xml` | `AppButton.Primary` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/stacked_selector_action_gap |
| `Widget.App.StackedSelector.Gear` | `app/src/main/res/values/themes.xml` | `Widget.App.QuickTile.EditButton` | android:layout_marginStart = @dimen/stacked_selector_gear_gap; android:layout_marginEnd = 0dp; android:src = @drawable/ic_settings |
| `Widget.App.StackedSelector.Group` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.StackedSelector.Value` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue.Fill` |  |
| `Widget.App.StackedSelector.Value.AfterHint` | `app/src/main/res/values/themes.xml` | `Widget.App.StackedSelector.Value.Full` | android:layout_marginTop = @dimen/stacked_selector_action_gap |
| `Widget.App.StackedSelector.Value.Full` | `app/src/main/res/values/themes.xml` | `Widget.App.Dropdown.CanonicalValue` | android:layout_width = match_parent; android:layout_marginTop = @dimen/stacked_selector_value_gap |
| `Widget.App.StackedSelector.ValueLine` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/stacked_selector_value_gap; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.SummarySection.Flag` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 24dp; android:layout_height = 24dp; android:layout_marginEnd = 8dp; android:src = @drawable/ic_bookmark_flag |
| `Widget.App.SummarySection.Header` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:background = @drawable/bg_summary_section_header; android:clickable = true; android:focusable = true; android:paddingStart = 12dp; android:paddingEnd = 12dp; android:paddingTop = 6dp; android:paddingBottom = 6dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/summary_section_header_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.TagEntry.Frame` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_width = 0dp; android:layout_weight = 3; android:layout_marginTop = 0dp; android:padding = 0dp |
| `Widget.App.TagEntry.Input` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:layout_marginTop = 0dp; android:background = @null; android:backgroundTint = @null; backgroundTint = @null; android:minHeight = @dimen/tag_entry_min_height; android:gravity = center_vertical; android:includeFontPadding = true |
| `Widget.App.TagEntry.Row` | `app/src/main/res/values/themes.xml` | `Widget.App.Page.ControlRow` | android:layout_marginTop = @dimen/tag_entry_row_gap; android:baselineAligned = false |
| `Widget.App.TextInput.Default` | `app/src/main/res/values/themes.xml` | `Widget.Material3.TextInputLayout.OutlinedBox` |  |
| `Widget.App.TextLink` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical&#124;start; android:minHeight = @dimen/quick_settings_text_link_min_height; android:paddingStart = 0dp; android:paddingEnd = 0dp; android:textAllCaps = false; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/text_link_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.CacheRate` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginStart = @dimen/usage_card_padding; android:layout_marginEnd = @dimen/usage_card_padding; android:layout_marginBottom = 10dp; android:background = @drawable/bg_usage_cache_rate; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = 11dp; android:paddingEnd = 11dp; android:paddingTop = 9dp; android:paddingBottom = 9dp |
| `Widget.App.Usage.CacheRateLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_cache_rate_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.CacheRateValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_cache_rate_value_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ChatDetailDivider` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.TableDivider` | android:layout_marginStart = @dimen/usage_chat_detail_indent |
| `Widget.App.Usage.ChatDetailLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.TableLabel` | android:paddingStart = @dimen/usage_chat_detail_indent |
| `Widget.App.Usage.ChatTotalLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.TableLabel` | android:textStyle = bold |
| `Widget.App.Usage.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Usage.Header` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; layout_constraintTop_toTopOf = parent |
| `Widget.App.Usage.HeaderBar` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar` |  |
| `Widget.App.Usage.HeaderTitle` | `app/src/main/res/values/themes.xml` | `Widget.App.ActionBar.Title` |  |
| `Widget.App.Usage.ModelCard` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginBottom = 20dp; cardBackgroundColor = ?attr/colorSurface; cardCornerRadius = @dimen/usage_card_corner_radius; cardElevation = 0dp; strokeColor = ?attr/colorOutlineVariant; strokeWidth = @dimen/quick_settings_segment_stroke_width |
| `Widget.App.Usage.ModelFunctions` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.ModelMeta` | android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_functions_text_size; android:textStyle = bold; android:visibility = gone; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelHeader` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:background = @drawable/bg_usage_model_header; android:paddingStart = 14dp; android:paddingTop = 14dp; android:paddingEnd = 14dp; android:paddingBottom = 12dp |
| `Widget.App.Usage.ModelHeaderRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:orientation = horizontal |
| `Widget.App.Usage.ModelMeta` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 3dp; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_meta_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelName` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_name_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ModelTotal` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_model_total_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceCaption` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 8dp; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_caption_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFact` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:gravity = center; android:orientation = vertical |
| `Widget.App.Usage.PriceFactLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_fact_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFactValue` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:gravity = center; android:textColor = ?attr/appUsageModelTextColor; android:textSize = @dimen/usage_price_fact_value_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.PriceFacts` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal |
| `Widget.App.Usage.PricingFooter` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_usage_pricing_footer; android:orientation = vertical; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 11dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 13dp |
| `Widget.App.Usage.ProviderGap` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = 6dp; android:background = ?android:attr/colorBackground |
| `Widget.App.Usage.ProviderHeader` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_usage_provider_header; android:gravity = center_vertical; android:orientation = horizontal; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 13dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 11dp |
| `Widget.App.Usage.ProviderMeta` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Subtitle` | android:layout_marginTop = 3dp; android:textSize = @dimen/usage_provider_meta_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ProviderName` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:textStyle = bold |
| `Widget.App.Usage.ProviderNameColumn` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:orientation = vertical |
| `Widget.App.Usage.ProviderTotal` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_provider_total_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ProviderTotalColumn` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:gravity = end; android:orientation = vertical |
| `Widget.App.Usage.ProviderTotalLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 3dp; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_provider_total_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.Scroll` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = 0dp; android:clipToPadding = false; android:paddingBottom = 24dp; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.Usage.SectionPill` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_gravity = center_horizontal; android:layout_marginTop = 8dp; android:layout_marginBottom = 14dp; android:background = @drawable/bg_usage_section_pill; android:gravity = center; android:paddingStart = 28dp; android:paddingEnd = 28dp; android:paddingTop = 9dp; android:paddingBottom = 9dp; android:textColor = ?attr/colorOnSurface; android:textSize = @dimen/usage_section_pill_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.Sections` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = 16dp; android:paddingEnd = 16dp; android:paddingTop = 16dp |
| `Widget.App.Usage.Stack` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical |
| `Widget.App.Usage.Table` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = @dimen/usage_card_padding; android:paddingTop = 12dp; android:paddingEnd = @dimen/usage_card_padding; android:paddingBottom = 8dp |
| `Widget.App.Usage.TableCost` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.TableQuantity` | android:layout_width = @dimen/usage_cost_column_width |
| `Widget.App.Usage.TableDivider` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = @dimen/usage_table_divider_height; android:background = ?attr/colorOutlineVariant |
| `Widget.App.Usage.TableHeader` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = horizontal; android:paddingBottom = 5dp |
| `Widget.App.Usage.TableHeaderCost` | `app/src/main/res/values/themes.xml` | `Widget.App.Usage.TableHeaderQuantity` | android:layout_width = @dimen/usage_cost_column_width |
| `Widget.App.Usage.TableHeaderLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_table_header_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableHeaderQuantity` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/usage_quantity_column_width; android:layout_height = wrap_content; android:gravity = end; android:textColor = ?attr/appSubtleTextColor; android:textSize = @dimen/usage_table_header_quantity_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:layout_weight = 1; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_table_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableQuantity` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/usage_quantity_column_width; android:layout_height = wrap_content; android:gravity = end; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_table_quantity_text_size; android:textStyle = bold; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TableRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:gravity = center_vertical; android:minHeight = 39dp; android:orientation = horizontal; android:paddingTop = 9dp; android:paddingBottom = 9dp |
| `Widget.App.Usage.TotalBlock` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/colorSurfaceContainerHigh |
| `Widget.App.Usage.TotalCost` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 2dp; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_cost_text_size; android:textStyle = bold; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TotalLabel` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_label_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.TotalLabelRow` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = @dimen/usage_total_top_gap; android:gravity = center_vertical; android:orientation = horizontal; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent |
| `Widget.App.Usage.TotalMeta` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = wrap_content; android:layout_height = wrap_content; android:layout_marginTop = 6dp; android:layout_marginBottom = @dimen/usage_total_bottom_gap; android:textColor = ?attr/appTextColor; android:textSize = @dimen/usage_total_meta_text_size; layout_constraintBottom_toBottomOf = parent; layout_constraintEnd_toEndOf = parent; layout_constraintStart_toStartOf = parent; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.Usage.ZoneDivider` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = @dimen/quick_settings_segment_stroke_width; android:background = ?attr/colorOutlineVariant |
| `Widget.App.VersionTabs.Field` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 0dp; android:layout_height = wrap_content; android:background = @android:color/transparent; android:padding = @dimen/version_tab_field_padding; android:gravity = top&#124;start; android:inputType = textMultiLine&#124;textCapSentences; android:minLines = 10 |
| `Widget.App.VersionTabs.Frame` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = @drawable/bg_prompt_editor |
| `Widget.App.VersionTabs.Menu` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = @dimen/version_tab_menu_size; android:layout_height = @dimen/version_tab_menu_size; android:layout_marginTop = @dimen/version_tab_menu_inset; android:layout_marginEnd = @dimen/version_tab_menu_inset; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; android:tint = ?attr/appSubtleTextColor |
| `Widget.App.VersionTabs.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:layout_marginTop = @dimen/version_tabs_top_gap; singleLine = false; chipSpacingHorizontal = @dimen/version_tab_spacing; chipSpacingVertical = @dimen/version_tab_spacing |
| `Widget.App.VoiceBrowser.Action` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_width = wrap_content; android:layout_height = 56dp; android:minWidth = 72dp; android:paddingHorizontal = 8dp; android:textColor = ?attr/colorPrimary; android:textSize = @dimen/voice_browser_action_text_size; iconTint = ?attr/colorPrimary; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceBrowser.Remove` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 40dp; android:layout_height = 40dp; android:padding = 8dp; android:background = ?attr/selectableItemBackgroundBorderless; android:scaleType = centerInside; android:src = @drawable/ic_close; android:tint = ?attr/colorPrimary |
| `Widget.App.VoiceBrowser.Row` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:background = ?attr/selectableItemBackground; android:clickable = true; android:focusable = true; android:minHeight = 72dp; android:paddingStart = 20dp; android:paddingEnd = 12dp; android:paddingVertical = 8dp |
| `Widget.App.VoiceBrowser.Segment` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.OutlinedButton` | android:layout_width = 0dp; android:layout_height = 48dp; android:layout_weight = 1; android:backgroundTint = @color/voice_browser_segment_background; android:textColor = @color/voice_browser_segment_text; android:textSize = @dimen/voice_browser_segment_text_size; strokeColor = ?attr/appDropdownBorderColor; strokeWidth = 1dp; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceBrowser.SelectedIcon` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = 28dp; android:layout_height = 28dp; android:layout_marginEnd = 32dp; android:tint = ?attr/colorPrimary |
| `Widget.App.VoiceIdentityDialog.Content` | `app/src/main/res/values/themes.xml` | `` | android:layout_width = match_parent; android:layout_height = wrap_content; android:orientation = vertical; android:paddingStart = 24dp; android:paddingTop = 20dp; android:paddingEnd = 24dp; android:paddingBottom = 20dp |
| `Widget.App.VoiceIdentityDialog.IdentifierValue` | `app/src/main/res/values/themes.xml` | `Widget.App.Row.Title` | android:layout_width = match_parent; android:layout_marginTop = 20dp |
| `Widget.App.VoiceIdentityDialog.Name` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Box` | android:minHeight = 56dp; android:gravity = center_vertical&#124;start |
| `Widget.App.VoiceIdentityDialog.Preview` | `app/src/main/res/values/themes.xml` | `Widget.Material3.Button.TextButton` | android:layout_width = 56dp; android:layout_height = 56dp; android:layout_marginStart = 12dp; android:minWidth = 56dp; android:minHeight = 56dp; android:padding = 0dp; android:insetTop = 0dp; android:insetBottom = 0dp; iconPadding = 0dp; iconTint = ?attr/colorPrimary |
| `Widget.App.VoiceIdentityDialog.RadioButton` | `app/src/main/res/values/themes.xml` | `Widget.Material3.CompoundButton.RadioButton` | android:layout_width = 0dp; android:layout_height = 48dp; android:layout_weight = 1; android:buttonTint = ?attr/colorPrimary; android:textColor = ?attr/appTextColor; android:textSize = @dimen/voice_identity_dialog_radio_button_text_size; android:fontFamily = ?attr/appFontFamily |
| `Widget.App.VoiceIdentityDialog.SectionLabel` | `app/src/main/res/values/themes.xml` | `Widget.App.Field.Label` | android:layout_marginTop = 20dp |

### Named Values

| Name | Definition | Kind | Exact Value |
|---|---|---|---|
| `accent_100` | `app/src/main/res/values/colors.xml` | color | `#2d2b36` |
| `accent_100x2` | `app/src/main/res/values/colors.xml` | color | `#302f36` |
| `accent_200` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `accent_250` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `accent_250_static` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `accent_300` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `accent_400` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `accent_50` | `app/src/main/res/values/colors.xml` | color | `#26262A` |
| `accent_500` | `app/src/main/res/values/colors.xml` | color | `#a895e9` |
| `accent_600` | `app/src/main/res/values/colors.xml` | color | `#a895e9` |
| `accent_900` | `app/src/main/res/values/colors.xml` | color | `#d7d0f2` |
| `amoled_accent_100` | `app/src/main/res/values/colors.xml` | color | `#191919` |
| `amoled_accent_200` | `app/src/main/res/values/colors.xml` | color | `#1E1E1E` |
| `amoled_accent_250` | `app/src/main/res/values/colors.xml` | color | `#242424` |
| `amoled_accent_300` | `app/src/main/res/values/colors.xml` | color | `#323232` |
| `amoled_accent_400` | `app/src/main/res/values/colors.xml` | color | `#292929` |
| `amoled_accent_50` | `app/src/main/res/values/colors.xml` | color | `#121212` |
| `amoled_accent_500` | `app/src/main/res/values/colors.xml` | color | `#3F3F3F` |
| `amoled_accent_600` | `app/src/main/res/values/colors.xml` | color | `#3F3F3F` |
| `amoled_accent_900` | `app/src/main/res/values/colors.xml` | color | `#CECECE` |
| `amoled_bottom_navbar` | `app/src/main/res/values/colors.xml` | color | `@color/accent_50` |
| `amoled_button` | `app/src/main/res/values/colors.xml` | color | `@color/accent_100` |
| `amoled_window_background` | `app/src/main/res/values/colors.xml` | color | `#000000` |
| `api_endpoint_image_capability_row_top_margin` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `api_endpoint_image_capability_value_margin_start` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `bg_cat_art` | `app/src/main/res/values/colors.xml` | color | `#1D1D21` |
| `bg_cat_business` | `app/src/main/res/values/colors.xml` | color | `#1F1D21` |
| `bg_cat_culture` | `app/src/main/res/values/colors.xml` | color | `#1C1F1C` |
| `bg_cat_development` | `app/src/main/res/values/colors.xml` | color | `#211E1D` |
| `bg_cat_education` | `app/src/main/res/values/colors.xml` | color | `#1D2121` |
| `bg_cat_entertainment` | `app/src/main/res/values/colors.xml` | color | `#23211D` |
| `bg_cat_food` | `app/src/main/res/values/colors.xml` | color | `#231F1F` |
| `bg_cat_gaming` | `app/src/main/res/values/colors.xml` | color | `#1D1F1B` |
| `bg_cat_health` | `app/src/main/res/values/colors.xml` | color | `#1E211F` |
| `bg_cat_history` | `app/src/main/res/values/colors.xml` | color | `#1C1F1E` |
| `bg_cat_music` | `app/src/main/res/values/colors.xml` | color | `#211D1D` |
| `bg_cat_productivity` | `app/src/main/res/values/colors.xml` | color | `#21211A` |
| `bg_cat_sport` | `app/src/main/res/values/colors.xml` | color | `#1E211E` |
| `bg_cat_tools` | `app/src/main/res/values/colors.xml` | color | `#1A1D23` |
| `bg_cat_tourism` | `app/src/main/res/values/colors.xml` | color | `#242024` |
| `bg_grey` | `app/src/main/res/values/colors.xml` | color | `#1B1B1B` |
| `black` | `app/src/main/res/values/colors.xml` | color | `#ff000000` |
| `blur_background` | `app/src/main/res/values/colors.xml` | color | `#12FFFFFF` |
| `bookmark_action_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `bookmark_action_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `bookmark_counter_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `bookmark_counter_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `bookmark_details_content_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `bookmark_details_notes_lines` | `app/src/main/res/values/integers.xml` | integer | `10` |
| `bookmark_details_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `bookmark_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `bookmark_marker_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `bookmark_panel_side_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `bookmark_search_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `border` | `app/src/main/res/values/colors.xml` | color | `#38FFFFFF` |
| `bottom_navbar` | `app/src/main/res/values/colors.xml` | color | `@color/accent_900` |
| `button` | `app/src/main/res/values/colors.xml` | color | `@color/accent_900` |
| `button_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `card_count_alert` | `app/src/main/res/values/colors.xml` | color | `#E53935` |
| `card_section_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `cat_art` | `app/src/main/res/values/colors.xml` | color | `#B4C1FF` |
| `cat_business` | `app/src/main/res/values/colors.xml` | color | `#E7CBFF` |
| `cat_culture` | `app/src/main/res/values/colors.xml` | color | `#BBFFC2` |
| `cat_development` | `app/src/main/res/values/colors.xml` | color | `#FFE0C5` |
| `cat_education` | `app/src/main/res/values/colors.xml` | color | `#B3FBFF` |
| `cat_entertainment` | `app/src/main/res/values/colors.xml` | color | `#FFDDB4` |
| `cat_food` | `app/src/main/res/values/colors.xml` | color | `#FDBFEF` |
| `cat_gaming` | `app/src/main/res/values/colors.xml` | color | `#CEFFBA` |
| `cat_health` | `app/src/main/res/values/colors.xml` | color | `#B0FFD3` |
| `cat_history` | `app/src/main/res/values/colors.xml` | color | `#AFFFD4` |
| `cat_music` | `app/src/main/res/values/colors.xml` | color | `#FFDDDD` |
| `cat_productivity` | `app/src/main/res/values/colors.xml` | color | `#F6FFB3` |
| `cat_sport` | `app/src/main/res/values/colors.xml` | color | `#C0FFB5` |
| `cat_tools` | `app/src/main/res/values/colors.xml` | color | `#B8D0FF` |
| `cat_tourism` | `app/src/main/res/values/colors.xml` | color | `#FFC1D2` |
| `chart_cell_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `chat_action_menu_blur_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_action_menu_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `chat_activity_popover_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_activity_popover_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `chat_activity_popover_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `chat_activity_popover_margin_end` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/chat_message_ai_right_inset` |
| `chat_activity_popover_margin_start` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/chat_message_speaker_inset` |
| `chat_activity_popover_margin_top` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_activity_popover_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_activity_popover_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_activity_popover_row_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_activity_popover_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `chat_bookmarks_entry_gap` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `chat_bookmarks_notes_min_lines` | `app/src/main/res/values/integers.xml` | integer | `4` |
| `chat_bookmarks_page_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `chat_bookmarks_row_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_bookmarks_side_padding` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_composer_includes_highlight_inset` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `chat_composer_includes_highlight_stroke` | `app/src/main/res/values/dimens.xml` | dimen | `1.5dp` |
| `chat_composer_input_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_composer_input_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `13dp` |
| `chat_generated_image_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_generated_image_error_drawable_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_header_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_header_action_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `chat_header_badge_size` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_header_badge_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `10sp` |
| `chat_header_title_height` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `chat_header_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `chat_image_warning_checkbox_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `chat_image_warning_checkbox_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `chat_indexing_icon_turn_ms` | `app/src/main/res/values/integers.xml` | integer | `1600` |
| `chat_jump_bottom_gap` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `chat_jump_button_height` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `chat_jump_edge_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `chat_jump_icon_alpha` | `app/src/main/res/values/dimens.xml` | dimen | `0.7` |
| `chat_jump_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `13dp` |
| `chat_jump_rail_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_jump_rail_width` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/chat_message_speaker_inset` |
| `chat_list_bookmark_size` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_message_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_message_action_size` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `chat_message_ai_right_inset` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `chat_message_content_padding` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `chat_message_leading_spacing` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `chat_message_metadata_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `12sp` |
| `chat_message_popup_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_message_speaker_inset` | `app/src/main/res/values/dimens.xml` | dimen | `25dp` |
| `chat_message_text_reset_padding` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `chat_message_unit_spacing` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `chat_message_user_left_inset` | `app/src/main/res/values/dimens.xml` | dimen | `49dp` |
| `chat_name_body_gap` | `app/src/main/res/values/dimens.xml` | dimen | `9dp` |
| `chat_name_bubble_edge_offset` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `chat_name_portrait_edge_inset` | `app/src/main/res/values/dimens.xml` | dimen | `127dp` |
| `chat_name_portrait_top` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `chat_outline_scan_progress_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `chat_outline_status_spinner_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_outline_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `chat_portrait_edge_inset` | `app/src/main/res/values/dimens.xml` | dimen | `17dp` |
| `chat_portrait_full_slot_padding` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `chat_portrait_name_gap` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `chat_portrait_size` | `app/src/main/res/values/dimens.xml` | dimen | `96dp` |
| `chat_portrait_text_clearance` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `chat_portrait_text_gap` | `app/src/main/res/values/dimens.xml` | dimen | `9dp` |
| `chat_portrait_top_offset` | `app/src/main/res/values/dimens.xml` | dimen | `-20dp` |
| `chat_portrait_vertical_offset` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `chat_reading_surface_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_selection_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `chat_selection_bar_margin_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_selection_bar_margin_top` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_selection_bar_padding_end` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_selection_bar_padding_start` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `chat_selection_bar_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_selection_count_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `20sp` |
| `chat_selection_hint_margin_top` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `chat_selection_outline_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `21dp` |
| `chat_selection_outline_dash_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `chat_selection_outline_dash_length` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `chat_selection_outline_offset` | `app/src/main/res/values/dimens.xml` | dimen | `5dp` |
| `chat_selection_outline_width` | `app/src/main/res/values/dimens.xml` | dimen | `3dp` |
| `chat_summary_marker_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `chat_text_highlight_edge_zone` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `chat_text_highlight_handle_min_touch` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `chat_text_highlight_scroll_speed_max` | `app/src/main/res/values/dimens.xml` | dimen | `1600dp` |
| `chat_thinking_body_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `chat_thinking_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `chat_thread_loader_hidden_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `chat_version_picker_item_min_width` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `chat_version_picker_item_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `chat_version_picker_item_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `chat_version_picker_padding` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `check_option_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_medium` |
| `colorSurface` | `app/src/main/res/values/colors.xml` | color | `#424250` |
| `companion_editor_bottom_gap` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `companion_editor_field_inset` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `companion_editor_linked_field_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `companion_lorebook_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `companion_lorebook_card_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `companion_lorebook_card_padding_end` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `companion_lorebook_card_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `companion_lorebook_details_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `companion_lorebook_text_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `conversation_indexing_refresh_ms` | `app/src/main/res/values/integers.xml` | integer | `2000` |
| `conversation_mode_selector_animation_ms` | `app/src/main/res/values/integers.xml` | integer | `220` |
| `conversation_mode_selector_choice_min_width` | `app/src/main/res/values/dimens.xml` | dimen | `104dp` |
| `conversation_mode_selector_choice_padding` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `conversation_mode_selector_height` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `conversation_mode_selector_inset` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `conversation_mode_selector_radius` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `delete` | `app/src/main/res/values/colors.xml` | color | `#FFE3E0` |
| `delete_active` | `app/src/main/res/values/colors.xml` | color | `#FF5647` |
| `delete_tint` | `app/src/main/res/values/colors.xml` | color | `#55884C46` |
| `delete_tint_active` | `app/src/main/res/values/colors.xml` | color | `#22FF4333` |
| `dialog_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `dialog_action_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `dialog_action_min_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/chat_message_metadata_text_size` |
| `dialog_action_text_shrink_step` | `app/src/main/res/values/dimens.xml` | dimen | `0.5sp` |
| `dialog_actions_padding_bottom` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `dialog_actions_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `dialog_actions_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `dialog_content_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `dialog_dropdown_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `disabled` | `app/src/main/res/values/colors.xml` | color | `#DD666666` |
| `disabled_background` | `app/src/main/res/values/colors.xml` | color | `#66999999` |
| `disabled_control_alpha` | `app/src/main/res/values/dimens.xml` | dimen | `0.38` |
| `disabled_icon` | `app/src/main/res/values/colors.xml` | color | `#FF999999` |
| `drawer_nested_indent` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `drawer_row_padding_start` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `drawer_slide_duration` | `app/src/main/res/values/integers.xml` | integer | `512` |
| `dropdown_border` | `app/src/main/res/values/colors.xml` | color | `#26FFFFFF` |
| `dropdown_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `5dp` |
| `dropdown_disabled_border` | `app/src/main/res/values/colors.xml` | color | `#14FFFFFF` |
| `dropdown_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `dropdown_trailing_gear_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `dropdown_value_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `error` | `app/src/main/res/values/colors.xml` | color | `#FF6060` |
| `error_report_body_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `error_report_details_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `error_report_heading_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `export_image_matte` | `app/src/main/res/values/colors.xml` | color | `#ff000000` |
| `fab` | `app/src/main/res/values/colors.xml` | color | `@color/accent_100` |
| `failure_detail_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `field_counter_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `field_error_notice_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_medium` |
| `field_error_page_inset` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `field_error_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `field_expandable_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `field_expandable_toggle_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `field_expanded_input_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `field_expanded_input_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `13dp` |
| `field_expanded_input_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `field_expanded_panel_margin_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `field_expanded_panel_margin_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `field_expanded_toggle_margin` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `field_hint_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `field_label_after_row_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `field_label_box_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `field_label_page_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `field_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `field_number_blank_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `flat_chat_row_metadata_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `flat_chat_row_snippet_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `flat_chat_row_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_list_title` |
| `gpt_icon_blue` | `app/src/main/res/values/colors.xml` | color | `#B4BFCC` |
| `gpt_icon_cyan` | `app/src/main/res/values/colors.xml` | color | `#B4CCCC` |
| `gpt_icon_epic` | `app/src/main/res/values/colors.xml` | color | `#BE9AFF` |
| `gpt_icon_green` | `app/src/main/res/values/colors.xml` | color | `#C2CCB4` |
| `gpt_icon_orange` | `app/src/main/res/values/colors.xml` | color | `#CCBEB4` |
| `gpt_icon_purple` | `app/src/main/res/values/colors.xml` | color | `#C2B4CC` |
| `gpt_icon_red` | `app/src/main/res/values/colors.xml` | color | `#CCB4B4` |
| `gpt_icon_yellow` | `app/src/main/res/values/colors.xml` | color | `#D0C9BC` |
| `gray` | `app/src/main/res/values/colors.xml` | color | `#99999999` |
| `green` | `app/src/main/res/values/colors.xml` | color | `#FF00FF00` |
| `grey` | `app/src/main/res/values/colors.xml` | color | `#E2E2E2` |
| `hands_free_active_red` | `app/src/main/res/values/colors.xml` | color | `#8B1A1A` |
| `harmonized_blur_background` | `app/src/main/res/values/colors.xml` | color | `#091928` |
| `harmonized_blur_foreground1` | `app/src/main/res/values/colors.xml` | color | `#FF8B25` |
| `harmonized_blur_foreground2` | `app/src/main/res/values/colors.xml` | color | `#EB022D` |
| `header_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `header_search_panel_padding_bottom` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `header_search_panel_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `header_search_panel_slide_duration` | `app/src/main/res/values/integers.xml` | integer | `200` |
| `header_title_back_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `header_title_centered_inset` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `header_title_compact_size` | `app/src/main/res/values/dimens.xml` | dimen | `20sp` |
| `header_title_default_size` | `app/src/main/res/values/dimens.xml` | dimen | `24sp` |
| `header_title_floating_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `header_title_panel_start_inset` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `header_title_size_step` | `app/src/main/res/values/dimens.xml` | dimen | `1sp` |
| `header_title_text_height` | `app/src/main/res/values/dimens.xml` | dimen | `64sp` |
| `hint` | `app/src/main/res/values/colors.xml` | color | `#aaffffff` |
| `icon_100` | `app/src/main/res/values/colors.xml` | color | `@color/purple_100` |
| `icon_150` | `app/src/main/res/values/colors.xml` | color | `@color/purple_150` |
| `icon_50` | `app/src/main/res/values/colors.xml` | color | `@color/purple_50` |
| `icon_500` | `app/src/main/res/values/colors.xml` | color | `@color/purple_500` |
| `icon_700` | `app/src/main/res/values/colors.xml` | color | `@color/purple_700` |
| `icon_900` | `app/src/main/res/values/colors.xml` | color | `@color/purple_900` |
| `icon_background` | `app/src/main/res/values/colors.xml` | color | `@color/accent_100` |
| `icon_foreground` | `app/src/main/res/values/colors.xml` | color | `@color/accent_900` |
| `image_settings_bottom_padding` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `image_settings_content_padding` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `image_settings_field_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `include_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `include_name_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `include_notice_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `include_weight_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `includes_popup_max_height` | `app/src/main/res/values/dimens.xml` | dimen | `400dp` |
| `includes_popup_side_margin` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `info_button_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `info_button_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `info_button_size` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `light_1` | `app/src/main/res/values/colors.xml` | color | `#05FFFFFF` |
| `light_2` | `app/src/main/res/values/colors.xml` | color | `#12FFFFFF` |
| `light_blue` | `app/src/main/res/values/colors.xml` | color | `#9592E4` |
| `light_green` | `app/src/main/res/values/colors.xml` | color | `#AADC79` |
| `light_red` | `app/src/main/res/values/colors.xml` | color | `#E83A3A` |
| `list_tools_filtered_icon_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `list_tools_filtered_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `list_tools_pending_count_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `13sp` |
| `list_tools_row_margin_top` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `list_tools_row_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `marker` | `app/src/main/res/values/colors.xml` | color | `#15FFFFFF` |
| `memory_attachment_strip_bottom_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `memory_attachment_strip_elevation` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `memory_attachment_strip_horizontal_margin` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `memory_browser_action_end_padding` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `memory_browser_action_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `memory_browser_action_vertical_padding` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `memory_browser_badge_horizontal_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `memory_browser_badge_vertical_padding` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `memory_browser_card_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `memory_browser_card_horizontal_margin` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `memory_browser_card_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `memory_browser_card_vertical_margin` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `memory_browser_content_end` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `memory_browser_content_start` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `memory_browser_content_vertical_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `memory_browser_hint_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `memory_browser_hint_margin_end` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `memory_browser_hint_size` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `memory_browser_metadata_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `11sp` |
| `memory_browser_open_margin_end` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `memory_browser_open_padding` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_browser_open_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `memory_browser_tags_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_browser_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `17sp` |
| `memory_browser_vibe_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_hint_soft` | `app/src/main/res/values/colors.xml` | color | `#88FFFFFF` |
| `memory_match_additional_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `memory_match_detail_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_match_detail_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `11sp` |
| `memory_match_heading_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `13sp` |
| `memory_match_related_gap` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `memory_match_related_vertical_padding` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_pair_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `memory_token_meter_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `memory_token_meter_page_inset` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `memory_token_meter_track` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `message_details_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `message_details_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `message_details_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `message_details_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `mic_listening_green` | `app/src/main/res/values/colors.xml` | color | `#4CBB17` |
| `model_cleanup_cleared_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `model_cleanup_delete_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `model_cleanup_none_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `model_download_list_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `model_parameters_model_name_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `model_parameters_model_name_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `20sp` |
| `model_picker_action_size` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `model_picker_card_height` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `model_picker_card_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `model_picker_card_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `model_picker_gutter` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `model_picker_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `model_picker_progress_size` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `model_picker_provider_chevron_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `model_picker_provider_chevron_size` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `model_picker_search_padding_end` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `model_picker_section_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `model_picker_tab_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `model_rule_editor_control_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `mtrl_textinput_default_box_stroke_color` | `app/src/main/res/values/colors.xml` | color | `@color/accent_900` |
| `name_entry_field_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `name_style_body_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `name_style_content_inset` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `name_style_panel_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `name_style_section_gap` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `name_style_small_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `neutral_200` | `app/src/main/res/values/colors.xml` | color | `#ddd9e6` |
| `notification_error_text` | `app/src/main/res/values/colors.xml` | color | `@color/error` |
| `on_blur_monotone` | `app/src/main/res/values/colors.xml` | color | `#FFFFFF` |
| `on_blur_monotone_secondary` | `app/src/main/res/values/colors.xml` | color | `#CCFFFFFF` |
| `page_scroll_end_gap` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `page_scroll_end_gap_compact` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `parallel_response_tab_max_width` | `app/src/main/res/values/dimens.xml` | dimen | `180dp` |
| `parallel_response_tab_padding` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `parallel_response_tab_touch_target` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `pick_list_row_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `pick_list_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_page_title` |
| `pin` | `app/src/main/res/values/colors.xml` | color | `#C4CEFF` |
| `pin_active` | `app/src/main/res/values/colors.xml` | color | `#4E6AFF` |
| `pin_tint` | `app/src/main/res/values/colors.xml` | color | `#554C579C` |
| `pin_tint_active` | `app/src/main/res/values/colors.xml` | color | `#222544FF` |
| `plain_parameter_gap` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `plain_parameter_inset` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/quick_settings_segment_padding_horizontal` |
| `plain_parameter_link_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_elevation_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_1000dp` | `app/src/main/res/values/dimens.xml` | dimen | `1000dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_height_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_bottom_minus_200dp` | `app/src/main/res/values/dimens.xml` | dimen | `-200dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_end_minus_275dp` | `app/src/main/res/values/dimens.xml` | dimen | `-275dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_start_minus_275dp` | `app/src/main/res/values/dimens.xml` | dimen | `-275dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_top_minus_200dp` | `app/src/main/res/values/dimens.xml` | dimen | `-200dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_margin_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_300dp` | `app/src/main/res/values/dimens.xml` | dimen | `300dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_layout_width_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_min_height_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_constraintlayout_widget_constraint_layout_padding_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_core_widget_nested_scroll_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_core_widget_nested_scroll_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_core_widget_nested_scroll_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_core_widget_nested_scroll_view_max_height_380dp` | `app/src/main/res/values/dimens.xml` | dimen | `380dp` |
| `preserved_androidx_core_widget_nested_scroll_view_padding_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_androidx_core_widget_nested_scroll_view_padding_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_fragment_app_fragment_container_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_fragment_app_fragment_container_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_height_250dp` | `app/src/main/res/values/dimens.xml` | dimen | `250dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_margin_top_minus_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `-24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_bottom_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_horizontal_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_androidx_recyclerview_widget_recycler_view_padding_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_check_box_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_check_box_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_check_box_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_check_box_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_check_box_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_check_box_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_check_box_padding_vertical_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_button_material_button_icon_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_height_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_end_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_horizontal_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_button_material_button_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_button_material_button_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_button_material_button_max_width_160dp` | `app/src/main/res/values/dimens.xml` | dimen | `160dp` |
| `preserved_com_google_android_material_button_material_button_min_height_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_com_google_android_material_button_material_button_min_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_button_material_button_min_width_100dp` | `app/src/main/res/values/dimens.xml` | dimen | `100dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_padding_horizontal_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_button_material_button_padding_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_button_material_button_text_size_13sp` | `app/src/main/res/values/dimens.xml` | dimen | `13sp` |
| `preserved_com_google_android_material_button_material_button_text_size_16sp` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_button_material_button_toggle_group_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_card_material_card_view_card_corner_radius_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_card_material_card_view_card_corner_radius_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_card_elevation_3dp` | `app/src/main/res/values/dimens.xml` | dimen | `3dp` |
| `preserved_com_google_android_material_card_material_card_view_card_elevation_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_card_material_card_view_elevation_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_bottom_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_card_material_card_view_layout_margin_top_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_com_google_android_material_card_material_card_view_min_width_300dp` | `app/src/main/res/values/dimens.xml` | dimen | `300dp` |
| `preserved_com_google_android_material_card_material_card_view_stroke_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_carousel_maskable_frame_layout_layout_width_250dp` | `app/src/main/res/values/dimens.xml` | dimen | `250dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_min_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_checkbox_material_check_box_min_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_chip_chip_group_chip_spacing_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_chip_chip_group_chip_spacing_vertical_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_chip_chip_group_layout_margin_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_chip_chip_group_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_elevation_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_extended_floating_action_button_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_elevation_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_144dp` | `app/src/main/res/values/dimens.xml` | dimen | `144dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_floatingactionbutton_floating_action_button_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_elevation_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_indicator_size_72dp` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_height_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_loadingindicator_loading_indicator_layout_width_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_materialswitch_material_switch_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_indicator_size_72dp` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_margin_top_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_layout_width_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_padding_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_corner_radius_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_progressindicator_circular_progress_indicator_track_thickness_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_com_google_android_material_progressindicator_linear_progress_indicator_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_progressindicator_linear_progress_indicator_track_thickness_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_end_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_start_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_slider_slider_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_slider_slider_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_max_height_260dp` | `app/src/main/res/values/dimens.xml` | dimen | `260dp` |
| `preserved_com_google_android_material_textfield_text_input_edit_text_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_bottom_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_box_corner_radius_top_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_130dp` | `app/src/main/res/values/dimens.xml` | dimen | `130dp` |
| `preserved_com_google_android_material_textfield_text_input_layout_layout_width_84dp` | `app/src/main/res/values/dimens.xml` | dimen | `84dp` |
| `preserved_crop_scrim` | `app/src/main/res/values/colors.xml` | color | `#99000000` |
| `preserved_edit_text_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_edit_text_layout_margin_end_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_edit_text_layout_margin_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_edit_text_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_edit_text_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_edit_text_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_edit_text_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_edit_text_padding_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_edit_text_padding_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_edit_text_padding_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_edit_text_padding_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_edit_text_padding_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_frame_layout_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_frame_layout_layout_height_200dp` | `app/src/main/res/values/dimens.xml` | dimen | `200dp` |
| `preserved_frame_layout_layout_height_22dp` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `preserved_frame_layout_layout_height_26dp` | `app/src/main/res/values/dimens.xml` | dimen | `26dp` |
| `preserved_frame_layout_layout_height_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_frame_layout_layout_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_frame_layout_layout_height_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_frame_layout_layout_margin_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_frame_layout_layout_margin_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_frame_layout_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_frame_layout_layout_margin_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_frame_layout_layout_width_200dp` | `app/src/main/res/values/dimens.xml` | dimen | `200dp` |
| `preserved_frame_layout_layout_width_22dp` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `preserved_frame_layout_layout_width_26dp` | `app/src/main/res/values/dimens.xml` | dimen | `26dp` |
| `preserved_frame_layout_layout_width_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_frame_layout_layout_width_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_frame_layout_layout_width_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_frame_layout_min_height_240dp` | `app/src/main/res/values/dimens.xml` | dimen | `240dp` |
| `preserved_horizontal_scroll_view_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_horizontal_scroll_view_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_horizontal_scroll_view_layout_margin_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_horizontal_scroll_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_horizontal_scroll_view_padding_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_horizontal_scroll_view_padding_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_horizontal_scroll_view_padding_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_button_layout_height_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_image_button_layout_height_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_image_button_layout_height_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_image_button_layout_height_42dp` | `app/src/main/res/values/dimens.xml` | dimen | `42dp` |
| `preserved_image_button_layout_height_44dp` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `preserved_image_button_layout_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_image_button_layout_height_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_image_button_layout_margin_bottom_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_image_button_layout_margin_bottom_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_button_layout_margin_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_button_layout_margin_end_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_image_button_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_button_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_button_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_button_layout_margin_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_button_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_button_layout_margin_left_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_button_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_button_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_button_layout_margin_start_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_image_button_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_button_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_button_layout_margin_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_image_button_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_button_layout_margin_top_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_image_button_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_button_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_button_layout_width_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_image_button_layout_width_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_image_button_layout_width_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_image_button_layout_width_42dp` | `app/src/main/res/values/dimens.xml` | dimen | `42dp` |
| `preserved_image_button_layout_width_44dp` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `preserved_image_button_layout_width_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_image_button_layout_width_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_image_button_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_button_padding_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_image_view_layout_height_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_image_view_layout_height_150dp` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `preserved_image_view_layout_height_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_view_layout_height_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_image_view_layout_height_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_image_view_layout_height_240dp` | `app/src/main/res/values/dimens.xml` | dimen | `240dp` |
| `preserved_image_view_layout_height_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_view_layout_height_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_image_view_layout_height_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_image_view_layout_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_image_view_layout_height_54dp` | `app/src/main/res/values/dimens.xml` | dimen | `54dp` |
| `preserved_image_view_layout_height_60dp` | `app/src/main/res/values/dimens.xml` | dimen | `60dp` |
| `preserved_image_view_layout_height_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_image_view_layout_height_96dp` | `app/src/main/res/values/dimens.xml` | dimen | `96dp` |
| `preserved_image_view_layout_margin_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_view_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_view_layout_margin_end_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_image_view_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_view_layout_margin_left_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_view_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_view_layout_margin_start_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_image_view_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_view_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_view_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_view_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_view_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_view_layout_margin_top_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_image_view_layout_margin_top_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_image_view_layout_margin_top_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_image_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_image_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_image_view_layout_width_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_image_view_layout_width_150dp` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `preserved_image_view_layout_width_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_image_view_layout_width_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_image_view_layout_width_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_image_view_layout_width_240dp` | `app/src/main/res/values/dimens.xml` | dimen | `240dp` |
| `preserved_image_view_layout_width_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_image_view_layout_width_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_image_view_layout_width_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_image_view_layout_width_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_image_view_layout_width_52dp` | `app/src/main/res/values/dimens.xml` | dimen | `52dp` |
| `preserved_image_view_layout_width_60dp` | `app/src/main/res/values/dimens.xml` | dimen | `60dp` |
| `preserved_image_view_layout_width_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_image_view_layout_width_96dp` | `app/src/main/res/values/dimens.xml` | dimen | `96dp` |
| `preserved_image_view_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_image_view_padding_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_image_view_padding_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_image_view_padding_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_include_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_include_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_include_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_include_layout_margin_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_include_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_include_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_elevation_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_layout_height_160dp` | `app/src/main/res/values/dimens.xml` | dimen | `160dp` |
| `preserved_linear_layout_layout_height_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_linear_layout_layout_height_40dp` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `preserved_linear_layout_layout_height_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_linear_layout_layout_height_72dp` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `preserved_linear_layout_layout_height_84dp` | `app/src/main/res/values/dimens.xml` | dimen | `84dp` |
| `preserved_linear_layout_layout_margin_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_layout_margin_bottom_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_layout_margin_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_layout_margin_bottom_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_linear_layout_layout_margin_bottom_85dp` | `app/src/main/res/values/dimens.xml` | dimen | `85dp` |
| `preserved_linear_layout_layout_margin_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_layout_margin_end_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_linear_layout_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_layout_margin_end_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_layout_margin_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_layout_margin_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_layout_margin_horizontal_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_layout_margin_start_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_layout_margin_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_layout_margin_top_120dp` | `app/src/main/res/values/dimens.xml` | dimen | `120dp` |
| `preserved_linear_layout_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_layout_margin_top_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_linear_layout_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_layout_margin_top_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_linear_layout_layout_margin_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_layout_margin_top_28dp` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `preserved_linear_layout_layout_margin_top_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_linear_layout_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_layout_margin_vertical_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_linear_layout_layout_margin_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_layout_width_160dp` | `app/src/main/res/values/dimens.xml` | dimen | `160dp` |
| `preserved_linear_layout_layout_width_300dp` | `app/src/main/res/values/dimens.xml` | dimen | `300dp` |
| `preserved_linear_layout_layout_width_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_linear_layout_layout_width_72dp` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `preserved_linear_layout_min_height_240dp` | `app/src/main/res/values/dimens.xml` | dimen | `240dp` |
| `preserved_linear_layout_min_height_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_linear_layout_min_height_44dp` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `preserved_linear_layout_min_height_56dp` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `preserved_linear_layout_padding_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_linear_layout_padding_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_padding_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_padding_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_linear_layout_padding_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_padding_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_bottom_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_padding_bottom_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_padding_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_padding_bottom_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_padding_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_end_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_linear_layout_padding_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_end_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_padding_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_padding_end_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_linear_layout_padding_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_padding_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_horizontal_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_horizontal_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_linear_layout_padding_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_padding_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_padding_horizontal_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_linear_layout_padding_horizontal_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_padding_horizontal_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_left_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_linear_layout_padding_right_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_linear_layout_padding_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_start_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_padding_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_linear_layout_padding_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_linear_layout_padding_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_padding_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_linear_layout_padding_top_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_linear_layout_padding_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_linear_layout_padding_vertical_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_linear_layout_padding_vertical_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_linear_layout_padding_vertical_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_linear_layout_padding_vertical_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_linear_layout_padding_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_list_view_elevation_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_list_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_list_view_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_list_view_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_list_view_layout_margin_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_list_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_list_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_list_view_padding_bottom_150dp` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `preserved_list_view_padding_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_list_view_padding_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_chat_transcript_recycler_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_org_teslasoft_assistant_ui_chat_chat_transcript_recycler_view_padding_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_margin_bottom_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_org_teslasoft_assistant_ui_chat_message_metadata_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_min_width_50dp` | `app/src/main/res/values/dimens.xml` | dimen | `50dp` |
| `preserved_org_teslasoft_assistant_ui_chat_portrait_aware_message_text_view_text_size_16sp` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_org_teslasoft_assistant_ui_chat_responsive_message_actions_layout_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_height_64dp` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_org_teslasoft_assistant_ui_views_rotation_dial_view_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_org_teslasoft_assistant_ui_views_square_frame_layout_layout_margin_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_parameter_section_header_padding_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_org_teslasoft_assistant_ui_widgets_sampling_parameter_control_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_progress_bar_layout_height_22dp` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `preserved_progress_bar_layout_width_22dp` | `app/src/main/res/values/dimens.xml` | dimen | `22dp` |
| `preserved_radio_button_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_radio_button_padding_vertical_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_radio_button_text_size_15sp` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `preserved_radio_group_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_radio_group_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_radio_group_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_radio_group_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_radio_group_padding_bottom_84dp` | `app/src/main/res/values/dimens.xml` | dimen | `84dp` |
| `preserved_radio_group_padding_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_radio_group_padding_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_radio_group_padding_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_activation_prompts_list_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_activation_prompts_list_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_active_memories_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_active_memories_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_active_memories_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_advanced_model_selector_dialog_fragment_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_ai_system_settings_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_api_endpoint_editor_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_api_endpoints_list_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_app_dropdown_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_appearance_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_audio_debugging_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_audio_debugging_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_campaign_detail_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_campaign_detail_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_card_entry_editor_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_card_entry_editor_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_character_card_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_character_card_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_characters_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_characters_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_characters_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_drawer_controller_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_drawer_controller_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_export_dialog_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `preserved_runtime_chat_settings_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_chat_settings_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_chats_list_fragment_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_10` | `app/src/main/res/values/dimens.xml` | dimen | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_11` | `app/src/main/res/values/dimens.xml` | dimen | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_12` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_13` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `-16dp` |
| `preserved_runtime_chats_list_fragment_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `128dp` |
| `preserved_runtime_chats_list_fragment_spacing_5` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_6` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_7` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_8` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_chats_list_fragment_spacing_9` | `app/src/main/res/values/dimens.xml` | dimen | `-16dp` |
| `preserved_runtime_choose_provider_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_appearance_8` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_choose_provider_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_runtime_choose_provider_activity_spacing_10` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_11` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_12` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_13` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_14` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_15` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_16` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_17` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_18` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_19` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_20` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_21` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_choose_provider_activity_spacing_22` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_choose_provider_activity_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_runtime_choose_provider_activity_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_choose_provider_activity_spacing_5` | `app/src/main/res/values/dimens.xml` | dimen | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_6` | `app/src/main/res/values/dimens.xml` | dimen | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_7` | `app/src/main/res/values/dimens.xml` | dimen | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_8` | `app/src/main/res/values/dimens.xml` | dimen | `7dp` |
| `preserved_runtime_choose_provider_activity_spacing_9` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_runtime_companion_detail_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_companion_detail_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_conversation_mode_selector_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_conversation_mode_selector_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_damaged_chat_log_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_debug_material_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_debug_material_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_default_images_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_edit_persona_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_edit_persona_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_runtime_edit_persona_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_runtime_edit_persona_activity_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_framing_view_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_runtime_framing_view_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `3dp` |
| `preserved_runtime_image_gallery_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_image_gallery_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_image_gallery_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_image_gallery_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_includes_popup_controller_dimension_2` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_includes_popup_controller_popup_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_legacy_chat_converter_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_logs_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_logs_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_logs_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_logs_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_lore_book_debug_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_debug_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_debug_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_debug_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_lore_book_entries_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_book_entries_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_lore_books_list_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_appearance_8` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_lore_books_list_activity_dimension_2` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_lore_books_list_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_memory_assistant_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_assistant_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_assistant_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_backup_restore_activity_dimension_2` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_memory_backup_restore_activity_padding_10` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_11` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_12` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_13` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_14` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_15` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_16` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_17` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_18` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_3` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_4` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_5` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_6` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_7` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_padding_8` | `app/src/main/res/values/dimens.xml` | dimen | `12px` |
| `preserved_runtime_memory_backup_restore_activity_padding_9` | `app/src/main/res/values/dimens.xml` | dimen | `48px` |
| `preserved_runtime_memory_backup_restore_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_memory_controls_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_controls_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_memory_editor_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_editor_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_runtime_memory_editor_activity_dimension_2` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_memory_filter_panel_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_filter_panel_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_filter_panel_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_filter_panel_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_memory_filter_panel_activity_spacing_5` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_runtime_memory_manager_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_manager_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_5` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_6` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_memory_possible_match_review_activity_spacing_7` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_memory_screen_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_screen_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_memory_screen_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_model_cleanup_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_8` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_appearance_9` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_cleanup_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_model_cleanup_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_model_cleanup_activity_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_model_cleanup_activity_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `5dp` |
| `preserved_runtime_model_cleanup_activity_spacing_5` | `app/src/main/res/values/dimens.xml` | dimen | `5dp` |
| `preserved_runtime_model_cleanup_activity_spacing_6` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_model_parameters_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_parameters_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_rule_tags_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_model_rule_tags_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_personas_list_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_personas_list_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_detail_bottom_sheet_dialog_fragment_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_runtime_profile_image_framing_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_framing_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_profile_image_properties_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_image_properties_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_profile_images_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_images_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_images_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_profile_images_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_profile_images_activity_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_runtime_prompt_variant_editor_dimension_5` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_runtime_prompt_variant_editor_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_prompt_variant_editor_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_provider_filter_panel_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_provider_filter_panel_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_provider_filter_panel_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_2` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_quick_settings_bottom_sheet_dialog_fragment_dimension_3` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_runtime_reasoning_settings_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_reasoning_settings_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_recovery_backup_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_responsive_message_actions_layout_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_runtime_roleplay_hub_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_roleplay_hub_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_runtime_rotation_dial_view_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_runtime_rotation_dial_view_spacing_2` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_runtime_rotation_dial_view_spacing_3` | `app/src/main/res/values/dimens.xml` | dimen | `1.5dp` |
| `preserved_runtime_rotation_dial_view_spacing_4` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_runtime_settings_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_runtime_system_prompts_list_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_appearance_7` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_system_prompts_list_activity_spacing_1` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_runtime_token_pricing_details_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_4` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_5` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_token_pricing_details_activity_appearance_6` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_world_detail_activity_appearance_1` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_world_detail_activity_appearance_2` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_world_detail_activity_appearance_3` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `preserved_runtime_world_detail_activity_dimension_1` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_scroll_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_scroll_view_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_scroll_view_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_scroll_view_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_scroll_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_scroll_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_scroll_view_padding_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_scroll_view_padding_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_space_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_space_layout_height_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_space_layout_height_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_space_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_tag_chip_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_tag_chip_stroke_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_text_view_layout_gone_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_height_30dp` | `app/src/main/res/values/dimens.xml` | dimen | `30dp` |
| `preserved_text_view_layout_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_text_view_layout_margin_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_layout_margin_bottom_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_layout_margin_bottom_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_margin_bottom_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_layout_margin_bottom_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_layout_margin_bottom_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_layout_margin_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_layout_margin_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_layout_margin_end_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_margin_end_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_text_view_layout_margin_end_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_layout_margin_end_28dp` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `preserved_text_view_layout_margin_end_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_text_view_layout_margin_end_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_layout_margin_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_layout_margin_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_margin_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_layout_margin_horizontal_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_text_view_layout_margin_start_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_text_view_layout_margin_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_layout_margin_start_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_margin_start_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_text_view_layout_margin_start_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_layout_margin_start_28dp` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `preserved_text_view_layout_margin_start_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_text_view_layout_margin_start_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_layout_margin_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_layout_margin_top_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_text_view_layout_margin_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_text_view_layout_margin_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_layout_margin_top_14dp` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `preserved_text_view_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_layout_margin_top_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_text_view_layout_margin_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_text_view_layout_margin_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_layout_margin_top_28dp` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `preserved_text_view_layout_margin_top_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_text_view_layout_margin_top_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_text_view_layout_margin_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_layout_margin_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_text_view_layout_width_220dp` | `app/src/main/res/values/dimens.xml` | dimen | `220dp` |
| `preserved_text_view_max_width_140dp` | `app/src/main/res/values/dimens.xml` | dimen | `140dp` |
| `preserved_text_view_max_width_260dp` | `app/src/main/res/values/dimens.xml` | dimen | `260dp` |
| `preserved_text_view_min_height_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_text_view_min_width_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_text_view_min_width_72dp` | `app/src/main/res/values/dimens.xml` | dimen | `72dp` |
| `preserved_text_view_padding_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_text_view_padding_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_padding_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_padding_32dp` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `preserved_text_view_padding_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_padding_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_bottom_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_text_view_padding_bottom_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_padding_bottom_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_padding_bottom_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_end_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_padding_end_18dp` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `preserved_text_view_padding_end_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_horizontal_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_text_view_padding_horizontal_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_padding_horizontal_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_text_view_padding_horizontal_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_padding_horizontal_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_padding_horizontal_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_start_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_padding_start_36dp` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `preserved_text_view_padding_start_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_top_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_text_view_padding_top_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_text_view_padding_top_12dp` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `preserved_text_view_padding_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_text_view_padding_top_20dp` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `preserved_text_view_padding_top_24dp` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `preserved_text_view_padding_top_28dp` | `app/src/main/res/values/dimens.xml` | dimen | `28dp` |
| `preserved_text_view_padding_top_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_text_view_padding_top_48dp` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `preserved_text_view_padding_top_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_padding_top_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_padding_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_padding_vertical_10dp` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `preserved_text_view_padding_vertical_2dp` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `preserved_text_view_padding_vertical_4dp` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `preserved_text_view_padding_vertical_6dp` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `preserved_text_view_padding_vertical_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_text_view_text_size_11sp` | `app/src/main/res/values/dimens.xml` | dimen | `11sp` |
| `preserved_text_view_text_size_12sp` | `app/src/main/res/values/dimens.xml` | dimen | `12sp` |
| `preserved_text_view_text_size_13sp` | `app/src/main/res/values/dimens.xml` | dimen | `13sp` |
| `preserved_text_view_text_size_14sp` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `preserved_text_view_text_size_15sp` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `preserved_text_view_text_size_16sp` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `preserved_text_view_text_size_17sp` | `app/src/main/res/values/dimens.xml` | dimen | `17sp` |
| `preserved_text_view_text_size_18sp` | `app/src/main/res/values/dimens.xml` | dimen | `18sp` |
| `preserved_text_view_text_size_21sp` | `app/src/main/res/values/dimens.xml` | dimen | `21sp` |
| `preserved_text_view_text_size_22sp` | `app/src/main/res/values/dimens.xml` | dimen | `22sp` |
| `preserved_text_view_text_size_24sp` | `app/src/main/res/values/dimens.xml` | dimen | `24sp` |
| `preserved_text_view_text_size_28sp` | `app/src/main/res/values/dimens.xml` | dimen | `28sp` |
| `preserved_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_view_layout_height_1dp` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `preserved_view_layout_margin_top_8dp` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `preserved_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_web_view_layout_height_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `preserved_web_view_layout_margin_top_16dp` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `preserved_web_view_layout_width_0dp` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `profile_images_horizontal_allowance` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `profile_images_min_tile_width` | `app/src/main/res/values/dimens.xml` | dimen | `110dp` |
| `progress_bar_stop_indicator` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `progress_bar_track_gap` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `progress_dialog_bar_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `progress_dialog_bar_radius` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `progress_dialog_bar_thickness` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `progress_dialog_dots_step_ms` | `app/src/main/res/values/integers.xml` | integer | `450` |
| `progress_dialog_explanation_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `progress_dialog_explanation_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `progress_dialog_model_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `progress_dialog_model_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/chat_message_metadata_text_size` |
| `progress_dialog_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `progress_dialog_percent_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `progress_dialog_percent_size` | `app/src/main/res/values/dimens.xml` | dimen | `18sp` |
| `progress_dialog_status_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `progress_dialog_status_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `progress_dialog_title_size` | `app/src/main/res/values/dimens.xml` | dimen | `20sp` |
| `prompt_editor_action_end_inset` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `prompt_editor_action_no_inset` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `prompt_editor_action_size` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `prompt_editor_action_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `prompt_tab_add_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_title` |
| `prompt_tab_slant_width` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `prompt_tab_stroke_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `prompt_tab_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `provider_chart_column_cache_width` | `app/src/main/res/values/dimens.xml` | dimen | `60dp` |
| `provider_chart_column_caching_width` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `provider_chart_column_ignore_width` | `app/src/main/res/values/dimens.xml` | dimen | `52dp` |
| `provider_chart_column_latency_width` | `app/src/main/res/values/dimens.xml` | dimen | `64dp` |
| `provider_chart_column_price_width` | `app/src/main/res/values/dimens.xml` | dimen | `84dp` |
| `provider_chart_column_provider_width` | `app/src/main/res/values/dimens.xml` | dimen | `120dp` |
| `provider_chart_column_quant_width` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `provider_chart_column_tools_width` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `provider_chart_column_uptime_width` | `app/src/main/res/values/dimens.xml` | dimen | `60dp` |
| `provider_chart_column_zdr_width` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `provider_chart_lead_control_width` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `provider_chart_menu_height` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `provider_chart_menu_padding` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `provider_chart_menu_width` | `app/src/main/res/values/dimens.xml` | dimen | `32dp` |
| `provider_chart_spacer_height` | `app/src/main/res/values/dimens.xml` | dimen | `1px` |
| `purple_100` | `app/src/main/res/values/colors.xml` | color | `#F3EBFF` |
| `purple_150` | `app/src/main/res/values/colors.xml` | color | `#E7D6FF` |
| `purple_200` | `app/src/main/res/values/colors.xml` | color | `#DAB8FF` |
| `purple_50` | `app/src/main/res/values/colors.xml` | color | `#F7F6F8` |
| `purple_500` | `app/src/main/res/values/colors.xml` | color | `#ff6200ee` |
| `purple_700` | `app/src/main/res/values/colors.xml` | color | `#ff3700b3` |
| `purple_800` | `app/src/main/res/values/colors.xml` | color | `#FF240077` |
| `purple_900` | `app/src/main/res/values/colors.xml` | color | `#FF0C1350` |
| `quick_settings_action_value_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_medium` |
| `quick_settings_horizontal_margin` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `quick_settings_lorebook_heading_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_medium` |
| `quick_settings_lorebook_row_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `quick_settings_section_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `quick_settings_seed_width` | `app/src/main/res/values/dimens.xml` | dimen | `132dp` |
| `quick_settings_segment_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `quick_settings_segment_inner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `quick_settings_segment_outer_radius` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `quick_settings_segment_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `quick_settings_segment_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `quick_settings_segment_stroke_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `quick_settings_text_link_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `40dp` |
| `quick_tile_border` | `app/src/main/res/values/colors.xml` | color | `#26FFFFFF` |
| `removable_list_max_height` | `app/src/main/res/values/dimens.xml` | dimen | `448dp` |
| `removable_list_row_height` | `app/src/main/res/values/dimens.xml` | dimen | `44dp` |
| `response_version_count_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `result_notice_holder_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `result_notice_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `result_notice_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `ripple` | `app/src/main/res/values/colors.xml` | color | `#32FFFFFF` |
| `ripple_bg` | `app/src/main/res/values/colors.xml` | color | `#AAFFFFFF` |
| `row_number_field_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `row_number_padding_top` | `app/src/main/res/values/dimens.xml` | dimen | `20dp` |
| `row_profile_image_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `row_radio_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `row_selector_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `row_subtitle_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `row_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `row_trailing_status_error_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `sampling_slider_horizontal_margin` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `sampling_slider_inline_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `sampling_slider_major_tick_height` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `sampling_slider_ruler_intervals` | `app/src/main/res/values/integers.xml` | integer | `20` |
| `sampling_slider_ruler_major_interval` | `app/src/main/res/values/integers.xml` | integer | `5` |
| `sampling_slider_section_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `sampling_slider_thumb_radius` | `app/src/main/res/values/dimens.xml` | dimen | `9dp` |
| `sampling_slider_tick_gap` | `app/src/main/res/values/dimens.xml` | dimen | `3dp` |
| `sampling_slider_tick_height` | `app/src/main/res/values/dimens.xml` | dimen | `5dp` |
| `sampling_slider_tick_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `sampling_slider_track_height` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `sampling_slider_value_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `sampling_slider_value_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `sampling_slider_value_padding_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `sampling_slider_value_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `sampling_slider_value_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `save_icon_error_duration_ms` | `app/src/main/res/values/integers.xml` | integer | `5000` |
| `save_icon_success_duration_ms` | `app/src/main/res/values/integers.xml` | integer | `2500` |
| `screen_intro_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `screen_intro_page_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `screen_intro_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `search_pill_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `search_pill_divider_inset` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `search_pill_divider_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `search_pill_field_padding_end` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `search_pill_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `search_pill_icon_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `search_pill_icon_size` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `search_pill_scope_chevron_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `search_pill_scope_padding_end` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `search_pill_scope_padding_start` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `search_pill_scope_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `search_pill_stroke_width` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `search_pill_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `search_status_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `search_test_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `search_test_action_pair_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `search_test_card_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `search_test_card_margin_horizontal` | `app/src/main/res/values/dimens.xml` | dimen | `0dp` |
| `search_test_card_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `search_test_group_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `search_test_preview_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `section_hint_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `section_status_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `section_title_field_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `section_title_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `18sp` |
| `segmented_pill_animation_ms` | `app/src/main/res/values/integers.xml` | integer | `220` |
| `segmented_pill_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `segmented_pill_inset` | `app/src/main/res/values/dimens.xml` | dimen | `4dp` |
| `segmented_pill_option_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `segmented_pill_radius` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `segmented_pill_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `settings_page_slide_duration` | `app/src/main/res/values/integers.xml` | integer | `600` |
| `shadow` | `app/src/main/res/values/colors.xml` | color | `#99000000` |
| `shadow_assistant` | `app/src/main/res/values/colors.xml` | color | `#e3dfec` |
| `signature_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `signature_host_inset` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `source_group_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `source_line_gap` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `source_line_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `source_lines_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `source_link_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `splash_animation_duration_ms` | `app/src/main/res/values/integers.xml` | integer | `1200` |
| `stacked_selector_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `stacked_selector_gear_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `stacked_selector_padding_vertical` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `stacked_selector_value_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `success` | `app/src/main/res/values/colors.xml` | color | `#DFFFDA` |
| `summary_section_header_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `system_bars` | `app/src/main/res/values/colors.xml` | color | `@color/accent_100` |
| `tag_entry_action_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `tag_entry_chip_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `tag_entry_min_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `tag_entry_row_gap` | `app/src/main/res/values/dimens.xml` | dimen | `6dp` |
| `text` | `app/src/main/res/values/colors.xml` | color | `#eeffffff` |
| `text_field` | `app/src/main/res/values/colors.xml` | color | `#DEFFFFFF` |
| `text_hint` | `app/src/main/res/values/colors.xml` | color | `#EEFFFFFF` |
| `text_link_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `text_subtitle` | `app/src/main/res/values/colors.xml` | color | `#99FFFFFF` |
| `text_subtitle_inv` | `app/src/main/res/values/colors.xml` | color | `#99000000` |
| `text_title` | `app/src/main/res/values/colors.xml` | color | `#FFFFFFFF` |
| `text_title_inv` | `app/src/main/res/values/colors.xml` | color | `#FF000000` |
| `tint2_cat_art` | `app/src/main/res/values/colors.xml` | color | `#147C83AA` |
| `tint2_cat_business` | `app/src/main/res/values/colors.xml` | color | `#148A759E` |
| `tint2_cat_culture` | `app/src/main/res/values/colors.xml` | color | `#14617E65` |
| `tint2_cat_development` | `app/src/main/res/values/colors.xml` | color | `#14B19284` |
| `tint2_cat_education` | `app/src/main/res/values/colors.xml` | color | `#1486B0B3` |
| `tint2_cat_entertainment` | `app/src/main/res/values/colors.xml` | color | `#14B39C84` |
| `tint2_cat_food` | `app/src/main/res/values/colors.xml` | color | `#14B686AC` |
| `tint2_cat_gaming` | `app/src/main/res/values/colors.xml` | color | `#148EAA82` |
| `tint2_cat_health` | `app/src/main/res/values/colors.xml` | color | `#1488BFA3` |
| `tint2_cat_history` | `app/src/main/res/values/colors.xml` | color | `#1482AE97` |
| `tint2_cat_music` | `app/src/main/res/values/colors.xml` | color | `#14A17878` |
| `tint2_cat_productivity` | `app/src/main/res/values/colors.xml` | color | `#14A5AA7C` |
| `tint2_cat_sport` | `app/src/main/res/values/colors.xml` | color | `#148CB884` |
| `tint2_cat_tools` | `app/src/main/res/values/colors.xml` | color | `#148390AE` |
| `tint2_cat_tourism` | `app/src/main/res/values/colors.xml` | color | `#14B37387` |
| `tint2_grey` | `app/src/main/res/values/colors.xml` | color | `#149C9C9C` |
| `tint_blue` | `app/src/main/res/values/colors.xml` | color | `#30627797` |
| `tint_cat_art` | `app/src/main/res/values/colors.xml` | color | `#257C83AA` |
| `tint_cat_art_active` | `app/src/main/res/values/colors.xml` | color | `#50b5c1ff` |
| `tint_cat_business` | `app/src/main/res/values/colors.xml` | color | `#258A759E` |
| `tint_cat_business_active` | `app/src/main/res/values/colors.xml` | color | `#50e0c3fa` |
| `tint_cat_culture` | `app/src/main/res/values/colors.xml` | color | `#25617E65` |
| `tint_cat_culture_active` | `app/src/main/res/values/colors.xml` | color | `#50b9fac1` |
| `tint_cat_development` | `app/src/main/res/values/colors.xml` | color | `#25B19284` |
| `tint_cat_development_active` | `app/src/main/res/values/colors.xml` | color | `#50ffddad` |
| `tint_cat_education` | `app/src/main/res/values/colors.xml` | color | `#2586B0B3` |
| `tint_cat_education_active` | `app/src/main/res/values/colors.xml` | color | `#50caf9fc` |
| `tint_cat_entertainment` | `app/src/main/res/values/colors.xml` | color | `#25B39C84` |
| `tint_cat_entertainment_active` | `app/src/main/res/values/colors.xml` | color | `#50ffe6cc` |
| `tint_cat_food` | `app/src/main/res/values/colors.xml` | color | `#25B686AC` |
| `tint_cat_food_active` | `app/src/main/res/values/colors.xml` | color | `#50fccaf1` |
| `tint_cat_gaming` | `app/src/main/res/values/colors.xml` | color | `#258EAA82` |
| `tint_cat_gaming_active` | `app/src/main/res/values/colors.xml` | color | `#50daffcc` |
| `tint_cat_health` | `app/src/main/res/values/colors.xml` | color | `#2588BFA3` |
| `tint_cat_health_active` | `app/src/main/res/values/colors.xml` | color | `#50CCFFE5` |
| `tint_cat_history` | `app/src/main/res/values/colors.xml` | color | `#2582AE97` |
| `tint_cat_history_active` | `app/src/main/res/values/colors.xml` | color | `#50cafce2` |
| `tint_cat_music` | `app/src/main/res/values/colors.xml` | color | `#25A17878` |
| `tint_cat_music_active` | `app/src/main/res/values/colors.xml` | color | `#50ffadad` |
| `tint_cat_productivity` | `app/src/main/res/values/colors.xml` | color | `#25A5AA7C` |
| `tint_cat_productivity_active` | `app/src/main/res/values/colors.xml` | color | `#50faffcc` |
| `tint_cat_sport` | `app/src/main/res/values/colors.xml` | color | `#258CB884` |
| `tint_cat_sport_active` | `app/src/main/res/values/colors.xml` | color | `#50d5ffcc` |
| `tint_cat_tools` | `app/src/main/res/values/colors.xml` | color | `#258390AE` |
| `tint_cat_tools_active` | `app/src/main/res/values/colors.xml` | color | `#50ccddff` |
| `tint_cat_tourism` | `app/src/main/res/values/colors.xml` | color | `#25B37387` |
| `tint_cat_tourism_active` | `app/src/main/res/values/colors.xml` | color | `#50FFD6E3` |
| `tint_cyan` | `app/src/main/res/values/colors.xml` | color | `#30639797` |
| `tint_epic` | `app/src/main/res/values/colors.xml` | color | `#29BC9FD1` |
| `tint_green` | `app/src/main/res/values/colors.xml` | color | `#297F9F73` |
| `tint_grey` | `app/src/main/res/values/colors.xml` | color | `#259C9C9C` |
| `tint_on_blur_monotone` | `app/src/main/res/values/colors.xml` | color | `#12FFFFFF` |
| `tint_orange` | `app/src/main/res/values/colors.xml` | color | `#30977563` |
| `tint_purple` | `app/src/main/res/values/colors.xml` | color | `#307F6298` |
| `tint_red` | `app/src/main/res/values/colors.xml` | color | `#309C5E5E` |
| `tint_yellow` | `app/src/main/res/values/colors.xml` | color | `#308E7B57` |
| `tip` | `app/src/main/res/values/colors.xml` | color | `#15E4FFD6` |
| `tip1` | `app/src/main/res/values/colors.xml` | color | `#F3FFED` |
| `transparent` | `app/src/main/res/values/colors.xml` | color | `#00000000` |
| `tts_manager_action_height` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `tts_manager_column_endpoint_width` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `tts_manager_column_model_width` | `app/src/main/res/values/dimens.xml` | dimen | `190dp` |
| `tts_manager_column_provider_width` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `tts_manager_column_remove_width` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `tts_manager_remove_heading_icon_height` | `app/src/main/res/values/dimens.xml` | dimen | `18dp` |
| `tts_model_picker_empty_height` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `tts_model_picker_empty_width` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `tts_provider_chart_column_latency_width` | `app/src/main/res/values/dimens.xml` | dimen | `120dp` |
| `tts_provider_chart_column_price_width` | `app/src/main/res/values/dimens.xml` | dimen | `220dp` |
| `tts_provider_chart_column_provider_width` | `app/src/main/res/values/dimens.xml` | dimen | `160dp` |
| `tts_provider_chart_column_training_width` | `app/src/main/res/values/dimens.xml` | dimen | `150dp` |
| `tts_provider_chart_column_uptime_width` | `app/src/main/res/values/dimens.xml` | dimen | `120dp` |
| `tts_provider_chart_column_zdr_width` | `app/src/main/res/values/dimens.xml` | dimen | `56dp` |
| `tts_provider_chart_lead_control_width` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `tts_provider_chart_lead_spacer_height` | `app/src/main/res/values/dimens.xml` | dimen | `1px` |
| `tts_provider_chart_lead_spacer_width` | `app/src/main/res/values/dimens.xml` | dimen | `48dp` |
| `typography_body` | `app/src/main/res/values/dimens.xml` | dimen | `16sp` |
| `typography_body_medium` | `app/src/main/res/values/dimens.xml` | dimen | `15sp` |
| `typography_body_small` | `app/src/main/res/values/dimens.xml` | dimen | `14sp` |
| `typography_caption` | `app/src/main/res/values/dimens.xml` | dimen | `13sp` |
| `typography_fine_print` | `app/src/main/res/values/dimens.xml` | dimen | `11sp` |
| `typography_list_title` | `app/src/main/res/values/dimens.xml` | dimen | `17sp` |
| `typography_metadata` | `app/src/main/res/values/dimens.xml` | dimen | `12sp` |
| `typography_page_title` | `app/src/main/res/values/dimens.xml` | dimen | `24sp` |
| `typography_section_title` | `app/src/main/res/values/dimens.xml` | dimen | `18sp` |
| `typography_title` | `app/src/main/res/values/dimens.xml` | dimen | `20sp` |
| `typography_usage_total` | `app/src/main/res/values/dimens.xml` | dimen | `31sp` |
| `usage_cache_rate_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `usage_cache_rate_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `usage_cache_rate_value_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_caption` |
| `usage_card_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `usage_card_padding` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `usage_chat_detail_indent` | `app/src/main/res/values/dimens.xml` | dimen | `24dp` |
| `usage_cost_column_width` | `app/src/main/res/values/dimens.xml` | dimen | `82dp` |
| `usage_model_functions_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `usage_model_meta_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_model_name_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_title` |
| `usage_model_total_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_section_title` |
| `usage_pill_corner_radius` | `app/src/main/res/values/dimens.xml` | dimen | `999dp` |
| `usage_price_caption_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_price_fact_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_price_fact_value_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `usage_provider_meta_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_provider_total_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_provider_total_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body` |
| `usage_quantity_column_width` | `app/src/main/res/values/dimens.xml` | dimen | `88dp` |
| `usage_section_pill_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_title` |
| `usage_table_divider_height` | `app/src/main/res/values/dimens.xml` | dimen | `1dp` |
| `usage_table_header_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_table_header_quantity_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_fine_print` |
| `usage_table_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `usage_table_quantity_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `usage_total_bottom_gap` | `app/src/main/res/values/dimens.xml` | dimen | `14dp` |
| `usage_total_cost_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_usage_total` |
| `usage_total_label_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `usage_total_meta_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `usage_total_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `version_tab_field_padding` | `app/src/main/res/values/dimens.xml` | dimen | `12dp` |
| `version_tab_menu_inset` | `app/src/main/res/values/dimens.xml` | dimen | `2dp` |
| `version_tab_menu_size` | `app/src/main/res/values/dimens.xml` | dimen | `36dp` |
| `version_tab_spacing` | `app/src/main/res/values/dimens.xml` | dimen | `10dp` |
| `version_tabs_top_gap` | `app/src/main/res/values/dimens.xml` | dimen | `16dp` |
| `voice_browser_action_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_metadata` |
| `voice_browser_filter_extra_row_gap` | `app/src/main/res/values/dimens.xml` | dimen | `8dp` |
| `voice_browser_filter_spacer_height` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `voice_browser_filter_spacer_width` | `app/src/main/res/values/dimens.xml` | dimen | `0px` |
| `voice_browser_segment_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `voice_identity_dialog_radio_button_text_size` | `app/src/main/res/values/dimens.xml` | dimen | `@dimen/typography_body_small` |
| `warn_bg` | `app/src/main/res/values/colors.xml` | color | `#1F994444` |
| `warning` | `app/src/main/res/values/colors.xml` | color | `#ffff3d00` |
| `white` | `app/src/main/res/values/colors.xml` | color | `#ffffffff` |
| `window_background` | `app/src/main/res/values/colors.xml` | color | `#1b1b1e` |

### Theme and Component Attributes

| Name | Definition | Format or Enum |
|---|---|---|
| `MaxHeightScrollView.scrollMaxHeight` | `app/src/main/res/values/attrs.xml` | `dimension` |
| `ParameterSectionHeader.parameterInfo` | `app/src/main/res/values/attrs.xml` | `string` |
| `ParameterSectionHeader.parameterTitle` | `app/src/main/res/values/attrs.xml` | `string` |
| `SegmentedPill.segmentAnimationMs` | `app/src/main/res/values/attrs.xml` | `integer` |
| `SegmentedPill.segmentThumbColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appAccentForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appActiveMemoriesActivityBoldTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appApiEndpointEditorActivityPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance3` | `app/src/main/res/values/attrs.xml` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance4` | `app/src/main/res/values/attrs.xml` | `float` |
| `appApiEndpointEditorActivityPreservedAppearance5` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appApiEndpointEditorActivityPreservedAppearance6` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appAppDropdownBoldTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appAppDropdownNormalTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appAssistantMessageBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appAssistantMessageTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appAvatarBlueBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarBlueForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarCyanBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarCyanForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarEpicBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarEpicForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarGreenBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarGreenForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarOrangeBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarOrangeForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarPurpleBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarPurpleForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarRedBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarRedForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarYellowBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appAvatarYellowForegroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appBackdropColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCampaignDetailActivityPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appCardWordCountAlertColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryArtSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryBusinessSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryDevelopmentSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryEducationSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryGamingSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryMusicSampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCategoryProductivitySampleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChangeUsernameDialogPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChatActionIconFallbackColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChatBuiltinAvatarTintColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChatExportDialogPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChatLaunchShadowColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChatMessageMetaOpacity` | `app/src/main/res/values/attrs.xml` | `float` |
| `appChatMessageSwipeRestoredOpacity` | `app/src/main/res/values/attrs.xml` | `float` |
| `appChatReadbackActiveIconColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChatThemeColorFallbackColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appChatTopBarRestoredOpacity` | `app/src/main/res/values/attrs.xml` | `float` |
| `appChatVersionPickerItemGravity` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChatVersionPickerOrientation` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChatsListFragmentPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance10` | `app/src/main/res/values/attrs.xml` | `float` |
| `appChooseProviderActivityPreservedAppearance11` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance12` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance13` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance14` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance15` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance16` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appChooseProviderActivityPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `float` |
| `appChooseProviderActivityPreservedAppearance9` | `app/src/main/res/values/attrs.xml` | `float` |
| `appConversationIndexingIconPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appConversationModeSelectorPreservedAppearance5` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appConversationModeSelectorPreservedAppearance6` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appConversationModeSelectorPreservedAppearance7` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appConversationModeSelectorPreservedAppearance8` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appConversationModeSelectorPreservedAppearance9` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appConversationPreviewSheetPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appCropCornerGuideFraction` | `app/src/main/res/values/attrs.xml` | `float` |
| `appCropGuideColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCropScrimColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appCropWindowFraction` | `app/src/main/res/values/attrs.xml` | `float` |
| `appDecorativePanelBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDecorativeSecondaryTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDecorativeTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDecorativeTintColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDecorativeWashEndColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDecorativeWashStartColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDefaultPromptMarkerColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDisabledIconColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appDrawerEmphasisTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appDrawerFontFamily` | `app/src/main/res/values/attrs.xml` | `reference&#124;string` |
| `appDrawerRegularTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appDropdownBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appDropdownBorderColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appDropdownDisabledBorderColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appDropdownDisabledTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appDropdownLabelColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appDropdownTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appEditChatTitleDialogPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appErrorIndicatorColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appFavoriteModelListAdapterPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance3` | `app/src/main/res/values/attrs.xml` | `float` |
| `appFavoriteModelListAdapterPreservedAppearance4` | `app/src/main/res/values/attrs.xml` | `float` |
| `appFieldAccentTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appFontFamily` | `app/src/main/res/values/attrs.xml` | `reference&#124;string` |
| `appGalleryBadgeIconColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appHintConfirmDialogPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appIncludeEditDialogPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appInputBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appInputTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appLogErrorHighlightColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appLoreBooksListActivityPreservedAppearance9` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appMaterialFieldTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appMemoryBackupRestoreActivityPreservedAppearance8` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appMemoryFilterPanelActivityPreservedAppearance4` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appMemoryFilterPanelWidthDivisor` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appMemoryPossibleMatchReviewActivityBoldTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appMemorySearchHintColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appModelListAdapterPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appModelListAdapterPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `float` |
| `appModelRuleTagsActivityPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appModelRuleTagsActivityPreservedAppearance3` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appModelSelectedTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appPageBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appParameterSectionHeaderPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appPlainFieldTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appPreservedAppDropdownTextViewAlphaOpacity0p38` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedAppDropdownTextViewAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedChatListAdapterItemViewAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedChooseProviderActivityAlphaOpacity0p3` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedDedicatedModelRowsEndpointGearAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedDedicatedModelRowsRoutingValueAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedDedicatedModelRowsViewAllAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedExperimentalModelBlockAlphaOpacity0p5` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedExperimentalModelBlockAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity0p55` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedFavoriteModelListAdapterViewHolderReasoningSettingsAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity0p6` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedGeneratedImageGalleryAdapterItemViewAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedLoreBookItemAdapterUiAlphaOpacity0p5` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedLoreBookItemAdapterUiAlphaOpacity1p0` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedMaterialAdapterColorDrawableAlphaOpacity150` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appPreservedModelListAdapterViewHolderReasoningIndicatorAlphaOpacity0p55` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedProfileImageGalleryAdapterRootAlphaOpacity0p6` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedProfileImageGalleryAdapterRootAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity0p5` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedQuickSettingsBottomSheetDialogFragmentRowAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity0p5` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedReasoningSettingsActivityRowThinkingAlphaOpacity1` | `app/src/main/res/values/attrs.xml` | `float` |
| `appPreservedRotationDialViewAlphaOpacity160` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appPromptVariantEditorPreservedAppearance1` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appPromptVariantEditorPreservedAppearance2` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appQuickSettingsBottomSheetDialogFragmentPreservedAppearance3` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appQuickSettingsBottomSheetDialogFragmentPreservedAppearance4` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appRotationMajorTickHeight` | `app/src/main/res/values/attrs.xml` | `float` |
| `appRotationMinorTickHeight` | `app/src/main/res/values/attrs.xml` | `float` |
| `appRotationPointerBottom` | `app/src/main/res/values/attrs.xml` | `float` |
| `appRotationPointerTop` | `app/src/main/res/values/attrs.xml` | `float` |
| `appRowSubtitleColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appRowTitleColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appSearchResultAdapterBoldTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appSelectedChatBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSelectedTileSubtitleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSelectedTileTitleColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSttVocabularyRemoveDialogOrientation` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appSubtleTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appSuccessTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSummarizerBadgeAlertTextColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSwipeDeleteActiveBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSwipeDeleteBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSwipePinActiveBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appSwipePinBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appTagChipBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appTextMarkerColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appTitleTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appTransparentColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appTtsManagerChartRowGravity` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appTtsManagerRemoveCellTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appTtsModelPickerEmptyGravity` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appUsageModelBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appUsageModelTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appUsageProviderBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appUserMessageBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appUserMessageTextColor` | `app/src/main/res/values/attrs.xml` | `color` |
| `appVoiceBrowserFilterRowOrientation` | `app/src/main/res/values/attrs.xml` | `integer` |
| `appVoiceBrowserFilterSpacerWeight` | `app/src/main/res/values/attrs.xml` | `float` |
| `appVoicePreviewLoadingColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appWarningBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appWindowBackgroundColor` | `app/src/main/res/values/attrs.xml` | `color&#124;reference` |
| `appWorldDetailActivityBoldTextStyle` | `app/src/main/res/values/attrs.xml` | `integer` |

### Color State Assets

| Asset | Exact State Definition |
|---|---|
| `app/src/main/res/color/chat_jump_tint.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorPrimary" ns0:alpha="@dimen/chat_jump_icon_alpha" /> </selector> |
| `app/src/main/res/color/chat_selection_action_tint.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:alpha="?android:attr/disabledAlpha" ns0:color="?attr/colorPrimary" ns0:state_enabled="false" />     <item ns0:color="?attr/colorPrimary" /> </selector> |
| `app/src/main/res/color/dropdown_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:state_enabled="false" ns0:color="?attr/appDropdownDisabledTextColor" />     <item ns0:color="?attr/appDropdownTextColor" /> </selector> |
| `app/src/main/res/color/field_counter_limit_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorError" ns0:state_activated="true" />     <item ns0:color="?attr/appSubtleTextColor" /> </selector> |
| `app/src/main/res/color/gallery_dropdown_stroke.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:state_enabled="false" ns0:color="?attr/appDropdownDisabledBorderColor" />     <item ns0:color="?attr/appDropdownBorderColor" /> </selector> |
| `app/src/main/res/color/model_picker_filter_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorOnPrimaryContainer" ns0:state_selected="true" />     <item ns0:color="?attr/colorOnSurfaceVariant" /> </selector> |
| `app/src/main/res/color/parallel_response_tab_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:state_selected="true" ns0:color="?attr/colorPrimary" />     <item ns0:color="?attr/appRowSubtitleColor" /> </selector> |
| `app/src/main/res/color/row_radio_flag_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorError" ns0:state_activated="true" />     <item ns0:color="?attr/appRowTitleColor" /> </selector> |
| `app/src/main/res/color/save_icon_tint.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:state_enabled="false" ns0:color="?attr/colorPrimary" ns0:alpha="0.38" />     <item ns0:color="?attr/colorPrimary" /> </selector> |
| `app/src/main/res/color/segmented_pill_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorOnSecondaryContainer" ns0:state_selected="true" />     <item ns0:color="?attr/colorOnSurfaceVariant" /> </selector> |
| `app/src/main/res/color/surface_level1_overlay.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:alpha="0.0512" ns0:color="?attr/colorPrimary" /> </selector> |
| `app/src/main/res/color/surface_level4_overlay.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:alpha="0.1189" ns0:color="?attr/colorPrimary" /> </selector> |
| `app/src/main/res/color/surface_level5_overlay.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:alpha="0.1354" ns0:color="?attr/colorPrimary" /> </selector> |
| `app/src/main/res/color/voice_browser_segment_background.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorPrimaryContainer" ns0:state_checked="true" />     <item ns0:color="?attr/appDropdownBackgroundColor" /> </selector> |
| `app/src/main/res/color/voice_browser_segment_text.xml` | <selector xmlns:ns0="http://schemas.android.com/apk/res/android">     <item ns0:color="?attr/colorOnPrimaryContainer" ns0:state_checked="true" />     <item ns0:color="?attr/appTextColor" /> </selector> |

Pixels remain pixels. Truncating dp conversions still truncate; rounded conversions still round. The drawer keeps its original system-default font. Future themes must be verified across all component families.
