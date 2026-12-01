package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.OrbState
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.RoyalBlueAura
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.StarlightWhite
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun RadhaOrbStage(
    orbState: OrbState,
    rmsLevel: Float,
    expanded: Boolean,
    onOrbClick: () -> Unit,
    modifier: Modifier = Modifier,
    expandedSize: Dp = 236.dp,
    collapsedSize: Dp = 152.dp
) {
    val targetSize: Dp by animateDpAsState(
        targetValue = if (expanded) expandedSize else collapsedSize,
        animationSpec = spring(dampingRatio = 0.78f, stiffness = 260f),
        label = "orb_size"
    )

    val (statusLabel, statusColor) = when (orbState) {
        OrbState.IDLE -> stringResource(R.string.tap_orb_hint) to EmeraldPulse
        OrbState.LISTENING -> stringResource(R.string.status_listening_dots) to EmeraldPulse
        OrbState.THINKING -> stringResource(R.string.status_thinking) to NeonPurple
        OrbState.SPEAKING -> stringResource(R.string.status_speaking) to ElectricCyan
        OrbState.ERROR -> stringResource(R.string.status_error) to CoralError
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            contentAlignment = Alignment.BottomCenter
        ) {
            RadhaOrb(
                orbState = orbState,
                rmsLevel = rmsLevel,
                size = targetSize,
                onClick = onOrbClick,
                modifier = Modifier.padding(bottom = 14.dp)
            )

            RadhaCrownNameplate(
                compact = !expanded,
                modifier = Modifier.offset(y = 2.dp)
            )
        }

        Spacer(modifier = Modifier.height(6.dp))

        // Glowing Status Pill ("Listening..." / "Tap RADHA or say Hey RADHA")
        Surface(
            shape = CircleShape,
            color = SpaceBlack.copy(alpha = 0.72f),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.linearGradient(
                    colors = listOf(
                        CyanGlow.copy(alpha = 0.75f),
                        ElectricBlue.copy(alpha = 0.65f),
                        NeonPurple.copy(alpha = 0.6f)
                    )
                )
            )
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                val statusIcon = when (orbState) {
                    OrbState.THINKING -> Icons.Filled.AutoAwesome
                    OrbState.SPEAKING -> Icons.Filled.GraphicEq
                    OrbState.ERROR -> Icons.Filled.WarningAmber
                    else -> Icons.Filled.Mic
                }
                Icon(
                    imageVector = statusIcon,
                    contentDescription = null,
                    tint = statusColor,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusLabel,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.Medium
                    ),
                    color = StarlightWhite
                )
            }
        }
    }
}

@Composable
private fun RadhaCrownNameplate(
    compact: Boolean,
    modifier: Modifier = Modifier
) {
    val badgeHeight = if (compact) 30.dp else 34.dp
    val horizontalPad = if (compact) 16.dp else 22.dp

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        // Crown Icon resting cleanly on the top edge of the badge
        Canvas(
            modifier = Modifier
                .size(width = 24.dp, height = 14.dp)
                .offset(y = 4.dp)
        ) {
            val w = size.width
            val h = size.height
            val crownPath = Path().apply {
                moveTo(w * 0.14f, h * 0.92f)
                lineTo(w * 0.04f, h * 0.25f)
                lineTo(w * 0.31f, h * 0.56f)
                lineTo(w * 0.50f, h * 0.05f)
                lineTo(w * 0.69f, h * 0.56f)
                lineTo(w * 0.96f, h * 0.25f)
                lineTo(w * 0.86f, h * 0.92f)
                close()
            }
            drawPath(
                path = crownPath,
                color = ElectricCyan.copy(alpha = 0.45f),
                style = Stroke(width = 4f, cap = StrokeCap.Round)
            )
            drawPath(
                path = crownPath,
                color = StarlightWhite
            )
        }

        // Hexagonal Neon Badge ("— RADHA —")
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .height(badgeHeight)
                .drawBehind {
                    val w = size.width
                    val h = size.height
                    val tip = h * 0.42f
                    val hexPath = Path().apply {
                        moveTo(tip, 0f)
                        lineTo(w - tip, 0f)
                        lineTo(w, h / 2f)
                        lineTo(w - tip, h)
                        lineTo(tip, h)
                        lineTo(0f, h / 2f)
                        close()
                    }
                    // Soft Outer Glow
                    drawPath(
                        path = hexPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                NeonPurple.copy(alpha = 0.35f),
                                ElectricBlue.copy(alpha = 0.28f),
                                ElectricCyan.copy(alpha = 0.35f)
                            )
                        ),
                        style = Stroke(width = 7f)
                    )
                    // Translucent Navy-Violet Fill
                    drawPath(
                        path = hexPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                Color(0xE61F0E4D),
                                Color(0xF0091236),
                                Color(0xE60B2259)
                            )
                        )
                    )
                    // Crisp Neon Border
                    drawPath(
                        path = hexPath,
                        brush = Brush.horizontalGradient(
                            colors = listOf(
                                MagentaGlow,
                                NeonPurple,
                                CyanGlow,
                                ElectricCyan
                            )
                        ),
                        style = Stroke(width = 2.4f)
                    )
                }
                .padding(horizontal = horizontalPad)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .width(if (compact) 14.dp else 18.dp)
                        .height(1.dp)
                        .background(SoftSlate.copy(alpha = 0.7f))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.brand_name_short),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontFamily = SpaceGroteskFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = if (compact) 15.sp else 17.sp,
                        letterSpacing = 2.sp
                    ),
                    color = StarlightWhite
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .width(if (compact) 14.dp else 18.dp)
                        .height(1.dp)
                        .background(SoftSlate.copy(alpha = 0.7f))
                )
            }
        }
    }
}

