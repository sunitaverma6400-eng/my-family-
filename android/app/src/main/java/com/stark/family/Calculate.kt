package com.stark.family

import java.math.BigDecimal
import java.math.MathContext
import java.math.RoundingMode

/**
 * M24: the "calculate" tool. Pure Kotlin (no Android classes), works offline.
 *
 * Understands:
 *  - arithmetic: + - * / ^ ( ) , postfix %, sqrt(x), abs(x), "×" "÷" "x" between numbers
 *  - percent in words: "20% of 500", "20% का 500", "500 + 10%", "500 - 10%"
 *  - unit conversion: "5 km to miles", "72 f to c", "2 किलो को पाउंड", "60 km/h to m/s"
 * Currency is NOT handled on purpose (rates change every day): the answer says so.
 * tools/offline_check/calc24_check.py is a Python mirror of this logic with the test sentences.
 */
object Calculate {
    data class Out(val ok: Boolean, val text: String)

    private const val CURRENCY_HINT = "करेंसी के लिए 'convert_currency' औज़ार है (🧰 में 'करेंसी बदलो'): वह ताज़ा भाव से बदलता है, मैं यहाँ अंदाज़ा नहीं लगाता।"

    fun run(raw: String): Out {
        val e = clean(raw)
        if (e.isEmpty()) return Out(false, "हिसाब लिखिए, जैसे 12*15+3, 20% of 500 या 5 km to miles")
        if (Regex("(usd|inr|eur|dollar|dollars|rupee|rupees|euro|₹|\\$|€|रुपये|रुपया|डॉलर|यूरो)").containsMatchIn(e)) {
            return Out(false, CURRENCY_HINT)
        }
        try {
            convert(e)?.let { return it }
            percentOf(e)?.let { return Out(true, it) }
            val r = math(e) ?: return Out(false, "यह हिसाब मुझे समझ नहीं आया: $raw")
            return Out(true, "${show(e)} = ${fmt(r)}")
        } catch (x: ArithmeticException) {
            return Out(false, "शून्य से भाग नहीं हो सकता।")
        } catch (x: NumberFormatException) {
            return Out(false, "यह हिसाब मुझे समझ नहीं आया: $raw")
        }
    }

    // ---------------- cleaning ----------------

    internal fun clean(raw: String): String {
        var s = raw.trim().lowercase()
        s = s.trimEnd('=', '?', ' ', '।', '.')
        s = s.replace('×', '*').replace('÷', '/').replace("**", "^")
        s = s.replace(Regex("(?<=[0-9)])\\s*x\\s*(?=[0-9(])"), "*")
        s = s.replace(Regex("(?<=[0-9]),(?=[0-9]{2,3})"), "")
        s = s.replace(Regex("\\bmultiplied by\\b|\\btimes\\b"), "*")
        s = s.replace(Regex("\\bdivided by\\b"), "/")
        s = s.replace(Regex("\\bplus\\b"), "+").replace(Regex("\\bminus\\b"), "-")
        s = s.replace(Regex("\\bpercent\\b"), "%")
        return s.replace(Regex("\\s+"), " ").trim()
    }

    private fun show(e: String) = e.replace("*", "×").replace("/", "÷")

    // ---------------- number display ----------------

    fun fmt(v: Double): String {
        if (v.isNaN() || v.isInfinite()) return "बहुत बड़ा"
        if (v == Math.rint(v) && Math.abs(v) < 1e15) return v.toLong().toString()
        val a = Math.abs(v)
        val bd = BigDecimal(v)
        val r = if (a >= 1) bd.setScale(4, RoundingMode.HALF_UP) else bd.round(MathContext(4))
        return r.stripTrailingZeros().toPlainString()
    }

    // ---------------- percent phrases ----------------

    private val PCT_OF = Regex("^([0-9]*\\.?[0-9]+) ?% ?(?:of|का|की|के) ?([0-9]*\\.?[0-9]+)$")
    private val PCT_ADD = Regex("^(.+?) ?([+-]) ?([0-9]*\\.?[0-9]+) ?%$")

