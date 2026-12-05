package com.stark.family

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private class PermRow(val label: String, val ok: Boolean, val note: String, val fix: Intent?)

private fun appSettings(ctx: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}"))

private fun permissionRows(ctx: Context): List<PermRow> {
    fun granted(p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED
    val app = appSettings(ctx)
    val fine = granted(Manifest.permission.ACCESS_FINE_LOCATION)
    val always = Build.VERSION.SDK_INT < 29 || granted(Manifest.permission.ACCESS_BACKGROUND_LOCATION)
    val allFiles = try { Build.VERSION.SDK_INT < 30 || Environment.isExternalStorageManager() } catch (_: Exception) { false }
    return listOf(
        PermRow("🎤 माइक", granted(Manifest.permission.RECORD_AUDIO),
            "सिर्फ़ तब सुनता है जब आप 🎤 दबाएँ या वेक-वर्ड चालू करें; सुनते समय 🎤 की निशानी दिखती है", app),
        PermRow("📷 कैमरा", true,
            "ऐप के पास कैमरे की सीधी अनुमति नहीं है; तस्वीर सिर्फ़ सिस्टम कैमरा ऐप से, आपकी हाँ के बाद", null),
        PermRow("📍 स्थान", fine, if (fine) (if (always) "हमेशा-अनुमति भी है (घर आना-जाना पहचानने के लिए)" else "सिर्फ़ ऐप खुला हो तब") else "घर वाले नियम नहीं चलेंगे", app),
        PermRow("🔔 नोटिफ़िकेशन", NotificationManagerCompat.from(ctx).areNotificationsEnabled(), "सुझाव और पूछने वाले कार्ड इसी से आते हैं",
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName)),
        PermRow("♿ Accessibility", AgentAccessibilityService.enabled(), "स्क्रीन पर काम और ‘ऐप खुला’ वाले नियम के लिए; Android इसे हर बार आपके हाथ से चालू करवाता है",
            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)),
        PermRow("🪟 ऊपर दिखना (overlay)", Settings.canDrawOverlays(ctx), "रोक/⏹ कार्ड बाक़ी ऐप्स के ऊपर दिखाने के लिए",
            Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${ctx.packageName}"))),
        PermRow("📨 नोटिफ़िकेशन पढ़ना", NotificationManagerCompat.getEnabledListenerPackages(ctx).contains(ctx.packageName),
            "सिर्फ़ गिनती/सार के लिए, अगर आपने चालू किया", Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)),
        PermRow("👥 संपर्क", granted(Manifest.permission.READ_CONTACTS), "कॉल/संदेश के लिए नाम ढूँढना", app),
        PermRow("📅 कैलेंडर", granted(Manifest.permission.READ_CALENDAR), "अगला कार्यक्रम बताने के लिए (सिर्फ़ पढ़ना)", app),
        PermRow("✉ SMS भेजना", granted(Manifest.permission.SEND_SMS), "हर SMS आपकी हाँ के बाद ही जाता है", app),
        PermRow("🗂 सारी फ़ाइलें", allFiles, "फ़ाइल खोजने/सजाने के लिए; मिटाना हमेशा पूछकर", Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)),
    )
}

private fun auditLine(o: JSONObject): String {
    val t = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date(o.optLong("ts") * 1000))
    val note = o.optString("note")
    return "$t · ${o.optString("tool")} · ${o.optString("status")}" + (if (note.isNotBlank()) " ($note)" else "")
}

/**
 * M20 Security Center: what each permission is for and whether it is on, one Emergency Stop, how the shared token is
 * doing (and how to change it), what the relay has been doing (counts only, no content), the last crash on this phone.
 */
