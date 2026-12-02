package com.stark.family

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.core.content.ContextCompat

/**
 * "Friday!" / "Jarvis, chrome kholo": listens for the family's names and brings the right character on screen.
 * Uses the phone's own speech recogniser in a loop (on-device when the phone has it), pauses while a character is speaking
 * or the mic is in use for a command, and (by default) only listens while the screen is on to save battery.
 * It is a foreground service with a visible notification and a "बंद करो" button; the setting can be turned off any time.
 */
class WakeService : Service() {
    companion object {
        private const val CH = "stark_wake"
        private const val ID = 4201
        const val ACTION_STOP = "com.stark.family.WAKE_STOP"
        @Volatile var running = false
        @Volatile private var instance: WakeService? = null

        /** Android 14 only lets a microphone service start while the app is visible; returns false if it was refused. */
        fun start(ctx: Context): Boolean = try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, WakeService::class.java))
            true
        } catch (e: Exception) {
            false
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, WakeService::class.java))
        }

        /** Lets go of the microphone at once (a command is about to be recorded). */
        fun pauseNow() {
            val s = instance ?: return
            s.main.post { s.stopListening() }
        }
    }

    private val main = Handler(Looper.getMainLooper())
    private var rec: SpeechRecognizer? = null
    private var active = false
    private var holdUntil = 0L
    private var screenOn = true
    private var lastPartial: WakeNames.Match? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            screenOn = i.action != Intent.ACTION_SCREEN_OFF
        }
    }

    private val partialTrigger = Runnable { lastPartial?.let { trigger(it) } }

    private val tick = object : Runnable {
        override fun run() {
            try { step() } catch (_: Exception) { }
            main.postDelayed(this, 800)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            Prefs(this).wakeOn = false
            stopSelf()
            return START_NOT_STICKY
        }
        try {
            if (Build.VERSION.SDK_INT >= 30) startForeground(ID, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
            else startForeground(ID, notification())
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!running) {
            running = true
            instance = this
            registerReceiver(screenReceiver, IntentFilter(Intent.ACTION_SCREEN_ON).apply { addAction(Intent.ACTION_SCREEN_OFF) })
            main.post(tick)
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        running = false
        instance = null
        main.removeCallbacksAndMessages(null)
        stopListening()
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) { }
        super.onDestroy()
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH, "नाम से बुलाना", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(this, 3, Intent(this, WakeService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        @Suppress("DEPRECATION")
        return Notification.Builder(this, CH)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("नाम से बुलाना चालू है")
            .setContentText("\"Friday\", \"Jarvis\"… बोलकर बुलाइए")
            .setOngoing(true)
            .addAction(Notification.Action.Builder(android.R.drawable.ic_menu_close_clear_cancel, "बंद करो", stop).build())
            .build()
    }

    private fun step() {
        val p = Prefs(this)
        if (!p.wakeOn) {
            stopSelf()
            return
        }
        val should = !KillSwitch.on(this) && Ears.hasMic(this) && !Speaker.speaking && !Ears.listening &&
            System.currentTimeMillis() >= holdUntil && (!p.wakeScreenOnly || screenOn) && PowerGuard.wakeAllowed(this, screenOn)
        if (should) {
            if (!active) startListening()
        } else if (active) {
            stopListening()
        }
    }

    private fun startListening() {
        if (!SpeechRecognizer.isRecognitionAvailable(this)) return
        val p = Prefs(this)
        val r = if (Build.VERSION.SDK_INT >= 31 && p.wakeOffline && SpeechRecognizer.isOnDeviceRecognitionAvailable(this)) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(this)
        } else {
            SpeechRecognizer.createSpeechRecognizer(this)
        }
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { }
            override fun onBeginningOfSpeech() { }
            override fun onRmsChanged(rmsdB: Float) { }
            override fun onBufferReceived(buffer: ByteArray?) { }
            override fun onEndOfSpeech() { }
            override fun onEvent(eventType: Int, params: Bundle?) { }
            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) handle(t, false)
            }
            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) handle(t, true)
                holdUntil = maxOf(holdUntil, System.currentTimeMillis() + PowerGuard.wakeGapMs(this@WakeService))  // battery saver: rest between rounds
                main.post { stopListening() } // the next round starts from the tick
            }
            override fun onError(error: Int) {
                if (error == SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS) Prefs(this@WakeService).wakeOn = false
                holdUntil = maxOf(holdUntil, System.currentTimeMillis() + PowerGuard.wakeGapMs(this@WakeService))
                main.post { stopListening() }
            }
        })
        rec = r
        active = true
        PowerGuard.count("wake")
        val i = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, "hi-IN")
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try { r.startListening(i) } catch (_: Exception) { stopListening() }
    }

    private fun stopListening() {
        main.removeCallbacks(partialTrigger)
        active = false
        val r = rec ?: return
        rec = null
        try { r.cancel() } catch (_: Exception) { }
        try { r.destroy() } catch (_: Exception) { }
    }

    private fun handle(text: String, final: Boolean) {
        val m = WakeNames.match(this, text, Prefs(this).wakeStrict) ?: return
        if (final) {
            main.removeCallbacks(partialTrigger)
            trigger(m)
        } else {
            lastPartial = m
            main.removeCallbacks(partialTrigger)
            main.postDelayed(partialTrigger, 1500L) // normally the final result arrives first, with the whole command
        }
    }

    private fun trigger(m: WakeNames.Match) {
        lastPartial = null
        holdUntil = System.currentTimeMillis() + 6_000L
        main.post { stopListening() }
        Summon.start(applicationContext, m.id, m.command, m.command.isBlank())
    }
}
