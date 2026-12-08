package com.stark.family

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.MediaType.Companion.toMediaType
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.net.ConnectException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * M27: the last group of tools that were still missing.
 *
 *  Mail     mail_setup*, mail_inbox, mail_read          read-only IMAP (ImapLite.kt); Gmail needs an App Password
 *  MQTT     mqtt_setup*, mqtt_publish, mqtt_read        home broker (MqttLite.kt)
 *  Plugins  plugin_save*, plugin_list, plugin_run, plugin_delete*   your own https web hooks, each one asked before it runs
 *  Sync     sync_setup*, sync_push, sync_pull           the memory backup, encrypted with your passphrase, in a private GitHub gist
 *  AI       offline_ai                                  a model file you put on the phone, run on the phone (MediaPipe, loaded by reflection)
 *  Voice    translate_live                              opens the two-way interpreter screen
 *
 * Tools marked * are "screen_only" in the relay: only the 🧰 screen can run them, so passwords and tokens are typed on the phone
 * and never pass through the AI. Everything secret is kept in the Vault (Android Keystore).
 */
object M27Tools {
    val RISK: Map<String, Risk> = mapOf(
        "mail_setup" to Risk.HIGH, "mail_inbox" to Risk.HIGH, "mail_read" to Risk.HIGH,
        "mqtt_setup" to Risk.HIGH, "mqtt_publish" to Risk.HIGH, "mqtt_read" to Risk.LOW,
        "translate_live" to Risk.LOW,
        "plugin_save" to Risk.HIGH, "plugin_list" to Risk.LOW, "plugin_run" to Risk.HIGH, "plugin_delete" to Risk.HIGH,
        "sync_setup" to Risk.HIGH, "sync_push" to Risk.HIGH, "sync_pull" to Risk.HIGH,
        "offline_ai" to Risk.LOW,
    )

    val EXPLAIN: Set<String> = emptySet()

