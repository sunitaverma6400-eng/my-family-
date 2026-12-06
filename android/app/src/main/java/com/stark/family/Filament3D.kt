package com.stark.family

import android.content.Context
import android.view.Choreographer
import android.view.Surface
import android.view.SurfaceView
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.google.android.filament.EntityManager
import com.google.android.filament.Filament
import com.google.android.filament.IndirectLight
import com.google.android.filament.LightManager
import com.google.android.filament.SwapChain
import com.google.android.filament.android.UiHelper
import com.google.android.filament.gltfio.AssetLoader
import com.google.android.filament.gltfio.FilamentAsset
import com.google.android.filament.gltfio.Gltfio
import com.google.android.filament.gltfio.ResourceLoader
import com.google.android.filament.gltfio.UbershaderProvider
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import com.google.android.filament.Camera as FCamera
import com.google.android.filament.Engine as FEngine
import com.google.android.filament.Renderer as FRenderer
import com.google.android.filament.Scene as FScene
import com.google.android.filament.View as FView
import com.google.android.filament.Viewport as FViewport

/**
 * M22: the GPU engine for the "रियल 3D" look. Your own `.glb` (assets/models/<id>.glb) is drawn with Google's Filament
 * (PBR lighting, textures, transparent background). Anything that goes wrong (no model, a phone that cannot start Filament,
 * a bad file) falls back to the built-in software 3D, so the app never loses its avatar.
 *
 * Crash guard: before Filament starts, a flag is written; once 10 frames were drawn it is cleared. If the app died inside
 * Filament (a native crash), the flag is still set on the next start and Filament stays OFF until it is reset on the Command Center.
 */
object FilamentGate {
    private const val SP = "filament_gate"
    private val failed = HashMap<String, String>()

    /** What the Command Center shows: why Filament is on / off. */
    @Volatile var note: String = ""

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences(SP, Context.MODE_PRIVATE)

    fun hasModel(ctx: Context, id: String): Boolean = try {
        ctx.assets.list("models")?.contains("$id.glb") == true
    } catch (_: Exception) {
        false
    }

    fun userOn(ctx: Context): Boolean = sp(ctx).getBoolean("on", true)

    fun setUserOn(ctx: Context, v: Boolean) {
        sp(ctx).edit().putBoolean("on", v).apply()
        Looks.bump()
    }

    fun guarded(ctx: Context): Boolean = sp(ctx).getBoolean("guard", false)

    /** Turn Filament back on after a native crash (the Command Center button). */
    fun reset(ctx: Context) {
        sp(ctx).edit().putBoolean("guard", false).apply()
        failed.clear()
        Looks.bump()
    }

    fun markStart(ctx: Context) {
        sp(ctx).edit().putBoolean("guard", true).commit()
    }

    fun markHealthy(ctx: Context) {
        sp(ctx).edit().putBoolean("guard", false).apply()
    }

    fun fail(id: String, why: String) {
        failed[id] = why
        note = "$id: $why"
    }

    fun failed(id: String): Boolean = failed.containsKey(id)

    fun canUse(ctx: Context, id: String, tier: Int): Boolean {
        if (tier < 1) return false
        if (!userOn(ctx)) return false
        if (guarded(ctx)) return false
        if (failed.containsKey(id)) return false
        return hasModel(ctx, id)
    }

    /** One line for the status strip. */
    fun status(ctx: Context): String = when {
        !userOn(ctx) -> "🧊 Filament बंद (आपने बंद किया)"
        guarded(ctx) -> "🧊 Filament रुका (पिछली बार ऐप यहीं अटका)"
        note.isNotBlank() -> "🧊 Filament: $note"
        else -> "🧊 Filament तैयार (मॉडल हों तो रियल 3D)"
    }
}

/** One Filament engine + scene + one glTF model, living as long as its Compose composable. */
/**
 * M22h: portrait framing so the FACE fills the avatar (a whole body in a small circle shows only a dot).
 * Values are in the model's own units (what the engine reports for its bounding box): centre x (null = bbox centre), centre y, visible half-height.
 */
