package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.example.R
import com.example.data.OrbState
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.NeonPurple
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

// Exact aspect ratio of aligned 560x710 3-frame cute 3D hologram girl sprites
const val RADHA_HOLOGRAM_ASPECT_RATIO = 560f / 710f

// Measured eye coordinates for 560x710 img_radha_hologram_girl*.png
private const val HOLO_LEFT_EYE_X = 0.3884f
private const val HOLO_LEFT_EYE_Y = 0.3319f
private const val HOLO_RIGHT_EYE_X = 0.6116f
private const val HOLO_RIGHT_EYE_Y = 0.3319f
private const val HOLO_EYE_W = 0.1161f
private const val HOLO_EYE_H = 0.0387f

/**
 * Cute 3D Hologram Girl assistant (`RADHA`) with realistic human-like 3-frame lip-sync:
 * - Smoothly crossfades across 3 aligned 3D-rendered mouth frames (`closed` <-> `mid` <-> `open`)
 * - Natural eye blinking & gentle expressive head/breathing motion
 * - Clean translucent aura with no distracting orbiting animations around her
 */
@Composable
fun Radha3dHologram(
    orbState: OrbState,
    rmsLevel: Float,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radha_3d_hologram_girl")

    val speechPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI * 12.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "holo_speech_phase"
    )

    val motionCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 5200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "holo_motion_cycle"
    )

    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "holo_breath"
    )

    val speakingIntensity by animateFloatAsState(
        targetValue = if (orbState == OrbState.SPEAKING) 1f else 0f,
        animationSpec = tween(durationMillis = 160),
        label = "holo_speaking_intensity"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 100),
        label = "holo_rms"
    )

    val primaryColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> CoralError
            OrbState.SPEAKING -> ElectricCyan
            OrbState.THINKING -> LuminousViolet
            OrbState.LISTENING -> CyanGlow
            OrbState.IDLE -> ElectricCyan
        },
        animationSpec = tween(300),
        label = "holo_primary"
    )

    val secondaryColor by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> MagentaGlow
            OrbState.SPEAKING -> EmeraldPulse
            OrbState.THINKING -> ElectricCyan
            OrbState.LISTENING -> ElectricBlue
            OrbState.IDLE -> NeonPurple
        },
        animationSpec = tween(300),
        label = "holo_secondary"
    )

    // Natural eye blinking loop with occasional quick double-blink
    var blinkTarget by remember { mutableFloatStateOf(0f) }
    val blinkProgress by animateFloatAsState(
        targetValue = blinkTarget,
        animationSpec = tween(
            durationMillis = if (blinkTarget > 0.5f) 65 else 95,
            easing = FastOutSlowInEasing
        ),
        label = "holo_blink"
    )

    LaunchedEffect(Unit) {
        var cycleIndex = 0
        while (isActive) {
            val waitMs = when (cycleIndex % 4) {
                0 -> 3200L
                1 -> 4100L
                2 -> 2700L
                else -> 4400L
            }
            delay(waitMs)
            blinkTarget = 1f
            delay(95L)
            blinkTarget = 0f

            if (cycleIndex % 3 == 1) {
                delay(175L)
                blinkTarget = 1f
                delay(85L)
                blinkTarget = 0f
            }
            cycleIndex++
        }
    }

    val headTiltDeg = when (orbState) {
        OrbState.LISTENING -> 1.6f + sin(motionCycle) * 0.8f
        OrbState.THINKING -> -2.0f + sin(motionCycle * 0.8f) * 1.0f
        OrbState.SPEAKING -> sin(motionCycle * 2.0f) * 1.5f
        OrbState.ERROR -> -1.2f
        OrbState.IDLE -> sin(motionCycle) * 0.8f
    }

    val floatOffsetDp = when (orbState) {
        OrbState.SPEAKING -> sin(motionCycle * 2.2f) * 1.4f
        OrbState.LISTENING -> -1.0f + sin(motionCycle * 1.4f) * (1.0f + smoothedRms * 1.1f)
        else -> sin(motionCycle) * 1.4f
    }

    val breatheScale = when (orbState) {
        OrbState.LISTENING -> 1.010f + smoothedRms * 0.015f
        OrbState.SPEAKING -> 1.008f + abs(sin(motionCycle * 2f)) * 0.009f
        else -> 1f + breath * 0.008f
    }

    // Natural multi-syllable speech envelope (alternates closed/consonants, mid vowels, open vowels)
    val wordModulation = (0.72f + 0.28f * sin(speechPhase * 0.25f + 0.4f)).coerceIn(0.35f, 1f)
    val syllableWave = (
        0.46f +
            0.30f * sin(speechPhase * 1.00f) +
            0.18f * cos(speechPhase * 1.75f + 0.85f) +
            0.12f * sin(speechPhase * 2.65f + 1.9f)
        ).coerceIn(0f, 1f)
    val lipLevel = (syllableWave * wordModulation * speakingIntensity).coerceIn(0f, 1f)

    // Seamless opaque painter's-algorithm crossfade: idle (1.0) -> mid (0..1) -> open (0..1)
    val midAlpha = (lipLevel / 0.48f).coerceIn(0f, 1f)
    val openAlpha = ((lipLevel - 0.48f) / 0.52f).coerceIn(0f, 1f)

    val hologramTint = when (orbState) {
        OrbState.ERROR -> ColorFilter.tint(CoralError.copy(alpha = 0.26f), BlendMode.SrcAtop)
        OrbState.THINKING -> ColorFilter.tint(LuminousViolet.copy(alpha = 0.14f), BlendMode.SrcAtop)
        else -> null
    }

    val idlePainter = painterResource(id = R.drawable.img_radha_hologram_girl)
    val midPainter = painterResource(id = R.drawable.img_radha_hologram_girl_mid)
    val openPainter = painterResource(id = R.drawable.img_radha_hologram_girl_open)

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.aspectRatio(RADHA_HOLOGRAM_ASPECT_RATIO)
    ) {
        // Soft ambient backlight so the hologram bust blends smoothly
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        primaryColor.copy(alpha = 0.18f),
                        secondaryColor.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = w * 0.54f
                ),
                radius = w * 0.54f,
                center = Offset(w * 0.5f, h * 0.44f)
            )
        }

        // Cute 3D Hologram Girl Bust with 3-frame human lip-sync + natural eye blink
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.85f)
                    rotationZ = headTiltDeg
                    translationY = floatOffsetDp * density
                    scaleX = breatheScale
                    scaleY = breatheScale
                }
        ) {
            // Base closed-mouth idle sprite
            Image(
                painter = idlePainter,
                contentDescription = contentDescription,
                contentScale = ContentScale.Fit,
                colorFilter = hologramTint,
                modifier = Modifier.fillMaxSize()
            )

            // Parted-lips speaking sprite
            if (midAlpha > 0.01f) {
                Image(
                    painter = midPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = hologramTint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = midAlpha }
                )
            }

            // Open-mouth speaking sprite (layered cleanly above mid)
            if (openAlpha > 0.01f) {
                Image(
                    painter = openPainter,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = hologramTint,
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = openAlpha }
                )
            }

            // Natural eye blinking overlay matched to her upper-eyelid holographic skin tone
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (blinkProgress > 0.04f) {
                    drawHologramEyelid(
                        centerX = size.width * HOLO_LEFT_EYE_X,
                        centerY = size.height * HOLO_LEFT_EYE_Y,
                        eyeWidth = size.width * HOLO_EYE_W,
                        eyeHeight = size.height * HOLO_EYE_H,
                        closeFraction = blinkProgress
                    )
                    drawHologramEyelid(
                        centerX = size.width * HOLO_RIGHT_EYE_X,
                        centerY = size.height * HOLO_RIGHT_EYE_Y,
                        eyeWidth = size.width * HOLO_EYE_W,
                        eyeHeight = size.height * HOLO_EYE_H,
                        closeFraction = blinkProgress
                    )
                }
            }
        }
    }
}