    fun plan(ctx: Context, c: ToolCall, character: String): ToolPlan? {
        val a = c.args
        return when (c.name) {
            "mail_setup" -> {
                val host = a.getString("host").trim()
                val port = a.optInt("port", 993)
                val user = a.getString("user").trim()
                val pass = a.getString("password").replace(" ", "")
                M24Tools.act(Risk.HIGH, "ईमेल जोड़ना: $user ($host:$port)\nपासवर्ड तिजोरी में बंद रहेगा; सिर्फ़ पढ़ना होगा, भेजना/मिटाना नहीं।") {
                    net(ctx) { mailSetup(ctx, host, port, user, pass) }
                }
            }
            "mail_inbox" -> {
                val mode = a.optString("mode", "unread")
                val count = a.optInt("count", 5).coerceIn(1, 10)
                M24Tools.act(Risk.HIGH, "ईमेल देखना: " + (if (mode == "latest") "सबसे नए" else "अपठित") + " $count (भेजने वाला और विषय; 'पढ़ा हुआ' चिह्नित नहीं होगा)") {
                    net(ctx) { mailInbox(ctx, mode, count) }
                }
            }
            "mail_read" -> {
                val mode = a.optString("mode", "unread")
                val which = a.optInt("which", 1).coerceIn(1, 10)
                M24Tools.act(Risk.HIGH, "ईमेल #$which पढ़ना (" + (if (mode == "latest") "सबसे नए में से" else "अपठित में से") + "; 'पढ़ा हुआ' चिह्नित नहीं होगा)") {
                    net(ctx) { mailRead(ctx, mode, which) }
                }
            }
            "mqtt_setup" -> {
                val host = a.getString("host").trim()
                val port = a.optInt("port", 1883)
                val user = a.optString("user").trim()
                val pass = a.optString("password")
                val tls = a.optBoolean("tls", false)
                M24Tools.act(Risk.HIGH, "MQTT broker जोड़ना: $host:$port" + if (tls) " (TLS)" else " (बिना TLS)") {
                    net(ctx) { mqttSetup(ctx, host, port, user, pass, tls) }
                }
            }
            "mqtt_publish" -> {
                val topic = a.getString("topic")
                val msg = a.getString("message")
                val retain = a.optBoolean("retain", false)
                M24Tools.act(Risk.HIGH, "MQTT पर संदेश भेजना:\nविषय: $topic\nसंदेश: ${msg.take(120)}" + if (retain) "\n(broker इसे याद रखेगा)" else "") {
                    net(ctx) { mqttPublish(ctx, topic, msg, retain) }
                }
            }
            "mqtt_read" -> {
                val topic = a.getString("topic")
                val wait = a.optInt("wait", 5).coerceIn(1, 15)
                M24Tools.act(Risk.LOW, "MQTT पढ़ना: $topic ($wait सेकंड तक)") { net(ctx) { mqttRead(ctx, topic, wait) } }
            }
            "translate_live" -> {
                val x = a.optString("a", "hi")
                val y = a.optString("b", "en")
                M24Tools.act(Risk.LOW, "आमने-सामने अनुवाद की स्क्रीन खोलना ($x ⇄ $y)") {
                    val i = Intent(ctx, LiveTranslateActivity::class.java).putExtra("a", x).putExtra("b", y)
                    if (M24Tools.launch(ctx, i)) ToolResult(true, "🎙 अनुवाद की स्क्रीन खुल गई: एक तरफ़ का बटन दबाकर बोलिए, दूसरी भाषा में लिखा और बोला हुआ अनुवाद मिलेगा।")
                    else ToolResult(false, "अनुवाद की स्क्रीन नहीं खुल पाई।")
                }
            }
            "plugin_save" -> {
                val name = a.getString("name").trim()
                val url = a.getString("url").trim()
                val method = a.optString("method", "get").lowercase()
                val body = a.optString("body")
                val auth = a.optString("auth")
                M24Tools.act(Risk.HIGH, "प्लगइन '$name' सहेजना: ${method.uppercase()} ${Plugins.hostOf(url)}") {
                    if (!url.startsWith("https://")) ToolResult(false, "सिर्फ़ https:// पते चलते हैं।")
                    else {
                        Plugins.save(ctx, name, url, method, body, auth)
                        ToolResult(true, "🔌 प्लगइन '$name' सहेज लिया (${method.uppercase()} ${Plugins.hostOf(url)}). चलाने के लिए plugin_run; हर बार पहले आपसे पूछा जाएगा।")
                    }
                }
            }
            "plugin_list" -> M24Tools.act(Risk.LOW, "प्लगइनों की सूची") { ToolResult(true, Plugins.describe(ctx)) }
            "plugin_run" -> {
                val name = a.getString("name").trim()
                val input = a.optString("input")
                val p = Plugins.get(ctx, name)
                val where = if (p == null) "(ऐसा कोई प्लगइन नहीं)" else "${p.method.uppercase()} ${Plugins.hostOf(p.url)}"
                M24Tools.act(Risk.HIGH, "प्लगइन '$name' चलाना: $where" + if (input.isNotBlank()) "\nवहाँ यह जाएगा: ${input.take(100)}" else "") {
                    net(ctx) { pluginRun(ctx, name, input) }
                }
            }
            "plugin_delete" -> {
                val name = a.getString("name").trim()
                M24Tools.act(Risk.HIGH, "प्लगइन '$name' मिटाना") {
                    if (Plugins.delete(ctx, name)) ToolResult(true, "🔌 प्लगइन '$name' मिटा दिया।") else ToolResult(false, "'$name' नाम का प्लगइन नहीं मिला।")
                }
            }
            "sync_setup" -> {
                val token = a.getString("token").trim()
                val pass = a.getString("passphrase")
                val gist = a.optString("gist_id").trim()
                M24Tools.act(Risk.HIGH, "sync जोड़ना: GitHub token और पासफ़्रेज़ तिजोरी में बंद होंगे" + if (gist.isNotEmpty()) "\nदूसरे फ़ोन का gist: $gist" else "") {
                    net(ctx) { syncSetup(ctx, token, pass, gist) }
                }
            }
            "sync_push" -> M24Tools.act(
                Risk.HIGH,
                "यादों (memory) का बैकअप पासफ़्रेज़ से बंद करके आपके निजी GitHub gist पर चढ़ाना।\nGitHub को सिर्फ़ बंद (encrypted) फ़ाइल दिखेगी।",
            ) { net(ctx) { syncPush(ctx) } }
            "sync_pull" -> M24Tools.act(
                Risk.HIGH,
                "⚠ gist से बैकअप उतारकर इस फ़ोन की सारी यादें उससे बदल देना।\nइस फ़ोन की मौजूदा यादें मिट जाएँगी; मिटाने से पहले उनकी एक सुरक्षित कॉपी बन जाएगी।",
            ) { net(ctx) { syncPull(ctx) } }
            "offline_ai" -> {
                val q = a.getString("question")
                M24Tools.act(Risk.LOW, "फ़ोन पर चलने वाले AI से पूछना: ${q.take(60)}") { offlineAsk(ctx, q) }
            }
            else -> null
        }
    }

