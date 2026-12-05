# storage/

Sprite pictures (object storage). The database only holds their keys (`frame_sprites.storage_key`).

- `store.py`: `SpriteStore` with two versions: `R2SpriteStore` (Cloudflare R2, used when all four
  `R2_*` settings are set) and `LocalSpriteStore` (a folder served by the API under `/sprites`, for
  local development). Keys look like `frames/<frame_id>/<view>-v<version>.png` and are never
  overwritten.
- `urls.py`: builds `sprite_url` from a key: `SPRITE_BASE_URL` + key, or the API's own `/sprites`
  path when `SPRITE_BASE_URL` is empty.
