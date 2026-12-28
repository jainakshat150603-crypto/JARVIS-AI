package com.akshat.jarvis

import android.app.KeyguardManager
import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

/** Notification access is enabled by the user in Android Settings. Nothing is persisted or logged. */
class JarvisNotificationService : NotificationListenerService() {
    companion object {
        @Volatile private var instance: JarvisNotificationService? = null
        fun current(): JarvisNotificationService? = instance
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        instance = this
    }

    override fun onListenerDisconnected() {
        if (instance === this) instance = null
        super.onListenerDisconnected()
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    fun readRecent(): String {
        if (getSystemService(KeyguardManager::class.java).isDeviceLocked) {
            return "Unlock the phone before I read notifications aloud."
        }
        val recent = activeNotifications.orEmpty()
            .asSequence()
            .filter { it.packageName != packageName }
            .sortedByDescending(StatusBarNotification::getPostTime)
            .mapNotNull { item ->
                if (item.notification.visibility == Notification.VISIBILITY_SECRET) return@mapNotNull null
                val extras = item.notification.extras
                val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
                val body = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim().orEmpty()
                val text = "$title $body"
                if (title.isBlank() && body.isBlank()) null
                else if (Regex("\\b(otp|one.time|verification code|passcode|password|bank|upi|transaction)\\b", RegexOption.IGNORE_CASE).containsMatchIn(text)) null
                else listOf(title, body).filter(String::isNotBlank).joinToString(": ").take(180)
            }
            .take(3)
            .toList()
        return if (recent.isEmpty()) "I found no readable notifications."
        else recent.joinToString(". ", prefix = "Your recent notifications: ", postfix = ".")
    }
}
