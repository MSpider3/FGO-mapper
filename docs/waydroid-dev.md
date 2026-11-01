# Waydroid Dev & Test Guide

## 1. Environment (as measured 2026-10-30)

| Item | Value |
|---|---|
| Waydroid | 1.6.3, LineageOS 20 = Android 13 (SDK 33), x86_64, GAPPS, unrooted |
| ARM translation | libndk_translation 0.2.3 (FGO is arm64-only and runs) |
| Display | 1920×1040, 180 dpi, landscape |
| FGO EN | `com.aniplex.fategrandorder.en` 2.94.2 |
| FGO JP | `com.aniplex.fategrandorder` 2.140.0 |
| adb | `192.168.240.112:5555` (check with `waydroid status`; `auto_adb = False`) |

## 2. Session recipes

```bash
waydroid session start &                                  # or open any Waydroid app from the desktop
adb connect 192.168.240.112:5555
waydroid app launch com.aniplex.fategrandorder.en         # opens a window → container stays unfrozen
waydroid session stop                                     # before shutdown / wiping
```

- **Freeze trap:** `suspend_action = freeze` freezes the container when no Waydroid window is open, and every adb command hangs. Keep a game window open, or run `waydroid show-full-ui`.
- **Mouse in FGO:** run `waydroid prop set persist.waydroid.fake_touch "com.aniplex.fategrandorder*"` (already set), then restart the game. Don't use a global `*`, because it breaks the cursor elsewhere. Clear it with `""`.
- **Root:** never install Magisk or similar. FGO detects root.

## 3. Install and enable the mapper

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
# Enable the accessibility service without the "restricted setting" UI block:
SVC=io.github.fgomapper.debug/io.github.fate_grand_automata.accessibility.TapperService   # confirm the name at S0
adb shell settings put secure enabled_accessibility_services $SVC
adb shell settings put secure accessibility_enabled 1
adb shell pm grant io.github.fgomapper.debug android.permission.POST_NOTIFICATIONS
```

Screen-capture consent can't be granted over adb, but a **debug** build lets adb open the dialog, and adb can tap its button:

```bash
adb shell am start -n io.github.fgomapper.debug/io.github.fgomapper.capture.CaptureConsentActivity
adb exec-out screencap -p > consent.png      # find "Start now" (Android 13: bottom-right of the dialog)
adb shell input tap <x> <y>                  # tap it; logcat shows "FgoMapper/Capture: capture started …"
# stop: the notification's Stop action, or F2 with FGO in front (debug key hook below: --es key F2)
```

In normal use `F2` (from FGO) or the main screen's service button asks for consent.

## 4. Observing

```bash
adb logcat -s 'FgoMapper/*:V' AndroidRuntime:E                          # our logs + crashes
adb exec-out screencap -p > shot.png                                     # screenshot
adb shell dumpsys window | grep mCurrentFocus                            # what's in front
adb shell input keyevent KEYCODE_1                                       # NOTE: never reaches the accessibility
                                                                         # key filter (spike S0-1); use the
                                                                         # debug key hook below
