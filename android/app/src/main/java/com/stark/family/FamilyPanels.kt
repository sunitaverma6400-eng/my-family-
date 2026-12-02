package com.stark.family

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 🎭 How the family treats each other (M16): moods, the drifting Ultron-Vision tension, soft mode when I am tired,
 * the little robots being scolded and forgiven, and the debate offer. All words only; nothing here changes what anybody may do.
 */
@Composable
fun DynamicsPanel() {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val p = remember { Prefs(ctx) }
    var on by remember { mutableStateOf(p.dynamicsOn) }
    var soft by remember { mutableStateOf(p.softOn) }
    var debate by remember { mutableStateOf(p.debateOn) }
    var tick by remember { mutableIntStateOf(0) }
    val uv = remember(tick, on) { Dynamics.ultronVision(ctx) }
    val vu = remember(tick, on) { Dynamics.visionUltron(ctx) }
    val scoldDume = remember(tick, on) { Dynamics.offset(ctx, "ultron>dume") }
    val scoldU = remember(tick, on) { Dynamics.offset(ctx, "ultron>u") }
    val softNow = remember(tick, soft) { Dynamics.soft(ctx) }

    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(t, -6).padding(12.dp)) {
        Text("🎭 परिवार का स्वभाव", color = t.fg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "सब सिर्फ़ बातों में: मूड, नोक-झोंक और रिश्ते किसी का अधिकार नहीं बदलते। सब कुछ सिर्फ़ इसी फ़ोन में रहता है।",
            color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp),
        )

        Text("आज का मूड", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Characters.all.forEach { c ->
                val m = remember(tick, c.id) { Mood.get(ctx, c.id) }
                Text(Mood.emoji(m) + " " + c.name + ": " + Mood.label(m), color = c.accent, fontSize = 12.sp)
            }
        }

        Text("रिश्तों की गर्मी", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Text(
            "Ultron → Vision: " + "%.2f".format(uv) + " (" + Dynamics.label(uv) + ")   |   Vision → Ultron: " + "%.2f".format(vu) + " (" + Dynamics.label(vu) + ")",
            color = t.accent, fontSize = 12.sp,
        )
        Text(
            "Ultron का Dum-E पर: " + signed(scoldDume) + "   |   U पर: " + signed(scoldU) + "  (+ = हाल में डाँटा, - = माफ़ किया)",
            color = t.dim, fontSize = 12.sp,
        )
        Text(
            if (softNow) "अभी: 🌙 नरम मोड चालू (आप थके लगे या रात बहुत हो गई): Ultron नहीं भिड़ेगा, Vision और Jarvis शांत बात करेंगे।" else "अभी: नरम मोड बंद।",
            color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
        )

        FpToggle("रिश्ते बदलते रहें", "बहस के बाद गर्मी बढ़ती है, Jarvis के शांत कराने या Vision के सही निकलने पर घटती है, और एक दिन में धीरे-धीरे सामान्य हो जाती है।", on) {
            on = it
            p.dynamicsOn = it
            tick++
        }
        FpToggle("थका हूँ तो नरम", "आपके शब्द थके या उदास लगें, या रात साढ़े ग्यारह के बाद, तो बहस और ताने बंद; Vision और Jarvis सँभाल लेते हैं।", soft) {
            soft = it
            p.softOn = it
            tick++
        }
        FpToggle("बहस का सुझाव", "फ़ैसले या सही-ग़लत वाला सवाल पूछें तो नोटिफ़िकेशन में Ultron-Vision की बहस का न्योता (दिन में दो से ज़्यादा नहीं, कभी अचानक आवाज़ नहीं)।", debate) {
            debate = it
            p.debateOn = it
        }
        TextButton(onClick = { Dynamics.reset(ctx); tick++ }) { Text("↺ सब रिश्ते सामान्य करो", color = t.accent2) }
    }
}

private fun signed(v: Double): String = (if (v >= 0) "+" else "") + "%.2f".format(v)

/**
 * 🔋 The battery guard (M16): what the app is doing about the battery right now, what woke up today, and the battery used
 * per hour measured from the 15-minute log. Android's own Settings > Battery shows the real totals; this shows why.
 */
