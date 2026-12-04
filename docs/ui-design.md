# UI Design — Material 3 Expressive

The app UI and the in-game overlay both use **Material 3 Expressive** (M3E) in Jetpack Compose. M3E is a library (`androidx.compose.material3`), not an OS feature, so it looks the same on Android 7–16. Dynamic color applies on Android 12+.

## 1. Library setup (do at S0, then don't drift)

- **Version:** use a `material3` version that ships the Expressive APIs (the 1.5 line or newer). As of late 2026, most Expressive components are stable. `LoadingIndicator`, `ContainedLoadingIndicator`, `MaterialShapes` and the shape-morph helpers may still need `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`.
  - **At S0:** check the [material3 release notes](https://developer.android.com/jetpack/androidx/releases/compose-material3), pin the version in `gradle/libs.versions.toml`, and record it here.
  - **S0 finding (2026-10-30):** FGA's Compose BOM `2026.08.00` resolves material3 **1.4.0** (stable). Its jar has only `MotionScheme` and `ExperimentalMaterial3ExpressiveApi`; ButtonGroup, SplitButton, floating toolbars, LoadingIndicator, `MaterialShapes` and `MaterialExpressiveTheme` are **not** in it. They're in the 1.5 line, which is still beta (`1.5.0-beta02`; BOM `2026.09.00` exists).
  - **Pinned version (S3, 2026-11-02):** `material3` **1.5.0-beta02** (no stable 1.5 yet), overriding the BOM in `gradle/libs.versions.toml` ([ADR-010](decisions.md)). There the theme, `MotionScheme`, floating toolbars and `ToggleButton` are stable; `MaterialShapes` and `Morph.toPath` still need the opt-in. Move to stable 1.5.x when it ships.
- **Adaptive navigation:** material3's own `ShortNavigationBar` and `WideNavigationRail` (in 1.5), switched by window width. No `material3-adaptive-navigation-suite` dependency (S8: it would need an ADR, and two components cover it).
- **Shapes:** `androidx.graphics:graphics-shapes`, which provides `MaterialShapes` and morphing. It comes with material3.
- **Opt-in:** put `@OptIn(ExperimentalMaterial3ExpressiveApi::class)` at the call site, not module-wide, so it's obvious what to clean up later.

## 2. Theme

```kotlin
@Composable
fun FgoMapperTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val colors = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> DarkFallback   // generated from seed, see below
        else -> LightFallback
    }
    MaterialExpressiveTheme(
        colorScheme = colors,
        motionScheme = MotionScheme.expressive(),
        typography = Typography(),          // default M3 type scale
        shapes = Shapes(),                  // M3E default corner scale
        content = content,
    )
}
```

| Token | Value |
|---|---|
| Fallback seed color | `#2E3F8F` (Chaldea navy), generated with [Material Theme Builder](https://material-foundation.github.io/material-theme-builder/) → `ui/theme/Color.kt` |
| Accent role | `tertiary` = warm gold from the builder. Used **only** for the "recording" and "detection on" accents. |
| Motion | `MotionScheme.expressive()` (springy). If the system animation scale is 0, use `MotionScheme.standard()`. |
| Shapes | M3E corner scale; hero elements use `MaterialShapes` (section 3.2) |
| Dark theme | follows the system; there is no in-app switch in v1 |

## 3. App screens

The app shell is `io.github.fgomapper.ui.MapperApp` (S8). It has five destinations: **Home**, **Keys**, **Videos**, **Guide** and **Settings**.
- Window 600 dp or wider (Waydroid is 1920×1040 landscape, phones in landscape): `WideNavigationRail`, collapsed.
- Narrower (phone portrait): `ShortNavigationBar`.
- Content sits in a centred column of at most 720 dp (`Modifier.readableWidth()`); the Videos grid uses the full width.
- Sub-pages (a keymap screen, Licenses, timing, setup opened from Settings) push onto the tab's back stack and keep the bar or rail.
- Mapper strings are English-only, in `values/mapper.xml` and `values/mapper_app.xml`, outside FGA's POEditor flow. FGA's own strings stay in `values/localized.xml`.

Setup runs before navigation exists, as a full-screen flow.

### 3.1 Setup checklist (first run, or whenever something required is missing)

```
┌──────────────────────────────────────────────┐
│  Set up FGO Mapper            ◜wavy progress◝ │  LinearWavyProgressIndicator (steps done / total)
│ ┌──────────────────────────────────────────┐ │
│ │ ① Accessibility service        [Enable]  │ │  ElevatedCard per step; done → check icon,
│ │   Reads your keys, taps for you.         │ │  container animates to secondaryContainer
│ │   ▸ "Restricted setting?" help           │ │  expandable help: App info → ⋮ → Allow restricted settings
│ └──────────────────────────────────────────┘ │
│ ┌──────────────────────────────────────────┐ │
│ │ ② Notifications                 [Allow]  │ │  API 33+ only
│ └──────────────────────────────────────────┘ │
│ ┌──────────────────────────────────────────┐ │
│ │ ③ Waydroid mouse fix            [Copy]   │ │  only if ro.board.platform == waydroid;
│ │   waydroid prop set persist.waydroid…    │ │  monospace command + copy button
│ └──────────────────────────────────────────┘ │
│ ┌──────────────────────────────────────────┐ │
│ │ ④ Game audio in recordings  (optional)   │ │  OutlinedButton [Allow microphone]
│ └──────────────────────────────────────────┘ │
│                         [ Done ]  FilledButton, enabled when ① and ② are done
└──────────────────────────────────────────────┘
```

Each step re-checks its state in `onResume`, so the user comes back from system Settings and sees the tick.

- **Built (S8):** the launch screen whenever accessibility or notifications is off; also opened from Settings → Setup checklist and from Home's "Setup isn't finished" card.
  - An extra optional step, **Keep running in the background**, opens the battery-optimisation dialog (`ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS`; lint warns it's a Play policy issue, which matters only if the app ever goes to Play). Xiaomi killed the service without it.
  - Waydroid is detected by `Build.BRAND == "waydroid"`; the Waydroid mouse fix step checks `persist.waydroid.fake_touch` against the EN and JP FGO packages (`WaydroidMouse`).
  - Notifications on Android 7 open App info (no per-app notification page before API 26).
  - Done is enabled once both required steps are done; the optional ones don't block it.

### 3.2 Home

```
┌ rail ┬───────────────────────────────────────────────────────────┐
│ ⌂    │  ╭───────────────╮   FGO Mapper                          │
│ ⌨    │  │  ✦ (shape)    │   ● Keys: on      ● Detection: off    │  hero card: surfaceContainerHigh;
│ ▶    │  │   morphs      │   ● Server: auto (EN detected)        │  MaterialShapes Circle when idle →
│ ⚙    │  ╰───────────────╯   ● Recording: —                      │  Cookie9Sided when detection is on
│      │                                                           │
│      │  [  ▶  Start detection  ]   ExtendedFloatingActionButton  │  becomes "Stop"
│      │                                                           │
│      │  Launch game   ⟮ FGO EN ⟯⟮ FGO JP ⟯   ButtonGroup          │  only installed packages shown
│      │                                                           │
│      │  Quick toggles  ⟮Labels⟯ ⟮Pause⟯ ⟮Record⟯   ToggleButtons  │
│      │                                                           │
│      │  ┌ Last recording ─────────────────────── thumbnail ┐     │  only if one exists
│      │  └──────────────────────────────────────────────────┘     │
└──────┴───────────────────────────────────────────────────────────┘
```

- **Status dots:** `primary` for on, `outline` for off, `error` for a broken requirement. Tapping a broken one jumps to its setup step.
- **Starting:** a `ContainedLoadingIndicator` sits in the FAB while waiting for consent and the first frame.

### 3.3 Keymaps

```
 Keymaps                                   ⟮ Export ▾ ⟯   SplitButton: Export | menu: Import, Reset to default
 ⟮  EN  ⟯⟮  JP  ⟯                              ButtonGroup (single select)
 ┌──────────────────────────────────────────┐
 │ Global                       8 keys    ›  │  ListItem per screen
 │ Battle                      15 keys    ›  │
 │ Card select                  9 keys    ›  │
 └──────────────────────────────────────────┘
```

- **Screen detail:** a list of bindings.
  - Leading: a keycap chip (same style as the overlay keycap, section 4.2).
  - Headline: the action ("Skill A1", "Tap (1180, 640)", "Swipe ↓").
  - Trailing: an overflow menu (Edit, Delete).
  - Floating action button: **Add binding**.
  - A secondary button, **Edit in game**, launches FGO and opens overlay edit mode.
- **Binding sheet** (`ModalBottomSheet`):
  1. **Key field:** "Press a key…". It captures the next key through `onPreviewKeyEvent`.
  2. **Action type:** a `ButtonGroup` with Tap, Swipe, Sequence, Named, Back and Mapper.
  3. **Fields per type:** x/y with an anchor ButtonGroup (Left/Center/Right), a ref dropdown (`ExposedDropdownMenuBox`), or a list of steps.
  4. Save (FilledButton) or Cancel (TextButton). Validation errors appear inline as supporting text.
- **Built (S5):**
  - The Keys tab since S8 (before that, a row on FGA's Home). The EN/JP and action-type groups are connected `ToggleButton` rows (`ButtonGroupDefaults.connected*ButtonShapes`); the header split button is `SplitButtonLayout` with tonal halves.
  - The list counts each screen's own bindings. Delete in the overflow menu has no undo; Reset asks first.
  - Sequence steps are text fields, one per step (at most 4): a ref name or `x,y` (left-anchored, no per-step anchor). The binding's `label` isn't editable; editing keeps it.
  - Save runs the binding through the keymap codec; its message, with the JSON path trimmed, is the inline error. Results and errors of export, import and reset show in a snackbar.
  - The key field can't capture the pause chord (`SCROLL_LOCK`): the gate consumes it in every app.

### 3.4 Recordings

- `LazyVerticalGrid` of `ElevatedCard`s. Each card has a thumbnail, a duration badge, a server chip (EN/JP) and the date.
- **Tap:** opens in the system player (`ACTION_VIEW`).
- **Long-press:** selection mode, with a **HorizontalFloatingToolbar** (Share, Delete, Select all, Close).
- **Empty state:** a `MaterialShapes.Clover4Leaf` in `tertiaryContainer`, plus the line "Press F9 in game to record".
- **Built (S6):** the Videos tab since S8 (before that, a row on FGA's Home). The server chip is a plain label (`secondaryContainer` Surface), not an interactive chip. Delete asks first. An `ExtendedFloatingActionButton` Record / Stop recording stands in for Home's Record quick toggle; it asks for the microphone (29+) or storage (24–28) first, then records whatever the answer.

- **Built (S8):** the hero card shows the app name and three status rows (Keys, Screen detection, Recording) with the dot colours above, and a hint line. A broken Keys row opens setup.
  - The hero shape is `MaterialShapes.Circle` when idle and `Cookie9Sided` when detection runs (no morph animation, `AnimatedContent` cross-fade).
  - `ExtendedFloatingActionButton` Start / Stop detection (`CaptureService.toggle`), paired with a tonal **Turn off / Turn on** button that syncs with `MapperNotification`; no loading indicator yet.
  - **Open the game:** one tonal button per installed FGO (EN, JP), launched by package.
  - **Getting started:** four numbered steps and a "Read the guide" button, for first-time users.
  - Skipped: the Server row (the bubble toolbar shows it), quick toggles (the bubble toolbar and F1/F9/Scroll Lock do the same), the last-recording card (Videos tab).

### 3.5 Settings

| Group | Items (component) |
|---|---|
| Overlay | Bubble size (Slider 40–72 dp) · Bubble opacity (Slider) · Label size (ButtonGroup S/M/L) · Show screen name while labels are on (Switch) |
| Hotkeys | Labels / Record / Pause / Detection, each a ListItem with a keycap; tap → capture-key dialog. Same entries as the global keymap. |
| Detection | Match threshold (Slider 0.70–0.95, default 0.80) · Debug highlights (Switch; FGA highlight layer) |
| Recording | Resolution (ButtonGroup 720p/1080p/Native) · FPS (ButtonGroup 30/60) · Bitrate (Slider 4–20 Mbps) · Game audio (Switch → asks for mic) |
| Server | Auto / EN / JP (ButtonGroup) |
| About | Version · Licenses (FGA MIT, OpenCV Apache-2.0, Grafika Apache-2.0) · Source link |

Settings use plain `ListItem`s in `LazyColumn` sections with `titleSmall` headers, stored with FGA's `:prefs`.

- **Built (S8):** Setup checklist; Tap and swipe timing (FGA's fine-tune screen, which `GestureExecutor` reads); Overlay (bubble size 40–72 dp, idle opacity 25–100%, label size S/M/L, screen pill switch); Hotkeys (`F1`, `F9`, `SCROLL_LOCK`, `F2` via key-capture dialog); Detection (match threshold 0.70–0.95, debug template highlights); Recording (720p/1080p/Native, 30/60 fps, 4–20 Mbps bitrate, game audio switch with `RECORD_AUDIO` prompt); Server (Auto / EN / JP); About: version, source link, FGA link, Licenses, fan-project disclaimer. API < 31 dynamic-color fallback schemes (`#2E3F8F` Chaldea Navy + warm gold `tertiary`) live in `ui/theme/Color.kt` + `Theme.kt`.
  - **Licenses** shows the repo's `LICENSE` (MIT, FGA and us) from `res/raw/license.txt`, a copy kept in sync by hand (rule 7), and names OpenCV, Grafika and AndroidX under Apache-2.0 with a link to the licence text.

### 3.6 Guide (S8)

Beginner help, one tab. Expandable `ElevatedCard` topics, the first one open:
1. What FGO Mapper does
2. First steps
3. The bubble (tap, hold, drag; what each look means)
4. Keys in battle (incl. card screen, skill target, skill confirm)
5. Keys on other screens
6. Keys that work everywhere
7. Change your keys (in game and in the app)
8. Recording videos
9. If keys don't work (troubleshooting)
10. Safe by design (one press = one action, no keys on spend dialogs, Enter on party spends AP)

Key tables draw the overlay's keycap (`KeycapBox`) next to a description. They copy the defaults in `assets/keymaps/default.json` by hand (a `shortcut:` in `GuideScreen.kt`); update both together.

## 4. In-game overlay

All overlay windows are `TYPE_ACCESSIBILITY_OVERLAY`, added through `TapperService`'s `WindowManager` and hosted in Compose with FGA's `FakedComposeView`. Use `LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES` so coordinates match the game.

| Window | Touchable | Size |
|---|---|---|
| Bubble | yes | wrap content |
| Bubble toolbar | yes | wrap content, next to the bubble |
| Label layer | **no** (`FLAG_NOT_TOUCHABLE`) | full screen |
| Edit layer | yes (only in edit mode; replaces the label layer) | full screen |

### 4.1 Bubble

- **Size and target:** 48 dp by default, adjustable 40–72 dp. The touch target is always at least 48 dp.
- **Position:** draggable, snaps to the nearest screen edge on release (expressive spring), and the position is saved.
- **Opacity:** 55% when idle, 100% while being touched.

| State | Shape (`MaterialShapes`) | Color | Icon |
|---|---|---|---|
| Detection off | `Circle`, outlined | `surfaceContainerHigh` + `outline` | keyboard, struck through |
| Ready, labels hidden | `Circle` | `primaryContainer` | keyboard |
| Labels shown | `Cookie9Sided` (morph) | `primary` | keyboard filled |
| Paused | `Circle` | `surfaceVariant`, 40% | pause |
| Recording | current shape + 10 dp `error` dot badge on its top-right corner, pulsing (alpha 1 → 0.35, 700 ms), drawn over the shape at full opacity | — | — |

- Shape changes animate as a morph, using the motion scheme's spatial spring.
- **Tap:** toggle labels. With detection off, a tap starts detection instead (consent flow).
- **Long-press:** open the toolbar.

### 4.2 Label layer (keycaps)

```
   ╭────╮
   │ 1  │   min 28×28 dp, padding 6×4 dp, corner 8 dp
   ╰────╯   surfaceContainerHighest @ 85% alpha, 1 dp outline, labelLarge bold onSurface
```

- **Placement:** each keycap is centred on its binding's screen point (`Transformer.toScreen`).
  - Swipes draw a dashed arrow from start to end, with the keycap at the start.
  - `taps` sequences show the keycap at the first point and numbered dots (①②) at the later points.
- **Overlaps:** if two keycaps overlap by more than 50%, nudge the later one down by its height.
- **Screen name pill** (setting, on by default): a small pill at top centre with the detected screen ("Battle", "Card select", "Other"). It's the fastest way to see a detection error.
- **Show and hide:** fade + scale 0.9 → 1, using the motion scheme's fast effects spec.
- **Refresh:** keycaps update when the classifier result changes (330 ms loop while visible). They crossfade, they don't jump.

### 4.2.1 Keyboard cursor

- A ring drawn on the label layer (so it never takes touches) while `F3` has the cursor on: 18 dp radius, a 6 dp `surface` stroke under a 3 dp `primary` stroke, and a `primary` centre dot, so it shows on dark and bright art.
- Shown even when the keycaps are hidden; hidden while paused, in edit mode or outside FGO.

### 4.3 Bubble toolbar

A **HorizontalFloatingToolbar** (vibrant colors) next to the bubble, on the side away from the nearest edge:

`[ Labels ] [ Edit ] [ Record ● ] [ Pause ] [ EN|JP|Auto ] [ Detection ⏻ ] [ ✕ ]`

- Each item is an `IconButton` with a tooltip; Record is a `ToggleButton`, checked while recording. With detection off it asks consent first, then records.
- The server item cycles Auto → EN → JP.
- The toolbar auto-closes after 4 s idle, or on a tap outside (`FLAG_WATCH_OUTSIDE_TOUCH`).

### 4.4 Edit mode

- Keycaps switch to `primaryContainer` with a drag handle; the bubble hides.
- **Bottom-centre HorizontalFloatingToolbar:** `[ + Add ] [ Undo ] [ Done ✓ ] [ Cancel ✕ ]`.
- **Add:** the next tap on empty space drops a keycap showing "Press a key…" (pulsing outline). The next key press assigns it.
- **Drag:** moves the keycap.
- **Long-press:** delete, with an Undo pill at the top.
- Edits apply to the **currently detected screen**, which is shown in the screen-name pill (always visible in edit mode).
- **Built (S5):** the edit layer is one full-screen touchable window holding the keycaps, the pill, the Undo pill and the toolbar (Add is an `IconToggleButton`; Undo, Done and Cancel are `IconButton`s).
  - Only the screen's own keycaps are `primaryContainer`; the drag handle (`DragIndicator`) shows on those that can move (a tap, a one-tap ref, a swipe). Keycaps inherited from `global` stay in the label style at 60% alpha and don't react.
  - While Add is armed, a "Tap where the key should press" hint sits under the pill. The pending keycap's outline pulses (`rememberInfiniteTransition`, 600 ms).
  - Not drawn in edit mode: swipe arrows and sequence dots.
  - Opening: toolbar Edit, a key bound to `{ "mapper": "edit" }` (none by default), or the app's **Edit in game**, which launches FGO and opens edit mode 700 ms after it comes to the front.

### 4.5 Feedback

- **Key press with no binding on this screen:** nothing visible (no flashing during play).
- **Key press that acts:** if labels are visible, the keycap pulses (scale 1 → 1.15 → 1).
- **Errors** (consent lost, service off): a 3 s pill at top centre, using `errorContainer`.

## 5. Accessibility of our own UI

- Every icon button has a `contentDescription`. Keycaps announce "Key 1, skill A1".
- Touch targets are at least 48 dp. Use M3 color roles only; don't hand-pick colors.
- Respect the system font scale in the app. Overlay keycaps are capped at 1.3× so they don't cover the game.
- Reduced motion: use `MotionScheme.standard()` when the system animation scale is 0.

## 6. Out of scope (v1)

Custom theming, an in-app dark-mode switch, tablet-specific layouts beyond the bar/rail switch, onboarding animations, widgets and tiles.
