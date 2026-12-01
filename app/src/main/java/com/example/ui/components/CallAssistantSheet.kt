package com.example.ui.components

import android.os.Build
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CallApprovalMode
import com.example.data.CallPermissionStatus
import com.example.data.RadhaDefaults
import com.example.data.UserSettings
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.fontFamilyForText

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CallAssistantBottomSheet(
    settings: UserSettings,
    permissionStatus: CallPermissionStatus,
    callSummaryCount: Int = 0,
    onOpenCallSummaries: () -> Unit = {},
    onRequestPermissions: () -> Unit,
    onRequestCallScreeningRole: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onApprovalModeChange: (CallApprovalMode) -> Unit,
    onAutoDelayChange: (Int) -> Unit,
    onSpeakerphoneChange: (Boolean) -> Unit,
    onGreetingSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var greetingDraft by remember(settings.callGreeting) {
        mutableStateOf(settings.callGreeting)
    }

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
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.PhoneInTalk,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.call_assist_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = StarlightWhite
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            val owner = settings.ownerName.ifBlank { RadhaDefaults.DEFAULT_OWNER_NAME }
            Text(
                text = "With $owner's permission, RADHA detects incoming calls, asks first, picks up, and speaks naturally.",
                style = MaterialTheme.typography.bodyMedium,
                color = SoftSlate
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Master Enable Card (strictly permission-gated)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MidnightNavy,
                border = BorderStroke(
                    1.dp,
                    if (settings.callAssistantEnabled && permissionStatus.allCoreGranted) {
                        EmeraldPulse.copy(alpha = 0.65f)
                    } else {
                        GlassBorder.copy(alpha = 0.35f)
                    }
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.call_assist_enable_label),
                            style = MaterialTheme.typography.titleMedium,
                            color = StarlightWhite
                        )
                        Text(
                            text = stringResource(R.string.call_assist_enable_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSlate
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = settings.callAssistantEnabled && permissionStatus.allCoreGranted,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !permissionStatus.allCoreGranted) {
                                onRequestPermissions()
                            } else {
                                onToggleEnabled(wantEnable)
                            }
                        },
                        modifier = Modifier.testTag("call_assistant_enable_switch"),
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SpaceBlack,
                            checkedTrackColor = EmeraldPulse,
                            uncheckedThumbColor = SoftSlate,
                            uncheckedTrackColor = ElevatedNavy
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Permissions Checklist
            Text(
                text = stringResource(R.string.call_assist_permissions_title),
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan
            )
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MidnightNavy,
                border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    PermissionRow("Detect Incoming Calls (Phone State)", permissionStatus.readPhoneState)
                    PermissionRow("Pick Up Calls (Answer Phone Calls)", permissionStatus.answerPhoneCalls)
                    PermissionRow("Listen to Caller (Microphone)", permissionStatus.recordAudio)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        PermissionRow("Call Permission Prompts (Notifications)", permissionStatus.postNotifications)
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    if (!permissionStatus.allCoreGranted) {
                        Button(
                            onClick = onRequestPermissions,
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = SpaceBlack
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("grant_call_permissions_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.call_assist_grant_permissions),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.CheckCircle,
                                contentDescription = null,
                                tint = EmeraldPulse,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = stringResource(R.string.call_assist_all_granted),
                                style = MaterialTheme.typography.labelLarge,
                                color = EmeraldPulse
                            )
                        }
                    }

                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = onRequestCallScreeningRole,
                            enabled = !permissionStatus.callScreeningRoleHeld,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (permissionStatus.callScreeningRoleHeld) {
                                    EmeraldPulse.copy(alpha = 0.5f)
                                } else {
                                    LuminousViolet.copy(alpha = 0.6f)
                                }
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("call_screening_role_button")
                        ) {
                            Text(
                                text = if (permissionStatus.callScreeningRoleHeld) {
                                    stringResource(R.string.call_assist_role_granted)
                                } else {
                                    stringResource(R.string.call_assist_role_button)
                                },
                                color = if (permissionStatus.callScreeningRoleHeld) EmeraldPulse else StarlightWhite,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(18.dp))

            // Pickup Permission Mode
            Text(
                text = stringResource(R.string.call_assist_mode_title),
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan
            )
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MidnightNavy,
                border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    CallApprovalMode.entries.forEachIndexed { index, mode ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("call_mode_${mode.name.lowercase()}")
                                .clickable { onApprovalModeChange(mode) }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.callApprovalMode == mode,
                                onClick = { onApprovalModeChange(mode) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = ElectricCyan,
                                    unselectedColor = SoftSlate
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = mode.title,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = StarlightWhite
                                )
                                Text(
                                    text = mode.description,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = SoftSlate
                                )
                            }
                        }
                        if (index < CallApprovalMode.entries.lastIndex) {
                            HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                        }
                    }

                    if (settings.callApprovalMode == CallApprovalMode.AUTO_AFTER_DELAY) {
                        HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = stringResource(R.string.call_assist_delay_label),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = StarlightWhite
                                )
                                Text(
                                    text = "${settings.callAutoAnswerDelaySec}s",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = ElectricCyan
                                )
                            }
                            Slider(
                                value = settings.callAutoAnswerDelaySec.toFloat(),
                                onValueChange = { onAutoDelayChange(it.toInt()) },
                                valueRange = 3f..15f,
                                steps = 11,
                                colors = SliderDefaults.colors(
                                    thumbColor = ElectricCyan,
                                    activeTrackColor = ElectricCyan,
                                    inactiveTrackColor = ElevatedNavy
                                )
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Speakerphone Setting
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MidnightNavy,
                border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(R.string.call_assist_speaker_label),
                            style = MaterialTheme.typography.bodyLarge,
                            color = StarlightWhite
                        )
                        Text(
                            text = stringResource(R.string.call_assist_speaker_desc),
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSlate
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Switch(
                        checked = settings.callUseSpeakerphone,
                        onCheckedChange = onSpeakerphoneChange,
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = SpaceBlack,
                            checkedTrackColor = ElectricCyan,
                            uncheckedThumbColor = SoftSlate,
                            uncheckedTrackColor = ElevatedNavy
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Custom Call Greeting
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.call_assist_greeting_label),
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricCyan
                )
                TextButton(
                    onClick = {
                        greetingDraft = RadhaDefaults.DEFAULT_CALL_GREETING
                        onGreetingSave(RadhaDefaults.DEFAULT_CALL_GREETING)
                    }
                ) {
                    Text(
                        text = stringResource(R.string.call_assist_reset_greeting),
                        style = MaterialTheme.typography.labelLarge,
                        color = LuminousViolet
                    )
                }
            }

            OutlinedTextField(
                value = greetingDraft,
                onValueChange = { greetingDraft = it },
                modifier = Modifier.fillMaxWidth(),
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontFamily = fontFamilyForText(greetingDraft),
                    color = StarlightWhite
                ),
                minLines = 2,
                maxLines = 4,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = ElectricCyan,
                    unfocusedBorderColor = GlassBorder.copy(alpha = 0.5f),
                    focusedContainerColor = MidnightNavy,
                    unfocusedContainerColor = MidnightNavy,
                    cursorColor = ElectricCyan
                )
            )
            if (greetingDraft.trim() != settings.callGreeting.trim()) {
                Spacer(modifier = Modifier.height(8.dp))
                Button(
                    onClick = { onGreetingSave(greetingDraft) },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = LuminousViolet,
                        contentColor = StarlightWhite
                    ),
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Text("Save Greeting", style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Honest Android Platform Limitation Note
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = ElevatedNavy.copy(alpha = 0.7f),
                border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.3f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Filled.Info,
                        contentDescription = null,
                        tint = ElectricCyan,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = stringResource(R.string.call_assist_platform_note),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SoftSlate
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedButton(
                onClick = {
                    onDismiss()
                    onOpenCallSummaries()
                },
                shape = CircleShape,
                border = BorderStroke(1.dp, EmeraldPulse.copy(alpha = 0.6f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("open_call_summaries_from_sheet")
            ) {
                Text(
                    text = "View Call Summaries ($callSummaryCount)",
                    color = EmeraldPulse,
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }
}

@Composable
private fun PermissionRow(label: String, granted: Boolean) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = StarlightWhite,
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Icon(
            imageVector = if (granted) Icons.Filled.CheckCircle else Icons.Filled.WarningAmber,
            contentDescription = if (granted) "Granted" else "Required",
            tint = if (granted) EmeraldPulse else AmberWarning,
            modifier = Modifier.size(18.dp)
        )
    }
}