@Composable
fun BatteryPanel() {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val p = remember { Prefs(ctx) }
    var guard by remember { mutableStateOf(p.guardOn) }
    var night by remember { mutableStateOf(p.wakeNightPause) }
    var tick by remember { mutableIntStateOf(0) }
    val prof = remember(tick, guard) { PowerGuard.recheck(); PowerGuard.profile(ctx) }
    val why = remember(tick, guard) { PowerGuard.why(ctx) }
    val counts = remember(tick) { PowerGuard.counts(ctx) }
    val drain = remember(tick) { PowerGuard.drainPerHour(ctx) }
    val log = remember(tick) { PowerGuard.log(ctx) }
    val fmt = remember { SimpleDateFormat("HH:mm", Locale.US) }

    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(t, -6).padding(12.dp)) {
        Text("🔋 बैटरी गार्ड", color = t.fg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "जो काम दिन भर चल सकते हैं (माइक से नाम सुनना, 15 मिनट की जाँच, गतिविधि पहचान, परिवार की अपने-आप की बातचीत) उन्हें बैटरी देखकर धीमा किया जाता है। " +
                "आपने जो ख़ुद माँगा वह कभी नहीं रोका जाता।",
            color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp),
        )
        Text(
            "अभी: " + prof.label + (if (why.isNotBlank()) " (" + why + ")" else ""),
            color = if (prof == PowerProfile.NORMAL) t.accent else t.error, fontSize = 13.sp, fontWeight = FontWeight.Bold,
        )
        Text(
            when (prof) {
                PowerProfile.NORMAL -> "सब कुछ आपकी सेटिंग के हिसाब से चल रहा है।"
                PowerProfile.SAVER -> "नाम से बुलाना सिर्फ़ स्क्रीन चालू होने पर, सुनने के राउंड के बीच आराम; गतिविधि-जाँच हर 5 मिनट; परिवार अपने-आप नहीं बोलेगा।"
                PowerProfile.ULTRA -> "नाम से बुलाना, गतिविधि-जाँच और परिवार की अपने-आप की बातचीत बंद। चार्ज करते ही सब लौट आएगा।"
            },
            color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp),
        )

        Text("आज कितनी बार जागा", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Text(
            "🎤 माइक के राउंड: " + (counts["wake"] ?: 0) + "\n🔁 15 मिनट की जाँच: " + (counts["worker"] ?: 0) +
                "\n🚶 गतिविधि रिपोर्ट: " + (counts["activity"] ?: 0) + "\n🌐 relay कॉल: " + (counts["relay"] ?: 0) +
                "\n🏠 परिवार की पंक्तियाँ: " + (counts["family"] ?: 0),
            color = t.dim, fontSize = 12.sp,
        )

        Text("बैटरी का ख़र्च", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Text(
            if (drain != null) "लगभग " + "%.1f".format(drain) + "% प्रति घंटा (पिछले बिना-चार्ज दौर में)"
            else "अभी आँकड़े कम हैं: कम से कम पौन घंटे बिना चार्ज चलने दीजिए।",
            color = t.accent, fontSize = 12.sp,
        )
        if (log.isNotEmpty()) {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                log.takeLast(12).forEach { s ->
                    Text(fmt.format(Date(s.time)) + " " + s.pct + "%" + (if (s.charging) "⚡" else ""), color = t.dim, fontSize = 11.sp)
                }
            }
        }
        TextButton(onClick = { PowerGuard.logSample(ctx); tick++ }) { Text("🔄 अभी का नमूना लो / ताज़ा करो", color = t.accent2) }

        FpToggle("बैटरी गार्ड चालू", "बंद करने पर ऐप हमेशा पूरी ताक़त से चलता है (बैटरी ज़्यादा जाएगी)।", guard) {
            guard = it
            p.guardOn = it
            PowerGuard.recheck()
            tick++
        }
        FpToggle("रात में नाम से बुलाना रोको", "शांत घंटों में, जब स्क्रीन बंद हो, माइक सुनना रुका रहता है। स्क्रीन जलाते ही लौट आता है।", night) {
            night = it
            p.wakeNightPause = it
        }
        Text(
            "पूरे दिन की जाँच: फ़ोन को सामान्य रखकर दिन भर चलने दीजिए, रात को यहाँ 'प्रति घंटा ख़र्च' देखिए और Android सेटिंग > बैटरी में इस ऐप का हिस्सा मिलाइए।",
            color = t.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp),
        )
    }
}

@Composable
private fun FpToggle(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalStarkTheme.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = t.fg, fontSize = 14.sp)
            if (sub.isNotBlank()) Text(sub, color = t.dim, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}
