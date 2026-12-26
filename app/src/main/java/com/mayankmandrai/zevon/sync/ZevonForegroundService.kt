package com.mayankmandrai.zevon.sync

import android.Manifest
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.mayankmandrai.zevon.R
import com.mayankmandrai.zevon.ZevonApp
import com.mayankmandrai.zevon.core.PhoneTools
import com.mayankmandrai.zevon.core.WakeWordMatcher
import com.mayankmandrai.zevon.core.ZevonExecutor
import com.mayankmandrai.zevon.core.ZevonPrefs
import com.mayankmandrai.zevon.ui.MainActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.util.Locale

class ZevonForegroundService : Service() {

    companion object {
        const val ACTION_START_247 = "com.mayankmandrai.zevon.ACTION_START_247"
        const val ACTION_STOP_247 = "com.mayankmandrai.zevon.ACTION_STOP_247"
        const val ACTION_LOG = "com.mayankmandrai.zevon.ACTION_LOG"
        const val EXTRA_TEXT = "text"
        const val EXTRA_IS_USER = "is_user"
        const val EXTRA_TAG = "tag"
        const val EXTRA_STATE = "state"

        @Volatile
        var is247Listening: Boolean = false
            private set
    }

    private var syncServer: PeerSyncServer? = null
    private lateinit var prefs: ZevonPrefs
    private lateinit var executor: ZevonExecutor
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var recognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var speakingNow = false
    private var runningMicLoop = false
    private var followUpUntilMs = 0L // 12-second active window after saying "hi zevon" alone

    private val restartRunnable = Runnable {
        if (runningMicLoop && !speakingNow) {
            startSingleListenCycle()
        }
    }

    override fun onCreate() {
        super.onCreate()
        prefs = ZevonPrefs(this)
        executor = ZevonExecutor(this)
        syncServer = PeerSyncServer(applicationContext).also { it.start() }

        tts = TextToSpeech(applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                val loc = Locale.forLanguageTag(prefs.voiceLang.ifBlank { "en-IN" })
                val r = tts?.setLanguage(loc)
                if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("en", "IN"))
                }
                tts?.setSpeechRate(1.04f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        speakingNow = true
                        handler.post { destroyRecognizer() }
                    }

                    override fun onDone(utteranceId: String?) {
                        speakingNow = false
                        scheduleNextListen(450L)
                    }

