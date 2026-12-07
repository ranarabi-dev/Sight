package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

object VolumeTriggerBus {
    private val _triggers = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val triggers = _triggers.asSharedFlow()

    fun emitTrigger() {
        _triggers.tryEmit(Unit)
    }
}

class VoiceEngine(context: Context) : TextToSpeech.OnInitListener {
    private val appContext = context.applicationContext
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = appContext.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private var isTtsReady = false
    private var pendingUtterance: Pair<String, (() -> Unit)?>? = null
    private var activeCallback: (() -> Unit)? = null
    private var isPaused = false

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking = _isSpeaking.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening = _isListening.asStateFlow()

    private val _lastTranscript = MutableStateFlow("")
    val lastTranscript = _lastTranscript.asStateFlow()

    init {
        tts = TextToSpeech(appContext, this)
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val res = tts?.setLanguage(Locale.US)
            isTtsReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
            tts?.setSpeechRate(0.95f)
            tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                    val cb = activeCallback
                    activeCallback = null
                    if (!isPaused && cb != null) {
                        mainHandler.post { cb() }
                    }
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                    activeCallback = null
                }
            })
            pendingUtterance?.let { (text, onDone) ->
                pendingUtterance = null
                speak(text, onDone)
            }
        } else {
            Log.w(TAG, "TTS initialization failed with status $status")
        }
    }

    private fun isPhoneCallActive(): Boolean {
        return audioManager.mode == AudioManager.MODE_IN_CALL ||
            audioManager.mode == AudioManager.MODE_RINGTONE
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (isPaused || isPhoneCallActive() || text.isBlank()) {
            return
        }
        stopListening()
        if (!isTtsReady) {
            pendingUtterance = text to onDone
            return
        }
        activeCallback = onDone
        val utteranceId = UUID.randomUUID().toString()
        val params = Bundle()
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, params, utteranceId)
    }

    fun startListening(
        onResult: (String) -> Unit,
        onError: (String) -> Unit = {}
    ) {
        if (isPaused || isPhoneCallActive()) return
        mainHandler.post {
            if (!SpeechRecognizer.isRecognitionAvailable(appContext)) {
                onError("Speech recognition service unavailable on this device.")
                return@post
            }
            tts?.stop()
            _isSpeaking.value = false
            activeCallback = null

            destroyRecognizer()
            val recognizer = SpeechRecognizer.createSpeechRecognizer(appContext)
            speechRecognizer = recognizer
            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                }

                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {
                    _isListening.value = false
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    val msg = when (error) {
                        SpeechRecognizer.ERROR_AUDIO -> "Audio recording error"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "Microphone permission required"
                        SpeechRecognizer.ERROR_NO_MATCH -> "Did not catch that. Tap anywhere or press Volume Up to try again."
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "Listening timed out. Tap anywhere to speak."
                        else -> "Voice input error ($error)"
                    }
                    onError(msg)
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val best = matches?.firstOrNull()?.trim().orEmpty()
                    if (best.isNotEmpty()) {
                        _lastTranscript.value = best
                        onResult(best)
                    } else {
                        onError("No speech recognized.")
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val partial = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    if (!partial.isNullOrBlank()) {
                        _lastTranscript.value = partial
                    }
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "en-US")
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            }
            try {
                recognizer.startListening(intent)
            } catch (e: Exception) {
                _isListening.value = false
                onError(e.localizedMessage ?: "Failed to start voice listener")
            }
        }
    }

    fun stopListening() {
        mainHandler.post {
            _isListening.value = false
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            destroyRecognizer()
        }
    }

    fun pauseForLifecycle() {
        isPaused = true
        activeCallback = null
        tts?.stop()
        _isSpeaking.value = false
        stopListening()
    }

    fun resumeFromLifecycle() {
        isPaused = false
    }

    fun release() {
        pauseForLifecycle()
        tts?.shutdown()
        tts = null
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    private companion object {
        const val TAG = "VoiceEngine"
    }
}
