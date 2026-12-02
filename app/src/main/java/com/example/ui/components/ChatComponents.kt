package com.example.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CallEnd
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.automirrored.filled.PhoneForwarded
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Summarize
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AssistantLanguage
import com.example.data.ChatMessage
import com.example.data.LiveCallPhase
import com.example.data.LiveCallState
import com.example.data.OrbState
import com.example.ui.theme.CoralError
import com.example.ui.theme.CoralErrorSurface
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.fontFamilyForText
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun RadhaTopHeader(
    orbState: OrbState,
    ownerName: String = "Ashish",
    callAssistantActive: Boolean,
    isVoiceFocusMode: Boolean = false,
    onMenuClick: () -> Unit = {},
    onCallAssistantClick: () -> Unit,
    onVoiceFocusToggle: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Left: Glowing Circular Menu Button (matching reference top-left)
        Row(verticalAlignment = Alignment.CenterVertically) {
            HeaderCircleIconButton(
                icon = Icons.Filled.Menu,
                contentDescription = stringResource(R.string.cd_menu_button),
                onClick = onMenuClick,
                testTagName = "menu_button"
            )
            Spacer(modifier = Modifier.width(6.dp))
            Box(contentAlignment = Alignment.TopEnd) {
                HeaderCircleIconButton(
                    icon = Icons.Filled.PhoneInTalk,
                    contentDescription = stringResource(R.string.cd_call_assistant_button),
                    tint = if (callAssistantActive) EmeraldPulse else StarlightWhite,
                    borderColor = if (callAssistantActive) EmeraldPulse.copy(alpha = 0.75f) else CyanGlow.copy(alpha = 0.65f),
                    onClick = onCallAssistantClick,
                    testTagName = "call_assistant_button"
                )
                if (callAssistantActive) {
                    Box(
                        modifier = Modifier
                            .padding(top = 6.dp, end = 6.dp)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(EmeraldPulse)
                    )
                }
            }
        }

        // Center: Glowing Purple Lotus + RADHA + "Your AI Assistant"
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                LotusBrandEmblem(modifier = Modifier.size(width = 30.dp, height = 22.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.brand_name_short),
                    style = MaterialTheme.typography.headlineSmall.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 24.sp,
                        letterSpacing = 2.sp
                    ),
                    color = StarlightWhite,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color.Transparent, CyanGlow.copy(alpha = 0.7f))
                            )
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = if (orbState == OrbState.IDLE) {
                        stringResource(R.string.brand_subtitle_short)
                    } else {
                        "${ownerName.ifBlank { "Ashish" }} • ${statusLabelForHeader(orbState)}"
                    },
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 11.5.sp,
                        letterSpacing = 0.5.sp
                    ),
                    color = SoftSlate,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .width(18.dp)
                        .height(1.dp)
                        .background(
                            Brush.horizontalGradient(
                                listOf(CyanGlow.copy(alpha = 0.7f), Color.Transparent)
                            )
                        )
                )
            }
        }

        // Right: Glowing Circular Moon Button (Voice Focus toggle, matching reference top-right)
        HeaderCircleIconButton(
            icon = Icons.Filled.NightsStay,
            contentDescription = stringResource(R.string.cd_voice_focus_toggle),
            tint = if (isVoiceFocusMode) ElectricCyan else StarlightWhite,
            borderColor = if (isVoiceFocusMode) ElectricCyan else CyanGlow.copy(alpha = 0.65f),
            onClick = onVoiceFocusToggle,
            testTagName = "ambient_focus_button"
        )
    }
}

@Composable
private fun statusLabelForHeader(orbState: OrbState): String = when (orbState) {
    OrbState.IDLE -> stringResource(R.string.status_ready)
    OrbState.LISTENING -> stringResource(R.string.status_listening)
    OrbState.THINKING -> stringResource(R.string.status_thinking)
    OrbState.SPEAKING -> stringResource(R.string.status_speaking)
    OrbState.ERROR -> stringResource(R.string.status_error)
}

