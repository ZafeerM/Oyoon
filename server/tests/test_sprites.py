"""Sprites: the frames list joins each frame to its current sprite; uploads follow the rules."""

import io
import json
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from PIL import Image
from sqlalchemy import event, select
from sqlalchemy.orm import Session

from app.config import settings
from app.main import app
from app.models.tables import FrameSprite
from app.storage.store import LocalSpriteStore, get_sprite_store

SPRITES = json.loads((settings.contracts_dir / "fixtures" / "sprites.json").read_text(encoding="utf-8"))
FRAME_ID = SPRITES[0]["frame_id"]
ANCHORS = json.dumps(SPRITES[0]["anchors"])
ADMIN_KEY = "test-admin-key"


def png(width: int = 1200, height: int = 400, mode: str = "RGBA", fmt: str = "PNG") -> bytes:
    buf = io.BytesIO()
    Image.new(mode, (width, height), (0, 0, 0, 0) if mode == "RGBA" else (0, 0, 0)).save(buf, format=fmt)
    return buf.getvalue()


@pytest.fixture
def store_dir(tmp_path: Path) -> Path:
    app.dependency_overrides[get_sprite_store] = lambda: LocalSpriteStore(tmp_path)
    return tmp_path


@pytest.fixture
def admin(monkeypatch) -> dict[str, str]:
    monkeypatch.setattr(settings, "admin_api_key", ADMIN_KEY)
    return {"X-Admin-Key": ADMIN_KEY}


def upload(client: TestClient, headers: dict, data: bytes | None = None, anchors: str = ANCHORS, frame_id: str = FRAME_ID):
    files = {"file": ("sprite.png", data if data is not None else png(), "image/png")}
    return client.post(f"/admin/frames/{frame_id}/sprites", headers=headers, files=files, data={"anchors": anchors})


# Reading


def test_frames_carry_their_current_sprite(client: TestClient) -> None:
    frames = {f["id"]: f for f in client.get("/frames").json()}
    for row in SPRITES:
        frame = frames[row["frame_id"]]
        assert frame["sprite_url"].endswith("/sprites/" + row["storage_key"])
        assert frame["anchors"] == row["anchors"]


def test_local_sprite_is_served(client: TestClient) -> None:
    url = client.get(f"/frames/{FRAME_ID}").json()["sprite_url"]
    response = client.get(url)
    assert response.status_code == 200
    assert response.headers["content-type"] == "image/png"


def test_frame_without_current_sprite_has_no_url(client: TestClient, db: Session) -> None:
    for sprite in db.scalars(select(FrameSprite).where(FrameSprite.frame_id == FRAME_ID)):
        sprite.is_current = False
    db.commit()
    body = client.get(f"/frames/{FRAME_ID}").json()
    assert body["sprite_url"] is None
    assert body["anchors"] is None


def test_frames_are_paged(client: TestClient) -> None:
    all_ids = [f["id"] for f in client.get("/frames").json()]
    assert [f["id"] for f in client.get("/frames?limit=1&offset=1").json()] == all_ids[1:2]
    assert client.get("/frames?limit=0").status_code == 422
    assert client.get("/frames?limit=201").status_code == 422


def test_frame_list_is_one_query(client: TestClient, db: Session) -> None:
    statements: list[str] = []
    engine = db.get_bind()
    listener = lambda conn, cursor, stmt, *args: statements.append(stmt)  # noqa: E731
    event.listen(engine, "before_cursor_execute", listener)
    try:
        assert len(client.get("/frames").json()) == len(SPRITES)
    finally:
        event.remove(engine, "before_cursor_execute", listener)
    assert len([s for s in statements if s.lstrip().upper().startswith("SELECT")]) == 1


# Uploading


def test_upload_off_without_admin_key(client: TestClient, store_dir: Path) -> None:
    assert upload(client, {"X-Admin-Key": "anything"}).status_code == 503


def test_upload_needs_the_right_key(client: TestClient, store_dir: Path, admin: dict) -> None:
    assert upload(client, {"X-Admin-Key": "wrong"}).status_code == 401
    assert upload(client, {}).status_code == 401


def test_upload_unknown_frame(client: TestClient, store_dir: Path, admin: dict) -> None:
    assert upload(client, admin, frame_id="nope").status_code == 404


@pytest.mark.parametrize(
    ("data", "words"),
    [
        (png(fmt="JPEG", mode="RGB"), "must be PNG"),
        (png(mode="RGB"), "no transparency"),
        (png(width=800), "px wide"),
        (png(width=1200, height=1300), "wider than it is tall"),
        (b"not an image", "not a readable image"),
    ],
)
def test_upload_refuses_bad_pictures(client: TestClient, store_dir: Path, admin: dict, data: bytes, words: str) -> None:
    response = upload(client, admin, data=data)
    assert response.status_code == 422
    assert words in response.json()["detail"]


def test_upload_refuses_large_files(client: TestClient, store_dir: Path, admin: dict, monkeypatch) -> None:
    monkeypatch.setattr(settings, "sprite_max_bytes", 100)
    response = upload(client, admin)
    assert response.status_code == 422
    assert "limit" in response.json()["detail"]


@pytest.mark.parametrize(
    "anchors",
    [
        "{not json",
        json.dumps({k: v for k, v in SPRITES[0]["anchors"].items() if k != "bridge"}),
        json.dumps({**SPRITES[0]["anchors"], "bridge": [1.5, 0.3]}),
        json.dumps({**SPRITES[0]["anchors"], "nose": [0.5, 0.3]}),
    ],
)
def test_upload_refuses_bad_anchors(client: TestClient, store_dir: Path, admin: dict, anchors: str) -> None:
    response = upload(client, admin, anchors=anchors)
    assert response.status_code == 422
    assert "anchors" in response.json()["detail"]


def test_upload_adds_a_current_version(client: TestClient, db: Session, store_dir: Path, admin: dict) -> None:
    response = upload(client, admin)
    assert response.status_code == 201
    body = response.json()
    assert body["version"] == 2  # version 1 is seeded
    assert body["storage_key"] == f"frames/{FRAME_ID}/front-v2.png"
    assert body["is_current"] is True
    assert (body["width_px"], body["height_px"]) == (1200, 400)
    assert (store_dir / body["storage_key"]).is_file()

    rows = db.scalars(select(FrameSprite).where(FrameSprite.frame_id == FRAME_ID).order_by(FrameSprite.version)).all()
    assert [(r.version, r.is_current) for r in rows] == [(1, False), (2, True)]
    assert client.get(f"/frames/{FRAME_ID}").json()["sprite_url"].endswith("/front-v2.png")


def test_unapproved_frame_can_get_a_sprite(client: TestClient, db: Session, store_dir: Path, admin: dict) -> None:
    from app.models.tables import Frame

    db.get(Frame, FRAME_ID).approved = False
    db.commit()
    assert upload(client, admin).status_code == 201
    assert client.get(f"/frames/{FRAME_ID}").status_code == 404
