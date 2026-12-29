package com.akshat.jarvis

import java.util.Locale

data class LocalAction(
    val intent: String,
    val appName: String? = null,
    val target: String? = null,
    val query: String? = null,
)

/** Handles explicit phone controls immediately while Groq handles less structured requests. */
object LocalCommandRouter {
    /** Only compose an app launch with one visible, reversible screen action. */
    fun routeSequence(utterance: String): List<LocalAction>? {
        val parts = utterance.trim().split(
            Regex("\\s+(?:and\\s+then|then|and)\\s+(?=(?:search|find|look for|open (?:the )?chat|scroll|swipe|slide|tap|click|play|watch)\\b)", RegexOption.IGNORE_CASE),
            limit = 2,
        )
        if (parts.size != 2) return null
        val first = route(parts[0]) ?: return null
        val second = route(parts[1]) ?: return null
        if (first.intent != "OPEN_APP" || second.intent !in setOf(
                "UI_SEARCH", "UI_OPEN_CHAT", "UI_SCROLL_DOWN", "UI_SCROLL_UP",
                "UI_SWIPE_LEFT", "UI_SWIPE_RIGHT", "UI_SWIPE_UP", "UI_SWIPE_DOWN", "UI_ACTIVATE",
                "UI_PLAY_VIDEO_SEARCH", "UI_VIDEO_PLAY", "UI_VIDEO_PAUSE",
            )
        ) return null
        return listOf(first, second)
    }

