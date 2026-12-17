from fastapi import APIRouter
from app.core.config import settings
router=APIRouter(tags=["health"])
@router.get("/health")
def health(): return {"status":"ok","version":"0.1.0","groq_configured":bool(settings.groq_api_key),"sarvam_configured":bool(settings.sarvam_api_key)}
