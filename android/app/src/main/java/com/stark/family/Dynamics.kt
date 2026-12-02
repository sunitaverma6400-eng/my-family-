package com.stark.family

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/**
 * How the family's relationships move (M16). Each relationship has a starting tension (relationships.json on the relay).
 * Here the phone keeps only the DRIFT from that start (-0.4 .. +0.4): it rises after arguments, falls when Jarvis calms things
 * or Vision turns out right, and fades back to zero with a half-life of a day. The drift is sent with every scene request, so
 * the family's words follow it. It is only words: it never changes what anybody may do, and it is stored only on this phone.
 *
 * Also here: "soft" mode (when I sound tired or it is very late, Ultron stops sparring and Vision and Jarvis take over),
 * scolding and forgiving Dum-E and U, and the offer of an Ultron-Vision debate when I ask a decision or values question.
 */
object Dynamics {
    private const val LIMIT = 0.4
    private const val HALF_LIFE_H = 24.0
    private val LITTLE = setOf("dume", "u")

    /** Same starting values as relationships.json (only used to show the number on screen). */
    private const val BASE_UV = 0.6
    private const val BASE_VU = 0.5

    /** Written into a debrief topic when a little robot does well right after being scolded; the relay turns it into forgiveness. */
    const val FORGIVE_MARK = "पिछली गलती"

    private val LOW = Regex(
        "थक|थकान|उदास|नींद|परेशान|तनाव|स्ट्रेस|दुखी|अकेला|मन नहीं|tired|exhaust|sleepy|stress|lonely|upset|\\bsad\\b",
        RegexOption.IGNORE_CASE,
    )
    private val CLASH = Regex(
        "इंसान|फ़ैसला|फैसला|ताक़त|ताकत|सही और ग़लत|सही और गलत|सही या ग़लत|सही या गलत|क्या करूँ|क्या करूं|चुनूँ|चुनूं|" +
            "decide|decision|should i|right or wrong|power|humans?",
        RegexOption.IGNORE_CASE,
    )

    private fun load(ctx: Context): JSONObject = try { JSONObject(Prefs(ctx).dynJson) } catch (_: Exception) { JSONObject() }

    private fun decayed(o: JSONObject?, now: Long): Double {
        if (o == null) return 0.0
        val hours = ((now - o.optLong("ts", now)) / 3_600_000.0).coerceAtLeast(0.0)
        return o.optDouble("v", 0.0) * Math.pow(0.5, hours / HALF_LIFE_H)
    }

    /** How far "from>to" has drifted from its starting value right now. */
    fun offset(ctx: Context, pair: String): Double =
        decayed(load(ctx).optJSONObject(pair), System.currentTimeMillis()).coerceIn(-LIMIT, LIMIT)

    fun bump(ctx: Context, pair: String, delta: Double) {
        val p = Prefs(ctx)
        if (!p.dynamicsOn || pair.isBlank() || delta.isNaN()) return
        val all = load(ctx)
        val now = System.currentTimeMillis()
        val v = (decayed(all.optJSONObject(pair), now) + delta).coerceIn(-LIMIT, LIMIT)
        all.put(pair, JSONObject().put("v", v).put("ts", now))
        p.dynJson = all.toString()
    }

