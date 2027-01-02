# UI Style Guide

This file is the usage map for the app's shared visual system.

The actual style values live in `app/src/main/res/values/themes.xml`. This guide explains which shared style or shared layout to use and when to use it. Conversion status belongs in `ui-style-adoption.md`. Git history preserves rollout history and old fixes.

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
3. check `ui-style-adoption.md` before treating another screen as a reference;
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

The palette contract consists of independently named visual zones; `ui-redesign-plan.md` Section 4.5 records the existing zone names. A palette is one complete appearance, with independently chosen light and dark variants for the built-in presets. A palette — whether a compiled preset overlay or a future user-saved custom theme — defines values for those zones. A future saved custom palette may apply at startup and require a restart; shared styles must keep that route open.

Shared styles resolve repeated colors through theme attributes (zone attributes or mapped Material roles), never through palette-specific `@color/` values that a palette cannot override. New custom-drawn backgrounds — including the outline and glow treatments — must read theme attributes, and exceptional visuals (bubbles, button state lists, icon tints, dialogs) get their colors from shared drawables or one shared code path, never from color-handling code copied into individual screens.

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

### Theme color slots

Every color a screen, shape or code path shows is read from a theme slot: `?attr/...` in XML, and `MaterialColors.getColor(view or screen context, attr)` in code, never the application context. Each slot points at a named color in `colors.xml`, which holds the value. To repaint, change the named color, or have a palette overlay point the slot at a different color. Spots that shared a named color still share it, so a repaint reaches all of them.

Every slot is defined in `Base.Theme.App` and `ThemeOverlay.Phosphor.Base`; the app slots are also defined in `AssistantWindowTheme`. A new palette defines all of them.

**Material roles.** Set explicitly so Android never falls back to its own stock values. Each points at a `theme_*` color in `colors.xml` holding the exact Material 3 Dark default (material 1.14.0) the app showed before: `colorSurface`, `colorSurfaceDim`, `colorSurfaceBright`, `colorSurfaceContainerLowest`, `colorSurfaceContainerLow`, `colorSurfaceContainer`, `colorSurfaceContainerHigh`, `colorSurfaceContainerHighest`, `colorSurfaceVariant`, `colorSurfaceInverse`, `colorOnSurface`, `colorOnSurfaceVariant`, `colorOnSurfaceInverse`, `android:colorBackground`, `colorOnBackground`, `colorOutline`, `colorOutlineVariant`, `colorPrimaryContainer`, `colorOnPrimaryContainer`, `colorPrimaryInverse`, `colorPrimaryFixed`, `colorPrimaryFixedDim`, `colorOnPrimaryFixed`, `colorOnPrimaryFixedVariant`, `colorSecondaryContainer`, `colorOnSecondaryContainer`, `colorSecondaryFixed`, `colorSecondaryFixedDim`, `colorOnSecondaryFixed`, `colorOnSecondaryFixedVariant`, `colorTertiary`, `colorOnTertiary`, `colorTertiaryContainer`, `colorOnTertiaryContainer`, `colorTertiaryFixed`, `colorTertiaryFixedDim`, `colorOnTertiaryFixed`, `colorOnTertiaryFixedVariant`, `colorError`, `colorOnError`, `colorErrorContainer`, `colorOnErrorContainer`. `colorPrimary`, `colorOnPrimary`, `colorSecondary`, `colorOnSecondary` and `colorAccent` were already set.

**App slots**, in addition to the text-zone attributes above:

| Slot | Named color | Used for |
|---|---|---|
| `appHintTextColor` | `text_hint` | hint text in fields and search boxes |
| `appSoftHintTextColor` | `memory_hint_soft` | softer hint in the memory list search |
| `appSearchFieldTextColor` | `text_field` | typed text in search fields |
| `appSuccessIconColor` | `light_green` | save icon after a successful save |
| `appActionMenuBlurColor` | `blur_background` | tint over the blurred chat action menu |
| `appRippleColor` | `ripple` | press ripple on shared buttons and rows |
| `appButtonBackgroundColor` | `button` | accent button fill |
| `appSelectedBackgroundColor` | `accent_900` | selected model row, active settings tile |
| `appSurfaceLevel4OverlayColor` | `surface_level4_overlay` | level-4 tonal overlay (chat header, tonal buttons) |
| `appSurfaceLevel5OverlayColor` | `surface_level5_overlay` | level-5 tonal overlay (tonal buttons, inactive tiles) |
| `appTipBackgroundColor` | `tip` | tip box background |
| `appWarningBackgroundColor` | `warn_bg` | warning box and warning button background |
| `appDisabledBackgroundColor` | `disabled_background` | disabled tile background |
| `appImageLabelScrimColor` | `image_label_scrim` | dark scrim behind labels over images; image framing scrim |
| `appOnBlurTextColor` | `on_blur_monotone` | text and icons on the blurred Welcome, About, Terms, Purpose and Activation screens |
| `appOnBlurSecondaryTextColor` | `on_blur_monotone_secondary` | secondary text on those screens |
| `appOnBlurButtonColor` | `tint_on_blur_monotone` | buttons on those screens |
| `appBlurBackgroundColor` | `harmonized_blur_background` | background behind the blur |
| `appBlurAccent1Color` | `harmonized_blur_foreground1` | first colored shape behind the blur |
| `appBlurAccent2Color` | `harmonized_blur_foreground2` | second colored shape behind the blur |
| `appErrorAccentColor` | `error` | error text, error outlines and error icons |
| `appSuccessTextColor` | `success` | success text |
| `appMarkerTextColor` | `marker` | faint marker next to chat names |
| `appFieldAccentColor` | `button` | accent tint on the Add Chat name field |
| `appImageBackdropColor` | `image_backdrop` | backdrop behind full-screen images and image framing |
| `appOnImageColor` | `on_image` | text, lines and checkmarks drawn over images |
| `appSelectedTextColor` | `accent_250` | text of the selected model row |
| `appInverseTitleTextColor` | `text_title_inv` | title on an active tile or selected prompt |
| `appInverseSubtitleTextColor` | `text_subtitle_inv` | subtitle on an active tile or selected prompt |
| `appDisabledIconColor` | `disabled_icon` | icon on a disabled tile |
| `appLogErrorTextColor` | `light_red` | red highlights in the logs viewer |
| `appDefaultMarkerColor` | `light_green` | dot marking the default prompt variant |
| `appCountAlertTextColor` | `card_count_alert` | word count over the card limit |
| `appListeningColor` | `mic_listening_green` | voice play and read-aloud buttons while active |
| `appFilterChipBackgroundColor` | `accent_100` | memory filter chips |
| `appLaunchScrimColor` | `shadow` | dim behind the chat screen when it opens at launch |
| `appChatSearchMatchColor` | `chat_search_match` | behind every word Chat Search found |
| `appChatSearchCurrentMatchColor` | `chat_search_match_current` | behind the found word Chat Search's counter points at |
| `appPendingSwipeAcceptColor` | `pending_swipe_accept` | pending card checkmark, tint, and text while swiping right to accept |
| `appPendingSwipeRejectColor` | `pending_swipe_reject` | pending card X icon, tint, and text while swiping left to reject |

**Fixed on purpose (not theme slots):** the summarizer error badge (owner ruling: white circle, red ring and red number in every theme); prompt-category colors; colors drawn into files rather than on screen (exported chat PDF, generated default avatar images, the PDF-reading page, the image-crop cutout); a ripple's invisible mask shape; transparent; and the AMOLED, message box, keyboard and voice-notification code, which is left as it is.

### Color Theme

Open **Appearance and Behaviors → Color Theme** below **App Appearance**. The palette icon opens the picker and the Google Cards Stack icon opens app appearance. The screen follows design study 4. Applying a preset saves its permanent ID and explicit light or dark mode in the global `ui_palette` preference. Missing, retired and invalid choices use Rhubarb Dark. The picker redraws on Apply and parent settings pages refresh on return. An existing chat retains its colors until reopened so changing a palette cannot interrupt a voice session.

#### Editing a Palette

1. Open `app/src/main/res/values/palette_rhubarb.xml` or the file for the desired ID. Edit the display name, three signature dots, or either mode independently. Each mode has its own page, card, header, two bubble fills and their text, accent and its text, body, quiet text, line and border colors.
2. Keep the ID stable across renames. To add a preset, give its resources unique names, inherit `Palette.Vivid` or `Palette.Calm` for both modes and register one `Preset` in `theme/Palettes.kt`. Catalog order sets tile order within each group. The grid accepts an odd final row.
3. Edit `palette_roles.xml` to change shared mappings or strengths. `Palette` inherits the base, then maps Material and app roles to the preset. Keep normal text contrast at least 4.5 to 1. Check light and dark previews and the actual chat. Status and warning colors stay independent.

