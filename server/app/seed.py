"""Load the catalogue, sprites and tolerance bands from contracts/ into the database.

Run inside the api container:  python -m app.seed
Safe to run again: rows are inserted or updated by id / check name / sprite version.
Only sprite rows are loaded; the pictures stay where they are (contracts/fixtures/sprites/,
served locally, or already uploaded to R2 under the same keys).
"""

import json
import uuid
from pathlib import Path

from sqlalchemy.orm import Session

from app.config import settings
from app.db.session import SessionLocal
from app.models.tables import Frame, FrameSprite, ToleranceBand

FRAME_FIELDS = {
    "id", "name", "lens_width_mm", "lens_height_mm", "bridge_mm", "temple_length_mm",
    "total_width_mm", "shape", "material", "colour", "price_rs", "approved",
}
SPRITE_FIELDS = {"frame_id", "view", "version", "storage_key", "width_px", "height_px", "anchors", "is_current"}
BAND_FIELDS = {"check", "good_min_mm", "good_max_mm", "ok_min_mm", "ok_max_mm", "source"}

# Seeded sprite ids are derived from (frame, view, version), so seeding again updates the same row.
_SPRITE_NAMESPACE = uuid.UUID("6f1c9a52-3c1e-4d7a-9a51-0b7c2f3e8d41")


def _load(path: Path) -> list[dict]:
    with path.open(encoding="utf-8") as f:
        rows = json.load(f)
    if not isinstance(rows, list):
        raise ValueError(f"{path} must contain a JSON list")
    return rows


def _pick(row: dict, fields: set[str], path: Path) -> dict:
    unknown = set(row) - fields
    if unknown:
        name = row.get("id") or row.get("check") or row.get("storage_key")
        raise ValueError(f"{path}: unknown fields {sorted(unknown)} in row {name}")
    return row


def seeded_sprite_id(frame_id: str, view: str, version: int) -> uuid.UUID:
    return uuid.uuid5(_SPRITE_NAMESPACE, f"{frame_id}/{view}/{version}")


def seed(session: Session, contracts_dir: Path = settings.contracts_dir) -> tuple[int, int, int]:
    """Upserts frames, sprites and tolerance bands. Returns (frames, sprites, bands) loaded."""
    catalogue = contracts_dir / "fixtures" / "catalogue.json"
    sprites = contracts_dir / "fixtures" / "sprites.json"
    bands = contracts_dir / "tolerance-bands.json"

    frame_rows = [_pick(r, FRAME_FIELDS, catalogue) for r in _load(catalogue)]
    sprite_rows = [_pick(r, SPRITE_FIELDS, sprites) for r in _load(sprites)] if sprites.exists() else []
    band_rows = [_pick(r, BAND_FIELDS, bands) for r in _load(bands)]

    for row in frame_rows:
        session.merge(Frame(**row))
    session.flush()
    for row in sprite_rows:
        sprite_id = seeded_sprite_id(row["frame_id"], row["view"], row["version"])
        session.merge(FrameSprite(id=sprite_id, **row))
    for row in band_rows:
        session.merge(ToleranceBand(**row))
    session.commit()
    return len(frame_rows), len(sprite_rows), len(band_rows)


def main() -> None:
    with SessionLocal() as session:
        frames, sprites, bands = seed(session)
    print(f"Seeded {frames} frames, {sprites} sprites and {bands} tolerance bands from {settings.contracts_dir}")


if __name__ == "__main__":
    main()
