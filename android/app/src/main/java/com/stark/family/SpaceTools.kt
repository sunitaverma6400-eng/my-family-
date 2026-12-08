package com.stark.family

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.time.Instant
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.abs

/**
 * M25: 21 tools about space, Earth, living things and aliens. Tools.plan() reaches this object after MoreTools and M24Tools.
 * Every one is LOW risk: nothing here touches other people or changes the phone.
 *
 * Offline (Cosmos.kt): planet_info, weight_on_planet, light_travel, moon_phase, dna_translate, body_facts,
 *                      drake_equation, habitable_zone, fermi_paradox
 * Online, free, no key:  iss_now (wheretheiss.at), earthquakes_now (USGS), solar_storm (NOAA SWPC),
 *                      air_quality + sun_times (Open-Meteo), species_info (Wikipedia + GBIF), nature_nearby (iNaturalist),
 *                      exoplanet_finder (NASA Exoplanet Archive), rocket_launches (Launch Library 2),
 *                      space_today + asteroid_watch (NASA, the shared DEMO_KEY, which has a small hourly limit)
 * Needs a place: sky_tonight (planet maths in Cosmos.kt, no internet once the place is known), air_quality, sun_times, nature_nearby.
 *                With no city given they use the phone's location; only coordinates rounded to ~1 km leave the phone, and only
 *                for the online ones (air_quality, sun_times, nature_nearby).
 */
object SpaceTools {
    private val NAMES = listOf(
        "space_today", "iss_now", "sky_tonight", "moon_phase", "planet_info", "weight_on_planet", "light_travel",
        "rocket_launches", "asteroid_watch", "earthquakes_now", "air_quality", "solar_storm", "sun_times",
        "species_info", "nature_nearby", "dna_translate", "body_facts", "drake_equation", "habitable_zone",
        "exoplanet_finder", "fermi_paradox",
    )

    val RISK: Map<String, Risk> = NAMES.associateWith { Risk.LOW }

    /** Online answers are English or raw numbers, so the character retells them in its own words. */
    val EXPLAIN: Set<String> = setOf(
        "space_today", "iss_now", "sky_tonight", "rocket_launches", "asteroid_watch", "earthquakes_now", "air_quality",
        "solar_storm", "species_info", "nature_nearby", "exoplanet_finder",
    )

    private fun out(o: Calculate.Out) = ToolResult(o.ok, o.text)

    private fun f(v: Double) = Calculate.fmt(v)