@Composable
fun SecurityCenterScreen(vm: ChatViewModel, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val t = LocalStarkTheme.current
    val prefs = remember { Prefs(ctx) }
    BackHandler(onBack = onClose)
    var tick by remember { mutableIntStateOf(0) }
    var sec by remember { mutableStateOf<JSONObject?>(null) }
    var met by remember { mutableStateOf<JSONObject?>(null) }
    var ver by remember { mutableStateOf<JSONObject?>(null) }
    var audit by remember { mutableStateOf(listOf<String>()) }
    var loaded by remember { mutableStateOf(false) }
    var crash by remember { mutableStateOf(CrashLog.last(ctx)) }
    var status by remember { mutableStateOf("") }
    val perms = remember(tick) { permissionRows(ctx) }
    val shape = RoundedCornerShape(14.dp)

    LaunchedEffect(tick) {
        loaded = false
        val c = RelayClient()
        ver = c.ping(prefs.relayUrl).first
        sec = c.getAuthed(prefs.relayUrl, prefs.token, "/security/status")
        met = c.getAuthed(prefs.relayUrl, prefs.token, "/metrics")
        audit = c.getAuthed(prefs.relayUrl, prefs.token, "/audit?n=8")?.optJSONArray("rows")?.let { arr ->
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { auditLine(it) } }
        } ?: emptyList()
        crash = CrashLog.last(ctx)
        loaded = true
    }

    Column(Modifier.fillMaxSize().padding(top = 8.dp)) {
        Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onClose) { Text("← वापस", color = t.accent2) }
            Text("🛡 Security Center", color = t.accent, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            TextButton(onClick = { tick++ }) { Text("🔄", fontSize = 18.sp) }
        }
        LazyColumn(Modifier.weight(1f).padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (status.isNotBlank()) item { Text(status, color = t.accent2, fontSize = 13.sp) }

            item {
                SecPanel("⛔ आपातकालीन रोक", t, shape) {
                    Text("एक दबाव में: चल रहे काम, आवाज़, कैमरे का इंतज़ार और ‘अपने-आप’ वाली हर पहल रुक जाती है।", color = t.dim, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Button(onClick = {
                            if (!vm.killed) vm.toggleKill()
                            Orchestra.stopAll(ctx)
                            Speaker.stop()
                            CameraBridge.cancel()
                            status = "सब रुक गया। फिर चालू करने के लिए ▶ दबाइए।"
                        }) { Text("⛔ अभी सब रोको") }
                        if (vm.killed) TextButton(onClick = { vm.toggleKill(); Orchestra.resume(ctx); status = "फिर चालू।" }) { Text("▶ फिर चालू करो", color = t.accent) }
                    }
                    Text(if (vm.killed) "अभी: ⛔ रुका हुआ" else "अभी: ✅ चालू", color = if (vm.killed) t.error else t.accent, fontSize = 12.sp)
                }
            }

            item {
                SecPanel("🔑 पहुँच और token", t, shape) {
                    val s = sec
                    when {
                        !loaded -> Text("जाँच चल रही…", color = t.dim, fontSize = 12.sp)
                        s == null -> Text("Relay से जवाब नहीं आया (सो रहा हो सकता है — 🔄 दबाइए)।", color = t.error, fontSize = 12.sp)
                        else -> {
                            Text(s.optString("hint"), color = t.fg, fontSize = 13.sp)
                            val bad = s.optInt("unauthorized_last_15min")
                            Text("पिछले 15 मिनट में गलत token की कोशिशें: $bad" + if (bad >= 5) " ⚠ कोई अंदाज़ा लगा रहा हो सकता है — token बदल दीजिए" else "", color = if (bad >= 5) t.error else t.dim, fontSize = 12.sp)
                            val ka = s.optJSONObject("keepalive")
                            val kaBad = ka != null && ka.optBoolean("enabled") && ka.optInt("consecutive_fail") >= 3
                            Text(
                                when {
                                    ka == null -> "🔔 relay जगा रखना: यह relay पुराना है, जानकारी नहीं देता।"
                                    !ka.optBoolean("enabled") -> "🔔 relay जगा रखना: बंद है (Render पर KEEPALIVE_SECONDS देखिए)।"
                                    else -> "🔔 relay जगा रखना: चालू, हर ${ka.optInt("interval_s")} सेकंड, घंटे: ${ka.optString("hours")}" +
                                        (if (ka.optLong("last_ok_ago_s", -1L) >= 0L) " · आख़िरी सफल पिंग ${ka.optLong("last_ok_ago_s")} सेकंड पहले" else " · अभी तक कोई पिंग सफल नहीं") +
                                        (if (kaBad) " ⚠ लगातार ${ka.optInt("consecutive_fail")} बार फ़ेल" else "")
                                },
                                color = if (kaBad) t.error else t.dim, fontSize = 12.sp,
                            )
                        }
                    }
                    Text("‘पहुँच हटाना’ = Render पर APP_TOKEN बदलना; उसके बाद पुराने token वाली हर चीज़ बंद। API कुंजियाँ सिर्फ़ Render पर रहती हैं, ऐप में कभी नहीं।", color = t.dim, fontSize = 11.sp)
                    TextButton(onClick = { vm.showSettings = true }) { Text("🔑 ऐप में नया token डालो", color = t.accent, fontSize = 13.sp) }
                    TextButton(onClick = { vm.showMemory = true }) { Text("🔐 एन्क्रिप्टेड बैकअप (याददाश्त में)", color = t.accent, fontSize = 13.sp) }
                }
            }

            item {
                SecPanel("📋 अनुमतियाँ (क्यों चाहिए + अभी की स्थिति)", t, shape) {
                    perms.forEach { p ->
                        Column(Modifier.padding(vertical = 3.dp)) {
                            Text((if (p.ok) "✓ " else "✗ ") + p.label, color = if (p.ok) t.fg else t.error, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                            Text(p.note, color = t.dim, fontSize = 11.sp)
                            if (!p.ok && p.fix != null) {
                                TextButton(onClick = {
                                    try { ctx.startActivity(p.fix.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) } catch (_: Exception) {
                                        status = "सेटिंग खुल नहीं पाई: फ़ोन की सेटिंग > ऐप्स > Stark Family में देखिए।"
                                    }
                                }) { Text("खोलो", color = t.accent, fontSize = 12.sp) }
                            }
                        }
                    }
                    Text("अनुमतियाँ लौटाने के बाद 🔄 दबाइए। ऐप किसी अनुमति को चुपचाप बायपास नहीं करता; मना की तो वह सुविधा बंद रहती है।", color = t.dim, fontSize = 11.sp)
                }
            }

            item {
                SecPanel("🩺 जाँच (diagnostics)", t, shape) {
                    Text("ऐप: ${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})", color = t.fg, fontSize = 13.sp)
                    val v = ver
                    val m = met
                    if (!loaded) {
                        Text("Relay: जाँच चल रही…", color = t.dim, fontSize = 12.sp)
                    } else if (v == null) {
                        Text("Relay: नहीं मिला", color = t.error, fontSize = 12.sp)
                    } else {
                        Text("Relay: ${v.optString("relay_version", "?")} · API v${v.optInt("api_version")}", color = t.fg, fontSize = 13.sp)
                        val c = v.optJSONObject("compat")
                        Text(
                            when (c?.optString("status")) {
                                "ok" -> "मेल: ✓ ऐप और relay साथ चलते हैं"
                                null, "", "unknown" -> "मेल: ? (पुराना relay या ऐप ने पहचान नहीं बताई)"
                                else -> "मेल: ⚠ " + (c?.optString("detail") ?: "")
                            },
                            color = if (c?.optString("status") == "ok") t.accent else t.error, fontSize = 12.sp,
                        )
                    }
                    if (m != null) {
                        val w = m.optJSONObject("window")
                        val r15 = m.optJSONObject("last_15min")
                        Text("चालू रहा: ${m.optInt("uptime_s") / 3600} घंटे ${(m.optInt("uptime_s") % 3600) / 60} मिनट (Render फिर शुरू करे तो गिनती शून्य)", color = t.dim, fontSize = 12.sp)
                        Text("अनुरोध: ${m.optInt("requests_total")} · 5xx गलतियाँ: ${m.optInt("errors_5xx_total")} · गलत token: ${m.optInt("unauthorized_total")}", color = t.dim, fontSize = 12.sp)
                        Text("तेज़ी: आधे अनुरोध ${w?.optInt("p50_ms") ?: 0}ms में, 95% ${w?.optInt("p95_ms") ?: 0}ms में · पिछले 15 मिनट में 5xx: ${r15?.optInt("errors_5xx") ?: 0}", color = t.dim, fontSize = 12.sp)
                    } else if (loaded && v != null) {
                        Text("मेट्रिक्स: नहीं मिले (relay m20a से पुराना है)", color = t.dim, fontSize = 12.sp)
                    }
                    TextButton(onClick = { vm.showSecurity = false; vm.showCommand = false; vm.openBrain() }) { Text("🧠 प्रदाताओं की सेहत (Brain Status)", color = t.accent, fontSize = 13.sp) }
                    val cr = crash
                    if (cr == null) {
                        Text("आख़िरी क्रैश: कोई नहीं", color = t.dim, fontSize = 12.sp)
                    } else {
                        Text("आख़िरी क्रैश (सिर्फ़ इसी फ़ोन पर, कहीं भेजा नहीं जाता):", color = t.error, fontSize = 12.sp)
                        Text(cr.take(700), color = t.dim, fontSize = 10.sp)
                        TextButton(onClick = { CrashLog.clear(ctx); crash = null }) { Text("🗑 मिटाओ", color = t.dim, fontSize = 12.sp) }
                    }
                }
            }

            item {
                SecPanel("🧾 क्रियाओं का इतिहास", t, shape) {
                    Text("Relay ने हाल में कौन-सा tool सुझाया/रोका (समय, नाम, स्थिति; लिखी बातें कभी नहीं):", color = t.dim, fontSize = 11.sp)
                    if (audit.isEmpty()) Text(if (loaded) "अभी कुछ नहीं" else "…", color = t.dim, fontSize = 12.sp)
                    audit.forEach { Text(it, color = t.fg, fontSize = 12.sp) }
                    TextButton(onClick = { vm.showActivity = true }) { Text("📋 फ़ोन पर हुए काम का पूरा इतिहास", color = t.accent, fontSize = 13.sp) }
                }
            }
            item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun SecPanel(title: String, t: ThemeTokens, shape: RoundedCornerShape, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(shape).background(t.card).border(1.dp, t.outline, shape).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(title, color = t.accent, fontSize = 14.sp, fontWeight = FontWeight.Bold)
        content()
    }
}
