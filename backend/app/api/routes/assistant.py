import json
import re

from fastapi import APIRouter, HTTPException

from app.schemas.command import ChatResponse, CommandRequest, CommandResponse
from app.services.groq_service import chat
from app.services.intent_router import route_command

router = APIRouter(prefix="/assistant", tags=["assistant"])

SAFE_INTENTS = {
    "OPEN_APP", "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK",
    "UI_BACK", "UI_SCROLL_DOWN", "UI_SCROLL_UP", "UI_SWIPE_LEFT", "UI_SWIPE_RIGHT",
    "UI_SWIPE_UP", "UI_SWIPE_DOWN", "READ_NOTIFICATIONS",
    "UI_ACTIVATE", "UI_SEARCH",
    "UI_OPEN_CHAT", "UI_RECENTS", "OPEN_PHOTO_PICKER", "OPEN_ALARMS", "OPEN_MAPS",
    "OPEN_BROWSER", "OPEN_MESSAGES", "OPEN_CALENDAR", "OPEN_GALLERY",
    "SET_ALARM", "CREATE_TIMER", "CREATE_CALENDAR_EVENT", "SEARCH_WEB", "SEARCH_NEARBY",
    "FLASHLIGHT_ON", "FLASHLIGHT_OFF", "MUTE_MEDIA", "UNMUTE_MEDIA", "DEVICE_INFO",
    "BATTERY_STATUS", "NETWORK_STATUS", "OPEN_SETTINGS", "OPEN_DISPLAY_SETTINGS",
    "OPEN_BLUETOOTH_SETTINGS", "OPEN_WIFI_SETTINGS", "OPEN_DIALER", "OPEN_CAMERA",
}
BLOCKED_ACTION = re.compile(
    r"\b(?:send|pay|purchase|buy|delete|remove|transfer|sign out|log out|"
    r"change password|account settings)\b",
    re.IGNORECASE,
)


