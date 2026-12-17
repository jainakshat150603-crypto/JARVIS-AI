from fastapi import FastAPI
from app.api.routes import health, assistant, speech

app = FastAPI(title="JARVIS API", version="0.1.0")
app.include_router(health.router, prefix="/api/v1")
app.include_router(assistant.router, prefix="/api/v1")
app.include_router(speech.router, prefix="/api/v1")
