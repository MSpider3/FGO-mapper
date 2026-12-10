# Roadmap

Build in thin slices. Each slice is demoable on Waydroid before the next one starts. **Agents:** when you finish a slice, tick it, fill in "Notes", and fix any doc that turned out wrong.

Status key: ⬜ not started · 🟨 in progress · ✅ done · ⛔ blocked

| # | Slice | Status |
|---|---|---|
| S0 | Fork, trim, spikes | ✅ |
| S1 | Keys → global actions | ✅ |
| S2 | Capture pipeline + screen classifier + per-screen keymaps | ✅ |
| S3 | Overlay: bubble, labels, toolbar | ✅ |
| S4 | Keyboard scrolling | ✅ |
| S5 | Keymap editing (overlay + app) + import/export | ✅ |
| S6 | Recording | ✅ |
| S7 | Playthrough capture: EN + JP templates, support/menu bindings | 🟨 |
| S8 | App UI polish, setup flow, release build | ✅ |

---

## S0 — Fork, trim, spikes ✅ 2026-10-31

**Do**
1. Fork FGA into this repo:
   - `git clone https://github.com/Fate-Grand-Automata/FGA.git` into a temp dir.
   - Move its contents into the repo root, keeping our `AGENTS.md`, `CLAUDE.md`, `README.md`, `SPEC.md`, `RESEARCH.md` and `docs/`.
   - `git init` if needed, commit "S0: import FGA <commit-sha>".
   - `git remote add upstream https://github.com/Fate-Grand-Automata/FGA.git`.
2. Rename the `applicationId` to `io.github.fgomapper` (debug suffix `.debug`) and the app name to "FGO Mapper". **Don't** rename the Kotlin packages ([ADR-006](decisions.md)).
3. Delete the farming code:
   - `scripts/entrypoints/*`, `scripts/modules/*`, support selection, OCR + `tessdata`
   - `assets/{Cn,Tw,Kr,Support}`
   - farming UI screens and their prefs
   - Fix the compile until `:app:assembleDebug` passes.
4. Add the empty `:mapper` JVM module with one passing test.
5. Make sure the build produces `arm64-v8a` and `x86_64` (ABI filters).
6. Pin the material3 (Expressive) version and record it in [ui-design.md](ui-design.md) section 1.
7. Run spikes S0-1 to S0-4 ([waydroid-dev.md](waydroid-dev.md) section 5) and record the results below.

**Done when**
- The APK installs on Waydroid.
- FGA's accessibility service can be enabled.
- The spike results are recorded.
- `./gradlew test` passes.

