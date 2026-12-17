import re
from app.schemas.command import CommandResponse

APP_PACKAGES={"whatsapp":"com.whatsapp","youtube":"com.google.android.youtube","chrome":"com.android.chrome","spotify":"com.spotify.music"}
APP_ALIASES={"whats app":"whatsapp","you tube":"youtube","google chrome":"chrome","google music":"spotify"}

def route_command(text:str)->CommandResponse:
    normalized=re.sub(r"[^a-z0-9 ]"," ",text.lower())
    normalized=re.sub(r"\s+"," ",normalized).strip()
    normalized=re.sub(r"^(hey )?jarvis[ ,]*","",normalized).strip()
    for alias,app in APP_ALIASES.items(): normalized=re.sub(rf"\b{re.escape(alias)}\b",app,normalized)
    for app in APP_PACKAGES:
        if re.search(rf"\b{app}\b", normalized) and re.search(r"\b(open|launch|start|show|go to)\b", normalized):
            return CommandResponse(success=True,intent="OPEN_APP",parameters={"app_name":app,"package_name":APP_PACKAGES[app]},response_text=f"Opening {app}.")
        if re.fullmatch(rf"(?:please )?(?:can you )?(?:open|launch|start|show|go to) (?:my )?{app}(?: app)?",normalized) or normalized==app:
            return CommandResponse(success=True,intent="OPEN_APP",parameters={"app_name":app,"package_name":APP_PACKAGES[app]},response_text=f"Opening {app}.")
    media_patterns={r"\b(play|start|resume) (the )?(music|song|media)\b":"PLAY_MEDIA",r"\b(pause|stop) (the )?(music|song|media)\b":"PAUSE_MEDIA",r"\b(next|skip) (track|song)\b":"NEXT_TRACK",r"\b(previous|back) (track|song)\b":"PREVIOUS_TRACK"}
    for pattern,intent in media_patterns.items():
        if re.search(pattern,normalized):return CommandResponse(success=True,intent=intent,parameters={},response_text="Done.")
    return CommandResponse(success=False,intent="UNSUPPORTED",parameters={},response_text="I couldn't map that to a supported app or media control.")
