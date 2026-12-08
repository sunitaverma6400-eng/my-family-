package com.stark.family

import android.Manifest
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ClipboardManager
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.CalendarContract
import android.provider.ContactsContract.CommonDataKinds.Phone
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume

/**
 * M24: nine more tools. Tools.plan() falls through MoreTools.plan() and then to this object.
 *
 *  get_location   HIGH  where am I (address + distance from home); the position goes to the AI to explain, so it asks every time
 *  weather        LOW   Open-Meteo (no key); with no city it uses the phone's place rounded to ~1 km
 *  navigate       LOW   opens Google Maps directions; the user presses "start"
 *  read_calendar  LOW   read-only (READ_CALENDAR is already granted for the next-event feature)
 *  find_contact   HIGH  other people's numbers, so it asks every time
 *  read_clipboard HIGH  can hold passwords; OTP / card-like numbers are masked before anything is shown
 *  battery_status LOW   percent, charger, temperature, time left (from PowerGuard's measured drain)
 *  calculate      LOW   offline maths and unit conversion (Calculate.kt); no currency
 *  routine        LOW   a named bundle of LOW tools; every step still goes through Tools.plan(), anything that needs a "yes" is skipped
 */
object M24Tools {
    val RISK: Map<String, Risk> = mapOf(
        "get_location" to Risk.HIGH, "weather" to Risk.LOW, "navigate" to Risk.LOW, "read_calendar" to Risk.LOW,
        "find_contact" to Risk.HIGH, "read_clipboard" to Risk.HIGH, "battery_status" to Risk.LOW,
        "calculate" to Risk.LOW, "routine" to Risk.LOW,
    )

    /** Results the character should put in its own words (same idea as MoreTools.EXPLAIN). */
    val EXPLAIN: Set<String> = setOf("get_location", "weather", "read_calendar", "battery_status")

    /** Only these may be chained inside a routine. All are LOW in Tools; open_app moves the screen, so it always runs last. */
    val STEP_OK: Set<String> = setOf(
        "set_alarm", "set_timer", "set_reminder", "set_dnd", "set_volume", "set_brightness", "torch", "media_control", "open_app",
    )

    internal fun launch(ctx: Context, i: Intent): Boolean = try {
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        ctx.startActivity(i)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    internal fun fail(msg: String) = ToolPlan(Risk.LOW, "") { ToolResult(false, msg) }

    /** Every run() body is wrapped: a failure becomes an honest message, never a crash. */
    internal fun act(risk: Risk, description: String, block: suspend () -> ToolResult) = ToolPlan(risk, description) {
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: SecurityException) {
            ToolResult(false, "इसके लिए अनुमति नहीं है।")
        } catch (e: java.io.IOException) {
            ToolResult(false, "इंटरनेट या सर्वर से जवाब नहीं मिला।")
        } catch (e: Exception) {
            ToolResult(false, "यह नहीं हो पाया (${e.message ?: e.javaClass.simpleName}).")
        }
    }

    internal fun granted(ctx: Context, p: String) = ContextCompat.checkSelfPermission(ctx, p) == PackageManager.PERMISSION_GRANTED

    fun plan(ctx: Context, c: ToolCall, character: String): ToolPlan? = when (c.name) {
        "get_location" -> act(Risk.HIGH, "अभी की जगह पढ़ना") { location(ctx) }
        "weather" -> {
            val city = c.args.optString("city").trim()
            val days = c.args.optInt("days", 1).coerceIn(1, 3)
            act(Risk.LOW, "मौसम: " + city.ifBlank { "आपके यहाँ का" }) { weather(ctx, city, days) }
        }
        "navigate" -> {
            val place = c.args.getString("place")
            val travel = when (c.args.optString("mode", "drive")) {
                "walk" -> "walking"
                "transit" -> "transit"
                "bike" -> "bicycling"
                else -> "driving"
            }
            act(Risk.LOW, "रास्ता: $place") {
                val uri = Uri.parse("https://www.google.com/maps/dir/?api=1&destination=${Uri.encode(place)}&travelmode=$travel")
                if (launch(ctx, Intent(Intent.ACTION_VIEW, uri))) ToolResult(true, "Maps में '$place' का रास्ता खोल दिया। चलना 'शुरू' आप दबाइए।")
                else ToolResult(false, "Maps या ब्राउज़र नहीं खुला।")
            }
        }
        "read_calendar" -> {
            val range = c.args.optString("range", "today")
            act(Risk.LOW, "कैलेंडर पढ़ना: " + when (range) { "tomorrow" -> "कल"; "week" -> "अगले 7 दिन"; else -> "आज" }) { calendar(ctx, range) }
        }
        "find_contact" -> {
            val name = c.args.getString("name")
            act(Risk.HIGH, "संपर्क ढूँढना: $name") { contact(ctx, name) }
        }
        "read_clipboard" -> act(Risk.HIGH, "क्लिपबोर्ड पढ़ना") { clipboard(ctx) }
        "battery_status" -> act(Risk.LOW, "बैटरी की हालत") { ToolResult(true, battery(ctx)) }
        "calculate" -> {
            val expr = c.args.getString("expr")
            act(Risk.LOW, "हिसाब: ${expr.take(60)}") {
                val o = Calculate.run(expr)
                ToolResult(o.ok, o.text)
            }
        }
        "routine" -> routinePlan(ctx, c, character)
        else -> null
    }