                    override fun onError(utteranceId: String?) {
                        speakingNow = false
                        scheduleNextListen(600L)
                    }
                })
            }
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START_247 -> {
                prefs.alwaysOnMic = true
                startMicLoop()
            }
            ACTION_STOP_247 -> {
                prefs.alwaysOnMic = false
                stopMicLoop()
            }
            else -> {
                if (prefs.alwaysOnMic && hasMicPermission()) startMicLoop()
                else stopMicLoop()
            }
        }

        promoteForeground()
        return START_STICKY
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    private fun promoteForeground() {
        val ip = PhoneTools(this).getLocalIpAddress()
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val stopMicIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, ZevonForegroundService::class.java).apply { action = ACTION_STOP_247 },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val title = if (runningMicLoop) {
            "ZEVON 24/7 Mic ON · Say \"Hi Zevon\" / \"Hi Jarvis\""
        } else {
            "ZEVON Active · ${prefs.deviceName}"
        }
        val body = if (runningMicLoop) {
            "Listening hands-free · IP $ip:${prefs.syncPort}"
        } else {
            "Sync IP: $ip:${prefs.syncPort} · By Mayank Mandrai"
        }

        val builder = NotificationCompat.Builder(this, ZevonApp.CHANNEL_SYNC)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setOngoing(true)
            .setContentIntent(openIntent)
            .setPriority(NotificationCompat.PRIORITY_LOW)

        if (runningMicLoop) {
            builder.addAction(0, "Stop 24/7 Mic", stopMicIntent)
        }

        val notif = builder.build()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val type = if (runningMicLoop && hasMicPermission() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE or ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else {
                0
            }
            if (type != 0) startForeground(101, notif, type) else startForeground(101, notif)
        } else {
            startForeground(101, notif)
        }
    }

    private fun startMicLoop() {
        if (!hasMicPermission()) {
            runningMicLoop = false
            is247Listening = false
            emitLog(false, "24/7 Mic ke liye Microphone permission allow karo.", "ERROR", "IDLE")
            return
        }
        if (runningMicLoop) return
        runningMicLoop = true
        is247Listening = true
        emitState("WAKE_ON")
        scheduleNextListen(250L)
    }

    private fun stopMicLoop() {
        runningMicLoop = false
        is247Listening = false
        followUpUntilMs = 0L
        handler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        emitState("WAKE_OFF")
    }

    private fun scheduleNextListen(delayMs: Long) {
        handler.removeCallbacks(restartRunnable)
        if (runningMicLoop && !speakingNow) {
            handler.postDelayed(restartRunnable, delayMs)
        }
    }

    private fun startSingleListenCycle() {
        if (!runningMicLoop || speakingNow || !hasMicPermission()) return
        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            emitLog(false, "Speech Recognition service unavailable on device.", "ERROR", "WAKE_OFF")
            stopMicLoop()
            return
        }
        destroyRecognizer()
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(this).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {}
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onPartialResults(partialResults: Bundle?) {}
                    override fun onEvent(eventType: Int, params: Bundle?) {}

                    override fun onError(error: Int) {
                        val delay = when (error) {
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                            SpeechRecognizer.ERROR_AUDIO -> 1400L
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                stopMicLoop()
                                return
                            }
                            else -> 500L
                        }
                        scheduleNextListen(delay)
                    }

                    override fun onResults(results: Bundle?) {
                        val best = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull().orEmpty().trim()
                        if (best.isNotEmpty()) {
                            handleSpokenPhrase(best)
                        }
                        scheduleNextListen(450L)
                    }
                })
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.voiceLang.ifBlank { "en-IN" })
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 1200L)
            }
            recognizer?.startListening(intent)
        } catch (_: Exception) {
            scheduleNextListen(1200L)
        }
    }

    private fun handleSpokenPhrase(spoken: String) {
        val now = System.currentTimeMillis()
        val wake = WakeWordMatcher.extract(spoken)
        val inFollowUp = now < followUpUntilMs

        if (!wake.triggered && !inFollowUp) {
            // Normal background talk — IGNORE completely!
            return
        }

        val commandToRun = if (wake.triggered) wake.command else spoken
        if (commandToRun.isBlank()) {
            // User just said "hi zevon" / "hi jarvis" — open 12s follow-up window!
            followUpUntilMs = now + 12_000L
            val reply = "Haan Mayank, bolo!"
            emitLog(true, spoken, "WAKE", "LISTENING")
            emitLog(false, reply, "READY", "WAKE_ON")
            speakReply(reply)
            return
        }

        // Execute command immediately!
        followUpUntilMs = 0L
        emitLog(true, commandToRun, "24/7", "THINKING")
        scope.launch {
            val res = executor.execute(commandToRun)
            emitLog(false, res.reply, if (res.ok) "OK" else "INFO", "WAKE_ON")
            speakReply(res.reply)
        }
    }

    private fun speakReply(text: String) {
        if (!prefs.ttsEnabled || !ttsReady) return
        val clean = text.replace(Regex("[*_`#]"), "").take(400)
        speakingNow = true
        destroyRecognizer()
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "z247_${System.currentTimeMillis()}")
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }

    private fun emitLog(isUser: Boolean, text: String, tag: String, state: String) {
        sendBroadcast(Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_IS_USER, isUser)
            putExtra(EXTRA_TEXT, text)
            putExtra(EXTRA_TAG, tag)
            putExtra(EXTRA_STATE, state)
        })
    }

    private fun emitState(state: String) {
        sendBroadcast(Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_STATE, state)
        })
    }

    override fun onDestroy() {
        stopMicLoop()
        tts?.stop()
        tts?.shutdown()
        tts = null
        syncServer?.stop()
        syncServer = null
        scope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
