package com.example.ui.screens

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.control.AppControlCommand
import com.example.control.InstalledAppsRepository
import com.example.data.MemoryCategory
import com.example.ui.RadhaViewModel
import com.example.ui.components.ActionStatusBanner
import com.example.ui.components.AllAppsDrawerOverlay
import com.example.ui.components.AppControlBottomSheet
import com.example.ui.components.ChatMessageBubble
import com.example.ui.components.DashboardBentoRow
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FeatureTilesRow
import com.example.ui.components.FullBodyAvatarHeroStage
import com.example.ui.components.FullBodyHologramShowcase
import com.example.ui.components.FuturisticComposerBar
import com.example.ui.components.GreetingAndReadyRow
import com.example.ui.components.HistoryBottomSheet
import com.example.ui.components.ListeningTranscriptBanner
import com.example.ui.components.MemoryBottomSheet
import com.example.ui.components.RadhaHubMenuSheet
import com.example.ui.components.RadhaNavTab
import com.example.ui.components.RadhaNeonBottomNavBar
import com.example.ui.components.RadhaNeonHomeHeader
import com.example.ui.components.RadhaPureChatHeader
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.StarterSuggestionChips
import com.example.ui.components.StreamingOrThinkingBubble
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.StarlightWhite
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun RadhaScreen(
    viewModel: RadhaViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val installedApps by viewModel.installedApps.collectAsStateWithLifecycle()
    val isLoadingInstalledApps by viewModel.isLoadingInstalledApps.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    var activeTab by rememberSaveable { mutableStateOf(RadhaNavTab.HOME) }
    var inputText by rememberSaveable { mutableStateOf("") }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var showHistorySheet by rememberSaveable { mutableStateOf(false) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showMemorySheet by rememberSaveable { mutableStateOf(false) }
    var showAppControlSheet by rememberSaveable { mutableStateOf(false) }
    var showHubMenuSheet by rememberSaveable { mutableStateOf(false) }
    var showAllAppsDrawer by rememberSaveable { mutableStateOf(false) }
    var showMicPermissionDialog by rememberSaveable { mutableStateOf(false) }
    var micPermissionNeedsSettings by rememberSaveable { mutableStateOf(false) }
    var showPhotoOptionsDialog by rememberSaveable { mutableStateOf(false) }
    var showCloseupAvatarDialog by rememberSaveable { mutableStateOf(false) }
    var weatherTapPendingSpeak by rememberSaveable { mutableStateOf(false) }

    BackHandler(enabled = activeTab != RadhaNavTab.HOME && !showAllAppsDrawer) {
        activeTab = RadhaNavTab.HOME
    }
    BackHandler(enabled = activeTab == RadhaNavTab.HOME && !showAllAppsDrawer) {
        // Default launcher stays on the Home screen when Back is pressed at root.
    }

    val micPermissionDeniedMsg = stringResource(R.string.error_mic_permission_denied)

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            coroutineScope.launch {
                val bitmap = withContext(Dispatchers.IO) {
                    decodeScaledBitmap(context, uri, maxSide = 1024)
                }
                if (bitmap != null) {
                    viewModel.analyzePhotoWithPrompt(bitmap)
                } else {
                    viewModel.reportError("Unable to open the selected photo.")
                }
            }
        }
    }

    val openBatterySettings = remember(context) {
        {
            val batteryIntent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(batteryIntent)
            } catch (_: Exception) {
                val fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri()
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(fallback)
            }
        }
    }

    val openAccessibilitySettings = remember(context) {
        {
            val accessIntent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(accessIntent)
            } catch (_: Exception) {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    val openAppInfoSettings = remember(context) {
        {
            val appInfoIntent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(appInfoIntent)
            } catch (_: Exception) {
                val fallback = Intent(Settings.ACTION_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(fallback)
            }
        }
    }

    val defaultLauncherResult = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshOverlayAndBatteryStatus(context)
    }

    val requestDefaultLauncher: () -> Unit = remember(context) {
        {
            try {
                val roleIntent = InstalledAppsRepository.createRequestDefaultLauncherIntent(context)
                defaultLauncherResult.launch(roleIntent)
            } catch (_: Exception) {
                val fallback = Intent(Settings.ACTION_HOME_SETTINGS).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(fallback) }
                    .onFailure {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_SETTINGS).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    }
            }
        }
    }

    DisposableEffect(lifecycleOwner, context, micPermissionDeniedMsg) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshOverlayAndBatteryStatus(context)
                val micGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                if (micGranted) {
                    micPermissionNeedsSettings = false
                    showMicPermissionDialog = false
                    viewModel.clearMicPermissionError(micPermissionDeniedMsg)
                }
                viewModel.syncWakeWordServiceIfNeeded(context)
                viewModel.refreshWeatherIfLocationGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ ->
        val speakNow = weatherTapPendingSpeak
        weatherTapPendingSpeak = false
        viewModel.markLocationPermissionPrompted()
        viewModel.refreshWeather(speakSummary = speakNow)
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.refreshOverlayAndBatteryStatus(context)
        if (isGranted) {
            micPermissionNeedsSettings = false
            showMicPermissionDialog = false
            viewModel.clearMicPermissionError(micPermissionDeniedMsg)
            viewModel.syncWakeWordServiceIfNeeded(context)
            viewModel.startListening()
        } else {
            val activity = context.findActivity()
            micPermissionNeedsSettings = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            viewModel.reportError(micPermissionDeniedMsg)
            showMicPermissionDialog = true
        }
    }

    val wakeWordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshOverlayAndBatteryStatus(context)
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            micPermissionNeedsSettings = false
            showMicPermissionDialog = false
            viewModel.clearMicPermissionError(micPermissionDeniedMsg)
            viewModel.setWakeWordEnabled(context, true)
        } else {
            val activity = context.findActivity()
            micPermissionNeedsSettings = activity != null &&
                !ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.RECORD_AUDIO)
            viewModel.setWakeWordEnabled(context, false)
            viewModel.reportError(micPermissionDeniedMsg)
            showMicPermissionDialog = true
        }
    }

    val toggleWakeWord = remember(context, micPermissionNeedsSettings) {
        { wantEnable: Boolean ->
            if (!wantEnable) {
                viewModel.setWakeWordEnabled(context, false)
            } else {
                val micGranted = ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED
                val notifGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    ContextCompat.checkSelfPermission(
                        context,
                        Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                } else true

                if (micGranted && notifGranted) {
                    viewModel.setWakeWordEnabled(context, true)
                } else if (!micGranted && micPermissionNeedsSettings) {
                    viewModel.reportError(micPermissionDeniedMsg)
                    showMicPermissionDialog = true
                } else {
                    val perms = buildList {
                        add(Manifest.permission.RECORD_AUDIO)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            add(Manifest.permission.POST_NOTIFICATIONS)
                        }
                    }.toTypedArray()
                    wakeWordPermissionLauncher.launch(perms)
                }
            }
        }
    }

    val handleVoiceAction = remember(context, uiState.isListening, uiState.isSpeaking, micPermissionNeedsSettings) {
        {
            when {
                uiState.isListening -> viewModel.stopListening()
                uiState.isSpeaking -> viewModel.stopSpeaking()
                ContextCompat.checkSelfPermission(
                    context,
                    Manifest.permission.RECORD_AUDIO
                ) == PackageManager.PERMISSION_GRANTED -> {
                    viewModel.startListening()
                }
                micPermissionNeedsSettings -> {
                    viewModel.reportError(micPermissionDeniedMsg)
                    showMicPermissionDialog = true
                }
                else -> {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        viewModel.syncWakeWordServiceIfNeeded(context)
        if (viewModel.shouldPromptLocationOnStartup(context)) {
            viewModel.markLocationPermissionPrompted()
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        } else {
            viewModel.refreshWeatherIfLocationGranted(context)
        }
    }

    LaunchedEffect(uiState.settings.wakeWordEnabled) {
        if (uiState.settings.wakeWordEnabled) {
            viewModel.syncWakeWordServiceIfNeeded(context)
        }
    }

    LaunchedEffect(viewModel) {
        viewModel.openAllAppsDrawerEvents.collect {
            viewModel.refreshInstalledApps()
            showAllAppsDrawer = true
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.messages.size, uiState.streamingText.length, uiState.isThinking, activeTab) {
        if (activeTab == RadhaNavTab.VISION) {
            val totalItems = uiState.messages.size + if (uiState.isThinking) 1 else 0
            if (totalItems > 0) {
                listState.animateScrollToItem(totalItems - 1)
            }
        }
    }

    val latestBubbleText = remember(uiState.isThinking, uiState.streamingText, uiState.messages) {
        if (uiState.isThinking && uiState.streamingText.isNotBlank()) {
            uiState.streamingText
        } else {
            uiState.messages.lastOrNull { !it.isUser }?.text
        }
    }
    val latestUserPrompt = remember(uiState.messages) {
        uiState.messages.lastOrNull { it.isUser }?.text
    }
    val latestAssistantMessage = remember(uiState.messages) {
        uiState.messages.lastOrNull { !it.isUser }
    }

    val isMicPermissionError = remember(uiState.errorMessage, micPermissionDeniedMsg) {
        val msg = uiState.errorMessage
        msg != null && (msg == micPermissionDeniedMsg || msg.contains("microphone", ignoreCase = true))
    }
    val micBannerActionLabel = stringResource(
        if (micPermissionNeedsSettings) R.string.mic_dialog_settings_button else R.string.mic_banner_fix_button
    )
    val onMicBannerAction = remember(micPermissionNeedsSettings, openAppInfoSettings) {
        {
            if (micPermissionNeedsSettings) {
                openAppInfoSettings()
            } else {
                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = SpaceBlack,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .drawBehind {
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(SpaceBlack, DeepNavy, Color(0xFF0A0F2C), SpaceBlack)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ElectricBlue.copy(alpha = 0.18f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.34f),
                            radius = size.minDimension * 0.72f
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.34f),
                        radius = size.minDimension * 0.72f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                LuminousViolet.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.16f),
                            radius = size.minDimension * 0.5f
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.16f),
                        radius = size.minDimension * 0.5f
                    )
                },
            contentAlignment = Alignment.TopCenter
        ) {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 680.dp)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(horizontal = 3.dp, vertical = 2.dp)
                    .border(
                        width = 1.2.dp,
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                ElectricCyan.copy(alpha = 0.55f),
                                ElectricBlue.copy(alpha = 0.35f),
                                MagentaGlow.copy(alpha = 0.50f)
                            )
                        ),
                        shape = RoundedCornerShape(22.dp)
                    )
                    .clip(RoundedCornerShape(22.dp))
            ) {
                val heroStageHeight = (maxHeight * 0.44f).coerceIn(265.dp, 390.dp)

                Column(modifier = Modifier.fillMaxSize()) {
                    if (activeTab == RadhaNavTab.HOME) {
                        RadhaNeonHomeHeader(
                            onMenuClick = { showHubMenuSheet = true },
                            onAvatarBadgeClick = { showCloseupAvatarDialog = true }
                        )

                        GreetingAndReadyRow(
                            ownerName = uiState.settings.ownerName,
                            orbState = uiState.orbState,
                            wakeWordEnabled = uiState.settings.wakeWordEnabled,
                            isWakeWordListening = uiState.isWakeWordListening,
                            onReadyPillClick = { toggleWakeWord(!uiState.settings.wakeWordEnabled) }
                        )

                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .verticalScroll(rememberScrollState()),
                            verticalArrangement = Arrangement.SpaceEvenly
                        ) {
                            FullBodyAvatarHeroStage(
                                orbState = uiState.orbState,
                                rmsLevel = uiState.rmsLevel,
                                bubbleText = latestBubbleText,
                                stageHeight = heroStageHeight,
                                onAvatarClick = handleVoiceAction,
                                onBubbleClick = {
                                    val msg = latestAssistantMessage
                                    if (msg != null) {
                                        viewModel.toggleSpeakMessage(msg)
                                    } else {
                                        handleVoiceAction()
                                    }
                                },
                                onVoiceControlClick = handleVoiceAction,
                                onPhoneControlClick = { showAppControlSheet = true },
                                onAvatarToggleClick = { showCloseupAvatarDialog = true },
                                onSmartAssistantClick = { activeTab = RadhaNavTab.VISION },
                                lastUserPrompt = latestUserPrompt
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            FeatureTilesRow(
                                onMusicClick = {
                                    viewModel.sendMessage("Play trending songs on YouTube")
                                },
                                onStudyClick = {
                                    inputText = "Help me learn: "
                                    activeTab = RadhaNavTab.VISION
                                },
                                onVentClick = {
                                    handleVoiceAction()
                                },
                                onPhotoClick = {
                                    showPhotoOptionsDialog = true
                                }
                            )

                            Spacer(modifier = Modifier.height(8.dp))

                            DashboardBentoRow(
                                tasks = uiState.memories.filter { it.category == MemoryCategory.TASK },
                                userMood = uiState.settings.userMood,
                                weatherState = uiState.weatherState,
                                orbState = uiState.orbState,
                                voicePersona = uiState.settings.voicePersona,
                                isWakeWordListening = uiState.isWakeWordListening,
                                onWeatherClick = {
                                    val locGranted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (locGranted) {
                                        viewModel.refreshWeather(speakSummary = true)
                                    } else {
                                        weatherTapPendingSpeak = true
                                        locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                                    }
                                },
                                onTodayClick = { showMemorySheet = true },
                                onMoodClick = { viewModel.cycleUserMood() }
                            )

                            Spacer(modifier = Modifier.height(8.dp))
                        }

                        ListeningTranscriptBanner(
                            visible = uiState.isListening,
                            partialTranscript = uiState.partialTranscript
                        )

                        ActionStatusBanner(
                            message = uiState.actionStatusMessage,
                            onDismiss = viewModel::dismissActionBanner
                        )

                        ErrorBanner(
                            errorMessage = uiState.errorMessage,
                            canRetry = uiState.canRetryLastPrompt,
                            onRetry = viewModel::retryLastFailedPrompt,
                            onDismiss = viewModel::dismissError,
                            actionLabel = if (isMicPermissionError) micBannerActionLabel else null,
                            onAction = if (isMicPermissionError) onMicBannerAction else null
                        )

                        Spacer(modifier = Modifier.height(12.dp))
                    } else {
                        // VISION Tab: Pure Full-Height Chat Workspace
                        RadhaPureChatHeader(
                            isThinking = uiState.isThinking,
                            isSpeaking = uiState.isSpeaking,
                            onBackHomeClick = { activeTab = RadhaNavTab.HOME },
                            onHistoryClick = { showHistorySheet = true },
                            onNewChatClick = { viewModel.startNewChat() }
                        )

                        LazyColumn(
                            state = listState,
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .testTag("chat_message_list"),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(uiState.messages, key = { it.id }) { message ->
                                ChatMessageBubble(
                                    message = message,
                                    isSpeakingThis = uiState.isSpeaking && uiState.speakingMessageId == message.id,
                                    onToggleSpeak = { viewModel.toggleSpeakMessage(message) }
                                )
                            }

                            if (uiState.isThinking) {
                                item(key = "streaming_or_thinking") {
                                    StreamingOrThinkingBubble(streamingText = uiState.streamingText)
                                }
                            }
                        }

                        if (uiState.messages.size <= 1 && !uiState.isThinking && !uiState.isListening) {
                            StarterSuggestionChips(
                                onPromptClick = { prompt -> viewModel.sendMessage(prompt) },
                                modifier = Modifier.padding(bottom = 6.dp)
                            )
                        }

                        ActionStatusBanner(
                            message = uiState.actionStatusMessage,
                            onDismiss = viewModel::dismissActionBanner
                        )

                        ErrorBanner(
                            errorMessage = uiState.errorMessage,
                            canRetry = uiState.canRetryLastPrompt,
                            onRetry = viewModel::retryLastFailedPrompt,
                            onDismiss = viewModel::dismissError,
                            actionLabel = if (isMicPermissionError) micBannerActionLabel else null,
                            onAction = if (isMicPermissionError) onMicBannerAction else null
                        )

                        FuturisticComposerBar(
                            inputText = inputText,
                            onInputChange = { inputText = it },
                            onSend = {
                                val outgoing = inputText
                                inputText = ""
                                viewModel.sendMessage(outgoing)
                            },
                            isThinking = uiState.isThinking
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                    }

                    // Persistent Neon Bottom Navigation Bar with Raised Center Crown Orb (opens All Apps Drawer)
                    RadhaNeonBottomNavBar(
                        activeTab = activeTab,
                        onSelectHome = { activeTab = RadhaNavTab.HOME },
                        onSelectVision = { activeTab = RadhaNavTab.VISION },
                        onCenterCrownClick = {
                            viewModel.refreshInstalledApps()
                            showAllAppsDrawer = true
                        },
                        onSelectMemory = { showMemorySheet = true },
                        onSelectSettings = { showSettingsSheet = true },
                        isVoiceActive = uiState.isListening || uiState.isSpeaking
                    )
                }
            }
        }
    }

    if (showPhotoOptionsDialog) {
        AlertDialog(
            onDismissRequest = { showPhotoOptionsDialog = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.photo_dialog_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(stringResource(R.string.photo_dialog_message))
                    Button(
                        onClick = {
                            showPhotoOptionsDialog = false
                            viewModel.executeAppCommand(AppControlCommand.OpenCamera)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = ElectricBlue),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_open_camera_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CameraAlt,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.photo_open_camera), color = StarlightWhite)
                    }
                    OutlinedButton(
                        onClick = {
                            showPhotoOptionsDialog = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        },
                        border = BorderStroke(1.2.dp, ElectricCyan),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("photo_analyze_picker_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhotoLibrary,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(stringResource(R.string.photo_analyze_ai), color = ElectricCyan)
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showPhotoOptionsDialog = false }) {
                    Text(stringResource(R.string.cancel), color = SoftSlate)
                }
            }
        )
    }

    if (showCloseupAvatarDialog) {
        AlertDialog(
            onDismissRequest = { showCloseupAvatarDialog = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.closeup_avatar_title)) },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(0.80f)
                            .aspectRatio(0.68f)
                            .clip(RoundedCornerShape(22.dp))
                            .background(SpaceBlack.copy(alpha = 0.70f))
                            .border(1.2.dp, CyanGlow.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                            .padding(6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        FullBodyHologramShowcase(
                            orbState = uiState.orbState,
                            rmsLevel = uiState.rmsLevel,
                            contentDescription = stringResource(R.string.brand_name_short),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    Surface(
                        shape = CircleShape,
                        color = ElectricBlue.copy(alpha = 0.25f),
                        border = BorderStroke(1.2.dp, ElectricCyan),
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable(role = Role.Button, onClick = handleVoiceAction)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (uiState.isListening || uiState.isSpeaking) {
                                    Icons.Filled.Stop
                                } else {
                                    Icons.Filled.Mic
                                },
                                contentDescription = null,
                                tint = ElectricCyan,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = when {
                                    uiState.isListening -> stringResource(R.string.status_listening)
                                    uiState.isSpeaking -> stringResource(R.string.status_speaking)
                                    else -> stringResource(R.string.home_cap_voice_control)
                                },
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                                color = StarlightWhite
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCloseupAvatarDialog = false }) {
                    Text(stringResource(R.string.close_label), color = ElectricCyan)
                }
            }
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.clear_chat_title)) },
            text = { Text(stringResource(R.string.clear_chat_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearDialog = false
                        viewModel.clearCurrentChat()
                    },
                    modifier = Modifier.testTag("confirm_clear_chat_button")
                ) {
                    Text(stringResource(R.string.clear_chat_confirm), color = CoralError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(R.string.cancel), color = ElectricCyan)
                }
            }
        )
    }

    if (showMemorySheet) {
        MemoryBottomSheet(
            memories = uiState.memories,
            onAddMemory = viewModel::addMemory,
            onDeleteMemory = viewModel::deleteMemory,
            onClearAllMemories = viewModel::clearAllMemories,
            onDismiss = { showMemorySheet = false }
        )
    }

    if (showAppControlSheet) {
        AppControlBottomSheet(
            quickActions = uiState.quickAppActions,
            connectedApps = uiState.connectedAppStatuses,
            isAccessibilityEnabled = uiState.isAccessibilityEnabled,
            onOpenAccessibilitySettings = openAccessibilitySettings,
            onOpenAppInfoSettings = openAppInfoSettings,
            onExecuteAction = viewModel::executeAppCommand,
            onRunVoiceExample = { example -> viewModel.sendMessage(example) },
            onDismiss = { showAppControlSheet = false }
        )
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            sessions = uiState.sessions,
            activeSessionId = uiState.activeSessionId,
            onSelectSession = { sessionId ->
                viewModel.selectSession(sessionId)
                activeTab = RadhaNavTab.VISION
            },
            onDeleteSession = viewModel::deleteSession,
            onNewChat = {
                viewModel.startNewChat()
                activeTab = RadhaNavTab.VISION
            },
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            settings = uiState.settings,
            activeVoiceLabel = uiState.activeVoiceLabel,
            isWakeWordListening = uiState.isWakeWordListening,
            isIgnoringBatteryOptimizations = uiState.isIgnoringBatteryOptimizations,
            isAccessibilityEnabled = uiState.isAccessibilityEnabled,
            isDefaultLauncher = uiState.isDefaultLauncher,
            onOwnerNameSave = viewModel::setOwnerName,
            onWakeWordToggle = { enabled -> toggleWakeWord(enabled) },
            onOpenBatterySettings = openBatterySettings,
            onOpenAccessibilitySettings = openAccessibilitySettings,
            onOpenAppInfoSettings = openAppInfoSettings,
            onRequestDefaultLauncher = requestDefaultLauncher,
            onLanguageChange = viewModel::setLanguage,
            onHumanAiVoiceChange = viewModel::setHumanAiVoiceEnabled,
            onVoicePersonaChange = viewModel::setVoicePersona,
            onFemaleVoiceChange = viewModel::setFemaleVoicePreferred,
            onAutoSpeakChange = viewModel::setAutoSpeak,
            onSpeechRateChange = viewModel::setSpeechRate,
            onSpeechPitchChange = viewModel::setSpeechPitch,
            onDeleteAllHistory = viewModel::deleteAllHistory,
            onDismiss = { showSettingsSheet = false }
        )
    }

    if (showAllAppsDrawer) {
        AllAppsDrawerOverlay(
            apps = installedApps,
            isLoading = isLoadingInstalledApps,
            onLaunchApp = { app ->
                showAllAppsDrawer = false
                viewModel.launchInstalledApp(app)
            },
            onOpenAppInfo = { pkg ->
                showAllAppsDrawer = false
                viewModel.openInstalledAppInfo(pkg)
            },
            onRefresh = viewModel::refreshInstalledApps,
            onDismiss = { showAllAppsDrawer = false }
        )
    }

    if (showMicPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showMicPermissionDialog = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.mic_dialog_title)) },
            text = {
                Text(
                    stringResource(
                        if (micPermissionNeedsSettings) {
                            R.string.mic_dialog_settings_message
                        } else {
                            R.string.mic_dialog_message
                        }
                    )
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showMicPermissionDialog = false
                        if (micPermissionNeedsSettings) {
                            openAppInfoSettings()
                        } else {
                            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                    modifier = Modifier.testTag("confirm_mic_permission_button")
                ) {
                    Text(
                        stringResource(
                            if (micPermissionNeedsSettings) {
                                R.string.mic_dialog_settings_button
                            } else {
                                R.string.mic_dialog_grant_button
                            }
                        ),
                        color = ElectricCyan
                    )
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showMicPermissionDialog = false },
                    modifier = Modifier.testTag("dismiss_mic_permission_dialog_button")
                ) {
                    Text(stringResource(R.string.cancel), color = SoftSlate)
                }
            }
        )
    }

    if (showHubMenuSheet) {
        RadhaHubMenuSheet(
            onHistoryClick = { showHistorySheet = true },
            onNewChatClick = {
                viewModel.startNewChat()
                activeTab = RadhaNavTab.VISION
            },
            onClearChatClick = { showClearDialog = true },
            onMemoryClick = { showMemorySheet = true },
            onAppControlClick = { showAppControlSheet = true },
            onSettingsClick = { showSettingsSheet = true },
            onDismiss = { showHubMenuSheet = false }
        )
    }

    val pendingSecurity = uiState.pendingSecurityConfirmation
    if (pendingSecurity != null) {
        AlertDialog(
            onDismissRequest = { viewModel.cancelPendingSecurityAction() },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.security_confirm_title)) },
            text = { Text(pendingSecurity.actionSummary) },
            confirmButton = {
                TextButton(
                    onClick = { viewModel.confirmPendingSecurityAction() },
                    modifier = Modifier.testTag("confirm_security_action_button")
                ) {
                    Text(stringResource(R.string.security_confirm_proceed), color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { viewModel.cancelPendingSecurityAction() },
                    modifier = Modifier.testTag("cancel_security_action_button")
                ) {
                    Text(stringResource(R.string.security_confirm_cancel), color = CoralError)
                }
            }
        )
    }
}

private fun decodeScaledBitmap(
    context: Context,
    uri: Uri,
    maxSide: Int
): Bitmap? {
    return try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, boundsOpts)
        }
        val origW = boundsOpts.outWidth
        val origH = boundsOpts.outHeight
        if (origW <= 0 || origH <= 0) return null

        var sampleSize = 1
        while (origW / (sampleSize * 2) >= maxSide || origH / (sampleSize * 2) >= maxSide) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, decodeOpts)
        }
    } catch (_: Exception) {
        null
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
