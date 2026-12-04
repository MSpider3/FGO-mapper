# FGO Mapper

Keyboard controls for **Fate/Grand Order (EN + JP)** on Android, built for Waydroid and phones with a keyboard.

- **Keys follow the screen.** The app recognises the current game screen (battle, card select, targeting, story, results…) and switches key bindings automatically.
- **Invisible until you need it.** A small bubble floats over the game. Tap it to show key labels on top of the game's buttons; tap again to hide them.
- **Scroll with the keyboard.** `PgUp`/`PgDn` and the arrow keys scroll lists without overshooting.
- **Record while you play.** One key (`F9`) records the screen, with game audio, to `Movies/FGO Mapper/`.
- **No automation.** Every action comes from a key press, so it's a controller, not a bot.

> Status: **S8 (beta complete — EN + JP + Android 15 verified on Waydroid & AVD)**. See [SPEC.md](docs/SPEC.md) and [docs/roadmap.md](docs/roadmap.md).

## Screenshots

![Live battle keycap overlay on FGO EN](docs/screens/overlay_en.png)

| Home | Keymaps | Settings |
|---|---|---|
| ![Home screen](docs/screens/home.png) | ![Keymaps screen](docs/screens/keys.png) | ![Settings screen](docs/screens/settings.png) |

## Features & how it works

- **Per-screen keymaps:** OpenCV screen classification maps the same keys cleanly across battle, cards, target select, story, quests, support, party, and menus.
- **Hidden labels by default:** Tap the floating bubble (or press `F1`) to show/hide keycaps and drag the bubble anywhere on screen.
- **Mouse & wheel ready:** Click, drag, and scroll wheel work alongside the keyboard in FGO (with Android 14+ accessibility mouse fallback and wheel-to-swipe translation).
- **Quick pause from notification or Home:** Turn all hotkeys off/on with one tap when typing or switching focus, or pause via `Scroll Lock`.
- **On-device setup & editor:** Edit keys directly on top of the game, configure overlay size/opacity, hotkeys, recording quality, and timing in Settings.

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

It is built on [Fate-Grand-Automata](https://github.com/Fate-Grand-Automata/FGA) (MIT): its screen capture, OpenCV screen matching, FGO button coordinates and gesture code. See [docs/architecture.md](docs/architecture.md).

## Quick start

```bash
waydroid prop set persist.waydroid.fake_touch "com.aniplex.fategrandorder*"   # optional on Waydroid: desktop mouse click/drag in FGO
adb connect $(waydroid status | awk '/IP/{print $3}'):5555
adb install -r app/build/outputs/apk/release/app-release.apk
```

Then open FGO Mapper, follow the setup checklist, press **Start detection**, and open FGO EN or JP. Full dev & test guide: [docs/waydroid-dev.md](docs/waydroid-dev.md).

## Default keys

| Screen | Keys |
|---|---|
| Battle | `1–9` skills · `Enter` attack · `Z X C` target enemy · `Q W E` master skills |
| Card select | `1–5` cards · `6 7 8` NPs · `Esc` back |
| Pick servant | `1 2 3` |
| Anywhere | `Space` tap/advance · `Esc` back · `PgUp/PgDn ↑ ↓` scroll · `F1` labels · `F9` record · `ScrollLock` pause |

The full table is in [docs/input-and-keymap.md](docs/input-and-keymap.md).

## Docs

[SPEC](docs/SPEC.md) · [Architecture](docs/architecture.md) · [Roadmap](docs/roadmap.md) · [Decisions](docs/decisions.md) · [Input & keymap](docs/input-and-keymap.md) · [Screen detection](docs/screen-detection.md) · [Capture & recording](docs/capture-and-recording.md) · [UI design](docs/ui-design.md) · [Waydroid dev](docs/waydroid-dev.md) · [Research](docs/RESEARCH.md) · [Agent rules](AGENTS.md)

## License

MIT. Includes code from Fate-Grand-Automata © 2017 Jerry Ho (MIT) and OpenCV (Apache-2.0).