#### Icon Colors

Built-in chat list glyphs use the palette accent on the page color and switch to the on-accent color on a selected icon. Chat photos retain their own colors. Pins use the main text color. Pin and unpin swipes use the accent pair when active, while delete uses the error pair. Disabled tile icons use the quiet text color on the tile surface. A disabled control is temporarily unavailable, such as a save action before any changes. This state is independent of the light or dark version chosen in Color Theme.

#### Borders and Glow

`PaletteEdge` paints over the existing opaque message and composer backgrounds. The page background, bubble fill, outside halo and foreground text remain separate. Calm has one solid edge. Vivid blends three colors diagonally and fades outward. Strength is peak opacity in percent. Zero removes that halo. No user sliders or background media are included.

| Surface | Strength resource | Spread resource | Starting values |
| --- | --- | --- | --- |
| Messages | `palette_bubble_strength` | `palette_bubble_halo` | 45%, 7dp |
| Typing box | `palette_input_strength` | `palette_input_halo` | 25%, 5dp |
| Active saved model | `palette_model_strength` | `palette_model_halo` | 95%, 10dp |

The saved model adapter keeps the shared card fill, text, ripple and activation dashes. Only the active identity receives the Vivid halo. Rebinding clears an old halo. The model card inset allows the glow to extend beyond the card. Headers, ordinary settings rows and dialogs have no glow.

#### Picker Styles

All names below use the `Widget.App.Palette.` prefix in `palette_widgets.xml`.

| Styles | Purpose |
| --- | --- |
| Body, Center | Screen spacing and centered Custom placeholder |
| Row, Tile, Heading | Equal grid columns, overlapping dots, selection and name |
| Both, Card, Apply | Comparison switch, full width preview panels and applied state |
| Demo, Bar, Part, Reply, Mine, Message, Hint | Chat sample with the candidate theme and real solid bubble drawables |
| SampleRow, Sample, ExampleSwitch | Preview controls with no settings side effects |
| Swatch, Labels, Name, Detail | Color square, title, explanation and hexadecimal value |

Both category and mode controls use `Widget.App.SegmentedPill` and its Option style. Browsing changes the preview only. The dual view shows Light Mode followed by Dark Mode, each with its own action. The single view moves the action beside the name.

### Applying a palette from the Palette Designer

The standalone [Palette Designer](design/themes/palette-designer.html) starts with Rhubarb Dark colors. The designer retains additional experimental controls. Its exported DATA line belongs to the web tool. Transfer the labeled values into the preset XML. For translucent colors convert the web alpha suffix to Android’s leading alpha byte.

Page and drawer share `colorSurface`. Cards, message box and dropdowns use `colorSurfaceContainerHigh`. Buttons and selected controls use `colorPrimary` and `colorOnPrimary`. Main and quiet text use `colorOnSurface` and `colorOnSurfaceVariant`. Bubble fills and text are independent. The chat and settings headers use the preset’s opaque `appSurfaceLevel4OverlayColor`. The web designer’s optional linked header calculation is a design aid.

**Not in the tool.** Error, warning and success colors are not part of palettes and stay as they are (owner ruling). The tool's "Default" palette is a plain grey reset for the tool only; it never goes into the app.

**Keeping the tool accurate.** When a theme slot or named color changes in the app, update the tool's color list (each color's `app` text and starting value) and its list of linked colors in `design/themes/palette-designer.html` in the same change.

### Remove later

These files are never shown or used by the current app. They are recorded here for a separate removal:

- `res/drawable/border_quick_tile_bottom.xml`
- `res/drawable/border_quick_tile_middle.xml`
- `res/drawable/border_quick_tile_top.xml`
- `res/drawable/btn_accent_4.xml`
- `res/drawable/btn_accent_8.xml`
- `res/drawable/btn_accent_bottom_left.xml`
- `res/drawable/btn_accent_bottom_right.xml`
- `res/drawable/btn_accent_center.xml`
- `res/drawable/btn_accent_outline_v2.xml`
- `res/drawable/btn_accent_tonal_selector_tint.xml`
- `res/drawable/btn_accent_tonal_selector_transparent.xml`
- `res/drawable/btn_accent_tonal_selector_v8.xml`
- `res/drawable/btn_accent_tonal_transparent.xml`
- `res/drawable/btn_accent_top_left.xml`
- `res/drawable/btn_accent_top_right.xml`
- `res/layout/debug_activity_assistant_fs_overlay.xml`
- `java/org/teslasoft/assistant/ui/fragments/tabs/ChatsListFragment.kt`
- `java/org/teslasoft/assistant/ui/adapters/ChatListAdapter.kt`
- `res/layout/fragment_chats_list.xml`
- `res/layout/view_chat_name.xml`
- `res/layout/view_chat_name_min.xml`

