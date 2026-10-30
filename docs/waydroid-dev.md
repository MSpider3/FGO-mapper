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

Screen-capture consent can't be granted over adb. Tap **Start now** once in the system dialog each session.

## 4. Observing

```bash
adb logcat -s 'FgoMapper/*:V' AndroidRuntime:E                          # our logs + crashes
adb exec-out screencap -p > shot.png                                     # screenshot
adb shell dumpsys window | grep mCurrentFocus                            # what's in front
adb shell input keyevent KEYCODE_1                                       # NOTE: injected keys may bypass
                                                                         # accessibility filtering; test with
                                                                         # the real keyboard (spike S0-1)
adb shell 'pm list packages | grep aniplex'                              # installed servers
```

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
