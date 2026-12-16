import uuid
from datetime import date, datetime

from sqlalchemy import (
    JSON,
    Boolean,
    Date,
    Float,
    ForeignKey,
    Index,
    Integer,
    String,
    Text,
    UniqueConstraint,
)
from sqlalchemy.dialects import mysql
from sqlalchemy.orm import Mapped, mapped_column, relationship

from . import clock
from .db import Base, UTCDateTime

LongText = Text().with_variant(mysql.MEDIUMTEXT(), "mysql")


def _uuid() -> str:
    return str(uuid.uuid4())


class User(Base):
    __tablename__ = "users"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    name: Mapped[str] = mapped_column(String(60))
    email: Mapped[str] = mapped_column(String(254), unique=True)
    timezone: Mapped[str] = mapped_column(String(64))
    daily_goal_xp: Mapped[int] = mapped_column(Integer, default=30)
    reminder_hour: Mapped[int] = mapped_column(Integer, default=19)
    notify_streak: Mapped[bool] = mapped_column(Boolean, default=True)
    notify_quiz_result: Mapped[bool] = mapped_column(Boolean, default=True)
    notify_weekly: Mapped[bool] = mapped_column(Boolean, default=True)
    xp_total: Mapped[int] = mapped_column(Integer, default=0)
    streak_current: Mapped[int] = mapped_column(Integer, default=0)
    streak_longest: Mapped[int] = mapped_column(Integer, default=0)
    streak_freezes: Mapped[int] = mapped_column(Integer, default=0)
    last_active_date: Mapped[date | None] = mapped_column(Date)
    # Streak repair offer: valid only on the local day the break was detected.
    streak_lost_value: Mapped[int | None] = mapped_column(Integer)
    streak_lost_on: Mapped[date | None] = mapped_column(Date)
    streak_repair_progress: Mapped[int] = mapped_column(Integer, default=0, server_default="0")
    streak_repair_used_on: Mapped[date | None] = mapped_column(Date)
    # Latest vacation, inclusive local dates. History lives in `vacations`.
    vacation_start: Mapped[date | None] = mapped_column(Date)
    vacation_end: Mapped[date | None] = mapped_column(Date)
    # Monday of the last week whose race (this week vs last) already paid out a streak freeze.
    race_freeze_week: Mapped[date | None] = mapped_column(Date)
    verified_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())
    updated_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now(), onupdate=lambda: clock.now())

    sessions = relationship("AuthSession", cascade="all, delete-orphan", passive_deletes=True)
    otp_codes = relationship("OtpCode", cascade="all, delete-orphan", passive_deletes=True)
    conversations = relationship("Conversation", cascade="all, delete-orphan", passive_deletes=True)
    quizzes = relationship("Quiz", cascade="all, delete-orphan", passive_deletes=True)
    attempts = relationship("QuizAttempt", cascade="all, delete-orphan", passive_deletes=True)
    xp_events = relationship("XpEvent", cascade="all, delete-orphan", passive_deletes=True)
    badges = relationship("UserBadge", cascade="all, delete-orphan", passive_deletes=True)
    email_logs = relationship("EmailLog", cascade="all, delete-orphan", passive_deletes=True)
    review_cards = relationship("ReviewCard", cascade="all, delete-orphan", passive_deletes=True)
    study_sources = relationship("StudySource", cascade="all, delete-orphan", passive_deletes=True)
    lectures = relationship("Lecture", cascade="all, delete-orphan", passive_deletes=True)
    exams = relationship("Exam", cascade="all, delete-orphan", passive_deletes=True)
    vacations = relationship("Vacation", cascade="all, delete-orphan", passive_deletes=True)
    topic_ranks = relationship("TopicRank", cascade="all, delete-orphan", passive_deletes=True)


