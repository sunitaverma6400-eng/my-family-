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
import androidx.activity.compose.BackHandler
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
        CrashLog.install(this)
        Background.start(this)
        RoomScheduler.arm(this)
        handleRoomIntent(intent)
        val need = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) need.add(Manifest.permission.POST_NOTIFICATIONS)
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.READ_CONTACTS) != PackageManager.PERMISSION_GRANTED) {
            need.add(Manifest.permission.READ_CONTACTS)  // only to find a contact's number when you ask for a call
        }
        if (need.isNotEmpty()) permLauncher.launch(need.toTypedArray())
        setContent {
            // the whole app wears the active character's look; the Family Room wears the neutral living-room look (speaker highlighted)
            var splash by remember { mutableStateOf(!SplashState.shown) }
            val roomLook = vm.showRoom && !vm.showTheme
            val speaker = if (roomLook && Room.current.isNotBlank()) Characters.byId(Room.current) else null
            val body: @Composable () -> Unit = {
              StarkBackdrop {
                if (splash) SplashScreen { SplashState.shown = true; splash = false }
                else if (vm.showSetup) SetupScreen(vm.character) { vm.showSetup = false }
                else if (vm.showAssist) AssistSettingsScreen(vm.character) { vm.showAssist = false }
                else if (vm.showMemory) MemoryScreen(vm.character) { vm.showMemory = false }
                else if (vm.showActivity) ActivityScreen(vm.character) { vm.showActivity = false }
                else if (vm.showTools) ToolsScreen(vm) { vm.showTools = false }
                else if (vm.showSkills) SkillsScreen(vm.character) { vm.showSkills = false }
                else if (vm.showRules) RulesScreen(vm.character) { vm.showRules = false }
                else if (vm.showSecurity) SecurityCenterScreen(vm) { vm.showSecurity = false }
                else if (vm.showCommand) CommandCenterScreen(vm) { vm.showCommand = false }
                else if (vm.showRoom) RoomScreen(vm) { vm.showRoom = false }
                else if (vm.showTheme) ThemeSettingsScreen { vm.showTheme = false }
                else if (vm.showHouse) TowerScreen(
                    onPick = { vm.select(it); vm.showHouse = false },
                    onRoom = { vm.showHouse = false; vm.showRoom = true },
                    onFamilyChat = { vm.selectFamily(); vm.showHouse = false },
                    onTheme = { vm.showTheme = true },
                    onClose = { vm.showHouse = false },
                )
                else if (vm.showChar != null) CharacterHomeScreen(vm, vm.showChar ?: "jarvis")
                else if (vm.showDash) DashboardScreen(vm, onBubble = { toggleBubble() })
                else ChatScreen(vm, onBubble = { toggleBubble() })
                vm.confirm?.let { c ->
                    AlertDialog(
                        onDismissRequest = { c.answer.complete(false) },
                        title = { Text("पूछ रहा हूँ — करूँ?", color = Color(0xFFEDEDED)) },
                        text = { Text(c.text, color = Color(0xFFEDEDED)) },
                        confirmButton = { TextButton(onClick = { c.answer.complete(true) }) { Text("हाँ", color = vm.character.accent) } },
                        dismissButton = { TextButton(onClick = { c.answer.complete(false) }) { Text("नहीं", color = Color(0xFF8A8A8A)) } },
                    )
                }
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
            if (roomLook) RoomTheme(speaker, body) else StarkTheme(vm.character, body)
        }
    }

    /** Opened from a "family conversation ready" notification: go straight to the room (and start that scene). */
    private fun handleRoomIntent(i: Intent?) {
        if (i == null || !i.getBooleanExtra("open_room", false)) return
        i.getStringExtra("room_scene")?.let { vm.pendingRoomScene = it }
        vm.showRoom = true
        i.removeExtra("open_room")
        i.removeExtra("room_scene")
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleRoomIntent(intent)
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
    // M22: a tile on a character's home page leaves a starter sentence here (you press send)
    LaunchedEffect(vm.draft) {
        if (vm.draft.isNotBlank()) {
            input = vm.draft
            vm.draft = ""
        }
    }
    // M22: back from the chat goes to the dashboard (when it is the home screen)
    BackHandler(enabled = vm.dashEnabled) { vm.showDash = true }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.padding(start = 16.dp, top = 12.dp, end = 16.dp, bottom = 2.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.depth3D(1.4f)) { Avatar(ch, 44.dp, vm.busy) }
            Column(Modifier.padding(start = 10.dp)) {
                Text("स्टार्क परिवार", color = ch.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    "● " + (if (vm.killed) "रुका (⛔)" else if (vm.busy) "${ch.name} सोच रहा है…" else "${ch.name} ऑनलाइन"),
                    color = if (vm.killed) Color(0xFFFF8A80) else ch.accent2, fontSize = 12.sp, maxLines = 1,
                )
            }
        }
        // Six equal-width buttons on their own row: they can never squeeze the title into a tall column again.
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            HeaderBtn("🏠", ch.accent2) { vm.showDash = true }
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
            run {
                val famShape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.clip(famShape)
                        .background(if (vm.inFamily) ch.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .border(1.dp, ch.accent.copy(alpha = if (vm.inFamily) 1f else 0.4f), famShape)
                        .clickable { vm.selectFamily() }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text("🏠 परिवार", color = ch.accent) }
            }
            Characters.all.forEach { c ->
                val sel = !vm.inFamily && c.id == ch.id
                val shape = RoundedCornerShape(20.dp)
                Box(
                    Modifier.clip(shape)
                        .background(if (sel) c.accent.copy(alpha = 0.25f) else Color.Transparent)
                        .border(1.dp, c.accent.copy(alpha = if (sel) 1f else 0.4f), shape)
                        .clickable { vm.select(c.id) }
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                ) { Text(c.name, color = c.accent) }
            }
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, ch.accent2.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable { vm.showHouse = true }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text("🗼 टावर", color = ch.accent2) }
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, ch.accent2.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable { vm.showRoom = true }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text("🛋 कमरा", color = ch.accent2) }
            Box(
                Modifier.clip(RoundedCornerShape(20.dp)).border(1.dp, ch.accent2.copy(alpha = 0.5f), RoundedCornerShape(20.dp))
                    .clickable { vm.showCommand = true }.padding(horizontal = 14.dp, vertical = 8.dp),
            ) { Text("🎛 कमांड", color = ch.accent2) }
        }
        Spacer(Modifier.height(8.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(msgs) { m -> Bubble(m, if (m.who.isNotBlank()) Characters.byId(m.who) else ch, vm.inFamily) }
        }

        if (vm.waking || vm.busy) {
            Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                ThemedLoader(26.dp)  // each character has its own loader
                Text(
                    if (vm.waking) "  ⚡ Relay जाग रहा है… थोड़ा रुकिए"
                    else if (vm.inFamily) "  परिवार सोच रहा है…" else "  ${ch.name} सोच रहा है…",
                    color = ch.accent2,
                )
            }
        }

        val micCtx = androidx.compose.ui.platform.LocalContext.current
        val micAsk = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.RequestPermission()) { }
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = input, onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                placeholder = { Text(if (vm.inFamily) "पूरे परिवार से बात करें…" else "${ch.name} से बात करें…") },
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
fun Bubble(m: Msg, ch: Character, showName: Boolean = false) {
    val t = LocalStarkTheme.current
    val isUser = m.kind == Kind.USER
    val isError = m.kind == Kind.NOTE && (m.text.startsWith("✗") || m.text.startsWith("⛔"))
    val bg = when (m.kind) {
        Kind.USER -> ch.accent.copy(alpha = 0.22f)
        Kind.AI -> t.card.copy(alpha = 0.9f)
        Kind.NOTE -> if (isError) t.error.copy(alpha = 0.12f) else t.card.copy(alpha = 0.6f)
    }
    val shape = t.shape(-4)
    Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = if (isUser) Alignment.End else Alignment.Start,
    ) {
        if (showName && m.kind != Kind.USER && m.who.isNotBlank()) {
            Text(ch.name, color = ch.accent, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
        }
        Box(
            Modifier.widthIn(max = 320.dp).clip(shape).background(bg)
                .border(if (isError) 1.dp else t.border.dp, if (isError) t.error else if (isUser) ch.accent.copy(alpha = 0.5f) else t.outline, shape)
                .padding(12.dp),
        ) {
            Text(
                m.text, fontSize = 16.sp, lineHeight = 24.sp,
                color = if (isError) t.error else if (m.kind == Kind.NOTE) t.dim else t.fg,
            )
        }
        if (m.meta.isNotEmpty()) {
            Text(
                m.meta, color = t.dim, fontSize = 11.sp,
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
