package com.stark.family

import android.Manifest
import android.app.SearchManager
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.pdf.PdfDocument
import android.media.ExifInterface
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.provider.CallLog
import android.provider.MediaStore
import android.provider.Telephony
import android.text.Html
import android.util.Base64
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/**
 * M26: 21 more tools. Tools.plan() reaches this object after MoreTools, M24Tools and SpaceTools.
 *
 *  LOW   daily_briefing, notification_digest, translate, convert_currency, play_music, compose_email,
 *        routine_save, routine_list, routine_delete, home_status
 *  HIGH  missed_calls, expense_summary (other people's / money data), screenshot_explain, scan_document (a picture goes to the
 *        relay's vision model), vault_save, vault_get, vault_list, vault_delete, schedule_tool (creates an automation),
 *        home_setup, home_control (changes things in the real house)
 *
 * vault_save, vault_delete and home_setup are "screen_only" in the relay: they can only be run from the 🧰 screen, so a secret
 * is typed on the phone and never passes through the AI.
 */
object M26Tools {
    val RISK: Map<String, Risk> = mapOf(
        "daily_briefing" to Risk.LOW, "notification_digest" to Risk.LOW, "translate" to Risk.LOW, "convert_currency" to Risk.LOW,
        "play_music" to Risk.LOW, "compose_email" to Risk.LOW, "missed_calls" to Risk.HIGH, "expense_summary" to Risk.HIGH,
        "screenshot_explain" to Risk.HIGH, "scan_document" to Risk.HIGH, "vault_save" to Risk.HIGH, "vault_get" to Risk.HIGH,
        "vault_list" to Risk.HIGH, "vault_delete" to Risk.HIGH, "schedule_tool" to Risk.HIGH, "routine_save" to Risk.LOW,
        "routine_list" to Risk.LOW, "routine_delete" to Risk.LOW, "home_setup" to Risk.HIGH, "home_status" to Risk.LOW,
        "home_control" to Risk.HIGH,
    )

    /** Retold by the character in its own words (the others are shown as they are). */
    val EXPLAIN: Set<String> = setOf("daily_briefing", "convert_currency")

    /** Tools a schedule may start. All are LOW; a schedule never runs anything that needs a "yes". */
    val SCHEDULABLE: Set<String> = setOf(
        "daily_briefing", "routine", "weather", "read_calendar", "sun_times", "air_quality", "battery_status", "moon_phase",
        "space_today", "sky_tonight", "notification_digest", "set_dnd", "set_volume", "set_brightness",
    )

    private val TITLES = mapOf(
        "daily_briefing" to "ब्रीफ़िंग", "routine" to "रूटीन", "weather" to "मौसम", "read_calendar" to "कैलेंडर", "sun_times" to "सूर्योदय-सूर्यास्त",
        "air_quality" to "हवा की गुणवत्ता", "battery_status" to "बैटरी", "moon_phase" to "चाँद की कला", "space_today" to "आज की अंतरिक्ष-तस्वीर",
        "sky_tonight" to "आज रात का आसमान", "notification_digest" to "सूचनाओं का सार", "set_dnd" to "DND", "set_volume" to "आवाज़",
        "set_brightness" to "चमक",
    )

    private fun f(v: Double) = Calculate.fmt(v)

