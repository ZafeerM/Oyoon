"""Database queries. Routes call these; they never build SQL themselves."""

from sqlalchemy import and_, func, select, update
from sqlalchemy.orm import Session

from app.models.tables import Frame, FrameModel, FrameSprite, ToleranceBand

FRONT = "front"

FrameRow = tuple[Frame, FrameSprite | None, FrameModel | None]


def _frames_with_current_files():
    # One query: each frame with its current front sprite and current 3D model (each or None). No
    # lazy loading, so there is never one extra query per frame.
    return (
        select(Frame, FrameSprite, FrameModel)
        .outerjoin(
            FrameSprite,
            and_(FrameSprite.frame_id == Frame.id, FrameSprite.view == FRONT, FrameSprite.is_current.is_(True)),
        )
        .outerjoin(FrameModel, and_(FrameModel.frame_id == Frame.id, FrameModel.is_current.is_(True)))
    )


def list_approved_frames(db: Session, limit: int, offset: int) -> list[FrameRow]:
    """Approved frames ordered by id, one page, each with its current front sprite and model."""
    stmt = _frames_with_current_files().where(Frame.approved.is_(True)).order_by(Frame.id).limit(limit).offset(offset)
    return [(row[0], row[1], row[2]) for row in db.execute(stmt)]


def get_approved_frame(db: Session, frame_id: str) -> FrameRow | None:
    """One approved frame with its current front sprite and model, or None."""
    stmt = _frames_with_current_files().where(Frame.id == frame_id, Frame.approved.is_(True))
    row = db.execute(stmt).first()
    return (row[0], row[1], row[2]) if row else None


def list_tolerance_bands(db: Session) -> list[ToleranceBand]:
    return list(db.scalars(select(ToleranceBand).order_by(ToleranceBand.check)))


def next_sprite_version(db: Session, frame_id: str, view: str) -> int:
    """1 for a frame's first sprite of this view, else the highest version + 1."""
    highest = db.scalar(
        select(func.max(FrameSprite.version)).where(FrameSprite.frame_id == frame_id, FrameSprite.view == view)
    )
    return (highest or 0) + 1


def add_current_sprite(db: Session, sprite: FrameSprite) -> FrameSprite:
    """Saves [sprite] as the current one for its frame and view; the previous current one is kept
    as an old version. Caller commits."""
    db.execute(
        update(FrameSprite)
        .where(FrameSprite.frame_id == sprite.frame_id, FrameSprite.view == sprite.view)
        .values(is_current=False)
    )
    # Clear the old current row first: the unique "one current" index is checked per statement.
    db.flush()
    sprite.is_current = True
    db.add(sprite)
    db.flush()
    return sprite


def next_model_version(db: Session, frame_id: str) -> int:
    """1 for a frame's first model, else the highest version + 1."""
    highest = db.scalar(select(func.max(FrameModel.version)).where(FrameModel.frame_id == frame_id))
    return (highest or 0) + 1


def add_current_model(db: Session, model: FrameModel) -> FrameModel:
    """Saves [model] as its frame's current one; the previous current one is kept. Caller commits."""
    db.execute(update(FrameModel).where(FrameModel.frame_id == model.frame_id).values(is_current=False))
    db.flush()
    model.is_current = True
    db.add(model)
    db.flush()
    return model
