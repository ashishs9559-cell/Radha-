package com.example

import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.control.ScreenCommand
import com.example.control.ScreenCommandParser
import com.example.voice.WakeWordMatcher
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun `wake word matcher detects Hey AI and Hey Radha variants accurately`() {
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey AI"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey A.I."))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey A I"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("हे एआई"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey Radha"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("हे राधा"))

        assertEquals(
            "YouTube kholo",
            WakeWordMatcher.extractCommandAfterWakeWord("Hey AI YouTube kholo")
        )
        assertEquals(
            "aaj ka mausam kaisa hai",
            WakeWordMatcher.extractCommandAfterWakeWord("Okay AI, aaj ka mausam kaisa hai?")
        )
        assertEquals(
            "flashlight on karo",
            WakeWordMatcher.extractCommandAfterWakeWord("Hey Radha flashlight on karo")
        )
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hello Radha"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("अरे राधा"))
        assertEquals(
            "WhatsApp kholo",
            WakeWordMatcher.extractCommandAfterWakeWord("Okay Radha WhatsApp kholo")
        )

        // Ensure partial words like 'aim' or bare 'Hey I' do not false-trigger
        assertNull(WakeWordMatcher.extractCommandAfterWakeWord("Hey aim high"))
        assertNull(WakeWordMatcher.extractCommandAfterWakeWord("Hey I want to go home"))
    }

    @Test
    fun `app control parser strips Hey AI prefix cleanly`() {
        assertEquals(
            AppControlCommand.OpenApp("YouTube"),
            AppControlParser.parseCommand("Hey AI YouTube kholo")
        )
        assertEquals(
            AppControlCommand.FlashlightControl(true),
            AppControlParser.parseCommand("Hey AI flashlight on karo")
        )
    }

    @Test
    fun `screen command parser parses multi-step YouTube and accessibility navigation commands`() {
        assertEquals(
            ScreenCommand.OpenAndSearchPlay(
                appName = "YouTube",
                query = "latest songs",
                autoPlayFirst = true
            ),
            ScreenCommandParser.parseCommand("Radha YouTube kholo aur latest songs search karke chalao")
        )
        assertEquals(
            ScreenCommand.OpenAndSearchPlay(
                appName = "YouTube",
                query = "Arijit Singh hits",
                autoPlayFirst = true
            ),
            ScreenCommandParser.parseCommand("Play Arijit Singh hits on YouTube")
        )
        assertEquals(
            ScreenCommand.Scroll(up = false),
            ScreenCommandParser.parseCommand("Scroll down")
        )
        assertEquals(
            ScreenCommand.Scroll(up = true),
            ScreenCommandParser.parseCommand("Scroll up")
        )
        assertEquals(
            ScreenCommand.NavigateBack,
            ScreenCommandParser.parseCommand("Back jao")
        )
        assertEquals(
            ScreenCommand.TapTarget("Search"),
            ScreenCommandParser.parseCommand("Tap Search")
        )
        assertEquals(
            ScreenCommand.EnterText("Hindi songs", submit = false),
            ScreenCommandParser.parseCommand("Type Hindi songs")
        )
        assertEquals(
            ScreenCommand.DescribeScreen,
            ScreenCommandParser.parseCommand("Screen par kya hai")
        )
        assertNull(ScreenCommandParser.parseCommand("Namaste Radha kaise ho"))
    }

    @Test
    fun `user mood entries include expected labels and taglines`() {
        val moods = com.example.data.UserMood.entries
        assertEquals(4, moods.size)
        assertEquals("Happy", com.example.data.UserMood.HAPPY.label)
        assertEquals("Keep Smiling", com.example.data.UserMood.HAPPY.tagline)
        assertEquals("Focused", com.example.data.UserMood.FOCUSED.label)
    }

    @Test
    fun `live weather parser extracts real OpenMeteo temperature, condition, and city`() {
        val sampleJson = """
            {
              "current": {
                "temperature_2m": 26.4,
                "relative_humidity_2m": 48,
                "is_day": 1,
                "weather_code": 2,
                "wind_speed_10m": 11.2
              }
            }
        """.trimIndent()
        val parsed = com.example.data.OpenMeteoWeatherService.parseOpenMeteoResponse(
            jsonText = sampleJson,
            locationLabel = "Delhi, India"
        )
        org.junit.Assert.assertNotNull(parsed)
        assertEquals(26.4, parsed!!.temperatureCelsius, 0.01)
        assertEquals("Partly Cloudy", parsed.conditionLabel)
        assertEquals("Delhi, India", parsed.locationLabel)
        assertEquals(48, parsed.humidityPercent)
        assertEquals(true, parsed.isDay)
        assertEquals("Rainy", com.example.data.OpenMeteoWeatherService.wmoCodeToCondition(63))
    }

    @Test
    fun `resolveAiMood dynamically reflects RADHA AI live state`() {
        val listening = com.example.data.resolveAiMood(orbState = com.example.data.OrbState.LISTENING)
        assertEquals("Attentive", listening.label)
        assertEquals(com.example.data.AiMoodTone.ATTENTIVE, listening.tone)

        val thinking = com.example.data.resolveAiMood(orbState = com.example.data.OrbState.THINKING)
        assertEquals("Curious", thinking.label)

        val speaking = com.example.data.resolveAiMood(orbState = com.example.data.OrbState.SPEAKING)
        assertEquals("Expressive", speaking.label)

        val error = com.example.data.resolveAiMood(orbState = com.example.data.OrbState.ERROR)
        assertEquals("Concerned", error.label)

        val onCall = com.example.data.resolveAiMood(
            orbState = com.example.data.OrbState.SPEAKING,
            liveCallState = com.example.data.LiveCallState(phase = com.example.data.LiveCallPhase.ACTIVE_SPEAKING_REPLY)
        )
        assertEquals("On Duty", onCall.label)

        val idleCheerful = com.example.data.resolveAiMood(
            orbState = com.example.data.OrbState.IDLE,
            voicePersona = com.example.data.VoicePersona.WARM_SWEET,
            userMood = com.example.data.UserMood.HAPPY,
            isWakeWordListening = true
        )
        assertEquals("Cheerful", idleCheerful.label)
        assertEquals("Always Listening", idleCheerful.tagline)
    }

    @Test
    fun `default user settings enable natural human AI voice and crisp cadence`() {
        val defaults = com.example.data.UserSettings()
        assertEquals(true, defaults.humanAiVoiceEnabled)
        assertEquals(true, defaults.autoSpeak)
        assertEquals(true, defaults.femaleVoicePreferred)
        assertEquals(1.02f, defaults.speechRate, 0.001f)
        assertEquals(1.02f, defaults.speechPitch, 0.001f)
    }
}
