package com.stark.family

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Base64
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** How a character sounds on the phone's own voice: pitch, speed, a male/female lean, and robot beeps for Dum-E and U. */
class VoiceProfile(val pitch: Float, val rate: Float, val male: Boolean, val beeps: Int = 0)

val VOICE_PROFILES: Map<String, VoiceProfile> = mapOf(
    "jarvis" to VoiceProfile(0.85f, 0.95f, true),   // calm, formal
    "friday" to VoiceProfile(1.15f, 1.05f, false),  // warm, bright
    "edith" to VoiceProfile(1.05f, 1.15f, false),   // crisp
    "vision" to VoiceProfile(0.80f, 0.85f, true),   // soft, deep
    "ultron" to VoiceProfile(0.60f, 1.00f, true),   // low, sharp
    "dume" to VoiceProfile(1.30f, 1.20f, true, 2),  // beeps + short words
    "u" to VoiceProfile(1.60f, 1.25f, false, 3),
    "karen" to VoiceProfile(1.20f, 1.00f, false),
)

private val CHARACTER_ORDER = listOf("jarvis", "friday", "edith", "vision", "ultron", "dume", "u", "karen")

/**
 * The family's voices. Each reply is cut into sentences; each sentence becomes audio (the cloud voice first when allowed,
 * the phone's own Hindi voice otherwise, so speech never stops), and is played through an AudioTrack whose loudness drives
 * the avatar's mouth (lip-sync that works for any language). Speaking can be stopped at any time.
 */
object Speaker {
    var speaking by mutableStateOf(false)
    var level by mutableFloatStateOf(0f)
    @Volatile var hindiMissing = false

    /** The Family Room's "talk speed" (1 = normal): multiplies the phone voice's speed. Reset to 1 when a scene ends. */
    @Volatile var speedMul = 1f

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var job: Job? = null
    private var tts: TextToSpeech? = null
    private val synthMutex = Mutex()
    @Volatile private var cloudFailUntil = 0L
    @Volatile private var track: AudioTrack? = null
    private val emoji = Regex("[\\uD83C-\\uDBFF\\uDC00-\\uDFFF\\u2600-\\u27BF\\u2B00-\\u2BFF]")

    /** Plain text for the voice: no markdown, links or emoji. (The relay already turns numbers and dates into spoken Hindi.) */
    fun clean(t: String): String {
        var s = t.replace(Regex("https?://\\S+"), " लिंक ")
        s = s.replace(Regex("[*_#`>|~]+"), " ")
        s = emoji.replace(s, "")
        return s.replace(Regex("\\s+"), " ").trim().take(700)
    }

