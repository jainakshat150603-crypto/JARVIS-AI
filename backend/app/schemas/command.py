from typing import Any
from pydantic import BaseModel, ConfigDict, Field, field_validator

class CommandRequest(BaseModel):
    model_config = ConfigDict(extra="forbid")
    text: str = Field(min_length=1, max_length=1000)
    language: str = Field(default="en-IN", min_length=2, max_length=20)
    @field_validator("text")
    @classmethod
    def clean_text(cls, value: str) -> str:
        value = value.strip()
        if not value: raise ValueError("text must not be blank")
        return value

class CommandResponse(BaseModel):
    success: bool
    intent: str
    parameters: dict[str, Any] = {}
    response_text: str
    requires_confirmation: bool = False

class ChatResponse(BaseModel):
    response_text: str
