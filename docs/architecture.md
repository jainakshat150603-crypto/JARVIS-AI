# Architecture
Android local wake-word -> audio capture -> FastAPI -> Sarvam STT -> deterministic intent router or Groq LLM -> validated action schema -> Android action executor -> optional Sarvam TTS -> playback.

Android, not the backend, executes phone actions. Never execute arbitrary model-generated code. Simple commands bypass LLM. Require user confirmation for messaging/calling/destructive actions.
