package com.stark.family

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.Calendar

/** Who takes part in a scene and how it was set up (decided by the relay: relationships, topic, talent, my mutes). */
class SceneInfo(
    val type: String, val label: String, val topic: String, val participants: List<String>, val opener: String,
    val maxTurns: Int, val actor: String,
)

/**
 * The Family Room: the family talks among themselves about something real (a task that just finished, what they noticed,
 * plans, the morning/night briefing, banter) and I can watch, listen, or cut in at any moment.
 *
 * One line at a time: the relay writes ONE line per request (low priority, so it never takes quota from my own requests),
 * the next line is already being written while the current one is spoken, and every line is shown on screen. Nothing is
 * hidden and nothing is acted on: scenes are words only. Everything said is saved as an episode in memory.
 * It never runs during a call, while driving, during a screen task, in quiet hours (for automatic scenes), with the kill
 * switch on, or past the daily budget.
 */
object Room {
    /** who = a character id, "user" (me) or "system" (a note from the app). */
    class Line(val who: String, val text: String)

    val lines = mutableStateListOf<Line>()
    var scene by mutableStateOf<SceneInfo?>(null)
    var running by mutableStateOf(false)
    var current by mutableStateOf("")
    var status by mutableStateOf("")
    var summary by mutableStateOf("")
    var modeState by mutableStateOf("chat")

    /** The Room screen is on screen (so a finished scene needs no notification). */
    @Volatile var screenOpen = false

    /** true while I am typing: the family waits for me instead of talking over me. */
    @Volatile var hold = false

    /** Set by the view model: what to do with my in-the-middle remark (a note/plan/decision is saved, a rule is shown for approval). */
    var onProposal: ((String, String) -> Unit)? = null

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    @Volatile private var pendingUser: String? = null

    private val TOPIC_OF = mapOf(
        "debrief" to "task", "noticed" to "habits", "planning" to "plans", "morning" to "plans", "night" to "wellbeing", "banter" to "banter",
        "debate" to "plans",
    )

    private class Turn(
        val speaker: String, val text: String, val tts: String, val end: Boolean, val why: String, val degraded: Boolean,
        val retry: Int, val proposalKind: String, val proposalText: String,
        val deltas: JSONArray?, val event: String,
    )

    // ---------------- modes ----------------

    fun modeLabel(m: String): String = when (m) {
        "voice" -> "🔊 आवाज़"
        "both" -> "💬🔊 दोनों"
        "off" -> "🔕 सिर्फ़ सार"
        else -> "💬 चैट"
    }

    fun setMode(ctx: Context, m: String) {
        Prefs(ctx).roomMode = m
        modeState = m
        if (m == "chat" || m == "off") Speaker.stop()
    }

    /** chat -> voice -> both -> off -> chat. Used by the notification, the overlay and the room itself. Returns the new label. */
    fun cycleMode(ctx: Context): String {
        val order = listOf("chat", "voice", "both", "off")
        val next = order[(order.indexOf(Prefs(ctx).roomMode) + 1) % order.size]
        setMode(ctx, next)
        return modeLabel(next)
    }

    fun note(text: String) = addLine(Line("system", text))

    private fun addLine(l: Line) {
        lines.add(l)
        while (lines.size > 200) lines.removeAt(0)
    }

    // ---------------- when it may run ----------------

    private fun inCall(ctx: Context): Boolean = try {
        val m = ctx.getSystemService(AudioManager::class.java).mode
        m == AudioManager.MODE_IN_CALL || m == AudioManager.MODE_IN_COMMUNICATION || m == AudioManager.MODE_RINGTONE
    } catch (e: Exception) {
        false
    }

