package com.stark.family

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Remembers that the splash was already shown in this app process (so returning to the app does not replay it). */
object SplashState {
    @Volatile var shown = false
}

/** The welcome screen: the arc-reactor logo, the name, the tagline and a loading bar. Calls [onDone] after about two seconds. */
@Composable
fun SplashScreen(onDone: () -> Unit) {
    val t = LocalStarkTheme.current
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(if (t.reduceMotion) 600 else 1900, easing = LinearEasing))
        onDone()
    }
    val spin: Float
    if (t.reduceMotion) {
        spin = 0f
    } else {
        val tr = rememberInfiniteTransition(label = "splash")
        val s by tr.animateFloat(0f, 360f, infiniteRepeatable(tween(9000, easing = LinearEasing)), label = "spin")
        spin = s
    }
    Column(
        Modifier.fillMaxSize().padding(horizontal = 28.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Canvas(Modifier.size(190.dp)) {
            val c = center
            val r = size.minDimension / 2f
            drawCircle(
                Brush.radialGradient(listOf(t.accent.copy(alpha = 0.45f), Color.Transparent), center = c, radius = r * 1.1f),
                radius = r * 1.1f, center = c,
            )
            drawCircle(t.accent, radius = r * 0.92f, center = c, style = Stroke(4f))
            drawCircle(t.accent2.copy(alpha = 0.5f), radius = r * 0.78f, center = c, style = Stroke(2f))
            rotate(spin, c) {
                for (i in 0 until 3) {
                    drawArc(
                        t.accent2, i * 120f, 70f, false, Offset(c.x - r * 0.86f, c.y - r * 0.86f), Size(r * 1.72f, r * 1.72f),
                        style = Stroke(9f, cap = StrokeCap.Round),
                    )
                }
            }
            rotate(-spin * 1.5f, c) {
                for (i in 0 until 2) {
                    drawArc(
                        t.accent, i * 180f + 20f, 100f, false, Offset(c.x - r * 0.62f, c.y - r * 0.62f), Size(r * 1.24f, r * 1.24f),
                        style = Stroke(6f, cap = StrokeCap.Round),
                    )
                }
            }
            val tri = Path().apply {
                moveTo(c.x, c.y - r * 0.42f)
                lineTo(c.x + r * 0.38f, c.y + r * 0.24f)
                lineTo(c.x - r * 0.38f, c.y + r * 0.24f)
                close()
            }
            drawPath(tri, t.accent.copy(alpha = 0.3f))
            drawPath(tri, t.accent2, style = Stroke(5f))
            drawCircle(Color.White.copy(alpha = 0.95f), radius = r * 0.08f, center = Offset(c.x, c.y - r * 0.02f))
        }
        Spacer(Modifier.height(18.dp))
        Text("STARK FAMILY", color = t.fg, fontSize = 34.sp, fontWeight = FontWeight.Black, fontFamily = t.fontFamily)
        Text("M22", color = t.accent, fontSize = 26.sp, fontWeight = FontWeight.Bold, fontFamily = t.fontFamily)
        Spacer(Modifier.height(10.dp))
        Text(
            "आपका AI परिवार… हमेशा आपके साथ", color = t.accent2, fontSize = 15.sp, textAlign = TextAlign.Center,
            fontFamily = t.fontFamily,
        )
        Spacer(Modifier.height(34.dp))
        Canvas(Modifier.fillMaxWidth().height(10.dp)) {
            drawRoundRect(t.outline.copy(alpha = 0.6f), size = size, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f))
            val w = size.width * progress.value
            if (w > 0f) {
                drawRoundRect(
                    Brush.horizontalGradient(listOf(t.accent, t.accent2)), size = Size(w, size.height),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f),
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text("AI सिस्टम लोड हो रहे हैं…", color = t.dim, fontSize = 12.sp)
    }
}
