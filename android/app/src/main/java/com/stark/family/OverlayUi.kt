package com.stark.family

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val FG = Color(0xFFEDEDED)
private val DIM = Color(0xFF8A8A8A)
private val CARD = Color(0xFF0A0A0A)

/**
 * One character, drawn in the look that is right for this place and this phone right now:
 * stylized (light), hologram (shader), or realistic 3D. [spot] says where it is shown (the floating bubble always stays light,
 * lists use the lighter looks); [force] shows one look regardless of auto-quality (used by the settings preview).
 */
@Composable
fun Avatar(c: Character, avatarSize: Dp, active0: Boolean, spot: Spot = Spot.LIST, force: LookMode? = null) {
    val look = rememberLook(c.id, spot, avatarSize.value, force)
    val ctx = LocalContext.current
    // mood colours the animation a little: a sad one moves slower, a happy one quicker (re-read every 10 seconds with the look)
    val speed = remember(look) { 1f + 0.35f * Mood.get(ctx, c.id) }
    // M22i: if you asked for the realistic look and a face portrait exists, show the FACE wherever live 3D is not running
    val face = remember(c.id, look.requested) { if (look.requested == LookMode.REALISTIC) FaceArt.load(ctx, c.id) else null }
    val liveGpu = look.mode == LookMode.REALISTIC && spot == Spot.MAIN && FilamentGate.canUse(ctx, c.id, look.tier)
    if (face != null && !liveGpu) {
        FaceAvatar(c, avatarSize, active0 || Speaker.speaking, face)
    } else when (look.mode) {
        LookMode.STYLIZED -> StylizedAvatar(c, avatarSize, active0, speed)
        LookMode.HOLOGRAM -> HoloAvatar(c, avatarSize, active0 || Speaker.speaking, look.fps, spot == Spot.MAIN, speed)
        LookMode.REALISTIC ->
            // M22: your own .glb on the GPU (Filament) in the main spot; otherwise (or if it cannot start) the built-in software 3D
            if (spot == Spot.MAIN && FilamentGate.canUse(ctx, c.id, look.tier)) {
                FilamentAvatar(c, avatarSize, active0 || Speaker.speaking, look.fps, look.lod, true, speed)
            } else {
                RealAvatar(c, avatarSize, active0 || Speaker.speaking, look.fps, look.lod, spot == Spot.MAIN, speed)
            }
    }
}

/** The stylized look: rotating HUD rings in the character colours (light on battery; the default for the bubble). */
@Composable
fun StylizedAvatar(c: Character, avatarSize: Dp, active0: Boolean, speed: Float = 1f) {
    val active = active0 || Speaker.speaking  // rings speed up while the character is speaking
    val still = LocalStarkTheme.current.reduceMotion  // "reduce motion": the rings barely move
    val k = speed.coerceIn(0.5f, 1.5f)  // mood: sad = slower, happy = quicker
    val t = rememberInfiniteTransition(label = "avatar")
    val spin by t.animateFloat(
        initialValue = 0f, targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(if (still) 3_600_000 else ((if (active) 2200 else 9000) / k).toInt(), easing = LinearEasing)),
        label = "spin",
    )
    val pulse by t.animateFloat(
        initialValue = 0.85f, targetValue = 1.12f,
        animationSpec = infiniteRepeatable(tween(if (still) 3_600_000 else ((if (active) 450 else 1800) / k).toInt()), RepeatMode.Reverse),
        label = "pulse",
    )
    Canvas(Modifier.size(avatarSize)) {
        val r = this.size.minDimension / 2f
        val ctr = center
        drawCircle(Color.Black, radius = r)
        drawCircle(c.accent.copy(alpha = 0.18f), radius = r * 0.98f)
        rotate(spin, pivot = ctr) {
            for (i in 0 until 3) {
                drawArc(
                    color = c.accent, startAngle = i * 120f, sweepAngle = 80f, useCenter = false,
                    topLeft = Offset(ctr.x - r * 0.86f, ctr.y - r * 0.86f),
                    size = Size(r * 1.72f, r * 1.72f),
                    style = Stroke(width = r * 0.11f, cap = StrokeCap.Round),
                )
            }
        }
        rotate(-spin * 1.6f, pivot = ctr) {
            for (i in 0 until 2) {
                drawArc(
                    color = c.accent2, startAngle = i * 180f, sweepAngle = 110f, useCenter = false,
                    topLeft = Offset(ctr.x - r * 0.6f, ctr.y - r * 0.6f),
                    size = Size(r * 1.2f, r * 1.2f),
                    style = Stroke(width = r * 0.07f, cap = StrokeCap.Round),
                )
            }
        }
        drawCircle(c.accent2, radius = r * (0.27f + 0.13f * Speaker.level) * pulse)  // the middle "mouth" follows the voice
        when (c.id) {
            "vision" -> drawCircle(Color(0xFFF2C14E), radius = r * 0.09f, center = Offset(ctr.x, ctr.y - r * 0.42f))
            "ultron" -> {
                drawCircle(Color(0xFFFF3B30), radius = r * 0.07f, center = Offset(ctr.x - r * 0.12f, ctr.y))
                drawCircle(Color(0xFFFF3B30), radius = r * 0.07f, center = Offset(ctr.x + r * 0.12f, ctr.y))
            }
        }
    }
}