    private fun splitChunks(text: String): List<String> {
        val parts = text.split(Regex("(?<=[।.!?\\n])\\s*")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = ArrayList<String>()
        var cur = StringBuilder()
        for (p in parts) {
            if (cur.isNotEmpty() && cur.length + p.length > 140) { out.add(cur.toString()); cur = StringBuilder() }
            if (cur.isNotEmpty()) cur.append(' ')
            cur.append(p)
        }
        if (cur.isNotEmpty()) out.add(cur.toString())
        return out.ifEmpty { listOf(text) }
    }

    /** The last thing spoken, for "🔁 दोहराओ". Kept in memory only. */
    @Volatile var lastId: String = ""
    @Volatile var lastText: String = ""

    fun replay(ctx: Context): Boolean {
        if (lastText.isBlank()) return false
        speak(ctx, lastId, lastText)
        return true
    }

    fun speak(ctx: Context, characterId: String, text: String, prepared: String = "") {
        val app = ctx.applicationContext
        if (!Prefs(app).voiceOn || KillSwitch.on(app)) return
        val spoken = clean(prepared.ifBlank { text })
        if (spoken.isBlank()) return
        lastId = characterId
        lastText = spoken
        stop()
        speaking = true  // set at once: whoever calls awaitDone() right after speak() must not see a gap
        job = scope.launch {
            speaking = true
            try {
                speakAll(app, characterId, spoken)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
            } finally {
                speaking = false
                level = 0f
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
        try { track?.pause(); track?.flush() } catch (_: Exception) { }
        try { tts?.stop() } catch (_: Exception) { }
        speaking = false
        level = 0f
    }

    /** Waits until the current speech has ended (or the time is up). */
    suspend fun awaitDone(timeoutMs: Long) {
        withTimeoutOrNull(timeoutMs) { while (speaking) delay(100) }
    }

    // ---------------- engine ----------------

    private suspend fun engine(ctx: Context): TextToSpeech? {
        tts?.let { return it }
        val ready = CompletableDeferred<Boolean>()
        var created: TextToSpeech? = null
        withContext(Dispatchers.Main) {
            created = TextToSpeech(ctx.applicationContext) { status -> ready.complete(status == TextToSpeech.SUCCESS) }
        }
        val ok = withTimeoutOrNull(8_000L) { ready.await() } ?: false
        val e = created
        if (!ok || e == null) {
            try { e?.shutdown() } catch (_: Exception) { }
            return null
        }
        val r = e.setLanguage(Locale("hi", "IN"))
        hindiMissing = r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED
        if (hindiMissing) {
            Handler(Looper.getMainLooper()).post {
                Toast.makeText(ctx.applicationContext, "फ़ोन में हिंदी आवाज़ का डेटा नहीं है। Settings → Text-to-speech → Google → भाषा → हिंदी (भारत) डाउनलोड कीजिए।", Toast.LENGTH_LONG).show()
            }
        }
        tts = e
        return e
    }

    /** Installed offline Hindi voices (names), for the voice picker in settings. */
    suspend fun voiceNames(ctx: Context): List<String> {
        val e = engine(ctx) ?: return emptyList()
        return hindiVoices(e).map { it.name }
    }

    private fun hindiVoices(e: TextToSpeech): List<Voice> = try {
        (e.voices ?: emptySet()).filter { it.locale.language == "hi" && !it.isNetworkConnectionRequired }.sortedBy { it.name }
    } catch (_: Exception) {
        emptyList()
    }

    private fun pickVoice(ctx: Context, e: TextToSpeech, id: String): Voice? {
        val vs = hindiVoices(e)
        if (vs.isEmpty()) return null
        val chosen = Prefs(ctx).voiceName(id)
        vs.firstOrNull { it.name == chosen }?.let { return it }
        return vs[CHARACTER_ORDER.indexOf(id).coerceAtLeast(0) % vs.size]
    }

    private class Pcm(val data: ByteArray, val rate: Int, val channels: Int)

    private suspend fun speakAll(ctx: Context, id: String, text: String) {
        val p = Prefs(ctx)
        val prof = VOICE_PROFILES[id]
        if (prof != null && prof.beeps > 0) play(beeps(prof.beeps, id))
        val cloud = p.voiceEngine == "auto"
        val dev = engine(ctx)
        val chunks = splitChunks(text)

        suspend fun synth(chunk: String): Pcm? {
            if (cloud) synthCloud(ctx, id, chunk)?.let { return it }
            val e = dev ?: return null
            return synthMutex.withLock { synthDevice(ctx, e, id, chunk) }
        }

        coroutineScope {
            var next: Deferred<Pcm?>? = async { synth(chunks[0]) }
            for (i in chunks.indices) {
                val cur = next?.await()
                next = if (i + 1 < chunks.size) async { synth(chunks[i + 1]) } else null
                if (cur != null) play(cur)
                else if (dev != null) speakDirect(ctx, dev, id, chunks[i])
            }
        }
    }

    // ---------------- cloud voice (relay /tts) ----------------

    private suspend fun synthCloud(ctx: Context, id: String, chunk: String): Pcm? {
        if (System.currentTimeMillis() < cloudFailUntil) return null
        val p = Prefs(ctx)
        val j = RelayClient().ttsQuick(p.relayUrl, p.token, id, chunk)
        if (j == null || j.optBoolean("degraded", true) || j.optString("audio_b64").isBlank()) {
            cloudFailUntil = System.currentTimeMillis() + 10 * 60_000L  // fall back to the phone's voice and do not retry for a while
            return null
        }
        return try { Pcm(Base64.decode(j.getString("audio_b64"), Base64.DEFAULT), j.optInt("sample_rate", 24_000), 1) } catch (_: Exception) { null }
    }

    // ---------------- phone voice ----------------

    private fun configure(ctx: Context, e: TextToSpeech, id: String) {
        val prof = VOICE_PROFILES[id] ?: VoiceProfile(1f, 1f, true)
        pickVoice(ctx, e, id)?.let { e.voice = it }
        e.setPitch(prof.pitch)
        e.setSpeechRate((prof.rate * Prefs(ctx).voiceSpeed * speedMul).coerceIn(0.4f, 2.5f))
    }

    private fun progressListener(uid: String, done: CompletableDeferred<Boolean>) = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) { }
        override fun onDone(utteranceId: String?) { if (utteranceId == uid) done.complete(true) }
        @Suppress("OVERRIDE_DEPRECATION")
        override fun onError(utteranceId: String?) { if (utteranceId == uid) done.complete(false) }
        override fun onError(utteranceId: String?, errorCode: Int) { if (utteranceId == uid) done.complete(false) }
    }

    private suspend fun synthDevice(ctx: Context, e: TextToSpeech, id: String, chunk: String): Pcm? {
        val file = File(ctx.cacheDir, "tts_" + System.nanoTime() + ".wav")
        val uid = "u" + System.nanoTime()
        val done = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            configure(ctx, e, id)
            e.setOnUtteranceProgressListener(progressListener(uid, done))
            if (e.synthesizeToFile(chunk, Bundle(), file, uid) != TextToSpeech.SUCCESS) done.complete(false)
        }
        val ok = withTimeoutOrNull(20_000L) { done.await() } ?: false
        val pcm = if (ok) parseWav(file) else null
        file.delete()
        return pcm
    }

