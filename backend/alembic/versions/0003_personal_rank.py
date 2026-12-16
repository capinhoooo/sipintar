"""personal rank: stored topic ranks and weekly race freeze

Revision ID: 0003
Revises: 0002
Create Date: 2026-12-07 10:00:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import mysql

DT = sa.DateTime().with_variant(mysql.DATETIME(fsp=6), 'mysql')

revision: str = '0003'
down_revision: Union[str, Sequence[str], None] = '0002'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    with op.batch_alter_table('users') as batch:
        batch.add_column(sa.Column('race_freeze_week', sa.Date(), nullable=True))
    op.create_table('topic_ranks',
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('topic_id', sa.String(length=32), nullable=False),
    sa.Column('score', sa.Float(), nullable=False),
    sa.Column('last_practice_on', sa.Date(), nullable=False),
    sa.Column('best_tier', sa.Integer(), nullable=False),
    sa.Column('updated_at', DT, nullable=False),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('user_id', 'topic_id')
    )


def downgrade() -> None:
    op.drop_table('topic_ranks')
    with op.batch_alter_table('users') as batch:
        batch.drop_column('race_freeze_week')
