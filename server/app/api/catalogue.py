"""Catalogue endpoints (read only): frames and tolerance bands."""

from fastapi import APIRouter, Depends, HTTPException, Query, Request
from sqlalchemy.orm import Session

from app.db import queries
from app.db.session import get_db
from app.models.schemas import FrameOut, ToleranceBandOut
from app.models.tables import Frame, FrameModel, FrameSprite, ToleranceBand
from app.storage.urls import sprite_url

router = APIRouter()


def frame_out(frame: Frame, sprite: FrameSprite | None, model: FrameModel | None, base_url: str) -> FrameOut:
    return FrameOut(
        id=frame.id,
        name=frame.name,
        lens_width_mm=frame.lens_width_mm,
        lens_height_mm=frame.lens_height_mm,
        bridge_mm=frame.bridge_mm,
        temple_length_mm=frame.temple_length_mm,
        total_width_mm=frame.total_width_mm,
        shape=frame.shape,
        material=frame.material,
        colour=frame.colour,
        price_rs=frame.price_rs,
        sprite_url=sprite_url(sprite.storage_key, base_url) if sprite else None,
        anchors=sprite.anchors if sprite else None,
        model_url=sprite_url(model.storage_key, base_url) if model else None,
    )


@router.get("/frames", response_model=list[FrameOut])
def list_frames(
    request: Request,
    limit: int = Query(50, ge=1, le=200),
    offset: int = Query(0, ge=0),
    db: Session = Depends(get_db),
) -> list[FrameOut]:
    """Approved frames, one page at a time, each with its current front sprite and 3D model."""
    base = str(request.base_url)
    return [frame_out(f, s, m, base) for f, s, m in queries.list_approved_frames(db, limit, offset)]


@router.get("/frames/{frame_id}", response_model=FrameOut)
def get_frame(frame_id: str, request: Request, db: Session = Depends(get_db)) -> FrameOut:
    """One approved frame, or 404."""
    row = queries.get_approved_frame(db, frame_id)
    if row is None:
        raise HTTPException(status_code=404, detail=f"frame {frame_id} not found")
    return frame_out(*row, str(request.base_url))


@router.get("/tolerance-bands", response_model=list[ToleranceBandOut])
def list_tolerance_bands(db: Session = Depends(get_db)) -> list[ToleranceBand]:
    """Contents of contracts/tolerance-bands.json, as loaded into the database."""
    return queries.list_tolerance_bands(db)
