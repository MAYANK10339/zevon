package com.mayankmandrai.zevon.core

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

class VoiceEngine(
    private val context: Context,
    private val prefs: ZevonPrefs,
    private val onStateChange: (State) -> Unit,
    private val onFinalText: (String) -> Unit,
    private val onPartialText: (String) -> Unit = {},
    private val onError: (String) -> Unit = {}
) {
    enum class State { IDLE, LISTENING, SPEAKING }

    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var recognizer: SpeechRecognizer? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) {
                ttsReady = true
                val locale = Locale.forLanguageTag(prefs.voiceLang.ifBlank { "hi-IN" })
                val res = tts?.setLanguage(locale)
                if (res == TextToSpeech.LANG_MISSING_DATA || res == TextToSpeech.LANG_NOT_SUPPORTED) {
                    tts?.setLanguage(Locale("en", "IN"))
                }
                tts?.setSpeechRate(1.04f)
                tts?.setPitch(0.95f)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = onStateChange(State.SPEAKING)
                    override fun onDone(utteranceId: String?) = onStateChange(State.IDLE)
                    override fun onError(utteranceId: String?) = onStateChange(State.IDLE)
                })
            }
        }
    }

    fun startListening() {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Is device pe Speech Recognition available nahi hai.")
            return
        }
        recognizer?.destroy()
        recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
            setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) = onStateChange(State.LISTENING)
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    onStateChange(State.IDLE)
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "Awaaz samajh nahi aayi, dobara bolo."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Kuch sunai nahi diya."
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission allow karo."
                        else -> "Voice error ($error)"
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    onStateChange(State.IDLE)
                    val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = list?.firstOrNull().orEmpty().trim()
                    if (best.isNotEmpty()) onFinalText(best)
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val part = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (part.isNotBlank()) onPartialText(part)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })
        }

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, prefs.voiceLang.ifBlank { "hi-IN" })
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        }
        onStateChange(State.LISTENING)
        recognizer?.startListening(intent)
    }

    fun stopListening() {
        recognizer?.stopListening()
        onStateChange(State.IDLE)
    }

    fun speak(text: String) {
        if (!prefs.ttsEnabled || !ttsReady) return
        val clean = text.replace(Regex("[*_`#]"), "").take(450)
        onStateChange(State.SPEAKING)
        tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, "zevon_${System.currentTimeMillis()}")
    }

    fun stopSpeaking() {
        tts?.stop()
    }

    fun release() {
        recognizer?.destroy()
        recognizer = null
        tts?.stop()
        tts?.shutdown()
        tts = null
    }
}
