# AGENTS.md — FGO Mapper

Instructions for any coding agent working in this repo (Claude Code, Codex, Gemini, Cursor, …). Read this file fully before touching code.

## What this project is

An Android app that lets you play **Fate/Grand Order (EN + JP)** with a keyboard. The same key does different things on different game screens: `1` fires a skill in battle and picks card 1 on the card screen.

- Key labels are hidden by default. A floating bubble shows them on top of the game's buttons.
- Keyboard scrolling and screen recording are built in.
- Primary target: **Waydroid** (Android 13, x86_64). Secondary: Android phones with a keyboard (Android 7–16).
- The app is a **fork of [FGA](https://github.com/Fate-Grand-Automata/FGA)** (MIT). We reuse its screen capture, OpenCV screen detection, FGO coordinates, gestures and overlay. All farming automation is deleted.

## Current status

**S0–S6 done; A1, A2 and A3 walkthroughs done; S7 nearly done (manual test #4 left); S8 started (new app UI done: setup, Home, Guide, Settings).** FGA is forked (remote `upstream`, our remote `origin` = private GitHub repo) and trimmed; `:mapper` exists with a smoke test; A1 (EN walkthrough) is done; all S0 spikes pass. Work order, testing method and skills per phase: [plan.md](plan.md) (temporary). Slice status: [docs/roadmap.md](docs/roadmap.md).

## Read in this order

| # | Doc | What it covers |
|---|---|---|
| 1 | [SPEC.md](docs/SPEC.md) | Product spec: goals, non-goals, features, acceptance |
| 2 | [docs/architecture.md](docs/architecture.md) | Modules, components, threads, lifecycle, permissions, repo layout |
| 3 | [docs/roadmap.md](docs/roadmap.md) | Build slices S0–S8 with status and done-criteria. **Update it when you finish a slice.** |
| 4 | [docs/decisions.md](docs/decisions.md) | Why things are the way they are (ADRs). Don't reverse one without adding a new ADR. |
| 5 | [docs/input-and-keymap.md](docs/input-and-keymap.md) | Key routing, pass-through rules, keymap JSON format, default keys, refs |
| 6 | [docs/screen-detection.md](docs/screen-detection.md) | Screen classifier, templates, adding a screen |
| 7 | [docs/capture-and-recording.md](docs/capture-and-recording.md) | Single-projection GL capture pipeline, recorder, Android 14+ rules |
| 8 | [docs/ui-design.md](docs/ui-design.md) | Material 3 Expressive app UI and the in-game overlay UI |
| 9 | [docs/waydroid-dev.md](docs/waydroid-dev.md) | Dev/test environment, adb recipes, playthrough capture, manual test plan |
| — | [RESEARCH.md](docs/RESEARCH.md) | Background research: existing tools, FGA internals, risks |

Read only the docs your task needs, but always read 1–4.

**Before touching FGA code** (coordinates, `locations/`, assets, Gradle files, Hilt wiring), read the matching FGA guide in [docs/agents/](docs/agents/) — they're indexed in [docs/agents/FGA-AGENTS.md](docs/agents/FGA-AGENTS.md). Screens seen in the game so far, with tap points and planned keys: [docs/screen-catalog.md](docs/screen-catalog.md).

**Build env (this machine):** `export JAVA_HOME=/usr/lib/jvm/java-25-openjdk ANDROID_HOME=$HOME/Android/Sdk` — JDK 25 only launches Gradle; the foojay toolchain downloads JDK 21 for compiling.

## Hard rules

1. **No automation.**
   - One key press makes one bounded action: a tap, a swipe, a back, or a short fixed `taps` sequence of 4 taps or fewer.
   - No loops, timers, auto-battle, or anything that acts without a key press.
   - This is the product's scope and its terms-of-service safety line ([ADR-007](docs/decisions.md)).
2. **Don't edit FGA code without a reason.**
   - Keep FGA's packages (`io.github.fate_grand_automata.*`) as unchanged as possible so upstream template and coordinate fixes still merge.
   - New code goes in the `:mapper` module or under `io.github.fgomapper.*` in `:app` ([ADR-006](docs/decisions.md)).
   - If you must change an FGA file, keep the diff minimal and add a `// fgomapper:` comment saying why.
3. **One capture stream.**
   - Never call `createVirtualDisplay` more than once per `MediaProjection`, and never reuse the consent Intent.
   - Detection and recording share one display through the GL pipeline ([ADR-004](docs/decisions.md), [capture doc](docs/capture-and-recording.md)).
4. **Overlays use `TYPE_ACCESSIBILITY_OVERLAY`** from the accessibility service. Don't add `SYSTEM_ALERT_WINDOW` ([ADR-003](docs/decisions.md)).
5. **`onKeyEvent` must return fast.**
   - Make the consume decision only with a keymap lookup.
   - Classify the screen and act on the worker thread ([ADR-005](docs/decisions.md)).
6. **EN and JP only.** Don't add CN, TW or KR assets or code paths.
7. **Keep the MIT notice.** FGA's `LICENSE` text and copyright stay in the repo and in the app's About → Licenses screen.
8. **No new dependency without an ADR entry.** Prefer what FGA already ships: Compose, Hilt, coroutines, OpenCV, Timber and its JSON/prefs libraries.
9. **UI is Material 3 Expressive.** Use only the components and tokens from [docs/ui-design.md](docs/ui-design.md), with no custom design system.

10. **Game accounts.**
    - **Test guest accounts** (EN + JP on Waydroid): anything goes except real-money purchases. Delete them after S8, with the user's confirmation.
    - **The user's real account** (phone over adb): **look only.**
      - No summoning, no spending AP, quartz or items, no selling, no buying.
      - **Never start a battle unless the user approved that specific battle.**
      - If unsure whether a tap spends something, don't tap: screenshot it and ask.

## Commands

These work after S0, run from the repo root.

```bash
./gradlew :app:assembleDebug                      # build APK (arm64-v8a + x86_64)
./gradlew test                                    # JVM unit tests (:mapper, :libautomata)
adb shell am instrument -w -r io.github.fgomapper.debug.test/androidx.test.runner.AndroidJUnitRunner  # instrumented tests after installing both APKs (see waydroid-dev.md §4; the Gradle connected task misreports on Waydroid)
adb connect 192.168.240.112:5555                  # Waydroid (IP from `waydroid status`)
adb install -r app/build/outputs/apk/debug/*.apk
```

See [docs/waydroid-dev.md](docs/waydroid-dev.md) for enabling the accessibility service over adb, screenshots and logcat filters.

## Definition of done (every slice)

- [ ] The slice's done-criteria in [docs/roadmap.md](docs/roadmap.md) are demonstrated on Waydroid. Put a screenshot or log line in the PR or commit message.
- [ ] New non-trivial logic has a JVM unit test in `:mapper`, or an instrumented test.
- [ ] `./gradlew test` and `:app:assembleDebug` pass.
- [ ] Docs you made wrong are fixed in the same change, and the roadmap status is updated.
- [ ] No new lint suppressions, skipped tests or `TODO` without an owner slice (`TODO(S5): …`).

## Conventions

- **Language and libraries:**
  - Kotlin only. Coroutines for async work. Hilt for DI, following FGA's patterns.
  - Compose for all UI, including overlays (through FGA's `FakedComposeView`).
  - Logs via Timber with tag prefix `FgoMapper/`. No `println`.
- **Coordinates:** always in FGA **script space** (2560×1440 game area) in keymaps and code. Convert to screen pixels only at the gesture or overlay edge with FGA's `Transformer`.
- **Commits:** imperative mood, prefixed with the slice: `S2: classify battle and cards screens`.
- **Comments:** explain *why*, not *what*. Mark known shortcuts as `// shortcut: <limit>, <when to upgrade>`.

## Waydroid gotchas (will bite you)

- **The container freezes when no Waydroid window is open,** and adb hangs. Launch apps with `waydroid app launch <pkg>`; if that hangs ("Failed to get service waydroidplatform"), use `adb shell am start -n com.aniplex.fategrandorder.en/jp.delightworks.Fgo.player.AndroidPlugin`.
- **The host screen may be locked while you work.** adb (taps, swipes, text, screencap) and the game keep working. **Never send host key presses (`ydotool`) while it's locked or another window is focused** — they type into the lock screen's password box. Check first: `dms ipc call lock isLocked` → `false`. If locked and the step needs host keys, stop and ask the user to unlock.
- **FGO ignores the mouse unless `persist.waydroid.fake_touch` lists its packages.** It is already set to `com.aniplex.fategrandorder*`.
- **Never root the Waydroid image.** FGO detects root.
- **Test accounts are guest accounts stored in Waydroid's data folder.** Issue a transfer code before wiping anything.
