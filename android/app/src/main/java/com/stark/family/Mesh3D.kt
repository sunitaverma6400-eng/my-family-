package com.stark.family

import android.content.Context
import androidx.compose.ui.graphics.toArgb
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val PI_F = 3.1415927f

// Motion of a part, applied on top of its parent's motion.
const val A_NONE = 0    // fixed
const val A_SPIN = 1    // turns around [axis] through the pivot, [rate] radians per second
const val A_SWAY = 2    // swings around [axis] through the pivot, +-[amp] radians
const val A_JAW = 3     // drops down by [amp] * voice level (lip-sync)
const val A_FLOAT = 4   // bobs up and down, +-[amp]
const val A_SLIDE = 5   // slides along [axis], +-[amp]

/**
 * One solid piece of a model: triangles + one material + (maybe) a motion.
 * Space: +X right, +Y up, +Z towards the viewer; the character's front faces +Z. Triangles are counter-clockwise from outside.
 */
class Part(
    val pos: FloatArray,
    val idx: IntArray,
    argb: Int,
    val emissive: Boolean,
    val spec: Float,
    val shine: Float,
    val cull: Boolean,
    val anim: Int,
    val axis: Int,
    val rate: Float,
    val amp: Float,
    val px: Float,
    val py: Float,
    val pz: Float,
    val parent: Int,
    val phase: Float,
) {
    val cr: Float = ((argb shr 16) and 0xFF) / 255f
    val cg: Float = ((argb shr 8) and 0xFF) / 255f
    val cb: Float = (argb and 0xFF) / 255f
    var cx = 0f
    var cy = 0f
    var cz = 0f
    var br = 0f

    init {
        val nv = pos.size / 3
        if (nv > 0) {
            var sx = 0f
            var sy = 0f
            var sz = 0f
            for (i in 0 until nv) {
                sx += pos[i * 3]
                sy += pos[i * 3 + 1]
                sz += pos[i * 3 + 2]
            }
            cx = sx / nv
            cy = sy / nv
            cz = sz / nv
            var mr = 0f
            for (i in 0 until nv) {
                val dx = pos[i * 3] - cx
                val dy = pos[i * 3 + 1] - cy
                val dz = pos[i * 3 + 2] - cz
                mr = max(mr, sqrt(dx * dx + dy * dy + dz * dz))
            }
            br = mr
        }
    }
}

class Model(val parts: List<Part>, val source: String, val tris: Int)

/** A growing list of vertices and triangles, with a few shape builders (all counter-clockwise from outside). */
class MeshB {
    private var v = FloatArray(768)
    private var nv = 0
    private var f = IntArray(1536)
    private var nf = 0

    fun count(): Int = nv / 3

    fun vert(x: Float, y: Float, z: Float): Int {
        if (nv + 3 > v.size) v = v.copyOf(v.size * 2)
        v[nv] = x
        v[nv + 1] = y
        v[nv + 2] = z
        nv += 3
        return nv / 3 - 1
    }

    fun tri(a: Int, b: Int, c: Int) {
        if (nf + 3 > f.size) f = f.copyOf(f.size * 2)
        f[nf] = a
        f[nf + 1] = b
        f[nf + 2] = c
        nf += 3
    }

    fun quad(a: Int, b: Int, c: Int, d: Int) {
        tri(a, b, c)
        tri(a, c, d)
    }

    fun pos(): FloatArray = v.copyOf(nv)
    fun idx(): IntArray = f.copyOf(nf)

    fun ellipsoid(cx: Float, cy: Float, cz: Float, rx: Float, ry: Float, rz: Float, lon: Int, lat: Int): MeshB {
        val base = count()
        for (i in 0..lat) {
            val th = PI_F * i / lat
            for (j in 0..lon) {
                val ph = 2f * PI_F * j / lon
                vert(cx + rx * sin(th) * cos(ph), cy + ry * cos(th), cz + rz * sin(th) * sin(ph))
            }
        }
        val w = lon + 1
        for (i in 0 until lat) {
            for (j in 0 until lon) {
                val a = base + i * w + j
                val b = base + (i + 1) * w + j
                val c = base + (i + 1) * w + j + 1
                val d = base + i * w + j + 1
                quad(a, d, c, b)
            }
        }
        return this
    }

