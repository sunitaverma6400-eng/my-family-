package com.stark.family

import android.app.ActivityManager
import android.content.Context
import android.os.Environment
import android.os.StatFs
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** What one tile on a character's home page does: open a real screen, or put a starter sentence in the chat box (you press send). */
private class CharTile(val icon: String, val label: String, val screen: String? = null, val prompt: String? = null)

private class CharPage(val role: String, val status: String, val tiles: List<CharTile>, val quote: String, val meters: Boolean = false)

private val PAGES: Map<String, CharPage> = mapOf(
    "jarvis" to CharPage(
        "एग्ज़ीक्यूटिव असिस्टेंट और लाइफ़ मैनेजर", "ऑनलाइन",
        listOf(
            CharTile("🎙", "आवाज़ आदेश", prompt = "आज के मेरे सारे काम एक-एक करके बताओ और पहला शुरू करो"),
            CharTile("🗓", "स्मार्ट शेड्यूल", prompt = "आज और कल का मेरा शेड्यूल बनाओ"),
            CharTile("🔍", "क्विक सर्च", prompt = "इस बारे में खोजकर बताओ: "),
        ),
        "“सर, सब कुछ आपके नियंत्रण में है।”",
    ),
    "friday" to CharPage(
        "ऑपरेशन्स, मॉनिटरिंग और ऑटोमेशन", "निगरानी चालू",
        listOf(
            CharTile("📈", "सिस्टम मॉनिटर", screen = "command"),
            CharTile("⚙", "ऑटो टास्क", screen = "rules"),
            CharTile("🔔", "अलर्ट", screen = "activity"),
            CharTile("🌐", "नेटवर्क जाँच", prompt = "मेरे फ़ोन का नेटवर्क और relay ठीक है या नहीं, जाँचकर बताओ"),
        ),
        "सब सिस्टम सामान्य। नेटवर्क स्थिर।", meters = true,
    ),
    "ultron" to CharPage(
        "रणनीतिक विश्लेषण और काम का संयोजन", "सिस्टम ऑनलाइन",
        listOf(
            CharTile("🕹", "स्मार्ट कंट्रोल", screen = "command"),
            CharTile("📊", "विश्लेषण", prompt = "मेरी इस योजना की कमियाँ खरी-खरी बताओ: "),
            CharTile("⚙", "ऑटोमेशन", screen = "rules"),
        ),
        "“मैं कमियाँ दिखाता हूँ, ताकि आप जीतें।”",
    ),
    "vision" to CharPage(
        "ज्ञान और रिसर्च इंटेलिजेंस", "सोच रहा है…",
        listOf(
            CharTile("📖", "विषय खोजो", prompt = "इस विषय को सरल हिंदी में समझाओ: "),
            CharTile("🔬", "गहरी रिसर्च", prompt = "इस पर गहरी रिसर्च करके स्रोत सहित बताओ: "),
            CharTile("❓", "जवाब पाओ", prompt = "मेरे इस सवाल का सोच-समझकर जवाब दो: "),
        ),
        "“समझ, जानकारी से बड़ी होती है।”",
    ),
    "karen" to CharPage(
        "क्रिएटिव स्टूडियो और कंटेंट डिज़ाइनर", "क्रिएटिव मोड",
        listOf(
            CharTile("✏", "कुछ भी लिखो", prompt = "मेरे लिए यह लिखो: "),
            CharTile("🎨", "डिज़ाइन आइडिया", prompt = "इसके लिए डिज़ाइन के आइडिया दो: "),
            CharTile("🎬", "मीडिया आइडिया", prompt = "एक छोटे वीडियो का आइडिया और स्क्रिप्ट दो: "),
        ),
        "“चलिए साथ मिलकर कुछ कमाल बनाएँ!”",
    ),
    "dume" to CharPage(
        "डिवाइस हेल्पर और प्रैक्टिकल असिस्टेंट", "मदद के लिए तैयार",
        listOf(
            CharTile("🔧", "डिवाइस टूल्स", screen = "setup"),
            CharTile("⚡", "क्विक एक्शन", prompt = "5 मिनट का टाइमर लगा दो"),
            CharTile("💡", "स्मार्ट टिप्स", prompt = "मेरे फ़ोन की बैटरी और जगह बचाने के आसान तरीक़े बताओ"),
        ),
        "“हेलो! मैं Dum-E हूँ। क्या चाहिए?”", meters = true,
    ),
    "u" to CharPage(
        "अनुकूल साथी और सीखने वाला AI", "साथ में",
        listOf(
            CharTile("🎓", "साथ सीखें", prompt = "आज मुझे कुछ नया सिखाओ, छोटे-छोटे हिस्सों में"),
            CharTile("🎮", "खेल और मज़ा", prompt = "चलो एक छोटा-सा शब्दों का खेल खेलें"),
            CharTile("💚", "मन की बात", prompt = "मुझे आज थोड़ा बात करने का मन है"),
            CharTile("🌱", "लाइफ़ कोच", prompt = "मेरे आज के तीन छोटे लक्ष्य बनाने में मदद करो"),
        ),
        "“आप अकेले नहीं हैं… मैं हमेशा साथ हूँ।”",
    ),
    "edith" to CharPage(
        "सुरक्षा, प्राइवेसी और अनुमतियाँ", "सुरक्षित",
        listOf(
            CharTile("🔒", "प्राइवेसी", screen = "security"),
            CharTile("🧩", "ऐप अनुमतियाँ", screen = "setup"),
            CharTile("🛰", "थ्रेट स्कैन", screen = "security"),
        ),
        "आपका डेटा सुरक्षित और आपके नियंत्रण में है।",
    ),
)

