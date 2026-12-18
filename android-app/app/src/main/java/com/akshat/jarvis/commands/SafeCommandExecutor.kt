package com.akshat.jarvis.commands

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import com.akshat.jarvis.JarvisAccessibilityService

class SafeCommandExecutor(private val context: Context) {
    fun execute(intentName: String, appName: String? = null, target: String? = null): Result<String> = runCatching {
        when (intentName) {
            "OPEN_APP" -> openInstalledApp(appName)
            "UI_BACK" -> accessibility().goBack().result("Went back.")
            "UI_SCROLL_DOWN" -> accessibility().scroll(true).result("Scrolled down.")
            "UI_SCROLL_UP" -> accessibility().scroll(false).result("Scrolled up.")
            "UI_ACTIVATE" -> accessibility().activateVisibleLabel(target ?: error("Name the visible control." )).result("Activated $target.")
            "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK" -> sendMediaKey(intentName)
            else -> error("Unsupported action.")
        }
    }.onFailure { Log.e(TAG, "Action $intentName failed: ${it.javaClass.simpleName}") }

    private fun openInstalledApp(requested: String?): String {
        val name = requested?.trim()?.takeIf(String::isNotEmpty) ?: error("Say which app to open.")
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val matches = context.packageManager.queryIntentActivities(launcher, 0)
        val target = matches.firstOrNull { it.loadLabel(context.packageManager).toString().equals(name, true) }
            ?: matches.firstOrNull { it.loadLabel(context.packageManager).toString().equals(name, true) }
            ?: error("I couldn't find an installed app named $name.")
        val intent = context.packageManager.getLaunchIntentForPackage(target.activityInfo.packageName)
            ?: error("$name has no launcher activity.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val options = ActivityOptions.makeBasic().apply {
                pendingIntentCreatorBackgroundActivityStartMode = ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED
            }
            PendingIntent.getActivity(context, target.activityInfo.packageName.hashCode(), intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE, options.toBundle()).send()
        } else context.startActivity(intent)
        return "Opening $name."
    }

    private fun accessibility() = JarvisAccessibilityService.current()
        ?: error("Enable JARVIS screen navigation in Settings > Accessibility > Installed apps.")

    private fun sendMediaKey(intentName: String): String {
        val key = when(intentName) {
            "PLAY_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "PAUSE_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "NEXT_TRACK" -> KeyEvent.KEYCODE_MEDIA_NEXT
            else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            context.sendOrderedBroadcast(Intent(Intent.ACTION_MEDIA_BUTTON)
                .putExtra(Intent.EXTRA_KEY_EVENT, KeyEvent(key, action)), null)
        }
        return "Media action sent."
    }

    private fun Boolean.result(success: String): String = if (this) success else "I couldn't find an available screen control for that."
    private companion object { const val TAG = "JARVIS_ACTION" }
}
