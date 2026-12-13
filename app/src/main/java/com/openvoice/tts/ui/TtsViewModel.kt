package com.openvoice.tts.ui

import android.app.Application
import android.net.Uri
import android.provider.Settings
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.openvoice.tts.OpenVoiceApplication
import com.openvoice.tts.data.TtsSettings
import com.openvoice.tts.download.ModelDownloadState
import com.openvoice.tts.model.SpeakerPreset
import com.openvoice.tts.model.TtsEngineType
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelCatalog
import com.openvoice.tts.model.TtsModelSpec
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.util.UUID

data class TtsUiState(
    val settings: TtsSettings = TtsSettings(),
    val allModels: List<TtsModelSpec> = TtsModelCatalog.builtInModels,
    val installedModelIds: Set<String> = emptySet(),
    val downloadStates: Map<String, ModelDownloadState> = emptyMap(),
    val isDefaultSystemEngine: Boolean = false,
    val currentDefaultEnginePackage: String? = null,
    val isSpeakingPreview: Boolean = false,
    val previewMessage: String? = null,
    val totalStorageBytes: Long = 0L,
) {
    fun installedModelsFor(language: TtsLanguage): List<TtsModelSpec> =
        allModels.filter { it.id in installedModelIds && it.supports(language) }

    fun activeModelFor(language: TtsLanguage): TtsModelSpec? {
        val preferred = settings.activeModelId(language)
        return allModels.firstOrNull {
            it.id == preferred && it.id in installedModelIds && it.supports(language)
        } ?: installedModelsFor(language).firstOrNull()
    }
}

class TtsViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as OpenVoiceApplication
    private val prefs = app.preferencesRepository
    private val downloadManager = app.modelDownloadManager
    private val previewPlayer = app.previewAudioPlayer

    private val defaultEnginePackage = MutableStateFlow<String?>(null)
    private val isSpeakingPreview = MutableStateFlow(false)
    private val previewMessage = MutableStateFlow<String?>(null)

    private var previewJob: Job? = null

    val uiState: StateFlow<TtsUiState> = combine(
        prefs.settingsFlow,
        downloadManager.installedModelIds,
        downloadManager.downloadStates,
        defaultEnginePackage,
        combine(isSpeakingPreview, previewMessage) { speaking, msg -> speaking to msg },
    ) { settings, installedIds, downloads, defaultPkg, (speaking, msg) ->
        TtsUiState(
            settings = settings,
            allModels = TtsModelCatalog.builtInModels + settings.customModels,
            installedModelIds = installedIds,
            downloadStates = downloads,
            isDefaultSystemEngine = defaultPkg == app.packageName,
            currentDefaultEnginePackage = defaultPkg,
            isSpeakingPreview = speaking,
            previewMessage = msg,
            totalStorageBytes = downloadManager.getTotalDiskUsageBytes(),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TtsUiState(),
    )

    init {
        refreshSystemEngineStatus()
    }

    fun refreshSystemEngineStatus() {
        downloadManager.refreshInstalledModels()
        val pkg = runCatching {
            Settings.Secure.getString(app.contentResolver, "tts_default_synth")
        }.getOrNull()
        defaultEnginePackage.value = pkg
    }

    fun setActiveModel(language: TtsLanguage, modelId: String, speakerId: Int = 0) {
        viewModelScope.launch {
            prefs.setActiveModel(language, modelId, speakerId)
        }
    }

    fun setSpeakerId(language: TtsLanguage, speakerId: Int) {
        viewModelScope.launch {
            prefs.setSpeakerId(language, speakerId)
        }
    }

    fun setSpeechRate(rate: Float) {
        viewModelScope.launch { prefs.setSpeechRate(rate) }
    }

    fun setPitch(pitch: Float) {
        viewModelScope.launch { prefs.setPitch(pitch) }
    }

    fun setVolumeGain(gain: Float) {
        viewModelScope.launch { prefs.setVolumeGain(gain) }
    }

    fun setInterSentencePauseMs(pauseMs: Int) {
        viewModelScope.launch { prefs.setInterSentencePauseMs(pauseMs) }
    }

    fun resetAudioControls() {
        viewModelScope.launch { prefs.resetAudioControls() }
    }

    fun setCombineWithSystemRatePitch(enabled: Boolean) {
        viewModelScope.launch { prefs.setCombineWithSystemRatePitch(enabled) }
    }

    fun setAutoDetectMixedLanguage(enabled: Boolean) {
        viewModelScope.launch { prefs.setAutoDetectMixedLanguage(enabled) }
    }

    fun setNumThreads(threads: Int) {
        viewModelScope.launch { prefs.setNumThreads(threads) }
    }

    fun setSupertonicSteps(steps: Int) {
        viewModelScope.launch { prefs.setSupertonicSteps(steps) }
    }

    fun downloadModel(spec: TtsModelSpec) {
        downloadManager.startDownload(spec)
    }

    fun cancelDownload(modelId: String) {
        downloadManager.cancelDownload(modelId)
    }

    fun deleteModel(spec: TtsModelSpec) {
        viewModelScope.launch {
            previewPlayer.stop()
            app.sherpaTtsEngine.release()
            downloadManager.deleteModel(spec)
        }
    }

    fun addCustomUrlModel(
        displayName: String,
        url: String,
        engineType: TtsEngineType,
        languages: Set<TtsLanguage>,
        speakerCount: Int,
    ) {
        val id = "custom-${UUID.randomUUID().toString().take(8)}"
        val spec = TtsModelSpec(
            id = id,
            displayName = displayName.trim().ifEmpty { "사용자 정의 모델" },
            description = "URL에서 직접 추가된 Sherpa-ONNX 모델",
            engineType = engineType,
            languages = languages.ifEmpty { setOf(TtsLanguage.KO, TtsLanguage.EN) },
            downloadUrl = url.trim(),
            approxSizeMb = 0,
            defaultSampleRate = if (engineType == TtsEngineType.SUPERTONIC) 44100 else 22050,
            speakers = (0 until speakerCount.coerceIn(1, 50)).map { SpeakerPreset(it, "화자 #${it + 1}") },
            isCustom = true,
        )
        viewModelScope.launch {
            prefs.addCustomModel(spec)
            downloadManager.startDownload(spec)
        }
    }

    fun importLocalModelArchive(
        displayName: String,
        uri: Uri,
        engineType: TtsEngineType,
        languages: Set<TtsLanguage>,
        speakerCount: Int,
    ) {
        val id = "local-${UUID.randomUUID().toString().take(8)}"
        val spec = TtsModelSpec(
            id = id,
            displayName = displayName.trim().ifEmpty { "로컬 모델" },
            description = "기기 저장소에서 가져온 Sherpa-ONNX 모델",
            engineType = engineType,
            languages = languages.ifEmpty { setOf(TtsLanguage.KO, TtsLanguage.EN) },
            downloadUrl = "",
            approxSizeMb = 0,
            defaultSampleRate = if (engineType == TtsEngineType.SUPERTONIC) 44100 else 22050,
            speakers = (0 until speakerCount.coerceIn(1, 50)).map { SpeakerPreset(it, "화자 #${it + 1}") },
            isCustom = true,
        )
        downloadManager.importLocalArchive(spec, uri)
    }

    fun playPreview(text: String, forcedLanguage: TtsLanguage? = null) {
        stopPreview()
        previewMessage.value = null
        previewJob = viewModelScope.launch {
            isSpeakingPreview.value = true
            try {
                previewPlayer.speak(
                    text = text,
                    settings = uiState.value.settings,
                    forcedLanguage = forcedLanguage,
                    onError = { err -> previewMessage.value = err },
                )
            } finally {
                isSpeakingPreview.value = false
            }
        }
    }

    fun stopPreview() {
        previewPlayer.stop()
        previewJob?.cancel()
        previewJob = null
        isSpeakingPreview.value = false
    }

    fun clearPreviewMessage() {
        previewMessage.value = null
    }

    override fun onCleared() {
        stopPreview()
        super.onCleared()
    }
}