@Composable
private fun HeaderCircleIconButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    testTagName: String,
    tint: Color = StarlightWhite,
    borderColor: Color = CyanGlow.copy(alpha = 0.65f)
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(44.dp)
            .clip(CircleShape)
            .background(
                Brush.radialGradient(
                    colors = listOf(ElevatedNavy.copy(alpha = 0.85f), SpaceBlack.copy(alpha = 0.85f))
                )
            )
            .border(width = 1.4.dp, color = borderColor, shape = CircleShape)
            .testTag(testTagName)
            .semantics { this.contentDescription = contentDescription }
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(21.dp)
        )
    }
}

@Composable
private fun LotusBrandEmblem(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val baseCenter = Offset(w * 0.5f, h * 0.88f)

        val petalBrush = Brush.verticalGradient(
            colors = listOf(Color(0xFFF0ABFC), MagentaGlow, LuminousViolet)
        )

        // Center tall petal
        val centerPetal = Path().apply {
            moveTo(baseCenter.x, baseCenter.y)
            cubicTo(w * 0.34f, h * 0.55f, w * 0.37f, h * 0.16f, w * 0.50f, h * 0.04f)
            cubicTo(w * 0.63f, h * 0.16f, w * 0.66f, h * 0.55f, baseCenter.x, baseCenter.y)
            close()
        }
        drawPath(path = centerPetal, brush = petalBrush)

        // Inner left & right petals
        val leftInner = Path().apply {
            moveTo(baseCenter.x - w * 0.04f, baseCenter.y)
            cubicTo(w * 0.16f, h * 0.68f, w * 0.14f, h * 0.30f, w * 0.27f, h * 0.18f)
            cubicTo(w * 0.40f, h * 0.35f, w * 0.42f, h * 0.66f, baseCenter.x - w * 0.04f, baseCenter.y)
            close()
        }
        drawPath(path = leftInner, brush = petalBrush, alpha = 0.92f)

        val rightInner = Path().apply {
            moveTo(baseCenter.x + w * 0.04f, baseCenter.y)
            cubicTo(w * 0.84f, h * 0.68f, w * 0.86f, h * 0.30f, w * 0.73f, h * 0.18f)
            cubicTo(w * 0.60f, h * 0.35f, w * 0.58f, h * 0.66f, baseCenter.x + w * 0.04f, baseCenter.y)
            close()
        }
        drawPath(path = rightInner, brush = petalBrush, alpha = 0.92f)

        // Outer left & right petals
        val leftOuter = Path().apply {
            moveTo(baseCenter.x - w * 0.08f, baseCenter.y)
            cubicTo(w * 0.04f, h * 0.84f, w * 0.02f, h * 0.52f, w * 0.08f, h * 0.42f)
            cubicTo(w * 0.22f, h * 0.56f, w * 0.30f, h * 0.76f, baseCenter.x - w * 0.08f, baseCenter.y)
            close()
        }
        drawPath(path = leftOuter, color = NeonPurple.copy(alpha = 0.88f))

        val rightOuter = Path().apply {
            moveTo(baseCenter.x + w * 0.08f, baseCenter.y)
            cubicTo(w * 0.96f, h * 0.84f, w * 0.98f, h * 0.52f, w * 0.92f, h * 0.42f)
            cubicTo(w * 0.78f, h * 0.56f, w * 0.70f, h * 0.76f, baseCenter.x + w * 0.08f, baseCenter.y)
            close()
        }
        drawPath(path = rightOuter, color = NeonPurple.copy(alpha = 0.88f))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RadhaHubMenuSheet(
    onHistoryClick: () -> Unit,
    onNewChatClick: () -> Unit,
    onClearChatClick: () -> Unit,
    onCallAssistantClick: () -> Unit,
    onMemoryClick: () -> Unit,
    onAppControlClick: () -> Unit,
    onSettingsClick: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = DeepNavy,
        contentColor = StarlightWhite
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = stringResource(R.string.menu_hub_title),
                style = MaterialTheme.typography.titleLarge,
                color = StarlightWhite
            )

            HubMenuRow(
                icon = Icons.Filled.PhoneInTalk,
                title = stringResource(R.string.call_assist_title),
                accent = EmeraldPulse,
                testTagName = "hub_call_assistant_item",
                onClick = { onDismiss(); onCallAssistantClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.History,
                title = stringResource(R.string.history_title),
                accent = ElectricCyan,
                testTagName = "history_button",
                onClick = { onDismiss(); onHistoryClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.Psychology,
                title = stringResource(R.string.memory_title),
                accent = NeonPurple,
                testTagName = "hub_memory_item",
                onClick = { onDismiss(); onMemoryClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.Apps,
                title = stringResource(R.string.app_control_title),
                accent = CyanGlow,
                testTagName = "hub_app_control_item",
                onClick = { onDismiss(); onAppControlClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.AddComment,
                title = stringResource(R.string.history_new_chat),
                accent = ElectricCyan,
                testTagName = "new_chat_button",
                onClick = { onDismiss(); onNewChatClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.DeleteSweep,
                title = stringResource(R.string.cd_clear_chat_button),
                accent = CoralError,
                testTagName = "clear_chat_button",
                onClick = { onDismiss(); onClearChatClick() }
            )
            HubMenuRow(
                icon = Icons.Filled.Settings,
                title = stringResource(R.string.settings_title),
                accent = SoftSlate,
                testTagName = "hub_settings_item",
                onClick = { onDismiss(); onSettingsClick() }
            )
        }
    }
}

@Composable
private fun HubMenuRow(
    icon: ImageVector,
    title: String,
    accent: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MidnightNavy,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .testTag(testTagName)
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp)
            )
            Spacer(modifier = Modifier.width(14.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = StarlightWhite
            )
        }
    }
}