/**
 * M22: one character's own home page: the emblem on its holo-pad, role and status, three or four tiles that open real screens
 * or put a starter sentence in the chat box, and a button to talk. Friday and Dum-E also show live phone meters.
 */
@Composable
fun CharacterHomeScreen(vm: ChatViewModel, id: String) {
    val t = LocalStarkTheme.current
    val ctx = LocalContext.current
    val c = Characters.byId(id)
    val page = PAGES[id] ?: PAGES.getValue("jarvis")
    BackHandler { vm.showChar = null }

    fun talk(prompt: String?) {
        vm.select(id)
        if (prompt != null) vm.draft = prompt
        vm.showChar = null
        vm.showDash = false
    }

    fun openScreen(screen: String) {
        when (screen) {
            "command" -> vm.showCommand = true
            "rules" -> vm.showRules = true
            "activity" -> vm.showActivity = true
            "security" -> vm.showSecurity = true
            "setup" -> vm.showSetup = true
        }
    }

    val calm = t.reduceMotion || !t.effects
    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { vm.showChar = null }) { Text("← होम", color = t.accent2) }
            Text(c.name, color = t.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f), fontFamily = t.fontFamily)
            TextButton(onClick = { vm.showChar = null; vm.showTheme = true }) { Text("🎨", fontSize = 20.sp) }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.depth3D(1.6f)) { Emblem(id, 230.dp, c.accent, c.accent2, calm) }
            Text(page.role, color = t.fg, fontSize = 15.sp, textAlign = TextAlign.Center, fontFamily = t.fontFamily)
            Box(
                Modifier.clip(RoundedCornerShape(14.dp)).background(c.accent.copy(alpha = 0.18f))
                    .border(1.dp, c.accent, RoundedCornerShape(14.dp)).padding(horizontal = 14.dp, vertical = 4.dp),
            ) { Text("● " + (if (vm.killed) "रुका हुआ (⛔)" else page.status), color = c.accent, fontSize = 13.sp) }

            if (page.meters) PhoneMeters(ctx, t)

            page.tiles.chunked(3).forEach { rowTiles ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    rowTiles.forEach { tile ->
                        CharTileView(tile, t) {
                            if (tile.screen != null) openScreen(tile.screen) else talk(tile.prompt)
                        }
                    }
                    // keep the tiles of a short last row the same width as the others
                    repeat(3 - rowTiles.size) { Spacer(Modifier.weight(1f)) }
                }
            }

            Box(Modifier.fillMaxWidth().glass(t, -6).padding(12.dp)) {
                Text(page.quote, color = t.accent2, fontSize = 14.sp, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth(), fontFamily = t.fontFamily)
            }
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(c.accent.copy(alpha = 0.25f))
                    .border(1.5.dp, c.accent, RoundedCornerShape(24.dp)).clickable { talk(null) }.padding(vertical = 14.dp),
                contentAlignment = Alignment.Center,
            ) { Text("💬 ${c.name} से बात करें", color = c.accent, fontSize = 16.sp, fontWeight = FontWeight.Bold) }
            Spacer(Modifier.height(12.dp))
        }
    }
    }
}

