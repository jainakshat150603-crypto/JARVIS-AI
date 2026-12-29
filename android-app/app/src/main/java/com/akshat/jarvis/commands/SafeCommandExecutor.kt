package com.akshat.jarvis.commands

import android.app.ActivityOptions
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Build
import android.util.Log
import android.view.KeyEvent
import com.akshat.jarvis.JarvisAccessibilityService
import com.akshat.jarvis.MainActivity
import com.akshat.jarvis.tools.ToolRegistry
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.Normalizer
import java.util.Locale

class SafeCommandExecutor(private val context: Context) {
    private val toolRegistry = ToolRegistry(context)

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
                "UI_HOME" -> accessibility().goHome().result("Returned to Home. The app may still be running.")
                "UI_RECENTS" -> accessibility().openRecentApps().result("Opened recent apps.")
                "UI_NOTIFICATIONS" -> accessibility().openNotifications().result("Opened notifications.")
                "UI_QUICK_SETTINGS" -> accessibility().openQuickSettings().result("Opened Quick Settings.")
                "UI_LOCK_SCREEN" -> accessibility().lockScreen().result("Phone locked. Unlock with the device's PIN or biometrics.")
                "UI_UNLOCK_HELP" -> requestSystemUnlock()
                "UI_OPEN_LAST_CHAT" -> accessibility().openLastSearchResult()
                "UI_SCROLL_DOWN" -> accessibility().scroll(true).result("Scroll down request accepted.")
                "UI_SCROLL_UP" -> accessibility().scroll(false).result("Scroll up request accepted.")
                "UI_SWIPE_LEFT" -> accessibility().swipeHorizontal(true).result("Swiped left. Check the screen.")
                "UI_SWIPE_RIGHT" -> accessibility().swipeHorizontal(false).result("Swiped right. Check the screen.")
                "UI_SWIPE_UP" -> accessibility().swipeVertical(true).result("Swiped up. Check the screen.")
                "UI_SWIPE_DOWN" -> accessibility().swipeVertical(false).result("Swiped down. Check the screen.")
                "UI_ACTIVATE" -> accessibility()
                    .tapNamedControl(target ?: error("Name the visible control."))
                "UI_SEARCH" -> accessibility()
                    .searchInCurrentApp(query ?: error("Say what you want to search for."))
                "UI_OPEN_CHAT" -> accessibility()
                    .openChatOrContact(target ?: error("Say the chat or contact name."))
                "UI_TYPE_TEXT" -> accessibility()
                    .typeIntoCurrentField(query ?: error("Say what you want to type."))
                "UI_REQUEST_SEND" -> accessibility().prepareDraftForSend()
                "UI_OPEN_LAST_RESULT" -> accessibility().openLastVisibleResult()
                "UI_PLAY_VIDEO_SEARCH" -> {
                    val title = query ?: error("Say which video to play.")
                    accessibility().searchInCurrentApp(title)
                    accessibility().openLastVisibleResult()
                }
                "UI_VIDEO_PLAY" -> mediaControlOrKey(listOf("Play video", "Play", "Resume"), "PLAY_MEDIA")
                "UI_VIDEO_PAUSE" -> mediaControlOrKey(listOf("Pause video", "Pause"), "PAUSE_MEDIA")
                "UI_VIDEO_NEXT" -> mediaControlOrKey(listOf("Next video", "Next"), "NEXT_TRACK")
                "UI_VIDEO_PREVIOUS" -> mediaControlOrKey(listOf("Previous video", "Previous"), "PREVIOUS_TRACK")
                "PLAY_MEDIA", "PAUSE_MEDIA", "NEXT_TRACK", "PREVIOUS_TRACK" -> sendMediaKey(intentName)
                "VOLUME_UP" -> adjustVolume(AudioManager.ADJUST_RAISE, "Volume raised.")
                "VOLUME_DOWN" -> adjustVolume(AudioManager.ADJUST_LOWER, "Volume lowered.")
                else -> toolRegistry.execute(intentName, mapOf(
                    "app_name" to appName, "target" to target, "query" to query,
                )).let { result ->
                    if (result.success) result.message else error(result.message)
                }
            }
            Result.success(response)
        } catch (error: Exception) {
            Log.e(TAG, "Action $intentName failed: ${error.javaClass.simpleName}")
            Result.failure(error)
        }
    }

    suspend fun sendConfirmedDraft(): Result<String> = withContext(Dispatchers.Main.immediate) {
        runCatching { accessibility().sendConfirmedDraft() }
    }

    private suspend fun openInstalledApp(requested: String?): String {
        val name = requested?.trim()?.takeIf(String::isNotEmpty)
            ?: error("Say which app to open.")
        val match = findLaunchActivity(name)

        val intent = context.packageManager.getLaunchIntentForPackage(match.activityInfo.packageName)
            ?: error("$name has no launcher activity.")
        // Start a fresh launcher task so an old chat or nested screen is not resumed.
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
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
        val bridge = JarvisAccessibilityService.current()
        if (bridge == null) {
            return "Launch requested for ${match.loadLabel(context.packageManager)}. Hold the JARVIS portal to enable screen navigation for app control."
        }
        val opened = bridge.waitForForegroundPackage(match.activityInfo.packageName)
        if (!opened) error("Android did not open $name. Keep the phone unlocked and try again.")
        return "Opening ${match.loadLabel(context.packageManager)}."
    }

    private fun requestSystemUnlock(): String {
        val intent = Intent(context, MainActivity::class.java).apply {
            action = MainActivity.ACTION_REQUEST_UNLOCK
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val options = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            options.setPendingIntentCreatorBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
        }
        val pending = PendingIntent.getActivity(
            context, 901, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            options.toBundle(),
        )
        val sender = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 35) {
            sender.setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED,
            )
        }
        pending.send(context, 0, null, null, null, null, sender.toBundle())
        return "Use Android's unlock screen to enter your PIN or biometrics. Never say your PIN aloud."
    }

    fun canResolveInstalledApp(name: String): Boolean = runCatching { findLaunchActivity(name) }.isSuccess

    private fun findLaunchActivity(name: String): android.content.pm.ResolveInfo {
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
        return when (packages.size) {
            0 -> error("I couldn't find an installed app named $name.")
            1 -> packages.first()
            else -> error("I found more than one app matching $name. Say its full app name.")
        }
    }

    private fun normalizeAppName(value: String): String {
        val withoutMarks = Normalizer.normalize(value, Normalizer.Form.NFD)
            .replace(Regex("\\p{Mn}+"), "")
        val normalized = withoutMarks.lowercase(Locale.ROOT)
            .replace(Regex("\\b(app|application)\\b"), " ")
            .replace(Regex("[^a-z0-9]+"), " ")
            .trim()
            .replace(Regex("\\s+"), " ")
        return when (normalized) {
            "what s up", "whats up", "what is up", "what s app", "whats app" -> "whatsapp"
            "insta" -> "instagram"
            else -> normalized
        }
    }

    private fun accessibility() = JarvisAccessibilityService.current()
        ?: error("Screen navigation is off. Open JARVIS and hold the portal to enable it.")

    private fun mediaControlOrKey(labels: List<String>, mediaIntent: String): String {
        if (JarvisAccessibilityService.current()?.activateMediaControl(labels) == true) {
            return "Activated ${labels.first()}."
        }
        return sendMediaKey(mediaIntent)
    }

    private fun adjustVolume(direction: Int, response: String): String {
        context.getSystemService(AudioManager::class.java)
            .adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, 0)
        return response
    }

    private fun sendMediaKey(intentName: String): String {
        val key = when (intentName) {
            "PLAY_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PLAY
            "PAUSE_MEDIA" -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "NEXT_TRACK" -> KeyEvent.KEYCODE_MEDIA_NEXT
            else -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
        }
        val audioManager = context.getSystemService(AudioManager::class.java)
        listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).forEach { action ->
            audioManager.dispatchMediaKeyEvent(KeyEvent(action, key))
        }
        return "Sent the media control to the active player."
    }

    private fun Boolean.result(success: String): String =
        if (this) success else error("I couldn't find an available screen control for that.")

    private companion object {
        const val TAG = "JARVIS_ACTION"
    }
}