    fun plan(ctx: Context, c: ToolCall, character: String): ToolPlan? {
        val a = c.args
        return when (c.name) {
            "daily_briefing" -> {
                val city = a.optString("city").trim()
                M24Tools.act(Risk.LOW, "ब्रीफ़िंग: मौसम, कार्यक्रम, सूर्योदय, बैटरी, सूचनाएँ") { briefing(ctx, character, city) }
            }
            "notification_digest" -> M24Tools.act(Risk.LOW, "सूचनाओं का सार (सिर्फ़ गिनती)") { digest(ctx) }
            "translate" -> {
                val text = a.getString("text")
                val to = a.getString("to")
                val from = a.optString("from", "auto")
                M24Tools.act(Risk.LOW, "अनुवाद: ${text.take(40)}") { online(ctx) { translate(text, to, from) } }
            }
            "convert_currency" -> {
                val amount = a.optDouble("amount", 1.0)
                val from = a.getString("from").uppercase()
                val to = a.getString("to").uppercase()
                M24Tools.act(Risk.LOW, "करेंसी: ${f(amount)} $from → $to") { online(ctx) { currency(amount, from, to) } }
            }
            "play_music" -> {
                val q = a.getString("query")
                val app = a.optString("app", "auto")
                M24Tools.act(Risk.LOW, "संगीत खोलना: $q") { music(ctx, q, app) }
            }
            "compose_email" -> {
                val to = a.optString("to")
                val subject = a.optString("subject")
                val body = a.optString("body")
                M24Tools.act(Risk.LOW, "ईमेल का ड्राफ़्ट: " + subject.ifBlank { "(बिना विषय)" }) { email(ctx, to, subject, body) }
            }
            "missed_calls" -> {
                val days = a.optInt("days", 7).coerceIn(1, 30)
                M24Tools.act(Risk.HIGH, "कॉल-लॉग में पिछले $days दिन के मिस्ड कॉल देखना") { missed(ctx, days) }
            }
            "expense_summary" -> {
                val days = a.optInt("days", 30).coerceIn(1, 90)
                M24Tools.act(
                    Risk.HIGH,
                    "पिछले $days दिन के SMS में से बैंक/UPI वाले पढ़कर ख़र्च का जोड़ निकालना।\nSMS का पाठ कहीं भेजा या दिखाया नहीं जाता; सिर्फ़ जोड़ और पाने वालों के नाम निकलते हैं।",
                ) { expenses(ctx, days) }
            }
            "screenshot_explain" -> {
                val q = a.optString("question").trim()
                M24Tools.act(
                    Risk.HIGH,
                    "अभी की स्क्रीन का screenshot लेना।\nवह आपके relay (Render) से होकर क्लाउड के vision मॉडल को जाता है; कहीं सहेजा नहीं जाता।\nस्क्रीन पर OTP, पासवर्ड या निजी बातें हों तो मना कर दीजिए।",
                ) { screenshot(ctx, character, q) }
            }
            "scan_document" -> {
                val save = a.optBoolean("save_pdf", true)
                M24Tools.act(
                    Risk.HIGH,
                    "काग़ज़ की एक फ़ोटो लेकर उसका पाठ पढ़ना" + (if (save) " और PDF फ़ोन के Documents/StarkScans में सहेजना" else "") +
                        "।\nफ़ोटो आपके relay (Render) से होकर क्लाउड के vision मॉडल को जाती है; relay उसे सहेजता नहीं।",
                ) { scan(ctx, character, save) }
            }
            "vault_save" -> {
                val label = a.getString("label")
                val secret = a.getString("secret")
                M24Tools.act(Risk.HIGH, "तिजोरी में '$label' सहेजना (AES-256, Android Keystore में बंद)") {
                    Vault.put(ctx, label, secret)
                    ToolResult(true, "🔐 '${Vault.norm(label)}' तिजोरी में सहेज लिया (${secret.length} अक्षर)। यहाँ दोबारा नहीं दिखाऊँगा।")
                }
            }
            "vault_get" -> {
                val label = a.getString("label")
                M24Tools.act(Risk.HIGH, "तिजोरी से '$label' क्लिपबोर्ड में कॉपी करना (30 सेकंड बाद हट जाएगा; स्क्रीन/चैट में नहीं दिखेगा)") {
                    val secret = Vault.get(ctx, label)
                    if (secret == null) {
                        ToolResult(false, "'${Vault.norm(label)}' तिजोरी में नहीं मिला (या खुल नहीं पाया)। नाम की सूची के लिए vault_list चलाइए।")
                    } else {
                        copySecret(ctx, secret)
                        ToolResult(true, "🔐 '${Vault.norm(label)}' क्लिपबोर्ड में कॉपी हो गया (${secret.length} अक्षर), 30 सेकंड में हट जाएगा। जहाँ चाहिए वहाँ चिपका दीजिए।")
                    }
                }
            }
            "vault_list" -> M24Tools.act(Risk.HIGH, "तिजोरी में सहेजे नाम देखना (गुप्त पाठ नहीं)") {
                val l = Vault.labels(ctx)
                if (l.isEmpty()) ToolResult(true, "🔐 तिजोरी ख़ाली है।") else ToolResult(true, "🔐 तिजोरी में ${l.size} चीज़ें:\n" + l.joinToString("\n") { "• $it" })
            }
            "vault_delete" -> {
                val label = a.getString("label")
                M24Tools.act(Risk.HIGH, "तिजोरी से '$label' हमेशा के लिए मिटाना") {
                    if (Vault.delete(ctx, label)) ToolResult(true, "🔐 '${Vault.norm(label)}' मिटा दिया।") else ToolResult(false, "'${Vault.norm(label)}' तिजोरी में था ही नहीं।")
                }
            }
            "schedule_tool" -> schedulePlan(ctx, c, character)
            "routine_save" -> routineSave(ctx, c)
            "routine_list" -> M24Tools.act(Risk.LOW, "रूटीनों की सूची") { ToolResult(true, SavedRoutines.describe(ctx)) }
            "routine_delete" -> {
                val name = a.getString("name")
                M24Tools.act(Risk.LOW, "रूटीन मिटाना: $name") {
                    if (SavedRoutines.delete(ctx, name)) ToolResult(true, "⭐ रूटीन '$name' मिटा दिया।") else ToolResult(false, "'$name' नाम का सहेजा हुआ रूटीन नहीं मिला (बने-बनाए रूटीन मिटते नहीं)।")
                }
            }
            "home_setup" -> {
                val url = a.getString("url").trim().trimEnd('/')
                val token = a.getString("token").trim()
                M24Tools.act(Risk.HIGH, "Home Assistant जोड़ना: $url\n(token तिजोरी में बंद होकर रखा जाएगा)") { online(ctx) { homeSetup(ctx, url, token) } }
            }
            "home_status" -> {
                val filter = a.optString("filter").trim()
                val domain = a.optString("domain", "all")
                M24Tools.act(Risk.LOW, "घर के उपकरणों की हालत") { online(ctx) { homeStatus(ctx, filter, domain) } }
            }
            "home_control" -> {
                val entity = a.getString("entity")
                val action = a.optString("action", "toggle")
                val word = when (action) { "on" -> "चालू"; "off" -> "बंद"; else -> "पलटना" }
                M24Tools.act(Risk.HIGH, "घर का उपकरण: '$entity' $word करना (Home Assistant से)") { online(ctx) { homeControl(ctx, entity, action) } }
            }
            else -> null
        }
    }

    // ---------------- common ----------------

