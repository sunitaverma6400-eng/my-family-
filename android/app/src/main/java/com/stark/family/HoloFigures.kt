package com.stark.family

import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/** One frame of animation input for a figure: time in seconds, voice level 0..1, "busy" flag, and "no motion" mode. */
class FigState(val t: Float, val level: Float, val active: Boolean, val still: Boolean)

/** [mono] != null paints the whole figure in that one colour (used for the red/blue ghost copies of the hologram). */
private class Ink(val mono: Color?) {
    fun c(x: Color): Color {
        val m = mono
        return if (m == null) x else m.copy(alpha = m.alpha * x.alpha)
    }
}

/**
 * Draws one character as a flat glowing silhouette (the shader or the canvas fallback then turns it into a hologram).
 * Everything is in fractions of the smaller side, so it works at any size.
 */
fun DrawScope.drawHoloFigure(c: Character, s: FigState, mono: Color?) {
    val ink = Ink(mono)
    when (c.id) {
        "jarvis" -> figJarvis(c, s, ink)
        "friday" -> figFriday(c, s, ink)
        "edith" -> figEdith(c, s, ink)
        "vision" -> figVision(c, s, ink)
        "ultron" -> figUltron(c, s, ink)
        "dume" -> figArm(c, s, ink, 1.0f, false)
        "u" -> figArm(c, s, ink, 0.8f, true)
        else -> figKaren(c, s, ink)
    }
}

private fun DrawScope.pt(a: Float, b: Float): Offset {
    val m = size.minDimension
    return Offset(center.x + a * m, center.y + b * m)
}

private fun DrawScope.poly(col: Color, pts: FloatArray) {
    val p = Path()
    var i = 0
    while (i + 1 < pts.size) {
        val o = pt(pts[i], pts[i + 1])
        if (i == 0) p.moveTo(o.x, o.y) else p.lineTo(o.x, o.y)
        i += 2
    }
    p.close()
    drawPath(p, col)
}

private fun DrawScope.arcRing(col: Color, r: Float, start: Float, sweep: Float, w: Float) {
    drawArc(
        color = col, startAngle = start, sweepAngle = sweep, useCenter = false,
        topLeft = Offset(center.x - r, center.y - r), size = Size(r * 2f, r * 2f),
        style = Stroke(width = w, cap = StrokeCap.Round),
    )
}

private fun DrawScope.glowDot(col: Color, at: Offset, r: Float) {
    drawCircle(col.copy(alpha = col.alpha * 0.14f), r * 3.2f, at)
    drawCircle(col.copy(alpha = col.alpha * 0.30f), r * 2.0f, at)
    drawCircle(col, r, at)
}

// ---------------------------------------------------------------- J.A.R.V.I.S.: rings and HUD panels, no face

private fun DrawScope.figJarvis(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val ctr = center
    val fast = if (s.active || s.level > 0.05f) 2.2f else 1f
    val spin = s.t * 40f * fast
    val lv = s.level
    glowDot(ink.c(c.accent2), ctr, m * (0.05f + 0.04f * lv))
    rotate(spin, pivot = ctr) {
        for (i in 0 until 4) arcRing(ink.c(c.accent), m * 0.35f, i * 90f + 8f, 62f, m * 0.028f)
    }
    rotate(-spin * 1.5f, pivot = ctr) {
        for (i in 0 until 3) arcRing(ink.c(c.accent2), m * 0.26f, i * 120f, 84f, m * 0.02f)
    }
    drawCircle(ink.c(c.accent.copy(alpha = 0.55f)), m * 0.17f, ctr, style = Stroke(width = m * 0.008f))
    rotate(spin * 0.5f, pivot = ctr) {
        for (k in 0 until 24) {
            val ang = Math.toRadians(k * 15.0).toFloat()
            val r1 = m * 0.385f
            val r2 = m * (if (k % 6 == 0) 0.43f else 0.41f)
            drawLine(
                ink.c(c.accent.copy(alpha = 0.75f)),
                Offset(ctr.x + cos(ang) * r1, ctr.y + sin(ang) * r1),
                Offset(ctr.x + cos(ang) * r2, ctr.y + sin(ang) * r2),
                m * 0.008f,
            )
        }
    }
    // two HUD panels whose bars move with his voice
    for (side in 0 until 2) {
        val px = if (side == 0) -0.455f else 0.455f
        val pw = 0.06f
        val ph = 0.2f
        val tl = Offset(ctr.x + (px - pw / 2f) * m, ctr.y - ph / 2f * m)
        drawRoundRect(
            ink.c(c.accent.copy(alpha = 0.6f)), topLeft = tl, size = Size(pw * m, ph * m),
            cornerRadius = CornerRadius(m * 0.012f, m * 0.012f), style = Stroke(width = m * 0.006f),
        )
        for (i in 0 until 3) {
            val f = (0.25f + 0.55f * abs(sin(s.t * 2.1f + i * 1.7f + side)) + 0.3f * lv).coerceAtMost(1f)
            drawRect(
                ink.c(c.accent2.copy(alpha = 0.85f)),
                Offset(tl.x + 0.008f * m, tl.y + (0.025f + i * 0.055f) * m),
                Size((pw - 0.016f) * m * f, 0.03f * m),
            )
        }
    }
}

