package com.stark.family

import org.json.JSONObject
import java.text.Normalizer

/**
 * Offline fallback (M21, fixed in M21b): when the relay cannot be reached, a few plain device commands can still be done
 * on the phone itself, with NO AI involved: timer, alarm, torch, do-not-disturb, open an app. It only understands clear,
 * simple phrasing; anything else returns null and the message is kept as "unsent" instead.
 * An ambiguous alarm hour ("6 बजे": morning or evening?) is never guessed: the call asks first (confirm = true).
 *
 * M21b rules (all of them "when unsure, do nothing"):
 *  - a message with a negation ("मत", "नहीं", "don't") or a question ("कैसे", "क्या", "?") is never acted on;
 *  - a message that asks for two different things at once (torch + timer) is never half-done;
 *  - "on" and "off" in the same message, or neither, is not acted on;
 *  - text is Unicode-normalised first, so a nukta typed as one character or as two (ड़ / ड + ़) behaves the same;
 *  - a trailing "।" "." "!" is ignored.
 */
object OfflineIntent {
    private const val DEV = "०१२३४५६७८९"
    private const val UNITS = "सेकंड|सेकण्ड|सैकंड|second|sec|मिनट|मिनिट|minute|min|घंटे|घंटा|घण्टे|घण्टा|hour|hr"

    /** Patterns are normalised the same way as the input, so both sides always use the same nukta form. */
    private fun nf(s: String) = Normalizer.normalize(s, Normalizer.Form.NFC)
    private fun rx(p: String) = Regex(nf(p))

