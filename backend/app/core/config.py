from pathlib import Path
from pydantic_settings import BaseSettings, SettingsConfigDict

_BACKEND_DIR = Path(__file__).resolve().parents[2]

class Settings(BaseSettings):
    groq_api_key: str = ""
    sarvam_api_key: str = ""
    groq_model: str = "openai/gpt-oss-20b"
    sarvam_stt_model: str = "saaras:v2.5"
    sarvam_tts_model: str = "bulbul:v3"
    sarvam_tts_speaker: str = "shreya"
    upstream_timeout_seconds: float = 30.0
    model_config = SettingsConfigDict(env_file=_BACKEND_DIR / ".env", extra="ignore")

settings = Settings()
