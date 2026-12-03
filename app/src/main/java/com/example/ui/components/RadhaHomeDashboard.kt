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
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.filled.AddComment
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CalendarToday
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.ChatBubbleOutline
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.SentimentSatisfiedAlt
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Thunderstorm
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.WaterDrop
import androidx.compose.material.icons.filled.WbSunny
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.scale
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.AiMoodTone
import com.example.data.LiveCallState
import com.example.data.OrbState
import com.example.data.PersonalMemory
import com.example.data.UserMood
import com.example.data.VoicePersona
import com.example.data.WeatherUiState
import com.example.data.resolveAiMood
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlin.math.roundToInt
import com.example.ui.theme.AmberWarning
import com.example.ui.theme.CoralError
import com.example.ui.theme.CyanGlow
import com.example.ui.theme.DeepNavy
import com.example.ui.theme.ElectricBlue
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.ElevatedNavy
import com.example.ui.theme.EmeraldPulse
import com.example.ui.theme.GoldCrown
import com.example.ui.theme.LuminousViolet
import com.example.ui.theme.MagentaGlow
import com.example.ui.theme.MidnightNavy
import com.example.ui.theme.NeonPurple
import com.example.ui.theme.PinkHeart
import com.example.ui.theme.RoyalBlueAura
import com.example.ui.theme.SoftSlate
import com.example.ui.theme.SpaceBlack
import com.example.ui.theme.SpaceGroteskFamily
import com.example.ui.theme.StarlightWhite
import com.example.ui.theme.fontFamilyForText
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

enum class RadhaNavTab {
    HOME,
    VISION,
    MEMORY,
    SETTINGS
}

@Composable
fun RadhaNeonHomeHeader(
    callAssistantActive: Boolean,
    onMenuClick: () -> Unit,
    onAvatarBadgeClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        // Top-left menu icon button
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(44.dp)
                .clip(CircleShape)
                .background(MidnightNavy.copy(alpha = 0.72f))
                .border(1.2.dp, CyanGlow.copy(alpha = 0.45f), CircleShape)
                .testTag("menu_button")
                .clickable(role = Role.Button, onClick = onMenuClick)
        ) {
            Icon(
                imageVector = Icons.Filled.Menu,
                contentDescription = stringResource(R.string.cd_menu_button),
                tint = StarlightWhite,
                modifier = Modifier.size(22.dp)
            )
        }

        // Center Golden Crown + RADHA Gradient Title + "Personal AI Assistant"
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            GoldenCrownGlyph(modifier = Modifier.size(width = 34.dp, height = 18.dp))

            Text(
                text = stringResource(R.string.brand_name_short),
                style = TextStyle(
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 23.sp,
                    letterSpacing = 3.sp,
                    brush = Brush.horizontalGradient(
                        colors = listOf(ElectricCyan, Color(0xFF7DD3FC), NeonPurple, MagentaGlow)
                    )
                ),
                maxLines = 1
            )

            Spacer(modifier = Modifier.height(1.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                Box(
                    modifier = Modifier
                        .width(26.dp)
                        .height(1.5.dp)
                        .background(
                            Brush.horizontalGradient(listOf(Color.Transparent, ElectricCyan))
                        )
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = stringResource(R.string.home_personal_subtitle),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontSize = 11.5.sp,
                        letterSpacing = 0.4.sp
                    ),
                    color = StarlightWhite.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.width(6.dp))
                Box(
                    modifier = Modifier
                        .width(26.dp)
                        .height(1.5.dp)
                        .background(
                            Brush.horizontalGradient(listOf(ElectricCyan, Color.Transparent))
                        )
                )
            }
        }

        // Top-right Circular 3D Avatar Badge (triggers Call Assistant / Settings quick preview)
        Box(contentAlignment = Alignment.TopEnd) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(46.dp)
                    .clip(CircleShape)
                    .border(
                        width = 1.8.dp,
                        brush = Brush.sweepGradient(
                            listOf(ElectricCyan, ElectricBlue, MagentaGlow, ElectricCyan)
                        ),
                        shape = CircleShape
                    )
                    .padding(2.dp)
                    .clip(CircleShape)
                    .testTag("call_assistant_button")
                    .clickable(role = Role.Button, onClick = onAvatarBadgeClick)
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_radha_fullbody),
                    contentDescription = stringResource(R.string.cd_call_assistant_button),
                    contentScale = ContentScale.Crop,
                    alignment = Alignment.TopCenter,
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MidnightNavy)
                        .scale(1.18f)
                )
            }
            if (callAssistantActive) {
                Box(
                    modifier = Modifier
                        .padding(top = 2.dp, end = 2.dp)
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(EmeraldPulse)
                        .border(1.5.dp, SpaceBlack, CircleShape)
                )
            }
        }
    }
}

fun resolveGreetingForHour(hourOfDay: Int): String = when (hourOfDay) {
    in 4..11 -> "Good Morning"
    in 12..16 -> "Good Afternoon"
    in 17..20 -> "Good Evening"
    else -> "Good Night"
}

