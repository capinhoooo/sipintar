from functools import lru_cache
from typing import Literal

from pydantic import Field, field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict


class Settings(BaseSettings):
    model_config = SettingsConfigDict(env_file=".env", env_file_encoding="utf-8", extra="ignore")

    app_env: Literal["development", "production", "test"] = "development"
    log_level: str = "INFO"
    database_url: str
    secret_key: str = Field(min_length=32)
    public_base_url: str = "http://localhost:8000"
    session_ttl_days: int = Field(default=180, ge=1, le=365)

    groq_api_key: str = ""
    groq_chat_model: str = "openai/gpt-oss-120b"
    groq_quiz_model: str = "openai/gpt-oss-120b"
    groq_timeout_seconds: float = 60.0
    groq_vision_model: str = "qwen/qwen3.8-27b"
    groq_whisper_model: str = "whisper-large-v3-turbo"
    groq_audio_timeout_seconds: float = 180.0
    # Source text per Groq call; gpt-oss-120b allows 8K tokens/min on the developer plan.
    ai_source_char_budget: int = Field(default=14000, ge=2000, le=200000)

    email_backend: Literal["smtp", "console"] = "smtp"
    gmail_address: str = ""
    gmail_app_password: str = ""
    email_from_name: str = "Si Pintar"

    scheduler_enabled: bool = True

    @field_validator("gmail_app_password")
    @classmethod
    def strip_spaces(cls, v: str) -> str:
        # Google displays app passwords in groups of four separated by spaces.
        return v.replace(" ", "")

    @property
    def ai_configured(self) -> bool:
        return bool(self.groq_api_key)

    @property
    def email_configured(self) -> bool:
        if self.email_backend == "console":
            return self.app_env != "production"
        return bool(self.gmail_address and self.gmail_app_password)


@lru_cache
def get_settings() -> Settings:
    return Settings()
