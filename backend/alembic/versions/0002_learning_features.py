"""learning features: review cards, sources, lectures, exams, vacations, tutor mode, streak repair

Revision ID: 0002
Revises: 0001
Create Date: 2026-11-21 13:00:00.000000

"""
from typing import Sequence, Union

from alembic import op
import sqlalchemy as sa
from sqlalchemy.dialects import mysql

# Naive UTC with microseconds on MySQL, mirrors app.db.UTCDateTime.
DT = sa.DateTime().with_variant(mysql.DATETIME(fsp=6), 'mysql')
LONG_TEXT = sa.Text().with_variant(mysql.MEDIUMTEXT(), 'mysql')

revision: str = '0002'
down_revision: Union[str, Sequence[str], None] = '0001'
branch_labels: Union[str, Sequence[str], None] = None
depends_on: Union[str, Sequence[str], None] = None


def upgrade() -> None:
    with op.batch_alter_table('users') as batch:
        batch.add_column(sa.Column('streak_lost_value', sa.Integer(), nullable=True))
        batch.add_column(sa.Column('streak_lost_on', sa.Date(), nullable=True))
        batch.add_column(sa.Column('streak_repair_progress', sa.Integer(), server_default='0', nullable=False))
        batch.add_column(sa.Column('streak_repair_used_on', sa.Date(), nullable=True))
        batch.add_column(sa.Column('vacation_start', sa.Date(), nullable=True))
        batch.add_column(sa.Column('vacation_end', sa.Date(), nullable=True))
    with op.batch_alter_table('conversations') as batch:
        batch.add_column(sa.Column('mode', sa.String(length=8), server_default='normal', nullable=False))
        batch.add_column(sa.Column('hint_level', sa.Integer(), server_default='0', nullable=False))
    with op.batch_alter_table('quizzes') as batch:
        batch.add_column(sa.Column('source_type', sa.String(length=8), nullable=True))
        batch.add_column(sa.Column('source_ref', sa.String(length=36), nullable=True))

    op.create_table('review_cards',
    sa.Column('id', sa.String(length=36), nullable=False),
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('topic_id', sa.String(length=32), nullable=False),
    sa.Column('concept', sa.String(length=60), nullable=True),
    sa.Column('source', sa.String(length=8), nullable=False),
    sa.Column('source_ref', sa.String(length=36), nullable=False),
    sa.Column('front', sa.Text(), nullable=False),
    sa.Column('front_hash', sa.String(length=64), nullable=False),
    sa.Column('back', sa.Text(), nullable=False),
    sa.Column('options', sa.JSON(), nullable=True),
    sa.Column('answer_index', sa.Integer(), nullable=True),
    sa.Column('ease', sa.Float(), nullable=False),
    sa.Column('interval_days', sa.Integer(), nullable=False),
    sa.Column('reps', sa.Integer(), nullable=False),
    sa.Column('lapses', sa.Integer(), nullable=False),
    sa.Column('last_grade', sa.String(length=8), nullable=True),
    sa.Column('due_date', sa.Date(), nullable=False),
    sa.Column('created_at', DT, nullable=False),
    sa.Column('last_reviewed_at', DT, nullable=True),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('id'),
    sa.UniqueConstraint('user_id', 'source', 'source_ref', 'front_hash', name='uq_card_source_front')
    )
    op.create_index('ix_card_user_due', 'review_cards', ['user_id', 'due_date'], unique=False)
    op.create_index('ix_card_user_topic', 'review_cards', ['user_id', 'topic_id'], unique=False)

    op.create_table('study_sources',
    sa.Column('id', sa.String(length=36), nullable=False),
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('topic_id', sa.String(length=32), nullable=False),
    sa.Column('filename', sa.String(length=120), nullable=False),
    sa.Column('page_texts', sa.JSON(), nullable=False),
    sa.Column('concepts', sa.JSON(), nullable=False),
    sa.Column('expires_at', DT, nullable=False),
    sa.Column('created_at', DT, nullable=False),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('id')
    )
    op.create_index(op.f('ix_study_sources_user_id'), 'study_sources', ['user_id'], unique=False)
    op.create_index(op.f('ix_study_sources_expires_at'), 'study_sources', ['expires_at'], unique=False)

    op.create_table('lectures',
    sa.Column('id', sa.String(length=36), nullable=False),
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('topic_id', sa.String(length=32), nullable=False),
    sa.Column('title', sa.String(length=60), nullable=False),
    sa.Column('duration_sec', sa.Integer(), nullable=False),
    sa.Column('transcript', LONG_TEXT, nullable=False),
    sa.Column('summary', sa.JSON(), nullable=False),
    sa.Column('key_terms', sa.JSON(), nullable=False),
    sa.Column('marked', sa.JSON(), nullable=False),
    sa.Column('flashcards', sa.JSON(), nullable=False),
    sa.Column('created_at', DT, nullable=False),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('id')
    )
    op.create_index('ix_lecture_user_created', 'lectures', ['user_id', 'created_at'], unique=False)

    op.create_table('exams',
    sa.Column('id', sa.String(length=36), nullable=False),
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('topic_id', sa.String(length=32), nullable=False),
    sa.Column('title', sa.String(length=60), nullable=False),
    sa.Column('exam_date', sa.Date(), nullable=False),
    sa.Column('intensity', sa.String(length=8), nullable=False),
    sa.Column('created_at', DT, nullable=False),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('id')
    )
    op.create_index('ix_exam_user_date', 'exams', ['user_id', 'exam_date'], unique=False)

    op.create_table('vacations',
    sa.Column('id', sa.String(length=36), nullable=False),
    sa.Column('user_id', sa.String(length=36), nullable=False),
    sa.Column('start_date', sa.Date(), nullable=False),
    sa.Column('end_date', sa.Date(), nullable=False),
    sa.Column('created_at', DT, nullable=False),
    sa.ForeignKeyConstraint(['user_id'], ['users.id'], ondelete='CASCADE'),
    sa.PrimaryKeyConstraint('id')
    )
    op.create_index('ix_vacation_user_start', 'vacations', ['user_id', 'start_date'], unique=False)


def downgrade() -> None:
    # Dropping tables drops their indexes; dropping FK-backing indexes first fails on MySQL.
    for table in ("vacations", "exams", "lectures", "study_sources", "review_cards"):
        op.drop_table(table)
    with op.batch_alter_table('quizzes') as batch:
        batch.drop_column('source_ref')
        batch.drop_column('source_type')
    with op.batch_alter_table('conversations') as batch:
        batch.drop_column('hint_level')
        batch.drop_column('mode')
    with op.batch_alter_table('users') as batch:
        for col in ('vacation_end', 'vacation_start', 'streak_repair_used_on', 'streak_repair_progress', 'streak_lost_on', 'streak_lost_value'):
            batch.drop_column(col)
