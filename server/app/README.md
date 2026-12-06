# app/

FastAPI service. Entry point is `main.py`. Layers, top to bottom (a layer only calls the ones
below it):

- `api/`: routes (`catalogue.py` read only, `admin.py` uploads). No SQL here.
- `services/`: rules and workflows (`sprites.py`: upload checks and versioning).
- `db/`: sessions (`session.py`) and every query (`queries.py`).
- `storage/`: sprite pictures (R2 or a local folder) and their URLs.
- `models/`: tables (`tables.py`) and request/response shapes (`schemas.py`).

The database tables are described in [`../README.md`](../README.md#database-postgres).