// ---------------------------------------------------------------- F.R.I.D.A.Y.: a warm orb with a HUD

private fun DrawScope.figFriday(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val ctr = center
    val lv = s.level
    val pulse = if (s.still) 1f else 1f + 0.05f * sin(s.t * 2.4f)
    val r = m * (0.2f + 0.04f * lv) * pulse
    drawCircle(ink.c(c.accent.copy(alpha = 0.14f)), r * 2.0f, ctr)
    drawCircle(ink.c(c.accent.copy(alpha = 0.30f)), r * 1.45f, ctr)
    drawCircle(ink.c(c.accent), r, ctr)
    drawCircle(ink.c(c.accent2.copy(alpha = 0.9f)), r * 0.62f, Offset(ctr.x - r * 0.12f, ctr.y - r * 0.12f))
    drawCircle(ink.c(Color.White.copy(alpha = 0.9f)), r * 0.26f, Offset(ctr.x - r * 0.22f, ctr.y - r * 0.24f))
    val spin = s.t * 35f * (if (s.active) 2f else 1f)
    rotate(spin, pivot = ctr) {
        arcRing(ink.c(c.accent2), m * 0.34f, 10f, 100f, m * 0.02f)
        arcRing(ink.c(c.accent2), m * 0.34f, 190f, 100f, m * 0.02f)
    }
    rotate(-spin * 0.8f, pivot = ctr) {
        arcRing(ink.c(c.accent.copy(alpha = 0.7f)), m * 0.44f, 40f, 40f, m * 0.012f)
        arcRing(ink.c(c.accent.copy(alpha = 0.7f)), m * 0.44f, 160f, 40f, m * 0.012f)
        arcRing(ink.c(c.accent.copy(alpha = 0.7f)), m * 0.44f, 280f, 40f, m * 0.012f)
    }
    for (k in 0 until 3) {
        val ang = Math.toRadians((spin * 1.4f + k * 120f).toDouble()).toFloat()
        glowDot(ink.c(c.accent2), Offset(ctr.x + cos(ang) * m * 0.34f, ctr.y + sin(ang) * m * 0.34f), m * 0.015f)
    }
}

// ---------------------------------------------------------------- E.D.I.T.H.: a scanner frame

private fun DrawScope.figEdith(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val ctr = center
    val half = m * 0.38f
    val br = m * 0.12f
    val w = m * 0.016f
    val col = ink.c(c.accent)
    for (sx in 0 until 2) {
        for (sy in 0 until 2) {
            val x = if (sx == 0) ctr.x - half else ctr.x + half
            val y = if (sy == 0) ctr.y - half else ctr.y + half
            val dx = if (sx == 0) br else -br
            val dy = if (sy == 0) br else -br
            drawLine(col, Offset(x, y), Offset(x + dx, y), w)
            drawLine(col, Offset(x, y), Offset(x, y + dy), w)
        }
    }
    var y = ctr.y - half + m * 0.07f
    while (y < ctr.y + half - m * 0.02f) {
        drawLine(ink.c(c.accent.copy(alpha = 0.35f)), Offset(ctr.x - half * 0.8f, y), Offset(ctr.x + half * 0.8f, y), m * 0.006f)
        y += m * 0.07f
    }
    val sweep = if (s.still) 0.5f else 0.5f + 0.5f * sin(s.t * (if (s.active) 3.6f else 1.8f))
    val sy = ctr.y - half + sweep * half * 2f
    drawLine(ink.c(c.accent2), Offset(ctr.x - half, sy), Offset(ctr.x + half, sy), m * 0.014f)
    drawLine(ink.c(c.accent2.copy(alpha = 0.3f)), Offset(ctr.x - half, sy), Offset(ctr.x + half, sy), m * 0.05f)
    val eye = m * (0.07f + 0.02f * s.level)
    drawCircle(col, eye, ctr, style = Stroke(width = m * 0.014f))
    glowDot(ink.c(c.accent), ctr, eye * 0.4f)
    drawLine(col, Offset(ctr.x - eye * 1.7f, ctr.y), Offset(ctr.x - eye * 1.2f, ctr.y), w * 0.6f)
    drawLine(col, Offset(ctr.x + eye * 1.2f, ctr.y), Offset(ctr.x + eye * 1.7f, ctr.y), w * 0.6f)
}

