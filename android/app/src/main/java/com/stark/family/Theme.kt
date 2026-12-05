package com.stark.family

import android.app.ActivityManager
import android.content.Context
import android.graphics.RuntimeShader
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.ToneGenerator
import android.os.Build
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CornerBasedShape
import androidx.compose.foundation.shape.CutCornerShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Shapes
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.json.JSONObject
import java.io.File
import android.graphics.Typeface as AndroidTypeface
import androidx.compose.ui.text.font.Typeface as ComposeTypeface

/** Everything that makes one character's corner of the app look and feel like them (from a JSON "theme pack"). */
data class ThemeTokens(
    val id: String, val title: String,
    val accent: Color, val accent2: Color, val bg: Color, val bg2: Color, val card: Color, val fg: Color, val dim: Color,
    val error: Color, val outline: Color,
    val fontFamily: FontFamily, val fontWeight: Int,
    val radius: Int, val shapeStyle: String, val border: Float, val hudLines: Boolean, val glow: Float, val scan: Boolean,
    val motionSpeed: Float, val motionStyle: String, val loader: String, val haptic: String, val tone: String,
    val reduceMotion: Boolean, val effects: Boolean, val textScale: Float,
) {
    fun shape(extra: Int = 0): CornerBasedShape {
        val r = (radius + extra).coerceAtLeast(0).dp
        return if (shapeStyle == "cut") CutCornerShape(r) else RoundedCornerShape(r)
    }
}

val LocalStarkTheme = staticCompositionLocalOf { Themes.fallback() }

object Themes {
    /** Bumped whenever a setting or an edited pack changes, so every screen re-reads the tokens. */
    var rev by mutableIntStateOf(0)
        private set

    private val cache = HashMap<String, ThemeTokens>()
    private val fonts = HashMap<String, FontFamily>()

    fun bump() {
        cache.clear()
        rev++
    }

    private fun color(s: String?, d: Color): Color = try {
        if (s.isNullOrBlank()) d else Color(android.graphics.Color.parseColor(s.trim()))
    } catch (e: Exception) {
        d
    }

    /** The pack as JSON: your edited version if you made one, else the built-in file, else empty (defaults are used). */
    fun packJson(ctx: Context, id: String): JSONObject {
        val own = Prefs(ctx).themeOverride(id)
        if (own.isNotBlank()) {
            try { return JSONObject(own) } catch (_: Exception) { }
        }
        return builtinJson(ctx, id)
    }

    fun builtinJson(ctx: Context, id: String): JSONObject = try {
        JSONObject(ctx.assets.open("themes/$id.json").bufferedReader(Charsets.UTF_8).use { it.readText() })
    } catch (e: Exception) {
        JSONObject()
    }

    private fun fontFor(ctx: Context, type: JSONObject?): FontFamily {
        val asset = type?.optString("asset").orEmpty()
        val fam = type?.optString("family", "sans").orEmpty().ifBlank { "sans" }
        val key = "$fam|$asset"
        fonts[key]?.let { return it }
        var custom: FontFamily? = null
        if (asset.isNotBlank()) {
            // your own font file in app/src/main/assets/fonts/ (missing glyphs, e.g. Devanagari, fall back to the phone's font)
            try { custom = FontFamily(ComposeTypeface(AndroidTypeface.createFromAsset(ctx.assets, "fonts/$asset"))) } catch (_: Exception) { }
        }
        val out: FontFamily = custom ?: when (fam) {
            "serif" -> FontFamily.Serif
            "mono" -> FontFamily.Monospace
            "cursive" -> FontFamily.Cursive
            "condensed" -> FontFamily(ComposeTypeface(AndroidTypeface.create("sans-serif-condensed", AndroidTypeface.NORMAL)))
            "rounded" -> FontFamily(ComposeTypeface(AndroidTypeface.create("sans-serif-rounded", AndroidTypeface.NORMAL)))
            else -> FontFamily.SansSerif
        }
        fonts[key] = out
        return out
    }

    /** Weak phones and battery saver drop the glow/scan effects automatically. */
    fun effectsAllowed(ctx: Context): Boolean {
        if (!Prefs(ctx).effectsOn) return false
        return try {
            val low = ctx.getSystemService(ActivityManager::class.java).isLowRamDevice
            val saver = ctx.getSystemService(PowerManager::class.java).isPowerSaveMode
            !low && !saver
        } catch (e: Exception) {
            true
        }
    }

