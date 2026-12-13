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
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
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
        val AUTO_DETECT_MIXED_LANG = booleanPreferencesKey("auto_detect_mixed_lang")
        val NUM_THREADS = intPreferencesKey("num_threads")
        val SUPERTONIC_STEPS = intPreferencesKey("supertonic_steps")
        val CUSTOM_MODELS_JSON = stringPreferencesKey("custom_models_json")
    }

    val settingsFlow: Flow<TtsSettings> = context.ttsDataStore.data.map { prefs ->
        TtsSettings(
            koModelId = prefs[Keys.KO_MODEL_ID] ?: "supertonic-3-multilingual-int8",
            koSpeakerId = prefs[Keys.KO_SPEAKER_ID] ?: 0,
            enModelId = prefs[Keys.EN_MODEL_ID] ?: "supertonic-3-multilingual-int8",
            enSpeakerId = prefs[Keys.EN_SPEAKER_ID] ?: 0,
            speechRate = (prefs[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.5f, 2.5f),
            pitch = (prefs[Keys.PITCH] ?: 1.0f).coerceIn(0.5f, 2.0f),
            volumeGain = (prefs[Keys.VOLUME_GAIN] ?: 1.0f).coerceIn(0.2f, 1.5f),
            interSentencePauseMs = (prefs[Keys.INTER_SENTENCE_PAUSE_MS] ?: 70).coerceIn(0, 800),
            combineWithSystemRatePitch = prefs[Keys.COMBINE_SYSTEM_RATE_PITCH] ?: true,
            autoDetectMixedLanguage = prefs[Keys.AUTO_DETECT_MIXED_LANG] ?: true,
            numThreads = (prefs[Keys.NUM_THREADS] ?: 2).coerceIn(1, 4),
            supertonicSteps = (prefs[Keys.SUPERTONIC_STEPS] ?: 5).coerceIn(2, 10),
            customModels = decodeCustomModels(prefs[Keys.CUSTOM_MODELS_JSON]),
        )
    }

    suspend fun getSnapshot(): TtsSettings = settingsFlow.first()

    suspend fun setActiveModel(language: TtsLanguage, modelId: String, speakerId: Int = 0) {
        context.ttsDataStore.edit { prefs ->
            when (language) {
                TtsLanguage.KO -> {
                    prefs[Keys.KO_MODEL_ID] = modelId
                    prefs[Keys.KO_SPEAKER_ID] = speakerId
                }
                TtsLanguage.EN -> {
                    prefs[Keys.EN_MODEL_ID] = modelId
                    prefs[Keys.EN_SPEAKER_ID] = speakerId
                }
            }
        }
    }

    suspend fun setSpeakerId(language: TtsLanguage, speakerId: Int) {
        context.ttsDataStore.edit { prefs ->
            when (language) {
                TtsLanguage.KO -> prefs[Keys.KO_SPEAKER_ID] = speakerId
                TtsLanguage.EN -> prefs[Keys.EN_SPEAKER_ID] = speakerId
            }
        }
    }

    suspend fun setSpeechRate(rate: Float) {
        context.ttsDataStore.edit { it[Keys.SPEECH_RATE] = rate.coerceIn(0.5f, 2.5f) }
    }

    suspend fun setPitch(pitch: Float) {
        context.ttsDataStore.edit { it[Keys.PITCH] = pitch.coerceIn(0.5f, 2.0f) }
    }

    suspend fun setVolumeGain(gain: Float) {
        context.ttsDataStore.edit { it[Keys.VOLUME_GAIN] = gain.coerceIn(0.2f, 1.5f) }
    }

    suspend fun setInterSentencePauseMs(pauseMs: Int) {
        context.ttsDataStore.edit { it[Keys.INTER_SENTENCE_PAUSE_MS] = pauseMs.coerceIn(0, 800) }
    }

    suspend fun resetAudioControls() {
        context.ttsDataStore.edit {
            it[Keys.SPEECH_RATE] = 1.0f
            it[Keys.PITCH] = 1.0f
            it[Keys.VOLUME_GAIN] = 1.0f
            it[Keys.INTER_SENTENCE_PAUSE_MS] = 70
        }
    }

    suspend fun setCombineWithSystemRatePitch(enabled: Boolean) {
        context.ttsDataStore.edit { it[Keys.COMBINE_SYSTEM_RATE_PITCH] = enabled }
    }

    suspend fun setAutoDetectMixedLanguage(enabled: Boolean) {
        context.ttsDataStore.edit { it[Keys.AUTO_DETECT_MIXED_LANG] = enabled }
    }

    suspend fun setNumThreads(threads: Int) {
        context.ttsDataStore.edit { it[Keys.NUM_THREADS] = threads.coerceIn(1, 4) }
    }

    suspend fun setSupertonicSteps(steps: Int) {
        context.ttsDataStore.edit { it[Keys.SUPERTONIC_STEPS] = steps.coerceIn(2, 10) }
    }

    suspend fun addCustomModel(spec: TtsModelSpec) {
        context.ttsDataStore.edit { prefs ->
            val current = decodeCustomModels(prefs[Keys.CUSTOM_MODELS_JSON]).filterNot { it.id == spec.id }
            prefs[Keys.CUSTOM_MODELS_JSON] = encodeCustomModels(current + spec)
        }
    }

    suspend fun removeCustomModel(modelId: String) {
        context.ttsDataStore.edit { prefs ->
            val current = decodeCustomModels(prefs[Keys.CUSTOM_MODELS_JSON]).filterNot { it.id == modelId }
            prefs[Keys.CUSTOM_MODELS_JSON] = encodeCustomModels(current)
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
