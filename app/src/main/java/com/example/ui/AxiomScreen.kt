package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Logout
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.rounded.ArrowOutward
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.MicOff
import androidx.compose.material.icons.rounded.StopCircle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.MessageEntity
import com.example.data.local.MessageRole
import com.example.ui.components.AxiomMessageCard
import com.example.ui.components.ChatComposer
import com.example.ui.components.CoreVisualState
import com.example.ui.components.ErrorMessageCard
import com.example.ui.components.HexagonCore
import com.example.ui.components.ThinkingIndicatorRow
import com.example.ui.components.UserMessageBubble
import com.example.ui.theme.LocalAxiomColors

@Composable
fun AxiomScreen(
    uiState: AxiomUiState,
    snackbarHostState: SnackbarHostState,
    onInputChanged: (String) -> Unit,
    onSend: (String?) -> Unit,
    onStopGeneration: () -> Unit,
    onMicClick: () -> Unit,
    onToggleTts: () -> Unit,
    onStopSpeaking: () -> Unit,
    onSpeakMessage: (String) -> Unit,
    onToggleTheme: () -> Unit,
    onRequestClearChat: () -> Unit,
    onDismissClearChat: () -> Unit,
    onConfirmClearChat: () -> Unit,
    onRetryMessage: (MessageEntity) -> Unit,
    onDismissMicBanner: () -> Unit,
    onOpenAppSettings: () -> Unit,
    onCopied: () -> Unit,
    onSignOut: (() -> Unit)? = null,
    onStartCall: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val extended = LocalAxiomColors.current
    @Suppress("DEPRECATION")
    val clipboardManager = LocalClipboardManager.current
    val listState = rememberLazyListState()

    val itemCount = uiState.messages.size +
        (if (uiState.isThinking || uiState.isStreaming) 1 else 0)

    LaunchedEffect(itemCount, uiState.streamingText.length) {
        if (itemCount > 0) {
            listState.animateScrollToItem(itemCount - 1)
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        extended.atmosphereGlow.copy(alpha = if (extended.isDark) 0.55f else 0.72f),
                        colors.background,
                        colors.background
                    )
                )
            )
    ) {
        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = Color.Transparent,
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState)
            },
            topBar = {
                AxiomTopBar(
                    uiState = uiState,
                    onToggleTts = onToggleTts,
                    onStopSpeaking = onStopSpeaking,
                    onToggleTheme = onToggleTheme,
                    onRequestClearChat = onRequestClearChat,
                    onSignOut = onSignOut,
                    onStartCall = onStartCall
                )
            },
            bottomBar = {
                Column(modifier = Modifier.fillMaxWidth()) {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = colors.outlineVariant.copy(alpha = 0.7f)
                    )
                    ChatComposer(
                        inputText = uiState.inputText,
                        isBusy = uiState.isBusy,
                        isListening = uiState.isListening,
                        micAmplitude = uiState.micAmplitude,
                        onInputChanged = onInputChanged,
                        onSend = { onSend(null) },
                        onStopGeneration = onStopGeneration,
                        onMicClick = onMicClick
                    )
                }
            }
        ) { innerPadding ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .widthIn(max = 720.dp)
                ) {
                    AnimatedVisibility(
                        visible = !uiState.isOnline,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        OfflineBanner()
                    }

                    AnimatedVisibility(
                        visible = uiState.showMicPermissionDeniedBanner,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically()
                    ) {
                        MicPermissionDeniedBanner(
                            onOpenSettings = onOpenAppSettings,
                            onDismiss = onDismissMicBanner
                        )
                    }
                }

                if (uiState.messages.isEmpty() && !uiState.isThinking && !uiState.isStreaming) {
                    AxiomEmptyState(
                        coreState = uiState.coreState,
                        micAmplitude = uiState.micAmplitude,
                        onSuggestionClick = { suggestion -> onSend(suggestion) },
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 600.dp)
                    )
                } else {
                    LazyColumn(
                        state = listState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .widthIn(max = 720.dp)
                            .testTag("chat_list"),
                        contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(
                            items = uiState.messages,
                            key = { it.id }
                        ) { message ->
                            when {
                                message.isError -> ErrorMessageCard(
                                    message = message,
                                    onRetry = { onRetryMessage(message) }
                                )
                                message.role == MessageRole.USER -> UserMessageBubble(
                                    message = message
                                )
                                else -> AxiomMessageCard(
                                    text = message.text,
                                    timestamp = message.timestamp,
                                    isStreaming = false,
                                    onCopy = {
                                        clipboardManager.setText(AnnotatedString(message.text))
                                        onCopied()
                                    },
                                    onSpeak = { onSpeakMessage(message.text) }
                                )
                            }
                        }

                        if (uiState.isThinking) {
                            item(key = "axiom_thinking") {
                                ThinkingIndicatorRow()
                            }
                        } else if (uiState.isStreaming) {
                            item(key = "axiom_streaming") {
                                AxiomMessageCard(
                                    text = uiState.streamingText,
                                    timestamp = null,
                                    isStreaming = true,
                                    onCopy = null,
                                    onSpeak = null,
                                    modifier = Modifier.testTag("streaming_message")
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (uiState.showClearDialog) {
        AlertDialog(
            onDismissRequest = onDismissClearChat,
            containerColor = colors.surfaceContainerHigh,
            title = {
                Text(
                    text = stringResource(R.string.clear_dialog_title),
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface
                )
            },
            text = {
                Text(
                    text = stringResource(R.string.clear_dialog_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(
                    onClick = onConfirmClearChat,
                    colors = ButtonDefaults.textButtonColors(contentColor = colors.error),
                    modifier = Modifier.testTag("confirm_clear_button")
                ) {
                    Text(stringResource(R.string.clear_dialog_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = onDismissClearChat,
                    modifier = Modifier.testTag("cancel_clear_button")
                ) {
                    Text(stringResource(R.string.clear_dialog_cancel))
                }
            },
            modifier = Modifier.testTag("clear_chat_dialog")
        )
    }
}

@Composable
private fun AxiomTopBar(
    uiState: AxiomUiState,
    onToggleTts: () -> Unit,
    onStopSpeaking: () -> Unit,
    onToggleTheme: () -> Unit,
    onRequestClearChat: () -> Unit,
    onSignOut: (() -> Unit)? = null,
    onStartCall: (() -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme
    val extended = LocalAxiomColors.current

    val (statusTextRes, statusColor) = when (uiState.coreState) {
        CoreVisualState.IDLE -> R.string.status_standby to colors.onSurfaceVariant
        CoreVisualState.THINKING -> R.string.status_thinking to colors.primary
        CoreVisualState.STREAMING -> R.string.status_streaming to colors.primary
        CoreVisualState.LISTENING -> R.string.status_listening to colors.primary
        CoreVisualState.SPEAKING -> R.string.status_speaking to colors.primary
        CoreVisualState.OFFLINE -> R.string.status_offline to extended.warningAccent
        CoreVisualState.ERROR -> R.string.status_error to colors.error
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(colors.surface.copy(alpha = 0.78f))
            .statusBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 760.dp)
                .align(Alignment.CenterHorizontally)
                .padding(start = 12.dp, end = 6.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            HexagonCore(
                state = uiState.coreState,
                micAmplitude = uiState.micAmplitude,
                modifier = Modifier
                    .size(40.dp)
                    .testTag("header_hexagon_core"),
                showOrbitTicks = true
            )
            Spacer(modifier = Modifier.size(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(R.string.brand_wordmark),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(statusColor)
                    )
                    Text(
                        text = stringResource(statusTextRes),
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        maxLines = 1,
                        modifier = Modifier.testTag("core_status_label")
                    )
                }
            }

            if (onStartCall != null) {
                IconButton(
                    onClick = onStartCall,
                    modifier = Modifier.testTag("start_call_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Call,
                        contentDescription = stringResource(R.string.action_start_call),
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            if (uiState.isSpeaking) {
                IconButton(
                    onClick = onStopSpeaking,
                    modifier = Modifier.testTag("stop_speaking_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.StopCircle,
                        contentDescription = stringResource(R.string.action_stop_speaking),
                        tint = colors.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            IconButton(
                onClick = onToggleTts,
                modifier = Modifier.testTag("tts_toggle_button")
            ) {
                Icon(
                    imageVector = if (uiState.ttsEnabled) {
                        Icons.AutoMirrored.Rounded.VolumeUp
                    } else {
                        Icons.AutoMirrored.Outlined.VolumeOff
                    },
                    contentDescription = stringResource(
                        if (uiState.ttsEnabled) R.string.action_tts_disable else R.string.action_tts_enable
                    ),
                    tint = if (uiState.ttsEnabled) colors.primary else colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                onClick = onToggleTheme,
                modifier = Modifier.testTag("theme_toggle_button")
            ) {
                Icon(
                    imageVector = if (extended.isDark) Icons.Outlined.LightMode else Icons.Outlined.DarkMode,
                    contentDescription = stringResource(R.string.action_theme_toggle),
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            IconButton(
                onClick = onRequestClearChat,
                enabled = uiState.messages.isNotEmpty(),
                modifier = Modifier.testTag("clear_chat_button")
            ) {
                Icon(
                    imageVector = Icons.Outlined.DeleteSweep,
                    contentDescription = stringResource(R.string.action_clear_chat),
                    tint = if (uiState.messages.isNotEmpty()) {
                        colors.onSurfaceVariant
                    } else {
                        colors.onSurfaceVariant.copy(alpha = 0.32f)
                    },
                    modifier = Modifier.size(22.dp)
                )
            }

            if (onSignOut != null) {
                IconButton(
                    onClick = onSignOut,
                    modifier = Modifier.testTag("sign_out_button")
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Outlined.Logout,
                        contentDescription = stringResource(R.string.action_sign_out),
                        tint = colors.onSurfaceVariant,
                        modifier = Modifier.size(21.dp)
                    )
                }
            }
        }
        HorizontalDivider(
            thickness = 1.dp,
            color = colors.outlineVariant.copy(alpha = 0.65f)
        )
    }
}

@Composable
private fun AxiomEmptyState(
    coreState: CoreVisualState,
    micAmplitude: Float,
    onSuggestionClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val suggestions = listOf(
        stringResource(R.string.suggestion_1),
        stringResource(R.string.suggestion_2),
        stringResource(R.string.suggestion_3),
        stringResource(R.string.suggestion_4)
    )

    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp)
            .testTag("empty_state"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        HexagonCore(
            state = coreState,
            micAmplitude = micAmplitude,
            modifier = Modifier
                .size(144.dp)
                .testTag("hero_hexagon_core"),
            showOrbitTicks = true
        )
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.empty_greeting_title),
            style = MaterialTheme.typography.headlineMedium,
            color = colors.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.empty_greeting_body),
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.widthIn(max = 380.dp)
        )
        Spacer(modifier = Modifier.height(14.dp))
        Surface(
            color = colors.surfaceContainer.copy(alpha = 0.85f),
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Text(
                text = stringResource(R.string.empty_scope_note),
                style = MaterialTheme.typography.labelSmall,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
            )
        }
        Spacer(modifier = Modifier.height(24.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            suggestions.forEachIndexed { idx, prompt ->
                Surface(
                    color = colors.surfaceContainer,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .clickable { onSuggestionClick(prompt) }
                        .testTag("suggestion_chip_$idx")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        Spacer(modifier = Modifier.size(10.dp))
                        Icon(
                            imageVector = Icons.Rounded.ArrowOutward,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineBanner() {
    val extended = LocalAxiomColors.current
    Surface(
        color = extended.warningContainer,
        border = BorderStroke(1.dp, extended.warningAccent.copy(alpha = 0.45f)),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("offline_banner")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.CloudOff,
                contentDescription = null,
                tint = extended.warningAccent,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = stringResource(R.string.error_no_internet_title),
                style = MaterialTheme.typography.labelLarge,
                color = extended.onWarningContainer
            )
        }
    }
}

@Composable
private fun MicPermissionDeniedBanner(
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        color = colors.surfaceContainerHigh,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("mic_denied_banner")
    ) {
        Column(
            modifier = Modifier.padding(start = 14.dp, end = 8.dp, top = 12.dp, bottom = 6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Rounded.MicOff,
                    contentDescription = null,
                    tint = colors.primary,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = stringResource(R.string.mic_permission_denied_title),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface
                )
            }
            Text(
                text = stringResource(R.string.mic_permission_denied_body),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, end = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(
                    onClick = onDismiss,
                    modifier = Modifier.testTag("mic_banner_dismiss_button")
                ) {
                    Text(stringResource(R.string.mic_permission_dismiss))
                }
                TextButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("mic_banner_settings_button")
                ) {
                    Text(stringResource(R.string.mic_permission_settings))
                }
            }
        }
    }
}