### Icons have no background of their own (owner ruling, Oct 9 2026)

An icon or icon button shows only the icon: no filled shape, tonal circle,
or colored background behind it, unless the owner has specified one for that
control. The touch ripple is allowed. Use a borderless icon style such as
`Widget.App.QuickTile.EditButton`. Existing icons that already have a
background are not to be changed on sight; each needs the owner's decision.

A change to a shared style or shared layout may alter every screen using it. Treat that as an app-wide visual decision, not a local cleanup.

Legacy per-screen AMOLED recoloring is not part of the future theme system. Its current status is recorded in `ui-style-adoption.md`.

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

Provider Unavailable uses `App.MaterialAlertDialog` for its centered title and
`dialog_provider_unavailable_actions.xml`: the three routing actions use
`DialogActionRow` with `AppButton.Primary.Inline`; Cancel is centered on its
own bottom line using `AppButton.Primary.Inline.Centered.BelowDialogRow`.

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

### Background status shade

Use `Widget.App.StatusShade.*` for the non-blocking, collapsible status shade
attached below the top header across the app while Compaction, Summarizing, or
the Memory Scanner is active (or awaiting confirmation after finishing). It
inherits `Widget.App.ProgressDialog.*` typography and bar roles while adding
shade-specific layout rules: `Widget.App.StatusShade` (surface using
`bg_status_shade` with rounded bottom corners and elevation), `HeaderRow`,
single-line `Title` (`maxLines=1`, `ellipsize=end`), `Percent`, trailing
`Chevron` (pointing down when expanded, rotated right when collapsed), `Body`,
right-aligned `Actions` (`ActionDestructive` and `ActionPrimary`), and
`Divider` between stacked operations. Spacing and sizes live in
`status_shade_*` dimensions. Current user: `BackgroundStatusShade`
(`view_background_status_shade.xml`, `view_status_shade_summarizer_item.xml`,
`view_status_shade_memory_item.xml`).

### Title and explanatory text

Use `setTitle` for the dialog heading or its single short question.

Use `setMessage` only for separate explanatory text beneath the title.

A dialog containing only a short question should place that question in the title and omit the message.

### Save confirmation on a header Save icon

All header save discs use `Widget.App.ActionBar.SaveButton`, which inherits the standard header geometry and supplies a neutral borderless background plus the shared normal/disabled tint (`color/save_icon_tint`). Per-screen chrome and `ScreenChrome` must not recolor their backgrounds. This applies to every header save disc, including both API Endpoint layouts.

Use `SaveIconFlash.flash(button)` after a successful save and `flashError(button)` when validation or a reported save failure blocks it. Feedback colors come only from `Widget.App.SaveIcon.Success` and `.Error`; the helper changes only the drawable tint. Red lasts five seconds; success lasts 2.5 seconds. Both durations live in shared integer resources. Screens that keep a saved indicator until the next edit use `markSaved` and `reset`. Repeated feedback retains the original normal tint, including when switching between failure and success.

### Confirmation with a "hide this hint" switch

Use `HintConfirmDialog.show(...)` (`org.teslasoft.assistant.ui.util`) for an explanatory, non-destructive confirmation that the user may choose to stop seeing. Title and message use the standard dialog, the actions use `dialog_two_actions_cancel_first.xml` (Cancel left, Okay right), and the shared `layout/view_dialog_hint_toggle.xml` puts the hide switch on its own line beneath the buttons in ordinary body text (`Widget.App.CheckOption.Label`), on by default (owner ruling, Oct 3 2026). Current users: the Conversation Summary screen's Unsummarize and Resummarize. The Compaction Summary screen uses a **Compact Conversation** toggle row at the top of the page instead, with no confirmation.

### Standard discard-changes dialog

Use `DiscardChangesDialog.show(context) { onDiscard }` for a full-screen editor with unsaved changes.

Do not rebuild or reword this dialog at individual call sites.

### PDF conversion progress

