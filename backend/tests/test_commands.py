from app.services.intent_router import route_command

def test_supported_apps():
    for app in ("whatsapp","youtube","chrome","spotify"):
        result=route_command(f"open {app}"); assert result.success and result.parameters["app_name"]==app

def test_media_actions():
    assert route_command("play music").intent=="PLAY_MEDIA"
    assert route_command("previous track").intent=="PREVIOUS_TRACK"

def test_reject_unknown(): assert route_command("delete everything").intent=="UNSUPPORTED"
