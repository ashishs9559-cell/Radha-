package com.example.ui.screens

import android.Manifest
import android.app.role.RoleManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.net.toUri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.ui.RadhaViewModel
import com.example.ui.components.ActionStatusBanner
import com.example.ui.components.AppControlBottomSheet
import com.example.ui.components.CallAssistantBottomSheet
import com.example.ui.components.ChatMessageBubble
import com.example.ui.components.ErrorBanner
import com.example.ui.components.FuturisticComposerBar
import com.example.ui.components.HistoryBottomSheet
import com.example.ui.components.LanguageQuickSelector
import com.example.ui.components.ListeningTranscriptBanner
import com.example.ui.components.LiveCallAssistantBanner
import com.example.ui.components.MemoryBottomSheet
import com.example.ui.components.RadhaHubMenuSheet
import com.example.ui.components.RadhaOrbStage
import com.example.ui.components.RadhaTopHeader
import com.example.ui.components.RadhaVoiceControlDock
import com.example.ui.components.SettingsBottomSheet
import com.example.ui.components.StarterSuggestionChips
import com.example.ui.components.StreamingOrThinkingBubble
import com.example.ui.theme.CoralError
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.StarlightWhite

@Composable
fun RadhaScreen(
    viewModel: RadhaViewModel,
    modifier: Modifier = Modifier
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var inputText by rememberSaveable { mutableStateOf("") }
    var showClearDialog by rememberSaveable { mutableStateOf(false) }
    var showHistorySheet by rememberSaveable { mutableStateOf(false) }
    var historyInitialTab by rememberSaveable { mutableStateOf(0) }
    var showSettingsSheet by rememberSaveable { mutableStateOf(false) }
    var showCallAssistantSheet by rememberSaveable { mutableStateOf(false) }
    var showMemorySheet by rememberSaveable { mutableStateOf(false) }
    var showAppControlSheet by rememberSaveable { mutableStateOf(false) }
    var showHubMenuSheet by rememberSaveable { mutableStateOf(false) }
    var showOverlayPermissionDialog by rememberSaveable { mutableStateOf(false) }
    var isVoiceFocusMode by rememberSaveable { mutableStateOf(false) }

    val micPermissionDeniedMsg = stringResource(R.string.error_mic_permission_denied)
    val callPermissionsDeniedMsg = stringResource(R.string.error_call_permissions_denied)

    val openOverlaySettings = remember(context) {
        {
            val overlayIntent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                "package:${context.packageName}".toUri()
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                context.startActivity(overlayIntent)
            } catch (_: Exception) {
                val fallback = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    "package:${context.packageName}".toUri()
                ).apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK) }
                context.startActivity(fallback)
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

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshCallPermissions(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        viewModel.refreshCallPermissions(context)
        if (isGranted) {
            viewModel.startListening()
        } else {
            viewModel.reportError(micPermissionDeniedMsg)
        }
    }

    val wakeWordPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshCallPermissions(context)
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (micGranted) {
            viewModel.setWakeWordEnabled(context, true)
            if (!Settings.canDrawOverlays(context)) {
                showOverlayPermissionDialog = true
            }
        } else {
            viewModel.setWakeWordEnabled(context, false)
            viewModel.reportError(micPermissionDeniedMsg)
        }
    }

    val callPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        viewModel.refreshCallPermissions(context)
        val phoneGranted = results[Manifest.permission.READ_PHONE_STATE] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_PHONE_STATE) == PackageManager.PERMISSION_GRANTED
        val answerGranted = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            results[Manifest.permission.ANSWER_PHONE_CALLS] == true ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ANSWER_PHONE_CALLS) == PackageManager.PERMISSION_GRANTED
        } else true
        val micGranted = results[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

        if (phoneGranted && answerGranted && micGranted) {
            viewModel.setCallAssistantEnabled(true)
        } else {
            viewModel.setCallAssistantEnabled(false)
            viewModel.reportError(callPermissionsDeniedMsg)
        }
    }

    val callScreeningRoleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.refreshCallPermissions(context)
    }

    val toggleWakeWord = remember(context) {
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
                    if (!Settings.canDrawOverlays(context)) {
                        showOverlayPermissionDialog = true
                    }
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

    val requestAllCallPermissions = remember(context) {
        {
            val perms = buildList {
                add(Manifest.permission.READ_PHONE_STATE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    add(Manifest.permission.ANSWER_PHONE_CALLS)
                }
                add(Manifest.permission.RECORD_AUDIO)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    add(Manifest.permission.POST_NOTIFICATIONS)
                }
            }.toTypedArray()
            callPermissionsLauncher.launch(perms)
        }
    }

    val requestCallScreeningRole = remember(context) {
        {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                val roleManager = context.getSystemService(RoleManager::class.java)
                if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_CALL_SCREENING)) {
                    val intent = roleManager.createRequestRoleIntent(RoleManager.ROLE_CALL_SCREENING)
                    callScreeningRoleLauncher.launch(intent)
                }
            }
        }
    }

    val handleVoiceAction = remember(uiState.isListening, uiState.isSpeaking) {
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
                else -> {
                    audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                }
            }
        }
    }

    LaunchedEffect(uiState.settings.wakeWordEnabled) {
        if (uiState.settings.wakeWordEnabled) {
            viewModel.syncWakeWordServiceIfNeeded(context)
        }
    }

    val listState = rememberLazyListState()
    LaunchedEffect(uiState.messages.size, uiState.streamingText.length, uiState.isThinking) {
        val totalItems = uiState.messages.size + if (uiState.isThinking) 1 else 0
        if (totalItems > 0) {
            listState.animateScrollToItem(totalItems - 1)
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
                            colors = listOf(SpaceBlack, DeepNavy, SpaceBlack)
                        )
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                ElectricBlue.copy(alpha = 0.14f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.5f, size.height * 0.28f),
                            radius = size.minDimension * 0.65f
                        ),
                        center = Offset(size.width * 0.5f, size.height * 0.28f),
                        radius = size.minDimension * 0.65f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                LuminousViolet.copy(alpha = 0.12f),
                                Color.Transparent
                            ),
                            center = Offset(size.width * 0.85f, size.height * 0.14f),
                            radius = size.minDimension * 0.45f
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.14f),
                        radius = size.minDimension * 0.45f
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
            ) {
                val expandedOrbSize = (maxHeight * 0.26f).coerceIn(112.dp, 212.dp)
                val collapsedOrbSize = (maxHeight * 0.13f).coerceIn(72.dp, 108.dp)

                Column(modifier = Modifier.fillMaxSize()) {
                    RadhaTopHeader(
                        orbState = uiState.orbState,
                        ownerName = uiState.settings.ownerName,
                        callAssistantActive = uiState.settings.callAssistantEnabled &&
                            uiState.callPermissionStatus.allCoreGranted,
                        isVoiceFocusMode = isVoiceFocusMode,
                        onMenuClick = { showHubMenuSheet = true },
                        onCallAssistantClick = {
                            viewModel.refreshCallPermissions(context)
                            showCallAssistantSheet = true
                        },
                        onVoiceFocusToggle = { isVoiceFocusMode = !isVoiceFocusMode }
                    )

                    LanguageQuickSelector(
                        selected = uiState.settings.language,
                        onSelect = viewModel::setLanguage,
                        wakeWordEnabled = uiState.settings.wakeWordEnabled,
                        isWakeWordListening = uiState.isWakeWordListening,
                        onToggleWakeWord = { toggleWakeWord(!uiState.settings.wakeWordEnabled) },
                        memoryCount = uiState.memories.size,
                        onOpenMemory = { showMemorySheet = true },
                        onOpenAppControl = { showAppControlSheet = true },
                        callSummaryCount = uiState.callSummaries.size,
                        onOpenCallSummaries = {
                            historyInitialTab = 1
                            showHistorySheet = true
                        }
                    )

                    LiveCallAssistantBanner(
                        callState = uiState.liveCallState,
                        ownerName = uiState.settings.ownerName,
                        onAnswerWithRadha = viewModel::approveIncomingCallWithRadha,
                        onIgnorePrompt = viewModel::dismissIncomingCallPrompt,
                        onManualTakeover = viewModel::takeOverCallManually,
                        onEndCall = viewModel::endCallAndStopAssistant,
                        onResumeCallAssistant = viewModel::resumeCallAssistant,
                        onOpenCallTranscript = viewModel::openCallTranscript,
                        onDismissSummary = viewModel::dismissCallSummary
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Central Animated Glowing AI Orb
                    RadhaOrbStage(
                        orbState = uiState.orbState,
                        rmsLevel = uiState.rmsLevel,
                        expanded = isVoiceFocusMode ||
                            uiState.orbFocusExpanded ||
                            uiState.isListening ||
                            uiState.isSpeaking ||
                            uiState.liveCallState.isCallConversationActive,
                        expandedSize = expandedOrbSize,
                        collapsedSize = collapsedOrbSize,
                        onOrbClick = handleVoiceAction,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Chat History List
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

                    // Starter Suggestions when only initial greeting is shown
                    if (uiState.messages.size <= 1 && !uiState.isThinking && !uiState.isListening) {
                        StarterSuggestionChips(
                            onPromptClick = { prompt -> viewModel.sendMessage(prompt) },
                            modifier = Modifier.padding(bottom = 6.dp)
                        )
                    }

                    // Live Speech Recognition Banner
                    ListeningTranscriptBanner(
                        visible = uiState.isListening,
                        partialTranscript = uiState.partialTranscript
                    )

                    // Action Status Banner (Memory saved / App Control feedback)
                    ActionStatusBanner(
                        message = uiState.actionStatusMessage,
                        onDismiss = viewModel::dismissActionBanner
                    )

                    // Error Banner with Retry & Dismiss
                    ErrorBanner(
                        errorMessage = uiState.errorMessage,
                        canRetry = uiState.canRetryLastPrompt,
                        onRetry = viewModel::retryLastFailedPrompt,
                        onDismiss = viewModel::dismissError
                    )

                    // Input Bar & Voice Control Dock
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

                    RadhaVoiceControlDock(
                        isListening = uiState.isListening,
                        isSpeaking = uiState.isSpeaking,
                        isCallActive = uiState.liveCallState.isCallConversationActive,
                        onSettingsClick = { showSettingsSheet = true },
                        onMicClick = handleVoiceAction,
                        onEndClick = {
                            when {
                                uiState.liveCallState.isCallConversationActive ->
                                    viewModel.endCallAndStopAssistant()
                                uiState.liveCallState.isRingingPrompt ->
                                    viewModel.dismissIncomingCallPrompt()
                                uiState.isListening ->
                                    viewModel.stopListening()
                                uiState.isSpeaking ->
                                    viewModel.stopSpeaking()
                            }
                        }
                    )
                }
            }
        }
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

    if (showCallAssistantSheet) {
        CallAssistantBottomSheet(
            settings = uiState.settings,
            permissionStatus = uiState.callPermissionStatus,
            callSummaryCount = uiState.callSummaries.size,
            onOpenCallSummaries = {
                historyInitialTab = 1
                showHistorySheet = true
            },
            onRequestPermissions = requestAllCallPermissions,
            onRequestCallScreeningRole = requestCallScreeningRole,
            onToggleEnabled = viewModel::setCallAssistantEnabled,
            onApprovalModeChange = viewModel::setCallApprovalMode,
            onAutoDelayChange = viewModel::setCallAutoAnswerDelaySec,
            onSpeakerphoneChange = viewModel::setCallUseSpeakerphone,
            onGreetingSave = viewModel::setCallGreeting,
            onDismiss = { showCallAssistantSheet = false }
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
            isAccessibilityEnabled = uiState.isAccessibilityServiceEnabled,
            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
            onExecuteAction = viewModel::executeAppCommand,
            onRunVoiceExample = { example -> viewModel.sendMessage(example) },
            onDismiss = { showAppControlSheet = false }
        )
    }

    if (showHistorySheet) {
        HistoryBottomSheet(
            sessions = uiState.sessions,
            callSummaries = uiState.callSummaries,
            activeSessionId = uiState.activeSessionId,
            initialTab = historyInitialTab,
            onSelectSession = viewModel::selectSession,
            onDeleteSession = viewModel::deleteSession,
            onDeleteCallSummary = viewModel::deleteCallSummary,
            onNewChat = viewModel::startNewChat,
            onDismiss = { showHistorySheet = false }
        )
    }

    if (showSettingsSheet) {
        SettingsBottomSheet(
            settings = uiState.settings,
            activeVoiceLabel = uiState.activeVoiceLabel,
            isWakeWordListening = uiState.isWakeWordListening,
            hasOverlayPermission = uiState.hasOverlayPermission,
            isIgnoringBatteryOptimizations = uiState.isIgnoringBatteryOptimizations,
            isAccessibilityEnabled = uiState.isAccessibilityServiceEnabled,
            onOwnerNameSave = viewModel::setOwnerName,
            onWakeWordToggle = { enabled -> toggleWakeWord(enabled) },
            onOpenOverlaySettings = openOverlaySettings,
            onOpenBatterySettings = openBatterySettings,
            onOpenAccessibilitySettings = viewModel::openAccessibilitySettings,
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

    if (showOverlayPermissionDialog) {
        AlertDialog(
            onDismissRequest = { showOverlayPermissionDialog = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.overlay_dialog_title)) },
            text = { Text(stringResource(R.string.overlay_dialog_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showOverlayPermissionDialog = false
                        openOverlaySettings()
                    },
                    modifier = Modifier.testTag("confirm_overlay_permission_button")
                ) {
                    Text(stringResource(R.string.overlay_dialog_confirm), color = ElectricCyan)
                }
            },
            dismissButton = {
                TextButton(onClick = { showOverlayPermissionDialog = false }) {
                    Text(stringResource(R.string.overlay_dialog_later), color = SoftSlate)
                }
            }
        )
    }

    if (showHubMenuSheet) {
        RadhaHubMenuSheet(
            onHistoryClick = {
                historyInitialTab = 0
                showHistorySheet = true
            },
            onNewChatClick = { viewModel.startNewChat() },
            onClearChatClick = { showClearDialog = true },
            onCallAssistantClick = {
                viewModel.refreshCallPermissions(context)
                showCallAssistantSheet = true
            },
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
