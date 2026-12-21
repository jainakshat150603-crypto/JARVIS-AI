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
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    companion object {
        const val ACTION_REQUEST_UNLOCK = "com.akshat.jarvis.REQUEST_UNLOCK"
    }

    private var screenNavigationEnabled by mutableStateOf(false)
    private var callingAccessGranted by mutableStateOf(false)
    private val callingPermissions = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.CALL_PHONE)
    private val callingPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        callingAccessGranted = hasCallingAccess()
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        setContent {
            MaterialTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier.fillMaxSize().padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Text("Hey Jarvis", style = MaterialTheme.typography.headlineLarge)
                        if (!callingAccessGranted) {
                            Text(
                                "Grant Contacts and Phone access to call people by voice.",
                                modifier = Modifier.padding(top = 20.dp),
                            )
                            Button(
                                onClick = ::requestCallingAccess,
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Text("Grant calling access")
                            }
                        }
                        if (!screenNavigationEnabled) {
                            Text(
                                "Screen navigation is off. Enable it to control other apps.",
                                modifier = Modifier.padding(top = 20.dp),
                            )
                            Button(
                                onClick = {
                                    startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                                },
                                modifier = Modifier.padding(top = 12.dp),
                            ) {
                                Text("Enable screen navigation")
                            }
                        }
                    }
                }
            }
        }
        requestSetup()
        handleUnlockRequest(intent)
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
                override fun onDismissSucceeded() {
                    if (Build.VERSION.SDK_INT >= 27) {
                        setShowWhenLocked(false)
                        setTurnScreenOn(false)
                    }
                }

                override fun onDismissError() {
                    if (Build.VERSION.SDK_INT >= 27) {
                        setShowWhenLocked(false)
                        setTurnScreenOn(false)
                    }
                }

                override fun onDismissCancelled() {
                    if (Build.VERSION.SDK_INT >= 27) {
                        setShowWhenLocked(false)
                        setTurnScreenOn(false)
                    }
                }
            })
        }
    }

    override fun onResume() {
        super.onResume()
        screenNavigationEnabled = isScreenNavigationEnabled()
        callingAccessGranted = hasCallingAccess()
    }

    private fun isScreenNavigationEnabled(): Boolean {
        val component = ComponentName(this, JarvisAccessibilityService::class.java)
        return Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        )?.split(':')?.any { ComponentName.unflattenFromString(it) == component } == true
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
