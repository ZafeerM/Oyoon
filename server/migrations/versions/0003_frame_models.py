"""3D models of frames: new frame_models table (one row per .glb version).

Same versioning as frame_sprites: a new upload adds a version and becomes current; old versions
stay for rollback. At most one current model per frame.

Revision ID: 0003
Revises: 0002
Create Date: 2026-12-06
"""

from alembic import op
import sqlalchemy as sa

revision = "0003"
down_revision = "0002"
branch_labels = None
depends_on = None


def upgrade() -> None:
    op.create_table(
        "frame_models",
        sa.Column("id", sa.Uuid, primary_key=True),
        sa.Column("frame_id", sa.String(32), sa.ForeignKey("frames.id", ondelete="CASCADE"), nullable=False),
        sa.Column("version", sa.Integer, nullable=False),
        sa.Column("storage_key", sa.String(300), nullable=False),
        sa.Column("size_bytes", sa.Integer, nullable=False),
        sa.Column("is_current", sa.Boolean, nullable=False, server_default=sa.false()),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=False, server_default=sa.func.now()),
        sa.UniqueConstraint("frame_id", "version", name="uq_frame_models_version"),
    )
    op.create_index(
        "uq_frame_models_current", "frame_models", ["frame_id"], unique=True,
        postgresql_where=sa.text("is_current"), sqlite_where=sa.text("is_current"),
    )


def downgrade() -> None:
    op.drop_index("uq_frame_models_current", table_name="frame_models")
    op.drop_table("frame_models")
