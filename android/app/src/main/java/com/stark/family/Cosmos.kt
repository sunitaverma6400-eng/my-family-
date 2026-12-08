package com.stark.family

import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.acos
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * M25: everything in the space / biology / alien tools that needs no internet. Pure Kotlin (no Android classes),
 * so tools/offline_check/cosmos25_check.py can run the very same numbers and formulas on any computer.
 *
 * planet_info, weight_on_planet, light_travel, moon_phase, dna_translate, drake_equation, habitable_zone,
 * body_facts, fermi_paradox, and the maths behind sky_tonight (Paul Schlyter's low-precision planet positions:
 * good to about 1 degree, which is plenty for "is it up, and where").
 */
object Cosmos {
    private const val G0 = 9.80665
    private const val AU_KM = 149597870.7
    private const val C_KMS = 299792.458
    private const val LY_KM = 9.4607304725808e12
    private const val SYNODIC = 29.530588853
    private const val NEW_MOON_JD = 2451550.1 // 2000-01-06 18:14 UT

    private fun f(v: Double) = Calculate.fmt(v)

    // ---------------- number words ----------------

    fun hindiNum(x: Double): String {
        val a = abs(x)
        return when {
            a >= 1e11 -> f(x / 1e11) + " खरब"
            a >= 1e9 -> f(x / 1e9) + " अरब"
            a >= 1e7 -> f(x / 1e7) + " करोड़"
            a >= 1e5 -> f(x / 1e5) + " लाख"
            a >= 1000 -> String.format(Locale.US, "%,d", Math.round(x))
            else -> f(x)
        }
    }

    /** seconds -> "8.3 मिनट" style text */
    fun span(sec: Double): String {
        val day = 86400.0
        val year = 365.25 * day
        return when {
            sec < 60 -> String.format(Locale.US, "%.2f सेकंड", sec)
            sec < 3600 -> "${(sec / 60).toInt()} मिनट ${(sec % 60).roundToInt()} सेकंड"
            sec < day -> "${(sec / 3600).toInt()} घंटे ${((sec % 3600) / 60).roundToInt()} मिनट"
            sec < year -> String.format(Locale.US, "%.1f दिन", sec / day)
            else -> hindiNum(sec / year) + " साल"
        }
    }

    // ---------------- planets and bodies ----------------

    class Body(
        val key: String, val hi: String, val en: String, val emoji: String,
        val diameterKm: Double, val massEarth: Double, val g: Double,
        val day: String, val year: String, val dist: String, val temp: String, val moons: String, val fact: String,
    )

    val BODIES: List<Body> = listOf(
        Body("sun", "सूरज", "Sun", "☀️", 1391400.0, 333000.0, 274.0,
            "भूमध्य रेखा पर ~25 दिन, ध्रुवों पर ~35 दिन", "आकाशगंगा का एक चक्कर ~22–25 करोड़ साल",
            "धरती से 14.96 करोड़ km (1 AU)", "सतह ~5,500 °C, केंद्र ~1.5 करोड़ °C", "—",
            "सौर मंडल के कुल द्रव्यमान का करीब 99.86% अकेला सूरज है; इसमें 13 लाख से ज़्यादा धरतियाँ समा जाएँ।"),
        Body("mercury", "बुध", "Mercury", "☿", 4879.0, 0.0553, 3.70,
            "58.6 धरती-दिन में एक चक्कर (सूरज के हिसाब से एक दिन-रात 176 धरती-दिन का)", "88 धरती-दिन",
            "सूरज से 5.79 करोड़ km (0.39 AU)", "−180 से 430 °C", "0",
            "सबसे छोटा ग्रह और सूरज के सबसे पास; वहाँ एक साल एक दिन-रात से भी छोटा लगता है।"),
        Body("venus", "शुक्र", "Venus", "♀️", 12104.0, 0.815, 8.87,
            "243 धरती-दिन (उलटी दिशा में घूमता है)", "225 धरती-दिन",
            "सूरज से 10.82 करोड़ km (0.72 AU)", "~465 °C (सबसे गरम ग्रह)", "0",
            "वहाँ एक दिन उसके साल से लंबा है, और सतह पर हवा का दबाव धरती से करीब 92 गुना।"),
        Body("earth", "धरती", "Earth", "🌍", 12742.0, 1.0, G0,
            "23 घंटे 56 मिनट", "365.25 दिन",
            "सूरज से 14.96 करोड़ km (1 AU)", "औसत ~15 °C", "1 (चाँद)",
            "अभी तक जीवन वाली अकेली जानी हुई दुनिया; सतह का करीब 71% हिस्सा पानी है।"),
        Body("moon", "चाँद", "Moon", "🌙", 3474.0, 0.0123, 1.62,
            "27.3 धरती-दिन (हमेशा एक ही चेहरा हमारी तरफ़)", "धरती की परिक्रमा 27.3 दिन; चंद्र मास 29.5 दिन",
            "धरती से औसत 3,84,400 km", "−170 से 120 °C", "—",
            "हर साल करीब 3.8 cm धरती से दूर जा रहा है।"),
        Body("mars", "मंगल", "Mars", "♂️", 6779.0, 0.107, 3.71,
            "24 घंटे 37 मिनट", "687 धरती-दिन (करीब 1.9 साल)",
            "सूरज से 22.79 करोड़ km (1.52 AU)", "औसत ~−60 °C (−125 से 20 °C)", "2 (फ़ोबोस, डीमोस)",
            "Olympus Mons सौर मंडल का सबसे ऊँचा ज्वालामुखी है (~22 km, Everest का ढाई गुना)।"),
        Body("jupiter", "बृहस्पति (गुरु)", "Jupiter", "♃", 139820.0, 317.8, 24.79,
            "9 घंटे 56 मिनट", "11.9 धरती-साल",
            "सूरज से 77.85 करोड़ km (5.2 AU)", "बादलों की परत पर ~−110 °C", "95 से ज़्यादा",
            "बाक़ी सारे ग्रहों को मिलाकर भी उससे ढाई गुना भारी; Great Red Spot सैकड़ों साल पुराना तूफ़ान है।"),
        Body("saturn", "शनि", "Saturn", "♄", 116460.0, 95.2, 10.44,
            "10 घंटे 33 मिनट", "29.5 साल",
            "सूरज से 143.4 करोड़ km (9.6 AU)", "बादलों की परत पर ~−140 °C", "270 से ज़्यादा",
            "इसका घनत्व पानी से कम है, यानी कोई इतना बड़ा तालाब हो तो वह तैरेगा। छल्ले चौड़े हैं पर बहुत पतले।"),
        Body("uranus", "अरुण (Uranus)", "Uranus", "⛢", 50724.0, 14.5, 8.69,
            "17 घंटे 14 मिनट (उलटी दिशा)", "84 साल",
            "सूरज से 287.1 करोड़ km (19.2 AU)", "~−195 °C", "29",
            "लगभग पूरा लेटकर (98° झुका) घूमता है, इसलिए हर ध्रुव पर 42 साल दिन और 42 साल रात।"),
        Body("neptune", "वरुण (Neptune)", "Neptune", "♆", 49244.0, 17.1, 11.15,
            "16 घंटे 6 मिनट", "165 साल",
            "सूरज से 449.5 करोड़ km (30.1 AU)", "~−200 °C", "16",
            "यहाँ ~2,000 km/h तक की हवाएँ चलती हैं, सौर मंडल की सबसे तेज़।"),
        Body("pluto", "यम (Pluto)", "Pluto", "🪨", 2377.0, 0.0022, 0.62,
            "6.4 धरती-दिन", "248 साल",
            "सूरज से औसत 590 करोड़ km (39.5 AU)", "~−230 °C", "5 (सबसे बड़ा शैरन)",
            "2006 से बौना ग्रह (dwarf planet); New Horizons 2015 में वहाँ पहुँचा और दिल जैसा बर्फ़ीला इलाक़ा दिखा।"),
    )

