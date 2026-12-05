package com.stark.family

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M18 Command Center: one screen that shows what is going on and lets me stop it. Plain 2D on purpose (the holograms and
 * 3D from M15 stay on the chat/room screens, with their own low-power fallback). Every panel opens something real.
 * The status strip (mic / camera / relay / kill switch) is always visible, and Stop is always one tap away.
 */
@Composable
fun CommandCenterScreen(vm: ChatViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val prefs = remember { Prefs(ctx) }
    BackHandler(onBack = onClose)

    var relay by remember { mutableStateOf<Pair<JSONObject?, Long>?>(null) }  // null = still checking
    var facts by remember { mutableIntStateOf(0) }
    var clashes by remember { mutableIntStateOf(0) }
    var lastTalk by remember { mutableLongStateOf(0L) }
    var recent by remember { mutableStateOf(listOf<AgentRun>()) }
    var battery by remember { mutableIntStateOf(-1) }
    var net by remember { mutableStateOf("?") }
    var tick by remember { mutableIntStateOf(0) }
    var goal by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var muted by remember { mutableStateOf(prefs.charMuted(vm.character.id)) }

    LaunchedEffect(tick) {
        relay = null
        relay = RelayClient().ping(prefs.relayUrl)
        try {
            val repo = MemoryRepo.get(ctx)
            val all = repo.dao.facts()
            facts = all.size
            clashes = all.count { it.conflictWith != 0L }
            lastTalk = repo.dao.recentEpisodes(1).firstOrNull()?.ts ?: 0L
        } catch (_: Exception) { }
        try { recent = ActivityDb.get(ctx).dao().runs().take(3) } catch (_: Exception) { }
        battery = batteryPercent(ctx)
        net = networkName(ctx)
    }

    val running = Orchestra.runs.count { it.state == "running" }
    val approvals = Orchestra.runs.sumOf { it.pending.size }
    val micOn = Ears.listening
    val camStage = CameraBridge.stage
    val avatarState = when {
        vm.killed -> "रुका हुआ (⛔)"
        micOn -> "सुन रहा है"
        camStage.isNotEmpty() -> "देख रहा है"
        vm.busy || running > 0 -> "सोच रहा है"
        else -> "तैयार"
    }
    val shape = RoundedCornerShape(14.dp)

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← चैट", color = t.accent2) }
            Text("🎛 Command Center", color = t.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { tick++ }) { Text("🔄", fontSize = 18.sp) }
        }

        // always-visible status strip: what is listening, what is looking, is the relay there, is everything stopped
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Chip(if (micOn) "🎤 सुन रहा है" else "🎤 बंद", micOn, t.accent, t.dim)
            Chip(
                when (camStage) { "camera" -> "📷 कैमरा खुला"; "sending" -> "📤 तस्वीर relay को जा रही"; else -> "📷 बंद" },
                camStage.isNotEmpty(), t.error, t.dim,
            )
            val r = relay
            Chip(
                when {
                    r == null -> "⏳ relay जाँच"
                    r.first == null -> "🔴 relay नहीं मिला"
                    else -> "🟢 relay ${r.first?.optString("relay_version", "?")} · ${r.second}ms"
                },
                r?.first != null, t.accent, t.error,
            )
            Chip(if (vm.killed) "⛔ kill switch चालू" else "✅ चल रहा", vm.killed, t.error, t.dim)
            val fil = FilamentGate.status(ctx)
            Box(Modifier.clickable { if (FilamentGate.guarded(ctx)) { FilamentGate.reset(ctx); tick++ } }) {
                Chip(fil, FilamentGate.guarded(ctx), t.error, t.dim)
            }
            // which brain is answering: there is no on-device model, so offline means "no answers, nothing lost"
            val offline = net == "ऑफ़लाइन" || relay?.first == null && relay != null
            Chip(if (offline) "📴 ऑफ़लाइन: जवाब नहीं आएँगे, संदेश सुरक्षित" else "☁ क्लाउड (आपका relay)", offline, t.error, t.dim)
        }

        LazyColumn(
            Modifier.weight(1f).padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            // centre: the avatar and its state
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.Center) {
                        val wc = if (vm.killed) t.error else vm.character.accent
                        WaveBars(wc, micOn, t.reduceMotion || !t.effects, Modifier.weight(1f).height(56.dp))
                        CoreRing(vm.character.name, avatarState, wc, micOn, t.reduceMotion)
                        WaveBars(wc, micOn, t.reduceMotion || !t.effects, Modifier.weight(1f).height(56.dp))
                    }
                    Text(avatarState, color = t.dim, fontSize = 13.sp)
                }
            }
            // M22: omni-core banner + live telemetry (every number here is real: this phone, this relay)
            item {
                Column(Modifier.fillMaxWidth().glass(t, -6).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "STARK INDUSTRIES AI · OMNI-CORE " + if (vm.killed) "रुका" else "सक्रिय",
                        color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = t.fontFamily,
                    )
                    Meter("🔋 बैटरी", (if (battery < 0) 0 else battery) / 100f, if (battery < 0) "?" else "$battery%", t)
                    val rt = Runtime.getRuntime()
                    val usedMb = ((rt.totalMemory() - rt.freeMemory()) / 1_048_576L).toInt()
                    val limitMb = ctx.getSystemService(android.app.ActivityManager::class.java).memoryClass
                    Meter("🧠 ऐप की मेमोरी", if (limitMb > 0) usedMb.toFloat() / limitMb else 0f, "$usedMb / $limitMb MB", t)
                    val ms = relay?.second ?: 0L
                    Meter(
                        "📡 relay जवाब", if (relay?.first == null) 0f else (1f - (ms / 3000f)).coerceIn(0.05f, 1f),
                        if (relay == null) "जाँच…" else if (relay?.first == null) "नहीं मिला" else "$ms ms", t,
                    )
                    Row {
                        Text("🌐 $net", color = t.dim, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text("⚙ $running काम · ✋ $approvals मंज़ूरी", color = t.dim, fontSize = 12.sp)
                    }
                }
            }
            // the eight agents as coloured tabs (tap = talk to that one)
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Characters.all.forEach { c ->
                        val on = c.id == vm.character.id
                        Column(
                            Modifier.clip(RoundedCornerShape(10.dp)).border(if (on) 2.dp else 1.dp, c.accent.copy(alpha = if (on) 1f else 0.5f), RoundedCornerShape(10.dp))
                                .background(if (on) c.accent.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.Transparent)
                                .clickable { vm.select(c.id); onClose() }.padding(horizontal = 12.dp, vertical = 6.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(c.name, color = c.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(if (on) "सक्रिय" else "—", color = t.dim, fontSize = 10.sp)
                        }
                    }
                }
            }
            if (status.isNotBlank()) item { Text(status, color = t.accent2, fontSize = 13.sp) }

            // a message that got no answer is kept here until it is sent again or dropped
            if (prefs.unsentText.isNotBlank()) item {
                Panel("📮 अधूरा संदेश (जवाब नहीं आया)", t.card, t.outline, shape, null) {
                    Text(prefs.unsentText.take(160), color = t.fg, fontSize = 13.sp)
                    Row {
                        TextButton(onClick = {
                            val c = prefs.unsentChar.ifBlank { "jarvis" }
                            val msg = prefs.unsentText
                            vm.clearUnsent()
                            vm.select(c)
                            vm.send(msg)
                            onClose()
                        }) { Text("🔁 फिर भेजो", color = t.accent, fontSize = 13.sp) }
                        TextButton(onClick = { vm.clearUnsent(); tick++ }) { Text("🗑 छोड़ो", color = t.dim, fontSize = 13.sp) }
                    }
                }
            }

            // agent fleet: tap one to talk to it
            item {
                Panel("🧑‍🚀 एजेंट", t.card, t.outline, shape, null) {
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Characters.all.forEach { c ->
                            val off = vm.killed
                            val mute = prefs.charMuted(c.id)
                            Box(
                                Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, c.accent.copy(alpha = if (off) 0.25f else 0.8f), RoundedCornerShape(16.dp))
                                    .clickable { vm.select(c.id); onClose() }.padding(horizontal = 10.dp, vertical = 6.dp),
                            ) { Text((if (off) "⛔ " else if (mute) "🔇 " else "🟢 ") + c.name, color = c.accent, fontSize = 13.sp) }
                        }
                    }
                }
            }

            // memory + activity (each opens its real screen)
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Panel("📚 याददाश्त", t.card, t.outline, shape, { vm.showMemory = true }) {
                            Text("$facts तथ्य" + if (clashes > 0) " · ⚠ $clashes टकराव" else "", color = t.fg, fontSize = 13.sp)
                            Text("आख़िरी बात: " + if (lastTalk > 0) stamp(lastTalk) else "—", color = t.dim, fontSize = 12.sp)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Panel("📋 गतिविधि", t.card, t.outline, shape, { vm.showActivity = true }) {
                            if (recent.isEmpty()) Text("अभी कोई काम नहीं", color = t.dim, fontSize = 12.sp)
                            recent.forEach { Text("${statusIcon(it.status)} ${it.goal.take(26)}", color = t.fg, fontSize = 12.sp) }
                        }
                    }
                }
            }

            // tasks, approvals, health
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        Panel("⚙ चल रहे काम", t.card, t.outline, shape, null) {
                            Text(if (running > 0) "$running चल रहा" else "कुछ नहीं चल रहा", color = t.fg, fontSize = 13.sp)
                            Text(if (Orchestra.halted) "⏹ रोक चालू" else "नीचे से नया काम दीजिए", color = t.dim, fontSize = 12.sp)
                        }
                    }
                    Box(Modifier.weight(1f)) {
                        Panel("✋ मंज़ूरी बाक़ी", t.card, t.outline, shape, null) {
                            Text(if (approvals > 0) "$approvals काम आपकी हाँ पर" else "कोई नहीं", color = if (approvals > 0) t.error else t.fg, fontSize = 13.sp)
                            Text("बिना पूछे कुछ नहीं होता", color = t.dim, fontSize = 12.sp)
                        }
                    }
                }
            }
            item {
                Panel("🩺 सिस्टम", t.card, t.outline, shape, { vm.openBrain(); onClose() }) {
                    val r = relay
                    Text(
                        "बैटरी: " + (if (battery >= 0) "$battery%" else "?") + " · नेटवर्क: $net",
                        color = t.fg, fontSize = 13.sp,
                    )
                    Text(
                        "Relay: " + when {
                            r == null -> "जाँच चल रही…"
                            r.first == null -> "नहीं मिला (सो रहा हो सकता है — 🔄 दबाइए)"
                            else -> "${r.second}ms · ${compatText(r.first)}"
                        },
                        color = t.dim, fontSize = 12.sp,
                    )
                    Text("दबाइए: पूरा Brain Status", color = t.dim, fontSize = 11.sp)
                }
            }

            // new big task for the orchestrator
            item {
                Panel("🧩 बड़ा काम दीजिए (Jarvis बाँटकर साथियों को देगा)", t.card, t.outline, shape, null) {
                    OutlinedTextField(
                        value = goal, onValueChange = { goal = it }, modifier = Modifier.fillMaxWidth(),
                        placeholder = { Text("जैसे: कल की यात्रा के लिए मौसम देखो और सामान की सूची बनाओ", color = t.dim, fontSize = 13.sp) },
                        minLines = 2, maxLines = 4,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = { Orchestra.start(ctx, goal); goal = ""; status = "" }, enabled = goal.isNotBlank()) { Text("▶ चलाओ") }
                        Spacer(Modifier.size(8.dp))
                        Text("≤5 क़दम · भेजना/मिटाना/ख़रीदना आपसे पूछकर", color = t.dim, fontSize = 11.sp)
                    }
                }
            }

            items(Orchestra.runs.toList(), key = { it.id }) { run ->
                Panel(stateLabel(run.state) + "  " + run.goal.take(60), t.card, t.outline, shape, null) {
                    run.steps.forEach { s ->
                        Text("${stepIcon(s.status)} ${Characters.byId(s.agent).name}: ${s.task}", color = t.fg, fontSize = 12.sp)
                        if (s.result.isNotBlank()) Text(s.result.take(200), color = t.dim, fontSize = 11.sp)
                    }
                    if (run.answer.isNotBlank()) Text(run.answer, color = t.fg, fontSize = 13.sp)
                    if (run.note.isNotBlank()) Text(run.note, color = t.dim, fontSize = 11.sp)
                    run.pending.forEach { s ->
                        Text("✋ ${s.task}", color = t.error, fontSize = 12.sp)
                        Row {
                            TextButton(onClick = {
                                // never done here: it goes through the normal chat, where the phone asks "करूँ?" and the kill switch applies
                                Orchestra.dismiss(run, s)
                                vm.select("jarvis")
                                vm.send(s.task)
                                onClose()
                            }) { Text("✅ चैट में करवाओ (वहाँ फिर पूछेगा)", color = t.accent, fontSize = 12.sp) }
                            TextButton(onClick = { Orchestra.dismiss(run, s) }) { Text("✖ छोड़ो", color = t.dim, fontSize = 12.sp) }
                        }
                    }
                    if (run.state == "running") {
                        TextButton(onClick = { Orchestra.cancel(ctx, run) }) { Text("⏹ यह काम रोको", color = t.error, fontSize = 12.sp) }
                    }
                    if (run.calls > 0) Text("${run.calls} मॉडल-कॉल", color = t.dim, fontSize = 10.sp)
                }
            }

            // quick actions: each one opens a real screen or starts a real action
            item {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    QuickChip("📷 देखो (Edith)", t.accent2) {
                        vm.select("edith")
                        vm.send("कैमरे से एक तस्वीर लेकर बताओ कि इसमें क्या है")
                        onClose()
                    }
                    QuickChip("🔁 दोहराओ", t.accent2) { status = if (Speaker.replay(ctx)) "पिछला जवाब फिर सुना रहा हूँ" else "दोहराने को कुछ नहीं (या आवाज़ बंद है)" }
                    QuickChip("🛡 सुरक्षा", t.accent2) { vm.showSecurity = true }
                    QuickChip("🗼 टावर", t.accent2) { vm.showCommand = false; vm.showHouse = true }
                    QuickChip("🛋 कमरा", t.accent2) { vm.showCommand = false; vm.showRoom = true }
                    QuickChip("📏 नियम", t.accent2) { vm.showRules = true }
                    QuickChip("🧩 स्किल्स", t.accent2) { vm.showSkills = true }
                    QuickChip("🎨 रूप", t.accent2) { vm.showTheme = true }
                }
            }
            item { Spacer(Modifier.height(8.dp)) }
        }

        // bottom controls: always reachable
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically,
        ) {
            Ctl(if (micOn) "⏺" else "🎤", if (micOn) "सुन रहा" else "बोलो", t.accent, Modifier.weight(1f)) {
                vm.listenOnce({ heard -> goal = heard; status = "सुना: $heard" }, { err -> status = err })
            }
            Ctl("⏹", "रोको", t.error, Modifier.weight(1f)) {
                Orchestra.stopAll(ctx)
                CameraBridge.cancel()
                Speaker.stop()
                status = "सब रोकने की माँग भेजी (चल रहे काम, आवाज़, कैमरे का इंतज़ार)। फिर शुरू करने के लिए ▶ दबाइए।"
            }
            if (Orchestra.halted) Ctl("▶", "चालू", t.accent, Modifier.weight(1f)) { Orchestra.resume(ctx); status = "रोक हटाई।" }
            Ctl(if (muted) "🔇" else "🔊", if (muted) "म्यूट" else "आवाज़", t.accent2, Modifier.weight(1f)) {
                muted = !muted
                prefs.setCharMuted(vm.character.id, muted)
                status = vm.character.name + (if (muted) " म्यूट" else " की आवाज़ चालू")
            }
            Ctl("🆕", "नई चैट", t.accent2, Modifier.weight(1f)) { vm.messages().clear(); status = "${vm.character.name} की चैट साफ़।" }
            Ctl(if (vm.killed) "▶" else "⛔", if (vm.killed) "फिर चालू" else "kill", t.error, Modifier.weight(1f)) { vm.toggleKill() }
        }
    }
}