    fun box(cx: Float, cy: Float, cz: Float, hx: Float, hy: Float, hz: Float): MeshB {
        val ix = IntArray(8)
        var n = 0
        for (sz in 0..1) {
            for (sy in 0..1) {
                for (sx in 0..1) {
                    ix[n] = vert(cx + (if (sx == 0) -hx else hx), cy + (if (sy == 0) -hy else hy), cz + (if (sz == 0) -hz else hz))
                    n++
                }
            }
        }
        fun g(sx: Int, sy: Int, sz: Int): Int = ix[sx + 2 * sy + 4 * sz]
        quad(g(0, 0, 1), g(1, 0, 1), g(1, 1, 1), g(0, 1, 1))
        quad(g(1, 0, 0), g(0, 0, 0), g(0, 1, 0), g(1, 1, 0))
        quad(g(1, 0, 1), g(1, 0, 0), g(1, 1, 0), g(1, 1, 1))
        quad(g(0, 0, 0), g(0, 0, 1), g(0, 1, 1), g(0, 1, 0))
        quad(g(0, 1, 1), g(1, 1, 1), g(1, 1, 0), g(0, 1, 0))
        quad(g(0, 0, 0), g(1, 0, 0), g(1, 0, 1), g(0, 0, 1))
        return this
    }

    /** An upright cylinder (axis = Y) with end caps. */
    fun cylY(cx: Float, cy: Float, cz: Float, r: Float, hh: Float, seg: Int): MeshB {
        val base = count()
        for (j in 0..seg) {
            val ph = 2f * PI_F * j / seg
            val x = cx + r * cos(ph)
            val z = cz + r * sin(ph)
            vert(x, cy + hh, z)
            vert(x, cy - hh, z)
        }
        for (j in 0 until seg) {
            val t0 = base + 2 * j
            val b0 = t0 + 1
            val t1 = base + 2 * (j + 1)
            val b1 = t1 + 1
            quad(t0, t1, b1, b0)
        }
        val ct = vert(cx, cy + hh, cz)
        val cb = vert(cx, cy - hh, cz)
        for (j in 0 until seg) {
            val t0 = base + 2 * j
            val t1 = base + 2 * (j + 1)
            tri(ct, t1, t0)
            tri(cb, base + 2 * j + 1, base + 2 * (j + 1) + 1)
        }
        return this
    }

    /** A ring (donut). [axis] = which direction the hole looks: 0 = X, 1 = Y, 2 = Z. */
    fun torus(cx: Float, cy: Float, cz: Float, bigR: Float, smallR: Float, maj: Int, mnr: Int, axis: Int): MeshB {
        val base = count()
        for (i in 0..maj) {
            val u = 2f * PI_F * i / maj
            for (j in 0..mnr) {
                val w = 2f * PI_F * j / mnr
                val x = (bigR + smallR * cos(w)) * cos(u)
                val z = (bigR + smallR * cos(w)) * sin(u)
                val y = smallR * sin(w)
                when (axis) {
                    0 -> vert(cx + y, cy - x, cz + z)
                    2 -> vert(cx + x, cy - z, cz + y)
                    else -> vert(cx + x, cy + y, cz + z)
                }
            }
        }
        val w2 = mnr + 1
        for (i in 0 until maj) {
            for (j in 0 until mnr) {
                val a = base + i * w2 + j
                val b = base + (i + 1) * w2 + j
                val c = base + (i + 1) * w2 + j + 1
                val d = base + i * w2 + j + 1
                quad(a, d, c, b)
            }
        }
        return this
    }
}

class ModelB {
    val parts = ArrayList<Part>()

    fun add(
        m: MeshB, col: Long,
        emissive: Boolean = false, spec: Float = 0.3f, shine: Float = 24f, cull: Boolean = true,
        anim: Int = A_NONE, axis: Int = 1, rate: Float = 0f, amp: Float = 0f,
        px: Float = 0f, py: Float = 0f, pz: Float = 0f, parent: Int = -1, phase: Float = 0f,
    ): Int {
        parts.add(Part(m.pos(), m.idx(), col.toInt(), emissive, spec, shine, cull, anim, axis, rate, amp, px, py, pz, parent, phase))
        return parts.size - 1
    }

    fun build(src: String): Model {
        var t = 0
        for (p in parts) t += p.idx.size / 3
        return Model(parts, src, t)
    }
}

// ---------------------------------------------------------------- the built-in (procedural) models: placeholders you can replace with .glb files

object Procedural {
    private fun sg(lod: Int, hi: Int, lo: Int): Int = if (lod == 1) hi else lo

    fun build(c: Character, lod: Int): Model = when (c.id) {
        "vision" -> vision(lod)
        "ultron" -> ultron(lod)
        "jarvis" -> jarvis(c, lod)
        "friday" -> friday(c, lod)
        "edith" -> edith(c, lod)
        "dume" -> arm(c, lod, 1.0f)
        "u" -> arm(c, lod, 0.55f)
        else -> karen(c, lod)
    }

    private fun col(c: androidx.compose.ui.graphics.Color): Long = c.toArgb().toLong()

