package com.stark.family

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 🎨 > रूप (M15): choose stylized / hologram / realistic 3D (for everyone, and per character), let auto-quality protect the battery,
 * cap the frame rate, and see exactly what is running and why. The preview can force any look to try it.
 */
@Composable
fun LookPanel() {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val p = remember { Prefs(ctx) }
    var global by remember { mutableStateOf(p.lookMode) }
    var auto by remember { mutableStateOf(p.autoQuality) }
    var fps by remember { mutableStateOf(p.fpsCap) }
    var models by remember { mutableStateOf(p.useModels) }
    var sel by remember { mutableStateOf("jarvis") }
    var preview by remember { mutableStateOf<LookMode?>(null) }
    val rev = Looks.rev
    val ch = Characters.byId(sel)
    val ov = remember(sel, rev) { p.lookOverride(sel) }
    val dec = remember(sel, rev, preview) { Looks.decide(ctx, sel, Spot.MAIN, 140f, preview) }
    val pw = remember(rev, preview) { Looks.power(ctx) }
    val modelNote = remember(sel, rev, preview, models) { ModelLib.note[sel].orEmpty() }

    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).glass(t, -6).padding(12.dp)) {
        Text("👁 किरदारों का रूप", color = t.fg, fontWeight = FontWeight.Bold, fontSize = 15.sp)
        Text(
            "स्टाइलिश = हल्का (डिफ़ॉल्ट)। होलोग्राम = स्कैनलाइन, चमकता किनारा, रंग-बँटवारा। रियल 3D = रोशनी और परछाईं वाला मॉडल। " +
                "Jarvis, Ultron और Vision शुरू में होलोग्राम हैं; बाक़ी नीचे के 'सबके लिए' रूप में।",
            color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(vertical = 4.dp),
        )

        Text("सबके लिए", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LookMode.values().forEach { m ->
                LkChip(global == m.key, m.label, t.accent) {
                    global = m.key
                    p.lookMode = m.key
                    Looks.resetDemotion()
                }
            }
        }

        Text("किरदार चुनिए", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 10.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Characters.all.forEach { c -> LkChip(sel == c.id, c.name, c.accent) { sel = c.id; preview = null } }
        }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LkChip(ov == "", "डिफ़ॉल्ट", t.accent2) { p.setLookOverride(sel, ""); Looks.resetDemotion() }
            LkChip(ov == "global", "सबके जैसा", t.accent2) { p.setLookOverride(sel, "global"); Looks.resetDemotion() }
            LookMode.values().forEach { m ->
                LkChip(ov == m.key, m.label, t.accent2) { p.setLookOverride(sel, m.key); Looks.resetDemotion() }
            }
        }

        // live preview: what really runs, or any look forced for a try
        Box(
            Modifier.fillMaxWidth().padding(top = 10.dp).height(160.dp).clip(RoundedCornerShape(14.dp)).background(Color(0xFF05070A)),
            contentAlignment = Alignment.Center,
        ) { Avatar(ch, 140.dp, false, Spot.MAIN, preview) }
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            LkChip(preview == null, "असली (ऑटो)", t.accent) { preview = null }
            LookMode.values().forEach { m -> LkChip(preview == m, "आज़माओ: " + m.label, t.accent) { preview = m } }
        }

        // what is running and why
        Column(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            val running = if (preview != null) "आज़माइश: " + dec.mode.label else "चल रहा: " + dec.mode.label + " (माँगा: " + dec.requested.label + ")"
            Text(running, color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            if (dec.reason.isNotBlank()) Text("कारण: " + dec.reason, color = t.dim, fontSize = 12.sp)
            Text(
                "फ़ोन: " + Looks.tierLabel(dec.tier) + " · बैटरी " + pw.pct + "%" + (if (pw.charging) " ⚡" else "") +
                    (if (pw.saver) " · सेवर चालू" else "") + (if (pw.hot) " · गरम" else "") + " · अधिकतम " + dec.fps + " fps",
                color = t.dim, fontSize = 12.sp,
            )
            if (Looks.fpsNow > 0f) Text("मापी हुई गति: " + "%.0f".format(Looks.fpsNow) + " fps", color = t.dim, fontSize = 12.sp)
            if (Looks.shaderNote.isNotBlank()) Text("होलोग्राम: " + Looks.shaderNote, color = t.dim, fontSize = 12.sp)
            if (modelNote.isNotBlank()) Text("3D मॉडल: " + modelNote, color = t.dim, fontSize = 12.sp)
            if (Looks.demoteNote.isNotBlank()) {
                Text("⚠ " + Looks.demoteNote, color = t.error, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
                TextButton(onClick = { Looks.resetDemotion() }) { Text("↺ फिर आज़माओ", color = t.accent2) }
            }
        }

        LkToggle(
            "ऑटो-क्वालिटी", "कमज़ोर फ़ोन, बैटरी सेवर, बैटरी 30% से कम, गरम फ़ोन, या धीमी गति दिखे तो रूप अपने-आप हल्का हो जाता है।", auto,
        ) { auto = it; p.autoQuality = it; Looks.resetDemotion() }

        Text("अधिकतम fps (होलोग्राम / 3D)", color = t.fg, fontSize = 14.sp, modifier = Modifier.padding(top = 6.dp))
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0 to "ऑटो", 15 to "15", 20 to "20", 30 to "30", 60 to "60").forEach { (v, name) ->
                LkChip(fps == v, name, t.accent) { fps = v; p.fpsCap = v; Looks.bump() }
            }
        }

        LkToggle(
            "अपने 3D मॉडल (GLB) चलाओ", "app/src/main/assets/models/<किरदार>.glb रखिए, जैसे vision.glb। भारी या ग़लत फ़ाइल हो तो बिल्ट-इन मॉडल दिखेगा।", models,
        ) {
            models = it
            p.useModels = it
            ModelLib.clear()
            Looks.bump()
        }
        TextButton(onClick = {
            Characters.all.forEach { c -> p.setLookOverride(c.id, "global") }
            Looks.resetDemotion()
        }) { Text("↺ सब किरदार 'सबके लिए' वाले रूप पर", color = t.accent2) }
        Spacer(Modifier.height(2.dp))
    }
}

@Composable
private fun LkToggle(label: String, sub: String, on: Boolean, onChange: (Boolean) -> Unit) {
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
private fun LkChip(selected: Boolean, label: String, accent: Color, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        Modifier.clip(shape).background(if (selected) accent.copy(alpha = 0.25f) else Color.Transparent)
            .border(1.dp, accent.copy(alpha = if (selected) 1f else 0.4f), shape).clickable { onClick() }.padding(horizontal = 12.dp, vertical = 6.dp),
    ) { Text(label, color = accent, fontSize = 13.sp) }
}