    /**
     * A whole word. Not the word-boundary escape on purpose: it treats Devanagari differently on a JVM and on Android (ICU), so "मत"
     * would be found on one and missed on the other. This lookaround means the same thing everywhere.
     */
    private fun w(x: String) = "(?<![\\p{L}\\p{M}\\p{N}])(?:$x)(?![\\p{L}\\p{M}\\p{N}])"

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in Normalizer.normalize(s, Normalizer.Form.NFC).lowercase().trim()) {
            val i = DEV.indexOf(ch)
            sb.append(if (i >= 0) ('0' + i) else ch)
        }
        return sb.toString().replace(Regex("\\s+"), " ").replace(Regex("[\\s।.!,;:]+$"), "").trim()
    }

    private fun call(name: String, args: JSONObject, confirm: Boolean = false) = ToolCall("offline", name, args, "low", confirm)

    private val TIMER_WORD = rx("टाइमर|टाईमर|timer")
    private val ALARM_WORD = rx("अलार्म|alarm|जगा दो|जगा देना|जगा दीजिए|जगाओ|उठा दो|उठा देना|उठा दीजिए|उठाओ|wake me")
    private val LATER = rx("बाद|में|later|after|" + w("in"))
    private val DURATION = rx("(\\d+)\\s*($UNITS)")
    private val HALF_HOUR = rx("आधा घंटा|आधे घंटे|आधा घण्टा|आधे घण्टे|half an hour|half hour")
    private val CLOCK = rx("(?<!\\d)(\\d{1,2})(?:[:.](\\d{2}))?(?!\\d)\\s*(a\\.m\\.?(?![a-z])|p\\.m\\.?(?![a-z])|am(?![a-z])|pm(?![a-z])|बजे|baje|बजकर)?")
    private val TORCH_WORD = rx("टॉर्च|टार्च|टोर्च|torch|flashlight|फ्लैशलाइट|फ़्लैशलाइट")
    private val DND_WORD = rx("डू नॉट डिस्टर्ब|do not disturb|dnd|डीएनडी")
    private val ON = rx("जला|चालू|ऑन|खोल|" + w("on|open|start"))
    private val OFF = rx("बंद|ऑफ|बुझा|" + w("off|stop"))
    private val NEG = rx("नहीं|" + w("मत|not|don'?t|never|no"))
    private val QUESTION = rx("\\?|कैसे|कैसा|कैसी|क्यों|क्या|कौन|कब |कहाँ|कहां|" + w("how|why|what|when|which"))
    private val OPEN_POST = rx("^(.{2,30}?)\\s*(?:ऐप\\s*|app\\s*)?(?:को\\s*)?(?:खोलो|खोल दो|खोलिए|खोलिये|खोलें|खोल दीजिए|चलाओ|open|launch)$")
    private val OPEN_PRE = rx("^(?:open|launch|start)\\s+(.{2,30})$")
    private val FILLER = setOf("app", "the", "ऐप", "मेरा", "मेरी", "मेरे", "का", "की", "के", "को", "please", "plz", "जरा", "अभी")
    private val NOT_AN_APP = setOf("इसे", "उसे", "यह", "वह", "वो", "ये", "कुछ", "सब", "यहाँ", "वहाँ", "it", "this", "that", "something", "everything")

    /**
     * Number WORDS ("पाँच मिनट", "five minutes") become digits, but only right before a time unit or बजे/am/pm. That is on
     * purpose: "दो" and "एक" are also ordinary words ("जगा दो", "खोल दो") and must stay words everywhere else.
     */
    private val HINDI_NUMS: Map<String, Int> = mapOf(
        "एक" to 1, "दो" to 2, "तीन" to 3, "चार" to 4, "पाँच" to 5, "पांच" to 5, "छह" to 6, "छः" to 6, "छे" to 6, "छ" to 6,
        "सात" to 7, "आठ" to 8, "नौ" to 9, "दस" to 10,
        "ग्यारह" to 11, "बारह" to 12, "तेरह" to 13, "चौदह" to 14, "पंद्रह" to 15, "पन्द्रह" to 15, "सोलह" to 16, "सत्रह" to 17,
        "अठारह" to 18, "उन्नीस" to 19, "उनीस" to 19, "बीस" to 20,
        "इक्कीस" to 21, "बाईस" to 22, "तेईस" to 23, "चौबीस" to 24, "पच्चीस" to 25, "छब्बीस" to 26, "सत्ताईस" to 27, "अट्ठाईस" to 28,
        "अठाईस" to 28, "उनतीस" to 29, "तीस" to 30,
        "इकतीस" to 31, "इकत्तीस" to 31, "बत्तीस" to 32, "तैंतीस" to 33, "चौंतीस" to 34, "पैंतीस" to 35, "छत्तीस" to 36, "सैंतीस" to 37,
        "अड़तीस" to 38, "उनतालीस" to 39, "चालीस" to 40,
        "इकतालीस" to 41, "बयालीस" to 42, "तैंतालीस" to 43, "चवालीस" to 44, "चौवालीस" to 44, "पैंतालीस" to 45, "छियालीस" to 46,
        "सैंतालीस" to 47, "अड़तालीस" to 48, "उनचास" to 49, "पचास" to 50,
        "इक्यावन" to 51, "बावन" to 52, "तिरपन" to 53, "तिरेपन" to 53, "चौवन" to 54, "पचपन" to 55, "छप्पन" to 56, "सत्तावन" to 57,
        "अट्ठावन" to 58, "अठावन" to 58, "उनसठ" to 59, "साठ" to 60,
        "इकसठ" to 61, "बासठ" to 62, "तिरसठ" to 63, "चौंसठ" to 64, "पैंसठ" to 65, "छियासठ" to 66, "सड़सठ" to 67, "अड़सठ" to 68,
        "उनहत्तर" to 69, "सत्तर" to 70,
        "इकहत्तर" to 71, "बहत्तर" to 72, "तिहत्तर" to 73, "चौहत्तर" to 74, "पचहत्तर" to 75, "छिहत्तर" to 76, "सतहत्तर" to 77,
        "अठहत्तर" to 78, "उन्यासी" to 79, "अस्सी" to 80,
        "इक्यासी" to 81, "बयासी" to 82, "तिरासी" to 83, "चौरासी" to 84, "पचासी" to 85, "छियासी" to 86, "सत्तासी" to 87, "अट्ठासी" to 88,
        "नवासी" to 89, "नब्बे" to 90,
        "इक्यानवे" to 91, "बानवे" to 92, "तिरानवे" to 93, "चौरानवे" to 94, "पंचानवे" to 95, "छियानवे" to 96, "सत्तानवे" to 97,
        "अट्ठानवे" to 98, "निन्यानवे" to 99,
    ).mapKeys { nf(it.key) }
    private val EN_ONES = listOf("one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
    private val EN_TEENS = listOf("ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen")
    private val EN_TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
    private val NUMWORDS: Map<String, Int> = HashMap<String, Int>().apply {
        putAll(HINDI_NUMS)
        put("a", 1)
        put("an", 1)
        EN_ONES.forEachIndexed { i, w -> put(w, i + 1) }
        EN_TEENS.forEachIndexed { i, w -> put(w, 10 + i) }
        EN_TENS.forEachIndexed { t, w ->
            put(w, 20 + t * 10)
            EN_ONES.forEachIndexed { i, o -> put("$w $o", 20 + t * 10 + i + 1) }
        }
    }
    private fun alt(keys: Collection<String>) = keys.sortedByDescending { it.length }.joinToString("|") { it.replace(" ", "[ -]") }
    private val NOT_WORD_BEFORE = "(?<![\\p{L}\\p{M}\\p{N}])"
    private val NOT_WORD_AFTER = "(?![\\p{L}\\p{M}\\p{N}])"
    private val NUM_RX = rx(
        NOT_WORD_BEFORE + "(" + alt(NUMWORDS.keys) + ")(?=\\s*(?:$UNITS|बजे|baje|बजकर|बजने|o'?clock|a\\.m|p\\.m|am(?![a-z])|pm(?![a-z])))",
    )
    /** the minutes right after "बजकर": "सात बजकर तीस मिनट" (a unit follows, so NUM_RX has them) or just "सात बजकर तीस" */
    private val NUM_AFTER_BAJKAR = rx("(?<=बजकर )(" + alt(NUMWORDS.keys) + ")" + NOT_WORD_AFTER)

    private fun numWords(s: String): String {
        val a = NUM_RX.replace(s) { m -> NUMWORDS[m.value.replace('-', ' ')]?.toString() ?: m.value }
        return NUM_AFTER_BAJKAR.replace(a) { m -> NUMWORDS[m.value.replace('-', ' ')]?.toString() ?: m.value }
    }

    /** आधा/आधे घंटा, डेढ़, ढाई, सवा, पौन (alone) and साढ़े/सवा/पौने + a number, each followed by a time unit. */
    private val FRAC = rx("(डेढ़|ढाई|आधा|आधे|पौन|सवा|साढ़े|पौने)\\s*(\\d+)?\\s*($UNITS)")
    private val W_SADHE = nf("साढ़े")
    private val W_SAVA = nf("सवा")
    private val W_PAUNE = nf("पौने")
    private val WHOLE_FRACS: Map<String, Double> = mapOf("डेढ़" to 1.5, "ढाई" to 2.5, "आधा" to 0.5, "आधे" to 0.5, "पौन" to 0.75).mapKeys { nf(it.key) }

    /** Clock-time phrases: साढ़े पाँच बजे = 5:30, सवा सात बजे = 7:15, पौने आठ बजे = 7:45, डेढ़ बजे = 1:30, ढाई बजे = 2:30 (digits already). */
    private val SADHE_CLOCK = rx("साढ़े\\s*(\\d{1,2})\\s*(?=बजे|baje)")
    private val SAVA_CLOCK = rx("सवा\\s*(\\d{1,2})\\s*(?=बजे|baje)")
    private val PAUNE_CLOCK = rx("पौने\\s*(\\d{1,2})\\s*(?=बजे|baje)")
    private val DEDH_CLOCK = rx("डेढ़\\s*(?=बजे|baje)")
    private val DHAI_CLOCK = rx("ढाई\\s*(?=बजे|baje)")

    private val BAJKAR_CLOCK = rx("(\\d{1,2})\\s*बजकर\\s*(\\d{1,2})(?:\\s*(?:मिनट|मिनिट))?")
    private val BAJNE_CLOCK = rx("(\\d{1,2})\\s*बजने\\s*में\\s*(\\d{1,2})\\s*(?:मिनट|मिनिट)")
    private val OCLOCK = rx("(\\d{1,2})\\s*o'?clock")
    private val EN_HOUR_WORDS = EN_ONES + listOf("ten", "eleven", "twelve")
    private val EN_MINUTE_WORDS = NUMWORDS.filter { it.value in 10..59 && it.key.all { c -> c in 'a'..'z' || c == ' ' } }.keys
    private val PAST_TO = rx("(half past|quarter past|quarter to)\\s+(\\d{1,2}|" + alt(EN_HOUR_WORDS) + ")" + NOT_WORD_AFTER)
    /** "seven thirty", "six 45", "7 30": hour then minutes, only used once we already know it is an alarm */
    private val HOUR_MIN = rx(NOT_WORD_BEFORE + "(\\d{1,2}|" + alt(EN_HOUR_WORDS) + ")\\s+(\\d{2}|" + alt(EN_MINUTE_WORDS) + ")" + NOT_WORD_AFTER)

    private fun hourOf(x: String): Int? = x.toIntOrNull() ?: NUMWORDS[x]

    private fun hourMinWords(s: String): String = HOUR_MIN.replace(s) { m ->
        val h = hourOf(m.groupValues[1])
        val mm = m.groupValues[2].toIntOrNull() ?: NUMWORDS[m.groupValues[2].replace('-', ' ')]
        if (h != null && mm != null && h in 0..23 && mm in 0..59) "$h:" + mm.toString().padStart(2, '0') else m.value
    }

    private fun clockPhrases(s: String): String {
        var t = BAJKAR_CLOCK.replace(s) { m -> m.groupValues[1] + ":" + m.groupValues[2].padStart(2, '0') + " बजे" }
        t = BAJNE_CLOCK.replace(t) { m ->
            val n = m.groupValues[1].toInt()
            val left = m.groupValues[2].toInt()
            if (left in 1..59) (if (n <= 1) 12 else n - 1).toString() + ":" + (60 - left).toString().padStart(2, '0') + " बजे" else m.value
        }
        t = OCLOCK.replace(t) { m -> m.groupValues[1] + " बजे" }
        t = PAST_TO.replace(t) { m ->
            val n = hourOf(m.groupValues[2])
            when {
                n == null -> m.value
                m.groupValues[1] == "half past" -> "$n:30"
                m.groupValues[1] == "quarter past" -> "$n:15"
                else -> (if (n <= 1) 12 else n - 1).toString() + ":45"
            }
        }
        t = SADHE_CLOCK.replace(t) { m -> m.groupValues[1] + ":30 " }
        t = SAVA_CLOCK.replace(t) { m -> m.groupValues[1] + ":15 " }
        t = PAUNE_CLOCK.replace(t) { m -> val n = m.groupValues[1].toInt(); (if (n <= 1) 12 else n - 1).toString() + ":45 " }
        t = DEDH_CLOCK.replace(t, "1:30 ")
        t = DHAI_CLOCK.replace(t, "2:30 ")
        return t
    }

    private fun unitSeconds(u: String): Double = when {
        u.startsWith("से") || u.startsWith("सै") || u.startsWith("sec") -> 1.0
        u.startsWith("मि") || u.startsWith("min") -> 60.0
        else -> 3600.0
    }

    private fun seconds(s0: String): Int? {
        var total = 0.0
        var any = false
        // fractions first, and removed from the text, so "साढ़े 3 घंटे" is not also counted as a plain "3 घंटे"
        val s = FRAC.replace(s0) { m ->
            val w = m.groupValues[1]
            val n = m.groupValues[2].toDoubleOrNull()
            val v: Double? = when (w) {
                W_SADHE -> n?.plus(0.5)
                W_PAUNE -> n?.minus(0.25)
                W_SAVA -> if (n == null) 1.25 else n + 0.25
                else -> if (n == null) WHOLE_FRACS[w] else null
            }
            if (v != null) {
                total += v * unitSeconds(m.groupValues[3])
                any = true
                " "
            } else {
                m.value
            }
        }
        for (m in DURATION.findAll(s)) {
            any = true
            val n = m.groupValues[1].toLongOrNull() ?: return null
            total += n * unitSeconds(m.groupValues[2])
        }
        if (!any && HALF_HOUR.containsMatchIn(s)) { total = 1800.0; any = true }
        return if (any && total >= 1.0 && total <= 86400.0) Math.round(total).toInt() else null
    }

    private fun alarm(s: String): ToolCall? {
        val m = CLOCK.find(hourMinWords(DURATION.replace(s, " "))) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = if (m.groupValues[2].isEmpty()) 0 else m.groupValues[2].toIntOrNull() ?: return null
        val marker = m.groupValues[3]
        val pm = marker.startsWith("p")
        val am = marker.startsWith("a")
        if (h > 23 || min > 59 || ((pm || am) && h !in 1..12)) return null
        val morning = Regex("सुबह|सवेरे|सबेरे|morning|तड़के".let { Normalizer.normalize(it, Normalizer.Form.NFC) }).containsMatchIn(s)
        val noon = Regex("दोपहर|afternoon|noon").containsMatchIn(s)
        val evening = Regex("शाम|evening").containsMatchIn(s)
        val night = Regex("रात|night").containsMatchIn(s)
        var hour = h
        var sure = true
        when {
            h > 12 -> {}
            pm -> if (h < 12) hour = h + 12
            am -> if (h == 12) hour = 0
            morning -> if (h == 12) hour = 0
            noon -> hour = if (h == 12) 12 else if (h in 1..6) h + 12 else h
            evening -> if (h < 12) hour = h + 12
            night -> hour = if (h == 12) 0 else if (h >= 6) h + 12 else h
            h == 0 -> {}
            else -> sure = false
        }
        return call("set_alarm", JSONObject().put("hour", hour).put("minute", min).put("label", ""), confirm = !sure)
    }

    /** true = on, false = off, null = unclear (neither word, or both). */
    private fun onOff(s: String): Boolean? {
        val on = ON.containsMatchIn(s)
        val off = OFF.containsMatchIn(s)
        return if (on == off) null else on
    }

    private fun openApp(s: String): ToolCall? {
        val raw = OPEN_POST.find(s)?.groupValues?.get(1) ?: OPEN_PRE.find(s)?.groupValues?.get(1) ?: return null
        val words = raw.split(" ").filter { it.isNotBlank() && it !in FILLER }
        if (words.isEmpty() || words.size > 3 || words.any { it in NOT_AN_APP }) return null
        val name = words.joinToString(" ")
        if (name.length < 2 || name.all { it.isDigit() }) return null
        return call("open_app", JSONObject().put("app", name))
    }

    fun parse(text: String): ToolCall? {
        val s0 = norm(text)
        if (s0.isEmpty() || s0.length > 120) return null
        if (NEG.containsMatchIn(s0) || QUESTION.containsMatchIn(s0)) return null
        // which KIND of request is it: judged on the original words ("जगा दो" must stay "wake me", even though "दो" can also be "2")
        val timerW = TIMER_WORD.containsMatchIn(s0)
        val alarmW = ALARM_WORD.containsMatchIn(s0)
        val torchW = TORCH_WORD.containsMatchIn(s0)
        val dndW = DND_WORD.containsMatchIn(s0)
        if (listOf(timerW, alarmW, torchW, dndW).count { it } > 1) return null
        // the time maths: number words ("पाँच") and phrases ("साढ़े पाँच बजे") turned into digits
        val s = clockPhrases(numWords(s0))
        if (timerW) return seconds(s)?.let { call("set_timer", JSONObject().put("seconds", it).put("label", "")) }
        if (alarmW) {
            val secs = seconds(s)
            if (secs != null && LATER.containsMatchIn(s0)) return call("set_timer", JSONObject().put("seconds", secs).put("label", "अलार्म"))
            return alarm(s)
        }
        if (torchW) return onOff(s0)?.let { call("torch", JSONObject().put("on", it)) }
        if (dndW) return onOff(s0)?.let { call("set_dnd", JSONObject().put("on", it)) }
        return openApp(s0)
    }
}