/**
 * Clean compact 3D Hologram Girl badge used inside the minimized floating Home Screen orb.
 */
@Composable
fun Radha3dHologramBadge(
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    Image(
        painter = painterResource(id = R.drawable.img_radha_hologram_girl),
        contentDescription = contentDescription,
        contentScale = ContentScale.Crop,
        alignment = Alignment.TopCenter,
        modifier = modifier.fillMaxSize()
    )
}

private fun DrawScope.drawHologramEyelid(
    centerX: Float,
    centerY: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    closeFraction: Float
) {
    val clamped = closeFraction.coerceIn(0f, 1f)
    val halfW = eyeWidth * 0.56f
    val topY = centerY - eyeHeight * 0.56f
    val lidBottomY = topY + eyeHeight * (0.20f + 0.98f * clamped)

    val eyelidPath = Path().apply {
        moveTo(centerX - halfW, centerY + eyeHeight * 0.06f)
        quadraticTo(centerX, topY - eyeHeight * 0.16f, centerX + halfW, centerY + eyeHeight * 0.06f)
        quadraticTo(centerX, lidBottomY + eyeHeight * 0.12f, centerX - halfW, centerY + eyeHeight * 0.06f)
        close()
    }

    drawPath(
        path = eyelidPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFFA892C4).copy(alpha = 0.94f * clamped),
                Color(0xFF8C7AB4).copy(alpha = 0.97f * clamped)
            ),
            startY = topY,
            endY = lidBottomY
        )
    )

    if (clamped > 0.45f) {
        val lashPath = Path().apply {
            moveTo(centerX - halfW * 0.92f, centerY + eyeHeight * 0.05f)
            quadraticTo(
                centerX,
                lidBottomY + eyeHeight * 0.09f,
                centerX + halfW * 0.92f,
                centerY + eyeHeight * 0.04f
            )
        }
        drawPath(
            path = lashPath,
            color = Color(0xFF281D3D).copy(alpha = (clamped - 0.3f).coerceIn(0f, 0.92f)),
            style = Stroke(width = (eyeHeight * 0.15f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        )
    }
}