@Composable
fun GreetingAndReadyRow(
    ownerName: String,
    orbState: OrbState,
    wakeWordEnabled: Boolean,
    isWakeWordListening: Boolean,
    onReadyPillClick: () -> Unit,
    modifier: Modifier = Modifier,
    callSummaryCount: Int = 0,
    onOpenCallSummaries: () -> Unit = {}
) {
    val cleanOwner = ownerName.trim().ifBlank { "Ashish" }
    var currentHour by remember {
        mutableStateOf(Calendar.getInstance().get(Calendar.HOUR_OF_DAY))
    }
    LaunchedEffect(Unit) {
        while (isActive) {
            currentHour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
            delay(30_000L)
        }
    }
    val greetingWord = remember(currentHour) {
        resolveGreetingForHour(currentHour)
    }

    val liveDotColor = when (orbState) {
        OrbState.ERROR -> CoralError
        OrbState.THINKING -> NeonPurple
        OrbState.LISTENING, OrbState.SPEAKING -> ElectricCyan
        OrbState.IDLE -> EmeraldPulse
    }

    val statusSubtext = when (orbState) {
        OrbState.IDLE -> stringResource(R.string.home_here_for_you)
        OrbState.LISTENING -> stringResource(R.string.status_listening)
        OrbState.THINKING -> stringResource(R.string.status_thinking)
        OrbState.SPEAKING -> stringResource(R.string.status_speaking)
        OrbState.ERROR -> stringResource(R.string.status_error)
    }

    val pillText = when {
        orbState == OrbState.LISTENING -> "Listening"
        orbState == OrbState.THINKING -> "Thinking"
        orbState == OrbState.SPEAKING -> "Speaking"
        isWakeWordListening -> "Hey AI • ON"
        wakeWordEnabled -> "Armed"
        else -> stringResource(R.string.status_ready)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = buildAnnotatedString {
                    withStyle(SpanStyle(color = StarlightWhite, fontWeight = FontWeight.Bold)) {
                        append("$greetingWord, ")
                    }
                    withStyle(SpanStyle(color = GoldCrown, fontWeight = FontWeight.Bold)) {
                        append("$cleanOwner Ji")
                    }
                    append(" ")
                    append("\uD83D\uDE0A")
                },
                style = MaterialTheme.typography.titleMedium.copy(
                    fontSize = 18.sp
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            Spacer(modifier = Modifier.height(2.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(liveDotColor)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = statusSubtext,
                    style = MaterialTheme.typography.bodyMedium.copy(fontSize = 13.sp),
                    color = SoftSlate.copy(alpha = 0.92f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (callSummaryCount > 0) {
                    Spacer(modifier = Modifier.width(8.dp))
                    Surface(
                        shape = CircleShape,
                        color = DeepNavy.copy(alpha = 0.9f),
                        border = BorderStroke(1.dp, CyanGlow.copy(alpha = 0.7f)),
                        modifier = Modifier
                            .clip(CircleShape)
                            .testTag("call_summary_chip")
                            .clickable(role = Role.Button, onClick = onOpenCallSummaries)
                    ) {
                        Text(
                            text = stringResource(R.string.calls_badge_label, callSummaryCount),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = ElectricCyan,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.width(8.dp))

        // Glowing "Ready" Pill (toggles / displays Wake Word listening state)
        Surface(
            shape = CircleShape,
            color = DeepNavy.copy(alpha = 0.85f),
            border = BorderStroke(
                width = 1.3.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(
                        if (wakeWordEnabled) EmeraldPulse else CyanGlow,
                        LuminousViolet
                    )
                )
            ),
            modifier = Modifier
                .clip(CircleShape)
                .testTag("wake_word_chip")
                .clickable(role = Role.Button, onClick = onReadyPillClick)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = if (orbState == OrbState.ERROR) CoralError else EmeraldPulse,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = pillText,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp
                    ),
                    color = if (orbState == OrbState.ERROR) CoralError else EmeraldPulse
                )
            }
        }
    }
}

@Composable
fun FullBodyAvatarHeroStage(
    orbState: OrbState,
    rmsLevel: Float,
    bubbleText: String?,
    stageHeight: Dp,
    onAvatarClick: () -> Unit,
    onBubbleClick: () -> Unit,
    onVoiceControlClick: () -> Unit,
    onPhoneControlClick: () -> Unit,
    onCallAssistantClick: () -> Unit,
    onAvatarToggleClick: () -> Unit,
    onSmartAssistantClick: () -> Unit,
    modifier: Modifier = Modifier,
    lastUserPrompt: String? = null
) {
    val infiniteTransition = rememberInfiniteTransition(label = "fullbody_hero_anim")
    val motionCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "fullbody_motion"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "fullbody_breath"
    )
    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 100),
        label = "fullbody_rms"
    )
    val stageAccent by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> CoralError
            OrbState.THINKING -> NeonPurple
            OrbState.SPEAKING -> ElectricCyan
            OrbState.LISTENING -> EmeraldPulse
            OrbState.IDLE -> ElectricCyan
        },
        animationSpec = tween(280),
        label = "stage_accent"
    )

    val floatOffsetDp = when (orbState) {
        OrbState.SPEAKING -> sin(motionCycle * 2.2f) * 2.5f
        OrbState.LISTENING -> -1.5f + sin(motionCycle * 1.4f) * (2.0f + smoothedRms * 2.5f)
        else -> sin(motionCycle) * 2.2f
    }
    val swayDeg = when (orbState) {
        OrbState.THINKING -> -1.1f + sin(motionCycle) * 0.6f
        OrbState.SPEAKING -> sin(motionCycle * 1.8f) * 0.9f
        else -> sin(motionCycle * 0.8f) * 0.45f
    }
    val breatheScale = 1f + breath * 0.012f + (if (orbState == OrbState.LISTENING) smoothedRms * 0.016f else 0f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(stageHeight)
            .padding(horizontal = 8.dp)
    ) {
        // 1. Cyber Grid Lines + Backlight Halo + Concentric Hologram Pedestal
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val centerX = w * 0.50f

            // Subtle cosmic halo directly behind avatar
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ElectricBlue.copy(alpha = 0.24f + smoothedRms * 0.10f),
                        LuminousViolet.copy(alpha = 0.14f),
                        Color.Transparent
                    ),
                    center = Offset(centerX, h * 0.42f),
                    radius = h * 0.44f
                ),
                radius = h * 0.44f,
                center = Offset(centerX, h * 0.42f)
            )

            // Outer translucent orbital ring behind shoulders/hips
            val haloRingRadius = minOf(w, h) * 0.36f
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        stageAccent.copy(alpha = 0.35f),
                        ElectricBlue.copy(alpha = 0.18f),
                        NeonPurple.copy(alpha = 0.35f),
                        stageAccent.copy(alpha = 0.35f)
                    ),
                    center = Offset(centerX, h * 0.42f)
                ),
                radius = haloRingRadius,
                center = Offset(centerX, h * 0.42f),
                style = Stroke(width = 2.2f)
            )

            // Left & Right decorative futuristic circuit traces
            drawCircuitBrackets(w, h, stageAccent)

            // Concentric Glowing Hologram Floor Stage beneath her sneakers
            val floorY = h * 0.915f
            val stageW = w * 0.80f
            val stageH = h * 0.135f
            drawHologramPedestal(
                center = Offset(centerX, floorY),
                width = stageW,
                height = stageH,
                primary = stageAccent,
                secondary = NeonPurple,
                pulse = 0.72f + 0.28f * abs(sin(motionCycle * 1.4f)) + smoothedRms * 0.25f
            )
        }

        // 2. Centered Full-Body 3D Female Avatar Standing on Pedestal
        val orbDesc = stringResource(R.string.cd_mic_start)
        val interactionSource = remember { MutableInteractionSource() }
        Box(
            contentAlignment = Alignment.BottomCenter,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxHeight(0.95f)
                .padding(bottom = (stageHeight * 0.055f))
                .testTag("radha_ai_orb")
                .semantics { contentDescription = orbDesc }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(bounded = false, color = stageAccent),
                    role = Role.Button,
                    onClick = onAvatarClick
                )
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_radha_fullbody),
                contentDescription = stringResource(R.string.brand_name_short),
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxHeight()
                    .graphicsLayer {
                        transformOrigin = TransformOrigin(0.5f, 0.92f)
                        rotationZ = swayDeg
                        translationY = floatOffsetDp * density
                        scaleX = breatheScale
                        scaleY = breatheScale
                    }
            )
        }

        // 3. Left Floating Speech Bubble (Displays live Q&A directly beside the 3D Avatar on Home)
        val displayTitle = when (orbState) {
            OrbState.THINKING -> stringResource(R.string.status_thinking)
            OrbState.SPEAKING -> stringResource(R.string.status_speaking)
            OrbState.LISTENING -> stringResource(R.string.status_listening)
            else -> stringResource(R.string.home_bubble_default_title)
        }
        val displayBody = when {
            orbState == OrbState.THINKING && bubbleText.isNullOrBlank() -> "Soch rahi hoon..."
            !bubbleText.isNullOrBlank() -> bubbleText
            else -> stringResource(R.string.home_bubble_default_prompt)
        }
        val bubbleScrollState = rememberScrollState()

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(start = 4.dp, top = (stageHeight * 0.08f).coerceAtLeast(8.dp))
                .widthIn(max = 152.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            if (!lastUserPrompt.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MidnightNavy.copy(alpha = 0.88f),
                    border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f)),
                    modifier = Modifier.widthIn(max = 150.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Person,
                            contentDescription = null,
                            tint = ElectricCyan,
                            modifier = Modifier.size(12.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = lastUserPrompt,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = fontFamilyForText(lastUserPrompt),
                                fontSize = 10.sp
                            ),
                            color = StarlightWhite.copy(alpha = 0.92f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = DeepNavy.copy(alpha = 0.84f),
                border = BorderStroke(
                    width = 1.3.dp,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            stageAccent.copy(alpha = 0.9f),
                            ElectricBlue.copy(alpha = 0.65f),
                            NeonPurple.copy(alpha = 0.80f)
                        )
                    )
                ),
                shadowElevation = 6.dp,
                modifier = Modifier
                    .width(150.dp)
                    .clip(RoundedCornerShape(18.dp))
                    .testTag("hero_speech_bubble")
                    .clickable(role = Role.Button, onClick = onBubbleClick)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = when (orbState) {
                                OrbState.SPEAKING -> Icons.AutoMirrored.Rounded.VolumeUp
                                OrbState.THINKING -> Icons.Filled.AutoAwesome
                                else -> Icons.Filled.Mic
                            },
                            contentDescription = null,
                            tint = stageAccent,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(5.dp))
                        Text(
                            text = displayTitle,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.sp,
                                lineHeight = 13.sp
                            ),
                            color = StarlightWhite,
                            maxLines = 2
                        )
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = (stageHeight * 0.44f).coerceIn(88.dp, 144.dp))
                            .verticalScroll(bubbleScrollState)
                    ) {
                        Text(
                            text = displayBody,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = fontFamilyForText(displayBody),
                                fontSize = 11.sp,
                                lineHeight = 14.sp
                            ),
                            color = StarlightWhite.copy(alpha = 0.94f)
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Icon(
                        imageVector = if (orbState == OrbState.SPEAKING) {
                            Icons.Filled.Stop
                        } else {
                            Icons.Filled.Favorite
                        },
                        contentDescription = null,
                        tint = if (orbState == OrbState.SPEAKING) stageAccent else PinkHeart,
                        modifier = Modifier.size(13.dp)
                    )
                }
            }
        }

        // 4. Right Floating Capabilities Menu Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = DeepNavy.copy(alpha = 0.78f),
            border = BorderStroke(
                width = 1.2.dp,
                brush = Brush.verticalGradient(
                    colors = listOf(NeonPurple.copy(alpha = 0.8f), ElectricBlue.copy(alpha = 0.65f), CyanGlow.copy(alpha = 0.75f))
                )
            ),
            shadowElevation = 6.dp,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 4.dp, bottom = 10.dp)
                .width(134.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                HeroCapabilityRow(
                    icon = Icons.Filled.Mic,
                    label = stringResource(R.string.home_cap_voice_control),
                    accent = ElectricCyan,
                    testTagName = "cap_voice_control",
                    onClick = onVoiceControlClick
                )
                HeroCapabilityRow(
                    icon = Icons.Filled.Apps,
                    label = stringResource(R.string.home_cap_phone_control),
                    accent = EmeraldPulse,
                    testTagName = "app_control_chip",
                    onClick = onPhoneControlClick
                )
                HeroCapabilityRow(
                    icon = Icons.Filled.PhoneInTalk,
                    label = stringResource(R.string.home_cap_call_assistant),
                    accent = CyanGlow,
                    testTagName = "cap_call_assistant",
                    onClick = onCallAssistantClick
                )
                HeroCapabilityRow(
                    icon = Icons.Filled.Face,
                    label = stringResource(R.string.home_cap_3d_avatar),
                    accent = MagentaGlow,
                    testTagName = "cap_3d_avatar",
                    onClick = onAvatarToggleClick
                )
                HeroCapabilityRow(
                    icon = Icons.Filled.Star,
                    label = stringResource(R.string.home_cap_smart_assistant),
                    accent = AmberWarning,
                    testTagName = "cap_smart_assistant",
                    onClick = onSmartAssistantClick
                )
            }
        }
    }
}

