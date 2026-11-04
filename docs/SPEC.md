# FGO Mapper — Product Spec v1.1

Status: approved for build. Changes from v1:
- Recording uses a single-projection GL pipeline on all Android versions.
- Overlays use accessibility windows.
- Detailed design moved to `docs/`.

Background: [RESEARCH.md](RESEARCH.md). How it's built: [docs/architecture.md](architecture.md).

## 1. Goal

Play Fate/Grand Order **EN and JP** comfortably with a keyboard alone on Waydroid, and on Android phones with a keyboard. The same key does the right thing on each game screen. Key labels stay hidden until you ask to see them.

## 2. Users and platforms

| | |
|---|---|
| Primary | PC players running FGO in **Waydroid** (Android 13, x86_64, 1920×1040 landscape) |
| Secondary | Phone or tablet players with a Bluetooth or USB keyboard, Android 7.0 (API 24) to 16 |
| Servers | EN `com.aniplex.fategrandorder.en`, JP `com.aniplex.fategrandorder` (auto-detected) |

## 3. Non-goals (v1)

- **Automation of any kind.** No loops, auto-battle or timers ([ADR-007](decisions.md)).
- **Mouse remapping** (wheel or drag). Waydroid's `fake_touch` already makes clicks and drags work.
- **CN, TW and KR servers.**
- Gamepads.
- Long-press via a held key.
- Cloud sync.
- Hiding the overlay from full-screen recordings (see section 4.6).

## 4. Features

### 4.1 Screen-aware keymap (core)

- The app recognises these FGO screens: `battle`, `cards`, `servant_target`, `skill_confirm`, `story`, `result`, `support`, `party`, `quest_menu`, `menu_bar`, `menu_list`, `support_setup`, `game_options` and `other`.
- Each screen has its own bindings, layered over a `global` set.
- Bindings resolve in this order: **current screen, then `global`, then pass the key through.**
- Design: [docs/screen-detection.md](screen-detection.md), [docs/input-and-keymap.md](input-and-keymap.md).

### 4.2 Hidden overlay with bubble

- A small, draggable bubble shows only while FGO is in the foreground.
- **Tap the bubble or press `F1`:** show or hide the key labels (keycaps) drawn over each bound button of the current screen. Labels follow screen changes while shown.
- **Long-press the bubble:** a toolbar with Labels, Edit, Record, Pause, Server and Start/Stop detection.
- Labels are **hidden by default**. Design: [docs/ui-design.md](ui-design.md) section 4.

### 4.3 Keymap editing

- **In-game edit mode:**
  - Tap empty space to add a binding, then press a key to assign it.
  - Drag a binding to move it.
  - Long-press a binding to delete it.
- **In the app:**
  - A list per server and screen.
  - A binding sheet for every action type.
  - JSON import and export, and reset to defaults.

### 4.4 Keyboard scrolling

- `PgUp`/`PgDn` make a long swipe and `↑`/`↓` make a short one. Holding the key repeats it.
- Swipes stop where they end, with no fling.
- Screens can override the swipe path; `support` uses FGA's list swipe.

### 4.5 Pass-through

Keys go to the game or system untouched when any of these is true:
- FGO is not in the foreground.
- The on-screen keyboard is visible, for example during name entry.
- The mapper is paused.
- The key is bound nowhere in the active keymap.

### 4.6 Screen recording

- Start or stop recording with `F9`, the bubble toolbar, or the app's Home screen.
- **Output:** H.264 + AAC MP4 saved to `Movies/FGO Mapper/FGO_<server>_<yyyyMMdd_HHmmss>.mp4`.
- **Quality:** 720p, 1080p (default) or native resolution; 30 or 60 fps.
- **Game audio:** included when allowed and the user grants the microphone permission, which Android requires for playback capture. Otherwise it records video only and says so.
- **Works on every supported Android version** through **one** capture session shared with screen detection, using the GL pipeline ([docs/capture-and-recording.md](capture-and-recording.md)).
  - Android 14+ asks for capture consent at the start of each detection session; this is an OS rule.
  - On 14+ the user may choose to share only FGO, which keeps the bubble and labels out of the video.
  - In full-screen capture, visible overlays are recorded.

### 4.7 Detection-off mode

If the user declines screen capture, the mapper still works with the `global` keymap only. The bubble shows a "detection off" state, and tapping it asks for consent again.

## 5. Default keymap

The default keymap is the same for EN and JP. Full table and ref names: [docs/input-and-keymap.md](input-and-keymap.md) section 6.

| Screen | Keys |
|---|---|
| global | `Space` tap centre · `Esc` back · `Backspace` top-left Close · `M` menu · `PgUp/PgDn ↑↓` scroll · `← →` pan sideways (maps) · `F1` labels · `F3` keyboard cursor · `F9` record · `ScrollLock` pause |
| battle | `1 2 3` / `4 5 6` / `7 8 9` skills of servants A/B/C · `Enter` Attack · `Z X C` enemy target · `Q W E` master skills |
| cards | `1–5` face cards · `6 7 8` NP A/B/C · `Esc` back |
| servant_target | `1 2 3` servant A/B/C · `Esc` cancel |
| skill_confirm | `Enter` OK · `Esc` cancel |
| story | `Space` advance · `S` skip |
| result | `Space` / `Enter` continue (Next on the drops page) |
| support | `1 2` first / second row · `PgUp/PgDn ↑↓` scroll the list |
| party | `Enter` OK / Start Quest · `← →` previous / next party |
| quest_menu | `1` / `Enter` first quest, `2` second quest of a map node's quest list |
| menu_bar | `1–7` Terminal, Formation, Enhancement, Summon, Shop, Friends, My Room (`M` opens and closes the bar anywhere) |
| menu_list | `1–4` rows of Formation and Enhancement; `PgUp/PgDn ↑↓` scroll the rows |
| support_setup | `← →` previous / next support set |
| game_options | `PgUp/PgDn ↑↓` scroll beside the sliders; `Space` and `← →` are moved off the sliders and do nothing |

## 6. Acceptance (v1 release)

1. On Waydroid, both servers, a full 3-wave Free Quest can be played with the keyboard only, using the default keymap. Screens without their own keys are reached with the keyboard cursor (`F3`, [ADR-012](decisions.md)).
2. The labels toggle shows chips within ±20 script px of their buttons on every v1 screen, on EN and JP.
3. Key-press-to-tap latency is ≤ 150 ms (p95) on Waydroid, measured from the `onKeyEvent` timestamp to the gesture's completion callback.
4. Typing a name in the tutorial name-entry screen works with the mapper running.
5. A 5-minute recording with game audio plays back in a stock video player, and detection keeps working during recording.
6. On an Android 14+ device or emulator, recording and detection run together on one projection with no `SecurityException`.
7. Keymaps survive an app restart, and JSON export followed by import gives the same keymap.

## 7. Open questions (defaults in brackets)

1. License of the fork? [MIT, same as FGA]
2. Allow `taps` sequences (master skills need 2 taps)? [yes, at most 4 taps, fixed spacing]
3. Phones tested in v1? [no; must build and run, Waydroid is the test target]