    private fun vision(lod: Int): Model {
        val b = ModelB()
        val crimson = 0xFFC8324AL
        val dark = 0xFF7A1D2EL
        val green = 0xFF1E6B4AL
        val gold = 0xFFF2C14EL
        // cape (flat, seen from both sides, sways a little)
        val cape = MeshB()
        val a0 = cape.vert(-0.42f, 0.0f, -0.24f)
        val a1 = cape.vert(0.42f, 0.0f, -0.24f)
        val a2 = cape.vert(0.62f, -1.0f, -0.46f)
        val a3 = cape.vert(-0.62f, -1.0f, -0.46f)
        cape.quad(a0, a3, a2, a1)
        b.add(cape, gold, spec = 0.4f, cull = false, anim = A_SWAY, axis = 0, rate = 1.3f, amp = 0.07f, pz = -0.24f)
        // body
        b.add(MeshB().box(0f, -0.5f, 0f, 0.38f, 0.5f, 0.2f), green, spec = 0.5f, shine = 30f)
        b.add(MeshB().box(0f, -0.2f, 0.2f, 0.14f, 0.05f, 0.012f), gold, spec = 0.7f, shine = 50f)
        b.add(MeshB().ellipsoid(-0.44f, -0.02f, 0f, 0.14f, 0.14f, 0.14f, sg(lod, 12, 8), sg(lod, 8, 6)), green, spec = 0.5f)
        b.add(MeshB().ellipsoid(0.44f, -0.02f, 0f, 0.14f, 0.14f, 0.14f, sg(lod, 12, 8), sg(lod, 8, 6)), green, spec = 0.5f)
        b.add(MeshB().cylY(-0.5f, -0.46f, 0f, 0.09f, 0.4f, sg(lod, 10, 7)), green, spec = 0.4f)
        b.add(MeshB().cylY(0.5f, -0.46f, 0f, 0.09f, 0.4f, sg(lod, 10, 7)), green, spec = 0.4f)
        b.add(MeshB().cylY(0f, 0.14f, 0f, 0.1f, 0.12f, sg(lod, 10, 7)), dark)
        // head, nodding a little; Mind Stone, eyes and jaw ride on it
        val head = b.add(
            MeshB().ellipsoid(0f, 0.6f, 0f, 0.3f, 0.4f, 0.28f, sg(lod, 16, 10), sg(lod, 11, 7)), crimson,
            spec = 0.55f, shine = 40f, anim = A_SWAY, axis = 0, rate = 0.9f, amp = 0.05f, py = 0.2f,
        )
        b.add(MeshB().ellipsoid(0f, 0.8f, 0.26f, 0.065f, 0.065f, 0.05f, 8, 6), gold, emissive = true, parent = head)
        b.add(MeshB().ellipsoid(-0.11f, 0.58f, 0.265f, 0.055f, 0.03f, 0.03f, 8, 5), 0xFF2A0A10L, spec = 0.8f, parent = head)
        b.add(MeshB().ellipsoid(0.11f, 0.58f, 0.265f, 0.055f, 0.03f, 0.03f, 8, 5), 0xFF2A0A10L, spec = 0.8f, parent = head)
        b.add(MeshB().ellipsoid(0f, 0.3f, 0.12f, 0.15f, 0.08f, 0.13f, sg(lod, 12, 8), sg(lod, 6, 4)), dark, anim = A_JAW, amp = 0.07f, parent = head)
        return b.build("procedural")
    }

    private fun ultron(lod: Int): Model {
        val b = ModelB()
        val metal = 0xFF8D959EL
        val plate = 0xFF5A6068L
        val dark = 0xFF3A3F46L
        val red = 0xFFFF3B30L
        b.add(MeshB().box(0f, -0.5f, 0f, 0.42f, 0.5f, 0.22f), dark, spec = 0.85f, shine = 60f)
        b.add(MeshB().ellipsoid(0f, -0.15f, 0.22f, 0.07f, 0.07f, 0.04f, 8, 6), red, emissive = true)
        b.add(MeshB().box(-0.56f, -0.04f, 0f, 0.17f, 0.12f, 0.2f), plate, spec = 0.9f, shine = 70f)
        b.add(MeshB().box(0.56f, -0.04f, 0f, 0.17f, 0.12f, 0.2f), plate, spec = 0.9f, shine = 70f)
        b.add(MeshB().cylY(-0.58f, -0.5f, 0f, 0.08f, 0.38f, 7), dark, spec = 0.7f)
        b.add(MeshB().cylY(0.58f, -0.5f, 0f, 0.08f, 0.38f, 7), dark, spec = 0.7f)
        b.add(MeshB().cylY(0f, 0.14f, 0f, 0.09f, 0.12f, 6), plate)
        val head = b.add(
            MeshB().ellipsoid(0f, 0.6f, 0f, 0.3f, 0.42f, 0.28f, sg(lod, 8, 6), sg(lod, 6, 4)), metal,
            spec = 0.9f, shine = 70f, anim = A_SWAY, axis = 1, rate = 0.7f, amp = 0.12f, py = 0.2f,
        )
        b.add(MeshB().box(0f, 0.55f, 0.25f, 0.2f, 0.2f, 0.04f), plate, spec = 0.8f, parent = head)
        b.add(MeshB().box(-0.1f, 0.6f, 0.3f, 0.07f, 0.02f, 0.02f), red, emissive = true, parent = head)
        b.add(MeshB().box(0.1f, 0.6f, 0.3f, 0.07f, 0.02f, 0.02f), red, emissive = true, parent = head)
        b.add(MeshB().box(0f, 0.3f, 0.17f, 0.15f, 0.07f, 0.1f), plate, spec = 0.8f, anim = A_JAW, amp = 0.07f, parent = head)
        return b.build("procedural")
    }

