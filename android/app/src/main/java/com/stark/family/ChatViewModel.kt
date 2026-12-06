package com.stark.family

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.ui.graphics.Color
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class Character(val id: String, val name: String, val accent: Color, val accent2: Color)

object Characters {
    val JARVIS = Character("jarvis", "Jarvis", Color(0xFF2BB8FF), Color(0xFF8FE3FF))
    val FRIDAY = Character("friday", "Friday", Color(0xFF19E3D0), Color(0xFF9DFFF3))
    val EDITH = Character("edith", "Edith", Color(0xFFDDE6F0), Color(0xFF6FD3FF))
    val VISION = Character("vision", "Vision", Color(0xFFA56BFF), Color(0xFFE0C7FF))
    val ULTRON = Character("ultron", "Ultron", Color(0xFFFF2A2A), Color(0xFFFF8A80))
    val DUME = Character("dume", "Dum-E", Color(0xFFFFB300), Color(0xFFFFE082))
    val U = Character("u", "U", Color(0xFF34E66B), Color(0xFFB6FFC9))
    val KAREN = Character("karen", "Karen", Color(0xFFFF3FA4), Color(0xFFFFB3DC))
    val all = listOf(JARVIS, FRIDAY, EDITH, VISION, ULTRON, DUME, U, KAREN)
    fun byId(id: String): Character = all.firstOrNull { it.id == id } ?: JARVIS
}

enum class Kind { USER, AI, NOTE }

data class Msg(val kind: Kind, val text: String, val meta: String = "", val who: String = "")

class ChatViewModel(app: Application) : AndroidViewModel(app) {
    private val prefs = Prefs(app)
    private val client = RelayClient()
    private val histories = mutableMapOf<String, SnapshotStateList<Msg>>()
    private val repo = MemoryRepo.get(app)

    var character by mutableStateOf(Characters.JARVIS)
    var relayUrl by mutableStateOf(prefs.relayUrl)
    var token by mutableStateOf(prefs.token)
    var busy by mutableStateOf(false)
    var waking by mutableStateOf(false)
    var showSettings by mutableStateOf(prefs.relayUrl.isBlank() || prefs.token.isBlank())
    var brainText by mutableStateOf<String?>(null)
    var showMemory by mutableStateOf(false)
    var showActivity by mutableStateOf(false)
    var showSkills by mutableStateOf(false)
    var showTools by mutableStateOf(false)   // M23: the 🧰 tools screen
    var showRules by mutableStateOf(false)
    /** The Tower is the home screen (if I have not turned that off and the relay is already set up). */
    var showHouse by mutableStateOf(false)
    /** M22: the main dashboard is the home screen (same condition the Tower used to have). Back from the chat returns to it. */
    val dashEnabled: Boolean = prefs.towerHome
    var showDash by mutableStateOf(prefs.towerHome && prefs.relayUrl.isNotBlank() && prefs.token.isNotBlank())
    /** M22: a character's own home page is open (its id), or null. */
    var showChar by mutableStateOf<String?>(null)
    /** M22: a starter sentence for the chat box (tiles on a character page); the chat takes it once and clears it. */
    var draft by mutableStateOf("")
    var showTheme by mutableStateOf(false)
    var showRoom by mutableStateOf(false)
    /** M18: the Command Center dashboard. */
    var showCommand by mutableStateOf(false)
    /** M20: the Security Center. */
    var showSecurity by mutableStateOf(false)

    /** A scene asked for by a notification ("सुबह की बातचीत तैयार है"): started when the room opens. */
    var pendingRoomScene by mutableStateOf<String?>(null)

    /** A risky phone action (a call...) waiting for my yes/no in the main chat. Nothing runs before the answer. */
    var confirm by mutableStateOf<Pending?>(null)
    private val FAMILY = "_family"

    /** Family chat: one shared conversation with the whole household. Named -> that character; otherwise Jarvis decides. */
    var inFamily by mutableStateOf(false)
    var showSetup by mutableStateOf(!prefs.onboarded)
    var showAssist by mutableStateOf(false)

    /** The kill switch: while on, no rule, suggestion, agent task or tool runs. */
    val killed: Boolean get() = KillSwitch.state

    fun toggleKill() {
        if (KillSwitch.on(getApplication<Application>())) KillSwitch.resume(getApplication<Application>())
        else KillSwitch.activate(getApplication<Application>())
    }

