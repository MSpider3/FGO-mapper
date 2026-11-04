# Decisions (ADRs)

Each entry is final until a later ADR replaces it. To change a decision, add a new ADR that says "Supersedes ADR-00X". Don't edit an old one.

---

## ADR-001 — Fork FGA instead of extending XtMapper or starting fresh

**Status:** accepted (2026-10-30)

**Context.**
- The core feature is per-screen keymaps, which needs FGO screen recognition.
- FGA (MIT) already has screen capture, OpenCV matching, FGO templates for EN and JP, battle coordinates for every aspect ratio, gestures and an overlay.
- XtMapper (GPL-3.0) has fast raw input injection, but no capture or detection. On Waydroid it also requires running inside the cage-xtmapper compositor, and it conflicts with `fake_touch`.

**Decision.** Fork FGA and delete its automation.

**Consequences.**
- About 80% of the hard parts are reused.
- The fork can use any license; we chose MIT.
- We inherit FGA's Gradle setup, Hilt and Compose versions.
- Accessibility-based input is slower than raw injection. That's fine for a turn-based game.

## ADR-002 — Input: AccessibilityService `onKeyEvent` + `dispatchGesture`

**Status:** accepted, pending spike S0-1

**Context.**
- We need key events and touch injection without root.
- Accessibility key filtering (`FLAG_REQUEST_FILTER_KEY_EVENTS`) works on phones and should receive Waydroid's virtual keyboard.
- `dispatchGesture` taps go through the same input pipeline that `adb input tap` used successfully in FGO.

**Decision.** Use FGA's `TapperService` for both input and output. No root, no Shizuku.

**Fallback (if S0-1 fails).** A host-side Linux daemon:
- It reads the keyboard through libinput/evdev while the Waydroid window is focused.
- It gets frames via `adb exec-out screencap` or the scrcpy video stream.
- It injects through the scrcpy control socket.
- It reuses `:mapper` (pure JVM) and the same keymap JSON.
- Overlays would then be a host-side window over the Waydroid window.
- This fallback is Waydroid-only.

## ADR-003 — Overlays are accessibility overlays

**Status:** accepted

**Context.** FGA's play button uses `TYPE_APPLICATION_OVERLAY`, which needs `SYSTEM_ALERT_WINDOW`: another permission and another setup step. Our accessibility service is mandatory anyway, and `TYPE_ACCESSIBILITY_OVERLAY` windows can be touchable or not.

**Decision.** Create every overlay (bubble, toolbar, labels, edit layer) as `TYPE_ACCESSIBILITY_OVERLAY` through `TapperService`.

**Consequences.**
- One less permission.
- Overlays exist only while the accessibility service runs, which is exactly when the mapper works.

## ADR-004 — One projection, one VirtualDisplay, GL fan-out for detection and recording

**Status:** accepted. Replaces SPEC v1's "second VirtualDisplay on ≤13, none on 14+" shortcut.

**Context.**
- Android 14+ allows one `createVirtualDisplay()` per `MediaProjection` and no token reuse.
- A second consent stops the first projection.
- FGA's recording uses a second display, so it fails on 14+.

**Decision.**
- The single VirtualDisplay renders into a `SurfaceTexture`.
- A GL thread draws each frame into the detection `ImageReader` (downscaled) and, while recording, into the `MediaCodec` encoder's input surface (full size).
- Audio comes from `AudioPlaybackCapture`, encoded to AAC, and both tracks go through `MediaMuxer`.
- This is the same path on every Android version.

**Consequences.**
- About 300 lines of GL, codec and muxer code (Grafika pattern).
- One code path to test.
- Recording never disturbs detection.
- Overlays appear in full-screen captures; single-app capture on 14+ avoids that.

## ADR-005 — Consume decision is a pure keymap lookup

**Status:** accepted

**Context.** `onKeyEvent` runs on the main thread and must answer quickly. Classifying the screen first would block it, and a key that's already been passed through can't be taken back. Accessibility can't inject key events.

**Decision.**
- Consume a key if it's bound on **any** screen of the active keymap (plus the gates: FGO foreground, no IME, not paused).
- Classify and act afterwards on the worker thread.

**Consequences.**
- A key bound only on other screens does nothing on the current one. That's acceptable because FGO has no keyboard text input outside the IME, which passes through.
- The main thread is never blocked.

## ADR-006 — Keep FGA packages, add `:mapper` and `io.github.fgomapper.*`

**Status:** accepted

**Context.** FGA keeps fixing templates and coordinates when the game updates. Renaming its packages would make every upstream merge a conflict storm.

**Decision.**
- Keep FGA files and packages, and only delete what we don't need.
- New pure logic goes in the `:mapper` JVM module. New Android code goes in `app/src/main/java/io/github/fgomapper/`.
- Edits to FGA files are minimal and marked `// fgomapper:`.
- Add `upstream` = FGA.

**Consequences.**
- `git merge upstream/main` (or cherry-picks of `scripts/locations` and `assets`) stays feasible.
- The codebase has two package roots.

## ADR-007 — No automation

**Status:** accepted

**Context.**
- Scope: the user wants a controller, not a farming bot; FGA already exists for farming.
- Risk: FGO's terms forbid third-party tools that give an unfair advantage. Key mapping is offered openly by emulators such as BlueStacks.

