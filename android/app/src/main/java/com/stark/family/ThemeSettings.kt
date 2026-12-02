package com.stark.family

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val TEXT_SCALES = listOf(0.9f to "छोटा", 1.0f to "सामान्य", 1.15f to "बड़ा", 1.3f to "बहुत बड़ा")

/** 🎨: looks, sounds and accessibility, and the JSON theme pack of every character (editable, checked before it is saved). */
@Composable
fun ThemeSettingsScreen(onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val p = remember { Prefs(ctx) }
    var reduce by remember { mutableStateOf(p.reduceMotion) }
    var contrast by remember { mutableStateOf(p.highContrast) }
    var effects by remember { mutableStateOf(p.effectsOn) }
    var sounds by remember { mutableStateOf(p.soundsOn) }
    var haptics by remember { mutableStateOf(p.hapticsOn) }
    var home by remember { mutableStateOf(p.towerHome) }
    var scale by remember { mutableStateOf(p.textScale) }
    var sel by remember { mutableStateOf("jarvis") }
    var text by remember(sel, Themes.rev) { mutableStateOf(Themes.packJson(ctx, sel).toString(2)) }
    var msg by remember { mutableStateOf("") }
    BackHandler(onBack = onClose)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← वापस", color = t.accent2) }
            Text("🎨 रूप, आवाज़ें, सुगमता", color = t.accent, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        }

        Panel("सुगमता") {
            Toggle("कम हलचल (reduce motion)", "लोडर, चमक की लहर और बदलाव के एनिमेशन बंद। फ़ोन की 'एनिमेशन बंद' सेटिंग भी मानी जाती है।", reduce) {
                reduce = it; p.reduceMotion = it; Themes.bump()
            }
            Toggle("ज़्यादा कंट्रास्ट", "लिखावट सफ़ेद, किनारे साफ़ रंग के।", contrast) { contrast = it; p.highContrast = it; Themes.bump() }
            Text("लिखावट का आकार", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TEXT_SCALES.forEach { (v, name) ->
                    Chip(Math.abs(scale - v) < 0.03f, name, t.accent) { scale = v; p.textScale = v; Themes.bump() }
                }
            }
        }
        Panel("चमक और प्रभाव") {
            Toggle(
                "पीछे की चमक, HUD जाल और स्कैन-लहर",
                "कमज़ोर फ़ोन या बैटरी सेवर में यह अपने-आप बंद रहता है। Android 13+ पर शेडर से बनता है, पुराने फ़ोन पर सादी चमक।",
                effects,
            ) { effects = it; p.effectsOn = it; Themes.bump() }
            Toggle("ऐप Tower से खुले", "बंद करने पर ऐप सीधे चैट पर खुलेगा।", home) { home = it; p.towerHome = it }
        }
        LookPanel()
        DynamicsPanel()
        BatteryPanel()
        Panel("आवाज़ें और कंपन") {
            Toggle("किरदार के हिसाब से कंपन", "किरदार बदलने, जवाब आने, गड़बड़ होने पर हल्का कंपन। हर किरदार का अपना पैटर्न।", haptics) { haptics = it; p.hapticsOn = it }
            Toggle("छोटी आवाज़ें", "बदलने/जवाब/गड़बड़ पर छोटी धुन। किरदार के बोलते समय कभी नहीं बजती।", sounds) { sounds = it; p.soundsOn = it }
            Text(
                "अपनी आवाज़ें लगाने के लिए: app/src/main/assets/sounds/ में <किरदार>_<घटना>.ogg रखिए (घटनाएँ: switch, ok, error, summon), जैसे jarvis_ok.ogg।",
                color = t.dim, fontSize = 12.sp,
            )
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { Feedback.event(ctx, if (sel == "room") "jarvis" else sel, "ok"); msg = "▶ ${sel} की आवाज़/कंपन चलाया" }) { Text("▶ आज़माइए", color = t.accent2) }
            }
        }
        Panel("किरदार का थीम (JSON)") {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                (Characters.all.map { it.id } + "room").forEach { id ->
                    val nm = if (id == "room") "परिवार कमरा" else Characters.byId(id).name
                    Chip(sel == id, nm, t.accent) { sel = id; msg = "" }
                }
            }
            val pv = Themes.tokens(ctx, sel)
            Row(
                Modifier.fillMaxWidth().padding(top = 8.dp).glass(pv).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalStarkTheme provides pv) { ThemedLoader(32.dp) }
                Column {
                    Text(pv.title, color = pv.accent, fontWeight = FontWeight.Bold, fontFamily = pv.fontFamily)
                    Text("नमूना: यह इस थीम की लिखावट है।", color = pv.fg, fontSize = 13.sp, fontFamily = pv.fontFamily)
                }
            }
            OutlinedTextField(
                value = text, onValueChange = { text = it }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp), minLines = 8, maxLines = 16,
                textStyle = androidx.compose.ui.text.TextStyle(fontFamily = FontFamily.Monospace, fontSize = 12.sp),
            )
            Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    val err = Themes.validate(text)
                    if (err != null) {
                        msg = "✗ $err"
                    } else {
                        p.setThemeOverride(sel, text)
                        Themes.bump()
                        msg = "✓ सेव हो गया। ऊपर नमूने में दिख रहा है।"
                    }
                }) { Text("✔ जाँचो और सेव करो") }
                TextButton(onClick = { p.setThemeOverride(sel, ""); Themes.bump(); msg = "↺ डिफ़ॉल्ट थीम लौट आई" }) { Text("↺ डिफ़ॉल्ट", color = t.accent2) }
            }
            if (msg.isNotBlank()) Text(msg, color = if (msg.startsWith("✗")) t.error else t.accent2, fontSize = 13.sp, modifier = Modifier.padding(top = 4.dp))
            Text(
                "रंग #RRGGBB में। type.family: sans, serif, mono, cursive, condensed, rounded। अपना फ़ॉन्ट: .ttf को app/src/main/assets/fonts/ में रखकर type.asset में नाम लिखिए (देवनागरी न हो तो फ़ोन का फ़ॉन्ट अपने-आप साथ देगा)। shape.style: round या cut। loader: rings, orb, scan, gem, glitch, gear।",
                color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp),
            )
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    val t = LocalStarkTheme.current
    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(t, -6).padding(12.dp)) {
        Text(title, color = t.fg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Spacer(Modifier.height(6.dp))
        content()
    }
}

@Composable
private fun Toggle(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
    val t = LocalStarkTheme.current
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(label, color = t.fg, fontSize = 14.sp)
            if (sub.isNotBlank()) Text(sub, color = t.dim, fontSize = 12.sp)
        }
        Switch(checked = on, onCheckedChange = onChange)
    }
}

@Composable
private fun Chip(selected: Boolean, label: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.clip(shape).background(if (selected) accent.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, accent.copy(alpha = if (selected) 1f else 0.4f), shape).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, color = accent, fontSize = 13.sp) }
}
