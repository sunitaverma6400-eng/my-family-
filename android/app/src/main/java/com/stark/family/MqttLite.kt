package com.stark.family

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.SocketTimeoutException
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/**
 * M27: a minimal MQTT 3.1.1 client for a home broker (Mosquitto, Home Assistant's add-on, HiveMQ...).
 * It can connect, publish (QoS 0), and subscribe to read the retained / next messages. Nothing more: no QoS 1-2, no will, no sessions.
 *
 * A raw socket is not covered by Android's cleartext-HTTP rule, so a LAN broker on port 1883 works; with TLS the certificate's
 * host name is checked. The packet code is mirrored in tools/offline_check/m27_check.py and tested against a fake broker.
 */
object MqttLite {
    class Packet(val type: Int, val flags: Int, val body: ByteArray)

    fun remainingLength(n: Int): ByteArray {
        require(n in 0..268_435_455)
        val out = ByteArrayOutputStream()
        var x = n
        do {
            var digit = x % 128
            x /= 128
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
        return out.toByteArray()
    }

    private fun str(s: String): ByteArray {
        val b = s.toByteArray(Charsets.UTF_8)
        require(b.size <= 65535)
        return byteArrayOf((b.size shr 8).toByte(), (b.size and 0xFF).toByte()) + b
    }

    private fun packet(first: Int, body: ByteArray): ByteArray = byteArrayOf(first.toByte()) + remainingLength(body.size) + body

    fun connect(clientId: String, user: String, pass: String, keepAlive: Int = 30): ByteArray {
        var flags = 0x02 // clean session
        if (user.isNotEmpty()) flags = flags or 0x80
        if (user.isNotEmpty() && pass.isNotEmpty()) flags = flags or 0x40
        var body = str("MQTT") + byteArrayOf(4, flags.toByte(), (keepAlive shr 8).toByte(), (keepAlive and 0xFF).toByte()) + str(clientId)
        if (user.isNotEmpty()) body += str(user)
        if (user.isNotEmpty() && pass.isNotEmpty()) body += str(pass)
        return packet(0x10, body)
    }

    fun publish(topic: String, payload: ByteArray, retain: Boolean): ByteArray = packet(0x30 or (if (retain) 1 else 0), str(topic) + payload)

    fun subscribe(id: Int, topic: String): ByteArray = packet(0x82, byteArrayOf((id shr 8).toByte(), (id and 0xFF).toByte()) + str(topic) + byteArrayOf(0))

    val PINGREQ: ByteArray = byteArrayOf(0xC0.toByte(), 0)
    val DISCONNECT: ByteArray = byteArrayOf(0xE0.toByte(), 0)

    fun readPacket(inp: InputStream): Packet {
        val first = inp.read()
        if (first < 0) throw IOException("broker closed the connection")
        var mult = 1
        var len = 0
        var i = 0
        while (true) {
            val b = inp.read()
            if (b < 0) throw IOException("broker closed the connection")
            len += (b and 0x7F) * mult
            if (b and 0x80 == 0) break
            mult *= 128
            if (++i >= 4) throw IOException("bad packet length")
        }
        if (len > 1_000_000) throw IOException("packet too big")
        val body = ByteArray(len)
        var got = 0
        while (got < len) {
            val r = inp.read(body, got, len - got)
            if (r < 0) throw IOException("broker closed the connection")
            got += r
        }
        return Packet(first shr 4, first and 0x0F, body)
    }

    /** topic + payload of an incoming PUBLISH (QoS 1-2 carry a packet id, which is skipped). */
    fun parsePublish(p: Packet): Pair<String, ByteArray> {
        val tl = ((p.body[0].toInt() and 0xFF) shl 8) or (p.body[1].toInt() and 0xFF)
        val topic = String(p.body, 2, tl, Charsets.UTF_8)
        val qos = (p.flags shr 1) and 3
        val start = 2 + tl + if (qos > 0) 2 else 0
        return topic to p.body.copyOfRange(start, p.body.size)
    }

    class Client(host: String, port: Int, tls: Boolean, user: String, pass: String) : AutoCloseable {
        private val sock: Socket
        private val inp: InputStream
        private val out: OutputStream

        init {
            val raw = Socket()
            raw.connect(InetSocketAddress(host, port), 8_000)
            raw.soTimeout = 8_000
            sock = if (tls) {
                val s = (SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(raw, host, port, true) as SSLSocket
                s.startHandshake()
                if (!HttpsURLConnection.getDefaultHostnameVerifier().verify(host, s.session)) {
                    s.close()
                    throw IOException("TLS: certificate does not match $host")
                }
                s
            } else raw
            inp = sock.getInputStream().buffered()
            out = sock.getOutputStream()
            out.write(connect("stark-" + java.lang.Long.toString(System.nanoTime() % 100_000_000L, 36), user, pass))
            out.flush()
            val ack = readPacket(inp)
            if (ack.type != 2 || ack.body.size < 2) throw IOException("the broker did not answer the connection request")
            when (ack.body[1].toInt() and 0xFF) {
                0 -> Unit
                4, 5 -> throw IOException("AUTH: the broker refused the user name or password")
                else -> throw IOException("the broker refused the connection (code ${ack.body[1].toInt() and 0xFF})")
            }
        }

        /** QoS 0 publish. A PINGREQ right after it makes sure the broker has taken the message before we hang up. */
        fun publishAndConfirm(topic: String, message: String, retain: Boolean) {
            out.write(publish(topic, message.toByteArray(Charsets.UTF_8), retain))
            out.write(PINGREQ)
            out.flush()
            while (true) {
                if (readPacket(inp).type == 13) return // PINGRESP
            }
        }

        /** Subscribes and returns up to [max] (topic, text) pairs that arrive within [waitMs] (retained ones come at once). */
        fun listen(topic: String, waitMs: Int, max: Int): List<Pair<String, String>> {
            out.write(subscribe(1, topic))
            out.flush()
            val got = mutableListOf<Pair<String, String>>()
            val end = System.currentTimeMillis() + waitMs
            while (got.size < max) {
                val left = (end - System.currentTimeMillis()).toInt()
                if (left <= 0) break
                sock.soTimeout = left
                val p = try { readPacket(inp) } catch (e: SocketTimeoutException) { break }
                if (p.type == 3) {
                    val (t, payload) = parsePublish(p)
                    got.add(t to String(payload, Charsets.UTF_8))
                }
            }
            return got
        }

        override fun close() {
            try { out.write(DISCONNECT); out.flush() } catch (e: Exception) { /* closing anyway */ }
            try { sock.close() } catch (e: Exception) { /* nothing to do */ }
        }
    }
}