@Composable
private fun RowScope.CharTileView(tile: CharTile, t: ThemeTokens, onClick: () -> Unit) {
    Column(
        Modifier.weight(1f).depth3D(1f).liftGlow(t.accent, t.shape(-4), 8).glass(t, -4).clickable(onClick = onClick).padding(vertical = 14.dp, horizontal = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(tile.icon, fontSize = 26.sp)
        Spacer(Modifier.height(4.dp))
        Text(tile.label, color = t.fg, fontSize = 12.sp, textAlign = TextAlign.Center, fontFamily = t.fontFamily)
    }
}

/** Real numbers from this phone: battery, free storage, and the memory the app is using. */
@Composable
private fun PhoneMeters(ctx: Context, t: ThemeTokens) {
    val m = remember { phoneStats(ctx) }
    Column(Modifier.fillMaxWidth().glass(t, -6).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Meter("🔋 बैटरी", m.battery / 100f, "${m.battery}%", t)
        Meter("💾 स्टोरेज (उपयोग)", m.storageUsed, "%.1f / %.0f GB".format(m.storageUsedGb, m.storageTotalGb), t)
        Meter("🧠 ऐप की मेमोरी", m.appMem, "${m.appMemMb} MB", t)
    }
}

@Composable
fun Meter(label: String, frac: Float, value: String, t: ThemeTokens) {
    Column {
        Row(Modifier.fillMaxWidth()) {
            Text(label, color = t.fg, fontSize = 12.sp, modifier = Modifier.weight(1f))
            Text(value, color = t.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold)
        }
        Spacer(Modifier.height(3.dp))
        Box(Modifier.fillMaxWidth().height(7.dp).clip(RoundedCornerShape(4.dp)).background(t.outline.copy(alpha = 0.5f))) {
            Box(Modifier.fillMaxWidth(frac.coerceIn(0.02f, 1f)).height(7.dp).clip(RoundedCornerShape(4.dp)).background(t.accent))
        }
    }
}

private class PhoneStats(
    val battery: Int, val storageUsed: Float, val storageUsedGb: Float, val storageTotalGb: Float, val appMem: Float, val appMemMb: Int,
)

private fun phoneStats(ctx: Context): PhoneStats {
    val battery = try { Looks.power(ctx).pct } catch (_: Exception) { 0 }
    var used = 0f
    var usedGb = 0f
    var totalGb = 0f
    try {
        val st = StatFs(Environment.getDataDirectory().path)
        val total = st.blockCountLong * st.blockSizeLong
        val free = st.availableBlocksLong * st.blockSizeLong
        totalGb = total / 1_073_741_824f
        usedGb = (total - free) / 1_073_741_824f
        used = if (total > 0) (total - free).toFloat() / total.toFloat() else 0f
    } catch (_: Exception) { }
    var memFrac = 0f
    var memMb = 0
    try {
        val rt = Runtime.getRuntime()
        val usedB = rt.totalMemory() - rt.freeMemory()
        memMb = (usedB / 1_048_576L).toInt()
        val limitMb = ctx.getSystemService(ActivityManager::class.java).memoryClass
        memFrac = if (limitMb > 0) memMb.toFloat() / limitMb.toFloat() else 0f
    } catch (_: Exception) { }
    return PhoneStats(battery, used, usedGb, totalGb, memFrac, memMb)
}
