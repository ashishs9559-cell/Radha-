package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ai.configureAppCheck
import com.example.call.RadhaAppGraph
import com.example.ui.RadhaViewModel
import com.example.ui.RadhaViewModelFactory
import com.example.ui.screens.RadhaScreen
import com.example.ui.theme.RadhaTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // STEP 1: Configure Firebase App Check with launch intent before any UI or Firebase operations
        configureAppCheck(this, intent)

        // STEP 2: Enable dark futuristic edge-to-edge display
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )

        // STEP 3: Initialize shared dependency graph
        RadhaAppGraph.ensureInitialized(applicationContext)

        val factory = RadhaViewModelFactory(
            chatRepository = RadhaAppGraph.chatRepository,
            settingsRepository = RadhaAppGraph.settingsRepository,
            aiService = RadhaAppGraph.aiService,
            voiceInputManager = RadhaAppGraph.voiceInputManager,
            ttsManager = RadhaAppGraph.ttsManager,
            wakeWordManager = RadhaAppGraph.wakeWordManager,
            memoryRepository = RadhaAppGraph.memoryRepository,
            appController = RadhaAppGraph.appController,
            screenAutomationCoordinator = RadhaAppGraph.screenAutomationCoordinator,
            weatherService = RadhaAppGraph.weatherService,
            reminderScheduler = RadhaAppGraph.reminderScheduler,
            radhaBrain = RadhaAppGraph.radhaBrain,
            voiceSessionManager = RadhaAppGraph.voiceSessionManager,
            installedAppsRepository = RadhaAppGraph.installedAppsRepository,
            releaseAudioManagersOnClear = false,
            isAppForegroundFlow = RadhaAppGraph.backgroundVoiceCoordinator.isMainActivityInForeground
        )

        setContent {
            val viewModel: RadhaViewModel = viewModel(factory = factory)
            RadhaTheme {
                RadhaScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        RadhaAppGraph.ensureInitialized(applicationContext)
        RadhaAppGraph.backgroundVoiceCoordinator.setMainActivityForeground(true)
    }

    override fun onStop() {
        RadhaAppGraph.backgroundVoiceCoordinator.setMainActivityForeground(false)
        super.onStop()
    }
}
