package dev.ccpocket.app.voice

import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

/**
 * Android on-device/system streaming dictation via [SpeechRecognizer].
 * Requests RECORD_AUDIO runtime permission first, streams live partial results and RMS levels,
 * and falls back gracefully to daemon whisper when no system recognition service is installed.
 */
actual object NativeDictation {
    private var recognizer: SpeechRecognizer? = null

    actual val available: Boolean
        get() = runCatching {
            VoiceHost.isInitialized && SpeechRecognizer.isRecognitionAvailable(VoiceHost.appContext)
        }.getOrDefault(false)

    actual fun start(): Flow<DictationEvent> = channelFlow {
        ensureMicPermission()
        if (!available) {
            send(DictationEvent.Error(DictationFail.UNAVAILABLE))
            close()
            return@channelFlow
        }
        val ctx = VoiceHost.appContext
        var lastPartial = ""
        var finished = false

        withContext(Dispatchers.Main.immediate) {
            teardownOnMain()
            val sr = SpeechRecognizer.createSpeechRecognizer(ctx)
            recognizer = sr
            sr.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {
                    val level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    trySend(DictationEvent.Level(level))
                }
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onError(error: Int) {
                    if (finished) return
                    finished = true
                    when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            close(VoicePermissionDenied())
                        }
                        SpeechRecognizer.ERROR_NO_MATCH,
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                            trySend(DictationEvent.Final(lastPartial))
                            close()
                        }
                        SpeechRecognizer.ERROR_AUDIO -> {
                            trySend(DictationEvent.Error(DictationFail.AUDIO_ENGINE))
                            close()
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY,
                        SpeechRecognizer.ERROR_CLIENT -> {
                            trySend(DictationEvent.Final(lastPartial))
                            close()
                        }
                        else -> {
                            trySend(DictationEvent.Error(DictationFail.RECOGNITION))
                            close()
                        }
                    }
                }
                override fun onResults(results: Bundle?) {
                    if (finished) return
                    finished = true
                    val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty().ifBlank { lastPartial }
                    trySend(DictationEvent.Final(text))
                    close()
                }
                override fun onPartialResults(partialResults: Bundle?) {
                    if (finished) return
                    val text = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull().orEmpty()
                    if (text.isNotEmpty()) {
                        val stable = stablePrefix(lastPartial, text)
                        lastPartial = text
                        trySend(DictationEvent.Partial(stable, text.substring(stable.length)))
                    }
                }
                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault().toLanguageTag())
            }
            sr.startListening(intent)
        }

        awaitClose {
            launch(Dispatchers.Main.immediate) { teardownOnMain() }
        }
    }

    actual suspend fun stop() {
        withContext(Dispatchers.Main.immediate) {
            runCatching { recognizer?.stopListening() }
        }
    }

    actual fun cancel() {
        kotlinx.coroutines.CoroutineScope(Dispatchers.Main.immediate).launch {
            teardownOnMain()
        }
    }

    private fun teardownOnMain() {
        recognizer?.let { sr ->
            runCatching { sr.cancel() }
            runCatching { sr.destroy() }
        }
        recognizer = null
    }

    private fun stablePrefix(prev: String, cur: String): String {
        val n = minOf(prev.length, cur.length)
        var i = 0
        while (i < n && prev[i] == cur[i]) i++
        var j = i
        while (j > 0 && i - j < 12 && !cur[j - 1].isWhitespace()) j--
        return cur.substring(0, if (i - j < 12) j else i)
    }
}