    /** Used only if the engine cannot write audio files: speaks directly (the mouth is then animated by a gentle pulse). */
    private suspend fun speakDirect(ctx: Context, e: TextToSpeech, id: String, chunk: String) {
        val uid = "d" + System.nanoTime()
        val done = CompletableDeferred<Boolean>()
        withContext(Dispatchers.Main) {
            configure(ctx, e, id)
            e.setOnUtteranceProgressListener(progressListener(uid, done))
            if (e.speak(chunk, TextToSpeech.QUEUE_FLUSH, null, uid) != TextToSpeech.SUCCESS) done.complete(false)
        }
        var t = 0.0
        withTimeoutOrNull(25_000L) {
            while (!done.isCompleted) {
                level = (0.35 + 0.25 * sin(t)).toFloat()
                t += 0.9
                delay(80)
            }
        }
    }

    private fun parseWav(f: File): Pcm? {
        if (!f.exists() || f.length() < 100) return null
        val b = f.readBytes()
        if (b.size < 44 || String(b, 0, 4, Charsets.US_ASCII) != "RIFF" || String(b, 8, 4, Charsets.US_ASCII) != "WAVE") return null
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        var pos = 12
        var rate = 0
        var ch = 0
        var bits = 0
        var fmt = 0
        while (pos + 8 <= b.size) {
            val name = String(b, pos, 4, Charsets.US_ASCII)
            val size = bb.getInt(pos + 4)
            if (name == "fmt " && pos + 24 <= b.size) {
                fmt = bb.getShort(pos + 8).toInt()
                ch = bb.getShort(pos + 10).toInt()
                rate = bb.getInt(pos + 12)
                bits = bb.getShort(pos + 22).toInt()
            } else if (name == "data") {
                if (fmt != 1 || bits != 16 || rate <= 0 || ch !in 1..2) return null
                val start = pos + 8
                val end = if (size <= 0 || start + size > b.size) b.size else start + size
                return Pcm(b.copyOfRange(start, end), rate, ch)
            }
            if (size < 0) return null
            pos += 8 + size + (size and 1)
        }
        return null
    }

    // ---------------- playback + mouth ----------------

    private fun beeps(n: Int, id: String): Pcm {
        val rate = 16_000
        val base = if (id == "u") 1100.0 else 700.0
        val out = ByteBuffer.allocate(n * (rate * 100 / 1000) * 2).order(ByteOrder.LITTLE_ENDIAN)
        for (k in 0 until n) {
            val f = base + k * (if (id == "u") 300.0 else 200.0)
            val len = rate * 70 / 1000
            for (i in 0 until rate * 100 / 1000) {
                val v = if (i < len) (sin(2 * PI * f * i / rate) * 9000 * (1.0 - i.toDouble() / len * 0.4)).toInt() else 0
                out.putShort(v.toShort())
            }
        }
        return Pcm(out.array(), rate, 1)
    }

