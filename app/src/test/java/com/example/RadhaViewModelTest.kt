package com.example

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.ai.RadhaAiService
import com.example.control.AndroidAppController
import com.example.control.AppControlCommand
import com.example.control.AppControlParser
import com.example.control.VolumeDirection
import com.example.data.AssistantLanguage
import com.example.security.SecurityConfirmationGuard
import com.example.security.SensitiveActionCategory
import com.example.data.ChatMessage
import com.example.data.ChatRepository
import com.example.data.MemoryCategory
import com.example.data.MemoryRepository
import com.example.data.PersonalMemory
import com.example.data.RadhaDatabase
import com.example.data.RadhaDefaults
import com.example.data.SettingsRepository
import com.example.data.VoicePersona
import com.example.ui.RadhaViewModel
import com.example.ui.screens.RadhaScreen
import com.example.ui.theme.RadhaTheme
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
import com.example.voice.WakeWordMatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], qualifiers = "w411dp-h891dp-xhdpi")
class RadhaViewModelTest {

    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var context: Context
    private lateinit var database: RadhaDatabase
    private lateinit var chatRepository: ChatRepository
    private lateinit var memoryRepository: MemoryRepository
    private lateinit var settingsRepository: SettingsRepository
    private lateinit var voiceInputManager: VoiceInputManager
    private lateinit var ttsManager: TextToSpeechManager
    private lateinit var appController: AndroidAppController

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        database = Room.inMemoryDatabaseBuilder(context, RadhaDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        chatRepository = ChatRepository(database.chatDao())
        memoryRepository = MemoryRepository(database.memoryDao())
        settingsRepository = SettingsRepository(context)
        voiceInputManager = VoiceInputManager(context)
        ttsManager = TextToSpeechManager(context)
        appController = AndroidAppController(context)
    }

    @After
    fun tearDown() {
        voiceInputManager.release()
        ttsManager.release()
        database.close()
    }

    private fun defaultFakeAiService(
        replyText: String = "नमस्ते Ashish! मैं आपकी मदद के लिए तैयार हूँ।"
    ): RadhaAiService = object : RadhaAiService {
        override fun streamReply(
            history: List<ChatMessage>,
            userMessage: String,
            preferredLanguage: AssistantLanguage,
            ownerName: String,
            memories: List<PersonalMemory>
        ): Flow<String> = flow {
            emit("नमस्ते! ")
            emit(replyText)
        }
    }

    @Test
    fun `repository seeds greeting and persists conversation locally`() {
        runBlocking {
            val sessionId = chatRepository.ensureInitialSession()
            val initialMessages = chatRepository.observeMessages(sessionId).first()
            assertEquals(1, initialMessages.size)
            assertEquals(RadhaDefaults.GREETING_HI, initialMessages.first().text)

            chatRepository.addUserMessage(sessionId, "Hello Radha")
            chatRepository.addAssistantMessage(sessionId, "Hi! How can I help you?")

            val updatedMessages = chatRepository.observeMessages(sessionId).first()
            assertEquals(3, updatedMessages.size)
            assertEquals("Hello Radha", updatedMessages[1].text)
            assertTrue(updatedMessages[1].isUser)
            assertEquals("Hi! How can I help you?", updatedMessages[2].text)

            chatRepository.clearSession(sessionId)
            val afterClear = chatRepository.observeMessages(sessionId).first()
            assertEquals(1, afterClear.size)
            assertEquals(RadhaDefaults.GREETING_HI, afterClear.first().text)
        }
    }

