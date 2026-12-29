# JARVIS AI

## Run the backend

Keep provider credentials in `backend/.env`; never copy them into Android.

For the current phone setup, Windows Mobile Hotspot gives the computer the gateway address `192.168.137.1`, and the phone is connected to that hotspot. Start FastAPI bound only to that hotspot interface:

```powershell
cd "C:\Users\akshat.jain\Downloads\⬇️ Download JARVIS-AI-Starter\JARVIS-AI"
.\backend\.venv\Scripts\python.exe -m uvicorn app.main:app --host 192.168.137.1 --port 5173
```

Keep the terminal, computer, and Windows Mobile Hotspot on while using the assistant. Check the backend at `http://192.168.137.1:5173/api/v1/health`.

If the health check works on the computer but the phone cannot connect, Windows Firewall needs an inbound rule. Open PowerShell as Administrator once and run this narrowly scoped rule for the phone hotspot subnet:

```powershell
New-NetFirewallRule -DisplayName "JARVIS FastAPI from phone hotspot" -Direction Inbound -Protocol TCP -LocalPort 5173 -Action Allow -RemoteAddress 192.168.137.0/24 -Profile Any
```

Run backend tests from the project root:

```powershell
.\backend\.venv\Scripts\python.exe -m pytest .\backend\tests
```

## Build the Android APK

The current app defaults to the deployed Render HTTPS backend. Android SDK Platform 35 and JDK 17 are required. To use a local hotspot backend, pass `-PJARVIS_API_BASE_URL=http://192.168.137.1:5173` during the build. The Android Studio Gradle Build tool handles the project's Unicode directory name.

```powershell
cd .\android-app
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:ANDROID_SDK_ROOT = 'C:\Users\akshat.jain\AppData\Local\Android\Sdk'
& 'C:\Users\akshat.jain\Tools\gradle\gradle-8.9\bin\gradle.bat' :app:assembleDebug --no-daemon
```

Install initially over USB:

```powershell
adb install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk
```

Open JARVIS once and grant microphone access. Contacts/Phone, screen navigation, and notification access are optional and requested or guided separately. With the default Render URL, USB and `adb reverse` are not needed after installation. For a local backend, connect the phone to the Windows hotspot and rebuild with `-PJARVIS_API_BASE_URL=http://<computer-address>:5173`.

## Deploy the backend to Render

The root `render.yaml` defines a Docker web service with the health check at `/api/v1/health`. Push this project to GitHub, connect that repository to Render, and create a Blueprint from the repository. Enter `GROQ_API_KEY` and `SARVAM_API_KEY` in Render when prompted; never commit `backend/.env`.

After deployment, copy the Render HTTPS service URL and build the Android app against it:

```powershell
cd .\android-app
& 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot\bin\java.exe' -version
& 'C:\Users\akshat.jain\Tools\gradle\gradle-8.9\bin\gradle.bat' :app:assembleDebug --no-daemon -PJARVIS_API_BASE_URL=https://YOUR-SERVICE.onrender.com
```

Check `https://YOUR-SERVICE.onrender.com/api/v1/health` before installing that APK. Render's free plan may spin down while idle and cause a delay on the first request; choose an always-on paid plan if uninterrupted response is required.

The app uses ONNX Runtime, OkHttp, Kotlin Coroutines, Compose Material 3, and JUnit 4 for route tests. `hey_jarvis.onnx` is present in assets, but the live wake phrase currently uses Android SpeechRecognizer. The ONNX detector is not connected to the service because the training notebook's audio feature extraction is missing; feeding raw PCM into the model's `[1, 16, 96]` input would produce unreliable scores. Integrate the exact training preprocessing and validate on-device before enabling ONNX wake detection.

## Current Android architecture and supported controls

`JarvisVoiceService` owns listening, local routing, backend fallback, confirmation state, and TTS. Interrupted commands cancel their pending backend request, and Pause keeps a limited recognizer active for “Jarvis continue.” `SafeCommandExecutor` keeps explicit phone and Accessibility actions. `tools/ToolRegistry.kt` registers official Android action handoffs with metadata, permission checks, and result messages. The notification listener reads up to three recent visible notifications only when enabled by the user and the phone is unlocked; it does not store or log message text. `MainActivity` shows an animated portal and brief status. Tap the portal to speak; hold it for language, permission setup, typed command fallback, and stop controls. The ongoing JARVIS notification also has a Stop action.

Current commands include opening installed apps, calls with contact confirmation, contact search and contact-editor handoff, composing an SMS draft for one unambiguous contact, typing and confirmed sending through visible UI, app search/navigation, media and volume, battery and network status, flashlight after Camera permission, Clock handoffs for alarms and timers, the calendar event editor, map and web search, text sharing through the system chooser, camera/dialer/settings requests, and opt-in notification reading. For screen navigation say “swipe left,” “swipe right,” “swipe up,” or “swipe down”: the finger moves in the named arrow direction. “Scroll down” moves page content down; “scroll back” moves it up. Say “tap on Search” using a visible control name. Screen navigation requires the user-enabled Accessibility service with gesture access and an unlocked phone. If swipes fail after an update, turn JARVIS screen navigation off and on again in Android Accessibility settings. Say “is there any update for me?” to read current top-bar notifications after granting notification access. In an open chat, say “type Hi, how are you?” or “send a message saying Hi, how are you?” JARVIS types the draft and immediately asks whether to send it when it finds a safe chat Send button. Say “confirm send” or “cancel.” You can also say “send the message” for an existing JARVIS draft. For calls, say “call Mom” or “make a call to Mom,” then “confirm call” only after JARVIS identifies the contact. The backend may classify these requests, but only Android validates the chat or contact and performs the confirmed action. JARVIS refuses other sensitive controls; some apps or screens may reject a gesture. Alarm, timer, calendar, and share actions open a system UI for review; JARVIS does not claim they were saved or sent. Speech recognition can be set to English, Hindi, or Hinglish by holding the portal; the offline router recognizes a small set of Hindi/Hinglish phrases. This is not full automatic language detection, and other Hindi requests depend on the backend. Wi-Fi and Bluetooth requests open system settings because direct switching is restricted. The app cannot bypass device lock, OTP, CAPTCHA, banking controls, or app-specific private screens. It does not yet implement direct SMS sending (SMS drafts require a tap in the messaging app), reminders, location sharing, photo search, screenshots, or persistent memory. See [MANUAL_TEST_CHECKLIST.md](android-app/MANUAL_TEST_CHECKLIST.md) for device verification.

Run route tests from a short Windows path. The downloaded project folder contains an emoji that Windows batch Gradle wrapper paths cannot resolve reliably. A temporary drive mapping avoids that issue:

```powershell
subst J: "C:\Users\akshat.jain\Downloads\⬇️ Download JARVIS-AI-Starter\JARVIS-AI"
Set-Location J:\android-app
.\gradlew.bat :app:testDebugUnitTest --no-daemon
Set-Location C:\
subst J: /D
```

For app installation on the connected iQOO, use `adb install --no-streaming -r .\app\build\outputs\apk\debug\app-debug.apk` from `android-app`. The phone must show `device` (not `unauthorized`) in `adb devices`.
