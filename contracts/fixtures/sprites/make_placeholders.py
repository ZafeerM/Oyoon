"""Draws placeholder glasses sprites for the sample frames in ../catalogue.json.

These are drawings, not photos: they exist so the server, the seed and the try-on app can be built
and tested before real sprites are made. Each sprite is drawn at the frame's real sizes, so the
sprite's full width is the frame's total_width_mm, and its anchors are fractions (0 to 1) of the
image size, as the contract requires.

Run from server/ (needs Pillow, which is in server/requirements.txt):
    .venv/Scripts/python ../contracts/fixtures/sprites/make_placeholders.py

Writes frames/<id>/front-v1.png here and rewrites ../sprites.json.
"""

import json
from pathlib import Path

from PIL import Image, ImageDraw

HERE = Path(__file__).resolve().parent
CATALOGUE = HERE.parent / "catalogue.json"
SPRITES_JSON = HERE.parent / "sprites.json"

WIDTH_PX = 1200
# Space above and below the lenses for the brow bar and the frame edge.
MARGIN_TOP_MM = 6.0
MARGIN_BOTTOM_MM = 4.0
COLOURS = {"black": (22, 22, 24, 255), "gold": (196, 160, 62, 255), "silver": (176, 182, 190, 255)}
LENS_TINT = (120, 150, 170, 40)


def draw_sprite(frame: dict) -> tuple[Image.Image, dict]:
    total = frame["total_width_mm"]
    lens_w = frame["lens_width_mm"]
    lens_h = frame["lens_height_mm"]
    bridge = frame["bridge_mm"]
    k = WIDTH_PX / total  # px per mm
    height_px = round((lens_h + MARGIN_TOP_MM + MARGIN_BOTTOM_MM) * k)

    img = Image.new("RGBA", (WIDTH_PX, height_px), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    colour = COLOURS.get(frame["colour"], (40, 40, 40, 255))
    stroke = round((4.0 if frame["material"] == "acetate" else 1.6) * k)

    cx = WIDTH_PX / 2
    top = MARGIN_TOP_MM * k
    bottom = top + lens_h * k
    half_bridge = bridge * k / 2
    left_lens = (cx - half_bridge - lens_w * k, top, cx - half_bridge, bottom)
    right_lens = (cx + half_bridge, top, cx + half_bridge + lens_w * k, bottom)

    for box in (left_lens, right_lens):
        if frame["shape"] == "round":
            d.ellipse(box, fill=LENS_TINT, outline=colour, width=stroke)
        elif frame["shape"] == "aviator":
            x0, y0, x1, y1 = box
            inner = x1 if box is left_lens else x0
            outer = x0 if box is left_lens else x1
            # Flat top, wide outer corner, rounded drop towards the nose.
            pts = [(outer, y0), (inner, y0), (inner, y0 + (y1 - y0) * 0.55),
                   ((inner * 0.7 + outer * 0.3), y1), ((inner * 0.25 + outer * 0.75), y1 - (y1 - y0) * 0.1),
                   (outer, y0 + (y1 - y0) * 0.45)]
            d.polygon(pts, fill=LENS_TINT, outline=colour, width=stroke)
        else:
            d.rounded_rectangle(box, radius=round(6 * k), fill=LENS_TINT, outline=colour, width=stroke)

    # Bridge, plus a brow bar for aviators.
    bridge_y = top + lens_h * k * 0.22
    d.line([(left_lens[2], bridge_y), (right_lens[0], bridge_y)], fill=colour, width=stroke)
    if frame["shape"] == "aviator":
        d.line([(left_lens[0] + lens_w * k * 0.15, top - stroke), (right_lens[2] - lens_w * k * 0.15, top - stroke)],
               fill=colour, width=max(2, stroke // 2))

    # End pieces out to the hinges at the full frame width.
    hinge_y = top + lens_h * k * 0.18
    d.line([(0, hinge_y), (left_lens[0], hinge_y)], fill=colour, width=stroke)
    d.line([(right_lens[2], hinge_y), (WIDTH_PX - 1, hinge_y)], fill=colour, width=stroke)

    def frac(x: float, y: float) -> list[float]:
        return [round(x / WIDTH_PX, 4), round(y / height_px, 4)]

    mid_y = (top + bottom) / 2
    anchors = {
        "bridge": frac(cx, bridge_y),
        "lens_left": frac((left_lens[0] + left_lens[2]) / 2, mid_y),
        "lens_right": frac((right_lens[0] + right_lens[2]) / 2, mid_y),
        "hinge_left": frac(0, hinge_y),
        "hinge_right": frac(WIDTH_PX, hinge_y),
    }
    return img, anchors


def main() -> None:
    frames = json.loads(CATALOGUE.read_text(encoding="utf-8"))
    rows = []
    for frame in frames:
        img, anchors = draw_sprite(frame)
        key = f"frames/{frame['id']}/front-v1.png"
        out = HERE / key
        out.parent.mkdir(parents=True, exist_ok=True)
        img.save(out, optimize=True)
        rows.append({
            "frame_id": frame["id"],
            "view": "front",
            "version": 1,
            "storage_key": key,
            "width_px": img.width,
            "height_px": img.height,
            "anchors": anchors,
            "is_current": True,
        })
        print(f"{key}: {img.width}x{img.height}, {out.stat().st_size // 1024} KB")
    SPRITES_JSON.write_text(json.dumps(rows, indent=2) + "\n", encoding="utf-8")
    print(f"wrote {SPRITES_JSON}")


if __name__ == "__main__":
    main()