// ---------------------------------------------------------------- Vision: red android head, gold Mind Stone

private fun DrawScope.figVision(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val bob = if (s.still) 0f else sin(s.t * 1.3f) * 0.01f
    val crimson = Color(0xFFC8324A)
    val dark = Color(0xFF7A1D2E)
    val green = Color(0xFF1E6B4A)
    val gold = Color(0xFFF2C14E)
    // cape behind
    poly(ink.c(gold.copy(alpha = 0.5f)), floatArrayOf(-0.30f, 0.02f + bob, 0.30f, 0.02f + bob, 0.44f, 0.47f, -0.44f, 0.47f))
    // torso
    poly(ink.c(green), floatArrayOf(-0.27f, 0.04f + bob, 0.27f, 0.04f + bob, 0.21f, 0.47f, -0.21f, 0.47f))
    drawLine(ink.c(gold), pt(-0.16f, 0.08f + bob), pt(0f, 0.30f + bob), m * 0.012f)
    drawLine(ink.c(gold), pt(0.16f, 0.08f + bob), pt(0f, 0.30f + bob), m * 0.012f)
    // neck
    drawRect(ink.c(dark), pt(-0.05f, -0.04f + bob), Size(m * 0.10f, m * 0.10f))
    // head
    val nod = if (s.still) 0f else sin(s.t * 0.9f) * 0.004f
    drawOval(ink.c(crimson), pt(-0.12f, -0.36f + bob + nod), Size(m * 0.24f, m * 0.31f))
    drawOval(ink.c(Color.White.copy(alpha = 0.22f)), pt(-0.07f, -0.33f + bob + nod), Size(m * 0.08f, m * 0.12f))
    // eyes and mouth (the mouth opens with his voice)
    drawOval(ink.c(Color(0xFF2A0A10)), pt(-0.075f, -0.215f + bob), Size(m * 0.055f, m * 0.028f))
    drawOval(ink.c(Color(0xFF2A0A10)), pt(0.02f, -0.215f + bob), Size(m * 0.055f, m * 0.028f))
    drawOval(ink.c(gold), pt(-0.055f, -0.208f + bob), Size(m * 0.016f, m * 0.014f))
    drawOval(ink.c(gold), pt(0.04f, -0.208f + bob), Size(m * 0.016f, m * 0.014f))
    val mouthH = 0.006f + 0.035f * s.level
    drawOval(ink.c(dark), pt(-0.035f, -0.13f + bob), Size(m * 0.07f, m * mouthH))
    // Mind Stone
    glowDot(ink.c(gold), pt(0f, -0.285f + bob + nod), m * (0.025f + 0.004f * sin(s.t * 3f)))
}

// ---------------------------------------------------------------- Ultron: angular metal head, red eyes, a little glitch

private fun DrawScope.figUltron(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val metal = Color(0xFF8D959E)
    val plate = Color(0xFF5A6068)
    val dark = Color(0xFF3A3F46)
    val red = Color(0xFFFF3B30)
    val jaw = 0.035f * s.level
    // shoulders and chest
    poly(ink.c(dark), floatArrayOf(-0.42f, 0.10f, -0.22f, -0.01f, 0.22f, -0.01f, 0.42f, 0.10f, 0.35f, 0.47f, -0.35f, 0.47f))
    drawLine(ink.c(metal), pt(-0.42f, 0.10f), pt(-0.22f, -0.01f), m * 0.012f)
    drawLine(ink.c(metal), pt(0.42f, 0.10f), pt(0.22f, -0.01f), m * 0.012f)
    drawLine(ink.c(plate), pt(0f, 0.04f), pt(0f, 0.47f), m * 0.01f)
    glowDot(ink.c(red), pt(0f, 0.2f), m * (0.03f + 0.006f * sin(s.t * 4f)))
    // neck
    drawRect(ink.c(plate), pt(-0.045f, -0.06f), Size(m * 0.09f, m * 0.08f))
    // head
    poly(
        ink.c(metal),
        floatArrayOf(-0.11f, -0.37f, 0.11f, -0.37f, 0.14f, -0.25f, 0.12f, -0.11f, 0.06f, -0.06f + jaw, -0.06f, -0.06f + jaw, -0.12f, -0.11f, -0.14f, -0.25f),
    )
    poly(ink.c(plate), floatArrayOf(-0.09f, -0.31f, 0.09f, -0.31f, 0.10f, -0.14f, -0.10f, -0.14f))
    // eyes: two glowing slanted slits
    poly(ink.c(red), floatArrayOf(-0.085f, -0.235f, -0.02f, -0.215f, -0.02f, -0.195f, -0.085f, -0.21f))
    poly(ink.c(red), floatArrayOf(0.085f, -0.235f, 0.02f, -0.215f, 0.02f, -0.195f, 0.085f, -0.21f))
    glowDot(ink.c(red.copy(alpha = 0.8f)), pt(-0.05f, -0.213f), m * 0.012f)
    glowDot(ink.c(red.copy(alpha = 0.8f)), pt(0.05f, -0.213f), m * 0.012f)
    // mouth grill
    for (i in 0 until 4) {
        val x = -0.045f + i * 0.03f
        drawLine(ink.c(dark), pt(x, -0.12f), pt(x, -0.085f + jaw), m * 0.008f)
    }
    // the damaged look: a crack, and now and then a glitch
    drawLine(ink.c(dark), pt(0.07f, -0.35f), pt(0.04f, -0.30f), m * 0.006f)
    drawLine(ink.c(dark), pt(0.04f, -0.30f), pt(0.065f, -0.27f), m * 0.006f)
    if (!s.still && (s.t * 6f).toInt() % 17 == 0) {
        val dx = 0.05f * (if ((s.t * 12f).toInt() % 2 == 0) 1f else -1f)
        drawRect(ink.c(red.copy(alpha = 0.55f)), pt(-0.16f + dx, -0.22f), Size(m * 0.32f, m * 0.025f))
        drawRect(ink.c(metal.copy(alpha = 0.6f)), pt(-0.14f - dx, -0.13f), Size(m * 0.28f, m * 0.02f))
    }
}