    private fun jarvis(c: Character, lod: Int): Model {
        val b = ModelB()
        val a1 = col(c.accent)
        val a2 = col(c.accent2)
        b.add(MeshB().ellipsoid(0f, 0f, 0f, 0.2f, 0.2f, 0.2f, sg(lod, 12, 8), sg(lod, 9, 6)), a2, emissive = true)
        b.add(MeshB().torus(0f, 0f, 0f, 0.82f, 0.035f, sg(lod, 26, 16), sg(lod, 6, 4), 1), a1, spec = 0.6f, anim = A_SPIN, axis = 2, rate = 0.9f)
        b.add(MeshB().torus(0f, 0f, 0f, 0.64f, 0.03f, sg(lod, 24, 14), sg(lod, 6, 4), 0), a2, spec = 0.6f, anim = A_SPIN, axis = 1, rate = -1.3f)
        b.add(MeshB().torus(0f, 0f, 0f, 0.46f, 0.028f, sg(lod, 20, 12), sg(lod, 6, 4), 2), a1, spec = 0.6f, anim = A_SPIN, axis = 0, rate = 1.7f)
        b.add(MeshB().box(-0.9f, 0f, 0f, 0.035f, 0.2f, 0.012f), a2, emissive = true, anim = A_FLOAT, rate = 1.6f, amp = 0.06f)
        b.add(MeshB().box(0.9f, 0f, 0f, 0.035f, 0.2f, 0.012f), a2, emissive = true, anim = A_FLOAT, rate = 1.6f, amp = 0.06f, phase = PI_F)
        return b.build("procedural")
    }

    private fun friday(c: Character, lod: Int): Model {
        val b = ModelB()
        val a1 = col(c.accent)
        val a2 = col(c.accent2)
        b.add(MeshB().ellipsoid(0f, 0f, 0f, 0.42f, 0.42f, 0.42f, sg(lod, 16, 10), sg(lod, 12, 8)), a1, spec = 0.8f, shine = 60f)
        b.add(MeshB().torus(0f, 0f, 0f, 0.7f, 0.035f, sg(lod, 28, 16), sg(lod, 6, 4), 1), a2, spec = 0.6f, anim = A_SWAY, axis = 2, rate = 0.9f, amp = 0.4f)
        b.add(MeshB().ellipsoid(0.7f, 0f, 0f, 0.07f, 0.07f, 0.07f, 8, 6), a2, emissive = true, anim = A_SPIN, axis = 1, rate = 1.4f)
        b.add(MeshB().ellipsoid(-0.35f, 0f, 0.6f, 0.07f, 0.07f, 0.07f, 8, 6), a2, emissive = true, anim = A_SPIN, axis = 1, rate = 1.4f)
        b.add(MeshB().ellipsoid(-0.35f, 0f, -0.6f, 0.07f, 0.07f, 0.07f, 8, 6), a2, emissive = true, anim = A_SPIN, axis = 1, rate = 1.4f)
        return b.build("procedural")
    }