@Composable
fun RadhaVoiceControlDock(
    isListening: Boolean,
    isSpeaking: Boolean,
    isCallActive: Boolean,
    onSettingsClick: () -> Unit,
    onMicClick: () -> Unit,
    onEndClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "dock_mic_pulse")
    val micPulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.09f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isListening) 550 else 1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dock_mic_scale"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Left: Settings Button
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(ElevatedNavy, MidnightNavy)
                        )
                    )
                    .border(
                        width = 1.4.dp,
                        color = ElectricBlue.copy(alpha = 0.85f),
                        shape = CircleShape
                    )
                    .testTag("settings_button")
                    .semantics { contentDescription = "Open settings" }
                    .clickable(role = Role.Button, onClick = onSettingsClick)
            ) {
                Icon(
                    imageVector = Icons.Filled.Settings,
                    contentDescription = stringResource(R.string.cd_settings_button),
                    tint = StarlightWhite,
                    modifier = Modifier.size(26.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.dock_settings),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = StarlightWhite
            )
        }

        // Center: Large Glowing Hero Mic Button
        val micLabel = if (isListening) {
            stringResource(R.string.cd_mic_stop)
        } else {
            stringResource(R.string.cd_mic_start)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(80.dp)
                .scale(micPulseScale)
        ) {
            // Outer Concentric Neon Ring
            Box(
                modifier = Modifier
                    .size(78.dp)
                    .clip(CircleShape)
                    .border(
                        width = 2.dp,
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                ElectricCyan,
                                ElectricBlue,
                                MagentaGlow,
                                NeonPurple,
                                ElectricCyan
                            )
                        ),
                        shape = CircleShape
                    )
            )
            // Inner Luminous Orb
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(66.dp)
                    .clip(CircleShape)
                    .background(
                        brush = if (isListening) {
                            Brush.linearGradient(listOf(CoralError, MagentaGlow, LuminousViolet))
                        } else {
                            Brush.linearGradient(listOf(CyanGlow, ElectricBlue, LuminousViolet))
                        }
                    )
                    .border(width = 1.5.dp, color = StarlightWhite.copy(alpha = 0.65f), shape = CircleShape)
                    .testTag("mic_button")
                    .semantics { contentDescription = micLabel }
                    .clickable(role = Role.Button, onClick = onMicClick)
            ) {
                Icon(
                    imageVector = if (isListening || isSpeaking) Icons.Filled.Stop else Icons.Filled.Mic,
                    contentDescription = micLabel,
                    tint = StarlightWhite,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        // Right: Crimson Red End Button
        Column(
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            val endDesc = stringResource(R.string.cd_end_action)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(54.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFFFF3B4E), CoralError, Color(0xFFB91C1C))
                        )
                    )
                    .border(
                        width = 1.2.dp,
                        color = if (isCallActive) StarlightWhite else Color(0xFFFF8FA3).copy(alpha = 0.7f),
                        shape = CircleShape
                    )
                    .testTag("dock_end_button")
                    .semantics { contentDescription = endDesc }
                    .clickable(role = Role.Button, onClick = onEndClick)
            ) {
                Icon(
                    imageVector = Icons.Filled.CallEnd,
                    contentDescription = endDesc,
                    tint = StarlightWhite,
                    modifier = Modifier.size(25.dp)
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.dock_end),
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Medium
                ),
                color = StarlightWhite
            )
        }
    }
}