    /** Network calls off the main thread; "no internet" and "service busy" become plain sentences. */
    private suspend fun online(ctx: Context, block: suspend () -> ToolResult): ToolResult {
        if (Net.state(ctx) == Net.State.NONE) return ToolResult(false, "इंटरनेट नहीं है, यह औज़ार नेट से चलता है।")
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: java.io.IOException) {
            val m = e.message ?: ""
            when {
                m.contains("429") -> ToolResult(false, "इस मुफ़्त सेवा की सीमा अभी पूरी है, थोड़ी देर बाद कोशिश कीजिए।")
                m.contains("401") || m.contains("403") -> ToolResult(false, "सेवा ने मना कर दिया (401/403): पहचान या token ग़लत लगता है।")
                m.contains("404") -> ToolResult(false, "सेवा में यह चीज़ नहीं मिली।")
                m.contains("CLEARTEXT", ignoreCase = true) -> ToolResult(false, "सिर्फ़ https:// (या http://homeassistant.local) चलता है; सादे http पते Android रोकता है।")
                else -> ToolResult(false, "इंटरनेट या सर्वर से जवाब नहीं मिला।")
            }
        }
    }

    private fun ago(ms: Long): String {
        val min = ((System.currentTimeMillis() - ms) / 60000L).coerceAtLeast(0L)
        return if (min < 60) "$min मिनट पहले" else if (min < 1440) "${min / 60} घंटे पहले" else "${min / 1440} दिन पहले"
    }

    // ---------------- daily briefing / notification digest ----------------

    private suspend fun briefing(ctx: Context, character: String, city: String): ToolResult {
        val hello = when (Calendar.getInstance().get(Calendar.HOUR_OF_DAY)) {
            in 4..11 -> "सुप्रभात ☀️"
            in 12..16 -> "नमस्कार 🌤"
            in 17..21 -> "शुभ संध्या 🌆"
            else -> "शुभ रात्रि 🌙"
        }
        val date = SimpleDateFormat("EEEE, d MMMM", Locale("hi", "IN")).format(Date())
        val lines = mutableListOf("🗞 $hello, आज $date")
        var ok = 0
        suspend fun part(title: String, name: String, args: JSONObject, maxLines: Int) {
            val p = Tools.plan(ctx, ToolCall("b_$name", name, args, "low", false), character)
            if (p.risk != Risk.LOW) return
            val r = try {
                p.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ToolResult(false, "")
            }
            if (r.ok && r.message.isNotBlank()) {
                ok++
                lines.add(title + "\n" + r.message.lines().take(maxLines).joinToString("\n"))
            } else if (r.message.isNotBlank()) {
                lines.add(title + ": " + r.message.lines().first().take(110))
            }
        }
        part("🌦 मौसम", "weather", JSONObject().put("city", city).put("days", 1), 4)
        part("📅 आज के कार्यक्रम", "read_calendar", JSONObject().put("range", "today"), 7)
        part("🌅 सूरज", "sun_times", JSONObject().put("city", city), 2)
        part("🔋 बैटरी", "battery_status", JSONObject(), 2)
        part("🔔 सूचनाएँ", "notification_digest", JSONObject(), 4)
        return ToolResult(ok > 0, lines.joinToString("\n\n"))
    }

    private fun digest(ctx: Context): ToolResult {
        if (!NotifyListener.enabled(ctx)) {
            return ToolResult(false, "सूचनाएँ गिनने की अनुमति नहीं है। फ़ोन की सेटिंग में 'Notification access' में Stark Family चालू कीजिए।")
        }
        val items = NotifyListener.recent(80)
        if (items.isEmpty()) return ToolResult(true, "🔔 अभी कोई नई सूचना जमा नहीं है।")
        val byApp = items.groupBy { it.app }.entries.sortedByDescending { it.value.size }
        val sensitive = items.count { val t = it.title + " " + it.text; AgentAccessibilityService.redact(t) != t }
        val lines = mutableListOf("🔔 हाल की ${items.size} सूचनाएँ, ${byApp.size} ऐप से:")
        byApp.take(6).forEach { e -> lines.add("• ${e.key}: ${e.value.size} (आख़िरी ${ago(e.value.maxOf { it.time })})") }
        if (byApp.size > 6) lines.add("• और ${byApp.size - 6} ऐप")
        if (sensitive > 0) lines.add("🔒 $sensitive में OTP/कार्ड जैसा कुछ लगता है; उनकी सामग्री मैं नहीं बताता।")
        lines.add("(सिर्फ़ गिनती; पढ़ने के लिए read_notifications चलाइए, वह हर बार पूछता है।)")
        return ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- translate ----------------

    private val LANG_NAMES = mapOf(
        "hi" to "हिंदी", "en" to "English", "ur" to "उर्दू", "bn" to "बांग्ला", "ta" to "तमिल", "te" to "तेलुगु", "mr" to "मराठी",
        "gu" to "गुजराती", "pa" to "पंजाबी", "ml" to "मलयालम", "kn" to "कन्नड़", "fr" to "French", "de" to "German", "es" to "Spanish",
        "ja" to "Japanese", "zh-cn" to "Chinese", "ar" to "Arabic", "ru" to "Russian",
    )

    private fun langName(c: String) = LANG_NAMES[c] ?: c

    /** Guesses the language from the script. Arabic script is taken as Urdu here, because that is what an Indian user means. */
    internal fun detect(text: String): String {
        val count = HashMap<String, Int>()
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += java.lang.Character.charCount(cp)
            if (!java.lang.Character.isLetter(cp)) continue
            val lang = when (java.lang.Character.UnicodeScript.of(cp)) {
                java.lang.Character.UnicodeScript.DEVANAGARI -> "hi"
                java.lang.Character.UnicodeScript.BENGALI -> "bn"
                java.lang.Character.UnicodeScript.TAMIL -> "ta"
                java.lang.Character.UnicodeScript.TELUGU -> "te"
                java.lang.Character.UnicodeScript.GUJARATI -> "gu"
                java.lang.Character.UnicodeScript.GURMUKHI -> "pa"
                java.lang.Character.UnicodeScript.MALAYALAM -> "ml"
                java.lang.Character.UnicodeScript.KANNADA -> "kn"
                java.lang.Character.UnicodeScript.ARABIC -> "ur"
                java.lang.Character.UnicodeScript.HAN -> "zh-cn"
                java.lang.Character.UnicodeScript.HIRAGANA, java.lang.Character.UnicodeScript.KATAKANA -> "ja"
                java.lang.Character.UnicodeScript.CYRILLIC -> "ru"
                else -> "en"
            }
            count[lang] = (count[lang] ?: 0) + 1
        }
        return count.maxByOrNull { it.value }?.key ?: "en"
    }

    private fun bytes(s: String) = s.toByteArray(Charsets.UTF_8).size

    /** MyMemory takes at most 500 bytes at a time, so cut at sentence ends. */
    internal fun chunks(text: String, maxBytes: Int = 450): List<String> {
        val out = mutableListOf<String>()
        val cur = StringBuilder()
        fun flush() {
            if (cur.isNotEmpty()) {
                out.add(cur.toString())
                cur.setLength(0)
            }
        }
        for (raw in text.trim().split(Regex("(?<=[.!?।])\\s+"))) {
            var s = raw.trim()
            while (bytes(s) > maxBytes) {
                val n = maxBytes / 3
                val sp = s.lastIndexOf(' ', n)
                val cut = if (sp < n / 2) n else sp
                flush()
                out.add(s.substring(0, cut).trim())
                s = s.substring(cut).trim()
            }
            if (s.isEmpty()) continue
            if (cur.isNotEmpty() && bytes(cur.toString()) + 1 + bytes(s) > maxBytes) flush()
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(s)
        }
        flush()
        return out.filter { it.isNotBlank() }
    }

    private fun mm(code: String) = if (code == "zh-cn") "zh-CN" else code

    /** Translates with the explicit language pair [from] -> [to]. Throws IllegalStateException("QUOTA") when MyMemory's free limit is used up. */
    internal fun translateRaw(text: String, to: String, from: String): String {
        val out = StringBuilder()
        for (part in chunks(text)) {
            val url = "https://api.mymemory.translated.net/get?q=${Uri.encode(part)}&langpair=${Uri.encode(mm(from) + "|" + mm(to))}"
            val t = M24Tools.getJson(url).optJSONObject("responseData")?.optString("translatedText").orEmpty()
            if (t.isBlank() || t.contains("MYMEMORY WARNING", ignoreCase = true)) throw IllegalStateException("QUOTA")
            if (out.isNotEmpty()) out.append(' ')
            out.append(Html.fromHtml(t, Html.FROM_HTML_MODE_LEGACY).toString())
        }
        return out.toString()
    }

    internal fun languageName(code: String) = langName(code)

    private fun translate(text: String, to: String, from: String): ToolResult {
        val src = if (from == "auto") detect(text) else from
        if (src == to) return ToolResult(true, "यह पाठ पहले से ${langName(to)} में लगता है:\n$text")
        val out = try {
            translateRaw(text, to, src)
        } catch (e: IllegalStateException) {
            return ToolResult(false, "अनुवाद की मुफ़्त सीमा (रोज़ करीब 5000 अक्षर) पूरी हो गई है, कल फिर कोशिश कीजिए।")
        }
        return ToolResult(true, "🌐 ${langName(src)} → ${langName(to)}:\n$out\n(मशीनी अनुवाद, MyMemory से; ज़रूरी बातों में जाँच लीजिए)")
    }

    // ---------------- currency ----------------

    private val fx = HashMap<String, Pair<Long, JSONObject>>()

    private fun money(v: Double): String = when {
        v >= 1000 -> String.format(Locale.US, "%,.2f", v)
        v >= 1 -> String.format(Locale.US, "%.2f", v)
        else -> f(v)
    }

    private fun currency(amount: Double, from: String, to: String): ToolResult {
        val now = System.currentTimeMillis()
        val cached = synchronized(fx) { fx[from]?.takeIf { now - it.first < 6 * 3600_000L } }
        val j = cached?.second ?: M24Tools.getJson("https://open.er-api.com/v6/latest/$from").also { synchronized(fx) { fx[from] = now to it } }
        if (j.optString("result") != "success") return ToolResult(false, "'$from' करेंसी का भाव नहीं मिला। 3 अक्षर का कोड लिखिए (USD, INR, EUR...)।")
        val rate = j.optJSONObject("rates")?.optDouble(to) ?: Double.NaN
        if (rate.isNaN()) return ToolResult(false, "'$to' का भाव नहीं मिला। 3 अक्षर का कोड लिखिए।")
        return ToolResult(
            true,
            "💱 ${money(amount)} $from = ${money(amount * rate)} $to\n(1 $from = ${money(rate)} $to; भाव दिन में एक बार बदलता है, बैंक की दर अलग होगी)\nRates By Exchange Rate API (exchangerate-api.com)",
        )
    }

    // ---------------- music, e-mail ----------------

    private fun music(ctx: Context, q: String, app: String): ToolResult {
        val enc = Uri.encode(q)
        fun view(url: String) = M24Tools.launch(ctx, Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        val done = when (app) {
            "spotify" -> view("spotify:search:$enc") || view("https://open.spotify.com/search/$enc")
            "youtube_music" -> view("https://music.youtube.com/search?q=$enc")
            "youtube" -> view("https://www.youtube.com/results?search_query=$enc")
            else -> {
                val i = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH)
                    .putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                    .putExtra(SearchManager.QUERY, q)
                M24Tools.launch(ctx, i) || view("https://www.youtube.com/results?search_query=$enc")
            }
        }
        return if (done) ToolResult(true, "🎵 '$q' की खोज खोल दी। गाना अपने-आप चलेगा या नहीं, यह उस ऐप पर निर्भर है; न चले तो पहला नतीजा दबाइए।")
        else ToolResult(false, "कोई संगीत ऐप या ब्राउज़र नहीं खुला।")
    }

    private fun email(ctx: Context, to: String, subject: String, body: String): ToolResult {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            if (to.isNotBlank()) putExtra(Intent.EXTRA_EMAIL, arrayOf(to))
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        return if (M24Tools.launch(ctx, i)) ToolResult(true, "✉️ ईमेल का ड्राफ़्ट खुल गया। पढ़कर 'भेजें' आप दबाइए; मैं ख़ुद नहीं भेजता।")
        else ToolResult(false, "कोई ईमेल ऐप नहीं खुला।")
    }

    // ---------------- missed calls, SMS spending ----------------

    private fun missed(ctx: Context, days: Int): ToolResult {
        if (!M24Tools.granted(ctx, Manifest.permission.READ_CALL_LOG)) {
            return ToolResult(false, "कॉल-लॉग पढ़ने की अनुमति नहीं है। Setup स्क्रीन से 'कॉल-लॉग पढ़ना' की अनुमति दीजिए।")
        }
        val since = System.currentTimeMillis() - days * 86400000L
        class Who(val name: String, var count: Int, var last: Long)
        val byNumber = LinkedHashMap<String, Who>()
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI, arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.DATE),
            "${CallLog.Calls.TYPE} = ? AND ${CallLog.Calls.DATE} > ?", arrayOf(CallLog.Calls.MISSED_TYPE.toString(), since.toString()),
            "${CallLog.Calls.DATE} DESC",
        )?.use { cur ->
            var n = 0
            while (cur.moveToNext() && n < 300) {
                n++
                val num = cur.getString(0).orEmpty().ifBlank { "(छिपा नंबर)" }
                val name = cur.getString(1).orEmpty().ifBlank { num }
                val w = byNumber.getOrPut(num) { Who(name, 0, cur.getLong(2)) }
                w.count++
            }
        }
        if (byNumber.isEmpty()) return ToolResult(true, "📞 पिछले $days दिन में कोई मिस्ड कॉल नहीं है।")
        val total = byNumber.values.sumOf { it.count }
        val lines = mutableListOf("📞 पिछले $days दिन में $total मिस्ड कॉल, ${byNumber.size} नंबर से:")
        byNumber.values.take(10).forEach { lines.add("• ${it.name}: ${it.count} बार (आख़िरी ${ago(it.last)})") }
        lines.add("वापस कॉल करना हो तो बोलिए: '<नाम> को कॉल करो'।")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private fun expenses(ctx: Context, days: Int): ToolResult {
        if (!M24Tools.granted(ctx, Manifest.permission.READ_SMS)) {
            return ToolResult(false, "SMS पढ़ने की अनुमति नहीं है। Setup स्क्रीन से 'SMS पढ़ना' की अनुमति दीजिए।")
        }
        val since = System.currentTimeMillis() - days * 86400000L
        val txns = mutableListOf<Expense.Txn>()
        ctx.contentResolver.query(
            Telephony.Sms.Inbox.CONTENT_URI, arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
            "${Telephony.Sms.DATE} > ?", arrayOf(since.toString()), "${Telephony.Sms.DATE} DESC",
        )?.use { cur ->
            var n = 0
            while (cur.moveToNext() && n < 4000) {
                n++
                Expense.parse(cur.getString(0).orEmpty(), cur.getString(1).orEmpty())?.let { txns.add(it) }
            }
        }
        return ToolResult(true, Expense.summary(txns, days))
    }

    // ---------------- vision: screenshot, scanned document ----------------

    private fun encodeBitmap(src: Bitmap, maxSide: Int): String? {
        val scale = minOf(1f, maxSide.toFloat() / maxOf(src.width, src.height))
        val bmp = if (scale < 1f) Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true) else src
        for (q in intArrayOf(80, 65, 50)) {
            val out = ByteArrayOutputStream()
            bmp.compress(Bitmap.CompressFormat.JPEG, q, out)
            val b64 = Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
            if (b64.length <= 1_700_000) return b64
        }
        return null
    }

    private fun visionReply(j: JSONObject): ToolResult {
        if (j.optBoolean("degraded", false)) return ToolResult(false, "अभी तस्वीर पढ़ने वाला मॉडल व्यस्त है। थोड़ी देर बाद फिर कोशिश कीजिए।")
        val text = j.optString("text")
        val pct = (j.optDouble("confidence", 0.5) * 100).toInt()
        val sure = if (pct < 60) "\n\n⚠ भरोसा कम ($pct%): यह अंदाज़ा हो सकता है, पक्का मत मानिए।" else "\n\n(भरोसा $pct%)"
        val who = j.optString("provider").ifBlank { "?" } + "/" + j.optString("model").ifBlank { "?" }
        return ToolResult(true, j.optString("answer") + (if (text.isNotBlank()) "\n\nपढ़ा हुआ पाठ:\n$text" else "") + sure + "\nपढ़ने वाला: $who")
    }

    private suspend fun screenshot(ctx: Context, character: String, question: String): ToolResult {
        val svc = AgentAccessibilityService.instance
            ?: return ToolResult(false, "स्क्रीन देखने के लिए Accessibility सेवा चालू होनी चाहिए (Setup स्क्रीन में)।")
        val bmp = svc.screenshot() ?: return ToolResult(false, "screenshot नहीं मिला (Android 11 या नया चाहिए, और कुछ ऐप इसे रोकते हैं)।")
        val b64: String? = try {
            encodeBitmap(bmp, 1280)
        } finally {
            bmp.recycle()
        }
        if (b64 == null) return ToolResult(false, "screenshot भेजने लायक़ नहीं बन पाया।")
        val p = Prefs(ctx)
        val q = question.ifBlank { "इस स्क्रीन पर क्या है? मुख्य बात और ज़रूरी जानकारी बताओ।" }
        return visionReply(RelayClient().visionDescribe(p.relayUrl, p.token, character, "ask", q, b64))
    }

    /** Decodes the photo upright and at most [maxSide] px, for the PDF. */
    private fun uprightBitmap(file: File, maxSide: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > maxSide * 2) sample *= 2
        val raw = BitmapFactory.decodeFile(file.path, BitmapFactory.Options().apply { inSampleSize = sample }) ?: return null
        val degrees = try {
            when (ExifInterface(file.path).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        } catch (e: Exception) {
            0f
        }
        val scale = minOf(1f, maxSide.toFloat() / maxOf(raw.width, raw.height))
        val m = Matrix().apply { postRotate(degrees); postScale(scale, scale) }
        return Bitmap.createBitmap(raw, 0, 0, raw.width, raw.height, m, true)
    }

    private fun savePdf(ctx: Context, photo: File): File? {
        val bmp = uprightBitmap(photo, 2000) ?: return null
        val pageW = 595
        val pageH = 842
        val doc = PdfDocument()
        try {
            val page = doc.startPage(PdfDocument.PageInfo.Builder(pageW, pageH, 1).create())
            val margin = 24f
            val s = minOf((pageW - 2 * margin) / bmp.width, (pageH - 2 * margin) / bmp.height)
            val w = bmp.width * s
            val h = bmp.height * s
            val left = (pageW - w) / 2
            val top = (pageH - h) / 2
            page.canvas.drawBitmap(bmp, null, RectF(left, top, left + w, top + h), Paint(Paint.FILTER_BITMAP_FLAG))
            doc.finishPage(page)
            val name = "scan_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".pdf"
            val dirs = listOf(
                File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOCUMENTS), "StarkScans"),
                File(ctx.getExternalFilesDir(null) ?: ctx.filesDir, "scans"),
            )
            for (d in dirs) {
                try {
                    d.mkdirs()
                    val f = File(d, name)
                    FileOutputStream(f).use { doc.writeTo(it) }
                    return f
                } catch (e: Exception) {
                    // try the next folder
                }
            }
            return null
        } finally {
            doc.close()
            bmp.recycle()
        }
    }

    private suspend fun scan(ctx: Context, character: String, wantPdf: Boolean): ToolResult {
        val p = Prefs(ctx)
        CameraBridge.begin("camera")
        try {
            val file = CameraBridge.capture(ctx) ?: return ToolResult(false, "फ़ोटो नहीं ली गई (कैमरा बंद हुआ, आपने रोका, या समय पूरा हुआ)।")
            try {
                if (CameraBridge.stopped()) return ToolResult(false, "आपके कहने पर रोक दिया; फ़ोटो मिटा दी गई, कुछ भेजा नहीं गया।")
                CameraBridge.begin("sending")
                val b64 = CameraBridge.encode(file) ?: return ToolResult(false, "फ़ोटो पढ़ने लायक़ नहीं बन पाई।")
                if (CameraBridge.stopped()) return ToolResult(false, "आपके कहने पर रोक दिया; फ़ोटो मिटा दी गई, कुछ भेजा नहीं गया।")
                val read = visionReply(RelayClient().visionDescribe(p.relayUrl, p.token, character, "ocr", "", b64))
                val pdf = if (wantPdf) savePdf(ctx, file) else null
                val tail = when {
                    !wantPdf -> ""
                    pdf != null -> "\n\n📄 PDF सहेजी गई: ${pdf.absolutePath}"
                    else -> "\n\n⚠ PDF सहेज नहीं पाया (फ़ोन में जगह या अनुमति की दिक़्क़त)।"
                }
                return if (read.ok) ToolResult(true, read.message + tail)
                else ToolResult(pdf != null, read.message + tail)
            } finally {
                file.delete()
            }
        } finally {
            CameraBridge.end()
        }
    }

    // ---------------- vault ----------------

    private fun copySecret(ctx: Context, secret: String) {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = ClipData.newPlainText("vault", secret)
        clip.description.extras = PersistableBundle().apply { putBoolean("android.content.extra.IS_SENSITIVE", true) }
        cm.setPrimaryClip(clip)
        Handler(Looper.getMainLooper()).postDelayed({
            try {
                if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip() else cm.setPrimaryClip(ClipData.newPlainText("", ""))
            } catch (e: Exception) {
                // nothing more to do
            }
        }, 30_000L)
    }

    // ---------------- schedule ----------------

    private fun schedulePlan(ctx: Context, c: ToolCall, character: String): ToolPlan {
        val a = c.args
        val tool = a.optString("tool")
        if (tool !in SCHEDULABLE) return M24Tools.fail("'$tool' समय पर चलाने की सूची में नहीं है (सिर्फ़ हल्के औज़ार)।")
        val m = Regex("^\\s*([01]?\\d|2[0-3]):([0-5]\\d)\\s*$").find(a.optString("at"))
            ?: return M24Tools.fail("समय HH:MM में लिखिए, जैसे 07:30।")
        val at = String.format(Locale.US, "%02d:%s", m.groupValues[1].toInt(), m.groupValues[2])
        val repeat = a.optString("repeat", "daily")
        val targs = a.optJSONObject("args") ?: JSONObject()
        val whenText = when (repeat) { "weekdays" -> "सोम-शुक्र"; "weekend" -> "शनि-रवि"; else -> "रोज़" } + " $at बजे"
        val title = TITLES[tool] ?: tool
        return M24Tools.act(
            Risk.HIGH,
            "नियम बनाना: $whenText '$title' चलाने का।\nयह L1 से शुरू होगा: समय पर सूचना में सुझाव आएगा; आप उसी में '⚡ हमेशा अपने-आप' दबाएँ तब ही अपने-आप चलेगा।\n📋 नियम स्क्रीन में कभी बंद या मिटा सकते हैं।",
        ) {
            val days = when (repeat) { "weekdays" -> JSONArray(listOf(1, 2, 3, 4, 5)); "weekend" -> JSONArray(listOf(6, 7)); else -> JSONArray() }
            val trigger = JSONObject().put("type", "time").put("at", at).put("days", days)
            val actions = JSONArray().put(JSONObject().put("tool", tool).put("args", targs))
            val rule = Rule(
                name = "⏰ $title, $whenText", triggerJson = trigger.toString(), conditionsJson = "{}", actionsJson = actions.toString(),
                speaker = character.ifBlank { "jarvis" }, summary = "$whenText '$title' चलाने का सुझाव (schedule_tool से बना)",
                teaching = "schedule_tool", createdAt = System.currentTimeMillis(),
            )
            val id = RuleRepo.get(ctx).save(RuleDraft(rule, "schedule_tool: ${rule.name}", ""))
            ToolResult(true, "⏰ नियम #$id बन गया: $whenText '$title'।\nसमय पर सूचना में 'करो / नहीं / हमेशा अपने-आप' के बटन आएँगे। 📋 नियम स्क्रीन में देख या बंद कर सकते हैं।")
        }
    }

    // ---------------- saved routines ----------------

    private fun routineSave(ctx: Context, c: ToolCall): ToolPlan {
        val name = c.args.optString("name").trim().take(30)
        if (name.isEmpty()) return M24Tools.fail("रूटीन का नाम चाहिए।")
        if (name.lowercase() in setOf("good_night", "good_morning", "focus", "meeting", "movie", "reset", "custom")) {
            return M24Tools.fail("'$name' नाम पहले से बने रूटीन का है, कोई और नाम चुनिए।")
        }
        val arr = c.args.optJSONArray("steps") ?: return M24Tools.fail("रूटीन में कोई काम नहीं दिया गया।")
        if (arr.length() < 1 || arr.length() > 6) return M24Tools.fail("रूटीन में 1 से 6 काम होने चाहिए।")
        val clean = JSONArray()
        for (k in 0 until arr.length()) {
            val s = arr.optJSONObject(k) ?: return M24Tools.fail("रूटीन का एक काम समझ नहीं आया।")
            val tool = s.optString("tool")
            if (tool !in M24Tools.STEP_OK) return M24Tools.fail("'$tool' रूटीन में नहीं चल सकता (सिर्फ़ हल्के औज़ार)।")
            if (tool == "open_app" && k != arr.length() - 1) return M24Tools.fail("'open_app' सबसे आख़िरी काम ही हो सकता है।")
            clean.put(JSONObject().put("tool", tool).put("args", s.optJSONObject("args") ?: JSONObject()))
        }
        return M24Tools.act(Risk.LOW, "रूटीन सहेजना: $name (${clean.length()} काम)") {
            if (!SavedRoutines.put(ctx, name, clean)) ToolResult(false, "सहेजे हुए रूटीन 20 से ज़्यादा नहीं हो सकते; कोई पुराना मिटाइए।")
            else ToolResult(true, "⭐ रूटीन '$name' सहेज लिया (${clean.length()} काम)। अब बोलिए: '$name रूटीन चलाओ'। उसे समय पर चलवाना हो तो schedule_tool।")
        }
    }

    // ---------------- Home Assistant ----------------

    private fun haCall(ctx: Context, path: String, post: String?): String {
        val url = Vault.get(ctx, "__ha_url")
        val token = Vault.get(ctx, "__ha_token")
        if (url.isNullOrBlank() || token.isNullOrBlank()) throw java.io.IOException("HA_NOT_SET")
        val b = Request.Builder().url(url.trimEnd('/') + path).header("Authorization", "Bearer $token").header("User-Agent", "StarkFamily")
        if (post != null) b.post(post.toRequestBody("application/json".toMediaType()))
        return M24Tools.http.newCall(b.build()).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            r.body?.string().orEmpty()
        }
    }

    private const val HA_FIRST = "पहले 🧰 में 'home_setup' से Home Assistant जोड़िए (पता https://... या http://homeassistant.local, और long-lived token)।"

    private fun homeSetup(ctx: Context, url: String, token: String): ToolResult {
        if (!(url.startsWith("https://") || Regex("^http://homeassistant\\.local(:\\d+)?$").matches(url))) {
            return ToolResult(false, "सिर्फ़ https:// या http://homeassistant.local चलता है (सादे IP वाले http पते Android रोकता है)।")
        }
        val req = Request.Builder().url("$url/api/").header("Authorization", "Bearer $token").header("User-Agent", "StarkFamily").build()
        M24Tools.http.newCall(req).execute().use { r ->
            if (r.code == 401) return ToolResult(false, "Home Assistant ने token मना कर दिया (401)। नया long-lived token बनाइए।")
            if (!r.isSuccessful) return ToolResult(false, "Home Assistant से जवाब ठीक नहीं आया (HTTP ${r.code})।")
        }
        Vault.put(ctx, "__ha_url", url)
        Vault.put(ctx, "__ha_token", token)
        return ToolResult(true, "🏠 Home Assistant जुड़ गया ($url)। token तिजोरी में बंद है। अब home_status से देखिए।")
    }

    private fun haStates(ctx: Context): JSONArray = JSONArray(haCall(ctx, "/api/states", null))

    private fun haMissing(e: java.io.IOException) = e.message == "HA_NOT_SET"

    private fun homeStatus(ctx: Context, filter: String, domain: String): ToolResult {
        val arr = try {
            haStates(ctx)
        } catch (e: java.io.IOException) {
            if (haMissing(e)) return ToolResult(false, HA_FIRST) else throw e
        }
        val rows = mutableListOf<String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("entity_id")
            val dom = id.substringBefore('.')
            if (domain == "all" && dom !in setOf("light", "switch", "fan", "climate", "sensor")) continue
            if (domain != "all" && dom != domain) continue
            val attrs = o.optJSONObject("attributes")
            val name = attrs?.optString("friendly_name").orEmpty().ifBlank { id }
            if (filter.isNotBlank() && !name.contains(filter, true) && !id.contains(filter, true)) continue
            val unit = attrs?.optString("unit_of_measurement").orEmpty()
            val st = o.optString("state")
            val icon = when (dom) { "light" -> "💡"; "switch" -> "🔌"; "fan" -> "🌀"; "climate" -> "🌡"; else -> "📟" }
            rows.add("$icon $name: " + when (st) { "on" -> "चालू"; "off" -> "बंद"; else -> st } + if (unit.isNotEmpty()) " $unit" else "")
        }
        if (rows.isEmpty()) return ToolResult(true, "🏠 ऐसा कोई उपकरण नहीं मिला।")
        val shown = rows.take(20)
        return ToolResult(true, "🏠 ${rows.size} उपकरण:\n" + shown.joinToString("\n") + if (rows.size > shown.size) "\n… और ${rows.size - shown.size}। filter लगाकर छाँटिए।" else "")
    }

    private fun homeControl(ctx: Context, entity: String, action: String): ToolResult {
        val ok = setOf("light", "switch", "fan", "input_boolean")
        val arr = try {
            haStates(ctx)
        } catch (e: java.io.IOException) {
            if (haMissing(e)) return ToolResult(false, HA_FIRST) else throw e
        }
        val hits = mutableListOf<Pair<String, String>>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.optString("entity_id")
            if (id.substringBefore('.') !in ok) continue
            val name = o.optJSONObject("attributes")?.optString("friendly_name").orEmpty().ifBlank { id }
            if (id.equals(entity, true) || name.equals(entity, true)) {
                hits.clear()
                hits.add(id to name)
                break
            }
            if (name.contains(entity, true) || id.contains(entity, true)) hits.add(id to name)
        }
        if (hits.isEmpty()) return ToolResult(false, "'$entity' नाम का लाइट/स्विच/पंखा नहीं मिला। home_status से नाम देख लीजिए।")
        if (hits.size > 1) return ToolResult(false, "'$entity' से कई उपकरण मिले, पूरा नाम बताइए:\n" + hits.take(8).joinToString("\n") { "• ${it.second} (${it.first})" })
        val (id, name) = hits[0]
        val service = when (action) { "on" -> "turn_on"; "off" -> "turn_off"; else -> "toggle" }
        haCall(ctx, "/api/services/${id.substringBefore('.')}/$service", JSONObject().put("entity_id", id).toString())
        return ToolResult(true, "🏠 $name: " + when (action) { "on" -> "चालू कर दिया"; "off" -> "बंद कर दिया"; else -> "पलट दिया" })
    }
}