    private fun edith(c: Character, lod: Int): Model {
        val b = ModelB()
        val a1 = col(c.accent)
        val a2 = col(c.accent2)
        // a cube frame (12 thin bars) that slowly turns, a red scan plane sliding through it, an eye in the middle
        val h = 0.7f
        val t = 0.03f
        for (sy in 0..1) {
            for (sz in 0..1) {
                val y = if (sy == 0) -h else h
                val z = if (sz == 0) -h else h
                b.add(MeshB().box(0f, y, z, h, t, t), a1, spec = 0.6f, anim = A_SPIN, axis = 1, rate = 0.5f)
            }
        }
        for (sx in 0..1) {
            for (sz in 0..1) {
                val x = if (sx == 0) -h else h
                val z = if (sz == 0) -h else h
                b.add(MeshB().box(x, 0f, z, t, h, t), a1, spec = 0.6f, anim = A_SPIN, axis = 1, rate = 0.5f)
            }
        }
        for (sx in 0..1) {
            for (sy in 0..1) {
                val x = if (sx == 0) -h else h
                val y = if (sy == 0) -h else h
                b.add(MeshB().box(x, y, 0f, t, t, h), a1, spec = 0.6f, anim = A_SPIN, axis = 1, rate = 0.5f)
            }
        }
        b.add(MeshB().box(0f, 0f, 0f, 0.6f, 0.012f, 0.6f), a2, emissive = true, anim = A_SLIDE, axis = 1, rate = 1.8f, amp = 0.58f)
        b.add(MeshB().ellipsoid(0f, 0f, 0f, 0.15f, 0.15f, 0.15f, sg(lod, 12, 8), sg(lod, 9, 6)), a1, emissive = true)
        return b.build("procedural")
    }

    /** Dum-E (k = 1, clumsy) and U (k < 1, shy): a base, two arm segments that swing, and a claw that opens and closes. */
    private fun arm(c: Character, lod: Int, k: Float): Model {
        val b = ModelB()
        val a1 = col(c.accent)
        val a2 = col(c.accent2)
        val dark = 0xFF2B2B2BL
        b.add(MeshB().cylY(0f, -0.92f, 0f, 0.42f, 0.08f, sg(lod, 18, 10)), dark, spec = 0.5f)
        b.add(MeshB().box(0f, -0.78f, 0f, 0.12f, 0.08f, 0.12f), dark, spec = 0.5f)
        val s1 = b.add(MeshB().box(0f, -0.4f, 0f, 0.09f, 0.4f, 0.09f), a1, spec = 0.5f, anim = A_SWAY, axis = 2, rate = 1.1f, amp = 0.45f * k, py = -0.8f)
        b.add(MeshB().ellipsoid(0f, 0f, 0f, 0.12f, 0.12f, 0.12f, sg(lod, 10, 8), sg(lod, 8, 6)), a2, spec = 0.6f, parent = s1)
        val s2 = b.add(MeshB().box(0f, 0.38f, 0f, 0.07f, 0.38f, 0.07f), a2, spec = 0.5f, anim = A_SWAY, axis = 2, rate = 1.7f, amp = 0.6f * k, phase = 1f, parent = s1)
        b.add(MeshB().box(-0.07f, 0.86f, 0f, 0.02f, 0.1f, 0.03f), a1, spec = 0.6f, anim = A_SWAY, axis = 2, rate = 2.6f, amp = 0.35f, px = -0.07f, py = 0.78f, parent = s2)
        b.add(MeshB().box(0.07f, 0.86f, 0f, 0.02f, 0.1f, 0.03f), a1, spec = 0.6f, anim = A_SWAY, axis = 2, rate = -2.6f, amp = 0.35f, px = 0.07f, py = 0.78f, parent = s2)
        return b.build("procedural")
    }

    private fun karen(c: Character, lod: Int): Model {
        val b = ModelB()
        val a1 = col(c.accent)
        val a2 = col(c.accent2)
        b.add(MeshB().ellipsoid(0f, 0f, 0f, 0.38f, 0.38f, 0.38f, sg(lod, 14, 9), sg(lod, 10, 7)), a1, spec = 0.7f, shine = 50f)
        b.add(MeshB().torus(0f, 0f, 0f, 0.62f, 0.04f, sg(lod, 26, 16), sg(lod, 6, 4), 1), a2, spec = 0.6f, anim = A_SWAY, axis = 0, rate = 1.1f, amp = 0.5f)
        b.add(MeshB().ellipsoid(0.62f, 0f, 0f, 0.06f, 0.06f, 0.06f, 8, 6), a2, emissive = true, anim = A_SPIN, axis = 1, rate = 1.5f)
        b.add(MeshB().ellipsoid(-0.62f, 0f, 0f, 0.06f, 0.06f, 0.06f, 8, 6), a2, emissive = true, anim = A_SPIN, axis = 1, rate = 1.5f)
        return b.build("procedural")
    }
}

// ---------------------------------------------------------------- GLB (binary glTF) loader: static meshes, materials as plain colours

object Glb {
    private class Bin(val j: JSONObject, val bb: ByteBuffer, val binOff: Int)
    private class Raw(val pos: FloatArray, val idx: IntArray, val argb: Int, val emi: Boolean, val spec: Float, val shine: Float)

