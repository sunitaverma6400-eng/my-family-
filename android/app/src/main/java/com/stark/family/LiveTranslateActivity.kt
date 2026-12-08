package com.stark.family

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * M27: the face-to-face interpreter. Two big buttons, one per language: press one, speak, and the other language comes back as text
 * and as speech. Listening uses the phone's own speech recogniser, speaking uses the phone's own voice; only the translated text goes
 * to the MyMemory service (M26Tools.translateRaw). Opened by the translate_live tool.
 */
class LiveTranslateActivity : ComponentActivity() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var tts: TextToSpeech? = null
    private var ttsOk = false
    private var recognizer: SpeechRecognizer? = null
    private var langA by mutableStateOf("hi")
    private var langB by mutableStateOf("en")
    private var status by mutableStateOf("तैयार: जिसे बोलना है वह अपनी भाषा का बटन दबाए")
    private var listening by mutableStateOf(0)
    private val log = mutableStateListOf<String>()
    private var pendingSide = 0

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok && pendingSide != 0) listen(pendingSide) else if (!ok) status = "माइक की अनुमति चाहिए (फ़ोन की सेटिंग > ऐप > Stark Family)"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        langA = intent.getStringExtra("a") ?: "hi"
        langB = intent.getStringExtra("b") ?: "en"
        tts = TextToSpeech(this) { st -> ttsOk = st == TextToSpeech.SUCCESS }
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(Modifier.fillMaxSize()) { Screen() }
            }
        }
    }

    @androidx.compose.runtime.Composable
    private fun Screen() {
        Column(Modifier.fillMaxSize().padding(16.dp)) {
            Text("🎙 आमने-सामने अनुवाद", fontSize = 22.sp)
            Spacer(Modifier.height(4.dp))
            Row {
                Text("${M26Tools.languageName(langA)} ⇄ ${M26Tools.languageName(langB)}", modifier = Modifier.padding(top = 10.dp))
                Spacer(Modifier.width(12.dp))
                Button(onClick = { val t = langA; langA = langB; langB = t }, enabled = listening == 0) { Text("⇄ बदलो") }
            }
            Spacer(Modifier.height(8.dp))
            Text(status)
            Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth()) {
                Button(onClick = { listen(1) }, enabled = listening == 0, modifier = Modifier.weight(1f)) { Text("🎤 ${M26Tools.languageName(langA)}") }
                Spacer(Modifier.width(8.dp))
                Button(onClick = { listen(2) }, enabled = listening == 0, modifier = Modifier.weight(1f)) { Text("🎤 ${M26Tools.languageName(langB)}") }
            }
            Spacer(Modifier.height(12.dp))
            LazyColumn(Modifier.weight(1f)) {
                items(log) { line ->
                    Text(line)
                    Spacer(Modifier.height(10.dp))
                }
            }
            Button(onClick = { finish() }, modifier = Modifier.fillMaxWidth()) { Text("बंद करो") }
        }
    }

    private fun tag(code: String) = when (code) {
        "hi" -> "hi-IN"; "en" -> "en-US"; "ur" -> "ur-PK"; "bn" -> "bn-IN"; "ta" -> "ta-IN"; "te" -> "te-IN"; "mr" -> "mr-IN"
        "gu" -> "gu-IN"; "pa" -> "pa-IN"; "ml" -> "ml-IN"; "kn" -> "kn-IN"; "fr" -> "fr-FR"; "de" -> "de-DE"; "es" -> "es-ES"
        "ja" -> "ja-JP"; "zh-cn" -> "zh-CN"; "ar" -> "ar-SA"; "ru" -> "ru-RU"
        else -> code
    }

    private fun listen(side: Int) {
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            pendingSide = side
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            status = "इस फ़ोन पर बोली पहचानने की सेवा नहीं है"
            return
        }
        val from = if (side == 1) langA else langB
        val to = if (side == 1) langB else langA
        recognizer?.destroy()
        val r = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { status = "सुन रहा हूँ (${M26Tools.languageName(from)})…" }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { status = "समझ रहा हूँ…" }
            override fun onError(error: Int) {
                listening = 0
                status = "सुन नहीं पाया (कोड $error); फिर दबाइए। माइक कोई और ऐप इस्तेमाल कर रहा हो तो वह बंद कीजिए।"
            }
            override fun onResults(results: Bundle?) {
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (text.isBlank()) {
                    listening = 0
                    status = "कुछ सुनाई नहीं दिया"
                } else {
                    translateAndSpeak(text, from, to)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        listening = side
        status = "तैयार हो रहा हूँ…"
        r.startListening(
            Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag(from))
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            },
        )
    }

    private fun translateAndSpeak(text: String, from: String, to: String) {
        status = "अनुवाद हो रहा है…"
        scope.launch {
            var quota = false
            val out: String? = withContext(Dispatchers.IO) {
                try {
                    M26Tools.translateRaw(text, to, from)
                } catch (e: IllegalStateException) {
                    quota = true
                    null
                } catch (e: Exception) {
                    null
                }
            }
            listening = 0
            if (out == null) {
                status = if (quota) "अनुवाद की रोज़ की मुफ़्त सीमा पूरी हो गई" else "अनुवाद नहीं हो पाया (नेट जाँचिए)"
            } else {
                log.add(0, "🗣 $text\n🌐 $out")
                status = "बोल रहा हूँ (${M26Tools.languageName(to)})"
                speak(out, to)
            }
        }
    }

    private fun speak(text: String, lang: String) {
        val t = tts ?: return
        if (!ttsOk) {
            status = "आवाज़ अभी तैयार नहीं; सिर्फ़ लिखा दिखा रहा हूँ"
            return
        }
        val r = t.setLanguage(Locale.forLanguageTag(tag(lang)))
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            status = "इस भाषा की आवाज़ फ़ोन में नहीं है (सिर्फ़ लिखा दिखा रहा हूँ)"
            return
        }
        t.speak(text, TextToSpeech.QUEUE_FLUSH, null, "live")
    }

    override fun onDestroy() {
        recognizer?.destroy()
        tts?.shutdown()
        scope.cancel()
        super.onDestroy()
    }
}
