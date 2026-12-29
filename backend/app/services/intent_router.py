import re
from app.schemas.command import CommandResponse

def _result(intent: str, parameters: dict | None = None, text: str = "Okay.") -> CommandResponse:
    return CommandResponse(
        success=True,
        intent=intent,
        parameters=parameters or {},
        response_text=text,
        requires_confirmation=intent in {"CALL_CONTACT", "UI_REQUEST_SEND"},
    )

def route_command(text: str) -> CommandResponse | None:
    normalized = re.sub(r"[^a-z0-9 ]", " ", text.lower())
    normalized = re.sub(r"\s+", " ", normalized).strip()
    normalized = re.sub(r"^(?:(?:hey )?jarvis)[ ,]*", "", normalized).strip()
    spoken = re.sub(r"^(?:hey\s+)?jarvis[,\s]*", "", text.strip(), flags=re.I)
    spoken = re.sub(r"^please\s+", "", spoken, flags=re.I)

    spoken = re.sub(r"^(?:can you|could you|would you)\s+", "", spoken, flags=re.I)
    plain = re.sub(r"^(?:please|can you|could you|would you)\s+", "", normalized).strip()

    call = re.fullmatch(
        r"(?:call|dial|phone|make (?:a )?call to|place (?:a )?call to) "
        r"(?:(?:my|the) )?(?:contact )?(.+)",
        plain,
    )
    if call:
        target = call.group(1).strip()
        if 2 <= len(target) <= 60 and re.search(r"[a-z]", target):
            return _result("CALL_CONTACT", {"target": target}, "I will find the contact and ask before calling.")
        return CommandResponse(success=False, intent="NEEDS_DETAILS", parameters={},
                               response_text="Say a contact name with at least two letters.")
    if re.fullmatch(
        r"(?:send|send (?:a|the|this|my) message|send message|send it|send now|"
        r"send this|send the text|confirm send|(?:tap|click|press) (?:on )?(?:the )?send(?: button)?)",
        plain,
    ):
        return _result("UI_REQUEST_SEND", text="I will check the draft and ask before sending.")
    dictated = re.fullmatch(
        r"(?:type|write|enter|dictate)(?:\s+(?:this|the following|a message(?: saying)?|"
        r"the message|message))?\s+(.+)",
        spoken,
        flags=re.I,
    )
    if not dictated:
        dictated = re.fullmatch(
            r"(?:send (?:a|the|this) message (?:saying|that says)|reply (?:with|saying))\s+(.+)",
            spoken,
            flags=re.I,
        )
    if dictated:
        value = dictated.group(1).strip()
        if 1 <= len(value) <= 500:
            return _result("UI_TYPE_TEXT", {"query": value}, "I will type this in the open chat and ask before sending.")
        return CommandResponse(success=False, intent="NEEDS_DETAILS", parameters={},
                               response_text="Message text must be 500 characters or fewer.")

    alarm = re.fullmatch(
        r"(?:set (?:an? )?alarm for|wake me up at)\s+(\d{1,2}(?::\d{2})?\s*(?:am|pm)?)",
        spoken, flags=re.I,
    )
    if alarm:
        return _result("SET_ALARM", {"query": alarm.group(1)}, "Opening the Clock app for your alarm.")
    timer = re.fullmatch(
        r"(?:set|start|create) (?:a )?timer for\s+(\d{1,3}\s*(?:seconds?|minutes?|hours?))",
        spoken, flags=re.I,
    )
    if timer:
        return _result("CREATE_TIMER", {"query": timer.group(1)}, "Opening the Clock app for your timer.")
    event = re.fullmatch(
        r"(?:create|add|make) (?:a )?calendar event (?:called |named |for )?(.+)",
        spoken, flags=re.I,
    )
    if event:
        return _result("CREATE_CALENDAR_EVENT", {"query": event.group(1)[:100]},
                       "Opening the calendar event editor.")
    web = re.fullmatch(r"(?:search (?:the )?web for|google)\s+(.+)", spoken, flags=re.I)
    if web:
        return _result("SEARCH_WEB", {"query": web.group(1)[:120]}, "Opening web search.")
    nearby = re.fullmatch(r"(?:find|search for)\s+(.+?)\s+near(?:by| me)", spoken, flags=re.I)
    if nearby:
        return _result("SEARCH_NEARBY", {"query": nearby.group(1)[:100]}, "Opening map search.")
    simple_actions = {
        "show recent apps": "UI_RECENTS",
        "is there any update for me": "READ_NOTIFICATIONS",
        "any updates for me": "READ_NOTIFICATIONS",
        "do i have any updates": "READ_NOTIFICATIONS",
        "read my notifications": "READ_NOTIFICATIONS",
        "open gallery": "OPEN_GALLERY",
        "open browser": "OPEN_BROWSER",
        "open messages": "OPEN_MESSAGES",
        "open calendar": "OPEN_CALENDAR",
        "show photos": "OPEN_PHOTO_PICKER",
        "open alarms": "OPEN_ALARMS",
        "open maps": "OPEN_MAPS",
        "open photo picker": "OPEN_PHOTO_PICKER",
        "turn on flashlight": "FLASHLIGHT_ON",
        "turn off flashlight": "FLASHLIGHT_OFF",
        "mute media": "MUTE_MEDIA",
        "unmute media": "UNMUTE_MEDIA",
        "device info": "DEVICE_INFO",
    }
    if normalized in simple_actions:
        return _result(simple_actions[normalized], text="Okay.")

    if re.search(r"\b(go back|navigate back|back one page)\b", normalized):
        return _result("UI_BACK", text="Going back.")
    if re.search(r"\bscroll\s+(?:the page )?down\b", normalized):
        return _result("UI_SCROLL_DOWN", text="Scrolling down.")
    if re.search(r"\bscroll\s+(?:the page )?(?:up|back|back up)\b", normalized):
        return _result("UI_SCROLL_UP", text="Scrolling up.")
    swipe = re.search(
        r"\b(?:swipe|slide)\s+(?:the (?:page|screen) )?(?:to (?:the )?)?(left|right|up|down)\b",
        normalized,
    )
    if swipe:
        direction = swipe.group(1).upper()
        return _result(f"UI_SWIPE_{direction}", text=f"Swiping {direction.lower()}.")
    if re.search(r"\bscroll\s+(?:the page )?left\b", normalized):
        return _result("UI_SWIPE_LEFT", text="Swiping left.")
    if re.search(r"\bscroll\s+(?:the page )?right\b", normalized):
        return _result("UI_SWIPE_RIGHT", text="Swiping right.")

    chat_match = re.fullmatch(
        r"(?:please )?(?:open|show|go to|view) (?:(?:the|a|my|any) )?"
        r"(?:chat|conversation)(?: (?:with|for|named))?(?: (.+))?",
        normalized,
    )
    if not chat_match:
        chat_match = re.fullmatch(
            r"(?:please )?(?:open|show|view) (.+?) (?:chat|conversation)",
            normalized,
        )
    if chat_match:
        target = (chat_match.group(1) or "").strip()
        if not target:
            return CommandResponse(
                success=False, intent="NEEDS_DETAILS", parameters={},
                response_text="Which chat should I open? Say, open chat with a name.",
            )
        return _result("UI_OPEN_CHAT", {"target": target[:100]}, f"Opening the chat with {target}.")

    search_match = re.fullmatch(
        r"(?:please )?(?:search(?: for)?|find|look for) (.+)",
        normalized,
    )
    if search_match:
        query = search_match.group(1).strip()
        return _result("UI_SEARCH", {"query": query[:120]}, f"Searching for {query}.")

    activation = re.fullmatch(
        r"(?:please )?(?:tap|click|press|select|choose) (?:on )?(?:the )?(.+)",
        normalized,
    )
    if activation:
        target = activation.group(1).strip()
        if re.search(r"\b(send|pay|purchase|buy|delete|remove|transfer|submit|confirm|log out|sign out)\b", target):
            return CommandResponse(
                success=False, intent="UNSUPPORTED", parameters={},
                response_text="That control can make a sensitive change and isn't available by voice.",
            )
        return _result("UI_ACTIVATE", {"target": target[:100]}, f"Opening {target}.")

    app_match = re.fullmatch(
        r"(?:please )?(?:(?:can|could|would) you )?"
        r"(?:open|launch|start|show|go to|open up) "
        r"(?:(?:my|the) )?(.+?)(?: app| application)?",
        normalized,
    )
    if app_match:
        app = app_match.group(1).strip()
        if re.search(r"\b(and then|then|and|after that)\b", app):
            return None
        if app and app not in {"chat", "conversation", "search", "it"}:
            return _result("OPEN_APP", {"app_name": app[:100]}, f"Opening {app}.")

    media_patterns = {
        r"\b(play|start|resume) (the )?(music|song|media)\b": "PLAY_MEDIA",
        r"\b(pause|stop) (the )?(music|song|media)\b": "PAUSE_MEDIA",
        r"\b(next|skip) (track|song)\b": "NEXT_TRACK",
        r"\b(previous|back) (track|song)\b": "PREVIOUS_TRACK",
    }
    for pattern, intent in media_patterns.items():
        if re.search(pattern, normalized):
            return _result(intent, text="Done.")
    return CommandResponse(success=False, intent="UNSUPPORTED", parameters={},
                           response_text="I couldn't map that to a supported action.")
