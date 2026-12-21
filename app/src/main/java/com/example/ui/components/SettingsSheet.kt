package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material3.AlertDialog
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
import com.example.data.AssistantLanguage
import com.example.data.UserSettings
import com.example.data.VoicePersona
import com.example.ui.theme.CoralError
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
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsBottomSheet(
    settings: UserSettings,
    activeVoiceLabel: String? = null,
    isWakeWordListening: Boolean = false,
    isIgnoringBatteryOptimizations: Boolean = false,
    isAccessibilityEnabled: Boolean = false,
    isDefaultLauncher: Boolean = false,
    onOwnerNameSave: (String) -> Unit,
    onWakeWordToggle: (Boolean) -> Unit,
    onOpenBatterySettings: () -> Unit = {},
    onOpenAccessibilitySettings: () -> Unit = {},
    onOpenAppInfoSettings: () -> Unit = {},
    onRequestDefaultLauncher: () -> Unit = {},
    onLanguageChange: (AssistantLanguage) -> Unit,
    onHumanAiVoiceChange: (Boolean) -> Unit = {},
    onVoicePersonaChange: (VoicePersona) -> Unit = {},
    onFemaleVoiceChange: (Boolean) -> Unit,
    onAutoSpeakChange: (Boolean) -> Unit,
    onSpeechRateChange: (Float) -> Unit,
    onSpeechPitchChange: (Float) -> Unit,
    onDeleteAllHistory: () -> Unit,
    onDismiss: () -> Unit
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var showConfirmDeleteAll by remember { mutableStateOf(false) }
    var ownerDraft by remember(settings.ownerName) { mutableStateOf(settings.ownerName) }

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
            Text(
                text = stringResource(R.string.settings_title),
                style = MaterialTheme.typography.titleLarge,
                color = StarlightWhite
            )

            Spacer(modifier = Modifier.height(16.dp))

            // Assistant & Owner Profile Section
            Text(
                text = stringResource(R.string.settings_profile_title),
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
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_assistant_name_row"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Assistant Name",
                            style = MaterialTheme.typography.bodyMedium,
                            color = SoftSlate
                        )
                        Surface(
                            shape = CircleShape,
                            color = ElectricCyan.copy(alpha = 0.14f),
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f))
                        ) {
                            Text(
                                text = settings.assistantName,
                                style = MaterialTheme.typography.labelLarge,
                                color = ElectricCyan,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = ownerDraft,
                        onValueChange = { ownerDraft = it },
                        label = { Text(stringResource(R.string.settings_owner_label)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("settings_owner_input"),
                        shape = RoundedCornerShape(14.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = ElectricCyan,
                            unfocusedBorderColor = GlassBorder.copy(alpha = 0.5f),
                            focusedLabelColor = ElectricCyan,
                            unfocusedLabelColor = SoftSlate,
                            focusedTextColor = StarlightWhite,
                            unfocusedTextColor = StarlightWhite,
                            cursorColor = ElectricCyan
                        )
                    )
                    if (ownerDraft.trim() != settings.ownerName.trim() && ownerDraft.isNotBlank()) {
                        Spacer(modifier = Modifier.height(8.dp))
                        Button(
                            onClick = { onOwnerNameSave(ownerDraft) },
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = ElectricCyan,
                                contentColor = SpaceBlack
                            ),
                            modifier = Modifier
                                .align(Alignment.End)
                                .testTag("settings_owner_save_button")
                        ) {
                            Text("Save Owner", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Phase 2 • Hey RADHA Wake Section
            Text(
                text = stringResource(R.string.settings_wake_title),
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan
            )
            Spacer(modifier = Modifier.height(8.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MidnightNavy,
                border = BorderStroke(
                    1.dp,
                    if (settings.wakeWordEnabled) EmeraldPulse.copy(alpha = 0.6f) else GlassBorder.copy(alpha = 0.35f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_wake_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                            Text(
                                text = if (isWakeWordListening) {
                                    "Active now — say \"Hey AI\" or \"Hey RADHA\""
                                } else {
                                    stringResource(R.string.settings_wake_desc)
                                },
                                style = MaterialTheme.typography.bodyMedium,
                                color = if (isWakeWordListening) EmeraldPulse else SoftSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.wakeWordEnabled,
                            onCheckedChange = onWakeWordToggle,
                            modifier = Modifier.testTag("settings_wake_word_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SpaceBlack,
                                checkedTrackColor = EmeraldPulse,
                                uncheckedThumbColor = SoftSlate,
                                uncheckedTrackColor = ElevatedNavy
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // Battery Optimization Guidance Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.battery_opt_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = StarlightWhite
                            )
                            Text(
                                text = if (isIgnoringBatteryOptimizations) {
                                    stringResource(R.string.battery_opt_unrestricted)
                                } else {
                                    stringResource(R.string.battery_opt_restricted)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isIgnoringBatteryOptimizations) EmeraldPulse else SoftSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        OutlinedButton(
                            onClick = onOpenBatterySettings,
                            shape = CircleShape,
                            border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.45f)),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = ElectricCyan),
                            modifier = Modifier.testTag("settings_battery_opt_button")
                        ) {
                            Text(
                                text = stringResource(R.string.battery_opt_button),
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // AI Screen Control (Accessibility Service + Android 13+ Restricted Setting helper)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = stringResource(R.string.screen_control_title),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarlightWhite
                        )
                        Text(
                            text = if (isAccessibilityEnabled) {
                                stringResource(R.string.screen_control_active)
                            } else {
                                stringResource(R.string.screen_control_inactive)
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isAccessibilityEnabled) EmeraldPulse else CoralError
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = onOpenAccessibilitySettings,
                                shape = CircleShape,
                                border = BorderStroke(
                                    1.dp,
                                    if (isAccessibilityEnabled) EmeraldPulse.copy(alpha = 0.6f) else ElectricCyan.copy(alpha = 0.55f)
                                ),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (isAccessibilityEnabled) EmeraldPulse else ElectricCyan
                                ),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_accessibility_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.screen_control_enable_button),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                            OutlinedButton(
                                onClick = onOpenAppInfoSettings,
                                shape = CircleShape,
                                border = BorderStroke(1.dp, LuminousViolet.copy(alpha = 0.55f)),
                                colors = ButtonDefaults.outlinedButtonColors(contentColor = StarlightWhite),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("settings_app_info_button")
                            ) {
                                Text(
                                    text = stringResource(R.string.screen_control_app_info_button),
                                    style = MaterialTheme.typography.labelSmall
                                )
                            }
                        }
                        if (!isAccessibilityEnabled) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = stringResource(R.string.screen_control_restricted_hint),
                                style = MaterialTheme.typography.labelSmall,
                                color = SoftSlate
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(12.dp))

                    // Default Home Launcher Row
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_launcher_title),
                                style = MaterialTheme.typography.bodyMedium,
                                color = StarlightWhite
                            )
                            Text(
                                text = if (isDefaultLauncher) {
                                    stringResource(R.string.settings_launcher_active)
                                } else {
                                    stringResource(R.string.settings_launcher_inactive)
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = if (isDefaultLauncher) EmeraldPulse else ElectricCyan
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        OutlinedButton(
                            onClick = onRequestDefaultLauncher,
                            shape = CircleShape,
                            border = BorderStroke(
                                1.dp,
                                if (isDefaultLauncher) EmeraldPulse.copy(alpha = 0.6f) else ElectricCyan.copy(alpha = 0.6f)
                            ),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (isDefaultLauncher) EmeraldPulse else ElectricCyan
                            ),
                            modifier = Modifier.testTag("settings_default_launcher_button")
                        ) {
                            Text(
                                text = if (isDefaultLauncher) {
                                    stringResource(R.string.settings_launcher_manage_button)
                                } else {
                                    stringResource(R.string.settings_launcher_set_button)
                                },
                                style = MaterialTheme.typography.labelMedium
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Language Section
            Text(
                text = stringResource(R.string.settings_language_title),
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
                    AssistantLanguage.entries.forEachIndexed { index, language ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .testTag("settings_lang_${language.name.lowercase()}")
                                .clickable { onLanguageChange(language) }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = settings.language == language,
                                onClick = { onLanguageChange(language) },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = ElectricCyan,
                                    unselectedColor = SoftSlate
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = language.label,
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                        }
                        if (index < AssistantLanguage.entries.lastIndex) {
                            HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Voice Output Section (महिला, प्राकृतिक)
            Text(
                text = stringResource(R.string.settings_voice_output_title),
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
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_human_ai_voice_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                            Text(
                                text = stringResource(R.string.settings_human_ai_voice_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SoftSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.humanAiVoiceEnabled,
                            onCheckedChange = onHumanAiVoiceChange,
                            modifier = Modifier.testTag("settings_human_ai_voice_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SpaceBlack,
                                checkedTrackColor = EmeraldPulse,
                                uncheckedThumbColor = SoftSlate,
                                uncheckedTrackColor = ElevatedNavy
                            )
                        )
                    }

                    if (settings.humanAiVoiceEnabled) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = stringResource(R.string.settings_voice_persona_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            VoicePersona.entries.forEach { persona ->
                                val selected = persona == settings.voicePersona
                                Surface(
                                    shape = CircleShape,
                                    color = if (selected) LuminousViolet.copy(alpha = 0.24f) else ElevatedNavy,
                                    border = BorderStroke(
                                        1.dp,
                                        if (selected) LuminousViolet else GlassBorder.copy(alpha = 0.35f)
                                    ),
                                    modifier = Modifier
                                        .clip(CircleShape)
                                        .testTag("voice_persona_${persona.name.lowercase()}")
                                        .clickable { onVoicePersonaChange(persona) }
                                ) {
                                    Text(
                                        text = persona.label,
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) StarlightWhite else SoftSlate,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_female_voice_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                            Text(
                                text = stringResource(R.string.settings_female_voice_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SoftSlate
                            )
                            if (!activeVoiceLabel.isNullOrBlank()) {
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = "Active Voice: $activeVoiceLabel",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = ElectricCyan
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.femaleVoicePreferred,
                            onCheckedChange = onFemaleVoiceChange,
                            modifier = Modifier.testTag("settings_female_voice_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SpaceBlack,
                                checkedTrackColor = ElectricCyan,
                                uncheckedThumbColor = SoftSlate,
                                uncheckedTrackColor = ElevatedNavy
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(R.string.settings_auto_speak_label),
                                style = MaterialTheme.typography.bodyLarge,
                                color = StarlightWhite
                            )
                            Text(
                                text = stringResource(R.string.settings_auto_speak_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = SoftSlate
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Switch(
                            checked = settings.autoSpeak,
                            onCheckedChange = onAutoSpeakChange,
                            modifier = Modifier.testTag("settings_auto_speak_switch"),
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = SpaceBlack,
                                checkedTrackColor = ElectricCyan,
                                uncheckedThumbColor = SoftSlate,
                                uncheckedTrackColor = ElevatedNavy
                            )
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.15f))
                    Spacer(modifier = Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speech_rate_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarlightWhite
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.speechRate),
                            style = MaterialTheme.typography.labelLarge,
                            color = ElectricCyan
                        )
                    }
                    Slider(
                        value = settings.speechRate,
                        onValueChange = onSpeechRateChange,
                        valueRange = 0.75f..1.5f,
                        colors = SliderDefaults.colors(
                            thumbColor = ElectricCyan,
                            activeTrackColor = ElectricCyan,
                            inactiveTrackColor = ElevatedNavy
                        ),
                        modifier = Modifier.testTag("settings_speech_rate_slider")
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = stringResource(R.string.settings_speech_pitch_label),
                            style = MaterialTheme.typography.bodyMedium,
                            color = StarlightWhite
                        )
                        Text(
                            text = String.format(Locale.US, "%.2fx", settings.speechPitch),
                            style = MaterialTheme.typography.labelLarge,
                            color = LuminousViolet
                        )
                    }
                    Slider(
                        value = settings.speechPitch,
                        onValueChange = onSpeechPitchChange,
                        valueRange = 0.8f..1.25f,
                        colors = SliderDefaults.colors(
                            thumbColor = LuminousViolet,
                            activeTrackColor = LuminousViolet,
                            inactiveTrackColor = ElevatedNavy
                        ),
                        modifier = Modifier.testTag("settings_speech_pitch_slider")
                    )
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Local Storage Section
            Text(
                text = stringResource(R.string.settings_storage_title),
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan
            )
            Spacer(modifier = Modifier.height(8.dp))

            OutlinedButton(
                onClick = { showConfirmDeleteAll = true },
                shape = RoundedCornerShape(14.dp),
                border = BorderStroke(1.dp, CoralError.copy(alpha = 0.6f)),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = CoralError),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("delete_all_history_button")
            ) {
                Icon(imageVector = Icons.Filled.DeleteForever, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.settings_clear_all_history),
                    style = MaterialTheme.typography.labelLarge
                )
            }
        }
    }

    if (showConfirmDeleteAll) {
        AlertDialog(
            onDismissRequest = { showConfirmDeleteAll = false },
            containerColor = DeepNavy,
            titleContentColor = StarlightWhite,
            textContentColor = SoftSlate,
            title = { Text(stringResource(R.string.settings_clear_all_confirm_title)) },
            text = { Text(stringResource(R.string.settings_clear_all_confirm_msg)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDeleteAll = false
                        onDeleteAllHistory()
                        onDismiss()
                    },
                    modifier = Modifier.testTag("confirm_delete_all_button")
                ) {
                    Text(stringResource(R.string.settings_delete_all), color = CoralError)
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDeleteAll = false }) {
                    Text(stringResource(R.string.cancel), color = SoftSlate)
                }
            }
        )
    }
}