@Composable
private fun CoreRing(name: String, state: String, color: androidx.compose.ui.graphics.Color, listening: Boolean, reduceMotion: Boolean) {
    val pulse = if (reduceMotion) {
        1f
    } else {
        val tr = rememberInfiniteTransition(label = "core")
        val v by tr.animateFloat(
            0.9f, 1.06f,
            infiniteRepeatable(tween(if (listening) 600 else 1800), RepeatMode.Reverse), label = "pulse",
        )
        v
    }
    Box(Modifier.size(140.dp), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val r = size.minDimension / 2f
            drawCircle(color.copy(alpha = 0.25f), radius = r * pulse, style = Stroke(width = 4f))
            drawCircle(color.copy(alpha = 0.7f), radius = r * 0.78f, style = Stroke(width = 6f))
            drawCircle(color.copy(alpha = 0.12f), radius = r * 0.7f)
        }
        Text(name.uppercase(Locale.ROOT), color = color, fontSize = 15.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun Chip(text: String, hot: Boolean, hotColor: androidx.compose.ui.graphics.Color, calmColor: androidx.compose.ui.graphics.Color) {
    val c = if (hot) hotColor else calmColor
    Box(Modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, c.copy(alpha = 0.7f), RoundedCornerShape(12.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(text, color = c, fontSize = 12.sp)
    }
}

@Composable
private fun Panel(
    title: String, card: androidx.compose.ui.graphics.Color, outline: androidx.compose.ui.graphics.Color,
    shape: RoundedCornerShape, onClick: (() -> Unit)?, content: @Composable () -> Unit,
) {
    val base = Modifier.fillMaxWidth().clip(shape).background(card).border(1.dp, outline, shape)
    Column(
        (if (onClick != null) base.clickable { onClick() } else base).padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Text(title, color = LocalStarkTheme.current.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun QuickChip(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(18.dp))
            .clickable { onClick() }.padding(horizontal = 12.dp, vertical = 8.dp),
    ) { Text(text, color = color, fontSize = 13.sp) }
}

@Composable
private fun Ctl(icon: String, label: String, color: androidx.compose.ui.graphics.Color, modifier: Modifier, onClick: () -> Unit) {
    Column(
        modifier.clip(RoundedCornerShape(12.dp)).border(1.dp, color.copy(alpha = 0.6f), RoundedCornerShape(12.dp))
            .clickable { onClick() }.padding(vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 20.sp)
        Text(label, color = color, fontSize = 10.sp)
    }
}

private fun stamp(ts: Long): String = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(ts))

private fun statusIcon(s: String): String = when (s) {
    "done", "ok", "success" -> "✅"
    "stopped", "cancelled", "aborted" -> "⏹"
    "failed", "error" -> "✗"
    else -> "•"
}

private fun stateLabel(s: String): String = when (s) {
    "running" -> "⏳"
    "done" -> "✅"
    "degraded" -> "⚠"
    "cancelled" -> "✖"
    "stopped" -> "⏹"
    else -> "✗"
}

private fun stepIcon(s: String): String = when (s) {
    "ok" -> "✅"
    "needs_approval" -> "✋"
    "busy", "empty" -> "⚠"
    "loop_stopped" -> "🔁"
    "skipped" -> "⏭"
    else -> "•"
}

private fun compatText(j: JSONObject?): String {
    val c = j?.optJSONObject("compat") ?: return "?"
    return when (c.optString("status")) {
        "ok" -> "app और relay मेल खाते हैं"
        "", "unknown" -> "?"
        else -> "⚠ " + c.optString("detail")
    }
}

private fun batteryPercent(ctx: Context): Int = try {
    ctx.getSystemService(BatteryManager::class.java)?.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY) ?: -1
} catch (_: Exception) {
    -1
}

private fun networkName(ctx: Context): String = try {
    val cm = ctx.getSystemService(ConnectivityManager::class.java)
    val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
    when {
        caps == null -> "ऑफ़लाइन"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
        caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "मोबाइल डेटा"
        else -> "जुड़ा"
    }
} catch (_: Exception) {
    "?"
}