    @Test
    fun `screen displays orb greeting and sends message through viewModel`() {
        val fakeAiService = object : RadhaAiService {
            override fun streamReply(
                history: List<ChatMessage>,
                userMessage: String,
                preferredLanguage: AssistantLanguage,
                ownerName: String,
                memories: List<PersonalMemory>
            ): Flow<String> = flow {
                emit("नमस्ते! ")
                emit("नमस्ते $ownerName! मैं आपकी मदद के लिए तैयार हूँ।")
            }
        }

        val viewModel = RadhaViewModel(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            aiService = fakeAiService,
            voiceInputManager = voiceInputManager,
            ttsManager = ttsManager,
            memoryRepository = memoryRepository,
            appController = appController
        )

        composeTestRule.setContent {
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("radha_ai_orb").assertIsDisplayed()
        composeTestRule.onNodeWithText(RadhaDefaults.GREETING_HI).assertIsDisplayed()

        composeTestRule.onNodeWithTag("chat_input_field").performTextInput("Hi Radha")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("send_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.any {
                !it.isUser && it.text.contains("मैं आपकी मदद के लिए तैयार हूँ।")
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Hi Radha").assertIsDisplayed()
        composeTestRule.onNodeWithText("नमस्ते Ashish! मैं आपकी मदद के लिए तैयार हूँ।").assertIsDisplayed()
    }

    @Test
    fun `error state surfaces failure and allows retry`() {
        var shouldFail = true
        val flakyAiService = object : RadhaAiService {
            override fun streamReply(
                history: List<ChatMessage>,
                userMessage: String,
                preferredLanguage: AssistantLanguage,
                ownerName: String,
                memories: List<PersonalMemory>
            ): Flow<String> = flow {
                if (shouldFail) {
                    throw IllegalStateException("Network unavailable")
                }
                emit("Recovered response")
            }
        }

        val viewModel = RadhaViewModel(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            aiService = flakyAiService,
            voiceInputManager = voiceInputManager,
            ttsManager = ttsManager,
            memoryRepository = memoryRepository,
            appController = appController
        )

        composeTestRule.setContent {
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("chat_input_field").performTextInput("Test retry")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("send_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.errorMessage != null && viewModel.uiState.value.canRetryLastPrompt
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("error_banner").assertIsDisplayed()
        composeTestRule.onNodeWithTag("retry_button").assertIsDisplayed()

        shouldFail = false
        composeTestRule.onNodeWithTag("retry_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.any { it.text == "Recovered response" }
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("Recovered response").assertIsDisplayed()
    }

    @Test
    fun `wake word matcher parses Hey RADHA and Hindi wake phrases`() {
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey RADHA"))
        assertEquals("", WakeWordMatcher.extractCommandAfterWakeWord("Hey Radha."))
        assertEquals(
            "YouTube kholo",
            WakeWordMatcher.extractCommandAfterWakeWord("Hey Radha, YouTube kholo.")
        )
        assertEquals(
            "what is the weather today",
            WakeWordMatcher.extractCommandAfterWakeWord("Hey RADHA, what is the weather today")
        )
        assertEquals(
            "आज का मौसम बताओ",
            WakeWordMatcher.extractCommandAfterWakeWord("हे राधा आज का मौसम बताओ")
        )
        assertEquals(null, WakeWordMatcher.extractCommandAfterWakeWord("Hello assistant"))
    }

    @Test
    fun `settings displays Ashish profile, natural female voice, and Hey RADHA wake toggle`() {
        val fakeAiService = defaultFakeAiService()

        val viewModel = RadhaViewModel(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            aiService = fakeAiService,
            voiceInputManager = voiceInputManager,
            ttsManager = ttsManager,
            memoryRepository = memoryRepository,
            appController = appController
        )

        composeTestRule.setContent {
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("wake_word_chip").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_button").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("settings_assistant_name_row").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_owner_input").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_wake_word_switch").assertIsDisplayed()
        composeTestRule.onNodeWithTag("settings_human_ai_voice_switch").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithTag("voice_persona_gentle_soft").performScrollTo().performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.settings.voicePersona == VoicePersona.GENTLE_SOFT
        }
        composeTestRule.onNodeWithTag("settings_female_voice_switch").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun `personal memory persists, deduplicates, captures remember prompts, and renders memory sheet`() {
        runBlocking {
            val id1 = memoryRepository.addMemory("I love masala chai", MemoryCategory.PREFERENCE)
            val idDup = memoryRepository.addMemory("i love masala chai", MemoryCategory.PREFERENCE)
            assertNotNull(id1)
            assertEquals(id1, idDup)

            val stored = memoryRepository.observeMemories().first()
            assertEquals(1, stored.size)
            assertEquals(MemoryCategory.PREFERENCE, stored.first().category)

            memoryRepository.deleteMemory(id1!!)
            assertTrue(memoryRepository.observeMemories().first().isEmpty())
        }

        val capturedMemoriesInPrompt = mutableListOf<PersonalMemory>()
        val spyAiService = object : RadhaAiService {
            override fun streamReply(
                history: List<ChatMessage>,
                userMessage: String,
                preferredLanguage: AssistantLanguage,
                ownerName: String,
                memories: List<PersonalMemory>
            ): Flow<String> = flow {
                capturedMemoriesInPrompt.clear()
                capturedMemoriesInPrompt.addAll(memories)
                emit("Remembered for you, $ownerName!")
            }
        }

        val viewModel = RadhaViewModel(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            aiService = spyAiService,
            voiceInputManager = voiceInputManager,
            ttsManager = ttsManager,
            memoryRepository = memoryRepository,
            appController = appController
        )

        composeTestRule.setContent {
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        // Explicit remember prompt saves to Personal Memory and injects into AI context
        composeTestRule.onNodeWithTag("chat_input_field").performTextInput("Remember that I love masala chai")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("send_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.memories.any { it.content.contains("masala chai") }
        }
        assertTrue(capturedMemoriesInPrompt.any { it.content.contains("masala chai") })

        // Open Memory sheet and add another memory from UI
        composeTestRule.onNodeWithTag("memory_chip").performClick()
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("memory_input_field").performTextInput("Office standup at 10 AM")
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("add_memory_button").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.memories.any { it.content == "Office standup at 10 AM" }
        }
        composeTestRule.onNodeWithText("Office standup at 10 AM").assertIsDisplayed()
    }

    @Test
    fun `android app control parser handles English and Hindi commands and opens sheet`() {
        assertEquals(
            AppControlCommand.OpenApp("WhatsApp"),
            AppControlParser.parseCommand("Open WhatsApp")
        )
        assertEquals(
            AppControlCommand.OpenApp("YouTube"),
            AppControlParser.parseCommand("YouTube खोलो")
        )
        assertEquals(
            AppControlCommand.OpenApp("YouTube"),
            AppControlParser.parseCommand("YouTube kholo.")
        )
        assertEquals(
            AppControlCommand.OpenRadhaApp,
            AppControlParser.parseCommand("Open Radha")
        )
        assertEquals(
            AppControlCommand.OpenSettings("wifi"),
            AppControlParser.parseCommand("Open Wi-Fi settings")
        )
        assertEquals(
            AppControlCommand.SetAlarm(7, 30, "RADHA Alarm"),
            AppControlParser.parseCommand("Set alarm for 7:30 AM")
        )
        assertEquals(
            AppControlCommand.SetTimer(300, "RADHA Timer"),
            AppControlParser.parseCommand("Set timer for 5 minutes")
        )
        assertEquals(
            AppControlCommand.DialNumber("9876543210"),
            AppControlParser.parseCommand("Dial 9876543210")
        )
        assertEquals(
            AppControlCommand.WebSearch("Kotlin coroutines"),
            AppControlParser.parseCommand("Search on Google for Kotlin coroutines")
        )
        assertNull(AppControlParser.parseCommand("How are you today?"))

        val viewModel = RadhaViewModel(
            chatRepository = chatRepository,
            settingsRepository = settingsRepository,
            aiService = defaultFakeAiService(),
            voiceInputManager = voiceInputManager,
            ttsManager = ttsManager,
            memoryRepository = memoryRepository,
            appController = appController
        )

        composeTestRule.setContent {
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.messages.isNotEmpty()
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithTag("app_control_chip").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("quick_app_camera").assertIsDisplayed()
        composeTestRule.onNodeWithTag("quick_app_wifi").assertIsDisplayed()

        // Execute a direct app control command from the sheet
        composeTestRule.onNodeWithTag("quick_app_wifi").performClick()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            ShadowLooper.idleMainLooper()
            viewModel.uiState.value.actionStatusMessage != null
        }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithTag("action_status_banner").assertIsDisplayed()
    }

    @Test
    fun `ai retry policy detects high demand spike errors accurately`() {
        assertTrue(
            com.example.ai.AiRetryPolicy.isTransientHighDemandError(
                IllegalStateException(
                    "This model is currently experiencing high demand. Spikes in demand are usually temporary. Please try again later."
                )
            )
        )
        assertTrue(
            com.example.ai.AiRetryPolicy.isTransientHighDemandError(
                RuntimeException("HTTP 503 Service Unavailable", IllegalStateException("Overloaded"))
            )
        )
        assertFalse(
            com.example.ai.AiRetryPolicy.isTransientHighDemandError(
                IllegalStateException("App Check attestation rejected")
            )
        )
    }

    @Test
    fun `phone control parser handles flashlight, volume, instagram, and defers multi-step tasks to screen automation`() {
        assertEquals(
            AppControlCommand.FlashlightControl(true),
            AppControlParser.parseCommand("Radha flashlight on karo.")
        )
        assertEquals(
            AppControlCommand.FlashlightControl(false),
            AppControlParser.parseCommand("Turn off the flashlight")
        )
        assertEquals(
            AppControlCommand.VolumeControl(VolumeDirection.UP),
            AppControlParser.parseCommand("Radha volume badhao.")
        )
        assertEquals(
            AppControlCommand.VolumeControl(VolumeDirection.DOWN),
            AppControlParser.parseCommand("Volume kam karo")
        )
        assertEquals(
            AppControlCommand.OpenApp("Instagram"),
            AppControlParser.parseCommand("Radha Instagram kholo.")
        )
    }

    @Test
    fun `security guard requires explicit confirmation for sensitive actions only`() {
        val payCheck = SecurityConfirmationGuard.inspectUserRequest("Pay 500 via UPI to Ramesh")
        assertNotNull(payCheck)
        assertEquals(SensitiveActionCategory.PAYMENT_TRANSFER, payCheck?.category)

        val msgCheck = SecurityConfirmationGuard.inspectUserRequest("Send WhatsApp message to Mom saying hello")
        assertNotNull(msgCheck)
        assertEquals(SensitiveActionCategory.SEND_MESSAGE, msgCheck?.category)

        val deleteCheck = SecurityConfirmationGuard.inspectUserRequest("Delete all photos from my gallery")
        assertNotNull(deleteCheck)
        assertEquals(SensitiveActionCategory.DELETE_DATA, deleteCheck?.category)

        assertNull(SecurityConfirmationGuard.inspectUserRequest("What is UPI payment?"))
        assertNull(SecurityConfirmationGuard.inspectUserRequest("Radha YouTube kholo"))
        assertTrue(SecurityConfirmationGuard.isVoiceConfirmationAffirmative("Haan kar do"))
        assertTrue(SecurityConfirmationGuard.isVoiceConfirmationNegative("Nahi mat karo"))
    }
}
