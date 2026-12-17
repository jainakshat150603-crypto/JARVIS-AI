package com.akshat.jarvis.commands

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.KeyEvent

class SafeCommandExecutor(private val context: Context) {
    fun execute(intentName: String, appName: String? = null): Result<String> = runCatching {
        when (intentName) {
            "OPEN_APP" -> openSupportedApp(appName)
            "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK" -> {
                val key = when (intentName) {
                    "PLAY_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PLAY
                    "PAUSE_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PAUSE
                    "NEXT_TRACK" -> KeyEvent.KEYCODE_MEDIA_NEXT
                    else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
                }
                listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
                    context.sendOrderedBroadcast(
                        Intent(Intent.ACTION_MEDIA_BUTTON)
                            .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(key, action)),
                        null,
                    )
                }
                "Media action sent"
            }
            else -> error("Unsupported action")
        }
    }.onFailure { error ->
        Log.e(TAG, "Action $intentName failed: ${error.javaClass.simpleName}", error)
    }

    private fun openSupportedApp(appName: String?): String {
        val app = appName?.lowercase()?.trim()
        val packageName = SUPPORTED_PACKAGES[app] ?: error("Unsupported app")
        val launchIntent = context.packageManager.getLaunchIntentForPackage(packageName)
            ?: error("${app ?: "App"} is not installed")

        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            // The user explicitly asked to open this allowlisted app by voice.
            val options = ActivityOptions.makeBasic().apply {
                pendingIntentCreatorBackgroundActivityStartMode =
                    ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
            val pendingIntent = PendingIntent.getActivity(
                context,
                packageName.hashCode(),
                launchIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                options.toBundle(),
            )
            pendingIntent.send()
        } else {
            context.startActivity(launchIntent)
        }

        Log.i(TAG, "Dispatched allowlisted launch for $packageName")
        return "Launch request sent for ${app ?: "app"}."
    }

    private companion object {
        const val TAG = "JARVIS_ACTION"
        val SUPPORTED_PACKAGES = mapOf(
            "whatsapp" to "com.whatsapp",
            "whats app" to "com.whatsapp",
            "youtube" to "com.google.android.youtube",
            "you tube" to "com.google.android.youtube",
            "chrome" to "com.android.chrome",
            "google chrome" to "com.android.chrome",
            "spotify" to "com.spotify.music",
        )
    }
}