@router.post("/command", response_model=CommandResponse)
async def command(payload: CommandRequest) -> CommandResponse:
    direct = route_command(payload.text)
    if direct is not None and (direct.success or direct.intent == "NEEDS_DETAILS"):
        return direct

    text = payload.text[:900]
    if BLOCKED_ACTION.search(text):
        return CommandResponse(
            success=False,
            intent="UNSUPPORTED",
            parameters={},
            response_text="I can't perform sensitive actions by voice.",
        )
    if re.match(r"^(what|who|where|why|how|when|tell me|explain)\b", text.lower()):
        answer = await chat(text)
        return CommandResponse(
            success=True,
            intent="CHAT",
            parameters={},
            response_text=answer[:240],
        )

    prompt = (
        "Return one JSON object with intent, app_name, target, query, response_text. "
        "Allowed intents: OPEN_APP, PLAY_MEDIA, PAUSE_MEDIA, NEXT_TRACK, PREVIOUS_TRACK, "
        "UI_BACK, UI_SCROLL_DOWN, UI_SCROLL_UP, UI_SWIPE_LEFT, UI_SWIPE_RIGHT, "
        "UI_SWIPE_UP, UI_SWIPE_DOWN, READ_NOTIFICATIONS, "
        "UI_ACTIVATE, UI_SEARCH, UI_OPEN_CHAT, UI_RECENTS, "
        "OPEN_PHOTO_PICKER, OPEN_ALARMS, OPEN_MAPS, OPEN_BROWSER, OPEN_MESSAGES, "
        "OPEN_CALENDAR, OPEN_GALLERY, SET_ALARM, CREATE_TIMER, "
        "CREATE_CALENDAR_EVENT, SEARCH_WEB, SEARCH_NEARBY, FLASHLIGHT_ON, FLASHLIGHT_OFF, "
        "MUTE_MEDIA, UNMUTE_MEDIA, DEVICE_INFO, BATTERY_STATUS, NETWORK_STATUS, "
        "OPEN_SETTINGS, OPEN_DISPLAY_SETTINGS, OPEN_BLUETOOTH_SETTINGS, OPEN_WIFI_SETTINGS, "
        "OPEN_DIALER, OPEN_CAMERA, CHAT, UNSUPPORTED. "
        "Use CHAT for questions or general conversation, with a brief answer in response_text. "
        "Use READ_NOTIFICATIONS for questions about current updates in the notification bar. "
        "OPEN_APP app_name must be only the installed app's visible name. "
        "UI_OPEN_CHAT target is only the person's/chat name. UI_SEARCH query is only the text "
        "to search for in the current app. UI_ACTIVATE target is the exact visible, harmless "
        "control label explicitly named by the user. Never infer a tap, select sensitive "
        "controls, send messages, submit forms, or perform purchases/account changes. "
        "For multi-action requests choose only the first safe navigation action. "
        f"User request: {text}"
    )
    try:
        raw = await chat(prompt)
        start, end = raw.find("{"), raw.rfind("}")
        data = json.loads(raw[start : end + 1]) if start >= 0 and end >= start else {}
        intent = str(data.get("intent", "UNSUPPORTED")).upper()
        app = str(data.get("app_name", "")).strip()[:100]
        target = str(data.get("target", "")).strip()[:100]
        query = str(data.get("query", "")).strip()[:120]
        reply = str(data.get("response_text", "")).strip()[:240]
    except HTTPException:
        raise
    except (ValueError, TypeError, json.JSONDecodeError):
        return CommandResponse(
            success=False,
            intent="UNSUPPORTED",
            parameters={},
            response_text="I couldn't safely understand that request.",
        )

    if intent == "CHAT":
        return CommandResponse(
            success=True, intent="CHAT", parameters={},
            response_text=reply or "How can I help?",
        )
    if intent not in SAFE_INTENTS:
        return CommandResponse(
            success=False, intent="UNSUPPORTED", parameters={},
            response_text=reply or "I can't perform that action.",
        )

    parameters = {}
    if intent == "OPEN_APP" and app:
        parameters["app_name"] = app
    elif intent in {"UI_ACTIVATE", "UI_OPEN_CHAT"} and target:
        parameters["target"] = target
    elif intent in {"UI_SEARCH", "SET_ALARM", "CREATE_TIMER", "CREATE_CALENDAR_EVENT",
                    "SEARCH_WEB", "SEARCH_NEARBY"} and query:
        parameters["query"] = query

    required = {
        "OPEN_APP": "app_name",
        "UI_ACTIVATE": "target",
        "UI_OPEN_CHAT": "target",
        "UI_SEARCH": "query",
        "SET_ALARM": "query",
        "CREATE_TIMER": "query",
        "CREATE_CALENDAR_EVENT": "query",
        "SEARCH_WEB": "query",
        "SEARCH_NEARBY": "query",
    }
    if intent in required and required[intent] not in parameters:
        message = {
            "OPEN_APP": "Say the name of the app to open.",
            "UI_ACTIVATE": "Name the visible control to activate.",
            "UI_OPEN_CHAT": "Say open chat with, followed by the chat or contact name.",
            "UI_SEARCH": "Say search for, followed by the words to find.",
            "SET_ALARM": "Say a time, such as 7:30 AM.",
            "CREATE_TIMER": "Say a duration, such as 5 minutes.",
            "CREATE_CALENDAR_EVENT": "Say a short event title.",
            "SEARCH_WEB": "Say what to search for.",
            "SEARCH_NEARBY": "Say which place to find.",
        }[intent]
        return CommandResponse(
            success=False, intent="NEEDS_DETAILS", parameters={},
            response_text=message,
        )

    if intent == "SET_ALARM" and not re.fullmatch(r"\d{1,2}(?::\d{2})?\s*(?:am|pm)?", query, re.I):
        return CommandResponse(success=False, intent="NEEDS_DETAILS", parameters={},
                               response_text="Say a valid alarm time, such as 7:30 AM.")
    if intent == "CREATE_TIMER" and not re.fullmatch(r"\d{1,3}\s*(?:seconds?|minutes?|hours?)", query, re.I):
        return CommandResponse(success=False, intent="NEEDS_DETAILS", parameters={},
                               response_text="Say a timer duration, such as 5 minutes.")
    return CommandResponse(
        success=True, intent=intent, parameters=parameters,
        response_text=reply or "Okay.",
    )


@router.post("/chat", response_model=ChatResponse)
async def chat_route(payload: CommandRequest) -> ChatResponse:
    return ChatResponse(response_text=await chat(payload.text))
