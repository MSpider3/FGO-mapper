# FGO Mapper

Screen-aware keyboard controller for **Fate/Grand Order (EN + JP)** on Android, built for **Waydroid** and Android phones/tablets with a physical keyboard (Android 7–16).

> Version: **v0.1.0** — Verified on Waydroid (Android 13 EN + JP), Android 15 emulator, and Android 14 (HyperOS) physical device. See [SPEC.md](docs/SPEC.md) and [docs/roadmap.md](docs/roadmap.md).

## What this app does

FGO Mapper lets you play **Fate/Grand Order** cleanly with a hardware keyboard (plus optional mouse fallback) without any bots or automation:

- **Keys adapt to every game screen:** Uses OpenCV template matching to recognize battle, card selection, target selection, skill confirmation, story, results, support lists, party confirm, quest menus, menu bars, support setup, and game options — automatically switching what keys like `1–9` and `Enter` tap.
- **On-demand keycap overlay:** A draggable Material 3 Expressive floating bubble sits unobtrusively over FGO. Press `F1` (or tap the bubble) to show keycap chips directly over the game's buttons, and press again to hide them.
- **Keyboard cursor (`F3`) for any screen:** Toggle an on-screen pointer ring with `F3`, move it with arrows (`Shift+Arrow` for fast jumps), and tap with `Enter` so summon, shop, enhancement, and event menus work keyboard-only too.
- **Smooth list & map scrolling:** `PgUp`/`PgDn` and `↑`/`↓` perform calibrated non-flinging swipes (`support` uses the support list column; menus/grids use safe non-spending columns), and `←`/`→` pan maps.
- **Built-in screen & game audio recorder (`F9`):** Captures H.264 + AAC MP4 recordings from the same single-projection GL pipeline (`Movies/FGO Mapper/`), viewable and manageable right inside the app's **Videos** tab.
- **Smart pass-through & quick pause:** Automatically passes keys through when FGO is not in focus or while typing in any on-screen keyboard / text box. Pause hotkeys anytime with `Scroll Lock`, or silence the overlay and keys from the **Home** screen or persistent notification (**Turn off / Turn on**).
- **Strictly manual (no automation):** Every key press triggers at most one bounded tap, swipe, back action, or short fixed tap sequence (e.g., master skill open + cast). No loops, auto-battle, or timers ([ADR-007](docs/decisions.md)).

## Screenshots

![Live battle keycap overlay on FGO EN](docs/screens/overlay_en.png)

| Home | Keymaps | Settings |
|---|---|---|
| ![Home screen](docs/screens/home.png) | ![Keymaps screen](docs/screens/keys.png) | ![Settings screen](docs/screens/settings.png) |

## Highlights & recent changes (`v0.1.0`)

- **Full Material 3 Expressive app UI:** Guided setup checklist, **Home** dashboard with status/detection/launch shortcuts and **Turn off** toggle, per-server **Keys** editor with versioned default merging + JSON export/import/reset, **Videos** recording gallery, searchable **Guide**, **Settings** (bubble size/opacity, label size, live hotkey capture, detection threshold/debug boxes, recording quality/FPS/bitrate/audio, server override), and MIT/OpenCV licenses.
- **Non-blocking key filtering (`ForegroundRecheckGate`):** Off-FGO foreground refreshes and mouse-fallback syncs run asynchronously off `AccessibilityService.onKeyEvent`, keeping input dispatch lock-free and avoiding HyperOS / Android accessibility key-timeout lockouts.
- **Android 14+ mouse & scroll-wheel fallback:** Dynamically claims `InputDevice.SOURCE_MOUSE` only while FGO is active and unpaused (when not already covered by Waydroid's `fake_touch`), translating clicks, drags, and vertical scroll-wheel ticks into touch gestures while leaving native mouse behavior intact outside FGO.
- **In-game keymap editor:** Long-press the floating bubble → **Edit** to add, drag, reassign, or delete keycaps live over FGO.

```mermaid
flowchart LR
  K[Keyboard] -->|onKeyEvent| R[Key router]
  S[Screen capture] -->|frames| C[Screen classifier]
  C -->|screen id| R
  R -->|lookup| M[(Keymap EN/JP)]
  R -->|tap / swipe| G[dispatchGesture]
  G --> FGO[FGO]
  S -->|same frames| V[Recorder]
  C --> O[Label overlay]
```

Built on [Fate-Grand-Automata](https://github.com/Fate-Grand-Automata/FGA) (MIT): reusing its screen capture foundation, OpenCV image matcher, FGO button coordinates, and accessibility gesture dispatcher ([docs/architecture.md](docs/architecture.md)).

## Quick start

1. Download `app-release.apk` from the **v0.1.0** GitHub Release and install it:
   - **Android phone / tablet (Android 7–16):** Install the APK, open **FGO Mapper**, complete the setup checklist (Accessibility Service + Notifications; if sideloaded on Android 13+, allow Restricted Settings in *App info → ⋮ → Allow restricted settings* first), tap **Start detection**, and open FGO EN or JP.
   - **Waydroid:**
     ```bash
     waydroid prop set persist.waydroid.fake_touch "com.aniplex.fategrandorder*"   # optional: desktop mouse click/drag in FGO
     adb connect $(waydroid status | awk '/IP/{print $3}'):5555
     adb install -r app-release.apk
     ```
2. Press `F1` (or tap the bubble) in game to inspect key labels, and `F3` to toggle the keyboard cursor on unbound menus. Full dev & test guide: [docs/waydroid-dev.md](docs/waydroid-dev.md).

## Default keys

| Screen | Keys |
|---|---|
| Battle | `1–9` servant skills · `Enter` Attack · `Z X C` enemy target · `Q W E` master skills |
| Card select | `1–5` face cards · `6 7 8` NPs · `Esc` back |
| Pick servant / Skill confirm | `1 2 3` target servant · `Enter` OK · `Esc` cancel |
| Story / Result / Support / Party / Quest | `S` skip story · `1 2` support/quest rows · `Enter` Start Quest / Next · `← →` switch party |
| Menus (`M`) | `M` toggle MENU · `1–7` bar icons · `1–4` Formation/Enhancement rows · `← →` support sets |
| Anywhere (`global`) | `Space` tap centre · `Esc` back · `Backspace` Close/Back · `PgUp/PgDn ↑ ↓` scroll · `← →` pan · `F1` labels · `F2` detection · `F3` cursor · `F9` record · `ScrollLock` pause |

The full table and keymap JSON format are in [docs/input-and-keymap.md](docs/input-and-keymap.md).

## Docs

[SPEC](docs/SPEC.md) · [Architecture](docs/architecture.md) · [Roadmap](docs/roadmap.md) · [Decisions](docs/decisions.md) · [Input & keymap](docs/input-and-keymap.md) · [Screen detection](docs/screen-detection.md) · [Capture & recording](docs/capture-and-recording.md) · [UI design](docs/ui-design.md) · [Waydroid dev](docs/waydroid-dev.md) · [Research](docs/RESEARCH.md) · [Agent rules](AGENTS.md)

## License

MIT. Includes code from Fate-Grand-Automata © 2017 Jerry Ho (MIT) and OpenCV (Apache-2.0).