@Composable
fun LiveCallAssistantBanner(
    callState: LiveCallState,
    ownerName: String = "Ashish",
    onAnswerWithRadha: () -> Unit,
    onIgnorePrompt: () -> Unit,
    onManualTakeover: () -> Unit,
    onEndCall: () -> Unit,
    onResumeCallAssistant: () -> Unit = {},
    onOpenCallTranscript: (Long) -> Unit = {},
    onDismissSummary: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val visible = callState.isRingingPrompt ||
        callState.isCallConversationActive ||
        callState.isSummaryVisible
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        val accent = when {
            callState.isRingingPrompt -> ElectricCyan
            callState.isSummaryVisible -> NeonPurple
            else -> EmeraldPulse
        }
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = ElevatedNavy.copy(alpha = 0.94f),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.75f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag(if (callState.isSummaryVisible) "call_summary_banner" else "live_call_banner")
        ) {
            val summary = callState.latestSummary
            if (callState.isSummaryVisible && summary != null) {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.Summarize,
                                contentDescription = null,
                                tint = NeonPurple,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = "Call Summary • ${summary.callerLabel}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StarlightWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = "${summary.outcome} • ${summary.durationSeconds}s",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                            }
                        }
                        IconButton(
                            onClick = onDismissSummary,
                            modifier = Modifier
                                .minimumInteractiveComponentSize()
                                .testTag("dismiss_call_summary_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Close,
                                contentDescription = stringResource(R.string.cd_dismiss),
                                tint = SoftSlate,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = summary.summaryText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = fontFamilyForText(summary.summaryText)
                        ),
                        color = StarlightWhite
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Follow-up: ${summary.followUpAction}",
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = fontFamilyForText(summary.followUpAction)
                        ),
                        color = SoftSlate
                    )

                    if (callState.canResumeInActiveCall && callState.isPhoneCallOffhook) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = stringResource(R.string.call_takeover_active_subtitle),
                            style = MaterialTheme.typography.labelMedium,
                            color = EmeraldPulse
                        )
                    }

                    if (summary.sessionId != null || (callState.canResumeInActiveCall && callState.isPhoneCallOffhook)) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (callState.canResumeInActiveCall && callState.isPhoneCallOffhook) {
                                OutlinedButton(
                                    onClick = onResumeCallAssistant,
                                    shape = CircleShape,
                                    border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.7f)),
                                    modifier = Modifier.testTag("resume_call_assist_button")
                                ) {
                                    Text(
                                        text = stringResource(R.string.call_resume_assist),
                                        color = EmeraldPulse,
                                        style = MaterialTheme.typography.labelLarge
                                    )
                                }
                            }
                            if (summary.sessionId != null) {
                                TextButton(
                                    onClick = { onOpenCallTranscript(summary.sessionId) },
                                    modifier = Modifier.testTag("open_call_transcript_button")
                                ) {
                                    Text("Open Transcript", color = ElectricCyan)
                                }
                            }
                        }
                    }
                }
            } else {
                Column(modifier = Modifier.padding(14.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = Icons.Filled.PhoneInTalk,
                                contentDescription = null,
                                tint = accent,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text(
                                    text = if (callState.isRingingPrompt) {
                                        "Incoming Call • Asking ${ownerName.ifBlank { "Ashish" }}: ${callState.callerLabel}"
                                    } else {
                                        stringResource(R.string.call_active_title)
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StarlightWhite,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val subtitle = when (callState.phase) {
                                    LiveCallPhase.RINGING_AWAITING_PERMISSION -> {
                                        val sec = callState.countdownSeconds
                                        if (sec != null) {
                                            "Auto-answering in ${sec}s unless ${ownerName.ifBlank { "Ashish" }} taps Ignore"
                                        } else {
                                            "पहले ${ownerName.ifBlank { "Ashish" }} से अनुमति • Tap Answer with RADHA"
                                        }
                                    }
                                    LiveCallPhase.ACTIVE_SPEAKING_GREETING -> "Speaking \"मैं RADHA बोल रही हूँ\" on speakerphone…"
                                    LiveCallPhase.ACTIVE_LISTENING_CALLER -> "Listening to caller…"
                                    LiveCallPhase.ACTIVE_THINKING_REPLY -> "RADHA is generating reply…"
                                    LiveCallPhase.ACTIVE_SPEAKING_REPLY -> "Speaking reply on speakerphone…"
                                    LiveCallPhase.SUMMARY_READY -> "Call summary ready"
                                    LiveCallPhase.ERROR -> callState.errorMessage ?: "Call assistant issue"
                                    LiveCallPhase.IDLE -> ""
                                }
                                Text(
                                    text = subtitle,
                                    style = MaterialTheme.typography.bodyMedium.copy(
                                        fontFamily = fontFamilyForText(subtitle)
                                    ),
                                    color = accent
                                )
                            }
                        }
                    }

                    if (callState.lastCallerTranscript.isNotBlank() && callState.isCallConversationActive) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Caller: ${callState.lastCallerTranscript}",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontFamilyForText(callState.lastCallerTranscript)
                            ),
                            color = SoftSlate,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (callState.isRingingPrompt) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = onAnswerWithRadha,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = ElectricCyan,
                                    contentColor = SpaceBlack
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("answer_with_radha_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.call_answer_with_radha),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            OutlinedButton(
                                onClick = onIgnorePrompt,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, SoftSlate.copy(alpha = 0.5f)),
                                modifier = Modifier.testTag("ignore_call_prompt_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.call_ignore_prompt),
                                    color = StarlightWhite,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    } else {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = onManualTakeover,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.75f)),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("manual_takeover_button")
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.PhoneForwarded,
                                    contentDescription = null,
                                    tint = ElectricCyan,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.call_manual_takeover),
                                    color = ElectricCyan,
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                            Button(
                                onClick = onEndCall,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = CoralError,
                                    contentColor = StarlightWhite
                                ),
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("end_call_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.CallEnd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = stringResource(R.string.call_end_call),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LanguageQuickSelector(
    selected: AssistantLanguage,
    onSelect: (AssistantLanguage) -> Unit,
    wakeWordEnabled: Boolean = false,
    isWakeWordListening: Boolean = false,
    onToggleWakeWord: (() -> Unit)? = null,
    memoryCount: Int = 0,
    onOpenMemory: (() -> Unit)? = null,
    onOpenAppControl: (() -> Unit)? = null,
    callSummaryCount: Int = 0,
    onOpenCallSummaries: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onToggleWakeWord != null) {
            val wakeColor = if (wakeWordEnabled) EmeraldPulse else SoftSlate
            Surface(
                shape = CircleShape,
                color = if (wakeWordEnabled) EmeraldPulse.copy(alpha = 0.16f) else MidnightNavy.copy(alpha = 0.72f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (wakeWordEnabled) EmeraldPulse.copy(alpha = 0.75f) else CyanGlow.copy(alpha = 0.32f)
                ),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("wake_word_chip")
                    .clickable { onToggleWakeWord() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(
                                when {
                                    isWakeWordListening -> EmeraldPulse
                                    wakeWordEnabled -> ElectricCyan
                                    else -> SoftSlate.copy(alpha = 0.45f)
                                }
                            )
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (wakeWordEnabled) "Hey AI / RADHA • ON" else "Hey AI / RADHA",
                        style = MaterialTheme.typography.labelLarge,
                        color = wakeColor
                    )
                }
            }
        }

        if (onOpenMemory != null) {
            Surface(
                shape = CircleShape,
                color = LuminousViolet.copy(alpha = 0.16f),
                border = BorderStroke(1.dp, NeonPurple.copy(alpha = 0.55f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("memory_chip")
                    .clickable { onOpenMemory() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Psychology,
                        contentDescription = null,
                        tint = NeonPurple,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (memoryCount > 0) "Memory ($memoryCount)" else "Memory",
                        style = MaterialTheme.typography.labelLarge,
                        color = StarlightWhite
                    )
                }
            }
        }

        if (onOpenAppControl != null) {
            Surface(
                shape = CircleShape,
                color = ElectricBlue.copy(alpha = 0.18f),
                border = BorderStroke(1.dp, CyanGlow.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("app_control_chip")
                    .clickable { onOpenAppControl() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Apps,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = "App Control",
                        style = MaterialTheme.typography.labelLarge,
                        color = StarlightWhite
                    )
                }
            }
        }

        if (onOpenCallSummaries != null) {
            Surface(
                shape = CircleShape,
                color = MidnightNavy.copy(alpha = 0.78f),
                border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.45f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("call_summary_chip")
                    .clickable { onOpenCallSummaries() }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 11.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Summarize,
                        contentDescription = null,
                        tint = EmeraldPulse,
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = if (callSummaryCount > 0) "Calls ($callSummaryCount)" else "Call Summaries",
                        style = MaterialTheme.typography.labelLarge,
                        color = StarlightWhite
                    )
                }
            }
        }

        AssistantLanguage.entries.forEach { lang ->
            val isSelected = lang == selected
            val shortLabel = when (lang) {
                AssistantLanguage.AUTO -> "Auto (HI / EN)"
                AssistantLanguage.HINDI -> "हिन्दी"
                AssistantLanguage.ENGLISH -> "English"
            }
            Surface(
                shape = CircleShape,
                color = if (isSelected) ElectricCyan.copy(alpha = 0.18f) else MidnightNavy.copy(alpha = 0.72f),
                border = BorderStroke(
                    width = 1.dp,
                    color = if (isSelected) ElectricCyan.copy(alpha = 0.75f) else GlassBorder.copy(alpha = 0.25f)
                ),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("lang_chip_${lang.name.lowercase()}")
                    .clickable { onSelect(lang) }
            ) {
                Text(
                    text = shortLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontFamily = fontFamilyForText(shortLabel)
                    ),
                    color = if (isSelected) ElectricCyan else SoftSlate,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable
fun ChatMessageBubble(
    message: ChatMessage,
    isSpeakingThis: Boolean,
    onToggleSpeak: () -> Unit,
    modifier: Modifier = Modifier
) {
    val isUser = message.isUser
    val bubbleShape = if (isUser) {
        RoundedCornerShape(topStart = 20.dp, topEnd = 6.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    } else {
        RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)
    }

    val borderBrush = if (isUser) {
        Brush.linearGradient(
            colors = listOf(ElectricBlue.copy(alpha = 0.75f), MagentaGlow.copy(alpha = 0.65f))
        )
    } else {
        Brush.linearGradient(
            colors = listOf(ElectricCyan.copy(alpha = 0.65f), NeonPurple.copy(alpha = 0.45f))
        )
    }

    val containerColor = if (isUser) {
        ElevatedNavy.copy(alpha = 0.85f)
    } else {
        MidnightNavy.copy(alpha = 0.82f)
    }

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = if (isUser) Alignment.CenterEnd else Alignment.CenterStart
    ) {
        Surface(
            shape = bubbleShape,
            color = containerColor,
            border = BorderStroke(1.dp, borderBrush),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.90f)
                .testTag(if (isUser) "user_message_${message.id}" else "assistant_message_${message.id}")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (!isUser) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.linearGradient(
                                            listOf(ElectricCyan, MagentaGlow)
                                        )
                                    )
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                        }
                        Text(
                            text = if (isUser) "Ashish" else "RADHA",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isUser) NeonPurple else ElectricCyan,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = formatTimestamp(message.timestamp),
                            style = MaterialTheme.typography.labelSmall,
                            color = SoftSlate.copy(alpha = 0.7f)
                        )
                        if (!isUser) {
                            Spacer(modifier = Modifier.width(4.dp))
                            IconButton(
                                onClick = onToggleSpeak,
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("speak_button_${message.id}")
                            ) {
                                Icon(
                                    imageVector = if (isSpeakingThis) {
                                        Icons.Rounded.StopCircle
                                    } else {
                                        Icons.AutoMirrored.Rounded.VolumeUp
                                    },
                                    contentDescription = if (isSpeakingThis) {
                                        stringResource(R.string.cd_stop_speaking)
                                    } else {
                                        stringResource(R.string.cd_speak_message)
                                    },
                                    tint = if (isSpeakingThis) EmeraldPulse else ElectricCyan,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        fontFamily = fontFamilyForText(message.text)
                    ),
                    color = StarlightWhite
                )
            }
        }
    }
}

