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
    fun route(utterance: String): LocalAction? {
        var text = utterance.lowercase(Locale.ROOT)
            .replace(Regex("[^a-z0-9 ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
        text = text.replace(Regex("^(?:hey )?jarvis\\s*"), "").trim()
        text = text.removePrefix("please ").trim()

        if (Regex("\\b(go back|navigate back|back one page)\\b").containsMatchIn(text)) {
            return LocalAction("UI_BACK")
        }
        if (Regex("\\b(scroll|swipe) (?:the page )?down\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_DOWN")
        }
        if (Regex("\\b(scroll|swipe) (?:the page )?up\\b").containsMatchIn(text)) {
            return LocalAction("UI_SCROLL_UP")
        }

        val chat = Regex("^(?:open|show|view|go to) (?:(?:the|a|my|any) )?(?:chat|conversation)(?: (?:with|for|named))? (.+)$")
            .matchEntire(text)
            ?: Regex("^(?:open|show|view) (.+) (?:chat|conversation)$").matchEntire(text)
        if (chat != null) {
            return LocalAction("UI_OPEN_CHAT", target = chat.groupValues[1].take(100))
        }

        val search = Regex("^(?:search(?: for)?|find|look for) (.+)$").matchEntire(text)
        if (search != null) {
            return LocalAction("UI_SEARCH", query = search.groupValues[1].take(120))
        }

        val tap = Regex("^(?:tap|click|press|select|choose) (?:the )?(.+)$").matchEntire(text)
        if (tap != null) {
            return LocalAction("UI_ACTIVATE", target = tap.groupValues[1].take(100))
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
