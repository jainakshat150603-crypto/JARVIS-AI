from app.services.intent_router import route_command

def test_supported_apps():
    for app in ("whatsapp","youtube","chrome","spotify"):
        result=route_command(f"open {app}"); assert result.success and result.parameters["app_name"]==app

def test_media_actions():
    assert route_command("play music").intent=="PLAY_MEDIA"
    assert route_command("previous track").intent=="PREVIOUS_TRACK"

def test_reject_unknown(): assert route_command("delete everything").intent=="UNSUPPORTED"

def test_screen_gestures_and_named_tap():
    assert route_command("scroll down").intent == "UI_SCROLL_DOWN"
    assert route_command("scroll back").intent == "UI_SCROLL_UP"
    assert route_command("swipe left").intent == "UI_SWIPE_LEFT"
    assert route_command("swipe right").intent == "UI_SWIPE_RIGHT"
    assert route_command("swipe up").intent == "UI_SWIPE_UP"
    assert route_command("swipe down").intent == "UI_SWIPE_DOWN"
    assert route_command("swipe to the left").intent == "UI_SWIPE_LEFT"
    assert route_command("is there any update for me").intent == "READ_NOTIFICATIONS"
    tap = route_command("tap on the Login button")
    assert tap.intent == "UI_ACTIVATE"
    assert tap.parameters == {"target": "login button"}
    assert route_command("tap on Send").intent == "UI_REQUEST_SEND"


def test_call_and_chat_draft_require_on_device_confirmation():
    call = route_command("make a call to Mom")
    assert call.intent == "CALL_CONTACT"
    assert call.parameters == {"target": "mom"}
    assert call.requires_confirmation
    send = route_command("send this message")
    assert send.intent == "UI_REQUEST_SEND"
    assert send.requires_confirmation
    typed = route_command("send a message saying Hi, how are you?")
    assert typed.intent == "UI_TYPE_TEXT"
    assert typed.parameters == {"query": "Hi, how are you?"}
    assert not typed.requires_confirmation


def test_official_action_routing():
    assert route_command("set an alarm for 7:30 AM").parameters == {"query": "7:30 AM"}
    assert route_command("set a timer for 5 minutes").intent == "CREATE_TIMER"
    assert route_command("find restaurants near me").intent == "SEARCH_NEARBY"
    assert route_command("create calendar event called Team review").intent == "CREATE_CALENDAR_EVENT"
    assert route_command("turn on flashlight").intent == "FLASHLIGHT_ON"
    assert route_command("show recent apps").intent == "UI_RECENTS"
