package com.stark.family

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.abs
import kotlin.math.sin

/**
 * M22d: the glowing holo-column from the Family Room picture: a glass cylinder with a bright ring on top, scan lines rising
 * through it, a rotating arc on a three-ring base, and [content] (a character emblem) floating inside. [calm] = one still frame.
 */
@Composable
fun HoloColumn(accent: Color, accent2: Color, calm: Boolean, height: Dp = 170.dp, content: @Composable () -> Unit) {
    val tr = rememberInfiniteTransition(label = "col")
    val ph by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(6000, easing = LinearEasing)), label = "ph")
    val p = if (calm) 0f else ph
    Box(Modifier.fillMaxWidth().height(height).depth3D(1.2f), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = size.width; val h = size.height
            val cw = minOf(w * 0.5f, h * 0.95f); val cx = w / 2f
            val top = h * 0.1f; val bot = h * 0.8f
            drawRect(Brush.verticalGradient(listOf(accent.copy(alpha = 0.02f), accent.copy(alpha = 0.22f)), top, bot), Offset(cx - cw / 2, top), Size(cw, bot - top))
            drawLine(accent.copy(alpha = 0.7f), Offset(cx - cw / 2, top), Offset(cx - cw / 2, bot), 2f)
            drawLine(accent.copy(alpha = 0.7f), Offset(cx + cw / 2, top), Offset(cx + cw / 2, bot), 2f)
            for (k in 0..5) {
                val f = (k / 6f + p) % 1f
                val y = bot - (bot - top) * f
                drawLine(accent2.copy(alpha = 0.3f * (1f - f)), Offset(cx - cw / 2, y), Offset(cx + cw / 2, y), 2f)
            }
            drawOval(accent, Offset(cx - cw / 2, top - 12f), Size(cw, 24f), style = Stroke(4f))
            drawOval(accent.copy(alpha = 0.35f), Offset(cx - cw * 0.75f, bot - 14f), Size(cw * 1.5f, 34f))
            drawOval(accent, Offset(cx - cw * 0.75f, bot - 14f), Size(cw * 1.5f, 34f), style = Stroke(3f))
            drawOval(accent2.copy(alpha = 0.8f), Offset(cx - cw * 0.55f, bot - 6f), Size(cw * 1.1f, 20f), style = Stroke(2f))
            drawArc(accent2, p * 360f, 70f, false, Offset(cx - cw * 0.75f, bot - 14f), Size(cw * 1.5f, 34f), style = Stroke(5f, cap = StrokeCap.Round))
        }
        Box(Modifier.padding(bottom = 14.dp)) { content() }
    }
}

/** Audio-style bars (the waveform beside the core in the Command Center picture); livelier when [active] (mic listening). */
@Composable
fun WaveBars(color: Color, active: Boolean, calm: Boolean, modifier: Modifier = Modifier) {
    val tr = rememberInfiniteTransition(label = "wave")
    val ph by tr.animateFloat(0f, 6.2832f, infiniteRepeatable(tween(if (active) 700 else 2200, easing = LinearEasing)), label = "ph")
    Canvas(modifier) {
        val n = 9; val gap = size.width / n; val cy = size.height / 2f
        for (i in 0 until n) {
            val env = 1f - abs(i - (n - 1) / 2f) / n
            val amp = if (calm) 0.3f else (0.35f + 0.65f * abs(sin(ph + i * 0.7f))) * (if (active) 1f else 0.5f)
            val bh = size.height * amp * env
            drawLine(color.copy(alpha = 0.85f), Offset(gap * (i + 0.5f), cy - bh / 2), Offset(gap * (i + 0.5f), cy + bh / 2), 4f, StrokeCap.Round)
        }
    }
}
