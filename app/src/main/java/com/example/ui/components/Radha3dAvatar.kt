package com.example.ui.components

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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.OrbState
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

const val RADHA_AVATAR_ASPECT_RATIO = 562f / 640f

private const val MOUTH_CENTER_X_RATIO = 0.494f
private const val MOUTH_CENTER_Y_RATIO = 0.3782f
private const val MOUTH_WIDTH_RATIO = 0.084f
private const val MOUTH_HEIGHT_RATIO = 0.0328f

private const val LEFT_EYE_CENTER_X_RATIO = 0.4125f
private const val LEFT_EYE_CENTER_Y_RATIO = 0.2498f
private const val LEFT_EYE_WIDTH_RATIO = 0.092f
private const val LEFT_EYE_HEIGHT_RATIO = 0.036f

private const val RIGHT_EYE_CENTER_X_RATIO = 0.5718f
private const val RIGHT_EYE_CENTER_Y_RATIO = 0.2503f
private const val RIGHT_EYE_WIDTH_RATIO = 0.094f
private const val RIGHT_EYE_HEIGHT_RATIO = 0.036f

/**
 * Shared animated 3D half-body RADHA avatar used on both the main in-app Home Screen
 * and the Home Screen floating voice overlay.
 *
 * Includes:
 * - Natural periodic eye blinking (with occasional double-blink)
 * - Synchronized lip-sync while [orbState] == [OrbState.SPEAKING]
 * - Gentle head tilt, nodding, and breathing motion responsive to [orbState] & [rmsLevel]
 */
@Composable
fun Radha3dHalfBodyAvatar(
    orbState: OrbState,
    rmsLevel: Float,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    enableHeadMotion: Boolean = true
) {
    val infiniteTransition = rememberInfiniteTransition(label = "radha_3d_avatar_motion")

    val speechPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI * 6.0).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_speech_phase"
    )

    val idleCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "avatar_idle_cycle"
    )

    val speakingIntensity by animateFloatAsState(
        targetValue = if (orbState == OrbState.SPEAKING) 1f else 0f,
        animationSpec = tween(durationMillis = 180),
        label = "avatar_speaking_intensity"
    )

    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 110),
        label = "avatar_rms"
    )

    // Natural non-uniform eye blinking loop
    var blinkTarget by remember { mutableFloatStateOf(0f) }
    val blinkProgress by animateFloatAsState(
        targetValue = blinkTarget,
        animationSpec = tween(
            durationMillis = if (blinkTarget > 0.5f) 65 else 95,
            easing = FastOutSlowInEasing
        ),
        label = "avatar_blink"
    )

    LaunchedEffect(Unit) {
        var cycleIndex = 0
        while (isActive) {
            val waitMs = when (cycleIndex % 4) {
                0 -> 3400L
                1 -> 4200L
                2 -> 2900L
                else -> 4600L
            }
            delay(waitMs)
            blinkTarget = 1f
            delay(95L)
            blinkTarget = 0f

            // Occasional natural double-blink
            if (cycleIndex % 3 == 1) {
                delay(180L)
                blinkTarget = 1f
                delay(85L)
                blinkTarget = 0f
            }
            cycleIndex++
        }
    }

    // Gentle head & posture movement per state
    val headTiltDeg = when {
        !enableHeadMotion -> 0f
        orbState == OrbState.LISTENING -> 2.1f + sin(idleCycle) * 1.1f
        orbState == OrbState.THINKING -> -2.8f + sin(idleCycle * 0.8f) * 1.2f
        orbState == OrbState.SPEAKING -> sin(idleCycle * 2.2f) * 1.8f
        orbState == OrbState.ERROR -> -1.4f
        else -> sin(idleCycle) * 1.0f
    }

    val headBobDp = when {
        !enableHeadMotion -> 0f
        orbState == OrbState.SPEAKING -> sin(idleCycle * 3.0f) * 1.8f
        orbState == OrbState.LISTENING -> -1.5f + sin(idleCycle * 1.5f) * (1.2f + smoothedRms * 1.4f)
        orbState == OrbState.THINKING -> sin(idleCycle) * 1.4f
        else -> sin(idleCycle) * 1.6f
    }

    val breatheScale = when {
        !enableHeadMotion -> 1f
        orbState == OrbState.LISTENING -> 1.012f + smoothedRms * 0.018f
        orbState == OrbState.SPEAKING -> 1.01f + absSin(idleCycle * 2f) * 0.012f
        else -> 1f + (sin(idleCycle) * 0.5f + 0.5f) * 0.008f
    }

    // Syllable-like lip cadence when speaking
    val rawSyllable = (
        0.50f +
            0.28f * sin(speechPhase * 1.15f) +
            0.16f * sin(speechPhase * 2.35f + 0.7f) +
            0.12f * cos(speechPhase * 3.4f)
        ).coerceIn(0.06f, 1f)
    val lipOpenFraction = rawSyllable * speakingIntensity

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
            .aspectRatio(RADHA_AVATAR_ASPECT_RATIO)
            .graphicsLayer {
                transformOrigin = TransformOrigin(0.5f, 0.85f)
                rotationZ = headTiltDeg
                translationY = headBobDp * density
                scaleX = breatheScale
                scaleY = breatheScale
            }
    ) {
        Image(
            painter = painterResource(id = R.drawable.img_radha_3d_avatar),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier.fillMaxSize()
        )

        // Facial expression animation layer (Eye Blink + Lip-Sync)
        Canvas(modifier = Modifier.fillMaxSize()) {
            // 1. Natural Eye Blinking
            if (blinkProgress > 0.04f) {
                drawAnimatedEyelid(
                    centerX = size.width * LEFT_EYE_CENTER_X_RATIO,
                    centerY = size.height * LEFT_EYE_CENTER_Y_RATIO,
                    eyeWidth = size.width * LEFT_EYE_WIDTH_RATIO,
                    eyeHeight = size.height * LEFT_EYE_HEIGHT_RATIO,
                    closeFraction = blinkProgress
                )
                drawAnimatedEyelid(
                    centerX = size.width * RIGHT_EYE_CENTER_X_RATIO,
                    centerY = size.height * RIGHT_EYE_CENTER_Y_RATIO,
                    eyeWidth = size.width * RIGHT_EYE_WIDTH_RATIO,
                    eyeHeight = size.height * RIGHT_EYE_HEIGHT_RATIO,
                    closeFraction = blinkProgress
                )
            }

            // 2. Synchronized Lip-Sync Animation while speaking
            if (lipOpenFraction > 0.03f) {
                val cx = size.width * MOUTH_CENTER_X_RATIO
                val cy = size.height * MOUTH_CENTER_Y_RATIO
                val mw = size.width * MOUTH_WIDTH_RATIO
                val mh = size.height * MOUTH_HEIGHT_RATIO
                val openDrop = mh * (0.28f + 1.05f * lipOpenFraction)
                val halfW = mw * (0.46f - 0.05f * lipOpenFraction)

                // Soft outer lip-shadow blend so animation integrates cleanly with 3D skin
                drawOval(
                    color = Color(0xFF9E443B).copy(alpha = 0.26f * speakingIntensity),
                    topLeft = Offset(cx - halfW * 1.15f, cy - mh * 0.25f),
                    size = Size(halfW * 2.3f, mh * 0.9f + openDrop)
                )

                // Inner oral cavity
                val mouthPath = Path().apply {
                    moveTo(cx - halfW, cy)
                    quadraticTo(cx, cy - mh * 0.16f, cx + halfW, cy)
                    quadraticTo(cx, cy + openDrop, cx - halfW, cy)
                    close()
                }
                drawPath(
                    path = mouthPath,
                    color = Color(0xFF471418).copy(alpha = 0.94f * speakingIntensity)
                )

                // Subtle natural upper teeth hint during wider vowels
                if (lipOpenFraction > 0.28f) {
                    val teethAlpha = ((lipOpenFraction - 0.25f) * 0.95f).coerceIn(0f, 0.85f)
                    drawRoundRect(
                        color = Color(0xFFF6EFE9).copy(alpha = teethAlpha * speakingIntensity),
                        topLeft = Offset(cx - halfW * 0.56f, cy - mh * 0.03f),
                        size = Size(halfW * 1.12f, openDrop * 0.30f),
                        cornerRadius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                    )
                }

                // Animated lower lip moving naturally with voice
                val lowerLipPath = Path().apply {
                    moveTo(cx - halfW * 0.96f, cy + mh * 0.04f)
                    quadraticTo(cx, cy + openDrop * 0.88f, cx + halfW * 0.96f, cy + mh * 0.04f)
                    quadraticTo(cx, cy + openDrop + mh * 0.55f, cx - halfW * 0.96f, cy + mh * 0.04f)
                    close()
                }
                drawPath(
                    path = lowerLipPath,
                    color = Color(0xFFD6564C).copy(alpha = 0.92f * speakingIntensity)
                )

                // Subtle specular highlight on animated lower lip
                drawOval(
                    color = Color(0xFFF1958A).copy(alpha = 0.42f * speakingIntensity),
                    topLeft = Offset(cx - halfW * 0.34f, cy + openDrop * 0.72f),
                    size = Size(halfW * 0.68f, mh * 0.24f)
                )
            }
        }
    }
}