    // ---------------- common ----------------

    private suspend fun net(ctx: Context, block: suspend () -> ToolResult): ToolResult {
        if (Net.state(ctx) == Net.State.NONE) return ToolResult(false, "वाई-फ़ाई/नेट नहीं है।")
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: UnknownHostException) {
            ToolResult(false, "यह पता नहीं मिला: नाम ग़लत लिखा है या नेट नहीं है।")
        } catch (e: ConnectException) {
            ToolResult(false, "जुड़ नहीं पाया: पता और पोर्ट जाँचिए, और सर्वर चालू है या नहीं।")
        } catch (e: SocketTimeoutException) {
            ToolResult(false, "सर्वर ने समय पर जवाब नहीं दिया।")
        } catch (e: IOException) {
            val m = e.message ?: ""
            when {
                m.startsWith("AUTH") -> ToolResult(false, "नाम या पासवर्ड ग़लत है। (Gmail में सामान्य पासवर्ड नहीं चलता: 2-step चालू करके 'App Password' बनाइए।)")
                m.startsWith("TLS") -> ToolResult(false, "सुरक्षित कनेक्शन का प्रमाणपत्र उस नाम से मेल नहीं खाता, इसलिए रोक दिया।")
                m.contains("429") -> ToolResult(false, "सेवा की सीमा अभी पूरी है, थोड़ी देर बाद कोशिश कीजिए।")
                m.contains("401") || m.contains("403") -> ToolResult(false, "सेवा ने मना कर दिया (401/403): token ग़लत है या उसकी अनुमति कम है।")
                m.contains("404") -> ToolResult(false, "सेवा में यह चीज़ नहीं मिली (पता या gist ग़लत?)।")
                else -> ToolResult(false, "जुड़ाव में गड़बड़: " + m.take(100))
            }
        }
    }

    private fun fmtDate(raw: String): String {
        val out = SimpleDateFormat("d MMM, HH:mm", Locale("hi", "IN"))
        for (p in listOf("EEE, d MMM yyyy HH:mm:ss Z", "d MMM yyyy HH:mm:ss Z", "EEE, d MMM yyyy HH:mm Z")) {
            try {
                val d: Date = SimpleDateFormat(p, Locale.US).parse(raw.replace(Regex("\\s*\\(.*\\)\\s*$"), "").trim()) ?: continue
                return out.format(d)
            } catch (e: Exception) {
                // try the next pattern
            }
        }
        return raw.take(25)
    }

    // ---------------- mail ----------------

    private class MailCfg(val host: String, val port: Int, val user: String, val pass: String)

    private const val MAIL_FIRST = "पहले 🧰 में 'mail_setup' से ईमेल जोड़िए (Gmail: imap.gmail.com, आपका पता और 16 अक्षर का App Password)।"

    private fun mailCfg(ctx: Context): MailCfg? {
        val h = Vault.get(ctx, "__mail_host")
        val u = Vault.get(ctx, "__mail_user")
        val p = Vault.get(ctx, "__mail_pass")
        if (h.isNullOrBlank() || u.isNullOrBlank() || p.isNullOrBlank()) return null
        return MailCfg(h, Vault.get(ctx, "__mail_port")?.toIntOrNull() ?: 993, u, p)
    }

    private fun mailSetup(ctx: Context, host: String, port: Int, user: String, pass: String): ToolResult {
        ImapLite.open(host, port, true).use { s ->
            s.greeting()
            s.login(user, pass)
            s.examine()
            s.logout()
        }
        Vault.put(ctx, "__mail_host", host)
        Vault.put(ctx, "__mail_port", port.toString())
        Vault.put(ctx, "__mail_user", user)
        Vault.put(ctx, "__mail_pass", pass)
        return ToolResult(true, "📧 ईमेल जुड़ गया ($user)। पासवर्ड तिजोरी में बंद है। अब mail_inbox से देखिए। मैं सिर्फ़ पढ़ता हूँ: न भेजता हूँ, न मिटाता हूँ, न 'पढ़ा हुआ' चिह्नित करता हूँ।")
    }

    private fun mailIds(s: ImapLite.Session, mode: String): List<Int> = s.search(if (mode == "latest") "ALL" else "UNSEEN").sortedDescending()

    private fun mailInbox(ctx: Context, mode: String, count: Int): ToolResult {
        val cfg = mailCfg(ctx) ?: return ToolResult(false, MAIL_FIRST)
        return ImapLite.open(cfg.host, cfg.port, true).use { s ->
            s.greeting()
            s.login(cfg.user, cfg.pass)
            s.examine()
            val ids = mailIds(s, mode)
            val msgs = s.headers(ids.take(count))
            s.logout()
            if (ids.isEmpty()) {
                ToolResult(true, if (mode == "latest") "📧 इनबॉक्स ख़ाली है।" else "📧 कोई अपठित ईमेल नहीं है।")
            } else {
                val head = if (mode == "latest") "📧 सबसे नए ${msgs.size} (कुल ${ids.size}):" else "📧 ${ids.size} अपठित, सबसे नए ${msgs.size}:"
                val lines = msgs.mapIndexed { i, m -> "${i + 1}. ${m.from.take(30)}: ${m.subject.take(70)} (${fmtDate(m.date)})" }
                ToolResult(true, head + "\n" + lines.joinToString("\n") + "\n(पूरा पढ़ने के लिए mail_read; मैंने कुछ भी 'पढ़ा हुआ' चिह्नित नहीं किया)")
            }
        }
    }

    private fun mailRead(ctx: Context, mode: String, which: Int): ToolResult {
        val cfg = mailCfg(ctx) ?: return ToolResult(false, MAIL_FIRST)
        return ImapLite.open(cfg.host, cfg.port, true).use { s ->
            s.greeting()
            s.login(cfg.user, cfg.pass)
            s.examine()
            val ids = mailIds(s, mode)
            if (which > ids.size) {
                s.logout()
                ToolResult(false, "सिर्फ़ ${ids.size} ईमेल हैं, #$which नहीं है।")
            } else {
                val id = ids[which - 1]
                val h = s.headers(listOf(id)).firstOrNull()
                val body = s.bodyText(id)
                s.logout()
                val shown = if (body.length > 1500) body.take(1500).trimEnd() + "…\n(आगे का हिस्सा नहीं दिखाया)" else body
                ToolResult(
                    true,
                    "📧 ${h?.from ?: "?"}: ${h?.subject ?: "?"}\n${fmtDate(h?.date.orEmpty())}\n\n" +
                        shown.ifBlank { "(पाठ नहीं मिला: शायद सिर्फ़ तस्वीर या अटैचमेंट है)" } + "\n\n(मैंने इसे 'पढ़ा हुआ' चिह्नित नहीं किया)",
                )
            }
        }
    }

    // ---------------- MQTT ----------------

    private class MqttCfg(val host: String, val port: Int, val user: String, val pass: String, val tls: Boolean)

    private const val MQTT_FIRST = "पहले 🧰 में 'mqtt_setup' से अपना MQTT broker जोड़िए (पता, पोर्ट, और चाहें तो नाम-पासवर्ड)।"

    private fun mqttCfg(ctx: Context): MqttCfg? {
        val h = Vault.get(ctx, "__mqtt_host")
        if (h.isNullOrBlank()) return null
        return MqttCfg(
            h, Vault.get(ctx, "__mqtt_port")?.toIntOrNull() ?: 1883, Vault.get(ctx, "__mqtt_user").orEmpty(),
            Vault.get(ctx, "__mqtt_pass").orEmpty(), Vault.get(ctx, "__mqtt_tls") == "1",
        )
    }

    private fun mqttSetup(ctx: Context, host: String, port: Int, user: String, pass: String, tls: Boolean): ToolResult {
        MqttLite.Client(host, port, tls, user, pass).use { }
        Vault.put(ctx, "__mqtt_host", host)
        Vault.put(ctx, "__mqtt_port", port.toString())
        Vault.put(ctx, "__mqtt_user", user)
        Vault.put(ctx, "__mqtt_pass", pass)
        Vault.put(ctx, "__mqtt_tls", if (tls) "1" else "0")
        return ToolResult(true, "📡 MQTT broker जुड़ गया ($host:$port)। अब mqtt_read / mqtt_publish चलाइए।" + if (!tls) "\n(बिना TLS है, इसलिए सिर्फ़ अपने घर के नेटवर्क पर इस्तेमाल कीजिए।)" else "")
    }

    private fun mqttPublish(ctx: Context, topic: String, msg: String, retain: Boolean): ToolResult {
        val cfg = mqttCfg(ctx) ?: return ToolResult(false, MQTT_FIRST)
        MqttLite.Client(cfg.host, cfg.port, cfg.tls, cfg.user, cfg.pass).use { it.publishAndConfirm(topic, msg, retain) }
        return ToolResult(true, "📡 भेज दिया: $topic ← ${msg.take(80)}" + if (retain) " (broker याद रखेगा)" else "")
    }

    private fun mqttRead(ctx: Context, topic: String, waitSec: Int): ToolResult {
        val cfg = mqttCfg(ctx) ?: return ToolResult(false, MQTT_FIRST)
        val got = MqttLite.Client(cfg.host, cfg.port, cfg.tls, cfg.user, cfg.pass).use { it.listen(topic, waitSec * 1000, 8) }
        if (got.isEmpty()) return ToolResult(true, "📡 $topic पर $waitSec सेकंड में कोई संदेश नहीं आया (और कोई याद रखा हुआ संदेश भी नहीं है)।")
        return ToolResult(true, "📡 $topic से ${got.size} संदेश:\n" + got.joinToString("\n") { "• ${it.first}: ${it.second.take(200)}" })
    }

    // ---------------- plugins ----------------

    private fun pluginRun(ctx: Context, name: String, input: String): ToolResult {
        val p = Plugins.get(ctx, name) ?: return ToolResult(false, "'$name' नाम का प्लगइन नहीं है। plugin_list से नाम देखिए।")
        if (!p.url.startsWith("https://")) return ToolResult(false, "यह प्लगइन https वाला नहीं है, इसलिए नहीं चलाता।")
        val url = p.url.replace("{input}", java.net.URLEncoder.encode(input, "UTF-8"))
        val b = Request.Builder().url(url).header("User-Agent", "StarkFamily")
        Plugins.auth(ctx, name)?.let { b.header("Authorization", it) }
        if (p.method == "post") {
            val payload = p.body.replace("{input}", JSONObject.quote(input).let { it.substring(1, it.length - 1) })
            b.post(payload.toRequestBody("application/json".toMediaType()))
        }
        val client = M24Tools.http.newBuilder().followSslRedirects(false).build()
        return client.newCall(b.build()).execute().use { r ->
            val text = r.body?.string().orEmpty().trim()
            val shown = if (text.length > 1500) text.take(1500) + "…" else text
            ToolResult(r.isSuccessful, "🔌 $name: HTTP ${r.code}\n" + shown.ifBlank { "(ख़ाली जवाब)" })
        }
    }

    // ---------------- sync (the memory backup, in a private gist) ----------------

    private const val GIST_FILE = "stark-sync.txt"
    private const val SYNC_FIRST = "पहले 🧰 में 'sync_setup' से GitHub token और पासफ़्रेज़ जोड़िए (token में सिर्फ़ 'gist' की अनुमति काफ़ी है)।"

    private fun gistCall(token: String, method: String, path: String, body: JSONObject?): String {
        val b = Request.Builder().url("https://api.github.com$path")
            .header("Authorization", "Bearer $token").header("Accept", "application/vnd.github+json")
            .header("X-GitHub-Api-Version", "2022-11-28").header("User-Agent", "StarkFamily")
        when (method) {
            "POST" -> b.post(body.toString().toRequestBody("application/json".toMediaType()))
            "PATCH" -> b.patch(body.toString().toRequestBody("application/json".toMediaType()))
        }
        return M24Tools.http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    private fun syncSetup(ctx: Context, token: String, pass: String, gist: String): ToolResult {
        val who = JSONObject(gistCall(token, "GET", "/user", null)).optString("login")
        Vault.put(ctx, "__sync_token", token)
        Vault.put(ctx, "__sync_pass", pass)
        Vault.put(ctx, "__sync_gist", gist)
        return ToolResult(
            true,
            "☁️ GitHub ($who) जुड़ गया। पासफ़्रेज़ याद रखिए: उसके बिना बैकअप कोई नहीं खोल सकता, मैं भी नहीं।\n" +
                if (gist.isNotEmpty()) "इस फ़ोन पर पहले से बना gist जुड़ा है; अब sync_pull से यादें उतार सकते हैं।" else "अब sync_push से पहला बैकअप चढ़ाइए; दूसरे फ़ोन के लिए उसका gist id मैं बता दूँगा।",
        )
    }

    private suspend fun syncPush(ctx: Context): ToolResult {
        val token = Vault.get(ctx, "__sync_token")
        val pass = Vault.get(ctx, "__sync_pass")
        if (token.isNullOrBlank() || pass.isNullOrBlank()) return ToolResult(false, SYNC_FIRST)
        val bos = ByteArrayOutputStream()
        MemoryRepo.get(ctx).backupZip(bos, pass)
        val bytes = bos.toByteArray()
        val b64 = Base64.encodeToString(bytes, Base64.NO_WRAP)
        if (b64.length > 20_000_000) return ToolResult(false, "बैकअप बहुत बड़ा है (20 MB से ऊपर), gist में नहीं जाएगा।")
        val files = JSONObject().put(GIST_FILE, JSONObject().put("content", b64))
        val gist = Vault.get(ctx, "__sync_gist")
        val resp = if (gist.isNullOrBlank()) {
            gistCall(token, "POST", "/gists", JSONObject().put("description", "Stark Family sync (encrypted)").put("public", false).put("files", files))
        } else {
            gistCall(token, "PATCH", "/gists/$gist", JSONObject().put("files", files))
        }
        val id = JSONObject(resp).optString("id")
        if (id.isNotBlank()) Vault.put(ctx, "__sync_gist", id)
        return ToolResult(
            true,
            "☁️ बैकअप चढ़ गया (${bytes.size / 1024} KB, पासफ़्रेज़ से बंद)।\nदूसरे फ़ोन पर sync_setup में यही gist id दीजिए: $id\n(सिर्फ़ यादें जाती हैं, ऐप की बाक़ी सेटिंग नहीं।)",
        )
    }

    private suspend fun syncPull(ctx: Context): ToolResult {
        val token = Vault.get(ctx, "__sync_token")
        val pass = Vault.get(ctx, "__sync_pass")
        val gist = Vault.get(ctx, "__sync_gist")
        if (token.isNullOrBlank() || pass.isNullOrBlank()) return ToolResult(false, SYNC_FIRST)
        if (gist.isNullOrBlank()) return ToolResult(false, "gist id नहीं है। पहले दूसरे फ़ोन से sync_push कीजिए, और यहाँ sync_setup में उसका id दीजिए।")
        val file = JSONObject(gistCall(token, "GET", "/gists/$gist", null)).optJSONObject("files")?.optJSONObject(GIST_FILE)
            ?: return ToolResult(false, "उस gist में बैकअप फ़ाइल नहीं मिली।")
        var content = file.optString("content")
        if (file.optBoolean("truncated")) {
            val raw = Request.Builder().url(file.optString("raw_url")).header("Authorization", "Bearer $token").header("User-Agent", "StarkFamily").build()
            content = M24Tools.http.newCall(raw).execute().use { r ->
                if (!r.isSuccessful) throw IOException("HTTP ${r.code}")
                r.body?.string().orEmpty()
            }
        }
        val bytes = try { Base64.decode(content, Base64.DEFAULT) } catch (e: IllegalArgumentException) { return ToolResult(false, "बैकअप फ़ाइल बिगड़ी हुई है।") }
        val repo = MemoryRepo.get(ctx)
        val safety = File(ctx.filesDir, "before_sync_pull.bak")
        FileOutputStream(safety).use { repo.backupZip(it, pass) }
        return when (val n = repo.restoreZip(ByteArrayInputStream(bytes), pass)) {
            -2 -> ToolResult(false, "पासफ़्रेज़ ग़लत है (या बैकअप किसी और पासफ़्रेज़ से बंद है)। कुछ नहीं बदला।")
            -1 -> ToolResult(false, "यह फ़ाइल Stark Family का बैकअप नहीं लगती। कुछ नहीं बदला।")
            else -> ToolResult(true, "☁️ $n यादें उतार लीं। पुरानी यादों की कॉपी यहाँ रखी है: ${safety.name} (ऐप के निजी फ़ोल्डर में)।")
        }
    }

    // ---------------- offline AI (MediaPipe, loaded by reflection so the app builds with or without the library) ----------------

    private suspend fun offlineAsk(ctx: Context, question: String): ToolResult {
        val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val mem = ActivityManager.MemoryInfo().also { am.getMemoryInfo(it) }
        if (mem.totalMem < 3_500_000_000L) return ToolResult(false, "इस फ़ोन में 4 GB से कम RAM है; फ़ोन पर चलने वाला AI मॉडल इसे धीमा या बंद कर सकता है, इसलिए नहीं चलाता।")
        val model = OfflineAi.findModel(ctx) ?: return ToolResult(false, OfflineAi.HOW_TO)
        val ans = withTimeoutOrNull(120_000L) {
            withContext(Dispatchers.Default) { OfflineAi.ask(ctx, model, question) }
        } ?: return ToolResult(false, "मॉडल ने 2 मिनट में जवाब नहीं दिया (फ़ोन के लिए भारी है)। छोटा सवाल या छोटा मॉडल आज़माइए।")
        return ToolResult(true, "🧠 (फ़ोन पर चला, बिना नेट: ${model.name})\n$ans")
    }
}

