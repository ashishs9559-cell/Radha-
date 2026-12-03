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
    fun `default user settings enable natural human AI voice and sweet light cadence`() {
        val defaults = com.example.data.UserSettings()
        assertEquals(true, defaults.humanAiVoiceEnabled)
        assertEquals(true, defaults.autoSpeak)
        assertEquals(true, defaults.femaleVoicePreferred)
        assertEquals("Leda", defaults.voicePersona.geminiVoiceName)
        assertEquals(1.06f, defaults.speechRate, 0.001f)
        assertEquals(1.07f, defaults.speechPitch, 0.001f)
    }

    @Test
    fun `resolveGreetingForHour updates dynamically across Morning, Afternoon, Evening, and Night`() {
        assertEquals("Good Morning", com.example.ui.components.resolveGreetingForHour(6))
        assertEquals("Good Morning", com.example.ui.components.resolveGreetingForHour(11))
        assertEquals("Good Afternoon", com.example.ui.components.resolveGreetingForHour(13))
        assertEquals("Good Evening", com.example.ui.components.resolveGreetingForHour(18))
        assertEquals("Good Night", com.example.ui.components.resolveGreetingForHour(22))
        assertEquals("Good Night", com.example.ui.components.resolveGreetingForHour(1))
    }

    @Test
    fun `reminder time parser parses relative, Hindi clock, and directive specs accurately`() {
        val tz = java.util.TimeZone.getTimeZone("Asia/Kolkata")
        val baseCal = java.util.Calendar.getInstance(tz).apply {
            set(2026, java.util.Calendar.MAY, 10, 14, 0, 0)
            set(java.util.Calendar.MILLISECOND, 0)
        }
        val now = baseCal.timeInMillis

        val tenMinLater = com.example.control.ReminderTimeParser.extractReminderFromNaturalText(
            rawText = "10 min baad paani pina yaad dila dena",
            nowMillis = now,
            timeZone = tz
        )
        org.junit.Assert.assertNotNull(tenMinLater)
        assertEquals(now + 10 * 60_000L, tenMinLater!!.first)
        org.junit.Assert.assertTrue(tenMinLater.second.contains("Paani", ignoreCase = true))

        val eveningGym = com.example.control.ReminderTimeParser.extractReminderFromNaturalText(
            rawText = "Shaam 6 baje gym jana yaad dila dena",
            nowMillis = now,
            timeZone = tz
        )
        org.junit.Assert.assertNotNull(eveningGym)
        val gymCal = java.util.Calendar.getInstance(tz).apply { timeInMillis = eveningGym!!.first }
        assertEquals(18, gymCal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(0, gymCal.get(java.util.Calendar.MINUTE))
        assertEquals(10, gymCal.get(java.util.Calendar.DAY_OF_MONTH))

        val tomorrowMorning = com.example.control.ReminderTimeParser.extractReminderFromNaturalText(
            rawText = "Kal subah 8 baje dawai lena remind me",
            nowMillis = now,
            timeZone = tz
        )
        org.junit.Assert.assertNotNull(tomorrowMorning)
        val medCal = java.util.Calendar.getInstance(tz).apply { timeInMillis = tomorrowMorning!!.first }
        assertEquals(8, medCal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(11, medCal.get(java.util.Calendar.DAY_OF_MONTH))

        val directiveRelative = com.example.control.ReminderTimeParser.parseDirectiveTime("+15m", nowMillis = now, timeZone = tz)
        assertEquals(now + 15 * 60_000L, directiveRelative)

        val directiveIso = com.example.control.ReminderTimeParser.parseDirectiveTime("2026-05-10 19:30", nowMillis = now, timeZone = tz)
        val isoCal = java.util.Calendar.getInstance(tz).apply { timeInMillis = directiveIso!! }
        assertEquals(19, isoCal.get(java.util.Calendar.HOUR_OF_DAY))
        assertEquals(30, isoCal.get(java.util.Calendar.MINUTE))

        assertNull(com.example.control.ReminderTimeParser.extractReminderFromNaturalText("Save my WiFi password 1234", nowMillis = now, timeZone = tz))
    }

    @Test
    fun `vad frame analyzer ignores DC bias and low-frequency hum while detecting voice-band speech`() {
        // Constant DC offset (+1200) should produce 0 AC RMS and never trigger speech
        val dcBiasFrame = ShortArray(640) { 1200 }
        val dcStats = com.example.voice.VadFrameAnalyzer.analyze(dcBiasFrame, dcBiasFrame.size)
        assertEquals(0.0, dcStats.acRms, 0.01)
        org.junit.Assert.assertFalse(com.example.voice.VadFrameAnalyzer.isVoiceBandEnergy(dcStats, 820.0))

        // 50Hz electrical hum (2 cycles in 40ms -> 4 zero crossings) should be rejected by voice ZCR gate
        val humFrame = ShortArray(640) { i ->
            (1500.0 * kotlin.math.sin(2.0 * Math.PI * 50.0 * i / 16_000.0)).toInt().toShort()
        }
        val humStats = com.example.voice.VadFrameAnalyzer.analyze(humFrame, humFrame.size)
        org.junit.Assert.assertFalse(com.example.voice.VadFrameAnalyzer.isVoiceBandEnergy(humStats, 820.0))

        // Speech-band 400Hz signal (~32 zero crossings in 40ms) with strong amplitude should pass cleanly
        val speechFrame = ShortArray(640) { i ->
            (1600.0 * kotlin.math.sin(2.0 * Math.PI * 400.0 * i / 16_000.0)).toInt().toShort()
        }
        val speechStats = com.example.voice.VadFrameAnalyzer.analyze(speechFrame, speechFrame.size)
        org.junit.Assert.assertTrue(com.example.voice.VadFrameAnalyzer.isVoiceBandEnergy(speechStats, 820.0))
    }
}
