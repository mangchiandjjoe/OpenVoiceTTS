package com.openvoice.tts.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.openvoice.tts.model.SpeakerPreset
import com.openvoice.tts.model.TtsEngineType
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelSpec
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject

private val Context.ttsDataStore: DataStore<Preferences> by preferencesDataStore(name = "openvoice_tts_prefs")

data class TtsSettings(
    val koModelId: String = "supertonic-3-multilingual-int8",
    val koSpeakerId: Int = 0,
    val enModelId: String = "supertonic-3-multilingual-int8",
    val enSpeakerId: Int = 0,
    val speechRate: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volumeGain: Float = 1.0f,
    val interSentencePauseMs: Int = 70,
    val combineWithSystemRatePitch: Boolean = true,
    val preferControlPanelVoice: Boolean = true,
    val autoDetectMixedLanguage: Boolean = true,
    val numThreads: Int = 2,
    val supertonicSteps: Int = 5,
    val customModels: List<TtsModelSpec> = emptyList(),
) {
    fun activeModelId(language: TtsLanguage): String = when (language) {
        TtsLanguage.KO -> koModelId
        TtsLanguage.EN -> enModelId
    }

    fun activeSpeakerId(language: TtsLanguage): Int = when (language) {
        TtsLanguage.KO -> koSpeakerId
        TtsLanguage.EN -> enSpeakerId
    }
}

class TtsPreferencesRepository(private val context: Context) {

    private object Keys {
        val KO_MODEL_ID = stringPreferencesKey("ko_model_id")
        val KO_SPEAKER_ID = intPreferencesKey("ko_speaker_id")
        val EN_MODEL_ID = stringPreferencesKey("en_model_id")
        val EN_SPEAKER_ID = intPreferencesKey("en_speaker_id")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val PITCH = floatPreferencesKey("pitch")
        val VOLUME_GAIN = floatPreferencesKey("volume_gain")
        val INTER_SENTENCE_PAUSE_MS = intPreferencesKey("inter_sentence_pause_ms")
        val COMBINE_SYSTEM_RATE_PITCH = booleanPreferencesKey("combine_system_rate_pitch")
        val PREFER_CONTROL_PANEL_VOICE = booleanPreferencesKey("prefer_control_panel_voice")
        val AUTO_DETECT_MIXED_LANG = booleanPreferencesKey("auto_detect_mixed_lang")
        val NUM_THREADS = intPreferencesKey("num_threads")
        val SUPERTONIC_STEPS = intPreferencesKey("supertonic_steps")
        val CUSTOM_MODELS_JSON = stringPreferencesKey("custom_models_json")
    }

    private val repoScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val initLock = Any()

    @Volatile
    private var initialized = false

    private val _liveSettings = MutableStateFlow(TtsSettings())
    val settingsFlow: StateFlow<TtsSettings> = _liveSettings.asStateFlow()

    private val persistSignal = Channel<Unit>(Channel.CONFLATED)

    init {
        repoScope.launch {
            ensureInitialized()
        }
        repoScope.launch {
            for (signal in persistSignal) {
                // Coalesce rapid slider drags into a single atomic DataStore write
                delay(80)
                while (persistSignal.tryReceive().isSuccess) {
                    // drain pending signals
                }
                val snapshot = _liveSettings.value
                writeToDataStore(snapshot)
            }
        }
    }

    fun getSnapshotSync(): TtsSettings {
        ensureInitialized()
        return _liveSettings.value
    }

    suspend fun getSnapshot(): TtsSettings = getSnapshotSync()

    fun setActiveModel(language: TtsLanguage, modelId: String, speakerId: Int = 0) {
        updateSettings { current ->
            when (language) {
                TtsLanguage.KO -> current.copy(koModelId = modelId, koSpeakerId = speakerId)
                TtsLanguage.EN -> current.copy(enModelId = modelId, enSpeakerId = speakerId)
            }
        }
    }