/** A model file on the phone, run on the phone. The MediaPipe classes are reached by reflection. */
object OfflineAi {
    const val HOW_TO = "फ़ोन पर चलाने के लिए मॉडल फ़ाइल चाहिए। Hugging Face (litert-community) से Gemma 3 1B जैसा छोटा '.task' मॉडल उतारकर फ़ोन के Documents/StarkModels/ फ़ोल्डर में रखिए (इसके लिए वहाँ लाइसेंस मंज़ूर करना पड़ता है)। फ़ाइल 0.5–2 GB की होगी, और 6 GB या ज़्यादा RAM वाला फ़ोन बेहतर है।"
    private const val P = "com.google.mediapipe.tasks.genai.llminference.LlmInference"
    private var inst: Any? = null
    private var loaded: String? = null
    private val handler = Handler(Looper.getMainLooper())
    private val closer = Runnable { close() }

    fun findModel(ctx: Context): File? {
        val dirs = listOfNotNull(
            File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "StarkModels"),
            ctx.getExternalFilesDir(null)?.let { File(it, "models") },
            File(ctx.filesDir, "models"),
        )
        return dirs.flatMap { it.listFiles()?.toList().orEmpty() }
            .filter { it.isFile && (it.extension.equals("task", true) || it.extension.equals("bin", true)) && it.length() > 50_000_000L }
            .maxByOrNull { it.lastModified() }
    }

    @Synchronized
    fun ask(ctx: Context, model: File, question: String): String {
        val cls = try {
            Class.forName(P)
        } catch (e: ClassNotFoundException) {
            return "इस ऐप में फ़ोन-पर-AI का इंजन (MediaPipe) शामिल नहीं है: build.gradle.kts में 'tasks-genai' वाली पंक्ति चाहिए।"
        }
        try {
            if (inst == null || loaded != model.path) {
                close()
                val builderCls = Class.forName("$P\$LlmInferenceOptions\$Builder")
                val optsCls = Class.forName("$P\$LlmInferenceOptions")
                val builder = optsCls.getMethod("builder").invoke(null)
                builderCls.getMethod("setModelPath", String::class.java).invoke(builder, model.path)
                builderCls.getMethod("setMaxTokens", Int::class.javaPrimitiveType).invoke(builder, 768)
                val opts = builderCls.getMethod("build").invoke(builder)
                inst = cls.getMethod("createFromOptions", Context::class.java, optsCls).invoke(null, ctx.applicationContext, opts)
                loaded = model.path
            }
            val prompt = if (model.name.contains("gemma", true)) {
                "<start_of_turn>user\nसंक्षेप में और सरल हिंदी में जवाब दो।\n$question<end_of_turn>\n<start_of_turn>model\n"
            } else {
                "संक्षेप में और सरल हिंदी में जवाब दो।\n$question"
            }
            val out = cls.getMethod("generateResponse", String::class.java).invoke(inst, prompt) as? String
            handler.removeCallbacks(closer)
            handler.postDelayed(closer, 5 * 60_000L) // give the memory back after 5 idle minutes
            return out?.trim().orEmpty().ifBlank { "(मॉडल ने कुछ नहीं लिखा)" }
        } catch (e: java.lang.reflect.InvocationTargetException) {
            close()
            return "मॉडल चलाने में गड़बड़: " + (e.targetException?.message ?: e.message ?: "?").take(150)
        } catch (e: Throwable) {
            close()
            return "मॉडल चलाने में गड़बड़: " + (e.message ?: e.javaClass.simpleName).take(150)
        }
    }

    @Synchronized
    fun close() {
        val i = inst ?: return
        try { i.javaClass.getMethod("close").invoke(i) } catch (e: Throwable) { /* nothing to free */ }
        inst = null
        loaded = null
    }
}

