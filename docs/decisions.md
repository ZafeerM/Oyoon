# Decisions

Every decision, newest first, with its date and reason.

---

## 2026-12-06 — 3D models: photo textures and smooth shading (DECIDED)

**Question:** The first K032 model was flat colours with sharp, flat-shaded edges. It did not
look like the real frame (wrong arm colours, no ribs, no shine). How do we make it look real?

**Decision:**
- Models carry their real photos as **one texture atlas** (base-colour texture, float
  `TEXCOORD_0`), and **vertex normals** for smooth shading. `GlbReader` reads both.
- The renderer lights each corner on its own (rounded edges shade smoothly). Textured parts are
  multiplied by the light only (the photo has its own shine); plain parts keep their highlight.
- Android draws the whole model in **one `drawVertices` call** with a `BitmapShader`: the texture
  gets a white strip at the bottom and untextured triangles take their colour from it. Before
  Android 10 each triangle is one flat colour sampled from the texture.
- K032 v2: front textured from the front photo, arm outer face from the side photo (black ribs,
  red rim, hinge pins), red inner faces and edges, glossy black rim edges rounded by normals.
  1,831 triangles, 172 KB.

**Reason:** Real photos are the cheapest way to real colours and texture. One draw call keeps it
fast on low-end phones. No GPU library needed.

---

## 2026-12-06 — Fit rating: starting tolerance bands, reasons on the card (DECIDED)

**Question:** The try-on never showed Good / OK / Poor. Why, and what should it show?

**Cause:** Both rows in `contracts/tolerance-bands.json` were placeholders (all zero, source
`PLACEHOLDER`), and the app does not rate with placeholders, so every frame said "not rated yet".

**Decision:** Team starting values, to be confirmed by QA with fitted wearers:

| Check | Value | Good | OK | Reason |
|---|---|---|---|---|
| `pd` | frame PD (lens + bridge) − your PD | 0 to +6 mm | −2 to +10 mm | Each lens centre moves inward by half the value. Up to ~3 mm per eye is routine; up to 5 mm works with thicker lens edges. A frame PD smaller than yours puts your eyes outside the lens centres, so little is allowed. |
| `width` | frame total width − face width (landmarks 234–454) | −6 to +4 mm | −12 to +8 mm | The front should be about as wide as the face. A little narrower is fine; wider makes the arms bow out and the frame slide. |

The fit card now shows, for each check: the numbers behind it, what it means for the wearer, why
it got its rating, and a small bar with the Good and OK ranges and a tick at the user's value.

**Reason:** Opticians' rules of thumb, not a standard; written as the band `source` so they can
be replaced without an app update (the bands come from the server).

---

## 2026-12-06 — Try-on: glasses follow the head in 3D; optional 3D models (DECIDED)

**Question:** When the head turns, the glasses stayed where they were (placement stopped past
25° yaw), and a flat picture has no arms. How do we make them stay on the face and look natural?

**Decision:**

- **Head tracking in 3D** (`:shared:core`, `tryon/HeadTracker.kt`). Rotation comes from MediaPipe's
  head matrix, position from the pupil midpoint, both smoothed (One-Euro, rotation then
  re-orthonormalized). The glasses sit 12 mm in front of the eyes and 2 mm below the pupils, and
  are projected with perspective when the camera distance is known.
- **Size stays stable while turning.** The iris scale is only trusted while facing the camera
  (turn ≤ 15°). Turned further, the kept scale is adjusted by MediaPipe's head depth, so the
  glasses do not shrink when the iris looks narrower. Face width (for the rating) is also only
  measured while facing.
- **Fade:** fully shown up to 30° (yaw or nod, whichever is larger), fading to nothing at 45°,
  hidden past that.
- **Flat pictures** are drawn as a plate in 3D: its four corners are projected and the picture is
  warped onto them, so it narrows and tilts with the head.