@Composable
fun OverlayUi(
    mode: Mode, ch: Character, said: String, busy: Boolean, waking: Boolean, input: String,
    results: List<String>, pendingText: String?, onDecision: (Boolean) -> Unit,
    hud: AgentHud, onResume: () -> Unit, report: String?, onRerun: () -> Unit,
    onInput: (String) -> Unit, onSend: (String) -> Unit, onPick: (Character) -> Unit,
    onBubbleTap: () -> Unit, onDrag: (Float, Float) -> Unit, onCollapse: () -> Unit, onStop: () -> Unit,
    onKillAll: () -> Unit,
    onRoomMode: () -> Unit = {},
    onMic: () -> Unit = {},
    onLook: () -> Unit = {},
) {
    StarkTheme(ch) {
        when (mode) {
            Mode.BUBBLE -> Box(
                Modifier.size(60.dp).clip(CircleShape).background(Color.Black)
                    .border(1.5.dp, ch.accent, CircleShape)
                    .pointerInput(Unit) { detectTapGestures(onTap = { onBubbleTap() }) }
                    .pointerInput(Unit) {
                        detectDragGestures { change, drag ->
                            change.consume()
                            onDrag(drag.x, drag.y)
                        }
                    },
                contentAlignment = Alignment.Center,
            ) { Avatar(ch, 52.dp, false, Spot.BUBBLE) }

            Mode.PICKER -> Column(
                Modifier.width(300.dp).clip(RoundedCornerShape(20.dp)).background(CARD)
                    .border(1.dp, ch.accent, RoundedCornerShape(20.dp)).padding(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("किसे बुलाएँ?", color = ch.accent, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                    TextButton(onClick = onCollapse) { Text("✕", color = DIM) }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Characters.all.forEach { c ->
                        Column(Modifier.clickable { onPick(c) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Avatar(c, 52.dp, false, Spot.BUBBLE)
                            Text(c.name, color = c.accent, fontSize = 12.sp)
                        }
                    }
                }
            }

            Mode.WORKING -> Column(
                Modifier.width(300.dp).clip(RoundedCornerShape(18.dp)).background(CARD)
                    .border(1.dp, ch.accent, RoundedCornerShape(18.dp)).padding(10.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(ch, 40.dp, true, Spot.MAIN)
                    Column(Modifier.weight(1f).padding(start = 8.dp)) {
                        Text("${ch.name} · क़दम ${hud.step}/${hud.max}${if (hud.sending) "  📤 स्क्रीन relay को" else ""}", color = ch.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Text(hud.line.ifBlank { "काम कर रहा हूँ…" }, color = FG, fontSize = 13.sp, maxLines = 2)
                    }
                    if (hud.paused) TextButton(onClick = onResume) { Text("▶", color = Color(0xFF5BE38A), fontSize = 20.sp) }
                    TextButton(onClick = onStop) { Text("⏹", color = Color(0xFFFF5D5D), fontSize = 20.sp) }
                    TextButton(onClick = onKillAll) { Text("⛔", fontSize = 18.sp) }
                }
                if (hud.paused) Text("आपने स्क्रीन छुई, इसलिए रुका हूँ। ▶ से जारी रखिए, ⏹ से रोकिए।", color = DIM, fontSize = 12.sp)
                else Text("🔒 स्क्रीन की जानकारी सिर्फ़ आपके relay और LLM तक जाती है", color = DIM, fontSize = 10.sp)
                if (pendingText != null) {
                    Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                        Text(pendingText, color = FG, fontWeight = FontWeight.Bold, fontSize = 14.sp, modifier = Modifier.padding(bottom = 6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(ch.accent)
                                    .clickable { onDecision(true) }.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("हाँ", color = Color.Black, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).border(1.dp, DIM, RoundedCornerShape(12.dp))
                                    .clickable { onDecision(false) }.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("नहीं", color = FG) }
                        }
                    }
                }
            }

            Mode.CHAT -> {
              val look = rememberLook(ch.id, Spot.MAIN, 120f)
              val stage = look.mode != LookMode.STYLIZED
              Column(
                Modifier.width(300.dp).clip(RoundedCornerShape(20.dp)).background(CARD)
                    .border(1.dp, ch.accent, RoundedCornerShape(20.dp)).padding(12.dp),
              ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!stage) {
                        Avatar(ch, 64.dp, busy, Spot.MAIN)
                        Spacer(Modifier.width(10.dp))
                    }
                    Column(Modifier.weight(1f)) {
                        Text(ch.name, color = ch.accent, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Text(
                            when {
                                waking -> "Relay जाग रहा है…"
                                busy -> "सोच रहा हूँ…"
                                else -> "सुन रहा हूँ"
                            },
                            color = DIM, fontSize = 12.sp,
                        )
                        Text(
                            "🔮 " + look.mode.label + if (look.mode != look.requested) " ⚠" else "",
                            color = ch.accent, fontSize = 11.sp,
                            modifier = Modifier.clickable { onLook() }.padding(top = 2.dp),
                        )
                    }
                    TextButton(onClick = onRoomMode) { Text("🏠", fontSize = 16.sp) }
                    TextButton(onClick = onKillAll) { Text("⛔", fontSize = 16.sp) }
                    TextButton(onClick = onCollapse) { Text("✕", color = DIM, fontSize = 18.sp) }
                }
                if (stage) {
                    Box(Modifier.fillMaxWidth().padding(top = 2.dp), contentAlignment = Alignment.Center) {
                        Avatar(ch, 120.dp, busy, Spot.MAIN)
                    }
                }
                if (report != null) {
                    Box(Modifier.padding(top = 8.dp).heightIn(max = 280.dp).verticalScroll(rememberScrollState())) {
                        ReportCard(ch, report, onRerun)
                    }
                } else if (said.isNotEmpty()) {
                    Box(Modifier.padding(top = 8.dp).heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
                        Text(said, color = FG, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                } else if (!busy) {
                    Row(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("नमस्ते", "आज क्या करूँ?").forEach { s ->
                            Box(
                                Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, ch.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                                    .clickable { onSend(s) }.padding(horizontal = 12.dp, vertical = 6.dp),
                            ) { Text(s, color = ch.accent, fontSize = 13.sp) }
                        }
                    }
                }
                results.forEach { line ->
                    Text(
                        line, fontSize = 13.sp, lineHeight = 18.sp, modifier = Modifier.padding(top = 6.dp),
                        color = if (line.startsWith("✓")) Color(0xFF5BE38A) else Color(0xFFFF8A80),
                    )
                }
                if (pendingText != null) {
                    Column(Modifier.fillMaxWidth().padding(top = 10.dp)) {
                        Text("पूछ रहा हूँ — करूँ?", color = DIM, fontSize = 12.sp)
                        Text(pendingText, color = FG, fontWeight = FontWeight.Bold, fontSize = 15.sp, modifier = Modifier.padding(vertical = 4.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).background(ch.accent)
                                    .clickable { onDecision(true) }.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("हाँ", color = Color.Black, fontWeight = FontWeight.Bold) }
                            Box(
                                Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).border(1.dp, DIM, RoundedCornerShape(12.dp))
                                    .clickable { onDecision(false) }.padding(vertical = 10.dp),
                                contentAlignment = Alignment.Center,
                            ) { Text("नहीं", color = FG) }
                        }
                    }
                } else Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedTextField(
                        value = input, onValueChange = onInput,
                        modifier = Modifier.weight(1f),
                        placeholder = { Text("बोलिए…", color = DIM) },
                        maxLines = 3,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                        keyboardActions = KeyboardActions(onSend = { onSend(input) }),
                    )
                    TextButton(onClick = onMic) { Text(if (Ears.listening) "🔴" else "🎤", fontSize = 20.sp) }
                    if (busy) {
                        TextButton(onClick = onStop) { Text("⏹", color = Color(0xFFFF5D5D), fontSize = 22.sp) }
                    } else {
                        TextButton(onClick = { onSend(input) }) { Text("➤", color = ch.accent, fontSize = 22.sp) }
                    }
                }
              }
            }
        }
    }
}