/** Your own https web hooks. The address is shown (host only) before every run; the secret header lives in the Vault. */
object Plugins {
    class Plugin(val name: String, val url: String, val method: String, val body: String)

    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("stark_plugins", Context.MODE_PRIVATE)

    private fun key(name: String) = "p_" + name.trim().lowercase().take(30)

    fun hostOf(url: String): String = try { Uri.parse(url).host ?: "?" } catch (e: Exception) { "?" }

    fun save(ctx: Context, name: String, url: String, method: String, body: String, auth: String) {
        val j = JSONObject().put("name", name.trim()).put("url", url).put("method", if (method == "post") "post" else "get").put("body", body)
        sp(ctx).edit().putString(key(name), j.toString()).apply()
        if (auth.isNotBlank()) Vault.put(ctx, "__plugin_auth_" + name.trim().lowercase().take(30), auth) else Vault.delete(ctx, "__plugin_auth_" + name.trim().lowercase().take(30))
    }

    fun get(ctx: Context, name: String): Plugin? {
        val s = sp(ctx).getString(key(name), null) ?: return null
        return try {
            val j = JSONObject(s)
            Plugin(j.optString("name"), j.optString("url"), j.optString("method", "get"), j.optString("body"))
        } catch (e: Exception) {
            null
        }
    }

    fun auth(ctx: Context, name: String): String? = Vault.get(ctx, "__plugin_auth_" + name.trim().lowercase().take(30))

    fun delete(ctx: Context, name: String): Boolean {
        val had = sp(ctx).contains(key(name))
        if (had) {
            sp(ctx).edit().remove(key(name)).apply()
            Vault.delete(ctx, "__plugin_auth_" + name.trim().lowercase().take(30))
        }
        return had
    }

    fun names(ctx: Context): List<String> = sp(ctx).all.keys.filter { it.startsWith("p_") }.mapNotNull { get(ctx, it.removePrefix("p_"))?.name }.sorted()

    fun describe(ctx: Context): String {
        val l = names(ctx).mapNotNull { n -> get(ctx, n)?.let { "🔌 $n: ${it.method.uppercase()} ${hostOf(it.url)}" } }
        return if (l.isEmpty()) "🔌 कोई प्लगइन नहीं है। 🧰 में plugin_save से अपना https web hook जोड़िए (जैसे IFTTT/Zapier/अपना सर्वर)।" else "🔌 ${l.size} प्लगइन:\n" + l.joinToString("\n")
    }
}
