package com.stark.family

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.Build
import android.os.PowerManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay

/** The three looks of every character (PDF section 16). */
enum class LookMode(val key: String, val label: String) {
    STYLIZED("stylized", "स्टाइलिश"),
    HOLOGRAM("hologram", "होलोग्राम"),
    REALISTIC("realistic", "रियल 3D");

    companion object {
        fun of(k: String?): LookMode = values().firstOrNull { it.key == k } ?: STYLIZED
    }
}

/** Where an avatar is shown: MAIN = the one you are looking at, LIST = many small ones, BUBBLE = the always-on floating icon. */
enum class Spot { MAIN, LIST, BUBBLE }

/** What the auto-quality brain decided for one avatar right now. */
class LookDecision(
    val requested: LookMode,
    val mode: LookMode,
    val fps: Int,
    val reason: String,
    val tier: Int,
    val lod: Int,
)

class PowerInfo(val pct: Int, val charging: Boolean, val saver: Boolean, val hot: Boolean)

/**
 * Chooses how each character is drawn: your choice (global + per character), then auto-quality may lower it
 * (weak phone, battery saver, low battery, hot phone, or the phone being too slow while drawing).
 */
object Looks {
    /** Bumped whenever a look setting changes, so every avatar re-reads its decision. */
    var rev by mutableIntStateOf(0)
        private set

    /** Last frame rate measured on a MAIN avatar (for the settings screen). */
    var fpsNow by mutableFloatStateOf(0f)

    /** What the shader layer is doing (AGSL, or the plain canvas fallback). Shown in settings. */
    var shaderNote by mutableStateOf("")

    /** If a shader could not be set up on this phone, the reason (plain field, never read during drawing). */
    @Volatile var shaderErr: String = ""

    /** Why the app lowered the look by itself while running ("" = it did not). */
    var demoteNote by mutableStateOf("")
        private set

    @Volatile private var demoted: LookMode? = null
    private var badWindows = 0
    private var tierCache = -1

    /** Jarvis, Ultron and Vision start as holograms (they are the three the PDF names); the rest follow the global look. */
    private val HOLO_DEFAULT = setOf("jarvis", "ultron", "vision")

    /** M22i: Edith and Friday have your own face models, so they start in the realistic look (change it per character in 🎨 any time). */
    private val REAL_DEFAULT = setOf("edith", "friday")

    fun bump() {
        rev++
    }

    /** 0 = weak, 1 = medium, 2 = strong. A rough guess from RAM, cores and Android version (the runtime fps check corrects it). */
    fun tier(ctx: Context): Int {
        if (tierCache >= 0) return tierCache
        var t = 1
        try {
            val am = ctx.getSystemService(ActivityManager::class.java)
            val mem = am.memoryClass
            val cores = Runtime.getRuntime().availableProcessors()
            t = when {
                am.isLowRamDevice || mem < 128 -> 0
                mem >= 192 && cores >= 8 && Build.VERSION.SDK_INT >= 30 -> 2
                else -> 1
            }
        } catch (_: Exception) { }
        tierCache = t
        return t
    }

    fun tierLabel(t: Int): String = when (t) {
        0 -> "कमज़ोर"
        1 -> "मध्यम"
        else -> "मज़बूत"
    }

