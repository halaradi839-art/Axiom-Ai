package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.R
import com.example.ui.theme.LocalAxiomColors
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin

enum class CoreVisualState {
    IDLE,
    THINKING,
    STREAMING,
    LISTENING,
    SPEAKING,
    ERROR,
    OFFLINE
}

@Composable
fun HexagonCore(
    state: CoreVisualState,
    modifier: Modifier = Modifier,
    micAmplitude: Float = 0f,
    showOrbitTicks: Boolean = true
) {
    val description = stringResource(R.string.core_content_description)
    val colors = MaterialTheme.colorScheme
    val extended = LocalAxiomColors.current

    val infiniteTransition = rememberInfiniteTransition(label = "axiom_core_motion")

    val breathPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "idle_breath"
    )

    val pulsePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 950, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "thinking_pulse"
    )

    val ripplePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ripple_wave"
    )

    val orbitAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 9000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "orbit_rotation"
    )

    val smoothedMic by animateFloatAsState(
        targetValue = micAmplitude.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 280f),
        label = "mic_level"
    )

    val accentColor: Color
    val secondaryAccent: Color
    when (state) {
        CoreVisualState.ERROR -> {
            accentColor = colors.error
            secondaryAccent = colors.error
        }
        CoreVisualState.OFFLINE -> {
            accentColor = extended.warningAccent
            secondaryAccent = extended.warningAccent
        }
        else -> {
            accentColor = colors.primary
            secondaryAccent = extended.accentBright
        }
    }

    val isActive = state == CoreVisualState.THINKING ||
        state == CoreVisualState.STREAMING ||
        state == CoreVisualState.LISTENING ||
        state == CoreVisualState.SPEAKING

    val pulseAmount = when (state) {
        CoreVisualState.THINKING -> pulsePhase
        CoreVisualState.STREAMING -> 0.45f + pulsePhase * 0.55f
        CoreVisualState.LISTENING -> 0.35f + smoothedMic * 0.65f
        CoreVisualState.SPEAKING -> 0.35f + pulsePhase * 0.45f
        CoreVisualState.IDLE -> breathPhase * 0.28f
        CoreVisualState.ERROR, CoreVisualState.OFFLINE -> 0.22f
    }

    val outerFrameColor = colors.onSurface.copy(alpha = if (isActive) 0.52f else 0.34f)
    val surfaceFill = if (extended.isDark) {
        colors.surfaceContainerHigh.copy(alpha = 0.92f)
    } else {
        colors.surface.copy(alpha = 0.96f)
    }

    Canvas(
        modifier = modifier.semantics {
            contentDescription = description
        }
    ) {
        val diameter = min(size.width, size.height)
        if (diameter <= 0f) return@Canvas
        val center = Offset(size.width / 2f, size.height / 2f)
        val baseRadius = diameter * 0.46f
        val strokeBase = (diameter * 0.022f).coerceAtLeast(1.3f)

        // 1. Soft atmospheric radial glow behind the hexagon core
        val glowRadius = baseRadius * (1.12f + pulseAmount * 0.30f)
        val glowAlpha = when (state) {
            CoreVisualState.THINKING -> 0.28f + pulsePhase * 0.26f
            CoreVisualState.STREAMING -> 0.26f + pulsePhase * 0.22f
            CoreVisualState.LISTENING -> 0.26f + smoothedMic * 0.34f
            CoreVisualState.SPEAKING -> 0.22f + pulsePhase * 0.18f
            CoreVisualState.ERROR, CoreVisualState.OFFLINE -> 0.22f
            CoreVisualState.IDLE -> 0.12f + breathPhase * 0.10f
        }
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    accentColor.copy(alpha = glowAlpha),
                    accentColor.copy(alpha = glowAlpha * 0.3f),
                    Color.Transparent
                ),
                center = center,
                radius = glowRadius
            ),
            radius = glowRadius,
            center = center
        )

        // 2. Expanding hexagonal pulse ripple when active
        if (isActive) {
            val rippleScale = 0.72f + ripplePhase * 0.42f
            val rippleAlpha = (1f - ripplePhase) * when (state) {
                CoreVisualState.THINKING -> 0.65f
                CoreVisualState.STREAMING -> 0.55f
                CoreVisualState.LISTENING -> 0.5f + smoothedMic * 0.35f
                CoreVisualState.SPEAKING -> 0.48f
                else -> 0f
            }
            val rippleHex = hexagonPath(center, baseRadius * rippleScale)
            drawPath(
                path = rippleHex,
                color = accentColor.copy(alpha = rippleAlpha),
                style = Stroke(width = strokeBase * 0.85f, join = StrokeJoin.Round)
            )
        }

        // 3. Optional subtle rotating orbital vertex arcs for precision feel
        if (showOrbitTicks) {
            val rotation = when (state) {
                CoreVisualState.THINKING -> orbitAngle * 1.4f
                CoreVisualState.STREAMING -> orbitAngle
                CoreVisualState.LISTENING -> -orbitAngle * 0.7f
                CoreVisualState.SPEAKING -> orbitAngle * 0.5f
                CoreVisualState.IDLE -> orbitAngle * 0.15f
                CoreVisualState.ERROR, CoreVisualState.OFFLINE -> 0f
            }
            rotate(degrees = rotation, pivot = center) {
                val orbitRadius = baseRadius * 0.96f
                val arcSpan = 28f
                for (i in 0 until 6) {
                    val angleRad = (-90.0 + i * 60.0) * PI / 180.0
                    val dotPos = Offset(
                        center.x + (orbitRadius * cos(angleRad)).toFloat(),
                        center.y + (orbitRadius * sin(angleRad)).toFloat()
                    )
                    drawCircle(
                        color = accentColor.copy(alpha = if (isActive) 0.85f else 0.38f),
                        radius = strokeBase * 1.05f,
                        center = dotPos
                    )
                }
                val arcDiameter = orbitRadius * 2f
                val arcTopLeft = Offset(center.x - orbitRadius, center.y - orbitRadius)
                for (i in 0 until 3) {
                    drawArc(
                        color = outerFrameColor.copy(alpha = if (isActive) 0.55f else 0.25f),
                        startAngle = i * 120f + 16f,
                        sweepAngle = arcSpan,
                        useCenter = false,
                        topLeft = arcTopLeft,
                        size = androidx.compose.ui.geometry.Size(arcDiameter, arcDiameter),
                        style = Stroke(width = strokeBase * 0.6f, cap = StrokeCap.Round)
                    )
                }
            }
        }

        // 4. Outer structural hexagon with bevel feel
        val scaleBoost = when (state) {
            CoreVisualState.THINKING -> 0.95f + pulsePhase * 0.08f
            CoreVisualState.LISTENING -> 0.96f + smoothedMic * 0.09f
            CoreVisualState.STREAMING -> 0.96f + pulsePhase * 0.05f
            else -> 1f
        }
        val outerRadius = baseRadius * 0.84f * scaleBoost
        val outerHex = hexagonPath(center, outerRadius)
        drawPath(path = outerHex, color = surfaceFill)
        drawPath(
            path = outerHex,
            brush = Brush.linearGradient(
                colors = listOf(
                    colors.onSurface.copy(alpha = 0.68f),
                    accentColor.copy(alpha = if (isActive) 0.88f else 0.52f),
                    colors.onSurface.copy(alpha = 0.28f)
                ),
                start = Offset(center.x - outerRadius, center.y - outerRadius),
                end = Offset(center.x + outerRadius, center.y + outerRadius)
            ),
            style = Stroke(width = strokeBase * 1.25f, join = StrokeJoin.Round)
        )

        // 5. Inner precision lattice hexagon
        val midRadius = outerRadius * 0.72f
        val midHex = hexagonPath(center, midRadius)
        drawPath(
            path = midHex,
            color = accentColor.copy(alpha = 0.25f + pulseAmount * 0.55f),
            style = Stroke(width = strokeBase * 0.9f, join = StrokeJoin.Round)
        )

        // 6. Three symmetrical facet struts connecting outer vertices to inner ring
        for (i in 0 until 6 step 2) {
            val outerPt = hexVertex(center, outerRadius * 0.97f, i)
            val innerPt = hexVertex(center, midRadius * 0.96f, i)
            drawLine(
                color = colors.onSurface.copy(alpha = if (isActive) 0.42f else 0.24f),
                start = outerPt,
                end = innerPt,
                strokeWidth = strokeBase * 0.65f,
                cap = StrokeCap.Round
            )
        }

        // 7. Luminous rose-pink diamond core
        val coreHeight = midRadius * (0.58f + pulseAmount * 0.26f)
        val coreWidth = coreHeight * 0.68f
        val diamond = Path().apply {
            moveTo(center.x, center.y - coreHeight)
            lineTo(center.x + coreWidth, center.y)
            lineTo(center.x, center.y + coreHeight)
            lineTo(center.x - coreWidth, center.y)
            close()
        }
        drawPath(
            path = diamond,
            brush = Brush.linearGradient(
                colors = listOf(
                    secondaryAccent.copy(alpha = 0.95f),
                    accentColor
                ),
                start = Offset(center.x, center.y - coreHeight),
                end = Offset(center.x, center.y + coreHeight)
            )
        )
        // Sharp specular facet highlight inside the core
        val innerHighlight = Path().apply {
            moveTo(center.x, center.y - coreHeight * 0.62f)
            lineTo(center.x + coreWidth * 0.42f, center.y)
            lineTo(center.x, center.y + coreHeight * 0.12f)
            lineTo(center.x - coreWidth * 0.42f, center.y)
            close()
        }
        drawPath(
            path = innerHighlight,
            color = Color.White.copy(alpha = 0.35f + pulseAmount * 0.35f)
        )
    }
}

private fun hexVertex(center: Offset, radius: Float, index: Int): Offset {
    val angleRad = (-90.0 + index * 60.0) * PI / 180.0
    return Offset(
        center.x + (radius * cos(angleRad)).toFloat(),
        center.y + (radius * sin(angleRad)).toFloat()
    )
}

private fun hexagonPath(center: Offset, radius: Float): Path = Path().apply {
    val first = hexVertex(center, radius, 0)
    moveTo(first.x, first.y)
    for (i in 1 until 6) {
        val pt = hexVertex(center, radius, i)
        lineTo(pt.x, pt.y)
    }
    close()
}
