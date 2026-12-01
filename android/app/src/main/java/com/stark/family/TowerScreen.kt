package com.stark.family

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private class RoomDef(val title: String, val sub: String, val chars: List<String>, val family: Boolean = false)

private val ROOMS = listOf(
    RoomDef("🎛 Jarvis का कंट्रोल रूम", "घर और फ़ोन का संचालन, योजनाएँ", listOf("jarvis")),
    RoomDef("🛰 Edith का वॉच रूम", "स्क्रीन, कैमरा, सुरक्षा और फ़ोन की जाँच", listOf("edith")),
    RoomDef("📚 Vision की स्टडी", "सलाह, डायरी, गहरी बातें", listOf("vision")),
    RoomDef("🧪 Ultron की लैब", "विश्लेषण, योजना की कमियाँ, खरी बातें", listOf("ultron")),
    RoomDef("🛋 Friday का लाउंज", "रोज़ की बातें, सुबह और रात", listOf("friday")),
    RoomDef("🔧 वर्कशॉप", "Dum-E और U: सफ़ाई और फ़ाइलों के काम", listOf("dume", "u")),
    RoomDef("📘 Karen का हेल्प डेस्क", "टिप्स और समझाइशें", listOf("karen")),
    RoomDef("🏠 फ़ैमिली रूम (लिविंग रूम)", "होलो-टेबल: सब मिलकर बात करते हैं", emptyList(), true),
)

/**
 * Stark Tower: the home screen. A room for every character, each dressed in that character's own theme, and the living room
 * with the holo-table for the whole family. Tapping a room makes the whole app morph into that character's look.
 */
@Composable
fun TowerScreen(
    onPick: (String) -> Unit, onRoom: () -> Unit, onFamilyChat: () -> Unit, onTheme: () -> Unit, onClose: () -> Unit,
) {
    val t = LocalStarkTheme.current
    val state = rememberLazyListState()
    BackHandler(onBack = onClose)
    Box(Modifier.fillMaxSize()) {
        // parallax: the tower's walls and floors drift slower than the rooms in front of them
        Canvas(Modifier.fillMaxSize()) {
            val off = state.firstVisibleItemIndex * 300f + state.firstVisibleItemScrollOffset
            val step = 160.dp.toPx()
            var y = -((off * 0.25f) % step)
            while (y < size.height) {
                drawLine(t.accent.copy(alpha = 0.08f), Offset(0f, y), Offset(size.width, y), 1f)
                y += step
            }
            drawLine(t.accent.copy(alpha = 0.12f), Offset(size.width * 0.06f, 0f), Offset(size.width * 0.06f, size.height), 2f)
            drawLine(t.accent.copy(alpha = 0.12f), Offset(size.width * 0.94f, 0f), Offset(size.width * 0.94f, size.height), 2f)
        }
        Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
            Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onClose) { Text("← चैट", color = t.accent2) }
                Text("🗼 Stark Tower", color = t.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                TextButton(onClick = onTheme) { Text("🎨", fontSize = 20.sp) }
            }
            Text(
                "हर कमरे में एक किरदार रहता है। कमरे पर दबाइए: पूरा ऐप उसी के रंग-रूप में बदल जाएगा। 🎨 से रूप, आवाज़ें और सुगमता बदलिए।",
                color = t.dim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
            LazyColumn(
                state = state, modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                items(ROOMS) { r ->
                    RoomCard(r) {
                        if (r.family) onRoom() else onPick(r.chars.first())
                    }
                }
                item {
                    Text(
                        "🏠 पूरे परिवार से चैट में बात करें",
                        color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.glass(t, -6).clickable { onFamilyChat() }.padding(horizontal = 14.dp, vertical = 10.dp),
                    )
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

@Composable
private fun RoomCard(r: RoomDef, onOpen: () -> Unit) {
    val ctx = LocalContext.current
    val ids = if (r.family) Characters.all.map { it.id } else r.chars
    val tk = Themes.tokens(ctx, if (r.family) "room" else ids.first())
    Column(Modifier.fillMaxWidth().glass(tk).clickable { onOpen() }.padding(14.dp)) {
        Text(r.title, color = tk.accent, fontWeight = FontWeight.Bold, fontSize = 17.sp, fontFamily = tk.fontFamily)
        Text(r.sub, color = tk.dim, fontSize = 12.sp, fontFamily = tk.fontFamily)
        Spacer(Modifier.height(8.dp))
        if (r.family) {
            HoloTable(tk, ids)
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ids.forEach { id ->
                    val c = Characters.byId(id)
                    val mood = Mood.get(ctx, id)
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Avatar(c, 56.dp, false)
                        Text(c.name, color = tk.accent2, fontSize = 13.sp, fontFamily = tk.fontFamily)
                        Text("${Mood.emoji(mood)} ${Mood.label(mood)}", color = tk.fg, fontSize = 12.sp, fontFamily = tk.fontFamily)
                    }
                }
            }
        }
    }
}

/** Everyone around the holo-table: a glowing ellipse with the whole family standing on it. */
@Composable
private fun HoloTable(tk: ThemeTokens, ids: List<String>) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.fillMaxWidth()) {
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            ids.forEach { Avatar(Characters.byId(it), 40.dp, false) }
        }
        Canvas(Modifier.fillMaxWidth().height(34.dp)) {
            val w = size.width
            val h = size.height
            drawOval(
                tk.accent.copy(alpha = 0.55f), topLeft = Offset(w * 0.08f, h * 0.15f), size = Size(w * 0.84f, h * 0.7f),
                style = Stroke(width = 2.dp.toPx()),
            )
            drawOval(tk.accent2.copy(alpha = 0.22f), topLeft = Offset(w * 0.2f, h * 0.3f), size = Size(w * 0.6f, h * 0.4f))
        }
    }
}
