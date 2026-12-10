package com.myai.feature.voice

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import com.myai.core.domain.SpeechErrors
import com.myai.core.domain.SpeechEvent
import com.myai.core.domain.VoiceInput
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Speech-to-text with the Android platform recognizer (no model is bundled, no key is needed).
 *
 * Privacy: on Android 13+ with [listen]`(onDeviceOnly = true)` an on-device recognizer is required, so audio stays on
 * the phone; if none is installed an error is reported instead of silently using the network. On older Android
 * versions the platform offers only a *preference* for offline recognition (EXTRA_PREFER_OFFLINE), so the phone's
 * speech service may still use the network when the language pack is missing.
 * Languages: whatever the installed recognizer supports (Urdu "ur-PK" and English need their packs installed for
 * offline use). Roman Urdu has no recognizer of its own: it is approximated with an English (India) recognizer.
 */
@Singleton
class AndroidVoiceInput @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceInput {

    @Volatile private var recognizer: SpeechRecognizer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override val isAvailable: Boolean
        get() = SpeechRecognizer.isRecognitionAvailable(context) || onDeviceAvailable()

    private fun onDeviceAvailable(): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && SpeechRecognizer.isOnDeviceRecognitionAvailable(context)

    /** A recognizer, or the [SpeechErrors] code explaining why there is none. Main thread only. */
    private fun create(onDeviceOnly: Boolean): Pair<SpeechRecognizer?, Int> {
        if (onDeviceOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return if (SpeechRecognizer.isOnDeviceRecognitionAvailable(context)) {
                SpeechRecognizer.createOnDeviceSpeechRecognizer(context) to 0
            } else {
                null to SpeechErrors.ON_DEVICE_UNAVAILABLE
            }
        }
        return if (SpeechRecognizer.isRecognitionAvailable(context)) {
            SpeechRecognizer.createSpeechRecognizer(context) to 0
        } else {
            null to SpeechErrors.NO_RECOGNIZER
        }
    }

    override fun listen(locale: String?, onDeviceOnly: Boolean): Flow<SpeechEvent> = callbackFlow {
        val (rec, problem) = try {
            create(onDeviceOnly)
        } catch (e: Exception) {
            null to SpeechErrors.START_FAILED
        }
        if (rec == null) {
            trySend(SpeechEvent.Error(problem))
            close()
            return@callbackFlow
        }
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { trySend(SpeechEvent.Ready) }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { trySend(SpeechEvent.Processing) }
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                trySend(SpeechEvent.Error(error))
                close()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                first(partialResults)?.let { trySend(SpeechEvent.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                val text = first(results)
                // 7 = SpeechRecognizer.ERROR_NO_MATCH: an empty result is "nothing understood", not a success.
                trySend(if (text != null) SpeechEvent.Final(text) else SpeechEvent.Error(NO_MATCH))
                close()
            }

            private fun first(b: Bundle?): String? =
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            locale?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        }
        try {
            rec.startListening(intent)
        } catch (e: Exception) {
            trySend(SpeechEvent.Error(SpeechErrors.START_FAILED))
            close()
        }
        awaitClose {
            runCatching { rec.cancel() }
            runCatching { rec.destroy() }
            if (recognizer === rec) recognizer = null
        }
    }.flowOn(Dispatchers.Main)

    // SpeechRecognizer may only be used from the main thread, whichever thread calls these.
    override fun stop() {
        mainHandler.post { runCatching { recognizer?.stopListening() } }
    }

    override fun cancel() {
        mainHandler.post { runCatching { recognizer?.cancel() } }
    }

    private companion object {
        const val NO_MATCH = 7
    }
}