    private suspend fun play(pcm: Pcm): Unit = withContext(Dispatchers.IO) {
        val chan = if (pcm.channels == 2) AudioFormat.CHANNEL_OUT_STEREO else AudioFormat.CHANNEL_OUT_MONO
        val minBuf = AudioTrack.getMinBufferSize(pcm.rate, chan, AudioFormat.ENCODING_PCM_16BIT)
        val t = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT).setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build(),
            )
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(pcm.rate).setChannelMask(chan).build())
            .setBufferSizeInBytes(maxOf(minBuf, pcm.rate / 5 * 2 * pcm.channels))
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        track = t
        val slice = pcm.rate * pcm.channels * 2 / 25 // 40 ms of audio
        var off = 0
        try {
            t.play()
            while (off < pcm.data.size && isActive) {
                val n = minOf(slice, pcm.data.size - off)
                level = level * 0.4f + loudness(pcm.data, off, n) * 0.6f
                t.write(pcm.data, off, n)
                off += n
            }
            if (isActive) delay(160) // let the last bit finish
        } finally {
            level = 0f
            try { t.stop() } catch (_: Exception) { }
            t.release()
            if (track === t) track = null
        }
        Unit
    }

    private fun loudness(d: ByteArray, off: Int, n: Int): Float {
        var s = 0.0
        var c = 0
        var i = off
        while (i + 1 < off + n) {
            val v = ((d[i + 1].toInt() shl 8) or (d[i].toInt() and 0xFF)).toShort().toInt()
            s += v.toDouble() * v
            c++
            i += 2
        }
        if (c == 0) return 0f
        return (sqrt(s / c) / 32768.0 * 5.0).toFloat().coerceIn(0f, 1f)
    }
}

/** What the microphone heard, where it came from ("whisper" or "device"), and the reason if nothing came out. */
class Heard(val text: String, val source: String, val error: String = "", val note: String = "")

/**
 * Listening. Primary: record with an end-of-speech detector and have Whisper (through the user's relay) write it down, with
 * the user's own vocabulary as a hint. Fallback: the phone's own Hindi recogniser. Nothing is stored.
 */
object Ears {
    var listening by mutableStateOf(false)

    fun hasMic(ctx: Context) = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    suspend fun listen(ctx: Context, maxMs: Long = 15_000L): Heard {
        val app = ctx.applicationContext
        val p = Prefs(app)
        if (!hasMic(app)) return Heard("", "", "माइक की अनुमति नहीं है (⚙ → अनुमतियाँ)।")
        Speaker.stop()
        listening = true
        WakeService.pauseNow()
        delay(350) // give the wake-word listener time to let go of the microphone
        try {
            var note = ""
            if (p.sttEngine != "device") {
                val wav = recordWav(maxMs) ?: return Heard("", "", "कुछ सुनाई नहीं दिया।")
                val t = transcribe(app, wav)
                if (t != null) return Heard(t, "whisper")
                if (p.sttEngine == "whisper") return Heard("", "", "आवाज़ पहचानने वाला सर्वर अभी व्यस्त है।")
                note = "सर्वर से पहचान नहीं हुई; अब फ़ोन की अपनी पहचान से सुन रहा हूँ, कृपया दोबारा बोलिए।"
            }
            val d = listenDevice(app, maxMs)
            return if (note.isEmpty()) d else Heard(d.text, d.source, d.error, note)
        } finally {
            listening = false
        }
    }

    private fun lang(p: Prefs): String = when (p.language) { "en" -> "en"; "auto" -> "auto"; else -> "hi" }

    private suspend fun transcribe(ctx: Context, wav: ByteArray): String? {
        val p = Prefs(ctx)
        val vocab = (p.vocab.split(',').map { it.trim() }.filter { it.isNotEmpty() } + Characters.all.map { it.name }).distinct()
        val j = RelayClient().stt(p.relayUrl, p.token, Base64.encodeToString(wav, Base64.NO_WRAP), lang(p), vocab) ?: return null
        if (j.optBoolean("degraded", true)) return null
        return j.optString("text").trim()
    }