`dialog_pdf_conversion.xml` uses `ProgressDialog.Content`, `HeaderRow`/`Title`,
`Explanation` immediately under the title, `Bar`, `Status`/`Dots`, and `Model`
(via `PdfConversion.TotalTime`) for the elapsed timer. `PdfConversion.StatusRow`
adds vertical centering, and `PdfConversion.Spinner` uses Material's extra-small
circular indicator. Both variants share the same title and explanatory text.
A single page in a single uncached local PDF shows the spinner and converting
label. Multiple pages across one or more PDFs use the large shared bar without
percentage text; several files also show the current file number. Completed
pages across all converting files fill the bar. Native and cached PDFs do not
join the conversion job. The clock starts with the job, survives screen
reattachment, and stops with its view. Success dismisses automatically and the
existing send checks continue. The sole action is Cancel, using
`dialog_single_cancel.xml`, `Widget.App.Dialog.Actions`, and
`AppButton.Destructive.Dialog`. Existing compaction views/styles are unchanged.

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

Use the `.Flush` row style (with `.Label.Flush` for its label) on a plain settings screen where the selector should read as an ordinary row rather than a card tile: it drops the tonal pill background and the label's leading inset, and the label matches the screen's other row titles in weight and color, so the row does not stand out mid-list. The screen still supplies its own horizontal padding to match its rows. The base `Widget.App.Row.Selector` (indented, pill-backed, bold-accent label) stays reserved for the Quick Settings card. Current `.Flush` examples: the language selectors on Voice & Speech.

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

This style does not change a picker's presentation (dialog vs. full screen, search box, button layout) — only how each row's checked/unchecked state resolves its color. The Select AI Model list (`view_model.xml`) still uses its own pre-existing local version of this same pattern and has not been migrated onto this shared family — see `ui-style-adoption.md`.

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

### Filter Panel Header

Use `Widget.App.ActionBar.FilterPanel` for the memory filter panel in
`activity_memory_filter_panel.xml`. The auto-sizing left-aligned title ends
before **Reset**. Place the borderless text action immediately before the
trailing double back chevron (`ic_back`). The entire padded 48dp-high
`Widget.App.Filter.Reset` target clears filters and unfinished entries in
place. Keep the header fixed while the body scrolls. Apply `ScreenChrome`
and its keyboard-aware system insets to the page. The shared model rule
panel retains its separate Apply action.

### Dropdown Headers

The memory browser places `Widget.App.Dropdown.CanonicalValue` in the
title space. Borderless actions share the remaining row. The attachment
picker retains its title. In the model picker, View All places the same
control at the trailing edge for multiple available API profiles. Size it
to the longest label with `AppDropdown.sizeToOptions`, reserving room for
the auto-sizing title. Keep the original centered header on other tabs and
for a single available profile.

### Memory Filter Controls

Use the model picker’s `SegmentedPill`, `FilterPill` and `FilterOption`
for date kinds. Place editable dates with calendar actions below the hint,
stacking them when space is limited. **Add Date Filter** commits one
removable row. Ranges include both endpoints. Ranges of one kind are
alternatives and different kinds must all match. Processed applies only
to pending drafts. Important follows event recurrence.

Multi-select filters stage a value until **Add**. Use
`Widget.App.Chip.Removable.Filter` for selections, with the dropdown
corner radius. Tag suggestions stay below the field. The tag icon opens
a read-only alphabetical index with persistent search.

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

The Chat Outline screen (`activity_chat_outline.xml`, owner design Nov 13 2026) is laid out like the Compaction Summary screen from shared families: the header (`ActionBar`, `BackButton`, `Title.NearBack`, a `ChainedButton` Summarizer Settings cog followed by a `ChainedButton` trash can, `SaveButton`), `Widget.App.Page.Content`, the chat's title centered as `Widget.App.ChatOutline.ChatTitle` (a centered `Widget.App.Section.Title`, owner ruling Nov 18 2026), the Outline Prompt line (a `Widget.App.Page.ControlRow` holding `Widget.App.Dropdown.CanonicalLabel`, `Widget.App.Dropdown.CanonicalValue.Trailing.Fill` and `Widget.App.Dropdown.TrailingGear`), Generate New Outline as `AppButton.Primary.Inline.Centered.BelowIntro`, and the outline tabs on the `VersionTabs` family with `PromptTab` / `PromptTab.Active`. It adds only:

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

Standard dropdowns use this visual family. See the compact Favorites card exception below. A screen may arrange the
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
- Use the Quick Settings standard. The closed control and each open menu option
  are 40dp high with 14sp text at the default font scale. A standard inline
  row adds 8dp above and below the control, giving a 56dp row before any
  separate section gap. Keep the control height separate from row padding.
