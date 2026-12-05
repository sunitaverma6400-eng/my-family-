package com.stark.family

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The glowing emblem that stands on the holo-pad of each character's own home page (M22):
 * Jarvis a globe, Friday rings and bars, Ultron a red gem, Vision a crystal, Karen a lotus, Dum-E a helmet,
 * U the letter U under a ring, Edith a shield with a lock. All plain Canvas, so it costs almost nothing and
 * stands still when "reduce motion" is on.
 */
@Composable
fun Emblem(id: String, size: Dp, accent: Color, accent2: Color, still: Boolean = false) {
    val spin: Float
    val pulse: Float
    if (still) {
        spin = 0f
        pulse = 1f
    } else {
        val tr = rememberInfiniteTransition(label = "emblem")
        val s by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(16000, easing = LinearEasing)), label = "spin")
        val p by tr.animateFloat(0.94f, 1.06f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "pulse")
        spin = s
        pulse = p
    }
    Canvas(Modifier.size(size)) { drawEmblem(id, accent, accent2, spin, pulse) }
}

private fun DrawScope.drawEmblem(id: String, a: Color, b: Color, spin: Float, pulse: Float) {
    val w = size.width
    val h = size.height
    val c = Offset(w / 2f, h * 0.46f)
    val r = min(w, h) * 0.30f * pulse
    val sw = w * 0.010f + 1.5f

    // soft glow behind the emblem
    drawCircle(
        Brush.radialGradient(listOf(a.copy(alpha = 0.35f), Color.Transparent), center = c, radius = r * 2.3f),
        radius = r * 2.3f, center = c,
    )
    // the holo-pad it stands on
    for (i in 0..2) {
        val pw = w * (0.52f + 0.15f * i)
        val ph = w * (0.085f + 0.028f * i)
        drawOval(a.copy(alpha = 0.6f - 0.15f * i), Offset(w / 2f - pw / 2f, h * 0.9f - ph / 2f), Size(pw, ph), style = Stroke(sw))
    }
    drawLine(a.copy(alpha = 0.25f), Offset(w / 2f, c.y + r * 1.2f), Offset(w / 2f, h * 0.9f), sw)

    when (id) {
        "jarvis" -> {
            drawCircle(b.copy(alpha = 0.9f), radius = r, center = c, style = Stroke(sw * 1.6f))
            for (i in 1..3) {
                val k = i / 4f
                drawOval(a.copy(alpha = 0.7f), Offset(c.x - r * k, c.y - r), Size(2f * r * k, 2f * r), style = Stroke(sw))
            }
            for (i in -1..1) {
                val dy = r * 0.5f * i
                val half = sqrt(max(0f, r * r - dy * dy))
                drawLine(a.copy(alpha = 0.7f), Offset(c.x - half, c.y + dy), Offset(c.x + half, c.y + dy), sw)
            }
            rotate(spin, c) {
                drawOval(b, Offset(c.x - r * 1.35f, c.y - r * 0.28f), Size(r * 2.7f, r * 0.56f), style = Stroke(sw * 1.4f))
            }
            rotate(60f - spin * 0.6f, c) {
                drawOval(a.copy(alpha = 0.8f), Offset(c.x - r * 1.2f, c.y - r * 0.2f), Size(r * 2.4f, r * 0.4f), style = Stroke(sw))
            }
        }
        "friday" -> {
            drawCircle(a, radius = r, center = c, style = Stroke(sw * 1.5f))
            drawCircle(b.copy(alpha = 0.6f), radius = r * 0.78f, center = c, style = Stroke(sw))
            rotate(spin, c) {
                drawArc(
                    b, 0f, 90f, false, Offset(c.x - r * 1.12f, c.y - r * 1.12f), Size(r * 2.24f, r * 2.24f),
                    style = Stroke(sw * 2.2f, cap = StrokeCap.Round),
                )
            }
            val bw = r * 0.22f
            val hs = listOf(0.35f, 0.6f, 0.9f)
            hs.forEachIndexed { i, k ->
                val x = c.x - r * 0.45f + i * bw * 1.6f
                drawRect(a, Offset(x, c.y + r * 0.45f - r * k), Size(bw, r * k))
            }
        }
        "ultron" -> {
            val sway = sin(spin * PI.toFloat() / 180f) * 5f
            rotate(sway, c) {
                val top = Offset(c.x, c.y - r * 1.2f)
                val rt = Offset(c.x + r * 0.9f, c.y - r * 0.3f)
                val rb = Offset(c.x + r * 0.55f, c.y + r * 0.95f)
                val lb = Offset(c.x - r * 0.55f, c.y + r * 0.95f)
                val lt = Offset(c.x - r * 0.9f, c.y - r * 0.3f)
                val p = Path().apply {
                    moveTo(top.x, top.y); lineTo(rt.x, rt.y); lineTo(rb.x, rb.y); lineTo(lb.x, lb.y); lineTo(lt.x, lt.y); close()
                }
                drawPath(p, a.copy(alpha = 0.28f))
                drawPath(p, a, style = Stroke(sw * 1.7f))
                drawLine(b.copy(alpha = 0.7f), top, lb, sw)
                drawLine(b.copy(alpha = 0.7f), top, rb, sw)
                drawLine(b.copy(alpha = 0.7f), lt, rt, sw)
                drawLine(b.copy(alpha = 0.5f), lt, rb, sw)
                drawLine(b.copy(alpha = 0.5f), rt, lb, sw)
            }
            drawCircle(Color.White.copy(alpha = 0.9f), radius = r * 0.08f, center = Offset(c.x, c.y - r * 0.05f))
        }
        "vision" -> {
            val sway = sin(spin * PI.toFloat() / 180f) * 4f
            rotate(sway, c) {
                val top = Offset(c.x, c.y - r * 1.25f)
                val rt = Offset(c.x + r * 0.75f, c.y)
                val bt = Offset(c.x, c.y + r * 1.25f)
                val lt = Offset(c.x - r * 0.75f, c.y)
                val p = Path().apply { moveTo(top.x, top.y); lineTo(rt.x, rt.y); lineTo(bt.x, bt.y); lineTo(lt.x, lt.y); close() }
                drawPath(p, a.copy(alpha = 0.3f))
                drawPath(p, a, style = Stroke(sw * 1.7f))
                drawLine(b.copy(alpha = 0.8f), top, Offset(c.x, c.y + r * 0.1f), sw)
                drawLine(b.copy(alpha = 0.6f), lt, Offset(c.x, c.y + r * 0.1f), sw)
                drawLine(b.copy(alpha = 0.6f), rt, Offset(c.x, c.y + r * 0.1f), sw)
                drawLine(b.copy(alpha = 0.6f), Offset(c.x, c.y + r * 0.1f), bt, sw)
            }
            rotate(spin, c) {
                drawOval(b.copy(alpha = 0.8f), Offset(c.x - r * 1.3f, c.y - r * 0.3f), Size(r * 2.6f, r * 0.6f), style = Stroke(sw * 1.3f))
            }
        }
        "karen" -> {
            val base = Offset(c.x, c.y + r * 0.8f)
            for (i in 0..6) {
                val ang = (i - 3) * 24f
                val len = r * (1.55f - 0.1f * abs(i - 3))
                val pw = r * 0.33f
                rotate(ang, base) {
                    val p = Path().apply {
                        moveTo(base.x, base.y)
                        quadraticBezierTo(base.x - pw, base.y - len * 0.5f, base.x, base.y - len)
                        quadraticBezierTo(base.x + pw, base.y - len * 0.5f, base.x, base.y)
                        close()
                    }
                    drawPath(p, a.copy(alpha = 0.28f))
                    drawPath(p, a, style = Stroke(sw * 1.3f))
                }
            }
            drawCircle(b.copy(alpha = 0.9f), radius = r * 0.1f, center = Offset(base.x, base.y - r * 0.3f))
        }
        "dume" -> {
            drawCircle(a.copy(alpha = 0.22f), radius = r, center = c)
            drawCircle(a, radius = r, center = c, style = Stroke(sw * 1.7f))
            val vw = r * 1.5f
            val vh = r * 0.85f
            val vt = Offset(c.x - vw / 2f, c.y - vh * 0.6f)
            drawRoundRect(Color.Black.copy(alpha = 0.85f), vt, Size(vw, vh), CornerRadius(r * 0.4f))
            drawRoundRect(b, vt, Size(vw, vh), CornerRadius(r * 0.4f), style = Stroke(sw))
            drawCircle(b, radius = r * 0.11f, center = Offset(c.x - r * 0.3f, c.y - r * 0.2f))
            drawCircle(b, radius = r * 0.11f, center = Offset(c.x + r * 0.3f, c.y - r * 0.2f))
            drawArc(
                b, 20f, 140f, false, Offset(c.x - r * 0.25f, c.y - r * 0.3f), Size(r * 0.5f, r * 0.38f),
                style = Stroke(sw * 1.2f, cap = StrokeCap.Round),
            )
            drawArc(a, 180f, 180f, false, Offset(c.x - r * 1.12f, c.y - r * 1.12f), Size(r * 2.24f, r * 2.24f), style = Stroke(sw * 2f))
            drawRoundRect(a, Offset(c.x - r * 1.22f, c.y - r * 0.28f), Size(r * 0.22f, r * 0.56f), CornerRadius(r * 0.08f))
            drawRoundRect(a, Offset(c.x + r * 1.0f, c.y - r * 0.28f), Size(r * 0.22f, r * 0.56f), CornerRadius(r * 0.08f))
        }
        "u" -> {
            val p = Path().apply {
                moveTo(c.x - r * 0.55f, c.y - r * 0.85f)
                lineTo(c.x - r * 0.55f, c.y + r * 0.15f)
                arcTo(Rect(c.x - r * 0.55f, c.y - r * 0.4f, c.x + r * 0.55f, c.y + r * 0.7f), 180f, -180f, false)
                lineTo(c.x + r * 0.55f, c.y - r * 0.85f)
            }
            drawPath(p, a.copy(alpha = 0.35f), style = Stroke(sw * 9f, cap = StrokeCap.Round))
            drawPath(p, b, style = Stroke(sw * 4.5f, cap = StrokeCap.Round))
            rotate(spin, c) {
                drawOval(a, Offset(c.x - r * 0.95f, c.y - r * 1.45f), Size(r * 1.9f, r * 0.5f), style = Stroke(sw * 1.5f))
            }
        }
        "edith" -> {
            val p = Path().apply {
                moveTo(c.x, c.y - r * 1.2f)
                lineTo(c.x + r * 0.95f, c.y - r * 0.7f)
                lineTo(c.x + r * 0.95f, c.y + r * 0.1f)
                quadraticBezierTo(c.x + r * 0.9f, c.y + r * 0.85f, c.x, c.y + r * 1.25f)
                quadraticBezierTo(c.x - r * 0.9f, c.y + r * 0.85f, c.x - r * 0.95f, c.y + r * 0.1f)
                lineTo(c.x - r * 0.95f, c.y - r * 0.7f)
                close()
            }
            drawPath(p, a.copy(alpha = 0.18f))
            drawPath(p, a, style = Stroke(sw * 1.8f))
            drawArc(b, 180f, 180f, false, Offset(c.x - r * 0.28f, c.y - r * 0.5f), Size(r * 0.56f, r * 0.56f), style = Stroke(sw * 1.6f))
            drawRoundRect(b, Offset(c.x - r * 0.4f, c.y - r * 0.2f), Size(r * 0.8f, r * 0.6f), CornerRadius(r * 0.1f))
            drawCircle(Color.Black, radius = r * 0.07f, center = Offset(c.x, c.y + r * 0.08f))
            rotate(spin, c) {
                drawArc(b.copy(alpha = 0.9f), 0f, 70f, false, Offset(c.x - r * 1.25f, c.y - r * 1.25f), Size(r * 2.5f, r * 2.5f), style = Stroke(sw * 1.6f, cap = StrokeCap.Round))
            }
        }
        else -> {
            // arc reactor (the family room / unknown): rings + a triangle
            drawCircle(a, radius = r, center = c, style = Stroke(sw * 1.6f))
            drawCircle(b.copy(alpha = 0.7f), radius = r * 0.7f, center = c, style = Stroke(sw))
            rotate(spin, c) {
                val tri = Path().apply {
                    moveTo(c.x, c.y - r * 0.55f); lineTo(c.x + r * 0.5f, c.y + r * 0.35f); lineTo(c.x - r * 0.5f, c.y + r * 0.35f); close()
                }
                drawPath(tri, b, style = Stroke(sw * 1.4f))
            }
            drawCircle(Color.White.copy(alpha = 0.9f), radius = r * 0.12f, center = c)
        }
    }
}

