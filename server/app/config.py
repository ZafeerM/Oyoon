"""Settings read from environment variables (see docker-compose.yml and server/README.md)."""

from pathlib import Path

from pydantic import field_validator
from pydantic_settings import BaseSettings

# server/app/config.py -> the repo root is two levels above server/.
_REPO_ROOT = Path(__file__).resolve().parents[2]


class Settings(BaseSettings):
    database_url: str = "postgresql+psycopg://oyoon:oyoon@localhost:5432/oyoon"
    # Public base URL of the sprites bucket; a sprite_url is this + "/" + storage_key.
    # Empty: sprites are served by this API under /sprites (local development), and the URL is
    # built from the address the phone used to reach the API.
    sprite_base_url: str = ""
    # Folder holding the contracts/ files (catalogue, sprites, tolerance bands) used for seeding.
    contracts_dir: Path = _REPO_ROOT / "contracts"
    # Local sprite folder (same layout as the bucket), used when R2 is not configured: uploads are
    # written here and served under /sprites. Default: the placeholder sprites in contracts/.
    local_sprites_dir: Path = _REPO_ROOT / "contracts" / "fixtures" / "sprites"

    # Cloudflare R2 (S3-compatible). All four set: uploads go to R2; otherwise to local_sprites_dir.
    r2_endpoint: str = ""
    r2_access_key_id: str = ""
    r2_secret_access_key: str = ""
    r2_bucket: str = ""

    # Key for POST /admin/... (header X-Admin-Key). Empty: uploads are turned off (503).
    admin_api_key: str = ""

    # Sprite upload rules (contracts/fixtures/README.md).
    sprite_min_width_px: int = 1000
    sprite_max_width_px: int = 2000
    sprite_max_bytes: int = 1_000_000
    # 3D model (.glb) upload limit (contracts/fixtures/README.md).
    model_max_bytes: int = 2_000_000

    @field_validator("database_url")
    @classmethod
    def _use_psycopg(cls, url: str) -> str:
        """Hosts such as Render give postgres:// or postgresql:// URLs; SQLAlchemy needs the driver."""
        for prefix in ("postgres://", "postgresql://"):
            if url.startswith(prefix):
                return "postgresql+psycopg://" + url[len(prefix):]
        return url

    @property
    def r2_enabled(self) -> bool:
        return all((self.r2_endpoint, self.r2_access_key_id, self.r2_secret_access_key, self.r2_bucket))


settings = Settings()