class OtpCode(Base):
    __tablename__ = "otp_codes"
    __table_args__ = (
        Index("ix_otp_email_created", "email", "created_at"),
        Index("ix_otp_ip_created", "ip", "created_at"),
    )

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    email: Mapped[str] = mapped_column(String(254))
    ip: Mapped[str] = mapped_column(String(45))
    code_hash: Mapped[str] = mapped_column(String(64))
    # Profile changes requested on /auth/start are applied only after the code is verified.
    pending_name: Mapped[str] = mapped_column(String(60))
    pending_timezone: Mapped[str] = mapped_column(String(64))
    attempts: Mapped[int] = mapped_column(Integer, default=0)
    expires_at: Mapped[datetime] = mapped_column(UTCDateTime)
    used_at: Mapped[datetime | None] = mapped_column(UTCDateTime)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class AuthSession(Base):
    __tablename__ = "sessions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    token_hash: Mapped[str] = mapped_column(String(64), unique=True)
    expires_at: Mapped[datetime] = mapped_column(UTCDateTime)
    last_used_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class Conversation(Base):
    __tablename__ = "conversations"
    __table_args__ = (Index("ix_conv_user_updated", "user_id", "updated_at"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    title: Mapped[str] = mapped_column(String(60), default="")
    last_message: Mapped[str] = mapped_column(String(200), default="")
    message_count: Mapped[int] = mapped_column(Integer, default=0)
    mode: Mapped[str] = mapped_column(String(8), default="normal", server_default="normal")
    hint_level: Mapped[int] = mapped_column(Integer, default=0, server_default="0")
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())
    updated_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())

    messages = relationship("Message", cascade="all, delete-orphan", passive_deletes=True)


