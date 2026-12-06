# contracts/

Shared by everyone and **owned by QA**. This is the only thing `android/` and `server/` share.

- `openapi.yaml`: API contract
- `snapshot.schema.json`: snapshot file format
- `tolerance-bands.json`: fit tolerances, each with its source. The try-on app reads the `pd` and
  `width` rows; a row whose source starts with `PLACEHOLDER` is shown as "not rated yet".
- `fixtures/`: sample snapshots, catalogue, sprites (see [fixtures/README.md](fixtures/README.md))

Changes here affect both sides. Get QA review before merging.
