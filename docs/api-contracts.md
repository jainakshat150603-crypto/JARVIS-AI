# API contracts
`GET /api/v1/health` -> `{ "status": "ok", "version": "0.1.0" }`

`POST /api/v1/assistant/command` body: `{ "text": "Jarvis open WhatsApp", "language": "en-IN" }`

Response: `{ "success": true, "intent": "OPEN_APP", "parameters": { "app_name": "whatsapp" }, "response_text": "Opening whatsapp.", "requires_confirmation": false }`

`POST /api/v1/speech/transcribe`, `/synthesize`, `/assistant/chat` are reserved and currently return HTTP 501.
