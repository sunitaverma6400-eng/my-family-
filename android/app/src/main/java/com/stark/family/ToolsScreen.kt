package com.stark.family

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/** M23: one field of a tool's form (from assets/tools_catalog.json). type = text | int | bool | choice. */
data class ToolField(
    val key: String, val label: String, val type: String, val min: Int, val max: Int,
    val def: String, val options: List<String>, val required: Boolean,
)

/** mode: direct = runs from this screen; chat = needs the chat (it talks to the relay); bubble = runs from the 🫧 bubble (screen agent). */
data class ToolInfo(
    val name: String, val title: String, val cat: String, val desc: String, val risk: String, val mode: String,
    val fields: List<ToolField>, val who: List<String>, val phrase: String,
)

object ToolCatalog {
    private var cache: List<ToolInfo>? = null

    fun load(ctx: android.content.Context): List<ToolInfo> {
        cache?.let { return it }
        val out = ArrayList<ToolInfo>()
        try {
            val txt = ctx.applicationContext.assets.open("tools_catalog.json").use { it.readBytes().toString(Charsets.UTF_8) }
            val arr = JSONArray(txt)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val fs = ArrayList<ToolField>()
                val fa = o.getJSONArray("fields")
                for (k in 0 until fa.length()) {
                    val f = fa.getJSONObject(k)
                    val opts = ArrayList<String>()
                    val oa = f.optJSONArray("options")
                    if (oa != null) for (j in 0 until oa.length()) opts.add(oa.getString(j))
                    fs.add(ToolField(f.getString("key"), f.getString("label"), f.getString("type"), f.optInt("min"), f.optInt("max"), f.optString("def"), opts, f.optBoolean("required", true)))
                }
                val who = ArrayList<String>()
                val wa = o.getJSONArray("who")
                for (j in 0 until wa.length()) who.add(wa.getString(j))
                out.add(ToolInfo(o.getString("name"), o.getString("title"), o.getString("cat"), o.getString("desc"), o.getString("risk"), o.getString("mode"), fs, who, o.optString("phrase")))
            }
        } catch (_: Throwable) { }
        cache = out
        return out
    }
}

/** Builds the JSON arguments from the form; returns (args, null) or (null, what is wrong). */
private fun buildArgs(tool: ToolInfo, vals: Map<String, String>): Pair<JSONObject?, String?> {
    val a = JSONObject()
    for (f in tool.fields) {
        val v = (vals[f.key] ?: f.def).trim()
        when (f.type) {
            "int" -> {
                val n = v.toIntOrNull() ?: return null to "${f.label}: संख्या लिखिए"
                a.put(f.key, n.coerceIn(f.min, f.max))
            }
            "bool" -> a.put(f.key, v == "true")
            "choice" -> a.put(f.key, if (v.isBlank()) f.options.firstOrNull() ?: "" else v)
            else -> {
                if (f.required && v.isBlank()) return null to "${f.label} भरिए"
                if (v.isNotBlank()) a.put(f.key, v)
            }
        }
    }
    return a to null
}

private fun phraseFor(tool: ToolInfo, vals: Map<String, String>): String {
    var s = tool.phrase
    for (f in tool.fields) s = s.replace("{${f.key}}", (vals[f.key] ?: f.def).trim())
    return s
}

/**
 * M23: every tool the family has, in one place: what it does, how risky it is, which character has it, and a form to run it
 * straight from here. Direct tools go through the same Tools.plan() as in chat, so the same confirmation and permission rules apply.
 */
@Composable
fun ToolsScreen(vm: ChatViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val scope = rememberCoroutineScope()
    val tools = remember { ToolCatalog.load(ctx) }
    var q by remember { mutableStateOf("") }
    var open by remember { mutableStateOf<String?>(null) }
    val results = remember { mutableStateMapOf<String, String>() }
    var pending by remember { mutableStateOf<Pair<ToolInfo, ToolPlan>?>(null) }
    BackHandler(onBack = onClose)

    val shown = tools.filter {
        q.isBlank() || it.title.contains(q, true) || it.name.contains(q, true) || it.desc.contains(q, true) || it.cat.contains(q, true)
    }
    val direct = tools.count { it.mode == "direct" }
    val chatN = tools.count { it.mode == "chat" }
    val bubbleN = tools.count { it.mode == "bubble" }

    fun execute(tool: ToolInfo, plan: ToolPlan) {
        results[tool.name] = "⏳ चल रहा है…"
        scope.launch {
            val r = try {
                plan.run()
            } catch (e: Exception) {
                ToolResult(false, "गड़बड़ हुई: " + (e.message ?: "अज्ञात"))
            }
            results[tool.name] = (if (r.ok) "✅ " else "⚠️ ") + r.message
        }
    }

    fun runDirect(tool: ToolInfo, vals: Map<String, String>) {
        val (args, err) = buildArgs(tool, vals)
        if (args == null) { results[tool.name] = "⚠️ " + (err ?: "जानकारी अधूरी"); return }
        val call = ToolCall("manual-" + System.currentTimeMillis(), tool.name, args, tool.risk, false)
        val plan = Tools.plan(ctx, call, vm.character.id)
        if (Tools.needsConfirm(call) || plan.risk != Risk.LOW) pending = tool to plan else execute(tool, plan)
    }

    Column(Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("🧰 औज़ार", color = t.accent, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = onClose) { Text("✕ बंद", color = t.fg) }
        }
        Text(
            "कुल ${tools.size} औज़ार: $direct यहीं से सीधे चलते हैं, $chatN चैट में बोलकर, $bubbleN 🫧 बबल से। 🔴 वाले हर बार आपसे पूछते हैं।",
            color = t.dim, fontSize = 13.sp, modifier = Modifier.padding(bottom = 6.dp),
        )
        OutlinedTextField(
            value = q, onValueChange = { q = it }, singleLine = true, modifier = Modifier.fillMaxWidth(),
            placeholder = { Text("औज़ार खोजिए (जैसे: अलार्म, फ़ाइल, SMS)", color = t.dim) },
        )
        LazyColumn(Modifier.weight(1f).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            var lastCat = ""
            val rows = ArrayList<Any>()
            for (tool in shown) {
                if (tool.cat != lastCat) { rows.add(tool.cat); lastCat = tool.cat }
                rows.add(tool)
            }
            items(rows) { row ->
                if (row is String) {
                    Text(row, color = t.accent2, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 8.dp))
                } else if (row is ToolInfo) {
                    ToolCard(row, t, open == row.name, results[row.name], vm,
                        onToggle = { open = if (open == row.name) null else row.name },
                        onRun = { vals -> runDirect(row, vals) },
                        onChat = { vals -> vm.showDash = false; vm.send(phraseFor(row, vals)); onClose() })
                }
            }
        }
    }

    pending?.let { (tool, plan) ->
        AlertDialog(
            onDismissRequest = { pending = null },
            title = { Text("पुष्टि: ${tool.title}") },
            text = { Text(plan.description.ifBlank { tool.desc }) },
            confirmButton = { TextButton(onClick = { pending = null; execute(tool, plan) }) { Text("हाँ, चलाओ") } },
            dismissButton = { TextButton(onClick = { pending = null }) { Text("नहीं") } },
        )
    }
}

