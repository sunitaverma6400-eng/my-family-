package com.stark.family

import android.content.Context
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Only the relay address and shared token live here. API keys never touch the app. */
private val LANGS = setOf("hi", "en", "hinglish", "auto")

class Prefs(ctx: Context) {
    private companion object {
        /** Shared by every Prefs instance in this process, so a new token saved in Settings reaches the services at once. */
        @Volatile var cachedToken: String? = null
    }
    private val app = ctx.applicationContext
    private val sp = app.getSharedPreferences("stark_prefs", Context.MODE_PRIVATE)

    var relayUrl: String
        get() = sp.getString("relay_url", "") ?: ""
        set(v) { sp.edit().putString("relay_url", v.trim()).apply() }

    /** APP_TOKEN is kept in the Keystore-backed Vault. An old plain-text token is moved over on first read. */
    var token: String
        get() {
            cachedToken?.let { return it }
            val v = try {
                Vault.get(app, "__app_token") ?: run {
                    val legacy = sp.getString("token", "") ?: ""
                    if (legacy.isNotBlank()) {
                        Vault.put(app, "__app_token", legacy)
                        sp.edit().remove("token").apply()
                    }
                    legacy
                }
            } catch (e: Exception) {
                sp.getString("token", "") ?: ""
            }
            cachedToken = v
            return v
        }
        set(v) {
            val t = v.trim()
            cachedToken = t
            try {
                Vault.put(app, "__app_token", t)
                sp.edit().remove("token").apply()
            } catch (e: Exception) {
                sp.edit().putString("token", t).apply()
            }
        }

    /** How many screen-task steps are allowed before the agent must stop (default 30). */
    var agentMaxSteps: Int
        get() = sp.getInt("agent_max", 30).coerceIn(10, 80)
        set(v) { sp.edit().putInt("agent_max", v.coerceIn(10, 80)).apply() }

