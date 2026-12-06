# :shared:tracking

Android library (owned by the Android devs): turns front-camera frames into `:shared:core`
`FrameSample`s. Used by every app that tracks a face (measure and try-on).

- `src/main/kotlin/landmarker/FaceLandmarkerHelper.kt`: creates and runs MediaPipe Face Landmarker
  (`setNumFaces(1)`, `RunningMode.LIVE_STREAM`, `setOutputFacialTransformationMatrixes(true)`,
  GPU with CPU fallback). Draws each frame upright into a pool of 3 reused bitmaps and times each
  stage.
- `src/main/kotlin/landmarker/DelegateChooser.kt`: `DelegateMode` (AUTO / GPU / CPU). AUTO times GPU
  and CPU once per phone and saves the faster.
- `src/main/kotlin/landmarker/FrameSampler.kt`: MediaPipe result to `FrameSample` (pixel landmarks,
  raw transformation matrix, face brightness, pixel rows through each iris). No maths beyond pixel
  conversion.
- `src/main/kotlin/ui/FaceOverlay.kt`: Compose face mesh with highlighted irises and debug labels;
  `OverlayMode` (full / irises / off) and `PreviewMapping` (landmark to screen pixels).
- `src/main/assets/face_landmarker.task`: the model, committed so builds need no download step.
- `src/main/AndroidManifest.xml`: camera permission and front-camera feature, merged into each app.

Root package `oyoon.tracking`. Depends on `:shared:core` (exposed as `api`).

- `src/main/kotlin/camera/FrontCamera.kt`: front camera preview + RGBA analysis stream, shared by
  the measure and try-on screens; `AnalysisResolution` (640×480 / 1280×720 / 1920×1080) and
  `BoundCamera` (actual buffer size and focal length in pixels).
- `src/main/kotlin/camera/FocalLength.kt`: focal length in pixels from Camera2.

Some code is adapted from the MediaPipe samples (Apache 2.0). See [NOTICE.md](NOTICE.md).