@Composable
fun StreamingOrThinkingBubble(
    streamingText: String,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "thinking_dots")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot_pulse"
    )

    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.CenterStart
    ) {
        Surface(
            shape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp),
            color = MidnightNavy.copy(alpha = 0.88f),
            border = BorderStroke(
                1.dp,
                Brush.linearGradient(listOf(NeonPurple.copy(alpha = 0.75f), ElectricCyan.copy(alpha = 0.65f)))
            ),
            modifier = Modifier
                .widthIn(max = 520.dp)
                .fillMaxWidth(0.90f)
                .testTag("thinking_bubble")
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MagentaGlow,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (streamingText.isBlank()) "RADHA is thinking…" else "RADHA",
                        style = MaterialTheme.typography.labelSmall,
                        color = NeonPurple
                    )
                }
                Spacer(modifier = Modifier.height(6.dp))
                if (streamingText.isBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        repeat(3) { idx ->
                            val alpha = ((pulse + idx * 0.25f) % 1f).coerceIn(0.3f, 1f)
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(ElectricCyan.copy(alpha = alpha))
                            )
                        }
                    }
                } else {
                    Text(
                        text = streamingText,
                        style = MaterialTheme.typography.bodyLarge.copy(
                            fontFamily = fontFamilyForText(streamingText)
                        ),
                        color = StarlightWhite
                    )
                }
            }
        }
    }
}

