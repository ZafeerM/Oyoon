"""Split pictures out of frames: new frame_sprites table (one row per picture version).

frames.sprite_key and frames.anchors move to frame_sprites (as version 1, current, front view);
frames gets updated_at. Width and height of moved pictures are unknown and set to 0: upload them
again to fill them in.

Revision ID: 0002
Revises: 0001
Create Date: 2026-12-05
"""

import uuid

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import postgresql

revision = "0002"
down_revision = "0001"
branch_labels = None
depends_on = None

JsonB = sa.JSON().with_variant(postgresql.JSONB(), "postgresql")


def upgrade() -> None:
    sprites = op.create_table(
        "frame_sprites",
        sa.Column("id", sa.Uuid, primary_key=True),
        sa.Column("frame_id", sa.String(32), sa.ForeignKey("frames.id", ondelete="CASCADE"), nullable=False),
        sa.Column("view", sa.String(20), nullable=False, server_default="front"),
        sa.Column("version", sa.Integer, nullable=False),
        sa.Column("storage_key", sa.String(300), nullable=False),
        sa.Column("width_px", sa.Integer, nullable=False),
        sa.Column("height_px", sa.Integer, nullable=False),
        sa.Column("anchors", JsonB, nullable=False),
        sa.Column("is_current", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("frame_id", "view", "version", name="uq_frame_sprites_version"),
    )
    op.create_index(
        "uq_frame_sprites_current", "frame_sprites", ["frame_id", "view"], unique=True,
        postgresql_where=sa.text("is_current"), sqlite_where=sa.text("is_current"),
    )

    # Move existing pictures before the columns go.
    conn = op.get_bind()
    old = conn.execute(sa.text("SELECT id, sprite_key, anchors FROM frames WHERE sprite_key IS NOT NULL")).fetchall()
    if old:
        op.bulk_insert(sprites, [
            {
                "id": uuid.uuid4(), "frame_id": frame_id, "view": "front", "version": 1,
                "storage_key": key, "width_px": 0, "height_px": 0,
                "anchors": _json(anchors) or {}, "is_current": True,
            }
            for frame_id, key, anchors in old
        ])

    with op.batch_alter_table("frames") as batch:
        batch.add_column(
            sa.Column("updated_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now())
        )
        batch.drop_column("sprite_key")
        batch.drop_column("anchors")


def downgrade() -> None:
    with op.batch_alter_table("frames") as batch:
        batch.add_column(sa.Column("sprite_key", sa.String(300), nullable=True))
        batch.add_column(sa.Column("anchors", JsonB, nullable=True))
        batch.drop_column("updated_at")

    # Put each frame's current front picture back.
    conn = op.get_bind()
    current = conn.execute(sa.text(
        "SELECT frame_id, storage_key, anchors FROM frame_sprites WHERE is_current AND view = 'front'"
    )).fetchall()
    frames = sa.table("frames", sa.column("id"), sa.column("sprite_key"), sa.column("anchors", JsonB))
    for frame_id, key, anchors in current:
        conn.execute(frames.update().where(frames.c.id == frame_id).values(sprite_key=key, anchors=_json(anchors)))

    op.drop_index("uq_frame_sprites_current", table_name="frame_sprites")
    op.drop_table("frame_sprites")


def _json(value):
    # SQLite returns JSON columns read with raw SQL as text; Postgres returns dicts.
    if isinstance(value, str):
        import json

        return json.loads(value)
    return value