    fun power(ctx: Context): PowerInfo {
        var pct = 100
        var chg = false
        var saver = false
        var hot = false
        try {
            val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
            if (i != null) {
                val lvl = i.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                val sc = i.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
                if (lvl >= 0 && sc > 0) pct = lvl * 100 / sc
                chg = i.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) != 0
            }
            val pm = ctx.getSystemService(PowerManager::class.java)
            saver = pm.isPowerSaveMode
            if (Build.VERSION.SDK_INT >= 29) hot = pm.currentThermalStatus >= PowerManager.THERMAL_STATUS_SEVERE
        } catch (_: Exception) { }
        return PowerInfo(pct, chg, saver, hot)
    }

    /** The look you asked for this character (before auto-quality). */
    fun requested(ctx: Context, id: String): LookMode {
        val p = Prefs(ctx.applicationContext)
        val o = p.lookOverride(id)
        return when {
            o == "global" -> LookMode.of(p.lookMode)
            o.isNotBlank() -> LookMode.of(o)
            id in HOLO_DEFAULT -> LookMode.HOLOGRAM
            id in REAL_DEFAULT -> LookMode.REALISTIC
            else -> LookMode.of(p.lookMode)
        }
    }

    private fun lodFor(tr: Int, pw: PowerInfo): Int = if (tr >= 2 && (pw.charging || pw.pct >= 50)) 1 else 0

    fun decide(ctx: Context, id: String, spot: Spot, sizeDp: Float, force: LookMode? = null): LookDecision {
        val app = ctx.applicationContext
        val p = Prefs(app)
        val pw = power(app)
        val tr = tier(app)
        val lowBat = !pw.charging && pw.pct < 30
        var fps = if (p.fpsCap > 0) p.fpsCap else if (lowBat) 20 else 30
        if (spot == Spot.LIST) fps = minOf(fps, 12)
        if (force != null) {
            return LookDecision(force, force, if (p.fpsCap > 0) p.fpsCap else 30, "आज़माइश (ऑटो-क्वालिटी लागू नहीं)", tr, lodFor(tr, pw))
        }
        val want = requested(app, id)
        var mode = want
        var why = ""
        fun cap(to: LookMode, r: String) {
            if (mode.ordinal > to.ordinal) {
                mode = to
                if (why.isEmpty()) why = r
            }
        }
        if (spot == Spot.BUBBLE) cap(LookMode.STYLIZED, "बबल हमेशा हल्का रहता है")
        if (sizeDp < 30f) cap(LookMode.STYLIZED, "बहुत छोटा आकार")
        else if (sizeDp < 56f) cap(LookMode.HOLOGRAM, "छोटे आकार में 3D दिखता नहीं")
        if (spot == Spot.LIST) cap(LookMode.HOLOGRAM, "सूची में हल्का रूप")
        if (p.autoQuality) {
            if (tr == 0) cap(LookMode.STYLIZED, "कमज़ोर फ़ोन")
            if (pw.saver) cap(LookMode.STYLIZED, "बैटरी सेवर चालू")
            if (!pw.charging && pw.pct < 15) cap(LookMode.STYLIZED, "बैटरी ${pw.pct}%")
            if (pw.hot) cap(LookMode.STYLIZED, "फ़ोन बहुत गरम")
            if (lowBat) cap(LookMode.HOLOGRAM, "बैटरी ${pw.pct}%")
            if (tr == 1) cap(LookMode.HOLOGRAM, "मध्यम फ़ोन पर 3D भारी")
            val d = demoted
            if (d != null) cap(d, "फ़ोन धीमा चल रहा था")
        }
        return LookDecision(want, mode, fps, why, tr, lodFor(tr, pw))
    }

    /** Called every 2 seconds by a MAIN avatar: [achieved] = frames actually drawn per second, [cap] = what we asked for. */
    fun reportFps(mode: LookMode, achieved: Float, cap: Int) {
        fpsNow = achieved
        if (mode == LookMode.STYLIZED) return
        if (!Prefs(appCtx ?: return).autoQuality) return
        if (achieved >= cap * 0.7f) {
            badWindows = 0
            return
        }
        badWindows++
        if (badWindows >= 2) {
            badWindows = 0
            val to = if (mode == LookMode.REALISTIC) LookMode.HOLOGRAM else LookMode.STYLIZED
            demoted = to
            demoteNote = "फ़ोन ${"%.0f".format(achieved)} fps ही खींच पाया (चाहिए ${cap}), इसलिए ${to.label} पर उतर आया"
            rev++
        }
    }

    @Volatile private var appCtx: Context? = null

    fun init(ctx: Context) {
        appCtx = ctx.applicationContext
    }

    fun resetDemotion() {
        demoted = null
        badWindows = 0
        demoteNote = ""
        rev++
    }

    /** Overlay shortcut: next look for this one character (stylized, hologram, realistic, stylized...). */
    fun cycle(ctx: Context, id: String): String {
        val p = Prefs(ctx.applicationContext)
        val next = when (requested(ctx, id)) {
            LookMode.STYLIZED -> LookMode.HOLOGRAM
            LookMode.HOLOGRAM -> LookMode.REALISTIC
            LookMode.REALISTIC -> LookMode.STYLIZED
        }
        p.setLookOverride(id, next.key)
        resetDemotion()
        return next.label
    }
}

/**
 * The look decision for one avatar, re-checked every 10 seconds (battery and heat change) and whenever a setting changes.
 * [sizeDp] is how big the avatar is drawn: tiny sizes never get the heavy looks.
 */
@Composable
fun rememberLook(id: String, spot: Spot, sizeDp: Float, force: LookMode? = null): LookDecision {
    val ctx = LocalContext.current
    Looks.init(ctx)
    val rev = Looks.rev
    val tick by produceState(0) {
        while (true) {
            delay(10_000)
            value = value + 1
        }
    }
    return remember(id, spot, sizeDp, force, rev, tick) { Looks.decide(ctx, id, spot, sizeDp, force) }
}
