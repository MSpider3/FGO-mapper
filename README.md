# FGO Mapper

Keyboard controls for **Fate/Grand Order (EN + JP)** on Android, built for Waydroid and phones with a keyboard.

- **Keys follow the screen.** The app recognises the current game screen (battle, card select, targeting, story, results…) and switches key bindings automatically.
- **Invisible until you need it.** A small bubble floats over the game. Tap it to show key labels on top of the game's buttons; tap again to hide them.
- **Scroll with the keyboard.** `PgUp`/`PgDn` and the arrow keys scroll lists without overshooting.
- **Record while you play.** One key (`F9`) records the screen, with game audio, to `Movies/FGO Mapper/`.
- **No automation.** Every action comes from a key press, so it's a controller, not a bot.

> Status: **design phase**. See [SPEC.md](docs/SPEC.md) and [docs/roadmap.md](docs/roadmap.md).

## How it works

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

## Quick start (Waydroid, once built)

```bash
waydroid prop set persist.waydroid.fake_touch "com.aniplex.fategrandorder*"   # mouse clicks work in FGO
adb connect $(waydroid status | awk '/IP/{print $3}'):5555
adb install -r fgo-mapper.apk
```

Then open FGO Mapper, follow the setup checklist and press **Start**. Full guide: [docs/waydroid-dev.md](docs/waydroid-dev.md).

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
