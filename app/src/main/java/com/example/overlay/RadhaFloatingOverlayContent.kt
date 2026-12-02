package com.example.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.OrbState
import com.example.ui.components.Radha3dHologram
import com.example.ui.components.Radha3dHologramBadge
import com.example.ui.theme.CoralError
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.StarlightWhite

@Composable
fun RadhaFloatingOverlayContent(
    state: RadhaOverlayUiState,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onAvatarTap: () -> Unit,
    onMinimize: () -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    onMicTap: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (state.mode == FloatingOverlayMode.MINIMIZED) {
        MinimizedFloatingOrb(
            state = state,
            onDrag = onDrag,
            onExpand = onExpand,
            onClose = onClose,
            modifier = modifier
        )
        return
    }

    val accentColor by animateColorAsState(
        targetValue = when (state.orbState) {
            OrbState.LISTENING -> ElectricCyan
            OrbState.THINKING -> LuminousViolet
            OrbState.SPEAKING -> EmeraldPulse
            OrbState.ERROR -> CoralError
            OrbState.IDLE -> ElectricBlue
        },
        animationSpec = tween(320),
        label = "overlay_accent"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (state.orbState) {
            OrbState.LISTENING -> ElectricBlue
            OrbState.THINKING -> ElectricCyan
            OrbState.SPEAKING -> ElectricCyan
            OrbState.ERROR -> LuminousViolet
            OrbState.IDLE -> LuminousViolet
        },
        animationSpec = tween(320),
        label = "overlay_secondary"
    )

    Box(
        modifier = modifier
            .width(204.dp)
            .background(Color.Transparent)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .testTag("radha_floating_overlay_root")
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.fillMaxWidth()
        ) {
            // Clean 3D Hologram Girl + top corner minimize/close buttons (no distracting rings/bars around her)
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp)
            ) {
                // Soft ambient radial glow behind the transparent 3D Hologram Girl
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.5f, size.height * 0.48f)
                    val baseRadius = size.minDimension * 0.44f
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.22f),
                                secondaryColor.copy(alpha = 0.10f),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseRadius
                        ),
                        center = center,
                        radius = baseRadius
                    )
                }

                // Cute 3D Hologram Girl + Eye Blink & Lip-Sync
                val avatarInteraction = remember { MutableInteractionSource() }
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .width(160.dp)
                        .align(Alignment.BottomCenter)
                        .clickable(
                            interactionSource = avatarInteraction,
                            indication = null,
                            onClickLabel = stringResource(R.string.cd_overlay_avatar),
                            onClick = onAvatarTap
                        )
                        .testTag("overlay_avatar_tap_target")
                ) {
                    Radha3dHologram(
                        orbState = state.orbState,
                        rmsLevel = state.rmsLevel,
                        contentDescription = stringResource(R.string.cd_overlay_avatar),
                        modifier = Modifier.fillMaxWidth()
                    )
                }

                // Compact top-right Minimize & Close controls (48dp touch target, small visible pill)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 0.dp, end = 0.dp),
                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                ) {
                    OverlayMicroActionButton(
                        icon = Icons.Filled.Remove,
                        contentDescription = stringResource(R.string.cd_overlay_minimize),
                        tint = StarlightWhite,
                        onClick = onMinimize,
                        testTag = "overlay_minimize_button"
                    )
                    OverlayMicroActionButton(
                        icon = Icons.Filled.Close,
                        contentDescription = stringResource(R.string.cd_overlay_close),
                        tint = CoralError,
                        onClick = onClose,
                        testTag = "overlay_close_button"
                    )
                }
            }

            // Sleek floating status & quick-mic pill (keeps Home Screen icons uncovered)
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = SpaceBlack.copy(alpha = 0.84f),
                border = BorderStroke(1.dp, accentColor.copy(alpha = 0.65f)),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(min = 168.dp, max = 204.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(accentColor)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = when (state.orbState) {
                                OrbState.LISTENING -> stringResource(R.string.status_listening)
                                OrbState.THINKING -> stringResource(R.string.status_thinking)
                                OrbState.SPEAKING -> stringResource(R.string.status_speaking)
                                OrbState.ERROR -> stringResource(R.string.status_error)
                                OrbState.IDLE -> "RADHA"
                            },
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp
                            ),
                            color = accentColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val subline = state.transcriptPreview.ifBlank { state.statusText }
                        if (subline.isNotBlank()) {
                            Text(
                                text = subline,
                                style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.sp),
                                color = StarlightWhite,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    // Accessible 48dp touch target for quick follow-up voice turn
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .clickable(onClick = onMicTap)
                            .testTag("overlay_mic_button")
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(accentColor.copy(alpha = 0.22f))
                                .border(1.dp, accentColor.copy(alpha = 0.7f), CircleShape)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Mic,
                                contentDescription = stringResource(R.string.cd_overlay_mic),
                                tint = StarlightWhite,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayMicroActionButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String
) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Surface(
            shape = CircleShape,
            color = DeepNavy.copy(alpha = 0.82f),
            border = BorderStroke(1.dp, tint.copy(alpha = 0.55f)),
            modifier = Modifier.size(28.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = icon,
                    contentDescription = contentDescription,
                    tint = tint,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun MinimizedFloatingOrb(
    state: RadhaOverlayUiState,
    onDrag: (dx: Float, dy: Float) -> Unit,
    onExpand: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = when (state.orbState) {
        OrbState.LISTENING -> ElectricCyan
        OrbState.THINKING -> LuminousViolet
        OrbState.SPEAKING -> EmeraldPulse
        OrbState.ERROR -> CoralError
        OrbState.IDLE -> ElectricBlue
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(width = 104.dp, height = 88.dp)
            .background(Color.Transparent)
            .pointerInput(Unit) {
                detectDragGestures { change, dragAmount ->
                    change.consume()
                    onDrag(dragAmount.x, dragAmount.y)
                }
            }
            .testTag("radha_overlay_minimized")
    ) {
        // Main circular floating 3D hologram pill (58dp >= 48dp touch target)
        Surface(
            shape = CircleShape,
            color = DeepNavy.copy(alpha = 0.88f),
            border = BorderStroke(2.dp, accent),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 13.dp)
                .size(58.dp)
                .clip(CircleShape)
                .clickable(onClick = onExpand)
                .testTag("overlay_expand_button")
        ) {
            Radha3dHologramBadge(
                contentDescription = stringResource(R.string.cd_overlay_expand),
                modifier = Modifier
                    .fillMaxSize()
                    .padding(4.dp)
            )
        }

        // Accessible 48dp close touch target at TopEnd wrapping 24dp visual badge
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .size(48.dp)
                .clip(CircleShape)
                .clickable(onClick = onClose)
                .testTag("overlay_minimized_close_button")
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(SpaceBlack.copy(alpha = 0.88f))
                    .border(1.dp, SoftSlate.copy(alpha = 0.6f), CircleShape)
            ) {
                Icon(
                    imageVector = Icons.Filled.Close,
                    contentDescription = stringResource(R.string.cd_overlay_close),
                    tint = CoralError,
                    modifier = Modifier.size(14.dp)
                )
            }
        }
    }
}