**Notes:**
- Steps 1–5 ✅ 2026-10-30 (`fd94ed0a`…`fe0a4217`): repo built on FGA's history; app id `io.github.fgomapper(.debug)`; farming, OCR, Support assets and CN/TW/KR removed (550 files); `:mapper` added; ABIs arm64-v8a + x86_64; debug APK 103.7 MB. A full build takes 15–24 min on the NTFS drive.
- Kept FGA files that were edited carry `// fgomapper:` comments. `ScriptsModule` binds a stub `OcrService` (libautomata still injects one). `ScriptManager` is reduced to run state; the play button only resolves the server.
- Still pointing at FGA (decide in S8): Play Store update check, YouTube/Discord/donate links (removed in S8 with FGA's Home), root project name, the `ci` build type's extra `armeabi-v7a`.
- FGA guides in `docs/agents/` still mention Tesseract, CN/TW/KR and entry points. Treat those parts as stale.
- Step 6: material3 not pinned yet. BOM gives 1.4.0, which lacks the Expressive components; S3 pins 1.5.x with an ADR (see ui-design.md §1).
- **Spike results** (debug-only hooks in `io.github.fgomapper.spike`, delete in S1):

| Spike | Result |
|---|---|
| Install + enable | ✅ APK installs; `TapperService` binds with capabilities=40 (gestures + key filtering) via `settings put secure` |
| S0-1 keys → `onKeyEvent` | ✅ host keys reach the filter as `source=0x301` (KEYBOARD), `device=wayland_keyboard`, with DOWN/UP. `ydotool` (real evdev codes) delivered F1, PAGE_DOWN, DPAD_UP, DPAD_DOWN correctly. `wtype` arrives but every key reads as ESCAPE (it sends raw slots of its own keymap) — don't use it. `adb shell input keyevent` ❌ never reaches the filter |
| S0-2 `dispatchGesture` tap | ✅ `am broadcast -a io.github.fgomapper.SPIKE_TAP --ei x 1656 --ei y 936` opened FGO's MENU; callback `completed` |
| S0-3 game audio | ✅ static: FGO EN and JP target SDK 36 and don't set `allowAudioPlaybackCapture=false`, so capture is allowed. Live recording check moves to S6 |
| S0-4 GL fan-out | ✅ `EGL_RECORDABLE_ANDROID` config found; Mesa Intel UHD, `GL_OES_EGL_image_external`; SurfaceTexture updates; one context → ImageReader 30/30 frames + AVC encoder 28 frames. Encoder is **software** (`OMX.google.h264.encoder`): default recording to 720p on Waydroid (S6) |


## S1 — Keys → global actions ✅ 2026-10-31

**Do**
- Update `tapper_service.xml` ([input-and-keymap.md](input-and-keymap.md) section 1).
- In `:mapper`: `KeyChord`, `Action`, `Keymap`, the JSON codec, `KeyRouterCore.shouldConsume` and `resolve`.
- In `:app`: `KeyRouter` adapter, `ForegroundTracker`, `ImeWatcher`, `GestureExecutor` (wrapping FGA `AccessibilityGestures`), `MapperWorker`.
- `assets/keymaps/default.json` with the `global` section only.

**Tests:** codec round trip and rejections, gate truth table, resolve order.

**Done when**
- In FGO, `Space` advances tutorial text and `Esc` triggers back.
- In another app, keys behave normally.
- With the IME open, typing works.

**Notes:**
- Verified on Waydroid with `ydotool` (real keycodes), Waydroid focused:
  - `Space` on "Please Tap the Screen" → `FgoMapper/Key: SPACE → {"tap":[0,720],"anchor":"center"} screen=global`, `Point(x=0, y=720) CENTER → px Location(x=960, y=520)`; the game advanced to the title.
  - `PAGE_DOWN` scrolled the Terminal list; `ESCAPE` → back closed the Formation help popup.
  - In Android Settings, Space/Esc passed through (no key lines; Esc did the normal back), and `FgoMapper/Foreground: fgo=true` on return.
  - FGO Master Profile → Edit Message: typing `hi there` (with a space) went into the text field, no key lines. Log: `FgoMapper/Ime: visible=true imeWindow=false editableFocus=true` — **on Waydroid there is no IME window; only the editable-focus check detects typing.**
- Fix found on device: the foreground tracker started as "not FGO" and only changed on a window-state event, so keys passed through when FGO was already in front at service (re)bind. Now seeded from `rootInActiveWindow` at start and refreshed on `TYPE_WINDOWS_CHANGED`.


## S2 — Capture pipeline + classifier + per-screen keymaps

**Do**
- `CaptureService` (from FGA's `ScriptRunnerService`) with the consent activity.
- `EglCore`, `FullFrameRect`, `GlFanout` → ImageReader only (no encoder yet).
- An adapter so FGA's `ScreenshotService` reads from it.
- `ScreenClassifier` with the screens from [screen-detection.md](screen-detection.md) section 2.
- `RefResolver`, the full default keymap and the stale-frame logic.
- Delete FGA's `MediaProjectionScreenshotService` and `MediaProjectionRecording`.

**Tests:** `ScreenClassifierTest` (instrumented) on the reference PNGs; resolve with refs (JVM, with fake locations).

**Done when**
- In a tutorial battle: `1` fires skill A1, `Enter` opens cards, `1`–`5` pick cards, and `1` on the target picker picks servant A.
- The log shows classification ≤ 30 ms.

**Notes:** ✅ 2026-11-02, on Waydroid via the debug key hook (JP tutorial account; EN covered by the instrumented test).
- `ENTER` → `Classify: screen=battle`, `Key: ENTER → {"ref":"battle.attack"}`, cards opened. `1`/`2`/`3` on cards → `screen=cards 6–17ms`, cards picked. `1` in battle → `battle.skill.A1` at px (143, 836), skill panel opened. `1` on the target picker (3-servant party) → `screen=servant_target 5ms`, `target.servant.A` at px (542, 636), skill applied to servant A. `S` on story skipped it; `SPACE` on result advanced.
- Timing after the split fix: hits 2–13 ms, a full miss (`other`) 19–26 ms; the first classify after capture starts is 50–100 ms (setup).
- Instrumented `ScreenClassifierTest`: 32/32 EN images OK via `am instrument` (Gradle's connected task misreports on Waydroid, see waydroid-dev §4).
- Capture stop path: F2 + a key at the same moment, ×4 cycles → `capture stopped` / `projection stopped`, no crash, same pid.
- Fixed on device: FGA's `target_servant.png` is the enemy label, not the picker (new `select_target`, EN + JP); cards check now uses the Back button (selected cards hide the type art); support uses a new filter-tab template (FGA's scored 0.75).
- Known gaps at the time (fixed in A2/S7): skill_confirm read as `battle`, so `Enter` there cancelled the skill; quest list, drops page and party confirm read as `other`. Dialogs still read as `other`.

## S3 — Overlay

**Do**
- Bubble, label layer and toolbar per [ui-design.md](ui-design.md) section 4, all `TYPE_ACCESSIBILITY_OVERLAY`.
- The 330 ms refresh loop while labels are visible.
- The screen-name pill.

**Done when**
- `F1` and a bubble tap toggle the keycaps on battle and cards.
- Keycaps sit on their buttons and change when the screen changes.

**Notes:**
- ✅ 2026-11-02 on Waydroid: bubble (54 px at 180 dpi) shows only with FGO in front; tap with detection off opens consent; F1 and a bubble tap toggle keycaps; battle keycaps sit on skills 1–9, Attack ⏎, enemy slots Z/X/C and the master button Q/W/E/Tab; after `ENTER` the layer switched to `screen=cards keycaps=14` within ~330 ms with 1–5 on the faces and Esc on Back; pills read Battle / Card select / Story / Support / Other.
- Code: `io.github.fgomapper.overlay` (`OverlayHost`, `OverlayState`, `OverlayUi`), theme in `io.github.fgomapper.ui.theme`. material3 pinned to 1.5.0-beta02 ([ADR-010](decisions.md)).
- Labels and taps share one path: `Plan.of` (`:mapper`) resolves a binding for the worker and for `Keycaps.of`, and `GestureExecutor.toScreen` converts both to px.
- Not yet: toolbar tooltips (shortcut, Popup off an accessibility overlay untested), the errors pill (§4.5), bubble size/opacity settings (S8 settings), Edit (S5) and Record (S6) are disabled toolbar items.

## S4 — Keyboard scrolling

**Do:** the swipe action via FGA `swipe8`, the repeat throttle (400 ms), and the `support` override with `support.list.swipe`.

**Done when:** `PgDn` and `↓` scroll the support list and the servant list without fling overshoot, and holding the key keeps scrolling.

**Notes:**
- **Device-checked on Waydroid (JP, 2026-11-02):** on support, `PgDn` ×2 then `PgUp` ×2 returns to the top (`Key: PAGE_UP → {"ref":"support.list.swipe.reverse"} screen=support`); holding `PgDn` 3 s gives 2 swipes (~1.7 s each on Waydroid) and none after release. On the servant list (霊基一覧, `other`) `PgDn`, `↓` and `PgUp` scroll with no overshoot.
- The reverse support swipe first started on the class-filter bar and then left of the list cards (x = 40 px); neither drags the list. It now runs FGA's path shifted (+150, +150) onto the cards.
- Already there from S1/S2: `swipe8` via `GestureExecutor`, the 400 ms throttle in `KeyRouterCore`, the global PgUp/PgDn/↑/↓ swipes.
- Added: the `support` bindings (`support.list.swipe` and the new `support.list.swipe.reverse`), swipe refs count as repeatable, and the worker drops a repeat unless it is idle (a swipe takes ~1 s, so held keys used to queue swipes that ran on after release). Debug hook `--ei repeat N` for holding a key.
- The support screen now classifies on the current UI (new `support_filter.png`, screen-detection §2), so the `support` override fires there; other lists (servant select, etc.) are `other` and use the global centre swipes.

## S5 — Keymap editing

**Do**
- Overlay edit mode ([ui-design.md](ui-design.md) section 4.4).
- The app Keymaps screens and binding sheet (section 3.3).
- `KeymapRepository` with atomic writes (temp file + rename).
- Import, export and reset.

**Done when**
- A binding added in game survives an app restart.
- Export → reset → import restores it.

**Notes:**
- **Device-checked on Waydroid (JP, 2026-11-02):** bubble long-press → Edit → Add → tap → `⇧1` → drag → Done (`saved … jp.json: 47 bindings`); `⇧1` then tapped the dragged spot; after `force-stop` + service restart `loaded jp custom=true`. Long-press delete → Undo pill restores it (the pill times out after a few seconds); Cancel saves nothing. App: binding sheet saves, Export writes the JSON, Reset restores the default, Edit in game opens edit mode on FGO's current screen.
- **Import device-checked on a phone (A3, 2026-11-03, Redmi Note 12 Pro, Android 14):** EN `Other` + `K → Back` in the app, Export (`fgo-mapper-en.json`, 6 KB) → Reset (Other 0 keys) → Import ("EN keymap imported", Other 1 key, `K → Back`), still there after `force-stop`. Then reset to the default.
- **Import not device-checked on Waydroid:** on this Waydroid image every SAF read (Documents and Downloads roots) throws a `NullPointerException` inside MediaProvider/AppOps (`checkPackage`), before our code sees a byte; `run-as` is broken on the same container. The app shows `Failed: java.lang.NullPointerException` and changes nothing. Check import on the phone at A3; the JVM test covers export → reset → import.
- Fixed in the device check: long-pressing the bubble crashed (`ViewTreeLifecycleOwner not found`: Compose reads the owners from the toolbar window's root, a FrameLayout wrapper); the binding sheet now warns when the pressed key is already bound on that screen (saving silently replaced it).
- JVM tests: `KeymapStoreTest` (atomic save, corrupt-file fallback, reset, export → reset → import), `KeymapEditsTest` (section edits, anchors, moved refs and swipes), `RefResolverTest` (every listed ref resolves).
- `KeymapRepository` (Hilt singleton): `filesDir/keymaps/{en,jp}.json`, no copy of the default (reset deletes the file), a `StateFlow` per server that the key gate and worker read on every press, so a save applies without restarting the service ([input-and-keymap.md](input-and-keymap.md) §4).
- App: Home → Keymaps (EN/JP, per-screen counts, Export ▾ Import / Reset), screen detail (bindings, Add binding, Edit in game) and the binding sheet ([ui-design.md](ui-design.md) §3.3 "Built"). Entry is a row on FGA's Home until S8's navigation.
- Overlay edit mode on the toolbar's Edit ([ui-design.md](ui-design.md) §4.4 "Built", [input-and-keymap.md](input-and-keymap.md) §8): own keycaps drag / long-press delete, Add → tap → key, Undo, Done saves, Cancel or leaving FGO drops. Anchors are picked by screen third.
- Fixed on the way: our own `MainActivity` counted as "FGO still in front", so bound keys were eaten in the app after switching from FGO.

## S6 — Recording

**Do**
- Encoder target in `GlFanout`.
- `Recorder` (AVC + AAC + `MuxerSink`) with frame pacing.
- MediaStore output.
- Hooks for `F9`, the toolbar and Home.
- Recordings screen ([ui-design.md](ui-design.md) section 3.4).

**Done when**
- The 5-minute recording test passes on Waydroid ([waydroid-dev.md](waydroid-dev.md) section 7, #7 and #8).
- Recording + detection run together on an **Android 14+ emulator** (AVD, API 34/35) with no `SecurityException`.

**Notes:**
- **Partly device-checked on Waydroid (JP, 2026-11-02):** `F9` start/stop saves `Movies/FGO Mapper/FGO_JP_….mp4`, AAC track with sound (title music, mean −22 dB), Recordings grid (thumbnails, duration, JP label), long-press → Delete removes the file.
- **#7 (5 min while playing by keys only):** `FGO_JP_20261102_035603.mp4` 307 s, 1280×692, AAC with sound; the battle went from wave 1 turn 1 to wave 2 turn 4 on `Enter`/`1–3`/skill keys. Detection kept answering, but slower while the software encoder ran: classify median 24 ms, p95 82 ms, max 132 ms (budget 30 ms), and 4856 frames in 307 s (~16 fps). Both are this laptop's CPU (4 cores, FGO under ARM translation); an S8 fps setting could trade frame rate for headroom.
- **#8 (stop capture mid-recording):** `F2` while recording logged `recording saved … 21.8s` before `capture stopped`; the file decodes in full; the bubble shows detection off.
- **API 35 AVD (2026-11-02, `system-images;android-35;default;x86_64`, `-gpu host`; `swiftshader_indirect` segfaults qemu here):** `RecordingTest` OK (2 tests): 10 s file with video + audio, and stop-capture-mid-recording keeps the file; `c2.android.avc.encoder` picked as software → 576×1280 portrait; capture restart and content resize logged; no `SecurityException` in logcat. A few `AAC encoder full, 4096 bytes of audio lost` warnings in the first 50 ms of a recording.
- Waydroid reports `OMX.google.h264.encoder` as `isSoftwareOnly=false`, so the first run picked 1080p and dropped 232 of 396 slots; the name check now applies on every API (1280×692). Even at 720p the encoder keeps ~14–20 fps on this 4-core laptop: drops track host load (179 frames in 13 s with Gradle daemons running, 267 after stopping them). A phone's hardware encoder shouldn't hit this.
- Recipes: [waydroid-dev.md](waydroid-dev.md) §4 "Recording (S6)".
- Built: the encoder target and constant-frame-rate slots in `GlFanout`; `record/Recording` (AVC, async), `AudioCapture` (playback capture → AAC), `RecordingFile` (MediaStore, legacy path on 24–28); `MuxerSink` and `VideoGeometry` in `:mapper` ([capture-and-recording.md](capture-and-recording.md) §3 "Built").
- Hooks: `F9` (`toggle_record`), the toolbar's Record toggle, the bubble's pulsing dot, and a Recordings screen reached from FGA's Home (a "Recordings" row, like Keymaps) with a Record/Stop FAB, until S8's Home. With capture off, any of them asks consent first and records on that one projection.
- Defaults: 30 fps, 8 Mbps, 1080p, **720p when the encoder is software-only** (Waydroid: `OMX.google.h264.encoder`). No resolution/fps/bitrate settings yet (S8 settings).
- Microphone (for game audio) is asked by the Recordings screen's Record button; `F9` without it records video only and toasts why.
- Tests: `MuxerSinkTest` (JVM: start after all tracks, early samples dropped, key-frame wait, video-only, abandoned audio, geometry). Instrumented `RecordingTest` (10 s file, stop capture mid-recording) needs capture running, e.g. `appops set … PROJECT_MEDIA allow`; it skips otherwise.

## S7 — Playthrough capture

**Do**
- The new EN and JP guest accounts walk-through ([waydroid-dev.md](waydroid-dev.md) section 6).
- Capture reference PNGs for every screen.
- Add any missing templates.
- Add `support` and `quest_menu` bindings.
- Run the alignment check on both servers.

**Done when:** manual test plan #1–#6 pass on EN and JP.

**Notes:** 🟨 in progress (2026-11-02, Waydroid JP).
- New screens: `party` (setup + confirm, `Enter` → Start Quest), `quest_menu` (quest list: `1`/`Enter` → first quest); `result` also covers the drops page (`Space`/`Enter` → Next); support `1`/`2` pick the first two rows.
- Live, keys only: drops page `SPACE → result.next screen=result`; Quest Clear rewards via the global `Space`; quest list `ENTER`/`1 → quest.first screen=quest_menu`; support `1` → party; `ENTER → party.start screen=party` started the quest; a full quest (story skip, skill + confirm, cards, results) back to the next quest list.
- Fixed on device: a support list with the オススメ tab selected read as `other` (`support_filter` 0.77); second template `support_filter_rec`, reference `Jp/support/05.png`.
- Instrumented `ScreenClassifierTest` OK over 83 images.
- A saved user keymap hid new default screens (the JP keymap saved during S5 tests had to be reset to see `party`). Fixed: loading merges in default screens the file lacks (`KeymapStore`, tested). New keys on an existing screen still don't reach edited keymaps; that would need versioned defaults.
- Manual test plan, JP:
  - #1 ✅ labels on battle, cards, skill target, skill confirm, story, result, support, party; screen pill right on each.
  - #3 ✅ `ENTER 1 2 3` 60 ms apart (debug hook `--es keys`): attack, then cards A/B/C in order on `cards`. The worker spaces queued keys ~0.7 s (gesture + stale-frame rule). `1 ENTER 4 ENTER`: skill + 決定 right; `4`/`ENTER` during the skill animation classify `other` and are dropped (a touch then is ignored too); no wrong-screen taps.
  - #5 ✅ `ScrollLock`: `paused=true`, `1` → `consumed=false`, labels hidden, bubble shows pause; again → `paused=false`.
  - #6 ✅ `PgDn` on support (オススメ list): ~1.6 rows, no overshoot.
  - #2 ✅ Free Quest 大橋 (3 waves) keys only: `2` on the quest list, `1` support, `Enter` party, 5 turns of `Enter 1 2 3`, `Enter` on results; every key logged on its own screen (attack on `battle`, faces on `cards`, Next on `result`). Afterwards the friend-request dialog reads `other`; the global `Space` (centre tap) there opens the supporter's servant details (harmless; nothing is sent).
  - #4 needs host keys (IME): the user, or a focused Waydroid window.
- Fixed on device: FGA's `menuSelectQuestClick` opened a Free Quest's ⓘ info panel; quest taps now go mid-banner.
- Manual test plan, EN (Waydroid, guest account, Fuyuki sect. 3–7):
  - #1 ✅ labels on battle, cards, skill target, skill confirm, story, result, support, party, quest list; pill right on each.
  - #2 ✅ a 3-wave story quest (BATTLE 3/3) keys only; six more 1–2-wave quests too. Every key on its own screen (`quest.first` on `quest_menu`, `party.start` on `party`, attack on `battle`, faces on `cards`, `result.next` on `result`, `story.skip` on `story`).
  - #3 ✅ `ENTER 1 2 3` at 60 ms: attack, then cards A/B/C in order.
  - #5 ✅ pause: `ENTER` → `consumed=false`; again → `paused=false`.
  - #6 ✅ `PgDn` on support (Suggested tab selected): ~1.6 rows; that list classifies `support`.
  - First-visit help pages (party setup, Stargazer's Teapot, Recommended Support) read `other`; closed by hand (✕ at px 1832, 46). Unbound by design for now.
- A3 on the user's phone (Redmi Note 12 Pro, Android 14, 2400x1080 = 20:9, EN real account, look only):
  - Fixed: the mapper turned itself off a moment after FGO opened: Xiaomi's game toolbar and floating Notes send window-state events, and the last event's package decided "FGO in front". Now the top application window decides ([input-and-keymap.md](input-and-keymap.md) §2).
  - Fixed: hiding the overlay right after showing it left its windows added (`remove` waited for `isAttachedToWindow`), so the next show failed with "already added".
  - Fixed: Confirm Party read `other` (`party_header` 0.66): the class-advantage arrows cover "St" on quests with an enemy class tendency. Template cropped; `En/party_confirm/02-wide.png` added.
  - Live on 20:9, keys only: `quest_menu` (Daily Quests) `1` → support, `support` `1` → Confirm Party (`party`, ⏎ keycap on Start Quest, not pressed), support `PgDn`/`PgUp` ~1.4 rows and back. `En/quest_list/02-wide.png` added. Classify 9–68 ms (Waydroid 13–30).
  - Scrolling: the global `PgUp/PgDn ↑↓` ran through the centre, over the servant art, and didn't move the right-hand menus (home banners, Chaldea Gate, quest lists, Formation, Enhancement, Shop, My Room). They now swipe at `x` −1250 from the right: those lists, the servant grid and the Present Box list (not its Receive buttons, which sit at −900 on 20:9; "No. Selected" stayed 0/99 after a drag over a checkbox) all scroll ~1.5 rows on the phone.
  - `party`: `← →` tap the side arrows (previous / next party): JP Confirm Party VIII → IX → VIII by key.
  - Global `← →` swipe sideways (400 px at `y` 1000): pan event maps; diagonal = `↑` then `←` (JP 盈月剣風帖 map, by key).
  - `PgUp/PgDn` run between `y` 240 and 940: from 1070 the press began on the Summon page's 1x summon button (not pressed on the real account; a 700 px drag isn't a tap, but no key should start on a spend button).
  - JP menus toured, look only (Lv 189 account): home, Chaldea Gate, Daily Quests (`quest_menu`, `PgDn`), support (`support`, 16 ms), Confirm Party (`party`), Formation (extra JP rows scroll), Party Setup (`party`), servant list (`PgDn`), Enhancement, Shop (no purchase), Present Box (nothing received, 0/99 selected after scrolling), Summon (no summon), event map + quest list (`quest_menu`), `Esc` closes the quest list. New `Jp/*-wide.png` references (not the support list: other players' names); offline scores match the live classes.
  - Not checked: the first key after FGO returns to the front was sometimes dropped (twice, `PgDn`); battles on the real account (none approved).
  - EN menus toured, look only: home, Chaldea Gate, Daily Quests, support, Confirm Party, Formation, Party Setup, Spirit Origin List, Support Setup, Enhancement, Servant Enhance, Summon (no summon), Shop (no purchase), Friends, event map + event quest list (`quest_menu`), Present Box (nothing received), My Room. New `-wide` reference images for each (not the friend list: other players' names). Offline template scores on them match the live classes; `storyskip` ≤ 0.58 inside its region.
- Left: dialogs (help pages, follow/friend request) and instrumented run with the new header template on Waydroid (the phone refuses the test APK install). (`#4` IME typing verified in S8 on FGO EN `Master Profile → Change Name` via focused Waydroid window.)

## S8 — Polish and release

**Do**
- Setup checklist and Home per [ui-design.md](ui-design.md) section 3.
- Settings.
- About/licenses.
- R8 release build signed with a local keystore (not committed).
- README screenshots.

**Done when:** the full manual test plan passes on both servers, and SPEC section 6 acceptance criteria 1–7 are met.

**Notes:**
- App UI ✅ 2026-11-03: `MainActivity` shows `MapperApp` (Home, Keys, Videos, Guide, Settings) instead of FGA's screens. Setup checklist, Home, a beginner Guide, Settings and Licenses per [ui-design.md](ui-design.md) §3 "Built" notes. FGA's main, onboarding and "More options" screens are deleted, and with them the YouTube/Discord/donate links and the storage-folder picker (recordings go through MediaStore).
  - Checked on Waydroid: wide (1920×1040, rail) and phone-sized portrait (`wm size 1080x2400`, `wm density 440`, bar) for Home, Guide, Settings, Licenses, timing, setup, Keys and Videos.
  - Phone (Xiaomi, Android 15, fresh install) 2026-11-05: every setup step from the app's own buttons (notifications dialog, Xiaomi's battery page, mic dialog, Accessibility → Downloaded apps → switch → Xiaomi's 8 s "Danger" dialog), Home in portrait and landscape, Start detection (hero turns to the flower shape), all tabs, "FGO EN" opens the game with the bubble. Fixes from it: setup text names "Downloaded apps" and the warning dialog; the service's Accessibility description is ours, not FGA's (it listed CN/TW/KR); key counts centred in Keys.
- Menu screens ✅ 2026-11-05 (the gaps the EN + JP phone tours found): new screens `menu_bar` (the open bar's CLOSE), `menu_list` (Formation / Enhancement titles), `support_setup` and `game_options` (titles, matched on a thresholded frame so the event backdrop doesn't count). Keys: global `M` opens / closes the bar; `1–7` find each bar icon by its label (JP has an eighth event icon); `1–4` menu rows; `←`/`→` support sets; Game Options scrolls in a strip right of the sliders, and its `Space` / `←` / `→` moved off them. Live on 16:9 Waydroid EN: `M` → `menu_bar`, `2` → Formation (`menu_list`), `2` → Support Setup, `→` set I → II, Game Options `PgDn`/`PgUp`/`Space`/`←`/`→` with every slider unchanged. Classifier instrumented test passes on Waydroid with the new EN + JP references. A miss now costs 35–41 ms on Waydroid (17 matches; budget 30). Not checked live: JP (offline scores only) and the phone (it locked).
- Keyboard cursor ✅ 2026-11-05 ([ADR-012](decisions.md)): `F3` shows a pointer ring, arrows move it 40 px (`Shift` 200), `Enter` taps under it, so screens without keys no longer need the mouse. Live on Waydroid EN: `F3` drew the ring at the centre, `→ → ↑` moved it, `Shift+←`×6 `Shift+↑`×3 put it on the Summon page's Close and `Enter` closed the page (`ENTER → cursor tap 160,80`).
- Keys-only run, Waydroid EN guest, 2026-11-05: no mouse or touch from home through `M` → Summon (`F3` cursor onto the 3-quartz 1x Summon, OK, `Space` through the animation), the result's Enhancement button, Servant Enhancement (pick Mash, Auto Select, Enhance, OK: Lv 1 → 28), Command Card Enhancement (servant, card, material panel; the guest has no Beast's Footprint so Enhance stops at "Insufficient materials"), Present Box, Fuyuki → quest list `2` → support `1` → party `Enter` → battle `Enter` / `1 2 3` to the win → results → the friend-request popup closed with the cursor on Close (no request sent). The cursor took 223 presses over 21 trips (about 11 per trip, pressing one at a time; a held arrow is faster). Fixes from it: `Backspace` (`DEL`) taps the top-left Close / Back / Return, the most common trip (5 of 21, about 15 presses each); `menu_list` scrolls in its row column, since the global swipe started left of the Enhancement list on Waydroid. Findings kept as they are: `Esc` closes the first-visit help popups; `Space` on the friend-request popup or the summon result opens a details page (harmless, `Esc` returns); with the cursor on, `Enter` is the cursor's, so party Start and battle Attack need `F3` off. Summon buttons and spend confirmations stay cursor-only on purpose (no default keys on spending). Not run yet: JP (Waydroid JP FGO 2.140.0 asks for update 2.140.5 before it connects).
  - Fixed in S8: shifted the global scroll column in `default.json` from `x` −1250 to −1160 from the right (`anchor: right`, 1046 px on 16:9), verified live scrolling EN & JP My Room while remaining clear of 20:9 Present Box Receive buttons.
  - Added notification **Turn off / Turn on** toggle (`MapperNotification` + Home button + `KeyRouterCore.enabled`) so the roaming overlay and key routing can be silenced from the shade without disabling the accessibility service, and verified mouse clicks/drags inside FGO (`WaydroidMouse` `persist.waydroid.fake_touch` check + API 34+ `onMotionEvent` fallback via `MouseTouchTracker`, dynamically scoped to active foreground FGO sessions + bounded wheel-scroll swipes).
- Settings, API < 31 theme & versioned defaults ✅ 2026-12-04:
  - Implemented all remaining Settings groups (`MapperPrefs`, `SettingsViewModel`, `SettingsScreen`): Overlay (bubble size 40–72 dp, idle opacity 25–100%, label size S/M/L, screen pill toggle), Hotkeys (`F1`/`F9`/`SCROLL_LOCK`/`F2` live capture), Detection (match threshold 0.70–0.95, Debug highlights with outward stroke padding so boxes don't occlude templates), Recording (720p/1080p/Native with software encoder 720p cap, 30/60 fps with 30 fps fallback, bitrate 4–20 Mbps, game audio w/ `RECORD_AUDIO` prompt), and Server (`Auto`/`EN`/`JP`).
  - Added `#2E3F8F` Chaldea Navy Material 3 fallback schemes (`Color.kt` + `Theme.kt`) for API < 31.
  - Added non-destructive versioned default keymap baseline merge in `KeymapStore` (`keymaps-bases/`), preserving user edits/deletions and emptied sections while propagating updated defaults (`KeymapStoreTest` + live Waydroid verify).
- Verification & release build ✅ 2026-12-04:
  - Signed R8 release build (`:app:assembleRelease` via local gitignored `app/fgautomata.keystore`) installed and smoke-tested on Waydroid (Setup → Home → Keys → Settings → FGO EN overlay with zero R8 issues; uninstalled after check).
  - Live FGO EN `2.95.0` & FGO JP `2.141.1` on Waydroid: fixed `quest_menu` classification with labels visible (`QUEST_CLOSE_SIMILARITY = 0.86` + `DEL` shifted to `[235, 134]` so both EN `Close` and JP `閉じる` stay unoccluded), first-key-after-refocus drop (`KeyRouter.refreshForeground()`), Home/notification `Turn off / Turn on` immediate sync, IME pass-through (`#4`), refocus (`#9`), live Settings toggles, `RecordingTest` (2/2), `ScreenClassifierTest` (1/1), and `F9` 11.6 s audio+video MP4 (`ffprobe`: H.264 + 48 kHz AAC). All JP screens (`menu_bar`, `menu_list`, `support_setup`, `My Room`, `game_options`, `quest_menu`, `support`, `party`, `story`, `battle`, `skill_confirm`, `servant_target`, `cards`, `result`) verified live.
  - Latency (`#11`, 50 unqueued `Z`/`X`/`C` battle target presses at 1.05 s spacing on Waydroid): pre-gesture dispatch latency min 1 ms, p50 31 ms, p95 110 ms (≤ 150 ms budget); full completion including FGA's 50 ms tap + 300 ms `clickWaitTime` is p50 405 ms, p95 533 ms (under faster 450 ms / 650 ms bursts, `clickWaitTime` + `FreshFrameGate` serialize behind queued taps as expected).
  - Android 15 (`api35` AVD): `ScreenClassifierTest` + `RecordingTest` passed 3/3 (single-projection capture & stop-mid-recording without `SecurityException`). `TapperService` dynamically scopes `FLAG_SEND_MOTION_EVENTS` + `InputDevice.SOURCE_MOUSE` exclusively to active foreground FGO (`MouseTouchTracker.shouldIntercept`), verified not claiming `SOURCE_MOUSE` outside FGO (`adb shell input mouse` injects with `deviceId=-1` and bypasses `AccessibilityInputFilter`; end-to-end physical mouse & scroll-wheel capture remains unverified without real API 34+ hardware).
- **Done & released (`v0.1.0`, 2026-12-10):**
  - **Physical Android 14 phone check (Xiaomi HyperOS `22101316I` + `scrcpy` UHID KVM):** verified API 34+ `onMotionEvent` mouse click fallback (`SOURCE_MOUSE`, `FLAG_SEND_MOTION_EVENTS` proven unnecessary and removed) and UHID keyboard interception in FGO EN (`F1`, `DEL`, `SPACE`, `SCROLL_LOCK`, `pre=1–3ms`). Fixed a real-device bug where synchronous `refreshForeground()` (`service.windows`) inside `KeyRouter.onKeyEvent()` could stall `500ms+` during app transitions and trip HyperOS's 4-strike `Filter DelayKey Times > 3` key-interception bypass; replaced with `ForegroundRecheckGate` (`:mapper`, JVM unit tested) + async `Handler.post` for both foreground rechecks and mouse-fallback sync (`Filter DelayKey Times` stayed `0`).
  - **Final Waydroid post-fix verification:** `am instrument` (`ScreenClassifierTest` + `RecordingTest`) passed **3/3 OK**; verified all 5 app tabs (`Home`, `Keys`, `Videos`, `Guide`, `Settings`), Home `Turn off / Turn on`, `F1` labels, `F3` keyboard cursor movement, `Scroll Lock` pause, off-FGO pass-through & fast refocus, bubble long-press toolbar + Edit mode key assignment (`SHIFT+9`) + atomic JSON save, and `F9` audio+video MP4 recording (`1280x692`, H.264 + AAC).
  - Left in `Later`: Waydroid Android 13 scroll wheel (host desktop wheel events don't reach Android 13 `onMotionEvent`) and physical-phone wheel scroll telemetry (already covered on API 34+ via `ACTION_SCROLL` unit tests in `MouseTouchTrackerTest`).

---

## Later (not v1)

- Waydroid Android 13 mouse-wheel scrolling (API 34+ `onMotionEvent` wheel-to-swipe translation is implemented for phones, not available on Waydroid Android 13).
- Gamepad support.
- Hiding the overlay from full-screen recordings.
- Upstreaming the key-mapping layer to FGA as an optional feature.
