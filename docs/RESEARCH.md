# FGO Mapper — Research

Date: 2026-10-30. Scope: research only, no code yet. The spec is in [SPEC.md](SPEC.md). Agent entry point: [AGENTS.md](../AGENTS.md).

## 1. TL;DR

- **FGO EN and JP both run on your Waydroid.** I tested the launch only, not gameplay. There was no root or emulator block and no crash. Both stop at their first-run data download (EN 1.01 GB, JP 1.39 GB).
- **Why your mouse did nothing:**
  - Unity games only accept *touchscreen* events.
  - Waydroid sends the host mouse as a *mouse*.
  - Fix, now applied: `waydroid prop set persist.waydroid.fake_touch "com.aniplex.fategrandorder*"`. Restart the game after setting it.
- **Injected touches work.** A system tap (`adb shell input tap`) pressed "Begin Data Update" and the download started. Accessibility gestures go through the same input pipeline, so the mapper approach is viable.
- **Nothing on the market does what you described.** Screen-aware keymaps for FGO exist in no tool, free or paid. Every other part of the idea already exists somewhere.
- **Recommendation:** fork **FGA** (MIT). Keep its screen capture, screen detection, coordinates, gestures and overlay. Add key handling and a keymap layer. Drop all the farming code.
- **Rejected alternative:** extending XtMapper. The reasons are in section 5.

## 2. Test environment (measured)

| Item | Value |
|---|---|
| Waydroid | 1.6.3, LineageOS 20 (**Android 13**, SDK 33), x86_64, GAPPS |
| ARM translation | libndk_translation 0.2.3 (FGO is arm64-v8a only, and it runs) |
| Display | 1920×1040 at 180 dpi (aspect about 1.85:1) |
| FGO EN | `com.aniplex.fategrandorder.en` v2.94.2 (code 247), targetSdk 36 |
| FGO JP | `com.aniplex.fategrandorder` v2.140.0 (code 503), targetSdk 36 |
| Main activity | `jp.delightworks.Fgo.player.AndroidPlugin` |

Screenshots: [en_launch](screens/en_launch.png), [en_tap](screens/en_tap.png) (download running after the injected tap), [jp_launch](screens/jp_launch.png).

### Waydroid notes you'll trip over

1. **`fake_touch`** must list the FGO packages.
   - Wildcards are allowed. The value is limited to 91 characters.
   - Don't use a global `*`, because it breaks the cursor in other apps.
   - It conflicts with XtMapper's mouse handling ([cage-xtmapper README](https://github.com/Xtr126/cage-xtmapper)).
2. **The container freezes when no Waydroid window is open** (`suspend_action = freeze`).
   - adb commands hang while it is frozen.
   - Launch with `waydroid app launch <pkg>`, or keep `waydroid show-full-ui` open, while testing.