private fun DrawScope.drawAnimatedEyelid(
    centerX: Float,
    centerY: Float,
    eyeWidth: Float,
    eyeHeight: Float,
    closeFraction: Float
) {
    val clamped = closeFraction.coerceIn(0f, 1f)
    val halfW = eyeWidth * 0.54f
    val topY = centerY - eyeHeight * 0.56f
    val lidBottomY = topY + eyeHeight * (0.18f + 0.96f * clamped)

    val eyelidPath = Path().apply {
        moveTo(centerX - halfW, centerY + eyeHeight * 0.06f)
        quadraticTo(centerX, topY - eyeHeight * 0.14f, centerX + halfW, centerY + eyeHeight * 0.06f)
        quadraticTo(centerX, lidBottomY + eyeHeight * 0.12f, centerX - halfW, centerY + eyeHeight * 0.06f)
        close()
    }

    drawPath(
        path = eyelidPath,
        brush = Brush.verticalGradient(
            colors = listOf(
                Color(0xFF9A6E57).copy(alpha = 0.92f * clamped),
                Color(0xFF835B46).copy(alpha = 0.96f * clamped)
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
                lidBottomY + eyeHeight * 0.08f,
                centerX + halfW * 0.92f,
                centerY + eyeHeight * 0.04f
            )
        }
        drawPath(
            path = lashPath,
            color = Color(0xFF2B1B17).copy(alpha = (clamped - 0.3f).coerceIn(0f, 0.9f)),
            style = Stroke(width = (eyeHeight * 0.14f).coerceAtLeast(1.2f), cap = StrokeCap.Round)
        )
    }
}

private fun absSin(x: Float): Float {
    val v = sin(x)
    return if (v < 0f) -v else v
}
