"""Oyoon API entry point: uvicorn app.main:app"""

from fastapi import FastAPI
from fastapi.staticfiles import StaticFiles

from app.api.admin import router as admin_router
from app.api.catalogue import router as catalogue_router
from app.config import settings
from app.storage.urls import LOCAL_SPRITES_PATH

app = FastAPI(title="Oyoon API")
app.include_router(catalogue_router)
app.include_router(admin_router)

# Local development without R2: serve the sprite folder so phones on Wi-Fi can load pictures.
if not settings.sprite_base_url:
    settings.local_sprites_dir.mkdir(parents=True, exist_ok=True)
    app.mount(LOCAL_SPRITES_PATH, StaticFiles(directory=settings.local_sprites_dir), name="sprites")


@app.get("/health")
def health() -> dict[str, str]:
    """Liveness check."""
    return {"status": "ok"}