    private fun percentOf(e: String): String? {
        PCT_OF.find(e)?.let { m ->
            val p = m.groupValues[1].toDouble()
            val n = m.groupValues[2].toDouble()
            return "${fmt(p)}% of ${fmt(n)} = ${fmt(p * n / 100.0)}"
        }
        PCT_ADD.find(e)?.let { m ->
            val base = math(m.groupValues[1]) ?: return null
            val p = m.groupValues[3].toDouble()
            val r = if (m.groupValues[2] == "+") base * (1 + p / 100.0) else base * (1 - p / 100.0)
            return "${fmt(base)} ${m.groupValues[2]} ${fmt(p)}% = ${fmt(r)}"
        }
        return null
    }

    // ---------------- arithmetic ----------------

    private val OK = Regex("^[0-9a-z+\\-*/^().% ]{1,120}$")

    /** null = not an expression we understand. Throws ArithmeticException on division by zero. */
    internal fun math(e: String): Double? {
        if (!OK.matches(e)) return null
        val v = try { P(e.replace(" ", "")).parse() } catch (x: IllegalArgumentException) { return null }
        return if (v.isNaN() || v.isInfinite()) null else v
    }

    private class P(val s: String) {
        var i = 0

        fun parse(): Double {
            val v = expr()
            if (i != s.length) throw IllegalArgumentException("trailing")
            return v
        }

        fun peek(): Char = if (i < s.length) s[i] else '\u0000'

        fun expr(): Double {
            var v = term()
            while (peek() == '+' || peek() == '-') {
                val op = s[i++]
                val r = term()
                v = if (op == '+') v + r else v - r
            }
            return v
        }

        fun term(): Double {
            var v = unary()
            while (peek() == '*' || peek() == '/') {
                val op = s[i++]
                val r = unary()
                if (op == '/' && r == 0.0) throw ArithmeticException("div0")
                v = if (op == '*') v * r else v / r
            }
            return v
        }

        fun unary(): Double {
            if (peek() == '-') { i++; return -unary() }
            if (peek() == '+') { i++; return unary() }
            return power()
        }

        fun power(): Double {
            val b = postfix()
            if (peek() == '^') {
                i++
                val e = unary()
                return Math.pow(b, e)
            }
            return b
        }

        fun postfix(): Double {
            var v = atom()
            while (peek() == '%') { i++; v /= 100.0 }
            return v
        }

        fun atom(): Double {
            val c = peek()
            if (c == '(') {
                i++
                val v = expr()
                if (peek() != ')') throw IllegalArgumentException("paren")
                i++
                return v
            }
            if (c.isDigit() || c == '.') {
                val st = i
                while (peek().isDigit() || peek() == '.') i++
                return s.substring(st, i).toDouble()
            }
            if (c in 'a'..'z') {
                val st = i
                while (peek() in 'a'..'z') i++
                val name = s.substring(st, i)
                if (peek() != '(') throw IllegalArgumentException("fn")
                i++
                val v = expr()
                if (peek() != ')') throw IllegalArgumentException("paren")
                i++
                return when (name) {
                    "sqrt" -> if (v < 0) throw IllegalArgumentException("neg") else Math.sqrt(v)
                    "abs" -> Math.abs(v)
                    else -> throw IllegalArgumentException("fn")
                }
            }
            throw IllegalArgumentException("num")
        }
    }

    // ---------------- unit conversion ----------------

    private class U(val group: String, val factor: Double, val names: List<String>)

    private fun u(group: String, factor: Double, vararg n: String) = U(group, factor, n.toList())

