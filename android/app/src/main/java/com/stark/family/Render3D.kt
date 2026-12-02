package com.stark.family

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A small software 3D renderer on a normal Compose canvas (no extra libraries, so it cannot break the build or bloat the APK):
 * per-frame part animation, perspective, back-face culling, lighting (diffuse + shine + coloured rim), depth sorting.
 * Meant for light models (a few hundred to a few thousand triangles); heavy models need a GPU engine such as Filament.
 */
class Renderer(val model: Model) {
    private val parts = model.parts
    private val n = parts.size
    private val wr = FloatArray(n * 9)
    private val wt = FloatArray(n * 3)
    private val fr = FloatArray(n * 9)
    private val ft = FloatArray(n * 3)
    private val vx: Array<FloatArray> = Array(n) { FloatArray(parts[it].pos.size) }
    private val sp: Array<FloatArray> = Array(n) { FloatArray(parts[it].pos.size / 3 * 2) }
    private val keys: LongArray
    private val tp: IntArray
    private val ti: IntArray
    private val tc: IntArray
    private val path = Path()
    private val lr = FloatArray(9)
    private val lt = FloatArray(3)
    private val gr = FloatArray(9)
    private val ra = FloatArray(9)
    private val rb = FloatArray(9)
    private val camD = 3.4f
    private val lx: Float
    private val ly: Float
    private val lz: Float

    init {
        var total = 0
        for (p in parts) total += p.idx.size / 3
        keys = LongArray(total)
        tp = IntArray(total)
        ti = IntArray(total)
        tc = IntArray(total)
        val l = sqrt(0.4f * 0.4f + 0.6f * 0.6f + 0.7f * 0.7f)
        lx = -0.4f / l
        ly = 0.6f / l
        lz = 0.7f / l
    }

    private fun setRot(out: FloatArray, axis: Int, a: Float) {
        val c = cos(a)
        val s = sin(a)
        when (axis) {
            0 -> {
                out[0] = 1f; out[1] = 0f; out[2] = 0f
                out[3] = 0f; out[4] = c; out[5] = -s
                out[6] = 0f; out[7] = s; out[8] = c
            }
            1 -> {
                out[0] = c; out[1] = 0f; out[2] = s
                out[3] = 0f; out[4] = 1f; out[5] = 0f
                out[6] = -s; out[7] = 0f; out[8] = c
            }
            else -> {
                out[0] = c; out[1] = -s; out[2] = 0f
                out[3] = s; out[4] = c; out[5] = 0f
                out[6] = 0f; out[7] = 0f; out[8] = 1f
            }
        }
    }

    private fun setIdent(out: FloatArray) {
        for (i in 0 until 9) out[i] = 0f
        out[0] = 1f
        out[4] = 1f
        out[8] = 1f
    }

    /** out = a * b (3x3, row-major), writing at offset [o] of [out]. */
    private fun mul3(a: FloatArray, ao: Int, b: FloatArray, bo: Int, out: FloatArray, o: Int) {
        for (r in 0 until 3) {
            for (c in 0 until 3) {
                out[o + r * 3 + c] = a[ao + r * 3] * b[bo + c] + a[ao + r * 3 + 1] * b[bo + 3 + c] + a[ao + r * 3 + 2] * b[bo + 6 + c]
            }
        }
    }