@Composable
fun StarterSuggestionChips(
    onPromptClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val suggestions = listOf(
        "आज का मेरा दिन कैसे बेहतर बनाऊँ?",
        "Help me organize my daily routine",
        "एक सुंदर प्रेरक सुविचार सुनाओ",
        "Explain AI simply in Hindi"
    )

    Row(
        modifier = modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        suggestions.forEachIndexed { index, prompt ->
            Surface(
                shape = CircleShape,
                color = MidnightNavy.copy(alpha = 0.85f),
                border = BorderStroke(
                    width = 1.dp,
                    brush = Brush.linearGradient(
                        listOf(CyanGlow.copy(alpha = 0.45f), NeonPurple.copy(alpha = 0.45f))
                    )
                ),
                modifier = Modifier
                    .clip(CircleShape)
                    .testTag("starter_chip_$index")
                    .clickable { onPromptClick(prompt) }
            ) {
                Text(
                    text = prompt,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = fontFamilyForText(prompt)
                    ),
                    color = StarlightWhite,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
fun ListeningTranscriptBanner(
    visible: Boolean,
    partialTranscript: String,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = ElectricCyan.copy(alpha = 0.14f),
            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.65f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .testTag("listening_banner")
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = partialTranscript.ifBlank { stringResource(R.string.listening_hint) },
                    style = MaterialTheme.typography.bodyMedium.copy(
                        fontFamily = fontFamilyForText(partialTranscript)
                    ),
                    color = StarlightWhite,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun ActionStatusBanner(
    message: String?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = message != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        if (message != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = EmeraldPulse.copy(alpha = 0.14f),
                border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.55f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("action_status_banner")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = EmeraldPulse,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = message,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = fontFamilyForText(message)
                        ),
                        color = StarlightWhite,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dismiss_action_banner_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_dismiss),
                            tint = SoftSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun ErrorBanner(
    errorMessage: String?,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = errorMessage != null,
        enter = fadeIn() + expandVertically(),
        exit = fadeOut() + shrinkVertically(),
        modifier = modifier
    ) {
        if (errorMessage != null) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = CoralErrorSurface,
                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.65f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .testTag("error_banner")
            ) {
                Row(
                    modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = CoralError,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = errorMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = StarlightWhite,
                        modifier = Modifier.weight(1f)
                    )
                    if (canRetry) {
                        TextButton(
                            onClick = onRetry,
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                            modifier = Modifier.testTag("retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.cd_retry),
                                tint = ElectricCyan,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "Retry",
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan
                            )
                        }
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .minimumInteractiveComponentSize()
                            .testTag("dismiss_error_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = stringResource(R.string.cd_dismiss),
                            tint = SoftSlate,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun FuturisticComposerBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    isThinking: Boolean,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = MidnightNavy.copy(alpha = 0.86f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                colors = listOf(
                    CyanGlow.copy(alpha = 0.5f),
                    NeonPurple.copy(alpha = 0.5f)
                )
            )
        ),
        tonalElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 6.dp, top = 2.dp, bottom = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = onInputChange,
                modifier = Modifier
                    .weight(1f)
                    .testTag("chat_input_field"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.input_placeholder),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftSlate.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    fontFamily = fontFamilyForText(inputText),
                    color = StarlightWhite
                ),
                singleLine = false,
                maxLines = 3,
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences,
                    imeAction = ImeAction.Send
                ),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotBlank() && !isThinking) onSend()
                    }
                ),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = Color.Transparent,
                    unfocusedBorderColor = Color.Transparent,
                    focusedContainerColor = Color.Transparent,
                    unfocusedContainerColor = Color.Transparent,
                    cursorColor = ElectricCyan
                )
            )

            Spacer(modifier = Modifier.width(6.dp))

            val canSend = inputText.isNotBlank() && !isThinking
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(
                        brush = if (canSend) {
                            Brush.linearGradient(listOf(ElectricCyan, ElectricBlue, MagentaGlow))
                        } else {
                            Brush.linearGradient(listOf(ElevatedNavy, MidnightNavy))
                        }
                    )
                    .border(
                        width = 1.dp,
                        color = if (canSend) StarlightWhite.copy(alpha = 0.5f) else CyanGlow.copy(alpha = 0.25f),
                        shape = CircleShape
                    )
                    .testTag("send_button")
                    .clickable(enabled = canSend, onClick = onSend)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Send,
                    contentDescription = stringResource(R.string.cd_send_message),
                    tint = if (canSend) StarlightWhite else SoftSlate.copy(alpha = 0.45f),
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

private fun formatTimestamp(epochMillis: Long): String {
    val formatter = SimpleDateFormat("hh:mm a", Locale.getDefault())
    return formatter.format(Date(epochMillis))
}