    private fun systemAnimationsOff(ctx: Context): Boolean = try {
        Settings.Global.getFloat(ctx.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    } catch (e: Exception) {
        false
    }

    fun tokens(ctx: Context, id: String): ThemeTokens {
        val app = ctx.applicationContext
        cache[id]?.let { return it }
        val j = packJson(app, id)
        val pal = j.optJSONObject("palette")
        val ty = j.optJSONObject("type")
        val sh = j.optJSONObject("shape")
        val mo = j.optJSONObject("motion")
        val ch = Characters.byId(id)
        val p = Prefs(app)
        val hc = p.highContrast
        var fg = color(pal?.optString("fg"), Color(0xFFEDEDED))
        var dim = color(pal?.optString("dim"), Color(0xFF8A8A8A))
        var outline = color(pal?.optString("outline"), Color(0xFF3A3A3A))
        val accent = color(pal?.optString("accent"), ch.accent)
        if (hc) {
            fg = Color.White
            dim = Color(0xFFD0D0D0)
            outline = accent
        }
        val t = ThemeTokens(
            id = id, title = j.optString("title", ch.name),
            accent = accent, accent2 = color(pal?.optString("accent2"), ch.accent2),
            bg = color(pal?.optString("bg"), Color.Black), bg2 = color(pal?.optString("bg2"), Color(0xFF0A0A0A)),
            card = color(pal?.optString("card"), Color(0xFF0E0E0E)), fg = fg, dim = dim,
            error = color(pal?.optString("error"), Color(0xFFFF7A7A)), outline = outline,
            fontFamily = fontFor(app, ty), fontWeight = (ty?.optInt("weight", 400) ?: 400).coerceIn(100, 900),
            radius = (sh?.optInt("radius", 18) ?: 18).coerceIn(0, 40), shapeStyle = sh?.optString("style", "round") ?: "round",
            border = (sh?.optDouble("border", 1.0) ?: 1.0).toFloat().coerceIn(0f, 3f),
            hudLines = sh?.optBoolean("hud_lines", false) ?: false,
            glow = (sh?.optDouble("glow", 0.4) ?: 0.4).toFloat().coerceIn(0f, 1f), scan = sh?.optBoolean("scan", false) ?: false,
            motionSpeed = (mo?.optDouble("speed", 1.0) ?: 1.0).toFloat().coerceIn(0.5f, 2f), motionStyle = mo?.optString("style", "smooth") ?: "smooth",
            loader = j.optString("loader", "rings"), haptic = j.optString("haptic", "soft"),
            tone = j.optJSONObject("sound")?.optString("tone", "chime") ?: "chime",
            reduceMotion = p.reduceMotion || systemAnimationsOff(app), effects = effectsAllowed(app), textScale = p.textScale,
        )
        cache[id] = t
        return t
    }

    /** The Family Room's own look: one neutral living-room theme that blends all of them; the speaker's colour highlights. */
    fun neutral(ctx: Context, speaker: Character?): ThemeTokens {
        val base = tokens(ctx, "room")
        return if (speaker == null) base else base.copy(accent = speaker.accent, accent2 = speaker.accent2)
    }

    fun fallback(): ThemeTokens = ThemeTokens(
        id = "jarvis", title = "Jarvis", accent = Color(0xFF2BB8FF), accent2 = Color(0xFF8FE3FF), bg = Color.Black, bg2 = Color(0xFF0A0A0A),
        card = Color(0xFF0E0E0E), fg = Color(0xFFEDEDED), dim = Color(0xFF8A8A8A), error = Color(0xFFFF7A7A), outline = Color(0xFF3A3A3A),
        fontFamily = FontFamily.SansSerif, fontWeight = 400, radius = 18, shapeStyle = "round", border = 1f, hudLines = false, glow = 0.4f,
        scan = false, motionSpeed = 1f, motionStyle = "smooth", loader = "rings", haptic = "soft", tone = "chime",
        reduceMotion = false, effects = false, textScale = 1f,
    )

    /** Checks an edited pack before it is saved. Returns null if it is fine, else what is wrong (in Hindi). */
    fun validate(json: String): String? {
        val j = try { JSONObject(json) } catch (e: Exception) { return "JSON ठीक नहीं है: ${e.message?.take(80)}" }
        val pal = j.optJSONObject("palette") ?: return "'palette' चाहिए"
        for (k in listOf("accent", "accent2", "bg", "bg2", "card", "fg", "dim", "error", "outline")) {
            val v = pal.optString(k)
            try { android.graphics.Color.parseColor(v) } catch (e: Exception) { return "palette.$k में रंग ठीक नहीं ('$v'); #RRGGBB लिखिए" }
        }
        return null
    }
}

/** The look of one character, morphing smoothly when the active character changes. */
@Composable
fun StarkTheme(ch: Character, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val target = remember(ch.id, Themes.rev) { Themes.tokens(ctx, ch.id) }
    ThemeHost(target, content)
}

/** The Family Room: neutral living-room theme, the speaker's colour highlighted. */
@Composable
fun RoomTheme(speaker: Character?, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val target = remember(speaker?.id, Themes.rev) { Themes.neutral(ctx, speaker) }
    ThemeHost(target, content)
}

@Composable
private fun ThemeHost(target: ThemeTokens, content: @Composable () -> Unit) {
    val ms = if (target.reduceMotion) 0 else (420 / target.motionSpeed).toInt().coerceIn(120, 900)
    val spec = tween<Color>(ms)
    val accent by animateColorAsState(target.accent, spec, label = "accent")
    val accent2 by animateColorAsState(target.accent2, spec, label = "accent2")
    val bg by animateColorAsState(target.bg, spec, label = "bg")
    val bg2 by animateColorAsState(target.bg2, spec, label = "bg2")
    val card by animateColorAsState(target.card, spec, label = "card")
    val fg by animateColorAsState(target.fg, spec, label = "fg")
    val dim by animateColorAsState(target.dim, spec, label = "dim")
    val error by animateColorAsState(target.error, spec, label = "error")
    val outline by animateColorAsState(target.outline, spec, label = "outline")
    val t = target.copy(accent = accent, accent2 = accent2, bg = bg, bg2 = bg2, card = card, fg = fg, dim = dim, error = error, outline = outline)
    val scheme = darkColorScheme(
        primary = accent, secondary = accent2, background = bg, surface = bg, surfaceVariant = card, surfaceContainer = card,
        surfaceContainerHigh = card, surfaceContainerHighest = card, onPrimary = bg, onBackground = fg, onSurface = fg,
        onSurfaceVariant = dim, outline = outline, error = error,
    )
    val shapes = Shapes(small = t.shape(-8), medium = t.shape(), large = t.shape(6))
    val d = LocalDensity.current
    CompositionLocalProvider(
        LocalStarkTheme provides t,
        LocalDensity provides Density(d.density, d.fontScale * target.textScale),
    ) {
        MaterialTheme(colorScheme = scheme, shapes = shapes) {
            ProvideTextStyle(TextStyle(fontFamily = t.fontFamily, fontWeight = FontWeight(t.fontWeight))) { content() }
        }
    }
}

// ---------------------------------------------------------------- backdrop: glow, HUD grid, scan sweep (AGSL on Android 13+)

private const val HUD_AGSL = """
uniform float2 iResolution;
uniform float iTime;
uniform float iScan;
uniform float iGlow;
layout(color) uniform half4 iColor;

half4 main(float2 p) {
    float2 uv = p / iResolution;
    float glow = (1.0 - smoothstep(0.0, 1.0, distance(uv, float2(0.5, 0.0)))) * 0.22 * iGlow;
    float2 e = 0.5 - abs(fract(p / 56.0) - 0.5);
    float grid = (1.0 - smoothstep(0.0, 0.025, min(e.x, e.y))) * 0.06;
    float sweep = iScan * (1.0 - smoothstep(0.0, 0.05, abs(fract(iTime * 0.1) - uv.y))) * 0.22;
    float a = clamp(glow + grid + sweep, 0.0, 0.6);
    return half4(iColor.rgb * half(a), half(a));
}
"""

/** The themed background under every screen: a gradient, and (if effects are allowed) the glow/HUD/scan layer. */
@Composable
fun StarkBackdrop(content: @Composable () -> Unit) {
    val t = LocalStarkTheme.current
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(t.bg, t.bg2)))) {
        if (t.effects) {
            if (Build.VERSION.SDK_INT >= 33) AgslLayer(t) else CanvasLayer(t)
            DepthBackdrop(t.accent, t.accent2, t.reduceMotion)   // M22b/c: tilt parallax layers behind EVERY screen
        }
        TiltEffect(t.effects && !t.reduceMotion)
        content()
    }
}

