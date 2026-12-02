package com.stark.family

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlin.math.abs
import kotlin.math.sin

/** Time and voice level for one animated avatar, updated only as often as the fps cap allows. */
class LookFrame {
    val t = mutableFloatStateOf(0f)
    val level = mutableFloatStateOf(0f)

    /** How fast time runs for this character: its mood slows (sad) or quickens (happy) the animation a little. */
    @Volatile var speed = 1f
}

/**
 * The animation clock of a hologram / 3D avatar.
 * - Draws no faster than [fps] (the fps cap), though it still watches the real frame pace for auto-quality.
 * - Runs only while the screen is visible (STARTED); when the app is in the background or the overlay is gone, it stops completely.
 * - [animate] = false (reduce motion) freezes time at 0: one still picture, no loop at all.
 */
@Composable
fun rememberLookFrame(fps: Int, animate: Boolean, mode: LookMode, report: Boolean, speed: Float = 1f): LookFrame {
    val view = LocalView.current
    val frame = remember { LookFrame() }
    SideEffect { frame.speed = speed.coerceIn(0.5f, 1.5f) }
    LaunchedEffect(fps, animate, mode, report) {
        if (!animate) {
            frame.t.floatValue = 0f
            frame.level.floatValue = 0f
            return@LaunchedEffect
        }
        val owner = view.findViewTreeLifecycleOwner()
        if (owner != null) {
            owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) { runLookLoop(frame, fps, mode, report) }
        } else {
            runLookLoop(frame, fps, mode, report)
        }
    }
    return frame
}

private suspend fun runLookLoop(frame: LookFrame, fps: Int, mode: LookMode, report: Boolean) {
    val step = 1_000_000_000L / fps.coerceIn(5, 60)
    var start = 0L
    var lastDraw = 0L
    var winStart = 0L
    var drawn = 0
    var acc = 0f
    while (true) {
        val now = withFrameNanos { it }
        if (start == 0L) {
            start = now
            lastDraw = now
            winStart = now
            continue
        }
        if (now - lastDraw >= step - 3_000_000L) {
            acc += ((now - lastDraw) / 1_000_000_000f) * frame.speed
            lastDraw = now
            frame.t.floatValue = acc
            frame.level.floatValue = if (Speaker.speaking) Speaker.level else 0f
            drawn++
        }
        if (now - winStart >= 2_000_000_000L) {
            val secs = (now - winStart) / 1_000_000_000f
            if (report) Looks.reportFps(mode, drawn / secs, fps)
            drawn = 0
            winStart = now
        }
    }
}

// ---------------------------------------------------------------- the hologram effect (AGSL, Android 13+)

/**
 * Turns the flat figure (the "content") into a hologram: scanlines, a bright rim, a vertical scan sweep,
 * a red/blue colour split, and a rare flicker. The figure's own colours are blended with the character's accent.
 */
private const val HOLO_AGSL = """
uniform shader content;
uniform float2 iResolution;
uniform float iTime;
uniform float iSplit;
uniform float iFlicker;
uniform float iPx;
layout(color) uniform half4 iColor;

half4 main(float2 p) {
    float2 uv = p / iResolution;
    half4 c0 = content.eval(p);
    float a = c0.a;
    float wob = iSplit * (1.0 + 0.6 * sin(iTime * 5.0 + uv.y * 24.0));
    float aR = content.eval(p + float2(wob, 0.0)).a;
    float aB = content.eval(p - float2(wob, 0.0)).a;
    float e = 1.5 * iPx;
    float an = content.eval(p + float2(e, 0.0)).a + content.eval(p - float2(e, 0.0)).a
             + content.eval(p + float2(0.0, e)).a + content.eval(p - float2(0.0, e)).a;
    float rim = clamp(a - an * 0.25, 0.0, 1.0);
    float sl = 0.62 + 0.38 * sin(p.y / (0.5 * iPx) - iTime * 8.0);
    float sweep = 1.0 - smoothstep(0.0, 0.07, abs(fract(iTime * 0.22) - uv.y));
    float h = fract(sin(floor(iTime * 14.0) * 12.9898) * 43758.5453);
    float flick = 1.0 - iFlicker * step(0.965, h);
    float3 base = float3(iColor.rgb);
    float3 own = a > 0.01 ? float3(c0.rgb) / a : base;
    float3 tint = mix(base, own, 0.55);
    float body = a * (0.30 + 0.45 * sl);
    float ghost = 1.0 - a;
    float alpha = clamp(body + rim * 0.7 + sweep * a * 0.55 + (aR * 0.12 + aB * 0.14) * ghost, 0.0, 1.0);
    float3 col = tint * (body + rim * 1.2) + float3(0.85) * sweep * a * 0.6;
    col += float3(1.0, 0.15, 0.1) * aR * 0.35 * ghost + float3(0.1, 0.4, 1.0) * aB * 0.45 * ghost;
    col = clamp(col, 0.0, 1.0) * flick;
    return half4(half3(col), half(alpha * flick));
}
"""