    private fun wavOf(pcm: ByteArray, rate: Int): ByteArray {
        val bb = ByteBuffer.allocate(44 + pcm.size).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray()).putInt(36 + pcm.size).put("WAVE".toByteArray()).put("fmt ".toByteArray())
        bb.putInt(16).putShort(1).putShort(1).putInt(rate).putInt(rate * 2).putShort(2).putShort(16)
        bb.put("data".toByteArray()).putInt(pcm.size).put(pcm)
        return bb.array()
    }

    /** Records until the speaker stops (1.2 s of quiet), gives up after 7 s of silence, never longer than [maxMs]. */
    private suspend fun recordWav(maxMs: Long): ByteArray? = withContext(Dispatchers.IO) {
        val rate = 16_000
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = try {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(minBuf, rate))
        } catch (e: Exception) {
            return@withContext null
        }
        if (rec.state != AudioRecord.STATE_INITIALIZED) {
            rec.release()
            return@withContext null
        }
        val out = ByteArrayOutputStream()
        val frame = ShortArray(rate / 50) // 20 ms
        val preroll = ArrayDeque<ByteArray>()
        var started = false
        var silence = 0
        var elapsed = 0
        var floor = 0.0
        var calib = 0
        try {
            rec.startRecording()
            while (isActive && elapsed < maxMs) {
                val n = rec.read(frame, 0, frame.size)
                if (n <= 0) break
                elapsed += 20
                var s = 0.0
                for (i in 0 until n) s += frame[i].toDouble() * frame[i]
                val rms = sqrt(s / n)
                val bytes = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN).also { it.asShortBuffer().put(frame, 0, n) }.array()
                if (calib < 12) {
                    floor = (floor * calib + rms) / (calib + 1)
                    calib++
                }
                val speech = calib >= 12 && rms > maxOf(floor * 3.0, 600.0)
                if (!started) {
                    preroll.addLast(bytes)
                    if (preroll.size > 8) preroll.removeFirst()
                    if (speech) {
                        started = true
                        silence = 0
                        preroll.forEach { out.write(it) }
                    } else if (elapsed > 7_000) {
                        break
                    }
                } else {
                    out.write(bytes)
                    silence = if (speech) 0 else silence + 20
                    if (silence >= 1_200) break
                }
            }
        } finally {
            try { rec.stop() } catch (_: Exception) { }
            rec.release()
        }
        if (!started || out.size() < 16_000) null else wavOf(out.toByteArray(), rate)
    }

    private fun recognizerIntent(p: Prefs, partial: Boolean): android.content.Intent =
        android.content.Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, if (p.language == "en") "en-IN" else "hi-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, partial)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)

    fun errText(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "कुछ सुनाई नहीं दिया।"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "माइक की अनुमति नहीं है।"
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "फ़ोन की आवाज़-पहचान को नेट चाहिए (हिंदी ऑफ़लाइन पैक नहीं मिला)।"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "आवाज़ पहचानने वाला अभी व्यस्त है।"
        else -> "आवाज़ पहचानने में दिक़्क़त आई ($code)।"
    }

    private suspend fun listenDevice(ctx: Context, maxMs: Long): Heard = withContext(Dispatchers.Main) {
        if (!SpeechRecognizer.isRecognitionAvailable(ctx)) return@withContext Heard("", "", "फ़ोन में आवाज़ पहचानने वाली सेवा नहीं मिली।")
        val result = CompletableDeferred<Heard>()
        val rec = SpeechRecognizer.createSpeechRecognizer(ctx)
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { }
            override fun onPartialResults(partialResults: Bundle?) { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
            override fun onError(error: Int) { result.complete(Heard("", "", errText(error))) }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                result.complete(Heard(t, "device"))
            }
        })
        try {
            rec.startListening(recognizerIntent(Prefs(ctx), false))
            withTimeoutOrNull(maxMs + 3_000L) { result.await() } ?: Heard("", "", "समय पूरा हो गया।")
        } finally {
            try { rec.cancel() } catch (_: Exception) { }
            rec.destroy()
        }
    }

    /** "हाँ" / "नहीं" from a short spoken answer; null if it is neither. */
    fun yesNo(text: String): Boolean? {
        val t = text.lowercase().replace(Regex("[,.!?।]"), " ")
        val no = listOf("नहीं", "नही", "नाह", "ना ", "मत ", "रुको", "रुक", "रद्द", "cancel", "nahi", "nahin", "no ", "stop", "mat ")
        val yes = listOf("हाँ", "हां", "हा ", "ठीक", "कर दो", "कर दीजिए", "भेज दो", "भेजो", "जी हाँ", "yes", "haan", "han ", "ok", "okay", "sure", "kar do", "bhej do")
        val padded = "$t "
        if (no.any { padded.contains(it) }) return false
        if (yes.any { padded.contains(it) }) return true
        return null
    }
}

