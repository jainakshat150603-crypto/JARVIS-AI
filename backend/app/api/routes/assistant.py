import json

from fastapi import APIRouter, HTTPException

from app.schemas.command import ChatResponse, CommandRequest, CommandResponse
from app.services.groq_service import chat
from app.services.intent_router import APP_PACKAGES, route_command

router = APIRouter(prefix="/assistant", tags=["assistant"])
SAFE = {"OPEN_APP", "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK"}


@router.post("/command", response_model=CommandResponse)
async def command(payload: CommandRequest) -> CommandResponse:
    direct = route_command(payload.text)
    if direct.success:
        return direct

    prompt = (
        "Return exactly one JSON object with intent, app_name, and response_text. "
        "Classify only as OPEN_APP, PLAY_MEDIA, PAUSE_MEDIA, NEXT_TRACK, PREVIOUS_TRACK, "
        "CHAT, or UNSUPPORTED. OPEN_APP app_name must be whatsapp, youtube, chrome, or spotify. "
        "Never propose or execute any other phone action. "
        f"User request: {payload.text[:900]}"
    )
    try:
        raw = await chat(prompt)
        start, end = raw.find("{"), raw.rfind("}")
        if start < 0 or end < start:
            raise ValueError("Model response was not JSON")
        data = json.loads(raw[start : end + 1])
        intent = str(data.get("intent", "UNSUPPORTED")).upper()
        app = str(data.get("app_name", "")).lower().strip()
        reply = str(data.get("response_text", "Done."))[:300].strip()
    except HTTPException:
        raise
    except (ValueError, TypeError, json.JSONDecodeError):
        return CommandResponse(
            success=False,
            intent="UNSUPPORTED",
            parameters={},
            response_text="I couldn't safely interpret that request.",
        )

    if intent == "OPEN_APP":
        if app not in APP_PACKAGES:
            return CommandResponse(
                success=False,
                intent="UNSUPPORTED",
                parameters={},
                response_text="That app is not supported.",
            )
        return CommandResponse(
            success=True,
            intent=intent,
            parameters={"app_name": app},
            response_text=reply or f"Opening {app}.",
        )
    if intent in SAFE - {"OPEN_APP"}:
        return CommandResponse(
            success=True, intent=intent, parameters={}, response_text=reply or "Done."
        )
    if intent == "CHAT":
        return CommandResponse(
            success=True,
            intent="CHAT",
            parameters={},
            response_text=reply or "How can I help?",
        )
    return CommandResponse(
        success=False,
        intent="UNSUPPORTED",
        parameters={},
        response_text=reply or "I can't perform that action.",
    )


@router.post("/chat", response_model=ChatResponse)
async def chat_route(payload: CommandRequest) -> ChatResponse:
    return ChatResponse(response_text=await chat(payload.text))