    fun plan(ctx: Context, c: ToolCall, character: String): ToolPlan? {
        val a = c.args
        return when (c.name) {
            "space_today" -> M24Tools.act(Risk.LOW, "आज की अंतरिक्ष-तस्वीर (NASA)") { online(ctx) { apod() } }
            "iss_now" -> M24Tools.act(Risk.LOW, "ISS अभी कहाँ है") { online(ctx) { iss() } }
            "sky_tonight" -> {
                val city = a.optString("city").trim()
                M24Tools.act(Risk.LOW, "आज रात का आसमान: " + city.ifBlank { "आपके यहाँ" }) { sky(ctx, city) }
            }
            "moon_phase" -> M24Tools.act(Risk.LOW, "चाँद की कला") { out(Cosmos.moon(System.currentTimeMillis())) }
            "planet_info" -> {
                val k = a.optString("planet", "earth")
                M24Tools.act(Risk.LOW, "ग्रह की जानकारी: $k") { out(Cosmos.planetInfo(k)) }
            }
            "weight_on_planet" -> {
                val kg = a.optInt("kg", 60)
                val k = a.optString("planet", "all")
                M24Tools.act(Risk.LOW, "$kg किग्रा का वज़न: $k") { out(Cosmos.weight(kg, k)) }
            }
            "light_travel" -> {
                val to = a.getString("to")
                M24Tools.act(Risk.LOW, "रोशनी का सफ़र: $to") { out(Cosmos.lightTravel(to, System.currentTimeMillis())) }
            }
            "rocket_launches" -> M24Tools.act(Risk.LOW, "आने वाले रॉकेट लॉन्च") { online(ctx) { launches() } }
            "asteroid_watch" -> M24Tools.act(Risk.LOW, "पास से गुज़रने वाले asteroid") { online(ctx) { asteroids() } }
            "earthquakes_now" -> {
                val m = a.optInt("min_mag", 4).coerceIn(2, 8)
                M24Tools.act(Risk.LOW, "पिछले 24 घंटे के भूकंप (M$m+)") { online(ctx) { quakes(m) } }
            }
            "air_quality" -> {
                val city = a.optString("city").trim()
                M24Tools.act(Risk.LOW, "हवा की गुणवत्ता: " + city.ifBlank { "आपके यहाँ" }) { online(ctx) { air(ctx, city) } }
            }
            "solar_storm" -> M24Tools.act(Risk.LOW, "सूरज के तूफ़ान (NOAA)") { online(ctx) { solarStorm() } }
            "sun_times" -> {
                val city = a.optString("city").trim()
                M24Tools.act(Risk.LOW, "सूर्योदय-सूर्यास्त: " + city.ifBlank { "आपके यहाँ" }) { online(ctx) { sunTimes(ctx, city) } }
            }
            "species_info" -> {
                val name = a.getString("name")
                val lang = a.optString("lang", "hi")
                M24Tools.act(Risk.LOW, "जीव की जानकारी: $name") { online(ctx) { species(name, lang) } }
            }
            "nature_nearby" -> {
                val city = a.optString("city").trim()
                val kind = a.optString("kind", "all")
                M24Tools.act(Risk.LOW, "आसपास के जीव-पौधे: " + city.ifBlank { "आपके यहाँ" }) { online(ctx) { nature(ctx, city, kind) } }
            }
            "dna_translate" -> {
                val seq = a.getString("seq")
                M24Tools.act(Risk.LOW, "DNA क्रम पढ़ना (${seq.length} बेस)") { out(Cosmos.dna(seq)) }
            }
            "body_facts" -> {
                val t = a.getString("topic")
                M24Tools.act(Risk.LOW, "शरीर के तथ्य: $t") { out(Cosmos.bodyFacts(t)) }
            }
            "drake_equation" -> {
                val preset = a.optString("preset", "moderate")
                val life = a.optInt("L", 0)
                M24Tools.act(Risk.LOW, "Drake समीकरण ($preset)") { out(Cosmos.drake(preset, life)) }
            }
            "habitable_zone" -> {
                val star = a.optString("star", "sun")
                M24Tools.act(Risk.LOW, "रहने-लायक दायरा: $star") { out(Cosmos.habitable(star)) }
            }
            "exoplanet_finder" -> {
                val kind = a.optString("kind", "earthlike")
                M24Tools.act(Risk.LOW, "Exoplanet खोज: $kind") { online(ctx) { exoplanets(kind) } }
            }
            "fermi_paradox" -> M24Tools.act(Risk.LOW, "Fermi विरोधाभास") { out(Cosmos.fermi()) }
            else -> null
        }
    }

    // ---------------- common ----------------

    /** Runs a network call off the main thread, and turns "no internet" / "service busy" into plain sentences. */
    private suspend fun online(ctx: Context, block: suspend () -> ToolResult): ToolResult {
        if (Net.state(ctx) == Net.State.NONE) return ToolResult(false, "इंटरनेट नहीं है, यह औज़ार नेट से चलता है।")
        return try {
            withContext(Dispatchers.IO) { block() }
        } catch (e: java.io.IOException) {
            val m = e.message ?: ""
            when {
                m.contains("429") -> ToolResult(false, "इस मुफ़्त सेवा की घंटे की सीमा अभी पूरी है, थोड़ी देर बाद कोशिश कीजिए।")
                m.contains("404") -> ToolResult(false, "सेवा में यह चीज़ नहीं मिली।")
                else -> ToolResult(false, "इंटरनेट या सर्वर से जवाब नहीं मिला।")
            }
        }
    }

    private fun clock(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, Locale("hi", "IN")).apply { timeZone = TimeZone.getDefault() }

