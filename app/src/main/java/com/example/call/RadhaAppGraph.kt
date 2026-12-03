package com.example.call

import android.annotation.SuppressLint
import android.content.Context
import com.example.ai.FirebaseRadhaAiService
import com.example.ai.RadhaAiService
import com.example.control.AndroidAppController
import com.example.control.ReminderScheduler
import com.example.control.ScreenAutomationCoordinator
import com.example.data.CallSummaryRepository
import com.example.data.ChatRepository
import com.example.data.MemoryRepository
import com.example.data.RadhaDatabase
import com.example.data.SettingsRepository
import com.example.overlay.BackgroundVoiceCoordinator
import com.example.overlay.RadhaFloatingOverlayManager
import com.example.voice.TextToSpeechManager
import com.example.voice.VoiceInputManager
import com.example.voice.WakeWordManager

/**
 * Process-wide dependency container shared between MainActivity, Receivers, and Call Services.
 * Note: Firebase App Check is intentionally NOT initialized here; it is configured exclusively
 * in MainActivity.onCreate(savedInstanceState) with the launch Intent.
 */
@SuppressLint("StaticFieldLeak")
object RadhaAppGraph {

    @Volatile
    private var initialized = false

    lateinit var chatRepository: ChatRepository
        private set
    lateinit var memoryRepository: MemoryRepository
        private set
    lateinit var callSummaryRepository: CallSummaryRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var aiService: RadhaAiService
        private set
    lateinit var appController: AndroidAppController
        private set
    lateinit var screenAutomationCoordinator: ScreenAutomationCoordinator
        private set
    lateinit var voiceInputManager: VoiceInputManager
        private set
    lateinit var ttsManager: TextToSpeechManager
        private set
    lateinit var wakeWordManager: WakeWordManager
        private set
    lateinit var callAssistantCoordinator: CallAssistantCoordinator
        private set
    lateinit var overlayManager: RadhaFloatingOverlayManager
        private set
    lateinit var backgroundVoiceCoordinator: BackgroundVoiceCoordinator
        private set
    lateinit var reminderScheduler: ReminderScheduler
        private set

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val appContext = context.applicationContext
            val database = RadhaDatabase.getInstance(appContext)
            chatRepository = ChatRepository(database.chatDao())
            memoryRepository = MemoryRepository(database.memoryDao())
            callSummaryRepository = CallSummaryRepository(database.callSummaryDao())
            settingsRepository = SettingsRepository(appContext)
            aiService = FirebaseRadhaAiService()
            appController = AndroidAppController(appContext)
            screenAutomationCoordinator = ScreenAutomationCoordinator(
                context = appContext,
                appController = appController,
                aiService = aiService
            )
            voiceInputManager = VoiceInputManager(appContext)
            ttsManager = TextToSpeechManager(appContext)
            wakeWordManager = WakeWordManager(appContext)
            callAssistantCoordinator = CallAssistantCoordinator(
                context = appContext,
                chatRepository = chatRepository,
                settingsRepository = settingsRepository,
                aiService = aiService,
                voiceInputManager = voiceInputManager,
                ttsManager = ttsManager,
                wakeWordManager = wakeWordManager,
                memoryRepository = memoryRepository,
                callSummaryRepository = callSummaryRepository
            )
            overlayManager = RadhaFloatingOverlayManager(appContext)
            reminderScheduler = ReminderScheduler(appContext)
            backgroundVoiceCoordinator = BackgroundVoiceCoordinator(
                context = appContext,
                chatRepository = chatRepository,
                settingsRepository = settingsRepository,
                aiService = aiService,
                appController = appController,
                screenAutomationCoordinator = screenAutomationCoordinator,
                voiceInputManager = voiceInputManager,
                ttsManager = ttsManager,
                wakeWordManager = wakeWordManager,
                callAssistantCoordinator = callAssistantCoordinator,
                memoryRepository = memoryRepository,
                overlayManager = overlayManager,
                reminderScheduler = reminderScheduler
            )
            backgroundVoiceCoordinator.startCollecting()
            initialized = true
        }
    }
}