@Composable
fun RadhaOrb(
    orbState: OrbState,
    rmsLevel: Float,
    size: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radha_orb_anim")

    val primaryRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.THINKING -> 2600
                    OrbState.LISTENING -> 4200
                    OrbState.SPEAKING -> 4800
                    else -> 9000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "primary_rotation"
    )

    val counterRotation by infiniteTransition.animateFloat(
        initialValue = 360f,
        targetValue = 0f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.THINKING -> 3500
                    OrbState.LISTENING -> 5600
                    else -> 12500
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "counter_rotation"
    )

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2000, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath_phase"
    )

    val wavePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "wave_phase"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 100),
        label = "rms_smooth"
    )

    val leftRingAccent by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> CoralError
            OrbState.THINKING -> CyanGlow
            OrbState.SPEAKING -> EmeraldPulse
            else -> ElectricCyan
        },
        animationSpec = tween(320),
        label = "orb_left_accent"
    )

    val rightRingAccent by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> LuminousViolet
            OrbState.LISTENING -> MagentaGlow
            else -> NeonPurple
        },
        animationSpec = tween(320),
        label = "orb_right_accent"
    )

    val interactionSource = remember { MutableInteractionSource() }
    val orbDescription = stringResource(R.string.cd_mic_start)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .testTag("radha_ai_orb")
            .semantics { contentDescription = orbDescription }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(bounded = false, color = leftRingAccent),
                role = Role.Button,
                onClick = onClick
            )
    ) {
        // 1. Background Ambient Glow + Outer Halo behind Avatar
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minDim = minOf(this.size.width, this.size.height)
            val center = Offset(this.size.width / 2f, this.size.height / 2f)
            val haloRadius = minDim * 0.50f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        RoyalBlueAura.copy(alpha = 0.42f + smoothedRms * 0.16f),
                        leftRingAccent.copy(alpha = 0.24f),
                        rightRingAccent.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = haloRadius
                ),
                radius = haloRadius,
                center = center
            )
        }

        // 2. Realistic 3D Half-Body Female Avatar with Blinking, Head Motion & Lip-Sync
        val avatarContainerSize = size * 0.80f
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .size(avatarContainerSize)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = listOf(
                            MidnightNavy.copy(alpha = 0.85f),
                            DeepNavy.copy(alpha = 0.95f)
                        )
                    )
                )
        ) {
            Radha3dHalfBodyAvatar(
                orbState = orbState,
                rmsLevel = rmsLevel,
                contentDescription = stringResource(R.string.brand_name_short),
                modifier = Modifier
                    .size(avatarContainerSize * 0.98f)
                    .offset(y = (size * 0.055f))
            )
            // Subtle inner radial rim vignette so the 3D half-body blends organically into the neon ring
            Canvas(modifier = Modifier.fillMaxSize()) {
                val r = minOf(this.size.width, this.size.height) / 2f
                val c = Offset(this.size.width / 2f, this.size.height / 2f)
                drawCircle(
                    brush = Brush.radialGradient(
                        0.74f to Color.Transparent,
                        0.93f to MidnightNavy.copy(alpha = 0.42f),
                        1.0f to DeepNavy.copy(alpha = 0.85f),
                        center = c,
                        radius = r
                    ),
                    radius = r,
                    center = c
                )
            }
        }

        // 3. Glowing Blue & Purple Circular Waveform Rings + Equalizer Dots + Sparkles
        Canvas(modifier = Modifier.fillMaxSize()) {
            val canvasWidth = this.size.width
            val canvasHeight = this.size.height
            val center = Offset(canvasWidth / 2f, canvasHeight / 2f)
            val minDim = minOf(canvasWidth, canvasHeight)

            val reactiveBoost = when (orbState) {
                OrbState.LISTENING -> 0.015f + smoothedRms * 0.025f
                OrbState.SPEAKING -> 0.012f + breathPhase * 0.018f
                OrbState.THINKING -> 0.014f
                else -> breathPhase * 0.006f
            }

            val ringRadius = minDim * (0.415f + reactiveBoost)
            val ringSweepColors = listOf(
                rightRingAccent,
                MagentaGlow,
                ElectricBlue,
                leftRingAccent,
                CyanGlow,
                ElectricBlue,
                rightRingAccent
            )

            // Outer soft glowing ring aura
            drawCircle(
                brush = Brush.sweepGradient(colors = ringSweepColors, center = center),
                radius = ringRadius,
                center = center,
                alpha = 0.34f + breathPhase * 0.14f,
                style = Stroke(width = minDim * 0.048f)
            )

            // Main bright glowing neon ring
            drawCircle(
                brush = Brush.sweepGradient(colors = ringSweepColors, center = center),
                radius = ringRadius,
                center = center,
                style = Stroke(width = minDim * 0.016f)
            )

            // Sharp white-hot specular highlight arc on the left-top & right-bottom
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.White.copy(alpha = 0.88f),
                        leftRingAccent.copy(alpha = 0.9f),
                        Color.Transparent
                    ),
                    center = center
                ),
                startAngle = 145f + primaryRotation * 0.35f,
                sweepAngle = 110f,
                useCenter = false,
                topLeft = Offset(center.x - ringRadius, center.y - ringRadius),
                size = Size(ringRadius * 2f, ringRadius * 2f),
                style = Stroke(width = minDim * 0.008f, cap = StrokeCap.Round)
            )

            // Dotted Circular Audio Equalizer inside the main ring (72 radial ticks)
            val dotRingRadius = minDim * 0.382f
            val dotCount = 72
            for (i in 0 until dotCount) {
                val angleDeg = (i * (360f / dotCount))
                val angleRad = (angleDeg * PI / 180.0).toFloat()
                val harmonic = abs(
                    sin(angleRad * 4f + wavePhase) * 0.6f +
                        cos(angleRad * 7f - wavePhase * 1.4f) * 0.4f
                )
                val barOutward = when (orbState) {
                    OrbState.LISTENING -> minDim * (0.004f + harmonic * (0.012f + smoothedRms * 0.026f))
                    OrbState.SPEAKING -> minDim * (0.004f + harmonic * (0.014f + breathPhase * 0.014f))
                    OrbState.THINKING -> minDim * (0.005f + harmonic * 0.012f)
                    else -> minDim * (0.002f + harmonic * 0.005f)
                }

                val isRightHalf = cos(angleRad) > 0f
                val tickColor = if (isRightHalf) {
                    rightRingAccent.copy(alpha = 0.65f + harmonic * 0.35f)
                } else {
                    leftRingAccent.copy(alpha = 0.65f + harmonic * 0.35f)
                }

                val start = Offset(
                    x = center.x + cos(angleRad) * (dotRingRadius - barOutward * 0.35f),
                    y = center.y + sin(angleRad) * (dotRingRadius - barOutward * 0.35f)
                )
                val end = Offset(
                    x = center.x + cos(angleRad) * (dotRingRadius + barOutward),
                    y = center.y + sin(angleRad) * (dotRingRadius + barOutward)
                )

                drawLine(
                    color = tickColor,
                    start = start,
                    end = end,
                    strokeWidth = minDim * 0.008f,
                    cap = StrokeCap.Round
                )
            }

            // Outer concentric counter-rotating orbital trace arcs
            val outerTraceRadius = minDim * 0.462f
            drawArc(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        Color.Transparent,
                        leftRingAccent.copy(alpha = 0.65f),
                        Color.Transparent,
                        rightRingAccent.copy(alpha = 0.65f),
                        Color.Transparent
                    ),
                    center = center
                ),
                startAngle = counterRotation,
                sweepAngle = 290f,
                useCenter = false,
                topLeft = Offset(center.x - outerTraceRadius, center.y - outerTraceRadius),
                size = Size(outerTraceRadius * 2f, outerTraceRadius * 2f),
                style = Stroke(width = minDim * 0.005f, cap = StrokeCap.Round)
            )

            // Reactive sonar wave ring when actively listening or speaking
            if (orbState == OrbState.LISTENING || orbState == OrbState.SPEAKING) {
                val pulseRadius = ringRadius * (1.05f + breathPhase * 0.11f + smoothedRms * 0.05f)
                val pulseAlpha = (0.42f - breathPhase * 0.32f).coerceAtLeast(0.06f)
                drawCircle(
                    color = leftRingAccent.copy(alpha = pulseAlpha),
                    radius = pulseRadius,
                    center = center,
                    style = Stroke(width = minDim * 0.007f)
                )
            }

            // Orbiting starlight flare nodes around the perimeter
            for (idx in 0..3) {
                val flareAngle = Math.toRadians((primaryRotation + idx * 90f).toDouble())
                val fx = center.x + (cos(flareAngle) * ringRadius).toFloat()
                val fy = center.y + (sin(flareAngle) * ringRadius).toFloat()
                val flareColor = if (idx % 2 == 0) leftRingAccent else MagentaGlow
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, flareColor, Color.Transparent),
                        center = Offset(fx, fy),
                        radius = minDim * 0.032f
                    ),
                    radius = minDim * 0.032f,
                    center = Offset(fx, fy)
                )
            }
        }
    }
}

