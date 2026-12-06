# server/

Python backend. **Open this folder in VS Code / PyCharm.** Built and run separately from `android/`.
The two sides talk only over HTTP(S), using [`../contracts/openapi.yaml`](../contracts/openapi.yaml).

- `app/`: FastAPI service, in layers (each layer only calls the ones below it):
  - `api/`: routes. Parse the request, call a service or a query, shape the response. No SQL.
  - `services/`: rules and workflows (for example the sprite upload checks).
  - `db/`: sessions and every query (`queries.py`).
  - `storage/`: sprite pictures in Cloudflare R2 or a local folder, and their URLs.
  - `models/`: database tables (`tables.py`) and request/response shapes (`schemas.py`).
  - `config.py`, `main.py`, `seed.py`.
- `migrations/`: Alembic migrations (applied automatically when the api container starts)
- `worker/`: sprite pipeline from vendor photos (not built yet)
- `tests/`: pytest
- `requirements.txt`, `Dockerfile`, `docker-compose.yml` (api + postgres)

## Database (Postgres)

Changes go through an Alembic migration in `migrations/versions/` **and** `app/models/tables.py`,
and this section is updated in the same change. Tests run the migrations on SQLite.

### `frames`: product details, one row per frame

| Column | Type | Notes |
|---|---|---|
| `id` | text(32), primary key | e.g. `f-0007` |
| `name` | text(200) | |
| `lens_width_mm`, `bridge_mm`, `temple_length_mm` | integer | Printed on the arm |
| `lens_height_mm`, `total_width_mm` | decimal | Measured with a ruler. `total_width_mm` is the sprite's full width |
| `shape`, `material`, `colour` | text(50) | |
| `price_rs` | integer | Rupees |
| `approved` | boolean, default false | Only approved frames are returned by `GET /frames` |
| `created_at`, `updated_at` | timestamp | |

### `frame_sprites`: pictures, one row per version

| Column | Type | Notes |
|---|---|---|
| `id` | UUID, primary key | |
| `frame_id` | text(32), links to `frames.id` | Deleted with the frame |
| `view` | text(20), default `front` | Only `front` for now |
| `version` | integer | 1, 2, 3 … per frame and view; an upload adds a version, nothing is overwritten |
| `storage_key` | text(300) | Key in R2 / the local folder: `frames/<frame_id>/<view>-v<version>.png` |
| `width_px`, `height_px` | integer | Picture size (0 = unknown, for pictures moved by migration 0002) |
| `anchors` | JSON | `bridge`, `lens_left`, `lens_right`, `hinge_left`, `hinge_right`, each `[x, y]` as 0–1 fractions of the picture |
| `is_current` | boolean | The version the app shows |
| `created_at` | timestamp | |

Rules: `(frame_id, view, version)` is unique, and at most one row per `(frame_id, view)` has
`is_current` (partial unique index). The frame list reads frames and their current front sprite
in **one join query** (`db/queries.py`); there is no ORM lazy loading, and a test checks it.

### `frame_models`: 3D models (.glb), one row per version

| Column | Type | Notes |
|---|---|---|
| `id` | UUID, primary key | |
| `frame_id` | text(32), links to `frames.id` | Deleted with the frame |
| `version` | integer | 1, 2, 3 … per frame; an upload adds a version, nothing is overwritten |
| `storage_key` | text(300) | Key in R2 / the local folder: `frames/<frame_id>/model-v<version>.glb` |
| `size_bytes` | integer | File size |
| `is_current` | boolean | The version the app draws |
| `created_at` | timestamp | |

Rules: `(frame_id, version)` is unique, and at most one row per `frame_id` has `is_current`
(partial unique index). Optional: a frame without a model is drawn from its sprite. The frame
list joins the current model in the same one query as the sprite.

### `tolerance_bands`: fit rating rules

| Column | Type | Notes |
|---|---|---|
| `check` | text(50), primary key | `pd` (frame PD = lens + bridge, minus user PD) or `width` (frame total width minus face width) |
| `good_min_mm`, `good_max_mm` | decimal | Range rated Good |
| `ok_min_mm`, `ok_max_mm` | decimal | Range rated OK; outside it is Poor |
| `source` | text | Where the numbers come from. `PLACEHOLDER…` = not set yet; the app shows "not rated yet" |

### Later: `vendor_submissions` and `jobs`

Exist for the vendor upload pipeline (photos and specs from shops, background work turning them
into sprites). Not used yet.

### Not in the database

The user's PD and ratings (kept and worked out on the phone; there are no user accounts) and the
pictures themselves (in R2).

## Sprite storage (Cloudflare R2)

- Bucket `oyoon-sprites`, public read. Keys `frames/<frame_id>/<view>-v<version>.png`, uploaded with
  `Cache-Control: public, max-age=31536000, immutable`. Files are never overwritten.
- Picture rules (checked on upload): PNG with transparency, 1000–2000 px wide, wider than tall,
  at most 1 MB. See [`../contracts/fixtures/README.md`](../contracts/fixtures/README.md).
