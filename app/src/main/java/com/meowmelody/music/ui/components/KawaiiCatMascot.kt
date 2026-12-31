package com.meowmelody.music.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import com.meowmelody.music.ui.theme.advanceKawaiiLoopProgress
import kotlinx.coroutines.isActive
import kotlin.math.PI
import kotlin.math.sin

/**
 * Original cute chibi anime cat mascot drawn purely with Jetpack Compose [Canvas].
 * Zero external bitmaps, zero network assets, low GPU cost.
 *
 * Reacts smoothly to:
 * - [isPlaying]: happy head bob, ear wiggle, faster tail wag
 * - [beatPulse]: gentle springy bounce synced to live PCM bass energy
 * - [trackChangeKey]: cheerful hop when skipping to a new track
 * - [animate]: pauses all continuous motion when hidden, backgrounded, or reduced-motion
 */
@Composable
fun KawaiiCatMascot(
    isPlaying: Boolean,
    beatPulseProvider: () -> Float,
    trackChangeKey: Long,
    animate: Boolean,
    frameStepMs: Int,
    accentColor: Color,
    bowColor: Color,
    outlineColor: Color,
    modifier: Modifier = Modifier
) {
    val hopAnim = remember { Animatable(0f) }

    LaunchedEffect(trackChangeKey, animate) {
        if (!animate || trackChangeKey == 0L) return@LaunchedEffect
        hopAnim.snapTo(0f)
        hopAnim.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 420f))
        hopAnim.animateTo(0f, spring(dampingRatio = 0.65f, stiffness = 280f))
    }

    val phaseProgress = remember { mutableFloatStateOf(0f) }
    val blinkProgress = remember { mutableFloatStateOf(0f) }

    LaunchedEffect(animate, isPlaying, frameStepMs) {
        if (!animate || frameStepMs <= 0) {
            phaseProgress.floatValue = 0f
            blinkProgress.floatValue = 0f
            return@LaunchedEffect
        }

        val frameIntervalNs = frameStepMs.coerceAtLeast(16).toLong() * 1_000_000L
        val phaseDurationMs = if (isPlaying) 1900 else 3400
        var lastFrameNs = 0L
        while (isActive) {
            withFrameNanos { frameTimeNs ->
                if (lastFrameNs == 0L) {
                    lastFrameNs = frameTimeNs
                } else {
                    val elapsedNs = (frameTimeNs - lastFrameNs).coerceAtLeast(0L)
                    if (elapsedNs >= frameIntervalNs) {
                        val boundedElapsedNs = elapsedNs.coerceAtMost(frameIntervalNs * 3L)
                        phaseProgress.floatValue = advanceKawaiiLoopProgress(
                            phaseProgress.floatValue,
                            boundedElapsedNs,
                            phaseDurationMs
                        )
                        blinkProgress.floatValue = advanceKawaiiLoopProgress(
                            blinkProgress.floatValue,
                            boundedElapsedNs,
                            4200
                        )
                        // Preserve the cadence remainder so 22ms/33ms budgets do not
                        // collapse to every second display frame on a 60Hz panel.
                        lastFrameNs = if (elapsedNs > frameIntervalNs * 3L) {
                            frameTimeNs
                        } else {
                            lastFrameNs + frameIntervalNs
                        }
                    }
                }
            }
        }
    }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val s = minOf(w, h)
        if (s <= 0f) return@Canvas

        // Read animation state only during drawing, not during composition.
        val phase = phaseProgress.floatValue * (2f * PI).toFloat()
        val blinkCycle = blinkProgress.floatValue

        val beat = if (animate && isPlaying) beatPulseProvider().coerceIn(0f, 1f) else 0f
        val bobY = if (animate) {
            val baseBob = if (isPlaying) -kotlin.math.abs(sin(phase)) * s * 0.045f else sin(phase) * s * 0.015f
            baseBob - beat * s * 0.055f - hopAnim.value * s * 0.11f
        } else 0f
        val headTilt = if (animate && isPlaying) sin(phase) * 4.5f else sin(phase) * 1.5f
        val tailWag = if (animate) sin(phase * if (isPlaying) 2f else 1f) * (if (isPlaying) 18f else 8f) else 0f
        val isBlinking = animate && blinkCycle > 0.94f

        val cx = w * 0.5f
        val cy = h * 0.54f + bobY
        val strokeW = (s * 0.032f).coerceAtLeast(1.8f)
        val creamFur = Color(0xFFFFFCF9)
        val innerEar = Color(0xFFFFB7D1)
        val blush = Color(0xFFFF98BE).copy(alpha = if (isPlaying) 0.55f else 0.38f)

        // Soft ground shadow
        drawOval(
            color = outlineColor.copy(alpha = 0.12f),
            topLeft = Offset(cx - s * 0.28f, h * 0.87f),
            size = Size(s * 0.56f, s * 0.08f)
        )

        // Wagging tail behind body
        rotate(degrees = tailWag, pivot = Offset(cx + s * 0.18f, cy + s * 0.20f)) {
            val tailPath = Path().apply {
                moveTo(cx + s * 0.16f, cy + s * 0.20f)
                cubicTo(
                    cx + s * 0.38f, cy + s * 0.18f,
                    cx + s * 0.42f, cy + s * 0.01f,
                    cx + s * 0.34f, cy - s * 0.03f
                )
            }
            drawPath(tailPath, color = creamFur, style = Stroke(width = s * 0.095f, cap = StrokeCap.Round))
            drawPath(tailPath, color = outlineColor, style = Stroke(width = strokeW, cap = StrokeCap.Round))
            drawCircle(
                color = accentColor.copy(alpha = 0.85f),
                radius = s * 0.036f,
                center = Offset(cx + s * 0.34f, cy - s * 0.03f)
            )
        }

        // Chibi body
        drawOval(
            color = creamFur,
            topLeft = Offset(cx - s * 0.19f, cy + s * 0.08f),
            size = Size(s * 0.38f, s * 0.28f)
        )
        drawOval(
            color = outlineColor,
            topLeft = Offset(cx - s * 0.19f, cy + s * 0.08f),
            size = Size(s * 0.38f, s * 0.28f),
            style = Stroke(width = strokeW)
        )

        // Head group with playful tilt
        rotate(degrees = headTilt, pivot = Offset(cx, cy)) {
            // Left ear
            drawCatEar(
                cx = cx - s * 0.18f,
                baseY = cy - s * 0.11f,
                width = s * 0.18f,
                height = s * 0.22f,
                tiltLeft = true,
                furColor = creamFur,
                innerColor = innerEar,
                outlineColor = outlineColor,
                strokeW = strokeW
            )
            // Right ear
            drawCatEar(
                cx = cx + s * 0.18f,
                baseY = cy - s * 0.11f,
                width = s * 0.18f,
                height = s * 0.22f,
                tiltLeft = false,
                furColor = creamFur,
                innerColor = innerEar,
                outlineColor = outlineColor,
                strokeW = strokeW
            )

            // Cute pastel bow on left ear
            translate(left = cx - s * 0.17f, top = cy - s * 0.24f) {
                drawOval(bowColor, Offset(-s * 0.085f, -s * 0.035f), Size(s * 0.085f, s * 0.068f))
                drawOval(bowColor, Offset(0f, -s * 0.035f), Size(s * 0.085f, s * 0.068f))
                drawCircle(Color(0xFFFFF8F2), radius = s * 0.024f, center = Offset.Zero)
                drawCircle(outlineColor, radius = s * 0.024f, center = Offset.Zero, style = Stroke(strokeW * 0.55f))
            }

            // Head oval
            val headW = s * 0.56f
            val headH = s * 0.44f
            drawOval(
                color = creamFur,
                topLeft = Offset(cx - headW * 0.5f, cy - headH * 0.56f),
                size = Size(headW, headH)
            )
            drawOval(
                color = outlineColor,
                topLeft = Offset(cx - headW * 0.5f, cy - headH * 0.56f),
                size = Size(headW, headH),
                style = Stroke(width = strokeW)
            )

            // Blushing cheeks
            drawOval(blush, Offset(cx - s * 0.21f, cy - s * 0.005f), Size(s * 0.095f, s * 0.055f))
            drawOval(blush, Offset(cx + s * 0.115f, cy - s * 0.005f), Size(s * 0.095f, s * 0.055f))

            // Eyes (blinking curve or happy glossy eyes)
            val eyeY = cy - s * 0.045f
            val eyeOffsetX = s * 0.115f
            if (isBlinking || (!isPlaying && !animate)) {
                drawArc(
                    color = outlineColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx - eyeOffsetX - s * 0.042f, eyeY - s * 0.02f),
                    size = Size(s * 0.084f, s * 0.055f),
                    style = Stroke(strokeW * 0.9f, cap = StrokeCap.Round)
                )
                drawArc(
                    color = outlineColor,
                    startAngle = 200f,
                    sweepAngle = 140f,
                    useCenter = false,
                    topLeft = Offset(cx + eyeOffsetX - s * 0.042f, eyeY - s * 0.02f),
                    size = Size(s * 0.084f, s * 0.055f),
                    style = Stroke(strokeW * 0.9f, cap = StrokeCap.Round)
                )
            } else {
                for (side in listOf(-1f, 1f)) {
                    val ex = cx + eyeOffsetX * side
                    drawCircle(outlineColor, radius = s * 0.044f, center = Offset(ex, eyeY))
                    drawCircle(accentColor, radius = s * 0.028f, center = Offset(ex, eyeY + s * 0.01f))
                    drawCircle(Color.White, radius = s * 0.016f, center = Offset(ex - s * 0.013f, eyeY - s * 0.015f))
                    drawCircle(Color.White, radius = s * 0.008f, center = Offset(ex + s * 0.013f, eyeY + s * 0.016f))
                }
            }

            // Tiny pink heart nose & happy "w" mouth
            drawCircle(Color(0xFFFF85B3), radius = s * 0.015f, center = Offset(cx, cy + s * 0.008f))
            val mouthPath = Path().apply {
                moveTo(cx - s * 0.042f, cy + s * 0.028f)
                quadraticTo(cx - s * 0.021f, cy + s * 0.052f, cx, cy + s * 0.026f)
                quadraticTo(cx + s * 0.021f, cy + s * 0.052f, cx + s * 0.042f, cy + s * 0.028f)
            }
            drawPath(
                mouthPath,
                color = outlineColor,
                style = Stroke(width = strokeW * 0.65f, cap = StrokeCap.Round, join = StrokeJoin.Round)
            )

            // Whiskers
            val whiskerStroke = strokeW * 0.52f
            for (side in listOf(-1f, 1f)) {
                val baseX = cx + s * 0.22f * side
                drawLine(
                    color = outlineColor.copy(alpha = 0.65f),
                    start = Offset(baseX, cy - s * 0.008f),
                    end = Offset(baseX + s * 0.095f * side, cy - s * 0.022f),
                    strokeWidth = whiskerStroke,
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = outlineColor.copy(alpha = 0.65f),
                    start = Offset(baseX, cy + s * 0.022f),
                    end = Offset(baseX + s * 0.09f * side, cy + s * 0.030f),
                    strokeWidth = whiskerStroke,
                    cap = StrokeCap.Round
                )
            }
        }

        // Cute tiny paws resting in front
        val pawLift = if (isPlaying && animate) (sin(phase * 2f) * s * 0.015f) else 0f
        drawRoundRect(
            color = creamFur,
            topLeft = Offset(cx - s * 0.13f, cy + s * 0.24f - pawLift),
            size = Size(s * 0.095f, s * 0.075f),
            cornerRadius = CornerRadius(s * 0.045f, s * 0.045f)
        )
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(cx - s * 0.13f, cy + s * 0.24f - pawLift),
            size = Size(s * 0.095f, s * 0.075f),
            cornerRadius = CornerRadius(s * 0.045f, s * 0.045f),
            style = Stroke(strokeW * 0.8f)
        )
        drawRoundRect(
            color = creamFur,
            topLeft = Offset(cx + s * 0.035f, cy + s * 0.24f + pawLift),
            size = Size(s * 0.095f, s * 0.075f),
            cornerRadius = CornerRadius(s * 0.045f, s * 0.045f)
        )
        drawRoundRect(
            color = outlineColor,
            topLeft = Offset(cx + s * 0.035f, cy + s * 0.24f + pawLift),
            size = Size(s * 0.095f, s * 0.075f),
            cornerRadius = CornerRadius(s * 0.045f, s * 0.045f),
            style = Stroke(strokeW * 0.8f)
        )
    }
}

private fun DrawScope.drawCatEar(
    cx: Float,
    baseY: Float,
    width: Float,
    height: Float,
    tiltLeft: Boolean,
    furColor: Color,
    innerColor: Color,
    outlineColor: Color,
    strokeW: Float
) {
    val tipX = cx + if (tiltLeft) -width * 0.25f else width * 0.25f
    val outer = Path().apply {
        moveTo(cx - width * 0.55f, baseY + height * 0.18f)
        quadraticTo(cx - width * 0.45f, baseY - height * 0.55f, tipX, baseY - height)
        quadraticTo(cx + width * 0.45f, baseY - height * 0.55f, cx + width * 0.55f, baseY + height * 0.18f)
        close()
    }
    drawPath(outer, furColor)
    drawPath(outer, outlineColor, style = Stroke(width = strokeW, join = StrokeJoin.Round))

    val inner = Path().apply {
        moveTo(cx - width * 0.28f, baseY + height * 0.06f)
        lineTo(tipX, baseY - height * 0.62f)
        lineTo(cx + width * 0.28f, baseY + height * 0.06f)
        close()
    }
    drawPath(inner, innerColor)
}
