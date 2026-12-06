"""Team-only endpoints, protected by the X-Admin-Key header."""

import secrets

from fastapi import APIRouter, Depends, File, Form, Header, HTTPException, Request, UploadFile
from sqlalchemy.orm import Session

from app.config import settings
from app.db.session import get_db
from app.models.schemas import ModelOut, SpriteOut
from app.services import frame_models, sprites
from app.storage.store import SpriteStore, get_sprite_store
from app.storage.urls import sprite_url

router = APIRouter(prefix="/admin")


def require_admin(x_admin_key: str | None = Header(default=None)) -> None:
    if not settings.admin_api_key:
        raise HTTPException(status_code=503, detail="uploads are turned off: ADMIN_API_KEY is not set")
    if x_admin_key is None or not secrets.compare_digest(x_admin_key, settings.admin_api_key):
        raise HTTPException(status_code=401, detail="missing or wrong X-Admin-Key")


@router.post("/frames/{frame_id}/sprites", response_model=SpriteOut, status_code=201,
             dependencies=[Depends(require_admin)])
async def upload_sprite(
    frame_id: str,
    request: Request,
    file: UploadFile = File(...),
    anchors: str = Form(...),
    view: str = Form("front"),
    db: Session = Depends(get_db),
    store: SpriteStore = Depends(get_sprite_store),
) -> SpriteOut:
    """Upload a new sprite version for a frame and make it current."""
    # Read one byte past the limit so an oversized file is refused without reading all of it.
    data = await file.read(settings.sprite_max_bytes + 1)
    try:
        sprite = sprites.upload_sprite(db, store, frame_id, view, data, anchors)
    except sprites.FrameNotFound:
        raise HTTPException(status_code=404, detail=f"frame {frame_id} not found")
    except sprites.SpriteRejected as e:
        raise HTTPException(status_code=422, detail=str(e))
    return SpriteOut(
        frame_id=sprite.frame_id,
        view=sprite.view,
        version=sprite.version,
        storage_key=sprite.storage_key,
        width_px=sprite.width_px,
        height_px=sprite.height_px,
        anchors=sprite.anchors,
        is_current=sprite.is_current,
        sprite_url=sprite_url(sprite.storage_key, str(request.base_url)),
    )


@router.post("/frames/{frame_id}/model", response_model=ModelOut, status_code=201,
             dependencies=[Depends(require_admin)])
async def upload_model(
    frame_id: str,
    request: Request,
    file: UploadFile = File(...),
    db: Session = Depends(get_db),
    store: SpriteStore = Depends(get_sprite_store),
) -> ModelOut:
    """Upload a new 3D model (.glb) version for a frame and make it current."""
    data = await file.read(settings.model_max_bytes + 1)
    try:
        model = frame_models.upload_model(db, store, frame_id, data)
    except sprites.FrameNotFound:
        raise HTTPException(status_code=404, detail=f"frame {frame_id} not found")
    except frame_models.ModelRejected as e:
        raise HTTPException(status_code=422, detail=str(e))
    return ModelOut(
        frame_id=model.frame_id,
        version=model.version,
        storage_key=model.storage_key,
        size_bytes=model.size_bytes,
        is_current=model.is_current,
        model_url=sprite_url(model.storage_key, str(request.base_url)),
    )