@Composable
fun BottomAudioWaveform(
    orbState: OrbState,
    rmsLevel: Float,
    modifier: Modifier = Modifier,
    height: Dp = 50.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "bottom_waveform")

    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = when (orbState) {
                    OrbState.LISTENING -> 1150
                    OrbState.SPEAKING -> 1050
                    OrbState.THINKING -> 1400
                    else -> 2600
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "waveform_phase"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 90),
        label = "waveform_rms"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .padding(horizontal = 12.dp)
            .testTag("bottom_audio_waveform")
    ) {
        val barCount = 55
        val w = this.size.width
        val h = this.size.height
        val centerY = h / 2f
        val step = w / (barCount - 1).coerceAtLeast(1)
        val barWidth = (step * 0.44f).coerceIn(2.2f, 6f)

        val energyScale = when (orbState) {
            OrbState.LISTENING -> 0.58f + smoothedRms * 0.42f
            OrbState.SPEAKING -> 0.65f + abs(sin(phase * 1.5f)) * 0.30f
            OrbState.THINKING -> 0.45f + abs(cos(phase)) * 0.25f
            OrbState.ERROR -> 0.25f
            OrbState.IDLE -> 0.32f
        }

        for (i in 0 until barCount) {
            val normX = (i.toFloat() / (barCount - 1)) * 2f - 1f // -1f .. +1f
            val distFromCenter = abs(normX)

            // Multi-lobe symmetrical silhouette matching the reference waveform:
            // small edges -> mid-side bursts -> tall dramatic center peak
            val centerPeak = kotlin.math.exp((-distFromCenter * distFromCenter * 18f).toDouble()).toFloat()
            val sideLobe1 = 0.62f * kotlin.math.exp((-(distFromCenter - 0.54f) * (distFromCenter - 0.54f) * 32f).toDouble()).toFloat()
            val edgeFade = (1f - distFromCenter * 0.72f).coerceAtLeast(0.08f)
            val envelope = (centerPeak + sideLobe1 + 0.14f) * edgeFade

            val waveMotion = 0.52f + 0.48f * abs(
                sin(normX * 7.5f + phase) * 0.65f +
                    cos(normX * 13f - phase * 1.3f) * 0.35f
            )

            val halfBarHeight = (h * 0.46f * envelope * waveMotion * energyScale)
                .coerceIn(barWidth * 0.6f, h * 0.48f)

            val x = i * step

            // Color gradient: Cyan edges -> Electric Blue -> Neon Purple -> Magenta center
            val barColor = when {
                orbState == OrbState.ERROR -> CoralError
                distFromCenter < 0.20f -> MagentaGlow
                distFromCenter < 0.40f -> NeonPurple
                distFromCenter < 0.66f -> ElectricBlue
                else -> ElectricCyan
            }

            // Soft outer neon bloom
            drawLine(
                color = barColor.copy(alpha = 0.24f),
                start = Offset(x, centerY - halfBarHeight * 1.08f),
                end = Offset(x, centerY + halfBarHeight * 1.08f),
                strokeWidth = barWidth * 2.2f,
                cap = StrokeCap.Round
            )

            // Crisp bright core bar
            drawLine(
                color = barColor.copy(alpha = 0.95f),
                start = Offset(x, centerY - halfBarHeight),
                end = Offset(x, centerY + halfBarHeight),
                strokeWidth = barWidth,
                cap = StrokeCap.Round
            )
        }
    }
}