    /** Reads a .glb. Skins, animations and textures are ignored (the model is shown as a static, lit solid). Throws with a Hindi message if it cannot or is too heavy. */
    fun parse(bytes: ByteArray, maxTris: Int): Model {
        val bb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        if (bytes.size < 28 || bb.getInt(0) != 0x46546C67) throw IllegalArgumentException("यह GLB फ़ाइल नहीं है")
        var off = 12
        var json: JSONObject? = null
        var binOff = -1
        while (off + 8 <= bytes.size) {
            val len = bb.getInt(off)
            val type = bb.getInt(off + 4)
            val start = off + 8
            if (len < 0 || start + len > bytes.size) break
            if (type == 0x4E4F534A) {
                json = JSONObject(String(bytes, start, len, Charsets.UTF_8))
            } else if (type == 0x004E4942 && binOff < 0) {
                binOff = start
            }
            off = start + len
        }
        val j = json ?: throw IllegalArgumentException("GLB में JSON हिस्सा नहीं मिला")
        if (binOff < 0) throw IllegalArgumentException("GLB में BIN हिस्सा नहीं मिला")
        val g = Bin(j, bb, binOff)
        val nodes = j.optJSONArray("nodes") ?: throw IllegalArgumentException("GLB में nodes नहीं हैं")
        val roots = ArrayList<Int>()
        val rn = j.optJSONArray("scenes")?.optJSONObject(j.optInt("scene", 0))?.optJSONArray("nodes")
        if (rn != null) {
            for (i in 0 until rn.length()) roots.add(rn.getInt(i))
        } else {
            for (i in 0 until nodes.length()) roots.add(i)
        }
        val raws = ArrayList<Raw>()
        var total = 0

        fun walk(ni: Int, parentM: FloatArray, depth: Int) {
            if (depth > 16) return
            val n = nodes.getJSONObject(ni)
            val m = mul(parentM, local(n))
            if (n.has("mesh")) {
                val mesh = j.getJSONArray("meshes").getJSONObject(n.getInt("mesh"))
                val prims = mesh.optJSONArray("primitives")
                if (prims != null) {
                    for (pi in 0 until prims.length()) {
                        val r = readPrimitive(g, prims.getJSONObject(pi), m) ?: continue
                        total += r.idx.size / 3
                        if (total > maxTris) throw IllegalArgumentException("मॉडल बहुत भारी: $total से ज़्यादा त्रिभुज (सीमा $maxTris)")
                        raws.add(r)
                    }
                }
            }
            val ch = n.optJSONArray("children")
            if (ch != null) {
                for (k in 0 until ch.length()) walk(ch.getInt(k), m, depth + 1)
            }
        }

        val ident = FloatArray(16)
        ident[0] = 1f
        ident[5] = 1f
        ident[10] = 1f
        ident[15] = 1f
        for (r in roots) walk(r, ident, 0)
        if (raws.isEmpty()) throw IllegalArgumentException("GLB में कोई त्रिभुज-जाल नहीं मिला")

        // centre and scale the whole model into a box of about 2 units, so any model fits the same camera
        var mnx = Float.MAX_VALUE
        var mny = Float.MAX_VALUE
        var mnz = Float.MAX_VALUE
        var mxx = -Float.MAX_VALUE
        var mxy = -Float.MAX_VALUE
        var mxz = -Float.MAX_VALUE
        for (r in raws) {
            var i = 0
            while (i + 2 < r.pos.size) {
                mnx = min(mnx, r.pos[i]); mxx = max(mxx, r.pos[i])
                mny = min(mny, r.pos[i + 1]); mxy = max(mxy, r.pos[i + 1])
                mnz = min(mnz, r.pos[i + 2]); mxz = max(mxz, r.pos[i + 2])
                i += 3
            }
        }
        val ext = max(mxx - mnx, max(mxy - mny, mxz - mnz))
        if (ext <= 0f) throw IllegalArgumentException("मॉडल का आकार शून्य है")
        val s = 2f / ext
        val ox = (mnx + mxx) / 2f
        val oy = (mny + mxy) / 2f
        val oz = (mnz + mxz) / 2f
        val parts = ArrayList<Part>()
        for (r in raws) {
            val q = FloatArray(r.pos.size)
            var i = 0
            while (i + 2 < q.size) {
                q[i] = (r.pos[i] - ox) * s
                q[i + 1] = (r.pos[i + 1] - oy) * s
                q[i + 2] = (r.pos[i + 2] - oz) * s
                i += 3
            }
            parts.add(Part(q, r.idx, r.argb, r.emi, r.spec, r.shine, true, A_NONE, 1, 0f, 0f, 0f, 0f, 0f, -1, 0f))
        }
        return Model(parts, "glb", total)
    }

