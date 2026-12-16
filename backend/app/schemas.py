from datetime import date, datetime
from typing import Annotated, Literal
from zoneinfo import available_timezones

from pydantic import (
    AfterValidator,
    BaseModel,
    ConfigDict,
    EmailStr,
    Field,
    PlainSerializer,
    StringConstraints,
    model_validator,
)

from . import clock
from .catalog import TOPIC_IDS


_TIMEZONES = frozenset(available_timezones())


def _valid_tz(v: str) -> str:
    if v not in _TIMEZONES:
        raise ValueError("invalid timezone")
    return v


def _no_control_chars(v: str) -> str:
    if any(ord(c) < 32 or ord(c) == 127 for c in v):
        raise ValueError("control characters not allowed")
    return v


Name = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), AfterValidator(_no_control_chars)]
Timezone = Annotated[str, AfterValidator(_valid_tz)]
Email = Annotated[EmailStr, Field(max_length=254), AfterValidator(lambda v: v.lower())]
TopicId = Literal[tuple(TOPIC_IDS)]
Difficulty = Literal["easy", "medium", "hard"]
UTC = Annotated[datetime, PlainSerializer(clock.to_iso, return_type=str)]
Uuid = Annotated[str, StringConstraints(min_length=1, max_length=36)]
Concept = Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=60), AfterValidator(_no_control_chars)]
Grade = Literal["again", "hard", "good", "easy"]
Intensity = Literal["santai", "normal", "ngebut"]


class Request(BaseModel):
    model_config = ConfigDict(extra="forbid")


class AuthStartIn(Request):
    name: Name
    email: Email
    timezone: Timezone


class AuthVerifyIn(Request):
    email: Email
    code: Annotated[str, StringConstraints(pattern=r"^\d{4}$")]


class MePatchIn(Request):
    name: Name | None = None
    daily_goal_xp: Literal[10, 20, 30, 50] | None = None
    reminder_hour: Annotated[int, Field(ge=0, le=23, strict=True)] | None = None
    timezone: Timezone | None = None
    notify_streak: Annotated[bool, Field(strict=True)] | None = None
    notify_quiz_result: Annotated[bool, Field(strict=True)] | None = None
    notify_weekly: Annotated[bool, Field(strict=True)] | None = None

    @model_validator(mode="after")
    def no_nulls(self):
        if any(getattr(self, f) is None for f in self.model_fields_set):
            raise ValueError("null not allowed")
        return self


ChatMode = Literal["normal", "tutor"]


class ChatCreateIn(Request):
    topic_id: TopicId
    mode: ChatMode = "normal"
    seed: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=2000)] | None = None


class ChatPatchIn(Request):
    mode: ChatMode


class MessageIn(Request):
    content: Annotated[str, StringConstraints(strip_whitespace=True, max_length=2000)] = ""
    mode: Literal["normal", "simpler", "example"] = "normal"
    intent: Literal["hint", "reveal"] | None = None

    @model_validator(mode="after")
    def content_required(self):
        if self.mode == "normal" and self.intent is None and not self.content:
            raise ValueError("content required")
        return self


class PdfSourceIn(Request):
    type: Literal["pdf"]
    id: Uuid
    page_from: Annotated[int, Field(ge=1, le=60, strict=True)]
    page_to: Annotated[int, Field(ge=1, le=60, strict=True)]
    concepts: Annotated[list[Concept], Field(max_length=8)] = []

    @model_validator(mode="after")
    def page_order(self):
        if self.page_from > self.page_to:
            raise ValueError("page_from after page_to")
        return self


class TextSourceIn(Request):
    type: Literal["text"]
    text: Annotated[str, StringConstraints(strip_whitespace=True, min_length=1, max_length=4000)]


class LectureSourceIn(Request):
    type: Literal["lecture"]
    id: Uuid


class QuizCreateIn(Request):
    topic_id: TopicId
    difficulty: Difficulty
    count: Literal[5, 10, 15]
    focus: Annotated[str, StringConstraints(strip_whitespace=True, max_length=100), AfterValidator(_no_control_chars)] | None = None
    source: Annotated[PdfSourceIn | TextSourceIn | LectureSourceIn, Field(discriminator="type")] | None = None


