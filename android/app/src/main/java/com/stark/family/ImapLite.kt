package com.stark.family

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.nio.charset.Charset
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * M27: a small read-only IMAP client, so the assistant can say "3 unread mails, from A about B" without Google sign-in.
 * Works with any provider that has IMAP (Gmail with an App Password, Outlook, Yahoo, Zoho...).
 *
 * Read-only on purpose: it uses EXAMINE (not SELECT) and BODY.PEEK, so nothing is marked as read, moved or deleted, and it
 * has no code to send mail. The connection is TLS with the certificate's host name checked.
 * The parsing code (headers, RFC 2047 words, MIME parts, base64 / quoted-printable) is pure Kotlin and is mirrored in
 * tools/offline_check/m27_check.py, which runs it against a fake IMAP server.
 */
object ImapLite {
    class Msg(val seq: Int, val from: String, val subject: String, val date: String)

    class Resp(val ok: Boolean, val status: String, val blocks: List<String>)

    private val LATIN1: Charset = Charsets.ISO_8859_1

    // ---------------- connection ----------------

    fun open(host: String, port: Int, tls: Boolean): Session {
        val raw = Socket()
        raw.connect(InetSocketAddress(host, port), 10_000)
        raw.soTimeout = 20_000
        val sock: Socket = if (tls) {
            val s = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket
            s.startHandshake()
            if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.session)) {
                s.close()
                throw IOException("TLS: certificate does not match $host")
            }
            s
        } else raw
        return Session(sock)
    }

    class Session(private val sock: Socket) : AutoCloseable {
        private val inp: InputStream = sock.getInputStream().buffered()
        private val out: OutputStream = sock.getOutputStream()
        private var counter = 0

        fun readLine(): String? {
            val b = ByteArrayOutputStream()
            while (true) {
                val c = inp.read()
                if (c < 0) return if (b.size() == 0) null else String(b.toByteArray(), LATIN1)
                if (c == '\n'.code) break
                b.write(c)
            }
            val bytes = b.toByteArray()
            val n = if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes.size - 1 else bytes.size
            return String(bytes, 0, n, LATIN1)
        }

        private fun readExact(n: Int): String {
            val buf = ByteArray(n)
            var got = 0
            while (got < n) {
                val r = inp.read(buf, got, n - got)
                if (r < 0) throw IOException("connection closed inside a literal")
                got += r
            }
            return String(buf, LATIN1)
        }

        fun greeting(): String = readLine() ?: throw IOException("the mail server said nothing")

        /** Sends one command and reads everything up to its tagged reply. Literals ({n}) are joined into the block they belong to. */
        fun command(cmd: String): Resp {
            val tag = "a${++counter}"
            out.write("$tag $cmd\r\n".toByteArray(LATIN1))
            out.flush()
            val blocks = mutableListOf<String>()
            while (true) {
                var line = readLine() ?: throw IOException("connection closed")
                val sb = StringBuilder(line)
                while (true) {
                    val m = LITERAL.find(line) ?: break
                    val len = m.groupValues[1].toInt()
                    if (len > 2_000_000) throw IOException("literal too big")
                    sb.append("\r\n").append(readExact(len))
                    line = readLine() ?: break
                    sb.append(line)
                }
                val text = sb.toString()
                if (text.startsWith("$tag ")) {
                    val status = text.substring(tag.length + 1)
                    return Resp(status.startsWith("OK"), status, blocks)
                }
                blocks.add(text)
            }
        }

        fun login(user: String, pass: String) {
            val r = command("LOGIN ${quote(user)} ${quote(pass)}")
            if (!r.ok) throw IOException("AUTH: " + r.status)
        }

        /** Read-only: EXAMINE never changes flags. */
        fun examine(folder: String = "INBOX") {
            val r = command("EXAMINE ${quote(folder)}")
            if (!r.ok) throw IOException("folder: " + r.status)
        }

        fun search(criteria: String): List<Int> {
            val r = command("SEARCH $criteria")
            if (!r.ok) throw IOException("search: " + r.status)
            val ids = mutableListOf<Int>()
            for (b in r.blocks) {
                if (b.startsWith("* SEARCH")) b.removePrefix("* SEARCH").trim().split(' ').mapNotNullTo(ids) { it.toIntOrNull() }
            }
            return ids
        }

        fun headers(ids: List<Int>): List<Msg> {
            if (ids.isEmpty()) return emptyList()
            val r = command("FETCH ${ids.joinToString(",")} (BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE)])")
            if (!r.ok) throw IOException("fetch: " + r.status)
            val out = mutableListOf<Msg>()
            for (b in r.blocks) {
                val seq = FETCH_SEQ.find(b)?.groupValues?.get(1)?.toIntOrNull() ?: continue
                val h = parseHeaders(literalOf(b))
                out.add(Msg(seq, shortFrom(decodeWords(h["from"].orEmpty())), decodeWords(h["subject"].orEmpty()).ifBlank { "(बिना विषय)" }, h["date"].orEmpty()))
            }
            return out.sortedByDescending { it.seq }
        }

        /** The first [maxBytes] of one message, as a readable text. */
        fun bodyText(id: Int, maxBytes: Int = 12000): String {
            val r = command("FETCH $id (BODY.PEEK[]<0.$maxBytes>)")
            if (!r.ok) throw IOException("fetch: " + r.status)
            val b = r.blocks.firstOrNull { FETCH_SEQ.containsMatchIn(it) } ?: return ""
            return readableText(literalOf(b))
        }

        fun logout() {
            try { command("LOGOUT") } catch (e: Exception) { /* closing anyway */ }
        }

        override fun close() {
            try { sock.close() } catch (e: Exception) { /* nothing to do */ }
        }
    }

    private val LITERAL = Regex("\\{(\\d+)\\}$")
    private val FETCH_SEQ = Regex("^\\* (\\d+) FETCH")

    fun quote(s: String): String {
        if (s.any { it.code !in 32..126 }) throw IOException("only plain ASCII in the user name / password")
        return "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }

    /** Text of the (first) literal inside a FETCH block. */
    fun literalOf(block: String): String {
        val m = Regex("\\{(\\d+)\\}\r\n").find(block) ?: return ""
        val len = m.groupValues[1].toInt()
        val start = m.range.last + 1
        return block.substring(start, minOf(block.length, start + len))
    }

    // ---------------- headers ----------------

    /** Splits "Name: value" lines (folded lines joined). Names are lower-cased. Stops at the first blank line. */
    fun parseHeaders(raw: String): Map<String, String> {
        val map = LinkedHashMap<String, String>()
        var name: String? = null
        for (line in raw.split("\r\n", "\n")) {
            if (line.isEmpty()) break
            if ((line[0] == ' ' || line[0] == '\t') && name != null) {
                map[name] = map[name] + " " + line.trim()
            } else {
                val i = line.indexOf(':')
                if (i <= 0) continue
                name = line.substring(0, i).trim().lowercase()
                if (!map.containsKey(name)) map[name] = line.substring(i + 1).trim() else name = null
            }
        }
        return map
    }

    private fun asText(s: String): String {
        // Headers that carry raw 8-bit text: try UTF-8 first, else leave as Latin-1.
        if (s.all { it.code < 128 }) return s
        return try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(s.toByteArray(LATIN1))).toString()
        } catch (e: Exception) {
            s
        }
    }

    private val WORD = Regex("=\\?([^?\\s]+)\\?([bBqQ])\\?([^?]*)\\?=")

    private fun charsetOf(name: String): Charset = try { Charset.forName(name.substringBefore('*')) } catch (e: Exception) { Charsets.UTF_8 }

    fun qpBytes(s: String, header: Boolean): ByteArray {
        val out = ByteArrayOutputStream()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '=' && i + 1 < s.length && (s[i + 1] == '\r' || s[i + 1] == '\n') -> {
                    i += if (s[i + 1] == '\r' && i + 2 < s.length && s[i + 2] == '\n') 3 else 2
                    continue
                }
                c == '=' && i + 2 < s.length && s[i + 1].isHex() && s[i + 2].isHex() -> {
                    out.write(s.substring(i + 1, i + 3).toInt(16))
                    i += 3
                    continue
                }
                header && c == '_' -> out.write(' '.code)
                else -> out.write(c.code and 0xFF)
            }
            i++
        }
        return out.toByteArray()
    }

    private fun Char.isHex() = this in '0'..'9' || this in 'a'..'f' || this in 'A'..'F'

    /** RFC 2047 "encoded words" (=?UTF-8?B?...?=) in headers. */
    fun decodeWords(raw: String): String {
        val joined = raw.replace(Regex("(\\?=)\\s+(=\\?)"), "$1$2")
        if (!WORD.containsMatchIn(joined)) return asText(joined).trim()
        val sb = StringBuilder()
        var last = 0
        for (m in WORD.findAll(joined)) {
            sb.append(asText(joined.substring(last, m.range.first)))
            val cs = charsetOf(m.groupValues[1])
            val bytes = try {
                if (m.groupValues[2].equals("b", true)) java.util.Base64.getMimeDecoder().decode(m.groupValues[3])
                else qpBytes(m.groupValues[3], header = true)
            } catch (e: Exception) {
                m.value.toByteArray(LATIN1)
            }
            sb.append(String(bytes, cs))
            last = m.range.last + 1
        }
        sb.append(asText(joined.substring(last)))
        return sb.toString().trim()
    }

    /** "Name <a@b.c>" -> "Name"; a bare address stays as it is. */
    fun shortFrom(from: String): String {
        val m = Regex("^\\s*\"?([^\"<]*?)\"?\\s*<([^>]*)>").find(from)
        if (m != null) return m.groupValues[1].trim().ifEmpty { m.groupValues[2].trim() }
        return from.trim().trim('<', '>')
    }

    // ---------------- message body ----------------

    private fun param(headerValue: String, name: String): String? {
        val m = Regex("(?i)\\b$name\\s*=\\s*(\"([^\"]*)\"|([^;\\s]+))").find(headerValue) ?: return null
        return m.groupValues[2].ifEmpty { m.groupValues[3] }
    }

    private fun splitMessage(raw: String): Pair<Map<String, String>, String> {
        val i = raw.indexOf("\r\n\r\n")
        val j = raw.indexOf("\n\n")
        val cut = when {
            i >= 0 && (j < 0 || i < j) -> i + 4
            j >= 0 -> j + 2
            else -> raw.length
        }
        return parseHeaders(raw.substring(0, cut)) to raw.substring(cut)
    }

    private fun decodeBody(body: String, cte: String, charset: String?): String {
        val bytes: ByteArray = when (cte.trim().lowercase()) {
            "base64" -> {
                // '=' padding is optional for Java's decoder; a cut-off tail of 1 leftover character cannot be decoded, so drop it
                val clean = body.filter { it.isLetterOrDigit() || it == '+' || it == '/' }
                val usable = if (clean.length % 4 == 1) clean.dropLast(1) else clean
                try { java.util.Base64.getDecoder().decode(usable) } catch (e: Exception) { ByteArray(0) }
            }
            "quoted-printable" -> qpBytes(body, header = false)
            else -> body.toByteArray(LATIN1)
        }
        if (charset != null) return String(bytes, charsetOf(charset))
        return try {
            Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
        } catch (e: Exception) {
            String(bytes, LATIN1)
        }
    }

    fun htmlToText(html: String): String {
        var s = html.replace(Regex("(?is)<(style|script|head)[^>]*>.*?</\\1>"), " ")
        s = s.replace(Regex("(?i)<br\\s*/?>|</p>|</div>|</tr>|</li>|</h[1-6]>"), "\n")
        s = s.replace(Regex("<[^>]+>"), " ")
        s = s.replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        s = Regex("&#(\\d{1,6});").replace(s) { m -> String(java.lang.Character.toChars(m.groupValues[1].toInt().coerceIn(32, 0x10FFFF))) }
        return s.lines().map { it.replace(Regex("\\s+"), " ").trim() }.filter { it.isNotEmpty() }.joinToString("\n")
    }

    /** First text/plain and first text/html found in the message (walks multipart parts). */
    private fun collect(raw: String, depth: Int = 0): Pair<String?, String?> {
        val (h, body) = splitMessage(raw)
        val ctype = h["content-type"] ?: "text/plain"
        val lower = ctype.lowercase()
        if (lower.startsWith("multipart/") && depth < 5) {
            val boundary = param(ctype, "boundary") ?: return null to null
            var plain: String? = null
            var html: String? = null
            for (part in body.split("--$boundary").drop(1)) {
                if (part.startsWith("--")) break
                val (p, hh) = collect(part.removePrefix("\r\n").removePrefix("\n"), depth + 1)
                if (plain == null) plain = p
                if (html == null) html = hh
            }
            return plain to html
        }
        if (h["content-disposition"]?.lowercase()?.startsWith("attachment") == true) return null to null
        val text = decodeBody(body, h["content-transfer-encoding"].orEmpty(), param(ctype, "charset"))
        return when {
            lower.startsWith("text/html") -> null to text
            lower.startsWith("text/plain") -> text to null
            else -> null to null
        }
    }

    /** The readable text of a (possibly cut-off) raw message. */
    fun readableText(raw: String): String {
        val (plain, html) = collect(raw)
        val text = plain?.takeIf { it.isNotBlank() } ?: html?.let { htmlToText(it) } ?: ""
        return text.replace("\r\n", "\n").lines().map { it.trimEnd() }.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
    }
}
