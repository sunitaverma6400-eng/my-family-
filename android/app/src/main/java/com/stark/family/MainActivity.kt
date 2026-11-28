package com.stark.family

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

class MainActivity : ComponentActivity() {
    private val vm: ChatViewModel by viewModels()

    private val permLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Background.start(this)
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.READ_CONTACTS)  // only to find a contact's number when you ask for a call
        }
        if (need.isNotEmpty()) permLauncher.launch(need.toTypedArray())
        setContent {
            StarkTheme(vm.character) {
                if (vm.showSetup) SetupScreen(vm.character) { vm.showSetup = false }
                else if (vm.showAssist) AssistSettingsScreen(vm.character) { vm.showAssist = false }
                else if (vm.showMemory) MemoryScreen(vm.character) { vm.showMemory = false }
                else if (vm.showActivity) ActivityScreen(vm.character) { vm.showActivity = false }
                else if (vm.showSkills) SkillsScreen(vm.character) { vm.showSkills = false }
                else if (vm.showRules) RulesScreen(vm.character) { vm.showRules = false }
                else ChatScreen(vm, onBubble = { toggleBubble() })
                vm.ruleDraft?.let { d ->
                    AlertDialog(
                        onDismissRequest = { vm.dropRuleDraft() },
                        title = { Text("नियम सेव करूँ?", color = Color(0xFFEDEDED)) },
                        text = { Text(d.describe, color = Color(0xFFEDEDED)) },
                        confirmButton = { TextButton(onClick = { vm.saveRuleDraft() }) { Text("सेव करो", color = vm.character.accent) } },
                        dismissButton = { TextButton(onClick = { vm.dropRuleDraft() }) { Text("रद्द", color = Color(0xFF8A8A8A)) } },
                    )
                }
            }
        }
    }

    private fun toggleBubble() {
        if (OverlayService.running) {
            Prefs(this).bubbleWanted = false
            startService(Intent(this, OverlayService::class.java).setAction(OverlayService.ACTION_STOP))
            return
        }
        if (KillSwitch.on(this)) {
            Toast.makeText(this, "⛔ kill switch चालू है। पहले ▶ फिर चालू करो दबाइए।", Toast.LENGTH_LONG).show()
            return
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "\"दूसरे ऐप्स के ऊपर दिखाएँ\" की अनुमति दीजिए, फिर वापस आकर 🫧 दोबारा दबाइए।", Toast.LENGTH_LONG).show()
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }
        Prefs(this).bubbleWanted = true
        ContextCompat.startForegroundService(this, Intent(this, OverlayService::class.java))
        Toast.makeText(this, "बबल चालू। अब किसी भी ऐप पर जाइए।", Toast.LENGTH_SHORT).show()
    }
}