    /** The relay's answer to a line of a scene: [{"pair": "ultron>vision", "delta": 0.04}, ...]. */
    fun applyDeltas(ctx: Context, arr: JSONArray?) {
        if (arr == null) return
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            bump(ctx, o.optString("pair"), o.optDouble("delta", 0.0))
        }
    }

    fun reset(ctx: Context) {
        Prefs(ctx).dynJson = "{}"
        Prefs(ctx).lastTiredTs = 0L
    }

    /** Only the drifts that still matter, as the relay wants them. */
    fun offsetsJson(ctx: Context): JSONObject {
        val out = JSONObject()
        if (!Prefs(ctx).dynamicsOn) return out
        val all = load(ctx)
        val now = System.currentTimeMillis()
        val keys = all.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val v = decayed(all.optJSONObject(k), now)
            if (Math.abs(v) >= 0.01) out.put(k, v)
        }
        return out
    }

    // ---------------------------------------------------------------- soft mode

    /** Remember if my own words sound tired or low (a few hours of gentleness follow). */
    fun noteUserText(ctx: Context, text: String) {
        if (LOW.containsMatchIn(text)) Prefs(ctx).lastTiredTs = System.currentTimeMillis()
    }

    /** Tired words in the last 3 hours, or very late at night: the family goes gentle. */
    fun soft(ctx: Context): Boolean {
        val p = Prefs(ctx)
        if (!p.softOn) return false
        val now = System.currentTimeMillis()
        if (p.lastTiredTs > 0L && now - p.lastTiredTs < 3L * 3_600_000L) return true
        val c = Calendar.getInstance()
        val m = c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
        return m >= 23 * 60 + 30 || m < 5 * 60
    }

    // ---------------------------------------------------------------- what goes to the relay

    /** Drift, today's mood of each one in the scene, and the soft flag. */
    fun payload(ctx: Context, participants: List<String>): JSONObject {
        val moods = JSONObject()
        for (id in participants) moods.put(id, Mood.get(ctx, id).toDouble())
        return JSONObject().put("offsets", offsetsJson(ctx)).put("moods", moods).put("soft", soft(ctx))
    }

    // ---------------------------------------------------------------- the little robots

    /**
     * A screen task just finished. Dum-E and U get scolded a little when it failed and forgiven when they do well afterwards;
     * everybody else drifts a little. Returns true when this success comes right after a scolding (the debrief then forgives).
     */
    fun afterTask(ctx: Context, who: String, ok: Boolean): Boolean {
        if (who.isBlank() || who == "ultron") return false
        val scolded = offset(ctx, "ultron>$who") >= 0.1
        if (who in LITTLE) {
            if (ok) {
                bump(ctx, "ultron>$who", -0.15)
                bump(ctx, "edith>$who", -0.10)
            } else {
                bump(ctx, "ultron>$who", 0.20)
                bump(ctx, "edith>$who", 0.12)
            }
        } else {
            bump(ctx, "ultron>$who", if (ok) -0.05 else 0.08)
        }
        return ok && scolded && who in LITTLE
    }

    // ---------------------------------------------------------------- the Ultron-Vision debate

    fun isDebateTopic(text: String): Boolean = CLASH.containsMatchIn(text)

    /** Called with every message I send: notes tired words, remembers a debate-worthy question, and may OFFER a debate. */
    fun onUserText(ctx: Context, text: String) {
        val app = ctx.applicationContext
        noteUserText(app, text)
        if (!isDebateTopic(text) || text.trim().length < 12) return
        val p = Prefs(app)
        p.lastDebateTopic = text.trim().take(120)
        maybeOfferDebate(app)
    }

    private fun minuteNow(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** A notification only (tap to watch): at most two a day, half an hour apart, never when I am tired, in quiet hours or low on battery. */
    private fun maybeOfferDebate(app: Context) {
        val p = Prefs(app)
        if (!p.debateOn || !p.roomEnabled || KillSwitch.on(app)) return
        if (p.relayUrl.isBlank() || p.token.isBlank()) return
        if (soft(app) || !PowerGuard.autoTalkAllowed(app)) return
        if (Proactive.inQuiet(p, minuteNow())) return
        if (p.debateOffersToday() >= 2 || System.currentTimeMillis() - p.debateLast < 30L * 60_000L) return
        p.noteDebateOffer()
        // the question itself stays out of the notification text (a lock screen can be seen by others)
        Room.notifyRoom(
            app, 7320, "🥊 Ultron और Vision की राय अलग है",
            "आपके सवाल पर दोनों बहस करना चाहते हैं। खोलिए, देखिए या सुनिए।", "debate|" + p.lastDebateTopic,
        )
    }

    // ---------------------------------------------------------------- showing it

    /** Ultron's tension towards Vision now (0..1), the number the Room screen shows. */
    fun ultronVision(ctx: Context): Double = (BASE_UV + offset(ctx, "ultron>vision")).coerceIn(0.0, 1.0)

    fun visionUltron(ctx: Context): Double = (BASE_VU + offset(ctx, "vision>ultron")).coerceIn(0.0, 1.0)

    fun label(t: Double): String = when {
        t >= 0.75 -> "बहुत गरम"
        t >= 0.5 -> "गरम"
        t >= 0.25 -> "हल्की नोक-झोंक"
        else -> "शांत"
    }

    fun tensionText(ctx: Context): String {
        val a = ultronVision(ctx)
        return "🌡 Ultron और Vision: " + "%.2f".format(a) + " (" + label(a) + ")"
    }
}
