"""Public URLs for sprites in storage."""

from app.config import settings

# Path where the API serves local sprites when no SPRITE_BASE_URL is set (see app/main.py).
LOCAL_SPRITES_PATH = "/sprites"


def sprite_url(storage_key: str | None, request_base_url: str = "") -> str | None:
    """URL of a sprite, or None if there is none.

    With SPRITE_BASE_URL set (R2): that base + "/" + key. Without it (local development): the
    API's own /sprites path, on the address the phone used ([request_base_url]), so a phone on
    Wi-Fi gets a URL it can reach.
    """
    if not storage_key:
        return None
    base = settings.sprite_base_url or (request_base_url.rstrip("/") + LOCAL_SPRITES_PATH)
    return f"{base.rstrip('/')}/{storage_key.lstrip('/')}"