@androidx.annotation.RequiresApi(33)
@Composable
private fun AgslLayer(t: ThemeTokens) {
    // If the shader cannot be built on this phone, fall back to the plain canvas layer instead of crashing.
    val shader = remember { try { RuntimeShader(HUD_AGSL) } catch (e: Throwable) { null } }
    if (shader == null) {
        CanvasLayer(t)
        return
    }
    val brush = remember(shader) { ShaderBrush(shader) }
    val time = if (t.reduceMotion) null else rememberInfiniteTransition(label = "hud").animateFloat(
        initialValue = 0f, targetValue = 1000f,
        animationSpec = infiniteRepeatable(tween(1_000_000, easing = LinearEasing)), label = "t",
    )
    Box(
        Modifier.fillMaxSize().drawBehind {
            shader.setFloatUniform("iResolution", size.width, size.height)
            shader.setFloatUniform("iTime", time?.value ?: 0f)
            shader.setFloatUniform("iScan", if (t.scan) 1f else 0f)
            shader.setFloatUniform("iGlow", t.glow)
            shader.setColorUniform("iColor", t.accent.toArgb())
            drawRect(brush)
        },
    )
}

@Composable
private fun CanvasLayer(t: ThemeTokens) {
    Canvas(Modifier.fillMaxSize()) {
        drawRect(
            Brush.radialGradient(
                listOf(t.accent.copy(alpha = 0.18f * t.glow), Color.Transparent),
                center = Offset(size.width / 2f, 0f), radius = size.width,
            ),
        )
        if (t.hudLines) {
            val step = 56.dp.toPx()
            var x = 0f
            while (x < size.width) {
                drawLine(t.accent.copy(alpha = 0.05f), Offset(x, 0f), Offset(x, size.height), 1f)
                x += step
            }
            var y = 0f
            while (y < size.height) {
                drawLine(t.accent.copy(alpha = 0.05f), Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
        }
    }
}

/** A dark glass panel with a thin glowing edge (and, for HUD-style themes, small corner brackets). */
fun Modifier.glass(t: ThemeTokens, extra: Int = 0): Modifier {
    val shape = t.shape(extra)
    // M22c: every glass card on every screen gets a mild real-perspective tilt (Dashboard/Character tiles add more on top)
    var m = this.depth3D(0.4f).clip(shape).background(t.card.copy(alpha = 0.84f))
    if (t.border > 0f) m = m.border(t.border.dp, Brush.linearGradient(listOf(t.accent.copy(alpha = 0.9f), t.accent2.copy(alpha = 0.25f))), shape)
    if (t.hudLines) {
        m = m.drawBehind {
            val l = 12.dp.toPx()
            val w = 2.dp.toPx()
            val c = t.accent
            drawLine(c, Offset(0f, 0f), Offset(l, 0f), w)
            drawLine(c, Offset(0f, 0f), Offset(0f, l), w)
            drawLine(c, Offset(size.width, size.height), Offset(size.width - l, size.height), w)
            drawLine(c, Offset(size.width, size.height), Offset(size.width, size.height - l), w)
        }
    }
    return m
}

// ---------------------------------------------------------------- loader (one per character)

@Composable
fun ThemedLoader(dim: Dp = 28.dp) {
    val t = LocalStarkTheme.current
    val tr = rememberInfiniteTransition(label = "loader")
    val spin by tr.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween((1400 / t.motionSpeed).toInt().coerceAtLeast(300), easing = LinearEasing)), label = "spin",
    )
    val pulse by tr.animateFloat(
        initialValue = 0.6f, targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse), label = "pulse",
    )
    val sp = if (t.reduceMotion) 0f else spin
    val pu = if (t.reduceMotion) 1f else pulse
    Canvas(Modifier.size(dim)) {
        val r = size.minDimension / 2f
        val c = center
        val stroke = Stroke(width = r * 0.14f, cap = StrokeCap.Round)
        when (t.loader) {
            "orb" -> {
                drawCircle(t.accent.copy(alpha = 0.3f), radius = r * pu)
                drawCircle(t.accent, radius = r * 0.45f * pu)
            }
            "scan" -> {
                drawRect(t.accent.copy(alpha = 0.5f), topLeft = Offset(c.x - r, c.y - r), size = Size(r * 2f, r * 2f), style = Stroke(width = r * 0.1f))
                val y = c.y - r + (r * 2f) * ((sp / 360f))
                drawLine(t.accent2, Offset(c.x - r, y), Offset(c.x + r, y), r * 0.14f)
            }
            "gem" -> {
                rotate(sp, pivot = c) {
                    val p = Path()
                    p.moveTo(c.x, c.y - r * 0.8f)
                    p.lineTo(c.x + r * 0.6f, c.y)
                    p.lineTo(c.x, c.y + r * 0.8f)
                    p.lineTo(c.x - r * 0.6f, c.y)
                    p.close()
                    drawPath(p, t.accent, style = stroke)
                }
                drawCircle(t.accent2, radius = r * 0.12f * pu)
            }
            "glitch" -> {
                val j = ((sp / 40f).toInt() % 3 - 1) * r * 0.25f
                for (k in 0 until 4) {
                    val y = c.y - r * 0.75f + k * r * 0.5f
                    val off = if (k % 2 == 0) j else -j
                    drawLine(if (k % 2 == 0) t.accent else t.accent2, Offset(c.x - r * 0.8f + off, y), Offset(c.x + r * 0.8f + off, y), r * 0.2f)
                }
            }
            "gear" -> {
                rotate(sp, pivot = c) {
                    drawCircle(t.accent, radius = r * 0.55f, style = stroke)
                    for (k in 0 until 8) {
                        val a = Math.toRadians(k * 45.0)
                        val x1 = c.x + (r * 0.55f * Math.cos(a)).toFloat()
                        val y1 = c.y + (r * 0.55f * Math.sin(a)).toFloat()
                        val x2 = c.x + (r * 0.9f * Math.cos(a)).toFloat()
                        val y2 = c.y + (r * 0.9f * Math.sin(a)).toFloat()
                        drawLine(t.accent2, Offset(x1, y1), Offset(x2, y2), r * 0.16f)
                    }
                }
            }
            else -> {
                rotate(sp, pivot = c) {
                    drawArc(t.accent, 0f, 100f, false, Offset(c.x - r * 0.9f, c.y - r * 0.9f), Size(r * 1.8f, r * 1.8f), style = stroke)
                    drawArc(t.accent2, 180f, 100f, false, Offset(c.x - r * 0.6f, c.y - r * 0.6f), Size(r * 1.2f, r * 1.2f), style = stroke)
                }
            }
        }
    }
}