**Decision.**
- Every action comes from exactly one key press.
- Allowed actions: tap, swipe, back, or a fixed sequence of ≤ 4 taps with 300 ms spacing.
- No loops, timers, conditional logic on game state (beyond picking which binding a key means), or repeat-until.

**Consequences.**
- Master skills via `Q W E` (open menu, then skill) are allowed.
- "Auto-select best cards" is not, and won't be.

## ADR-008 — Material 3 Expressive for all UI

**Status:** accepted

**Context.** The user asked for Material 3 Expressive. It's a Compose library feature, available on our minSdk 24.

**Decision.**
- Use `MaterialExpressiveTheme` + `MotionScheme.expressive()`, dynamic color on 12+, and the seed-color fallback.
- Use only stock M3E components (see [ui-design.md](ui-design.md)).
- Opt into experimental APIs per call site.

**Consequences.**
- The material3 version is pinned at S0.
- Some components may still be experimental, so expect small API churn on upgrades.

## ADR-009 — Instrumented tests use androidx.test (runner + ext.junit)

**Status:** accepted (2026-11-02)

**Context.**
- The classifier must be checked on real screenshots with the real OpenCV, FGA templates and Hilt graph, which only exist on a device ([screen-detection.md](screen-detection.md) §4 step 6).
- FGA's fork had no instrumented tests, so no runner was in the build; `testBuildType` pointed at the minified `ci` type.

**Decision.**
- Add `androidx.test:runner` and `androidx.test.ext:junit` as `androidTestImplementation` only (never in the APK).
- `testBuildType = "debug"`, so `connectedDebugAndroidTest` runs against the debug build installed on Waydroid.
- Only the reference screenshots a test needs are packaged (a Gradle copy task, not the whole `docs/reference-images`).

**Consequences.**
- Two test-only dependencies; nothing ships to users.
- `./gradlew :app:assembleDebugAndroidTest` builds the test APK; running it needs a device.

## ADR-010 — material3 1.5.0-beta02 over the Compose BOM

**Status:** accepted (2026-11-02)

**Context.**
- ADR-008 needs the Expressive components: `MaterialExpressiveTheme`, `MotionScheme.expressive()`, `MaterialShapes` + `Morph` (bubble), `HorizontalFloatingToolbar` and `ToggleButton` (bubble toolbar).
- FGA's Compose BOM `2026.08.00` resolves material3 **1.4.0**, which has none of them; BOM `2026.09.00` still maps material3 to 1.4.0.
- Google Maven on 2026-11-02: newest is `1.5.0-beta02` (2026-10-21); no stable 1.5 yet.

**Decision.**
- Pin `androidx.compose.material3:material3` to `1.5.0-beta02` in `gradle/libs.versions.toml` (`material3_version`), overriding the BOM for that one artifact. Its Gradle constraints move `material3-window-size-class` and `material3-ripple` to the same version; Compose ui/foundation stay on the BOM's 1.12.0.
- In 1.5.0-beta02 the theme, motion scheme, floating toolbar and toggle button are stable. Only `MaterialShapes`, `Morph.toPath` and `RoundedPolygon.toShape` still need `@OptIn(ExperimentalMaterial3ExpressiveApi::class)`, at the call site.
- `graphics-shapes` 1.0.1 (`Morph`) comes with material3 as an `api` dependency; nothing else is added.

**Consequences.**
- A beta in the app. Move to stable 1.5.x as soon as it ships (then drop the override once the BOM maps to it).
- Two FGA call sites needed `// fgomapper:` fixes: `FineTuneSetter` (the `Slider(value, …, thumb, track)` overload is gone, so it uses `SliderState`) and `OnboardingItems` (`ExposedDropdownMenu` is now a scope extension that needs an import).

## ADR-012 — Keyboard cursor for screens without keys

**Status:** accepted (2026-11-05)

**Context.**
- The user wants the whole game playable by keyboard alone: summons, servant and Command Card enhancement, shop, present box, popups.
- Per-screen keys cover battle, cards, quests, support and the menus. Many other screens (and every new event screen) have no keys, so they still needed the mouse ([SPEC](SPEC.md) acceptance 1 said "plus the mouse for menus").
- Binding every button on every screen is a lot of templates and gets stale with each event.

**Decision.**
- A global toggle (`F3`, `{ "mapper": "toggle_cursor" }`) shows a pointer ring on the game.
- While it is on, the arrows move it 40 script px (`Shift` 200) and plain `Enter` taps once under it. These keys win over every screen binding; all other keys keep working.
- The pointer lives in `KeyRouterCore` (main thread) in script space; it starts at the game-area centre and stays where it was left. Moves don't touch the game, so they skip the worker.
- Dedicated screen keys are still added where the cursor is slow (common popups, summon, enhancement).

**Why it fits ADR-007.**
- Moving the pointer sends nothing to the game. `Enter` is one tap per press, at a point the player chose. No loops, no timers.

**Consequences.**
- Every screen is reachable by keys, at the cost of a few presses on screens without their own keys.
- With the cursor on, the arrow pans and scrolls and the battle `Enter` (attack) are unavailable until `F3` turns it off.
- A user keymap saved before this change has no `F3` (new keys on existing screens aren't merged); Reset or adding the binding restores it.
