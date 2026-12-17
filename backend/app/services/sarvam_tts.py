import base64, binascii, httpx
from fastapi import HTTPException
from app.core.config import settings

async def synthesize_text(text: str, language_code: str = "en-IN") -> bytes:
    if not settings.sarvam_api_key: raise HTTPException(503,"SARVAM_API_KEY is not configured on the backend")
    if not text.strip() or len(text)>1000: raise HTTPException(422,"text must contain 1-1000 characters")
    payload={"inputs":[text.strip()],"target_language_code":language_code,"speaker":settings.sarvam_tts_speaker,"model":settings.sarvam_tts_model,"enable_preprocessing":True}
    try:
        async with httpx.AsyncClient(timeout=settings.upstream_timeout_seconds) as client: response=await client.post("https://api.sarvam.ai/text-to-speech",headers={"api-subscription-key":settings.sarvam_api_key},json=payload)
        response.raise_for_status(); audio=(response.json().get("audios") or [None])[0]
        if not audio: raise HTTPException(502,"Sarvam TTS returned no audio")
        return base64.b64decode(audio)
    except HTTPException: raise
    except (httpx.TimeoutException,) as exc: raise HTTPException(504,"Sarvam TTS request timed out") from exc
    except (httpx.HTTPError, ValueError, binascii.Error, KeyError) as exc: raise HTTPException(502,"Sarvam TTS request failed") from exc