    fun route(utterance: String): LocalAction? {
        val hindi = utterance.trim()
            .replace(Regex("^(?:हे\\s+)?जार्विस[\\s,]*"), "")
            .trim()
        val hindiApp = Regex("^(यूट्यूब|व्हाट्सएप|इंस्टाग्राम|क्रोम|स्पॉटिफाई)\\s+खोलो$")
            .matchEntire(hindi)?.groupValues?.get(1)
        if (hindiApp != null) {
            val app = mapOf("यूट्यूब" to "YouTube", "व्हाट्सएप" to "WhatsApp",
                "इंस्टाग्राम" to "Instagram", "क्रोम" to "Chrome", "स्पॉटिफाई" to "Spotify")
            return LocalAction("OPEN_APP", appName = app.getValue(hindiApp))
        }
        if (hindi in setOf("बैटरी कितनी है", "बैटरी बताओ")) return LocalAction("BATTERY_STATUS")
        if (hindi in setOf("मेरे लिए कोई अपडेट है", "मेरी नोटिफिकेशन बताओ")) return LocalAction("READ_NOTIFICATIONS")
        if (hindi in setOf("वापस जाओ", "पीछे जाओ")) return LocalAction("UI_BACK")
        if (hindi in setOf("होम स्क्रीन पर जाओ", "घर जाओ")) return LocalAction("UI_HOME")
        if (hindi in setOf("नीचे स्क्रॉल करो", "नीचे जाओ")) return LocalAction("UI_SCROLL_DOWN")
        if (hindi in setOf("ऊपर स्क्रॉल करो", "ऊपर जाओ", "पीछे स्क्रॉल करो")) return LocalAction("UI_SCROLL_UP")
        if (hindi in setOf("बाएं स्वाइप करो", "बाईं ओर स्वाइप करो")) return LocalAction("UI_SWIPE_LEFT")
        if (hindi in setOf("दाएं स्वाइप करो", "दाईं ओर स्वाइप करो")) return LocalAction("UI_SWIPE_RIGHT")
        if (hindi in setOf("ऊपर स्वाइप करो", "ऊपर की ओर स्वाइप करो")) return LocalAction("UI_SWIPE_UP")
        if (hindi in setOf("नीचे स्वाइप करो", "नीचे की ओर स्वाइप करो")) return LocalAction("UI_SWIPE_DOWN")

        val spoken = utterance.trim()
            .replace(Regex("^(?:hey\\s+)?jarvis[\\s,:-]*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^please\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:can you|could you|would you|will you)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
        val hinglish = spoken.lowercase(Locale.ROOT)
        val hinglishApp = Regex("^(whatsapp|youtube|instagram|chrome|spotify) (?:kholo|open karo)$")
            .matchEntire(hinglish)?.groupValues?.get(1)
        if (hinglishApp != null) return LocalAction("OPEN_APP", appName = hinglishApp)
        if (hinglish in setOf("battery kitni hai", "battery batao")) return LocalAction("BATTERY_STATUS")
        if (hinglish in setOf("mere liye koi update hai", "koi notification hai")) return LocalAction("READ_NOTIFICATIONS")
        if (hinglish in setOf("peeche jao", "wapas jao")) return LocalAction("UI_BACK")
        if (hinglish in setOf("neeche scroll karo", "scroll neeche")) return LocalAction("UI_SCROLL_DOWN")
        if (hinglish in setOf("upar scroll karo", "scroll upar", "scroll wapas")) return LocalAction("UI_SCROLL_UP")
        if (hinglish in setOf("left swipe karo", "baaye swipe karo")) return LocalAction("UI_SWIPE_LEFT")
        if (hinglish in setOf("right swipe karo", "daaye swipe karo")) return LocalAction("UI_SWIPE_RIGHT")
        if (hinglish in setOf("up swipe karo", "upar swipe karo")) return LocalAction("UI_SWIPE_UP")
        if (hinglish in setOf("down swipe karo", "neeche swipe karo")) return LocalAction("UI_SWIPE_DOWN")
        val dictated = Regex(
            "^(?:type|write|enter|dictate)(?:\\s+(?:this|the following|a message(?: saying)?|the message|message))?\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).matchEntire(spoken)
        if (dictated != null) return LocalAction("UI_TYPE_TEXT", query = dictated.groupValues[1].trim())
        val messageForCurrentChat = Regex(
            "^(?:send (?:a|the|this) message (?:saying|that says)|reply (?:with|saying))\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).matchEntire(spoken)
        if (messageForCurrentChat != null) {
            return LocalAction("UI_TYPE_TEXT", query = messageForCurrentChat.groupValues[1].trim())
        }

        var text = utterance.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        text = text.replace(Regex("^(?:hey )?jarvis\\s*"), "").trim()
        text = text.removePrefix("please ").trim()
        text = text.replace(Regex("^(?:can you|could you|would you|will you)\\s+"), "")
            .replace(Regex("\\s+(?:for me|please)$"), "")
            .trim()

        if (text in setOf("repeat", "repeat that", "say that again", "what did you say")) {
            return LocalAction("VOICE_REPEAT")
        }
        if (text in setOf("help", "what can you do", "what commands can i say", "show commands")) {
            return LocalAction("VOICE_HELP")
        }

        val sms = Regex("^(?:message|text|send (?:an? )?(?:sms|message|text) to)\\s+(.+?)\\s+(?:that|saying)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)
            ?: Regex("^send\\s+(.+?)\\s+(?:a )?(?:message|text)\\s+(?:that says|saying)\\s+(.+)$", RegexOption.IGNORE_CASE)
                .matchEntire(spoken)
        if (sms != null) return LocalAction("COMPOSE_SMS", target = sms.groupValues[1].trim(),
            query = sms.groupValues[2].trim())
        val contactSearch = Regex("^(?:find|search for|look up) (?:contact )?(.+?)(?: in contacts)?$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (contactSearch != null && spoken.contains("contact", ignoreCase = true))
            return LocalAction("SEARCH_CONTACT", query = contactSearch.take(60))
        val newContact = Regex("^(?:create|add|save) (?:a |new )?contact (?:named |called )?(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (newContact != null) return LocalAction("CREATE_CONTACT", query = newContact.take(100))
        if (Regex("^(?:set|change) (?:the )?brightness to \\d{1,3} ?percent$", RegexOption.IGNORE_CASE)
                .matches(spoken)) return LocalAction("OPEN_DISPLAY_SETTINGS")
        val alarmTime = Regex("^(?:set (?:an? )?alarm for|wake me up at)\\s+(\\d{1,2}(?::\\d{2})?\\s*(?:am|pm)?)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)
        if (alarmTime != null) return LocalAction("SET_ALARM", query = alarmTime)
        val timerLength = Regex("^(?:set|start|create) (?:a )?timer for\\s+(\\d{1,3}\\s*(?:seconds?|minutes?|hours?))$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)
        if (timerLength != null) return LocalAction("CREATE_TIMER", query = timerLength)
        val calendarTitle = Regex("^(?:create|add|make) (?:a )?calendar event (?:called |named |for )?(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (calendarTitle != null) return LocalAction("CREATE_CALENDAR_EVENT", query = calendarTitle.take(100))
        val webQuery = Regex("^(?:search (?:the )?web for|google)\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (webQuery != null) return LocalAction("SEARCH_WEB", query = webQuery.take(120))
        val placeQuery = Regex("^(?:find|search for)\\s+(.+?)\\s+near(?:by| me)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (placeQuery != null) return LocalAction("SEARCH_NEARBY", query = placeQuery.take(100))
        val shareText = Regex("^share (?:this )?text\\s+(.+)$", RegexOption.IGNORE_CASE)
            .matchEntire(spoken)?.groupValues?.get(1)?.trim()
        if (shareText != null) return LocalAction("SHARE_TEXT", query = shareText.take(500))

        val systemAction = when (text) {
            "battery", "battery level", "battery status", "how much battery is left" -> "BATTERY_STATUS"
            "internet status", "check internet", "am i online", "check network" -> "NETWORK_STATUS"
            "read notifications", "read my notifications", "what are my notifications",
            "is there any update for me", "is there any update",
            "any update for me", "any update", "any updates for me", "any updates",
            "do i have any updates", "do i have any new notifications",
            "any notifications for me", "any notifications", "what is in my notification bar",
            "whats in my notification bar", "whats new in my notifications" -> "READ_NOTIFICATIONS"
            "open settings", "show settings" -> "OPEN_SETTINGS"
            "open app settings", "open jarvis settings" -> "OPEN_APP_SETTINGS"
            "open bluetooth settings", "turn on bluetooth", "turn off bluetooth" -> "OPEN_BLUETOOTH_SETTINGS"
            "open wifi settings", "turn on wifi", "turn off wifi", "turn on wi fi", "turn off wi fi" -> "OPEN_WIFI_SETTINGS"
            "open mobile network settings", "open network settings" -> "OPEN_MOBILE_SETTINGS"
            "open dialer", "show dialer", "open phone dialer" -> "OPEN_DIALER"
            "open camera", "launch camera" -> "OPEN_CAMERA"
            "open gallery", "show gallery" -> "OPEN_GALLERY"
            "show photos", "open photo picker" -> "OPEN_PHOTO_PICKER"
            "open browser", "open the browser" -> "OPEN_BROWSER"
            "open messages", "open messaging app" -> "OPEN_MESSAGES"
            "open calendar", "show calendar" -> "OPEN_CALENDAR"
            "open alarms", "show alarms" -> "OPEN_ALARMS"
            "open maps", "show map", "open map" -> "OPEN_MAPS"
            "show recent apps", "open recent apps", "show recents" -> "UI_RECENTS"
            "turn on flashlight", "flashlight on", "turn on torch" -> "FLASHLIGHT_ON"
            "turn off flashlight", "flashlight off", "turn off torch" -> "FLASHLIGHT_OFF"
            "mute media", "mute music", "mute volume" -> "MUTE_MEDIA"
            "unmute media", "unmute music", "unmute volume" -> "UNMUTE_MEDIA"
            "increase ringtone volume", "turn up ringtone" -> "RINGTONE_VOLUME_UP"
            "decrease ringtone volume", "turn down ringtone" -> "RINGTONE_VOLUME_DOWN"
            "increase alarm volume", "turn up alarm volume" -> "ALARM_VOLUME_UP"
            "decrease alarm volume", "turn down alarm volume" -> "ALARM_VOLUME_DOWN"
            "device info", "phone information", "what phone is this" -> "DEVICE_INFO"
            "open display settings", "change brightness", "set brightness" -> "OPEN_DISPLAY_SETTINGS"
            "open do not disturb settings", "enable do not disturb", "disable do not disturb" -> "OPEN_DND_SETTINGS"
            else -> null
        }
        if (systemAction != null) return LocalAction(systemAction)

        val call = Regex("^(?:call|dial|phone|ring|make (?:a )?call to|place (?:a )?call to) (?:(?:my|the) )?(?:contact )?(.+)$")
            .matchEntire(text) ?: Regex("^give (.+) a call$").matchEntire(text)
        if (call != null) return LocalAction("CALL_CONTACT", target = call.groupValues[1])

        if (Regex("^(?:send|send (?:a|the|this|my) message|send message|send it|send now|send this|send the text|confirm send)$").matches(text) ||
            Regex("^(?:tap|click|press) (?:on )?(?:the )?send(?: button)?$").matches(text)
        ) {
            return LocalAction("UI_REQUEST_SEND")
        }

        if (Regex("^(?:back to (?:the )?return page|return to (?:the )?home(?: screen)?|back to (?:the )?home(?: screen)?|go to (?:the )?home(?: screen)?)$").matches(text)) {
            return LocalAction("UI_HOME")
        }
        if (text in setOf("show notifications", "open notifications", "show my notifications", "open notification shade")) {
            return LocalAction("UI_NOTIFICATIONS")
        }
        if (text in setOf("show quick settings", "open quick settings", "show control center")) {
            return LocalAction("UI_QUICK_SETTINGS")
        }
        if (Regex("^(?:lock|lock the|lock my) (?:phone|screen|device)$").matches(text)) {
            return LocalAction("UI_LOCK_SCREEN")
        }
        if (Regex("^(?:unlock|unlock the|unlock my) (?:phone|screen|device)$").matches(text) ||
            Regex("^(?:enter|type) (?:the|my) (?:pin|password|6 digit code|six digit code)$").matches(text)
        ) {
            return LocalAction("UI_UNLOCK_HELP")
        }

        if (Regex("\\b(go back|navigate back|back one page)\\b").containsMatchIn(text)) {
            return LocalAction("UI_BACK")
        }
        if (Regex("\\bscroll (?:the page )?down\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_DOWN")
        }
        if (Regex("\\bscroll (?:the page )?(?:up|back|back up)\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_UP")
        }
        val swipe = Regex("\\b(?:swipe|slide) (?:the (?:page|screen) )?(?:to (?:the )?)?(left|right|up|down)\\b")
            .find(text)?.groupValues?.get(1)
        if (swipe != null) return LocalAction("UI_SWIPE_${swipe.uppercase(Locale.ROOT)}")
        if (Regex("\\bscroll (?:the page )?left\\b").containsMatchIn(text)) {
            return LocalAction("UI_SWIPE_LEFT")
        }
        if (Regex("\\bscroll (?:the page )?right\\b").containsMatchIn(text)) {
            return LocalAction("UI_SWIPE_RIGHT")
        }

        if (Regex("^(?:close|exit|leave|quit) (?:(?:the|this|my|current) )?(?:app|application|screen)(?: .*)?$").matches(text) ||
            Regex("^(?:go|take me) home$").matches(text)
        ) {
            return LocalAction("UI_HOME")
        }
        if (Regex("^(?:close|exit|quit) (?:(?:my|the) )?[a-z0-9 ]+(?: app| application)?$").matches(text) &&
            !Regex("\\b(chat|conversation|search|menu|tab)\\b").containsMatchIn(text)
        ) {
            return LocalAction("UI_HOME")
        }
        if (Regex("^(?:open|show|view|go to) (?:(?:the|this|that|my|last) )?(?:chat|conversation)(?: (?:result|you found|i searched for))?$").matches(text) ||
            Regex("^(?:open|select|tap) (?:(?:the|this|that|first) )?(?:search )?result$").matches(text)
        ) {
            return LocalAction("UI_OPEN_LAST_CHAT")
        }

        val chat = Regex("^(?:open|show|view|go to) (?:(?:the|a|my|any) )?(?:chat|conversation)(?: (?:with|for|named))? (.+)$")
            .matchEntire(text)
            ?: Regex("^(?:open|show|view) (.+) (?:chat|conversation)$").matchEntire(text)
        if (chat != null) {
            return LocalAction("UI_OPEN_CHAT", target = chat.groupValues[1].take(100))
        }

        val videoCommand = when {
            Regex("^(?:play|resume|start) (?:(?:the|this|that|current) )?(?:video|clip)$").matches(text) -> "UI_VIDEO_PLAY"
            Regex("^(?:pause|stop) (?:(?:the|this|that|current) )?(?:video|clip)$").matches(text) -> "UI_VIDEO_PAUSE"
            Regex("^(?:next|skip|play next) (?:video|clip)$").matches(text) -> "UI_VIDEO_NEXT"
            Regex("^(?:previous|last|play previous|go back one) (?:video|clip)$").matches(text) -> "UI_VIDEO_PREVIOUS"
            Regex("^(?:play|open|watch) (?:(?:the|this|that|first) )?(?:search )?result$").matches(text) -> "UI_OPEN_LAST_RESULT"
            else -> null
        }
        if (videoCommand != null) return LocalAction(videoCommand)
        val videoTitle = Regex("^(?:play|watch|open) (?:a |the )?video (?:of|about|called|named) (.+)$")
            .matchEntire(text)?.groupValues?.get(1)
            ?: Regex("^(?:play|watch) (.+) video$").matchEntire(text)?.groupValues?.get(1)
            ?: Regex("^(?:play|watch) (.+) on youtube$").matchEntire(text)?.groupValues?.get(1)
        if (videoTitle != null) return LocalAction("UI_PLAY_VIDEO_SEARCH", query = videoTitle)

        val search = Regex("^(?:search(?: for)?|find|look for) (.+)$").matchEntire(text)
        if (search != null) {
            return LocalAction("UI_SEARCH", query = search.groupValues[1].take(120))
        }

        val tap = Regex("^(?:tap|click|press|select|choose) (?:on )?(?:the )?(.+)$").matchEntire(text)
        if (tap != null) {
            return LocalAction("UI_ACTIVATE", target = tap.groupValues[1].take(100))
        }

        if (Regex("^(?:turn |set )?(?:the )?volume (?:up|higher|louder)$|^(?:increase|raise) (?:the )?volume$").matches(text)) {
            return LocalAction("VOLUME_UP")
        }
        if (Regex("^(?:turn |set )?(?:the )?volume (?:down|lower|quieter)$|^(?:decrease|lower) (?:the )?volume$").matches(text)) {
            return LocalAction("VOLUME_DOWN")
        }

        val media = when {
            Regex("\\b(play|start|resume) (the )?(music|song|media)\\b").containsMatchIn(text) -> "PLAY_MEDIA"
            Regex("\\b(pause|stop) (the )?(music|song|media)\\b").containsMatchIn(text) -> "PAUSE_MEDIA"
            Regex("\\b(next|skip) (track|song)\\b").containsMatchIn(text) -> "NEXT_TRACK"
            Regex("\\b(previous|back) (track|song)\\b").containsMatchIn(text) -> "PREVIOUS_TRACK"
            else -> null
        }
        if (media != null) return LocalAction(media)

        val app = Regex("^(?:open|launch|start|show|go to|open up) (?:(?:my|the) )?(.+?)(?: app| application)?$")
            .matchEntire(text)?.groupValues?.get(1)?.trim()
        if (app != null && app !in setOf("chat", "conversation", "search", "it") &&
            !Regex("\\b(and|then|after)\\b").containsMatchIn(app)
        ) {
            return LocalAction("OPEN_APP", appName = app.take(100))
        }
        return null
    }
}
