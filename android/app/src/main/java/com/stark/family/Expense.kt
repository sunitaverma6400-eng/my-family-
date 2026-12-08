package com.stark.family

import java.util.Locale

/**
 * M26: reads bank / UPI / card SMS and adds them up. Pure Kotlin (no Android classes), so
 * tools/offline_check/m26_check.py can run the same patterns on sample messages.
 *
 * Only messages from a sender ID that contains letters (AX-HDFCBK, SBIUPI...) are looked at, never a person's number.
 * OTP, due-date, offer, failed and "will be debited" messages are skipped. Only totals and merchant names come out;
 * the SMS text itself is never returned or sent anywhere.
 */
object Expense {
    class Txn(val debit: Boolean, val amount: Double, val party: String)

    private val AMOUNT = Regex("(?:rs\\.?|inr|₹)\\s*([0-9][0-9,]*(?:\\.[0-9]{1,2})?)", RegexOption.IGNORE_CASE)

    private val SKIP = Regex(
        "otp|one time password|do not share|never share|\\bdue\\b|minimum|statement|outstanding|will be debited|will be charged|" +
            "request|mandate|declined|failed|unsuccessful|reversed|insufficient|\\boffer|\\bloan\\b|\\bemi\\b|cashback|\\bwin\\b|" +
            "\\bapply\\b|click|http|pre-approved",
        RegexOption.IGNORE_CASE,
    )

    private val BANKISH = Regex("a/c|\\bac\\b|acct|account|card|upi|vpa|wallet|\\btxn\\b|neft|imps|rtgs|\\batm\\b", RegexOption.IGNORE_CASE)
    private val STRONG_DEBIT = Regex("debited|\\bspent\\b|withdrawn|purchase|deducted|\\bdebit\\b", RegexOption.IGNORE_CASE)
    private val CREDIT = Regex("credited|received|deposited|\\bcredit\\b|refund", RegexOption.IGNORE_CASE)
    private val WEAK_DEBIT = Regex("\\bpaid\\b|\\bsent\\b|payment of", RegexOption.IGNORE_CASE)

    private const val NAME = "([A-Za-z0-9][A-Za-z0-9 .&_@'-]{2,28}?)"
    private const val END = "(?=\\s+(?:on|ref\\w*|utr|txn|upi|avl|bal|if|call|not|from|using|via|is|has|a/c|ac|acct)\\b|[.,;:()]|\\s*$)"
    private val TO = Regex("(?:\\bto\\s+(?:vpa\\s+)?|\\bat\\s+)$NAME$END", RegexOption.IGNORE_CASE)
    private val FROM = Regex("\\bfrom\\s+(?:vpa\\s+)?$NAME$END", RegexOption.IGNORE_CASE)
    private val BY_VPA = Regex("\\bby\\s+vpa\\s+$NAME$END", RegexOption.IGNORE_CASE)
    private val BEFORE_CREDITED = Regex("([A-Za-z][A-Za-z .&'-]{2,28}?)\\s+credited", RegexOption.IGNORE_CASE)
    private val NOT_A_PARTY = Regex("^(your|a/c|ac|acct|account|card|bank|xx|x{2,}|vpa)\\b", RegexOption.IGNORE_CASE)

    private fun cleanParty(raw: String?): String {
        val p = raw?.replace(Regex("\\s+"), " ")?.trim()?.trim('.', '-', '@') ?: return ""
        if (p.length < 3 || NOT_A_PARTY.containsMatchIn(p) || p.all { it.isDigit() }) return ""
        return p.uppercase(Locale.ROOT)
    }

    fun parse(address: String, body: String): Txn? {
        if (address.none { it.isLetter() }) return null
        if (SKIP.containsMatchIn(body) || !BANKISH.containsMatchIn(body)) return null
        val m = AMOUNT.find(body) ?: return null
        val amount = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        if (amount < 1.0 || amount > 1.0e8) return null
        val debit = when {
            STRONG_DEBIT.containsMatchIn(body) -> true
            CREDIT.containsMatchIn(body) -> false
            WEAK_DEBIT.containsMatchIn(body) -> true
            else -> return null
        }
        val party = if (debit) {
            cleanParty(TO.find(body)?.groupValues?.get(1)).ifEmpty { cleanParty(BEFORE_CREDITED.find(body)?.groupValues?.get(1)) }
        } else {
            cleanParty(FROM.find(body)?.groupValues?.get(1)).ifEmpty { cleanParty(BY_VPA.find(body)?.groupValues?.get(1)) }
        }
        return Txn(debit, amount, party)
    }

    fun rupees(x: Double): String =
        if (x >= 1.0e5) String.format(Locale.US, "₹%.2f लाख", x / 1.0e5) else "₹" + String.format(Locale.US, "%,d", Math.round(x))

    fun summary(txns: List<Txn>, days: Int): String {
        if (txns.isEmpty()) return "💸 पिछले $days दिन में बैंक/UPI के कोई लेन-देन वाले SMS नहीं मिले।"
        val spent = txns.filter { it.debit }
        val got = txns.filter { !it.debit }
        val out = spent.sumOf { it.amount }
        val inn = got.sumOf { it.amount }
        val lines = mutableListOf("💸 पिछले $days दिन (बैंक/UPI SMS से):")
        lines.add("ख़र्च: ${rupees(out)} (${spent.size} लेन-देन), आमदनी: ${rupees(inn)} (${got.size})")
        if (spent.isNotEmpty()) lines.add("रोज़ का औसत ख़र्च: ${rupees(out / days)}; सबसे बड़ा एक ख़र्च: ${rupees(spent.maxOf { it.amount })}")
        val top = spent.filter { it.party.isNotEmpty() }.groupBy { it.party }
            .map { it.key to it.value.sumOf { t -> t.amount } }.sortedByDescending { it.second }.take(5)
        if (top.isNotEmpty()) {
            lines.add("सबसे ज़्यादा जहाँ गया:")
            top.forEach { lines.add("• ${it.first}: ${rupees(it.second)}") }
        }
        val unknown = spent.count { it.party.isEmpty() }
        if (unknown > 0) lines.add("($unknown ख़र्चों में पाने वाले का नाम SMS में नहीं था)")
        lines.add("(सिर्फ़ वे SMS गिने जिनमें ₹/Rs/INR की रक़म और debit/credit शब्द हैं। OTP, बिल की याद, ऑफ़र, फ़ेल हुए लेन-देन छोड़े। बैंक के असली स्टेटमेंट से मिलाइए।)")
        return lines.joinToString("\n")
    }
}
