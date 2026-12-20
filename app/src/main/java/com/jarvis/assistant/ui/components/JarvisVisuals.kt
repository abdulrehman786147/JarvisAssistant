package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Deep-space dark navy background with soft cyan/purple glows and a subtle starfield.
 */
@Composable
fun SpaceBackground(modifier: Modifier = Modifier) {
    val stars = remember {
        val rnd = Random(42)
        List(110) { Triple(rnd.nextFloat(), rnd.nextFloat(), rnd.nextFloat()) }
    }
    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    Color(0xFF040817),
                    Color(0xFF08102B),
                    Color(0xFF120A2A),
                    Color(0xFF040817)
                )
            )
        )
        // Cyan glow near the top (behind the orb)
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x3322D3EE), Color(0x118B5CF6), Color.Transparent),
                center = Offset(size.width * 0.50f, size.height * 0.16f),
                radius = size.width * 0.85f
            ),
            radius = size.width * 0.85f,
            center = Offset(size.width * 0.50f, size.height * 0.16f)
        )
        // Purple glow near the bottom-left
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x338B5CF6), Color.Transparent),
                center = Offset(size.width * 0.12f, size.height * 0.88f),
                radius = size.width * 0.80f
            ),
            radius = size.width * 0.80f,
            center = Offset(size.width * 0.12f, size.height * 0.88f)
        )
        // Pink glow near the top-right
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(Color(0x22EC4899), Color.Transparent),
                center = Offset(size.width * 0.90f, size.height * 0.40f),
                radius = size.width * 0.55f
            ),
            radius = size.width * 0.55f,
            center = Offset(size.width * 0.90f, size.height * 0.40f)
        )
        // Stars
        stars.forEachIndexed { index, (fx, fy, fr) ->
            val color = when {
                index % 9 == 0 -> Color(0xFFB388FF)
                index % 7 == 0 -> Color(0xFF67E8F9)
                else -> Color.White
            }
            drawCircle(
                color = color,
                radius = (0.6f + fr * 1.5f).dp.toPx(),
                center = Offset(fx * size.width, fy * size.height),
                alpha = 0.25f + fr * 0.55f
            )
        }
    }
}

/**
 * Small glowing atom/network logo shown in the top bar.
 */
@Composable
fun AtomLogo(modifier: Modifier = Modifier, logoSize: Dp = 28.dp) {
    val transition = rememberInfiniteTransition(label = "atom")
    val angle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(14000, easing = LinearEasing)),
        label = "atomSpin"
    )
    Canvas(modifier = modifier.size(logoSize)) {
        val c = Offset(size.width / 2f, size.height / 2f)
        val r = size.minDimension * 0.40f
        rotate(angle, pivot = c) {
            listOf(0f, 60f, 120f).forEachIndexed { i, deg ->
                rotate(deg, pivot = c) {
                    drawOval(
                        color = if (i % 2 == 0) Color(0xFF22D3EE) else Color(0xFFA855F7),
                        topLeft = Offset(c.x - r * 1.25f, c.y - r * 0.48f),
                        size = Size(r * 2.5f, r * 0.96f),
                        style = Stroke(width = 1.4.dp.toPx())
                    )
                }
            }
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Color.White, Color(0xFF22D3EE), Color(0xFF8B5CF6)),
                    center = c,
                    radius = r * 0.60f
                ),
                radius = r * 0.42f,
                center = c
            )
        }
    }
}

/**
 * Glowing neon sphere with waveform lines on both sides, like the hero artwork.
 */