    fun setSpeakerId(language: TtsLanguage, speakerId: Int) {
        updateSettings { current ->
            when (language) {
                TtsLanguage.KO -> current.copy(koSpeakerId = speakerId)
                TtsLanguage.EN -> current.copy(enSpeakerId = speakerId)
            }
        }
    }

    fun setSpeechRate(rate: Float) {
        updateSettings { it.copy(speechRate = rate.coerceIn(0.5f, 2.5f)) }
    }

    fun setPitch(pitch: Float) {
        updateSettings { it.copy(pitch = pitch.coerceIn(0.5f, 2.0f)) }
    }

    fun setVolumeGain(gain: Float) {
        updateSettings { it.copy(volumeGain = gain.coerceIn(0.2f, 1.5f)) }
    }

    fun setInterSentencePauseMs(pauseMs: Int) {
        updateSettings { it.copy(interSentencePauseMs = pauseMs.coerceIn(0, 800)) }
    }

    fun resetAudioControls() {
        updateSettings {
            it.copy(
                speechRate = 1.0f,
                pitch = 1.0f,
                volumeGain = 1.0f,
                interSentencePauseMs = 70,
            )
        }
    }

    fun setCombineWithSystemRatePitch(enabled: Boolean) {
        updateSettings { it.copy(combineWithSystemRatePitch = enabled) }
    }

    fun setPreferControlPanelVoice(enabled: Boolean) {
        updateSettings { it.copy(preferControlPanelVoice = enabled) }
    }

    fun setAutoDetectMixedLanguage(enabled: Boolean) {
        updateSettings { it.copy(autoDetectMixedLanguage = enabled) }
    }

    fun setNumThreads(threads: Int) {
        updateSettings { it.copy(numThreads = threads.coerceIn(1, 4)) }
    }

    fun setSupertonicSteps(steps: Int) {
        updateSettings { it.copy(supertonicSteps = steps.coerceIn(2, 10)) }
    }

    fun addCustomModel(spec: TtsModelSpec) {
        updateSettings { current ->
            val filtered = current.customModels.filterNot { it.id == spec.id }
            current.copy(customModels = filtered + spec)
        }
    }

    fun removeCustomModel(modelId: String) {
        updateSettings { current ->
            current.copy(customModels = current.customModels.filterNot { it.id == modelId })
        }
    }

    private inline fun updateSettings(crossinline transform: (TtsSettings) -> TtsSettings) {
        ensureInitialized()
        _liveSettings.update { transform(it) }
        persistSignal.trySend(Unit)
    }

    private fun ensureInitialized() {
        if (initialized) return
        synchronized(initLock) {
            if (initialized) return
            val loaded = runBlocking(Dispatchers.IO) {
                runCatching { mapPreferences(context.ttsDataStore.data.first()) }
                    .getOrDefault(TtsSettings())
            }
            _liveSettings.value = loaded
            initialized = true
        }
    }

