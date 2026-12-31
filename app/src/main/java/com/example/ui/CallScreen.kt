package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CallEnd
import androidx.compose.material.icons.rounded.ClosedCaption
import androidx.compose.material.icons.rounded.ClosedCaptionOff
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.R
import com.example.ui.components.CoreVisualState
import com.example.ui.theme.DarkAtmosphereGlow
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkOnSurface
import com.example.ui.theme.DarkOnSurfaceVariant
import com.example.ui.theme.DarkPrimary
import com.example.ui.theme.DarkSurface
import com.example.ui.theme.DarkSurfaceContainerHigh
import com.example.ui.theme.DarkWarningAccent
import kotlinx.coroutines.delay
import java.util.Locale

@Composable
fun CallScreen(
    uiState: AxiomUiState,
    isMuted: Boolean,
    hasMicPermission: Boolean,
    lastUserUtterance: String,
    lastAxiomCaption: String,
    onToggleMute: () -> Unit,
    onInterruptAndSpeak: () -> Unit,
    onEndCall: () -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler(onBack = onEndCall)

    var showCaptions by remember { mutableStateOf(true) }
    var elapsedSeconds by remember { mutableLongStateOf(0L) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(1000L)
            elapsedSeconds += 1L
        }
    }

    val infiniteTransition = rememberInfiniteTransition(label = "call_companion_anim")
    val breath by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breath"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )
    val smoothedMic by animateFloatAsState(
        targetValue = uiState.micAmplitude.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 260f),
        label = "call_mic_smooth"
    )

    val isActiveVoice = uiState.isSpeaking || uiState.isListening || uiState.isBusy
    val statusLabel = when {
        !uiState.isOnline -> stringResource(R.string.status_offline)
        uiState.isThinking -> stringResource(R.string.status_thinking)
        uiState.isStreaming -> stringResource(R.string.status_streaming)
        uiState.isSpeaking -> stringResource(R.string.status_speaking)
        uiState.isListening -> stringResource(R.string.status_listening)
        isMuted -> stringResource(R.string.call_status_muted)
        !hasMicPermission -> stringResource(R.string.mic_permission_denied_title).uppercase(Locale.ROOT)
        else -> stringResource(R.string.call_status_ready)
    }

    val statusDotColor = when {
        !uiState.isOnline -> DarkWarningAccent
        uiState.coreState == CoreVisualState.ERROR -> MaterialTheme.colorScheme.error
        isActiveVoice -> DarkPrimary
        else -> DarkOnSurfaceVariant
    }

    val previewPainter = if (LocalInspectionMode.current) {
        painterResource(R.drawable.img_axiom_body_1798713070649)
    } else {
        null
    }

    // Call screen intentionally stays in deep slate studio aesthetic to match the full-body render.
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        DarkAtmosphereGlow.copy(alpha = 0.65f),
                        DarkBackground,
                        DarkBackground
                    )
                )
            )
            .testTag("call_screen")
    ) {
        // Full-body photorealistic original Axiom companion centered with subtle breathing motion
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = 64.dp, bottom = 140.dp),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = R.drawable.img_axiom_body_1798713070649,
                contentDescription = stringResource(R.string.call_companion_desc),
                placeholder = previewPainter,
                error = previewPainter,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(3f / 4f, matchHeightConstraintsFirst = true)
                    .graphicsLayer {
                        val s = 1f + breath * 0.015f + if (uiState.isSpeaking) pulse * 0.018f else 0f
                        scaleX = s
                        scaleY = s
                        translationY = -breath * 6f
                    }
                    .testTag("call_axiom_body")
            )

            // Live rose-pink acoustic halo synced around Axiom's chest core
            Canvas(
                modifier = Modifier
                    .fillMaxHeight()
                    .aspectRatio(3f / 4f, matchHeightConstraintsFirst = true)
            ) {
                val coreCenter = Offset(x = size.width * 0.50f, y = size.height * 0.305f)
                val baseR = size.width * 0.08f
                val energy = when {
                    uiState.isListening -> 0.45f + smoothedMic * 0.55f
                    uiState.isSpeaking -> 0.50f + pulse * 0.50f
                    uiState.isBusy -> 0.40f + pulse * 0.45f
                    else -> 0.14f + breath * 0.16f
                }

                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            DarkPrimary.copy(alpha = (0.36f * energy).coerceIn(0f, 0.55f)),
                            DarkPrimary.copy(alpha = (0.12f * energy).coerceIn(0f, 0.22f)),
                            Color.Transparent
                        ),
                        center = coreCenter,
                        radius = baseR * (2.2f + energy * 1.6f)
                    ),
                    radius = baseR * (2.2f + energy * 1.6f),
                    center = coreCenter
                )

                if (isActiveVoice) {
                    val ringRadius = baseR * (1.25f + pulse * 1.35f + smoothedMic * 0.8f)
                    drawCircle(
                        color = DarkPrimary.copy(alpha = (1f - pulse) * 0.48f),
                        radius = ringRadius,
                        center = coreCenter,
                        style = Stroke(width = 2.5f)
                    )
                }
            }
        }

        // Top vignette gradient for clean header contrast
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(DarkBackground.copy(alpha = 0.92f), Color.Transparent)
                    )
                )
        )

        // Bottom vignette gradient behind captions & controls
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(310.dp)
                .align(Alignment.BottomCenter)
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Transparent,
                            DarkBackground.copy(alpha = 0.88f),
                            DarkBackground
                        )
                    )
                )
        )

        // Header bar
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 20.dp, vertical = 14.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = stringResource(R.string.call_title),
                style = MaterialTheme.typography.titleLarge,
                color = DarkOnSurface
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(7.dp)
                        .clip(CircleShape)
                        .background(statusDotColor)
                )
                Text(
                    text = "$statusLabel · ${formatDuration(elapsedSeconds)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = statusDotColor,
                    modifier = Modifier.testTag("call_status_label")
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = stringResource(R.string.call_voice_note),
                style = MaterialTheme.typography.labelSmall,
                color = DarkOnSurfaceVariant.copy(alpha = 0.72f)
            )
        }

        // Bottom captions + dock
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 18.dp, vertical = 16.dp)
                .align(Alignment.BottomCenter),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (!hasMicPermission) {
                Surface(
                    color = DarkSurfaceContainerHigh.copy(alpha = 0.94f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, DarkPrimary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 520.dp)
                        .testTag("call_mic_required_banner")
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = stringResource(R.string.call_mic_required),
                            style = MaterialTheme.typography.bodySmall,
                            color = DarkOnSurface,
                            textAlign = TextAlign.Center
                        )
                        TextButton(onClick = onEndCall) {
                            Text(stringResource(R.string.call_back_to_chat), color = DarkPrimary)
                        }
                    }
                }
            } else {
                AnimatedVisibility(
                    visible = showCaptions,
                    enter = fadeIn(),
                    exit = fadeOut()
                ) {
                    Surface(
                        color = DarkSurface.copy(alpha = 0.84f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.dp, DarkPrimary.copy(alpha = 0.25f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .widthIn(max = 520.dp)
                            .testTag("call_caption_card")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            if (lastUserUtterance.isNotBlank()) {
                                Text(
                                    text = "YOU: $lastUserUtterance",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = DarkOnSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            val displayCaption = when {
                                uiState.isStreaming && uiState.streamingText.isNotBlank() -> uiState.streamingText
                                uiState.isThinking -> "Calibrating response…"
                                lastAxiomCaption.isNotBlank() -> lastAxiomCaption
                                else -> stringResource(R.string.call_captions_hint)
                            }
                            Text(
                                text = displayCaption,
                                style = MaterialTheme.typography.bodyMedium,
                                color = DarkOnSurface,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            // Control dock
            Surface(
                color = DarkSurfaceContainerHigh.copy(alpha = 0.92f),
                shape = CircleShape,
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
                modifier = Modifier.widthIn(max = 420.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Mute / Unmute Mic
                    FilledIconButton(
                        onClick = onToggleMute,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = if (isMuted) Color.White.copy(alpha = 0.14f) else DarkPrimary.copy(alpha = 0.2f),
                            contentColor = if (isMuted) DarkOnSurface else DarkPrimary
                        ),
                        modifier = Modifier
                            .size(54.dp)
                            .testTag("call_mute_button")
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.Rounded.MicOff else Icons.Rounded.Mic,
                            contentDescription = stringResource(
                                if (isMuted) R.string.action_unmute_mic else R.string.action_mute_mic
                            ),
                            modifier = Modifier.size(24.dp)
                        )
                    }

                    // Interrupt reply / push-to-speak turn button
                    FilledIconButton(
                        onClick = onInterruptAndSpeak,
                        enabled = hasMicPermission,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = DarkPrimary,
                            contentColor = Color(0xFF260615),
                            disabledContainerColor = Color.White.copy(alpha = 0.08f),
                            disabledContentColor = DarkOnSurfaceVariant.copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .size(58.dp)
                            .testTag("call_speak_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = stringResource(R.string.action_interrupt_reply),
                            modifier = Modifier.size(26.dp)
                        )
                    }

                    // Toggle live captions
                    FilledIconButton(
                        onClick = { showCaptions = !showCaptions },
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color.White.copy(alpha = 0.08f),
                            contentColor = if (showCaptions) DarkOnSurface else DarkOnSurfaceVariant
                        ),
                        modifier = Modifier
                            .size(54.dp)
                            .testTag("call_captions_button")
                    ) {
                        Icon(
                            imageVector = if (showCaptions) {
                                Icons.Rounded.ClosedCaption
                            } else {
                                Icons.Rounded.ClosedCaptionOff
                            },
                            contentDescription = stringResource(R.string.action_toggle_captions),
                            modifier = Modifier.size(22.dp)
                        )
                    }

                    // End Call
                    FilledIconButton(
                        onClick = onEndCall,
                        shape = CircleShape,
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = Color(0xFFDC2626),
                            contentColor = Color.White
                        ),
                        modifier = Modifier
                            .size(58.dp)
                            .testTag("call_end_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.CallEnd,
                            contentDescription = stringResource(R.string.action_end_call),
                            modifier = Modifier.size(25.dp)
                        )
                    }
                }
            }
        }
    }
}

private fun formatDuration(totalSeconds: Long): String {
    val minutes = totalSeconds / 60L
    val seconds = totalSeconds % 60L
    return String.format(Locale.ROOT, "%02d:%02d", minutes, seconds)
}