// ---------------------------------------------------------------- sounds and haptics (per character)

/**
 * Small feedback when you switch character, a reply arrives, something fails, or a character is summoned.
 * Haptics are on by default and sounds off. Sounds use your own files (assets/sounds/<id>_<event>.ogg) if you add them,
 * otherwise a short tone pattern per character. Never plays over a character who is speaking.
 */
object Feedback {
    private val PATTERNS = mapOf(
        "tick" to longArrayOf(0, 12),
        "soft" to longArrayOf(0, 25),
        "double" to longArrayOf(0, 18, 70, 18),
        "buzz" to longArrayOf(0, 40, 30, 40, 30, 40),
    )

    fun event(ctx: Context, characterId: String, event: String) {
        val app = ctx.applicationContext
        val p = Prefs(app)
        if (!p.hapticsOn && !p.soundsOn) return
        val t = Themes.tokens(app, characterId)
        if (p.hapticsOn && t.haptic != "none") haptic(app, if (event == "error") "buzz" else t.haptic)
        if (p.soundsOn && !Speaker.speaking) sound(app, characterId, t.tone, event)
    }

    private fun haptic(ctx: Context, pattern: String) {
        try {
            val v = ctx.getSystemService(Vibrator::class.java) ?: return
            if (!v.hasVibrator()) return
            val w = PATTERNS[pattern] ?: return
            v.vibrate(VibrationEffect.createWaveform(w, -1))
        } catch (_: Exception) { }
    }

