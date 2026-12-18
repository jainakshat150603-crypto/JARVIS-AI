import logging

import httpx
from fastapi import HTTPException

from app.core.config import settings

logger = logging.getLogger(__name__)


async def chat(prompt: str) -> str:
    if not settings.groq_api_key:
        raise HTTPException(503, "GROQ_API_KEY is not configured on the backend.")

    payload = {
        "model": settings.groq_model,
        "temperature": 0.2,
        "max_tokens": 800,
        "messages": [
            {"role": "system", "content": "You are JARVIS. Reply briefly and never provide executable phone commands."},
            {"role": "user", "content": prompt},
        ],
    }
    try:
        async with httpx.AsyncClient(timeout=settings.upstream_timeout_seconds) as client:
            response = await client.post(
                "https://api.groq.com/openai/v1/chat/completions",
                headers={"Authorization": f"Bearer {settings.groq_api_key}"},
                json=payload,
            )
        response.raise_for_status()
        data = response.json()
        answer = data["choices"][0]["message"]["content"]
        if not isinstance(answer, str) or not answer.strip():
            raise HTTPException(502, "Groq returned an empty response.")
        return answer.strip()
    except httpx.HTTPStatusError as exc:
        status = exc.response.status_code
        logger.warning("Groq upstream returned HTTP %s", status)
        if status in (401, 403):
            raise HTTPException(503, "Groq authentication failed. Update GROQ_API_KEY on the backend.") from exc
        if status == 429:
            raise HTTPException(503, "Groq rate limit reached. Try again shortly.") from exc
        raise HTTPException(502, f"Groq request failed (upstream HTTP {status}).") from exc
    except httpx.TimeoutException as exc:
        raise HTTPException(504, "Groq request timed out.") from exc
    except (httpx.HTTPError, ValueError, KeyError, IndexError, TypeError) as exc:
        logger.warning("Groq request or response failed: %s", type(exc).__name__)
        raise HTTPException(502, "Groq request failed.") from exc
