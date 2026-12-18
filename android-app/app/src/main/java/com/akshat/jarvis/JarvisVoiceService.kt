package com.akshat.jarvis

import android.app.*
import android.content.Intent
import android.os.Bundle
import android.os.IBinder
import android.speech.*
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.akshat.jarvis.commands.SafeCommandExecutor
import kotlinx.coroutines.*
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.util.Locale
import java.util.concurrent.TimeUnit

class JarvisVoiceService : Service(), TextToSpeech.OnInitListener {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private val http = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(70, TimeUnit.SECONDS)
        .callTimeout(80, TimeUnit.SECONDS)
        .build()
    private val executor by lazy { SafeCommandExecutor(this) }
    private var mode = Mode.WAKE
    private var recognitionBusy = false
    private val channel = "jarvis_listening"

    private enum class Mode { WAKE, COMMAND, PAUSED, SHUTDOWN }

    private data class CommandPayload(
        val success: Boolean,
        val intent: String,
        val appName: String?,
        val target: String?,
        val query: String?,
        val responseText: String,
    )

    private data class CommandCall(
        val payload: CommandPayload? = null,
        val error: String? = null,
    )

    override fun onCreate() {
        super.onCreate()
        tts = TextToSpeech(this, this)
        createChannel()
        startForeground(
            77,
            notification("Say Hey JARVIS"),
            android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE,
        )
        listen(Mode.WAKE)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    private fun createChannel() {
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(channel, "JARVIS voice assistant", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun notification(text: String) =
        Notification.Builder(this, channel)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("JARVIS")
            .setContentText(text)
            .setOngoing(true)
            .build()

    private fun listen(next: Mode) {
        if (!scope.isActive || recognitionBusy) return
        mode = next
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                update(
                    when (mode) {
                        Mode.WAKE -> "Listening for Hey JARVIS"
                        Mode.COMMAND -> "Listening for your command"
                        else -> "JARVIS paused"
                    },
                )
            }

            override fun onResults(bundle: Bundle?) {
                recognitionBusy = false
                val heard = bundle
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty().trim()
                android.util.Log.i("JARVIS_VOICE", "Recognized speech received")
                recognizer?.destroy()
                recognizer = null
                handle(heard)
            }

            override fun onError(error: Int) {
                recognitionBusy = false
                recognizer?.destroy()
                recognizer = null
                android.util.Log.w("JARVIS_VOICE", "Recognizer error code: $error")
                scope.launch {
                    delay(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1000 else 500)
                    if (mode == Mode.WAKE || mode == Mode.COMMAND || mode == Mode.PAUSED) listen(mode)
                }
            }

            override fun onBeginningOfSpeech() { recognitionBusy = true }
            override fun onRmsChanged(value: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() { recognitionBusy = false }
            override fun onPartialResults(bundle: Bundle?) = Unit
            override fun onEvent(eventType: Int, bundle: Bundle?) = Unit
        })
        recognitionBusy = true
        recognizer?.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
            },
        )
    }

    private fun handle(raw: String) {
        val text = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), " ").trim()
        if (text.isBlank()) {
            listen(mode)
            return
        }
        if (text.contains("shut down") || text.contains("shutdown")) {
            speakThen("Bye, A K. Say Hey JARVIS when you need me.") {
                mode = Mode.WAKE
                listen(Mode.WAKE)
            }
            return
        }
        if (mode == Mode.SHUTDOWN) {
            if (text.contains("hey jarvis") || text == "jarvis") {
                speakThen("Hey A K, what can I do for you?") { listen(Mode.COMMAND) }
            } else {
                listen(Mode.SHUTDOWN)
            }
            return
        }
        if (text.contains("hey jarvis") || text == "jarvis" || text.contains("hey javis")) {
            speakThen("Hey A K, what can I do for you?") { listen(Mode.COMMAND) }
            return
        }
        if (text.contains("jarvis stop") || text == "stop") {
            mode = Mode.PAUSED
            speakThen("Okay, I am paused. Say Jarvis continue when you need me.") {
                listen(Mode.PAUSED)
            }
            return
        }
        if (mode == Mode.PAUSED) {
            if (text.contains("continue") || text.contains("perform the task") || text.contains("resume")) {
                speakThen("I am listening again.") { listen(Mode.COMMAND) }
            } else {
                listen(Mode.PAUSED)
            }
            return
        }
        if (text.contains("jarvis continue") || text.contains("jarvis perform the task")) {
            speakThen("I am listening again.") { listen(Mode.COMMAND) }
            return
        }
        if (mode == Mode.COMMAND) scope.launch { process(raw) } else listen(Mode.WAKE)
    }

    private fun speakThen(text: String, after: () -> Unit) {
        val id = "jarvis_" + System.nanoTime()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == id) scope.launch(Dispatchers.Main) {
                    delay(250)
                    after()
                }
            }
            @Deprecated("Deprecated")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id) scope.launch(Dispatchers.Main) { after() }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == id) scope.launch(Dispatchers.Main) { after() }
            }
        })
        update(text)
        val speechResult = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (speechResult != TextToSpeech.SUCCESS) after()
    }

    private suspend fun process(text: String) {
        update("Processing your command")
        val local = LocalCommandRouter.route(text)
        if (local != null) {
            val answer = executor.execute(
                local.intent,
                local.appName,
                local.target,
                local.query,
            ).fold(
                onSuccess = { it },
                onFailure = { it.message ?: "I couldn't complete that action." },
            )
            speakThen(answer) { listen(if (mode == Mode.COMMAND) Mode.COMMAND else mode) }
            return
        }
        val call = withContext(Dispatchers.IO) {
            try {
                val body = JSONObject().put("text", text)
                    .toString().toRequestBody("application/json".toMediaType())
                http.newCall(
                    Request.Builder()
                        .url("${BuildConfig.JARVIS_API_BASE_URL.trimEnd('/')}/api/v1/assistant/command")
                        .post(body)
                        .build(),
                ).execute().use { response ->
                    if (!response.isSuccessful) {
                        android.util.Log.w("JARVIS_NETWORK", "Backend returned HTTP ${response.code}")
                        val detail = runCatching {
                            JSONObject(response.body?.string() ?: "{}").optString("detail")
                        }.getOrNull()?.takeIf { it.isNotBlank() }?.take(180)
                        CommandCall(error = detail ?: "Backend error HTTP ${response.code}. Please try again.")
                    } else {
                        val json = JSONObject(response.body?.string() ?: "{}")
                        val parameters = json.optJSONObject("parameters")
                        CommandCall(
                            payload = CommandPayload(
                                success = json.optBoolean("success"),
                                intent = json.optString("intent"),
                                appName = parameters?.optString("app_name")?.takeIf { it.isNotBlank() && it != "null" },
                                target = parameters?.optString("target")?.takeIf { it.isNotBlank() && it != "null" },
                                query = parameters?.optString("query")?.takeIf { it.isNotBlank() && it != "null" },
                                responseText = json.optString("response_text", "I couldn't safely understand that."),
                            ),
                        )
                    }
                }
            } catch (error: Exception) {
                android.util.Log.e("JARVIS_NETWORK", "Assistant command request failed", error)
                val message = when (error) {
                    is UnknownHostException -> "JARVIS cannot reach the backend. Check your phone's internet connection and try again."
                    is SocketTimeoutException -> "The backend took too long to respond. Please try again."
                    else -> "Backend connection failed (${error.javaClass.simpleName}). Check your internet connection and try again."
                }
                CommandCall(error = message)
            }
        }

        val answer = call.error ?: call.payload?.let { payload ->
            if (!payload.success || payload.intent == "CHAT") {
                payload.responseText
            } else {
                withContext(Dispatchers.Main.immediate) {
                    executor.execute(
                        payload.intent,
                        payload.appName,
                        payload.target,
                        payload.query,
                    ).fold(
                        onSuccess = { it },
                        onFailure = { it.message ?: "I couldn't complete that action." },
                    )
                }
            }
        } ?: "I couldn't understand the backend response."

        speakThen(answer) { listen(if (mode == Mode.COMMAND) Mode.COMMAND else mode) }
    }

    private fun update(text: String) {
        getSystemService(NotificationManager::class.java).notify(77, notification(text))
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) tts?.language = Locale.US
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.stop()
        tts?.shutdown()
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
