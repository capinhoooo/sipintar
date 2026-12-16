import logging
import uuid
from datetime import timedelta
from typing import Annotated

from fastapi import APIRouter, HTTPException, Query, Response, status
from sqlalchemy import select
from sqlalchemy.orm import Session

from .. import ai, clock, gamification
from ..deps import DB, CurrentAuth
from ..models import Conversation, Message
from ..ratelimit import enforce_ai_limit
from ..schemas import ChatCreateIn, ChatPatchIn, ConversationDetailOut, ConversationOut, MessageIn, SendMessageOut, TopicId

router = APIRouter(prefix="/chats", tags=["chats"])
log = logging.getLogger("sipintar.chat")

CONTEXT_MESSAGES = 20
MAX_MESSAGES_RETURNED = 200
MODE_LABELS = {"simpler": "Jelaskan lebih sederhana", "example": "Beri contoh"}
INTENT_LABELS = {"hint": "Minta petunjuk", "reveal": "Tunjukkan jawaban"}
MAX_HINTS = 2
NOT_FOUND = "Percakapan tidak ditemukan."
AI_DOWN = "Layanan AI sedang tidak tersedia. Coba lagi nanti."
AI_FAILED = "Si Pintar sedang kesulitan menjawab. Coba kirim ulang sebentar lagi."


def _truncate(text: str, limit: int) -> str:
    text = " ".join(text.split())
    return text if len(text) <= limit else text[: limit - 1].rstrip() + "…"


def _owned(db: Session, conv_id: str, user_id: str, lock: bool = False) -> Conversation:
    stmt = select(Conversation).where(Conversation.id == conv_id, Conversation.user_id == user_id)
    conv = db.scalar(stmt.with_for_update() if lock else stmt)
    if conv is None:
        raise HTTPException(status.HTTP_404_NOT_FOUND, NOT_FOUND)
    return conv


@router.get("", response_model=list[ConversationOut])
def list_chats(
    auth: CurrentAuth, db: DB,
    topic_id: TopicId | None = None,
    limit: Annotated[int, Query(ge=1, le=200)] = 100,
    offset: Annotated[int, Query(ge=0)] = 0,
):
    stmt = select(Conversation).where(Conversation.user_id == auth.user.id)
    if topic_id:
        stmt = stmt.where(Conversation.topic_id == topic_id)
    return db.scalars(stmt.order_by(Conversation.updated_at.desc(), Conversation.id).limit(limit).offset(offset)).all()


@router.post("", response_model=ConversationOut)
def create_chat(body: ChatCreateIn, auth: CurrentAuth, db: DB):
    reply = None
    if body.seed:
        # The seed is the first question, answered before anything is stored so a Groq failure leaves no empty chat.
        enforce_ai_limit("chat", auth.user.id)
        db.commit()
        try:
            reply = ai.chat_reply(body.topic_id, [{"role": "user", "content": body.seed}], tutor=body.mode == "tutor")
        except ai.AIUnavailable:
            raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, AI_DOWN)
        except ai.AIError:
            raise HTTPException(status.HTTP_502_BAD_GATEWAY, AI_FAILED)

    now = clock.now()
    conv = Conversation(
        id=str(uuid.uuid4()), user_id=auth.user.id, topic_id=body.topic_id, mode=body.mode, hint_level=0,
        created_at=now, updated_at=now,
    )
    db.add(conv)
    if reply is not None:
        db.add_all([
            Message(conversation_id=conv.id, role="user", content=body.seed, created_at=now),
            Message(conversation_id=conv.id, role="assistant", content=reply, created_at=now + timedelta(microseconds=1)),
        ])
        conv.title = _truncate(body.seed, 60)
        conv.last_message = _truncate(reply, 200)
        conv.message_count = 2
    db.commit()
    log.info("chat created", extra={"user_id": auth.user.id, "conversation_id": conv.id, "mode": body.mode, "seeded": reply is not None})
    return conv


@router.patch("/{conv_id}", response_model=ConversationOut)
def patch_chat(conv_id: str, body: ChatPatchIn, auth: CurrentAuth, db: DB):
    conv = _owned(db, conv_id, auth.user.id, lock=True)
    if conv.mode != body.mode:
        conv.mode, conv.hint_level = body.mode, 0
    db.commit()
    return conv


