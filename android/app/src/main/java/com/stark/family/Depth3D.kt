package com.stark.family

import android.content.Context
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver

/**
 * M22b: phone-tilt 3D depth. The accelerometer is read ONLY while a screen that uses it is on screen AND the app is
 * resumed (so no battery drain in the background), and never when "कम हलचल" / effects-off / battery guard is on.
 * Tilt.x / Tilt.y are smoothed values in -1..1. Cards read them inside graphicsLayer (redraw only, no recomposition).
 */
object Tilt {
    var x by mutableFloatStateOf(0f)
    var y by mutableFloatStateOf(0f)
}

@Composable
fun TiltEffect(enabled: Boolean) {
    val ctx = LocalContext.current
    DisposableEffect(enabled) {
        val sm = ctx.getSystemService(Context.SENSOR_SERVICE) as? SensorManager
        val acc = sm?.getDefaultSensor(Sensor.TYPE_ACCELEROMETER)
        val l = object : SensorEventListener {
            override fun onSensorChanged(e: SensorEvent) {
                val tx = (-e.values[0] / 9.8f).coerceIn(-1f, 1f)
                val ty = (e.values[1] / 9.8f - 0.6f).coerceIn(-1f, 1f) // 0.6 = phone held at a normal reading angle
                Tilt.x += (tx - Tilt.x) * 0.12f
                Tilt.y += (ty - Tilt.y) * 0.12f
            }
            override fun onAccuracyChanged(s: Sensor?, a: Int) {}
        }
        var on = false
        fun start() { if (!on && sm != null && acc != null) { sm.registerListener(l, acc, SensorManager.SENSOR_DELAY_UI); on = true } }
        fun stop() { if (on) { sm?.unregisterListener(l); on = false } }
        val lc = (ctx as? ComponentActivity)?.lifecycle
        val obs = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) start() else if (ev == Lifecycle.Event.ON_PAUSE) stop()
        }
        if (!enabled) { Tilt.x = 0f; Tilt.y = 0f }
        else if (lc != null) { lc.addObserver(obs); if (lc.currentState.isAtLeast(Lifecycle.State.RESUMED)) start() }
        else start()
        onDispose { lc?.removeObserver(obs); stop(); Tilt.x = 0f; Tilt.y = 0f }
    }
}

/** Real perspective tilt of a card with the phone (degrees ~ 7 * strength). */
fun Modifier.depth3D(strength: Float = 1f): Modifier = this.graphicsLayer {
    rotationY = Tilt.x * 7f * strength
    rotationX = -Tilt.y * 7f * strength
    cameraDistance = 14f * density
    translationX = Tilt.x * 3f * strength * density
    translationY = Tilt.y * 3f * strength * density
}

/** Coloured soft shadow under a card so it looks lifted off the screen. */
fun Modifier.liftGlow(color: Color, shape: Shape, elevation: Int = 10): Modifier =
    this.shadow(elevation.dp, shape, ambientColor = color, spotColor = color)

/**
 * Layered background: three glow layers that move at different speeds with the tilt (parallax), plus a perspective
 * holo-floor grid that converges to a horizon. [calm] = true draws one static frame (no animation, no sensor).
 */
@Composable
fun DepthBackdrop(accent: Color, accent2: Color, calm: Boolean) {
    val inf = rememberInfiniteTransition(label = "depth")
    val ph by inf.animateFloat(0f, 1f, infiniteRepeatable(tween(14000, easing = LinearEasing), RepeatMode.Restart), label = "ph")
    val phase = if (calm) 0f else ph
    Canvas(Modifier.fillMaxSize()) {
        val w = size.width; val h = size.height
        val tx = Tilt.x; val ty = Tilt.y
        // far / mid / near glow layers (different parallax depth)
        val layers = listOf(
            Triple(0.15f, accent2, 0.55f), Triple(0.35f, accent, 0.45f), Triple(0.65f, accent2, 0.35f),
        )
        layers.forEachIndexed { i, (depth, c, r) ->
            val a = (phase + i * 0.33f) * 6.2832f
            val cx = w * (0.25f + 0.5f * (i / 2f)) + kotlin.math.sin(a) * w * 0.05f + tx * w * 0.08f * depth * 4f
            val cy = h * (0.2f + 0.3f * i) + kotlin.math.cos(a) * h * 0.03f + ty * h * 0.06f * depth * 4f
            drawCircle(
                Brush.radialGradient(listOf(c.copy(alpha = 0.22f), Color.Transparent), Offset(cx, cy), w * r),
                radius = w * r, center = Offset(cx, cy),
            )
        }
        // holo-floor: perspective grid converging to the horizon
        val hz = h * (0.78f + ty * 0.03f)
        val vx = w * (0.5f + tx * 0.12f)
        val lineC = accent.copy(alpha = 0.16f)
        for (i in -8..8) drawLine(lineC, Offset(vx, hz), Offset(vx + i * w * 0.18f, h), 1.2f)
        var k = 0
        while (k < 7) {
            val f = ((k + phase) % 7f) / 7f
            val y = hz + (h - hz) * f * f
            drawLine(lineC, Offset(0f, y), Offset(w, y), 1.2f)
            k++
        }
    }
}
