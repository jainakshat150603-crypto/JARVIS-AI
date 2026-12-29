package com.akshat.jarvis

import org.junit.Assert.assertEquals
import org.junit.Test

class VoiceConfirmationTest {
    @Test fun explicitSendApprovalOnly() {
        assertEquals(ConfirmationDecision.CONFIRM, VoiceConfirmation.forSend("Jarvis, confirm send"))
        assertEquals(ConfirmationDecision.CONFIRM, VoiceConfirmation.forSend("हाँ भेजो"))
        assertEquals(ConfirmationDecision.CANCEL, VoiceConfirmation.forSend("don't send"))
        assertEquals(ConfirmationDecision.UNCLEAR, VoiceConfirmation.forSend("type hello"))
        assertEquals(ConfirmationDecision.UNCLEAR, VoiceConfirmation.forSend("yes send money"))
    }

    @Test fun callApprovalOnlyWhenCallIsPending() {
        assertEquals(ConfirmationDecision.CONFIRM, VoiceConfirmation.forCall("confirm call"))
        assertEquals(ConfirmationDecision.CONFIRM, VoiceConfirmation.forCall("Jarvis, yes call now"))
        assertEquals(ConfirmationDecision.CANCEL, VoiceConfirmation.forCall("cancel call"))
        assertEquals(ConfirmationDecision.UNCLEAR, VoiceConfirmation.forCall("call a different person"))
    }
}
