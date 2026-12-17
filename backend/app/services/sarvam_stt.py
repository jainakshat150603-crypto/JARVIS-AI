import httpx
from fastapi import HTTPException, UploadFile
from app.core.config import settings

async def transcribe_audio(audio: UploadFile) -> dict:
    if not settings.sarvam_api_key: raise HTTPException(503,"SARVAM_API_KEY is not configured on the backend")
    content=await audio.read(10*1024*1024+1)
    if len(content)>10*1024*1024: raise HTTPException(413,"Audio file is too large")
    try:
        async with httpx.AsyncClient(timeout=settings.upstream_timeout_seconds) as client:
            response=await client.post("https://api.sarvam.ai/speech-to-text",headers={"api-subscription-key":settings.sarvam_api_key},data={"model":settings.sarvam_stt_model,"language_code":"unknown"},files={"file":(audio.filename or "audio.wav",content,audio.content_type or "audio/wav")})
        response.raise_for_status(); return response.json()
    except httpx.TimeoutException as exc: raise HTTPException(504,"Sarvam STT request timed out") from exc
    except (httpx.HTTPError, ValueError) as exc: raise HTTPException(502,"Sarvam STT request failed") from exc
