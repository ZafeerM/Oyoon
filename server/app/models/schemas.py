"""API request/response shapes (developer guide section 4.6, contracts/openapi.yaml)."""

from typing import Annotated, Any

from pydantic import BaseModel, ConfigDict, Field

# One anchor point: [x, y] as fractions (0 to 1) of the sprite's width and height.
Fraction = Annotated[float, Field(ge=0.0, le=1.0)]
Point = Annotated[list[Fraction], Field(min_length=2, max_length=2)]


class Anchors(BaseModel):
    """Key points on a sprite. Unknown keys are refused so typos are caught at upload."""

    model_config = ConfigDict(extra="forbid")

    bridge: Point
    lens_left: Point
    lens_right: Point
    hinge_left: Point
    hinge_right: Point


class FrameOut(BaseModel):
    id: str
    name: str
    lens_width_mm: int
    lens_height_mm: float
    bridge_mm: int
    temple_length_mm: int
    total_width_mm: float
    shape: str
    material: str
    colour: str
    price_rs: int
    # The current front sprite, or null if the frame has none yet.
    sprite_url: str | None
    anchors: dict[str, Any] | None
    # The current 3D model (.glb), or null: the app then draws the sprite.
    model_url: str | None = None


class ModelOut(BaseModel):
    frame_id: str
    version: int
    storage_key: str
    size_bytes: int
    is_current: bool
    model_url: str


class SpriteOut(BaseModel):
    frame_id: str
    view: str
    version: int
    storage_key: str
    width_px: int
    height_px: int
    anchors: dict[str, Any]
    is_current: bool
    sprite_url: str


class ToleranceBandOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    check: str
    good_min_mm: float
    good_max_mm: float
    ok_min_mm: float
    ok_max_mm: float
    source: str
