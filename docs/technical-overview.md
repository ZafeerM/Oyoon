# Oyoon — Complete Technical Overview

**An AI-powered personalised eyewear recommendation and virtual try-on system for Android**

BS Computer Science Final Year Project, FAST National University (Karachi Campus), session Fall 2026 to Spring 2027.
Team: Zafeer Mahmood (group leader), Muhammad Kumail, Muhammad Saad Qazi. Supervisor: Mr. Ubaid Aftab Chawala.

> **How to read this document.** It describes Oyoon as the complete system at the end of FYP-II
> (June 2027): every module built, integrated and evaluated. It covers every technical layer, from
> camera frames to the research analysis. Where a value comes from data the team collects or from a
> textbook (tolerance bands, tuned gate limits, filter settings, chosen landmark pairs, study results),
> this document gives the **mechanism** that produces the value and where it is recorded, not the
> number itself. Worked examples (such as "50 px iris → 0.234 mm/px") are arithmetic illustrations,
> not results.

---

## Contents

1. [What Oyoon is](#1-what-oyoon-is)
2. [Problem, motivation and research question](#2-problem-motivation-and-research-question)
3. [System architecture](#3-system-architecture)
4. [Repository layout and module rules](#4-repository-layout-and-module-rules)
5. [The shared contracts](#5-the-shared-contracts)
6. [Android app (`:app`)](#6-android-app-app)
7. [Core library (`:core`)](#7-core-library-core)
8. [Research harness (`:harness`) and analysis scripts](#8-research-harness-harness-and-analysis-scripts)
9. [Backend (`server/`)](#9-backend-server)
10. [Vendor sprite pipeline (`server/worker/`)](#10-vendor-sprite-pipeline-serverworker)
11. [Data stores](#11-data-stores)
12. [Research methodology](#12-research-methodology)
13. [Testing and quality assurance](#13-testing-and-quality-assurance)
14. [Privacy and security](#14-privacy-and-security)
15. [Build, run and deploy](#15-build-run-and-deploy)
16. [Engineering decisions](#16-engineering-decisions)
17. [Limitations and threats to validity](#17-limitations-and-threats-to-validity)
18. [Future work](#18-future-work)
19. [Project timeline](#19-project-timeline)
20. [References](#20-references)

---

## 1. What Oyoon is

Oyoon is a native Android application that:

1. **Measures the user's face in real millimetres** using only the front camera. It tracks 478 facial
   landmarks in real time with MediaPipe and uses the human iris as a natural ruler, so no calibration
   card, reference object or extra hardware is needed.
2. **Scores every eyeglass frame in a catalogue against those measurements.** Each frame is described
   in the ISO 8624 boxed system (lens width, bridge, temple length, total width). The comparison uses
   tolerance bands from published optical dispensing literature.
3. **Ranks the catalogue by fit and explains each result** in plain language, for example "Bridge is
   3 mm narrower than your nose bridge. It may pinch." Style filters (shape, material, colour, price)
   only hide rows; they never change the order.
4. **Lets the user try any frame on live** at its real physical size. The frame follows the head,
   switches between front and side views as the head turns, and hides behind the face where it
   naturally should. While the frame is on, an **as-worn** stage checks how it actually sits.
5. **Lets vendors list frames from three ordinary photographs** (front, left, right) plus the frame's
   printed sizes. A server-side pipeline removes the background, cleans the mask, finds anchor points
   and produces try-on sprites. A moderation step approves listings before they go live.
6. **Answers a research question** about its own foundations: how much do fit verdicts and catalogue
   rankings change when the assumed iris size (11.7 mm) is wrong for a particular person? The
   answer comes from re-scoring stored measurements across the clinical range of iris sizes.

Three deliverables come out of the project:

| Deliverable | Produced by |
|---|---|
| Android app with measurement, fit ranking, try-on and accounts | Procedure A (shopper) |
| Self-serve vendor onboarding pipeline with moderation | Procedure B (vendor) |
| Research paper: repeatability, on-device performance, iris-constant sensitivity | Procedure C (evaluation) |

---

## 2. Problem, motivation and research question

### 2.1 The problem

Buying glasses online asks the shopper a question a photograph cannot answer: **will this frame
actually fit my face?** In Pakistan, as in many markets, most retail has moved online but eyewear
largely has not, because of this question.

Existing virtual try-on systems, commercial and academic, mostly stop at **visualisation**. They
overlay a 2D or 3D frame on the detected face and scale it **proportionally in normalised landmark
space**, for example by making the frame width a fixed multiple of the detected interpupillary
distance in landmark units. No measurement in millimetres is ever taken. The preview can look
convincing while carrying no information about fit, pupillary distance or lens centration, which is
how mounted spectacle lenses are actually specified (ISO 21987 [19]).

The fit guidance that does exist is usually built on **face-shape categories** ("oval", "square"…).
These reduce continuous geometry to a few labels, are applied inconsistently and have not been
validated. A shopper may hear that a frame "suits an oval face", but not that its bridge is 3 mm
narrower than their own nose bridge.

### 2.2 What the literature provides and where the gap is

| Strand | State of the art | What is missing |
|---|---|---|
| Virtual try-on [1]–[4], [11], [12] | Real-time browser and mobile AR, markerless 3D placement, occlusion handling | Frames scaled for visual plausibility, not physical size; no fit assessment ([3] pursues real size but only to improve rendering) |
| Monocular facial measurement [5]–[7] | Smartphone PD apps can approach clinical pupilometers | Measurement is the end product; it never drives frame selection |
| Landmark detection and scale recovery [13]–[15] | 478-point mesh with iris landmarks; iris diameter as a fixed scale reference | The constant is an average; its error has never been propagated to decisions built on it |
| Ophthalmic standards [18]–[21] | ISO 8624 boxed system, ISO 21987 mounted lenses, dispensing tolerances | Not used in try-on or recommendation systems |
| Facial anthropometry [8]–[10] | Population studies (Indian, African, Pakistani) | Frame sizing assumptions transfer imperfectly between populations |

Try-on systems do not measure, measurement studies do not recommend, and the fit criteria that
would connect them go unused in this setting. Oyoon connects all three.

### 2.3 The scale assumption

Calibration-free measurement needs an object of known size in the image. Oyoon uses the **horizontal
iris diameter** ("white-to-white" corneal diameter) [14]. Clinical measurement reports a population
mean of about **11.71 mm** with a normal range of roughly **11.0 to 12.6 mm** [16]. The constant is
right on average and wrong for any particular person, and that error flows into every millimetre value
the system produces.

### 2.4 The research question

> Given that calibration-free measurement depends on an assumed population constant, **how sensitive
> are frame-fit verdicts and catalogue rankings to that assumption**, and across what range of the
> constant can a recommendation still be trusted enough to show a user?

Because Oyoon stores measurements as **pixel geometry** rather than millimetres, every captured
measurement can be re-scored under any iris value without recapturing anyone. Section 12 describes
the analysis.

### 2.5 Aims and objectives

1. Measure pupillary distance, bridge width, temple width and face width with only the front camera,
   using the iris as scale.
2. Compare measurements against ISO 8624 frame specifications using published dispensing tolerances.
3. Measure only from frames where head pose, iris visibility, distance, lighting and tracking
   stability are reliable (the **validity gate**).
4. Rank the catalogue by fit, explain every recommendation per dimension, and allow style and budget
   filtering that never changes the ranking.
5. Evaluate how a chosen frame sits on the face during try-on (**as-worn refinement**).
6. Provide a live, real-size try-on with occlusion and smooth tracking.
7. Let vendors add frames from three ordinary photographs, converted automatically into try-on sprites.
8. Sweep the iris constant across its clinical range and quantify how verdicts and rankings change.

### 2.6 Scope

**In scope:** native Android app (shopper and vendor roles), on-device vision and fit engine,
FastAPI backend, PostgreSQL/MongoDB/object storage, vendor sprite pipeline with moderation, user
accounts with saved measurements and try-on history, research harness and analysis, research paper.

**Deliberately out of scope:**

- Manufacturing eyewear, prescriptions or eye tests.
- Payments and order fulfilment. The catalogue is a working demonstration, not a live store.
- iOS or web clients.
- Matching frame colours to skin or eye colour: phone cameras are not colour-calibrated.
- Style in the fit score: style cannot be traced to a physical measurement. It is a filter only.
- Collecting a Pakistani facial-measurement dataset: possible with this pipeline, but future work.

---

## 3. System architecture

### 3.1 Three tiers

Oyoon is a three-tier client–server system. **Computer vision runs on the phone; the server holds
shared data and builds sprites.**

```mermaid
flowchart LR
    subgraph Phone["Android phone (android/)"]
        direction TB
        CAM["CameraX<br/>Preview + ImageAnalysis"] --> MP["MediaPipe Face Landmarker<br/>478 landmarks + transform matrix"]
        MP --> FS["FrameSampler<br/>pixels, matrix, brightness"]
        FS --> CORE[":core (pure Kotlin)<br/>gate · measure · One-Euro · fit · try-on · as-worn"]
        CORE --> UI["Jetpack Compose screens<br/>Canvas try-on renderer"]
        ROOM[("Room cache<br/>catalogue, bands")] <--> UI
        SNAP[("Snapshot JSON<br/>pixel geometry only")]
        CORE --> SNAP
    end
    subgraph Server["Server (server/)"]
        direction TB
        API["FastAPI<br/>catalogue · bands · accounts · uploads · moderation"]
        WORKER["Sprite worker<br/>rembg · SAM · OpenCV"]
        PG[("PostgreSQL")]
        MDB[("MongoDB")]
        OBJ[("S3-compatible<br/>object storage")]
        API <--> PG
        API <--> MDB
        API <--> OBJ
        WORKER <--> PG
        WORKER <--> OBJ
    end
    UI <-- "HTTPS / JSON (contracts/openapi.yaml)" --> API
    subgraph Laptop["Research laptop"]
        H[":harness<br/>same :core code"] --> CSV["sweep.csv"] --> PY["Python analysis<br/>pandas · SciPy · Matplotlib"]
    end
    SNAP -. "exported by participant code" .-> H
```

| Layer | On the device | On the server |
|---|---|---|
| **Presentation** | Kotlin + Jetpack Compose app with shopper, vendor and moderator screens | — |
| **Application** | Camera capture, landmark tracking, head pose, validity gate, iris scale, measurements, smoothing, fit scoring and ranking, 2D try-on rendering, as-worn checks | FastAPI: catalogue, frame specs, tolerance bands, accounts, saved measurements, try-on history, vendor submissions, moderation. Worker: background removal and sprite generation |
| **Data** | Room cache (catalogue and bands offline), app-private snapshot files | PostgreSQL (structured), MongoDB (flexible and high-volume), S3-compatible object storage (photos and sprites) |

**Why fit scoring runs on the phone:** the scoring and ranking code lives in `:core` (Kotlin). The
server is Python and cannot run it, and running it on the device keeps face data on the device. The
server supplies the catalogue and tolerance bands; the phone ranks.

### 3.2 Shopper flow (Procedure A)

```mermaid
sequenceDiagram
    actor U as Shopper
    participant App as :app
    participant Core as :core
    participant API as FastAPI
    U->>App: Open camera
    loop every camera frame
        App->>App: CameraX frame → rotate + mirror → MediaPipe (async)
        App->>Core: FrameSample (landmarks px, matrix, brightness)
        Core-->>App: gate() → Accepted / Rejected(reason)
        App-->>U: Status chip + smoothed live values
    end
    U->>App: Press Measure
    App->>Core: 30 accepted FrameSamples → Snapshot
    Core-->>App: measure() → median PD, bridge, face width, temple width
    App->>API: GET /frames, GET /tolerance-bands (cached in Room)
    App->>Core: rank(measurements, catalogue, bands)
    Core-->>App: FitResults (3 checks each, verdicts, sentences, borderline flags)
    App-->>U: Ranked list (filters hide rows only)
    U->>App: Tap a frame → Try on
    loop every camera frame
        App->>Core: placeSprite() + PlacementSmoother, asWorn()
        App-->>U: Real-size sprite on face + as-worn panel
    end
    App->>API: POST measurements / try-on session (signed-in users)
```

### 3.3 Vendor flow (Procedure B)

```mermaid
flowchart TD
    V["Vendor uploads front, left, right photos<br/>+ frame sizes (A, B, DBL, temple, total width), style fields, price"] --> API["POST /vendor/submissions"]
    API --> CHK{"JPEG/PNG?<br/>size limit?<br/>fields valid?"}
    CHK -- no --> ERR["422 with reason"]
    CHK -- yes --> STORE["Photos → object storage submissions/{id}/<br/>vendor_submissions row + jobs row (queued)"]
    STORE --> RET["Return id immediately"]
    STORE --> W["Worker claims job (FOR UPDATE SKIP LOCKED)"]
    W --> BG["Background removal: rembg (U²-Net) → SAM fallback"]
    BG --> CLEAN["OpenCV: threshold alpha, open/close, keep large components, crop"]
    CLEAN --> ANCH["Anchors + px_per_mm per view"]
    ANCH --> SAVE["sprites/{frame_id}/front|left|right .png + .json"]
    SAVE --> MOD{"Moderation review"}
    MOD -- approve --> LIVE["frames.approved = true → appears in GET /frames"]
    MOD -- reject --> NOTE["Vendor notified with reason → edit and resubmit"]
    NOTE --> V
```

### 3.4 Evaluation flow (Procedure C)

```mermaid
flowchart LR
    S1["Study 1: Repeatability<br/>participants × sessions × captures"] --> T["Tables and figures<br/>for the paper"]
    S2["Study 2: On-device performance<br/>FPS, latency, thermal per device"] --> T
    S3["Study 3: Iris-constant sensitivity<br/>11.0 → 12.6 mm sweep, τ, RBO, verdict flips"] --> T
    T --> CONF["Confidence shown in the app<br/>(borderline '?' chips)"]
```

### 3.5 Technology stack

| Layer | Technology | Role |
|---|---|---|
| Client platform | Kotlin, Jetpack Compose (Material 3) | Native Android app and UI |
| Camera | CameraX (`camera-camera2`, `camera-lifecycle`, `camera-view`) | Preview and analysis streams |
| Face tracking | MediaPipe Tasks Vision, Face Landmarker | 478 landmarks, iris points, facial transformation matrix |
| Try-on rendering | Compose `Canvas` | 2D sprite overlay with transforms, shadow, occlusion clipping |
| Client infrastructure | Hilt, Room, Retrofit (kotlinx-serialization converter), Coroutines/Flow | DI, offline cache, networking, concurrency |
| Domain logic | Pure Kotlin/JVM module `:core` | Gate, measurement, filtering, fit scoring, try-on placement, as-worn |
| Backend API | FastAPI (Python), Pydantic, SQLAlchemy 2, Alembic | REST API, schemas, ORM, migrations |
| Relational DB | PostgreSQL 17 | Users, catalogue, tolerance bands, submissions, jobs |
| Document DB | MongoDB | Measurement records, try-on session logs, flexible frame metadata |
| Object storage | S3-compatible store | Vendor photos, generated sprites |
| Asset pipeline | rembg (U²-Net [25]), Segment Anything [26], OpenCV | Background removal and sprite generation |
| Research | Kotlin JVM harness, pandas, SciPy, Matplotlib | Iris sweep and reported figures |
| Testing | JUnit 5 (`kotlin-test-junit5`, Jupiter params), pytest + FastAPI `TestClient` | Domain logic and API verification |
| Build and DevOps | Gradle (Kotlin DSL, version catalogue), GitHub Actions, Docker Compose | Builds, CI, reproducible backend |

**Android toolchain versions** (from `android/gradle/libs.versions.toml` and the wrapper): Gradle
9.8.1, Android Gradle Plugin 9.4.1, Kotlin 2.2.10, `compileSdk`/`targetSdk` 37, `minSdk` 24, JVM
bytecode target 17, CameraX 1.6.2, MediaPipe Tasks Vision 1.1.0, Compose BOM 2026.09.00,
JUnit 5.14.4.

---

## 4. Repository layout and module rules

One GitHub repository holds everything. Phone code and server code are separate builds that share
**only** the files in `contracts/`.

```text
Oyoon/
├── .github/workflows/
│   ├── android.yml            # runs when android/** changes
│   └── server.yml             # runs when server/** changes
├── android/                   # open this folder in Android Studio
│   ├── settings.gradle.kts    # include(":app", ":core", ":harness")
│   ├── build.gradle.kts       # plugin declarations (apply false)
│   ├── gradle/libs.versions.toml
│   ├── app/                   # Android app (Android role)
│   │   ├── src/main/AndroidManifest.xml
│   │   ├── src/main/assets/face_landmarker.task      # model, stored uncompressed
│   │   ├── src/main/assets/sprites/<id>/front.json   # local sample sprites
│   │   ├── src/main/res/                             # strings, drawables, network config
│   │   └── src/main/kotlin/
│   │       ├── MainActivity.kt
│   │       ├── landmarker/    # FaceLandmarkerHelper, FrameSampler
│   │       ├── live/          # LiveMeasurer, CaptureSession, TryOnTracker, AsWornTracker
│   │       ├── tryon/         # TryOnSprite, SpriteLoader, side-view selection
│   │       ├── data/          # Retrofit API, Room DAOs, repositories
│   │       ├── di/            # Hilt modules
│   │       └── ui/            # screens, overlays, ImageToScreen, UI state
│   ├── core/                  # pure Kotlin, no Android (Core role)
│   │   └── src/{main,test}/kotlin/
│   │       ├── model/         # FrameSample, Snapshot, Measurements, FrameSpec, SpriteAnchors, Landmarks, FitResult
│   │       ├── geometry/      # Point2, distance, HeadPose
│   │       ├── gate/          # GateConfig, GateState, gate()
│   │       ├── measure/       # iris scale, measureFrame, measure, median
│   │       ├── filter/        # OneEuroFilter
│   │       ├── fit/           # ToleranceBands, score, rank
│   │       ├── tryon/         # placeSprite, PlacementSmoother
│   │       ├── asworn/        # as-worn checks
│   │       └── fixtures/      # (test only) SyntheticSnapshot
│   └── harness/               # laptop CLI (Core role)
│       └── src/main/kotlin/Main.kt
├── server/                    # open in VS Code / PyCharm
│   ├── app/
│   │   ├── main.py            # FastAPI app, routers, /health
│   │   ├── config.py          # settings from environment
│   │   ├── seed.py            # loads contracts/ fixtures (manual)
│   │   ├── api/               # catalogue, auth, me, vendor, moderation routers
│   │   ├── models/            # tables.py (SQLAlchemy), schemas.py (Pydantic)
│   │   ├── db/                # session.py (Postgres), mongo.py
│   │   └── storage/           # S3 client, urls.py (sprite_url)
│   ├── worker/                # sprite pipeline service
│   ├── migrations/            # Alembic env + versions/
│   ├── tests/                 # pytest
│   ├── alembic.ini, pytest.ini, requirements.txt
│   ├── Dockerfile, .dockerignore, start.sh
│   └── docker-compose.yml
├── contracts/                 # owned by QA; the only shared files
│   ├── openapi.yaml
│   ├── snapshot.schema.json
│   ├── tolerance-bands.json
│   └── fixtures/              # catalogue.json, snapshots/, photos/, photos/hard/
├── research/                  # Python analysis (not part of any build)
│   ├── data/snapshots/        # anonymised snapshot JSONs (participant codes only)
│   ├── scripts/
│   └── results/
└── docs/
    ├── decisions.md           # every decision with date and reason
    ├── test-plan.md
    └── tracking-checklist.md
```

### 4.1 Gradle modules and dependency rules

```mermaid
flowchart LR
    app[":app<br/>Android application"] --> core[":core<br/>Kotlin/JVM library"]
    harness[":harness<br/>Kotlin/JVM CLI (application)"] --> core
    core --> kt["Kotlin stdlib<br/>+ kotlinx.serialization"]
```

- `:core` applies only `org.jetbrains.kotlin.jvm` (and the serialization plugin). With no Android
  plugin it **cannot** import Android classes by accident. Bytecode target is JVM 17. Tests run on
  the JUnit Platform.
- `:app` uses AGP's built-in Kotlin plus the Compose compiler plugin and depends on `:core`.
- `:harness` uses the `application` plugin with `mainClass = "oyoon.harness.MainKt"` and depends on
  `:core`.
- **The app and the harness run the same `:core` code**, so the numbers in the paper come from the
  exact logic the app runs.
- Source folders sit directly under `src/main/kotlin/` (for example `core/src/main/kotlin/gate/`),
  while the package names carry the root: `oyoon.core.gate`, `oyoon.app.ui`, `oyoon.harness`.

### 4.2 Working rules

- `main` always builds and runs; nobody pushes to it directly.
- One branch per ticket, named after it (for example `s2-core-1-iris-scale`); pull requests are one
  ticket each and start with the ticket ID.
- Every new `:core` function ships with at least one unit test in the same pull request.
- Magic numbers (thresholds, landmark indices) live in one config object (`GateConfig`, `Landmarks`,
  `TryOnConfig`, `SmoothingConfig`), never scattered.
- Every decision (landmark pair, threshold, tolerance, design choice) goes into `docs/decisions.md`
  with its date and reason. The report is written from this file.
- **Definition of done:** merged through a pull request, CI green, reviewed by someone from a
  different role, and the ticket's "Done when" statement verified by QA.
- Changing anything in `contracts/` needs approval from one person in each affected role.

---

## 5. The shared contracts

The phone and the server are built separately and agree only through three contracts. Sprints 1–4
built every module **alone against these contracts and fixtures**; Sprint 5 connected them.

### 5.1 Contract 1 — Frame specification (server → phone)

The API sends snake_case JSON; `:core` holds the same data as camelCase Kotlin classes.

```json
{
  "id": "f-0007",
  "name": "Classic Round",
  "lens_width_mm": 49,
  "lens_height_mm": 42.0,
  "bridge_mm": 21,
  "temple_length_mm": 145,
  "total_width_mm": 132.0,
  "shape": "round",
  "material": "metal",
  "colour": "gold",
  "price_rs": 4500,
  "sprite_url": "https://<storage>/sprites/f-0007/front.png",
  "anchors": { "bridge_x": 412, "bridge_y": 96, "left_hinge_x": 8, "left_hinge_y": 80,
               "right_hinge_x": 816, "right_hinge_y": 80, "px_per_mm": 6.25 },
  "sprites": {
    "front": { "url": "…/front.png", "anchors": { "…": "…" } },
    "left":  { "url": "…/left.png",  "anchors": { "…": "…" } },
    "right": { "url": "…/right.png", "anchors": { "…": "…" } }
  }
}
```

(The example values are illustrative.) `sprite_url` and `anchors` describe the front sprite;
`sprites` adds the side views.

| ISO 8624 term | Field | Source |
|---|---|---|
| Boxed lens width **A** | `lens_width_mm` (integer) | Printed on the arm, e.g. the 52 in `52□18-140` |
| Boxed lens height **B** | `lens_height_mm` (decimal) | Measured with a ruler |
| Distance between lenses **DBL** | `bridge_mm` (integer) | Printed on the arm, e.g. the 18 |
| Temple (arm) length | `temple_length_mm` (integer) | Printed on the arm, e.g. the 140 |
| Total front width (hinge to hinge) | `total_width_mm` (decimal) | Measured with a ruler; **sets the try-on size** |

In `:core`:

```kotlin
data class FrameSpec(
    val id: String, val name: String,
    val lensWidthMm: Double, val lensHeightMm: Double, val bridgeMm: Double,
    val templeLengthMm: Double, val totalWidthMm: Double,   // > 0, checked in init
    val shape: String, val material: String, val colour: String, val priceRs: Int,
)

data class SpriteAnchors(                 // in sprite-image pixels
    val bridgeX: Double, val bridgeY: Double,        // point that sits on the nose
    val leftHingeX: Double, val leftHingeY: Double,  // leftmost frame pixel
    val rightHingeX: Double, val rightHingeY: Double,// rightmost frame pixel
) { val hingeSpanPx get() = rightHingeX - leftHingeX } // must be > 0, checked in init
```

### 5.2 Contract 2 — Snapshot (what the phone saves after Measure)

A snapshot stores **pixel geometry, never images and never millimetres**. That is what lets the
harness re-score any capture under any iris size.

```kotlin
data class Point2(val x: Double, val y: Double)

data class FrameSample(
    val imageWidth: Int,                  // upright analysis image, after rotation
    val imageHeight: Int,
    val landmarksPx: Map<Int, Point2>,    // landmark index → pixel position
    val transformMatrix: FloatArray?,     // MediaPipe facial transformation matrix, 16 floats, column-major
    val brightness: Double?,              // mean face luma 0–255
)

data class Snapshot(
    val schemaVersion: Int = 1,
    val participantCode: String?,         // "P03" in the study; never a real name
    val session: Int?,                    // 1, 2, 3 in the repeatability study
    val device: String,                   // Build.MODEL
    val capturedAt: String,               // ISO-8601
    val frames: List<FrameSample>,        // the ~30 accepted frames
)
```

- `FrameSample` overrides `equals`/`hashCode` so the `FloatArray` matrix compares **by content**, not
  by reference.
- `FrameSample.fromNormalized(normalized, w, h, …)` builds a sample from MediaPipe's 0–1 coordinates:
  `xPx = x · w`, `yPx = y · h`. **Distances are only ever taken in pixels**, because on a non-square
  image the normalised x and y units differ.
- Saved snapshots keep only the landmark indices the measurements use (irises, PD, bridge, temple,
  face width, nose bridge) plus the face-oval loop.
- `contracts/snapshot.schema.json` (JSON Schema) defines the file format, and QA validates every
  exported snapshot against it.

### 5.3 Contract 3 — The core functions

This is the line between "camera world" and "maths world". Android code calls only these functions
and never does maths itself beyond pixel conversion.

```kotlin
fun gate(sample: FrameSample, cfg: GateConfig, state: GateState): GateResult   // Accepted | Rejected(reason)
fun measureFrame(sample: FrameSample, irisMm: Double = 11.7): Measurements
fun measure(snapshot: Snapshot, irisMm: Double = 11.7): Measurements           // median over frames
fun score(m: Measurements, frame: FrameSpec, bands: ToleranceBands): FitResult
fun rank(m: Measurements, catalogue: List<FrameSpec>, bands: ToleranceBands): List<FitResult>
fun placeSprite(sample: FrameSample, spec: FrameSpec, anchors: SpriteAnchors,
                pdMm: Double?, cfg: TryOnConfig): Placement
fun asWorn(sample: FrameSample, spec: FrameSpec, placement: Placement, m: Measurements): AsWornResult

data class Measurements(val pdMm: Double, val bridgeMm: Double,
                        val faceWidthMm: Double, val templeWidthMm: Double)
```

### 5.4 Other contract files

| File | Content |
|---|---|
| `contracts/openapi.yaml` | Exported from FastAPI's `/openapi.json`; the Android Retrofit models are checked against it |
| `contracts/tolerance-bands.json` | One row per fit check: `check`, `good_min_mm`, `good_max_mm`, `ok_min_mm`, `ok_max_mm`, `source` (book and page). Values come from the dispensing texts [20], [21]. A rule the books give no number for is marked `"missing"` and raised with the supervisor, never invented |
| `contracts/fixtures/catalogue.json` | Seed catalogue of real frames: sizes read off borrowed frames, total width measured with a ruler, front and both side photos taken |
| `contracts/fixtures/snapshots/` | Synthetic and real (anonymised) snapshots used by tests on both sides and by the harness |
| `contracts/fixtures/photos/hard/` | Photos the basic pipeline fails on; the test set for the SAM fallback |

---

## 6. Android app (`:app`)

### 6.1 Manifest, permissions and build

- Permissions: `CAMERA` (requested at runtime) and `INTERNET`. Feature: `android.hardware.camera.front`.
- `applicationId` and namespace `oyoon.app`; `minSdk 24`, `targetSdk`/`compileSdk 37`; Java/Kotlin 17.
- `androidResources.noCompress += "task"`: MediaPipe loads the model straight from assets, so it must
  stay uncompressed.
- Debug builds (`FLAG_DEBUGGABLE`) enable developer tools; release builds hide them.
- Network security config: cleartext HTTP is allowed **only** for the development server address in
  the debug build; release uses HTTPS only.

### 6.2 Camera pipeline

```mermaid
flowchart LR
    A["CameraX ImageAnalysis<br/>RGBA_8888, KEEP_ONLY_LATEST"] --> B["Copy plane into reused Bitmap<br/>(toBitmap() if rows are padded)"]
    B --> C["Matrix: postRotate(rotationDegrees)<br/>+ postScale(-1, 1) for front camera"]
    C --> D["Upright, mirrored Bitmap → MPImage"]
    D --> E["FaceLandmarker.detectAsync(image, uptimeMillis)"]
    E --> F["Result listener (MediaPipe thread)<br/>ResultBundle"]
```

- **Use cases:** `Preview` (to a `PreviewView`) and `ImageAnalysis`, bound to
  `CameraSelector.DEFAULT_FRONT_CAMERA`. Both use **the same `AspectRatioStrategy`**, so they show the
  same field of view and overlays line up with the preview.
- **Analysis resolution:** a `ResolutionSelector` with a `ResolutionStrategy` bound size and
  `FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER`. The bound size is in display orientation, so width and
  height swap in portrait. Debug builds offer 640×480, 1280×720 and 1920×1080. The production
  resolution is the highest one that stays smooth (around 20 FPS or more) on mid-range phones, since
  more iris pixels mean a less noisy scale. The measured FPS and iris pixel width for each resolution
  are recorded in `docs/decisions.md`.
- **Threading:** one single-thread executor creates, runs and closes the landmarker (required for the
  GPU delegate) and runs the analyzer. Results arrive on MediaPipe's result thread. Compose state is
  written only on the main thread (`runOnUiThread`); values shared across threads are `@Volatile`.
- **Lifecycle:** the landmarker is set up in `onResume` and closed in `onPause`. Changing resolution
  rebinds the use cases and resets the gate history and the live PD, because iris pixel sizes change.

### 6.3 MediaPipe Face Landmarker

`FaceLandmarkerHelper` configures:

| Option | Value |
|---|---|
| Model | `face_landmarker.task` (478 landmarks: 0–467 mesh, 468–477 irises) |
| `runningMode` | `LIVE_STREAM`, with result and error listeners |
| `numFaces` | 1 |
| `outputFacialTransformationMatrixes` | `true` (needed for head pose) |
| `outputFaceBlendshapes` | `false` |
| Delegate | GPU, with automatic **CPU fallback** if GPU initialisation fails (for example on devices or emulators without OpenGL ES 3.1) |

Each result becomes a `ResultBundle(result, inferenceTimeMs, inputImageWidth, inputImageHeight,
inputImage)`, delivered to a `LandmarkerListener` with `onResults`, `onEmpty` and `onError`.

### 6.4 From MediaPipe result to `FrameSample`

`FrameSampler.from(bundle)` does only what `:core` cannot do without Android:

1. Takes the first face and rejects results with fewer than 478 landmarks.
2. Converts landmarks to image pixels with `FrameSample.fromNormalized`, using the **upright image**
   width and height (after rotation).
3. Copies the raw 16-float transformation matrix.
4. Computes **face brightness**: mean luma `0.299R + 0.587G + 0.114B`, sampled on a 32 × 32 grid
   over the landmarks' bounding box.

Samples without a transformation matrix are dropped, because the gate needs it.

### 6.5 Live measurement

`LiveMeasurer` (result thread only) runs every sample through `gate()`. It keeps the last
`stabilityFrames` (15) **accepted** samples in a window, and the live PD is
`measure(Snapshot(window)).pdMm`, a median. The PD changes only on accepted frames; while frames are
rejected, the last good value stays on screen, dimmed. Every frame writes one Logcat line under the
tag `OyoonFrame` (image size, iris A/B px, yaw/pitch/roll, brightness, gate result, live PD).

Live values on screen pass through One-Euro filters (Section 7.6), one filter per displayed value.

**Status chip:**

| Gate state | Chip |
|---|---|
| Accepted | green "Measuring…" |
| No face | grey "Looking for your face" |
| `YAW` | red "Turn to face the camera" |
| `PITCH` | red "Keep your head level" |
| `ROLL` | red "Don't tilt your head" |
| `TOO_FAR` | red "Move closer" |
| `IRIS_MISMATCH` | red "Keep both eyes visible" |
| `UNSTABLE` | red "Hold still" |
| `TOO_DARK` | red "Find more light" |

### 6.6 Capture (the Measure button)

1. On **Measure**, a `CaptureSession` collects accepted `FrameSample`s until it has **30**, showing a
   progress ring. After **15 seconds** without enough frames it stops with a friendly message that
   names the most frequent rejection reason.
2. It builds a `Snapshot` (device model, timestamp, and the participant code and session number when
   study mode is on) and writes it as JSON to the app's private files folder.
3. `measure(snapshot)` produces the four median values shown on the Results screen.
4. Study mode adds a participant-code field (`P01`, `P02`…), a session number and a **Share** button
   that sends the snapshot JSON through the Android share sheet, so QA can collect captures on a
   laptop.
5. Signed-in users can save the measurement to their account (Section 9.3). Only the millimetre
   values, the iris constant used and the capture metadata are uploaded, never images.

### 6.7 Screens and navigation

```mermaid
flowchart TD
    SPLASH["Launch"] --> AUTH{"Signed in?"}
    AUTH -- no --> LOGIN["Sign in / Register<br/>(or continue as guest)"]
    AUTH -- yes --> HOME
    LOGIN --> HOME["Home"]
    HOME --> MEASURE["Measure (live camera)"]
    MEASURE --> RESULTS["Results<br/>PD · bridge · face width · temple width"]
    RESULTS --> RANKED["Recommended frames<br/>ranked list, Good/OK/Poor chips, '?' when borderline<br/>filters: shape · material · colour · price"]
    RANKED --> DETAIL["Frame detail<br/>per-check reasons and sizes"]
    DETAIL --> TRYON["Try-on (live)<br/>real-size sprite + as-worn panel"]
    HOME --> HISTORY["My measurements and try-on history"]
    HOME --> VENDOR["Vendor dashboard"]
    VENDOR --> SUBMIT["New listing<br/>3 photos + sizes + style + price"]
    VENDOR --> STATUS["Submission status<br/>queued · processing · in review · approved · rejected (with reason)"]
    HOME --> MODQ["Moderation queue (moderator role)"]
```

- **Results** shows the four measurements with the note "measured with an 11.7 mm iris reference".
- **Recommended frames** lists every catalogue frame in `rank()` order. Each row carries three chips
  (lens centring, bridge, overall width) coloured Good/OK/Poor; a chip shows **"?"** when that check is
  borderline. Filters only hide rows; the order never changes.
- **Frame detail** shows each check's difference in millimetres and its sentence.
- **Try-on** opens on the tapped frame and can swipe between frames in rank order.
- If the server is unreachable, screens fall back to the Room cache and show a clear offline message;
  with no cache, they explain how to reconnect.

### 6.8 Try-on renderer

The maths is in `:core` (Section 7.8); the app keeps per-frame state and draws.

- **`SpriteLoader`** loads each frame's sprite images and anchors, either from the server (URLs from
  `GET /frames`, cached on disk) or from local assets at `assets/sprites/<id>/front.json` (same
  snake_case anchor fields as the API). A bundled vector sample frame (a drawn 52□18-140 frame,
  135 mm hinge to hinge, at 10 px/mm) is rasterised at its viewport size, so one bitmap pixel equals
  one anchor pixel. A real `front.png` in the same folder replaces it.
- **`TryOnTracker`** (result thread) calls `placeSprite()` with the live PD, runs `PlacementSmoother`,
  smooths face brightness, and resets on face loss, on a resolution change, or when try-on is switched
  off.
- **`ImageToScreen`** maps analysis-image pixels to view pixels for `PreviewView`'s default
  `FILL_CENTER` scale type:

  ```text
  scale   = max(viewW / imageW, viewH / imageH)
  offsetX = (viewW − imageW · scale) / 2
  offsetY = (viewH − imageH · scale) / 2
  screen  = (xPx · scale + offsetX, yPx · scale + offsetY)
  ```

  **There is no mirroring step at draw time.** Front-camera frames are already mirrored before
  MediaPipe, so landmarks match the mirrored preview; mirroring again would flip overlays off the
  face. The face-mesh overlay and the try-on overlay share this one mapping.
- **`TryOnOverlay`** (Compose `Canvas`) draws inside one transform block:

  ```kotlin
  withTransform({
      translate(anchor.x, anchor.y)                       // screen position of the placement anchor
      rotate(angleDeg, pivot = Offset.Zero)
      scale(scaleX * viewScale, scaleY * viewScale, pivot = Offset.Zero)
      translate(-sprite.bridgeX, -sprite.bridgeY)         // sprite's own bridge point onto the anchor
  }) {
      drawImage(sprite, dstOffset = shadowDrop, alpha = shadowAlpha,
                colorFilter = tint(Black, SrcIn), filterQuality = High)   // soft drop shadow
      clipPath(occlusionPath) { /* far half, when the head is turned */ }
      drawImage(sprite, colorFilter = lighting(lightFactor), filterQuality = High)
  }
  ```

- **View switching:** above a yaw threshold, the renderer switches from the front sprite to the
  matching side sprite (left or right), with a short cross-fade so the change does not pop. The
  threshold is tuned on phones and recorded in `docs/decisions.md`.
- **Occlusion:** a `Path` is built from MediaPipe's face-oval loop (landmarks 10, 338, 297, 332, 284,
  251, 389, 356, 454, 323, 361, 288, 397, 365, 379, 378, 400, 377, 152, 148, 176, 149, 150, 136, 172,
  58, 132, 93, 234, 127, 162, 21, 54, 103, 67, 109). When the head is turned, the half of the sprite on
  the far side of the nose is clipped to inside this path, so the far arm and hinge disappear behind
  the face.
- **Realism touches:** a soft drop shadow (a black-tinted, offset, translucent copy of the sprite);
  slightly tinted lenses with a reflection streak, built into the sprite; and darkening the frame with
  a lighting colour filter when the measured face brightness is below a neutral level, so the frame
  matches the room.
- **Draw policy:** the sprite is drawn even when the gate rejects a frame, because turning the head
  is part of trying on. It is hidden only when no face is found. Until a PD exists, the chip says
  "Look straight at the camera to size the frame".
- **Debug tuning bar:** "Bridge ▲ / ▼" moves the frame up or down the nose in 0.5 mm steps to tune
  `verticalOffsetMm`.

### 6.9 As-worn panel

While a frame is on, the app calls `asWorn()` (Section 7.9) with the smoothed placement and shows a
compact panel: where each pupil sits inside its lens, whether the frame front extends beyond the
face, and (marked as lower confidence) brow overlap and cheek clearance. Each item uses the same
Good/OK/Poor plus "?" visual language as the ranked list.

### 6.10 Data layer and dependency injection

- **Retrofit** with the kotlinx-serialization converter talks to the API. DTOs map snake_case JSON to
  `:core` models in one mapper layer.
- **Room** caches the catalogue, sprite metadata and tolerance bands, so ranking works offline. The
  cache refreshes on app start and on pull-to-refresh.
- **Hilt** provides the API client, the database, the repositories, the landmarker helper and the
  trackers.
- **Coroutines and Flow** carry repository data to Compose. The camera and MediaPipe keep their own
  executor and result thread, as described above.
- Auth tokens are stored in app-private storage and attached to requests by an OkHttp interceptor.

### 6.11 Developer tools (debug builds only)

- Overlay text: delegate (GPU/CPU), per-frame inference ms and processed FPS; requested vs actual
  analysis resolution; iris A/B/mean px; yaw/pitch/roll; brightness.
- Bottom bar: resolution switcher and landmark-index labels (468–477, 168, 234, 454, plus the chosen
  bridge and temple pairs).
- Try-on bar: bridge-offset tuning.
- Logcat: `OyoonFrame` per-frame lines, and performance logs for the benchmarking study.

---

## 7. Core library (`:core`)

Pure Kotlin/JVM with no Android dependencies. Everything stays in **image pixels until the last
multiplication**.

### 7.1 `model/`

| Type | Purpose |
|---|---|
| `Point2` | 2D point in any unit (pixels, mm) |
| `FrameSample`, `Snapshot` | Contract 2 (Section 5.2) |
| `Measurements` | PD, bridge width, face width, temple width in mm |
| `FrameSpec`, `SpriteAnchors` | Contract 1 (Section 5.1) |
| `Landmarks` | **The single place for every landmark index** |
| `ToleranceBands`, `Band` | Loaded from `tolerance-bands.json` |
| `FitResult`, `CheckResult`, `Verdict` | Output of `score()` |

```kotlin
object Landmarks {
    const val COUNT = 478
    const val IRIS_A_CENTRE = 468; const val IRIS_A_H1 = 469; const val IRIS_A_H2 = 471
    const val IRIS_B_CENTRE = 473; const val IRIS_B_H1 = 474; const val IRIS_B_H2 = 476
    val IRIS_ALL = 468..477
    const val FACE_LEFT = 234; const val FACE_RIGHT = 454   // widest face-outline points
    const val NOSE_BRIDGE = 168                              // nose bridge midpoint; try-on anchor
    // BRIDGE_L / BRIDGE_R and TEMPLE_L / TEMPLE_R: the chosen pairs (Section 7.4), recorded in decisions.md
    val FACE_OVAL: List<Int> = listOf(10, 338, 297, /* … */ 109)
}
```

Irises are named **A and B, not left and right**, because the front-camera frame is mirrored before
inference, so "left" would be ambiguous. Only the **horizontal** iris edge pairs are used, because
eyelids cover the top and bottom points.

### 7.2 `geometry/`

- `distance(a, b) = hypot(b.x − a.x, b.y − a.y)`.
- `HeadPose.fromMatrix(m)` decodes yaw, pitch and roll in degrees from MediaPipe's facial
  transformation matrix (16 floats, column-major, so row *r*, column *c* is `m[c·4 + r]`), assuming
  the rotation order **R = Rz(roll) · Ry(yaw) · Rx(pitch)**:

  ```text
  pitch = atan2(r21, r22)
  yaw   = asin(−clamp(r20, −1, 1))
  roll  = atan2(r10, r00)
  ```

  The gate uses only the size of each angle. Unit tests build matrices from known angles and check
  the decoded values.

### 7.3 `gate/` — the validity gate

The gate decides whether a frame is good enough to measure. **No measurement is ever taken from a
rejected frame.**

```kotlin
data class GateConfig(
    val maxYawDeg: Double, val maxPitchDeg: Double, val maxRollDeg: Double,
    val minIrisPx: Double,          // minimum mean iris diameter
    val maxIrisMismatch: Double,    // |A − B| / max(A, B)
    val maxIrisVariation: Double,   // (max − min) / mean of the mean iris diameter over the window
    val stabilityFrames: Int,       // window length, at least 2
    val minBrightness: Double,      // mean face luma, 0–255
)
enum class RejectReason { YAW, PITCH, ROLL, TOO_FAR, IRIS_MISMATCH, UNSTABLE, TOO_DARK }
sealed interface GateResult { data object Accepted; data class Rejected(val reason: RejectReason) }
```

| Check | Rule | Why | Starting limit |
|---|---|---|---|
| Yaw | \|yaw\| ≤ limit | Turning shrinks horizontal distances | 10° |
| Pitch | \|pitch\| ≤ limit | Tilting changes heights and the iris shape | 10° |
| Roll | \|roll\| ≤ limit | Kept simple rather than corrected | 5° |
| Too far | mean iris ≥ limit | Too few iris pixels make the scale noisy | 20 px |
| Iris mismatch | \|A − B\| / max(A, B) ≤ limit | One eye half hidden or mis-tracked | 10 % |
| Unstable | (max − min) / mean of the mean iris over the last 15 frames ≤ limit | Movement or tracking jumps | 2 % |
| Too dark | mean face luma ≥ limit | Dark frames blur the iris edge | 60 / 255 |

The starting limits are the developer guide's values (the brightness limit was a team choice). The
**final limits** are re-tuned from the PD study: QA counts how often each rejection reason fires, and
for any reason that rejects almost everything, a new limit is proposed with evidence. The final values
and their justification are in `docs/decisions.md`.

**Rules:**

- Checks run in the fixed order above and the first failure is reported, so the user gets one clear
  instruction.
- `GateState` keeps a ring buffer of the last `stabilityFrames` mean iris diameters. **Every frame
  with a face is recorded, including rejected ones**, so head movement also breaks stability.
- Until the buffer is full, frames are rejected as `UNSTABLE` (no PD from too little data).
- If a sample has no brightness value, the `TOO_DARK` check is skipped.
- Yaw, pitch and roll are computed in `:core` from the raw matrix, not in the app, so the formula is
  unit-tested.

### 7.4 `measure/` — iris scale and measurements

```text
irisPxA  = |P469 − P471|                    irisPxB = |P474 − P476|
mmPerPx  = irisMm / ((irisPxA + irisPxB) / 2)          irisMm defaults to DEFAULT_IRIS_MM = 11.7
valueMm  = |Pa − Pb| · mmPerPx
```

| Measurement | Landmark pair | Notes |
|---|---|---|
| Pupillary distance (PD) | 468 ↔ 473 (iris centres) | |
| Face width | 234 ↔ 454 | Widest face-outline points |
| Bridge width | A pair either side of the nose near 168, at the height where nose pads rest | Chosen with the debug overlay; indices and a screenshot are in `decisions.md` |
| Temple width | A pair near the temples, above the eye line | Chosen the same way |

- `measureFrame(sample, irisMm)` returns all four values for one frame.
- `measure(snapshot, irisMm)` measures every frame and returns the **median** of each value (the mean
  of the two middle values for an even count), so a single outlier frame does not move the result.
- Guard rails: a zero iris width, a non-positive `irisMm`, an empty snapshot or a missing landmark
  each fail with a clear message naming the problem (a missing landmark names its index).

**Worked example:** both irises are 50 px wide, so `mmPerPx = 11.7 / 50 = 0.234`. The iris centres are
300 px apart, so `PD = 300 × 0.234 = 70.2 mm`. At 11.0 mm the same pixels give 66.0 mm, and at
12.6 mm they give 75.6 mm. This is the synthetic fixture the tests use, and it shows the core of the
research question: the same pixels give a different millimetre value for every assumed iris size.

### 7.5 Near PD vs distance PD, and depth

- The eyes converge slightly when looking at a phone, so the app measures a **near PD**, usually a few
  millimetres smaller than the **distance PD** an optician writes. The PD study records which kind each
  reference value is. The team's decision on whether to apply a near-to-distance correction is in
  `decisions.md`.
- The iris scale is exact only **at the depth of the eyes**. The nose is closer to the camera, so it
  reads slightly large; the sides of the face are further away, so they read slightly small. The PD
  study shows how large this effect is for each measurement.

### 7.6 `filter/` — One-Euro filter

From Casiez et al. [17]: a low-pass filter whose cutoff rises with speed, so it is smooth when still
and responsive when moving.

```text
α(fc, Δt) = 1 / (1 + τ/Δt),   τ = 1 / (2π · fc)
dx̂ₜ       = LowPass( (xₜ − x̂ₜ₋₁) / Δt ,  α(dCutoff, Δt) )
fc        = minCutoff + β · |dx̂ₜ|
x̂ₜ        = LowPass( xₜ , α(fc, Δt) )
```

- The first value passes through unchanged; a timestamp that does not move forward returns the last
  output; `reset()` forgets the history; invalid settings are rejected.
- There is one filter per displayed value (PD, bridge, face width, temple width) and per try-on
  quantity.
- **Tuning method:** start with β = 0, lower `minCutoff` until the value stops shaking, then raise β
  until fast movement no longer lags. The final values are recorded in `decisions.md`.
- Tests: a constant input stays constant; after a step from 60 to 70, the output moves towards 70
  monotonically and never overshoots (for several values of β); a higher β lags less.

### 7.7 `fit/` — fit scoring and ranking

There are **three checks per frame**. Each produces a signed difference in mm, a verdict, a
borderline flag and a plain-language sentence:

| Check | Frame value | Face value | Difference | Example sentence |
|---|---|---|---|---|
| Lens centring | Frame PD = **A + DBL** | User PD | (A + DBL) − PD | "Lens centres are 6 mm wider than your eyes. Lenses will need extra decentration." |
| Bridge | **DBL** | User bridge width | DBL − bridge | "Bridge is 3 mm narrower than your nose bridge. It may pinch." |
| Overall width | **Total width** | User face width | total − face width | "Frame is 4 mm wider than your face. It may slide." |

```kotlin
enum class Verdict { GOOD, OK, POOR }
data class CheckResult(val check: String, val diffMm: Double, val verdict: Verdict,
                       val borderline: Boolean, val sentence: String)
data class FitResult(val frame: FrameSpec, val checks: List<CheckResult>,
                     val penalty: Int, val totalAbsDiffMm: Double)
```

- **Verdict:** GOOD if the difference is inside `[good_min, good_max]`, OK if it is inside
  `[ok_min, ok_max]`, otherwise POOR. Band values come **only** from `tolerance-bands.json`, and each
  row carries its textbook source.
- **Borderline:** a check is borderline when its difference lies within a margin of any band edge.
  The margin started at 1 mm and was replaced by the **measured repeatability** of the matching
  measurement from the PD study. The UI shows borderline checks with "?".
- **Sentences** come from templates keyed by check and sign (wider or narrower), filled with the
  rounded absolute difference and the consequence for that check and direction.
- **Ranking (`rank`):** each check adds a penalty of GOOD = 0, OK = 1 or POOR = 3. Frames are sorted
  by **total penalty**, then by the **sum of absolute differences**, then by **price**. Every result
  has exactly three reasons.
- **Filters** (shape, material, colour, price range) are applied after ranking and **only hide rows**.
- Tests: for every check, frames exactly at, just inside and just outside each band edge; ranking a
  fixture catalogue for the synthetic face gives a sensible order with three reasons per frame.

### 7.8 `tryon/` — real-size sprite placement

`placeSprite(sample, spec, anchors, pdMm, cfg)` returns
`Placement(anchor, angleDeg, scaleX, scaleY, scaleSource)`, all in analysis-image pixels.

```text
A, B          = iris centres (468, 473), sorted by x → left, right
interIrisPx   = |right − left|
θ             = atan2(right.y − left.y, right.x − left.x)          // eye-line angle

pxPerMmX      = interIrisPx / pdMm           if a PD is known   (scaleSource = PD)
              = 1 / mmPerPx(sample, irisMm)  otherwise           (scaleSource = IRIS)
pxPerMmY      = pxPerMmX / max(cos(yaw), minYawCos)               // minYawCos = 0.5

spritePxPerMm = anchors.hingeSpanPx / spec.totalWidthMm
scaleX        = pxPerMmX / spritePxPerMm
scaleY        = pxPerMmY / spritePxPerMm
anchor        = P168 + verticalOffsetMm · pxPerMmY · (−sin θ, cos θ)
```

Design reasons (all recorded in `decisions.md`):

- **Size comes from the PD, not from the iris in each frame.** The iris-centre distance spans hundreds
  of pixels while the iris width spans tens, so a one-pixel error in the iris moves the size by
  several percent. The PD comes from the gated median, so the sprite is sized as reliably as the
  measurement.
- **The geometry handles yaw by itself.** When the head turns, the projected iris-centre distance
  shrinks by cos(yaw), exactly as the frame front does, so the width needs no correction. Height does
  not shrink with yaw, so the vertical scale is divided by cos(yaw), clamped so a sideways head cannot
  stretch the sprite without limit.
- **The angle comes from the eye line**, not the matrix roll. It is measured in the same image space
  the sprite is drawn in, so its sign is always right. Sorting the irises by x keeps the angle near 0°
  rather than 180°.
- **The anchor offset is in millimetres** along the face's "down" direction, so the frame sits at the
  same place on the nose at any distance. It is tuned so the lens centres sit at pupil height.

`PlacementSmoother` runs One-Euro filters on anchor x, anchor y, the angle, **ln(scaleX)** and
**ln(scaleY)**. Smoothing the logarithm makes β respond to relative change per second, so moving
closer and moving away behave the same. `reset()` is called when the face is lost, so the sprite does
not glide in from its old position.

Tests cover: the iris-scale width (a 135 mm frame at 0.234 mm/px is 576.9 px wide); the PD-scale
width; a PD of 0 falling back to the iris scale; the width shrinking with yaw while the height holds;
the yaw clamp; angles from −20° to 30°; swapped irises giving the same angle; rotation not changing
the size; the anchor at 168 with zero offset; the offset following head tilt; and invalid sprite or
frame data being rejected.

### 7.9 `asworn/` — as-worn refinement

This module evaluates how **this** frame sits on **this** face, using the live placement:

| Check | How | Confidence |
|---|---|---|
| Pupil position in lens | Map each lens's boxed centre from sprite space into image space through the placement, compare it with the iris centre, and report horizontal decentration and vertical height in mm | High: a 2D quantity |
| Frame overhang | Compare the placed hinge points with the face-oval extent at hinge height, and report how far the front extends beyond or falls inside the face | High |
| Brow overlap | Compare the placed top-rim line with brow landmarks | Lower: depends on depth; shown with a confidence marker |
| Cheek clearance | Compare the placed bottom-rim line with cheek landmarks | Lower: needs 3D; shown with a confidence marker |
| Lens tilt (pantoscopic) | Not assessed from a single 2D view | Excluded, and documented as such |

Each check returns a difference, a verdict and a borderline flag in the same form as `fit/`, plus a
`confidence` field that the UI turns into the low-confidence marker.

---

## 8. Research harness (`:harness`) and analysis scripts

### 8.1 The harness

A laptop command-line tool that runs **the same `:core` code as the app** on recorded snapshots, with
no phone or camera involved.

```bash
./gradlew :harness:run --args="<snapshotsDir> <catalogue.json> <tolerance-bands.json> <outputDir>"
```

What it does:

1. Loads every snapshot JSON in `snapshotsDir` (validated against `snapshot.schema.json`), the
   catalogue and the tolerance bands.
2. Builds the iris grid **11.0, 11.1, …, 12.6 mm** (17 values) from integer tenths (`110..126 / 10.0`),
   so the values are exact and the 11.7 mm baseline compares cleanly.
3. For each snapshot and each iris value, it calls `measure(snapshot, irisMm)` and then
   `rank(measurements, catalogue, bands)`.
4. Writes `sweep.csv`, one row per (snapshot, iris value, frame):

   ```text
   snapshot,iris_mm,frame_id,rank,verdict,borderline
   P01-s1-c1.json,11.0,f-0007,3,OK,false
   P01-s1-c1.json,11.0,f-0002,1,GOOD,false
   ```

   `iris_mm` is written rounded to one decimal, so `== 11.7` works in the analysis.
5. Also writes `measurements.csv` (snapshot, iris value, PD, bridge, face width, temple width) for the
   repeatability analysis.

Snapshot file names follow `P<participant>-s<session>-c<capture>.json`.

### 8.2 Analysis scripts (`research/scripts/`)

Python with pandas, SciPy and Matplotlib. They are not part of any build.

| Script | Input | Output |
|---|---|---|
| `sensitivity.py` | `sweep.csv` | `results/sensitivity.csv` (per snapshot × iris value: Kendall's τ, RBO, verdict flips, borderline count); plots of τ vs iris value, RBO vs iris value and flips vs iris value |
| `repeatability.py` | `measurements.csv` at 11.7 mm + reference PD sheet | Per participant and measurement: mean across sessions, spread across sessions; app PD vs reference PD difference, split by near/distance reference |
| `performance.py` | Device logs (FPS, per-frame latency, thermal state over a session) | Per-device performance summary table and plots |
| `gate_stats.py` | Logcat `OyoonFrame` exports from study sessions | Frequency of each rejection reason, used to tune the gate limits |

Core of `sensitivity.py`:

```python
import pandas as pd
from scipy.stats import kendalltau

def rbo(a, b, p=0.9):
    """Rank-biased overlap, truncated at the list length and normalised so that
    identical lists score 1.0. Weights the top of the list more."""
    k = min(len(a), len(b))
    seen_a, seen_b, total = set(), set(), 0.0
    for d in range(1, k + 1):
        seen_a.add(a[d - 1]); seen_b.add(b[d - 1])
        total += (len(seen_a & seen_b) / d) * p ** (d - 1)
    return (1 - p) * total / (1 - p ** k)

df = pd.read_csv("sweep.csv")
rows = []
for snap, g in df.groupby("snapshot"):
    base = g[g.iris_mm == 11.7].sort_values("rank")
    base_order = list(base.frame_id)
    base_rank = base.set_index("frame_id")["rank"]
    for iris, h in g.groupby("iris_mm"):
        h = h.sort_values("rank")
        tau, _ = kendalltau(base_rank.loc[h.frame_id].values, h["rank"].values)
        new_verdict = h.set_index("frame_id")["verdict"].reindex(base.frame_id)
        flips = int((new_verdict.values != base["verdict"].values).sum())
        rows.append(dict(snapshot=snap, iris_mm=iris, tau=tau,
                         rbo=rbo(base_order, list(h.frame_id)),
                         verdict_flips=flips,
                         borderline=int(h.borderline.sum())))
pd.DataFrame(rows).to_csv("results/sensitivity.csv", index=False)
```

---

## 9. Backend (`server/`)

### 9.1 Service layout

| Module | Responsibility |
|---|---|
| `app/main.py` | Creates the FastAPI app, includes routers, `GET /health` → `{"status": "ok"}` |
| `app/config.py` | Settings from environment: `DATABASE_URL`, `MONGO_URL`, `CONTRACTS_DIR`, `SPRITE_BASE_URL`, S3 endpoint, bucket and credentials, JWT secret and expiry, upload limits |
| `app/db/session.py` | SQLAlchemy 2 engine, `SessionLocal`, `get_db()` dependency |
| `app/db/mongo.py` | MongoDB client and collection handles |
| `app/models/tables.py` | SQLAlchemy declarative tables (Section 11.1) |
| `app/models/schemas.py` | Pydantic request/response models (`FrameOut`, `ToleranceBandOut`, `SubmissionOut`, …) |
| `app/api/` | Routers: `catalogue`, `auth`, `me`, `vendor`, `moderation` |
| `app/storage/` | S3 client wrapper; `urls.py` builds `sprite_url = SPRITE_BASE_URL + "/" + sprite_key` (null when there is no sprite) |
| `app/seed.py` | `python -m app.seed` loads `contracts/fixtures/catalogue.json` and `contracts/tolerance-bands.json` |
| `migrations/` | Alembic environment and versioned migrations |
| `worker/` | Sprite pipeline (Section 10) |

- **Migrations run automatically** when the API container starts (`start.sh`: `alembic upgrade head`,
  then `uvicorn`). A fresh `docker compose up` creates every table with no manual step.
- **Seeding is manual** (`docker compose exec api python -m app.seed`), so test data never lands in a
  database by accident.
- JSON columns use `JSON().with_variant(JSONB(), "postgresql")`: JSONB on PostgreSQL, plain JSON on
  SQLite in tests.

### 9.2 Catalogue endpoints

| Method and path | Behaviour |
|---|---|
| `GET /health` | Liveness check |
| `GET /frames` | All **approved** frames ordered by id, with specs, sprite URLs and anchors. Optional query filters `shape`, `material`, `colour`, `min_price`, `max_price` (filters only; the phone does the fit ranking) |
| `GET /frames/{id}` | One approved frame, or 404 `frame {id} not found` (unapproved frames also return 404) |
| `GET /tolerance-bands` | Contents of `tolerance-bands.json` as loaded into the database, ordered by check |

### 9.3 Accounts, measurements and history

| Method and path | Behaviour |
|---|---|
| `POST /auth/register` | Email, password, role (`shopper` or `vendor`); password stored with a slow salted hash |
| `POST /auth/login` | Returns a signed, expiring JWT access token |
| `GET /me` | Current user profile and role |
| `POST /me/measurements` | Saves a measurement record: four mm values, iris constant used, device, capture time, gate summary. **No images, no landmarks** |
| `GET /me/measurements` | The user's saved measurements, newest first |
| `POST /me/tryon-sessions` | Logs a try-on session: frames tried, durations, as-worn verdicts |
| `GET /me/history` | Try-on history joined with frame details |
| `DELETE /me` | Deletes the account and all of its measurement and history records |

### 9.4 Vendor submissions

| Method and path | Behaviour |
|---|---|
| `POST /vendor/submissions` | Vendor role. Multipart: `front`, `left`, `right` images + spec fields (`name`, `lens_width_mm`, `lens_height_mm`, `bridge_mm`, `temple_length_mm`, `total_width_mm`, `shape`, `material`, `colour`, `price_rs`). Checks file type (JPEG/PNG by content, not just extension), per-file size limit (around 10 MB) and field ranges. Saves images to `submissions/{id}/`, inserts a `vendor_submissions` row and a `jobs` row with status `queued`, and **returns the id immediately** |
| `GET /vendor/submissions` | The vendor's own submissions with status |
| `GET /vendor/submissions/{id}` | Processing status (`queued`, `running`, `done`, `failed` with error) and review status (`pending`, `approved`, `rejected` with reason), plus sprite previews when ready |
| `PUT /vendor/submissions/{id}` | Resubmit after rejection: new photos and/or corrected fields; queues a new job |

### 9.5 Moderation

| Method and path | Behaviour |
|---|---|
| `GET /moderation/submissions?review_status=pending` | Moderator role. Queue of processed submissions with photos, generated sprites, anchors overlay and specs |
| `POST /moderation/submissions/{id}/approve` | Creates or updates the `frames` row from the submission and sets `approved = true`; the frame appears in `GET /frames` |
| `POST /moderation/submissions/{id}/reject` | Body `{ "reason": "…" }`; the vendor sees the reason and can resubmit |

### 9.6 API conventions

- JSON in snake_case; FastAPI publishes the schema at `/openapi.json`, exported to
  `contracts/openapi.yaml` and checked against the Android models.
- Errors: 404 for unknown or unapproved ids, 401/403 for auth and role failures, 422 for validation
  failures with field-level detail, 413 for oversized uploads.
- CORS is closed (the only client is the app); HTTPS in deployment.

### 9.7 Docker Compose

```yaml
services:
  api:        # FastAPI; builds server/Dockerfile; start.sh runs migrations then uvicorn on :8000
    depends_on: { postgres: { condition: service_healthy }, mongo: …, storage: … }
    volumes: [ "../contracts:/contracts:ro" ]       # catalogue and bands for app.seed
  worker:     # same image, runs the sprite pipeline loop
    depends_on: { postgres: { condition: service_healthy }, storage: … }
  postgres:   # postgres:17-alpine; healthcheck pg_isready; volume pgdata
  mongo:      # MongoDB; volume mongodata
  storage:    # S3-compatible object store with buckets "submissions" and "sprites"
```

Passwords and secrets come from an untracked `.env`; a committed `.env.example` lists every variable.
Plain MinIO images stopped being published on Docker Hub during the project, so the object store is
treated as **any S3-compatible service** behind one client wrapper. The same code runs against a
local S3-compatible container in development and a hosted bucket in deployment.

---

## 10. Vendor sprite pipeline (`server/worker/`)

### 10.1 Job queue without Redis or Celery

The worker is a loop in its own container. It claims one job at a time with a row lock, so several
workers can run without taking the same job:

```sql
UPDATE jobs SET status = 'running', attempts = attempts + 1, updated_at = now()
WHERE id = (
    SELECT id FROM jobs WHERE status = 'queued'
    ORDER BY created_at
    FOR UPDATE SKIP LOCKED
    LIMIT 1
)
RETURNING id, submission_id;
```

- No job found → sleep 2 seconds and try again.
- Success → `status = 'done'`; any exception → `status = 'failed'` with the error message in
  `jobs.error`. Failed jobs below a maximum attempt count are re-queued.
- The composite index `ix_jobs_status_created_at (status, created_at)` serves the claim query.
- Job statuses are constrained in the database:
  `CHECK (status IN ('queued', 'running', 'done', 'failed'))`.

```mermaid
stateDiagram-v2
    [*] --> queued: upload / resubmit
    queued --> running: worker claims (SKIP LOCKED)
    running --> done: sprites saved
    running --> failed: error recorded
    failed --> queued: retry (attempts < max)
    done --> [*]
```

### 10.2 Processing steps (per photo: front, left, right)

1. **Remove the background:** `rembg.remove(image_bytes)` (U²-Net salient-object model [25]) returns a
   PNG with transparency.
2. **Quality check and SAM fallback:** if the mask fails basic checks (no large component, frame
   touching the image border, implausible fill ratio, or broken rims typical of thin metal and clear
   acetate frames), the photo is re-segmented with **Segment Anything** [26], prompted with the
   bounding box of the rembg result or the image centre.
3. **Clean the mask (OpenCV):** take the alpha channel, threshold it, then a small morphological
   **open** (removes specks) followed by **close** (fills pin-holes).
4. **Keep the frame:** connected-component analysis keeps every component above a minimum area,
   because glasses can split into several parts (two rims, a thin bridge).
5. **Crop** to the bounding box of what is kept, with a few pixels of margin.
6. **Anchors (front view):** left hinge = leftmost frame pixel; right hinge = rightmost frame pixel;
   bridge x = midway between them; bridge y = the top of the gap between the two lenses (found by
   scanning the column at bridge x for the first transparent run below the bridge bar). The rule is
   recorded in `decisions.md`.
7. **Scale:** `px_per_mm = (right_hinge_x − left_hinge_x) / total_width_mm`.
8. **Side views:** the left and right photos go through the same steps; their anchors are the hinge
   point and the front end of the rim, with their own `px_per_mm` from the frame front's visible
   width. The app uses them above the view-switch yaw threshold.
9. **Save** `sprites/{frame_id}/front.png`, `front.json`, `left.png`, `left.json`, `right.png`,
   `right.json` to object storage, and write `sprite_key` and `anchors` to the frame record.
10. The submission's review status becomes `pending`; it enters the moderation queue.

Photos that still fail are kept under `contracts/fixtures/photos/hard/` as the regression set for the
segmentation fallback. Photo guidance for vendors: plain background, frame lying flat or on a stand,
camera straight in front.

---

## 11. Data stores

### 11.1 PostgreSQL (structured data)

Managed with SQLAlchemy 2 declarative models and Alembic migrations.

**`frames`** — the catalogue

| Column | Type | Notes |
|---|---|---|
| `id` | `varchar(32)` PK | e.g. `f-0007` |
| `name` | `varchar(200)` | |
| `lens_width_mm`, `bridge_mm`, `temple_length_mm` | `integer` | Printed on the arm, so whole mm |
| `lens_height_mm`, `total_width_mm` | `float` | Measured with a ruler |
| `shape`, `material`, `colour` | `varchar(50)` | Filter facets |
| `price_rs` | `integer` | |
| `sprite_key` | `varchar(300)` null | Object key in the sprites bucket, e.g. `f-0007/front.png` |
| `anchors` | `jsonb` null | Front-view anchors and `px_per_mm`; side views under keys `left`, `right` |
| `vendor_id` | FK → `users.id` null | Owner, for vendor-listed frames |
| `approved` | `boolean` default false | Only approved frames are served |
| `created_at` | `timestamptz` default now() | |

**`tolerance_bands`** — `check` (PK, e.g. `lens_centring`, `bridge`, `overall_width`),
`good_min_mm`, `good_max_mm`, `ok_min_mm`, `ok_max_mm` (float), `source` (text: book and page).

**`users`** — `id` (UUID PK), `email` (unique), `password_hash`, `role`
(`shopper` | `vendor` | `moderator`), `display_name`, `created_at`.

**`vendor_submissions`**

| Column | Type | Notes |
|---|---|---|
| `id` | UUID PK | |
| `vendor_id` | FK → `users.id` | |
| `frame_id` | FK → `frames.id` null | Set once approved |
| `photo_keys` | `jsonb` | `{front, left, right}` object keys |
| `spec` | `jsonb` | Submitted sizes, style fields, price |
| `status` | `varchar(20)` | Processing: `queued`/`running`/`done`/`failed` (CHECK constraint) |
| `review_status` | `varchar(20)` | `pending`/`approved`/`rejected` |
| `review_reason` | `text` null | Shown to the vendor on rejection |
| `reviewed_by`, `reviewed_at` | FK, timestamptz | Moderator and time |
| `created_at` | `timestamptz` | |

**`jobs`** — `id` (UUID PK), `submission_id` (FK), `status` (CHECK constraint as above), `attempts`
(int, default 0), `error` (text), `created_at`, `updated_at` (auto-updated); index
`ix_jobs_status_created_at`.

```mermaid
erDiagram
    users ||--o{ vendor_submissions : submits
    users ||--o{ frames : lists
    vendor_submissions ||--o{ jobs : "processed by"
    vendor_submissions |o--o| frames : "becomes"
    frames {
        varchar id PK
        int lens_width_mm
        int bridge_mm
        float total_width_mm
        jsonb anchors
        bool approved
    }
    tolerance_bands {
        varchar check PK
        float good_min_mm
        float ok_max_mm
        text source
    }
    users {
        uuid id PK
        varchar email
        varchar role
    }
    vendor_submissions {
        uuid id PK
        jsonb photo_keys
        jsonb spec
        varchar status
        varchar review_status
    }
    jobs {
        uuid id PK
        varchar status
        int attempts
        text error
    }
```

### 11.2 MongoDB (flexible and high-volume data)

| Collection | Document |
|---|---|
| `measurements` | `{ user_id, pd_mm, bridge_mm, face_width_mm, temple_width_mm, iris_mm, device, captured_at, frames_used, gate_summary: {reason: count} }` |
| `tryon_sessions` | `{ user_id, started_at, ended_at, device, frames_tried: [{ frame_id, seconds, view_switches, as_worn: {check: verdict} }] }` |
| `frame_metadata` | `{ frame_id, tags, vendor_notes, extra_photos, … }`, free-form attributes that vary by vendor |

Indexes on `user_id` + time fields. These collections are written only for signed-in users and only
ever contain derived numbers, never images or landmark geometry.

### 11.3 Object storage (S3-compatible)

| Bucket / prefix | Content |
|---|---|
| `submissions/{submission_id}/front.jpg`, `left.jpg`, `right.jpg` | Original vendor photos |
| `sprites/{frame_id}/front.png` + `front.json` | Front sprite and its anchors |
| `sprites/{frame_id}/left.png`, `right.png` (+ `.json`) | Side sprites |

Sprites are served through `SPRITE_BASE_URL`; vendor originals are private.

### 11.4 On the device

| Store | Content |
|---|---|
| Room database | Catalogue, sprite metadata, tolerance bands (offline ranking) |
| Disk cache | Downloaded sprite PNGs |
| App-private files | Snapshot JSONs (pixel geometry only); study exports leave the device only through the share sheet |

---

## 12. Research methodology

The evaluation runs as **three studies**, each testing a different assumption the system depends on.
Together they answer: does Oyoon measure consistently, does it do so fast enough to use, and do its
conclusions survive the assumption underneath them?

### 12.1 Study 1 — Measurement repeatability and accuracy

**Question:** does the system measure the same face consistently across separate sessions, and how
close is its PD to a reference value?

**Protocol:**

- Volunteers are identified only by participant codes (`P01`, `P02`, …). **No names appear in any
  file.** Written consent is collected where the supervisor requires it.
- Each participant is measured in **three sessions on different days**, with **three captures per
  session**, on the same phone where possible.
- A **reference PD** comes from an optician, a pupilometer or a PD ruler, and is recorded as a
  **distance PD** or a **near PD** (Section 7.5).
- Per capture the team records the phone model, room lighting, and whether the participant wore
  glasses.
- Snapshot JSONs are collected into `research/data/snapshots/` and checked to contain no names.

**Analysis:** for each participant and each measurement (PD, bridge, face width, temple width), the
mean and spread across sessions. For PD, the difference between the app's value and the reference,
analysed separately for near and distance references. The measured spread also becomes the
**borderline margin** in fit scoring (Section 7.7), which ties the confidence the app shows to
measured evidence.

### 12.2 Study 2 — On-device performance

**Question:** is the system fast enough for conversational use, and on what hardware?

**Protocol:** the app is installed on a range of mid-range Android phones. Scripted try-on sessions
run while the app logs processed frames per second, per-frame landmarker latency, end-to-end latency
(camera frame to drawn sprite), delegate (GPU/CPU), and thermal state over a sustained session.

**Analysis:** a per-device performance summary that establishes the hardware range over which the
system stays usable, plus the effect of analysis resolution on frame rate and iris pixel count.

### 12.3 Study 3 — Sensitivity to the iris constant (the research core)

**Question:** every millimetre value assumes an iris diameter of 11.7 mm [14], but the normal human
range is roughly 11.0 to 12.6 mm [16]. How much do fit verdicts and rankings change when that
assumption is wrong for a particular person?

**Why it works without new captures:** snapshots store pixel geometry. Every millimetre value is a
pixel distance times `irisMm / meanIrisPx`, so changing `irisMm` re-scales every measurement exactly
as a person with that iris size would be measured.

**Design — one-factor-at-a-time sensitivity analysis** [22]:

1. Fix everything except the iris constant: the same snapshots, catalogue, tolerance bands and `:core`
   code as the app.
2. The **baseline** is each snapshot's ranking at 11.7 mm.
3. Set the constant to 11.0 mm, re-measure and re-rank the full catalogue, and compare with the
   baseline.
4. Step the constant by 0.1 mm and repeat up to 12.6 mm (17 values in total, baseline included).

**Comparison measures:**

| Measure | Definition | What it answers |
|---|---|---|
| **Kendall's τ** [23] | For two rankings of the same *n* frames, τ = (C − D) / (n(n − 1)/2), where C and D are the concordant and discordant pairs (SciPy's `kendalltau`, τ-b, which equals this with no ties) | How much the **whole order** reshuffled; 1.0 means unchanged |
| **Rank-biased overlap (RBO)** [24] | Truncated, normalised RBO with persistence p = 0.9: RBO = (1 − p) / (1 − pᵏ) · Σ_{d=1..k} p^{d−1} · \|A₁..d ∩ B₁..d\| / d | Whether the **top recommendations**, the ones users actually see, stayed the same; identical lists score 1.0 |
| **Verdict flips** | Number of (frame, check) or (frame, overall) verdicts that change between baseline and sweep value | Whether the user would be told something **different** about a frame |
| **Borderline count** | Checks whose difference is within the repeatability margin of a band edge | How much of the catalogue is **too close to call** |

**Outputs:** `results/sensitivity.csv`, plots of τ, RBO and verdict flips against the iris value, and
a table summarising stability around the population mean and at the edges of the clinical range.

**How the result feeds back into the product:**

- If rankings stay stable across the range, calibration-free fit scoring is shown to be reliable, and
  the app presents results with confidence.
- If they shift, the analysis quantifies how much uncertainty such systems carry. The app then
  presents fit results with an **honest confidence level**: borderline checks show "?", and the
  results screen states the iris assumption.

### 12.4 Threats to validity

| Threat | Effect | Handling |
|---|---|---|
| Near vs distance PD | App PD looks smaller than an optician's distance PD | Reference type recorded; separate analysis; correction decision in `decisions.md` |
| Depth | The iris scale is exact only at eye depth; nose and face-side measurements are biased | Quantified per measurement in Study 1; documented |
| Iris constant | Individual iris size differs from 11.7 mm | The subject of Study 3 |
| Population | Frame-sizing and anthropometric assumptions transfer imperfectly between populations [8]–[10] | Sample described; a Pakistani measurement dataset is future work |
| Sample size | A small volunteer group limits generalisation | Reported explicitly; analysis code is ready for more data |
| Device and lighting variability | Different cameras and rooms change landmark quality | Device and lighting recorded per capture; gate rejects poor frames |
| Tolerance sources | Bands from textbooks, not a fitting study | Each band cites its source; missing values flagged, never invented |

---

## 13. Testing and quality assurance

### 13.1 Test layers

| Layer | Tool | What is checked |
|---|---|---|
| `:core` | JUnit 5 (Jupiter, parameterised tests, `kotlin-test`), run in CI | Worked-example fixtures (PD 70.2 / 66.0 / 75.6 mm at 11.7 / 11.0 / 12.6 mm), median and outlier behaviour, missing-landmark and zero-iris errors, every gate rejection reason plus acceptance, head-pose decoding, One-Euro behaviour, every fit band edge, ranking order and tie-breaks, try-on placement geometry, smoother behaviour, as-worn checks |
| Accuracy and repeatability | PD study (Section 12.1) | App vs reference, spread across sessions |
| App | Tracking checklist on real phones (`docs/tracking-checklist.md`) | Expected chip in bright room, dim room, window behind, with and without glasses, 30 cm and 60 cm, head turned left/right/up/down, return to straight; FPS |
| Try-on | Side-by-side check | Real frame worn vs the same frame tried on virtually, compared with screenshots for size and position |
| Backend | pytest + FastAPI `TestClient` | Every endpoint, 404s, approved-only filtering, upload validation, auth and roles, job state transitions; migration test creates all tables from scratch |
| Pipeline | Real photo folder | Clean edges, correct anchors, consistent scale; hard photos as regressions |
| End to end | pytest + demo script | Upload → worker → sprite appears in `GET /frames`; the full shopper flow on every available phone |

The `:core` fixture `SyntheticSnapshot` builds frames on a 1280×720 image with irises 50 px wide and
centres 300 px apart, face width 400 px, a straight head (rotation matrix built from given angles), and
deliberately wrong top/bottom iris points to prove that measurement ignores them. Backend tests run on
SQLite (JSONB falls back to JSON), so they need no Docker; `docker compose up` is the PostgreSQL check.

### 13.2 Continuous integration

| Workflow | Trigger | Steps |
|---|---|---|
| `.github/workflows/android.yml` | Pushes and PRs changing `android/**` | Checkout → JDK 17 → `./gradlew :core:test :app:assembleDebug` |
| `.github/workflows/server.yml` | Pushes and PRs changing `server/**` | Checkout → Python → install requirements → `pytest` |

### 13.3 Review and release

- QA reviews every pull request that touches measurement or fit code against the fixture expectations.
- Demo script: who presses what, in what order, and what should appear. It runs on every available
  phone; it must pass three times in a row before a release.
- Code freeze before a demo; only fixes for bugs in the demo script after that.
- Releases are tagged (`fyp1-demo` for the FYP-I demo, then the FYP-II release).

---

## 14. Privacy and security

- **Camera images never leave the phone.** Face tracking, measurement, fit scoring and try-on all run
  on the device.
- **Snapshots store landmark pixel coordinates, not images.** They are written to app-private storage
  and leave the device only when a study participant explicitly shares one.
- **Participant codes only** in the research data; files are checked for names before they enter
  `research/data/`. Consent forms as required by the supervisor.
- **Server-side measurement records** hold only derived millimetre values and capture metadata, only
  for signed-in users, and are deleted with the account.
- **Vendor photos** are private in object storage; only processed sprites are served.
- **Auth:** passwords stored with a slow salted hash; short-lived signed JWTs; role checks on vendor
  and moderator routes.
- **Uploads:** content-type sniffing, size limits, field validation, and processing in a separate
  worker container.
- **Transport:** HTTPS in deployment; cleartext only for the development server in debug builds.
- **Secrets** live in an untracked `.env`; the repository has `.env.example` only.

---

## 15. Build, run and deploy

### 15.1 Android

Requirements: Android Studio (it bundles a JDK and the Android SDK), or a JDK 17+ plus the Android
SDK with `platforms;android-37` and `platform-tools`. `android/local.properties` (untracked) points
at the SDK, for example `sdk.dir=C:/Users/<you>/AppData/Local/Android/Sdk`.

```powershell
cd Oyoon\android
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr"   # bundled JDK

.\gradlew.bat :core:test                 # unit tests
.\gradlew.bat :app:assembleDebug         # → app\build\outputs\apk\debug\app-debug.apk
.\gradlew.bat :app:installDebug          # install on a USB-connected phone
adb shell am start -n oyoon.app/.MainActivity
adb logcat -s OyoonFrame MainActivity    # per-frame log
.\gradlew.bat :app:assembleRelease       # release build (signed with the team keystore)
.\gradlew.bat :harness:run --args="<snapshots> <catalogue.json> <bands.json> <out>"
```

On macOS/Linux use `./gradlew`. A real phone is needed for measurement; emulators run the app on the
CPU delegate and need a camera source.

### 15.2 Server

```bash
cd Oyoon/server
cp .env.example .env                     # fill in secrets
docker compose up --build                # api + worker + postgres + mongo + storage
curl http://localhost:8000/health        # {"status": "ok"}
docker compose exec api python -m app.seed
curl http://localhost:8000/frames
pytest                                   # backend tests (SQLite, no Docker needed)
```

For phone-to-laptop testing, both must be on the same network; the app points at the laptop's LAN IP
(allowed for cleartext only in the debug network config), and port 8000 must be open in the firewall.
A phone hotspot is the fallback network for demos.

### 15.3 Research

```bash
cd Oyoon/research
python scripts/sensitivity.py  ../path/to/sweep.csv
python scripts/repeatability.py ../path/to/measurements.csv reference_pd.csv
python scripts/performance.py   logs/
```

---

## 16. Engineering decisions

All decisions are logged in `docs/decisions.md` with date and reason. The key ones:

| Area | Decision | Reason |
|---|---|---|
| Architecture | Maths in a pure Kotlin `:core` module shared by app and harness | Testable on a laptop; published numbers come from the code the app runs |
| Architecture | Fit scoring on the phone, not the server | Server is Python; keeps face data on device |
| Measurement | Store pixels, not millimetres, in snapshots | Enables the iris sweep without recapturing anyone |
| Measurement | Horizontal iris edge pairs only (469–471, 474–476) | Eyelids cover the top and bottom points |
| Measurement | Irises named A/B, not left/right | The frame is mirrored before inference |
| Measurement | Median over frames | One outlier frame cannot move the result |
| Gate | Fixed check order, first failure reported | One clear instruction for the user |
| Gate | Every face frame feeds the stability history, including rejected ones | Head movement also breaks stability |
| Gate | Head angles decoded in `:core` from the raw matrix | Formula is unit-tested |
| Camera | Same aspect-ratio strategy for preview and analysis | Overlays line up with the preview |
| Camera | Resolution: highest that stays smooth on mid-range phones | More iris pixels, less noisy scale |
| Try-on | No mirroring at draw time | Frames are mirrored before MediaPipe already |
| Try-on | Size from PD and iris-centre distance; height divided by cos(yaw) | Far less noisy than per-frame iris width; correct foreshortening |
| Try-on | Angle from the eye line | Sign always correct in image space |
| Try-on | Anchor offset in mm | Distance-independent placement |
| Try-on | Smooth ln(scale) | Symmetric response to approaching and receding |
| Try-on | Draw while the gate rejects | Turning the head is part of trying on |
| Fit | Penalties GOOD 0, OK 1, POOR 3; tie-break by total abs difference, then price | Poor fits dominate the order; deterministic ranking |
| Fit | Filters never reorder | Ranking stays based purely on fit |
| Fit | Borderline margin = measured repeatability | Confidence shown in the app is evidence-based |
| Fit | Tolerance values only from cited texts, "missing" otherwise | Never invent clinical numbers |
| Backend | Only approved frames served | Moderation gate before going live |
| Backend | Migrations at container start, seeding manual | Schema always current; no accidental test data |
| Backend | Job queue in PostgreSQL with `FOR UPDATE SKIP LOCKED` | Safe concurrent workers without Redis or Celery |
| Backend | Integers for printed sizes, decimals for ruler measurements | Matches how each value is obtained |
| Backend | Object storage treated as generic S3 | MinIO's Docker image stopped being published |
| Backend | Tests on SQLite with a JSON/JSONB variant | Fast tests without Docker |
| Scope | MongoDB, SAM, Hilt, Room, accounts, moderation and side sprites in FYP-II | Keep the five-week FYP-I achievable |

---

## 17. Limitations and threats to validity

- **2D sprite try-on.** Frames are flat images: no true 3D arms reaching the ears, no lens refraction
  or environment reflections, and lighting is approximated. Front and side sprites with cross-fading
  and face-oval occlusion cover typical head turns, but extreme angles look like an overlay.
- **As-worn depth checks.** Brow overlap and cheek clearance are estimated from 2D landmarks and shown
  with lower confidence; lens tilt is not assessed.
- **Iris constant.** Absolute millimetre values inherit the individual's deviation from 11.7 mm;
  Study 3 quantifies the consequence rather than removing it.
- **Near PD.** A phone-held measurement is a near PD; the relation to distance PD varies by person.
- **Depth bias.** Off-plane measurements (bridge, face sides) are biased by their depth relative to
  the eyes.
- **Tolerance sources.** Bands come from dispensing textbooks rather than a dedicated fitting study.
- **Sprite quality.** Thin metal and clear acetate frames are hard to segment; SAM reduces but does not
  remove failures, and moderation catches the rest.
- **Sample.** The study volunteers are a small, local sample.
- **Platform.** Android only; performance depends on device GPU support.

---

## 18. Future work

- **3D try-on:** per-frame 3D models (`.glb`) rendered with a real-time 3D engine, positioned by
  MediaPipe's facial transformation matrix, with the face mesh as an invisible occluder for correct
  arm hiding, lens shading and estimated lighting. This also enables lens-tilt and cheek-contact
  as-worn checks with high confidence.
- **Personal scale calibration:** an optional one-time calibration (card or known-PD entry) that
  replaces the population iris constant for that user, removing the main error source Study 3
  measures.
- **Pakistani facial-measurement dataset:** the measurement pipeline can collect anonymised
  anthropometric data for a population where little published data exists [10].
- **Near-to-distance PD conversion** modelled from study data.
- **Tolerance validation:** a fitting study with opticians to validate and refine the bands.
- **More platforms:** iOS client sharing the same domain logic through Kotlin Multiplatform.
- **Commerce integration:** orders and payments (deliberately excluded from this project).

---

## 19. Project timeline

| Phase | Period | Content |
|---|---|---|
| FYP-I | September 2026 – January 2027 | Literature review, system design, and five one-week sprints: (1) setup and first light, (2) measure a face, (3) capture, upload, tolerances, (4) every module working alone, (5) integration, demo and FYP-I report |
| FYP-II | February – June 2027 | Full app integration; full fit-scoring and ranking engine with filters; as-worn refinement; accounts, saved measurements and try-on history; complete vendor pipeline with moderation; deployment, load testing and end-to-end API testing; the three studies; research paper and final documentation |

**Sprint goals (FYP-I):**

| Sprint | Goal | Gate |
|---|---|---|
| 1 | Tools work, repo exists, the phone sees a face, the server answers | Landmarks and iris rings on a live face; `docker compose up` works on two laptops; both CI workflows green; contracts merged |
| 2 | Live PD in mm, only from frames that pass the gate; server serves a catalogue | Status chip explains every rejection; core tests green; API returns the seeded catalogue; landmark choices recorded |
| 3 | Measure produces a saved snapshot and stable values; vendor upload with background removal; real tolerance values | Snapshot file and four-value result screen; first PD comparison table; background removed from an uploaded photo; sourced tolerance bands |
| 4 | Fit scoring ranks with reasons; real-size frame on a live face; finished sprites; harness sweep | Three reasons per frame; real-size sprite follows the face; sprites with anchors for 10+ frames; `sweep.csv` from real snapshots |
| 5 | One flow on a real phone: measure → ranked frames → try-on; first research numbers; FYP-I report | Full demo against the server; measured numbers in the report; tagged `fyp1-demo` |

**Team responsibilities:**

| Member | Focus |
|---|---|
| Zafeer Mahmood (group leader) | Landmark tracking, head pose and validity gate, iris scale and measurement, Android app integration, repeatability and performance studies |
| Muhammad Kumail | Fit-scoring model and ranking engine, shared domain model, research harness and sensitivity analysis, try-on renderer with occlusion, as-worn refinement |
| Muhammad Saad Qazi | Backend (catalogue, REST API, databases), vendor submission flow and sprite worker, accounts and moderation, CI, deployment and API testing |

---

## 20. References

1. P. Thapa, S. Niraula, R. Thapa Magar, A. Singh, and S. Shrestha, "A Web-Based AR-Powered Virtual
   Eyewear Try-On System," *Int. J. Eng. Technol. (InJET)*, 2025.
2. M. Marelli, S. Bianco, and G. Ciocca, "Designing an AI-Based Virtual Try-On Web Application,"
   *Sensors*, vol. 22, no. 10, p. 3832, 2022.
3. Y. Wu, Y. Chen, D. Dellinger, and I. Cheng, "Real-Size Experience for Virtual Try-On," in *Proc.
   WSCG 2024*, CSRN 3401, 2024.
4. M. Marelli, S. Bianco, and G. Ciocca, "Faithful Fit, Markerless, 3D Eyeglasses Virtual Try-On," in
   *Proc. ICPR Workshops*, 2021.
5. S. Han, N. Jaafar, C. Stoakes, C. Hoopes, and M. Moshirfar, "Comparing the Effectiveness of
   Smartphone Applications in the Measurement of Interpupillary Distance," *Cureus*, vol. 15, no. 7,
   e42744, 2023.
6. "A Comparative Analysis of Interpupillary Distance Measurement Techniques," *Clin. Optom.*
   (Dovepress), 2024.
7. N. Husna and R. Fitriani, "Evaluation of Pupillary Distance Measurement Using Smartphone-Based
   Pupilometer," *J. Phys. Conf. Ser.*, vol. 2243, p. 012001, 2022.
8. "Head and Facial Anthropometry of the Indian Population for Designing a Spectacle Frame," *Indian
   J. Ophthalmol.*, 2023.
9. S. Buthelezi et al., "African Facial Anthropometry and Spectacle Frame Design: A Review," *Clin.
   Optom.*, 2025.
10. M. Alkhairy, A. Siddiqui, and Mazhar-ul-Hassan, "Orbitofacial Anthropometry in a Pakistani
    Population," *Pak. J. Ophthalmol.*, vol. 32, no. 1, 2016.
11. R. Macedo and J. A. Apolinário, "Occlusion Handling in Augmented Reality: Past, Present and
    Future," *IEEE Trans. Vis. Comput. Graphics*, vol. 29, no. 2, pp. 1590–1609, 2023.
12. "ARShoe: Real-Time Augmented Reality Shoe Try-On System on Smartphones," arXiv:2108.10515, 2021.
13. Y. Kartynnik, A. Ablavatski, I. Grishchenko, and M. Grundmann, "Real-Time Facial Surface Geometry
    from Monocular Video on Mobile GPUs," in *Proc. CVPR Workshop on Computer Vision for AR/VR*, 2019;
    arXiv:1907.06724.
14. A. Ablavatski, A. Vakunov, I. Grishchenko, K. Raveendran, and M. Zhdanovich, "Real-Time Pupil
    Tracking from Monocular Video for Digital Puppetry," arXiv:2006.11341, 2020.
15. C. Lugaresi et al., "MediaPipe: A Framework for Building Perception Pipelines," arXiv:1906.08172,
    2019.
16. F. Rüfer, A. Schröder, and C. Erb, "White-to-White Corneal Diameter: Normal Values in Healthy
    Humans Obtained with the Orbscan II Topography System," *Cornea*, vol. 24, no. 3, pp. 259–261,
    2005.
17. G. Casiez, N. Roussel, and D. Vogel, "1 € Filter: A Simple Speed-Based Low-Pass Filter for Noisy
    Input in Interactive Systems," in *Proc. ACM CHI 2012*, Austin, TX, pp. 2527–2530.
18. ISO 8624:2020, *Ophthalmic Optics — Spectacle Frames — Measuring System and Vocabulary*, 4th ed.,
    International Organization for Standardization, Geneva, 2020.
19. ISO 21987:2017, *Ophthalmic Optics — Mounted Spectacle Lenses*, 2nd ed., International
    Organization for Standardization, Geneva, 2017.
20. C. W. Brooks and I. M. Borish, *System for Ophthalmic Dispensing*, 3rd ed. St. Louis, MO:
    Butterworth-Heinemann, 2007.
21. M. Jalie, *Ophthalmic Lenses and Dispensing*, 3rd ed. Edinburgh: Butterworth-Heinemann, 2008.
22. A. Saltelli, M. Ratto, T. Andres, F. Campolongo, J. Cariboni, D. Gatelli, M. Saisana, and
    S. Tarantola, *Global Sensitivity Analysis: The Primer*. Chichester, U.K.: Wiley, 2008.
23. M. G. Kendall, "A New Measure of Rank Correlation," *Biometrika*, vol. 30, no. 1/2, pp. 81–93, 1938.
24. W. Webber, A. Moffat, and J. Zobel, "A Similarity Measure for Indefinite Rankings," *ACM Trans.
    Inf. Syst.*, vol. 28, no. 4, art. 20, 2010.
25. X. Qin, Z. Zhang, C. Huang, M. Dehghan, O. R. Zaiane, and M. Jagersand, "U²-Net: Going Deeper with
    Nested U-Structure for Salient Object Detection," *Pattern Recognition*, vol. 106, art. 107404,
    2020.
26. A. Kirillov et al., "Segment Anything," in *Proc. IEEE/CVF Int. Conf. Computer Vision (ICCV)*,
    2023, pp. 4015–4026.
