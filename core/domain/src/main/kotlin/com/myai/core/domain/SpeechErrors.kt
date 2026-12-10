package com.myai.core.domain

/**
 * User-readable explanations for speech-recognition errors. Codes 1..15 are the values of
 * `android.speech.SpeechRecognizer.ERROR_*` (copied here so this stays pure Kotlin); negative codes are ours.
 */
object SpeechErrors {
    const val ON_DEVICE_UNAVAILABLE = -1
    const val NO_RECOGNIZER = -2
    const val START_FAILED = -3

    private const val NETWORK_TIMEOUT = 1
    private const val NETWORK = 2
    private const val AUDIO = 3
    private const val SERVER = 4
    private const val CLIENT = 5
    private const val SPEECH_TIMEOUT = 6
    private const val NO_MATCH = 7
    private const val RECOGNIZER_BUSY = 8
    private const val INSUFFICIENT_PERMISSIONS = 9
    private const val TOO_MANY_REQUESTS = 10
    private const val SERVER_DISCONNECTED = 11
    private const val LANGUAGE_NOT_SUPPORTED = 12
    private const val LANGUAGE_UNAVAILABLE = 13

    /** Nothing was said or nothing could be understood: a normal outcome, not a fault. */
    fun isNoSpeech(code: Int): Boolean = code == SPEECH_TIMEOUT || code == NO_MATCH

    fun isPermission(code: Int): Boolean = code == INSUFFICIENT_PERMISSIONS

    fun describe(code: Int): String = when (code) {
        SPEECH_TIMEOUT -> "No speech heard. Tap the microphone and try again."
        NO_MATCH -> "Could not understand that. Try again, closer to the microphone."
        INSUFFICIENT_PERMISSIONS -> "Microphone permission is needed. Allow it in the app settings."
        AUDIO -> "Could not record audio. Another app may be using the microphone."
        CLIENT -> "Speech recognition stopped unexpectedly. Try again."
        RECOGNIZER_BUSY -> "The speech recognizer is busy. Wait a moment and try again."
        NETWORK_TIMEOUT, NETWORK, SERVER, SERVER_DISCONNECTED, TOO_MANY_REQUESTS ->
            "The speech recognizer needed the network and could not reach it. Install the offline speech pack for " +
                "your language in your phone's voice settings, then try again."
        LANGUAGE_NOT_SUPPORTED ->
            "The phone's speech recognizer does not support this language. Pick another in Settings > Voice."
        LANGUAGE_UNAVAILABLE ->
            "The speech pack for this language is not installed on this phone. Install it in your phone's voice " +
                "settings (offline speech recognition), then try again."
        ON_DEVICE_UNAVAILABLE ->
            "On-device speech recognition is not available on this phone. You can switch off \"On-device " +
                "recognition only\" in Settings > Voice, but then the audio may be processed by your phone's " +
                "speech service (for example Google's) and may leave the phone."
        NO_RECOGNIZER -> "This phone has no speech recognition service installed."
        START_FAILED -> "Could not start the microphone."
        else -> "Speech recognition failed (code $code). Check the microphone and language packs."
    }
}
