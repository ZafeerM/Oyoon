# Zafeer Mahmood: contribution log

Role: Group leader. _Fill in your main role._

## 2026-12-07: Try-on fit card can be collapsed

- PR: working branch → `Development`
- Changed: tapping the top row of the try-on fit card (name, price, rating) hides or shows the
  fit details; it starts open and keeps its state on rotation.
- Checked: `./gradlew checkCode` passed; try-on debug APK built and installed on the tablet. Not
  checked: tapping the card on the tablet.

## 2026-12-06: Render Blueprint for the API and database

- PR: working branch → `Development` → `main`
- Changed: `render.yaml` (free Postgres `oyoon-db` and Docker web service `oyoon-api`, secrets
  entered on Render), `DATABASE_URL` accepts Render's `postgres://` URLs, deploy steps in
  `server/README.md`.
- Checked: `pytest` 43 passed (2 new). Not checked in this change: the Render deploy itself
  (the Blueprint is applied on Render after merging to `main`).

## 2026-12-06: App icons; PD debug text on/off

- PR: working branch → `Development`
- Changed:
  - Launcher icons for both apps from the Oyoon logo: "LIVE PD" (PD app) and "TRY-ON" (try-on
    app) on a yellow pill, Oyoon purple background. Adaptive icons for Android 8+, square and
    round icons for Android 7.
  - PD app (debug builds): a "Debug info" button turns the debug text on and off (off at start);
    FPS removed from the debug text (still in Logcat).
- Checked: `./gradlew checkCode` passed; both APKs build. Not checked: icons and the debug
  button on a phone (tablet battery flat).

## 2026-12-06: Fit ratings shown with reasons; textured 3D models

- PR: working branch → `Development`
- Changed:
  - Fit rating: starting tolerance bands in `contracts/tolerance-bands.json` (were placeholders,
    so nothing was rated). The fit card shows the numbers, what they mean, why the rating, and a
    Good/OK range bar for PD and width. `CheckResult` carries its band.
  - 3D models: `GlbReader` reads vertex normals, `TEXCOORD_0` and one texture image;
    `ModelRenderer` shades per corner and passes texture coordinates; the try-on draws the
    texture in one `drawVertices` call. K032 model v2 rebuilt from the photos with real textures
    and rounded edges, uploaded as `model-v2.glb`.
  - Docs: model rules in `contracts/fixtures/README.md`, `feature-tryon` README, decisions.
- Checked: `./gradlew checkCode` passed (new reader and renderer tests); `pytest` 41 passed;
  on the Samsung tablet: fit card shows ratings, K032 draws with its textures. Not checked:
  Android 9 and older fallback (no device).

## 2026-12-06: Try-on glasses follow the head in 3D; 3D frame models

- PR: Development → main (branch `tryon` merged into `Development`)
- Changed:
  - Core: `HeadTracker` (3D rotation from MediaPipe's head matrix, size kept steady while turned,
    fade from 30° to 45°), `placeSprite` now projects a plate in 3D, `GlbReader` and
    `ModelRenderer` (read and draw `.glb` models with no library, arms shown per side),
    `Vec3` / `Mat3`. `PlacementSmoother` removed.
  - Server: `frame_models` table and migration `0003`, `model_url` in `GET /frames` (same one
    query), `POST /admin/frames/{id}/model` with `.glb` checks.
  - Try-on app: draws the 3D model or the warped picture, `ModelCache`, gold "3D" tag on frames
    with a model, face width only measured while facing, debug pose log.
  - First model: K032 from four ruler photos, uploaded to R2 for `f-sample-1`.
  - Docs: `openapi.yaml`, model rules in `contracts/fixtures/README.md`, READMEs, decision in
    `docs/decisions.md`.
- Checked: core tests passed; `./gradlew checkCode` passed; `pytest` 41 passed (was 30); model
  served from R2. Not checked: on a phone (tablet not connected), Postgres (migration run on
  SQLite only).

## 2026-12-05: Try-on app (App 2) with sprites, catalogue and fit rating

- PR: Development → main (branch `tryon` merged into `Development`)
- Changed:
  - Server: `frame_sprites` table and migration `0002` (pictures out of `frames`), one-join frame
    list with paging, sprite upload endpoint with picture and anchor checks, R2 or local storage,
    a `services/` layer, and a Database section in `server/README.md`.
  - Contracts: `openapi.yaml`, `sprites.json` and three drawn placeholder sprites; tolerance bands
    renamed to `pd` and `width` (still placeholders).
  - Core: catalogue types, `placeSprite` + `PlacementSmoother`, `OneEuroFilter`, fit rating and
    ranking.
  - Tracking: shared `FrontCamera` (moved out of `MeasureActivity`).
  - Try-on app: PD entry, live try-on with real-size glasses, frame picker, fit card, offline
    catalogue copy and lazy-loaded pictures.
  - Decision in `docs/decisions.md`.
- Checked: `pytest` 30 passed (was 9); `./gradlew checkCode` passed (27 new core tests). On the
  SM-T870 against the laptop server (`adb reverse`): catalogue and thumbnails load, glasses sit on
  the eyes and follow head tilt, PD and width values show, "not rated yet" with placeholder bands.
  Not checked: Postgres (no Docker here), real R2 uploads (no account keys yet), the Redmi.

## 2026-12-05: Low light, budget phone speed, halo and face guide

- PR: pending (branch `perf/frame-pipeline-guides`, built on `fix/iris-limbus-scale`)
- Changed: gate rejects frames with no visible iris edge (`NO_IRIS_EDGE`) so low light no longer
  pulls PD down; reused upright frame bitmaps instead of one new bitmap per frame; GPU/CPU timed
  once per phone (AUTO); per-stage timing and overlay/delegate switches in debug builds; full
  screen brightness, white halo and oval face guide with positioning hints. Decision in
  `docs/decisions.md`.
