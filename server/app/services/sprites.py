"""Sprite upload: check the picture and anchors, store the file, record a new current version."""

import io
import json

from PIL import Image, UnidentifiedImageError
from pydantic import ValidationError
from sqlalchemy.orm import Session

from app.config import settings
from app.db import queries
from app.models.schemas import Anchors
from app.models.tables import Frame, FrameSprite
from app.storage.store import SpriteStore, sprite_key

VIEWS = {"front"}


class FrameNotFound(Exception):
    pass


class SpriteRejected(Exception):
    """The picture or anchors break the sprite rules; the message says which rule."""


def check_picture(data: bytes) -> tuple[int, int]:
    """Returns (width, height) of a valid sprite PNG, or raises SpriteRejected."""
    if len(data) > settings.sprite_max_bytes:
        raise SpriteRejected(f"file is {len(data)} bytes, the limit is {settings.sprite_max_bytes}")
    try:
        img = Image.open(io.BytesIO(data))
        img.verify()
        img = Image.open(io.BytesIO(data))
    except (UnidentifiedImageError, OSError, SyntaxError) as e:
        raise SpriteRejected("file is not a readable image") from e
    if img.format != "PNG":
        raise SpriteRejected(f"file is {img.format}, it must be PNG")
    has_alpha = img.mode in ("RGBA", "LA", "PA") or "transparency" in img.info
    if not has_alpha:
        raise SpriteRejected("PNG has no transparency; the background must be transparent")
    w, h = img.size
    if not settings.sprite_min_width_px <= w <= settings.sprite_max_width_px:
        raise SpriteRejected(
            f"picture is {w} px wide, it must be {settings.sprite_min_width_px}-{settings.sprite_max_width_px} px"
        )
    if h >= w:
        raise SpriteRejected(f"picture is {w}x{h}; a front view must be wider than it is tall")
    return w, h


def parse_anchors(text: str) -> dict:
    """Anchors JSON text to a dict with all five points as 0-1 fractions, or raises SpriteRejected."""
    try:
        return Anchors.model_validate(json.loads(text)).model_dump()
    except json.JSONDecodeError as e:
        raise SpriteRejected("anchors is not valid JSON") from e
    except ValidationError as e:
        problems = "; ".join(f"{'.'.join(map(str, err['loc']))}: {err['msg']}" for err in e.errors())
        raise SpriteRejected(f"anchors: {problems}") from e


def upload_sprite(db: Session, store: SpriteStore, frame_id: str, view: str, data: bytes, anchors_text: str) -> FrameSprite:
    """Checks, stores and records a new sprite version, made current. Works for unapproved frames
    too, so pictures can be added before a frame goes live."""
    if db.get(Frame, frame_id) is None:
        raise FrameNotFound(frame_id)
    if view not in VIEWS:
        raise SpriteRejected(f"view {view!r} is not supported; use one of {sorted(VIEWS)}")
    width, height = check_picture(data)
    anchors = parse_anchors(anchors_text)

    version = queries.next_sprite_version(db, frame_id, view)
    key = sprite_key(frame_id, view, version)
    # File first: if storing fails, no database row points to a missing picture.
    store.put(key, data, "image/png")
    sprite = queries.add_current_sprite(
        db,
        FrameSprite(
            frame_id=frame_id, view=view, version=version, storage_key=key,
            width_px=width, height_px=height, anchors=anchors,
        ),
    )
    db.commit()
    return sprite