class Message(Base):
    __tablename__ = "messages"
    __table_args__ = (Index("ix_msg_conv_created", "conversation_id", "created_at"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    conversation_id: Mapped[str] = mapped_column(ForeignKey("conversations.id", ondelete="CASCADE"))
    role: Mapped[str] = mapped_column(String(16))
    content: Mapped[str] = mapped_column(LongText)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class Quiz(Base):
    __tablename__ = "quizzes"
    __table_args__ = (Index("ix_quiz_user_created", "user_id", "created_at"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    difficulty: Mapped[str] = mapped_column(String(8))
    question_count: Mapped[int] = mapped_column(Integer)
    focus: Mapped[str | None] = mapped_column(String(100))
    source_type: Mapped[str | None] = mapped_column(String(8))
    source_ref: Mapped[str | None] = mapped_column(String(36))
    questions: Mapped[list] = mapped_column(JSON)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class QuizAttempt(Base):
    __tablename__ = "quiz_attempts"
    __table_args__ = (Index("ix_attempt_user_created", "user_id", "created_at"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    # Unique key enforces one submission per quiz even under concurrent requests.
    quiz_id: Mapped[str] = mapped_column(ForeignKey("quizzes.id", ondelete="CASCADE"), unique=True)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    difficulty: Mapped[str] = mapped_column(String(8))
    correct: Mapped[int] = mapped_column(Integer)
    total: Mapped[int] = mapped_column(Integer)
    score: Mapped[int] = mapped_column(Integer)
    answers: Mapped[list] = mapped_column(JSON)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())

    quiz = relationship("Quiz")


class XpEvent(Base):
    """Activity ledger. Chat questions past the daily cap are recorded with amount 0 so quests still count them."""

    __tablename__ = "xp_events"
    __table_args__ = (
        Index("ix_xp_user_date", "user_id", "local_date"),
        Index("ix_xp_created", "created_at"),
    )

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    source: Mapped[str] = mapped_column(String(16))
    topic_id: Mapped[str] = mapped_column(String(32))
    amount: Mapped[int] = mapped_column(Integer)
    local_date: Mapped[date] = mapped_column(Date)
    ref_id: Mapped[str | None] = mapped_column(String(36))
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class UserBadge(Base):
    __tablename__ = "user_badges"
    __table_args__ = (UniqueConstraint("user_id", "badge_id", name="uq_user_badge"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    badge_id: Mapped[str] = mapped_column(String(32))
    earned_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class EmailLog(Base):
    __tablename__ = "email_log"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    category: Mapped[str] = mapped_column(String(16))
    dedupe_key: Mapped[str] = mapped_column(String(128), unique=True)
    status: Mapped[str] = mapped_column(String(16))
    attempts: Mapped[int] = mapped_column(Integer, default=1)
    error: Mapped[str | None] = mapped_column(String(500))
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())
    sent_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class ReviewCard(Base):
    __tablename__ = "review_cards"
    # front_hash stands in for `front` in the unique key: MySQL cannot index a full TEXT column.
    __table_args__ = (
        UniqueConstraint("user_id", "source", "source_ref", "front_hash", name="uq_card_source_front"),
        Index("ix_card_user_due", "user_id", "due_date"),
        Index("ix_card_user_topic", "user_id", "topic_id"),
    )

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    concept: Mapped[str | None] = mapped_column(String(60))
    source: Mapped[str] = mapped_column(String(8))
    source_ref: Mapped[str] = mapped_column(String(36))
    front: Mapped[str] = mapped_column(Text)
    front_hash: Mapped[str] = mapped_column(String(64))
    back: Mapped[str] = mapped_column(Text)
    options: Mapped[list | None] = mapped_column(JSON)
    answer_index: Mapped[int | None] = mapped_column(Integer)
    ease: Mapped[float] = mapped_column(Float, default=2.5)
    interval_days: Mapped[int] = mapped_column(Integer, default=0)
    reps: Mapped[int] = mapped_column(Integer, default=0)
    lapses: Mapped[int] = mapped_column(Integer, default=0)
    last_grade: Mapped[str | None] = mapped_column(String(8))
    due_date: Mapped[date] = mapped_column(Date)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())
    last_reviewed_at: Mapped[datetime | None] = mapped_column(UTCDateTime)


class StudySource(Base):
    """Extracted PDF text. The PDF itself is never stored; rows are purged after expires_at."""

    __tablename__ = "study_sources"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True)
    topic_id: Mapped[str] = mapped_column(String(32))
    filename: Mapped[str] = mapped_column(String(120))
    page_texts: Mapped[list] = mapped_column(JSON)
    concepts: Mapped[list] = mapped_column(JSON)
    expires_at: Mapped[datetime] = mapped_column(UTCDateTime, index=True)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class Lecture(Base):
    """Transcript and AI outputs of a recorded lecture. The audio is never stored."""

    __tablename__ = "lectures"
    __table_args__ = (Index("ix_lecture_user_created", "user_id", "created_at"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    title: Mapped[str] = mapped_column(String(60))
    duration_sec: Mapped[int] = mapped_column(Integer)
    transcript: Mapped[str] = mapped_column(LongText)
    summary: Mapped[list] = mapped_column(JSON)
    key_terms: Mapped[list] = mapped_column(JSON)
    marked: Mapped[list] = mapped_column(JSON)
    flashcards: Mapped[list] = mapped_column(JSON)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class Exam(Base):
    __tablename__ = "exams"
    __table_args__ = (Index("ix_exam_user_date", "user_id", "exam_date"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    topic_id: Mapped[str] = mapped_column(String(32))
    title: Mapped[str] = mapped_column(String(60))
    exam_date: Mapped[date] = mapped_column(Date)
    intensity: Mapped[str] = mapped_column(String(8))
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class Vacation(Base):
    __tablename__ = "vacations"
    __table_args__ = (Index("ix_vacation_user_start", "user_id", "start_date"),)

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"))
    start_date: Mapped[date] = mapped_column(Date)
    end_date: Mapped[date] = mapped_column(Date)
    created_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now())


class TopicRank(Base):
    """Last rated mastery per topic. Kept after answers leave the 30-day window so the rank fades instead of vanishing."""

    __tablename__ = "topic_ranks"

    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), primary_key=True)
    topic_id: Mapped[str] = mapped_column(String(32), primary_key=True)
    score: Mapped[float] = mapped_column(Float)
    last_practice_on: Mapped[date] = mapped_column(Date)
    best_tier: Mapped[int] = mapped_column(Integer)
    updated_at: Mapped[datetime] = mapped_column(UTCDateTime, default=lambda: clock.now(), onupdate=lambda: clock.now())
