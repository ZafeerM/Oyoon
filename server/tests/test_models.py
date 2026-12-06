"""3D models: uploads follow the .glb rules, and the frames list carries the current model."""

import json
import struct
from pathlib import Path

import pytest
from fastapi.testclient import TestClient
from sqlalchemy import select
from sqlalchemy.orm import Session

from app.config import settings
from app.main import app
from app.models.tables import FrameModel
from app.storage.store import LocalSpriteStore, get_sprite_store

FRAME_ID = json.loads((settings.contracts_dir / "fixtures" / "sprites.json").read_text(encoding="utf-8"))[0]["frame_id"]
ADMIN_KEY = "test-admin-key"


def glb(doc: dict | None = None, version: int = 2, magic: bytes = b"glTF", extra: int = 0) -> bytes:
    """A .glb with only a JSON chunk (the server does not read the binary chunk)."""
    body = json.dumps(doc if doc is not None else {"asset": {"version": "2.0"}, "meshes": [{"primitives": []}]}).encode()
    body += b" " * ((4 - len(body) % 4) % 4)
    total = 12 + 8 + len(body)
    return magic + struct.pack("<II", version, total + extra) + struct.pack("<II", len(body), 0x4E4F534A) + body


@pytest.fixture
def store_dir(tmp_path: Path) -> Path:
    app.dependency_overrides[get_sprite_store] = lambda: LocalSpriteStore(tmp_path)
    return tmp_path


@pytest.fixture
def admin(monkeypatch) -> dict[str, str]:
    monkeypatch.setattr(settings, "admin_api_key", ADMIN_KEY)
    return {"X-Admin-Key": ADMIN_KEY}


def upload(client: TestClient, headers: dict, data: bytes | None = None, frame_id: str = FRAME_ID):
    files = {"file": ("frame.glb", data if data is not None else glb(), "model/gltf-binary")}
    return client.post(f"/admin/frames/{frame_id}/model", headers=headers, files=files)


def test_frames_without_a_model_have_no_model_url(client: TestClient) -> None:
    assert all(f["model_url"] is None for f in client.get("/frames").json())


def test_upload_needs_the_right_key(client: TestClient, store_dir: Path, admin: dict) -> None:
    assert upload(client, {"X-Admin-Key": "wrong"}).status_code == 401


def test_upload_unknown_frame(client: TestClient, store_dir: Path, admin: dict) -> None:
    assert upload(client, admin, frame_id="nope").status_code == 404


@pytest.mark.parametrize(
    ("data", "words"),
    [
        (b"hello, not a model at all", "not a .glb"),
        (glb(magic=b"GLTF"), "not a .glb"),
        (glb(version=1), "must be 2"),
        (glb(extra=8), "cut short"),
        (glb()[:-4], "cut short"),
        (glb(doc={"asset": {"version": "2.0"}}), "no mesh"),
    ],
)
def test_upload_refuses_bad_files(client: TestClient, store_dir: Path, admin: dict, data: bytes, words: str) -> None:
    response = upload(client, admin, data=data)
    assert response.status_code == 422
    assert words in response.json()["detail"]


def test_upload_refuses_large_files(client: TestClient, store_dir: Path, admin: dict, monkeypatch) -> None:
    monkeypatch.setattr(settings, "model_max_bytes", 40)
    response = upload(client, admin)
    assert response.status_code == 422
    assert "limit" in response.json()["detail"]


def test_upload_adds_a_current_version(client: TestClient, db: Session, store_dir: Path, admin: dict) -> None:
    first = upload(client, admin)
    assert first.status_code == 201
    assert first.json()["storage_key"] == f"frames/{FRAME_ID}/model-v1.glb"
    second = upload(client, admin).json()
    assert second["version"] == 2
    assert (store_dir / second["storage_key"]).is_file()

    rows = db.scalars(select(FrameModel).where(FrameModel.frame_id == FRAME_ID).order_by(FrameModel.version)).all()
    assert [(r.version, r.is_current) for r in rows] == [(1, False), (2, True)]
    frame = client.get(f"/frames/{FRAME_ID}").json()
    assert frame["model_url"].endswith("/model-v2.glb")
    # The sprite stays: the app needs it for the picker and as a fallback.
    assert frame["sprite_url"] is not None
