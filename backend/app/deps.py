from dataclasses import dataclass
from datetime import timedelta
from typing import Annotated

from fastapi import Depends, HTTPException, Request, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy import select
from sqlalchemy.orm import Session

from . import clock
from .db import get_db
from .models import AuthSession, User
from .security import hash_token

_bearer = HTTPBearer(auto_error=False)
DB = Annotated[Session, Depends(get_db)]


@dataclass
class Auth:
    user: User
    session: AuthSession


def _unauthorized() -> HTTPException:
    return HTTPException(
        status.HTTP_401_UNAUTHORIZED, "Sesi kamu sudah berakhir. Silakan masuk lagi.", headers={"WWW-Authenticate": "Bearer"}
    )


def get_auth(request: Request, db: DB, creds: Annotated[HTTPAuthorizationCredentials | None, Depends(_bearer)]) -> Auth:
    if creds is None or not creds.credentials or len(creds.credentials) > 128:
        raise _unauthorized()
    now = clock.now()
    row = db.execute(
        select(AuthSession, User)
        .join(User, User.id == AuthSession.user_id)
        .where(AuthSession.token_hash == hash_token(creds.credentials))
    ).first()
    if row is None or row.AuthSession.expires_at <= now:
        raise _unauthorized()
    sess, user = row.AuthSession, row.User
    # Throttled to avoid a write on every request.
    if now - sess.last_used_at > timedelta(hours=1):
        sess.last_used_at = now
        db.commit()
    request.state.user_id = user.id
    return Auth(user=user, session=sess)


CurrentAuth = Annotated[Auth, Depends(get_auth)]
