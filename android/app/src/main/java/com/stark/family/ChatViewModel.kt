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
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class Character(val id: String, val name: String, val accent: Color, val accent2: Color)

object Characters {
    val JARVIS = Character("jarvis", "Jarvis", Color(0xFF2BB8FF), Color(0xFF8FE3FF))
    val FRIDAY = Character("friday", "Friday", Color(0xFFFF9A3C), Color(0xFFFFD7A8))
    val EDITH = Character("edith", "Edith", Color(0xFF7FD0FF), Color(0xFFFF5D5D))
    val VISION = Character("vision", "Vision", Color(0xFFD7344F), Color(0xFFF2C14E))
    val ULTRON = Character("ultron", "Ultron", Color(0xFFC0392B), Color(0xFF9AA3AD))
    val DUME = Character("dume", "Dum-E", Color(0xFFFFC21A), Color(0xFFFF8A00))
    val U = Character("u", "U", Color(0xFFFFB347), Color(0xFFFFE08A))
    val KAREN = Character("karen", "Karen", Color(0xFFE8505B), Color(0xFFFFFFFF))
    val all = listOf(JARVIS, FRIDAY, EDITH, VISION, ULTRON, DUME, U, KAREN)
    fun byId(id: String): Character = all.firstOrNull { it.id == id } ?: JARVIS
}

enum class Kind { USER, AI, NOTE }

data class Msg(val kind: Kind, val text: String, val meta: String = "")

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
    var showRules by mutableStateOf(false)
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
            list.add(Msg(Kind.AI, Research.format(r), "खोज"))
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
            list.add(Msg(Kind.AI, r.speech + src + gap, "परिवार · ${r.hops} पड़ाव"))
            if (r.report.isNotBlank()) list.add(Msg(Kind.NOTE, "📋 रिपोर्ट\n" + r.report))
        } catch (e: RelayClient.RelayException) {
            list.add(Msg(Kind.NOTE, "✗ " + (e.message ?: "परिवार से पूछना नहीं हो पाया")))
        }
    }

    init {
        KillSwitch.on(app)
        viewModelScope.launch { repo.maintain(relayUrl, token) }
    }

    fun messages(): SnapshotStateList<Msg> = histories.getOrPut(character.id) { mutableStateListOf() }

    fun select(id: String) { character = Characters.byId(id) }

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

    fun send(text: String) {
        val t = text.trim()
        if (t.isEmpty() || busy) return
        if (relayUrl.isBlank() || token.isBlank()) { showSettings = true; return }
        val ch = character
        val list = histories.getOrPut(ch.id) { mutableStateListOf() }
        val history = list.filter { it.kind != Kind.NOTE }.takeLast(12)
            .map { (if (it.kind == Kind.USER) "user" else "assistant") to it.text }
        list.add(Msg(Kind.USER, t))
        busy = true
        viewModelScope.launch {
            try {
                var tries = 0
                val mem = repo.relevant(t, ch.id)
                while (true) {
                    val names = Tools.namesFor(getApplication<Application>(), ch.id, Tools.MEMORY_NAMES)
                    val ctxJson = Tools.context(getApplication<Application>())
                    val lang = prefs.languageFor(ch.id)
                    var liveIdx = -1   // the bubble that fills up word by word while the answer is being written
                    val r = try {
                        client.chatStream(relayUrl, token, ch.id, t, history, tools = names, context = ctxJson, memory = mem, language = lang) { d ->
                            if (liveIdx < 0) {
                                list.add(Msg(Kind.AI, d, "…"))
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
                        var meta = "${r.provider} · ${r.model}"
                        if (!r.languageOk) meta += " · ⚠ जवाब चुनी हुई भाषा में पूरा नहीं"
                        if (liveIdx >= 0) list[liveIdx] = Msg(Kind.AI, r.speech, meta) else list.add(Msg(Kind.AI, r.speech, meta))
                        if (prefs.voiceOn && prefs.voiceInChat && r.speech.isNotBlank()) Speaker.speak(getApplication<Application>(), ch.id, r.speech, r.tts)
                        repo.addEpisode(ch.id, t, r.speech, r.toolCalls.joinToString(",") { it.name })
                        for (c in r.toolCalls.filter { it.name in Tools.MEMORY_NAMES }.take(3)) {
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
                            val res = Tools.plan(getApplication<Application>(), c, ch.id).run()
                            list.add(Msg(Kind.NOTE, (if (res.ok) "✓ " else "✗ ") + res.message))
                        }
                        viewModelScope.launch { repo.maintain(relayUrl, token); Embeddings.indexNew(getApplication<Application>(), relayUrl, token) }
                        viewModelScope.launch { ProactiveResearch.maybe(getApplication<Application>(), t, ch.id) }
                        break
                    }
                    tries++
                    if (tries == 1) list.add(Msg(Kind.NOTE, r.speech))
                    if (tries >= 3) {
                        list.add(Msg(Kind.NOTE, "अभी जवाब नहीं मिल पाया। थोड़ी देर बाद फिर भेजिए।"))
                        break
                    }
                    delay(maxOf(r.retryAfterS, 8) * 1000L)
                }
            } catch (e: RelayClient.RelayException) {
                list.add(Msg(Kind.NOTE, e.message ?: "त्रुटि"))
            } catch (e: Exception) {
                list.add(Msg(Kind.NOTE, "अनपेक्षित त्रुटि: ${e.javaClass.simpleName}"))
            } finally {
                busy = false
                waking = false
            }
        }
    }
}