- Use `Widget.App.Dropdown.Row` for shared vertical padding and
  `Widget.App.Dropdown.Inline` for the control. Quick Settings inherits these
  through its segment and tile styles. In horizontal LinearLayouts use
  `Widget.App.Dropdown.Row.Horizontal` and `Widget.App.Dropdown.Inline.Fill`,
  as in AI Model Settings. Change the shared styles instead of adding local
  heights or padding.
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

#### Model picker empty state

`Widget.App.ModelPicker.EmptyText` is a centered `Widget.App.Section.Hint`
inset by `model_picker_gutter`, shown beneath a model picker's cards when the
list is empty because of a failure or a search with no match. Current user:
the voice model picker.

#### Compact provider dropdown in a model picker card

Favorites uses `Widget.App.ModelPicker.FavoriteProvider` for the provider or
service tier beside the API profile. This is an exception to the standard
closed control. Use the card subtitle font, one line, no chevron, 6dp on
each side and 1dp above and below. The outline wraps the label within the
available space. Long names truncate at the end. Keep the open menu wide
enough for alternative names independently of the closed label.

Recent retains `Widget.App.ModelPicker.ProviderDropdown`. Both cards show
plain subtitle text when there are no alternatives.

#### Search pill (dropdown joined to a search field)

`Widget.App.SearchPill` joins a search scope dropdown and its search field in
one fully rounded outline (`bg_search_pill`, `?attr/colorOutline`), every part
the same height (`search_pill_height`) by owner request (Nov 14 2026). It is
the one place a dropdown is drawn this way. Inside it, in order:
`Widget.App.SearchPill.Scope` (the dropdown's value and chevron in the
dropdown text color, no box of its own; it opens the shared `AppDropdown`
menu), `Widget.App.SearchPill.Divider` (a thin vertical line), then
`Widget.App.SearchPill.Icon` and `Widget.App.SearchPill.Field`. When there is
no provider search, keep AI Models as a fixed label and retain the divider.
Remove the chevron and disable scope selection. When the All, New and Free
filter group is absent, place Sort immediately before the manual entry pencil
on the search row. Otherwise keep Sort beside the filters. Sizes live in `search_pill_*`. Current user: the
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
- `Widget.App.VoiceBrowser.ProviderLine` — the Provider dropdown
  (`Widget.App.StackedSelector.Value`) and, after it, a
  `Widget.App.StackedSelector.Gear` that opens the voice model picker, on one
  line inset to the screen's content edges (`voice_browser_content_inset`,
  `voice_browser_provider_line_gap`). The dropdown only chooses what to browse.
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
- `bg_chat_composer_hands_free_active` is the conversation button's red background while a hands-free conversation is live. It is inset by `chat_composer_hands_free_active_inset` so it is exactly the size of the circling progress ring that takes the button's place while a reply is generated or speech is transcribed, with the stop square centered where the ring's X is; it never reaches the message box's edges.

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

### Provider availability badges

The Favorites model routing gear can carry `Widget.App.ModelPicker.ProviderWarning`,
an exclamation badge inheriting `Widget.App.Chat.HeaderBadge.Alert`. It uses the
same alert drawable, text color, size and font as the compaction error badge.
`Widget.App.ModelPicker.RoutingFrame` keeps the gear's existing action size;
the badge sits at its top-end corner. Visibility follows confirmed availability
of the favorite's saved default, with no discovery requests while binding rows.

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

### Chat Search bar

`view_chat_search_bar.xml` is the chat's Search bar, opened by Search in the
chat menu, directly under the header (below the bookmark bar when that is
open). It pushes the messages down rather than covering them. Everything in it
uses `Widget.App.Chat.SearchBar.*`:

- `Widget.App.Chat.SearchBar` is the bar: two rows on the chat header's own
  surface (`bg_chat_header`), so the header and bar read as one surface.
- Row one (`.Row`) is the search field and Close. The field is the shared
  search pill: `.Pill` (a `Widget.App.SearchPill.InPanel` that takes all the
  width Close leaves) holding `Widget.App.SearchPill.Icon` and `.Field` (a
  `Widget.App.SearchPill.Field`).
- `.Divider` separates the rows in `?attr/colorOutlineVariant`.
- Row two is the `.Label` (Search Results, in `?attr/appSubtleTextColor`),
  then Previous Match, the `.Counter`, and Next Match. The counter has a fixed
  minimum width (`chat_search_bar_counter_min_width`) so the arrows stay put as
  the numbers change.
