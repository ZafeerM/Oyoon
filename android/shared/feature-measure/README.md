# :shared:feature-measure

Android library (owned by the Android devs): the PD measurement screens. Launched by `apps/pd`
now and by the final `apps/oyoon` later. Root package `oyoon.feature.measure`.

## What it does now

- Front camera preview (CameraX). Each frame goes through `:shared:tracking` to a `FrameSample`,
  then through `:shared:core`'s `gate()`.
- Full screen brightness while measuring, and a bright white halo around an oval face guide
  (`ui/FaceGuide.kt`). The oval is sized from the camera focal length for a face about 21 cm
  away; hints (centre, move closer, move back) use the measured distance and iris width. The
  preview shows the whole camera frame (FIT_CENTER).
- Compose screen: status chip (green "Measuring…" when accepted, red with the reason when rejected,
  grey when no face).
- PD scan (`ui/CapturePanel.kt`): "Start PD scan" button, then a 5 s hold with a countdown ring,
  then the final PD on a green card. `:shared:core`'s `PdCapture` decides when to lock and which
  PD (see `docs/decisions.md`). Sounds and a haptic tap come from `sound/Chimes.kt`; they are made
  in code, so there are no audio files. The live PD (median of the last 15 accepted frames) is
  only shown in the debug text.
- Logcat tag `OyoonFrame`: one line per frame with iris sizes (MediaPipe and visible edge), the
  iris width used for the scale and its source, angles, brightness, gate result, PD.

## Layout

- `src/main/kotlin/MeasureActivity.kt`: permission, CameraX binding, landmarker lifecycle, UI state.
  It is not declared in this module's manifest. Each app declares it as its launcher (see
  `apps/pd/src/main/AndroidManifest.xml`).
- `src/main/kotlin/live/LiveMeasurer.kt`: gate state, live PD, Logcat line.
- `src/main/kotlin/ui/`: `MeasureScreen.kt` (screen), `MeasureUiState.kt`, `FaceGuide.kt`,
  `CapturePanel.kt`.
- `src/main/kotlin/sound/Chimes.kt`: capture sounds.
- `src/main/res/values/strings.xml`: chip, PD and debug texts.

Measurement, gating, filtering or fit logic belongs in `:shared:core`, not here.

## Pipeline test on a photo (`src/androidTest/kotlin/PdPipelineTest.kt`)

Runs one JPEG face photo through the whole live path: EXIF rotation, rotate and mirror, MediaPipe,
`FrameSampler`, `:shared:core` maths, then `LiveMeasurer` (gate + live PD). Needs a phone or an
emulator, because MediaPipe does not run on the laptop JVM. No camera is needed.

1. Copy your photo to `src/androidTest/assets/frames/` (gitignored, so it is never committed) and
   set `FramePath` in the test to its name, for example `frames/face.jpg`.
2. Start the emulator or plug in the phone.
3. In Android Studio, click the gutter arrow next to `runFrameThroughPipeline` and pick **Debug**.
4. Read the steps in Logcat, tag `PdPipelineTest` (and `OyoonFrame` for the gate line).

One frame only, so the gate always rejects it as `UNSTABLE` (stability needs 15 frames) unless an
earlier check fails first. The per-frame PD is still logged. `checkCode` only compiles this test.

## Debug tools (debug builds only)

- Text: delegate, per-frame ms, processed FPS; time per stage (convert, MediaPipe, result, draw);
  GPU/CPU timing; asked vs actual analysis resolution; iris A/B/mean px; eye contrast and scale
  iris source; yaw/pitch/roll and brightness. Logcat `OyoonFrame` also gets a `timing` line.
- Bottom bar: analysis resolution (640×480 / 1280×720 / 1920×1080), landmark index labels
  (468–477, 168, 234, 454), overlay (Mesh / Irises / No overlay) and delegate (Auto / GPU / CPU;
  Auto times both again). Changing resolution or delegate resets the gate history and PD.
- The face mesh with highlighted irises is drawn in all builds.

Some code is adapted from the MediaPipe samples (Apache 2.0). See
[../tracking/NOTICE.md](../tracking/NOTICE.md).
