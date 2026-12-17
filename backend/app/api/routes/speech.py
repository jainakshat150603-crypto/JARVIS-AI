from fastapi import APIRouter, File, Form, UploadFile
from fastapi.responses import Response
from app.services.sarvam_stt import transcribe_audio
from app.services.sarvam_tts import synthesize_text
router=APIRouter(prefix="/speech",tags=["speech"])
@router.post("/transcribe")
async def transcribe(audio: UploadFile=File(...)): return await transcribe_audio(audio)
@router.post("/synthesize")
async def synthesize(text: str=Form(...), language_code: str=Form("en-IN")): return Response(await synthesize_text(text,language_code),media_type="audio/wav")