    /** Apps where the agent never runs (per-app off switch). */
    var blockedPkgs: Set<String>
        get() = HashSet(sp.getStringSet("agent_blocked", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("agent_blocked", HashSet(v)).apply() }

    // ---- context engine: each sensor can be switched on/off ----
    fun sensorOn(key: String): Boolean = sp.getBoolean("sensor_$key", true)
    fun setSensor(key: String, on: Boolean) { sp.edit().putBoolean("sensor_$key", on).apply() }

    /** "home" / "outside" / "" (unknown). Updated by the geofence. */
    var place: String
        get() = sp.getString("place", "") ?: ""
        set(v) { sp.edit().putString("place", v).apply() }

    val hasHome: Boolean get() = sp.getBoolean("has_home", false)
    val homeLat: Double get() = java.lang.Double.longBitsToDouble(sp.getLong("home_lat", 0L))
    val homeLon: Double get() = java.lang.Double.longBitsToDouble(sp.getLong("home_lon", 0L))
    fun setHome(lat: Double, lon: Double) {
        sp.edit().putBoolean("has_home", true)
            .putLong("home_lat", java.lang.Double.doubleToRawLongBits(lat))
            .putLong("home_lon", java.lang.Double.doubleToRawLongBits(lon)).apply()
    }

    /** "seen,off|seen,off|..." for 24 hours: how often the screen was off at each hour (sleep-window guess). */
    var hourStats: String
        get() = sp.getString("hour_stats", "") ?: ""
        set(v) { sp.edit().putString("hour_stats", v).apply() }

    // ---- proactive behaviour + kill switch ----
    /** Kill switch: while true, no rule, suggestion, agent task or tool runs. Survives restarts. */
    var killed: Boolean
        get() = sp.getBoolean("killed", false)
        set(v) { sp.edit().putBoolean("killed", v).apply() }

    // ---- M19: the 15-minute worker compares charging/network with last time to spot a change; also its own heartbeat ----
    var lastCharging: Int
        get() = sp.getInt("last_charging", -1)
        set(v) { sp.edit().putInt("last_charging", v).apply() }
    var lastNetwork: String
        get() = sp.getString("last_network", "") ?: ""
        set(v) { sp.edit().putString("last_network", v).apply() }
    var workerLastRun: Long
        get() = sp.getLong("worker_last_run", 0L)
        set(v) { sp.edit().putLong("worker_last_run", v).apply() }

    /** M20: the last message that got no answer (relay down / model busy), kept so nothing typed or spoken is lost. */
    var unsentChar: String
        get() = sp.getString("unsent_char", "") ?: ""
        set(v) { sp.edit().putString("unsent_char", v).apply() }
    var unsentText: String
        get() = sp.getString("unsent_text", "") ?: ""
        set(v) { sp.edit().putString("unsent_text", v).apply() }

    /** Timed pause for one rule (it stays enabled and is logged as "skipped: paused"). 0 = not paused. */
    fun rulePausedUntil(id: Long): Long = sp.getLong("rule_pause_$id", 0L)
    fun setRulePausedUntil(id: Long, ts: Long) { sp.edit().putLong("rule_pause_$id", ts).apply() }
    fun clearRulePause(id: Long) { sp.edit().remove("rule_pause_$id").apply() }

    var proactiveOn: Boolean
        get() = sp.getBoolean("proactive_on", true)
        set(v) { sp.edit().putBoolean("proactive_on", v).apply() }

    /** Watch app/place habits (stored only on this phone) so the AIs can propose rules. */
    var patternWatch: Boolean
        get() = sp.getBoolean("pattern_watch", true)
        set(v) { sp.edit().putBoolean("pattern_watch", v).apply() }

    /** Quiet hours in minutes after midnight; default 00:00 to 07:00. */
    var quietStart: Int
        get() = sp.getInt("quiet_start", 0)
        set(v) { sp.edit().putInt("quiet_start", ((v % 1440) + 1440) % 1440).apply() }
    var quietEnd: Int
        get() = sp.getInt("quiet_end", 420)
        set(v) { sp.edit().putInt("quiet_end", ((v % 1440) + 1440) % 1440).apply() }

    var dailyLimit: Int
        get() = sp.getInt("daily_limit", 4).coerceIn(1, 12)
        set(v) { sp.edit().putInt("daily_limit", v.coerceIn(1, 12)).apply() }

    /** Ultron starts as an Observer (suggest only). Raising lets him act only with a "yes" each time. */
    var ultronRaised: Boolean
        get() = ultronLevel == 3
        set(v) { ultronLevel = if (v) 3 else 2 }

    /** Ultron's access: 1 = speech only, 2 = Observer (read, search, analyse: the default), 3 = Analyst + approval (plans and delegates; every change needs a yes). */
    var ultronLevel: Int
        get() {
            val v = sp.getInt("ultron_level", -1)
            return if (v in 1..3) v else if (sp.getBoolean("ultron_raised", false)) 3 else 2
        }
        set(v) { sp.edit().putInt("ultron_level", v.coerceIn(1, 3)).putBoolean("ultron_raised", v == 3).apply() }

    /** A tiny screen picture after each agent step, for the Activity log. Never in sensitive apps. */
    var stepThumbs: Boolean
        get() = sp.getBoolean("step_thumbs", true)
        set(v) { sp.edit().putBoolean("step_thumbs", v).apply() }

    /** Meaning-based memory search (vectors made by your own relay). Off = keyword search only. */
    var embeddings: Boolean
        get() = sp.getBoolean("embeddings", true)
        set(v) { sp.edit().putBoolean("embeddings", v).apply() }

    /** Optional: Ultron reviews an answer or fix plan for flaws before it is shown. */
    var ultronReview: Boolean
        get() = sp.getBoolean("ultron_review", false)
        set(v) { sp.edit().putBoolean("ultron_review", v).apply() }

    /** Quiet research on something the user said they will do. Off by default; small daily budget. */
    var proactiveResearch: Boolean
        get() = sp.getBoolean("proactive_research", false)
        set(v) { sp.edit().putBoolean("proactive_research", v).apply() }

    var researchBudget: Int
        get() = sp.getInt("research_budget", 3).coerceIn(1, 10)
        set(v) { sp.edit().putInt("research_budget", v.coerceIn(1, 10)).apply() }

    private fun today(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun researchUsedToday(): Int = if (sp.getString("research_day", "") == today()) sp.getInt("research_used", 0) else 0

    fun noteResearchUsed() {
        sp.edit().putString("research_day", today()).putInt("research_used", researchUsedToday() + 1).apply()
    }

    // ---- voice (M11) ----
    /** Characters speak their replies aloud. */
    var voiceOn: Boolean
        get() = sp.getBoolean("voice_on", true)
        set(v) { sp.edit().putBoolean("voice_on", v).apply() }

    var voiceInChat: Boolean
        get() = sp.getBoolean("voice_in_chat", true)
        set(v) { sp.edit().putBoolean("voice_in_chat", v).apply() }

    /** "device" = the phone's own Hindi voice (works offline); "auto" = the relay's cloud voice first, the phone's voice if it fails. */
    var voiceEngine: String
        get() = sp.getString("voice_engine", "device").let { if (it == "auto") "auto" else "device" }
        set(v) { sp.edit().putString("voice_engine", if (v == "auto") "auto" else "device").apply() }

    var voiceSpeed: Float
        get() = sp.getFloat("voice_speed", 1.0f).coerceIn(0.7f, 1.4f)
        set(v) { sp.edit().putFloat("voice_speed", v.coerceIn(0.7f, 1.4f)).apply() }

    fun voiceName(id: String): String = sp.getString("voice_$id", "") ?: ""
    fun setVoiceName(id: String, v: String) { sp.edit().putString("voice_$id", v).apply() }

    /** "auto" = Whisper through the relay, the phone's recogniser if that fails; "whisper"; "device". */
    var sttEngine: String
        get() = sp.getString("stt_engine", "auto").let { if (it == "whisper" || it == "device") it!! else "auto" }
        set(v) { sp.edit().putString("stt_engine", if (v == "whisper" || v == "device") v else "auto").apply() }

    /** Words the recogniser should expect (names, apps, things you say): comma separated. */
    var vocab: String
        get() = sp.getString("vocab", "") ?: ""
        set(v) { sp.edit().putString("vocab", v.take(400)).apply() }

    /** Calling the characters by name. Off by default (it keeps the microphone service running). */
    var wakeOn: Boolean
        get() = sp.getBoolean("wake_on", false)
        set(v) { sp.edit().putBoolean("wake_on", v).apply() }

    var wakeScreenOnly: Boolean
        get() = sp.getBoolean("wake_screen_only", true)
        set(v) { sp.edit().putBoolean("wake_screen_only", v).apply() }

    var wakeOffline: Boolean
        get() = sp.getBoolean("wake_offline", true)
        set(v) { sp.edit().putBoolean("wake_offline", v).apply() }

    /** Only react when the name is at the start of the sentence (fewer false triggers). */
    var wakeStrict: Boolean
        get() = sp.getBoolean("wake_strict", true)
        set(v) { sp.edit().putBoolean("wake_strict", v).apply() }

    /** Extra spellings, one line per character: "friday: फ्राइडे, फ्रायडे". */
    var wakeExtra: String
        get() = sp.getString("wake_extra", "") ?: ""
        set(v) { sp.edit().putString("wake_extra", v.take(600)).apply() }

    /** Reply language: hi (Devanagari Hindi, default), en, hinglish (Roman), auto (mirror the user). A character can override it. */
    var language: String
        get() = sp.getString("lang", "hi").let { if (it in LANGS) it!! else "hi" }
        set(v) { sp.edit().putString("lang", if (v in LANGS) v else "hi").apply() }

    /** "" means: follow the global setting. */
    fun languageOverride(id: String): String = sp.getString("lang_$id", "").let { if (it in LANGS) it!! else "" }

    fun setLanguageFor(id: String, v: String) { sp.edit().putString("lang_$id", if (v in LANGS) v else "").apply() }

    fun languageFor(id: String): String = languageOverride(id).ifEmpty { language }

    /** True while the user wants the bubble running; the watchdog restarts it if the system killed it. */
    var bubbleWanted: Boolean
        get() = sp.getBoolean("bubble_wanted", false)
        set(v) { sp.edit().putBoolean("bubble_wanted", v).apply() }

    var onboarded: Boolean
        get() = sp.getBoolean("onboarded", false)
        set(v) { sp.edit().putBoolean("onboarded", v).apply() }

    fun charMuted(id: String): Boolean = sp.getBoolean("muted_$id", false)
    fun setCharMuted(id: String, v: Boolean) { sp.edit().putBoolean("muted_$id", v).apply() }

    var mutedTypes: Set<String>
        get() = HashSet(sp.getStringSet("muted_types", emptySet()) ?: emptySet())
        set(v) { sp.edit().putStringSet("muted_types", HashSet(v)).apply() }

    // ---- research / family (M10) ----
    /** JSON {character: {domain: delta}} learned from who answered well; sent with every family question. */
    var talentAdj: String
        get() = sp.getString("talent_adj", "{}") ?: "{}"
        set(v) { sp.edit().putString("talent_adj", v).apply() }

    /** Extra words (comma separated) that must never appear in a web search, e.g. your name. */
    var redactTerms: String
        get() = sp.getString("redact_terms", "") ?: ""
        set(v) { sp.edit().putString("redact_terms", v.take(300)).apply() }

    // ---- household (M12): moods, group chat, reactions ----
    /** JSON {character: {"v": mood -1..1, "ts": when it was set, "seen": last time the user talked to it}}. Only on this phone. */
    var moodsJson: String
        get() = sp.getString("moods", "{}") ?: "{}"
        set(v) { sp.edit().putString("moods", v).apply() }

    /** Other family members may add one short remark after a reply in the family chat (never when urgent or private). */
    var reactionsOn: Boolean
        get() = sp.getBoolean("reactions_on", true)
        set(v) { sp.edit().putBoolean("reactions_on", v).apply() }

    var reactionsPerDay: Int
        get() = sp.getInt("reactions_per_day", 3).coerceIn(0, 10)
        set(v) { sp.edit().putInt("reactions_per_day", v.coerceIn(0, 10)).apply() }

    var lastReaction: Long
        get() = sp.getLong("react_last", 0L)
        set(v) { sp.edit().putLong("react_last", v).apply() }

    private fun dayKey(): String = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())

    fun reactionsUsedToday(): Int = if (sp.getString("react_day", "") == dayKey()) sp.getInt("react_used", 0) else 0

    fun noteReaction() {
        sp.edit().putString("react_day", dayKey()).putInt("react_used", reactionsUsedToday() + 1)
            .putLong("react_last", System.currentTimeMillis()).apply()
    }

    // ---- Family Room (M13) ----
    /** How the family's own conversations reach me: "chat" (text), "voice" (their voices), "both", or "off" (silent + a summary card). */
    var roomMode: String
        get() = (sp.getString("room_mode", "chat") ?: "chat").takeIf { it in setOf("chat", "voice", "both", "off") } ?: "chat"
        set(v) { sp.edit().putString("room_mode", v).apply() }

    /** Master switch ("never" = off). */
    var roomEnabled: Boolean
        get() = sp.getBoolean("room_on", true)
        set(v) { sp.edit().putBoolean("room_on", v).apply() }

    var roomAfterTasks: Boolean
        get() = sp.getBoolean("room_after_tasks", false)
        set(v) { sp.edit().putBoolean("room_after_tasks", v).apply() }

    var roomScheduled: Boolean
        get() = sp.getBoolean("room_sched", false)
        set(v) { sp.edit().putBoolean("room_sched", v).apply() }

    /** Minutes after midnight. */
    var roomMorning: Int
        get() = sp.getInt("room_morning", 8 * 60)
        set(v) { sp.edit().putInt("room_morning", ((v % 1440) + 1440) % 1440).apply() }

    var roomNight: Int
        get() = sp.getInt("room_night", 22 * 60)
        set(v) { sp.edit().putInt("room_night", ((v % 1440) + 1440) % 1440).apply() }

    var roomSpeed: Float
        get() = sp.getFloat("room_speed", 1.0f).coerceIn(0.6f, 1.6f)
        set(v) { sp.edit().putFloat("room_speed", v.coerceIn(0.6f, 1.6f)).apply() }

    var roomMaxChars: Int
        get() = sp.getInt("room_max_chars", 140).coerceIn(60, 300)
        set(v) { sp.edit().putInt("room_max_chars", v.coerceIn(60, 300)).apply() }

    /** Allowed topics, comma separated: task, habits, plans, banter, wellbeing. */
    var roomTopics: String
        get() = sp.getString("room_topics", "task,habits,plans,banter,wellbeing") ?: ""
        set(v) { sp.edit().putString("room_topics", v).apply() }

    fun roomTopicOn(t: String): Boolean = roomTopics.split(',').map { it.trim() }.contains(t)

    fun setRoomTopic(t: String, on: Boolean) {
        val cur = roomTopics.split(',').map { it.trim() }.filter { it.isNotEmpty() && it != t }.toMutableList()
        if (on) cur.add(t)
        roomTopics = cur.joinToString(",")
    }

    /** Family lines per day (every line the characters say counts; my own replies from them are not blocked by it). */
    var roomBudget: Int
        get() = sp.getInt("room_budget", 24).coerceIn(0, 120)
        set(v) { sp.edit().putInt("room_budget", v.coerceIn(0, 120)).apply() }

    fun roomUsedToday(): Int = if (sp.getString("room_day", "") == dayKey()) sp.getInt("room_used", 0) else 0

    fun bumpRoomUsed() { sp.edit().putString("room_day", dayKey()).putInt("room_used", roomUsedToday() + 1).apply() }

    var roomSubs: Boolean
        get() = sp.getBoolean("room_subs", true)
        set(v) { sp.edit().putBoolean("room_subs", v).apply() }

    private fun roomMutedList0(): List<String> = (sp.getString("room_muted", "") ?: "").split(',').map { it.trim() }.filter { it.isNotEmpty() }

    fun roomMutedList(): List<String> = roomMutedList0()

    fun roomMuted(id: String): Boolean = roomMutedList0().contains(id)

    fun setRoomMuted(id: String, on: Boolean) {
        val cur = roomMutedList0().filter { it != id }.toMutableList()
        if (on) cur.add(id)
        sp.edit().putString("room_muted", cur.joinToString(",")).apply()
    }

    /** The last silent-summary card. */
    var roomSummary: String
        get() = sp.getString("room_summary", "") ?: ""
        set(v) { sp.edit().putString("room_summary", v.take(600)).apply() }

    // ---- Stark Tower theme (M14) ----
    /** Turns off every animation of the app's look (loaders, glow sweeps, morphs). Also follows the system "remove animations". */
    var reduceMotion: Boolean
        get() = sp.getBoolean("theme_reduce_motion", false)
        set(v) { sp.edit().putBoolean("theme_reduce_motion", v).apply() }

    /** Text size multiplier for the whole app (0.85 .. 1.4). */
    var textScale: Float
        get() = sp.getFloat("theme_text_scale", 1.0f).coerceIn(0.85f, 1.4f)
        set(v) { sp.edit().putFloat("theme_text_scale", v.coerceIn(0.85f, 1.4f)).apply() }

    var highContrast: Boolean
        get() = sp.getBoolean("theme_high_contrast", false)
        set(v) { sp.edit().putBoolean("theme_high_contrast", v).apply() }

    /** Short sounds for switching character, replies and errors. Off by default. */
    var soundsOn: Boolean
        get() = sp.getBoolean("theme_sounds", false)
        set(v) { sp.edit().putBoolean("theme_sounds", v).apply() }

    var hapticsOn: Boolean
        get() = sp.getBoolean("theme_haptics", true)
        set(v) { sp.edit().putBoolean("theme_haptics", v).apply() }

    /** Glow, HUD grid and scan sweep behind the screens (auto-off on weak phones and in battery saver). */
    var effectsOn: Boolean
        get() = sp.getBoolean("theme_effects", true)
        set(v) { sp.edit().putBoolean("theme_effects", v).apply() }

    /** Open the app on the Tower (the home screen) instead of the chat. */
    var towerHome: Boolean
        get() = sp.getBoolean("tower_home", true)
        set(v) { sp.edit().putBoolean("tower_home", v).apply() }

    /** Your own edited JSON for one character's theme pack ("" = the built-in one). */
    fun themeOverride(id: String): String = sp.getString("theme_override_$id", "") ?: ""

    fun setThemeOverride(id: String, json: String) { sp.edit().putString("theme_override_$id", json).apply() }

    // ---- Looks (M15): stylized / hologram / realistic 3D ----
    /** The look for every character without its own choice: "stylized", "hologram" or "realistic". */
    var lookMode: String
        get() = sp.getString("look_mode", "stylized") ?: "stylized"
        set(v) { sp.edit().putString("look_mode", v).apply() }

    /** One character's own look: "" = default (Jarvis, Ultron and Vision start as holograms), "global" = follow the global look, or a mode name. */
    fun lookOverride(id: String): String = sp.getString("look_override_$id", "") ?: ""

    fun setLookOverride(id: String, v: String) { sp.edit().putString("look_override_$id", v).apply() }

    /** Lets the app lower the look by itself on weak phones, battery saver, low battery, heat, or when drawing is too slow. */
    var autoQuality: Boolean
        get() = sp.getBoolean("look_auto_quality", true)
        set(v) { sp.edit().putBoolean("look_auto_quality", v).apply() }

    /** Highest frames per second for hologram / 3D drawing. 0 = automatic (30, or 20 on low battery). */
    var fpsCap: Int
        get() = sp.getInt("look_fps_cap", 0).let { if (it == 0 || it in 10..60) it else 0 }
        set(v) { sp.edit().putInt("look_fps_cap", v).apply() }

    /** Use your own assets/models/<id>.glb files in the realistic mode when they exist. */
    var useModels: Boolean
        get() = sp.getBoolean("look_use_models", true)
        set(v) { sp.edit().putBoolean("look_use_models", v).apply() }

    // ---- Family dynamics (M16) ----
    /** Relationships drift (tension rises after arguments, eases when Vision is right) and slowly return to normal. Words only. */
    var dynamicsOn: Boolean
        get() = sp.getBoolean("dyn_on", true)
        set(v) { sp.edit().putBoolean("dyn_on", v).apply() }

    /** When I sound tired or it is very late, the family gets gentle: no Ultron sparring, Vision and Jarvis take over. */
    var softOn: Boolean
        get() = sp.getBoolean("dyn_soft", true)
        set(v) { sp.edit().putBoolean("dyn_soft", v).apply() }

    /** JSON {"ultron>vision": {"v": drift -0.4..0.4, "ts": when}}: how far each relationship has moved from its starting value. */
    var dynJson: String
        get() = sp.getString("dyn_offsets", "{}") ?: "{}"
        set(v) { sp.edit().putString("dyn_offsets", v).apply() }

    /** The last time my own words sounded tired or low (a few hours of gentleness follow). */
    var lastTiredTs: Long
        get() = sp.getLong("dyn_tired_ts", 0L)
        set(v) { sp.edit().putLong("dyn_tired_ts", v).apply() }

    /** Offer the Ultron-Vision debate (a notification, never a surprise voice) when I ask a decision or values question. */
    var debateOn: Boolean
        get() = sp.getBoolean("debate_on", true)
        set(v) { sp.edit().putBoolean("debate_on", v).apply() }

    var debateLast: Long
        get() = sp.getLong("debate_last", 0L)
        set(v) { sp.edit().putLong("debate_last", v).apply() }

    var lastDebateTopic: String
        get() = sp.getString("debate_topic", "") ?: ""
        set(v) { sp.edit().putString("debate_topic", v).apply() }

    fun debateOffersToday(): Int = if (sp.getString("debate_day", "") == dayKey()) sp.getInt("debate_used", 0) else 0

    fun noteDebateOffer() {
        sp.edit().putString("debate_day", dayKey()).putInt("debate_used", debateOffersToday() + 1)
            .putLong("debate_last", System.currentTimeMillis()).apply()
    }

    // ---- Battery guard (M16) ----
    /** Lets the app slow its own background work down by itself when the battery is low, the phone is hot, or battery saver is on. */
    var guardOn: Boolean
        get() = sp.getBoolean("guard_on", true)
        set(v) { sp.edit().putBoolean("guard_on", v).apply() }

    /** Pause "name se bulana" listening at night (quiet hours) while the screen is off. */
    var wakeNightPause: Boolean
        get() = sp.getBoolean("guard_wake_night", true)
        set(v) { sp.edit().putBoolean("guard_wake_night", v).apply() }

    /** JSON {"day": "yyyy-MM-dd", "c": {"wake": 12, ...}}: how often each part of the app woke up today. */
    var guardCounts: String
        get() = sp.getString("guard_counts", "") ?: ""
        set(v) { sp.edit().putString("guard_counts", v).apply() }

    /** JSON [[time, battery %, charging 0/1, profile 0..2], ...] about every 15 minutes, the last 24 hours. */
    var guardLog: String
        get() = sp.getString("guard_log", "[]") ?: "[]"
        set(v) { sp.edit().putString("guard_log", v).apply() }
}