    /** A taught rule waiting for the user's yes/no (nothing is saved before that). */
    var ruleDraft by mutableStateOf<RuleDraft?>(null)

    fun saveRuleDraft() {
        val d = ruleDraft ?: return
        ruleDraft = null
        viewModelScope.launch { RuleRepo.get(getApplication<Application>()).save(d) }
    }

    fun dropRuleDraft() { ruleDraft = null }

    init {
        // What I say in the middle of a family scene is saved as a note/plan/decision, or shown to me as a rule draft first.
        Room.onProposal = { kind, text -> roomProposal(kind, text) }
    }

    private fun roomProposal(kind: String, text: String) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            if (kind == "rule") {
                val (draft, msg) = RuleTeacher.propose(app, text, "jarvis")
                if (draft == null) {
                    Room.note("✗ आपकी बात से नियम नहीं बन पाया: $msg")
                } else {
                    ruleDraft = draft
                    Room.note("📏 आपकी बात से नियम का मसौदा बना है। सेव करने से पहले आपसे पूछ रहा हूँ।")
                }
            } else {
                val label = when (kind) {
                    "plan" -> "योजना"
                    "decision" -> "फ़ैसला"
                    else -> "नोट"
                }
                val ok = repo.addFact("$label: $text", if (kind == "note") 3 else 4, "family-room")
                Room.note(if (ok) "📌 '$label' के रूप में याद कर लिया (📚 Memory में देख या मिटा सकते हैं)।" else "यह बात बहुत छोटी या निजी लगी, इसलिए सहेजी नहीं।")
            }
        }
    }

    private suspend fun proposeRule(teaching: String, who: String, list: SnapshotStateList<Msg>) {
        val (draft, msg) = RuleTeacher.propose(getApplication<Application>(), teaching, who)
        if (draft == null) list.add(Msg(Kind.NOTE, "✗ $msg")) else ruleDraft = draft
    }

    /** Push-to-talk in the main chat: listens once, then hands the heard text (or the reason it failed) back to the screen. */
    fun listenOnce(onText: (String) -> Unit, onError: (String) -> Unit) {
        if (Ears.listening) return
        viewModelScope.launch {
            val h = Ears.listen(getApplication<Application>())
            if (h.text.isNotBlank()) onText(h.text) else onError(h.error.ifBlank { "कुछ सुनाई नहीं दिया।" })
        }
    }

    /** Research Engine from the chat: visible progress, answer with sources/confidence, saved as a research note. */
    private suspend fun runResearch(query: String, who: String, list: SnapshotStateList<Msg>) {
        val app = getApplication<Application>()
        list.add(Msg(Kind.NOTE, "🔎 ${Characters.byId(who).name} खोज रहा है: $query"))
        try {
            val r = Research.search(app, who, query)
            list.add(Msg(Kind.AI, Research.format(r), "खोज", who))
        } catch (e: RelayClient.RelayException) {
            list.add(Msg(Kind.NOTE, "✗ " + (e.message ?: "खोज नहीं हो पाई")))
        }
    }

    /** Ask-the-family: every hop is shown as a line, then the asker's final (honest) answer. */
    private suspend fun runFamily(question: String, asker: String, list: SnapshotStateList<Msg>, mem: List<String>) {
        val app = getApplication<Application>()
        list.add(Msg(Kind.NOTE, "👥 ${Characters.byId(asker).name} परिवार से पूछ रहा है: $question"))
        try {
            val r = Family.ask(app, asker, question, mem)
            Family.lines(r).forEach { list.add(Msg(Kind.NOTE, it)) }
            val src = if (r.sources.isEmpty()) "" else "\nस्रोत: " + r.sources.take(3).joinToString("; ") { it.title.ifBlank { it.url } + " (" + it.url + ")" }
            val gap = if (r.honestGap) "\n(पक्का जवाब नहीं मिला)" else ""
            list.add(Msg(Kind.AI, r.speech + src + gap, "परिवार · ${r.hops} पड़ाव", asker))
            if (r.report.isNotBlank()) list.add(Msg(Kind.NOTE, "📋 रिपोर्ट\n" + r.report))
        } catch (e: RelayClient.RelayException) {
            list.add(Msg(Kind.NOTE, "✗ " + (e.message ?: "परिवार से पूछना नहीं हो पाया")))
        }
    }

    init {
        KillSwitch.on(app)
        viewModelScope.launch { repo.maintain(relayUrl, token) }
    }

    fun messages(): SnapshotStateList<Msg> = histories.getOrPut(if (inFamily) FAMILY else character.id) { mutableStateListOf() }

    fun select(id: String) {
        val changed = id != character.id || inFamily
        character = Characters.byId(id)
        inFamily = false
        if (changed) Feedback.event(getApplication<Application>(), id, "switch")  // this character's own little haptic/sound
    }

    fun selectFamily() { inFamily = true }

    fun saveSettings(url: String, tok: String) {
        prefs.relayUrl = url
        prefs.token = tok
        relayUrl = prefs.relayUrl
        token = prefs.token
        showSettings = false
    }

    fun openBrain() {
        if (relayUrl.isBlank() || token.isBlank()) { showSettings = true; return }
        brainText = "लोड हो रहा है…"
        viewModelScope.launch {
            brainText = try {
                formatBrain(client.brainStatus(relayUrl, token) { waking = it })
            } catch (e: Exception) {
                e.message ?: "त्रुटि"
            } finally {
                waking = false
            }
        }
    }

    /**
     * Relay unreachable (or no network at all): a few plain device commands (timer, alarm, torch, do-not-disturb, open an
     * app) can still be done on the phone itself, with no AI. The rules live in [OfflineRun] (shared with the floating bubble).
     * true = handled here; false = not handled (the caller keeps the message as unsent or carries on). [why] is shown to the person.
     */
    private suspend fun tryOffline(ch: Character, t: String, list: SnapshotStateList<Msg>, why: String): Boolean =
        OfflineRun.run(
            getApplication<Application>(), t, ch.id, why,
            ask = { desc ->
                val d = CompletableDeferred<Boolean>()
                confirm = Pending(desc, d)
                try { d.await() } finally { confirm = null }
            },
            say = { list.add(Msg(Kind.NOTE, it)) },
        )

    /** M20: keep the last message that got no answer, so nothing typed or spoken is lost. Cleared on the next good answer. */
    fun markUnsent(charId: String, text: String) {
        prefs.unsentChar = charId
        prefs.unsentText = text.take(500)
    }

    fun clearUnsent() {
        prefs.unsentChar = ""
        prefs.unsentText = ""
    }

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        if (relayUrl.isBlank() || token.isBlank()) { showSettings = true; return }
        if (inFamily) {
            val fl = histories.getOrPut(FAMILY) { mutableStateListOf() }
            fl.add(Msg(Kind.USER, t))
            busy = true
            viewModelScope.launch {
                val app = getApplication<Application>()
                val rt = try { Household.route(app, t) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (e: Exception) { null }
                val target = Characters.byId(rt?.id ?: "jarvis")
                val line = when {
                    rt == null -> "Relay से रास्ता नहीं मिला, ${target.name} जवाब देगा।"
                    rt.how == "named" -> "${target.name} को बुलाया।"
                    else -> rt.announce.ifBlank { "${target.name} जवाब देगा।" }
                }
                fl.add(Msg(Kind.NOTE, "🏠 $line", "", target.id))
                busy = false
                deliver(target, rt?.command?.ifBlank { t } ?: t, fl, true)
            }
            return
        }
        deliver(character, t, histories.getOrPut(character.id) { mutableStateListOf() }, false)
    }

    /** Sends [t] to [ch] and runs its reply. In the family chat the user's line and the routing note are already in [list]. */
    private fun deliver(ch: Character, t: String, list: SnapshotStateList<Msg>, alreadyAdded: Boolean) {
        var hist = list.filter { it.kind == Kind.USER || (it.kind == Kind.AI && it.who == ch.id) }
        if (alreadyAdded && hist.isNotEmpty() && hist.last().kind == Kind.USER) hist = hist.dropLast(1)
        val history = hist.takeLast(12).map { (if (it.kind == Kind.USER) "user" else "assistant") to it.text }
        if (!alreadyAdded) list.add(Msg(Kind.USER, t))
        busy = true
        viewModelScope.launch {
            try {
                val app = getApplication<Application>()
                val net = Net.state(app)
                if (net == Net.State.NONE) {
                    // M21b: no network at all (airplane mode): waiting for the relay can never help, so go straight to the phone-only commands.
                    val done = tryOffline(ch, t, list, "इंटरनेट बंद है")
                    if (!done) {
                        markUnsent(ch.id, t)
                        list.add(Msg(Kind.NOTE, "✗ इंटरनेट बंद है, यह बिना इंटरनेट नहीं हो सकता। आपका संदेश सुरक्षित है: इंटरनेट आने पर 🎛 कमांड में 📮 से फिर भेज सकते हैं।"))
                    }
                    Feedback.event(app, ch.id, if (done) "ok" else "error")
                    return@launch
                }
                if (net == Net.State.LIMITED || OfflineIntent.parse(t) != null) {
                    // M21c: a phone-only command, or a network Android calls "limited" (Wi-Fi without internet): ONE short check of the relay first
                    // (5 s at most). A sleeping Render or a dead Wi-Fi no longer holds a timer or a torch for a minute.
                    waking = true
                    val up = client.reachable(relayUrl)
                    waking = false
                    if (!up) {
                        val limited = net == Net.State.LIMITED
                        val done = tryOffline(ch, t, list, if (limited) "इंटरनेट चल नहीं रहा" else "Relay अभी जवाब नहीं दे रहा (सोया हो सकता है)")
                        if (done) {
                            Feedback.event(app, ch.id, "ok")
                            return@launch
                        }
                        if (limited) {
                            markUnsent(ch.id, t)
                            list.add(Msg(Kind.NOTE, "✗ इंटरनेट चल नहीं रहा। आपका संदेश सुरक्षित है: इंटरनेट आने पर 🎛 कमांड में 📮 से फिर भेज सकते हैं।"))
                            Feedback.event(app, ch.id, "error")
                            return@launch
                        }
                        // otherwise it is not a phone-only command after all, and the relay may only be waking up: wait for it as usual
                    }
                }
                var tries = 0
                val mem = repo.relevant(t, ch.id)
                while (true) {
                    val names = Tools.namesFor(getApplication<Application>(), ch.id, Tools.NAMES.filter { it != "delegate" })
                    val ctxJson = Tools.context(getApplication<Application>()).put("mood", Mood.get(getApplication<Application>(), ch.id).toDouble())
                    val lang = prefs.languageFor(ch.id)
                    var liveIdx = -1   // the bubble that fills up word by word while the answer is being written
                    val r = try {
                        client.chatStream(relayUrl, token, ch.id, t, history, tools = names, context = ctxJson, memory = mem, language = lang) { d ->
                            if (liveIdx < 0) {
                                list.add(Msg(Kind.AI, d, "…", ch.id))
                                liveIdx = list.size - 1
                            } else {
                                list[liveIdx] = list[liveIdx].copy(text = list[liveIdx].text + d)
                            }
                        }
                    } catch (e: RelayClient.StreamUnavailable) {
                        if (liveIdx >= 0) { list.removeAt(liveIdx); liveIdx = -1 }
                        client.chat(relayUrl, token, ch.id, t, history, tools = names, context = ctxJson, memory = mem, language = lang) { waking = it }
                    }
                    if (r.degraded && liveIdx >= 0) { list.removeAt(liveIdx); liveIdx = -1 }
                    if (!r.degraded) {
                        clearUnsent()
                        var meta = "${r.provider} · ${r.model}"
                        if (!r.languageOk) meta += " · ⚠ जवाब चुनी हुई भाषा में पूरा नहीं"
                        if (liveIdx >= 0) list[liveIdx] = Msg(Kind.AI, r.speech, meta, ch.id) else list.add(Msg(Kind.AI, r.speech, meta, ch.id))
                        if (prefs.voiceOn && prefs.voiceInChat && r.speech.isNotBlank()) Speaker.speak(getApplication<Application>(), ch.id, r.speech, r.tts)
                        repo.addEpisode(ch.id, t, r.speech, r.toolCalls.joinToString(",") { it.name })
                        Mood.touch(getApplication<Application>(), ch.id)
                        Feedback.event(getApplication<Application>(), ch.id, "ok")
                        Mood.fromUserText(getApplication<Application>(), ch.id, t)
                        Dynamics.onUserText(getApplication<Application>(), t)
                        for (c in r.toolCalls.filter { it.name in names }.take(3)) {
                            if (KillSwitch.on(getApplication<Application>())) {
                                list.add(Msg(Kind.NOTE, "⛔ kill switch चालू है: कोई क्रिया नहीं हुई।"))
                                break
                            }
                            if (c.name == "propose_rule") {
                                proposeRule(c.args.optString("teaching"), ch.id, list)
                                continue
                            }
                            if (c.name == "research") {
                                runResearch(c.args.optString("query"), ch.id, list)
                                continue
                            }
                            if (c.name == "ask_family") {
                                runFamily(c.args.optString("question"), ch.id, list, mem)
                                continue
                            }
                            if (c.name == "screen_task" || c.name == "search_in_app") {
                                val goal = if (c.name == "screen_task") c.args.optString("goal")
                                else "${c.args.optString("app")} ऐप खोलो और उसके अंदर की खोज में '${c.args.optString("query")}' खोजो; जो मिले वह दिखाओ और बताओ। कुछ भेजना, बदलना या मिटाना मत।"
                                if (goal.isNotBlank()) {
                                    Summon.start(getApplication<Application>(), ch.id, goal)
                                    list.add(Msg(Kind.NOTE, "🖥 ${ch.name} स्क्रीन पर काम शुरू कर रहा है (ऊपर आए कार्ड में दिखेगा; रोकने को ⏹ या ⛔)।"))
                                }
                                continue
                            }
                            val plan = withContext(Dispatchers.IO) { Tools.plan(getApplication<Application>(), c, ch.id) }
                            if (plan.description.isNotBlank() && (plan.risk != Risk.LOW || Tools.needsConfirm(c))) {
                                val ask = CompletableDeferred<Boolean>()
                                confirm = Pending(plan.description, ask)
                                val yes = try { ask.await() } finally { confirm = null }
                                if (!yes) {
                                    list.add(Msg(Kind.NOTE, "✗ रद्द किया: ${plan.description}"))
                                    continue
                                }
                            }
                            val res = plan.run()
                            if (res.ok) Proactive.logTool(getApplication<Application>(), c.name, c.args)
                            Mood.taskResult(getApplication<Application>(), ch.id, res.ok)
                            list.add(Msg(Kind.NOTE, (if (res.ok) "✓ " else "✗ ") + res.message))
                        }
                        viewModelScope.launch { repo.maintain(relayUrl, token); Embeddings.indexNew(getApplication<Application>(), relayUrl, token) }
                        if (inFamily) {
                            viewModelScope.launch {
                                Household.react(getApplication<Application>(), ch.id, t, r.speech)?.let { re ->
                                    list.add(Msg(Kind.AI, re.text, "💬 ${Characters.byId(re.who).name} की टिप्पणी", re.who))
                                }
                            }
                        }
                        viewModelScope.launch { ProactiveResearch.maybe(getApplication<Application>(), t, ch.id) }
                        break
                    }
                    tries++
                    if (tries == 1) list.add(Msg(Kind.NOTE, r.speech))
                    if (tries >= 3) {
                        val done = tryOffline(ch, t, list, "AI अभी जवाब नहीं दे रहा")
                        if (!done) {
                            markUnsent(ch.id, t)
                            list.add(Msg(Kind.NOTE, "✗ अभी जवाब नहीं मिल पाया। आपका संदेश सुरक्षित है: 🎛 कमांड में 📮 से फिर भेज सकते हैं।"))
                        }
                        Feedback.event(getApplication<Application>(), ch.id, if (done) "ok" else "error")
                        break
                    }
                    delay(maxOf(r.retryAfterS, 8) * 1000L)
                }
            } catch (e: RelayClient.RelayException) {
                val done = try { tryOffline(ch, t, list, "Relay नहीं मिला") } catch (x: Exception) { false }
                if (done) {
                    // M21b: the command worked, but if the relay itself complained about something the person must fix (wrong token or URL), still say so.
                    list.add(Msg(Kind.NOTE, "ℹ relay: " + (e.message ?: "त्रुटि")))
                } else {
                    markUnsent(ch.id, t)
                    list.add(Msg(Kind.NOTE, "✗ " + (e.message ?: "त्रुटि") + " (आपका संदेश सुरक्षित है: 🎛 कमांड में 📮 से फिर भेज सकते हैं)"))
                }
                Feedback.event(getApplication<Application>(), ch.id, if (done) "ok" else "error")
            } catch (e: Exception) {
                list.add(Msg(Kind.NOTE, "✗ अनपेक्षित त्रुटि: ${e.javaClass.simpleName}"))
                Feedback.event(getApplication<Application>(), ch.id, "error")
            } finally {
                busy = false
                waking = false
            }
        }
    }
}