@Composable
fun StarkTheme(ch: Character, content: @Composable () -> Unit) {
    val black = Color(0xFF000000)
    val scheme = darkColorScheme(
        primary = ch.accent,
        secondary = ch.accent2,
        background = black,
        surface = black,
        surfaceVariant = Color(0xFF0E0E0E),
        surfaceContainer = Color(0xFF0A0A0A),
        surfaceContainerHigh = Color(0xFF0E0E0E),
        surfaceContainerHighest = Color(0xFF141414),
        onPrimary = black,
        onBackground = Color(0xFFEDEDED),
        onSurface = Color(0xFFEDEDED),
        outline = Color(0xFF3A3A3A),
    )
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
private fun RowScope.HeaderBtn(label: String, color: Color, fontSize: TextUnit = 20.sp, onClick: () -> Unit) {
    Box(
        Modifier.weight(1f).clickable(onClick = onClick).padding(vertical = 12.dp),
        contentAlignment = Alignment.Center,
    ) { Text(label, color = color, fontSize = fontSize, maxLines = 1, softWrap = false) }
}

@Composable
fun ChatScreen(vm: ChatViewModel, onBubble: () -> Unit) {
    val ch = vm.character
    val msgs = vm.messages()
    val listState = rememberLazyListState()
    var input by remember { mutableStateOf("") }

    LaunchedEffect(msgs.size, vm.busy) {
        if (msgs.isNotEmpty()) listState.animateScrollToItem(msgs.lastIndex)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Text(
            "स्टार्क परिवार", color = ch.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            modifier = Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 2.dp),
        )
        // Six equal-width buttons on their own row: they can never squeeze the title into a tall column again.
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderBtn(if (OverlayService.running) "🫧 बंद" else "🫧 बबल", ch.accent2, 13.sp, onBubble)
            HeaderBtn("📚", ch.accent2) { vm.showMemory = true }
            HeaderBtn("📋", ch.accent2) { vm.showActivity = true }
            HeaderBtn("🧩", ch.accent2) { vm.showSkills = true }
            HeaderBtn("🧭", ch.accent2) { vm.showRules = true }
            HeaderBtn("🧠", ch.accent2) { vm.openBrain() }
            HeaderBtn("⚙", ch.accent2) { vm.showSettings = true }
        }
        Box(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp).clip(RoundedCornerShape(10.dp))
                .background(if (vm.killed) Color(0xFF3A0D0D) else Color(0xFF111111))
                .border(1.dp, Color(0xFF8B2A2A), RoundedCornerShape(10.dp)).clickable { vm.toggleKill() }.padding(vertical = 8.dp),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (vm.killed) "⛔ सब बंद है — ▶ फिर चालू करो" else "⛔ सब रोको (kill switch)",
                color = if (vm.killed) Color(0xFFFF8A80) else Color(0xFFB07070), fontSize = 13.sp, fontWeight = FontWeight.Bold,
            )
        }
        Spacer(Modifier.height(4.dp))

        Row(
            Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Characters.all.forEach { c ->
                val sel = c.id == ch.id
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.clip(shape)
                        .background(if (sel) c.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .border(1.dp, c.accent.copy(alpha = if (sel) 1f else 0.4f), shape)
                        .clickable { vm.select(c.id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text(c.name, color = c.accent) }
            }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(msgs) { m -> Bubble(m, ch) }
        }

        if (vm.waking) {
            val t = rememberInfiniteTransition(label = "wake")
            val a by t.animateFloat(
                initialValue = 0.3f, targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "alpha",
            )
            Text(
                "⚡ Relay जाग रहा है… थोड़ा रुकिए", color = ch.accent.copy(alpha = a),
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        } else if (vm.busy) {
            Text(
                "${ch.name} सोच रहा है…", color = ch.accent2,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
            )
        }

        val micCtx = androidx.compose.ui.platform.LocalContext.current
        val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text("${ch.name} से बात करें…") },
                maxLines = 4,
            )
            TextButton(onClick = {
                if (!Ears.hasMic(micCtx)) {
                    micAsk.launch(android.Manifest.permission.RECORD_AUDIO)
                } else {
                    vm.listenOnce(
                        onText = { heard -> vm.send(heard); input = "" },
                        onError = { msg -> android.widget.Toast.makeText(micCtx, "🎤 $msg", android.widget.Toast.LENGTH_SHORT).show() },
                    )
                }
            }) { Text(if (Ears.listening) "🔴" else "🎤", fontSize = 22.sp) }
            Spacer(Modifier.width(4.dp))
            Button(
                onClick = { vm.send(input); input = "" },
                enabled = !vm.busy && input.isNotBlank(),
            ) { Text("भेजें") }
        }
    }

    if (vm.showSettings) SettingsDialog(vm)
    vm.brainText?.let { BrainDialog(it) { vm.brainText = null } }
}

@Composable
fun Bubble(m: Msg, ch: Character) {
    val isUser = m.kind == Kind.USER
    val bg = when (m.kind) {
        Kind.USER -> ch.accent.copy(alpha = 0.22f)
        Kind.AI -> Color(0xFF121212)
        Kind.NOTE -> Color(0xFF1C1010)
    }
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        Box(Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(16.dp)).background(bg).padding(12.dp)) {
            Text(
                m.text, fontSize = 16.sp, lineHeight = 24.sp,
                color = if (m.kind == Kind.NOTE) Color(0xFFE8B4B4) else MaterialTheme.colorScheme.onBackground,
            )
        }
        if (m.meta.isNotEmpty()) {
            Text(
                m.meta, color = Color(0xFF8A8A8A), fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
            )
        }
    }
}

@Composable
fun SettingsDialog(vm: ChatViewModel) {
    var url by remember { mutableStateOf(vm.relayUrl) }
    var tok by remember { mutableStateOf(vm.token) }
    AlertDialog(
        onDismissRequest = { vm.showSettings = false },
        title = { Text("Relay सेटिंग") },
        text = {
            Column {
                Text("Render पर बने relay का पता और APP_TOKEN डालिए। API keys ऐप में कभी नहीं रहतीं।", fontSize = 13.sp)
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(
                    value = url, onValueChange = { url = it },
                    label = { Text("Relay URL (https://…)") }, singleLine = true,
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = tok, onValueChange = { tok = it },
                    label = { Text("APP_TOKEN") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { vm.showSettings = false; vm.showSetup = true }) { Text("🛡 अनुमतियाँ और फ़ोन की गाइड") }
                TextButton(onClick = { vm.showSettings = false; vm.showAssist = true }) { Text("🎛 परिवार की सेटिंग (Ultron, खोज)") }
            }
        },
        confirmButton = { TextButton(onClick = { vm.saveSettings(url, tok) }) { Text("सेव") } },
        dismissButton = { TextButton(onClick = { vm.showSettings = false }) { Text("बंद") } },
    )
}

@Composable
fun BrainDialog(text: String, onClose: () -> Unit) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text("दिमाग़ की स्थिति (Brain Status)") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(text, fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 18.sp)
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text("ठीक है") } },
    )
}
