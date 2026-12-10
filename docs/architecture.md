# Architecture

## 1. Big picture

```mermaid
flowchart TB
  subgraph A11y["TapperService (AccessibilityService, always on)"]
    KE[onKeyEvent] --> KR[KeyRouter]
    WE[onAccessibilityEvent<br/>window/package] --> FG[ForegroundTracker]
    KR --> GX[GestureExecutor<br/>dispatchGesture]
    OV[OverlayHost<br/>TYPE_ACCESSIBILITY_OVERLAY]
  end
  subgraph FGS["CaptureService (foreground, type mediaProjection)"]
    MP[MediaProjection] --> VD[ONE VirtualDisplay]
    VD --> GL[GlFanout<br/>SurfaceTexture → EGL]
    GL --> IR[ImageReader ~720p<br/>detection frames]
    GL -.recording.-> ENC[MediaCodec AVC<br/>input surface]
    AUD[AudioRecord<br/>playback capture] -.-> AAC[MediaCodec AAC]
    ENC --> MUX[MediaMuxer → MP4]
    AAC --> MUX
  end
  IR --> SC[ScreenClassifier<br/>FGA ImageMatcher]
  SC --> KR
  SC --> OV
  KR --> KM[(Keymap EN/JP JSON)]
  FG --> KR
  FG --> OV
```

There are two Android components, and each has a separate life:

| Component | Lives when | Responsible for |
|---|---|---|
| `TapperService` (FGA's, extended) | the user has enabled the accessibility service | keys, gestures, bubble and labels, foreground-app tracking |
| `CaptureService` (new, modelled on FGA's `ScriptRunnerService` FGS handling) | the user pressed **Start** or `F2` and gave capture consent | the projection, GL fan-out, detection frames, recording |

`TapperService` works without `CaptureService`. In that case the mapper runs in detection-off mode with the `global` keymap only ([SPEC](SPEC.md) section 4.7).

## 2. Modules (after S0)

| Module | Kind | Origin | Contents |
|---|---|---|---|
| `:libautomata` | pure Kotlin/JVM | FGA, **unchanged** | `Location`, `Region`, `Size`, `Scale`, `Transformer`, `GameAreaManager`, `ImageMatcher`, `ScreenshotManager`, `Swiper`, `Highlighter`, `Pattern` |
| `:scripts` | pure Kotlin/JVM | FGA, **trimmed** | `FgoGameAreaManager`, `locations/*` (all kept, for upstream merges), `Images.kt`, `enums/GameServerEnum.kt` (EN/JP only), the enums/models `locations/*` needs, `IScriptMessages`, `FgoAutomataApi`. `entrypoints/*`, `modules/*`, `supportSelection` and OCR deleted. |
| `:mapper` | pure Kotlin/JVM (`:app` depends on it; uses kotlinx-serialization-json's tree API; `api` dependency on `:scripts`, which brings `:libautomata`) | **new** | `Screen`, `KeyChord`, `Action`, `Keymap` + JSON codec + `resolve()`, `KeymapStore` (atomic file save, default fallback), `KeymapEdits` (`with`, `withScreen`, `EditPoints`), `RefResolver` (ref name → FGA `Location`), `ScreenClassifier` (on `ImageMatcher`), `fgaLocations` (FGA's location graph wired by hand), `FreshFrameGate` (stale-frame rule), `KeyRouterCore` (gating and queue logic, no Android), `MuxerSink` (recording track/start rules over a `Muxer` interface), `VideoGeometry` (recording size, letterbox) |
| `:prefs` | Android lib | FGA, **trimmed** | settings keys (flow-preferences) |
| `:app` | Android app | FGA + **new** `io.github.fgomapper.*` | services, GL capture, recorder, overlays, Compose UI, Hilt wiring |

**Why `:mapper` is pure JVM:** all decision logic can be unit-tested without a device. Android-specific pieces stay thin adapters in `:app`.

### Repo layout

```
/                       git root = FGA fork, remote `upstream` → FGA
├─ AGENTS.md CLAUDE.md README.md SPEC.md RESEARCH.md LICENSE
├─ docs/                this documentation + reference-images/{En,Jp}/<screen>/*.png
├─ libautomata/         FGA engine
├─ scripts/             FGA FGO knowledge (trimmed)
├─ mapper/              NEW: src/main/kotlin/io/github/fgomapper/mapper/…, src/test/…
├─ prefs/
└─ app/
   ├─ src/main/java/io/github/fate_grand_automata/…   FGA (trimmed)
   ├─ src/main/java/io/github/fgomapper/…             NEW
   │   ├─ input/      KeyRouter (Android adapter), GestureExecutor, ForegroundTracker, ImeWatcher,
   │   │              MapperWorker, ScreenDetector (FGA graph → ScreenClassifier + RefResolver)
   │   ├─ capture/    CaptureService, CaptureConsentActivity, GlFanout, EglCore, FullFrameRect (shader),
   │   │              CaptureFrames (FGA ScreenshotService over the detection ImageReader)
   │   ├─ record/     Recording (AVC + muxer), AudioCapture, RecordingFile (MediaStore); MuxerSink is in :mapper
   │   ├─ keymap/     KeymapRepository (user keymap files, StateFlow per server, SAF import/export)
   │   ├─ overlay/    OverlayHost (windows), OverlayState (shared flows), OverlayUi (Bubble, BubbleToolbar,
   │   │              LabelLayer), EditLayer + EditSession (edit mode)
   │   ├─ ui/         Compose screens: MapperApp (shell, S8), setup/, home/, keymaps/ (S5), recordings/ (S6), guide/, settings/, theme/
   │   └─ di/         Hilt modules
   └─ src/main/assets/{En,Jp}/  FGA templates      keymaps/default.json
```

## 3. Key path (hot path)

```mermaid
sequenceDiagram
  participant OS as Android input
  participant T as TapperService (main thread)
  participant W as MapperWorker (single thread)
  participant C as ScreenClassifier
  participant G as dispatchGesture
  OS->>T: onKeyEvent(DOWN, KEY_1)
  T->>T: gate: FGO foreground? IME hidden? not paused?<br/>key bound anywhere in active keymap?
  T-->>OS: return true (consumed)  [< 1 ms]
  T->>W: enqueue(KeyPress)
  W->>C: classify(latest fresh frame)
  C-->>W: Screen.BATTLE
  W->>W: keymap.resolve(BATTLE, KEY_1) → ref battle.skill.A1
  W->>G: tap(Transformer.toScreen(loc))
  G-->>W: onCompleted
  W->>W: mark frames stale for 250 ms (screen is animating)
```

- **The consume decision never waits for classification.** If the key is bound in *any* screen of the active keymap, it is consumed ([ADR-005](decisions.md)). A key bound only on other screens therefore does nothing on the current one. That's harmless in FGO, which has no keyboard text input outside the IME, and the IME case passes through.
- **The worker is single-threaded and FIFO.**
  - Queue depth is 4; extra presses are dropped with a log line.
  - A key repeat is dropped unless the worker is idle, so a held scroll key never queues swipes.
  - Each action waits for its gesture-completion callback before the next one runs.
- **Stale frames.** After any gesture, the worker waits for a frame captured at or after `gestureEnd + 250 ms`, until `gestureEnd + 600 ms`, before classifying (`FreshFrameGate`, polling the ImageReader every 20 ms). This stops a fast second key press from being read against the pre-tap screen. If no fresh frame arrives in time (for example the tap changed nothing, so the VirtualDisplay produced no frame), it uses the latest frame. Frame times are `Image.timestamp`, the SurfaceTexture's `System.nanoTime`-based capture time.
- **Detection off:** the screen is always `global`, so only global bindings apply.

## 4. Threads

| Thread | Work |
|---|---|
| main | accessibility callbacks, `onKeyEvent` gate, overlay Compose |
| `MapperWorker` (single-thread coroutine dispatcher) | classify, resolve, gesture dispatch, waiting for completion; while labels show, a 330 ms classify → keycaps loop between presses (never acts) |
| `GlThread` (HandlerThread) | EGL context, `SurfaceTexture.onFrameAvailable`, draws to ImageReader and encoder surfaces |
| `ImageReader` handler | none; frames are pulled on demand by the classifier (FGA style, `acquireLatestImage`) |
| `Recorder` (single-thread executor in `CaptureService`) | recording start and stop: codec setup, drain, muxer stop, MediaStore publish |
| codec threads (`RecordCodec` HandlerThread) | MediaCodec async callbacks → `MuxerSink` (synchronized) |
| `AudioCapture` thread | `AudioRecord.read` loop → AAC encoder |

## 5. State

| State | Owner | Persisted |
|---|---|---|
| active server (auto/EN/JP) | `ForegroundTracker`; the toolbar override in `OverlayState.server` | override: pref |
| keymaps | `KeymapRepository` (`:app`, Hilt singleton, one `StateFlow` per server) → `filesDir/keymaps/{en,jp}.json`; no file means `assets/keymaps/default.json` | file |
| labels visible, bubble position | `OverlayState` / `OverlayHost` → `SharedPreferences` `fgomapper_overlay` | pref |
| paused | `KeyRouterCore`, mirrored to `OverlayState.paused` | no |
| current screen | `ScreenClassifier` last result (StateFlow) | no |
| capture running, recording running | `CaptureService.running` / `.recording` (Compose `State` in its companion) | no |
| settings | `:prefs` | pref |

UI and overlays observe `StateFlow`s and never poll services.

## 6. Lifecycle

1. **App first run:** setup checklist ([ui-design.md](ui-design.md) section 3.1). Enable the accessibility service and grant notifications.
2. **FGO comes to the foreground** (`TYPE_WINDOW_STATE_CHANGED` with an FGO package):
   - Show the bubble.
   - Pick the server from the package.
   - Start the 330 ms label refresh loop only if labels are visible.
3. **Start detection** (`F2`, the FGA main-screen service button for now, later Home or a bubble tap while detection is off):
   - A transparent `CaptureConsentActivity` calls `createScreenCaptureIntent()`.
   - On `RESULT_OK`, start `CaptureService` in the foreground, then call `getMediaProjection`.
   - Register a `MediaProjection.Callback`.
   - Create the **single** VirtualDisplay.
4. **Start recording:** attach the encoder surface to `GlFanout` and start the muxer. Nothing is recreated.
5. **Stop recording:** detach the encoder, finish the muxer, and register the file in MediaStore.
6. **Projection stopped** by the user (status-bar chip on 14+, or the notification action), or by the system:
   - The `onStop` callback finishes recording if active.
   - Release GL, `stopSelf()`.
   - The bubble shows detection off.
7. **FGO leaves the foreground:**
   - Hide the bubble and labels.
   - All keys pass through.
   - Capture **keeps running**, so returning to the game needs no new consent.
   - The capture notification offers "Stop".
8. **Turn off / Turn on (`MapperNotification` and Home):**
   - `TapperService` keeps a silent persistent notification (`mapper_toggle` channel) while the service is active.
   - Tapping **Turn off** sets `KeyRouterCore.enabled = false`, removes all overlay windows (`shown = false`, exiting edit mode), passes all keys through (`consumed = false`), stops `CaptureService` if running, and updates the notification action to **Turn on**.
   - Tapping **Turn on** restores `enabled = true`, re-attaches the overlay if FGO is foreground, and switches the notification back to **Turn off**.
   - On Android 14+ (API 34+), `TapperService` dynamically claims `InputDevice.SOURCE_MOUSE` via `info.motionEventSources` (`setMouseFallbackEnabled`) only when FGO is foreground, active, unpaused, outside Edit mode, not typing in an IME, and not already covered by Waydroid's `persist.waydroid.fake_touch` (`MouseTouchTracker.shouldIntercept`). Primary clicks, drags, and vertical scroll-wheel ticks (`ACTION_SCROLL` bounded swipes) are translated into touch gestures via `MouseTouchTracker` + `GestureExecutor`, while apps outside FGO keep native mouse input. Also, off-FGO foreground rechecks (`ForegroundRecheckGate`) and mouse-fallback updates from `onKeyEvent` post asynchronously to the main handler so `onKeyEvent` never blocks on Binder IPC ([ADR-005](decisions.md)).

## 7. Permissions and manifest

| Item | Why |
|---|---|
| `BIND_ACCESSIBILITY_SERVICE` service + `tapper_service.xml` with `canPerformGestures`, `canRequestFilterKeyEvents`, `canRetrieveWindowContent`; flags `flagRequestFilterKeyEvents`, `flagRetrieveInteractiveWindows` (plus dynamic `motionEventSources = SOURCE_MOUSE` on API 34+ while active in FGO) | keys, gestures, IME detection, overlays, mouse-to-touch fallback |
| `FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_MEDIA_PROJECTION` | `CaptureService` (`foregroundServiceType="mediaProjection"`) |
| `POST_NOTIFICATIONS` (API 33+) | foreground-service notification |
| `RECORD_AUDIO` (optional, asked when enabling game audio) | `AudioPlaybackCaptureConfiguration` |
| `WRITE_EXTERNAL_STORAGE` `maxSdkVersion=28` | MediaStore writes on API 24–28 |
| `<queries>` for both FGO packages | detect installed servers, launch buttons |
| **Not used:** `SYSTEM_ALERT_WINDOW`, root, Shizuku | [ADR-003](decisions.md), [ADR-002](decisions.md) |

The service receives window events from **all** apps: FGA's `packageNames` filter in `onServiceConnected` is removed, because the mapper must see another app come forward to stop consuming keys. From those events and the window list it reads only package names (`ForegroundTracker`: the top application window's root node package); window content is read only while FGO is foreground, and only the window types and the focused node's `isEditable` flag (`ImeWatcher`), never text. Keys can't be limited by package, so the gate in `onKeyEvent` checks the foreground package itself.

## 8. Android version matrix

| Concern | API 24–28 | 29–32 | 33 (Waydroid) | 34+ |
|---|---|---|---|---|
| Swipe without fling (`continueStroke`) | 26+ ✔, 24–25 single stroke | ✔ | ✔ | ✔ |
| Game-audio capture | ✗ (video only) | ✔ | ✔ | ✔ |
| Notification permission | — | — | ask | ask |
| Consent token reuse | allowed (we don't rely on it) | allowed | allowed | **forbidden**: fresh consent per session |
| `createVirtualDisplay` per projection | 1 (by design) | 1 | 1 | **1 enforced** |
| Single-app capture choice | — | — | — | user may pick FGO only, so handle `onCapturedContentResize` |
| Sideloaded accessibility | ✔ | ✔ | "restricted setting": allow in App info (or adb on Waydroid) | same |

## 9. Failure handling

| Failure | Behaviour |
|---|---|
| Accessibility service disabled while running | bubble and labels gone; app Home shows a red setup card |
| Consent denied | detection-off mode; snackbar "Screen detection off: global keys only" |
| Projection stopped mid-recording | finish the MP4 (muxer `stop()` in `onStop`), toast "Recording saved" |
| Encoder can't be configured at the chosen size | fall back to 720p, then fail with a toast; detection unaffected |
| `dispatchGesture` cancelled or rejected | log, no retry (no automation), worker continues. A rejected dispatch (`false`) never calls back, so FGA's `AccessibilityGestures` resumes at once instead of waiting forever |
| Classifier exception | log, treat as `other`, continue |
| Keymap JSON invalid on import | reject the whole file with the error line; never partially apply |