    fun draw(ds: DrawScope, t: Float, level: Float, active: Boolean, accent: Color, still: Boolean) {
        if (n == 0) return
        val w = ds.size.width
        val h = ds.size.height
        val unit = min(w, h)
        val cxp = w / 2f
        val cyp = h / 2f
        val focal = 0.46f * unit * camD
        val spinBoost = if (active) 2f else 1f
        val swayBoost = if (active) 1.5f else 1f

        // 1. the motion of every part (parents come before children)
        for (i in 0 until n) {
            val p = parts[i]
            setIdent(lr)
            lt[0] = 0f
            lt[1] = 0f
            lt[2] = 0f
            when (p.anim) {
                A_SPIN, A_SWAY -> {
                    val ang = if (p.anim == A_SPIN) t * p.rate * spinBoost else sin(t * p.rate + p.phase) * p.amp * swayBoost
                    setRot(lr, p.axis, ang)
                    lt[0] = p.px - (lr[0] * p.px + lr[1] * p.py + lr[2] * p.pz)
                    lt[1] = p.py - (lr[3] * p.px + lr[4] * p.py + lr[5] * p.pz)
                    lt[2] = p.pz - (lr[6] * p.px + lr[7] * p.py + lr[8] * p.pz)
                }
                A_JAW -> lt[1] = -level * p.amp
                A_FLOAT -> lt[1] = sin(t * p.rate + p.phase) * p.amp
                A_SLIDE -> lt[p.axis.coerceIn(0, 2)] = sin(t * p.rate + p.phase) * p.amp
                else -> { }
            }
            val par = p.parent
            if (par in 0 until i) {
                mul3(wr, par * 9, lr, 0, wr, i * 9)
                for (r in 0 until 3) {
                    wt[i * 3 + r] = wr[par * 9 + r * 3] * lt[0] + wr[par * 9 + r * 3 + 1] * lt[1] + wr[par * 9 + r * 3 + 2] * lt[2] + wt[par * 3 + r]
                }
            } else {
                for (k in 0 until 9) wr[i * 9 + k] = lr[k]
                for (k in 0 until 3) wt[i * 3 + k] = lt[k]
            }
        }

        // 2. the pose of the whole figure: a slow turn to both sides, a little nod, breathing
        val yaw = if (still) 0.4f else sin(t * 0.55f) * 0.55f
        val pitch = if (still) 0.06f else 0.07f + sin(t * 0.4f) * 0.03f
        val bob = if (still) 0f else sin(t * 1.6f) * 0.02f + level * 0.02f
        val scl = 1f + level * 0.025f
        setRot(ra, 1, yaw)
        setRot(rb, 0, pitch)
        mul3(rb, 0, ra, 0, gr, 0)
        for (i in 0 until n) {
            mul3(gr, 0, wr, i * 9, fr, i * 9)
            for (r in 0 until 3) {
                ft[i * 3 + r] = gr[r * 3] * wt[i * 3] + gr[r * 3 + 1] * wt[i * 3 + 1] + gr[r * 3 + 2] * wt[i * 3 + 2]
            }
            ft[i * 3 + 1] += bob
        }

        // 3. every vertex: rotate, then project to the screen
        for (pi in 0 until n) {
            val p = parts[pi]
            val src = p.pos
            val dst = vx[pi]
            val scr = sp[pi]
            val o = pi * 9
            val ot = pi * 3
            val nv = src.size / 3
            for (v in 0 until nv) {
                val x = src[v * 3]
                val y = src[v * 3 + 1]
                val z = src[v * 3 + 2]
                val xx = (fr[o] * x + fr[o + 1] * y + fr[o + 2] * z + ft[ot]) * scl
                val yy = (fr[o + 3] * x + fr[o + 4] * y + fr[o + 5] * z + ft[ot + 1]) * scl
                val zz = (fr[o + 6] * x + fr[o + 7] * y + fr[o + 8] * z + ft[ot + 2]) * scl
                dst[v * 3] = xx
                dst[v * 3 + 1] = yy
                dst[v * 3 + 2] = zz
                val d = camD - zz
                val k = focal / (if (d < 0.2f) 0.2f else d)
                scr[v * 2] = cxp + xx * k
                scr[v * 2 + 1] = cyp - yy * k
            }
        }

        // 4. every triangle: cull, light, remember with its depth
        val ar = accent.red
        val ag = accent.green
        val ab = accent.blue
        var cnt = 0
        for (pi in 0 until n) {
            val p = parts[pi]
            val a = vx[pi]
            val ix = p.idx
            val tn = ix.size / 3
            for (k in 0 until tn) {
                val t3 = k * 3
                val i0 = ix[t3] * 3
                val i1 = ix[t3 + 1] * 3
                val i2 = ix[t3 + 2] * 3
                val x0 = a[i0]
                val y0 = a[i0 + 1]
                val z0 = a[i0 + 2]
                val ux = a[i1] - x0
                val uy = a[i1 + 1] - y0
                val uz = a[i1 + 2] - z0
                val wx = a[i2] - x0
                val wy = a[i2 + 1] - y0
                val wz = a[i2 + 2] - z0
                var nx = uy * wz - uz * wy
                var ny = uz * wx - ux * wz
                var nz = ux * wy - uy * wx
                val len = sqrt(nx * nx + ny * ny + nz * nz)
                if (len < 1e-9f) continue
                nx /= len
                ny /= len
                nz /= len
                val mx = (x0 + a[i1] + a[i2]) / 3f
                val my = (y0 + a[i1 + 1] + a[i2 + 1]) / 3f
                val mz = (z0 + a[i1 + 2] + a[i2 + 2]) / 3f
                var vxx = -mx
                var vyy = -my
                var vzz = camD - mz
                val vl = sqrt(vxx * vxx + vyy * vyy + vzz * vzz)
                vxx /= vl
                vyy /= vl
                vzz /= vl
                var facing = nx * vxx + ny * vyy + nz * vzz
                if (facing <= 0f) {
                    if (p.cull) continue
                    nx = -nx
                    ny = -ny
                    nz = -nz
                    facing = -facing
                }
                var r: Float
                var g: Float
                var b: Float
                if (p.emissive) {
                    r = p.cr + 0.15f
                    g = p.cg + 0.15f
                    b = p.cb + 0.15f
                } else {
                    val diff = max(0f, nx * lx + ny * ly + nz * lz)
                    var hx = lx + vxx
                    var hy = ly + vyy
                    var hz = lz + vzz
                    val hl = sqrt(hx * hx + hy * hy + hz * hz)
                    if (hl > 1e-6f) {
                        hx /= hl
                        hy /= hl
                        hz /= hl
                    }
                    val nh = max(0f, nx * hx + ny * hy + nz * hz)
                    val spec = p.spec * nh.pow(p.shine)
                    val rim0 = 1f - facing
                    val rim = rim0 * rim0 * 0.35f
                    val lit = 0.22f + 0.85f * diff
                    r = p.cr * lit + spec + rim * ar
                    g = p.cg * lit + spec + rim * ag
                    b = p.cb * lit + spec + rim * ab
                }
                val ri = (min(1f, max(0f, r)) * 255f).toInt()
                val gi = (min(1f, max(0f, g)) * 255f).toInt()
                val bi = (min(1f, max(0f, b)) * 255f).toInt()
                val depth = camD - mz
                keys[cnt] = (java.lang.Float.floatToRawIntBits(depth).toLong() shl 32) or cnt.toLong()
                tp[cnt] = pi
                ti[cnt] = t3
                tc[cnt] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
                cnt++
            }
        }

        // 5. far to near
        java.util.Arrays.sort(keys, 0, cnt)
        var q = cnt - 1
        while (q >= 0) {
            val slot = (keys[q] and 0xFFFFFFFFL).toInt()
            val s = sp[tp[slot]]
            val ix = parts[tp[slot]].idx
            val t3 = ti[slot]
            val i0 = ix[t3] * 2
            val i1 = ix[t3 + 1] * 2
            val i2 = ix[t3 + 2] * 2
            var x0 = s[i0]
            var y0 = s[i0 + 1]
            var x1 = s[i1]
            var y1 = s[i1 + 1]
            var x2 = s[i2]
            var y2 = s[i2 + 1]
            // grow each triangle by well under a pixel so neighbours overlap and no thin seams show between them
            val gx = (x0 + x1 + x2) / 3f
            val gy = (y0 + y1 + y2) / 3f
            val rad = (abs(x0 - gx) + abs(y0 - gy) + abs(x1 - gx) + abs(y1 - gy) + abs(x2 - gx) + abs(y2 - gy)) / 3f
            val kk = 1f + 0.8f / max(rad, 1f)
            x0 = gx + (x0 - gx) * kk
            y0 = gy + (y0 - gy) * kk
            x1 = gx + (x1 - gx) * kk
            y1 = gy + (y1 - gy) * kk
            x2 = gx + (x2 - gx) * kk
            y2 = gy + (y2 - gy) * kk
            path.reset()
            path.moveTo(x0, y0)
            path.lineTo(x1, y1)
            path.lineTo(x2, y2)
            path.close()
            ds.drawPath(path, Color(tc[slot]))
            q--
        }

        // 6. small glowing parts (eyes, Mind Stone, core) get a soft halo
        for (pi in 0 until n) {
            val p = parts[pi]
            if (!p.emissive || p.br > 0.3f) continue
            val o = pi * 9
            val ot = pi * 3
            val xx = (fr[o] * p.cx + fr[o + 1] * p.cy + fr[o + 2] * p.cz + ft[ot]) * scl
            val yy = (fr[o + 3] * p.cx + fr[o + 4] * p.cy + fr[o + 5] * p.cz + ft[ot + 1]) * scl
            val zz = (fr[o + 6] * p.cx + fr[o + 7] * p.cy + fr[o + 8] * p.cz + ft[ot + 2]) * scl
            val d = max(camD - zz, 0.2f)
            val k = focal / d
            val c = Offset(cxp + xx * k, cyp - yy * k)
            val rr = p.br * k
            val col = Color(p.cr, p.cg, p.cb)
            ds.drawCircle(col.copy(alpha = 0.12f), rr * 3.2f, c)
            ds.drawCircle(col.copy(alpha = 0.24f), rr * 2.0f, c)
        }
    }
}

/** A character as a lit 3D model: your .glb if there is one (and it is light enough), else the built-in one. */
@Composable
fun RealAvatar(c: Character, avatarSize: Dp, active: Boolean, fps: Int, lod: Int, report: Boolean, speed: Float = 1f) {
    val ctx = LocalContext.current
    val still = LocalStarkTheme.current.reduceMotion
    val frame = rememberLookFrame(fps, !still, LookMode.REALISTIC, report, speed)
    val rev = Looks.rev
    val renderer = remember(c.id, lod, rev) { Renderer(ModelLib.get(ctx, c, lod)) }
    Canvas(Modifier.size(avatarSize)) {
        renderer.draw(this, frame.t.floatValue, frame.level.floatValue, active, c.accent, still)
    }
}