3. **`auto_adb = False`.** Connect with `adb connect 192.168.240.112:5555` after `waydroid session start`.
4. **Keep the image unrooted.** FGO checks for root ([XDA](https://www.xda-developers.com/fate-grand-order-fortnite-mobile-magisk/)). It currently passes.
5. **Sideloaded accessibility services:**
   - Android 13 blocks them in the Settings UI ("restricted setting").
   - On Waydroid, enable the service over adb (`settings put secure enabled_accessibility_services …`).
   - On a phone: App info → ⋮ → "Allow restricted settings".

## 3. How FGA works (the parts we reuse)

The source is cloned to the scratchpad. Paths below are relative to the FGA repo root.

| Concern | FGA implementation | Reuse? |
|---|---|---|
| License | **MIT** (`LICENSE`). Keep the notice in the app's About screen. OpenCV is Apache-2.0. | yes |
| Modules | `:libautomata` (pure-Kotlin engine) · `:scripts` (FGO-specific) · `:prefs` · `:app` | keep the structure |
| Screen capture | MediaProjection → `ImageReader` (RGBA, downscaled to about 720p) → OpenCV Mat. Frames are pulled on demand (`imaging/MediaProjectionScreenshotService.kt`). | as is |
| Taps and swipes | AccessibilityService `dispatchGesture` (`accessibility/TapperService.kt`, `AccessibilityGestures.kt`). Swipe = 200 ms hold, slow chained `continueStroke`, 400 ms hold before release, so it scrolls without a fling. | as is |
| Key events | **Not requested.** `res/xml/tapper_service.xml` has no `canRequestFilterKeyEvents`. | **add** |
| Coordinates | Script space 2560×1440 → screen via `Scale`/`Transformer`. Handles wide screens, letterboxing and notches (`FgoGameAreaManager`, `CutoutManager`). | as is |
| Screen detection | OpenCV `matchTemplate` (TM_CCOEFF_NORMED, 0.80, grayscale) on small regions. 720p PNG templates in `assets/En` (91 files) and `assets/Jp` (30 overrides, falls back to En). | as is |
| Server detection | Package name → server (`GameServerEnum.kt`), auto-detected from accessibility window events | as is |
| Overlay | Draggable play bubble (`TYPE_APPLICATION_OVERLAY`, Compose). Debug highlight layer (`TYPE_ACCESSIBILITY_OVERLAY`, not touchable, drawn in screen coordinates) (`ui/highlight/*`). | bubble plus highlight layer become the key-label overlay |
| Recording | `imaging/MediaProjectionRecording.kt`: MediaRecorder on a **second** VirtualDisplay. Works on Android ≤13 only; 14+ allows one display per projection. | **replaced**: one display shared via GL ([ADR-004](decisions.md)) |
| Battle coordinates | `locations/BattleScreenLocations.kt` (9 servant skills, 3 enemy targets, servant targets, Attack), `AttackScreenLocations.kt` (5 face cards, 3 NP cards, back), `MasterLocations.kt` (3 master skills, open menu). **EN and JP are identical.** | default keymap source |
| Drop | `entrypoints/*`, `modules/*` (auto-battle logic), support selection, OCR (Tesseract and its 4 MB of data), the CN/TW/KR assets and the farming UI | — |

Screen templates that already exist and map to our "screens":
- `battle.png` (battle idle: Attack button visible)
- `battle_menu.png` (master menu)
- `buster/art/quick.png` (card-select screen)
- `target_servant.png` (skill target picker)
- `support_screen.png`
- `menu.png` (quest menu)
- `storyskip.png` (story or dialogue)
- `result.png` and `bond.png` (results)
- `ok.png`, `close.png`, `cancel.png`, `execute.png` (dialog buttons)

## 4. Existing tools compared

| Tool | License | Input path | Waydroid | Screen-aware keymaps | Key labels while playing | Keyboard scroll | Recording |
|---|---|---|---|---|---|---|---|
| **XtMapper** | GPL-3.0 | privileged `app_process` server (root, adb or Shizuku), `InputManager.injectInputEvent` | yes, but needs the **cage-xtmapper** compositor | ❌ per-app only (polls the top activity every 5 s) | ❌ editor only | ✅ | ❌ |
| **Key Mapper** | GPL-3.0 | accessibility `dispatchGesture` (or Shizuku) | not proven | ❌ per-app constraints | ❌ (floating buttons are triggers) | ✅ swipe action | ❌ |
| **QtScrcpy** | Apache-2.0 | desktop → scrcpy server over adb | should work | ❌ one manual JSON switch | ❌ | ✅ `KMT_DRAG` | ✅ |
| **scrcpy** | Apache-2.0 | desktop → adb | should work (left-click is sent as a touch) | — no keymaps | — | — | ✅ `--record` |
| **BlueStacks / LDPlayer / MuMu** | closed, Windows | built in | n/a | ❌ for FGO ("Smart controls" only for shooters) | ✅ | ✅ | ✅ |
| **FGA** | MIT | accessibility gestures plus MediaProjection/OpenCV | not documented, likely fine | ✅ it *detects* FGO screens but only automates | debug only | ✅ internal | ✅ (≤ Android 13) |

How your four features stand:

| Feature | Status |
|---|---|
| **(a) Screen-aware keymap** | **No one has it.** This is the reason to build. |
| **(b) Hidden overlay with a bubble that toggles key labels** | Small. FOSS tools have no play-time label toggle; commercial emulators do. |
| **(c) Keyboard scrolling** | Already common. FGA's swipe recipe solves it. |
| **(d) Recording** | Low value to build: scrcpy (`scrcpy --record fgo.mp4`) or a host recorder (OBS, wf-recorder) already cover Waydroid. It's in scope only because you asked for it, and FGA's code gives it almost free on Android ≤13. |

**Verdict: this is not "just a basic app".** Features (b), (c) and (d) exist elsewhere, but **(a) is new.** It's what makes a turn-based game work well on a keyboard: the same keys do different things on different screens. For example, `1–5` pick cards on the card screen and `1–9` fire skills in battle. Static emulator keymaps can't do that, so BlueStacks users end up with a cluttered full-screen keymap.

## 5. Fork FGA or extend XtMapper?

The research agent leaned toward XtMapper. After testing on your machine I recommend **FGA**:

1. **The hard part is screen detection, not input.** FGA already has capture, OpenCV, FGO templates and FGO coordinates for both servers. XtMapper has none of these, so we'd have to port them.
2. **The game is turn-based.** Accessibility gestures are slower than XtMapper's raw injection (tens of milliseconds) and limited to about 10 strokes, which doesn't matter for card picking. XtMapper's strengths (aim mode, low latency, multitouch) are for shooters.
3. **The Waydroid setup stays simple.**
   - XtMapper on Waydroid requires running Waydroid inside the cage-xtmapper kiosk compositor, and it conflicts with `fake_touch`.
   - Accessibility key events need nothing extra: Waydroid's virtual keyboard already sends to Android.
4. **Phones work too.** A Bluetooth keyboard on an EN or JP phone works the same, with no root or Shizuku.
5. **Licensing:** a fork of FGA (MIT) can use any license. XtMapper would force GPL-3.0.

**What we lose:** remapping the *mouse* (wheel and drag). Android 13 accessibility can't intercept mouse motion; `onMotionEvent` is API 34+. That's acceptable: `fake_touch` already turns clicks and drags into touches, and the request was keyboard scrolling.

**Fallback:** if the spike in SPEC section 9 shows `onKeyEvent` doesn't receive Waydroid keyboard events, switch to the host-side design. A Linux daemon grabs the keyboard, reads frames over `scrcpy`/`adb`, and injects through the scrcpy control socket. It reuses the same keymap JSON.

## 6. Risks

| Risk | Likelihood | Mitigation |
|---|---|---|
| Accessibility `onKeyEvent` doesn't get Waydroid host keys | low | Spike 1 first; host-side fallback (section 5) |
| FGO's terms of service ban third-party tools | low–medium | One key = one tap, no automation and no memory or network access. That's the same class as BlueStacks' advertised FGO keymap. A ban can't be ruled out, so test on throwaway accounts. |
| FGO adds accessibility or overlay detection | low | FGA has run this way for years without that |
| Templates drift after a game UI update | medium | Templates are plain PNGs; re-capture from screenshots (SPEC section 8) |
| Recording on Android 14+ phones | solved by design | One VirtualDisplay is shared by detection and recording through a GL pipeline ([docs/capture-and-recording.md](capture-and-recording.md)) |
| Typing your name during the new-account tutorial gets swallowed by the mapper | certain if not handled | Pass all keys through while the on-screen keyboard is visible (SPEC section 5.4) |

## 7. Sources

- FGA: https://github.com/Fate-Grand-Automata/FGA (code read locally)
- XtMapper: https://github.com/Xtr126/XtMapper · docs https://xtr126.github.io/XtMapper-docs/ · cage-xtmapper https://github.com/Xtr126/cage-xtmapper
- Key Mapper: https://github.com/keymapperorg/KeyMapper · https://keymapper.app/user-guide/
- QtScrcpy keymap: https://github.com/barry-ran/QtScrcpy/blob/master/docs/KeyMapDes.md
- scrcpy: https://github.com/Genymobile/scrcpy (mouse.md, recording.md)
- BlueStacks FGO: https://www.bluestacks.com/blog/game-guides/fategrand-order/fgo-features-guide-en.html · Smart controls https://www.bluestacks.com/features/smart-controls.html
- Waydroid props: https://docs.waydro.id/usage/waydroid-prop-options · Bazzite guide (uses FGO as its fake_touch example): https://docs.bazzite.gg/Installing_and_Managing_Software/Waydroid_Setup_Guide/
- Android: `AccessibilityService.onKeyEvent` / `FLAG_REQUEST_FILTER_KEY_EVENTS`, `dispatchGesture`, `MediaProjection` (developer.android.com)