/** Routines the user saved by name (routine_save). Only LOW steps are ever stored, and each still goes through Tools.plan() when run. */
object SavedRoutines {
    private fun sp(ctx: Context) = ctx.applicationContext.getSharedPreferences("stark_routines", Context.MODE_PRIVATE)

    private fun key(name: String) = "r_" + name.trim().lowercase().take(30)

    fun get(ctx: Context, name: String): JSONArray? = sp(ctx).getString(key(name), null)?.let {
        try { JSONArray(it) } catch (e: Exception) { null }
    }

    /** false = the limit of 20 is reached (replacing an existing one is always fine). */
    fun put(ctx: Context, name: String, steps: JSONArray): Boolean {
        val s = sp(ctx)
        if (!s.contains(key(name)) && names(ctx).size >= 20) return false
        s.edit().putString(key(name), steps.toString()).putString("n_" + key(name), name.trim()).apply()
        return true
    }

    fun delete(ctx: Context, name: String): Boolean {
        val s = sp(ctx)
        val had = s.contains(key(name))
        if (had) s.edit().remove(key(name)).remove("n_" + key(name)).apply()
        return had
    }

    fun names(ctx: Context): List<String> =
        sp(ctx).all.keys.filter { it.startsWith("n_") }.mapNotNull { sp(ctx).getString(it, null) }.sorted()

    fun describe(ctx: Context): String {
        val saved = names(ctx).mapNotNull { n ->
            get(ctx, n)?.let { a -> "⭐ $n: " + (0 until a.length()).joinToString(" → ") { a.getJSONObject(it).optString("tool") } }
        }
        val built = "बने-बनाए: good_night (सोना), good_morning (सुबह), focus, meeting, movie, reset"
        return if (saved.isEmpty()) "✨ $built\n(अपना कोई सहेजा हुआ नहीं; routine_save से बनाइए।)" else "✨ $built\n" + saved.joinToString("\n")
    }
}
