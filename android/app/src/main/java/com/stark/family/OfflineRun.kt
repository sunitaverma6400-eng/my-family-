package com.stark.family

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Runs one phone-only command (see [OfflineIntent]) for BOTH the in-app chat and the floating bubble, so the two cannot
 * drift apart. Same rules everywhere: the kill switch wins; an app is never guessed (it must exist on this phone, and a
 * loose name match is confirmed by its real name first); the confirm step is asked for anything uncertain or risky.
 *
 * [ask] shows a confirm question and returns the answer; [say] writes a line to the screen. Returns true if the message was
 * handled here (done, or refused by the person), false if not (the caller keeps it as unsent or carries on).
 */
object OfflineRun {
    suspend fun run(
        ctx: Context, text: String, who: String, why: String,
        ask: suspend (String) -> Boolean, say: (String) -> Unit,
    ): Boolean {
        val parsed = OfflineIntent.parse(text) ?: return false
        if (KillSwitch.on(ctx)) {
            say("⛔ kill switch चालू है: कोई क्रिया नहीं हुई।")
            return false
        }
        var c = parsed
        if (parsed.name == "open_app") {
            val hit = withContext(Dispatchers.IO) { Tools.findApp(ctx, parsed.args.optString("app")) } ?: return false
            if (!hit.exact) c = parsed.copy(args = JSONObject().put("app", hit.label), confirm = true)
        }
        val call = c
        val plan = withContext(Dispatchers.IO) { Tools.plan(ctx, call, who) }
        say("📴 $why, पर यह सीधे फ़ोन पर हो सकता है (बिना AI): ${plan.description}")
        if (call.confirm || plan.risk != Risk.LOW || Tools.needsConfirm(call)) {
            if (!ask(plan.description)) {
                say("✗ रद्द किया: ${plan.description}")
                return true
            }
        }
        val res = plan.run()
        if (res.ok) Proactive.logTool(ctx, call.name, call.args)
        say((if (res.ok) "✓ " else "✗ ") + res.message)
        return true
    }
}