/** Calling a character by name: spellings people and speech recognisers actually produce, and what to do with the rest of the sentence. */
object WakeNames {
    class Match(val id: String, val command: String)

    private val DEFAULT: Map<String, List<String>> = mapOf(
        "jarvis" to listOf("jarvis", "जार्विस", "जारविस", "जार्वीस", "जर्विस", "जार्विश", "जरविस", "जारविश", "जार्विज", "जारविज"),
        "friday" to listOf("friday", "फ्राइडे", "फ्रायडे", "फ्राईडे", "फ्राइड", "फ्रेडे", "फ्राइडै", "फ्रायडै", "फ्राइडी"),
        "edith" to listOf("edith", "एडिथ", "ईडिथ", "एडीथ", "एडिट", "अडिथ", "एडिस", "ईडिस", "एडिठ"),
        "vision" to listOf("vision", "विजन", "विशन", "बिजन", "विज़न"),
        "ultron" to listOf("ultron", "अल्ट्रॉन", "अल्ट्रान", "अल्ट्रोन", "ऑल्ट्रॉन", "अल्ट्रन", "आल्ट्रॉन", "ultran", "altron"),
        "dume" to listOf("dum e", "dume", "dummy", "डम ई", "डमी", "डुम ई", "दम ई", "डम्मी"),
        "karen" to listOf("karen", "कैरेन", "केरन", "करेन", "कैरन"),
    )
    private val GREET = setOf("हे", "ओ", "अरे", "ऐ", "ओए", "सुनो", "सुन", "ok", "okay", "hey", "hi", "hello", "oye", "हेलो", "हैलो", "ओके")
    private val FILLER = setOf("जी", "please", "plz", "प्लीज", "ज़रा", "जरा", "zara", "तुम", "आप")

    fun norm(s: String): String =
        s.lowercase().replace("\u093C", "").replace("\u200D", "").replace("\u200C", "")
            .replace(Regex("[,.!?।\\-–—'\"“”]"), " ").replace(Regex("\\s+"), " ").trim()

    /** Built-in spellings plus the user's own lines in settings: one per line, like "friday: फ्राइडे, फ्रायडे". */
    fun aliases(ctx: Context): Map<String, List<String>> {
        val out = DEFAULT.mapValues { e -> e.value.map { norm(it) }.toMutableList() }.toMutableMap()
        for (line in Prefs(ctx).wakeExtra.lines()) {
            val k = line.substringBefore(':', "").trim().lowercase()
            if (k.isEmpty() || line.indexOf(':') < 0) continue
            val extra = line.substringAfter(':').split(',').map { norm(it) }.filter { it.isNotEmpty() }
            if (extra.isNotEmpty()) out[k] = ((out[k] ?: mutableListOf()) + extra).distinct().toMutableList()
        }
        return out
    }

    /** The first character called by name near the start of the sentence, and the rest of the sentence as the command. */
    fun match(ctx: Context, heard: String, strictStart: Boolean = true): Match? {
        val tokens = norm(heard).split(' ').filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return null
        val al = aliases(ctx)
        for (i in tokens.indices) {
            if (strictStart && i > 0 && !tokens.take(i).all { it in GREET }) break
            for ((id, names) in al) {
                for (a in names) {
                    val parts = a.split(' ')
                    if (i + parts.size <= tokens.size && tokens.subList(i, i + parts.size) == parts) {
                        val rest = tokens.drop(i + parts.size).dropWhile { it in FILLER }
                        return Match(id, rest.joinToString(" "))
                    }
                }
            }
            if (strictStart && i >= 3) break
        }
        return null
    }
}
