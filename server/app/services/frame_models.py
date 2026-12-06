"""3D model upload: check the .glb file, store it, record a new current version.

The server only checks that the file is a whole glTF 2.0 binary with a mesh. The app checks the
rest when it reads the model (size in metres, triangle count) and falls back to the sprite if the
model is refused.
"""

import json
import struct

from sqlalchemy.orm import Session

from app.config import settings
from app.db import queries
from app.models.tables import Frame, FrameModel
from app.services.sprites import FrameNotFound
from app.storage.store import SpriteStore, model_key

GLB_MAGIC = 0x46546C67  # "glTF"
JSON_CHUNK = 0x4E4F534A  # "JSON"
CONTENT_TYPE = "model/gltf-binary"


class ModelRejected(Exception):
    """The file breaks the model rules; the message says which rule."""


def check_glb(data: bytes) -> None:
    """Raises ModelRejected unless [data] is a complete glTF 2.0 binary with at least one mesh."""
    if len(data) > settings.model_max_bytes:
        raise ModelRejected(f"file is {len(data)} bytes, the limit is {settings.model_max_bytes}")
    if len(data) < 20:
        raise ModelRejected("file is not a .glb model")
    magic, version, length = struct.unpack_from("<III", data, 0)
    if magic != GLB_MAGIC:
        raise ModelRejected("file is not a .glb model")
    if version != 2:
        raise ModelRejected(f"glTF version is {version}, it must be 2")
    if length != len(data):
        raise ModelRejected(f"file says it is {length} bytes but is {len(data)}: it was cut short or padded")
    chunk_length, chunk_type = struct.unpack_from("<II", data, 12)
    if chunk_type != JSON_CHUNK or 20 + chunk_length > len(data):
        raise ModelRejected("the first chunk of the file is not the JSON description")
    try:
        doc = json.loads(data[20 : 20 + chunk_length])
    except (UnicodeDecodeError, json.JSONDecodeError) as e:
        raise ModelRejected("the JSON description is not valid JSON") from e
    if not isinstance(doc, dict) or not doc.get("meshes"):
        raise ModelRejected("the model has no mesh")


def upload_model(db: Session, store: SpriteStore, frame_id: str, data: bytes) -> FrameModel:
    """Checks, stores and records a new model version, made current."""
    if db.get(Frame, frame_id) is None:
        raise FrameNotFound(frame_id)
    check_glb(data)

    version = queries.next_model_version(db, frame_id)
    key = model_key(frame_id, version)
    # File first: if storing fails, no database row points to a missing file.
    store.put(key, data, CONTENT_TYPE)
    model = queries.add_current_model(
        db, FrameModel(frame_id=frame_id, version=version, storage_key=key, size_bytes=len(data))
    )
    db.commit()
    return model
