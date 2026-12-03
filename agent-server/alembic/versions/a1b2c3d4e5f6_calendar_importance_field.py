"""calendar importance field

Revision ID: a1b2c3d4e5f6
Revises: 999f4d265991
Create Date: 2026-12-03 18:00:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa


# revision identifiers, used by Alembic.
revision: str = 'a1b2c3d4e5f6'
down_revision: Union[str, Sequence[str], None] = '999f4d265991'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    """Upgrade schema."""
    op.add_column('calendar_events', sa.Column('importance', sa.String(length=20), nullable=False, server_default='high'))


def downgrade() -> None:
    """Downgrade schema."""
    op.drop_column('calendar_events', 'importance')