class ExplainIn(Request):
    question_index: Annotated[int, Field(ge=0, le=14, strict=True)]
    chosen_index: Annotated[int, Field(ge=0, le=3, strict=True)]


class ExplainOut(BaseModel):
    why_wrong: str
    why_right: str
    tip: str


class GradeIn(Request):
    grade: Grade


class SaveCardsIn(Request):
    source: Literal["lecture"]
    source_ref: Uuid


class SaveCardsOut(BaseModel):
    added: int


class VacationIn(Request):
    days: Literal[3, 7, 14]


class ExamCreateIn(Request):
    topic_id: TopicId
    title: Name
    exam_date: date
    intensity: Intensity = "normal"


class ExamPatchIn(Request):
    title: Name | None = None
    exam_date: date | None = None
    intensity: Intensity | None = None

    @model_validator(mode="after")
    def no_nulls(self):
        if any(getattr(self, f) is None for f in self.model_fields_set):
            raise ValueError("null not allowed")
        return self


class QuizSubmitIn(Request):
    answers: Annotated[list[Annotated[int, Field(ge=-1, le=3, strict=True)]], Field(min_length=1, max_length=15)]


class UserOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    name: str
    email: str
    timezone: str
    daily_goal_xp: int
    reminder_hour: int
    notify_streak: bool
    notify_quiz_result: bool
    notify_weekly: bool
    vacation_start: date | None = None
    vacation_end: date | None = None
    vacation_uses_left: int = 2
    created_at: UTC


class AuthStartOut(BaseModel):
    status: Literal["code_sent"] = "code_sent"
    expires_in: int


class AuthVerifyOut(BaseModel):
    token: str
    user: UserOut


class TopicOut(BaseModel):
    id: str
    name: str
    description: str
    emoji: str


class BadgeOut(BaseModel):
    id: str
    title: str
    description: str
    emoji: str
    earned_at: str | None


class QuestOut(BaseModel):
    id: str
    title: str
    progress: int
    target: int
    done: bool


class RewardOut(BaseModel):
    xp_awarded: int
    streak_current: int
    streak_extended: bool
    level: int
    leveled_up: bool
    new_badges: list[BadgeOut]
    quests_completed: list[QuestOut]
    streak_repaired: bool = False
    rank_up: "RankUpOut | None" = None
    race_freeze_awarded: bool = False


class RankUpOut(BaseModel):
    topic_id: str
    topic_name: str
    tier: str
    first_rating: bool


class DayXp(BaseModel):
    date: str
    xp: int


class TopicProgress(BaseModel):
    topic_id: str
    quizzes_done: int
    best_score: int
    questions_asked: int


class ProgressOut(BaseModel):
    xp_total: int
    level: int
    level_xp: int
    level_xp_needed: int
    streak_current: int
    streak_longest: int
    streak_freezes: int
    streak_extended_today: bool
    today_xp: int
    daily_goal_xp: int
    week: list[DayXp]
    quests: list[QuestOut]
    badges: list[BadgeOut]
    topics_progress: list[TopicProgress]
    streak_repair_available: bool


class LeaderboardEntry(BaseModel):
    rank: int
    name: str
    xp: int
    is_me: bool
    on_vacation: bool


class LeaderboardMe(BaseModel):
    rank: int | None
    xp: int


class LeaderboardOut(BaseModel):
    week_start: str
    entries: list[LeaderboardEntry]
    me: LeaderboardMe


class ConversationOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    topic_id: str
    title: str
    last_message: str
    updated_at: UTC
    message_count: int
    mode: ChatMode
    hint_level: int


class MessageOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    role: Literal["user", "assistant"]
    content: str
    created_at: UTC


class ConversationDetailOut(BaseModel):
    conversation: ConversationOut
    messages: list[MessageOut]


class SendMessageOut(BaseModel):
    user_message: MessageOut
    assistant_message: MessageOut
    reward: RewardOut
    hint_level: int