    private fun mapPreferences(prefs: Preferences): TtsSettings {
        return TtsSettings(
            koModelId = prefs[Keys.KO_MODEL_ID] ?: "supertonic-3-multilingual-int8",
            koSpeakerId = prefs[Keys.KO_SPEAKER_ID] ?: 0,
            enModelId = prefs[Keys.EN_MODEL_ID] ?: "supertonic-3-multilingual-int8",
            enSpeakerId = prefs[Keys.EN_SPEAKER_ID] ?: 0,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.5f),
            pitch = (prefs[Keys.PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            volumeGain = (prefs[Keys.VOLUME_GAIN] ?: 1.0f).coerceIn(0.2f, 1.5f),
            interSentencePauseMs = (prefs[Keys.INTER_SENTENCE_PAUSE_MS] ?: 70).coerceIn(0, 800),
            combineWithSystemRatePitch = prefs[Keys.COMBINE_SYSTEM_RATE_PITCH] ?: true,
            preferControlPanelVoice = prefs[Keys.PREFER_CONTROL_PANEL_VOICE] ?: true,
            autoDetectMixedLanguage = prefs[Keys.AUTO_DETECT_MIXED_LANG] ?: true,
            numThreads = (prefs[Keys.NUM_THREADS] ?: 2).coerceIn(1, 4),
            supertonicSteps = (prefs[Keys.SUPERTONIC_STEPS] ?: 5).coerceIn(2, 10),
            customModels = decodeCustomModels(prefs[Keys.CUSTOM_MODELS_JSON]),
        )
    }

    private suspend fun writeToDataStore(settings: TtsSettings) {
        context.ttsDataStore.edit { prefs ->
            prefs[Keys.KO_MODEL_ID] = settings.koModelId
            prefs[Keys.KO_SPEAKER_ID] = settings.koSpeakerId
            prefs[Keys.EN_MODEL_ID] = settings.enModelId
            prefs[Keys.EN_SPEAKER_ID] = settings.enSpeakerId
            prefs[Keys.SPEECH_RATE] = settings.speechRate
            prefs[Keys.PITCH] = settings.pitch
            prefs[Keys.VOLUME_GAIN] = settings.volumeGain
            prefs[Keys.INTER_SENTENCE_PAUSE_MS] = settings.interSentencePauseMs
            prefs[Keys.COMBINE_SYSTEM_RATE_PITCH] = settings.combineWithSystemRatePitch
            prefs[Keys.PREFER_CONTROL_PANEL_VOICE] = settings.preferControlPanelVoice
            prefs[Keys.AUTO_DETECT_MIXED_LANG] = settings.autoDetectMixedLanguage
            prefs[Keys.NUM_THREADS] = settings.numThreads
            prefs[Keys.SUPERTONIC_STEPS] = settings.supertonicSteps
            prefs[Keys.CUSTOM_MODELS_JSON] = encodeCustomModels(settings.customModels)
        }
    }

    private fun encodeCustomModels(models: List<TtsModelSpec>): String {
        val arr = JSONArray()
        for (m in models) {
            val obj = JSONObject().apply {
                put("id", m.id)
                put("displayName", m.displayName)
                put("description", m.description)
                put("engineType", m.engineType.name)
                put("languages", JSONArray(m.languages.map { it.iso1 }))
                put("downloadUrl", m.downloadUrl)
                put("approxSizeMb", m.approxSizeMb)
                put("defaultSampleRate", m.defaultSampleRate)
                put("speakerCount", m.speakers.size)
            }
            arr.put(obj)
        }
        return arr.toString()
    }

    private fun decodeCustomModels(raw: String?): List<TtsModelSpec> {
        if (raw.isNullOrBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            buildList {
                for (i in 0 until arr.length()) {
                    val obj = arr.getJSONObject(i)
                    val langsArr = obj.optJSONArray("languages")
                    val langs = buildSet {
                        if (langsArr != null) {
                            for (j in 0 until langsArr.length()) {
                                TtsLanguage.fromCode(langsArr.optString(j))?.let { add(it) }
                            }
                        }
                    }.ifEmpty { setOf(TtsLanguage.KO, TtsLanguage.EN) }
                    val speakerCount = obj.optInt("speakerCount", 1).coerceAtLeast(1)
                    add(
                        TtsModelSpec(
                            id = obj.getString("id"),
                            displayName = obj.getString("displayName"),
                            description = obj.optString("description", "사용자 추가 모델"),
                            engineType = runCatching {
                                TtsEngineType.valueOf(obj.getString("engineType"))
                            }.getOrDefault(TtsEngineType.VITS_PIPER),
                            languages = langs,
                            downloadUrl = obj.optString("downloadUrl", ""),
                            approxSizeMb = obj.optInt("approxSizeMb", 80),
                            defaultSampleRate = obj.optInt("defaultSampleRate", 22050),
                            speakers = (0 until speakerCount).map { idx ->
                                SpeakerPreset(idx, "화자 #${idx + 1}")
                            },
                            isCustom = true,
                        )
                    )
                }
            }
        }.getOrDefault(emptyList())
    }
}
