package com.stark.family

import android.content.Context
import android.os.SystemClock
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

/** How careful the app is being with the battery right now. */
enum class PowerProfile(val label: String) {
    NORMAL("सामान्य"),
    SAVER("बचत"),
    ULTRA("बहुत कम बैटरी"),
}

/**
 * The battery guard (M16). The parts that can run all day are the "name se bulana" microphone, the 15-minute background check,
 * activity recognition, and the family talking by itself. This object decides how hard each may work right now:
 *
 * - NORMAL: everything as set by you (plus: no wake listening at night while the screen is off, if you keep that on).
 * - SAVER (battery under 30%, battery saver on, or phone hot): wake listening only while the screen is on, with pauses between
 *   listening rounds; activity checks every 5 minutes instead of 2; the family stops talking by itself.
 * - ULTRA (battery under 15%, not charging): no wake listening, no activity checks, no automatic family talk.
 *
 * Nothing you ask directly is ever blocked: only the background work that nobody asked for slows down. It also counts how often
 * each part woke up today and keeps a 24-hour battery log, so you can see what really happens.
 */
object PowerGuard {
    private var cached = PowerProfile.NORMAL
    private var cachedWhy = ""
    private var cachedAt = 0L

    private fun fresh(): Boolean = cachedAt != 0L && SystemClock.elapsedRealtime() - cachedAt < 20_000L

