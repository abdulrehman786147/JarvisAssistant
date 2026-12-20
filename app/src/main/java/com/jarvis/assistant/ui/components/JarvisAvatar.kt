package com.jarvis.assistant.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.jarvis.assistant.voice.ListenState

/**
 * Animated 3D-style holographic female AI avatar (Jarvis).
 *
 * Drawn entirely on Canvas so it works offline with zero external assets:
 * she blinks, breathes (gentle bob), glows with orbital rings, and her lips
 * move when speaking / listening / thinking. The accent colour reacts to the
 * current [state] so the UI feels alive like Yesmin / Jarvis AI.
 */
@Composable
fun JarvisAvatar(
    state: ListenState,
    modifier: Modifier = Modifier,
    avatarSize: Dp = 220.dp
) {
    val transition = rememberInfiniteTransition(label = "avatar")
    val bob by transition.animateFloat(
        initialValue = -1f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(2600, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "bob"
    )
    val glow by transition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "glow"
    )
    val blinkPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4300, easing = LinearEasing)),
        label = "blink"
    )
    val mouthWave by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(230, easing = LinearEasing), RepeatMode.Reverse),
        label = "mouth"
    )
    val ringAngle by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(16000, easing = LinearEasing)),
        label = "ring"
    )

    val accent = when (state) {
        ListenState.LISTENING -> Color(0xFFF472B6)
        ListenState.THINKING -> Color(0xFFFBBF24)
        ListenState.SPEAKING -> Color(0xFF67E8F9)
        ListenState.ERROR -> Color(0xFFF87171)
        ListenState.IDLE -> Color(0xFFA855F7)
    }
    val accent2 = when (state) {
        ListenState.LISTENING -> Color(0xFFEC4899)
        ListenState.THINKING -> Color(0xFFF59E0B)
        ListenState.SPEAKING -> Color(0xFF22D3EE)
        ListenState.ERROR -> Color(0xFFEF4444)
        ListenState.IDLE -> Color(0xFF22D3EE)
    }

    Box(modifier = modifier.size(avatarSize), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.size(avatarSize)) {
            val minD = size.minDimension
            val s = minD / 100f
            val cx = size.width / 2f
            val cy = size.height / 2f + bob * 1.4f * s
            val eyeOpen = if (blinkPhase > 0.958f) 0.08f else 1f
            val aura = 0.28f + glow * 0.22f

            fun p(x: Float, y: Float) = Offset(cx + x * s, cy + y * s)

            // ---------- Soft aura behind avatar ----------
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = aura),
                        accent2.copy(alpha = aura * 0.55f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy - 2 * s),
                    radius = 50 * s
                ),
                radius = 50 * s,
                center = Offset(cx, cy - 2 * s)
            )

            // ---------- Spinning orbital rings ----------
            rotate(ringAngle, pivot = Offset(cx, cy - 2 * s)) {
                drawOval(
                    color = accent.copy(alpha = 0.55f),
                    topLeft = Offset(cx - 42 * s, cy - 20 * s),
                    size = Size(84 * s, 36 * s),
                    style = Stroke(width = 1.1f * s)
                )
                drawCircle(
                    color = accent2.copy(alpha = 0.9f),
                    radius = 1.8f * s,
                    center = Offset(cx + 42 * s, cy - 2 * s)
                )
            }
            rotate(-ringAngle * 0.7f, pivot = Offset(cx, cy - 2 * s)) {
                drawOval(
                    color = accent2.copy(alpha = 0.35f),
                    topLeft = Offset(cx - 36 * s, cy - 34 * s),
                    size = Size(72 * s, 66 * s),
                    style = Stroke(width = 0.9f * s)
                )
            }

            // ---------- Hologram base rings ----------
            drawOval(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(cx - 26 * s, cy + 37 * s),
                size = Size(52 * s, 11 * s),
                style = Stroke(width = 1.6f * s)
            )
            drawOval(
                color = accent2.copy(alpha = 0.35f),
                topLeft = Offset(cx - 18 * s, cy + 38.5f * s),
                size = Size(36 * s, 7 * s),
                style = Stroke(width = 1f * s)
            )

            // ---------- Back hair (long flowing waves) ----------
            val hairBack = Path().apply {
                moveTo(cx, cy - 41 * s)
                cubicTo(cx - 28 * s, cy - 37 * s, cx - 35 * s, cy - 8 * s, cx - 29 * s, cy + 18 * s)
                cubicTo(cx - 27 * s, cy + 30 * s, cx - 15 * s, cy + 31 * s, cx - 13 * s, cy + 15 * s)
                lineTo(cx + 13 * s, cy + 15 * s)
                cubicTo(cx + 15 * s, cy + 31 * s, cx + 27 * s, cy + 30 * s, cx + 29 * s, cy + 18 * s)
                cubicTo(cx + 35 * s, cy - 8 * s, cx + 28 * s, cy - 37 * s, cx, cy - 41 * s)
                close()
            }
            drawPath(
                path = hairBack,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF6D28D9), Color(0xFF3B0764), Color(0xFF1E1B4B)),
                    startY = cy - 42 * s,
                    endY = cy + 32 * s
                )
            )
            drawPath(
                path = hairBack,
                color = accent.copy(alpha = 0.55f),
                style = Stroke(width = 1.3f * s, cap = StrokeCap.Round)
            )

            // ---------- Shoulders / futuristic outfit ----------
            val body = Path().apply {
                moveTo(cx - 31 * s, cy + 43 * s)
                quadraticBezierTo(cx - 24 * s, cy + 24 * s, cx - 7 * s, cy + 19 * s)
                lineTo(cx + 7 * s, cy + 19 * s)
                quadraticBezierTo(cx + 24 * s, cy + 24 * s, cx + 31 * s, cy + 43 * s)
                close()
            }
            drawPath(
                path = body,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFF312E81), Color(0xFF111A3D), Color(0xFF070C1F)),
                    startY = cy + 18 * s,
                    endY = cy + 44 * s
                )
            )
            drawPath(
                path = body,
                color = accent.copy(alpha = 0.8f),
                style = Stroke(width = 1.2f * s, cap = StrokeCap.Round)
            )
            // Collar neon lines
            val collar = Path().apply {
                moveTo(cx - 9 * s, cy + 22 * s)
                lineTo(cx, cy + 29 * s)
                lineTo(cx + 9 * s, cy + 22 * s)
            }
            drawPath(
                path = collar,
                brush = Brush.horizontalGradient(listOf(accent2, accent), startX = cx - 9 * s, endX = cx + 9 * s),
                style = Stroke(width = 1.6f * s, cap = StrokeCap.Round)
            )
            drawCircle(
                color = Color(0xFFE0F2FE),
                radius = 1.5f * s,
                center = Offset(cx, cy + 27 * s)
            )

            // ---------- Neck ----------
            drawRoundRect(
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFF3A6C8), Color(0xFFC97BA8)),
                    startY = cy + 8 * s,
                    endY = cy + 22 * s
                ),
                topLeft = Offset(cx - 5 * s, cy + 8 * s),
                size = Size(10 * s, 14 * s),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(4 * s, 4 * s)
            )

            // ---------- Face ----------
            val faceCenter = Offset(cx, cy - 3 * s)
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFF5F8),
                        Color(0xFFFFDCEC),
                        Color(0xFFF4B0D2),
                        Color(0xFFC084D8)
                    ),
                    center = Offset(cx - 4 * s, cy - 10 * s),
                    radius = 30 * s
                ),
                topLeft = Offset(cx - 17.5f * s, cy - 25.5f * s),
                size = Size(35 * s, 44 * s)
            )
            // Soft side shading for 3D depth
            drawOval(
                brush = Brush.radialGradient(
                    colors = listOf(Color(0x33FFFFFF), Color.Transparent),
                    center = Offset(cx - 6 * s, cy - 11 * s),
                    radius = 16 * s
                ),
                topLeft = Offset(cx - 16 * s, cy - 24 * s),
                size = Size(22 * s, 28 * s)
            )
            drawOval(
                color = accent.copy(alpha = 0.35f),
                topLeft = Offset(cx - 17.5f * s, cy - 25.5f * s),
                size = Size(35 * s, 44 * s),
                style = Stroke(width = 0.9f * s)
            )

            // ---------- Hair fringe / front bangs ----------
            val bangs = Path().apply {
                moveTo(cx - 19 * s, cy - 7 * s)
                cubicTo(cx - 21 * s, cy - 33 * s, cx + 15 * s, cy - 42 * s, cx + 21 * s, cy - 15 * s)
                cubicTo(cx + 12 * s, cy - 30 * s, cx - 2 * s, cy - 31 * s, cx - 7 * s, cy - 18 * s)
                cubicTo(cx - 11 * s, cy - 27 * s, cx - 16 * s, cy - 25 * s, cx - 19 * s, cy - 7 * s)
                close()
            }
            drawPath(
                path = bangs,
                brush = Brush.linearGradient(
                    colors = listOf(Color(0xFF22D3EE), Color(0xFF6D28D9), Color(0xFF3B0764)),
                    start = Offset(cx - 20 * s, cy - 38 * s),
                    end = Offset(cx + 18 * s, cy - 10 * s)
                )
            )
            // Side hair locks framing the face
            val leftLock = Path().apply {
                moveTo(cx - 20 * s, cy - 16 * s)
                cubicTo(cx - 26 * s, cy - 2 * s, cx - 25 * s, cy + 16 * s, cx - 18 * s, cy + 27 * s)
                cubicTo(cx - 17 * s, cy + 14 * s, cx - 17.5f * s, cy + 2 * s, cx - 17 * s, cy - 10 * s)
                close()
            }
            val rightLock = Path().apply {
                moveTo(cx + 20 * s, cy - 16 * s)
                cubicTo(cx + 26 * s, cy - 2 * s, cx + 25 * s, cy + 16 * s, cx + 18 * s, cy + 27 * s)
                cubicTo(cx + 17 * s, cy + 14 * s, cx + 17.5f * s, cy + 2 * s, cx + 17 * s, cy - 10 * s)
                close()
            }
            drawPath(
                path = leftLock,
                brush = Brush.verticalGradient(listOf(Color(0xFF7C3AED), Color(0xFF2563EB)), startY = cy - 16 * s, endY = cy + 27 * s)
            )
            drawPath(
                path = rightLock,
                brush = Brush.verticalGradient(listOf(Color(0xFF7C3AED), Color(0xFF0891B2)), startY = cy - 16 * s, endY = cy + 27 * s)
            )
            drawPath(leftLock, accent.copy(alpha = 0.45f), style = Stroke(width = 0.8f * s))
            drawPath(rightLock, accent2.copy(alpha = 0.45f), style = Stroke(width = 0.8f * s))

            // ---------- AI headset / earpieces ----------
            for (side in listOf(-1f, 1f)) {
                val ear = Offset(cx + side * 18.2f * s, cy - 2 * s)
                drawCircle(color = Color(0xFF0F172A), radius = 4.6f * s, center = ear)
                drawCircle(color = accent, radius = 4.6f * s, center = ear, style = Stroke(width = 1.3f * s))
                drawCircle(color = accent2.copy(alpha = 0.9f), radius = 1.5f * s, center = ear)
            }
            // Tiny mic boom on the right side
            val boom = Path().apply {
                moveTo(cx + 20 * s, cy + 1 * s)
                quadraticBezierTo(cx + 18 * s, cy + 9 * s, cx + 11 * s, cy + 11 * s)
            }
            drawPath(boom, color = accent.copy(alpha = 0.9f), style = Stroke(width = 1.2f * s, cap = StrokeCap.Round))
            drawCircle(color = Color.White, radius = 1.1f * s, center = Offset(cx + 11 * s, cy + 11 * s))

            // ---------- Eyebrows ----------
            val browColor = Color(0xFF4C1D95)
            drawLine(browColor, p(-13f, -12.6f), p(-4.6f, -13.8f), strokeWidth = 1.5f * s, cap = StrokeCap.Round)
            drawLine(browColor, p(4.6f, -13.8f), p(13f, -12.6f), strokeWidth = 1.5f * s, cap = StrokeCap.Round)

            // ---------- Eyes ----------
            val eyeY = cy - 6.6f * s
            val lookX = when (state) {
                ListenState.THINKING -> 1.2f * s
                ListenState.LISTENING -> -0.3f * s
                else -> 0f
            }
            val lookY = when (state) {
                ListenState.THINKING -> -1.0f * s
                else -> 0f
            }
            for (side in listOf(-1f, 1f)) {
                val eyeX = cx + side * 8.4f * s
                val eyeW = 8.6f * s
                val eyeH = 5.0f * s * eyeOpen
                // Soft glow around eye
                drawOval(
                    color = accent.copy(alpha = 0.25f),
                    topLeft = Offset(eyeX - eyeW * 0.62f, eyeY - eyeH * 0.85f),
                    size = Size(eyeW * 1.24f, eyeH * 1.7f)
                )
                if (eyeOpen > 0.15f) {
                    drawOval(
                        brush = Brush.radialGradient(
                            colors = listOf(Color.White, Color(0xFFE0F7FF)),
                            center = Offset(eyeX - 1 * s, eyeY - 0.5f * s),
                            radius = eyeW * 0.7f
                        ),
                        topLeft = Offset(eyeX - eyeW / 2f, eyeY - eyeH / 2f),
                        size = Size(eyeW, eyeH)
                    )
                    // Iris
                    val irisCenter = Offset(eyeX + lookX, eyeY + lookY)
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(accent2, accent, Color(0xFF312E81)),
                            center = irisCenter,
                            radius = 2.4f * s
                        ),
                        radius = 2.5f * s,
                        center = irisCenter
                    )
                    drawCircle(color = Color(0xFF1E1B4B), radius = 1.15f * s, center = irisCenter)
                    drawCircle(color = Color.White.copy(alpha = 0.95f), radius = 0.65f * s, center = Offset(irisCenter.x - 0.8f * s, irisCenter.y - 0.8f * s))
                    // Eyeliner / lashes
                    drawOval(
                        color = Color(0xFF3B0764),
                        topLeft = Offset(eyeX - eyeW / 2f, eyeY - eyeH / 2f),
                        size = Size(eyeW, eyeH),
                        style = Stroke(width = 0.9f * s)
                    )
                    drawLine(
                        Color(0xFF3B0764),
                        Offset(eyeX - eyeW / 2f, eyeY - eyeH * 0.15f),
                        Offset(eyeX - eyeW * 0.72f, eyeY - eyeH * 0.55f),
                        strokeWidth = 1f * s,
                        cap = StrokeCap.Round
                    )
                } else {
                    // Blinking closed eyelid
                    drawLine(
                        Color(0xFF3B0764),
                        Offset(eyeX - eyeW / 2f, eyeY),
                        Offset(eyeX + eyeW / 2f, eyeY),
                        strokeWidth = 1.5f * s,
                        cap = StrokeCap.Round
                    )
                }
            }

            // ---------- Blush ----------
            drawOval(
                color = Color(0x55FB7185),
                topLeft = Offset(cx - 15 * s, cy + 1.5f * s),
                size = Size(6.5f * s, 3.2f * s)
            )
            drawOval(
                color = Color(0x55FB7185),
                topLeft = Offset(cx + 8.5f * s, cy + 1.5f * s),
                size = Size(6.5f * s, 3.2f * s)
            )

            // ---------- Nose ----------
            val nose = Path().apply {
                moveTo(cx - 0.4f * s, cy + 0.5f * s)
                quadraticBezierTo(cx + 1.6f * s, cy + 4.2f * s, cx - 0.6f * s, cy + 5.1f * s)
            }
            drawPath(nose, color = Color(0x88B4538A), style = Stroke(width = 1.1f * s, cap = StrokeCap.Round))

            // ---------- Mouth / lips (animated while speaking) ----------
            val mouthOpen = when (state) {
                ListenState.SPEAKING -> 0.35f + mouthWave * 0.65f
                ListenState.LISTENING -> 0.18f + mouthWave * 0.14f
                ListenState.THINKING -> 0.10f + mouthWave * 0.10f
                else -> 0.06f + mouthWave * 0.05f
            }
            val lipY = cy + 10.2f * s
            val lipHalf = 6.8f * s
            val open = mouthOpen * 4.2f * s
            // Inner mouth
            if (mouthOpen > 0.12f) {
                drawOval(
                    color = Color(0xFF4C0519),
                    topLeft = Offset(cx - lipHalf * 0.74f, lipY - 0.4f * s),
                    size = Size(lipHalf * 1.48f, open + 1.2f * s)
                )
                // Tongue hint
                drawOval(
                    color = Color(0xFFFB7185).copy(alpha = 0.75f),
                    topLeft = Offset(cx - 2.4f * s, lipY + open * 0.55f),
                    size = Size(4.8f * s, 1.6f * s)
                )
            }
            // Upper lip
            val upperLip = Path().apply {
                moveTo(cx - lipHalf, lipY + 0.4f * s)
                quadraticBezierTo(cx - 3.2f * s, lipY - 2.2f * s, cx, lipY - 0.6f * s)
                quadraticBezierTo(cx + 3.2f * s, lipY - 2.2f * s, cx + lipHalf, lipY + 0.4f * s)
                quadraticBezierTo(cx, lipY + 1.4f * s, cx - lipHalf, lipY + 0.4f * s)
                close()
            }
            drawPath(
                path = upperLip,
                brush = Brush.horizontalGradient(
                    listOf(Color(0xFFDB2777), Color(0xFFF472B6), Color(0xFFDB2777)),
                    startX = cx - lipHalf,
                    endX = cx + lipHalf
                )
            )
            // Lower lip moves down with mouth opening
            val lowerLip = Path().apply {
                moveTo(cx - lipHalf * 0.95f, lipY + 0.6f * s + open * 0.25f)
                quadraticBezierTo(cx, lipY + 1.8f * s + open, cx + lipHalf * 0.95f, lipY + 0.6f * s + open * 0.25f)
                quadraticBezierTo(cx, lipY + 2.8f * s + open * 0.55f, cx - lipHalf * 0.95f, lipY + 0.6f * s + open * 0.25f)
                close()
            }
            drawPath(
                path = lowerLip,
                brush = Brush.verticalGradient(
                    colors = listOf(Color(0xFFF472B6), Color(0xFFDB2777)),
                    startY = lipY + open * 0.2f,
                    endY = lipY + 2.8f * s + open
                )
            )
            // Lip gloss highlight
            drawOval(
                color = Color.White.copy(alpha = 0.45f),
                topLeft = Offset(cx - 2.2f * s, lipY + 1.4f * s + open * 0.42f),
                size = Size(4.4f * s, 0.9f * s)
            )

            // ---------- Sparkles ----------
            val sparkleColor = Color(0xFFF0ABFC)
            listOf(
                Triple(-38f, -24f, 1.4f),
                Triple(36f, -30f, 1.1f),
                Triple(40f, 14f, 1.3f),
                Triple(-40f, 16f, 1.0f),
                Triple(24f, -40f, 0.9f)
            ).forEachIndexed { idx, (x, y, rad) ->
                val twinkle = if (idx % 2 == 0) glow else 2f - glow
                drawCircle(
                    color = if (idx % 2 == 0) sparkleColor else accent2,
                    radius = rad * s * (0.7f + twinkle * 0.5f),
                    center = p(x, y),
                    alpha = 0.85f
                )
            }
        }
    }
}