- **3D models (optional per frame):** `.glb` files in R2, new table `frame_models` (migration
  `0003`, versioned like sprites), `model_url` in `GET /frames`, upload
  `POST /admin/frames/{id}/model` (glTF 2.0 binary with a mesh, at most 2 MB). The app reads the
  file itself (`GlbReader`, no 3D library) and draws it in software (`ModelRenderer`): faces
  turned away are skipped, triangles are lit and sorted far to near, and each arm fades in only
  on the side of the head turning toward the camera. Drawn with `Canvas.drawVertices` on
  Android 10+, one path per triangle below that. A model that fails to load or is refused falls
  back to the sprite. Frames with a model get a gold "3D" tag in the picker.
- **First model:** K032 (54□21-139), built from four photos with a ruler (front, two sides, top):
  front from the front photo, arms from the side photo, scaled to the printed sizes; full width
  141 mm is estimated from the photo.

**Reason:** MediaPipe already gives the head rotation every frame, so the glasses can follow it
with no new library. A software renderer keeps the app small and works on minSdk 24; models stay
small (about 1,000 triangles for K032).

**To check on phones:** the turn direction and sign of the head axes (debug builds log
`pose yaw=… xAxisZ=…` once a second); the 12 mm and 2 mm offsets; speed of the software
renderer on the Redmi 12C; whether the fade limits feel right. Migration `0003` only checked on
SQLite.

---

## 2026-12-05 — Try-on app: sprites in R2, frame_sprites table, real-size placement (DECIDED)

**Question:** How does App 2 (try-on) store glasses pictures and show them on the face?

**Decision:**

- **Database stays Postgres.** Product details stay in `frames`; pictures move to a new
  `frame_sprites` table (one row per version: `storage_key`, size, anchors, `is_current`), so a new
  picture never overwrites the old one and side views can be added later. Migration `0002` moves
  any existing `sprite_key` / `anchors`. MongoDB was not chosen: the data is small and relational,
  and Postgres JSONB already covers the free-form anchors.
- **Pictures in Cloudflare R2** (bucket `oyoon-sprites`, public read, S3-compatible, no egress fee).
  Without R2 settings the API serves `contracts/fixtures/sprites/` under `/sprites`, for local
  testing. Keys `frames/<id>/<view>-v<version>.png` are never reused, so phones cache them forever.
- **Anchors are fractions (0–1)** of the picture, so resizing never breaks them.
- **`GET /frames` keeps its response** and gains `limit` / `offset`. It reads frames and their
  current sprite in one join; no ORM lazy loading. Pictures are what is lazy-loaded, in the app.
- **Uploads:** `POST /admin/frames/{id}/sprites` with an admin key; PNG with transparency,
  1000–2000 px wide, at most 1 MB, valid anchors.
- **Placement is real size:** the sprite's full width is drawn as `total_width_mm` at the live
  iris scale, lens centres on the pupils (2 mm above, a starting value to tune), turned with the
  eye line, smoothed with a One-Euro filter.
- **Rating:** `pd` (frame PD = lens + bridge, minus user PD) and `width` (frame width minus face
  width). Bands with a `PLACEHOLDER` source are not rated; the app says "not rated yet".
- **PD is typed in** on the first screen for now; the PD app hands it over later.

**Reason:** Small, testable steps on the existing stack. Nothing in the app depends on where
pictures are hosted (only `SPRITE_BASE_URL` changes).

**To do:** real sprites and anchors for real frames (the three sprites are drawn placeholders);
QA fills in the `pd` and `width` bands with a source; tune `PUPIL_ABOVE_LENS_CENTRE_MM` on phones;
run migration `0002` on Postgres (only checked on SQLite: no Docker on the build laptop).

---

## 2026-12-05 — Final PD from a 5-second steady hold (DECIDED)

**Question:** The live PD changes on every frame. Which number do we give the user as their PD?

**Decision:** The user presses "Start PD scan". Then `PdCapture` (`:shared:core`, `capture/`)
runs:

- Aligning: wait for the first frame that passes every gate. Fail after 60 s with none.
- Holding: a 5 s countdown. Each accepted frame adds its far PD. A gap of more than 1.2 s with
  no accepted frame (the user moved) restarts the hold. Fail after 15 s of holding without a lock.
- Lock, from the PDs of the last 5 s: at least 8 frames; drop outliers further than
  max(3 × 1.4826 × MAD, 0.5 mm) from the median; the interquartile range of the rest must be
  ≤ 1.5 mm. The final PD is their median, rounded to 0.5 mm.

