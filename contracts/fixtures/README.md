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

## 3D model rules (optional, per frame)

A frame may also have a 3D model. The app then draws the model (front and arms, turning with the
head) instead of the flat sprite; the sprite is still needed for the picker and as a fallback.

- glTF 2.0 binary (`.glb`), at most 2 MB and 20,000 triangles. Colours come from each material's
  base colour and roughness, times its base-colour texture if it has one. Put every texture in
  **one image** (an atlas, JPEG or PNG inside the `.glb`, at most 2048 px is drawn sharp) with
  float `TEXCOORD_0`; parts using a second image are drawn in their base colour. Vertex normals
  (`NORMAL`) are used for smooth shading, so rounded edges look rounded. Textured parts show the
  photo's own shine (no extra highlight); untextured parts get a highlight from their roughness.
  `alphaMode: BLEND` parts are drawn see-through (lenses).
- Units are **metres** (glTF standard). Full front width 80–220 mm, so a model made in millimetres
  is refused.
- Origin: midway between the two lens centres, on the back face of the front (the side facing the
  eyes). Axes: x to the right as seen from the front (the wearer's left), y up, z out of the
  front toward the viewer. The arms run back along -z.
- The app treats triangles more than 8 mm behind the front as arms, and shows each arm only when
  that side of the head turns toward the camera.