@Composable
fun JarvisOrb(modifier: Modifier = Modifier, orbHeight: Dp = 205.dp) {
    val transition = rememberInfiniteTransition(label = "orb")
    val phase by transition.animateFloat(
        initialValue = 0f,
        targetValue = (2 * PI).toFloat(),
        animationSpec = infiniteRepeatable(tween(5200, easing = LinearEasing)),
        label = "orbWave"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(2300, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "orbPulse"
    )
    Canvas(modifier = modifier.fillMaxWidth().height(orbHeight)) {
        val cx = size.width / 2f
        val cy = size.height / 2f
        val r = size.height * 0.30f * pulse
        val center = Offset(cx, cy)

        // Soft aura behind the sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0x5522D3EE),
                    Color(0x448B5CF6),
                    Color(0x22EC4899),
                    Color.Transparent
                ),
                center = center,
                radius = r * 2.6f
            ),
            radius = r * 2.6f,
            center = center
        )

        // Waveform lines left and right of the orb
        val waveColors = listOf(Color(0xFF22D3EE), Color(0xFFA855F7), Color(0xFFF472B6))
        waveColors.forEachIndexed { idx, col ->
            for (side in listOf(-1, 1)) {
                val path = Path()
                val startX = if (side == -1) 0f else cx + r * 0.55f
                val endX = if (side == -1) cx - r * 0.55f else size.width
                val steps = 56
                for (i in 0..steps) {
                    val t = i / steps.toFloat()
                    val x = startX + (endX - startX) * t
                    // Amplitude is bigger near the orb and tapers toward the screen edge
                    val nearOrb = if (side == -1) t else 1f - t
                    val envelope = 0.25f + 0.75f * sin(nearOrb * PI.toFloat() * 0.9f)
                    val amp = size.height * 0.17f * envelope
                    val y = cy + sin(t * 9f + phase + idx * 0.9f) * amp * (1f - idx * 0.18f)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(
                    path = path,
                    color = col.copy(alpha = 0.72f - idx * 0.18f),
                    style = Stroke(
                        width = (1.8f - idx * 0.35f).dp.toPx(),
                        cap = StrokeCap.Round
                    )
                )
            }
        }

        // Orbit rings around the sphere
        listOf(
            -22f to Color(0xFF22D3EE),
            22f to Color(0xFFA855F7),
            68f to Color(0xFFEC4899)
        ).forEach { (deg, col) ->
            rotate(deg, pivot = center) {
                drawOval(
                    color = col.copy(alpha = 0.75f),
                    topLeft = Offset(cx - r * 1.28f, cy - r * 0.42f),
                    size = Size(r * 2.56f, r * 0.84f),
                    style = Stroke(width = 1.3.dp.toPx())
                )
            }
        }

        // Glass sphere
        drawCircle(
            brush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFE0FBFF),
                    Color(0xFF67E8F9),
                    Color(0xFF818CF8),
                    Color(0xFF7C3AED),
                    Color(0xFF1E1B4B)
                ),
                center = Offset(cx - r * 0.30f, cy - r * 0.35f),
                radius = r * 1.5f
            ),
            radius = r,
            center = center
        )
        // Glass highlight + inner ring
        drawCircle(
            color = Color.White.copy(alpha = 0.22f),
            radius = r * 0.55f,
            center = Offset(cx - r * 0.28f, cy - r * 0.32f),
            style = Stroke(width = 1.2.dp.toPx())
        )
        drawCircle(
            color = Color(0xFF22D3EE).copy(alpha = 0.55f),
            radius = r * 0.82f,
            center = center,
            style = Stroke(width = 1.1.dp.toPx())
        )

        // Sparkles around the orb
        listOf(
            Triple(0.13f, 0.26f, 2.2f),
            Triple(0.86f, 0.18f, 1.8f),
            Triple(0.80f, 0.82f, 2.0f),
            Triple(0.20f, 0.80f, 1.6f),
            Triple(0.50f, 0.07f, 1.6f),
            Triple(0.07f, 0.58f, 1.4f)
        ).forEach { (fx, fy, rad) ->
            drawCircle(
                color = if (rad > 1.9f) Color(0xFFF0ABFC) else Color(0xFF67E8F9),
                radius = rad.dp.toPx(),
                center = Offset(size.width * fx, size.height * fy),
                alpha = 0.85f
            )
        }
    }
}

/**
 * Large circular glowing microphone button ("Tap to speak").
 * Has a soft pulsing neon aura and a cyan→purple gradient disc.
 */
@Composable
fun GlowingMicButton(
    isListening: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    buttonSize: Dp = 92.dp
) {
    val transition = rememberInfiniteTransition(label = "micGlow")
    val pulse by transition.animateFloat(
        initialValue = if (isListening) 0.88f else 0.78f,
        targetValue = if (isListening) 1.18f else 1.02f,
        animationSpec = infiniteRepeatable(
            tween(durationMillis = if (isListening) 650 else 1800, easing = FastOutSlowInEasing),
            RepeatMode.Reverse
        ),
        label = "micPulse"
    )
    Box(
        modifier = modifier
            .size(buttonSize)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = this.size.width / 2f
            val cy = this.size.height / 2f
            val maxR = this.size.minDimension / 2f
            val center = Offset(cx, cy)

            // Pulsing outer aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0x7722D3EE),
                        Color(0x558B5CF6),
                        Color(0x33EC4899),
                        Color.Transparent
                    ),
                    center = center,
                    radius = maxR * pulse
                ),
                radius = maxR * pulse,
                center = center
            )

            // Outer decorative ring
            drawCircle(
                color = Color(0xFF67E8F9).copy(alpha = 0.55f),
                radius = maxR * 0.88f,
                center = center,
                style = Stroke(width = 1.3.dp.toPx())
            )

            // Inner glowing gradient disc
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF22D3EE), Color(0xFF6366F1), Color(0xFFA855F7)),
                    start = Offset(cx - maxR, cy - maxR),
                    end = Offset(cx + maxR, cy + maxR)
                ),
                radius = maxR * 0.62f,
                center = center
            )

            // Soft top highlight on the disc
            drawCircle(
                color = Color.White.copy(alpha = 0.25f),
                radius = maxR * 0.34f,
                center = Offset(cx - maxR * 0.16f, cy - maxR * 0.22f)
            )
            drawCircle(
                color = Color.White.copy(alpha = 0.35f),
                radius = maxR * 0.62f,
                center = center,
                style = Stroke(width = 1.dp.toPx())
            )
        }

        Icon(
            imageVector = if (isListening) Icons.Filled.Stop else Icons.Filled.Mic,
            contentDescription = if (isListening) "Stop listening" else "Tap to speak",
            tint = Color.White,
            modifier = Modifier.size(buttonSize * 0.32f)
        )
    }
}