    /** For dates sent to an API: UTC and plain Latin digits, whatever the phone's language. */
    private fun apiDate(pattern: String): SimpleDateFormat =
        SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }

    private fun num(o: JSONObject, k: String) = if (o.isNull(k)) "?" else f(o.optDouble(k))

    private fun short(s: String, n: Int) = if (s.length > n) s.take(n).trimEnd() + "…" else s

    private fun ago(ms: Long): String {
        val min = ((System.currentTimeMillis() - ms) / 60000L).coerceAtLeast(0L)
        return if (min < 60) "$min मिनट पहले" else "${min / 60} घंटे ${min % 60} मिनट पहले"
    }

    private fun latLon(lat: Double, lon: Double) =
        String.format(Locale.US, "%.2f°%s, %.2f°%s", abs(lat), if (lat >= 0) "उ." else "द.", abs(lon), if (lon >= 0) "पू." else "प.")

    // ---------------- NASA: picture of the day, asteroids ----------------

    private fun apod(): ToolResult {
        val j = M24Tools.getJson("https://api.nasa.gov/planetary/apod?api_key=DEMO_KEY")
        val ex = j.optString("explanation")
        val kind = if (j.optString("media_type") == "video") "वीडियो" else "तस्वीर"
        val lines = mutableListOf("🌌 ${j.optString("title")} (${j.optString("date")}), NASA की आज की $kind")
        if (ex.isNotBlank()) lines.add(short(ex, 700))
        lines.add("🔗 " + j.optString("url"))
        lines.add("© " + j.optString("copyright").trim().ifBlank { "NASA" })
        return ToolResult(true, lines.joinToString("\n"))
    }

    private fun asteroids(): ToolResult {
        val day = apiDate("yyyy-MM-dd")
        val from = day.format(Date())
        val to = day.format(Date(System.currentTimeMillis() + 2 * 86400000L))
        val j = M24Tools.getJson("https://api.nasa.gov/neo/rest/v1/feed?start_date=$from&end_date=$to&api_key=DEMO_KEY")
        class Rock(val name: String, val size: Double, val missKm: Double, val lunar: Double, val speed: Double, val whenTxt: String, val hazard: Boolean)
        val rocks = mutableListOf<Rock>()
        val days = j.optJSONObject("near_earth_objects") ?: JSONObject()
        for (k in days.keys()) {
            val arr = days.getJSONArray(k)
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val ap = o.optJSONArray("close_approach_data")?.optJSONObject(0) ?: continue
                rocks.add(
                    Rock(
                        o.optString("name").trim('(', ')', ' '),
                        o.optJSONObject("estimated_diameter")?.optJSONObject("meters")?.optDouble("estimated_diameter_max") ?: Double.NaN,
                        ap.optJSONObject("miss_distance")?.optString("kilometers")?.toDoubleOrNull() ?: Double.NaN,
                        ap.optJSONObject("miss_distance")?.optString("lunar")?.toDoubleOrNull() ?: Double.NaN,
                        ap.optJSONObject("relative_velocity")?.optString("kilometers_per_second")?.toDoubleOrNull() ?: Double.NaN,
                        ap.optString("close_approach_date_full"),
                        o.optBoolean("is_potentially_hazardous_asteroid"),
                    ),
                )
            }
        }
        if (rocks.isEmpty()) return ToolResult(true, "☄️ अगले 3 दिनों में NASA की सूची में कोई asteroid नहीं है।")
        val near = rocks.filter { !it.missKm.isNaN() }.sortedBy { it.missKm }.take(5)
        val lines = mutableListOf("☄️ अगले 3 दिन में ${rocks.size} asteroid धरती के पास से निकलेंगे। सबसे पास वाले ${near.size}:")
        for (r in near) {
            val size = if (r.size.isNaN()) "आकार ?" else "करीब ${Math.round(r.size)} मीटर चौड़ा"
            val dist = "${Cosmos.hindiNum(r.missKm)} km दूर" + if (r.lunar.isNaN()) "" else " (चाँद की दूरी का ${f(r.lunar)}×)"
            val sp = if (r.speed.isNaN()) "" else ", ${f(r.speed)} km/s"
            lines.add("• ${r.name}: $size, $dist$sp, ${r.whenTxt}" + if (r.hazard) " ⚠ 'संभावित ख़तरनाक' श्रेणी" else "")
        }
        lines.add("(ये गुज़र जाने वाली उड़ानें हैं, टक्कर की चेतावनी नहीं। 'संभावित ख़तरनाक' का मतलब सिर्फ़ बड़ा आकार और धरती की कक्षा के क़रीब रास्ता है।)")
        return ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- ISS, launches ----------------

    private fun iss(): ToolResult {
        val j = M24Tools.getJson("https://api.wheretheiss.at/v1/satellites/25544")
        val lat = j.getDouble("latitude")
        val lon = j.getDouble("longitude")
        val vis = when (j.optString("visibility")) {
            "daylight" -> "धूप में"
            "eclipsed" -> "धरती की छाया में"
            "visible" -> "ज़मीन से दिखने लायक रोशनी में"
            else -> ""
        }
        val lines = mutableListOf<String>()
        lines.add("🛰 ISS अभी: ${latLon(lat, lon)}" + if (vis.isNotEmpty()) " ($vis)" else "")
        lines.add("ऊँचाई ~${Math.round(j.getDouble("altitude"))} km, रफ़्तार ~${String.format(Locale.US, "%,d", Math.round(j.getDouble("velocity")))} km/h")
        lines.add("एक चक्कर करीब 92 मिनट में; यानी रोज़ ~16 बार सूर्योदय और सूर्यास्त।")
        lines.add("🗺 नक़्शा: https://www.google.com/maps/@${String.format(Locale.US, "%.3f,%.3f", lat, lon)},4z")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private fun launches(): ToolResult {
        val j = M24Tools.getJson("https://ll.thespacedevs.com/2.3.0/launches/upcoming/?limit=5&mode=normal")
        val arr = j.optJSONArray("results") ?: return ToolResult(false, "लॉन्च की सूची नहीं मिली।")
        if (arr.length() == 0) return ToolResult(true, "🚀 अभी कोई आने वाला लॉन्च सूची में नहीं है।")
        val df = clock("EEE d MMM, HH:mm")
        val lines = mutableListOf("🚀 आने वाले रॉकेट लॉन्च (समय आपके फ़ोन के हिसाब से, बदल सकता है):")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val net = try { df.format(Date.from(Instant.parse(o.optString("net")))) } catch (e: Exception) { o.optString("net") }
            val who = o.optJSONObject("launch_service_provider")?.optString("name").orEmpty()
            val place = o.optJSONObject("pad")?.optJSONObject("location")?.optString("name").orEmpty()
            val st = o.optJSONObject("status")?.optString("abbrev").orEmpty()
            lines.add("• ${short(o.optString("name"), 70)}\n   $net" + (if (who.isNotEmpty()) " | $who" else "") + (if (place.isNotEmpty()) " | $place" else "") + (if (st.isNotEmpty()) " | $st" else ""))
        }
        lines.add("(Go = तैयार, TBD/TBC = तारीख़ पक्की नहीं)")
        return ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- Earth ----------------

    private fun quakes(minMag: Int): ToolResult {
        val st = apiDate("yyyy-MM-dd'T'HH:mm:ss").format(Date(System.currentTimeMillis() - 86400000L))
        val base = "https://earthquake.usgs.gov/fdsnws/event/1"
        val total = try { M24Tools.getJson("$base/count?format=geojson&starttime=$st&minmagnitude=$minMag").optInt("count", -1) } catch (e: Exception) { -1 }
        val j = M24Tools.getJson("$base/query?format=geojson&starttime=$st&minmagnitude=$minMag&orderby=magnitude&limit=6")
        val arr = j.optJSONArray("features") ?: return ToolResult(false, "भूकंप की सूची नहीं मिली।")
        if (arr.length() == 0) return ToolResult(true, "🌍 पिछले 24 घंटे में दुनिया में M$minMag या उससे बड़ा कोई भूकंप दर्ज नहीं हुआ।")
        val head = if (total >= 0) "🌍 पिछले 24 घंटे में दुनिया भर में M$minMag+ के $total भूकंप। सबसे बड़े:" else "🌍 पिछले 24 घंटे के सबसे बड़े भूकंप (M$minMag+):"
        val lines = mutableListOf(head)
        for (i in 0 until arr.length()) {
            val p = arr.getJSONObject(i).getJSONObject("properties")
            lines.add("• M${String.format(Locale.US, "%.1f", p.optDouble("mag"))}: ${p.optString("place")} (${ago(p.optLong("time"))})")
        }
        lines.add("(स्रोत USGS; शुरुआती आँकड़े बाद में थोड़े बदल सकते हैं)")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private suspend fun air(ctx: Context, city: String): ToolResult {
        val (place, why) = M24Tools.resolvePlace(ctx, city)
        if (place == null) return ToolResult(false, why ?: "जगह नहीं मिली।")
        val url = "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=${String.format(Locale.US, "%.2f", place.lat)}" +
            "&longitude=${String.format(Locale.US, "%.2f", place.lon)}&current=us_aqi,pm2_5,pm10,ozone,nitrogen_dioxide&timezone=auto"
        val cur = M24Tools.getJson(url).optJSONObject("current") ?: return ToolResult(false, "हवा का आँकड़ा नहीं मिला।")
        if (cur.isNull("us_aqi")) return ToolResult(false, "इस जगह का AQI अभी उपलब्ध नहीं है।")
        val aqi = cur.getInt("us_aqi")
        val (cat, tip) = when {
            aqi <= 50 -> "अच्छी" to "बाहर निकलने में कोई दिक़्क़त नहीं।"
            aqi <= 100 -> "ठीक-ठाक" to "बहुत संवेदनशील लोग लंबी मेहनत बाहर कम करें।"
            aqi <= 150 -> "संवेदनशील लोगों के लिए ख़राब" to "दमा/दिल के मरीज़, बच्चे और बुज़ुर्ग बाहर कम रहें।"
            aqi <= 200 -> "ख़राब" to "लंबी कसरत बाहर टालिए; बाहर जाना हो तो N95 मास्क पहनिए।"
            aqi <= 300 -> "बहुत ख़राब" to "बाहर की कसरत बंद, खिड़कियाँ बंद, N95 मास्क; घर में प्यूरीफ़ायर हो तो चलाइए।"
            else -> "ख़तरनाक" to "जितना हो सके घर के अंदर रहिए; बाहर जाना ही पड़े तो N95।"
        }
        val lines = mutableListOf("🌫 ${place.label}: AQI $aqi, $cat")
        lines.add("PM2.5: ${num(cur, "pm2_5")} µg/m³ (WHO की 24-घंटे सीमा 15), PM10: ${num(cur, "pm10")} µg/m³ (सीमा 45)")
        if (!cur.isNull("ozone")) lines.add("ओज़ोन: ${num(cur, "ozone")}, NO₂: ${num(cur, "nitrogen_dioxide")} µg/m³")
        lines.add(tip)
        lines.add("(यह US AQI पैमाना है और satellite-मॉडल का अंदाज़ा; भारत का NAQI और असली स्टेशन के आँकड़े कुछ अलग हो सकते हैं)")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private fun scaleText(o: JSONObject?, letter: String): String {
        val s = o?.optJSONObject(letter)?.optString("Scale").orEmpty()
        return if (s.isBlank()) "—" else "$letter$s"
    }

    private fun solarStorm(): ToolResult {
        val scales = try { M24Tools.getJson("https://services.swpc.noaa.gov/products/noaa-scales.json").optJSONObject("0") } catch (e: Exception) { null }
        var kp = Double.NaN
        try {
            val arr = M24Tools.getArray("https://services.swpc.noaa.gov/products/noaa-planetary-k-index.json")
            var i = arr.length() - 1
            while (i >= 0 && kp.isNaN()) {
                val row = arr.opt(i)
                if (row is org.json.JSONArray && row.length() > 1) kp = row.optString(1).toDoubleOrNull() ?: Double.NaN
                else if (row is JSONObject) kp = row.optString("Kp").toDoubleOrNull() ?: row.optString("kp_index").toDoubleOrNull() ?: Double.NaN
                i--
            }
        } catch (e: Exception) {
            // the scales alone are still useful
        }
        if (kp.isNaN() && scales == null) return ToolResult(false, "NOAA से आँकड़े नहीं मिले।")
        val lines = mutableListOf("☀️ सूरज के तूफ़ान और धरती का चुंबकीय क्षेत्र (NOAA, अभी)")
        if (!kp.isNaN()) {
            val mood = when {
                kp < 4 -> "शांत"
                kp < 5 -> "थोड़ा सक्रिय"
                kp < 6 -> "G1: मामूली भू-चुंबकीय तूफ़ान"
                kp < 7 -> "G2: मध्यम तूफ़ान"
                kp < 8 -> "G3: तेज़ तूफ़ान"
                kp < 9 -> "G4: गंभीर तूफ़ान"
                else -> "G5: अत्यंत गंभीर तूफ़ान"
            }
            lines.add("Kp सूचकांक: ${f(kp)} (0–9 में; 5 से ऊपर = तूफ़ान): $mood")
        }
        if (scales != null) lines.add("पैमाने: भू-चुंबकीय ${scaleText(scales, "G")}, सौर विकिरण ${scaleText(scales, "S")}, रेडियो ब्लैकआउट ${scaleText(scales, "R")} (0 = कुछ नहीं, 5 = सबसे गंभीर)")
        lines.add("ऑरोरा आम तौर पर ऊँचे अक्षांशों पर दिखता है; भारत जैसे इलाक़ों में सिर्फ़ G5 जैसे दुर्लभ तूफ़ान में (मई 2024 में लद्दाख के हानले से दिखा था)।")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private suspend fun sunTimes(ctx: Context, city: String): ToolResult {
        val (place, why) = M24Tools.resolvePlace(ctx, city)
        if (place == null) return ToolResult(false, why ?: "जगह नहीं मिली।")
        val url = "https://api.open-meteo.com/v1/forecast?latitude=${String.format(Locale.US, "%.2f", place.lat)}" +
            "&longitude=${String.format(Locale.US, "%.2f", place.lon)}&daily=sunrise,sunset,daylight_duration&timezone=auto&forecast_days=2"
        val d = M24Tools.getJson(url).optJSONObject("daily") ?: return ToolResult(false, "समय नहीं मिला।")
        fun hm(arr: String, i: Int) = d.getJSONArray(arr).getString(i).substringAfter('T')
        val len0 = d.getJSONArray("daylight_duration").getDouble(0)
        val len1 = d.getJSONArray("daylight_duration").getDouble(1)
        val diffMin = Math.round((len1 - len0) / 60.0)
        val h = (len0 / 3600).toInt()
        val m = ((len0 % 3600) / 60).toInt()
        val trend = when {
            diffMin > 0 -> "कल दिन आज से करीब $diffMin मिनट बड़ा होगा"
            diffMin < 0 -> "कल दिन आज से करीब ${-diffMin} मिनट छोटा होगा"
            else -> "कल दिन आज जितना ही रहेगा"
        }
        val lines = listOf(
            "🌅 ${place.label}: सूर्योदय ${hm("sunrise", 0)}, 🌇 सूर्यास्त ${hm("sunset", 0)}",
            "दिन की लंबाई: $h घंटे $m मिनट; $trend।",
            "कल: सूर्योदय ${hm("sunrise", 1)}, सूर्यास्त ${hm("sunset", 1)}",
        )
        return ToolResult(true, lines.joinToString("\n"))
    }

    // ---------------- sky tonight (planet maths is offline) ----------------

    private suspend fun sky(ctx: Context, city: String): ToolResult {
        val (place, why) = M24Tools.resolvePlace(ctx, city)
        if (place == null) return ToolResult(false, why ?: "जगह नहीं मिली।")
        val now = System.currentTimeMillis()
        val night = Cosmos.sunAltitude(place.lat, place.lon, now) < -6.0
        val ms: Long
        val whenText: String
        if (night) {
            ms = now
            whenText = "अभी"
        } else {
            val cal = Calendar.getInstance().apply { set(Calendar.HOUR_OF_DAY, 21); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
            if (cal.timeInMillis < now) cal.add(Calendar.DAY_OF_YEAR, 1)
            ms = cal.timeInMillis
            whenText = "रात 9 बजे (आपके फ़ोन की घड़ी के हिसाब से)"
        }
        return out(Cosmos.skyReport(place.label, place.lat, place.lon, ms, whenText))
    }

    // ---------------- living things ----------------

    private fun wiki(lang: String, name: String): JSONObject? {
        return try {
            val s = M24Tools.getJson("https://$lang.wikipedia.org/w/rest.php/v1/search/title?q=${Uri.encode(name)}&limit=1")
            val key = s.optJSONArray("pages")?.optJSONObject(0)?.optString("key").orEmpty()
            if (key.isBlank()) return null
            val j = M24Tools.getJson("https://$lang.wikipedia.org/api/rest_v1/page/summary/${Uri.encode(key)}")
            if (j.optString("type") == "disambiguation" || j.optString("extract").isBlank()) null else j
        } catch (e: java.io.IOException) {
            null
        }
    }

    private fun species(name: String, lang: String): ToolResult {
        var usedLang = lang
        var page = wiki(lang, name)
        if (page == null && lang != "en") {
            page = wiki("en", name)
            usedLang = "en"
        }
        if (page == null) return ToolResult(false, "'$name' के बारे में जानकारी नहीं मिली। कोई और नाम (या अंग्रेज़ी नाम) आज़माइए।")
        val lines = mutableListOf<String>()
        val desc = page.optString("description")
        lines.add("🌿 ${page.optString("title")}" + if (desc.isNotBlank()) " ($desc)" else "")
        lines.add(short(page.optString("extract"), 650))
        val q = if (name.all { it.code < 128 }) name else if (usedLang == "en") page.optString("title") else ""
        if (q.isNotBlank()) {
            try {
                val g = M24Tools.getJson(
                    "https://api.gbif.org/v1/species/search?q=${Uri.encode(q)}&rank=SPECIES&status=ACCEPTED" +
                        "&datasetKey=d7dddbf4-2cf0-4f39-9b2a-bb099caae36c&limit=1",
                ).optJSONArray("results")?.optJSONObject(0)
                if (g != null) {
                    val chain = listOf("kingdom", "phylum", "class", "order", "family").map { g.optString(it) }.filter { it.isNotBlank() }
                    lines.add("🔬 वैज्ञानिक नाम: ${g.optString("canonicalName")}; वर्गीकरण: ${chain.joinToString(" › ")}")
                    lines.add("(वैज्ञानिक मिलान अंदाज़न है; ग़लत लगे तो वैज्ञानिक नाम लिखकर पूछिए)")
                }
            } catch (e: Exception) {
                // the Wikipedia part is enough
            }
        }
        val link = page.optJSONObject("content_urls")?.optJSONObject("desktop")?.optString("page").orEmpty()
        if (link.isNotBlank()) lines.add("🔗 $link")
        return ToolResult(true, lines.joinToString("\n"))
    }

    private val ICONIC_HI = mapOf(
        "Aves" to "पक्षी", "Plantae" to "पौधा", "Insecta" to "कीट", "Mammalia" to "स्तनधारी", "Reptilia" to "रेंगने वाला",
        "Amphibia" to "उभयचर", "Fungi" to "कवक", "Arachnida" to "मकड़ी-वर्ग", "Mollusca" to "घोंघा-वर्ग", "Actinopterygii" to "मछली",
    )

    private suspend fun nature(ctx: Context, city: String, kind: String): ToolResult {
        val (place, why) = M24Tools.resolvePlace(ctx, city)
        if (place == null) return ToolResult(false, why ?: "जगह नहीं मिली।")
        val taxa = when (kind) {
            "birds" -> "Aves"
            "plants" -> "Plantae"
            "insects" -> "Insecta"
            "mammals" -> "Mammalia"
            "reptiles" -> "Reptilia"
            "fungi" -> "Fungi"
            else -> ""
        }
        val url = "https://api.inaturalist.org/v1/observations?lat=${String.format(Locale.US, "%.2f", place.lat)}" +
            "&lng=${String.format(Locale.US, "%.2f", place.lon)}&radius=10&per_page=40&order_by=observed_on&order=desc" +
            "&quality_grade=research&locale=hi" + if (taxa.isNotEmpty()) "&iconic_taxa=$taxa" else ""
        val arr = M24Tools.getJson(url).optJSONArray("results") ?: return ToolResult(false, "सूची नहीं मिली।")
        val seen = LinkedHashMap<String, String>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val t = o.optJSONObject("taxon") ?: continue
            val sci = t.optString("name")
            if (sci.isBlank() || seen.containsKey(sci)) continue
            val common = t.optString("preferred_common_name").trim()
            val grp = ICONIC_HI[t.optString("iconic_taxon_name")] ?: t.optString("iconic_taxon_name")
            seen[sci] = "• " + (if (common.isNotEmpty()) "$common ($sci)" else sci) + (if (grp.isNotBlank()) " — $grp" else "") +
                (o.optString("observed_on").let { if (it.isNotBlank()) ", $it" else "" })
            if (seen.size >= 10) break
        }
        if (seen.isEmpty()) return ToolResult(true, "🌿 ${place.label} के 10 km में हाल की कोई जाँची हुई टिप्पणी नहीं मिली।")
        return ToolResult(true, "🌿 ${place.label} के 10 km में हाल में देखे गए (iNaturalist के जाँचे हुए रिकॉर्ड):\n" + seen.values.joinToString("\n"))
    }

    // ---------------- exoplanets ----------------

    private fun exoplanets(kind: String): ToolResult {
        val cols = "pl_name,hostname,pl_rade,pl_eqt,pl_orbper,sy_dist,disc_year,discoverymethod"
        val (cond, order, title) = when (kind) {
            "nearest" -> Triple("sy_dist is not null", "sy_dist asc", "धरती के सबसे पास के exoplanet")
            "biggest" -> Triple("pl_rade is not null", "pl_rade desc", "सबसे बड़े (त्रिज्या में) exoplanet")
            "recent" -> Triple("disc_year is not null", "disc_year desc, pl_name", "सबसे नए खोजे गए exoplanet")
            else -> Triple("pl_rade between 0.8 and 1.6 and pl_eqt between 200 and 320 and sy_dist is not null", "sy_dist asc",
                "धरती जैसे आकार और गर्मी वाले, सबसे पास के exoplanet")
        }
        val q = "select top 5 $cols from pscomppars where $cond order by $order"
        val arr = M24Tools.getArray("https://exoplanetarchive.ipac.caltech.edu/TAP/sync?query=${Uri.encode(q)}&format=json")
        if (arr.length() == 0) return ToolResult(true, "इस शर्त का कोई exoplanet नहीं मिला।")
        val lines = mutableListOf("🪐 $title (NASA Exoplanet Archive):")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val parts = mutableListOf<String>()
            if (!o.isNull("pl_rade")) parts.add("धरती से ${f(o.getDouble("pl_rade"))}× चौड़ा")
            if (!o.isNull("sy_dist")) parts.add("${Cosmos.hindiNum(o.getDouble("sy_dist") * 3.26156)} प्रकाश-वर्ष दूर")
            if (!o.isNull("pl_eqt")) parts.add("तापमान ~${Math.round(o.getDouble("pl_eqt") - 273.15)} °C")
            if (!o.isNull("pl_orbper")) parts.add("साल ${f(o.getDouble("pl_orbper"))} दिन का")
            val found = (if (!o.isNull("disc_year")) "खोज ${o.optInt("disc_year")}" else "") +
                (if (o.optString("discoverymethod").isNotBlank()) " (${o.optString("discoverymethod")})" else "")
            lines.add("• ${o.optString("pl_name")} (तारा ${o.optString("hostname")}): " + parts.joinToString(", ") + if (found.isNotBlank()) "; $found" else "")
        }
        if (kind == "earthlike") lines.add("(तापमान तारे की रोशनी से निकला अंदाज़ा है, वायुमंडल गिना नहीं गया। 'धरती जैसा' का मतलब सिर्फ़ आकार और गर्मी का मेल है; रहने-लायक होना इससे पक्का नहीं होता।)")
        return ToolResult(true, lines.joinToString("\n"))
    }
}
