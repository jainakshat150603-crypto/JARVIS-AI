import json

from fastapi import APIRouter, HTTPException

from app.schemas.command import ChatResponse, CommandRequest, CommandResponse
from app.services.groq_service import chat
from app.services.intent_router import route_command

router = APIRouter(prefix="/assistant", tags=["assistant"])
SAFE = {"OPEN_APP", "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK",
        "UI_BACK", "UI_SCROLL_DOWN", "UI_SCROLL_UP", "UI_ACTIVATE"}
BLOCKED_TERMS = ("send", "pay", "purchase", "buy", "delete", "remove", "transfer",
                 "sign out", "log out", "change password", "account settings")


@router.post("/command", response_model=CommandResponse)
async def command(payload: CommandRequest) -> CommandResponse:
    direct = route_command(payload.text)
    if direct.success:
        return direct
    text = payload.text[:900]
    if any(term in text.lower() for term in BLOCKED_TERMS):
        return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                               response_text="I can't perform sensitive actions by voice.")
    prompt = (
        "Classify the request as one JSON object with intent, app_name, target, response_text. "
        "Allowed intents: OPEN_APP, PLAY_MEDIA, PAUSE_MEDIA, NEXT_TRACK, PREVIOUS_TRACK, "
        "UI_BACK, UI_SCROLL_DOWN, UI_SCROLL_UP, UI_ACTIVATE, CHAT, UNSUPPORTED. "
        "OPEN_APP app_name is the user's app name exactly, no package names. "
        "UI_ACTIVATE target must be the exact visible control label the user names. "
        "Never infer a sensitive action or choose a control the user did not name. "
        f"Request: {text}"
    )
    try:
        raw = await chat(prompt)
        start, end = raw.find("{"), raw.rfind("}")
        data = json.loads(raw[start:end + 1]) if start >= 0 and end >= start else {}
        intent = str(data.get("intent", "UNSUPPORTED")).upper()
        app = str(data.get("app_name", "")).strip()[:100]
        target = str(data.get("target", "")).strip()[:100]
        reply = str(data.get("response_text", "Done."))[:240].strip()
    except HTTPException:
        raise
    except (ValueError, TypeError, json.JSONDecodeError):
        return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                               response_text="I couldn't safely understand that request.")
    if intent not in SAFE:
        if intent == "CHAT":
            return CommandResponse(success=True, intent="CHAT", parameters={}, response_text=reply or "How can I help?")
        return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                               response_text=reply or "I can't perform that action.")
    if intent == "OPEN_APP" and not app:
        return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                               response_text="Say the name of the app to open.")
    if intent == "UI_ACTIVATE" and (not target or any(t in target.lower() for t in BLOCKED_TERMS)):
        return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                               response_text="That control isn't available for voice activation.")
    params = {"app_name": app} if intent == "OPEN_APP" else {"target": target} if intent == "UI_ACTIVATE" else {}
    return CommandResponse(success=True, intent=intent, parameters=params, response_text=reply or "Done.")


@router.post("/chat", response_model=ChatResponse)
async def chat_route(payload: CommandRequest) -> ChatResponse:
    return ChatResponse(response_text=await chat(payload.text))