- Also: PD is now the far PD. The tester's 66 mm read 62 mm because the eyes turn inward when
  looking at the tablet about 20 cm away; the camera focal length (Camera2) gives the distance and
  `measureFrame` corrects near to far PD. Expected 62.0 to about 65.0 mm on the logged frames.
- Also: face guide sized from the camera focal length for about 21 cm, hints from measured
  distance and iris width, whole camera frame shown (FIT_CENTER), TOO_FAR raised to 24 px. The
  Redmi read about 59 mm at 44 cm (20 px irises) where the SM-T870 read 63 mm at 21 cm (27 px).
- Also: "Start PD scan" button, 5 s hold with a countdown ring, final PD locked on a green card,
  and soft sounds made in code (`Chimes`). `PdCapture` in `:shared:core` picks the final PD: the
  median of the last 5 s of accepted frames, outliers dropped, spread ≤ 1.5 mm, rounded to 0.5 mm.
  New `PdCaptureTest` (12 tests). Installed on the SM-T870; not yet tried with a face there, not
  installed on the Redmi (`INSTALL_FAILED_USER_RESTRICTED`).
- Checked: `./gradlew checkCode` passed (new `ConvergenceTest`); both `PdPipelineTest` tests passed
  on the SM-T870 (PD 62.3 mm, same landmarks as before; upright, sideways and repeated frames within
  0.25 mm; the test photo has no EXIF focal length, so it stays uncorrected). The app runs on the
  SM-T870 and logs a camera distance of about 40 cm. Not yet re-measured against the tester's 66 mm.
  Not run on the Redmi 12C.

## 2026-12-05: Iris scale from the visible iris edge

- PR: pending (branch `fix/iris-limbus-scale`)
- Changed: PD read 10–12 mm low because MediaPipe's iris edge points are about 16% wider than the
  visible iris. `FrameSampler` now copies pixel rows through each iris, and `:shared:core` finds
  the visible edge from brightness (`measure/Limbus.kt`) and uses it with 11.7 mm for the scale,
  falling back to MediaPipe's width when no clear edge is found. Gate unchanged. `OyoonFrame` and
  `PdPipelineTest` log both widths and the scale source. Decision in `docs/decisions.md`.
- Checked: `./gradlew checkCode` passed (new `LimbusTest`); `PdPipelineTest` on the SM-T870 with
  `zafeer1.jpeg`: PD 62.3 mm (was 55.1, machine 64). Not yet checked live on the camera.

## 2026-11-30: PD pipeline test on a photo

- PR: none (direct commit to `main`)
- Changed: `PdPipelineTest` in `shared/feature-measure/src/androidTest/` runs one JPEG face photo
  through the whole PD path (EXIF rotation, mirror, MediaPipe, `FrameSampler`, `:shared:core`,
  `LiveMeasurer`) and logs every step. `FaceLandmarkerHelper` gained `detectBitmap()` and a
  `delegates` list (tests use CPU on the emulator, where the GPU delegate fails at inference).
  Photos go in the gitignored `androidTest/assets/frames/`. `checkCode` now also compiles the test.
- Checked: `./gradlew checkCode` passed; `PdPipelineTest` passed on the API 37 emulator (CPU).
  Not run on a phone.

## 2026-11-28: Contributor logs

- PR: #4 (branch `docs/contributor-logs`)
- Changed: added `docs/contributors/` with one log per team member, and the rule in
  `CONTRIBUTING.md` and `AGENTS.md` that every PR adds an entry to its author's log.
- Checked: docs only, nothing to build.

## 2026-11-28: No AI credit in commits or PRs

- PR: #3 (branch `docs/no-ai-attribution`)
- Changed: rule in `AGENTS.md` and `CONTRIBUTING.md`: no AI co-author trailers in commits and no
  "Generated with" lines in PRs. `main` history rewritten to remove existing Claude trailers (files
  unchanged).
- Checked: rewritten `main` has the same file tree as before; `./gradlew checkCode` passed.

## 2026-11-28: Shared modules and two apps

- PR: #2 (branch `chore/android-shared-apps-layout`)
- Changed: `android/` split into `shared/` (`core`, `tracking`, `feature-measure`, `feature-tryon`)
  and `apps/` (`pd`, `tryon`; `oyoon` later). Added `./gradlew checkCode` (no APKs) and
  `./gradlew apks`. CI and docs updated.
- Checked: `checkCode`, `apks` and `:harness:run` passed locally; CI green. Not run on a phone.

## 2026-11-28: Contributing rules

- PR: none (direct commits)
- Changed: `CONTRIBUTING.md` (build, test and merge rules), `AGENTS.md` and `CLAUDE.md` pointing
  AI agents to it.
- Checked: docs only.

## 2026-11-08: Sprint 2 work

- PR: #1 (branch `Android-Work-11-Oct-26`)
- Changed:
  - Core: iris scale and PD (S2-CORE-1), validity gate (S2-CORE-2), Android CI workflow.
  - App: FrameSample per frame with gate and PD (S2-AND-1), live measurement screen (S2-AND-2).
  - Server: database tables and migrations (S2-BE-1), catalogue API and seed data (S2-BE-2).
  - QA: tracking checklist for the live screen (S2-QA-1).
- Checked: core tests and server tests (see the PR).

## 2026-10-10 to 2026-10-23: Sprint 1 setup

- PR: none (direct commits, then included in #1)
- Changed: Android Studio project, folder skeleton, MediaPipe face landmarking in the app, debug
  overlay (resolution, FPS, iris width), `:core` and `:harness` modules with the first test.
- Checked: app ran on a phone with the landmark overlay.
