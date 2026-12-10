package com.myai.feature.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.myai.core.domain.SpeechOptions
import com.myai.core.domain.SpeechText
import com.myai.core.domain.TtsEvent
import com.myai.core.domain.VoiceOption
import com.myai.core.domain.VoiceOutput
import com.myai.core.model.Lang
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.channels.SendChannel
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Text-to-speech with the Android platform engine (free, works offline when the voice data is installed).
 *
 * A reply is cut into short pieces ([SpeechText]) that are queued one by one. Android's TextToSpeech has no pause,
 * so pause = stop now, and resume = speak again from the piece that was interrupted.
 * Only one reply is spoken at a time; starting another stops the first.
 */
@Singleton
class AndroidVoiceOutput @Inject constructor(
    @ApplicationContext private val context: Context,
) : VoiceOutput {

    private class Playback(val id: String, val pieces: List<String>, val sink: SendChannel<TtsEvent>) {
        @Volatile var index = 0
        @Volatile var paused = false
        @Volatile var startedSent = false
    }

    private var deferred: CompletableDeferred<TextToSpeech?>? = null
    @Volatile private var current: TextToSpeech? = null
    private val lock = Any()
    private var active: Playback? = null

    override val canPause: Boolean get() = true

    private val listener = object : UtteranceProgressListener() {
        override fun onStart(utteranceId: String?) {
            val (pb, i) = lookup(utteranceId) ?: return
            pb.index = i
            if (!pb.startedSent) {
                pb.startedSent = true
                pb.sink.trySend(TtsEvent.Started)
            }
        }

        override fun onDone(utteranceId: String?) {
            val (pb, i) = lookup(utteranceId) ?: return
            if (pb.paused) return  // finished while a pause was being requested: resume repeats it
            if (i >= pb.pieces.lastIndex) {
                synchronized(lock) { if (active === pb) active = null }
                pb.sink.trySend(TtsEvent.Done)
                pb.sink.close()
            } else {
                pb.index = i + 1
            }
        }

        // Pause and stop are driven by this class, so an interrupted piece is not an outcome to report.
        override fun onStop(utteranceId: String?, interrupted: Boolean) {}

        @Deprecated("Deprecated in Java")
        override fun onError(utteranceId: String?) = fail(utteranceId, -1)

        override fun onError(utteranceId: String?, errorCode: Int) = fail(utteranceId, errorCode)

        private fun fail(utteranceId: String?, code: Int) {
            val (pb, _) = lookup(utteranceId) ?: return
            synchronized(lock) { if (active === pb) active = null }
            pb.sink.trySend(TtsEvent.Error("Speech failed (code $code). Check the voice settings of your phone."))
            pb.sink.close()
        }
    }

    private fun lookup(utteranceId: String?): Pair<Playback, Int>? {
        val id = utteranceId ?: return null
        val pb = synchronized(lock) { active } ?: return null
        if (!id.startsWith(pb.id + "#")) return null  // a late callback of an earlier reply
        val i = id.substringAfterLast('#').toIntOrNull() ?: return null
        return pb to i
    }

    private fun engine(): CompletableDeferred<TextToSpeech?> = synchronized(this) {
        deferred ?: CompletableDeferred<TextToSpeech?>().also { d ->
            deferred = d
            val holder = arrayOfNulls<TextToSpeech>(1)
            holder[0] = TextToSpeech(context) { status ->
                val tts = if (status == TextToSpeech.SUCCESS) holder[0] else null
                tts?.setOnUtteranceProgressListener(listener)
                current = tts
                d.complete(tts)
            }
        }
    }

    override fun speak(text: String, lang: Lang, options: SpeechOptions): Flow<TtsEvent> = callbackFlow {
        val pieces = SpeechText.prepare(text)
        if (pieces.isEmpty()) {
            // e.g. a reply that is only a code block: nothing to read aloud
            trySend(TtsEvent.Error("There is nothing to read aloud in this reply (code blocks are skipped)."))
            close()
            return@callbackFlow
        }
        val tts = engine().await()
        if (tts == null) {
            trySend(TtsEvent.Error("Text-to-speech is not available on this phone."))
            close()
            return@callbackFlow
        }
        val problem = configure(tts, lang, options)
        if (problem != null) {
            trySend(TtsEvent.Error(problem))
            close()
            return@callbackFlow
        }
        val pb = Playback("myai-${System.nanoTime()}", pieces, this)
        val previous = synchronized(lock) { active.also { active = pb } }
        previous?.sink?.close()  // one voice at a time
        if (!enqueue(tts, pb, 0)) {
            synchronized(lock) { if (active === pb) active = null }
            return@callbackFlow
        }
        awaitClose {
            synchronized(lock) { if (active === pb) active = null }
            tts.stop()
        }
    }

    override fun stop() {
        val pb = synchronized(lock) { active.also { active = null } }
        current?.stop()
        pb?.sink?.close()
    }

    override fun pause(): Boolean {
        val pb = synchronized(lock) { active } ?: return false
        if (pb.paused) return false
        pb.paused = true
        current?.stop()
        pb.sink.trySend(TtsEvent.Paused)
        return true
    }

    override fun resume(): Boolean {
        val pb = synchronized(lock) { active } ?: return false
        val tts = current ?: return false
        if (!pb.paused) return false
        pb.paused = false
        pb.sink.trySend(TtsEvent.Resumed)
        enqueue(tts, pb, pb.index)
        return true
    }

    override suspend fun voices(): List<VoiceOption> {
        val tts = engine().await() ?: return emptyList()
        val all = runCatching { tts.voices }.getOrNull() ?: return emptyList()
        return all
            .filter { !it.features.contains(TextToSpeech.Engine.KEY_FEATURE_NOT_INSTALLED) }
            .map {
                VoiceOption(
                    id = it.name,
                    displayName = it.locale.getDisplayName(Locale.getDefault()),
                    localeTag = it.locale.toLanguageTag(),
                    requiresNetwork = it.isNetworkConnectionRequired,
                )
            }
            .sortedWith(compareBy({ it.displayName }, { it.id }))
    }

    /** Queues [pb]'s pieces from [from]. Returns false (after reporting the error) if the engine refused. */
    private fun enqueue(tts: TextToSpeech, pb: Playback, from: Int): Boolean {
        for (i in from until pb.pieces.size) {
            val mode = if (i == from) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
            if (tts.speak(pb.pieces[i], mode, null, "${pb.id}#$i") != TextToSpeech.SUCCESS) {
                pb.sink.trySend(TtsEvent.Error("The voice engine could not start. Check the voice settings of your phone."))
                pb.sink.close()
                return false
            }
        }
        return true
    }

    /** Applies language, voice, speed and pitch. Returns a user-readable problem, or null when ready. */
    private fun configure(tts: TextToSpeech, lang: Lang, o: SpeechOptions): String? {
        val locale = o.localeTag?.let { Locale.forLanguageTag(it) } ?: when (lang) {
            Lang.UR -> Locale("ur", "PK")
            Lang.ROMAN_UR -> Locale("en", "IN")  // Roman Urdu is Latin script: the closest installed voice is English (India)
            Lang.EN -> Locale.ENGLISH
            Lang.UNKNOWN -> Locale.getDefault()
        }
        // A chosen voice is used only when it speaks the language of this reply, so an English voice is never asked
        // to read Urdu script.
        val voice = o.voiceId?.let { id ->
            runCatching { tts.voices }.getOrNull()?.firstOrNull { it.name == id && it.locale.language == locale.language }
        }
        if (voice != null) {
            if (tts.setVoice(voice) != TextToSpeech.SUCCESS) return "Could not use the selected voice."
        } else {
            val r = tts.setLanguage(locale)
            if (r == TextToSpeech.LANG_MISSING_DATA || r == TextToSpeech.LANG_NOT_SUPPORTED) {
                return "No ${locale.getDisplayLanguage(Locale.ENGLISH)} voice is installed. " +
                    "Add one in your phone's text-to-speech settings (Settings > Voice > Open voice settings)."
            }
        }
        tts.setSpeechRate(o.rate.coerceIn(MIN_FACTOR, MAX_FACTOR))
        tts.setPitch(o.pitch.coerceIn(MIN_FACTOR, MAX_FACTOR))
        return null
    }

    private companion object {
        const val MIN_FACTOR = 0.5f
        const val MAX_FACTOR = 2.0f
    }
}
