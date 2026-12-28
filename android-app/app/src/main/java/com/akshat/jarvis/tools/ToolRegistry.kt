package com.akshat.jarvis.tools

import android.Manifest
import android.app.ActivityOptions
import android.app.PendingIntent
import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.provider.ContactsContract
import android.provider.MediaStore
import android.provider.Settings
import android.telephony.PhoneNumberUtils
import com.akshat.jarvis.ContactCallManager
import com.akshat.jarvis.JarvisNotificationService

enum class RiskLevel { LOW, MEDIUM, HIGH }

data class ToolResult(val success: Boolean, val message: String)

/** Every callable action is registered here or in the explicit SafeCommandExecutor allowlist. */
interface AssistantTool {
    val name: String
    val description: String
    val requiredPermissions: Set<String>
    val riskLevel: RiskLevel
    val requiresConfirmation: Boolean
    suspend fun execute(parameters: Map<String, String?>): ToolResult
}

class ToolRegistry(private val context: Context) {
    private val tools = listOf(
        systemTool("OPEN_SETTINGS", "Open Android settings", Settings.ACTION_SETTINGS),
        systemTool("OPEN_APP_SETTINGS", "Open JARVIS settings",
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}")),
        systemTool("OPEN_BLUETOOTH_SETTINGS", "Open Bluetooth settings", Settings.ACTION_BLUETOOTH_SETTINGS),
        systemTool("OPEN_WIFI_SETTINGS", "Open Wi-Fi settings", Settings.ACTION_WIFI_SETTINGS),
        systemTool("OPEN_MOBILE_SETTINGS", "Open mobile network settings", Settings.ACTION_NETWORK_OPERATOR_SETTINGS),
        systemTool("OPEN_DIALER", "Open the phone dialer", Intent.ACTION_DIAL),
        systemTool("OPEN_CAMERA", "Open the camera", MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA),
        categoryTool("OPEN_BROWSER", "Open a browser", Intent.CATEGORY_APP_BROWSER),
        categoryTool("OPEN_MESSAGES", "Open a messaging app", Intent.CATEGORY_APP_MESSAGING),
        categoryTool("OPEN_CALENDAR", "Open a calendar app", Intent.CATEGORY_APP_CALENDAR),
        categoryTool("OPEN_GALLERY", "Open a gallery app", Intent.CATEGORY_APP_GALLERY),
        systemTool("OPEN_ALARMS", "Open alarms", AlarmClock.ACTION_SHOW_ALARMS),
        categoryTool("OPEN_MAPS", "Open a maps app", Intent.CATEGORY_APP_MAPS),
        systemTool("OPEN_DISPLAY_SETTINGS", "Open display settings", Settings.ACTION_DISPLAY_SETTINGS),
        systemTool("OPEN_DND_SETTINGS", "Open Do Not Disturb access settings",
            Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS),
        torchTool("FLASHLIGHT_ON", true),
        torchTool("FLASHLIGHT_OFF", false),
        mediaMuteTool("MUTE_MEDIA", true),
        mediaMuteTool("UNMUTE_MEDIA", false),
        adjustVolumeTool("RINGTONE_VOLUME_UP", AudioManager.STREAM_RING, AudioManager.ADJUST_RAISE),
        adjustVolumeTool("RINGTONE_VOLUME_DOWN", AudioManager.STREAM_RING, AudioManager.ADJUST_LOWER),
        adjustVolumeTool("ALARM_VOLUME_UP", AudioManager.STREAM_ALARM, AudioManager.ADJUST_RAISE),
        adjustVolumeTool("ALARM_VOLUME_DOWN", AudioManager.STREAM_ALARM, AudioManager.ADJUST_LOWER),
        object : AssistantTool {
            override val name = "DEVICE_INFO"
            override val description = "Read device model and Android version"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult =
                ToolResult(true, "This is a ${Build.MANUFACTURER} ${Build.MODEL} running Android ${Build.VERSION.RELEASE}.")
        },
        object : AssistantTool {
            override val name = "SEARCH_CONTACT"
            override val description = "Search contacts"
            override val requiredPermissions = setOf(Manifest.permission.READ_CONTACTS)
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val name = parameters["query"]?.trim().orEmpty()
                if (name.length !in 2..60) return ToolResult(false, "Say a contact name to search.")
                val matches = ContactCallManager(context).find(name)
                val message = when {
                    matches.isEmpty() -> "I could not find that contact."
                    matches.size > 5 -> "I found several contacts. Say a more specific name."
                    else -> matches.joinToString(", ", prefix = "I found: ") {
                        "${it.name}, number ending ${it.lastFour}"
                    }
                }
                return ToolResult(matches.isNotEmpty(), message)
            }
        },
        object : AssistantTool {
            override val name = "COMPOSE_SMS"
            override val description = "Prepare an SMS in the messaging app"
            override val requiredPermissions = setOf(Manifest.permission.READ_CONTACTS)
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val recipient = parameters["target"]?.trim().orEmpty()
                val body = parameters["query"]?.trim().orEmpty()
                if (recipient.length !in 2..60 || body.isBlank() || body.length > 500) {
                    return ToolResult(false, "Say message, the contact name, then the message text.")
                }
                val matches = ContactCallManager(context).find(recipient)
                if (matches.isEmpty()) return ToolResult(false, "I could not find that contact.")
                if (matches.size != 1) return ToolResult(false,
                    "I found several matches. Say the contact's full name before composing an SMS.")
                val selected = matches.single()
                val number = PhoneNumberUtils.normalizeNumber(selected.number)
                if (!Regex("^\\+?[0-9]{7,15}$").matches(number) ||
                    PhoneNumberUtils.isEmergencyNumber(number)) {
                    return ToolResult(false, "I cannot prepare an SMS for that number.")
                }
                val intent = Intent(Intent.ACTION_SENDTO, Uri.fromParts("smsto", number, null))
                    .putExtra("sms_body", body)
                return launch(intent,
                    "Opened an SMS draft for ${selected.name}. Review and tap Send on the phone.")
            }
        },
        object : AssistantTool {
            override val name = "CREATE_CONTACT"
            override val description = "Open the contact editor"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val name = parameters["query"]?.trim().orEmpty()
                if (name.isBlank() || name.length > 100) {
                    return ToolResult(false, "Say the name of the new contact.")
                }
                val intent = Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI).apply {
                    putExtra(ContactsContract.Intents.Insert.NAME, name)
                }
                return launch(intent, "Opened the contact editor for $name. Review and save on the phone.")
            }
        },
        object : AssistantTool {
            override val name = "OPEN_PHOTO_PICKER"
            override val description = "Open the photo picker"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult =
                launch(Intent(Intent.ACTION_GET_CONTENT).setType("image/*"),
                    "Opened the photo picker. Choose a photo on the phone.")
        },
        object : AssistantTool {
            override val name = "SET_ALARM"
            override val description = "Prepare an alarm in the Clock app"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val time = parseAlarmTime(parameters["query"].orEmpty())
                    ?: return ToolResult(false, "Say a valid time, such as set an alarm for 7:30 AM.")
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, time.first)
                    putExtra(AlarmClock.EXTRA_MINUTES, time.second)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                return launch(intent, "Opened the Clock app with the requested alarm. Review and save it there.")
            }
        },
        object : AssistantTool {
            override val name = "CREATE_TIMER"
            override val description = "Prepare a timer in the Clock app"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val seconds = parseTimerSeconds(parameters["query"].orEmpty())
                    ?: return ToolResult(false, "Say a duration, such as set a timer for 5 minutes.")
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                }
                return launch(intent, "Opened the Clock app with the requested timer. Review and start it there.")
            }
        },
        object : AssistantTool {
            override val name = "CREATE_CALENDAR_EVENT"
            override val description = "Open the calendar event editor"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val title = parameters["query"]?.trim().orEmpty()
                if (title.isBlank() || title.length > 100) {
                    return ToolResult(false, "Say a short event title after create calendar event.")
                }
                val intent = Intent(Intent.ACTION_INSERT).apply {
                    data = CalendarContract.Events.CONTENT_URI
                    putExtra(CalendarContract.Events.TITLE, title)
                }
                return launch(intent, "Opened the event editor for $title. Choose the date and save it on the phone.")
            }
        },
        object : AssistantTool {
            override val name = "SEARCH_WEB"
            override val description = "Search the web"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val query = parameters["query"]?.trim().orEmpty()
                if (query.isBlank() || query.length > 120) {
                    return ToolResult(false, "Say what you want to search for in 120 characters or fewer.")
                }
                return launch(Intent(Intent.ACTION_WEB_SEARCH).putExtra(SearchManager.QUERY, query),
                    "Requested a web search for $query. Check the browser.")
            }
        },
        object : AssistantTool {
            override val name = "SEARCH_NEARBY"
            override val description = "Search map places"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val query = parameters["query"]?.trim().orEmpty()
                if (query.isBlank() || query.length > 100) {
                    return ToolResult(false, "Say which place you want to find.")
                }
                val uri = Uri.parse("geo:0,0?q=${Uri.encode(query)}")
                return launch(Intent(Intent.ACTION_VIEW, uri),
                    "Opened the map search for $query. The map app may ask for location access.")
            }
        },
        object : AssistantTool {
            override val name = "SHARE_TEXT"
            override val description = "Open the share sheet for text"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val value = parameters["query"]?.trim().orEmpty()
                if (value.isBlank() || value.length > 500) {
                    return ToolResult(false, "Say the text you want to share, up to 500 characters.")
                }
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, value)
                }
                return launch(Intent.createChooser(send, "Share with"),
                    "Opened the share sheet. Choose a recipient and confirm in that app.")
            }
        },
        object : AssistantTool {
            override val name = "BATTERY_STATUS"
            override val description = "Read current battery percentage"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val level = context.getSystemService(BatteryManager::class.java)
                    .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                return if (level in 0..100) ToolResult(true, "Battery is at $level percent.")
                else ToolResult(false, "Battery percentage is unavailable.")
            }
        },
        object : AssistantTool {
            override val name = "NETWORK_STATUS"
            override val description = "Check internet connectivity"
            override val requiredPermissions = setOf(Manifest.permission.ACCESS_NETWORK_STATE)
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val manager = context.getSystemService(ConnectivityManager::class.java)
                val capabilities = manager.getNetworkCapabilities(manager.activeNetwork)
                val connected = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) == true
                val validated = capabilities?.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) == true
                val message = when {
                    validated -> "Android reports an active internet connection."
                    connected -> "A network is connected, but Android has not verified internet access."
                    else -> "No internet network is available."
                }
                return ToolResult(true, message)
            }
        },
        object : AssistantTool {
            override val name = "READ_NOTIFICATIONS"
            override val description = "Read recent notifications aloud"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.MEDIUM
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val listener = JarvisNotificationService.current()
                    ?: return ToolResult(false, "Notification access is off. Hold the JARVIS portal to enable it.")
                return ToolResult(true, listener.readRecent())
            }
        },
    ).associateBy(AssistantTool::name)

    fun definitions(): List<AssistantTool> = tools.values.toList()

    suspend fun execute(name: String, parameters: Map<String, String?> = emptyMap()): ToolResult {
        val tool = tools[name] ?: return ToolResult(false, "Unsupported action.")
        val missing = tool.requiredPermissions.firstOrNull {
            context.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED
        }
        if (missing != null) return ToolResult(false,
            if (missing == Manifest.permission.CAMERA)
                "Camera access is needed for the flashlight. Hold the JARVIS portal to grant it."
            else if (missing == Manifest.permission.READ_CONTACTS)
                "Contacts access is needed to search contacts. Hold the JARVIS portal to grant it."
            else "Permission required for ${tool.description}: $missing.")
        if (tool.requiresConfirmation) return ToolResult(false, "This action needs confirmation first.")
        return try {
            tool.execute(parameters)
        } catch (error: SecurityException) {
            ToolResult(false, "Android denied this action. Check its permission in Settings.")
        } catch (error: PendingIntent.CanceledException) {
            ToolResult(false, "No compatible app accepted this request.")
        } catch (error: Exception) {
            ToolResult(false, "Android could not complete ${tool.description.lowercase()}.")
        }
    }

    private fun torchTool(toolName: String, enabled: Boolean): AssistantTool = object : AssistantTool {
        override val name = toolName
        override val description = if (enabled) "Turn flashlight on" else "Turn flashlight off"
        override val requiredPermissions = setOf(Manifest.permission.CAMERA)
        override val riskLevel = RiskLevel.LOW
        override val requiresConfirmation = false
        override suspend fun execute(parameters: Map<String, String?>): ToolResult {
            val manager = context.getSystemService(CameraManager::class.java)
            val cameraId = manager.cameraIdList.firstOrNull { id ->
                val characteristics = manager.getCameraCharacteristics(id)
                characteristics.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true &&
                    characteristics.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
            } ?: return ToolResult(false, "This phone has no available back flashlight.")
            manager.setTorchMode(cameraId, enabled)
            return ToolResult(true, if (enabled) "Flashlight on." else "Flashlight off.")
        }
    }

    private fun mediaMuteTool(toolName: String, muted: Boolean): AssistantTool = object : AssistantTool {
        override val name = toolName
        override val description = if (muted) "Mute media" else "Unmute media"
        override val requiredPermissions = emptySet<String>()
        override val riskLevel = RiskLevel.LOW
        override val requiresConfirmation = false
        override suspend fun execute(parameters: Map<String, String?>): ToolResult {
            val audio = context.getSystemService(AudioManager::class.java)
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC,
                if (muted) AudioManager.ADJUST_MUTE else AudioManager.ADJUST_UNMUTE, 0)
            return if (audio.isStreamMute(AudioManager.STREAM_MUSIC) == muted)
                ToolResult(true, if (muted) "Media muted." else "Media unmuted.")
            else ToolResult(false, "Android did not change media mute state.")
        }
    }

    private fun adjustVolumeTool(toolName: String, stream: Int, direction: Int): AssistantTool =
        object : AssistantTool {
            override val name = toolName
            override val description = "Adjust ${if (stream == AudioManager.STREAM_RING) "ringtone" else "alarm"} volume"
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult {
                val audio = context.getSystemService(AudioManager::class.java)
                val before = audio.getStreamVolume(stream)
                audio.adjustStreamVolume(stream, direction, 0)
                val after = audio.getStreamVolume(stream)
                return if (after == before) ToolResult(true, "Volume is already at its limit.")
                else ToolResult(true, "Volume changed to level $after.")
            }
        }

    private fun categoryTool(toolName: String, purpose: String, category: String): AssistantTool =
        object : AssistantTool {
            override val name = toolName
            override val description = purpose
            override val requiredPermissions = emptySet<String>()
            override val riskLevel = RiskLevel.LOW
            override val requiresConfirmation = false
            override suspend fun execute(parameters: Map<String, String?>): ToolResult =
                launch(Intent(Intent.ACTION_MAIN).addCategory(category),
                    "Requested ${description.lowercase()}. Check the phone screen.")
        }

    private fun systemTool(
        toolName: String,
        purpose: String,
        action: String,
        data: Uri? = null,
    ): AssistantTool = object : AssistantTool {
        override val name = toolName
        override val description = purpose
        override val requiredPermissions = emptySet<String>()
        override val riskLevel = RiskLevel.LOW
        override val requiresConfirmation = false

        override suspend fun execute(parameters: Map<String, String?>): ToolResult =
            launch(Intent(action).setData(data), "Requested ${description.lowercase()}. Check the phone screen.")
    }

    private fun launch(intent: Intent, response: String): ToolResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val creatorOptions = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            creatorOptions.setPendingIntentCreatorBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        val requestCode = (intent.action.orEmpty() + intent.dataString.orEmpty()).hashCode()
        val pending = PendingIntent.getActivity(
            context, requestCode, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            creatorOptions.toBundle(),
        )
        val senderOptions = ActivityOptions.makeBasic()
        if (Build.VERSION.SDK_INT >= 35) {
            senderOptions.setPendingIntentBackgroundActivityStartMode(
                ActivityOptions.MODE_BACKGROUND_ACTIVITY_START_ALLOWED)
        }
        pending.send(context, 0, null, null, null, null, senderOptions.toBundle())
        return ToolResult(true, response)
    }

    companion object {
        /** Parses a narrow, testable spoken time. The Clock app displays the final alarm for review. */
        fun parseAlarmTime(value: String): Pair<Int, Int>? {
            val match = Regex("^(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm)?$", RegexOption.IGNORE_CASE)
                .matchEntire(value.trim()) ?: return null
            val rawHour = match.groupValues[1].toIntOrNull() ?: return null
            val minute = match.groupValues[2].ifBlank { "0" }.toIntOrNull() ?: return null
            val period = match.groupValues[3].lowercase()
            if (minute !in 0..59) return null
            val hour = if (period.isNotBlank()) {
                if (rawHour !in 1..12) return null
                rawHour % 12 + if (period == "pm") 12 else 0
            } else {
                if (rawHour !in 0..23) return null
                rawHour
            }
            return hour to minute
        }

        fun parseTimerSeconds(value: String): Int? {
            val match = Regex("^(\\d{1,3})\\s*(seconds?|minutes?|hours?)$", RegexOption.IGNORE_CASE)
                .matchEntire(value.trim()) ?: return null
            val amount = match.groupValues[1].toIntOrNull() ?: return null
            val multiplier = when {
                match.groupValues[2].startsWith("hour", true) -> 3600
                match.groupValues[2].startsWith("minute", true) -> 60
                else -> 1
            }
            val seconds = amount * multiplier
            return seconds.takeIf { it in 1..86400 }
        }
    }
}
