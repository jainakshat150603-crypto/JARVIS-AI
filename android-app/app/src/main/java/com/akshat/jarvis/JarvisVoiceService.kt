package com.akshat.jarvis

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.os.SystemClock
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
import java.util.concurrent.atomic.AtomicBoolean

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
    private val calls by lazy { ContactCallManager(this) }
    private var callChoices: List<ContactMatch> = emptyList()
    private var chosenCall: ContactMatch? = null
    private var callDeadline = 0L
    private var mode = Mode.WAKE
    private var recognitionBusy = false
    private var listenStartedAt = 0L
    private var onDeviceSpeechUnavailable = false
    private var pendingSendUntil = 0L
    private var lastSpokenResponse: String? = null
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
        val useOnDevice = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
            !onDeviceSpeechUnavailable && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)
        val activeRecognizer = if (useOnDevice) {
            runCatching { SpeechRecognizer.createOnDeviceSpeechRecognizer(this) }.getOrElse {
                onDeviceSpeechUnavailable = true
                SpeechRecognizer.createSpeechRecognizer(this)
            }
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        recognizer = activeRecognizer
        activeRecognizer.setRecognitionListener(object : RecognitionListener {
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
                if (recognizer !== activeRecognizer) return
                recognitionBusy = false
                val alternatives = bundle
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    .orEmpty()
                val heard = selectRecognition(alternatives)
                android.util.Log.i("JARVIS_LATENCY", "recognition_ms=${SystemClock.elapsedRealtime() - listenStartedAt}")
                recognizer = null
                activeRecognizer.destroy()
                handle(heard)
            }

            override fun onError(error: Int) {
                if (recognizer !== activeRecognizer) return
                recognitionBusy = false
                recognizer = null
                activeRecognizer.destroy()
                if (useOnDevice && error in setOf(
                        SpeechRecognizer.ERROR_SERVER_DISCONNECTED,
                        SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE,
                    )
                ) onDeviceSpeechUnavailable = true
                android.util.Log.w("JARVIS_VOICE", "Recognizer error code: $error after ${SystemClock.elapsedRealtime() - listenStartedAt} ms")
                scope.launch {
                    delay(if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) 1000 else 500)
                    if (mode == Mode.WAKE || mode == Mode.COMMAND || mode == Mode.PAUSED) listen(mode)
                }
            }

            override fun onBeginningOfSpeech() { recognitionBusy = true }
            override fun onRmsChanged(value: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(bundle: Bundle?) = Unit
            override fun onEvent(eventType: Int, bundle: Bundle?) = Unit
        })
        recognitionBusy = true
        listenStartedAt = SystemClock.elapsedRealtime()
        activeRecognizer.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.forLanguageTag("en-IN"))
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, false)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (next == Mode.WAKE) 1000L else 1700L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS,
                    if (next == Mode.WAKE) 550L else 1000L)
            },
        )
    }

    private fun selectRecognition(alternatives: List<String>): String {
        val first = alternatives.firstOrNull()?.trim().orEmpty()
        if (mode == Mode.WAKE || mode == Mode.SHUTDOWN) {
            return alternatives.firstOrNull {
                val heard = it.lowercase(Locale.ROOT)
                heard.contains("hey jarvis") || heard.contains("hey javis") || heard.trim() == "jarvis"
            }?.trim() ?: first
        }
        val firstAction = LocalCommandRouter.route(first)
        if (firstAction?.intent != "OPEN_APP" ||
            executor.canResolveInstalledApp(firstAction.appName.orEmpty())
        ) return first
        return alternatives.drop(1).firstOrNull { candidate ->
            val action = LocalCommandRouter.route(candidate)
            action?.intent == "OPEN_APP" && executor.canResolveInstalledApp(action.appName.orEmpty())
        }?.trim() ?: first
    }

    private fun handle(raw: String) {
        val text = raw.lowercase(Locale.US).replace(Regex("[^a-z0-9 ]"), " ").trim()
        if (text.isBlank()) {
            listen(mode)
            return
        }
        if (text in setOf("shut down", "shutdown", "jarvis shut down", "jarvis shutdown")) {
            clearCallFlow()
            pendingSendUntil = 0L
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
        val wakeOnly = text in setOf("hey jarvis", "hey javis", "jarvis")
        if (mode == Mode.WAKE || wakeOnly) {
            if (text.contains("hey jarvis") || text.contains("hey javis") || text == "jarvis") {
                clearCallFlow()
                pendingSendUntil = 0L
                val followUp = raw.replace(
                    Regex("^(?:hey\\s+)?(?:jarvis|javis)[\\s,:-]*", RegexOption.IGNORE_CASE),
                    "",
                ).trim()
                speakThen(if (followUp.isBlank()) "Hey A K, what can I do for you?" else "Yes, A K.") {
                    mode = Mode.COMMAND
                    if (followUp.isNotBlank()) scope.launch { process(followUp) }
                    else listen(Mode.COMMAND)
                }
            } else {
                listen(Mode.WAKE)
            }
            return
        }
        if (text.contains("jarvis stop") || text == "stop") {
            clearCallFlow()
            pendingSendUntil = 0L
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
        val command = raw.replace(
            Regex("^(?:(?:hey\\s+)?jarvis|hey\\s+javis)[\\s,:-]*", RegexOption.IGNORE_CASE),
            "",
        ).trim()
        if (mode == Mode.COMMAND) scope.launch { process(command) } else listen(Mode.WAKE)
    }

    private fun speakThen(text: String, after: () -> Unit) {
        lastSpokenResponse = text
        val id = "jarvis_" + System.nanoTime()
        val completed = AtomicBoolean(false)
        val speechStartedAt = SystemClock.elapsedRealtime()
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) = Unit
            override fun onDone(utteranceId: String?) {
                if (utteranceId == id && completed.compareAndSet(false, true)) scope.launch(Dispatchers.Main) {
                    android.util.Log.i("JARVIS_LATENCY", "tts_ms=${SystemClock.elapsedRealtime() - speechStartedAt}")
                    delay(700)
                    after()
                }
            }
            @Deprecated("Deprecated")
            override fun onError(utteranceId: String?) {
                if (utteranceId == id && completed.compareAndSet(false, true)) scope.launch(Dispatchers.Main) { after() }
            }
            override fun onError(utteranceId: String?, errorCode: Int) {
                if (utteranceId == id && completed.compareAndSet(false, true)) scope.launch(Dispatchers.Main) { after() }
            }
        })
        update(text)
        val speechResult = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
        if (speechResult != TextToSpeech.SUCCESS && completed.compareAndSet(false, true)) after()
    }

    private fun clearCallFlow() {
        callChoices = emptyList()
        chosenCall = null
        callDeadline = 0L
    }

    private fun choiceIndex(heard: String, options: List<ContactMatch>): Int? {
        val names = listOf(
            listOf("1", "one", "first"),
            listOf("2", "two", "second"),
            listOf("3", "three", "third"),
            listOf("4", "four", "fourth"),
            listOf("5", "five", "fifth"),
        )
        return options.indices.firstOrNull { index ->
            val words = names.getOrNull(index).orEmpty()
            words.any {
                heard in setOf(it, "option $it", "number $it", "choose $it", "the $it",
                    "the $it one", "choose option $it", "select option $it")
            }
        } ?: options.indices.firstOrNull { index ->
            val suffix = options[index].lastFour
            suffix.length == 4 && heard.endsWith(suffix) && options.count { it.lastFour == suffix } == 1
        }
    }

    private suspend fun handlePendingCall(utterance: String): Boolean {
        if (callDeadline == 0L) return false
        val response = utterance.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        val expired = SystemClock.elapsedRealtime() > callDeadline
        if (response in setOf("cancel", "no", "do not call", "dont call", "cancel call")) {
            clearCallFlow()
            speakThen("Okay, I will not call.") { listen(Mode.COMMAND) }
            return true
        }
        val selected = chosenCall
        if (selected != null && response in setOf("yes", "confirm", "confirm call", "yes call", "yes call now")) {
            clearCallFlow()
            val answer = if (expired) {
                "Call confirmation expired. Say the contact name again."
            } else {
                runCatching { calls.placeConfirmedCall(selected) }.getOrElse {
                    it.message ?: "I couldn't place that call."
                }
            }
            speakThen(answer) { listen(Mode.COMMAND) }
            return true
        }
        if (callChoices.isNotEmpty()) {
            val index = choiceIndex(response, callChoices)
            if (index != null) {
                val contact = callChoices[index]
                clearCallFlow()
                if (expired) {
                    speakThen("Contact selection expired. Say the name again.") { listen(Mode.COMMAND) }
                } else {
                    chosenCall = contact
                    callDeadline = SystemClock.elapsedRealtime() + 30_000L
                    speakThen("Call ${contact.name}, number ending ${contact.lastFour}? Say confirm call or cancel.") {
                        listen(Mode.COMMAND)
                    }
                }
                return true
            }
        }
        clearCallFlow()
        return false
    }

    private suspend fun startContactCall(name: String) {
        clearCallFlow()
        val lookupStartedAt = SystemClock.elapsedRealtime()
        val result = runCatching { calls.find(name) }
        android.util.Log.i("JARVIS_LATENCY", "contacts_ms=${SystemClock.elapsedRealtime() - lookupStartedAt}")
        val matches = result.getOrElse {
            speakThen(it.message ?: "I couldn't search contacts.") { listen(Mode.COMMAND) }
            return
        }
        when {
            matches.isEmpty() -> speakThen("I couldn't find that contact.") { listen(Mode.COMMAND) }
            matches.size > 5 -> speakThen("I found too many matches. Say a more specific contact name.") {
                listen(Mode.COMMAND)
            }
            matches.size == 1 -> {
                val contact = matches.first()
                chosenCall = contact
                callDeadline = SystemClock.elapsedRealtime() + 30_000L
                speakThen("I found ${contact.name}, number ending ${contact.lastFour}. Say confirm call or cancel.") {
                    listen(Mode.COMMAND)
                }
            }
            else -> {
                callChoices = matches
                callDeadline = SystemClock.elapsedRealtime() + 45_000L
                val choices = matches.mapIndexed { index, contact ->
                    "option ${index + 1}, ${contact.name}, ending ${contact.lastFour}"
                }.joinToString("; ")
                speakThen("I found ${matches.size} matches: $choices. Say an option number or cancel.") {
                    listen(Mode.COMMAND)
                }
            }
        }
    }

    private suspend fun process(text: String) {
        update("Processing your command")
        val normalized = text.lowercase(Locale.ROOT).trim()
        val spokenDigits = normalized.split(Regex("\\s+")).all {
            it in setOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
        }
        if (Regex("\\b(pin|password|passcode|unlock code|security code|digit code|code is|my code)\\b").containsMatchIn(normalized) ||
            Regex("\\b[0-9]{4,8}\\b").containsMatchIn(normalized) ||
            Regex("^(?:[0-9][\\s-]*){4,8}$").matches(normalized) ||
            (spokenDigits && normalized.split(Regex("\\s+")).size in 4..8)
        ) {
            speakThen("Do not speak your device PIN. Unlock on the phone with its PIN or biometrics.") {
                listen(Mode.COMMAND)
            }
            return
        }
        if (handlePendingCall(text)) return
        if (pendingSendUntil != 0L) {
            val isValid = SystemClock.elapsedRealtime() <= pendingSendUntil
            pendingSendUntil = 0L
            val response = text.lowercase(Locale.ROOT)
                .replace(Regex("[^a-z0-9 ]"), " ")
                .replace(Regex("\\s+"), " ")
                .trim()
            when {
                response in setOf("cancel", "no", "do not send", "dont send", "cancel send") -> {
                    speakThen("Okay, I will not send it.") { listen(Mode.COMMAND) }
                    return
                }
                response in setOf("yes", "yes please", "confirm", "confirm send", "confirm to send", "yes send", "yes send it", "yes please send", "send it now") -> {
                    android.util.Log.i("JARVIS_SEND", "Voice send confirmation received; valid=$isValid")
                    val answer = if (isValid) {
                        executor.sendConfirmedDraft().fold(
                            onSuccess = { it },
                            onFailure = { it.message ?: "I couldn't send the draft." },
                        )
                    } else {
                        "Confirmation expired. Say send the message again."
                    }
                    speakThen(answer) { listen(Mode.COMMAND) }
                    return
                }
            }
        }
        val sequence = LocalCommandRouter.routeSequence(text)
        if (sequence != null) {
            var answer = "I couldn't complete those steps."
            for ((index, action) in sequence.withIndex()) {
                if (index > 0) delay(400)
                val result = executor.execute(action.intent, action.appName, action.target, action.query)
                answer = result.fold(
                    onSuccess = { it },
                    onFailure = { it.message ?: "I couldn't complete step ${index + 1}." },
                )
                if (result.isFailure) break
            }
            speakThen(answer) { listen(Mode.COMMAND) }
            return
        }
        val local = LocalCommandRouter.route(text)
        if (local?.intent == "VOICE_REPEAT") {
            val answer = lastSpokenResponse ?: "I haven't said anything yet."
            speakThen(answer) { listen(Mode.COMMAND) }
            return
        }
        if (local?.intent == "VOICE_HELP") {
            speakThen("You can open apps, search and navigate on screen, control music and video, dictate text, and call a contact after confirmation. Say Jarvis stop to pause.") {
                listen(Mode.COMMAND)
            }
            return
        }
        if (local?.intent == "CALL_CONTACT") {
            startContactCall(local.target.orEmpty())
            return
        }
        if (local != null) {
            val actionStartedAt = SystemClock.elapsedRealtime()
            val result = executor.execute(
                local.intent,
                local.appName,
                local.target,
                local.query,
            )
            android.util.Log.i("JARVIS_LATENCY", "local_action=${local.intent} ms=${SystemClock.elapsedRealtime() - actionStartedAt}")
            if (local.intent == "UI_REQUEST_SEND" && result.isSuccess) {
                pendingSendUntil = SystemClock.elapsedRealtime() + 30_000L
                android.util.Log.i("JARVIS_SEND", "Voice send confirmation armed")
            }
            val answer = result.fold(
                onSuccess = { it },
                onFailure = { it.message ?: "I couldn't complete that action." },
            )
            speakThen(answer) { listen(if (mode == Mode.COMMAND) Mode.COMMAND else mode) }
            return
        }
        val backendStartedAt = SystemClock.elapsedRealtime()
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

        android.util.Log.i("JARVIS_LATENCY", "backend_ms=${SystemClock.elapsedRealtime() - backendStartedAt}")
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
        if (status != TextToSpeech.SUCCESS) return
        val indianEnglish = Locale.forLanguageTag("en-IN")
        tts?.language = if ((tts?.isLanguageAvailable(indianEnglish) ?: -1) >= TextToSpeech.LANG_AVAILABLE) {
            indianEnglish
        } else {
            Locale.US
        }
        tts?.setSpeechRate(0.95f)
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