/**
 * The glowing tower skyline of the main dashboard (a hologram of Stark Tower with a rising beam and pulsing pad rings).
 * Plain Canvas; the pulse stops when "reduce motion" is on.
 */
@Composable
fun HoloTowerHero(accent: Color, accent2: Color, still: Boolean, height: Dp = 180.dp) {
    val phase: Float
    if (still) {
        phase = 0.5f
    } else {
        val tr = rememberInfiniteTransition(label = "towerhero")
        val ph by tr.animateFloat(0f, 1f, infiniteRepeatable(tween(3200, easing = LinearEasing)), label = "phase")
        phase = ph
    }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val w = size.width
        val h = size.height
        val base = h * 0.86f
        // city skyline: a fixed set of buildings (left, width, height) as fractions
        val city = listOf(
            floatArrayOf(0.02f, 0.07f, 0.30f), floatArrayOf(0.10f, 0.06f, 0.46f), floatArrayOf(0.17f, 0.08f, 0.36f),
            floatArrayOf(0.26f, 0.06f, 0.56f), floatArrayOf(0.66f, 0.06f, 0.52f), floatArrayOf(0.73f, 0.08f, 0.34f),
            floatArrayOf(0.82f, 0.06f, 0.48f), floatArrayOf(0.89f, 0.08f, 0.28f),
        )
        city.forEach { b ->
            val bx = w * b[0]
            val bw = w * b[1]
            val bh = h * b[2]
            drawRect(accent.copy(alpha = 0.10f), Offset(bx, base - bh), Size(bw, bh))
            drawRect(accent.copy(alpha = 0.45f), Offset(bx, base - bh), Size(bw, bh), style = Stroke(1.5f))
            var wy = base - bh + 6f
            while (wy < base - 8f) {
                drawLine(accent2.copy(alpha = 0.25f), Offset(bx + 4f, wy), Offset(bx + bw - 4f, wy), 1f)
                wy += 10f
            }
        }
        // the central tower: stacked tapering decks with rings
        val cx = w / 2f
        val decks = 5
        for (i in 0 until decks) {
            val dw = w * (0.20f - 0.028f * i)
            val dh = h * 0.13f
            val y = base - dh * (i + 1)
            drawRect(accent.copy(alpha = 0.16f), Offset(cx - dw / 2f, y), Size(dw, dh))
            drawRect(accent, Offset(cx - dw / 2f, y), Size(dw, dh), style = Stroke(2f))
            drawOval(accent2.copy(alpha = 0.8f), Offset(cx - dw * 0.62f, y - 4f), Size(dw * 1.24f, 8f), style = Stroke(1.5f))
        }
        val topY = base - h * 0.13f * decks
        drawLine(accent2, Offset(cx, topY), Offset(cx, topY - h * 0.1f), 2f)
        // beam rising from the top
        drawRect(
            Brush.verticalGradient(listOf(accent2.copy(alpha = 0.0f), accent2.copy(alpha = 0.5f)), startY = 0f, endY = topY),
            Offset(cx - 3f, 0f), Size(6f, topY),
        )
        // pulsing pad rings
        for (i in 0..2) {
            val k = (phase + i / 3f) % 1f
            val pw = w * (0.35f + 0.55f * k)
            val ph2 = pw * 0.14f
            drawOval(accent.copy(alpha = (1f - k) * 0.7f), Offset(cx - pw / 2f, base - ph2 / 2f), Size(pw, ph2), style = Stroke(2f))
        }
        drawLine(accent.copy(alpha = 0.6f), Offset(0f, base), Offset(w, base), 1.5f)
    }
}
