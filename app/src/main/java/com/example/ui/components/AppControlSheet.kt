package com.example.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AccessibilityNew
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.control.AppControlCommand
import com.example.control.ConnectedAppStatus
import com.example.control.QuickAppAction
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.fontFamilyForText

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppControlBottomSheet(
    quickActions: List<QuickAppAction>,
    connectedApps: List<ConnectedAppStatus> = emptyList(),
    isAccessibilityEnabled: Boolean = false,
    onOpenAccessibilitySettings: () -> Unit = {},
    onExecuteAction: (AppControlCommand) -> Unit,
    onRunVoiceExample: (String) -> Unit,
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
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.Apps,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = stringResource(R.string.app_control_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = StarlightWhite
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.app_control_subtitle),
                style = MaterialTheme.typography.bodyMedium,
                color = SoftSlate
            )

            Spacer(modifier = Modifier.height(14.dp))

            // Accessibility AI Screen Control Status Card
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MidnightNavy,
                border = BorderStroke(
                    1.dp,
                    if (isAccessibilityEnabled) EmeraldPulse.copy(alpha = 0.65f) else AmberWarning.copy(alpha = 0.55f)
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccessibilityNew,
                            contentDescription = null,
                            tint = if (isAccessibilityEnabled) EmeraldPulse else AmberWarning,
                            modifier = Modifier.size(22.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(R.string.accessibility_permission_title),
                                style = MaterialTheme.typography.titleSmall,
                                color = StarlightWhite
                            )
                            Text(
                                text = if (isAccessibilityEnabled) {
                                    stringResource(R.string.accessibility_permission_active)
                                } else {
                                    "Enable to let RADHA scroll, tap, search & read screens"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (isAccessibilityEnabled) EmeraldPulse else SoftSlate
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    OutlinedButton(
                        onClick = {
                            onOpenAccessibilitySettings()
                            onDismiss()
                        },
                        shape = CircleShape,
                        border = BorderStroke(
                            1.dp,
                            if (isAccessibilityEnabled) EmeraldPulse.copy(alpha = 0.55f) else ElectricCyan.copy(alpha = 0.65f)
                        ),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = if (isAccessibilityEnabled) EmeraldPulse else ElectricCyan
                        ),
                        modifier = Modifier.testTag("app_control_accessibility_button")
                    ) {
                        Text(
                            text = if (isAccessibilityEnabled) "Manage" else "Enable",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = "Quick Device & App Actions",
                style = MaterialTheme.typography.titleMedium,
                color = ElectricCyan
            )
            Spacer(modifier = Modifier.height(10.dp))

            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                maxItemsInEachRow = 2
            ) {
                quickActions.forEach { action ->
                    val icon = when (action.id) {
                        "flashlight_on" -> Icons.Filled.FlashlightOn
                        "flashlight_off" -> Icons.Filled.FlashlightOff
                        "volume_up" -> Icons.AutoMirrored.Filled.VolumeUp
                        "volume_down" -> Icons.AutoMirrored.Filled.VolumeDown
                        "camera" -> Icons.Filled.CameraAlt
                        "wifi" -> Icons.Filled.Wifi
                        "bluetooth" -> Icons.Filled.Bluetooth
                        "settings" -> Icons.Filled.Settings
                        "youtube" -> Icons.Filled.PlayCircle
                        "maps" -> Icons.Filled.Map
                        "timer_5m" -> Icons.Filled.Timer
                        else -> Icons.AutoMirrored.Filled.OpenInNew
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MidnightNavy,
                        border = BorderStroke(1.dp, GlassBorder.copy(alpha = 0.4f)),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .testTag("quick_app_${action.id}")
                            .clickable {
                                onExecuteAction(action.command)
                                onDismiss()
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = icon,
                                contentDescription = action.title,
                                tint = ElectricCyan,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Column {
                                Text(
                                    text = action.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = StarlightWhite
                                )
                                Text(
                                    text = action.subtitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = SoftSlate
                                )
                            }
                        }
                    }
                }
            }

            if (connectedApps.isNotEmpty()) {
                Spacer(modifier = Modifier.height(20.dp))
                Text(
                    text = "Connected Apps",
                    style = MaterialTheme.typography.titleMedium,
                    color = ElectricCyan
                )
                Spacer(modifier = Modifier.height(8.dp))
                FlowRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    connectedApps.forEach { app ->
                        Surface(
                            shape = CircleShape,
                            color = if (app.installed) EmeraldPulse.copy(alpha = 0.14f) else ElevatedNavy.copy(alpha = 0.55f),
                            border = BorderStroke(
                                1.dp,
                                if (app.installed) EmeraldPulse.copy(alpha = 0.55f) else GlassBorder.copy(alpha = 0.25f)
                            ),
                            modifier = Modifier
                                .clip(CircleShape)
                                .testTag("connected_app_${app.id}")
                                .clickable(enabled = app.installed) {
                                    onExecuteAction(AppControlCommand.OpenApp(app.displayName))
                                    onDismiss()
                                }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = app.displayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (app.installed) StarlightWhite else SoftSlate
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = if (app.installed) "• Ready" else "• Missing",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (app.installed) EmeraldPulse else SoftSlate
                                )
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = "Try Voice / Chat Commands",
                style = MaterialTheme.typography.titleMedium,
                color = LuminousViolet
            )
            Spacer(modifier = Modifier.height(8.dp))

            val examples = listOf(
                "Radha flashlight on karo.",
                "Radha volume badhao.",
                "Radha YouTube kholo aur latest songs search karke chalao",
                "Open Wi-Fi settings",
                "Set timer for 5 minutes"
            )
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                examples.forEachIndexed { idx, cmd ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = ElevatedNavy.copy(alpha = 0.7f),
                        border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.3f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .testTag("app_example_$idx")
                            .clickable {
                                onRunVoiceExample(cmd)
                                onDismiss()
                            }
                    ) {
                        Text(
                            text = "\"$cmd\"",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontFamily = fontFamilyForText(cmd)
                            ),
                            color = StarlightWhite,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                        )
                    }
                }
            }
        }
    }
}
