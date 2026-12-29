package fr.al.negatif

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import java.text.Normalizer

/**
 * Écoute en continu et appelle [onTrigger] quand on dit « top ».
 * Reconnaissance dans la langue du téléphone, sur l'appareil si possible, sinon celle de Google en ligne.
 */
class VoiceTrigger(
    private val context: Context,
    private val onTrigger: () -> Unit,
    private val onFatal: (String) -> Unit,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var onDevice = false
    private var running = false
    private var lastFire = 0L

    fun start() {
        if (running) return
        val local = SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        if (!local && !SpeechRecognizer.isRecognitionAvailable(context)) {
            onFatal(context.getString(R.string.voice_unavailable))
            return
        }
        running = true
        ensureRecognizer(preferOnDevice = true)
        listen()
    }

    fun stop() {
        running = false
        handler.removeCallbacksAndMessages(null)
        recognizer?.cancel()
    }

    fun destroy() {
        stop()
        recognizer?.destroy()
        recognizer = null
    }

    private fun ensureRecognizer(preferOnDevice: Boolean) {
        if (recognizer != null) return
        onDevice = preferOnDevice && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)
        val r = if (onDevice) {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context)
        } else {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
        r.setRecognitionListener(listener)
        recognizer = r
    }

    private fun switchToCloud() {
        recognizer?.destroy()
        recognizer = null
        ensureRecognizer(preferOnDevice = false)
    }

    private fun listen() {
        if (!running) return
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE, java.util.Locale.getDefault().toLanguageTag())
            .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
        try {
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            restart(800)
        }
    }

    private fun restart(delayMs: Long) {
        handler.removeCallbacksAndMessages(null)
        handler.postDelayed({
            if (running) {
                recognizer?.cancel()
                listen()
            }
        }, delayMs)
    }

    private val listener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {}
        override fun onBeginningOfSpeech() {}
        override fun onRmsChanged(rmsdB: Float) {}
        override fun onBufferReceived(buffer: ByteArray?) {}
        override fun onEndOfSpeech() {}
        override fun onEvent(eventType: Int, params: Bundle?) {}

        override fun onPartialResults(partialResults: Bundle?) {
            if (matches(partialResults)) fire()
        }

        override fun onResults(results: Bundle?) {
            if (matches(results)) fire() else restart(50)
        }

        override fun onError(error: Int) {
            if (!running) return
            when (error) {
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    stop()
                    onFatal(context.getString(R.string.voice_mic_denied))
                }
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED,
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> {
                    if (onDevice) {
                        switchToCloud()
                        restart(100)
                    } else {
                        stop()
                        onFatal(context.getString(R.string.voice_language))
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                SpeechRecognizer.ERROR_CLIENT -> restart(600)
                SpeechRecognizer.ERROR_NETWORK,
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT,
                SpeechRecognizer.ERROR_SERVER -> restart(1500)
                else -> restart(100) // silence, rien compris : on relance
            }
        }
    }

    private fun fire() {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFire > 1200) {
            lastFire = now
            onTrigger()
        }
        restart(200)
    }

    private fun matches(b: Bundle?): Boolean {
        val phrases = b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION) ?: return false
        return phrases.any { VoiceWords.isTrigger(it) }
    }
}

/** Le mot qui déclenche (« top »), reconnu dans une phrase quelle que soit la casse ou l'accent. */
object VoiceWords {
    private val NON_LETTERS = Regex("[^a-z]+")
    private val ACCENTS = Regex("\\p{Mn}+")

    /** « top » et ce que la reconnaissance en fait parfois (dont « Topp » en allemand). */
    val KEYWORDS = setOf("top", "tops", "tope", "topes", "toppe", "topp", "taupe", "taupes")

    /**
     * Japonais et chinois s'écrivent sans espaces : on cherche le mot dans la phrase brute
     * (avant normalisation, qui enlèverait le handakuten de « プ »).
     * Japonais : « トップ » (top), mais pas « ストップ » (stop) ; chinois : « 拍 », dans « 拍照 » (prendre la photo).
     */
    private val CJK_KEYWORDS = listOf(Regex("(?<!ス)トップ"), Regex("拍"))

    fun isTrigger(phrase: String): Boolean =
        normalize(phrase).split(NON_LETTERS).any { it in KEYWORDS } || CJK_KEYWORDS.any { it.containsMatchIn(phrase) }

    private fun normalize(s: String): String =
        Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).replace(ACCENTS, "")
}
