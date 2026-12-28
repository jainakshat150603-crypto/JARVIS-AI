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
            Regex("\\s+(?:and\\s+then|then|and)\\s+(?=(?:search|find|look for|open (?:the )?chat|scroll|swipe|play|watch)\\b)", RegexOption.IGNORE_CASE),
            limit = 2,
        )
        if (parts.size != 2) return null
        val first = route(parts[0]) ?: return null
        val second = route(parts[1]) ?: return null
        if (first.intent != "OPEN_APP" || second.intent !in setOf(
                "UI_SEARCH", "UI_OPEN_CHAT", "UI_SCROLL_DOWN", "UI_SCROLL_UP",
                "UI_PLAY_VIDEO_SEARCH", "UI_VIDEO_PLAY", "UI_VIDEO_PAUSE",
            )
        ) return null
        return listOf(first, second)
    }

    fun route(utterance: String): LocalAction? {
        val spoken = utterance.trim()
            .replace(Regex("^(?:hey\\s+)?jarvis[\\s,:-]*", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^please\\s+", RegexOption.IGNORE_CASE), "")
            .replace(Regex("^(?:can you|could you|would you|will you)\\s+", RegexOption.IGNORE_CASE), "")
            .trim()
        val dictated = Regex(
            "^(?:type|write|enter|dictate)(?:\\s+(?:this|the following|a message(?: saying)?|the message|message))?\\s+(.+)$",
            RegexOption.IGNORE_CASE,
        ).matchEntire(spoken)
        if (dictated != null) return LocalAction("UI_TYPE_TEXT", query = dictated.groupValues[1].trim())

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

        val call = Regex("^(?:call|dial|phone|ring) (?:(?:my|the) )?(?:contact )?(.+)$").matchEntire(text)
        if (call != null) return LocalAction("CALL_CONTACT", target = call.groupValues[1])

        if (Regex("^(?:send|send (?:the|this|my) message|send message|send it|send now)$").matches(text)) {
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
        if (Regex("\\b(scroll|swipe) (?:the page )?down\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_DOWN")
        }
        if (Regex("\\b(scroll|swipe) (?:the page )?up\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_UP")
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

        val tap = Regex("^(?:tap|click|press|select|choose) (?:the )?(.+)$").matchEntire(text)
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
