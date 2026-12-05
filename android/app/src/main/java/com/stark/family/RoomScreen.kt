package com.stark.family

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val DIM = Color(0xFF8A8A8A)
private val CARD = Color(0xFF0E0E0E)
private val FG = Color(0xFFEDEDED)

private val SCENE_BUTTONS = listOf(
    "debrief" to "📋 काम की समीक्षा",
    "noticed" to "👀 जो हमने देखा",
    "planning" to "🗓 आगे की योजना",
    "morning" to "🌅 सुबह",
    "night" to "🌙 रात",
    "banter" to "😄 गपशप",
    "debate" to "🥊 बहस",
)

/**
 * The Family Room: the family talking among themselves, live. Watch (chat), listen (their own voices), both, or silent with a
 * summary afterwards. Cut in any time by voice or text: speech stops at once and the family answers me first.
 */
@Composable
fun RoomScreen(vm: ChatViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val ch = vm.character
    val p = remember { Prefs(ctx) }
    var showCfg by remember { mutableStateOf(false) }
    var input by remember { mutableStateOf("") }
    val listState = rememberLazyListState()
    val micAsk = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    val mode = Room.modeState

    DisposableEffect(Unit) {
        Room.screenOpen = true
        Room.modeState = p.roomMode
        if (Room.summary.isBlank()) Room.summary = p.roomSummary
        onDispose {
            Room.screenOpen = false
            Room.hold = false
        }
    }
    LaunchedEffect(Unit) {
        val pending = vm.pendingRoomScene
        if (pending != null) {
            vm.pendingRoomScene = null
            val bits = pending.split('|', limit = 2)  // "debate|<my question>" from the notification; plain "morning"/"night" otherwise
            Room.start(ctx, bits[0], bits.getOrElse(1) { "" })
        }
    }
    LaunchedEffect(input) { Room.hold = input.isNotBlank() }
    LaunchedEffect(Room.lines.size) { if (Room.lines.isNotEmpty()) listState.animateScrollToItem(Room.lines.lastIndex) }
    BackHandler { if (showCfg) showCfg = false else onClose() }

    Column(Modifier.fillMaxSize().background(Color.Transparent).padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (showCfg) showCfg = false else onClose() }) { Text("← वापस", color = ch.accent2) }
            Text("🛋 परिवार का कमरा", color = ch.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { showCfg = !showCfg }) { Text(if (showCfg) "✕" else "⚙", color = ch.accent2, fontSize = 18.sp) }
        }
        if (showCfg) {
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp)) { RoomSettings(ch) }
        } else {
            // quick mode toggle (the same one lives in the notification and in the overlay)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("chat", "voice", "both", "off").forEach { m ->
                    val sel = mode == m
                    val shape = RoundedCornerShape(18.dp)
                    Box(
                        Modifier.clip(shape).background(if (sel) ch.accent.copy(alpha = 0.25f) else Color.Transparent)
                            .border(1.dp, ch.accent.copy(alpha = if (sel) 1f else 0.4f), shape)
                            .clickable { Room.setMode(ctx, m) }.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text(Room.modeLabel(m), color = ch.accent, fontSize = 13.sp) }
                }
            }
            if (mode != "chat" || Room.scene == null) {
                val tk = LocalStarkTheme.current
                val who = if (Room.running && Room.current.isNotBlank()) Characters.byId(Room.current) else ch
                val calm = tk.reduceMotion || !tk.effects
                HoloColumn(who.accent, who.accent2, calm, 170.dp) { Emblem(who.id, 90.dp, who.accent, who.accent2, calm) }
            }
            if (Room.summary.isNotBlank()) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp).clip(RoundedCornerShape(12.dp)).background(CARD)
                        .border(1.dp, ch.accent.copy(alpha = 0.4f), RoundedCornerShape(12.dp)).padding(10.dp),
                ) {
                    Text(Room.summary, color = FG, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    Text("✕", color = DIM, modifier = Modifier.clickable { Room.summary = ""; p.roomSummary = "" }.padding(start = 8.dp))
                }
            }
            val sc = Room.scene
            if (sc != null && mode != "off") {
                Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    sc.participants.forEach { id ->
                        val c = Characters.byId(id)
                        val speaking = Room.running && Room.current == id
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                Modifier.clip(RoundedCornerShape(40.dp))
                                    .border(if (speaking) 2.dp else 0.dp, if (speaking) c.accent else Color.Transparent, RoundedCornerShape(40.dp)),
                            ) { Avatar(c, if (mode == "chat") 36.dp else if (speaking) 64.dp else 48.dp, speaking, if (speaking) Spot.MAIN else Spot.LIST) }
                            Text(c.name, color = if (speaking) c.accent else DIM, fontSize = 11.sp, fontWeight = if (speaking) FontWeight.Bold else FontWeight.Normal)
                        }
                    }
                }
                if (mode == "voice" || mode == "both") {
                    HoloPad(ch.accent, ch.accent2, Looks.requested(ctx, sc.participants.firstOrNull() ?: "jarvis") != LookMode.STYLIZED, Modifier.padding(horizontal = 24.dp))
                }
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    mode == "off" -> Text(
                        "🔕 सिर्फ़ सार: बातचीत चुपचाप होगी और बाद में छोटा सार-कार्ड दिखेगा। देखने-सुनने के लिए ऊपर से मोड बदलिए।",
                        color = DIM, fontSize = 13.sp, modifier = Modifier.padding(16.dp),
                    )
                    mode == "voice" -> {
                        val last = Room.lines.lastOrNull { it.who != "system" }
                        if (p.roomSubs && last != null) {
                            val who = if (last.who == "user") null else Characters.byId(last.who)
                            Column(Modifier.padding(16.dp)) {
                                Text(who?.name ?: "आप", color = who?.accent ?: ch.accent2, fontWeight = FontWeight.Bold)
                                Text(last.text, color = FG, fontSize = 18.sp, modifier = Modifier.padding(top = 4.dp))
                            }
                        } else if (Room.lines.isEmpty()) {
                            Text("नीचे से कोई बातचीत शुरू कीजिए; किरदार अपनी आवाज़ में बोलेंगे।", color = DIM, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                        }
                    }
                    else -> {
                        if (Room.lines.isEmpty()) {
                            Text("नीचे से कोई बातचीत शुरू कीजिए, या बीच में अपनी बात लिखिए/बोलिए। सब कुछ यहीं दिखता है; कुछ भी छिपा नहीं।", color = DIM, fontSize = 13.sp, modifier = Modifier.padding(16.dp))
                        }
                        LazyColumn(state = listState, modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(Room.lines) { l ->
                                when (l.who) {
                                    "user" -> Bubble(Msg(Kind.USER, l.text), ch)
                                    "system" -> Bubble(Msg(Kind.NOTE, l.text), ch)
                                    else -> Bubble(Msg(Kind.AI, l.text, "", l.who), Characters.byId(l.who), true)
                                }
                            }
                        }
                    }
                }
            }
            val shown = if (Room.running && Room.status.isBlank()) "▶ बातचीत चल रही है…" else Room.status
            Text(
                (if (shown.isNotBlank()) shown + "  ·  " else "") + "आज की बातें: ${p.roomUsedToday()}/${p.roomBudget}",
                color = DIM, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp),
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (Room.running) {
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp)).border(1.dp, Color(0xFFFF5D5D), RoundedCornerShape(18.dp))
                            .clickable { Room.stop() }.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text("⏹ रोको", color = Color(0xFFFF5D5D), fontSize = 13.sp) }
                }
                SCENE_BUTTONS.forEach { (type, label) ->
                    Box(
                        Modifier.clip(RoundedCornerShape(18.dp))
                            .border(1.dp, ch.accent2.copy(alpha = if (Room.running) 0.2f else 0.6f), RoundedCornerShape(18.dp))
                            .clickable(enabled = !Room.running) {
                                Room.start(ctx, type, if (type == "debate") Prefs(ctx).lastDebateTopic else "")
                            }.padding(horizontal = 12.dp, vertical = 7.dp),
                    ) { Text(label, color = ch.accent2.copy(alpha = if (Room.running) 0.4f else 1f), fontSize = 13.sp) }
                }
            }
            Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { if (Room.running && it.length > input.length) Speaker.stop(); input = it },
                    modifier = Modifier.weight(1f),
                    placeholder = { Text("बीच में अपनी बात कहिए…") },
                    maxLines = 3,
                )
                TextButton(onClick = {
                    if (!Ears.hasMic(ctx)) {
                        micAsk.launch(Manifest.permission.RECORD_AUDIO)
                    } else {
                        vm.listenOnce(
                            onText = { heard -> Room.interject(ctx, heard) },
                            onError = { msg -> Toast.makeText(ctx, "🎤 $msg", Toast.LENGTH_SHORT).show() },
                        )
                    }
                }) { Text(if (Ears.listening) "🔴" else "🎤", fontSize = 22.sp) }
                Spacer(Modifier.width(4.dp))
                Button(onClick = { Room.interject(ctx, input); input = "" }, enabled = input.isNotBlank()) { Text("➤") }
            }
        }
    }
}