The screen shows the countdown ring, then the PD on a green card. Sounds are made in code
(`feature-measure/sound/Chimes.kt`, no audio files): two notes on Start, "bop bop bop" when the
hold starts, a soft tick each second, a three-note bell chime with a haptic tap on lock, and a
soft falling pair for "hold still" (at most every 4 s) and for failure.

**Reason:** The median of a steady window ignores single bad frames, and the spread limit stops a
moving face from locking. 0.5 mm steps match how PD is written on a prescription and do not
promise more than the ±3 mm we measure today.

---

## 2026-12-05 — Face guide sized by camera distance, TOO_FAR at 24 px (DECIDED)

**Question:** Same tester (PD 64 mm), both at 640×480: the SM-T870 read 63 mm, the Redmi 12C about
59 mm. Why, and how do we make low-end phones accurate without a reference card?

**Cause:** Distance. The oval was 50% of the screen width, which put the face at 21 cm on the
SM-T870 (27 px irises) but 44 cm on the Redmi (20 px irises), because lenses and preview crops
differ. At 20 px one pixel is 5% of the scale, about 3 mm of PD.

**Decision:**

- The oval is drawn the size a 130 mm wide face has at 21 cm on this phone, from the camera focal
  length (45–92% of the screen width; 75% if the focal length is unknown).
- Hints come from the measured camera distance and iris width: "Move closer" above 26 cm or below
  24 px, "Move back" below 17 cm, plus "Centre your face".
- The preview shows the whole camera frame (FIT_CENTER). FILL_CENTER cropped the sides on tall
  phone screens, so a face at 21 cm did not fit on screen. The halo covers the bars.
- Gate TOO_FAR: mean iris ≥ 24 px (was 20), so far frames never enter the PD.

**Reason:** Moving closer adds iris pixels without slowing the phone; a higher analysis resolution
costs low-end phones too much (the Redmi already spends 30–570 ms converting a 960×720 frame).
Not closer than about 17 cm: fixed-focus front cameras blur and the near-to-far correction grows.

**To check:** the Redmi at 21 cm with the same tester (expected about 38 px irises).

---

## 2026-12-05 — Report far PD: correct for the eyes turning inward (DECIDED)

**Question:** On the SM-T870 a tester with a measured PD of 66 mm read 61–63 mm (median 62.0 over
about 2,700 accepted frames at 1280×720). Why?

**Cause:** Not noise and not the iris edge: the visible iris width was steady (0.90–0.91 of
MediaPipe's, left and right eyes within 1%). The tester looks at the tablet about 20 cm away, so
both eyes turn inward and the pupils move towards the nose. A pupillometer measures the far PD
(eyes looking straight ahead). The app measured the near PD.

**Geometry:** each eye turns about a centre about 10.5 mm behind the pupil. Looking at the camera,
the pupil moves along the line from that centre to the camera, so in the image it sits where the
centre of rotation appears. The centres are the far PD apart but 10.5 mm deeper than the iris that
sets the scale, so far PD = measured PD × (D + 10.5) / D, with D the camera-to-iris distance.

**Decision:**

- `FrameSample.focalLengthPx`: the camera's focal length in analysis-image pixels, from Camera2
  (focal length mm, sensor size, active array, stream crop). D = focal px × 11.7 mm / iris px.
- `measureFrame` returns the far PD when D is known and between 8 cm and 1 m; otherwise the PD as
  seen (as before). `nearPdMm` keeps the uncorrected value; both and D are logged.

**Expected effect:** SM-T870 front camera: 2.61 mm lens, 3.59 mm wide sensor, 3264 px, so 930 px at
1280×720. The tester's visible iris was about 50 px, so D ≈ 22 cm and the factor is 1.048:
62.0 mm becomes about 65.0 mm (tester 66). The remaining ~1 mm is within the spread of real iris
sizes around 11.7 mm (one standard deviation is about 0.5 mm, about 4%), which only a per-person
reference (e.g. a card) could remove.

---

## 2026-12-05 — Low light, speed on budget phones, face guide (DECIDED)

**Questions:** Why does PD sometimes read low in poor light? Why do budget phones drop to
2–3 FPS? How do we get users to the right position and light?

**Decisions:**

- **NO_IRIS_EDGE gate reason.** In the SM-T870 log, frames with face brightness under 100 missed the
  visible iris edge 42–54% of the time (8% at normal light) and fell back to MediaPipe's iris
  width, which reads PD about 15% low. Those frames are now rejected (`NO_IRIS_EDGE`, checked
  last, only for frames that carry iris scans), so they never enter the PD median. Chip: "More
  light on your eyes". `GateConfig.requireIrisEdge` turns it off. Eye contrast (white of the eye
  minus iris luma) is logged to explain misses.