adb shell 'pm list packages | grep aniplex'                              # installed servers
```

### Debug key hook (debug builds only)

`adb shell input keyevent` never reaches `onKeyEvent`. The debug build has a receiver (`app/src/debug`, `DebugKeyReceiver`) that feeds a synthetic key DOWN + UP into `KeyRouter.onKeyEvent`, the same path a real key takes: gate (FGO foreground, IME, pause) → keymap → worker → classify → gesture. Senders need `android.permission.DUMP`, which only the adb shell has.

```bash
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key 1        # keymap chord spelling
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key ENTER
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key SHIFT+1
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --ei code 62      # KeyEvent code (SPACE)
adb logcat -s 'FgoMapper/DebugKey:V' 'FgoMapper/Key:V' 'FgoMapper/Classify:V' 'FgoMapper/Gesture:V' 'FgoMapper/Capture:V' AndroidRuntime:E
```

Holding a key: `--ei repeat N` sends the DOWN, then N repeat DOWNs (`repeatCount` 1..N, same `downTime`) every `--ei interval_ms M` (default 50), then the UP, all through `KeyRouter.onKeyEvent` on the main thread like a real held key:

```bash
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key PAGE_DOWN --ei repeat 60   # ~3 s hold
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key DPAD_DOWN --ei repeat 40 --ei interval_ms 75
```

While held, at most one swipe runs per 400 ms, and none while the previous one is still running (one `FgoMapper/Key: PAGE_DOWN → {…} screen=…` line per swipe: `{"ref":"support.list.swipe"}` on support, `{"swipe":…}` elsewhere); no swipe starts after the UP.

Fast typing: separate broadcasts arrive ~0.7 s apart, so `--es keys "1 2 3"` presses each chord in turn, `--ei gap_ms G` apart (default 80), for manual test #3:

```bash
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es keys "1 2 3" --ei gap_ms 60
```

After an instrumented run (`am instrument`) the accessibility service is left in "Crashed services" and keys log `ignored: … router=false`. Re-enable it:

```bash
adb shell settings delete secure enabled_accessibility_services
adb shell settings put secure enabled_accessibility_services io.github.fgomapper.debug/io.github.fate_grand_automata.accessibility.TapperService
```

`-p` is required: Android 8+ doesn't deliver implicit broadcasts to manifest receivers. Each press logs `FgoMapper/DebugKey: KEYCODE_1 consumed=true`, then `FgoMapper/Classify: screen=battle 12ms` and `FgoMapper/Key: 1 → {"ref":"battle.skill.A1"} screen=battle`.

### Overlay (S3)

The bubble and labels exist only while FGO is in front. `F1` (or a bubble tap) toggles the keycaps; with labels on, the worker re-classifies every 330 ms and logs each change of keycaps, in screen px:

```bash
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key F1
adb logcat -s 'FgoMapper/Overlay:V' 'FgoMapper/Classify:I' AndroidRuntime:E
# FgoMapper/Overlay: shown=true
# FgoMapper/Overlay: labels screen=battle keycaps=17 1@…,…, 2@…,…, …   (compare with a screencap)
adb shell dumpsys window windows | grep -A3 'Window{.*fgomapper'   # bubble + label layer (+ toolbar when open), ty=ACCESSIBILITY_OVERLAY
```

Overlay prefs (labels on/off, bubble position, server override) live in `shared_prefs/fgomapper_overlay.xml`.

### Keymaps and edit mode (S5)

User keymaps are `files/keymaps/en.json` and `jp.json` in the app's data folder; no file means the bundled default. Saves write `<name>.json.tmp` and rename it, so a leftover `.tmp` means a crash mid-save.

```bash
adb shell run-as io.github.fgomapper.debug ls -l files/keymaps/
adb shell run-as io.github.fgomapper.debug cat files/keymaps/en.json
adb shell run-as io.github.fgomapper.debug rm files/keymaps/en.json        # same as Reset (restart the service to reload)
adb logcat -s 'FgoMapper/Keymap:V' 'FgoMapper/Edit:V' 'FgoMapper/Key:V' AndroidRuntime:E
# FgoMapper/Keymap: loaded en custom=true
# FgoMapper/Keymap: saved /data/user/0/io.github.fgomapper.debug/files/keymaps/en.json: 41 bindings
# FgoMapper/Keymap: user keymap skipped, using the default: en.json: screens.battle.1: …   (corrupt file)
# FgoMapper/Edit: edit en screen=battle own=13 shown=17
# FgoMapper/Edit: add at px Location(x=…, y=…)
# FgoMapper/Edit: assign SHIFT+1 → {"tap":[…],"anchor":"left"} (px …)
# FgoMapper/Edit: move 1 → {"tap":[…],"anchor":"left"}
# FgoMapper/Edit: edit ended: saved 14 bindings on battle
```

Edit mode: long-press the bubble (`adb shell input swipe X Y X Y 1000` on it), tap Edit; the toolbar sits bottom-centre (Add, Undo, Done, Cancel). Key presses for assignment work through the debug key hook. A pushed file is read only at service start (`adb shell run-as … cp /sdcard/… files/keymaps/en.json`, then toggle the accessibility service).

### Recording (S6)

`F9` (or the toolbar's Record) toggles recording; with capture off it opens the consent dialog first. Game audio needs the microphone permission; without it the file is video-only and a toast says why.

```bash
adb shell pm grant io.github.fgomapper.debug android.permission.RECORD_AUDIO        # game audio (else video only)
adb shell am broadcast -a io.github.fgomapper.DEBUG_KEY -p io.github.fgomapper.debug --es key F9   # start / stop (FGO in front)
adb logcat -s 'FgoMapper/Record:V' 'FgoMapper/Capture:V' 'FgoMapper/Classify:I' AndroidRuntime:E
# FgoMapper/Record: recording started encoder=OMX.google.h264.encoder software=true 1280x692@30fps 8000kbps audio=on source=1920x1040 → FGO_EN_20261102_153012.mp4
# FgoMapper/Record: recording saved FGO_EN_20261102_153012.mp4 duration=300.0s frames=9000 redrawn=… dropped=… early-samples-dropped=…
adb shell ls -l '/sdcard/Movies/FGO Mapper/'
adb pull '/sdcard/Movies/FGO Mapper/FGO_EN_20261102_153012.mp4' /tmp/
ffprobe -v error -show_entries format=duration:stream=codec_type,codec_name,width,height,avg_frame_rate -of compact /tmp/FGO_EN_20261102_153012.mp4
```

`dropped` near 0 means the encoder keeps up; `redrawn` is high on still screens (expected). While recording, `FgoMapper/Classify` times should stay ≤ 30 ms. A file still being written is `IS_PENDING` and hidden from other apps (`ls` shows it as `.pending-…`).

Instrumented `RecordingTest` (10 s file; capture stopped mid-recording) needs capture running without a human: `adb shell appops set io.github.fgomapper.debug PROJECT_MEDIA allow` makes Android grant consent with no dialog (`appops set … PROJECT_MEDIA default` undoes it). Without it, the test skips unless you tap Start now within 20 s. It checks the audio track only when RECORD_AUDIO is granted, and deletes its files.

```bash
adb shell am instrument -w -r -e class io.github.fgomapper.record.RecordingTest io.github.fgomapper.debug.test/androidx.test.runner.AndroidJUnitRunner
```

### Instrumented tests

```bash
./gradlew :app:assembleDebug :app:assembleDebugAndroidTest
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell am instrument -w -r io.github.fgomapper.debug.test/androidx.test.runner.AndroidJUnitRunner   # expect "OK (1 test)"
adb logcat -s 'FgoMapper/ClassifyTest:V'            # per-image screen and time
```

- **Don't trust `./gradlew :app:connectedDebugAndroidTest` on Waydroid (AGP 9.4).** It reports "There were failing tests" even when its own report says 100 % passed and `am instrument` says OK. The cause is unknown (nothing in `--debug`).
- That task also **uninstalls the app** afterwards, which removes it from the enabled accessibility services. Re-run the `settings put secure enabled_accessibility_services …` line from section 3 afterwards.

## 5. Spikes (before S1)

| # | Question | How | Pass |
|---|---|---|---|
| S0-1 | Do Waydroid host-keyboard keys reach `onKeyEvent`? | a debug build logs every `onKeyEvent`; type on the real keyboard with FGO focused | log shows `KEYCODE_*` with source `KEYBOARD` |
| S0-2 | Does `dispatchGesture` tap register in FGO? | a debug button taps "Begin Data Update"/"Cancel" coordinates | the game reacts (the earlier `adb input tap` test passed) |
| S0-3 | Does game audio capture work? | 10 s recording with playback capture | the file has an audio track with sound; otherwise document the opt-out |
| S0-4 | Does the GL fan-out work on Waydroid's GLES? | minimal `SurfaceTexture` → ImageReader + encoder | both targets receive frames; `EGL_RECORDABLE_ANDROID` config found |

If S0-1 fails, follow ADR-002's fallback (host-side daemon) **before** continuing. That changes S1–S4.

## 6. New test accounts and playthrough capture

Use fresh **guest** accounts on both servers. Never use a real account.

1. Launch the game, then **Begin Data Update** (EN 1.01 GB, JP 1.39 GB).
2. Accept the terms, enter a name (**this tests IME pass-through**), then the prologue story and the tutorial battles (Mash). These cover `battle`, `cards` and `servant_target`.
3. Tutorial summon, then Fuyuki chapter 1+, a Free Quest with support selection (`support`), and results (`result`).
4. **Right after the tutorial, issue a transfer code:** My Room → Issue Transfer Number (EN), or データ連携 (JP). Store it in your password manager. Guest data lives only in `~/.local/share/waydroid/data`.

Capture each new screen type during the run:

```bash
adb exec-out screencap -p > docs/reference-images/En/battle/01.png    # En|Jp / <screen> / NN.png
```

Coverage target: ≥ 2 PNGs per screen per server, for every screen in [screen-detection.md](screen-detection.md) section 2, plus `other` samples (title, gacha, menus) to check for false positives.

## 7. Manual test plan (per release, both servers)

| # | Check | Pass |
|---|---|---|
| 1 | Labels toggle (`F1` and bubble tap) on battle, cards, target, story, result | every keycap within ±20 script px of its button; screen pill correct |
| 2 | Full 3-wave Free Quest with keys only | every bound key does its action; no wrong-screen taps |
| 3 | Fast presses: `1` `2` `3` quickly on the battle screen | three skills fire in order, or a target picker appears and the next key acts there |
| 4 | Name entry / any IME | typing works; mapper keys don't fire |
| 5 | `ScrollLock` pause | all keys pass through; bubble shows paused |
| 6 | `PgDn` on the support list | scrolls about one page, no fling overshoot |
| 7 | Record 5 min (`F9`) during play | MP4 plays with audio (or the documented no-audio toast); detection still works |
| 8 | Stop capture from the notification mid-recording | file saved and playable; bubble shows detection off |
| 9 | Alt-tab away from FGO (another Waydroid app) | bubble hidden; keys pass through |
| 10 | Keymap export → reset → import | same bindings as before |
| 11 | Latency: log `onKeyEvent`→gesture-complete over 50 presses | p95 ≤ 150 ms |