    private val UNITS: List<U> = listOf(
        u("लंबाई", 1.0, "m", "meter", "meters", "metre", "metres", "मीटर"),
        u("लंबाई", 1000.0, "km", "kilometer", "kilometers", "kilometre", "kilometres", "किमी", "किलोमीटर"),
        u("लंबाई", 0.01, "cm", "centimeter", "centimeters", "सेमी"),
        u("लंबाई", 0.001, "mm", "millimeter", "millimeters"),
        u("लंबाई", 1609.344, "mile", "miles", "mi", "मील"),
        u("लंबाई", 0.9144, "yard", "yards", "yd"),
        u("लंबाई", 0.3048, "foot", "feet", "ft", "फुट", "फीट"),
        u("लंबाई", 0.0254, "inch", "inches", "इंच"),
        u("वज़न", 1.0, "kg", "kilo", "kilos", "kilogram", "kilograms", "किलो", "किग्रा"),
        u("वज़न", 0.001, "g", "gram", "grams", "ग्राम"),
        u("वज़न", 0.000001, "mg"),
        u("वज़न", 0.45359237, "lb", "lbs", "pound", "pounds", "पाउंड"),
        u("वज़न", 0.028349523125, "oz", "ounce", "ounces"),
        u("वज़न", 100.0, "quintal", "क्विंटल"),
        u("वज़न", 1000.0, "tonne", "tonnes", "टन"),
        u("आयतन", 1.0, "l", "liter", "liters", "litre", "litres", "लीटर"),
        u("आयतन", 0.001, "ml", "milliliter", "milliliters", "मिलीलीटर"),
        u("आयतन", 3.785411784, "gallon", "gallons"),
        u("आयतन", 0.2365882365, "cup", "cups"),
        u("समय", 1.0, "s", "sec", "secs", "second", "seconds", "सेकंड"),
        u("समय", 60.0, "min", "mins", "minute", "minutes", "मिनट"),
        u("समय", 3600.0, "h", "hr", "hrs", "hour", "hours", "घंटा", "घंटे"),
        u("समय", 86400.0, "day", "days", "दिन"),
        u("समय", 604800.0, "week", "weeks", "हफ्ता", "हफ्ते"),
        u("डेटा", 1.0, "byte", "bytes"),
        u("डेटा", 1024.0, "kb"),
        u("डेटा", 1048576.0, "mb"),
        u("डेटा", 1073741824.0, "gb"),
        u("डेटा", 1099511627776.0, "tb"),
        u("रफ़्तार", 1.0, "m/s", "mps"),
        u("रफ़्तार", 1000.0 / 3600.0, "km/h", "kmph", "kph", "kmh"),
        u("रफ़्तार", 0.44704, "mph"),
        u("रफ़्तार", 0.514444, "knot", "knots"),
        u("क्षेत्रफल", 1.0, "sqm"),
        u("क्षेत्रफल", 1000000.0, "sqkm"),
        u("क्षेत्रफल", 0.09290304, "sqft"),
        u("क्षेत्रफल", 4046.8564224, "acre", "acres", "एकड़"),
        u("क्षेत्रफल", 10000.0, "hectare", "hectares", "हेक्टेयर"),
        u("तापमान", 0.0, "c", "°c", "celsius", "सेल्सियस"),
        u("तापमान", 0.0, "f", "°f", "fahrenheit"),
        u("तापमान", 0.0, "k", "kelvin"),
    )

    private val BY_NAME: Map<String, U> = UNITS.flatMap { un -> un.names.map { it to un } }.toMap()
    private val CELSIUS = setOf("c", "°c", "celsius", "सेल्सियस")
    private val FAHRENHEIT = setOf("f", "°f", "fahrenheit")

    private val CONV = Regex("^(-?[0-9]*\\.?[0-9]+) ?([a-z°/\\u0900-\\u097f]+) (?:to|in|into|को|में) ([a-z°/\\u0900-\\u097f]+)$")

    private fun toCelsius(v: Double, name: String) = when (name) {
        in CELSIUS -> v
        in FAHRENHEIT -> (v - 32.0) * 5.0 / 9.0
        else -> v - 273.15
    }

    private fun fromCelsius(c: Double, name: String) = when (name) {
        in CELSIUS -> c
        in FAHRENHEIT -> c * 9.0 / 5.0 + 32.0
        else -> c + 273.15
    }

    /** null = this is not a conversion sentence. Otherwise a final answer (ok or a clear refusal). */
    private fun convert(e: String): Out? {
        val m = CONV.find(e) ?: return null
        val n = m.groupValues[1].toDouble()
        val a = m.groupValues[2]
        val b = m.groupValues[3]
        val ua = BY_NAME[a] ?: return null
        val ub = BY_NAME[b] ?: return null
        if (ua.group != ub.group) return Out(false, "$a (${ua.group}) को $b (${ub.group}) में नहीं बदल सकते।")
        val r = if (ua.group == "तापमान") fromCelsius(toCelsius(n, a), b) else n * ua.factor / ub.factor
        return Out(true, "${fmt(n)} $a = ${fmt(r)} $b")
    }
}