@Composable
private fun Sec(title: String, content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).clip(shape).background(CARD).border(1.dp, Color(0xFF2A2A2A), shape).padding(12.dp)) {
        Text(title, color = FG, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun SwitchRow(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = FG, fontSize = 14.sp)
            if (sub.isNotBlank()) Text(sub, color = DIM, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun Stepper(label: String, value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(label, color = FG, fontSize = 14.sp, modifier = Modifier.weight(1f))
        TextButton(onClick = onMinus) { Text("−", fontSize = 20.sp) }
        Text(value, color = FG, fontSize = 14.sp)
        TextButton(onClick = onPlus) { Text("＋", fontSize = 20.sp) }
    }
}

@Composable
private fun Pick(selected: Boolean, label: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.clip(shape).background(if (selected) accent.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, accent.copy(alpha = if (selected) 1f else 0.4f), shape).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, color = accent, fontSize = 13.sp) }
}

private fun hhmm(min: Int): String = "%02d:%02d".format(min / 60, min % 60)

/** Everything about when and how the family talks among themselves. Nothing here changes what anyone may do. */
@Composable
private fun RoomSettings(ch: Character) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    var enabled by remember { mutableStateOf(p.roomEnabled) }
    var afterTasks by remember { mutableStateOf(p.roomAfterTasks) }
    var scheduled by remember { mutableStateOf(p.roomScheduled) }
    var morning by remember { mutableIntStateOf(p.roomMorning) }
    var night by remember { mutableIntStateOf(p.roomNight) }
    var qs by remember { mutableIntStateOf(p.quietStart) }
    var qe by remember { mutableIntStateOf(p.quietEnd) }
    var speed by remember { mutableFloatStateOf(p.roomSpeed) }
    var maxc by remember { mutableIntStateOf(p.roomMaxChars) }
    var budget by remember { mutableIntStateOf(p.roomBudget) }
    var subs by remember { mutableStateOf(p.roomSubs) }
    var tick by remember { mutableIntStateOf(0) }

    Sec("कब दिखे") {
        SwitchRow("परिवार का कमरा चालू", "बंद रखने पर (कभी नहीं) कोई बातचीत अपने-आप या बटन से नहीं होगी।", enabled) {
            enabled = it; p.roomEnabled = it; RoomScheduler.arm(ctx)
            if (!it) Room.stop()
        }
        SwitchRow("काम पूरा होने के बाद", "स्क्रीन-काम ख़त्म होने पर परिवार उस पर आपस में बात करे।", afterTasks) { afterTasks = it; p.roomAfterTasks = it }
        SwitchRow("तय समय पर सुबह/रात की बातचीत", "समय पर सूचना आएगी; खोलने पर देख-सुन सकते हैं। पीछे से अपने-आप आवाज़ नहीं आती।", scheduled) {
            scheduled = it; p.roomScheduled = it; RoomScheduler.arm(ctx)
        }
        Stepper("सुबह का समय", hhmm(morning), { morning -= 30; p.roomMorning = morning; morning = p.roomMorning; RoomScheduler.arm(ctx) }, { morning += 30; p.roomMorning = morning; morning = p.roomMorning; RoomScheduler.arm(ctx) })
        Stepper("रात का समय", hhmm(night), { night -= 30; p.roomNight = night; night = p.roomNight; RoomScheduler.arm(ctx) }, { night += 30; p.roomNight = night; night = p.roomNight; RoomScheduler.arm(ctx) })
        Text("बाक़ी समय सिर्फ़ तब जब आप कमरा खोलें।", color = DIM, fontSize = 12.sp)
    }
    Sec("शांत घंटे (अपने-आप वाली बातचीत नहीं)") {
        Stepper("शुरू", hhmm(qs), { qs -= 60; p.quietStart = qs; qs = p.quietStart }, { qs += 60; p.quietStart = qs; qs = p.quietStart })
        Stepper("ख़त्म", hhmm(qe), { qe -= 60; p.quietEnd = qe; qe = p.quietEnd }, { qe += 60; p.quietEnd = qe; qe = p.quietEnd })
        Text("यही घंटे सुझावों पर भी लागू हैं। फ़ोन कॉल, गाड़ी में सफ़र और स्क्रीन-काम के दौरान परिवार हमेशा चुप रहता है।", color = DIM, fontSize = 12.sp)
    }
    Sec("किसे चुप रखें") {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Characters.all.forEach { c ->
                val muted = remember(tick, c.id) { p.roomMuted(c.id) }
                Pick(muted, (if (muted) "🔇 " else "") + c.name, c.accent) { p.setRoomMuted(c.id, !muted); tick++ }
            }
        }
    }
    Sec("बोलने की रफ़्तार") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.8f to "धीमी", 1.0f to "सामान्य", 1.25f to "तेज़").forEach { (v, name) ->
                Pick(Math.abs(speed - v) < 0.05f, name, ch.accent) { speed = v; p.roomSpeed = v }
            }
        }
    }
    Sec("हर बात कितनी लंबी") {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(90 to "छोटी", 140 to "सामान्य", 220 to "लंबी").forEach { (v, name) ->
                Pick(maxc == v, name, ch.accent) { maxc = v; p.roomMaxChars = v }
            }
        }
    }
    Sec("किन विषयों पर बात हो") {
        val topics = listOf("task" to "काम की समीक्षा", "habits" to "जो हमने देखा (आदतें)", "plans" to "योजनाएँ और सुबह की ब्रीफ़िंग", "banter" to "गपशप", "wellbeing" to "रात की ब्रीफ़िंग (आराम)")
        topics.forEach { (key, name) ->
            val on = remember(tick, key) { p.roomTopicOn(key) }
            SwitchRow(name, "", on) { p.setRoomTopic(key, it); tick++; RoomScheduler.arm(ctx) }
        }
        Text("सेहत, पैसे, रिश्तों या उदासी जैसे निजी विषयों पर परिवार आपस में बात नहीं करता।", color = DIM, fontSize = 12.sp)
    }
    Sec("रोज़ का बजट") {
        Stepper("परिवार की ज़्यादा से ज़्यादा बातें", "$budget", { budget -= 6; p.roomBudget = budget; budget = p.roomBudget }, { budget += 6; p.roomBudget = budget; budget = p.roomBudget })
        Text("आपकी अपनी बात का जवाब इससे कभी नहीं रुकता। Relay में इनकी प्राथमिकता सबसे कम है, इसलिए आपके सीधे सवालों का कोटा नहीं खाता।", color = DIM, fontSize = 12.sp)
    }
    Sec("आवाज़ वाला दृश्य") {
        SwitchRow("बोलते समय उपशीर्षक दिखाओ", "", subs) { subs = it; p.roomSubs = it }
    }
}
