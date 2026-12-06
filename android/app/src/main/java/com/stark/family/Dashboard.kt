package com.stark.family

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * M22 main dashboard (the home screen): commander header, the holo-tower, system status, nine big tiles that open the real
 * screens, a row of the eight characters (each opens its own home page) and a bottom bar. Everything is themed by the active character.
 */
@Composable
fun DashboardScreen(vm: ChatViewModel, onBubble: () -> Unit) {
    val t = LocalStarkTheme.current
    var more by remember { mutableStateOf(false) }

    val calm = t.reduceMotion || !t.effects
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Spacer(Modifier.height(10.dp))
            // header
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(48.dp).clip(CircleShape).border(1.5.dp, t.accent, CircleShape), contentAlignment = Alignment.Center) {
                    Avatar(vm.character, 44.dp, false)
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text("स्टार्क परिवार", color = t.fg, fontSize = 20.sp, fontWeight = FontWeight.Bold, fontFamily = t.fontFamily)
                    Text("AI कमांडर · ${vm.character.name} सक्रिय", color = t.accent2, fontSize = 12.sp, fontFamily = t.fontFamily)
                }
                TextButton(onClick = { vm.showSettings = true }) { Text("⚙", fontSize = 22.sp, color = t.accent2) }
            }

            // hero: the holo-tower
            Box(Modifier.fillMaxWidth().depth3D(1.3f).liftGlow(t.accent, t.shape(-6), 14).glass(t, -6)) {
                HoloTowerHero(t.accent, t.accent2, t.reduceMotion || !t.effects)
            }

            // system status
            val mic = Ears.listening
            val bubble = OverlayService.running
            Row(Modifier.fillMaxWidth().glass(t, -8).padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("सिस्टम स्थिति", color = t.fg, fontSize = 14.sp, fontWeight = FontWeight.Bold, fontFamily = t.fontFamily)
                    Text(
                        if (vm.killed) "सब बंद है (kill switch)" else "सारे सिस्टम चालू" +
                            (if (mic) " · 🎤 सुन रहा" else "") + (if (bubble) " · 🫧 बबल चालू" else ""),
                        color = t.dim, fontSize = 12.sp, fontFamily = t.fontFamily,
                    )
                }
                Box(Modifier.size(10.dp).clip(CircleShape).background(if (vm.killed) t.error else t.accent))
                Text(if (vm.killed) "  ⛔ रुका" else "  ऑनलाइन", color = if (vm.killed) t.error else t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }

            // nine tiles (each opens a real screen)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashTile("💬", "AI चैट", t) { vm.showDash = false }
                DashTile("🏠", "फ़ैमिली रूम", t) { vm.showRoom = true }
                DashTile("🎛", "कमांड सेंटर", t) { vm.showCommand = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashTile("🧩", "स्किल्स", t) { vm.showSkills = true }
                DashTile("📚", "मेमोरी", t) { vm.showMemory = true }
                DashTile("🛡", "सुरक्षा", t) { vm.showSecurity = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashTile("📷", "कैमरा (Edith)", t) { vm.showCommand = true }
                DashTile("⚡", "ऑटोमेशन", t) { vm.showRules = true }
                DashTile("⋯", "और", t) { more = true }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DashTile("🧰", "सारे औज़ार: देखिए और सीधे चलाइए", t) { vm.showTools = true }
            }

            // the family
            Text("👨‍👩‍👧 परिवार — किरदार पर दबाइए", color = t.accent, fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = t.fontFamily)
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Characters.all.forEach { c ->
                    Column(
                        Modifier.width(76.dp).depth3D(0.8f).clip(RoundedCornerShape(14.dp))
                            .border(1.dp, c.accent.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .clickable { vm.showChar = c.id }.padding(vertical = 8.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Avatar(c, 46.dp, false)
                        Text(c.name, color = c.accent, fontSize = 12.sp, maxLines = 1)
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        // bottom bar
        Row(Modifier.fillMaxWidth().background(t.card.copy(alpha = 0.95f)).padding(vertical = 4.dp)) {
            BarBtn("🏠", "होम", true, t) { }
            BarBtn("🗼", "टावर", false, t) { vm.showHouse = true }
            BarBtn("🎛", "कमांड", false, t) { vm.showCommand = true }
            BarBtn("💬", "चैट", false, t) { vm.showDash = false }
        }
    }
    }

    if (more) {
        AlertDialog(
            onDismissRequest = { more = false },
            title = { Text("और", color = t.fg) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    MoreItem("🗼 Stark Tower (हर किरदार का कमरा)", t) { more = false; vm.showHouse = true }
                    MoreItem("🎨 रूप, थीम और बैटरी गार्ड", t) { more = false; vm.showTheme = true }
                    MoreItem("📋 गतिविधि लॉग", t) { more = false; vm.showActivity = true }
                    MoreItem("🧠 दिमाग़ की स्थिति (Brain Status)", t) { more = false; vm.openBrain() }
                    MoreItem(if (OverlayService.running) "🫧 बबल बंद करो" else "🫧 बबल चालू करो", t) { more = false; onBubble() }
                    MoreItem("🛡 अनुमतियाँ और फ़ोन की गाइड", t) { more = false; vm.showSetup = true }
                    MoreItem("🎛 परिवार की सेटिंग (Ultron, खोज)", t) { more = false; vm.showAssist = true }
                    MoreItem("⚙ Relay सेटिंग", t) { more = false; vm.showSettings = true }
                }
            },
            confirmButton = { TextButton(onClick = { more = false }) { Text("बंद", color = t.accent) } },
        )
    }
    if (vm.showSettings) SettingsDialog(vm)
    vm.brainText?.let { BrainDialog(it) { vm.brainText = null } }
}

@Composable
private fun RowScope.DashTile(icon: String, label: String, t: ThemeTokens, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).depth3D(1f).liftGlow(t.accent, t.shape(-4), 8).glass(t, -4).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 28.sp)
        Spacer(Modifier.height(4.dp))
        Text(label, color = t.fg, fontSize = 12.sp, maxLines = 1, fontFamily = t.fontFamily)
    }
}

@Composable
private fun RowScope.BarBtn(icon: String, label: String, on: Boolean, t: ThemeTokens, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 6.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(icon, fontSize = 20.sp)
        Text(label, color = if (on) t.accent else t.dim, fontSize = 11.sp)
    }
}

@Composable
private fun MoreItem(text: String, t: ThemeTokens, onClick: () -> Unit) {
    Text(
        text, color = t.fg, fontSize = 15.sp,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
    )
}