- Close and the arrows are `.Action`: the glyph alone with a full touch target,
  tinted by `color/chat_search_action_tint` (`?attr/appTextColor`, dimmed when
  disabled).

Text sizes, spacing and the counter width live in `chat_search_bar_*`
dimensions; all text uses `?attr/appFontFamily`. Found words are drawn behind
the message text by `ui.chat.search.ChatSearchController`:
`?attr/appChatSearchMatchColor` behind every match and
`?attr/appChatSearchCurrentMatchColor` behind the one the counter points at.
Both colors are see-through so the text stays readable. A match is brought to
`chat_search_match_scroll_gap` below the top of the messages. Nothing about
the bar's or the highlights' appearance is set in code.

### Manual compaction marker

`Widget.App.Chat.CompactionMarker` is the centered **Compacted** title between message units; while the chat sends its full conversation instead of the compaction it reads **Uncompacted: Full Chat Sent** in the same style. It inherits the shared section-title typography and owns its spacing and alignment. Both user and assistant row layouts carry the same normally hidden marker slot; the adapter shows exactly one slot at the persisted manual boundary without inserting a synthetic conversation message.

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

## Segmented pill (sliding one-choice row)

`Widget.App.SegmentedPill` with `org.teslasoft.assistant.ui.widgets.SegmentedPill`
holds a row of `Widget.App.SegmentedPill.Option` words of which exactly one is
chosen. The chosen word sits on a highlight capsule that slides over to the
next word chosen. The words share the width equally; a hidden word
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

## Dismissible inline hints

`Widget.App.HintBox` is a rounded, non-modal explanation on the page, using
`bg_hint_box` and the `hint_box_*` dimensions. Its surface resolves
`colorSurfaceContainerHigh`; `HintBox.Title` uses `colorOnSurface` and
`HintBox.Subtext` uses `colorOnSurfaceVariant`. These are theme roles, not
fixed screenshot colors. Both text styles inherit the shared typography.

The title is optional: omit it or set it gone for a body-only box, using
`HintBox.Subtext` with no leading gap. When a title is visible, follow it
with `HintBox.Subtext.AfterTitle`. Optional live notices use `HintBox.Notice`
before the actions.

Place existing `AppButton.Primary.Inline` buttons at the bottom, **Hide This
Hint** first and **Close** to its right. Use `DialogActionRow` with
`HintBox.Actions` and the shared `Dialog.Actions.EndRowFlow` so the pair
can wrap on narrow screens or with large text. There is no corner X.
Close lasts for the screen visit (including configuration recreation);
Hide This Hint persists across future visits and app restarts. The screen
owns dismissal state and its preference key.

Current user: Clean Up Models. Its full existing explanation and live
unchecked-endpoint notice sit inside the hint; the report timestamp and
Check Available Models button stay below it. This introduces shared styles;
the screen's layout and dismissal behavior remain local.

## Clean Up Models result sections

Each result section on Clean Up Models is a `Widget.App.Section.Title` heading,
a `Widget.App.ModelCleanup.Results` list, a `Widget.App.ModelCleanup.None`
"None" line, and (where items can be deleted) a `Widget.App.ModelCleanup.DeleteAll`
button. Cleared Selected Models lists one `Widget.App.ModelCleanup.ClearedLine`
per cleared job model. Spacing lives in `model_cleanup_*`.

The screen reorders entire section containers, keeping headings, result rows,
empty messages and bulk actions together. Populated sections retain their
original order; all empty sections follow them. Favorites with Unavailable
Providers follows Unavailable TTS Models in that original order.

`view_model_cleanup_model.xml` uses `ModelCleanup.ModelRow` / `ModelName`
and a trailing `ModelCleanup.Remove` trash icon with a 48dp touch area. The
name retains the previous model-list subtitle typography. Endpoint headings
use `ModelCleanup.EndpointHeading`, inheriting `Row.Title`. Delete All stays
available alongside individual removals.

`view_model_cleanup_providers.xml` uses that same endpoint-heading style for
the actual model name and `ModelCleanup.ProviderText` (the old model-list
subtitle font) for its profile/scope and provider details. Provider labels
and removal buttons use quantity resources. Omit the available-provider line
when no selected provider remains available. The bottom action row reuses
`DialogActionRow` / `Dialog.Actions.EndRowFlow` and existing primary inline
buttons; its spacing lives in `ModelCleanup.ProviderActions`.