    private fun minuteNow(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    /** Why a scene may not run right now (null = it may). [automatic] scenes also respect quiet hours. */
    fun blockedReason(ctx: Context, automatic: Boolean): String? {
        val app = ctx.applicationContext
        val p = Prefs(app)
        if (KillSwitch.on(app)) return "⛔ kill switch चालू है"
        if (!p.roomEnabled) return "परिवार का कमरा बंद है (⚙ में चालू कीजिए)"
        if (p.relayUrl.isBlank() || p.token.isBlank()) return "पहले ऐप की सेटिंग में Relay URL और टोकन डालिए"
        if (inCall(app)) return "फ़ोन कॉल पर है, इसलिए परिवार चुप है"
        if (ActivityTracker.current(app) == "vehicle") return "आप सफ़र में लगते हैं, इसलिए परिवार चुप है"
        if (OverlayService.taskRunning) return "अभी कोई स्क्रीन-काम चल रहा है"
        if (automatic && Proactive.inQuiet(p, minuteNow())) return "शांत घंटे चल रहे हैं"
        if (automatic && !PowerGuard.autoTalkAllowed(app)) return "🔋 बैटरी बचत चालू है, इसलिए अपने-आप की बातचीत बंद है"
        return null
    }

    // ---------------- starting, stopping, cutting in ----------------

    fun start(ctx: Context, type: String, topic: String = "", actor: String = "", automatic: Boolean = false, firstUser: String? = null): Boolean {
        val app = ctx.applicationContext
        if (running) {
            status = "बातचीत पहले से चल रही है"
            return false
        }
        val p = Prefs(app)
        val key = TOPIC_OF[type] ?: ""
        if (key.isNotEmpty() && !p.roomTopicOn(key)) {
            status = "यह विषय बंद है (⚙ → विषय)"
            return false
        }
        blockedReason(app, automatic)?.let { status = it; return false }
        if (firstUser == null && p.roomUsedToday() >= p.roomBudget) {
            status = "आज का परिवार-बातचीत बजट पूरा हो गया (⚙ में बढ़ा सकते हैं)"
            return false
        }
        running = true
        status = "बातचीत की तैयारी…"
        job = scope.launch {
            try {
                runScene(app, type, topic, actor, automatic, firstUser)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                status = "बातचीत रुक गई (${e.javaClass.simpleName})"
            } finally {
                running = false
                current = ""
                Speaker.speedMul = 1f
            }
        }
        return true
    }

    fun stop() {
        pendingUser = null
        job?.cancel()
        job = null
        Speaker.stop()
        running = false
        current = ""
        status = "बातचीत रोक दी"
    }

    /** I cut in (by voice or text). Speech stops at once; my line goes to the top of the queue and the family answers it. */
    fun interject(ctx: Context, text: String): Boolean {
        val t = text.trim()
        if (t.isEmpty()) return false
        val app = ctx.applicationContext
        Speaker.stop()
        addLine(Line("user", t))
        if (running) {
            pendingUser = t
            status = "आपकी बात सुन रहे हैं…"
            return true
        }
        return start(app, "free", t.take(120), "", false, t)
    }

    /** A screen task just finished: the family may talk about it (only if I allowed that). */
    fun afterTask(ctx: Context, who: String, goal: String, taskStatus: String) {
        val app = ctx.applicationContext
        val p = Prefs(app)
        val forgave = if (taskStatus != "stopped") Dynamics.afterTask(app, who, taskStatus == "ok") else false
        if (!p.roomEnabled || !p.roomAfterTasks || taskStatus == "stopped") return
        val mark = if (forgave) " — " + Dynamics.FORGIVE_MARK + " के बाद इस बार सही" else ""
        start(app, "debrief", "काम: " + goal.take(100) + (if (taskStatus == "ok") " (पूरा हुआ)" else " (पूरा नहीं हुआ)") + mark, who, true)
    }

    // ---------------- the scene ----------------

    private suspend fun fetch(app: Context, sc: SceneInfo, transcript: List<Pair<String, String>>, idx: Int, maxTurns: Int): Turn? {
        val p = Prefs(app)
        val tr = JSONArray()
        transcript.takeLast(12).forEach { tr.put(JSONObject().put("who", it.first).put("text", it.second)) }
        val scj = JSONObject().put("type", sc.type).put("topic", sc.topic).put("participants", JSONArray(sc.participants))
            .put("opener", sc.opener).put("max_turns", maxTurns)
        val last = transcript.lastOrNull()?.second ?: ""
        val mem: List<String> = try {
            MemoryRepo.get(app).relevant(sc.topic + " " + last, "jarvis").take(8)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            emptyList()
        }
        val ctxJson: JSONObject = try { Tools.context(app) } catch (e: Exception) { JSONObject() }
        val j0: JSONObject? = try {
            RelayClient().sceneTurn(
                p.relayUrl, p.token, scj, tr, idx, p.roomMutedList(), p.roomMaxChars, Talent.adjustments(app), mem, ctxJson,
                Dynamics.payload(app, sc.participants),
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            null
        }
        val j = j0 ?: return null
        val pr = j.optJSONObject("proposal")
        return Turn(
            speaker = j.optString("speaker"), text = j.optString("text").trim(), tts = j.optString("tts"), end = j.optBoolean("end"),
            why = j.optString("why"), degraded = j.optBoolean("degraded"), retry = j.optInt("retry_after_s", 10),
            proposalKind = pr?.optString("kind").orEmpty(), proposalText = pr?.optString("text").orEmpty(),
            deltas = j.optJSONArray("deltas"), event = j.optString("event"),
        )
    }

    private suspend fun runScene(app: Context, type: String, topic: String, actor: String, automatic: Boolean, firstUser: String?) {
        val p = Prefs(app)
        if (automatic) {
            Speaker.awaitDone(15_000)  // let the character finish reporting first
            delay(1200)
        }
        val pj = RelayClient().scenePlan(
            p.relayUrl, p.token, type, topic, actor, p.roomMutedList(), 6, System.currentTimeMillis().toString(),
            Dynamics.payload(app, emptyList()),
        )
        val sj = pj?.optJSONObject("scene")
        if (sj == null) {
            status = if (pj == null) "Relay से बात नहीं हो पाई" else "बातचीत के लिए कम से कम दो किरदार चाहिए (म्यूट जाँचिए)"
            return
        }
        val parts = sj.optJSONArray("participants")
        val sc = SceneInfo(
            type = sj.optString("type", type), label = sj.optString("label", "बातचीत"), topic = sj.optString("topic", topic),
            participants = (0 until (parts?.length() ?: 0)).map { parts!!.getString(it) }.filter { id -> Characters.all.any { it.id == id } },
            opener = sj.optString("opener"), maxTurns = sj.optInt("max_turns", 6), actor = sj.optString("actor"),
        )
        if (sc.participants.size < 2) {
            status = "बातचीत के लिए कम से कम दो किरदार चाहिए"
            return
        }
        scene = sc
        addLine(Line("system", "▶ ${sc.label}: ${sc.topic}"))
        if ((p.roomMode == "voice" || p.roomMode == "both") && !p.voiceOn) {
            addLine(Line("system", "🔇 आवाज़ बंद है (मुख्य सेटिंग), इसलिए अभी सिर्फ़ चैट में दिखा रहा हूँ।"))
        }
        Speaker.speedMul = p.roomSpeed

        val transcript = mutableListOf<Pair<String, String>>()
        var maxTurns = sc.maxTurns
        if (firstUser != null) {
            transcript.add("user" to firstUser)
            maxTurns = 3  // my remark opens a short scene: a direct answer, then a couple of comments
        }
        var idx = 0
        var failures = 0
        var pre: Deferred<Turn?>? = null
        status = ""
        try {
            coroutineScope {
                while (idx < maxTurns && isActive) {
                    val why = blockedReason(app, automatic)
                    if (why != null) {
                        status = why
                        break
                    }
                    if (Ears.listening || hold) {  // I am speaking or typing: wait for me
                        delay(300)
                        continue
                    }
                    val u = pendingUser
                    if (u != null) {
                        pendingUser = null
                        pre?.cancel()
                        pre = null
                        Speaker.stop()
                        transcript.add("user" to u)
                        maxTurns = idx + 3
                    } else if (p.roomUsedToday() >= p.roomBudget) {
                        status = "आज का परिवार-बातचीत बजट पूरा हो गया"
                        break
                    }
                    val t = pre?.await() ?: fetch(app, sc, transcript, idx, maxTurns)
                    pre = null
                    if (t == null || t.degraded || (t.speaker.isNotEmpty() && Characters.all.none { it.id == t.speaker })) {
                        failures++
                        if (failures >= 3) {
                            status = "⏸ Relay अभी व्यस्त है; थोड़ी देर बाद फिर शुरू कीजिए"
                            break
                        }
                        delay(((t?.retry ?: 8) * 1000L).coerceIn(4_000L, 20_000L))
                        continue
                    }
                    failures = 0
                    if (t.proposalKind.isNotEmpty() && t.proposalText.isNotBlank()) onProposal?.invoke(t.proposalKind, t.proposalText)
                    if (t.why == "private_topic") {
                        addLine(Line("system", "🔒 यह निजी विषय लगा, इसलिए परिवार इस पर आपस में बात नहीं करेगा।"))
                        break
                    }
                    if (t.text.isBlank()) {  // skipped or repeated: it still counts as a turn, so nothing can loop forever
                        if (t.end) break
                        idx++
                        continue
                    }
                    transcript.add(t.speaker to t.text)
                    addLine(Line(t.speaker, t.text))
                    current = t.speaker
                    p.bumpRoomUsed()
                    PowerGuard.count("family")
                    Dynamics.applyDeltas(app, t.deltas)
                    if (t.event == "vision_right") addLine(Line("system", "🤝 Ultron ने मजबूरी में माना कि इस बार Vision सही था।"))
                    idx++
                    val finished = t.end || idx >= maxTurns
                    if (!finished) pre = async { fetch(app, sc, transcript.toList(), idx, maxTurns) }  // written while this line is spoken
                    val mode = p.roomMode
                    if ((mode == "voice" || mode == "both") && p.voiceOn) {
                        Speaker.speak(app, t.speaker, t.text, t.tts)
                        Speaker.awaitDone(45_000)
                    } else if (mode != "off") {
                        delay(((1200L + t.text.length * 22L) / p.roomSpeed).toLong().coerceAtMost(5_000L))
                    }
                    if (t.end) break
                }
            }
        } finally {
            pre?.cancel()
        }
        if (sc.type == "debate" && transcript.any { it.first != "user" }) {
            addLine(Line("system", Dynamics.tensionText(app)))
        }
        finish(app, sc, transcript)
    }

    private fun firstSentence(s: String): String {
        val i = s.indexOfFirst { it == '।' || it == '.' || it == '!' || it == '?' }
        return (if (i in 10..110) s.substring(0, i + 1) else s.take(110)).trim()
    }

    private fun buildSummary(sc: SceneInfo, tr: List<Pair<String, String>>): String {
        val last = LinkedHashMap<String, String>()
        tr.forEach { if (it.first != "user") { last.remove(it.first); last[it.first] = it.second } }
        val bullets = last.entries.toList().takeLast(3).joinToString("\n") { "• ${Characters.byId(it.key).name}: ${firstSentence(it.value)}" }
        return "🏠 ${sc.label}: ${sc.topic}\n$bullets"
    }

    private suspend fun finish(app: Context, sc: SceneInfo, tr: List<Pair<String, String>>) {
        if (tr.none { it.first != "user" }) return
        val body = tr.joinToString("\n") { (if (it.first == "user") "उपयोगकर्ता" else Characters.byId(it.first).name) + ": " + it.second }
        try {
            MemoryRepo.get(app).addEpisode("family", "[परिवार की बातचीत: ${sc.label} — ${sc.topic}]", body.take(1500), "scene")
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) { }
        val sum = buildSummary(sc, tr)
        summary = sum
        Prefs(app).roomSummary = sum
        if (!screenOpen || Prefs(app).roomMode == "off") notifyRoom(app, 7310, "परिवार की बातचीत हुई", sum, null)
    }

    // ---------------- notifications ----------------

    private const val CH = "stark_room"

    fun notifyRoom(app: Context, id: Int, title: String, text: String, openScene: String?) {
        try {
            val nm = app.getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel(CH, "परिवार का कमरा", NotificationManager.IMPORTANCE_LOW))
            val open = Intent(app, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                .putExtra("open_room", true)
            if (openScene != null) open.putExtra("room_scene", openScene)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            val openPi = PendingIntent.getActivity(app, id, open, flags)
            val cyclePi = PendingIntent.getBroadcast(app, 7399, Intent(app, RoomReceiver::class.java).setAction(RoomScheduler.ACTION_CYCLE), flags)
            @Suppress("DEPRECATION")
            val n = Notification.Builder(app, CH)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(text.lineSequence().first().take(80))
                .setStyle(Notification.BigTextStyle().bigText(text))
                .setContentIntent(openPi)
                .setAutoCancel(true)
                .addAction(Notification.Action.Builder(android.R.drawable.ic_lock_silent_mode, "मोड: ${modeLabel(Prefs(app).roomMode)} → बदलो", cyclePi).build())
                .build()
            nm.notify(id, n)
        } catch (_: Exception) { }
    }
}

/** Morning and night briefings at the times I chose: a notification (tap to watch), never a surprise voice from the background. */
object RoomScheduler {
    const val ACTION = "com.stark.family.ROOM_SCENE"
    const val ACTION_CYCLE = "com.stark.family.ROOM_CYCLE"

    private fun pending(app: Context, type: String, code: Int): PendingIntent = PendingIntent.getBroadcast(
        app, code, Intent(app, RoomReceiver::class.java).setAction(ACTION).putExtra("type", type),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    private fun nextAt(minutes: Int): Long {
        val c = Calendar.getInstance()
        c.set(Calendar.HOUR_OF_DAY, minutes / 60)
        c.set(Calendar.MINUTE, minutes % 60)
        c.set(Calendar.SECOND, 0)
        c.set(Calendar.MILLISECOND, 0)
        if (c.timeInMillis <= System.currentTimeMillis() + 1000L) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    /** (Re)sets both alarms from the settings; call after any change, at app start and after a reboot. */
    fun arm(ctx: Context) {
        val app = ctx.applicationContext
        val p = Prefs(app)
        val am = app.getSystemService(AlarmManager::class.java) ?: return
        for ((type, code) in listOf("morning" to 7301, "night" to 7302)) {
            val pi = pending(app, type, code)
            try { am.cancel(pi) } catch (_: Exception) { }
            if (!p.roomEnabled || !p.roomScheduled) continue
            if (!p.roomTopicOn(if (type == "morning") "plans" else "wellbeing")) continue
            val minutes = if (type == "morning") p.roomMorning else p.roomNight
            try { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextAt(minutes), pi) } catch (_: Exception) { }
        }
    }

    fun fired(ctx: Context, type: String) {
        val app = ctx.applicationContext
        arm(app)  // tomorrow's alarm
        val p = Prefs(app)
        if (!p.roomEnabled || !p.roomScheduled || KillSwitch.on(app)) return
        val cal = Calendar.getInstance()
        if (Proactive.inQuiet(p, cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE))) return
        val title = if (type == "night") "🌙 रात की बातचीत तैयार है" else "🌅 सुबह की बातचीत तैयार है"
        Room.notifyRoom(app, if (type == "night") 7302 else 7301, title, "परिवार आज के बारे में बात करने को तैयार है। खोलिए, देखिए या सुनिए।", type)
    }
}

class RoomReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        when (intent.action) {
            RoomScheduler.ACTION -> RoomScheduler.fired(ctx, intent.getStringExtra("type") ?: "morning")
            RoomScheduler.ACTION_CYCLE -> Toast.makeText(ctx, "परिवार का कमरा: " + Room.cycleMode(ctx), Toast.LENGTH_SHORT).show()
        }
    }
}