    // ---------------- location ----------------

    /** Current fix (12 s), else the last known one. Null = no permission or no fix. */
    @SuppressLint("MissingPermission")
    internal suspend fun fix(ctx: Context): Location? {
        if (!granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) return null
        val client = LocationServices.getFusedLocationProviderClient(ctx)
        val now = withTimeoutOrNull(12_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                client.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
        if (now != null) return now
        return withTimeoutOrNull(4_000L) {
            suspendCancellableCoroutine<Location?> { cont ->
                client.lastLocation
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resume(null) }
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun addressOf(ctx: Context, lat: Double, lon: Double): String? = try {
        if (!Geocoder.isPresent()) {
            null
        } else {
            val a = Geocoder(ctx, Locale("hi", "IN")).getFromLocation(lat, lon, 1)?.firstOrNull()
            if (a == null) null
            else (if (a.maxAddressLineIndex >= 0) a.getAddressLine(0) else null)
                ?: listOfNotNull(a.subLocality, a.locality, a.adminArea).joinToString(", ").ifBlank { null }
        }
    } catch (e: Exception) {
        null
    }

    private fun dist(m: Float): String = if (m < 1000f) "${m.toInt()} मीटर" else String.format(Locale.US, "%.1f किमी", m / 1000f)

    private suspend fun location(ctx: Context): ToolResult {
        if (!granted(ctx, Manifest.permission.ACCESS_FINE_LOCATION)) {
            return ToolResult(false, "स्थान की अनुमति नहीं है। ऐप की Setup / सुरक्षा स्क्रीन से 'स्थान' की अनुमति दीजिए।")
        }
        val loc = fix(ctx) ?: return ToolResult(false, "अभी की जगह नहीं मिली। खुले में जाकर या फ़ोन की Location चालू करके फिर कोशिश कीजिए।")
        val addr = withContext(Dispatchers.IO) { addressOf(ctx, loc.latitude, loc.longitude) }
        val lines = mutableListOf<String>()
        lines.add("📍 " + (addr ?: "पता नहीं मिला"))
        lines.add(String.format(Locale.US, "निर्देशांक: %.5f, %.5f (±%d मीटर)", loc.latitude, loc.longitude, loc.accuracy.toInt()))
        val p = Prefs(ctx)
        if (p.hasHome) {
            val r = FloatArray(1)
            Location.distanceBetween(loc.latitude, loc.longitude, p.homeLat, p.homeLon, r)
            lines.add("🏠 घर से दूरी: " + (if (r[0] < 150f) "आप घर पर हैं" else dist(r[0])))
        }
        return ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- weather (Open-Meteo, no key) ----------------

    internal val http by lazy {
        OkHttpClient.Builder().connectTimeout(8, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    }

    internal fun getJson(url: String): JSONObject {
        val req = Request.Builder().url(url).header("User-Agent", "StarkFamily").build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            JSONObject(r.body?.string().orEmpty())
        }
    }

    internal fun getArray(url: String): JSONArray {
        val req = Request.Builder().url(url).header("User-Agent", "StarkFamily").build()
        return http.newCall(req).execute().use { r ->
            if (!r.isSuccessful) throw java.io.IOException("HTTP ${r.code}")
            JSONArray(r.body?.string().orEmpty())
        }
    }

    class Place(val lat: Double, val lon: Double, val label: String)

    /** A city name (Open-Meteo geocoding) or, when blank, the phone's own place. Returns (place, null) or (null, why not). */
    internal suspend fun resolvePlace(ctx: Context, city: String): Pair<Place?, String?> = withContext(Dispatchers.IO) {
        if (city.isNotBlank()) {
            val g = getJson("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1&language=hi&format=json")
            val r = g.optJSONArray("results")?.optJSONObject(0)
                ?: return@withContext Pair<Place?, String?>(null, "'$city' नाम का शहर नहीं मिला।")
            val label = listOf(r.optString("name"), r.optString("admin1")).filter { it.isNotBlank() }.distinct().joinToString(", ")
            Pair<Place?, String?>(Place(r.getDouble("latitude"), r.getDouble("longitude"), label), null)
        } else {
            val loc = fix(ctx) ?: return@withContext Pair<Place?, String?>(
                null, "जगह नहीं मिली। शहर का नाम बताइए (जैसे 'पुणे'), या ऐप को स्थान की अनुमति दीजिए।",
            )
            Pair<Place?, String?>(Place(loc.latitude, loc.longitude, "आपके यहाँ"), null)
        }
    }

    private fun sky(code: Int): String = when (code) {
        0 -> "साफ़ आसमान"
        1 -> "ज़्यादातर साफ़"
        2 -> "आंशिक बादल"
        3 -> "बादल छाए"
        45, 48 -> "कोहरा"
        51, 53, 55 -> "बूँदाबाँदी"
        56, 57 -> "ठंडी बूँदाबाँदी"
        61 -> "हल्की बारिश"
        63 -> "बारिश"
        65 -> "तेज़ बारिश"
        66, 67 -> "जमने वाली बारिश"
        71, 73, 75 -> "बर्फ़बारी"
        77 -> "बर्फ़ के दाने"
        80, 81, 82 -> "बौछारें"
        85, 86 -> "बर्फ़ की बौछारें"
        95 -> "आँधी-तूफ़ान"
        96, 99 -> "ओलों के साथ आँधी"
        else -> "मौसम कोड $code"
    }

    private fun deg(v: Double) = Math.round(v).toInt().toString() + "°C"

    private suspend fun weather(ctx: Context, city: String, days: Int): ToolResult = withContext(Dispatchers.IO) {
        if (Net.state(ctx) == Net.State.NONE) return@withContext ToolResult(false, "इंटरनेट नहीं है, मौसम नहीं ला सकता।")
        val lat: Double
        val lon: Double
        val place: String
        if (city.isNotBlank()) {
            val g = getJson("https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(city)}&count=1&language=hi&format=json")
            val r = g.optJSONArray("results")?.optJSONObject(0)
                ?: return@withContext ToolResult(false, "'$city' नाम का शहर नहीं मिला।")
            lat = r.getDouble("latitude")
            lon = r.getDouble("longitude")
            place = listOf(r.optString("name"), r.optString("admin1")).filter { it.isNotBlank() }.distinct().joinToString(", ")
        } else {
            val loc = fix(ctx) ?: return@withContext ToolResult(
                false, "जगह नहीं मिली। शहर का नाम बताइए (जैसे 'पुणे का मौसम'), या ऐप को स्थान की अनुमति दीजिए।",
            )
            lat = loc.latitude
            lon = loc.longitude
            place = "आपके यहाँ"
        }
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${String.format(Locale.US, "%.2f", lat)}" +
            "&longitude=${String.format(Locale.US, "%.2f", lon)}" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,weather_code,wind_speed_10m" +
            "&daily=weather_code,temperature_2m_max,temperature_2m_min,precipitation_probability_max" +
            "&timezone=auto&forecast_days=$days"
        val j = getJson(url)
        val cur = j.getJSONObject("current")
        val lines = mutableListOf<String>()
        lines.add(
            "🌦 $place: अभी ${deg(cur.getDouble("temperature_2m"))} (महसूस ${deg(cur.getDouble("apparent_temperature"))}), " +
                sky(cur.optInt("weather_code", -1)),
        )
        lines.add("नमी ${cur.optInt("relative_humidity_2m")}%, हवा ${Math.round(cur.optDouble("wind_speed_10m", 0.0))} किमी/घंटा")
        val d = j.getJSONObject("daily")
        val label = listOf("आज", "कल", "परसों")
        var rainy = false
        for (i in 0 until minOf(days, d.getJSONArray("time").length())) {
            val rain = if (d.getJSONArray("precipitation_probability_max").isNull(i)) -1 else d.getJSONArray("precipitation_probability_max").getInt(i)
            if (i == 0 && rain >= 60) rainy = true
            lines.add(
                "${label[i]}: ${sky(d.getJSONArray("weather_code").optInt(i, -1))}, " +
                    "${deg(d.getJSONArray("temperature_2m_min").getDouble(i))} से ${deg(d.getJSONArray("temperature_2m_max").getDouble(i))}" +
                    if (rain >= 0) ", बारिश की संभावना $rain%" else "",
            )
        }
        if (rainy) lines.add("☔ आज बारिश की अच्छी संभावना है, छाता साथ रखिए।")
        ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- calendar (read-only) ----------------

    private fun calendar(ctx: Context, range: String): ToolResult {
        if (!granted(ctx, Manifest.permission.READ_CALENDAR)) {
            return ToolResult(false, "कैलेंडर पढ़ने की अनुमति नहीं है। ऐप की Setup / सुरक्षा स्क्रीन से 📅 की अनुमति दीजिए।")
        }
        val startOffset = if (range == "tomorrow") 1 else 0
        val days = if (range == "week") 7 else 1
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
            add(Calendar.DAY_OF_YEAR, startOffset)
        }
        val from = cal.timeInMillis
        cal.add(Calendar.DAY_OF_YEAR, days)
        val to = cal.timeInMillis
        val uri = CalendarContract.Instances.CONTENT_URI.buildUpon().also { ContentUris.appendId(it, from); ContentUris.appendId(it, to) }.build()
        val hm = SimpleDateFormat("HH:mm", Locale.US)
        val dayFmt = SimpleDateFormat("EEE d MMM", Locale("hi", "IN"))
        val utcDay = SimpleDateFormat("EEE d MMM", Locale("hi", "IN")).apply { timeZone = TimeZone.getTimeZone("UTC") }
        val rows = mutableListOf<String>()
        ctx.contentResolver.query(
            uri,
            arrayOf(
                CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN, CalendarContract.Instances.END,
                CalendarContract.Instances.ALL_DAY, CalendarContract.Instances.EVENT_LOCATION,
            ),
            null, null, "${CalendarContract.Instances.BEGIN} ASC",
        )?.use { cur ->
            while (cur.moveToNext() && rows.size < 20) {
                val title = cur.getString(0).orEmpty().ifBlank { "(बिना नाम)" }.take(60)
                val allDay = cur.getInt(3) == 1
                val b = Date(cur.getLong(1))
                val e = Date(cur.getLong(2))
                val where = cur.getString(4).orEmpty().trim().take(40)
                val whenTxt = if (allDay) "पूरा दिन" else hm.format(b) + "–" + hm.format(e)
                val dayTxt = if (days > 1) (if (allDay) utcDay.format(b) else dayFmt.format(b)) + " " else ""
                rows.add("• $dayTxt$whenTxt  $title" + if (where.isNotEmpty()) " ($where)" else "")
            }
        }
        val head = when (range) { "tomorrow" -> "कल"; "week" -> "अगले 7 दिन"; else -> "आज" }
        return if (rows.isEmpty()) ToolResult(true, "📅 $head कोई कार्यक्रम नहीं है।")
        else ToolResult(true, "📅 $head के कार्यक्रम (${rows.size}):\n" + rows.joinToString("\n"))
    }

    // ---------------- contacts ----------------

    private fun contact(ctx: Context, name: String): ToolResult {
        if (!granted(ctx, Manifest.permission.READ_CONTACTS)) {
            return ToolResult(false, "संपर्क पढ़ने की अनुमति नहीं है। ऐप की Setup स्क्रीन से अनुमति दीजिए।")
        }
        val q = name.trim()
        val found = LinkedHashMap<String, String>()
        ctx.contentResolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            "${Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$q%"), "${Phone.DISPLAY_NAME} ASC",
        )?.use { cur ->
            while (cur.moveToNext() && found.size < 5) {
                val n = cur.getString(1).orEmpty()
                val key = n.filter { it.isDigit() }.takeLast(10)
                if (key.isNotEmpty() && !found.containsKey(key)) found[key] = cur.getString(0).orEmpty() + ": " + n
            }
        }
        return if (found.isEmpty()) ToolResult(false, "'$q' नाम का संपर्क नहीं मिला। संपर्क में जैसा नाम है वैसा लिखिए।")
        else ToolResult(true, "👤 ${found.size} मिले:\n" + found.values.joinToString("\n") { "• $it" })
    }

    // ---------------- clipboard ----------------

    private fun clipboard(ctx: Context): ToolResult {
        val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val text = cm.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(ctx)?.toString().orEmpty()
        if (text.isBlank()) {
            return ToolResult(
                false,
                "क्लिपबोर्ड ख़ाली है, या Android ने पढ़ने नहीं दिया। Android 10+ में यह तभी पढ़ा जा सकता है जब Stark Family स्क्रीन पर खुला हो; " +
                    "🧰 औज़ार स्क्रीन से चलाइए।",
            )
        }
        val safe = AgentAccessibilityService.redact(text)
        val note = if (safe != text) "\n(OTP या कार्ड जैसे नंबर छिपा दिए गए)" else ""
        return ToolResult(true, "📋 क्लिपबोर्ड (${text.length} अक्षर):\n" + safe.take(500) + note)
    }

    // ---------------- battery ----------------

    private fun duration(ms: Long): String {
        val min = (ms / 60_000L).coerceAtLeast(1L)
        val h = min / 60
        val m = min % 60
        return if (h == 0L) "$m मिनट" else if (m == 0L) "$h घंटे" else "$h घंटे $m मिनट"
    }

    private fun battery(ctx: Context): String {
        val i = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = i?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = i?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val pct = if (level >= 0 && scale > 0) level * 100 / scale else -1
        if (pct < 0) return "बैटरी: पता नहीं चला"
        val status = i?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val full = status == BatteryManager.BATTERY_STATUS_FULL
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING || full
        val plug = when (i?.getIntExtra(BatteryManager.EXTRA_PLUGGED, 0) ?: 0) {
            BatteryManager.BATTERY_PLUGGED_AC -> "चार्जर"
            BatteryManager.BATTERY_PLUGGED_USB -> "USB"
            BatteryManager.BATTERY_PLUGGED_WIRELESS -> "वायरलेस"
            else -> ""
        }
        val lines = mutableListOf<String>()
        lines.add("🔋 बैटरी $pct%" + if (full) " (पूरी भरी)" else if (charging) " (चार्ज हो रही है" + (if (plug.isNotEmpty()) ", $plug" else "") + ")" else "")
        val bm = ctx.getSystemService(Context.BATTERY_SERVICE) as BatteryManager
        if (charging && !full && Build.VERSION.SDK_INT >= 28) {
            val left = bm.computeChargeTimeRemaining()
            if (left > 0) lines.add("पूरी भरने में करीब " + duration(left))
        }
        if (!charging) {
            val drain = PowerGuard.drainPerHour(ctx)
            if (drain != null && drain > 0.2) {
                lines.add(
                    String.format(Locale.US, "औसत ख़र्च %.1f%% प्रति घंटा, इस रफ़्तार से करीब ", drain) +
                        duration((pct / drain * 3_600_000.0).toLong()) + " चलेगी",
                )
            } else {
                lines.add("कितनी देर चलेगी यह अभी नहीं बता सकता (नापने के लिए करीब 45 मिनट बिना चार्ज का नमूना चाहिए)।")
            }
        }
        val temp = (i?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, -1) ?: -1) / 10.0
        if (temp > 0) lines.add(String.format(Locale.US, "तापमान %.1f°C", temp) + if (temp >= 42.0) " (गरम है, चार्जिंग/गेम रोकिए)" else "")
        val health = when (i?.getIntExtra(BatteryManager.EXTRA_HEALTH, 0) ?: 0) {
            BatteryManager.BATTERY_HEALTH_OVERHEAT -> "बहुत गरम"
            BatteryManager.BATTERY_HEALTH_DEAD -> "ख़राब"
            BatteryManager.BATTERY_HEALTH_OVER_VOLTAGE -> "ज़्यादा वोल्टेज"
            BatteryManager.BATTERY_HEALTH_COLD -> "बहुत ठंडी"
            else -> ""
        }
        if (health.isNotEmpty()) lines.add("⚠ बैटरी की सेहत: $health")
        return lines.joinToString("\n")
    }

    // ---------------- routines ----------------

    private class Preset(val title: String, val steps: List<Pair<String, String>>)

    private val PRESETS: Map<String, Preset> = mapOf(
        "good_night" to Preset(
            "🌙 सोने का रूटीन",
            listOf(
                "set_volume" to """{"stream":"media","percent":15}""", "set_brightness" to """{"percent":10}""",
                "media_control" to """{"action":"pause"}""", "set_dnd" to """{"on":true}""",
            ),
        ),
        "good_morning" to Preset(
            "☀️ सुबह का रूटीन",
            listOf("set_dnd" to """{"on":false}""", "set_brightness" to """{"percent":60}""", "set_volume" to """{"stream":"media","percent":50}"""),
        ),
        "focus" to Preset("🎯 फ़ोकस", listOf("media_control" to """{"action":"pause"}""", "set_brightness" to """{"percent":50}""", "set_dnd" to """{"on":true}""")),
        "meeting" to Preset("🤝 मीटिंग", listOf("media_control" to """{"action":"pause"}""", "set_dnd" to """{"on":true}""")),
        "movie" to Preset(
            "🎬 मूवी",
            listOf("set_brightness" to """{"percent":40}""", "set_volume" to """{"stream":"media","percent":70}""", "set_dnd" to """{"on":true}"""),
        ),
        "reset" to Preset(
            "🔄 सामान्य",
            listOf(
                "set_dnd" to """{"on":false}""", "set_brightness" to """{"percent":50}""",
                "set_volume" to """{"stream":"media","percent":40}""", "set_volume" to """{"stream":"ring","percent":60}""",
            ),
        ),
    )

    private fun routinePlan(ctx: Context, c: ToolCall, character: String): ToolPlan {
        val name = c.args.optString("name", "")
        val title: String
        val steps = mutableListOf<Pair<String, JSONObject>>()
        if (name == "custom") {
            title = "✨ अपना रूटीन"
            val arr = c.args.optJSONArray("steps") ?: return fail("रूटीन में कोई काम नहीं दिया गया।")
            if (arr.length() < 1 || arr.length() > 6) return fail("रूटीन में 1 से 6 काम होने चाहिए।")
            for (k in 0 until arr.length()) {
                val s = arr.optJSONObject(k) ?: return fail("रूटीन का एक काम समझ नहीं आया।")
                val tool = s.optString("tool")
                if (tool !in STEP_OK) return fail("'$tool' रूटीन में नहीं चल सकता (सिर्फ़ हल्के औज़ार)।")
                steps.add(tool to (s.optJSONObject("args") ?: JSONObject()))
            }
        } else {
            val p = PRESETS[name]
            if (p != null) {
                title = p.title
                p.steps.forEach { steps.add(it.first to JSONObject(it.second)) }
            } else {
                val saved = SavedRoutines.get(ctx, name)
                    ?: return fail("'$name' नाम का रूटीन नहीं है। बने-बनाए: good_night, good_morning, focus, meeting, movie, reset। अपने सहेजे हुए देखने के लिए routine_list चलाइए।")
                title = "⭐ $name"
                for (k in 0 until saved.length()) {
                    val s = saved.optJSONObject(k) ?: continue
                    steps.add(s.optString("tool") to (s.optJSONObject("args") ?: JSONObject()))
                }
            }
        }
        return act(Risk.LOW, "रूटीन: $title (${steps.size} काम)") { runRoutine(ctx, character, title, steps) }
    }

    private suspend fun runRoutine(ctx: Context, character: String, title: String, steps: List<Pair<String, JSONObject>>): ToolResult {
        val ordered = steps.filter { it.first != "open_app" } + steps.filter { it.first == "open_app" }
        val lines = mutableListOf<String>()
        var okCount = 0
        for ((n, st) in ordered.withIndex()) {
            val call = ToolCall("rt${n + 1}", st.first, st.second, "low", false)
            if (st.first !in STEP_OK) {
                lines.add("✗ ${st.first}: रूटीन में नहीं चलता")
                continue
            }
            val p = Tools.plan(ctx, call, character)
            if (p.risk != Risk.LOW || Tools.needsConfirm(call)) {
                lines.add("✗ छोड़ा (पूछना पड़ता): ${p.description}")
                continue
            }
            val r = try {
                p.run()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                ToolResult(false, "${st.first} नहीं चला (${e.message ?: e.javaClass.simpleName})")
            }
            if (r.ok) okCount++
            lines.add((if (r.ok) "✓ " else "✗ ") + r.message)
        }
        return ToolResult(okCount > 0, title + "\n" + lines.joinToString("\n"))
    }
}
