package com.myai.core.datastore

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.myai.core.domain.SettingsRepository
import com.myai.core.model.AppSettings
import com.myai.core.model.ThemeMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import javax.inject.Inject
import javax.inject.Singleton

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "settings")

@Singleton
class SettingsStore @Inject constructor(
    @ApplicationContext private val context: Context,
) : SettingsRepository {

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val defaultModel = stringPreferencesKey("default_model_id")
        val offlineOnly = booleanPreferencesKey("offline_only")
        val memory = booleanPreferencesKey("memory_enabled")
        val tts = booleanPreferencesKey("tts_enabled")
        val sttLocale = stringPreferencesKey("stt_locale")
        val temperature = floatPreferencesKey("temperature")
        val topP = floatPreferencesKey("top_p")
        val maxNew = intPreferencesKey("max_new_tokens")
        val ctx = intPreferencesKey("context_window")
        val threads = intPreferencesKey("threads")
        val history = intPreferencesKey("history_message_limit")
        val system = stringPreferencesKey("system_prompt")
        val sttOnDevice = booleanPreferencesKey("stt_on_device_only")
        val voiceAutoSend = booleanPreferencesKey("voice_auto_send")
        val ttsLocale = stringPreferencesKey("tts_locale")
        val ttsVoice = stringPreferencesKey("tts_voice")
        val ttsRate = floatPreferencesKey("tts_rate")
        val ttsPitch = floatPreferencesKey("tts_pitch")
    }

    override val settings: Flow<AppSettings> = context.settingsDataStore.data.map { it.toSettings() }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.settingsDataStore.edit { prefs ->
            val next = transform(prefs.toSettings())
            prefs[Keys.theme] = next.themeMode.name
            setOrRemove(prefs, Keys.defaultModel, next.defaultModelId)
            prefs[Keys.offlineOnly] = next.offlineOnly
            prefs[Keys.memory] = next.memoryEnabled
            prefs[Keys.tts] = next.ttsEnabled
            setOrRemove(prefs, Keys.sttLocale, next.sttLocale)
            prefs[Keys.temperature] = next.temperature
            prefs[Keys.topP] = next.topP
            prefs[Keys.maxNew] = next.maxNewTokens
            prefs[Keys.ctx] = next.contextWindow
            prefs[Keys.threads] = next.threads
            prefs[Keys.history] = next.historyMessageLimit
            prefs[Keys.system] = next.systemPrompt
            prefs[Keys.sttOnDevice] = next.sttOnDeviceOnly
            prefs[Keys.voiceAutoSend] = next.voiceAutoSend
            setOrRemove(prefs, Keys.ttsLocale, next.ttsLocale)
            setOrRemove(prefs, Keys.ttsVoice, next.ttsVoice)
            prefs[Keys.ttsRate] = next.ttsRate
            prefs[Keys.ttsPitch] = next.ttsPitch
        }
    }

    private fun setOrRemove(prefs: androidx.datastore.preferences.core.MutablePreferences,
                            key: Preferences.Key<String>, value: String?) {
        if (value == null) prefs.remove(key) else prefs[key] = value
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = this[Keys.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            defaultModelId = this[Keys.defaultModel],
            offlineOnly = this[Keys.offlineOnly] ?: d.offlineOnly,
            memoryEnabled = this[Keys.memory] ?: d.memoryEnabled,
            ttsEnabled = this[Keys.tts] ?: d.ttsEnabled,
            sttLocale = this[Keys.sttLocale],
            temperature = this[Keys.temperature] ?: d.temperature,
            topP = this[Keys.topP] ?: d.topP,
            maxNewTokens = this[Keys.maxNew] ?: d.maxNewTokens,
            contextWindow = this[Keys.ctx] ?: d.contextWindow,
            threads = this[Keys.threads] ?: d.threads,
            historyMessageLimit = this[Keys.history] ?: d.historyMessageLimit,
            systemPrompt = this[Keys.system] ?: d.systemPrompt,
            sttOnDeviceOnly = this[Keys.sttOnDevice] ?: d.sttOnDeviceOnly,
            voiceAutoSend = this[Keys.voiceAutoSend] ?: d.voiceAutoSend,
            ttsLocale = this[Keys.ttsLocale],
            ttsVoice = this[Keys.ttsVoice],
            ttsRate = this[Keys.ttsRate] ?: d.ttsRate,
            ttsPitch = this[Keys.ttsPitch] ?: d.ttsPitch,
        )
    }
}
