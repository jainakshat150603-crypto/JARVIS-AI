import httpx
from fastapi import HTTPException
from app.core.config import settings

async def chat(prompt: str) -> str:
    if not settings.groq_api_key: raise HTTPException(503, "GROQ_API_KEY is not configured on the backend")
    payload={"model":settings.groq_model,"temperature":0.2,"max_tokens":300,"messages":[{"role":"system","content":"You are JARVIS. Reply briefly and never provide executable phone commands."},{"role":"user","content":prompt}]}
    try:
        async with httpx.AsyncClient(timeout=settings.upstream_timeout_seconds) as client:
            response=await client.post("https://api.groq.com/openai/v1/chat/completions",headers={"Authorization":f"Bearer {settings.groq_api_key}"},json=payload)
        response.raise_for_status(); data=response.json(); return data["choices"][0]["message"]["content"].strip()
    except httpx.TimeoutException as exc: raise HTTPException(504,"Groq request timed out") from exc
    except (httpx.HTTPError, KeyError, IndexError, TypeError) as exc: raise HTTPException(502,"Groq request failed") from exc