@router.get("/{conv_id}", response_model=ConversationDetailOut)
def get_chat(conv_id: str, auth: CurrentAuth, db: DB):
    conv = _owned(db, conv_id, auth.user.id)
    recent = db.scalars(
        select(Message).where(Message.conversation_id == conv.id)
        .order_by(Message.created_at.desc(), Message.id.desc()).limit(MAX_MESSAGES_RETURNED)
    ).all()
    return {"conversation": conv, "messages": list(reversed(recent))}


@router.post("/{conv_id}/messages", response_model=SendMessageOut)
def send_message(conv_id: str, body: MessageIn, auth: CurrentAuth, db: DB):
    user = auth.user
    conv = _owned(db, conv_id, user.id)
    enforce_ai_limit("chat", user.id)

    recent = db.scalars(
        select(Message).where(Message.conversation_id == conv.id)
        .order_by(Message.created_at.desc(), Message.id.desc()).limit(CONTEXT_MESSAGES)
    ).all()
    history = [{"role": m.role, "content": m.content} for m in reversed(recent)]

    if body.intent:
        if body.mode != "normal":
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Petunjuk tidak bisa digabung dengan mode simpler atau example.")
        if conv.mode != "tutor":
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Petunjuk dan jawaban hanya tersedia di Mode Tutor.")
        if not any(m["role"] == "user" for m in history):
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Belum ada soal yang dibahas. Tulis soalnya dulu, ya.")
        if body.intent == "hint" and conv.hint_level >= MAX_HINTS:
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Petunjuk sudah habis. Pilih Tunjukkan jawaban kalau masih buntu.")
        prompt = ai.build_intent_prompt(body.intent, body.content)
        stored = body.content or INTENT_LABELS[body.intent]
    elif body.mode == "normal":
        prompt = stored = body.content
    else:
        if not any(m["role"] == "assistant" for m in history):
            raise HTTPException(status.HTTP_400_BAD_REQUEST, "Belum ada jawaban yang bisa dijelaskan ulang. Ajukan pertanyaan dulu, ya.")
        prompt = ai.build_mode_prompt(body.mode, body.content)
        stored = body.content or MODE_LABELS[body.mode]

    topic_id, tutor = conv.topic_id, conv.mode == "tutor"
    question = body.mode == "normal" and body.intent is None
    # Release the pooled connection while waiting on Groq.
    db.commit()
    try:
        reply = ai.chat_reply(topic_id, [*history, {"role": "user", "content": prompt}], tutor=tutor)
    except ai.AIUnavailable:
        raise HTTPException(status.HTTP_503_SERVICE_UNAVAILABLE, AI_DOWN)
    except ai.AIError:
        raise HTTPException(status.HTTP_502_BAD_GATEWAY, AI_FAILED)

    now = clock.now()
    conv = _owned(db, conv_id, user.id, lock=True)
    user_msg = Message(id=str(uuid.uuid4()), conversation_id=conv.id, role="user", content=stored, created_at=now)
    bot_msg = Message(
        id=str(uuid.uuid4()), conversation_id=conv.id, role="assistant", content=reply, created_at=now + timedelta(microseconds=1)
    )
    db.add_all([user_msg, bot_msg])
    if not conv.title and question:
        conv.title = _truncate(body.content, 60)
    conv.last_message = _truncate(reply, 200)
    conv.message_count += 2
    conv.updated_at = now
    # Hints are budgeted per step: a typed attempt or a revealed answer starts a fresh budget.
    if body.intent == "hint":
        conv.hint_level = min(MAX_HINTS, conv.hint_level + 1)
    elif body.intent == "reveal" or question:
        conv.hint_level = 0

    if question:
        reward = gamification.award(db, user.id, "chat", topic_id, now, ref_id=user_msg.id)
    else:
        reward = gamification.empty_reward(db, user, now)
    db.commit()
    log.info("chat message", extra={
        "user_id": user.id, "conversation_id": conv.id, "mode": body.mode, "intent": body.intent, "xp": reward["xp_awarded"],
    })
    return {"user_message": user_msg, "assistant_message": bot_msg, "reward": reward, "hint_level": conv.hint_level}


@router.delete("/{conv_id}", status_code=status.HTTP_204_NO_CONTENT)
def delete_chat(conv_id: str, auth: CurrentAuth, db: DB):
    db.delete(_owned(db, conv_id, auth.user.id))
    db.commit()
    return Response(status_code=status.HTTP_204_NO_CONTENT)
