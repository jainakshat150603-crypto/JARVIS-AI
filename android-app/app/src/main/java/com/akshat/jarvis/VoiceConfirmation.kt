package com.akshat.jarvis

import java.util.Locale

enum class ConfirmationDecision { CONFIRM, CANCEL, UNCLEAR }

/** Only short, explicit replies can authorize a pending call or message. */
object VoiceConfirmation {
    private val cancel = setOf(
        "no", "no thanks", "cancel", "cancel it", "stop", "do not send",
        "dont send", "cancel send", "do not call", "dont call", "cancel call",
        "nahi", "mat karo", "नहीं", "रद्द करो",
    )
    private val commonYes = setOf("yes", "yes please", "confirm", "haan", "हाँ", "हां")
    private val sendYes = commonYes + setOf(
        "confirm send", "confirm to send", "yes send", "yes send it",
        "yes please send", "send it", "send it now", "send now",
        "send the message", "send message", "haan bhejo", "bhej do",
        "भेज दो", "हाँ भेजो", "हां भेजो",
    )
    private val callYes = commonYes + setOf(
        "confirm call", "confirm the call", "yes call", "yes call now",
        "call now", "call kar do", "haan call karo", "हाँ कॉल करो",
    )

    fun forSend(utterance: String): ConfirmationDecision = classify(utterance, sendYes)
    fun forCall(utterance: String): ConfirmationDecision = classify(utterance, callYes)

    private fun classify(utterance: String, approvals: Set<String>): ConfirmationDecision {
        val normalized = utterance.lowercase(Locale.ROOT)
            .replace("'", "")
            .replace(Regex("[^\\p{L}\\p{M}\\p{N} ]"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
            .replace(Regex("^(?:hey )?jarvis "), "")
            .replace(Regex("^(?:हे )?जार्विस "), "")
        return when (normalized) {
            in cancel -> ConfirmationDecision.CANCEL
            in approvals -> ConfirmationDecision.CONFIRM
            else -> ConfirmationDecision.UNCLEAR
        }
    }
}