/** The structured result of a screen task: स्थिति / सबूत / संभावित कारण / सुझाव, plus what to do next. */
class ReportParts(val status: String, val level: Int, val evidence: String, val cause: String, val fix: String)

fun parseReport(t: String): ReportParts {
    val keys = listOf("स्थिति:", "सबूत:", "संभावित कारण:", "सुझाव:")
    val map = mutableMapOf<String, StringBuilder>()
    var cur: String? = null
    for (raw in t.lines()) {
        val line = raw.trim()
        val k = keys.firstOrNull { line.startsWith(it) }
        if (k != null) {
            cur = k
            map[k] = StringBuilder(line.removePrefix(k).trim())
        } else if (cur != null && line.isNotEmpty()) {
            map[cur]?.append("\n")?.append(line)
        }
    }
    val st = map["स्थिति:"]?.toString().orEmpty()
    val level = when {
        st.contains("त्रुटि") -> 2
        st.contains("चेतावनी") -> 1
        st.contains("ठीक") -> 0
        else -> 3
    }
    return ReportParts(st, level, map["सबूत:"]?.toString().orEmpty(), map["संभावित कारण:"]?.toString().orEmpty(), map["सुझाव:"]?.toString().orEmpty())
}

@Composable
fun ReportCard(ch: Character, text: String, onRerun: () -> Unit) {
    val ctx = LocalContext.current
    val r = remember(text) { parseReport(text) }
    var copied by remember { mutableStateOf("") }
    fun copy(label: String, s: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, s))
        copied = "कॉपी हो गया ✓"
    }
    val chip = when (r.level) {
        0 -> Color(0xFF5BE38A)
        1 -> Color(0xFFFFC21A)
        2 -> Color(0xFFFF5D5D)
        else -> DIM
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.clip(RoundedCornerShape(10.dp)).border(1.dp, chip, RoundedCornerShape(10.dp)).padding(horizontal = 10.dp, vertical = 4.dp)) {
            Text("स्थिति: " + r.status.ifBlank { "—" }, color = chip, fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
        if (r.evidence.isNotBlank()) { Text("सबूत", color = ch.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold); Text(r.evidence, color = FG, fontSize = 14.sp, lineHeight = 20.sp) }
        if (r.cause.isNotBlank()) { Text("संभावित कारण", color = ch.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold); Text(r.cause, color = FG, fontSize = 14.sp, lineHeight = 20.sp) }
        if (r.fix.isNotBlank()) { Text("सुझाव (क़दम-दर-क़दम)", color = ch.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold); Text(r.fix, color = FG, fontSize = 14.sp, lineHeight = 20.sp) }
        if (r.level == 3) Text(text, color = FG, fontSize = 14.sp)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(
                "📋 रिपोर्ट कॉपी" to { copy("रिपोर्ट", text) },
                "🔧 सुझाव कॉपी" to { copy("सुझाव", r.fix.ifBlank { text }) },
                "🔁 फिर जाँचो" to onRerun,
            ).forEach { (name, act) ->
                Box(
                    Modifier.clip(RoundedCornerShape(16.dp)).border(1.dp, ch.accent.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                        .clickable { act() }.padding(horizontal = 12.dp, vertical = 6.dp),
                ) { Text(name, color = ch.accent, fontSize = 12.sp) }
            }
        }
        if (copied.isNotEmpty()) Text(copied, color = DIM, fontSize = 11.sp)
    }
}
