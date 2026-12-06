# :shared:core

Pure Kotlin, **no Android dependencies** (owned by the Core devs). Only Kotlin + kotlinx.serialization.

Used by every app (through `:shared:tracking` and the `:shared:feature-*` modules) on the phone and by `:harness` on a laptop. Sources are in `src/main/kotlin/` (root package `oyoon.core`, so `model/` is `oyoon.core.model`):

- `model/`: data types, including the catalogue (`Catalogue.kt`: `CatalogueFrame` with its
  optional `modelUrl`, `Sprite`, `SpriteAnchors`, `ToleranceBand`)
- `geometry/`: points and distance helpers
- `capture/`: `PdCapture`, the Start → hold → final PD state machine (5 s steady hold, median
  rounded to 0.5 mm)
- `gate/`: validity gate
- `measure/`: iris scale and measurements. The scale uses the visible iris width found from
  pixel brightness (`Limbus.kt`) and falls back to MediaPipe's iris points. PD is corrected from near to far PD with the camera
  distance when the focal length is known (`Convergence.kt`). See `docs/decisions.md`
- `filter/`: One-Euro filter (`OneEuroFilter`)
- `fit/`: fit scoring and ranking (`Fit.kt`): PD check (lens + bridge minus user PD) and width
  check (frame width minus face width), rated Good / OK / Poor with the tolerance bands;
  placeholder bands are not rated
- `geometry/Vec3.kt`: 3D vectors and 3×3 rotations (`Mat3.fromMediaPipe` reads the head matrix)
- `tryon/`: drawing glasses on a turning head.
  - `HeadTracker` → `HeadFrame`: where the head is each frame (rotation from MediaPipe, position
    from the pupils, real-size scale kept steady while turned, fade from 30° to 45°), smoothed.
  - `placeSprite`: the flat picture as a plate in front of the eyes, as four projected corners.
  - `GlbReader` → `GlassesModel`: reads a `.glb` 3D model (no library). `ModelRenderer` turns,
    lights and sorts its triangles for the screen, with arms only on the side facing the camera.

## Build

Kotlin/JVM module (`org.jetbrains.kotlin.jvm`, bytecode target 17). No Android plugin, so `:shared:core`
cannot import Android classes by accident. Tests: `./gradlew :shared:core:test`.

Test fixtures: `src/test/kotlin/fixtures/SyntheticSnapshot.kt` builds the guide's worked example
(irises 50 px, iris centres 300 px apart) until QA publishes fixtures in `contracts/fixtures/`.