@Composable
private fun ToolCard(
    tool: ToolInfo, t: ThemeTokens, expanded: Boolean, result: String?, vm: ChatViewModel,
    onToggle: () -> Unit, onRun: (Map<String, String>) -> Unit, onChat: (Map<String, String>) -> Unit,
) {
    val vals = remember(tool.name) { mutableStateMapOf<String, String>().also { m -> tool.fields.forEach { m[it.key] = it.def } } }
    val shape = RoundedCornerShape(14.dp)
    Column(
        Modifier.fillMaxWidth().clip(shape).background(t.card.copy(alpha = 0.85f)).border(1.dp, t.outline, shape)
            .clickable(onClick = onToggle).padding(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tool.title, color = t.fg, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Text(if (tool.risk == "high") "🔴" else "🟢", fontSize = 14.sp)
            Text(when (tool.mode) { "direct" -> "  ▶ सीधा"; "chat" -> "  💬 चैट"; else -> "  🫧 बबल" }, color = t.accent, fontSize = 12.sp)
        }
        Text(tool.desc, color = t.dim, fontSize = 13.sp, maxLines = if (expanded) 10 else 2, modifier = Modifier.padding(top = 2.dp))
        if (expanded) {
            val names = tool.who.joinToString(", ") { id -> Characters.all.firstOrNull { it.id == id }?.name ?: id }
            Text("किसके पास: $names", color = t.accent2, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
            Text("कोड-नाम: ${tool.name}", color = t.dim, fontSize = 11.sp)
            for (f in tool.fields) {
                val v = vals[f.key] ?: f.def
                when (f.type) {
                    "bool" -> Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(f.label, color = t.fg, modifier = Modifier.weight(1f))
                        Switch(checked = v == "true", onCheckedChange = { vals[f.key] = if (it) "true" else "false" })
                    }
                    "choice" -> Column(Modifier.padding(top = 6.dp)) {
                        Text(f.label, color = t.dim, fontSize = 12.sp)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            f.options.take(4).forEach { o ->
                                val sel = v == o
                                Box(
                                    Modifier.clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) t.accent.copy(alpha = 0.35f) else t.bg2)
                                        .border(1.dp, if (sel) t.accent else t.outline, RoundedCornerShape(10.dp))
                                        .clickable { vals[f.key] = o }.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) { Text(o, color = t.fg, fontSize = 12.sp) }
                            }
                        }
                        if (f.options.size > 4) Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            f.options.drop(4).forEach { o ->
                                val sel = v == o
                                Box(
                                    Modifier.clip(RoundedCornerShape(10.dp))
                                        .background(if (sel) t.accent.copy(alpha = 0.35f) else t.bg2)
                                        .border(1.dp, if (sel) t.accent else t.outline, RoundedCornerShape(10.dp))
                                        .clickable { vals[f.key] = o }.padding(horizontal = 10.dp, vertical = 6.dp),
                                ) { Text(o, color = t.fg, fontSize = 12.sp) }
                            }
                        }
                    }
                    else -> OutlinedTextField(
                        value = v, onValueChange = { vals[f.key] = it }, label = { Text(f.label) }, singleLine = f.type == "int",
                        keyboardOptions = if (f.type == "int") KeyboardOptions(keyboardType = KeyboardType.Number) else KeyboardOptions.Default,
                        modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    )
                }
            }
            when (tool.mode) {
                "direct" -> Button(onClick = { onRun(vals) }, modifier = Modifier.padding(top = 8.dp)) {
                    Text(if (tool.risk == "high") "▶ चलाइए (पूछकर)" else "▶ चलाइए")
                }
                "chat" -> Button(onClick = { onChat(vals) }, modifier = Modifier.padding(top = 8.dp)) { Text("💬 चैट में भेजिए") }
                else -> Text(
                    "🫧 यह बबल से चलता है। बबल चालू करके यह बोलिए/लिखिए:\n“" + phraseForShow(tool, vals) + "”",
                    color = t.accent, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp),
                )
            }
            if (!result.isNullOrBlank()) Text(result, color = t.fg, fontSize = 13.sp, modifier = Modifier.padding(top = 8.dp))
        }
    }
}

private fun phraseForShow(tool: ToolInfo, vals: Map<String, String>): String = phraseFor(tool, vals)