- 3D models go in the same bucket as `frames/<frame_id>/model-v<version>.glb`
  (`model/gltf-binary`). The server checks it is a whole glTF 2.0 binary with a mesh and at most
  2 MB (`MODEL_MAX_BYTES`); the app checks the size and triangle count when it reads it.
- Without R2 settings (local development) uploads go to `LOCAL_SPRITES_DIR` and the API serves
  that folder under `/sprites`. By default that is the placeholder sprites in
  `contracts/fixtures/sprites/`.
- The R2 API key needs Object Read & Write on this bucket only. The phone never gets any key.

## Run with Docker

Needs Docker Desktop. From this `server/` folder:

```bash
docker compose up --build
```

The api container runs `alembic upgrade head` before starting, so all tables exist with no manual
steps. Load the catalogue, sprite rows and tolerance bands from `contracts/` (safe to run again):

```bash
docker compose exec api python -m app.seed
```

```bash
curl localhost:8000/frames
```

## Run without Docker (SQLite, for phone testing)

From this `server/` folder, after the venv steps below:

```bash
DATABASE_URL=sqlite:///./dev.db .venv/Scripts/python -m alembic upgrade head
```

```bash
DATABASE_URL=sqlite:///./dev.db .venv/Scripts/python -m app.seed
```

```bash
DATABASE_URL=sqlite:///./dev.db .venv/Scripts/python -m uvicorn app.main:app --host 0.0.0.0 --port 8000
```

A phone on the same Wi-Fi reaches it at `http://<laptop IP>:8000`. Windows may ask to allow
Python through the firewall.

## Run tests locally

Tests use an in-memory SQLite database, so they need no Docker or Postgres:

```bash
py -m venv .venv
```

```bash
.venv/Scripts/python -m pip install -r requirements.txt
```

```bash
.venv/Scripts/python -m pytest
```

(On macOS/Linux use `python3` and `.venv/bin/python`.)

## Endpoints

See [`../contracts/openapi.yaml`](../contracts/openapi.yaml) for the full shapes.

- `GET /health`: liveness check
- `GET /frames?limit=50&offset=0`: approved frames, one page, each with its current front sprite
  (`sprite_url`, `anchors`; null when there is none) and current 3D model (`model_url`, or null)
- `GET /frames/{id}`: one approved frame, or 404
- `GET /tolerance-bands`: contents of `contracts/tolerance-bands.json`
- `POST /admin/frames/{id}/sprites` (header `X-Admin-Key`, multipart `file` + `anchors` JSON text):
  checks the picture, stores it as a new version and makes it current. 401 wrong key, 404 no such
  frame, 422 rule broken (the message says which), 503 uploads off.
- `POST /admin/frames/{id}/model` (header `X-Admin-Key`, multipart `file`): same for a `.glb` 3D
  model. Same status codes.
- `GET /sprites/...`: the local sprite folder, only when `SPRITE_BASE_URL` is empty

## Deploy on Render

`render.yaml` (repo root) is a Render Blueprint: a free Postgres (`oyoon-db`) and the API
(`oyoon-api`, this folder's Dockerfile, branch `main`, Singapore). Migrations run on every start
(`start.sh`).

1. Render dashboard → **New → Blueprint** → pick the `Oyoon` repo → **Apply**.
2. Paste the secrets Render asks for (`SPRITE_BASE_URL`, the four `R2_*`, `ADMIN_API_KEY`), the
   same values as `server/.env`. `DATABASE_URL` is filled in from `oyoon-db` by Render.
3. After the first deploy, load the data from a laptop with the database's **External Database
   URL** (Render → `oyoon-db` → Connections):
   `DATABASE_URL=<external url> python -m app.seed` loads frames, sprite rows and tolerance bands;
   then upload 3D models with `POST /admin/frames/{id}/model`.

Notes: free web services sleep when idle (first request ~30–50 s); free Postgres is deleted
after about 30 days unless upgraded. Pushes to `main` that touch `server/` redeploy the API.

## Settings (environment variables, put secrets in `server/.env`, never in git)

- `DATABASE_URL`: SQLAlchemy URL (default: local Postgres). `postgres://` and `postgresql://`
  URLs (as Render gives them) get the `psycopg` driver added.
- `CONTRACTS_DIR`: folder with the `contracts/` files used by `app.seed`
- `SPRITE_BASE_URL`: public base URL of the R2 bucket (r2.dev link or own domain). Empty: the API
  serves `LOCAL_SPRITES_DIR` itself.
- `LOCAL_SPRITES_DIR`: sprite folder used without R2
- `R2_ENDPOINT` (`https://<account-id>.r2.cloudflarestorage.com`), `R2_ACCESS_KEY_ID`,
  `R2_SECRET_ACCESS_KEY`, `R2_BUCKET` (`oyoon-sprites`): all four set means uploads go to R2
- `ADMIN_API_KEY`: key for the admin endpoints; empty turns uploads off
- `MODEL_MAX_BYTES`: largest 3D model upload (default 2000000)
