# Android permissions and privacy
- Microphone: request RECORD_AUDIO at runtime before recording. Wake-word listening is not implemented.
- Background wake word: Android foreground-service and microphone restrictions require design/testing; do not promise locked-screen availability.
- Media: only control sessions permitted by Android APIs; may require notification listener consent depending on approach.
- App launching: use explicit allowlisted package resolution/intents, account for Android package visibility.
- Never put Sarvam/Groq secrets in the APK; secure backend with authentication and HTTPS before remote access.
- Do not store raw audio by default. Obtain confirmation before sending messages or initiating calls.
