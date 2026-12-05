# :shared:tracking

Android library (owned by the Android devs): turns front-camera frames into `:shared:core`
`FrameSample`s. Used by every app that tracks a face (measure and try-on).

- `src/main/kotlin/landmarker/FaceLandmarkerHelper.kt`: creates and runs MediaPipe Face Landmarker
  (`setNumFaces(1)`, `RunningMode.LIVE_STREAM`, `setOutputFacialTransformationMatrixes(true)`,
  GPU with CPU fallback).
- `src/main/kotlin/landmarker/FrameSampler.kt`: MediaPipe result to `FrameSample` (pixel landmarks,
  raw transformation matrix, face brightness, pixel rows through each iris). No maths beyond pixel
  conversion.
- `src/main/kotlin/ui/FaceOverlay.kt`: Compose face mesh with highlighted irises and debug labels.
- `src/main/assets/face_landmarker.task`: the model, committed so builds need no download step.
- `src/main/AndroidManifest.xml`: camera permission and front-camera feature, merged into each app.

Root package `oyoon.tracking`. Depends on `:shared:core` (exposed as `api`).

CameraX binding still lives in `feature-measure`'s `MeasureActivity`. Move it here as a reusable
class when try-on needs the live camera (S4-AND-1), instead of copying it.

Some code is adapted from the MediaPipe samples (Apache 2.0). See [NOTICE.md](NOTICE.md).