    private fun readPrimitive(g: Bin, pr: JSONObject, m: FloatArray): Raw? {
        if (pr.optInt("mode", 4) != 4) return null
        val attrs = pr.optJSONObject("attributes") ?: return null
        if (!attrs.has("POSITION")) return null
        val p = readFloats(g, attrs.getInt("POSITION"))
        val nvert = p.size / 3
        val idx: IntArray = if (pr.has("indices")) readInts(g, pr.getInt("indices")) else IntArray(nvert) { it }
        for (v in idx) if (v < 0 || v >= nvert) throw IllegalArgumentException("GLB के index ग़लत हैं")
        val q = FloatArray(p.size)
        for (i in 0 until nvert) {
            val x = p[i * 3]
            val y = p[i * 3 + 1]
            val z = p[i * 3 + 2]
            q[i * 3] = m[0] * x + m[4] * y + m[8] * z + m[12]
            q[i * 3 + 1] = m[1] * x + m[5] * y + m[9] * z + m[13]
            q[i * 3 + 2] = m[2] * x + m[6] * y + m[10] * z + m[14]
        }
        val det = m[0] * (m[5] * m[10] - m[9] * m[6]) - m[4] * (m[1] * m[10] - m[9] * m[2]) + m[8] * (m[1] * m[6] - m[5] * m[2])
        if (det < 0f) {
            var i = 0
            while (i + 2 < idx.size) {
                val t = idx[i + 1]
                idx[i + 1] = idx[i + 2]
                idx[i + 2] = t
                i += 3
            }
        }
        var r = 0.8f
        var gg = 0.8f
        var bl = 0.8f
        var emi = false
        var met = 0f
        var rough = 0.6f
        val mat = g.j.optJSONArray("materials")?.optJSONObject(pr.optInt("material", -1))
        if (mat != null) {
            val pbr = mat.optJSONObject("pbrMetallicRoughness")
            val bc = pbr?.optJSONArray("baseColorFactor")
            if (bc != null && bc.length() >= 3) {
                r = bc.getDouble(0).toFloat()
                gg = bc.getDouble(1).toFloat()
                bl = bc.getDouble(2).toFloat()
            }
            if (pbr != null) {
                met = pbr.optDouble("metallicFactor", 0.0).toFloat()
                rough = pbr.optDouble("roughnessFactor", 0.6).toFloat()
            }
            val em = mat.optJSONArray("emissiveFactor")
            if (em != null && em.length() >= 3) {
                val er = em.getDouble(0).toFloat()
                val eg = em.getDouble(1).toFloat()
                val eb = em.getDouble(2).toFloat()
                if (max(er, max(eg, eb)) > 0.3f) {
                    emi = true
                    r = er
                    gg = eg
                    bl = eb
                }
            }
        }
        val argb = (0xFF shl 24) or (enc(r) shl 16) or (enc(gg) shl 8) or enc(bl)
        val spec = (0.15f + 0.6f * (1f - rough) + 0.25f * met).coerceIn(0f, 1f)
        val shine = 8f + (1f - rough).coerceIn(0f, 1f) * 90f
        return Raw(q, idx, argb, emi, spec, shine)
    }

    /** glTF colours are linear; the screen wants sRGB-ish. */
    private fun enc(v: Float): Int = (v.coerceIn(0f, 1f).pow(1f / 2.2f) * 255f + 0.5f).toInt()

    private fun readFloats(g: Bin, acc: Int): FloatArray {
        val a = g.j.getJSONArray("accessors").getJSONObject(acc)
        val count = a.getInt("count")
        if (a.getInt("componentType") != 5126) throw IllegalArgumentException("सिर्फ़ float वाले POSITION चलते हैं")
        val bv = g.j.getJSONArray("bufferViews").getJSONObject(a.getInt("bufferView"))
        val base = g.binOff + bv.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
        val stride = bv.optInt("byteStride", 0).let { if (it == 0) 12 else it }
        val out = FloatArray(count * 3)
        for (i in 0 until count) {
            val p = base + i * stride
            out[i * 3] = g.bb.getFloat(p)
            out[i * 3 + 1] = g.bb.getFloat(p + 4)
            out[i * 3 + 2] = g.bb.getFloat(p + 8)
        }
        return out
    }

    private fun readInts(g: Bin, acc: Int): IntArray {
        val a = g.j.getJSONArray("accessors").getJSONObject(acc)
        val count = a.getInt("count")
        val bv = g.j.getJSONArray("bufferViews").getJSONObject(a.getInt("bufferView"))
        val base = g.binOff + bv.optInt("byteOffset", 0) + a.optInt("byteOffset", 0)
        val size = when (a.getInt("componentType")) {
            5125 -> 4
            5123 -> 2
            5121 -> 1
            else -> throw IllegalArgumentException("index का प्रकार नहीं चलता")
        }
        val stride = bv.optInt("byteStride", 0).let { if (it == 0) size else it }
        val out = IntArray(count)
        for (i in 0 until count) {
            val p = base + i * stride
            out[i] = when (size) {
                4 -> g.bb.getInt(p)
                2 -> g.bb.getShort(p).toInt() and 0xFFFF
                else -> g.bb.get(p).toInt() and 0xFF
            }
        }
        return out
    }

