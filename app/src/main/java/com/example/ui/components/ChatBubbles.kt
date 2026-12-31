package com.example.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassEmpty
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.TimerOff
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.ChatErrorKind
import com.example.data.local.MessageEntity
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.LocalAxiomColors
import java.text.DateFormat
import java.util.Date

@Composable
fun UserMessageBubble(
    message: MessageEntity,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val timeLabel = remember(message.timestamp) { formatTimestamp(message.timestamp) }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.End
    ) {
        Text(
            text = "${stringResource(R.string.role_user)} · $timeLabel",
            style = MaterialTheme.typography.labelSmall,
            color = colors.onSurfaceVariant.copy(alpha = 0.72f),
            modifier = Modifier.padding(end = 6.dp, bottom = 4.dp)
        )
        Surface(
            color = colors.surfaceContainerHighest,
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 4.dp
            ),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 310.dp)
        ) {
            SelectionContainer {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                )
            }
        }
    }
}

@Composable
fun AxiomMessageCard(
    text: String,
    timestamp: Long?,
    isStreaming: Boolean,
    onCopy: (() -> Unit)?,
    onSpeak: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val timeLabel = remember(timestamp) {
        timestamp?.let { formatTimestamp(it) }
    }

    val cursorTransition = rememberInfiniteTransition(label = "stream_cursor")
    val cursorAlpha by cursorTransition.animateFloat(
        initialValue = 1f,
        targetValue = 0.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 520),
            repeatMode = RepeatMode.Reverse
        ),
        label = "cursor_blink"
    )

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.Start
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.padding(start = 2.dp, bottom = 4.dp)
        ) {
            Text(
                text = if (timeLabel != null) {
                    "${stringResource(R.string.role_axiom)} · $timeLabel"
                } else {
                    "${stringResource(R.string.role_axiom)} · ${stringResource(R.string.status_streaming)}"
                },
                style = MaterialTheme.typography.labelSmall,
                color = colors.primary
            )
        }

        Surface(
            color = colors.surfaceContainer,
            shape = RoundedCornerShape(
                topStart = 4.dp,
                topEnd = 18.dp,
                bottomStart = 18.dp,
                bottomEnd = 18.dp
            ),
            border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.5f)),
            modifier = Modifier.widthIn(max = 520.dp)
        ) {
            Row(modifier = Modifier.fillMaxWidth()) {
                // Crisp vertical rose-pink indicator accent bar
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(18.dp)
                        .padding(top = 0.dp)
                        .align(Alignment.Top)
                        .background(
                            color = colors.primary.copy(alpha = if (isStreaming) 1f else 0.72f),
                            shape = RoundedCornerShape(bottomEnd = 2.dp)
                        )
                )
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 13.dp, end = 14.dp, top = 12.dp, bottom = 8.dp)
                ) {
                    SelectionContainer {
                        FormattedAxiomText(
                            rawText = text,
                            showCursor = isStreaming,
                            cursorAlpha = cursorAlpha
                        )
                    }

                    if (!isStreaming && (onCopy != null || onSpeak != null)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 2.dp),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (onSpeak != null) {
                                IconButton(
                                    onClick = onSpeak,
                                    modifier = Modifier.testTag("message_speak_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                                        contentDescription = stringResource(R.string.action_tts_enable),
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (onCopy != null) {
                                IconButton(
                                    onClick = onCopy,
                                    modifier = Modifier.testTag("message_copy_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentCopy,
                                        contentDescription = stringResource(R.string.action_copy),
                                        tint = colors.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Spacer(modifier = Modifier.height(6.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ThinkingIndicatorRow(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .testTag("thinking_indicator"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Surface(
            color = colors.surfaceContainer,
            shape = RoundedCornerShape(
                topStart = 4.dp,
                topEnd = 16.dp,
                bottomStart = 16.dp,
                bottomEnd = 16.dp
            ),
            border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.35f))
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                HexagonCore(
                    state = CoreVisualState.THINKING,
                    modifier = Modifier.size(30.dp),
                    showOrbitTicks = false
                )
                Column {
                    Text(
                        text = stringResource(R.string.status_thinking),
                        style = MaterialTheme.typography.labelMedium,
                        color = colors.primary
                    )
                    Text(
                        text = "Calibrating a suitably precise reply…",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
fun ErrorMessageCard(
    message: MessageEntity,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val extended = LocalAxiomColors.current
    val kind = remember(message.errorKind) {
        ChatErrorKind.entries.firstOrNull { it.name == message.errorKind } ?: ChatErrorKind.FAILED
    }

    val isWarning = kind == ChatErrorKind.RATE_LIMIT || kind == ChatErrorKind.NO_INTERNET
    val containerColor = if (isWarning) extended.warningContainer else colors.errorContainer
    val contentColor = if (isWarning) extended.onWarningContainer else colors.onErrorContainer
    val accentColor = if (isWarning) extended.warningAccent else colors.error

    val (icon, titleRes, bodyRes) = when (kind) {
        ChatErrorKind.NO_INTERNET -> Triple(
            Icons.Rounded.CloudOff,
            R.string.error_no_internet_title,
            R.string.error_no_internet_body
        )
        ChatErrorKind.RATE_LIMIT -> Triple(
            Icons.Rounded.HourglassEmpty,
            R.string.error_rate_limit_title,
            R.string.error_rate_limit_body
        )
        ChatErrorKind.TIMEOUT -> Triple(
            Icons.Rounded.TimerOff,
            R.string.error_timeout_title,
            R.string.error_timeout_body
        )
        ChatErrorKind.APP_CHECK -> Triple(
            Icons.Rounded.Shield,
            R.string.error_app_check_title,
            R.string.error_app_check_body
        )
        else -> Triple(
            Icons.Rounded.ErrorOutline,
            R.string.error_generic_title,
            R.string.error_generic_body
        )
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag("error_card_${kind.name.lowercase()}"),
        horizontalAlignment = Alignment.Start
    ) {
        Surface(
            color = containerColor,
            shape = RoundedCornerShape(16.dp),
            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f)),
            modifier = Modifier.widthIn(max = 460.dp)
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = stringResource(titleRes),
                        tint = accentColor,
                        modifier = Modifier.size(20.dp)
                    )
                    Text(
                        text = stringResource(titleRes),
                        style = MaterialTheme.typography.titleSmall,
                        color = contentColor
                    )
                }
                Text(
                    text = stringResource(bodyRes),
                    style = MaterialTheme.typography.bodyMedium,
                    color = contentColor.copy(alpha = 0.9f)
                )
                if (!message.retryPrompt.isNullOrBlank()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        FilledTonalButton(
                            onClick = onRetry,
                            colors = ButtonDefaults.filledTonalButtonColors(
                                containerColor = accentColor.copy(alpha = 0.2f),
                                contentColor = contentColor
                            ),
                            modifier = Modifier.testTag("retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = stringResource(R.string.action_retry),
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FormattedAxiomText(
    rawText: String,
    showCursor: Boolean,
    cursorAlpha: Float
) {
    val colors = MaterialTheme.colorScheme
    val blocks = remember(rawText) { splitCodeBlocks(rawText) }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        blocks.forEachIndexed { index, block ->
            val isLast = index == blocks.lastIndex
            if (block.isCode) {
                Surface(
                    color = colors.surfaceContainerLow,
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, colors.outline.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = block.content,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontFamily = JetBrainsMonoFontFamily,
                            letterSpacing = 0.sp
                        ),
                        color = colors.onSurface,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            } else {
                val annotated = remember(block.content, colors.primary, colors.surfaceContainerHighest) {
                    parseInlineMarkdown(
                        text = block.content,
                        codeBg = colors.surfaceContainerHighest,
                        codeFg = colors.primary
                    )
                }
                Row(verticalAlignment = Alignment.Bottom) {
                    Text(
                        text = if (isLast && showCursor) {
                            buildAnnotatedString {
                                append(annotated)
                                append(
                                    AnnotatedString(
                                        text = " ▍",
                                        spanStyle = SpanStyle(color = colors.primary.copy(alpha = cursorAlpha))
                                    )
                                )
                            }
                        } else {
                            annotated
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = colors.onSurface
                    )
                }
            }
        }
    }
}

private data class TextBlock(val content: String, val isCode: Boolean)

private fun splitCodeBlocks(raw: String): List<TextBlock> {
    val result = mutableListOf<TextBlock>()
    val regex = Regex("```[a-zA-Z0-9_-]*\\n?([\\s\\S]*?)```")
    var cursor = 0
    for (match in regex.findAll(raw)) {
        if (match.range.first > cursor) {
            val before = raw.substring(cursor, match.range.first).trim('\n')
            if (before.isNotEmpty()) result.add(TextBlock(before, isCode = false))
        }
        val code = match.groupValues[1].trimEnd('\n')
        result.add(TextBlock(code, isCode = true))
        cursor = match.range.last + 1
    }
    if (cursor < raw.length) {
        val after = raw.substring(cursor).trim('\n')
        if (after.isNotEmpty()) result.add(TextBlock(after, isCode = false))
    }
    if (result.isEmpty()) result.add(TextBlock(raw, isCode = false))
    return result
}

private fun parseInlineMarkdown(
    text: String,
    codeBg: Color,
    codeFg: Color
): AnnotatedString {
    val tokenRegex = Regex("(`[^`]+`|\\*\\*[^*]+\\*\\*|\\*[^*]+\\*)")
    return buildAnnotatedString {
        var cursor = 0
        for (match in tokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                append(text.substring(cursor, match.range.first))
            }
            val token = match.value
            when {
                token.startsWith("`") && token.endsWith("`") -> {
                    pushStyle(
                        SpanStyle(
                            fontFamily = JetBrainsMonoFontFamily,
                            background = codeBg,
                            color = codeFg
                        )
                    )
                    append(" ${token.substring(1, token.length - 1)} ")
                    pop()
                }
                token.startsWith("**") && token.endsWith("**") -> {
                    pushStyle(SpanStyle(fontWeight = FontWeight.SemiBold))
                    append(token.substring(2, token.length - 2))
                    pop()
                }
                token.startsWith("*") && token.endsWith("*") -> {
                    pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                    append(token.substring(1, token.length - 1))
                    pop()
                }
            }
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            append(text.substring(cursor))
        }
    }
}

private fun formatTimestamp(timestampMs: Long): String {
    return DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(timestampMs))
}