class QuestionOut(BaseModel):
    index: int
    question: str
    options: list[str]
    answer_index: int
    explanation: str
    concept: str | None = None


class QuizOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    topic_id: str
    difficulty: Difficulty
    question_count: int
    questions: list[QuestionOut]
    created_at: UTC


class AttemptOut(BaseModel):
    model_config = ConfigDict(from_attributes=True)

    id: str
    quiz_id: str
    topic_id: str
    difficulty: Difficulty
    correct: int
    total: int
    score: int
    created_at: UTC


class SubmitOut(BaseModel):
    attempt: AttemptOut
    reward: RewardOut


class AttemptDetailOut(BaseModel):
    attempt: AttemptOut
    quiz: QuizOut
    answers: list[int]


class GradePreview(BaseModel):
    again: int
    hard: int
    good: int
    easy: int


class ReviewCardOut(BaseModel):
    id: str
    topic_id: str
    concept: str | None
    source: Literal["quiz", "lecture"]
    front: str
    back: str
    options: list[str] | None
    answer_index: int | None
    interval_days: int
    reps: int
    due_date: date
    preview: GradePreview


class GradeOut(BaseModel):
    card: ReviewCardOut
    next_due: date
    interval_days: int
    reward: RewardOut


class ForecastDay(BaseModel):
    date: date
    count: int


class TopicDue(BaseModel):
    topic_id: str
    due: int
    total: int


class ReviewSummaryOut(BaseModel):
    due_today: int
    total: int
    forecast: list[ForecastDay]
    topics: list[TopicDue]


class VisionOut(BaseModel):
    text: str
    topic_id: str
    subject: str


class SourceOut(BaseModel):
    id: str
    filename: str
    pages: int
    concepts: list[str]
    expires_at: UTC


class StreakRepairOut(BaseModel):
    available: bool
    lost_streak: int | None
    quizzes_done: int
    quizzes_needed: int
    expires_at: str | None
    repaired: bool


class SummaryItem(BaseModel):
    term: str
    desc: str


class MarkedMoment(BaseModel):
    at_sec: int
    text: str


class Flashcard(BaseModel):
    front: str
    back: str
    concept: str | None


class LectureOut(BaseModel):
    id: str
    topic_id: str
    title: str
    duration_sec: int
    summary: list[SummaryItem]
    key_terms: list[str]
    marked: list[MarkedMoment]
    flashcards: int
    saved_to_review: bool
    created_at: UTC


class LectureDetailOut(LectureOut):
    transcript: str
    flashcard_items: list[Flashcard]


class ExamConcept(BaseModel):
    concept: str
    mastery: int
    status: Literal["ok", "focus", "new"]


class ExamProjection(BaseModel):
    santai: int
    normal: int
    ngebut: int


class ExamPlan(BaseModel):
    cards: int
    minutes: int
    quiz_concept: str | None


class ExamOut(BaseModel):
    id: str
    topic_id: str
    title: str
    exam_date: date
    days_left: int
    intensity: Intensity
    mastery: int
    concepts: list[ExamConcept]
    projected: ExamProjection
    plan_today: ExamPlan


class PhoneNotificationOut(BaseModel):
    key: str
    kind: str
    title: str
    body: str
    deep_link: str | None = None


class NotificationListOut(BaseModel):
    items: list[PhoneNotificationOut]


class TopicRankOut(BaseModel):
    topic_id: str
    rated: bool
    score: int | None
    tier: str | None
    answers: int
    answers_needed: int
    idle_days: int | None
    days_until_drop: int | None
    next_tier: str | None
    points_to_next: int | None
    focus: list[str]


class OverallRankOut(BaseModel):
    score: int | None
    tier: str | None
    rated_topics: int


class RaceOut(BaseModel):
    this_week: list[int | None]
    last_week: list[int]
    has_opponent: bool
    beat_last_week: bool
    freeze_awarded: bool


class RankOut(BaseModel):
    overall: OverallRankOut
    topics: list[TopicRankOut]
    race: RaceOut
