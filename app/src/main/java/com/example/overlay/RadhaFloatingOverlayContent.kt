package com.example.overlay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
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
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.OrbState
import com.example.ui.components.Radha3dHalfBodyAvatar
import com.example.ui.theme.CoralError
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.StarlightWhite
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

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

    val infiniteTransition = rememberInfiniteTransition(label = "radha_overlay_motion")

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val floatBob by infiniteTransition.animateFloat(
        initialValue = -3f,
        targetValue = 3f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "float_bob"
    )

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

    val waveAmplitude by animateFloatAsState(
        targetValue = when (state.orbState) {
            OrbState.LISTENING -> 0.45f + (state.rmsLevel.coerceIn(0f, 1f) * 0.55f)
            OrbState.SPEAKING -> 0.85f
            OrbState.THINKING -> 0.6f
            OrbState.ERROR -> 0.35f
            OrbState.IDLE -> 0.22f
        },
        animationSpec = spring(stiffness = 280f),
        label = "wave_amplitude"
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
            // Avatar + animated glowing sound waves + top corner minimize/close buttons
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
            ) {
                // Animated Glowing Sound Waves behind the transparent 3D female avatar
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val center = Offset(size.width * 0.5f, size.height * 0.47f)
                    val baseRadius = size.minDimension * 0.31f

                    // Soft radial aura
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                accentColor.copy(alpha = 0.28f * waveAmplitude + 0.08f),
                                secondaryColor.copy(alpha = 0.14f * waveAmplitude),
                                Color.Transparent
                            ),
                            center = center,
                            radius = baseRadius * 1.68f
                        ),
                        center = center,
                        radius = baseRadius * 1.68f
                    )

                    // Concentric glowing sonar rings
                    for (ringIdx in 0..2) {
                        val ringPhase = ((wavePhase / (2f * PI.toFloat())) + ringIdx * 0.33f) % 1f
                        val ringRadius = baseRadius * (0.95f + ringPhase * (0.58f * waveAmplitude + 0.18f))
                        val ringAlpha = (1f - ringPhase) * (0.48f * waveAmplitude + 0.12f)
                        drawCircle(
                            color = if (ringIdx % 2 == 0) accentColor.copy(alpha = ringAlpha)
                            else secondaryColor.copy(alpha = ringAlpha * 0.9f),
                            radius = ringRadius,
                            center = center,
                            style = Stroke(width = 2.4.dp.toPx() * (1.2f - ringPhase * 0.5f))
                        )
                    }

                    // Symmetrical side sound-wave equalizer bars floating beside RADHA
                    val barCount = 7
                    for (i in 0 until barCount) {
                        val norm = i / (barCount - 1f)
                        val waveOffset = abs(
                            sin(wavePhase * (if (state.orbState == OrbState.SPEAKING) 2.5f else 1.5f) + i * 0.72f)
                        )
                        val barLen = (4.dp.toPx() + 16.dp.toPx() * waveAmplitude * waveOffset) *
                            (1f - abs(norm - 0.5f) * 0.65f)
                        val yPos = center.y - 36.dp.toPx() + norm * 72.dp.toPx()
                        val barColor = if (i % 2 == 0) accentColor else secondaryColor
                        val barAlpha = (0.35f + 0.55f * waveAmplitude).coerceIn(0f, 0.95f)

                        // Left wave bar
                        val leftX = center.x - baseRadius * 1.18f - barLen
                        drawLine(
                            color = barColor.copy(alpha = barAlpha),
                            start = Offset(leftX, yPos),
                            end = Offset(center.x - baseRadius * 1.18f, yPos),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                        // Right wave bar
                        val rightX = center.x + baseRadius * 1.18f + barLen
                        drawLine(
                            color = barColor.copy(alpha = barAlpha),
                            start = Offset(center.x + baseRadius * 1.18f, yPos),
                            end = Offset(rightX, yPos),
                            strokeWidth = 3.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }

                    // Thinking orbital arc
                    if (state.orbState == OrbState.THINKING) {
                        val sweepStart = Math.toDegrees(wavePhase.toDouble()).toFloat()
                        drawArc(
                            brush = Brush.sweepGradient(
                                listOf(Color.Transparent, LuminousViolet, ElectricCyan, Color.Transparent),
                                center = center
                            ),
                            startAngle = sweepStart,
                            sweepAngle = 140f,
                            useCenter = false,
                            topLeft = Offset(center.x - baseRadius * 1.12f, center.y - baseRadius * 1.12f),
                            size = Size(baseRadius * 2.24f, baseRadius * 2.24f),
                            style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                        )
                    }
                }

                // 3D Half-Body Female Avatar + Eye Blink + Head Motion + Lip-Sync
                val avatarInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .width(158.dp)
                        .align(Alignment.BottomCenter)
                        .graphicsLayer {
                            translationY = floatBob * 1.2f
                        }
                        .clickable(
                            interactionSource = avatarInteraction,
                            indication = null,
                            onClickLabel = stringResource(R.string.cd_overlay_avatar),
                            onClick = onAvatarTap
                        )
                        .testTag("overlay_avatar_tap_target")
                ) {
                    Radha3dHalfBodyAvatar(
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
    val infiniteTransition = rememberInfiniteTransition(label = "mini_orb")
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mini_pulse"
    )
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
        // Outer glowing ring
        Canvas(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .size(84.dp)
        ) {
            val radius = size.minDimension * 0.36f * pulse
            drawCircle(
                color = accent.copy(alpha = 0.36f),
                radius = radius,
                style = Stroke(width = 2.5.dp.toPx())
            )
        }

        // Main circular floating avatar pill (58dp >= 48dp touch target)
        Surface(
            shape = CircleShape,
            color = DeepNavy.copy(alpha = 0.9f),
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
            Image(
                painter = painterResource(id = R.drawable.img_radha_3d_avatar),
                contentDescription = stringResource(R.string.cd_overlay_expand),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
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