/** A character as a hologram. Uses the shader on Android 13+, and a plain-canvas imitation everywhere else (or if the shader fails). */
@Composable
fun HoloAvatar(c: Character, avatarSize: Dp, active: Boolean, fps: Int, report: Boolean, speed: Float = 1f) {
    val still = LocalStarkTheme.current.reduceMotion
    val frame = rememberLookFrame(fps, !still, LookMode.HOLOGRAM, report, speed)
    if (Build.VERSION.SDK_INT >= 33) {
        HoloAgsl(c, avatarSize, active, still, frame)
    } else {
        SideEffect { Looks.shaderNote = "पुराना Android (13 से नीचे): सादा कैनवास प्रभाव" }
        HoloCanvas(c, avatarSize, active, still, frame)
    }
}

@androidx.annotation.RequiresApi(33)
@Composable
private fun HoloAgsl(c: Character, avatarSize: Dp, active: Boolean, still: Boolean, frame: LookFrame) {
    val shader = remember {
        try {
            RuntimeShader(HOLO_AGSL)
        } catch (e: Throwable) {
            Looks.shaderErr = (e.message ?: e.javaClass.simpleName).take(160)
            null
        }
    }
    SideEffect {
        Looks.shaderNote = if (shader != null) "AGSL शेडर चालू" else "शेडर नहीं बन पाया, सादा कैनवास प्रभाव (${Looks.shaderErr})"
    }
    if (shader == null) {
        HoloCanvas(c, avatarSize, active, still, frame)
        return
    }
    val accent = c.accent.toArgb()
    Canvas(
        Modifier.size(avatarSize).graphicsLayer {
            try {
                val px = this.density
                shader.setFloatUniform("iResolution", this.size.width, this.size.height)
                shader.setFloatUniform("iTime", frame.t.floatValue)
                shader.setFloatUniform("iSplit", 1.6f * px)
                shader.setFloatUniform("iFlicker", if (still) 0f else 0.35f)
                shader.setFloatUniform("iPx", px)
                shader.setColorUniform("iColor", accent)
                renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
            } catch (e: Throwable) {
                Looks.shaderErr = (e.message ?: e.javaClass.simpleName).take(160)
            }
        },
    ) {
        drawHoloFigure(c, FigState(frame.t.floatValue, frame.level.floatValue, active, still), null)
    }
}

/** The no-shader version: red/blue ghost copies, scanlines cut out of the figure, and a bright sweep, all with normal canvas drawing. */
@Composable
private fun HoloCanvas(c: Character, avatarSize: Dp, active: Boolean, still: Boolean, frame: LookFrame) {
    Canvas(
        Modifier.size(avatarSize).graphicsLayer {
            compositingStrategy = CompositingStrategy.Offscreen
            alpha = if (still) 0.9f else 0.8f + 0.2f * abs(sin(frame.t.floatValue * 19f))
        },
    ) {
        val tt = frame.t.floatValue
        val st = FigState(tt, frame.level.floatValue, active, still)
        val split = 1.4.dp.toPx()
        if (!still) {
            translate(split, 0f) { drawHoloFigure(c, st, Color(0xFFFF4D4D).copy(alpha = 0.3f)) }
            translate(-split, 0f) { drawHoloFigure(c, st, Color(0xFF4D7DFF).copy(alpha = 0.3f)) }
        }
        drawHoloFigure(c, st, null)
        // scanlines: thin transparent stripes
        val step = 3.dp.toPx()
        var y = 0f
        while (y < size.height) {
            drawRect(Color.Black.copy(alpha = 0.38f), Offset(0f, y), Size(size.width, step * 0.45f), blendMode = BlendMode.DstOut)
            y += step
        }
        // a bright band sweeping down, only where the figure is
        if (!still) {
            val sy = ((tt * 0.22f) % 1f) * size.height
            drawRect(c.accent2.copy(alpha = 0.55f), Offset(0f, sy), Size(size.width, size.height * 0.06f), blendMode = BlendMode.SrcAtop)
        }
    }
}

/** The glowing ellipse the family stands on (Tower home and Family Room). Rings pulse outwards when [beams] is on. */
@Composable
fun HoloPad(accent: Color, accent2: Color, beams: Boolean, modifier: Modifier = Modifier) {
    val still = LocalStarkTheme.current.reduceMotion
    val frame = rememberLookFrame(12, beams && !still, LookMode.HOLOGRAM, false)
    Canvas(modifier.fillMaxWidth().height(34.dp)) {
        val w = size.width
        val h = size.height
        drawOval(accent.copy(alpha = 0.55f), Offset(w * 0.08f, h * 0.15f), Size(w * 0.84f, h * 0.7f), style = Stroke(width = 2.dp.toPx()))
        drawOval(accent2.copy(alpha = 0.22f), Offset(w * 0.2f, h * 0.3f), Size(w * 0.6f, h * 0.4f))
        if (beams) {
            val ph = if (still) 0.5f else (frame.t.floatValue * 0.5f) % 1f
            val grow = 0.35f + 0.65f * ph
            val rw = w * 0.84f * grow
            val rh = h * 0.7f * grow
            drawOval(
                accent2.copy(alpha = 0.5f * (1f - ph)), Offset((w - rw) / 2f, (h - rh) / 2f), Size(rw, rh),
                style = Stroke(width = 1.5.dp.toPx()),
            )
        }
    }
}
