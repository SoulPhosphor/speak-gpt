# Appearance Standardization Audit

## Current Scope

Work starts from `origin/main` and keeps the side-by-side Beta identity.
The app has one temporary static dark base, independent of the phone's
light/dark mode and wallpaper colors. Saved legacy AMOLED settings remain
on disk, and reusable AMOLED resources remain available, but neither may
override the active base. Do not reinstate the old light/dark/mono menu.

Each future palette represents a complete appearance. Both restrained and
decorative treatments must remain possible. A new color-management screen
and a possible user theme editor are separate future work; this pass does
not build either screen or assume the old palette designer is that screen.

“No hard-coded values” applies to visual decisions outside their resource
or shared-style definitions. Functional limits, IDs, vector path geometry,
constraint weights, zero-size constraints, and measured system/keyboard
insets are not arbitrary appearance values and must not be replaced by
unrelated styling tokens.

## Verified Foundation Changes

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
unconverted entries in `ui-style-adoption.md` remain partial or unconverted.

## Remaining Source Inventory

This is a repository-wide candidate scan, followed by inspection of the
foundation paths above. It is not a claim that every candidate was manually
reviewed, inflated, or visually verified. Fixed `@color/` references may be
legitimate state lists, transparent artwork, or functional status colors;
appearance setter calls can apply semantic attributes correctly. Inspect
usage before converting it. Inline dimensions include structural zeroes.

Current scan: **206 layouts** still contain dimension or
fixed-color candidates, including **352 literal text sizes**,
**3413 dimension literals**, and **147 fixed
color-resource/literal references**. Kotlin contains **309 appearance-setting
candidates in 95 files**. Counts describe candidates, not defects.

Highest-count layout candidates:

| Layout | Inline Text Sizes | Dimension Literals | Fixed Color Candidates |
|---|---:|---:|---:|
| `fragment_edit_api_endpoint.xml` | 6 | 121 | 21 |
| `activity_alert_debug_menu.xml` | 33 | 118 | 0 |
| `activity_voice_advanced.xml` | 48 | 99 | 2 |
| `activity_api_endpoint_editor.xml` | 2 | 93 | 0 |
| `activity_api_endpoint_editor_new.xml` | 2 | 93 | 0 |
| `activity_log_cabin.xml` | 12 | 84 | 0 |
| `activity_about_new.xml` | 2 | 51 | 23 |
| `activity_activation.xml` | 4 | 54 | 14 |
| `view_assistant_bot_message.xml` | 3 | 68 | 0 |
| `activity_chat.xml` | 2 | 67 | 0 |
| `fragment_report_content.xml` | 1 | 65 | 1 |
| `activity_edit_user_persona.xml` | 0 | 56 | 0 |
| `fragment_chats_list.xml` | 1 | 54 | 2 |
| `activity_campaign_detail.xml` | 17 | 55 | 0 |
| `view_assistant_user_message.xml` | 2 | 55 | 0 |
| `activity_memory_assistant.xml` | 16 | 54 | 0 |
| `activity_terms.xml` | 5 | 42 | 12 |
| `activity_profile_images.xml` | 4 | 51 | 1 |
| `fragment_playground.xml` | 1 | 46 | 6 |
| `activity_edit_persona.xml` | 0 | 49 | 0 |

Highest-count Kotlin candidates:

| Source | Appearance-Setting Candidates |
|---|---:|
| `java/org/teslasoft/assistant/ui/adapters/chat/ChatAdapter.kt` | 21 |
| `java/org/teslasoft/assistant/ui/fragments/TileFragment.kt` | 16 |
| `java/org/teslasoft/assistant/ui/activities/MemoryBackupRestoreActivity.kt` | 9 |
| `java/org/teslasoft/assistant/ui/activities/LoreBooksListActivity.kt` | 7 |
| `java/org/teslasoft/assistant/ui/activities/ChooseProviderActivity.kt` | 7 |
| `java/org/teslasoft/assistant/ui/activities/memory/MemoryPossibleMatchReviewActivity.kt` | 7 |
| `java/org/teslasoft/assistant/ui/activities/EditPersonaActivity.kt` | 6 |
| `java/org/teslasoft/assistant/ui/activities/LogsActivity.kt` | 6 |
| `java/org/teslasoft/assistant/ui/drawer/DrawerHierarchyAdapter.kt` | 5 |
| `java/org/teslasoft/assistant/ui/activities/LocalWhisperModelsActivity.kt` | 5 |
| `java/org/teslasoft/assistant/ui/activities/ChatActivity.kt` | 5 |
| `java/org/teslasoft/assistant/ui/activities/memory/WorldDetailActivity.kt` | 5 |
| `java/org/teslasoft/assistant/util/WindowInsetsUtil.kt` | 4 |
| `java/org/teslasoft/assistant/ui/drawer/FlatChatIdentityBinder.kt` | 4 |
| `java/org/teslasoft/assistant/ui/chat/ConversationModeSelector.kt` | 4 |

## Conversion Work Still Required

1. Inspect each active screen's repeated components against the shared
   families, including menus, dialogs, adapters and custom views. Resolve
   inline typography, geometry, and remaining fixed color references by role.
   Do not make one style per existing literal or merge unrelated zones just
   because the current values match.
2. Move repeated programmatic padding, shape metrics, opacity, and motion
   values into appropriate shared resources. User-chosen signature typography
   remains user-controlled; do not erase it to make fonts uniform.
3. Replace per-screen surface calculations and hardwired palette lookups
   with the actual semantic roles. A shared, theme-aware runtime renderer is
   valid for visuals XML cannot express; copied per-screen color setters are
   not a replacement for a palette contract.
4. Review size outliers by component purpose and font scaling before changing
   their values. Current resource extraction preserves geometry, not an
   assertion that every existing size is well chosen.
5. Verify the resulting UI with real inflation/layout tests and screenshots.
   Do not require the owner to perform technical testing or certify code.
6. Design new fonts and complete palettes visually before implementing the
   new management screen. Future decorative outlines/glows must read their
   own theme roles rather than assume fixed accent colors.

## Validation

`PaletteFoundationTest` covers API 28, 31 and 36: day/night resource
selection, normal/translucent theme consistency, preservation of dormant
AMOLED preference data, message/input drawable colors, shared font/size
resolution, enabled/disabled dropdown colors, and representative screen
inflation. Run it together with affected chat/composer/header, shared-field,
bookmark, log-export and settings-inset checks, then build Beta. A source/XML
parse check is not a substitute for these runtime checks. Physical-device
appearance is unverified until screenshots or device evidence are obtained.