- **No new bitmap per frame.** Frames are drawn upright and mirrored into a pool of up to 3 reused
  bitmaps (freed when MediaPipe answers). Rotating inside MediaPipe (`setRotationDegrees`) was
  not used: it would change the coordinate frame of the landmarks and the head-pose matrix the
  gate reads. Landmarks are identical to before (checked with `PdPipelineTest`).
- **GPU or CPU per phone.** In `AUTO` mode the first run times 15 frames on each (after 5 warm-up
  frames) and saves the faster for the phone. Debug builds can force GPU or CPU.
- **Stage timing** in debug builds: convert, MediaPipe, result handling, overlay draw.
- **Overlay switch** in debug builds: full mesh / irises only / off.
- **Halo and face guide.** Screen brightness goes to full while measuring, and everything outside an
  oval face cut-out is a bright white halo that lights the face. The oval (50% of screen width)
  places the face at roughly 30–40 cm, which limits the PD drop from the eyes turning inward
  close up. Hints: centre, move closer, move back. The gate still decides what is measured.

**To tune with phone tests:** oval size (`FaceGuideGeometry.OVAL_WIDTH_FRACTION`) against the
TOO_FAR limit at 640×480, and whether the halo's reflection in the eye ever disturbs the edge finder
(it should sit inside the pupil area).

---

## 2026-12-05 — Iris scale from the visible iris edge (DECIDED)

**Question:** The app measured PD 10–12 mm too low for three people (55.1 mm against a machine
PD of 64 mm on one test photo). Why, and how do we fix it?

**Cause:** The iris centres from MediaPipe are accurate, but its iris edge points (469↔471,
474↔476) sit outside the visible iris. On the test photo they gave 53.9 px against a visible
iris of about 46–48 px, about 16% too wide. The scale is 11.7 mm ÷ iris px, so the scale and
the PD came out about 15% too small.

**Decision:**

- Keep 11.7 mm. It is the average *visible* iris diameter (limbus to limbus), so it must be
  paired with the visible width, not with MediaPipe's wider points.
- Find the visible width from brightness: `FrameSampler` copies 5 pixel rows through each iris
  centre; `:shared:core` (`measure/Limbus.kt`) finds the steepest dark-to-bright step on each side,
  between 0.6 and 1.1 MediaPipe radii from the centre, with sub-pixel refinement, and takes the
  median over the rows.
- A width is used only when most rows give an edge pair, the steps are clear (≥ 2 luma/px), the
  pair is centred, and the width is 70–100% of MediaPipe's. Both eyes found: their mean (unless
  they differ by more than 10%). One eye: that eye. Otherwise: MediaPipe's width as before.
- The gate still uses MediaPipe's widths (TOO_FAR, IRIS_MISMATCH, UNSTABLE are unchanged).

**Result:** test photo `zafeer1.jpeg` on the SM-T870: visible iris 47.4 / 48.1 px, PD 62.3 mm
(was 55.1 mm; machine 64 mm).

**Reason:** Fixes the cause instead of tuning a constant to three people. Accuracy is limited by
the pixels across the iris: at about 25 px (640×480 at arm's length) one pixel is about 4%, inside
the ±3 mm we have recorded so far. The source of each frame's scale is logged (`OyoonFrame`,
`scaleIris=...(LIMBUS_BOTH | LIMBUS_ONE | MEDIAPIPE)`) so we can see how often it falls back.

---

## 2026-11-08 — Backend stack details (S2-BE-1, S2-BE-2)

**Decisions:**