// ---------------------------------------------------------------- Dum-E and U: a wireframe robot arm

private fun DrawScope.figArm(c: Character, s: FigState, ink: Ink, scale: Float, shy: Boolean) {
    val m = size.minDimension
    val amp = if (shy) 0.5f else 1f
    val busy = if (s.active || s.level > 0.05f) 1.8f else 1f
    val t = if (s.still) 0f else s.t * busy
    val a1 = Math.toRadians((-22.0 + 20.0 * amp * sin(t * 1.1))).toFloat()
    val a2 = a1 + Math.toRadians((62.0 + 18.0 * amp * sin(t * 1.7 + 1.0))).toFloat()
    val l1 = 0.30f * scale
    val l2 = 0.26f * scale
    val base = pt(0f, 0.36f)
    val j1 = Offset(base.x + sin(a1) * l1 * m, base.y - cos(a1) * l1 * m)
    val j2 = Offset(j1.x + sin(a2) * l2 * m, j1.y - cos(a2) * l2 * m)
    val w = m * 0.035f
    val col = ink.c(c.accent)
    val col2 = ink.c(c.accent2)
    // base
    drawRoundRect(col, topLeft = pt(-0.2f, 0.36f), size = Size(m * 0.4f, m * 0.07f), cornerRadius = CornerRadius(m * 0.02f, m * 0.02f))
    drawRect(col2.copy(alpha = col2.alpha * 0.6f), pt(-0.035f, 0.30f), Size(m * 0.07f, m * 0.07f))
    // arm
    drawLine(col, base, j1, w, StrokeCap.Round)
    drawLine(col2, j1, j2, w * 0.85f, StrokeCap.Round)
    glowDot(col2, base, m * 0.03f)
    glowDot(col2, j1, m * 0.032f)
    // claw: two prongs that open and close
    val open = Math.toRadians((20.0 + 14.0 * sin(t * 2.6 + 0.5))).toFloat()
    val cl = 0.1f * m * scale
    for (side in 0 until 2) {
        val ang = if (side == 0) a2 - open else a2 + open
        drawLine(col, j2, Offset(j2.x + sin(ang) * cl, j2.y - cos(ang) * cl), w * 0.5f, StrokeCap.Round)
    }
    glowDot(col2, j2, m * 0.02f)
}

// ---------------------------------------------------------------- Karen: a soft ring and sparkles

private fun DrawScope.figKaren(c: Character, s: FigState, ink: Ink) {
    val m = size.minDimension
    val ctr = center
    val pulse = if (s.still) 1f else 1f + 0.06f * sin(s.t * 2.2f)
    val r = m * (0.2f + 0.03f * s.level) * pulse
    drawCircle(ink.c(c.accent.copy(alpha = 0.18f)), r * 1.8f, ctr)
    drawCircle(ink.c(c.accent), r, ctr, style = Stroke(width = m * 0.035f))
    drawCircle(ink.c(c.accent2.copy(alpha = 0.85f)), r * 0.45f, ctr)
    val spin = s.t * 45f
    rotate(spin, pivot = ctr) {
        for (k in 0 until 4) {
            val ang = Math.toRadians(k * 90.0).toFloat()
            glowDot(ink.c(c.accent2), Offset(ctr.x + cos(ang) * m * 0.36f, ctr.y + sin(ang) * m * 0.36f), m * 0.017f)
        }
    }
}
