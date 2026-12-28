package com.akshat.jarvis

import com.akshat.jarvis.tools.ToolRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ToolRegistryParsingTest {
    @Test fun alarmTimesConvertToTwentyFourHourClock() {
        assertEquals(7 to 30, ToolRegistry.parseAlarmTime("7:30 AM"))
        assertEquals(19 to 0, ToolRegistry.parseAlarmTime("7 pm"))
        assertEquals(0 to 0, ToolRegistry.parseAlarmTime("12 AM"))
        assertEquals(12 to 0, ToolRegistry.parseAlarmTime("12 PM"))
        assertNull(ToolRegistry.parseAlarmTime("25:99"))
        assertNull(ToolRegistry.parseAlarmTime("13 PM"))
    }

    @Test fun timerDurationsAreBounded() {
        assertEquals(300, ToolRegistry.parseTimerSeconds("5 minutes"))
        assertEquals(3600, ToolRegistry.parseTimerSeconds("1 hour"))
        assertNull(ToolRegistry.parseTimerSeconds("0 minutes"))
        assertNull(ToolRegistry.parseTimerSeconds("999 hours"))
    }
}
