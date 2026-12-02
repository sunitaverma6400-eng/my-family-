package com.stark.family

import android.content.Context
import kotlinx.coroutines.CancellationException
import org.json.JSONObject

/**
 * How each character feels today (-1 sad .. +1 happy). Praise, finished tasks and being talked to lift it; scolding and failed
 * tasks lower it; it drifts back to neutral (half-life 12 hours) and dips a little if the user has not spoken to that character
 * for days. It only colours the words (the relay adds a tone hint) and the house screen: it never changes what a character
 * may do, and a sad character is never rude and never makes the user feel guilty. Stored only on this phone.
 */
object Mood {
    private val PRAISE = Regex("शाबाश|शाबास|धन्यवाद|शुक्रिया|थैंक|बहुत अच्छा|बढ़िया|बढ़ीया|कमाल|well done|good job|great|thanks|thank you|awesome", RegexOption.IGNORE_CASE)
    private val SCOLD = Regex("बेकार|बकवास|बेवकूफ़|बेवकूफ|नालायक|stupid|useless|worthless|idiot", RegexOption.IGNORE_CASE)
    private const val HALF_LIFE_H = 12.0
    private const val IGNORED_AFTER_MS = 3L * 86_400_000L

    private fun load(ctx: Context): JSONObject = try { JSONObject(Prefs(ctx).moodsJson) } catch (_: Exception) { JSONObject() }

    private fun decayed(o: JSONObject?, now: Long): Double {
        if (o == null) return 0.0
        val hours = ((now - o.optLong("ts", now)) / 3_600_000.0).coerceAtLeast(0.0)
        return o.optDouble("v", 0.0) * Math.pow(0.5, hours / HALF_LIFE_H)
    }

    /** Current mood of a character, -1..1. */
    fun get(ctx: Context, id: String): Float {
        val now = System.currentTimeMillis()
        val o = load(ctx).optJSONObject(id)
        var v = decayed(o, now)
        val seen = o?.optLong("seen", 0L) ?: 0L
        if (seen > 0L && now - seen > IGNORED_AFTER_MS) v -= 0.2  // ignored for days
        return v.toFloat().coerceIn(-1f, 1f)
    }

    private fun write(ctx: Context, id: String, v: Double, touch: Boolean) {
        val all = load(ctx)
        val now = System.currentTimeMillis()
        val old = all.optJSONObject(id)
        val o = JSONObject().put("v", v.coerceIn(-1.0, 1.0)).put("ts", now).put("seen", if (touch) now else (old?.optLong("seen", 0L) ?: 0L))
        all.put(id, o)
        Prefs(ctx).moodsJson = all.toString()
    }

    fun bump(ctx: Context, id: String, delta: Double) {
        val old = load(ctx).optJSONObject(id)
        write(ctx, id, decayed(old, System.currentTimeMillis()) + delta, false)
    }

    /** The user just talked to this character (a small lift, and "not ignored" again). */
    fun touch(ctx: Context, id: String) {
        val old = load(ctx).optJSONObject(id)
        write(ctx, id, decayed(old, System.currentTimeMillis()) + 0.03, true)
    }

    /** Praise lifts, scolding lowers (words only; one change per message). */
    fun fromUserText(ctx: Context, id: String, text: String) {
        if (PRAISE.containsMatchIn(text)) bump(ctx, id, 0.2)
        else if (SCOLD.containsMatchIn(text)) bump(ctx, id, -0.2)
    }

    fun taskResult(ctx: Context, id: String, ok: Boolean) = bump(ctx, id, if (ok) 0.06 else -0.15)

    fun emoji(v: Float): String = when {
        v >= 0.5f -> "😄"
        v >= 0.2f -> "🙂"
        v <= -0.5f -> "😞"
        v <= -0.2f -> "😕"
        else -> "😐"
    }

    fun label(v: Float): String = when {
        v >= 0.5f -> "बहुत ख़ुश"
        v >= 0.2f -> "ख़ुश"
        v <= -0.5f -> "उदास"
        v <= -0.2f -> "थोड़ा उदास"
        else -> "सामान्य"
    }
}

/** Group chat: who answers (named, or Jarvis decides) and the occasional short remark from another family member. */
object Household {
    class Route(val id: String, val how: String, val command: String, val announce: String)
    class Reaction(val who: String, val text: String)

    /** null = the relay could not be reached (the caller lets Jarvis answer). */
    suspend fun route(ctx: Context, text: String): Route? {
        val p = Prefs(ctx)
        val j = RelayClient().route(p.relayUrl, p.token, text, Talent.adjustments(ctx)) ?: return null
        val id = j.optString("character")
        if (Characters.all.none { it.id == id }) return null
        return Route(id, j.optString("how"), j.optString("command"), j.optString("announce"))
    }

    /** Rate-limited (a few a day, minutes apart), never during a screen task, never with the kill switch on. Quiet is normal. */
    suspend fun react(ctx: Context, speaker: String, userText: String, replyText: String): Reaction? {
        val p = Prefs(ctx)
        if (!p.reactionsOn || KillSwitch.on(ctx) || OverlayService.taskRunning || !PowerGuard.autoTalkAllowed(ctx)) return null
        if (p.reactionsUsedToday() >= p.reactionsPerDay) return null
        if (System.currentTimeMillis() - p.lastReaction < 10 * 60_000L) return null
        if (p.relayUrl.isBlank() || p.token.isBlank()) return null
        return try {
            val j = RelayClient().react(p.relayUrl, p.token, speaker, userText, replyText) ?: return null
            val r = j.optJSONObject("reaction") ?: return null
            val who = r.optString("who")
            val text = r.optString("text").trim()
            if (text.isEmpty() || Characters.all.none { it.id == who } || who == speaker) return null
            p.noteReaction()
            Reaction(who, text)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
    }
}
