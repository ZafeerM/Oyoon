# fixtures/

Sample snapshots, catalogue and photos used by tests on both sides and by `android/harness`.

- `catalogue.json`: frame rows for the `frames` table (product details only, no pictures).
- `sprites.json`: rows for the `frame_sprites` table: which picture belongs to which frame, its
  size in pixels and its anchors.
- `sprites/frames/<frame_id>/front-v<version>.png`: the pictures. The folder layout is the same as
  the R2 bucket, so `storage_key` works in both places.

The three sprites are **drawn placeholders**, not photos (`sprites/make_placeholders.py` draws them
at each sample frame's real sizes and rewrites `sprites.json`). Replace them with real sprites
together with the sample frames.

## Sprite rules

- PNG with a transparent background, straight front view, frame level, arms out of sight.
- 1000–2000 px wide, at most 1 MB, cropped tight: the picture's full width is `total_width_mm`.
- Anchors are fractions (0 to 1) of the picture's width and height, so resizing never breaks them:

```json
{"bridge": [0.50, 0.30], "lens_left": [0.24, 0.52], "lens_right": [0.76, 0.52],
 "hinge_left": [0.0, 0.27], "hinge_right": [1.0, 0.27]}
```

`lens_left` and `hinge_left` are on the left of the picture as it is stored.
