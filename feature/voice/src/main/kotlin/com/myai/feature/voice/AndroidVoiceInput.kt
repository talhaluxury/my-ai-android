package com.myai.feature.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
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

/** Speech-to-text using the Android platform recognizer. Offline use depends on installed language packs. */
@Singleton
class AndroidVoiceInput @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceInput {

    @Volatile private var recognizer: SpeechRecognizer? = null

    override val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    override fun listen(locale: String?): Flow<SpeechEvent> = callbackFlow {
        val rec = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = rec
        rec.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onError(error: Int) {
                trySend(SpeechEvent.Error(error))
                close()
            }

            override fun onPartialResults(partialResults: Bundle?) {
                first(partialResults)?.let { trySend(SpeechEvent.Partial(it)) }
            }

            override fun onResults(results: Bundle?) {
                first(results)?.let { trySend(SpeechEvent.Final(it)) }
                close()
            }

            private fun first(b: Bundle?): String? =
                b?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            locale?.let { putExtra(RecognizerIntent.EXTRA_LANGUAGE, it) }
        }
        rec.startListening(intent)
        awaitClose {
            rec.destroy()
            recognizer = null
        }
    }.flowOn(Dispatchers.Main)

    override fun stop() {
        recognizer?.stopListening()
    }
}
