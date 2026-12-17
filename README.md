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

## Build the Wi-Fi Android APK

The current app build is configured to call `http://192.168.137.1:5173`. Build it with Android SDK Platform 35 and JDK 17:

```powershell
cd .\android-app
$env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot'
$env:ANDROID_SDK_ROOT = 'C:\Users\akshat.jain\AppData\Local\Android\Sdk'
& 'C:\Users\akshat.jain\Tools\gradle\gradle-8.9\bin\gradle.bat' :app:assembleDebug --no-daemon -PJARVIS_API_BASE_URL=http://192.168.137.1:5173
```

Install initially over USB:

```powershell
adb install -r .\app\build\outputs\apk\debug\app-debug.apk
```

Open JARVIS once and allow microphone and notifications. USB and `adb reverse` are not needed for network access after installation. Keep the phone connected to this Windows hotspot. If the phone or hotspot uses a different subnet, rebuild with `-PJARVIS_API_BASE_URL=http://<computer-address>:5173`.

## Deploy the backend to Render

The root `render.yaml` defines a Docker web service with the health check at `/api/v1/health`. Push this project to GitHub, connect that repository to Render, and create a Blueprint from the repository. Enter `GROQ_API_KEY` and `SARVAM_API_KEY` in Render when prompted; never commit `backend/.env`.

After deployment, copy the Render HTTPS service URL and build the Android app against it:

```powershell
cd .\android-app
& 'C:\Program Files\Eclipse Adoptium\jdk-17.0.21.10002-hotspot\bin\java.exe' -version
& 'C:\Users\akshat.jain\Tools\gradle\gradle-8.9\bin\gradle.bat' :app:assembleDebug --no-daemon -PJARVIS_API_BASE_URL=https://YOUR-SERVICE.onrender.com
```

Check `https://YOUR-SERVICE.onrender.com/api/v1/health` before installing that APK. Render's free plan may spin down while idle and cause a delay on the first request; choose an always-on paid plan if uninterrupted response is required.

The app uses ONNX Runtime, OkHttp, and Kotlin Coroutines. The wake-word model is `android-app/app/src/main/assets/wakewords/hey_jarvis.onnx`.