private data class Focus(val x: Float?, val y: Float, val h: Float)
private val FOCUS = mapOf(
    "edith" to Focus(null, 1.66f, 0.26f),
    "friday" to Focus(0f, 1.85f, 1.7f),
)

class FilamentRig(
    private val ctx: Context,
    private val sv: SurfaceView,
    private val modelAsset: String,
    private val accent: Int,
) {
    private var engine: FEngine? = null
    private var renderer: FRenderer? = null
    private var scene: FScene? = null
    private var view: FView? = null
    private var camera: FCamera? = null
    private var camEntity = 0
    private var swapChain: SwapChain? = null
    private var ui: UiHelper? = null
    private var provider: UbershaderProvider? = null
    private var loader: AssetLoader? = null
    private var resLoader: ResourceLoader? = null
    private var asset: FilamentAsset? = null
    private var ibl: IndirectLight? = null
    private val lights = ArrayList<Int>()

    private var cx = 0f
    private var cy = 0f
    private var cz = 0f
    private var fit = 1f

    private val choreo = Choreographer.getInstance()
    private var running = false
    private var lastNs = 0L
    private var firstNs = 0L
    private var drew = 0

    @Volatile var level = 0f
    @Volatile var speed = 1f
    @Volatile var stepNs = 33_000_000L
    @Volatile var still = false
    @Volatile var talking = false   // M22f: the character is speaking (voice) -> "Talk" animation
    @Volatile var working = false   // M22f: the character is busy (thinking/working) -> "Work" animation

    // M22f: animations baked into the .glb by name ("Idle" / "Talk" / "Work"). A model without them simply does not animate.
    private var animator: com.google.android.filament.gltfio.Animator? = null
    private val animIdx = intArrayOf(-1, -1, -1)
    private var talkHold = 0f
    private var lastT = 0f

    /** null = the engine started and the model loaded; otherwise the reason it did not (the caller falls back). */
    fun start(): String? {
        try {
            Filament.init()
            Gltfio.init()
            val e = FEngine.create()
            engine = e
            val r = e.createRenderer()
            renderer = r
            val sc = e.createScene()
            scene = sc
            val v = e.createView()
            view = v
            camEntity = EntityManager.get().create()
            val cam = e.createCamera(camEntity)
            camera = cam
            v.scene = sc
            v.camera = cam
            v.blendMode = FView.BlendMode.TRANSLUCENT
            v.antiAliasing = FView.AntiAliasing.FXAA
            r.clearOptions = FRenderer.ClearOptions().apply { clear = true }
            cam.lookAt(0.0, 0.1, 3.4, 0.0, 0.0, 0.0, 0.0, 1.0, 0.0)

            // lights: a warm key light from the front, a rim light in the character's own colour, and a soft ambient
            val ar = android.graphics.Color.red(accent) / 255f
            val ag = android.graphics.Color.green(accent) / 255f
            val ab = android.graphics.Color.blue(accent) / 255f
            val key = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL).color(1f, 0.97f, 0.92f).intensity(90_000f)
                .direction(-0.3f, -0.5f, -1f).castShadows(false).build(e, key)
            sc.addEntity(key)
            lights.add(key)
            val rim = EntityManager.get().create()
            LightManager.Builder(LightManager.Type.DIRECTIONAL).color(ar, ag, ab).intensity(70_000f)
                .direction(0.8f, -0.1f, 0.6f).castShadows(false).build(e, rim)
            sc.addEntity(rim)
            lights.add(rim)
            val il = IndirectLight.Builder().irradiance(1, floatArrayOf(0.5f, 0.5f, 0.56f)).intensity(25_000f).build(e)
            ibl = il
            sc.indirectLight = il

            // the model
            val bytes = ctx.assets.open(modelAsset).use { it.readBytes() }
            val buf = ByteBuffer.allocateDirect(bytes.size)
            buf.put(bytes)
            buf.rewind()
            val pv = UbershaderProvider(e)
            provider = pv
            val al = AssetLoader(e, pv, EntityManager.get())
            loader = al
            val a = al.createAsset(buf) ?: return "मॉडल पढ़ा नहीं जा सका (.glb ख़राब?)"
            asset = a
            val rl = ResourceLoader(e)
            resLoader = rl
            rl.loadResources(a)
            try {
                // if this line fails to compile on your Filament version, use `a.animator` instead of `a.instance.animator`
                val an = a.instance.animator
                if (an.animationCount > 0) {
                    animator = an
                    for (i in 0 until an.animationCount) when (an.getAnimationName(i)) {
                        "Idle" -> animIdx[0] = i
                        "Talk" -> animIdx[1] = i
                        "Work" -> animIdx[2] = i
                    }
                    if (animIdx[0] < 0) animIdx[0] = 0
                }
            } catch (_: Throwable) {
                animator = null
            }
            a.releaseSourceData()
            sc.addEntities(a.entities)
            val bb = a.boundingBox
            cx = bb.center[0]
            cy = bb.center[1]
            cz = bb.center[2]
            val he = max(bb.halfExtent[0], max(bb.halfExtent[1], bb.halfExtent[2]))
            fit = if (he > 0.0001f) 1f / he else 1f
            FOCUS[modelAsset.substringAfterLast('/').removeSuffix(".glb")]?.let { f ->
                cy = f.y
                f.x?.let { cx = it }
                fit = 1f / f.h
            }

            // surface: transparent, so the screen behind shows through
            val u = UiHelper(UiHelper.ContextErrorPolicy.DONT_CHECK)
            u.isOpaque = false
            u.renderCallback = object : UiHelper.RendererCallback {
                override fun onNativeWindowChanged(surface: Surface) {
                    swapChain?.let { engine?.destroySwapChain(it) }
                    swapChain = engine?.createSwapChain(surface, u.swapChainFlags)
                }

                override fun onDetachedFromSurface() {
                    swapChain?.let {
                        engine?.destroySwapChain(it)
                        engine?.flushAndWait()
                    }
                    swapChain = null
                }

                override fun onResized(width: Int, height: Int) {
                    if (width <= 0 || height <= 0) return
                    view?.viewport = FViewport(0, 0, width, height)
                    camera?.setProjection(32.0, width.toDouble() / height.toDouble(), 0.05, 50.0, FCamera.Fov.VERTICAL)
                }
            }
            ui = u
            u.attachTo(sv)
            return null
        } catch (t: Throwable) {
            return (t.message ?: t.javaClass.simpleName).take(80)
        }
    }

    fun resume() {
        if (running) return
        running = true
        lastNs = 0L
        choreo.postFrameCallback(frame)
    }

    fun pause() {
        running = false
        choreo.removeFrameCallback(frame)
    }

    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            if (!running) return
            choreo.postFrameCallback(this)
            if (still && drew > 0) return  // "reduce motion": one still picture
            if (frameTimeNanos - lastNs < stepNs) return
            lastNs = frameTimeNanos
            val u = ui ?: return
            val sc = swapChain ?: return
            val r = renderer ?: return
            val v = view ?: return
            if (!u.isReadyToRender) return
            if (firstNs == 0L) firstNs = frameTimeNanos
            try {
                placeModel((frameTimeNanos - firstNs) / 1_000_000_000f)
                if (r.beginFrame(sc, frameTimeNanos)) {
                    r.render(v)
                    r.endFrame()
                    drew++
                    if (drew == 10) {
                        FilamentGate.markHealthy(ctx)
                        FilamentGate.note = "चालू ✓"
                    }
                }
            } catch (_: Throwable) {
                // a bad frame is skipped; the guard flag stays set until frames succeed
            }
        }
    }

    /** Sway left and right a little (so the face stays in view), and swell slightly with the voice. */
    private fun placeModel(t: Float) {
        val e = engine ?: return
        val a = asset ?: return
        val an = animator
        if (an != null) {
            val dt = (t - lastT).coerceIn(0f, 0.2f)
            lastT = t
            talkHold = if (talking || level > 0.12f) 0.5f else (talkHold - dt).coerceAtLeast(0f)
            val k = if (talkHold > 0f && animIdx[1] >= 0) 1 else if (working && animIdx[2] >= 0) 2 else 0
            val idx = if (animIdx[k] >= 0) animIdx[k] else animIdx[0]
            if (idx >= 0) {
                try {
                    val dur = an.getAnimationDuration(idx)
                    an.applyAnimation(idx, if (dur > 0.01f) t % dur else 0f)
                    an.updateBoneMatrices()
                } catch (_: Throwable) { }
            }
        }
        val ang = sin(t * 0.5f * speed.coerceIn(0.5f, 1.5f)) * (if (an != null) 0.3f else 0.6f)
        val s = fit * (1f + 0.035f * level.coerceIn(0f, 1f))
        val co = cos(ang)
        val si = sin(ang)
        // column-major: p' = s * Ry(ang) * (p - centre)
        val m = floatArrayOf(
            s * co, 0f, -s * si, 0f,
            0f, s, 0f, 0f,
            s * si, 0f, s * co, 0f,
            -s * (co * cx + si * cz), -s * cy, -s * (-si * cx + co * cz), 1f,
        )
        val tm = e.transformManager
        tm.setTransform(tm.getInstance(a.root), m)
    }

    fun destroy() {
        pause()
        try { ui?.detach() } catch (_: Throwable) { }
        try {
            val e = engine ?: return
            try { e.flushAndWait() } catch (_: Throwable) { }
            val a = asset
            if (a != null) {
                scene?.removeEntities(a.entities)
                loader?.destroyAsset(a)
            }
            for (l in lights) {
                scene?.removeEntity(l)
                e.destroyEntity(l)
                EntityManager.get().destroy(l)
            }
            ibl?.let { e.destroyIndirectLight(it) }
            resLoader?.destroy()
            provider?.destroyMaterials()
            provider?.destroy()
            loader?.destroy()
            view?.let { e.destroyView(it) }
            scene?.let { e.destroyScene(it) }
            renderer?.let { e.destroyRenderer(it) }
            e.destroyCameraComponent(camEntity)
            EntityManager.get().destroy(camEntity)
            e.destroy()
        } catch (_: Throwable) {
        }
        engine = null
        asset = null
    }
}

