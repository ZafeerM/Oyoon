# :shared:feature-tryon

Android library (owned by the Android devs): the virtual try-on screens. Launched by `apps/tryon`
now and by the final `apps/oyoon` later. Root package `oyoon.feature.tryon`.

## What it does

1. **PD first.** The user types their PD (40–80 mm; saved on the phone). In the final app the PD
   screen hands it over instead. Debug builds also show the server address here.
2. **Try-on.** Front camera with the picked glasses drawn on the face at their **real size**: the
   sprite's full width is drawn as the frame's `total_width_mm` at the live iris scale. The lens
   centres sit on the pupils and the glasses turn, nod and tilt with the head (3D), smoothed so
   they do not jitter. They fade out between 30° and 45° of turn and are hidden past that.
   Frames with a 3D model (`model_url`, gold "3D" tag in the picker) are drawn from the model,
   arms included, with the model's photo texture and smooth (rounded) shading; others from the
   flat picture.
3. **Frame picker and rating.** Frames along the bottom, best fit first (or catalogue order). The
   card shows name, sizes, price and two checks: **PD** (frame PD = lens + bridge, minus your PD)
   and **width** (frame width minus your face width, measured live). Each is Good / OK / Poor
   from the tolerance bands. Each check shows the numbers behind it (for example frame PD 70 =
   lens 52 + bridge 18 vs your 64), what that means for the wearer and why it got its rating, and
   a small bar with the Good (green) and OK (amber) ranges and a tick at your value. While the
   bands are placeholders it says "not rated yet".

## Layout (layers)

- `TryOnActivity.kt`: wiring only. Camera and face tracking (`:shared:tracking`), head tracking,
  placement, 3D drawing and ratings (`:shared:core`), data and screens (below). Debug builds log
  the head pose once a second (`pose yaw=…`) to check the axes on a phone.
- `data/`: the catalogue, pictures and models.
  - `CatalogueRepository`: `GET /frames` (all pages) and `GET /tolerance-bands`; keeps the last
    good copy on the phone so the app opens offline.
  - `CatalogueJson`: API JSON to `:shared:core` types (`CatalogueFrame`, `ToleranceBand`).
  - `SpriteCache`: pictures load only when needed (the picked frame and the cards on screen), then
    stay in memory and on disk. A sprite URL never changes its picture, so the disk copy never
    goes stale.
  - `ModelCache`: the same for `.glb` 3D models, read with `GlbReader`. A model that fails or is
    refused falls back to the picture. The texture is decoded once, with a white strip added
    below it so untextured parts draw in the same single `drawVertices` call.
  - `TryOnPrefs`: the PD and, in debug builds, the server address.
- `ui/`: `PdEntryScreen`, `TryOnScreen` (picker, fit card, status), `GlassesOverlay` (maps
  camera pixels to the screen; warps the picture onto its four corners, or draws the model's
  triangles), `TryOnUiState`.

No maths here: placement, smoothing and fit scoring are in `:shared:core` (`tryon/`, `filter/`,
`fit/`) and have unit tests. No extra libraries: networking uses `HttpURLConnection` and
`org.json`, which Android already has.

## Running against a local server

The default server is `http://127.0.0.1:8000`. With the phone on USB or wireless debugging,
forward the port so that address reaches the laptop (start the server as in `server/README.md`):

```bash
adb reverse tcp:8000 tcp:8000
```

Or type `http://<laptop IP>:8000` in the debug server field. Plain `http` is only allowed in debug
builds (`apps/tryon/src/debug/AndroidManifest.xml`).