- **No object storage in docker-compose yet.** MinIO no longer publishes Docker images
  (`minio/minio` is gone from Docker Hub). Nothing in Sprint 2 uses storage, so compose runs only
  `api` and `postgres`. An S3-compatible store is chosen with the vendor-upload / worker task.
- **No worker service yet.** It is added with the sprite-pipeline task.
- **Frame sizes:** `lens_width_mm`, `bridge_mm`, `temple_length_mm` are integers (printed on the
  arm); `lens_height_mm` and `total_width_mm` are decimals (measured with a ruler).
- **`GET /frames` and `GET /frames/{id}` only return frames with `approved = true`.**
- **`sprite_url` = `SPRITE_BASE_URL` + `/` + `sprite_key`**, or null when there is no sprite.
- **Seeding is manual** (`python -m app.seed`), not run at container start, so fake or test data
  never lands in a database by accident. Migrations do run at start.
- **Placeholder data:** `contracts/fixtures/catalogue.json` holds 3 rows named "SAMPLE … replace
  with a real frame" and `contracts/tolerance-bands.json` 2 rows with source "PLACEHOLDER". QA and
  Backend replace them with 15–20 real frames and real bands.
- **Tests run on SQLite** (JSONB falls back to JSON), so they need no Docker; `docker compose up`
  is the Postgres check.

**Reason:** Keep Sprint 2 to what the tasks need, and avoid shipping an unmaintained image.

---

## 2026-11-08 — Validity gate start values and rules (S2-CORE-2)

**Decision:** `GateConfig` defaults (`android/shared/core/src/main/kotlin/gate/Gate.kt`):

| Check | Start limit | Source |
|---|---|---|
| Yaw | \|yaw\| ≤ 10° | Guide 4.2 |
| Pitch | \|pitch\| ≤ 10° | Guide 4.2 |
| Roll | \|roll\| ≤ 5° | Guide 4.2 |
| Too far | mean iris diameter ≥ 24 px (was 20, changed 2026-12-05) | Guide 4.2; see "Face guide sized by camera distance" |
| Iris mismatch | \|A − B\| / larger ≤ 10% | Guide 4.2; divisor chosen by team |
| Unstable | (max − min) / mean of mean iris diameter over last 15 frames ≤ 2% | Guide 4.2; formula chosen by team |
| Too dark | mean face luma ≥ 60 (0–255) | Team guess; guide gives no number |

Rules beyond the guide:

- Checks run in the order YAW, PITCH, ROLL, TOO_FAR, IRIS_MISMATCH, UNSTABLE, TOO_DARK; the first
  failure is reported.
- Every frame with a face adds its mean iris diameter to the stability history, including
  rejected ones, so head movement also breaks stability.
- Until 15 frames of history exist, frames are rejected as UNSTABLE (no PD from too little data).
- If a frame has no brightness value, the TOO_DARK check is skipped.
- Yaw/pitch/roll are computed in `:core` (`HeadPose.fromMatrix`) from the raw matrix, not in the
  app, so the formula is unit-tested.

**Reason:** Start values to get going, not from the literature. Final values come from QA's data
in Sprint 3 and replace this entry.

---

## 2026-10-11 — Camera analysis resolution (OPEN, measurements pending)

**Question:** Which CameraX analysis resolution to send to MediaPipe Face Landmarker.
A higher resolution gives more pixels across the iris (better scale precision) but lowers FPS.

**How to measure** (debug build, bottom bar):

1. Hold the phone at arm's length, face centred, even light.
2. Tap a resolution, wait ~5 s for the FPS to settle.
3. Write down the values from the top-left label: `fps`, `got` (actual size), iris `mean` px.
4. Repeat for each resolution.

Iris width = edge-to-edge distance between iris landmarks 469↔471 and 474↔476, in pixels of
the analysis image (not screen pixels). FPS = landmarker results finished per second.

| Phone model | Asked | Got | Delegate | FPS | Iris px (468) | Iris px (473) | Iris px (mean) |
|---|---|---|---|---|---|---|---|
| | 640×480 | | | | | | |
| | 1280×720 | | | | | | |
| | 1920×1080 | | | | | | |

**Decision:** _to fill in once measured._

**Reason:** _to fill in once measured._