/**
 * The Filament look of one character: your .glb drawn by the GPU. If it cannot start, it shows the built-in software 3D instead
 * (and remembers why, so it does not try again until the next app start).
 */
@Composable
fun FilamentAvatar(c: Character, avatarSize: Dp, active: Boolean, fps: Int, lod: Int, report: Boolean, speed: Float = 1f) {
    val ctx = LocalContext.current
    val view = LocalView.current
    val still = LocalStarkTheme.current.reduceMotion
    val sv = remember(c.id) { SurfaceView(ctx) }
    val rig = remember(c.id) {
        FilamentGate.markStart(ctx)
        val r = FilamentRig(ctx, sv, "models/${c.id}.glb", c.accent.toArgb())
        val err = r.start()
        if (err != null) {
            FilamentGate.fail(c.id, err)
            FilamentGate.markHealthy(ctx)  // a clean failure is not a crash
            r.destroy()
            null
        } else {
            r
        }
    }
    if (rig == null) {
        RealAvatar(c, avatarSize, active, fps, lod, report, speed)
    } else {
        SideEffect {
            rig.level = Speaker.level
            rig.talking = Speaker.speaking
            rig.working = active && !Speaker.speaking
            rig.speed = speed
            rig.stepNs = 1_000_000_000L / fps.coerceIn(10, 60)
            rig.still = still
        }
        DisposableEffect(rig) {
            val owner = view.findViewTreeLifecycleOwner()
            val obs = LifecycleEventObserver { _, ev ->
                when (ev) {
                    Lifecycle.Event.ON_START -> rig.resume()
                    Lifecycle.Event.ON_STOP -> rig.pause()
                    else -> { }
                }
            }
            owner?.lifecycle?.addObserver(obs)
            rig.resume()
            onDispose {
                owner?.lifecycle?.removeObserver(obs)
                rig.destroy()
            }
        }
        AndroidView(factory = { sv }, modifier = Modifier.size(avatarSize))
    }
}
