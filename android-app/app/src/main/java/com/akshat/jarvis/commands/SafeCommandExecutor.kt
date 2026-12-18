package com.akshat.jarvis.commands

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import com.akshat.jarvis.JarvisAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

class SafeCommandExecutor(private val context: Context) {
    suspend fun execute(
        intentName: String,
        appName: String? = null,
        target: String? = null,
        query: String? = null,
    ): Result<String> = withContext(Dispatchers.Main.immediate) {
        try {
            val response = when (intentName) {
                "OPEN_APP" -> openInstalledApp(appName)
                "UI_BACK" -> accessibility().goBack().result("Went back.")
                "UI_SCROLL_DOWN" -> accessibility().scroll(true).result("Scrolled down.")
                "UI_SCROLL_UP" -> accessibility().scroll(false).result("Scrolled up.")
                "UI_ACTIVATE" -> accessibility()
                    .activateVisibleLabel(target ?: error("Name the visible control."))
                    .result("Activated ${target}.")
                "UI_SEARCH" -> accessibility()
                    .searchInCurrentApp(query ?: error("Say what you want to search for."))
                "UI_OPEN_CHAT" -> accessibility()
                    .openChatOrContact(target ?: error("Say the chat or contact name."))
                "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK" -> sendMediaKey(intentName)
                else -> error("Unsupported action.")
            }
            Result.success(response)
        } catch (error: Exception) {
            Log.e(TAG, "Action $intentName failed: ${error.javaClass.simpleName}")
            Result.failure(error)
        }
    }

    private suspend fun openInstalledApp(requested: String?): String {
        val name = requested?.trim()?.takeIf(String::isNotEmpty)
            ?: error("Say which app to open.")
        val normalizedRequest = normalizeAppName(name)
        require(normalizedRequest.isNotBlank()) { "Say which app to open." }

        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val activities = context.packageManager.queryIntentActivities(launcher, 0)
        val exact = activities.filter {
            normalizeAppName(it.loadLabel(context.packageManager).toString()) == normalizedRequest
        }
        val candidates = if (exact.isNotEmpty()) exact else activities.filter {
            val label = normalizeAppName(it.loadLabel(context.packageManager).toString())
            label.length >= 3 && (label.startsWith(normalizedRequest) || normalizedRequest.startsWith(label))
        }
        val packages = candidates.distinctBy { it.activityInfo.packageName }
        val match = when (packages.size) {
            0 -> error("I couldn't find an installed app named $name.")
            1 -> packages.first()
            else -> error("I found more than one app matching $name. Say its full app name.")
        }

        val intent = context.packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: error("$name has no launcher activity.")
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        val launchOptions = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            launchOptions.setPendingIntentCreatorBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
        }
        val launch = PendingIntent.getActivity(
            context,
            match.activityInfo.packageName.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            launchOptions.toBundle(),
        )
        val senderOptions = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 35) {
            senderOptions.setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
        }
        Log.i(TAG, "Requesting launch for ${match.activityInfo.packageName}")
        launch.send(context, 0, null, null, null, null, senderOptions.toBundle())
        val opened = accessibility().waitForForegroundPackage(match.activityInfo.packageName)
        if (!opened) error("Android did not open $name. Keep the phone unlocked and try again.")
        return "Opening ${match.loadLabel(context.packageManager)}."
    }

    private fun normalizeAppName(value: String): String {
        val withoutMarks = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        return withoutMarks.lowercase(Locale.ROOT)
            .replace(Regex("\\b(app|application)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
    }

    private fun accessibility() = JarvisAccessibilityService.current()
        ?: error("Enable JARVIS screen navigation in Settings > Accessibility > Downloaded apps.")

    private fun sendMediaKey(intentName: String): String {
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
        return "Media action sent."
    }

    private fun Boolean.result(success: String): String =
        if (this) success else "I couldn't find an available screen control for that."

    private companion object {
        const val TAG = "JARVIS_ACTION"
    }
}