    private fun local(n: JSONObject): FloatArray {
        val mt = n.optJSONArray("matrix")
        if (mt != null && mt.length() == 16) return FloatArray(16) { mt.getDouble(it).toFloat() }
        val t = n.optJSONArray("translation")
        val r = n.optJSONArray("rotation")
        val s = n.optJSONArray("scale")
        val tx = t?.optDouble(0, 0.0)?.toFloat() ?: 0f
        val ty = t?.optDouble(1, 0.0)?.toFloat() ?: 0f
        val tz = t?.optDouble(2, 0.0)?.toFloat() ?: 0f
        val x = r?.optDouble(0, 0.0)?.toFloat() ?: 0f
        val y = r?.optDouble(1, 0.0)?.toFloat() ?: 0f
        val z = r?.optDouble(2, 0.0)?.toFloat() ?: 0f
        val w = r?.optDouble(3, 1.0)?.toFloat() ?: 1f
        val sx = s?.optDouble(0, 1.0)?.toFloat() ?: 1f
        val sy = s?.optDouble(1, 1.0)?.toFloat() ?: 1f
        val sz = s?.optDouble(2, 1.0)?.toFloat() ?: 1f
        val xx = x * x
        val yy = y * y
        val zz = z * z
        val xy = x * y
        val xz = x * z
        val yz = y * z
        val wx = w * x
        val wy = w * y
        val wz = w * z
        val o = FloatArray(16)
        o[0] = (1f - 2f * (yy + zz)) * sx
        o[1] = (2f * (xy + wz)) * sx
        o[2] = (2f * (xz - wy)) * sx
        o[4] = (2f * (xy - wz)) * sy
        o[5] = (1f - 2f * (xx + zz)) * sy
        o[6] = (2f * (yz + wx)) * sy
        o[8] = (2f * (xz + wy)) * sz
        o[9] = (2f * (yz - wx)) * sz
        o[10] = (1f - 2f * (xx + yy)) * sz
        o[12] = tx
        o[13] = ty
        o[14] = tz
        o[15] = 1f
        return o
    }

    /** 4x4 matrices, column-major like glTF: result = a * b. */
    private fun mul(a: FloatArray, b: FloatArray): FloatArray {
        val o = FloatArray(16)
        for (c in 0 until 4) {
            for (r in 0 until 4) {
                var s = 0f
                for (k in 0 until 4) s += a[k * 4 + r] * b[c * 4 + k]
                o[c * 4 + r] = s
            }
        }
        return o
    }
}

// ---------------------------------------------------------------- which model a character uses

/**
 * Your own model if you put `assets/models/<id>.glb` in the project (and it is light enough for the phone's current quality level),
 * otherwise the built-in procedural one. [note] says what happened, for the settings screen.
 */
object ModelLib {
    private val cache = HashMap<String, Model>()
    val note = HashMap<String, String>()

    fun clear() {
        cache.clear()
        note.clear()
    }

    fun get(ctx: Context, c: Character, lod: Int): Model {
        val app = ctx.applicationContext
        val useGlb = Prefs(app).useModels
        val key = c.id + "|" + lod + "|" + useGlb
        val hit = cache[key]
        if (hit != null) return hit
        var m: Model? = null
        if (useGlb) {
            val has = try {
                app.assets.list("models")?.contains(c.id + ".glb") == true
            } catch (_: Exception) {
                false
            }
            if (has) {
                val maxTris = if (lod == 1) 4000 else 1800
                try {
                    val bytes = app.assets.open("models/" + c.id + ".glb").use { it.readBytes() }
                    m = Glb.parse(bytes, maxTris)
                    note[c.id] = "आपका GLB चल रहा है (${m.tris} त्रिभुज)"
                } catch (e: Exception) {
                    note[c.id] = "GLB नहीं चला (" + (e.message ?: e.javaClass.simpleName).take(90) + "), बिल्ट-इन मॉडल दिख रहा है"
                }
            } else {
                note[c.id] = "बिल्ट-इन मॉडल (models/" + c.id + ".glb रखें तो वह चलेगा)"
            }
        } else {
            note[c.id] = "बिल्ट-इन मॉडल (GLB बंद है)"
        }
        val out = m ?: Procedural.build(c, lod)
        cache[key] = out
        return out
    }
}
