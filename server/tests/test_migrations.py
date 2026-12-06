"""The Alembic migrations create every table and move pictures into frame_sprites (run on SQLite)."""

from pathlib import Path

import pytest
from alembic import command
from alembic.config import Config
from sqlalchemy import create_engine, inspect, text

SERVER_DIR = Path(__file__).resolve().parents[1]
ALL_TABLES = {"frames", "frame_sprites", "frame_models", "tolerance_bands", "vendor_submissions", "jobs"}


@pytest.fixture
def cfg_url(tmp_path: Path) -> tuple[Config, str]:
    url = f"sqlite:///{tmp_path / 'migrate.db'}"
    cfg = Config(str(SERVER_DIR / "alembic.ini"))
    cfg.set_main_option("sqlalchemy.url", url)
    return cfg, url


def test_upgrade_head_creates_all_tables(cfg_url) -> None:
    cfg, url = cfg_url
    command.upgrade(cfg, "head")
    engine = create_engine(url)
    assert ALL_TABLES <= set(inspect(engine).get_table_names())
    frame_columns = {c["name"] for c in inspect(engine).get_columns("frames")}
    assert "updated_at" in frame_columns
    assert not {"sprite_key", "anchors"} & frame_columns


def test_downgrade_removes_tables(cfg_url) -> None:
    cfg, url = cfg_url
    command.upgrade(cfg, "head")
    command.downgrade(cfg, "base")
    assert not set(inspect(create_engine(url)).get_table_names()) & ALL_TABLES


INSERT_FRAME = text(
    "INSERT INTO frames (id, name, lens_width_mm, bridge_mm, temple_length_mm, lens_height_mm, total_width_mm,"
    " shape, material, colour, price_rs, sprite_key, anchors, approved)"
    " VALUES ('f-1', 'F', 52, 18, 140, 40, 135, 'round', 'metal', 'gold', 0, 'f-1/front.png',"
    " '{\"bridge\": [0.5, 0.3]}', 1)"
)


def test_pictures_move_to_frame_sprites_and_back(cfg_url) -> None:
    cfg, url = cfg_url
    command.upgrade(cfg, "0001")
    engine = create_engine(url)
    with engine.begin() as conn:
        conn.execute(INSERT_FRAME)

    command.upgrade(cfg, "head")
    with engine.connect() as conn:
        row = conn.execute(text("SELECT frame_id, view, version, storage_key, is_current FROM frame_sprites")).one()
    assert tuple(row) == ("f-1", "front", 1, "f-1/front.png", 1)

    command.downgrade(cfg, "0001")
    with engine.connect() as conn:
        key, anchors = conn.execute(text("SELECT sprite_key, anchors FROM frames WHERE id = 'f-1'")).one()
    assert key == "f-1/front.png"
    assert "bridge" in anchors
