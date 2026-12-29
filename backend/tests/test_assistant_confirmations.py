import asyncio
import json

from app.api.routes import assistant
from app.schemas.command import CommandRequest


def test_llm_call_selection_still_requires_phone_confirmation(monkeypatch):
    async def fake_chat(prompt: str) -> str:
        return json.dumps({"intent": "CALL_CONTACT", "target": "Mom"})
    monkeypatch.setattr(assistant, "chat", fake_chat)

    result = asyncio.run(assistant.command(CommandRequest(text="I would like you to call Mom")))
    assert result.success
    assert result.intent == "CALL_CONTACT"
    assert result.parameters == {"target": "Mom"}
    assert result.requires_confirmation


def test_llm_send_selection_only_prepares_confirmation(monkeypatch):
    async def fake_chat(prompt: str) -> str:
        return json.dumps({"intent": "UI_REQUEST_SEND"})
    monkeypatch.setattr(assistant, "chat", fake_chat)

    result = asyncio.run(assistant.command(CommandRequest(text="Could you send it from this chat")))
    assert result.success
    assert result.intent == "UI_REQUEST_SEND"
    assert result.requires_confirmation


def test_verification_code_request_stays_blocked(monkeypatch):
    async def unexpected_chat(prompt: str) -> str:
        raise AssertionError("Verification codes must not reach the model")
    monkeypatch.setattr(assistant, "chat", unexpected_chat)

    result = asyncio.run(assistant.command(CommandRequest(text="send a message saying OTP 123456")))
    assert not result.success
    assert result.intent == "UNSUPPORTED"


def test_payment_request_stays_blocked(monkeypatch):
    async def unexpected_chat(prompt: str) -> str:
        raise AssertionError("Blocked requests must not reach the model")
    monkeypatch.setattr(assistant, "chat", unexpected_chat)

    result = asyncio.run(assistant.command(CommandRequest(text="send money now")))
    assert not result.success
    assert result.intent == "UNSUPPORTED"
