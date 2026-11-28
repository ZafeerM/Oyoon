# :shared:feature-tryon

Android library (owned by the Android devs): the virtual try-on screens. Launched by `apps/tryon`
now and by the final `apps/oyoon` later. Root package `oyoon.feature.tryon`.

## What it does now

- `src/main/kotlin/TryOnActivity.kt`: a placeholder screen with a PD text field (typed in by hand,
  checked to be 40–80 mm). No camera yet.

## Next (guide S4-AND-1, S4-AND-2)

- Compose Canvas over the live camera preview, using `:shared:tracking`. Move the CameraX binding
  from `feature-measure` into `tracking` first. Do not copy it.
- Frame size on screen comes from the live iris scale (`mmPerPx` in `:shared:core`) and the frame's
  real width, not from the typed PD. The PD is for fit scoring (`fit/` in `:shared:core`).
- Catalogue client (Retrofit) for `GET /frames` and `GET /tolerance-bands`.

Maths (scale, fit scoring) belongs in `:shared:core`, not here.
