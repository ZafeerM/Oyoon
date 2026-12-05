# services/

Rules and workflows that are more than one query: called by `api/`, they call `db/` and
`storage/`.

- `sprites.py`: sprite upload. Checks the picture (PNG with transparency, width limits, size
  limit) and the anchors, stores the file under a new version key, then records it as the
  current version.
