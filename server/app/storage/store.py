"""Where sprite pictures are written: Cloudflare R2 when configured, else a local folder.

Both use the same keys ("frames/<frame_id>/<view>-v<version>.png"), so moving from local
development to R2 only changes settings. Pictures are never overwritten: a new upload gets a new
version and a new key, so phones can cache each key forever.
"""

from pathlib import Path
from typing import Protocol

from app.config import settings

# Every sprite key is a new file, so caches may keep it forever.
CACHE_CONTROL = "public, max-age=31536000, immutable"


class SpriteStore(Protocol):
    def put(self, key: str, data: bytes, content_type: str) -> None: ...


class LocalSpriteStore:
    """Writes into a folder that the API serves under /sprites (local development)."""

    def __init__(self, root: Path) -> None:
        self.root = root

    def put(self, key: str, data: bytes, content_type: str) -> None:
        path = (self.root / key).resolve()
        if not path.is_relative_to(self.root.resolve()):
            raise ValueError(f"key {key!r} leaves the sprite folder")
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_bytes(data)


class R2SpriteStore:
    """Cloudflare R2 through its S3-compatible API."""

    def __init__(self, endpoint: str, access_key_id: str, secret_access_key: str, bucket: str) -> None:
        import boto3  # Only needed when R2 is configured.

        self.bucket = bucket
        self.client = boto3.client(
            "s3",
            endpoint_url=endpoint,
            aws_access_key_id=access_key_id,
            aws_secret_access_key=secret_access_key,
            region_name="auto",
        )

    def put(self, key: str, data: bytes, content_type: str) -> None:
        self.client.put_object(
            Bucket=self.bucket, Key=key, Body=data, ContentType=content_type, CacheControl=CACHE_CONTROL
        )


def get_sprite_store() -> SpriteStore:
    """FastAPI dependency: the configured store."""
    if settings.r2_enabled:
        return R2SpriteStore(
            settings.r2_endpoint, settings.r2_access_key_id, settings.r2_secret_access_key, settings.r2_bucket
        )
    return LocalSpriteStore(settings.local_sprites_dir)


def sprite_key(frame_id: str, view: str, version: int) -> str:
    """Object key for one sprite version, e.g. "frames/f-0007/front-v2.png"."""
    return f"frames/{frame_id}/{view}-v{version}.png"


def model_key(frame_id: str, version: int) -> str:
    """Object key for one 3D model version, e.g. "frames/f-0007/model-v1.glb"."""
    return f"frames/{frame_id}/model-v{version}.glb"
