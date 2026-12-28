package com.akshat.jarvis

import android.Manifest
import android.app.KeyguardManager
import android.content.ComponentName
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_REQUEST_UNLOCK = "com.akshat.jarvis.REQUEST_UNLOCK"
    }

    private var screenNavigationEnabled by mutableStateOf(false)
    private var callingAccessGranted by mutableStateOf(false)
    private var cameraAccessGranted by mutableStateOf(false)
    private var notificationAccessEnabled by mutableStateOf(false)
    private var speechLanguage by mutableStateOf("en")
    private val callingPermissions = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
    private val cameraPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { cameraAccessGranted = it }
    private val callingPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        callingAccessGranted = hasCallingAccess()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        speechLanguage = getSharedPreferences(JarvisVoiceService.VOICE_PREFS, MODE_PRIVATE)
            .getString(JarvisVoiceService.LANGUAGE_KEY, "en") ?: "en"
        setContent {
            var showSetup by rememberSaveable { mutableStateOf(false) }
            var typedCommand by rememberSaveable { mutableStateOf("") }
            val voiceStatus by JarvisVoiceService.status.collectAsState()
            val active = voiceStatus.lowercase().let {
                !it.contains("paused") && !it.contains("stopped") && it != "idle" && !it.startsWith("error")
            }
            MaterialTheme(colorScheme = darkColorScheme(
                primary = Color(0xFF43E8FF),
                background = Color(0xFF03121C),
                surface = Color(0xFF0A2532),
            )) {
                Surface(color = Color(0xFF03121C), modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            "HEY JARVIS",
                            color = Color(0xFFB8F8FF),
                            fontSize = 29.sp,
                            fontWeight = FontWeight.Light,
                            letterSpacing = 6.sp,
                        )
                        JarvisPortal(
                            active = active,
                            modifier = Modifier.padding(top = 36.dp)
                                .semantics {
                                    contentDescription = "JARVIS portal. Tap to talk. Hold for setup."
                                }
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onTap = { voiceAction(JarvisVoiceService.ACTION_PUSH_TO_TALK) },
                                        onLongPress = { showSetup = true },
                                    )
                                },
                        )
                        Text(
                            voiceStatus.take(110),
                            color = Color(0xFF8DD9E6),
                            textAlign = TextAlign.Center,
                            fontSize = 15.sp,
                            modifier = Modifier.padding(top = 28.dp),
                        )
                        Text(
                            "TAP TO SPEAK  ·  HOLD FOR SETUP",
                            color = Color(0xFF5E9DAC),
                            fontSize = 11.sp,
                            letterSpacing = 1.4.sp,
                            modifier = Modifier.padding(top = 18.dp),
                        )
                    }
                }
                if (showSetup) {
                    AlertDialog(
                        onDismissRequest = { showSetup = false },
                        title = { Text("JARVIS setup") },
                        text = {
                            Column(Modifier.verticalScroll(rememberScrollState())) {
                                Text("The microphone is active while the JARVIS notification is shown. You can stop it at any time. Camera access is used only for the flashlight; turn it off later in Android app settings.")
                                SetupLink("Language: ${speechLanguage.uppercase()} · change") {
                                    speechLanguage = when (speechLanguage) {
                                        "en" -> "hi"
                                        "hi" -> "hinglish"
                                        else -> "en"
                                    }
                                    getSharedPreferences(JarvisVoiceService.VOICE_PREFS, MODE_PRIVATE)
                                        .edit().putString(JarvisVoiceService.LANGUAGE_KEY, speechLanguage).apply()
                                    voiceAction(JarvisVoiceService.ACTION_APPLY_LANGUAGE)
                                }
                                SetupLink(if (screenNavigationEnabled) "Screen navigation: enabled"
                                    else "Enable screen navigation") {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                }
                                SetupLink(if (notificationAccessEnabled) "Notification access: enabled"
                                    else "Enable notification access") {
                                    startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                                }
                                SetupLink(if (callingAccessGranted) "Calling access: granted"
                                    else "Grant Contacts and Phone access for voice calls") {
                                    requestCallingAccess()
                                }
                                if (!cameraAccessGranted) SetupLink("Grant Camera access for voice flashlight control") {
                                    cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                                OutlinedTextField(
                                    value = typedCommand,
                                    onValueChange = { typedCommand = it.take(500) },
                                    label = { Text("Type a command if speech fails") },
                                    modifier = Modifier.padding(top = 8.dp),
                                )
                                if (typedCommand.isNotBlank()) SetupLink("Run typed command") {
                                    voiceAction(JarvisVoiceService.ACTION_TEXT_COMMAND, typedCommand)
                                    typedCommand = ""
                                    showSetup = false
                                }
                                SetupLink("Pause listening") { voiceAction(JarvisVoiceService.ACTION_PAUSE) }
                                SetupLink("Stop speaking") { voiceAction(JarvisVoiceService.ACTION_STOP_SPEAKING) }
                                SetupLink("Stop JARVIS completely") {
                                    voiceAction(JarvisVoiceService.ACTION_STOP_ASSISTANT)
                                    showSetup = false
                                }
                            }
                        },
                        confirmButton = {
                            Text(
                                "DONE",
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.clickable { showSetup = false }.padding(12.dp),
                            )
                        },
                    )
                }
            }
        }
        requestSetup()
        handleUnlockRequest(intent)
    }

    @Composable
    private fun SetupLink(label: String, action: () -> Unit) {
        Text(
            label,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.clickable(onClick = action).padding(vertical = 11.dp),
        )
    }

    @Composable
    private fun JarvisPortal(active: Boolean, modifier: Modifier = Modifier) {
        val animation = rememberInfiniteTransition(label = "JARVIS portal")
        val rotation by animation.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
            label = "orbit",
        )
        val pulse by animation.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.08f,
            animationSpec = infiniteRepeatable(tween(1900), RepeatMode.Reverse),
            label = "pulse",
        )
        val cyan = if (active) Color(0xFF43E8FF) else Color(0xFF527D86)
        val visibleRotation = if (active) rotation else 0f
        val visiblePulse = if (active) pulse else 1f
        Box(modifier.sizeIn(maxWidth = 310.dp).fillMaxWidth().aspectRatio(1f),
            contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val centerPoint = center
                val outer = size.minDimension * 0.46f
                drawCircle(
                    brush = Brush.radialGradient(
                        listOf(cyan.copy(alpha = 0.18f), cyan.copy(alpha = 0.05f), Color.Transparent),
                        center = centerPoint,
                        radius = outer,
                    ),
                    radius = outer,
                )
                drawCircle(cyan.copy(alpha = 0.25f), radius = outer * 0.98f,
                    style = Stroke(width = 2.dp.toPx()))
                drawCircle(cyan.copy(alpha = 0.55f), radius = outer * 0.79f,
                    style = Stroke(width = 3.dp.toPx()))
                drawCircle(cyan.copy(alpha = 0.9f), radius = outer * 0.57f * visiblePulse,
                    style = Stroke(width = 4.dp.toPx()))
                drawCircle(cyan.copy(alpha = 0.15f), radius = outer * 0.46f * visiblePulse)
                for (index in 0 until 48) {
                    val angle = (index * 7.5 + visibleRotation * 0.55) * PI / 180.0
                    val innerRadius = outer * if (index % 4 == 0) 0.83f else 0.89f
                    val endRadius = outer * 0.95f
                    val start = Offset(
                        centerPoint.x + cos(angle).toFloat() * innerRadius,
                        centerPoint.y + sin(angle).toFloat() * innerRadius,
                    )
                    val end = Offset(
                        centerPoint.x + cos(angle).toFloat() * endRadius,
                        centerPoint.y + sin(angle).toFloat() * endRadius,
                    )
                    drawLine(cyan.copy(alpha = if (index % 4 == 0) 0.9f else 0.4f),
                        start, end, strokeWidth = if (index % 4 == 0) 2.dp.toPx() else 1.dp.toPx(),
                        cap = StrokeCap.Round)
                }
                drawArc(cyan, visibleRotation, 66f, false,
                    topLeft = Offset(centerPoint.x - outer, centerPoint.y - outer),
                    size = androidx.compose.ui.geometry.Size(outer * 2, outer * 2),
                    style = Stroke(width = 7.dp.toPx(), cap = StrokeCap.Round))
                drawArc(cyan.copy(alpha = 0.75f), -visibleRotation * 0.75f, 95f, false,
                    topLeft = Offset(centerPoint.x - outer * 0.68f, centerPoint.y - outer * 0.68f),
                    size = androidx.compose.ui.geometry.Size(outer * 1.36f, outer * 1.36f),
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round))
            }
            Text(
                "J.A.R.V.I.S.",
                color = Color(0xFFD2FCFF),
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 3.sp,
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleUnlockRequest(intent)
    }

    private fun handleUnlockRequest(request: Intent?) {
        if (request?.action != ACTION_REQUEST_UNLOCK) return
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(true)
            setTurnScreenOn(true)
        }
        window.decorView.post {
            val keyguard = getSystemService(KeyguardManager::class.java)
            keyguard.requestDismissKeyguard(this, object : KeyguardManager.KeyguardDismissCallback() {
                override fun onDismissSucceeded() = clearUnlockFlags()
                override fun onDismissError() = clearUnlockFlags()
                override fun onDismissCancelled() = clearUnlockFlags()
            })
        }
    }

    private fun clearUnlockFlags() {
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(false)
            setTurnScreenOn(false)
        }
    }

    override fun onResume() {
        super.onResume()
        screenNavigationEnabled = isScreenNavigationEnabled()
        callingAccessGranted = hasCallingAccess()
        cameraAccessGranted = checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        notificationAccessEnabled = JarvisNotificationService.current() != null
    }

    private fun isScreenNavigationEnabled(): Boolean {
        val component = ComponentName(this, JarvisAccessibilityService::class.java)
        return Settings.Secure.getString(contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES)
            ?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
    }

    private fun hasCallingAccess(): Boolean = callingPermissions.all {
        checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED
    }

    private fun requestCallingAccess() {
        val missing = callingPermissions.filter {
            checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing.isEmpty()) return
        val preferences = getSharedPreferences("jarvis_permissions", MODE_PRIVATE)
        val attempted = preferences.getBoolean("calling_requested", false)
        if (attempted && missing.any { !shouldShowRequestPermissionRationale(it) }) {
            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", packageName, null)
            })
        } else {
            preferences.edit().putBoolean("calling_requested", true).apply()
            callingPermissionLauncher.launch(missing.toTypedArray())
        }
    }

    private fun requestSetup() {
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), 100)
            return
        }
        startAssistant()
    }

    private fun voiceAction(action: String, commandText: String? = null) {
        if (action != JarvisVoiceService.ACTION_STOP_ASSISTANT &&
            checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED
        ) {
            requestSetup()
            return
        }
        val command = Intent(this, JarvisVoiceService::class.java).setAction(action)
        if (commandText != null) command.putExtra(JarvisVoiceService.EXTRA_TEXT_COMMAND, commandText)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(command) else startService(command)
    }

    private fun startAssistant() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 101)
        }
        val intent = Intent(this, JarvisVoiceService::class.java)
        if (Build.VERSION.SDK_INT >= 26) startForegroundService(intent) else startService(intent)
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<String>,
        grantResults: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == 100 && grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
            startAssistant()
        }
    }
}