Provider edits reuse Choose Provider in its cleanup-only draft mode, scoped
to the exact favorite and job. Saving applies provider changes; backing out
does not write them. Removal of the final saved provider also removes that
favorite, using the same confirmation as an individual model removal.
Explicitly saving Automatic routing repairs and retains the favorite even
without pinned providers; it is distinct from pressing Remove Unavailable
Provider to remove the last saved provider.

`ModelCleanupRemovalDialog` uses the existing two-button Cancel / Okay
layout and hint-toggle row, no message/subtext, with the title
"Remove {name} Model?". Its switch reads "Hide this pop up for the remainder
of this session." (sentence case, off by default). The choice is temporary
for the current app task/process, shared by individual removals and
last-provider removals; bulk removal confirmations remain separate. Closing
the task or restarting the process restores confirmations. The image
capability warning also uses the shared hint-toggle row, explicitly off by
default, preserving its existing suppression scope and send/cancel actions.

Provider availability is based on complete discovery only, saved alongside
the model report with the profile's host/discovery-path identity. Failed or
partial discovery does not manufacture missing providers. Opening cleanup
reads local state; Check Available Models and Providers performs discovery.
The provider category concerns saved providers of a still-available model;
it does not convert a missing selected provider into a missing base model.
Regression coverage includes policy, persistence, confirmation behavior and
layout inflation. Physical-device visual verification remains pending.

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

### Pending review form and selection

Pending review uses native `view_pending_review_card.xml` and the shared
`view_pending_review_fields.xml` form. Normal Memories/Archived browser rows
retain their existing layout. Specialized roleplay Pending/card placement and
Pending-pair controls remain in their own workflows.

| Component | Shared family / necessary placement variant |
| --- | --- |
| Outer card | `MemoryBrowser.Card` via `PendingReview.Card` |
| Scope, Type, targets | `Dropdown.CanonicalLabel` / `CanonicalValue`, opened by `AppDropdown`; stacked controls fill their column |
| Title and Memory | `Field.Label.AfterRow`, `Field.Box.MemoryTitle`, `Field.Box`; Pending variants make the title initially one line and the complete body grow |
| Tags and target chips | `Chip.Group`, `Chip.Removable`, `TagEntry.*`, `AppButton.Primary.TagEntry` |
| Vibe and Importance | `Field.Box.MemoryVibe` variant grows from one to five lines, then scrolls; canonical signed Importance dropdown shares the Vibe heading |
| Save / Discard | `AppButton.Primary.Inline` / `AppButton.Destructive.Inline`, immediately after the form and before review cards |
| Related card | `PendingReview.Panel`, theme `colorSurfaceContainer` with the existing outline/corners, without stripes |
| Decisions | `SegmentedPill` / `.Option` with wrapping/touch-target variants; explanation below the current selection |
| Restore / pencil / removal | `QuickTile.EditButton` variant with 48dp touch targets and no filled icon background |
| Picker | Shared `ActionBar`, scrolling RecyclerView controls/results, stationary themed footer with Primary/Destructive buttons |

Active cards use **Keep / Retire / Delete**. Archived and Retired cards use
**Keep / Connect / Delete**, retaining inactive status and previous history.
The interface calls stored Superseded records **Retired**. Keep is always the
default and adds no new history connection. Restore on a related card resets
only its title/text. Full-editor changes remain staged with the Pending record.
No word/token meters appear in this form or picker; full-input validation still
runs before the atomic save. The Importance setting hides its control without
changing the stored rating. No default-expansion preference is introduced.

`styles_pending_review.xml` owns the new structural variants and theme surfaces;
`dimens_pending_review.xml` owns their spacing. JVM layout and presentation tests
and Android review UI/store tests cover the controls, draft restoration, atomic
mixed decisions and picker interactions. Physical Pixel 8 visual review remains
separate from automated layout checks.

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
The pending strip shows attachments waiting for the next send.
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

### Model Rules and Rule Books

The library and picker use SearchPill with a trailing filter action. The book directory and open book use the collapsible variant. RuleBack, RuleTags and RuleAdd apply the header title palette color to the shared action bar buttons. RuleFilterButton uses ListTools.Action. The rule status and chevron use the memory browser action column. The memory filter panel supplies the dropdowns and removable selections. Book model assignment uses the rule editor’s Applied Models controls and save action.
