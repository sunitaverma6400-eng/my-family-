package com.stark.family

import org.json.JSONObject

/**
 * Offline fallback (M21): when the relay cannot be reached, a few plain device commands can still be done on the phone
 * itself, with NO AI involved: timer, alarm, torch, do-not-disturb, open an app. It only understands clear, simple
 * phrasing; anything else returns null and the message is kept as "unsent" instead.
 * An ambiguous alarm hour ("6 बजे": morning or evening?) is never guessed: the call asks first (confirm = true).
 */
object OfflineIntent {
    private const val DEV = "०१२३४५६७८९"

    private fun norm(s: String): String {
        val sb = StringBuilder()
        for (ch in s.lowercase().trim()) {
            val i = DEV.indexOf(ch)
            sb.append(if (i >= 0) ('0' + i) else ch)
        }
        return sb.toString().replace(Regex("\\s+"), " ")
    }

    private fun call(name: String, args: JSONObject, confirm: Boolean = false) = ToolCall("offline", name, args, "low", confirm)

    private val TIMER_WORD = Regex("टाइमर|टाईमर|timer")
    private val ALARM_WORD = Regex("अलार्म|alarm|जगा दो|उठा दो|wake me")
    private val LATER = Regex("बाद|में|later|after|\\bin\\b")
    private val DURATION = Regex("(\\d+)\\s*(सेकंड|सेकण्ड|second|sec|मिनट|minute|min|घंटे|घंटा|hour|hr)")
    private val HALF_HOUR = Regex("आधा घंटा|आधे घंटे|half an hour|half hour")
    private val CLOCK = Regex("(\\d{1,2})(?:[:.](\\d{2}))?\\s*(a\\.m\\.?|p\\.m\\.?|am|pm|बजे|baje|बजकर)?")
    private val TORCH_WORD = Regex("टॉर्च|टार्च|टोर्च|torch|flashlight|फ्लैशलाइट|फ़्लैशलाइट")
    private val DND_WORD = Regex("डू नॉट डिस्टर्ब|do not disturb|dnd|डीएनडी")
    private val ON = Regex("जला|चालू|ऑन|\\bon\\b|खोल|start")
    private val OFF = Regex("बंद|ऑफ|\\boff\\b|बुझा|stop")
    private val OPEN_POST = Regex("^(.{2,30}?)\\s*(?:ऐप\\s*)?(?:को\\s*)?(?:खोलो|खोल दो|खोलिए|खोल दीजिए|चलाओ|चालू करो|open|launch)\\s*$")
    private val OPEN_PRE = Regex("^(?:open|launch|start)\\s+(.{2,30})$")

    private fun seconds(s: String): Int? {
        var total = 0L
        var any = false
        for (m in DURATION.findAll(s)) {
            any = true
            val n = m.groupValues[1].toLongOrNull() ?: return null
            val u = m.groupValues[2]
            total += n * when {
                u.startsWith("से") || u.startsWith("sec") -> 1L
                u.startsWith("मि") || u.startsWith("min") -> 60L
                else -> 3600L
            }
        }
        if (!any && HALF_HOUR.containsMatchIn(s)) { total = 1800L; any = true }
        return if (any && total in 1..86400) total.toInt() else null
    }

    private fun alarm(s: String): ToolCall? {
        val m = CLOCK.find(DURATION.replace(s, " ")) ?: return null
        val h = m.groupValues[1].toIntOrNull() ?: return null
        val min = if (m.groupValues[2].isEmpty()) 0 else m.groupValues[2].toIntOrNull() ?: return null
        val marker = m.groupValues[3]
        val pm = marker.startsWith("p")
        val am = marker.startsWith("a")
        if (h > 23 || min > 59 || ((pm || am) && h !in 1..12)) return null
        val morning = Regex("सुबह|सवेरे|सबेरे|morning|तड़के").containsMatchIn(s)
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

    fun parse(text: String): ToolCall? {
        val s = norm(text)
        if (s.isEmpty() || s.length > 120) return null
        if (TIMER_WORD.containsMatchIn(s)) return seconds(s)?.let { call("set_timer", JSONObject().put("seconds", it).put("label", "")) }
        if (ALARM_WORD.containsMatchIn(s)) {
            val secs = seconds(s)
            if (secs != null && LATER.containsMatchIn(s)) return call("set_timer", JSONObject().put("seconds", secs).put("label", "अलार्म"))
            return alarm(s)
        }
        if (TORCH_WORD.containsMatchIn(s)) {
            val on = if (OFF.containsMatchIn(s)) false else if (ON.containsMatchIn(s)) true else return null
            return call("torch", JSONObject().put("on", on))
        }
        if (DND_WORD.containsMatchIn(s)) {
            val on = if (OFF.containsMatchIn(s)) false else if (ON.containsMatchIn(s)) true else return null
            return call("set_dnd", JSONObject().put("on", on))
        }
        val raw = OPEN_POST.find(s)?.groupValues?.get(1) ?: OPEN_PRE.find(s)?.groupValues?.get(1) ?: return null
        val name = raw.replace(Regex("\\b(app|the)\\b|ऐप|मेरा|मेरी"), " ").replace(Regex("\\s+"), " ").trim()
        if (name.length < 2 || name.all { it.isDigit() }) return null
        return call("open_app", JSONObject().put("app", name))
    }
}
