# Capture & Recording

One design for every Android version: **one consent, one `MediaProjection`, one `VirtualDisplay`.** The GPU copies each frame to the detection buffer and, while recording, to the video encoder. See [ADR-004](decisions.md).

## 1. Why not FGA's approach

FGA creates its detection display and, for recording, a **second** `VirtualDisplay` on the same projection (`imaging/MediaProjectionRecording.kt`).
- On Android 14+, a second `createVirtualDisplay()` call, or reusing the consent Intent, throws `SecurityException` ([Android docs](https://developer.android.com/media/grow/media-projection)).
- A second consent doesn't help, because a new projection stops the old one.

So FGA's recording is not carried over. Its detection-capture code (`MediaProjectionScreenshotService`) is replaced by the pipeline below, which still hands FGA's `ScreenshotService` interface the same grayscale `Mat`s.

## 2. Pipeline

```
MediaProjection
   └─ createVirtualDisplay(W×H native, flags AUTO_MIRROR)  ← exactly once
        └─ Surface( SurfaceTexture(oesTex) )               ← GlThread owns EGL context
              onFrameAvailable → updateTexImage()
                 ├─ draw → EGLSurface(ImageReader.surface)  [detection, ~1280×720, ≤10 fps]
                 └─ draw → EGLSurface(encoder.inputSurface) [only while recording, every frame]
                            eglPresentationTimeANDROID(surfaceTexture.timestamp)
```

| Part | Details |
|---|---|
| `EglCore` | EGL14 display + GLES 2.0 context, `EGL_RECORDABLE_ANDROID` config (needed for encoder surfaces). Port the well-known Grafika `EglCore` / `WindowSurface` pattern (Apache-2.0). There's no library for this. |
| `FullFrameRect` | one external-OES shader that draws the texture with `SurfaceTexture.getTransformMatrix`, plus a viewport per target. Scaling to the detection size is free on the GPU. |
| Detection target | `ImageReader(w, h, RGBA_8888, 2)`, where `w×h` = FGA image size (game-area height 720). It draws **at most every 100 ms**; classifier pulls use `acquireLatestImage()`. If nothing new has been drawn, it returns `null`, which means "unchanged" (FGA semantics kept). |
| Encoder target | `MediaCodec` `video/avc`, `COLOR_FormatSurface`, `createInputSurface()`. While recording, it gets one frame per frame slot (frame pacing below). |
| Size changes | rotation, or single-app capture on 14+, via `MediaProjection.Callback.onCapturedContentResize(w,h)`: `virtualDisplay.resize(w,h,dpi)` and `surfaceTexture.setDefaultBufferSize(w,h)`. Detection recomputes the game area. A size change **during recording** is letterboxed into the fixed encoder size. The encoder is never recreated mid-file. |

**Detection pacing (S2):** `GlFanout` latches every SurfaceTexture frame (`updateTexImage`, or the display stalls) but draws to the ImageReader at most every 100 ms. A frame that arrives inside the window schedules one delayed draw, so the last frame of an animation always reaches detection. `CaptureFrames` (FGA's `ScreenshotService`) copies the newest `Image` to a `Mat` and converts it to grayscale, keeping FGA's "null image = unchanged screen" semantics.

**Frame pacing (S6):** a VirtualDisplay only produces frames when the screen changes, and up to 60 fps when it does. `GlFanout` therefore draws to the encoder on a fixed grid of slots, 1/fps apart from the recording's start: each slot draws the latest latched texture (letterboxed into the encoder size) and stamps it with the slot's time (`eglPresentationTimeANDROID`, `System.nanoTime` base, the same as the audio). A still screen records as a still video, not a timestamp gap (which some players handle badly), and a 60 fps screen costs the encoder no more than 30. Counts in the stop log: `frames` (slots drawn), `redrawn` (slots with no new screen frame), `dropped` (slots skipped because the GL thread was late, e.g. the encoder pushing back on swap).

## 3. Recorder

| Part | Details |
|---|---|
| Video | `MediaCodec` AVC, async callback mode. Defaults: 1080p (scaled down to fit, never up, aspect kept, rounded to the encoder's alignment), 30 fps, 8 Mbps (clamped to the encoder's range), I-frame every 2 s. **A software-only encoder** (an `OMX.google.*` / `c2.android.*` name, or `MediaCodecInfo.isSoftwareOnly` on 29+; Waydroid reports its `OMX.google` encoder as not software-only, and at 1080p it dropped over half the frames) **gets 720p**: Waydroid only has `OMX.google.h264.encoder` (spike S0-4). Options (720p / 1080p / native; 30 / 60 fps; bitrate) come with S8's settings. |
| Size check | before `configure`, `areSizeAndRateSupported` at the aligned size. Fall back 1080p → 720p, then fail with a toast. |
| Audio (API 29+) | `AudioRecord` with `AudioPlaybackCaptureConfiguration(projection).addMatchingUsage(USAGE_GAME).addMatchingUsage(USAGE_MEDIA)`, 48 kHz stereo PCM 16 → `MediaCodec` AAC-LC 128 kbps, on its own thread (sync codec). Timestamps count samples from the first read, on the `System.nanoTime` base. Needs `RECORD_AUDIO`, asked by the Recordings screen's Record button (an activity); `F9` and the toolbar never ask. Without it, below API 29, or if `AudioRecord` fails, it records video only and toasts why. If FGO opts out of capture, the track is silent (Android gives no error). |
| Mux | `MediaMuxer` MP4. A thread-safe `MuxerSink` (in `:mapper`, JVM-tested) starts the muxer once **both** tracks have been added (or only video, when audio is off or abandoned after a failure), and drops samples that arrive before start. It also drops video until the first key frame and asks the encoder for one when the muxer starts (the dropped early samples include the first one). Codec-config buffers are skipped; the format carries them. |
| File | `MediaStore.Video` insert with `IS_PENDING=1` → write → `IS_PENDING=0`. Path `Movies/FGO Mapper/FGO_<EN|JP>_<yyyyMMdd_HHmmss>.mp4`. API 24–28: `WRITE_EXTERNAL_STORAGE` and the legacy path. |
| Stop | detach the encoder target from `GlFanout` (frees its EGL surface), signal end of stream on the encoder, drain it (≤ 2 s), stop audio, stop the muxer, clear the pending flag, or delete the entry when nothing playable was written. If the projection stops, the same path runs from `onStop` → `onDestroy`, before GL and the projection are released. |

**Built (S6):** `record/Recording` (one recording: encoder, muxer, sink, audio), `record/AudioCapture`, `record/RecordingFile` (MediaStore entry or legacy file, plus the list query for the Recordings screen), `GlFanout.startEncoding/stopEncoding`; `MuxerSink` and `VideoGeometry` (fit and letterbox) in `:mapper`. `CaptureService` owns the current `Recording` on a single "Recorder" thread (start and stop block on codec setup and drain) and exposes `CaptureService.recording`. `toggleRecording` with capture off opens the consent activity with a record flag, so the recording starts on the one new projection once capture runs. Errors (a MediaStore insert that fails, an encoder error) log under `FgoMapper/Record` and toast.

## 4. Consent and service rules (all versions, required on 14+)

1. Ask consent with `createScreenCaptureIntent()` **each session**. Never store the Intent for reuse.
2. Start `CaptureService` with `startForeground(…, FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)` **after** consent and **before** `getMediaProjection()`.
3. Call `registerCallback(callback, handler)` **before** `createVirtualDisplay()`; this is required on 14+.
4. Call `createVirtualDisplay()` exactly once. Resize; never recreate.
5. When the user stops sharing (status-bar chip on 14+/15+), `onStop` → finish the file, release EGL, `stopSelf()`.

S2 implements 1–5 in `CaptureService` + `CaptureConsentActivity` (a transparent trampoline that hands the consent result straight to the service; the service is `START_NOT_STICKY` so the system never redelivers it). The notification's Stop action stops the service. FGA's `MediaProjectionScreenshotService` and `MediaProjectionRecording` are deleted; FGA's `ScreenshotServiceHolder` no longer creates a projection.

## 5. What ends up in the video

| User's choice (14+ dialog) | Recorded | Overlays in video |
|---|---|---|
| Entire screen (and all versions < 14) | everything | bubble and labels, **if visible** |
| A single app → FGO | FGO only | none |

The UI recommends single-app capture on 14+ when the user wants clean videos. Below 14, hide the labels (`F1`) before recording. Hiding the overlay from a full-screen capture is a non-goal.

## 6. Waydroid notes

- GLES on Waydroid runs on the host GPU through Mesa. External-OES textures and `EGL_RECORDABLE_ANDROID` must be checked in **spike S0-4**.
- The only AVC encoder is software (`OMX.google.h264.encoder`, spike S0-4), so Waydroid records at 720p (the software-only rule in §3). The stop log's `dropped` count shows whether 720p30 holds.

## 7. Tests

| Test | Kind |
|---|---|
| `MuxerSink` starts only after all tracks are added and drops early samples | JVM unit (fake codec buffers): `MuxerSinkTest` |
| record 10 s → file exists, `MediaMetadataRetriever` reports duration ≥ 9.5 s, has video track (+ audio when on) | instrumented: `RecordingTest` (needs capture running; see [waydroid-dev.md](waydroid-dev.md) §4) |
| classifier still answers during recording (classify call ≤ 30 ms) | manual (needs FGO on screen): `FgoMapper/Classify` times while recording |
| capture stopped mid-recording leaves a playable file | instrumented: `RecordingTest` stops the service, the same `onDestroy` path as `onStop` |
