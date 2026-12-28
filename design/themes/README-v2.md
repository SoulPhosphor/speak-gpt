# Themes Screen — Design Spec & Implementation Handoff (v2)

Reference mockup: [`theme-picker-mockup-v2.html`](theme-picker-mockup-v2.html) (open directly in any browser to interact with all tabs, toggles, presets, and Light/Dark previews).

## 1. Visual & Interaction Requirements

### Top Category Toggle
- Use the same sliding segmented-pill style as the AI Model Picker (`Widget.App.SegmentedPill`, `bg_segmented_pill.xml`, `segmented_pill_text.xml`, `@dimen/segmented_pill_radius`).
- Three options: **Vivid** | **Calm** | **Custom**.
- **Custom** is intentionally blank for the first pass (the tab exists in the toggle, but its editor is deferred to a later pass).

### Theme Selector Grid (Vivid & Calm)
- 2-column equal-width grid (no horizontal scrolling chips).
- Each item is a slightly rounded rectangle using `@dimen/button_corner_radius` (**4dp**).
- Inside each tile, left-aligned:
  - **3 overlapping circular color dots** showing the theme's signature vibe colors.
  - **Theme name** immediately after the dots.
- Show a subtle check mark (✓) on the tile whose theme is currently applied.
- Built-in presets are read-only (users cannot overwrite them).

### "View Light & Dark Versions" Toggle
- Placed directly underneath the theme grid.
- **Default: ON.**
- **When ON**:
  - The theme header row shows the 3 color dots + theme name left-aligned (no Apply button on this row).
  - Below it, stack two preview cards: **LIGHT MODE** first, **DARK MODE** second.
  - Each card's top bar has the mode label (`LIGHT MODE` / `DARK MODE`) left-aligned and its own **Apply** button (4dp corners) right-aligned.
- **When OFF**:
  - The theme header row shows the 3 color dots + theme name left-aligned and the **Apply** button right-aligned on that same line.
  - Below it, show a single preview card.
  - At the top of that card, centered, show a sliding **Light | Dark** toggle (no extra label text outside the toggle). Tapping it switches which version is shown and which version **Apply** activates.
- Do **not** show developer jargon like "8 tokens" anywhere on the screen.

### Preview Card Contents
- Full-width chat preview (not side-by-side with controls, so it scales cleanly on extra-wide phones).
- Shows: header bar, AI bubble, User bubble, subtle status text (`Typing…`), selected/unselected pills, switch, primary & secondary buttons, and message composer input.
- Underneath the chat preview, show the color breakdown list (swatch, plain-language name, short description, and hex code).

### Applying a Theme
- **Not linked to the phone's system light/dark mode.** The user explicitly picks the theme and Light or Dark version they want.
- Tapping **Apply** immediately applies that exact `(themeId, mode)` pair and switches the button state to a dimmed **Applied** label.

## 2. Preset Palettes (6 Vivid, 5 Calm)

- **Hand-tuned Light & Dark pairs**: Do not auto-invert dark hexes into light mode with a naive formula. Each preset defines both a Light palette and a Dark palette from the same color family, tuned for readability on its respective background.
- **Distinct speech bubbles**: Every preset must give the User bubble and AI bubble clearly different colors in both Light and Dark.
- **Vivid vs. Calm**:
  - **Vivid** themes use a two-hue gradient user bubble (`mine` → `mine2`), hue-tinted backgrounds and surfaces, an AI bubble tinted with the second hue, and a 3-stop gradient border with subtle glow on the AI bubble and message input.
  - **Calm** themes use near-grey hue-tinted neutrals, a low-chroma accent, a soft tinted user bubble, and a clean 1px subtle border with no glow.
- **Contrast requirement (WCAG AA)**:
  - All text/bubble/button pairs >= **4.5:1**.
  - Accent against page/surface/header >= **3.0:1**.
- Exact hex values for all 11 themes (22 verified Light/Dark palettes) are defined in `THEMES` inside [`theme-picker-mockup-v2.html`](theme-picker-mockup-v2.html):
  - **Vivid**: Synthwave, Sorbet, Pool Party, Mango, Electric, Bubblegum.
  - **Calm**: Graphite, Sage, Sand, Harbor, Mauve.
- **How the palettes are built**: generated in OKLCH so lightness steps stay consistent across the set.
  - **Vivid**: two harmonious hues (`h1`, `h2`) drive a gradient user bubble (`mine` → `mine2`), a subtle tinted background/header/surface stack, a `h2`-tinted AI bubble, and a 3-stop gradient border spanning `h1` through `h2`. Mango and Bubblegum use bright user bubbles with dark text for clean readability.
  - **Calm**: every theme shares one lightness ladder with near-grey neutrals carrying a faint tint of the theme hue, one muted accent hue, a soft tinted user bubble, and a neutral AI bubble.

## 3. Future Custom Tab Notes (Do Not Build Yet)

When the **Custom** tab is built in a later pass:
- Users create custom themes from scratch (separate from presets so presets can never be overwritten) and name them themselves.
- Use a circular HSV color wheel + brightness slider + hex input — **never** flat preset color swatches.
- Recommended Android View library: `com.github.skydoves:colorpickerview:2.5.0` (the View counterpart to `colorpicker-compose` used in `SoulPhosphor/lifelogger`; SpeakGPT does not use Compose, and `settings.gradle` already includes Maven Central and JitPack).
- Include a toggle allowing the user to use the **same color for both bubbles** (optional for custom themes, off by default).
- Include an optional **glowing border** toggle.
- Check readability automatically and warn if contrast drops below WCAG AA.

## 4. Codebase Context & Staged Build Plan

Read [`ui-theme-readiness-audit.md`](../../ui-theme-readiness-audit.md) and [`ThemeManager.kt`](../../app/src/main/java/org/teslasoft/assistant/theme/ThemeManager.kt) before coding.

Key facts on `origin/main`:
- The app currently locks to a single static dark base (`ThemeOverlay.Phosphor.Base`) and ignores system night mode. Supporting Light themes requires updating the base theme / overlay pipeline while keeping system night-mode decoupled.
- Per `ui-theme-readiness-audit.md`, ~206 layouts still contain fixed-color or dimension candidates, so converted screens will recolor immediately while unconverted screens will follow as they are migrated.
- `palette-designer.html` at the repo root documents the full 31-slot semantic color map (collapsing to ~16 independent color roles via linked groups).

Suggested implementation stages:
1. **Theme engine**: Data model for `(themeId, mode)` pairs, persistence in `GlobalPreferences`, overlay/attribute wiring in `ThemeManager.applyPalette()`, and unit tests covering fallback behavior and WCAG AA contrast for all 22 built-in palettes.
2. **Themes screen**: Implement the screen matching [`theme-picker-mockup-v2.html`](theme-picker-mockup-v2.html) with Vivid, Calm, and a blank Custom tab.
3. **Screen migration**: Progressively convert remaining layouts from `ui-theme-readiness-audit.md` to semantic palette attributes.
4. **Custom tab**: Add the custom theme editor with `skydoves:colorpickerview:2.5.0` in a follow-up PR.