    private fun minuteNow(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    private fun compute(ctx: Context) {
        val app = ctx.applicationContext
        var prof = PowerProfile.NORMAL
        var why = ""
        if (Prefs(app).guardOn) {
            val pw = Looks.power(app)
            if (!pw.charging && pw.pct < 15) {
                prof = PowerProfile.ULTRA
                why = "बैटरी " + pw.pct + "%"
            } else if (!pw.charging && pw.pct < 30) {
                prof = PowerProfile.SAVER
                why = "बैटरी " + pw.pct + "%"
            } else if (pw.saver) {
                prof = PowerProfile.SAVER
                why = "बैटरी सेवर चालू है"
            } else if (pw.hot) {
                prof = PowerProfile.SAVER
                why = "फ़ोन बहुत गरम है"
            }
        }
        cached = prof
        cachedWhy = why
        cachedAt = SystemClock.elapsedRealtime()
    }

    fun profile(ctx: Context): PowerProfile {
        if (!fresh()) compute(ctx)
        return cached
    }

    fun why(ctx: Context): String {
        if (!fresh()) compute(ctx)
        return cachedWhy
    }

    /** Forget the 20-second cache (after a setting changed). */
    fun recheck() {
        cachedAt = 0L
    }

    // ---------------------------------------------------------------- what each part may do

    /** May the wake-word listener use the microphone right now? */
    fun wakeAllowed(ctx: Context, screenOn: Boolean): Boolean {
        val p = Prefs(ctx)
        if (!p.guardOn) return true
        when (profile(ctx)) {
            PowerProfile.ULTRA -> return false
            PowerProfile.SAVER -> if (!screenOn) return false
            PowerProfile.NORMAL -> { }
        }
        if (!screenOn && p.wakeNightPause && Proactive.inQuiet(p, minuteNow())) return false
        return true
    }

    /** A pause between two listening rounds (milliseconds). */
    fun wakeGapMs(ctx: Context): Long {
        if (!Prefs(ctx).guardOn) return 0L
        return when (profile(ctx)) {
            PowerProfile.NORMAL -> 0L
            PowerProfile.SAVER -> 2_500L
            PowerProfile.ULTRA -> 5_000L
        }
    }

    /** How often activity recognition reports, in milliseconds; 0 = switch it off. */
    fun activityIntervalMs(ctx: Context): Long {
        if (!Prefs(ctx).guardOn) return 120_000L
        return when (profile(ctx)) {
            PowerProfile.NORMAL -> 120_000L
            PowerProfile.SAVER -> 300_000L
            PowerProfile.ULTRA -> 0L
        }
    }

    /** May the family talk, react or offer things by itself (nothing I asked for is ever blocked by this)? */
    fun autoTalkAllowed(ctx: Context): Boolean = !Prefs(ctx).guardOn || profile(ctx) == PowerProfile.NORMAL

    // ---------------------------------------------------------------- counters (in memory, saved with each background check)

    private val mem = ConcurrentHashMap<String, AtomicInteger>()

    /** Count one wake-up of a part: "wake" (microphone round), "worker" (15-minute check), "activity", "relay", "family". */
    fun count(key: String) {
        mem.getOrPut(key) { AtomicInteger(0) }.incrementAndGet()
    }

    private fun today(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    /** Moves the in-memory counts into the saved day record (a new day starts from zero). */
    fun flush(ctx: Context) {
        val p = Prefs(ctx)
        val root: JSONObject = try { JSONObject(p.guardCounts) } catch (_: Exception) { JSONObject() }
        val d = today()
        val c: JSONObject = if (root.optString("day") == d) (root.optJSONObject("c") ?: JSONObject()) else JSONObject()
        for ((k, v) in mem.entries.toList()) {
            val n = v.getAndSet(0)
            if (n > 0) c.put(k, c.optInt(k, 0) + n)
        }
        p.guardCounts = JSONObject().put("day", d).put("c", c).toString()
    }

    /** Today's counts so far (saved + not yet saved). */
    fun counts(ctx: Context): Map<String, Int> {
        val out = LinkedHashMap<String, Int>()
        try {
            val root = JSONObject(Prefs(ctx).guardCounts)
            if (root.optString("day") == today()) {
                val c = root.optJSONObject("c")
                if (c != null) {
                    val keys = c.keys()
                    while (keys.hasNext()) {
                        val k = keys.next()
                        out[k] = c.optInt(k, 0)
                    }
                }
            }
        } catch (_: Exception) { }
        for ((k, v) in mem.entries.toList()) out[k] = (out[k] ?: 0) + v.get()
        return out
    }

    // ---------------------------------------------------------------- the 24-hour battery log

    /** Called by the 15-minute background check (and by the "check now" button). */
    fun logSample(ctx: Context) {
        val app = ctx.applicationContext
        flush(app)
        val pw = Looks.power(app)
        val p = Prefs(app)
        val arr: JSONArray = try { JSONArray(p.guardLog) } catch (_: Exception) { JSONArray() }
        val now = System.currentTimeMillis()
        arr.put(JSONArray().put(now).put(pw.pct).put(if (pw.charging) 1 else 0).put(profile(app).ordinal))
        val keep = JSONArray()
        val from = maxOf(0, arr.length() - 96)
        for (i in from until arr.length()) {
            val e = arr.optJSONArray(i) ?: continue
            if (now - e.optLong(0) <= 26L * 3_600_000L) keep.put(e)
        }
        p.guardLog = keep.toString()
    }

    class Sample(val time: Long, val pct: Int, val charging: Boolean, val profile: Int)

    fun log(ctx: Context): List<Sample> {
        val out = ArrayList<Sample>()
        try {
            val arr = JSONArray(Prefs(ctx).guardLog)
            for (i in 0 until arr.length()) {
                val e = arr.optJSONArray(i) ?: continue
                out.add(Sample(e.optLong(0), e.optInt(1), e.optInt(2) == 1, e.optInt(3)))
            }
        } catch (_: Exception) { }
        return out
    }

    /**
     * Battery used per hour, measured over the latest stretch of samples without charging (needs about 45 minutes of them).
     * Returns null when there is not enough data yet.
     */
    fun drainPerHour(ctx: Context): Double? {
        val l = log(ctx)
        var i = l.size - 1
        if (i < 1 || l[i].charging) return null
        val end = l[i]
        var start = end
        while (i >= 0 && !l[i].charging) {
            start = l[i]
            i--
        }
        val hours = (end.time - start.time) / 3_600_000.0
        if (hours < 0.75) return null
        val used = start.pct - end.pct
        if (used < 0) return null
        return used / hours
    }
}
