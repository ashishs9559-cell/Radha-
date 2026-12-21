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
            locationLabel = "Prayagraj, Uttar Pradesh",
            isFromDeviceLocation = true
        )
        org.junit.Assert.assertNotNull(parsed)
        assertEquals(26.4, parsed!!.temperatureCelsius, 0.01)
        assertEquals("Partly Cloudy", parsed.conditionLabel)
        assertEquals("Prayagraj, Uttar Pradesh", parsed.locationLabel)
        assertEquals(48, parsed.humidityPercent)
        assertEquals(true, parsed.isDay)
        assertEquals(true, parsed.isFromDeviceLocation)
        assertEquals("Rainy", com.example.data.OpenMeteoWeatherService.wmoCodeToCondition(63))

        val reverseJson = """
            {
              "city": "Prayagraj",
              "principalSubdivision": "Uttar Pradesh",
              "countryName": "India"
            }
        """.trimIndent()
        assertEquals(
            "Prayagraj, Uttar Pradesh",
            com.example.data.OpenMeteoWeatherService.parseBigDataCloudReverseResponse(reverseJson)
        )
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

    @Test
    fun `understanding engine detects emotion, asks clarification for Prayagraj reminder, and resolves follow-up time`() {
        val engine = com.example.ai.brain.UnderstandingEngine()

        val firstTurn = engine.understand(
            rawInput = "Radha, kal subah mujhe Prayagraj jaane ki yaad dilana",
            preferredLanguage = com.example.data.AssistantLanguage.AUTO,
            recentHistory = emptyList(),
            pendingDraft = null
        )
        assertEquals(com.example.ai.brain.BrainIntent.CLARIFICATION_NEEDED, firstTurn.intent)
        org.junit.Assert.assertNotNull(firstTurn.clarificationPrompt)
        org.junit.Assert.assertNotNull(firstTurn.pendingReminderDraft)
        org.junit.Assert.assertTrue(firstTurn.pendingReminderDraft!!.topic.contains("Prayagraj", ignoreCase = true))

        val followUpTurn = engine.understand(
            rawInput = "7 baje",
            preferredLanguage = com.example.data.AssistantLanguage.AUTO,
            recentHistory = emptyList(),
            pendingDraft = firstTurn.pendingReminderDraft
        )
        assertEquals(com.example.ai.brain.BrainIntent.REMINDER, followUpTurn.intent)
        org.junit.Assert.assertTrue(followUpTurn.isFollowUp)
        org.junit.Assert.assertNotNull(followUpTurn.explicitReminder)
        org.junit.Assert.assertTrue(followUpTurn.explicitReminder!!.second.contains("Prayagraj", ignoreCase = true))

        val stressedTurn = engine.understand(
            rawInput = "Aaj bahut tension aur stress ho raha hai",
            preferredLanguage = com.example.data.AssistantLanguage.AUTO,
            recentHistory = emptyList(),
            pendingDraft = null
        )
        assertEquals(com.example.ai.brain.DetectedUserEmotion.STRESSED_ANXIOUS, stressedTurn.emotion)
    }

    @Test
    fun `command registry resolves battery, navigation, SMS draft, and delegated media commands`() {
        assertEquals(
            com.example.commands.RegisteredCommand.BatteryStatus,
            com.example.commands.CommandRegistry.resolveCommand("Phone ki battery kitni hai?")
        )
        assertEquals(
            com.example.commands.RegisteredCommand.BatteryStatus,
            com.example.commands.CommandRegistry.resolveCommand("battery kitni hai")
        )
        val nav = com.example.commands.CommandRegistry.resolveCommand("Navigate to Prayagraj Junction")
        org.junit.Assert.assertTrue(nav is com.example.commands.RegisteredCommand.NavigateToPlace)
        assertEquals("Prayagraj Junction", (nav as com.example.commands.RegisteredCommand.NavigateToPlace).destination)

        val sms = com.example.commands.CommandRegistry.resolveCommand("Send SMS to 9876543210 saying I will reach in 10 mins")
        org.junit.Assert.assertTrue(sms is com.example.commands.RegisteredCommand.PrepareMessage)
        assertEquals("9876543210", (sms as com.example.commands.RegisteredCommand.PrepareMessage).recipientHint)

        assertEquals(
            com.example.commands.RegisteredCommand.DelegatedAppOrScreenControl,
            com.example.commands.CommandRegistry.resolveCommand("Play latest songs on YouTube")
        )
    }

    @Test
    fun `voice session manager enforces state machine transitions and tts echo cooldown`() {
        val manager = com.example.voice.VoiceSessionManager(audioFocusManager = null)
        assertEquals(com.example.voice.VoiceSessionPhase.IDLE, manager.sessionState.value.phase)

        manager.enterWakeWordListening()
        assertEquals(com.example.voice.VoiceSessionPhase.WAKE_WORD_LISTENING, manager.sessionState.value.phase)
        org.junit.Assert.assertFalse(manager.shouldWakeWordPause())

        manager.enterRecording(owner = "FOREGROUND_VOICE", armContinuousFollowUp = true)
        assertEquals(com.example.voice.VoiceSessionPhase.RECORDING, manager.sessionState.value.phase)
        org.junit.Assert.assertTrue(manager.shouldWakeWordPause())

        manager.enterProcessing()
        assertEquals(com.example.voice.VoiceSessionPhase.PROCESSING, manager.sessionState.value.phase)

        manager.enterSpeaking()
        assertEquals(com.example.voice.VoiceSessionPhase.SPEAKING, manager.sessionState.value.phase)

        manager.onSpeakingFinished(nowElapsedMs = 10_000L)
        org.junit.Assert.assertTrue(manager.isWithinTtsEchoCooldown(nowElapsedMs = 10_200L))
        org.junit.Assert.assertFalse(manager.isWithinTtsEchoCooldown(nowElapsedMs = 10_600L))

        manager.endConversationSession(keepWakeArmed = true)
        assertEquals(com.example.voice.VoiceSessionPhase.WAKE_WORD_LISTENING, manager.sessionState.value.phase)
        org.junit.Assert.assertFalse(manager.sessionState.value.continuousConversationArmed)
    }

    @Test
    fun `provider manager falls back to offline provider on host failure and surfaces non-transport errors`() {
        kotlinx.coroutines.runBlocking {
            val offlineHostProvider = object : com.example.ai.providers.AIProvider {
                override val providerId: String = "mock_online"
                override val isOnlineRequired: Boolean = true
                override fun isAvailable(): Boolean = true
                override fun streamReply(request: com.example.ai.providers.AIRequest): kotlinx.coroutines.flow.Flow<String> =
                    kotlinx.coroutines.flow.flow {
                        throw java.net.UnknownHostException("Unable to resolve host")
                    }
            }
            val pmFallback = com.example.ai.providers.ProviderManager(
                context = null,
                primaryProvider = offlineHostProvider,
                offlineProvider = com.example.ai.providers.OfflineAIProvider(null)
            )
            var collected: com.example.ai.providers.ProviderStreamEvent? = null
            pmFallback.streamWithFallback(
                com.example.ai.providers.AIRequest(
                    userMessage = "Abhi time kya hai?",
                    history = emptyList(),
                    preferredLanguage = com.example.data.AssistantLanguage.HINDI,
                    ownerName = "Ashish",
                    memories = emptyList(),
                    liveContext = "",
                    brainGuidance = ""
                )
            ).collect { collected = it }
            val result = requireNotNull(collected)
            org.junit.Assert.assertTrue(result.isOfflineFallback)
            assertEquals("radha_offline_local", result.providerId)
            org.junit.Assert.assertTrue(result.accumulatedText.contains("Ashish"))

            val nonTransportProvider = object : com.example.ai.providers.AIProvider {
                override val providerId: String = "mock_auth_fail"
                override val isOnlineRequired: Boolean = true
                override fun isAvailable(): Boolean = true
                override fun streamReply(request: com.example.ai.providers.AIRequest): kotlinx.coroutines.flow.Flow<String> =
                    kotlinx.coroutines.flow.flow {
                        throw IllegalStateException("Network unavailable")
                    }
            }
            val pmStrict = com.example.ai.providers.ProviderManager(
                context = null,
                primaryProvider = nonTransportProvider
            )
            var thrown: Throwable? = null
            try {
                pmStrict.streamWithFallback(
                    com.example.ai.providers.AIRequest(
                        userMessage = "Hello",
                        history = emptyList(),
                        preferredLanguage = com.example.data.AssistantLanguage.ENGLISH,
                        ownerName = "Ashish",
                        memories = emptyList(),
                        liveContext = "",
                        brainGuidance = ""
                    )
                ).collect { }
            } catch (e: Throwable) {
                thrown = e
            }
            org.junit.Assert.assertTrue(thrown is IllegalStateException)
        }
    }

    @Test
    fun `radha brain enforces safety confirmation and handles multi-turn clarification cleanly`() {
        kotlinx.coroutines.runBlocking {
            var providerCalls = 0
            val fakeProvider = object : com.example.ai.providers.AIProvider {
                override val providerId: String = "fake_gemini"
                override val isOnlineRequired: Boolean = true
                override fun isAvailable(): Boolean = true
                override fun streamReply(request: com.example.ai.providers.AIRequest): kotlinx.coroutines.flow.Flow<String> =
                    kotlinx.coroutines.flow.flow {
                        providerCalls++
                        emit("जी ${request.ownerName}, सब ठीक है!")
                    }
            }
            val brain = com.example.ai.brain.RadhaBrain(
                providerManager = com.example.ai.providers.ProviderManager(
                    context = null,
                    primaryProvider = fakeProvider
                )
            )

            // 1. Sensitive payment triggers safety gate without calling AI provider
            val safetyEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn(
                rawInput = "Pay 500 via UPI to Ramesh",
                history = emptyList(),
                preferredLanguage = com.example.data.AssistantLanguage.HINDI,
                ownerName = "Ashish"
            ).collect { safetyEvents.add(it) }
            assertEquals(0, providerCalls)
            assertEquals(1, safetyEvents.size)
            org.junit.Assert.assertTrue(safetyEvents.first() is com.example.ai.brain.BrainOutputEvent.RequireSecurityConfirmation)

            // 2. Ambiguous reminder triggers local clarification and saves pending draft in ContextManager
            val clarifyEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn(
                rawInput = "Radha, kal subah mujhe Prayagraj jaane ki yaad dilana",
                history = emptyList(),
                preferredLanguage = com.example.data.AssistantLanguage.HINDI,
                ownerName = "Ashish"
            ).collect { clarifyEvents.add(it) }
            assertEquals(0, providerCalls)
            val reply = clarifyEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().firstOrNull()
            org.junit.Assert.assertNotNull(reply)
            org.junit.Assert.assertTrue(reply!!.shouldContinueListening)
            org.junit.Assert.assertNotNull(brain.contextManager.pendingReminderDraft)

            // 3. Normal conversational question flows cleanly to provider
            val chatEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn(
                rawInput = "Kya haal hai Radha?",
                history = emptyList(),
                preferredLanguage = com.example.data.AssistantLanguage.HINDI,
                ownerName = "Ashish"
            ).collect { chatEvents.add(it) }
            assertEquals(1, providerCalls)
            val finalReply = chatEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().first()
            assertEquals("जी Ashish, सब ठीक है!", finalReply.text)
            assertEquals("fake_gemini", finalReply.providerId)
        }
    }

    @Test
    fun `app and screen parsers support full Hindi English and Hinglish launcher voice control`() {
        // All Apps Drawer commands
        assertEquals(AppControlCommand.OpenAllApps, AppControlParser.parseCommand("Open all apps"))
        assertEquals(AppControlCommand.OpenAllApps, AppControlParser.parseCommand("saare apps dikhao"))
        assertEquals(AppControlCommand.OpenAllApps, AppControlParser.parseCommand("सभी ऐप दिखाओ"))

        // Expanded settings
        assertEquals(AppControlCommand.OpenSettings("hotspot"), AppControlParser.parseCommand("Hotspot kholo"))
        assertEquals(AppControlCommand.OpenSettings("airplane"), AppControlParser.parseCommand("Open flight mode"))
        assertEquals(AppControlCommand.OpenSettings("mobile_data"), AppControlParser.parseCommand("mobile data khol do"))
        assertEquals(AppControlCommand.OpenSettings("battery"), AppControlParser.parseCommand("बैटरी सेटिंग्स खोलो"))
        assertEquals(AppControlCommand.OpenSettings("home"), AppControlParser.parseCommand("Open default launcher"))

        // Media controls
        assertEquals(
            AppControlCommand.MediaControl(com.example.control.MediaControlAction.NEXT),
            AppControlParser.parseCommand("Agla gaana chalao")
        )
        assertEquals(
            AppControlCommand.MediaControl(com.example.control.MediaControlAction.PREVIOUS),
            AppControlParser.parseCommand("Previous song")
        )
        assertEquals(
            AppControlCommand.MediaControl(com.example.control.MediaControlAction.PAUSE),
            AppControlParser.parseCommand("गाना रोको")
        )
        assertEquals(
            AppControlCommand.MediaControl(com.example.control.MediaControlAction.PLAY_PAUSE),
            AppControlParser.parseCommand("Resume music")
        )

        // Global accessibility device controls
        assertEquals(ScreenCommand.OpenRecents, ScreenCommandParser.parseCommand("Recent apps kholo"))
        assertEquals(ScreenCommand.OpenNotifications, ScreenCommandParser.parseCommand("Notification panel dikhao"))
        assertEquals(ScreenCommand.OpenQuickSettings, ScreenCommandParser.parseCommand("Open quick settings"))
        assertEquals(ScreenCommand.LockScreen, ScreenCommandParser.parseCommand("फोन लॉक करो"))
        assertEquals(ScreenCommand.TakeScreenshot, ScreenCommandParser.parseCommand("Screenshot lo"))
        assertEquals(ScreenCommand.ToggleSplitScreen, ScreenCommandParser.parseCommand("Split screen on"))
    }

    @Test
    fun `installed apps filter sorts prefix matches first and finds best voice launch match`() {
        val sampleApps = listOf(
            com.example.control.InstalledAppInfo("My Calendar", "com.my.calendar", "MainActivity"),
            com.example.control.InstalledAppInfo("Camera", "com.android.camera", "CameraActivity"),
            com.example.control.InstalledAppInfo("Calculator", "com.android.calc", "CalcActivity"),
            com.example.control.InstalledAppInfo("WhatsApp", "com.whatsapp", "HomeActivity")
        )
        val filteredCal = com.example.control.InstalledAppsFilter.filter(sampleApps, "cal")
        assertEquals(listOf("Calculator", "My Calendar"), filteredCal.map { it.label })

        val bestExact = com.example.control.InstalledAppsFilter.findBestMatch(sampleApps, "camera")
        assertEquals("com.android.camera", bestExact?.packageName)

        val bestContains = com.example.control.InstalledAppsFilter.findBestMatch(sampleApps, "whats")
        assertEquals("com.whatsapp", bestContains?.packageName)
    }

    @Test
    fun `local instant brain solves math, weather, identity, and Hinglish memory saves without cloud calls`() {
        kotlinx.coroutines.runBlocking {
            var providerCalls = 0
            val countingProvider = object : com.example.ai.providers.AIProvider {
                override val providerId: String = "counting_cloud"
                override val isOnlineRequired: Boolean = true
                override fun isAvailable(): Boolean = true
                override fun streamReply(request: com.example.ai.providers.AIRequest): kotlinx.coroutines.flow.Flow<String> =
                    kotlinx.coroutines.flow.flow {
                        providerCalls++
                        emit("cloud")
                    }
            }
            val brain = com.example.ai.brain.RadhaBrain(
                providerManager = com.example.ai.providers.ProviderManager(
                    context = null,
                    primaryProvider = countingProvider
                )
            )

            // 1. Quick math + Hinglish wording
            val mathEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn("25 x 4 kitna hota hai?", emptyList(), com.example.data.AssistantLanguage.AUTO, "Ashish")
                .collect { mathEvents.add(it) }
            val mathReply = mathEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().single()
            assertEquals("radha_brain_local", mathReply.providerId)
            org.junit.Assert.assertTrue(mathReply.text.contains("100"))

            // 2. Percentage math
            val pctResult = com.example.ai.brain.LocalInstantBrain.solveQuickMath("20% of 500")
            assertEquals("100", pctResult?.second)

            // 3. Cached live weather resolves locally
            val weatherState = com.example.data.WeatherUiState.Ready(
                com.example.data.LiveWeatherInfo(
                    temperatureCelsius = 28.4,
                    conditionLabel = "Clear",
                    weatherCode = 0,
                    locationLabel = "Prayagraj"
                )
            )
            val weatherEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn(
                rawInput = "Aaj mausam kaisa hai?",
                history = emptyList(),
                preferredLanguage = com.example.data.AssistantLanguage.AUTO,
                ownerName = "Ashish",
                weatherState = weatherState
            ).collect { weatherEvents.add(it) }
            val weatherReply = weatherEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().single()
            assertEquals("radha_brain_local", weatherReply.providerId)
            org.junit.Assert.assertTrue(weatherReply.text.contains("28"))
            org.junit.Assert.assertTrue(weatherReply.text.contains("Prayagraj"))

            // 4. Hinglish explicit memory save resolves locally without cloud call
            val memEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn(
                rawInput = "Yaad rakhna mujhe chai pasand hai",
                history = emptyList(),
                preferredLanguage = com.example.data.AssistantLanguage.AUTO,
                ownerName = "Ashish"
            ).collect { memEvents.add(it) }
            val memReply = memEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().single()
            assertEquals("radha_brain_local", memReply.providerId)
            org.junit.Assert.assertTrue(memReply.statusMessage?.contains("chai pasand hai") == true)

            // 5. Identity resolves locally
            val idEvents = mutableListOf<com.example.ai.brain.BrainOutputEvent>()
            brain.processTurn("Tumhara naam kya hai?", emptyList(), com.example.data.AssistantLanguage.AUTO, "Ashish")
                .collect { idEvents.add(it) }
            val idReply = idEvents.filterIsInstance<com.example.ai.brain.BrainOutputEvent.CompletedReply>().single()
            assertEquals("radha_brain_local", idReply.providerId)

            assertEquals(0, providerCalls)
        }
    }

    @Test
    fun `stop voice phrase matcher handles Hindi Hinglish English stop commands without hijacking media stop`() {
        val shouldStop = listOf(
            "Stop",
            "stop radha",
            "Radha stop",
            "Hey Radha stop",
            "Hey AI stop",
            "Stop listening",
            "voice off",
            "off ho jao",
            "band karo",
            "band ho jao",
            "ruko",
            "ruk jao",
            "chup ho jao",
            "so jao",
            "bas karo",
            "bye",
            "स्टॉप",
            "बंद हो जाओ",
            "रुक जाओ"
        )
        shouldStop.forEach { phrase ->
            org.junit.Assert.assertTrue(
                "Expected stop phrase to match: $phrase",
                com.example.ai.brain.UnderstandingEngine.isStopVoicePhrase(phrase)
            )
        }

        val shouldNotStop = listOf(
            "Stop music",
            "music band karo",
            "gaana roko",
            "alarm band karo",
            "stop timer",
            "torch band karo",
            "wifi off",
            "what time is it"
        )
        shouldNotStop.forEach { phrase ->
            org.junit.Assert.assertFalse(
                "Expected media/device command NOT to stop RADHA: $phrase",
                com.example.ai.brain.UnderstandingEngine.isStopVoicePhrase(phrase)
            )
        }
    }
}
