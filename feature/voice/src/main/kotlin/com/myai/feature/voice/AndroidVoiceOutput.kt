package com.myai.feature.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.myai.core.domain.TtsEvent
import com.myai.core.domain.VoiceOutput
import com.myai.core.model.Lang
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/** Text-to-speech using the Android platform engine. Urdu needs an installed Urdu voice. */
@Singleton
class AndroidVoiceOutput @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceOutput {

    private var deferred: CompletableDeferred<TextToSpeech?>? = null
    @Volatile private var current: TextToSpeech? = null

    private fun engine(): CompletableDeferred<TextToSpeech?> = synchronized(this) {
        deferred ?: CompletableDeferred<TextToSpeech?>().also { d ->
            deferred = d
            val holder = arrayOfNulls<TextToSpeech>(1)
            holder[0] = TextToSpeech(context) { status ->
                val tts = if (status == TextToSpeech.SUCCESS) holder[0] else null
                current = tts
                d.complete(tts)
            }
        }
    }

    override fun speak(text: String, lang: Lang): Flow<TtsEvent> = callbackFlow {
        val tts = engine().await()
        if (tts == null) {
            trySend(TtsEvent.Error("Text-to-speech is not available on this device."))
            close()
            return@callbackFlow
        }
        val locale = when (lang) {
            Lang.UR -> Locale("ur", "PK")
            Lang.ROMAN_UR -> Locale("en", "IN")
            Lang.EN -> Locale.ENGLISH
            Lang.UNKNOWN -> Locale.getDefault()
        }
        val r = tts.setLanguage(locale)
        if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
            trySend(TtsEvent.Error("No ${locale.displayLanguage} voice is installed. Add one in system text-to-speech settings."))
            close()
            return@callbackFlow
        }
        val id = "myai-${System.nanoTime()}"
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) { trySend(TtsEvent.Started) }
            override fun onDone(utteranceId: String?) { trySend(TtsEvent.Done); close() }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { trySend(TtsEvent.Error("Speech failed.")); close() }
        })
        tts.speak(plain(text).take(3900), TextToSpeech.QUEUE_FLUSH, null, id)
        awaitClose { tts.stop() }
    }

    override fun stop() {
        current?.stop()
    }

    private fun plain(md: String): String =
        md.replace(Regex("```[\\s\\S]*?```"), " ")
            .replace(Regex("[*#`_>]"), "")
            .trim()
}