@Composable
private fun HeroCapabilityRow(
    icon: ImageVector,
    label: String,
    accent: Color,
    testTagName: String,
    onClick: () -> Unit
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .testTag(testTagName)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(vertical = 3.dp, horizontal = 2.dp)
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(22.dp)
                .clip(CircleShape)
                .background(accent.copy(alpha = 0.20f))
                .border(1.dp, accent.copy(alpha = 0.65f), CircleShape)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(13.dp)
            )
        }
        Spacer(modifier = Modifier.width(6.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium
            ),
            color = StarlightWhite,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
fun FeatureTilesRow(
    onMusicClick: () -> Unit,
    onStudyClick: () -> Unit,
    onVentClick: () -> Unit,
    onPhotoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        QuickFeatureTile(
            icon = Icons.Filled.MusicNote,
            title = stringResource(R.string.home_tile_music),
            subtitle = stringResource(R.string.home_tile_music_sub),
            accent = PinkHeart,
            testTagName = "tile_music",
            onClick = onMusicClick,
            modifier = Modifier.weight(1f)
        )
        QuickFeatureTile(
            icon = Icons.AutoMirrored.Filled.MenuBook,
            title = stringResource(R.string.home_tile_study),
            subtitle = stringResource(R.string.home_tile_study_sub),
            accent = MagentaGlow,
            testTagName = "tile_study",
            onClick = onStudyClick,
            modifier = Modifier.weight(1f)
        )
        QuickFeatureTile(
            icon = Icons.Filled.ChatBubbleOutline,
            title = stringResource(R.string.home_tile_vent),
            subtitle = stringResource(R.string.home_tile_vent_sub),
            accent = AmberWarning,
            testTagName = "tile_vent",
            onClick = onVentClick,
            modifier = Modifier.weight(1f)
        )
        QuickFeatureTile(
            icon = Icons.Filled.CameraAlt,
            title = stringResource(R.string.home_tile_photo),
            subtitle = stringResource(R.string.home_tile_photo_sub),
            accent = ElectricCyan,
            testTagName = "tile_photo",
            onClick = onPhotoClick,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun QuickFeatureTile(
    icon: ImageVector,
    title: String,
    subtitle: String,
    accent: Color,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MidnightNavy.copy(alpha = 0.80f),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.verticalGradient(
                listOf(CyanGlow.copy(alpha = 0.7f), ElectricBlue.copy(alpha = 0.45f))
            )
        ),
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(16.dp))
            .testTag(testTagName)
            .clickable(role = Role.Button, onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 9.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = title,
                tint = accent,
                modifier = Modifier.size(21.dp)
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.sp
                ),
                color = StarlightWhite,
                maxLines = 1
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
                color = SoftSlate,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
fun DashboardBentoRow(
    tasks: List<PersonalMemory>,
    userMood: UserMood,
    onWeatherClick: () -> Unit,
    onTodayClick: () -> Unit,
    onMoodClick: () -> Unit,
    modifier: Modifier = Modifier,
    weatherState: WeatherUiState = WeatherUiState.Loading,
    orbState: OrbState = OrbState.IDLE,
    voicePersona: VoicePersona = VoicePersona.WARM_SWEET,
    liveCallState: LiveCallState = LiveCallState(),
    isWakeWordListening: Boolean = false
) {
    var currentTimeMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (isActive) {
            currentTimeMs = System.currentTimeMillis()
            delay(15_000L)
        }
    }

    val now = remember(currentTimeMs) { Date(currentTimeMs) }
    val dayNumber = remember(now) { SimpleDateFormat("d", Locale.getDefault()).format(now) }
    val monthYear = remember(now) { SimpleDateFormat("MMM yyyy", Locale.getDefault()).format(now) }
    val weekdayName = remember(now) { SimpleDateFormat("EEEE", Locale.getDefault()).format(now) }
    val fullTarikh = remember(now) { SimpleDateFormat("dd/MM/yyyy", Locale.getDefault()).format(now) }
    val timeText = remember(now) { SimpleDateFormat("hh:mm a", Locale.getDefault()).format(now) }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Card 1: Real Live Weather (Open-Meteo + HTTPS location)
        val readyWeather = (weatherState as? WeatherUiState.Ready)?.info
        val weatherIcon = when {
            readyWeather == null -> Icons.Filled.WbSunny
            readyWeather.weatherCode >= 95 -> Icons.Filled.Thunderstorm
            readyWeather.weatherCode in listOf(51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82) -> Icons.Filled.WaterDrop
            readyWeather.weatherCode in listOf(1, 2, 3, 45, 48) -> Icons.Filled.Cloud
            !readyWeather.isDay -> Icons.Filled.NightsStay
            else -> Icons.Filled.WbSunny
        }
        val weatherIconTint = when {
            readyWeather == null -> AmberWarning
            readyWeather.weatherCode >= 51 -> ElectricCyan
            !readyWeather.isDay -> LuminousViolet
            else -> AmberWarning
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MidnightNavy.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, CyanGlow.copy(alpha = 0.60f)),
            modifier = Modifier
                .weight(1f)
                .height(112.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("bento_weather_card")
                .clickable(role = Role.Button, onClick = onWeatherClick)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = weatherIcon,
                        contentDescription = null,
                        tint = weatherIconTint,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.home_card_weather),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                        color = StarlightWhite,
                        maxLines = 1
                    )
                }

                when (weatherState) {
                    is WeatherUiState.Ready -> {
                        Column {
                            Text(
                                text = "${weatherState.info.temperatureCelsius.roundToInt()}°C",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 20.sp
                                ),
                                color = StarlightWhite,
                                maxLines = 1
                            )
                            Text(
                                text = weatherState.info.conditionLabel,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                color = ElectricCyan,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.LocationOn,
                                contentDescription = null,
                                tint = CyanGlow,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(3.dp))
                            Text(
                                text = weatherState.info.locationLabel,
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                                color = SoftSlate,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    is WeatherUiState.Loading -> {
                        Column {
                            Text(
                                text = "--°C",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 19.sp
                                ),
                                color = ElectricCyan
                            )
                            Text(
                                text = "Updating...",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = SoftSlate,
                                maxLines = 1
                            )
                        }
                    }
                    is WeatherUiState.Error -> {
                        Column {
                            Text(
                                text = "Offline",
                                style = MaterialTheme.typography.titleMedium.copy(
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 16.sp
                                ),
                                color = AmberWarning
                            )
                            Text(
                                text = "Tap to retry",
                                style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                                color = SoftSlate,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // Card 2: Today (Real-time Date, Day, Full Tarikh & Clock + Tasks if saved)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MidnightNavy.copy(alpha = 0.80f),
            border = BorderStroke(1.dp, ElectricBlue.copy(alpha = 0.65f)),
            modifier = Modifier
                .weight(1.16f)
                .height(112.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("bento_today_card")
                .clickable(role = Role.Button, onClick = onTodayClick)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Filled.CalendarToday,
                            contentDescription = null,
                            tint = CyanGlow,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = stringResource(R.string.home_card_today),
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                            color = StarlightWhite
                        )
                    }
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = ElectricCyan,
                        maxLines = 1
                    )
                }

                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = dayNumber,
                        style = MaterialTheme.typography.titleLarge.copy(
                            fontWeight = FontWeight.Bold,
                            fontSize = 22.sp
                        ),
                        color = StarlightWhite
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Column(modifier = Modifier.padding(bottom = 2.dp)) {
                        Text(
                            text = monthYear,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = StarlightWhite.copy(alpha = 0.92f),
                            maxLines = 1
                        )
                        Text(
                            text = weekdayName,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                            color = CyanGlow,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = fullTarikh,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium
                        ),
                        color = SoftSlate,
                        maxLines = 1
                    )
                    if (tasks.isNotEmpty()) {
                        val firstTask = tasks.first()
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Filled.CheckBox,
                                contentDescription = null,
                                tint = EmeraldPulse,
                                modifier = Modifier.size(11.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = firstTask.content,
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontSize = 9.5.sp,
                                    fontFamily = fontFamilyForText(firstTask.content)
                                ),
                                color = StarlightWhite,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Card 3: Live AI Mood (Reacts dynamically to RADHA's live state & mood)
        val aiMood = remember(
            orbState,
            voicePersona,
            userMood,
            liveCallState.phase,
            isWakeWordListening
        ) {
            resolveAiMood(
                orbState = orbState,
                voicePersona = voicePersona,
                userMood = userMood,
                liveCallState = liveCallState,
                isWakeWordListening = isWakeWordListening
            )
        }
        val targetMoodAccent = when (aiMood.tone) {
            AiMoodTone.ATTENTIVE -> EmeraldPulse
            AiMoodTone.CURIOUS -> ElectricCyan
            AiMoodTone.EXPRESSIVE -> MagentaGlow
            AiMoodTone.ON_DUTY -> CyanGlow
            AiMoodTone.CONCERNED -> AmberWarning
            AiMoodTone.WARM_HAPPY -> MagentaGlow
            AiMoodTone.PLAYFUL_BRIGHT -> AmberWarning
            AiMoodTone.FOCUSED_READY -> ElectricCyan
            AiMoodTone.CALM_PEACEFUL -> LuminousViolet
        }
        val moodAccent by animateColorAsState(
            targetValue = targetMoodAccent,
            animationSpec = tween(durationMillis = 360),
            label = "ai_mood_accent"
        )
        val moodHeaderIcon = when (aiMood.tone) {
            AiMoodTone.ATTENTIVE -> Icons.Filled.GraphicEq
            AiMoodTone.CURIOUS -> Icons.Filled.Psychology
            AiMoodTone.EXPRESSIVE -> Icons.AutoMirrored.Rounded.VolumeUp
            AiMoodTone.ON_DUTY -> Icons.Filled.PhoneInTalk
            AiMoodTone.CONCERNED -> Icons.Filled.SentimentSatisfiedAlt
            AiMoodTone.WARM_HAPPY -> Icons.Filled.SentimentSatisfiedAlt
            AiMoodTone.PLAYFUL_BRIGHT -> Icons.Filled.AutoAwesome
            AiMoodTone.FOCUSED_READY -> Icons.Filled.Psychology
            AiMoodTone.CALM_PEACEFUL -> Icons.Filled.NightsStay
        }
        val moodFooterIcon = when (aiMood.tone) {
            AiMoodTone.ATTENTIVE -> Icons.Filled.Mic
            AiMoodTone.CURIOUS -> Icons.Filled.AutoAwesome
            AiMoodTone.EXPRESSIVE, AiMoodTone.WARM_HAPPY, AiMoodTone.PLAYFUL_BRIGHT, AiMoodTone.CALM_PEACEFUL -> Icons.Filled.Favorite
            AiMoodTone.ON_DUTY, AiMoodTone.FOCUSED_READY, AiMoodTone.CONCERNED -> Icons.Filled.Star
        }

        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MidnightNavy.copy(alpha = 0.80f),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.verticalGradient(
                    listOf(NeonPurple.copy(alpha = 0.75f), moodAccent.copy(alpha = 0.78f))
                )
            ),
            modifier = Modifier
                .weight(0.96f)
                .height(112.dp)
                .clip(RoundedCornerShape(18.dp))
                .testTag("bento_mood_card")
                .clickable(role = Role.Button, onClick = onMoodClick)
        ) {
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = moodHeaderIcon,
                        contentDescription = null,
                        tint = moodAccent,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(5.dp))
                    Text(
                        text = stringResource(R.string.home_card_mood),
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 12.sp),
                        color = StarlightWhite,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Text(
                    text = aiMood.label,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.5.sp
                    ),
                    color = moodAccent,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = moodFooterIcon,
                        contentDescription = null,
                        tint = if (moodFooterIcon == Icons.Filled.Favorite) PinkHeart else moodAccent,
                        modifier = Modifier.size(11.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = aiMood.tagline,
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.5.sp),
                        color = SoftSlate,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun VoiceTalkCapsuleBar(
    inputText: String,
    onInputChange: (String) -> Unit,
    onSend: () -> Unit,
    isListening: Boolean,
    isSpeaking: Boolean,
    isThinking: Boolean,
    onMicClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "voice_bar_pulse")
    val micPulse by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = if (isListening) 1.1f else 1.03f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (isListening) 550 else 1500, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "mic_capsule_scale"
    )
    val hasDraft = inputText.isNotBlank()

    Box(
        contentAlignment = Alignment.CenterEnd,
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 2.dp)
    ) {
        // Neon Capsule Bar with live inline text input + prompt placeholder
        Surface(
            shape = CircleShape,
            color = MidnightNavy.copy(alpha = 0.88f),
            border = BorderStroke(
                width = 1.4.dp,
                brush = Brush.horizontalGradient(
                    colors = listOf(ElectricCyan, ElectricBlue, NeonPurple, MagentaGlow)
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(end = 6.dp)
                .height(48.dp)
                .clip(CircleShape)
                .testTag("voice_talk_capsule")
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(start = 14.dp, end = 64.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.GraphicEq,
                    contentDescription = null,
                    tint = ElectricCyan,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    contentAlignment = Alignment.CenterStart,
                    modifier = Modifier.weight(1f)
                ) {
                    if (inputText.isEmpty()) {
                        Text(
                            text = if (isListening) {
                                stringResource(R.string.listening_hint)
                            } else {
                                stringResource(R.string.home_talk_bar_hint)
                            },
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.Medium
                            ),
                            color = StarlightWhite.copy(alpha = 0.88f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    BasicTextField(
                        value = inputText,
                        onValueChange = onInputChange,
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontSize = 13.sp,
                            fontFamily = fontFamilyForText(inputText),
                            color = StarlightWhite
                        ),
                        cursorBrush = SolidColor(ElectricCyan),
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Send
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = {
                                if (hasDraft && !isThinking) onSend()
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("chat_input_field")
                    )
                }

                if (hasDraft) {
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(listOf(ElectricCyan, ElectricBlue, MagentaGlow))
                            )
                            .testTag("send_button")
                            .clickable(enabled = !isThinking, role = Role.Button, onClick = onSend)
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Send,
                            contentDescription = stringResource(R.string.cd_send_message),
                            tint = StarlightWhite,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // Overlapping Raised Glowing Mic Circle
        val micDesc = if (isListening) stringResource(R.string.cd_mic_stop) else stringResource(R.string.cd_mic_start)
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(58.dp)
                .scale(micPulse)
                .clip(CircleShape)
                .background(
                    brush = if (isListening) {
                        Brush.linearGradient(listOf(CoralError, MagentaGlow, LuminousViolet))
                    } else {
                        Brush.linearGradient(listOf(ElectricCyan, ElectricBlue, NeonPurple))
                    }
                )
                .border(2.dp, StarlightWhite.copy(alpha = 0.75f), CircleShape)
                .testTag("mic_button")
                .semantics { contentDescription = micDesc }
                .clickable(role = Role.Button, onClick = onMicClick)
        ) {
            Icon(
                imageVector = if (isListening || isSpeaking) Icons.Filled.Stop else Icons.Filled.Mic,
                contentDescription = micDesc,
                tint = StarlightWhite,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

@Composable
fun RadhaNeonBottomNavBar(
    activeTab: RadhaNavTab,
    onSelectHome: () -> Unit,
    onSelectVision: () -> Unit,
    onCenterCrownClick: () -> Unit,
    onSelectMemory: () -> Unit,
    onSelectSettings: () -> Unit,
    modifier: Modifier = Modifier,
    isVoiceActive: Boolean = false
) {
    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier.fillMaxWidth()
    ) {
        // Glassmorphic Base Bar
        Surface(
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            color = MidnightNavy.copy(alpha = 0.94f),
            border = BorderStroke(
                width = 1.dp,
                brush = Brush.horizontalGradient(
                    listOf(ElectricCyan.copy(alpha = 0.55f), NeonPurple.copy(alpha = 0.55f), MagentaGlow.copy(alpha = 0.5f))
                )
            ),
            modifier = Modifier
                .fillMaxWidth()
                .height(62.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp),
                horizontalArrangement = Arrangement.SpaceAround,
                verticalAlignment = Alignment.CenterVertically
            ) {
                BottomNavItem(
                    icon = Icons.Filled.Home,
                    label = stringResource(R.string.nav_home),
                    selected = activeTab == RadhaNavTab.HOME,
                    testTagName = "nav_home_tab",
                    onClick = onSelectHome,
                    modifier = Modifier.weight(1f)
                )
                BottomNavItem(
                    icon = Icons.Filled.Visibility,
                    label = stringResource(R.string.nav_vision),
                    selected = activeTab == RadhaNavTab.VISION,
                    testTagName = "nav_vision_tab",
                    onClick = onSelectVision,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(68.dp))
                BottomNavItem(
                    icon = Icons.Filled.Psychology,
                    label = stringResource(R.string.nav_memory),
                    selected = activeTab == RadhaNavTab.MEMORY,
                    testTagName = "memory_chip",
                    onClick = onSelectMemory,
                    modifier = Modifier.weight(1f)
                )
                BottomNavItem(
                    icon = Icons.Filled.Settings,
                    label = stringResource(R.string.nav_settings),
                    selected = activeTab == RadhaNavTab.SETTINGS,
                    testTagName = "settings_button",
                    onClick = onSelectSettings,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Raised Center Glowing Crown Orb (Voice Activation on Home)
        val centerVoiceDesc = if (isVoiceActive) {
            stringResource(R.string.cd_mic_stop)
        } else {
            stringResource(R.string.cd_mic_start)
        }
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .offset(y = (-16).dp)
                .size(64.dp)
                .clip(CircleShape)
                .background(
                    Brush.radialGradient(
                        colors = if (isVoiceActive) {
                            listOf(ElectricCyan, ElectricBlue, SpaceBlack)
                        } else {
                            listOf(NeonPurple, RoyalBlueAura, SpaceBlack)
                        }
                    )
                )
                .border(
                    width = if (isVoiceActive) 2.6.dp else 2.2.dp,
                    brush = Brush.sweepGradient(
                        if (isVoiceActive) {
                            listOf(EmeraldPulse, ElectricCyan, MagentaGlow, EmeraldPulse)
                        } else {
                            listOf(ElectricCyan, NeonPurple, MagentaGlow, ElectricCyan)
                        }
                    ),
                    shape = CircleShape
                )
                .testTag("center_crown_orb_button")
                .semantics { contentDescription = centerVoiceDesc }
                .clickable(role = Role.Button, onClick = onCenterCrownClick)
        ) {
            GoldenCrownGlyph(modifier = Modifier.size(width = 30.dp, height = 20.dp))
        }
    }
}

@Composable
private fun BottomNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    testTagName: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clip(RoundedCornerShape(14.dp))
            .testTag(testTagName)
            .clickable(role = Role.Tab, onClick = onClick)
            .padding(vertical = 4.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = if (selected) ElectricCyan else SoftSlate,
            modifier = Modifier.size(21.dp)
        )
        Spacer(modifier = Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = 10.5.sp,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            ),
            color = if (selected) ElectricCyan else SoftSlate,
            maxLines = 1
        )
    }
}

@Composable
private fun GoldenCrownGlyph(modifier: Modifier = Modifier) {
    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val crownPath = Path().apply {
            moveTo(w * 0.14f, h * 0.88f)
            lineTo(w * 0.05f, h * 0.25f)
            lineTo(w * 0.30f, h * 0.54f)
            lineTo(w * 0.50f, h * 0.08f)
            lineTo(w * 0.70f, h * 0.54f)
            lineTo(w * 0.95f, h * 0.25f)
            lineTo(w * 0.86f, h * 0.88f)
            close()
        }
        drawPath(
            path = crownPath,
            color = GoldCrown.copy(alpha = 0.38f),
            style = Stroke(width = 6f, cap = StrokeCap.Round)
        )
        drawPath(
            path = crownPath,
            brush = Brush.verticalGradient(
                colors = listOf(Color(0xFFFFF3B0), GoldCrown, Color(0xFFF59E0B))
            )
        )
    }
}

private fun DrawScope.drawHologramPedestal(
    center: Offset,
    width: Float,
    height: Float,
    primary: Color,
    secondary: Color,
    pulse: Float
) {
    // Upward soft hologram light beam
    drawRect(
        brush = Brush.verticalGradient(
            colors = listOf(Color.Transparent, primary.copy(alpha = 0.22f * pulse)),
            startY = center.y - height * 2.2f,
            endY = center.y
        ),
        topLeft = Offset(center.x - width * 0.36f, center.y - height * 2.2f),
        size = Size(width * 0.72f, height * 2.2f)
    )

    val ringScales = listOf(1.0f, 0.78f, 0.58f, 0.38f)
    ringScales.forEachIndexed { idx, scale ->
        val rw = width * scale
        val rh = height * scale
        val tl = Offset(center.x - rw / 2f, center.y - rh / 2f)
        val strokeColor = if (idx % 2 == 0) primary else secondary
        drawOval(
            color = strokeColor.copy(alpha = 0.25f * pulse),
            topLeft = tl,
            size = Size(rw, rh),
            style = Stroke(width = 7f)
        )
        drawOval(
            color = strokeColor.copy(alpha = (0.85f - idx * 0.1f).coerceIn(0.4f, 1f)),
            topLeft = tl,
            size = Size(rw, rh),
            style = Stroke(width = if (idx == 0) 2.5f else 2f)
        )
    }
}

private fun DrawScope.drawCircuitBrackets(
    w: Float,
    h: Float,
    accent: Color
) {
    val lineColor = accent.copy(alpha = 0.30f)
    val leftPath = Path().apply {
        moveTo(w * 0.04f, h * 0.22f)
        lineTo(w * 0.11f, h * 0.28f)
        lineTo(w * 0.11f, h * 0.65f)
        lineTo(w * 0.05f, h * 0.73f)
    }
    drawPath(path = leftPath, color = lineColor, style = Stroke(width = 1.6f))

    val rightPath = Path().apply {
        moveTo(w * 0.96f, h * 0.22f)
        lineTo(w * 0.89f, h * 0.28f)
        lineTo(w * 0.89f, h * 0.65f)
        lineTo(w * 0.95f, h * 0.73f)
    }
    drawPath(path = rightPath, color = lineColor, style = Stroke(width = 1.6f))
}

@Composable
fun RadhaPureChatHeader(
    isThinking: Boolean,
    isSpeaking: Boolean,
    onBackHomeClick: () -> Unit,
    onHistoryClick: () -> Unit,
    onNewChatClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val statusText = when {
        isThinking -> stringResource(R.string.status_thinking)
        isSpeaking -> stringResource(R.string.status_speaking)
        else -> stringResource(R.string.status_ready)
    }
    val statusColor = when {
        isThinking -> NeonPurple
        isSpeaking -> ElectricCyan
        else -> EmeraldPulse
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .size(42.dp)
                .clip(CircleShape)
                .background(MidnightNavy.copy(alpha = 0.78f))
                .border(1.dp, CyanGlow.copy(alpha = 0.45f), CircleShape)
                .testTag("chat_back_home_button")
                .clickable(role = Role.Button, onClick = onBackHomeClick)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = stringResource(R.string.cd_back_home),
                tint = StarlightWhite,
                modifier = Modifier.size(20.dp)
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier.weight(1f)
        ) {
            Text(
                text = stringResource(R.string.chat_header_title),
                style = MaterialTheme.typography.titleMedium.copy(
                    fontFamily = SpaceGroteskFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                ),
                color = StarlightWhite,
                maxLines = 1
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusColor)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = statusText,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.sp),
                    color = SoftSlate
                )
            }
        }

        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MidnightNavy.copy(alpha = 0.78f))
                    .border(1.dp, ElectricBlue.copy(alpha = 0.45f), CircleShape)
                    .testTag("chat_history_button")
                    .clickable(role = Role.Button, onClick = onHistoryClick)
            ) {
                Icon(
                    imageVector = Icons.Filled.History,
                    contentDescription = stringResource(R.string.cd_history_button),
                    tint = ElectricCyan,
                    modifier = Modifier.size(19.dp)
                )
            }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MidnightNavy.copy(alpha = 0.78f))
                    .border(1.dp, NeonPurple.copy(alpha = 0.55f), CircleShape)
                    .testTag("chat_new_button")
                    .clickable(role = Role.Button, onClick = onNewChatClick)
            ) {
                Icon(
                    imageVector = Icons.Filled.AddComment,
                    contentDescription = stringResource(R.string.cd_new_chat_button),
                    tint = StarlightWhite,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
fun FullBodyHologramShowcase(
    orbState: OrbState,
    rmsLevel: Float,
    contentDescription: String?,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "fullbody_showcase_anim")
    val motionCycle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2f * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "showcase_motion"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "showcase_breath"
    )
    val smoothedRms by animateFloatAsState(
        targetValue = rmsLevel.coerceIn(0f, 1f),
        animationSpec = tween(durationMillis = 100),
        label = "showcase_rms"
    )
    val accent by animateColorAsState(
        targetValue = when (orbState) {
            OrbState.ERROR -> CoralError
            OrbState.THINKING -> NeonPurple
            OrbState.SPEAKING -> ElectricCyan
            OrbState.LISTENING -> EmeraldPulse
            OrbState.IDLE -> ElectricCyan
        },
        animationSpec = tween(260),
        label = "showcase_accent"
    )

    val floatOffsetDp = when (orbState) {
        OrbState.SPEAKING -> sin(motionCycle * 2.2f) * 2.6f
        OrbState.LISTENING -> -1.5f + sin(motionCycle * 1.4f) * (2.0f + smoothedRms * 2.5f)
        else -> sin(motionCycle) * 2.2f
    }
    val swayDeg = when (orbState) {
        OrbState.THINKING -> -1.0f + sin(motionCycle) * 0.6f
        OrbState.SPEAKING -> sin(motionCycle * 1.8f) * 0.9f
        else -> sin(motionCycle * 0.8f) * 0.45f
    }
    val breatheScale = 1f + breath * 0.014f + (if (orbState == OrbState.LISTENING) smoothedRms * 0.018f else 0f)

    Box(
        contentAlignment = Alignment.BottomCenter,
        modifier = modifier
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            val cx = w * 0.5f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        ElectricBlue.copy(alpha = 0.28f + smoothedRms * 0.12f),
                        LuminousViolet.copy(alpha = 0.16f),
                        Color.Transparent
                    ),
                    center = Offset(cx, h * 0.42f),
                    radius = h * 0.48f
                ),
                radius = h * 0.48f,
                center = Offset(cx, h * 0.42f)
            )

            val ringRadius = minOf(w, h) * 0.40f
            drawCircle(
                brush = Brush.sweepGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.42f),
                        ElectricBlue.copy(alpha = 0.20f),
                        NeonPurple.copy(alpha = 0.42f),
                        accent.copy(alpha = 0.42f)
                    ),
                    center = Offset(cx, h * 0.42f)
                ),
                radius = ringRadius,
                center = Offset(cx, h * 0.42f),
                style = Stroke(width = 2.4f)
            )

            drawHologramPedestal(
                center = Offset(cx, h * 0.91f),
                width = w * 0.82f,
                height = h * 0.135f,
                primary = accent,
                secondary = NeonPurple,
                pulse = 0.74f + 0.26f * abs(sin(motionCycle * 1.4f)) + smoothedRms * 0.25f
            )
        }

        Image(
            painter = painterResource(id = R.drawable.img_radha_fullbody),
            contentDescription = contentDescription,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxHeight(0.93f)
                .padding(bottom = 14.dp)
                .graphicsLayer {
                    transformOrigin = TransformOrigin(0.5f, 0.92f)
                    rotationZ = swayDeg
                    translationY = floatOffsetDp * density
                    scaleX = breatheScale
                    scaleY = breatheScale
                }
        )
    }
}

