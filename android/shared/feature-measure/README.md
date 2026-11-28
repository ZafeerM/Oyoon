# :shared:feature-measure

Android library (owned by the Android devs): the PD measurement screens. Launched by `apps/pd`
now and by the final `apps/oyoon` later. Root package `oyoon.feature.measure`.

## What it does now

- Front camera preview (CameraX). Each frame goes through `:shared:tracking` to a `FrameSample`,
  then through `:shared:core`'s `gate()`.
- Compose screen: status chip (green "Measuring…" when accepted, red with the reason when rejected,
  grey when no face), and live PD = median of the last 15 accepted frames. PD only changes on
  accepted frames.
- Logcat tag `OyoonFrame`: one line per frame with iris sizes, angles, brightness, gate result, PD.

## Layout

- `src/main/kotlin/MeasureActivity.kt`: permission, CameraX binding, landmarker lifecycle, UI state.
  It is not declared in this module's manifest. Each app declares it as its launcher (see
  `apps/pd/src/main/AndroidManifest.xml`).
- `src/main/kotlin/live/LiveMeasurer.kt`: gate state, live PD, Logcat line.
- `src/main/kotlin/ui/`: `MeasureScreen.kt` (screen), `MeasureUiState.kt`.
- `src/main/res/values/strings.xml`: chip, PD and debug texts.

Measurement, gating, filtering or fit logic belongs in `:shared:core`, not here.

## Debug tools (debug builds only)

- Text: delegate, per-frame ms, processed FPS; asked vs actual analysis resolution; iris A/B/mean px;
  yaw/pitch/roll and brightness.
- Bottom bar: analysis resolution (640×480 / 1280×720 / 1920×1080) and landmark index labels
  (468–477, 168, 234, 454). Changing resolution resets the gate history and PD.
- The face mesh with highlighted irises is drawn in all builds.

Some code is adapted from the MediaPipe samples (Apache 2.0). See
[../tracking/NOTICE.md](../tracking/NOTICE.md).