    private fun sound(ctx: Context, id: String, tone: String, event: String) {
        Thread {
            try {
                val f = File(ctx.cacheDir, "snd_${id}_$event.ogg")
                if (!f.exists()) ctx.assets.open("sounds/${id}_$event.ogg").use { i -> f.outputStream().use { o -> i.copyTo(o) } }
                val mp = MediaPlayer()
                mp.setDataSource(f.absolutePath)
                mp.setOnCompletionListener { it.release() }
                mp.prepare()
                mp.start()
            } catch (_: Exception) {
                tones(tone, event)
            }
        }.start()
    }

    private fun tones(tone: String, event: String) {
        try {
            val seq: List<Pair<Int, Int>> = if (event == "error") {
                listOf(ToneGenerator.TONE_PROP_NACK to 120)
            } else when (tone) {
                "ping" -> listOf(ToneGenerator.TONE_PROP_BEEP2 to 70)
                "click" -> listOf(ToneGenerator.TONE_PROP_BEEP to 40)
                "soft" -> listOf(ToneGenerator.TONE_PROP_PROMPT to 90)
                "glitch" -> listOf(ToneGenerator.TONE_PROP_NACK to 50, ToneGenerator.TONE_PROP_BEEP to 50)
                "beeps" -> listOf(ToneGenerator.TONE_PROP_BEEP to 60, ToneGenerator.TONE_PROP_BEEP2 to 60)
                else -> listOf(ToneGenerator.TONE_PROP_ACK to 120)
            }
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 35)
            for ((type, ms) in seq) {
                tg.startTone(type, ms)
                Thread.sleep(ms + 50L)
            }
            tg.release()
        } catch (_: Exception) { }
    }
}