    fun body(key: String): Body? = BODIES.firstOrNull { it.key == key }

    fun planetInfo(key: String): Calculate.Out {
        val b = body(key) ?: return Calculate.Out(false, "'$key' नाम का ग्रह नहीं मिला।")
        val lines = mutableListOf<String>()
        lines.add("${b.emoji} ${b.hi} (${b.en})")
        lines.add("• व्यास: ${String.format(Locale.US, "%,d", Math.round(b.diameterKm))} km (धरती का ${f(b.diameterKm / 12742.0)}×)")
        lines.add("• द्रव्यमान: ${f(b.massEarth)}× धरती")
        lines.add("• गुरुत्व: ${f(b.g)} m/s² (वहाँ आपका वज़न धरती का ${(b.g / G0 * 100).roundToInt()}% रह जाए)")
        lines.add("• दिन: ${b.day}")
        lines.add("• साल: ${b.year}")
        lines.add("• दूरी: ${b.dist}")
        lines.add("• तापमान: ${b.temp}")
        lines.add("• चाँद: ${b.moons}")
        lines.add("💡 ${b.fact}")
        if (key in setOf("jupiter", "saturn", "uranus", "neptune")) lines.add("(चाँदों की गिनती नई खोजों से बढ़ती रहती है)")
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    fun weight(kg: Int, key: String): Calculate.Out {
        val note = "द्रव्यमान वही रहता है, सिर्फ़ वज़न (गुरुत्व का खिंचाव) बदलता है।"
        if (key == "all") {
            val rows = BODIES.filter { it.key != "earth" }.map { "• ${it.hi}: ${f(kg * it.g / G0)} किग्रा" }
            return Calculate.Out(true, "⚖️ धरती पर $kg किग्रा वाले का वज़न:\n" + rows.joinToString("\n") + "\n" + note)
        }
        val b = body(key) ?: return Calculate.Out(false, "'$key' नाम का ग्रह नहीं मिला।")
        val w = kg * b.g / G0
        return Calculate.Out(true, "⚖️ धरती पर $kg किग्रा हैं तो ${b.hi} पर करीब ${f(w)} किग्रा जैसा लगेगा (गुरुत्व ${f(b.g)} m/s²)।\n$note")
    }

    // ---------------- light travel ----------------

    private val VOYAGER_T0_MS: Long = java.util.GregorianCalendar(TimeZone.getTimeZone("UTC")).apply {
        clear(); set(2026, 10, 15)
    }.timeInMillis // 2026-11-15, when Voyager 1 is expected to be one light-day (173.1 AU) out

    /** Voyager 1's distance in AU, extrapolated at ~3.58 AU/year from one light-day on 2026-11-15. Approximate. */
    fun voyagerAu(nowMs: Long): Double = 173.1 + 3.58 * (nowMs - VOYAGER_T0_MS) / (365.25 * 86400000.0)

    fun lightTravel(to: String, nowMs: Long): Calculate.Out {
        val names = mapOf(
            "moon" to "चाँद", "sun" to "सूरज", "mars" to "मंगल (औसत दूरी)", "jupiter" to "बृहस्पति (औसत दूरी)",
            "saturn" to "शनि (औसत दूरी)", "neptune" to "वरुण (औसत दूरी)", "pluto" to "प्लूटो (औसत दूरी)",
            "voyager1" to "Voyager 1 (अभी की जगह, अंदाज़न)", "proxima" to "Proxima Centauri (सबसे पास का तारा)",
            "sirius" to "Sirius (सबसे चमकीला तारा)", "galaxy_center" to "आकाशगंगा का केंद्र", "andromeda" to "Andromeda आकाशगंगा",
        )
        val name = names[to] ?: return Calculate.Out(false, "'$to' मेरी सूची में नहीं है।")
        val lyMap = mapOf("proxima" to 4.2465, "sirius" to 8.611, "galaxy_center" to 26670.0, "andromeda" to 2537000.0)
        val kmMap = mapOf(
            "moon" to 384400.0, "sun" to AU_KM, "mars" to 225e6, "jupiter" to 778e6, "saturn" to 1434e6,
            "neptune" to 4495e6, "pluto" to 5906e6,
        )
        val lines = mutableListOf<String>()
        val ly = lyMap[to]
        if (ly != null) {
            lines.add("💡 धरती से $name तक रोशनी: ${hindiNum(ly)} साल")
            lines.add("🚀 Voyager की रफ़्तार (17 km/s) से: ${hindiNum(ly * C_KMS / 17.0)} साल")
            lines.add("मतलब आज जो रोशनी आप देख रहे हैं वह ${hindiNum(ly)} साल पहले चली थी।")
            return Calculate.Out(true, lines.joinToString("\n"))
        }
        val km = if (to == "voyager1") voyagerAu(nowMs) * AU_KM else kmMap.getValue(to)
        lines.add("💡 धरती से $name तक रोशनी: ${span(km / C_KMS)}")
        lines.add("📏 दूरी: ${hindiNum(km)} km")
        lines.add("✈️ हवाई जहाज़ (900 km/h) से: ${span(km / 900.0 * 3600.0)}")
        if (to == "voyager1") lines.add("📡 मतलब वहाँ भेजा सिग्नल करीब ${f(km / C_KMS / 3600.0)} घंटे में पहुँचता है; जवाब उतना ही और।")
        else lines.add("🚀 Voyager की रफ़्तार (17 km/s) से: ${span(km / 17.0)}")
        if (to in setOf("mars", "jupiter", "saturn", "neptune", "pluto")) lines.add("(ग्रह की दूरी धरती से हर समय बदलती है; यह औसत है)")
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    // ---------------- moon phase (mean phase: good to about a day) ----------------

    fun jd(ms: Long): Double = ms / 86400000.0 + 2440587.5

    fun moonAge(ms: Long): Double {
        val a = (jd(ms) - NEW_MOON_JD) % SYNODIC
        return if (a < 0) a + SYNODIC else a
    }

    fun moon(ms: Long): Calculate.Out {
        val age = moonAge(ms)
        val illum = (1 - cos(2 * PI * age / SYNODIC)) / 2 * 100
        val name = when {
            age < 1.84566 -> "🌑 नया चाँद (अमावस्या के आसपास)"
            age < 5.53699 -> "🌒 बढ़ता पतला चाँद (शुक्ल पक्ष)"
            age < 9.22831 -> "🌓 बढ़ता आधा चाँद (शुक्ल पक्ष)"
            age < 12.91963 -> "🌔 बढ़ता गोल-सा चाँद (शुक्ल पक्ष)"
            age < 16.61096 -> "🌕 पूर्णिमा के आसपास"
            age < 20.30228 -> "🌖 घटता गोल-सा चाँद (कृष्ण पक्ष)"
            age < 23.99361 -> "🌗 घटता आधा चाँद (कृष्ण पक्ष)"
            age < 27.68493 -> "🌘 घटता पतला चाँद (कृष्ण पक्ष)"
            else -> "🌑 नया चाँद (अमावस्या के आसपास)"
        }
        val half = SYNODIC / 2
        val toFull = if (age < half) half - age else SYNODIC - age + half
        val toNew = SYNODIC - age
        val df = SimpleDateFormat("EEE d MMM", Locale("hi", "IN")).apply { timeZone = TimeZone.getDefault() }
        fun on(days: Double) = df.format(java.util.Date(ms + (days * 86400000.0).toLong()))
        val elong = age / SYNODIC * 360.0
        val t = floor(elong / 12.0).toInt().coerceIn(0, 29)
        val tithi = when {
            t == 14 -> "पूर्णिमा"
            t == 29 -> "अमावस्या"
            t < 14 -> "शुक्ल पक्ष, " + TITHI[t]
            else -> "कृष्ण पक्ष, " + TITHI[t - 15]
        }
        val lines = listOf(
            name,
            "रोशन हिस्सा: ~${illum.roundToInt()}%, चाँद की उम्र: ${f(age)} दिन",
            "अगली पूर्णिमा: ${on(toFull)} (करीब ${f(toFull)} दिन में)",
            "अगली अमावस्या: ${on(toNew)} (करीब ${f(toNew)} दिन में)",
            "तिथि (अंदाज़न): $tithi",
            "⚠ यह औसत चाल से निकला अंदाज़ा है, ±1 दिन तक फ़र्क़ हो सकता है। त्योहार/व्रत के लिए पंचांग देखिए।",
        )
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    private val TITHI = listOf(
        "प्रतिपदा", "द्वितीया", "तृतीया", "चतुर्थी", "पंचमी", "षष्ठी", "सप्तमी", "अष्टमी", "नवमी", "दशमी", "एकादशी",
        "द्वादशी", "त्रयोदशी", "चतुर्दशी",
    )

    // ---------------- DNA ----------------

    private const val CODONS = "FFLLSSSSYY**CC*WLLLLPPPPHHQQRRRRIIIMTTTTNNKKSSRRVVVVAAAADDEEGGGG"
    private const val BASES = "TCAG"
    private val AA3 = mapOf(
        'A' to "Ala", 'R' to "Arg", 'N' to "Asn", 'D' to "Asp", 'C' to "Cys", 'Q' to "Gln", 'E' to "Glu", 'G' to "Gly",
        'H' to "His", 'I' to "Ile", 'L' to "Leu", 'K' to "Lys", 'M' to "Met", 'F' to "Phe", 'P' to "Pro", 'S' to "Ser",
        'T' to "Thr", 'W' to "Trp", 'Y' to "Tyr", 'V' to "Val",
    )

    internal fun codon(c: String): Char {
        val i = c.map { BASES.indexOf(if (it == 'U') 'T' else it) }
        return CODONS[16 * i[0] + 4 * i[1] + i[2]]
    }

    fun dna(raw: String): Calculate.Out {
        val s = raw.uppercase().filter { !it.isWhitespace() }
        if (s.length < 3 || s.any { it !in "ACGTU" } || ('T' in s && 'U' in s)) {
            return Calculate.Out(false, "सिर्फ़ A, C, G, T (या RNA के लिए A, C, G, U) अक्षर लिखिए, कम से कम 3।")
        }
        val rna = 'U' in s
        val mrna = s.replace('T', 'U')
        val gc = s.count { it == 'G' || it == 'C' } * 100.0 / s.length
        val rc = s.reversed().map { c ->
            when (c) {
                'A' -> if (rna) 'U' else 'T'
                'T', 'U' -> 'A'
                'C' -> 'G'
                else -> 'C'
            }
        }.joinToString("")
        var start = mrna.indexOf("AUG")
        val origin = when {
            start < 0 -> { start = 0; "AUG नहीं मिला, इसलिए पहले अक्षर से पढ़ा" }
            start > 0 -> "पहला AUG स्थान ${start + 1} पर है"
            else -> "शुरुआत में ही AUG है"
        }
        val aa = StringBuilder()
        var stopped = false
        var i = start
        while (i + 3 <= mrna.length) {
            val a = codon(mrna.substring(i, i + 3))
            i += 3
            if (a == '*') { stopped = true; break }
            aa.append(a)
        }
        val leftover = if (stopped) 0 else mrna.length - i
        fun cut(x: String) = if (x.length > 60) x.take(60) + "…" else x
        val lines = mutableListOf<String>()
        lines.add("🧬 ${s.length} बेस, GC ${String.format(Locale.US, "%.1f", gc)}%")
        lines.add("(मैंने इसे 'कोडिंग स्ट्रैंड' माना)")
        if (!rna) lines.add("mRNA: ${cut(mrna)}")
        lines.add("उलटा-पूरक (${if (rna) "RNA" else "DNA"}): ${cut(rc)}")
        if (aa.isEmpty()) {
            lines.add("प्रोटीन: कोई amino acid नहीं बना ($origin)" + if (stopped) "; पहले ही stop कोडोन मिल गया" else "")
        } else {
            lines.add("प्रोटीन (${aa.length} amino acid, $origin): ${cut(aa.toString())}")
            lines.add(aa.take(25).map { AA3[it] ?: "?" }.joinToString("-") + if (aa.length > 25) "-…" else "")
        }
        if (stopped) {
            lines.add("⛔ Stop कोडोन पर पढ़ना रुका")
        } else if (aa.isNotEmpty()) {
            val rest = if (leftover > 0) " ($leftover बेस बचे)" else ""
            lines.add("Stop कोडोन नहीं मिला$rest")
        }
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    // ---------------- Drake equation ----------------

    fun drake(preset: String, lifetime: Int): Calculate.Out {
        // R*, fp, ne, fl, fi, fc, L
        val v = when (preset) {
            "pessimistic" -> doubleArrayOf(1.0, 0.2, 0.1, 0.1, 0.01, 0.01, 1000.0)
            "optimistic" -> doubleArrayOf(7.0, 1.0, 0.4, 1.0, 1.0, 0.2, 10000.0)
            else -> doubleArrayOf(3.0, 0.5, 0.2, 0.5, 0.1, 0.1, 1000.0)
        }
        if (lifetime > 0) v[6] = lifetime.toDouble()
        val n = v[0] * v[1] * v[2] * v[3] * v[4] * v[5] * v[6]
        val label = when (preset) { "pessimistic" -> "निराशावादी"; "optimistic" -> "आशावादी"; else -> "बीच का" }
        val meaning = when {
            n < 0.01 -> "इतना छोटा कि सबसे संभावना यही है कि हम आकाशगंगा में अकेले हैं।"
            n < 1 -> "1 से कम: यानी शायद हम ही हैं, पर पक्का नहीं।"
            n < 10 -> "मुट्ठी भर सभ्यताएँ, इतनी दूर-दूर कि संपर्क लगभग नामुमकिन।"
            n < 1000 -> "सैकड़ों सभ्यताएँ, पर आकाशगंगा के 1 लाख प्रकाश-वर्ष चौड़े आकार में बहुत फैली हुई।"
            else -> "हज़ारों सभ्यताएँ, तब तो अब तक कोई संकेत मिल जाना चाहिए था (यही Fermi विरोधाभास है)।"
        }
        val lines = listOf(
            "👽 Drake समीकरण ($label अनुमान)",
            "N = R* × fp × ne × fl × fi × fc × L",
            "R* (हर साल बनने वाले तारे) = ${f(v[0])}",
            "fp (ग्रहों वाले तारों का हिस्सा) = ${f(v[1])}",
            "ne (रहने-लायक ग्रह प्रति ऐसे तंत्र) = ${f(v[2])}",
            "fl (जहाँ जीवन शुरू हो) = ${f(v[3])}",
            "fi (जहाँ बुद्धिमान जीवन बने) = ${f(v[4])}",
            "fc (जो रेडियो संकेत भेजने लायक बने) = ${f(v[5])}",
            "L (सभ्यता कितने साल संकेत भेजे) = ${f(v[6])}",
            "➡ N ≈ ${f(n)} सभ्यताएँ",
            meaning,
            "(ये सब अंदाज़े हैं; असल में सिर्फ़ R* ठीक-ठीक मालूम है।)",
        )
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    // ---------------- habitable zone ----------------

    class Star(val key: String, val hi: String, val lum: Double, val known: String)

    val STARS: List<Star> = listOf(
        Star("sun", "सूरज", 1.0, "धरती अकेली इस दायरे में है; शुक्र (0.72 AU) अंदर की तरफ़ बाहर है और मंगल (1.52 AU) बाहर की तरफ़।"),
        Star("proxima", "Proxima Centauri", 0.0017, "Proxima b (0.049 AU) इसी इलाक़े के आसपास पाया गया है; पर यह तारा अक्सर तेज़ flare छोड़ता है।"),
        Star("trappist1", "TRAPPIST-1", 0.000553, "इसके सात ग्रहों में से e, f, g को रहने-लायक दायरे में माना जाता है।"),
        Star("alpha_cen_a", "Alpha Centauri A", 1.519, "अभी कोई पक्का ग्रह नहीं मिला।"),
        Star("sirius", "Sirius A", 25.4, "तारा बहुत चमकीला और सिर्फ़ कुछ करोड़ साल पुराना है, जीवन के पनपने के लिए कम समय।"),
        Star("tau_ceti", "Tau Ceti", 0.52, "Tau Ceti e और f दायरे के आसपास बताए गए हैं, पर उन पर वैज्ञानिकों में बहस है।"),
        Star("epsilon_eridani", "Epsilon Eridani", 0.34, "एक विशाल ग्रह और मलबे की पट्टियाँ मिली हैं; रहने-लायक ग्रह नहीं।"),
        Star("barnards_star", "Barnard's Star", 0.0035, "इसके बहुत पास की कक्षाओं में छोटे ग्रह मिले हैं, रहने-लायक दायरे में नहीं।"),
    )

    fun habitable(key: String): Calculate.Out {
        val s = STARS.firstOrNull { it.key == key } ?: return Calculate.Out(false, "'$key' तारा मेरी सूची में नहीं है।")
        val root = sqrt(s.lum)
        val inner = 0.95 * root
        val outer = 1.37 * root
        val lines = mutableListOf<String>()
        lines.add("🌡 ${s.hi} (चमक: सूरज की ${f(s.lum)}×)")
        lines.add("रहने-लायक दायरा: ${f(inner)} से ${f(outer)} AU")
        lines.add("(यानी ${hindiNum(inner * AU_KM)} से ${hindiNum(outer * AU_KM)} km)")
        lines.add("धरती जितनी रोशनी वाली दूरी: ${f(root)} AU")
        if (outer < 0.39) lines.add("यह बुध की कक्षा (0.39 AU) से भी अंदर है: ऐसा ग्रह तारे के बेहद पास होगा, अक्सर एक ही चेहरा हमेशा तारे की तरफ़।")
        else if (inner > 1.6) lines.add("यह मंगल की कक्षा (1.52 AU) से बहुत बाहर है।")
        lines.add("ℹ ${s.known}")
        lines.add("(दायरा पानी के तरल रहने की सीमा है, जीवन की गारंटी नहीं। मोटा नियम: 0.95√L से 1.37√L AU।)")
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    // ---------------- body facts ----------------

    private val FACTS: Map<String, Pair<String, List<String>>> = mapOf(
        "heart" to ("❤️ दिल" to listOf(
            "आराम में वयस्क का दिल मिनट में करीब 60–100 बार धड़कता है, यानी दिन में लगभग 1 लाख बार।",
            "हर मिनट करीब 5 लीटर खून पंप करता है, यानी दिन में लगभग 7,000 लीटर।",
            "आकार लगभग आपकी मुट्ठी जितना, वज़न करीब 250–350 ग्राम।",
            "चार कक्ष: ऊपर दो अलिंद (atria), नीचे दो निलय (ventricles)।",
        )),
        "brain" to ("🧠 दिमाग़" to listOf(
            "लगभग 86 अरब न्यूरॉन; वज़न करीब 1.3–1.4 किग्रा, यानी शरीर के वज़न का ~2%।",
            "शरीर की करीब 20% ऊर्जा अकेला दिमाग़ इस्तेमाल करता है।",
            "दिमाग़ के ऊतक में दर्द महसूस करने वाले रिसेप्टर नहीं होते (सिर की झिल्लियों में होते हैं)।",
            "सबसे तेज़ तंत्रिका संकेत करीब 100–120 मीटर प्रति सेकंड चलते हैं।",
        )),
        "lungs" to ("🫁 फेफड़े" to listOf(
            "वयस्क आराम में मिनट में करीब 12–20 साँसें लेता है।",
            "दोनों फेफड़ों में लगभग 30–48 करोड़ वायुकोष (alveoli) होते हैं।",
            "फैलाई जाएँ तो भीतरी सतह करीब 70 वर्ग मीटर (एक बड़े कमरे जितनी) बैठती है।",
            "दायाँ फेफड़ा 3 पालियों का, बायाँ 2 का (दिल के लिए जगह छोड़ता है)।",
        )),
        "liver" to ("🫀 जिगर (लिवर)" to listOf(
            "शरीर का सबसे बड़ा अंदरूनी अंग, वज़न करीब 1.4–1.6 किग्रा।",
            "500 से ज़्यादा काम करता है: पित्त बनाना, पोषक तत्व सँभालना, ज़हर छानना, प्रोटीन बनाना।",
            "कट जाए या बीमारी से घट जाए तो काफ़ी हद तक खुद दोबारा बढ़ सकता है।",
            "हर मिनट करीब 1.5 लीटर खून इसमें से गुज़रता है।",
        )),
        "kidneys" to ("🫘 गुर्दे" to listOf(
            "दो गुर्दे, हर एक करीब 11 cm लंबा, मुट्ठी के आकार का।",
            "रोज़ करीब 180 लीटर तरल छानते हैं, जिसमें से सिर्फ़ 1.5–2 लीटर पेशाब बनता है।",
            "हर गुर्दे में लगभग 10 लाख छोटी छन्नियाँ (नेफ्रॉन) होती हैं।",
            "एक स्वस्थ गुर्दे के सहारे भी इंसान सामान्य ज़िंदगी जी सकता है।",
        )),
        "skin" to ("🧴 त्वचा" to listOf(
            "सबसे बड़ा अंग: वयस्क में करीब 1.5–2 वर्ग मीटर, शरीर के वज़न का ~15%।",
            "तीन परतें: एपिडर्मिस (ऊपर), डर्मिस (बीच), हाइपोडर्मिस (नीचे)।",
            "ऊपरी परत करीब 4–6 हफ़्तों में पूरी नई बन जाती है।",
            "धूप से विटामिन D यहीं बनता है।",
        )),
        "bones" to ("🦴 हड्डियाँ" to listOf(
            "वयस्क में 206 हड्डियाँ; नवजात में करीब 270–300 जो बड़े होते-होते जुड़ती हैं।",
            "आधे से ज़्यादा (करीब 106) हड्डियाँ हाथ-पैरों में हैं।",
            "सबसे लंबी: जाँघ की femur; सबसे छोटी: कान की stapes (~3 mm)।",
            "हड्डी ज़िंदा ऊतक है, लगातार टूटती-बनती रहती है; करीब 10 साल में पूरा ढाँचा नया हो जाता है।",
        )),
        "blood" to ("🩸 खून" to listOf(
            "वयस्क में करीब 5 लीटर खून होता है।",
            "लगभग 55% तरल प्लाज़्मा और 45% कोशिकाएँ (लाल, सफ़ेद, प्लेटलेट)।",
            "लाल रक्त कोशिका करीब 120 दिन जीती है; हर सेकंड लगभग 20 लाख नई बनती हैं।",
            "सफ़ेद कोशिकाएँ संक्रमण से लड़ती हैं, प्लेटलेट चोट पर थक्का बनाती हैं।",
        )),
        "eyes" to ("👁 आँखें" to listOf(
            "रेटिना में लगभग 12 करोड़ छड़ (rods, धुँधली रोशनी के लिए) और 60 लाख शंकु (cones, रंग के लिए) होते हैं।",
            "आँख में चित्र उलटा बनता है; दिमाग़ उसे सीधा करके दिखाता है।",
            "आम तौर पर हम मिनट में करीब 15–20 बार पलक झपकाते हैं।",
            "सबसे साफ़ दिखाने वाला हिस्सा रेटिना का fovea है।",
        )),
        "stomach" to ("🍽 पेट (आमाशय)" to listOf(
            "पेट का रस काफ़ी अम्लीय है: pH करीब 1.5–3.5।",
            "खाली हो तो छोटा, पर फैलकर करीब 1 लीटर तक भर सकता है।",
            "भोजन वहाँ आम तौर पर 2–4 घंटे रुकता है।",
            "भीतर की परत हर कुछ दिन में नई बन जाती है, इसीलिए अम्ल से ख़ुद नहीं गलता।",
        )),
        "muscles" to ("💪 मांसपेशियाँ" to listOf(
            "शरीर में 600 से ज़्यादा मांसपेशियाँ हैं।",
            "सबसे बड़ी: कूल्हे की gluteus maximus; सबसे छोटी: कान की stapedius।",
            "मांसपेशी सिर्फ़ सिकुड़कर खींचती है, धकेलती नहीं; इसीलिए जोड़ों पर वे जोड़े में काम करती हैं।",
            "व्यायाम से मांसपेशी के रेशे मोटे होते हैं (नए रेशे कम बनते हैं)।",
        )),
        "teeth" to ("🦷 दाँत" to listOf(
            "वयस्क के 32 दाँत (अक्ल दाढ़ समेत), बच्चे के 20 दूध के दाँत।",
            "ऊपर की परत enamel शरीर का सबसे कठोर पदार्थ है।",
            "enamel एक बार घिस जाए तो शरीर उसे दोबारा नहीं बनाता।",
            "दाँत की जड़ें जबड़े की हड्डी में धँसी रहती हैं।",
        )),
        "dna" to ("🧬 DNA" to listOf(
            "इंसान के जीनोम में करीब 3.1–3.2 अरब बेस-जोड़े होते हैं।",
            "दो इंसानों का DNA लगभग 99.9% एक जैसा होता है।",
            "एक कोशिका का DNA खींचकर फैलाएँ तो करीब 2 मीटर लंबा बैठे।",
            "चार अक्षर A, T, C, G; A हमेशा T से और C हमेशा G से जुड़ता है। प्रोटीन बनाने वाले जीन करीब 20,000 हैं।",
        )),
        "cells" to ("🔬 कोशिकाएँ" to listOf(
            "वयस्क शरीर में लगभग 30–40 खरब कोशिकाएँ हैं।",
            "इनमें ज़्यादातर (करीब 84%) लाल रक्त कोशिकाएँ हैं।",
            "सबसे बड़ी कोशिका अंडाणु (~0.1 mm); सबसे लंबी तंत्रिका कोशिका (कई बार 1 मीटर तक)।",
            "लाल रक्त कोशिका को छोड़कर लगभग हर कोशिका में माइटोकॉन्ड्रिया (ऊर्जा घर) होते हैं।",
        )),
    )

    fun bodyFacts(topic: String): Calculate.Out {
        val (title, facts) = FACTS[topic] ?: return Calculate.Out(false, "'$topic' विषय मेरी सूची में नहीं है।")
        return Calculate.Out(true, title + "\n" + facts.joinToString("\n") { "• $it" } + "\n(पढ़ाई के लिए जानकारी है, इलाज की सलाह नहीं।)")
    }

    // ---------------- Fermi paradox ----------------

    fun fermi(): Calculate.Out {
        val lines = listOf(
            "🛸 Fermi विरोधाभास: सब एलियन कहाँ हैं?",
            "हमारी आकाशगंगा में सैकड़ों अरब तारे हैं और उनमें से बहुत-से धरती से अरबों साल पुराने। फिर भी हमें कोई पक्का संकेत नहीं मिला। यही उलझन है।",
            "मुख्य जवाब:",
            "• Rare Earth: जटिल जीवन बहुत दुर्लभ है; धरती जैसी स्थितियाँ बड़ी मुश्किल से बनती हैं।",
            "• Great Filter: कोई बड़ी रुकावट है (जीवन शुरू होना, या सभ्यता का ख़ुद को बचा पाना); सवाल है कि वह हमारे आगे है या पीछे।",
            "• बहुत दूर: दूरियाँ इतनी हैं कि सिग्नल या यात्री अभी पहुँचे ही नहीं।",
            "• हम जल्दी हैं: ब्रह्मांड अभी जवान है; शायद हम पहली सभ्यताओं में हैं।",
            "• Zoo hypothesis: वे हैं, पर हमें जानबूझकर अकेला छोड़ा गया है।",
            "• Dark Forest: सब चुप हैं क्योंकि चुप रहना ही सुरक्षित है।",
            "• हम ग़लत जगह देख रहे हैं: वे रेडियो की जगह किसी और तरीक़े से बात करते हों।",
            "सच यह है कि किसी जवाब का पक्का सबूत नहीं है। 'Drake equation' से अंदाज़े लगाकर देखिए।",
        )
        return Calculate.Out(true, lines.joinToString("\n"))
    }

    // ---------------- sky: where are the planets (Schlyter) ----------------

    class El(
        val key: String, val hi: String,
        val n0: Double, val n1: Double, val i0: Double, val i1: Double, val w0: Double, val w1: Double,
        val a0: Double, val a1: Double, val e0: Double, val e1: Double, val m0: Double, val m1: Double, val mag0: Double,
    )

    private fun e(
        key: String, hi: String, n0: Double, n1: Double, i0: Double, i1: Double, w0: Double, w1: Double,
        a0: Double, a1: Double, e0: Double, e1: Double, m0: Double, m1: Double, mag0: Double,
    ) = El(key, hi, n0, n1, i0, i1, w0, w1, a0, a1, e0, e1, m0, m1, mag0)

    // E(key, name, N0, N1, i0, i1, w0, w1, a0, a1, e0, e1, M0, M1, magBase): value = v0 + v1 * d
    val ELEMENTS: List<El> = listOf(
        e("mercury", "बुध", 48.3313, 3.24587E-5, 7.0047, 5.00E-8, 29.1241, 1.01444E-5, 0.387098, 0.0, 0.205635, 5.59E-10, 168.6562, 4.0923344368, -0.36),
        e("venus", "शुक्र", 76.6799, 2.46590E-5, 3.3946, 2.75E-8, 54.8910, 1.38374E-5, 0.723330, 0.0, 0.006773, -1.302E-9, 48.0052, 1.6021302244, -4.34),
        e("mars", "मंगल", 49.5574, 2.11081E-5, 1.8497, -1.78E-8, 286.5016, 2.92961E-5, 1.523688, 0.0, 0.093405, 2.516E-9, 18.6021, 0.5240207766, -1.51),
        e("jupiter", "बृहस्पति", 100.4542, 2.76854E-5, 1.3030, -1.557E-7, 273.8777, 1.64505E-5, 5.20256, 0.0, 0.048498, 4.469E-9, 19.8950, 0.0830853001, -9.25),
        e("saturn", "शनि", 113.6634, 2.38980E-5, 2.4886, -1.081E-7, 339.3939, 2.97661E-5, 9.55475, 0.0, 0.055546, -9.499E-9, 316.9670, 0.0334442282, -9.0),
        e("uranus", "अरुण", 74.0005, 1.3978E-5, 0.7733, 1.9E-8, 96.6612, 3.0565E-5, 19.18171, -1.55E-8, 0.047318, 7.45E-9, 142.5905, 0.011725806, -7.15),
        e("neptune", "वरुण", 131.7806, 3.0173E-5, 1.7700, -2.55E-7, 272.8461, -6.027E-6, 30.05826, 3.313E-8, 0.008606, 2.15E-9, 260.2471, 0.005995147, -6.90),
    )

    private fun rev(x: Double) = x - floor(x / 360.0) * 360.0
    private fun sind(x: Double) = sin(x * PI / 180.0)
    private fun cosd(x: Double) = cos(x * PI / 180.0)
    private fun atan2d(y: Double, x: Double) = atan2(y, x) * 180.0 / PI

    private fun kepler(m: Double, ecc: Double): Double {
        var ea = m + ecc * (180.0 / PI) * sind(m) * (1.0 + ecc * cosd(m))
        if (ecc > 0.05) {
            var k = 0
            while (k < 30) {
                val d = (ea - ecc * (180.0 / PI) * sind(ea) - m) / (1.0 - ecc * cosd(ea))
                ea -= d
                if (abs(d) < 0.001) break
                k++
            }
        }
        return ea
    }

    /** [xs, ys, rs, sunLongitude, Ls] with Ls = mean longitude (M + w) used for sidereal time. */
    private fun sunPos(d: Double): DoubleArray {
        val w = 282.9404 + 4.70935E-5 * d
        val ecc = 0.016709 - 1.151E-9 * d
        val m = rev(356.0470 + 0.9856002585 * d)
        val ea = kepler(m, ecc)
        val xv = cosd(ea) - ecc
        val yv = sqrt(1.0 - ecc * ecc) * sind(ea)
        val v = atan2d(yv, xv)
        val r = sqrt(xv * xv + yv * yv)
        val lon = rev(v + w)
        return doubleArrayOf(r * cosd(lon), r * sind(lon), r, lon, rev(m + w))
    }

    class Sighting(val key: String, val hi: String, val altDeg: Double, val azDeg: Double, val mag: Double, val elongDeg: Double)

    private class Eq(val ra: Double, val dec: Double)

    private fun toEq(xg: Double, yg: Double, zg: Double, ecl: Double): Eq {
        val xe = xg
        val ye = yg * cosd(ecl) - zg * sind(ecl)
        val ze = yg * sind(ecl) + zg * cosd(ecl)
        return Eq(rev(atan2d(ye, xe)), atan2d(ze, sqrt(xe * xe + ye * ye)))
    }

    private fun altAz(eq: Eq, latDeg: Double, lonDeg: Double, sidHours: Double): DoubleArray {
        val h = sidHours * 15.0 - eq.ra
        val x = cosd(h) * cosd(eq.dec)
        val y = sind(h) * cosd(eq.dec)
        val z = sind(eq.dec)
        val xh = x * sind(latDeg) - z * cosd(latDeg)
        val zh = x * cosd(latDeg) + z * sind(latDeg)
        return doubleArrayOf(asin(zh) * 180.0 / PI, rev(atan2d(y, xh) + 180.0))
    }

    private fun sidereal(d: Double, ls: Double, lonDeg: Double, ms: Long): Double {
        val ut = (((ms % 86400000L) + 86400000L) % 86400000L) / 3600000.0
        return ls / 15.0 + 12.0 + ut + lonDeg / 15.0
    }

    /** Sun's altitude in degrees at that place and time. */
    fun sunAltitude(latDeg: Double, lonDeg: Double, ms: Long): Double {
        val d = jd(ms) - 2451543.5
        val ecl = 23.4393 - 3.563E-7 * d
        val s = sunPos(d)
        val eq = toEq(s[0], s[1], 0.0, ecl)
        return altAz(eq, latDeg, lonDeg, sidereal(d, s[4], lonDeg, ms))[0]
    }

    /** All seven planets with altitude, azimuth, brightness and angular distance from the Sun. */
    fun planets(latDeg: Double, lonDeg: Double, ms: Long): List<Sighting> {
        val d = jd(ms) - 2451543.5
        val ecl = 23.4393 - 3.563E-7 * d
        val s = sunPos(d)
        val sid = sidereal(d, s[4], lonDeg, ms)
        val out = mutableListOf<Sighting>()
        for (p in ELEMENTS) {
            val nn = p.n0 + p.n1 * d
            val ii = p.i0 + p.i1 * d
            val ww = p.w0 + p.w1 * d
            val aa = p.a0 + p.a1 * d
            val ee = p.e0 + p.e1 * d
            val mm = rev(p.m0 + p.m1 * d)
            val ea = kepler(mm, ee)
            val xv = aa * (cosd(ea) - ee)
            val yv = aa * sqrt(1.0 - ee * ee) * sind(ea)
            val v = atan2d(yv, xv)
            val r = sqrt(xv * xv + yv * yv)
            val vw = v + ww
            val xh = r * (cosd(nn) * cosd(vw) - sind(nn) * sind(vw) * cosd(ii))
            val yh = r * (sind(nn) * cosd(vw) + cosd(nn) * sind(vw) * cosd(ii))
            val zh = r * sind(vw) * sind(ii)
            val xg = xh + s[0]
            val yg = yh + s[1]
            val rg = sqrt(xg * xg + yg * yg + zh * zh)
            val eq = toEq(xg, yg, zh, ecl)
            val az = altAz(eq, latDeg, lonDeg, sid)
            val rs = s[2]
            val elong = acos(((rs * rs + rg * rg - r * r) / (2 * rs * rg)).coerceIn(-1.0, 1.0)) * 180.0 / PI
            val fv = acos(((r * r + rg * rg - rs * rs) / (2 * r * rg)).coerceIn(-1.0, 1.0)) * 180.0 / PI
            var mag = p.mag0 + 5 * log10(r * rg)
            mag += when (p.key) {
                "mercury" -> 0.027 * fv + 2.2E-13 * fv * fv * fv * fv * fv * fv
                "venus" -> 0.013 * fv + 4.2E-7 * fv * fv * fv
                "mars" -> 0.016 * fv
                "jupiter" -> 0.014 * fv
                "saturn" -> 0.044 * fv
                else -> 0.0
            }
            out.add(Sighting(p.key, p.hi, az[0], az[1], mag, elong))
        }
        return out
    }

    private val DIRS = listOf("उत्तर", "उत्तर-पूर्व", "पूर्व", "दक्षिण-पूर्व", "दक्षिण", "दक्षिण-पश्चिम", "पश्चिम", "उत्तर-पश्चिम")

    fun direction(az: Double): String = DIRS[(((az + 22.5) % 360.0) / 45.0).toInt() % 8]

    private fun bright(m: Double) = when {
        m < -3.0 -> "बहुत चमकीला"
        m < 0.5 -> "चमकीला"
        m < 2.0 -> "साफ़ दिखेगा"
        m < 5.0 -> "मद्धम"
        m < 6.5 -> "बहुत धुँधला (अँधेरे में ही)"
        else -> "दूरबीन चाहिए"
    }

    /** Report for a place. If it is still bright out at [ms], looks at [laterMs] (9 pm) instead; the caller decides. */
    fun skyReport(label: String, latDeg: Double, lonDeg: Double, ms: Long, whenText: String): Calculate.Out {
        val all = planets(latDeg, lonDeg, ms)
        val up = all.filter { it.altDeg >= 5.0 }.sortedBy { it.mag }
        val down = all.filter { it.altDeg < 5.0 }
        val lines = mutableListOf<String>()
        lines.add("🔭 $label, $whenText")
        if (up.isEmpty()) lines.add("इस समय कोई ग्रह क्षितिज से 5° ऊपर नहीं है।")
        for (p in up) {
            val near = if (p.elongDeg < 15.0) ", सूरज के बहुत पास (देखना मुश्किल)" else ""
            lines.add("• ${p.hi}: ${direction(p.azDeg)} में, ${p.altDeg.roundToInt()}° ऊपर, ${bright(p.mag)} (${String.format(Locale.US, "%.1f", p.mag)})$near")
        }
        if (down.isNotEmpty()) lines.add("क्षितिज के नीचे: " + down.joinToString(", ") { it.hi })
        lines.add("चाँद: " + moon(ms).text.lines().first() + " (" + moon(ms).text.lines()[1].substringBefore(",") + ")")
        lines.add("(अंदाज़ा ~1° तक सही है; अँधेरी, खुली जगह से देखिए)")
        return Calculate.Out(true, lines.joinToString("\n"))
    }
}
