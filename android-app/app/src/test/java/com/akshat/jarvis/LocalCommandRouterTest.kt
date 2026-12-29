package com.akshat.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LocalCommandRouterTest {
    @Test fun systemActionsUseFixedIntents() {
        assertEquals("BATTERY_STATUS", LocalCommandRouter.route("How much battery is left")?.intent)
        assertEquals("NETWORK_STATUS", LocalCommandRouter.route("Check internet")?.intent)
        assertEquals("OPEN_WIFI_SETTINGS", LocalCommandRouter.route("Turn off Wi-Fi")?.intent)
        assertEquals("READ_NOTIFICATIONS", LocalCommandRouter.route("Read my notifications")?.intent)
        assertEquals("READ_NOTIFICATIONS", LocalCommandRouter.route("Is there any update for me?")?.intent)
        assertEquals("READ_NOTIFICATIONS", LocalCommandRouter.route("मेरे लिए कोई अपडेट है")?.intent)
    }

    @Test fun politeAppCommandKeepsAppName() {
        val action = LocalCommandRouter.route("Jarvis, could you open YouTube for me")
        assertEquals("OPEN_APP", action?.intent)
        assertEquals("youtube", action?.appName)
    }

    @Test fun chainedActionsRemainLimitedToVisibleNavigation() {
        val actions = LocalCommandRouter.routeSequence("Open Instagram and search for travel videos")
        assertEquals(listOf("OPEN_APP", "UI_SEARCH"), actions?.map { it.intent })
        assertNull(LocalCommandRouter.routeSequence("Open WhatsApp and send message"))
    }

    @Test fun hindiAndHinglishSafeCommands() {
        assertEquals("YouTube", LocalCommandRouter.route("यूट्यूब खोलो")?.appName)
        assertEquals("BATTERY_STATUS", LocalCommandRouter.route("बैटरी कितनी है")?.intent)
        assertEquals("OPEN_APP", LocalCommandRouter.route("WhatsApp kholo")?.intent)
        assertEquals("UI_BACK", LocalCommandRouter.route("wapas jao")?.intent)
    }

    @Test fun officialIntentCommandsKeepValidatedParameters() {
        assertEquals("SET_ALARM", LocalCommandRouter.route("Set an alarm for 7:30 AM")?.intent)
        assertEquals("7:30 AM", LocalCommandRouter.route("Set an alarm for 7:30 AM")?.query)
        assertEquals("CREATE_TIMER", LocalCommandRouter.route("Set a timer for 5 minutes")?.intent)
        assertEquals("SEARCH_NEARBY", LocalCommandRouter.route("Find restaurants near me")?.intent)
        assertEquals("CREATE_CALENDAR_EVENT", LocalCommandRouter.route("Create calendar event called Team review")?.intent)
        assertEquals("UI_RECENTS", LocalCommandRouter.route("Show recent apps")?.intent)
        assertEquals("SEARCH_CONTACT", LocalCommandRouter.route("Find contact Rahul")?.intent)
        assertEquals("CREATE_CONTACT", LocalCommandRouter.route("Create contact named Rahul")?.intent)
        assertEquals("OPEN_GALLERY", LocalCommandRouter.route("Open gallery")?.intent)
        assertEquals("OPEN_BROWSER", LocalCommandRouter.route("Open browser")?.intent)
        assertEquals("OPEN_DISPLAY_SETTINGS", LocalCommandRouter.route("Set brightness to 50 percent")?.intent)
        assertEquals("FLASHLIGHT_ON", LocalCommandRouter.route("Turn on flashlight")?.intent)
        val sms = LocalCommandRouter.route("Message Mom that I will reach late")
        assertEquals("COMPOSE_SMS", sms?.intent)
        assertEquals("Mom", sms?.target)
        assertEquals("I will reach late", sms?.query)
    }

    @Test fun pageGesturesAndNamedTapUseExactIntents() {
        assertEquals("UI_SCROLL_DOWN", LocalCommandRouter.route("scroll down")?.intent)
        assertEquals("UI_SCROLL_UP", LocalCommandRouter.route("scroll back")?.intent)
        assertEquals("UI_SWIPE_LEFT", LocalCommandRouter.route("swipe left")?.intent)
        assertEquals("UI_SWIPE_RIGHT", LocalCommandRouter.route("swipe right")?.intent)
        assertEquals("UI_SWIPE_UP", LocalCommandRouter.route("swipe up")?.intent)
        assertEquals("UI_SWIPE_DOWN", LocalCommandRouter.route("swipe down")?.intent)
        assertEquals("UI_SWIPE_LEFT", LocalCommandRouter.route("swipe to the left")?.intent)
        assertEquals("UI_SWIPE_RIGHT", LocalCommandRouter.route("slide the screen to the right")?.intent)
        assertEquals("UI_SWIPE_LEFT", LocalCommandRouter.route("बाएं स्वाइप करो")?.intent)
        assertEquals("UI_SWIPE_RIGHT", LocalCommandRouter.route("right swipe karo")?.intent)
        val tap = LocalCommandRouter.route("tap on the Login button")
        assertEquals("UI_ACTIVATE", tap?.intent)
        assertEquals("login button", tap?.target)
        assertEquals("UI_REQUEST_SEND", LocalCommandRouter.route("tap on Send")?.intent)
        assertEquals("UI_REQUEST_SEND", LocalCommandRouter.route("send the message")?.intent)
        assertEquals(
            listOf("OPEN_APP", "UI_SWIPE_LEFT"),
            LocalCommandRouter.routeSequence("Open Instagram and swipe left")?.map { it.intent },
        )
        assertEquals(
            listOf("OPEN_APP", "UI_ACTIVATE"),
            LocalCommandRouter.routeSequence("Open WhatsApp and tap on Search")?.map { it.intent },
        )
    }

    @Test fun dictatedMessageKeepsPunctuation() {
        val action = LocalCommandRouter.route("Type Hi, how are you?")
        assertEquals("UI_TYPE_TEXT", action?.intent)
        assertEquals("Hi, how are you?", action?.query)
        val reply = LocalCommandRouter.route("Send a message saying Hi, how are you?")
        assertEquals("UI_TYPE_TEXT", reply?.intent)
        assertEquals("Hi, how are you?", reply?.query)
        assertEquals("UI_REQUEST_SEND", LocalCommandRouter.route("send a message")?.intent)
        assertEquals("UI_REQUEST_SEND", LocalCommandRouter.route("confirm send")?.intent)
        assertEquals("CALL_CONTACT", LocalCommandRouter.route("make a call to Mom")?.intent)
        assertEquals("mom", LocalCommandRouter.route("make a call to Mom")?.target)
    }
}
