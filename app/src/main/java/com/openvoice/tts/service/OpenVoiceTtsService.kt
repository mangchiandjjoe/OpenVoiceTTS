package com.openvoice.tts.service

import android.media.AudioFormat
import android.speech.tts.SynthesisCallback
import android.speech.tts.SynthesisRequest
import android.speech.tts.TextToSpeech
import android.speech.tts.TextToSpeechService
import android.speech.tts.Voice
import android.util.Log
import com.openvoice.tts.OpenVoiceApplication
import com.openvoice.tts.engine.PitchShiftProcessor
import com.openvoice.tts.engine.SynthesisOptions
import com.openvoice.tts.engine.TextSegment
import com.openvoice.tts.engine.TextSegmenter
import com.openvoice.tts.model.TtsEngineType
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelCatalog
import com.openvoice.tts.model.TtsModelSpec
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android OS-level [TextToSpeechService] implementation that replaces Google TTS
 * once selected in System Settings -> Accessibility / System -> Text-to-speech output.
 */
class OpenVoiceTtsService : TextToSpeechService() {

    private val app: OpenVoiceApplication
        get() = application as OpenVoiceApplication

    private val isStopped = AtomicBoolean(false)

    @Volatile
    private var currentLanguage: TtsLanguage = TtsLanguage.KO

    @Volatile
    private var requestedVoiceName: String? = null

    override fun onIsLanguageAvailable(lang: String?, country: String?, variant: String?): Int {
        val ttsLang = TtsLanguage.fromCode(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        val settings = app.preferencesRepository.getSnapshotSync()
        val installed = app.modelDownloadManager.resolveInstalledModelForLanguage(
            language = ttsLang,
            preferredModelId = settings.activeModelId(ttsLang),
            customModels = settings.customModels,
        )

        if (installed == null) {
            return TextToSpeech.LANG_MISSING_DATA
        }

        if (country.isNullOrBlank()) {
            return TextToSpeech.LANG_AVAILABLE
        }
        val normalizedCountry = country.uppercase()
        val exactCountry = normalizedCountry == ttsLang.defaultCountryIso3 ||
            normalizedCountry == ttsLang.defaultCountryIso2
        return if (exactCountry) {
            TextToSpeech.LANG_COUNTRY_AVAILABLE
        } else {
            TextToSpeech.LANG_AVAILABLE
        }
    }

    override fun onGetLanguage(): Array<String> {
        val lang = currentLanguage
        return arrayOf(lang.iso3, lang.defaultCountryIso3, "")
    }

    override fun onLoadLanguage(lang: String?, country: String?, variant: String?): Int {
        val availability = onIsLanguageAvailable(lang, country, variant)
        if (availability == TextToSpeech.LANG_NOT_SUPPORTED || availability == TextToSpeech.LANG_MISSING_DATA) {
            return availability
        }

        val ttsLang = TtsLanguage.fromCode(lang) ?: return TextToSpeech.LANG_NOT_SUPPORTED
        currentLanguage = ttsLang
        requestedVoiceName = null

        val settings = app.preferencesRepository.getSnapshotSync()
        val spec = app.modelDownloadManager.resolveInstalledModelForLanguage(
            language = ttsLang,
            preferredModelId = settings.activeModelId(ttsLang),
            customModels = settings.customModels,
        ) ?: return TextToSpeech.LANG_MISSING_DATA

        return try {
            app.sherpaTtsEngine.ensureLoaded(
                spec = spec,
                modelDir = app.modelDownloadManager.getModelDir(spec.id),
                numThreads = settings.numThreads,
            )
            availability
        } catch (t: Throwable) {
            Log.e(TAG, "Failed preloading language $ttsLang (${spec.id})", t)
            TextToSpeech.LANG_MISSING_DATA
        }
    }

    override fun onGetVoices(): List<Voice> {
        app.modelDownloadManager.refreshInstalledModels()
        val settings = app.preferencesRepository.getSnapshotSync()
        val installedModels = app.modelDownloadManager.getInstalledModels(settings.customModels)

        val voices = mutableListOf<Voice>()
        for (model in installedModels) {
            val quality = when (model.engineType) {
                TtsEngineType.SUPERTONIC,
                TtsEngineType.KOKORO,
                -> Voice.QUALITY_HIGH
                TtsEngineType.VITS_PIPER, TtsEngineType.VITS_MIMIC3 -> Voice.QUALITY_NORMAL
            }
            for (language in model.languages) {
                for (speaker in model.speakers) {
                    voices += Voice(
                        model.voiceName(language, speaker.id),
                        language.toLocale(),
                        quality,
                        Voice.LATENCY_NORMAL,
                        false,
                        emptySet(),
                    )
                }
            }
        }
        return voices
    }

    override fun onIsValidVoiceName(voiceName: String?): Int {
        if (voiceName.isNullOrBlank()) return TextToSpeech.ERROR
        val parsed = TtsModelSpec.parseVoiceName(voiceName) ?: return TextToSpeech.ERROR
        val (lang, modelId, _) = parsed
        val settings = app.preferencesRepository.getSnapshotSync()
        val spec = TtsModelCatalog.findById(modelId, settings.customModels) ?: return TextToSpeech.ERROR
        return if (spec.supports(lang) && app.modelDownloadManager.isModelInstalled(spec.id)) {
            TextToSpeech.SUCCESS
        } else {
            TextToSpeech.ERROR
        }
    }

    override fun onLoadVoice(voiceName: String?): Int {
        if (voiceName.isNullOrBlank()) return TextToSpeech.ERROR
        val parsed = TtsModelSpec.parseVoiceName(voiceName) ?: return TextToSpeech.ERROR
        val (lang, modelId, _) = parsed
        val settings = app.preferencesRepository.getSnapshotSync()
        val targetSpec = if (settings.preferControlPanelVoice) {
            app.modelDownloadManager.resolveInstalledModelForLanguage(
                language = lang,
                preferredModelId = settings.activeModelId(lang),
                customModels = settings.customModels,
            )
        } else {
            TtsModelCatalog.findById(modelId, settings.customModels)
        } ?: return TextToSpeech.ERROR
        if (!targetSpec.supports(lang) || !app.modelDownloadManager.isModelInstalled(targetSpec.id)) {
            return TextToSpeech.ERROR
        }

        currentLanguage = lang
        requestedVoiceName = if (settings.preferControlPanelVoice) null else voiceName
        return try {
            app.sherpaTtsEngine.ensureLoaded(
                spec = targetSpec,
                modelDir = app.modelDownloadManager.getModelDir(targetSpec.id),
                numThreads = settings.numThreads,
            )
            TextToSpeech.SUCCESS
        } catch (t: Throwable) {
            Log.e(TAG, "Failed loading voice $voiceName", t)
            TextToSpeech.ERROR
        }
    }

    override fun onGetDefaultVoiceNameFor(lang: String?, country: String?, variant: String?): String? {
        val ttsLang = TtsLanguage.fromCode(lang) ?: return null
        val settings = app.preferencesRepository.getSnapshotSync()
        val spec = app.modelDownloadManager.resolveInstalledModelForLanguage(
            language = ttsLang,
            preferredModelId = settings.activeModelId(ttsLang),
            customModels = settings.customModels,
        ) ?: return null
        val sid = settings.activeSpeakerId(ttsLang).coerceIn(0, (spec.speakers.size - 1).coerceAtLeast(0))
        return spec.voiceName(ttsLang, sid)
    }

    override fun onStop() {
        Log.i(TAG, "onStop() called")
        isStopped.set(true)
    }

    override fun onSynthesizeText(request: SynthesisRequest?, callback: SynthesisCallback?) {
        if (request == null || callback == null) return

        isStopped.set(false)
        val rawText = request.charSequenceText?.toString().orEmpty().trim()
        Log.i(
            TAG,
            "onSynthesizeText len=${rawText.length}, lang=${request.language}, " +
                "rate=${request.speechRate}, pitch=${request.pitch}, voice=${request.voiceName}, " +
                "text='${rawText.take(60)}'",
        )
        if (rawText.isEmpty()) {
            callback.start(22050, AudioFormat.ENCODING_PCM_16BIT, 1)
            callback.done()
            return
        }

        val settings = app.preferencesRepository.getSnapshotSync()
        val requestVoiceParsed = if (settings.preferControlPanelVoice) {
            null
        } else {
            (request.voiceName ?: requestedVoiceName)?.let { TtsModelSpec.parseVoiceName(it) }
        }

        val defaultLang = requestVoiceParsed?.first
            ?: TtsLanguage.fromCode(request.language)
            ?: currentLanguage

        val systemRate = (request.speechRate.takeIf { it > 0 } ?: 100) / 100f
        val systemPitch = (request.pitch.takeIf { it > 0 } ?: 100) / 100f

        val effectiveSpeed = if (settings.combineWithSystemRatePitch) {
            (settings.speechRate * systemRate).coerceIn(0.5f, 2.5f)
        } else {
            settings.speechRate
        }
        val effectivePitch = if (settings.combineWithSystemRatePitch) {
            (settings.pitch * systemPitch).coerceIn(0.5f, 2.0f)
        } else {
            settings.pitch
        }
        Log.i(TAG, "effectiveSpeed=$effectiveSpeed (app=${settings.speechRate}, sys=$systemRate), effectivePitch=$effectivePitch")

        val useMixedDetection = settings.autoDetectMixedLanguage && requestVoiceParsed == null
        val segments: List<TextSegment> = TextSegmenter.segment(
            rawText = rawText,
            defaultLanguage = defaultLang,
            autoDetectMixedLanguage = useMixedDetection,
        )
        Log.i(TAG, "Segmented into ${segments.size} segments: ${segments.map { "${it.language.iso1}:'${it.text.take(25)}'" }}")

        var startedSampleRate = -1

        try {
            for (segment in segments) {
                if (isStopped.get()) break

                val resolved = resolveModelAndSpeaker(
                    language = segment.language,
                    explicitVoice = requestVoiceParsed,
                    preferredModelId = settings.activeModelId(segment.language),
                    preferredSpeakerId = settings.activeSpeakerId(segment.language),
                    customModels = settings.customModels,
                )
                if (resolved == null) {
                    Log.w(TAG, "No installed model for language ${segment.language}")
                    if (startedSampleRate == -1) {
                        callback.error(TextToSpeech.ERROR_NOT_INSTALLED_YET)
                        return
                    }
                    continue
                }
                val (spec, speakerId) = resolved

                val options = SynthesisOptions(
                    language = segment.language,
                    speakerId = speakerId,
                    speed = effectiveSpeed,
                    pitch = effectivePitch,
                    volumeGain = settings.volumeGain,
                    interSentencePauseMs = settings.interSentencePauseMs,
                    numThreads = settings.numThreads,
                    supertonicSteps = settings.supertonicSteps,
                )

                var segmentSampleRate = spec.defaultSampleRate

                app.sherpaTtsEngine.synthesizeStreaming(
                    text = segment.text,
                    spec = spec,
                    modelDir = app.modelDownloadManager.getModelDir(spec.id),
                    options = options,
                    cancelled = isStopped,
                    onStart = { modelSampleRate ->
                        segmentSampleRate = modelSampleRate
                        if (startedSampleRate == -1) {
                            startedSampleRate = modelSampleRate
                            callback.start(modelSampleRate, AudioFormat.ENCODING_PCM_16BIT, 1)
                        }
                    },
                    onPcmChunk = { pcmChunk ->
                        if (isStopped.get()) {
                            false
                        } else {
                            val alignedPcm = if (startedSampleRate > 0 && segmentSampleRate != startedSampleRate) {
                                PitchShiftProcessor.resamplePcm16Le(pcmChunk, segmentSampleRate, startedSampleRate)
                            } else {
                                pcmChunk
                            }
                            emitToCallback(callback, alignedPcm)
                        }
                    },
                )
            }

            if (startedSampleRate == -1 && !isStopped.get()) {
                callback.start(22050, AudioFormat.ENCODING_PCM_16BIT, 1)
            }
            callback.done()
        } catch (t: Throwable) {
            Log.e(TAG, "Synthesis error for text length=${rawText.length}", t)
            callback.error(TextToSpeech.ERROR_SYNTHESIS)
        }
    }

    private fun resolveModelAndSpeaker(
        language: TtsLanguage,
        explicitVoice: Triple<TtsLanguage, String, Int>?,
        preferredModelId: String,
        preferredSpeakerId: Int,
        customModels: List<TtsModelSpec>,
    ): Pair<TtsModelSpec, Int>? {
        if (explicitVoice != null && explicitVoice.first == language) {
            val spec = TtsModelCatalog.findById(explicitVoice.second, customModels)
            if (spec != null && app.modelDownloadManager.isModelInstalled(spec.id)) {
                return spec to explicitVoice.third
            }
        }
        val spec = app.modelDownloadManager.resolveInstalledModelForLanguage(
            language = language,
            preferredModelId = preferredModelId,
            customModels = customModels,
        ) ?: return null
        return spec to preferredSpeakerId
    }

    private fun emitToCallback(callback: SynthesisCallback, pcm: ByteArray): Boolean {
        val maxBuf = callback.maxBufferSize.coerceAtLeast(1024)
        var offset = 0
        while (offset < pcm.size && !isStopped.get()) {
            val chunkLen = minOf(maxBuf, pcm.size - offset)
            val status = callback.audioAvailable(pcm, offset, chunkLen)
            if (status != TextToSpeech.SUCCESS) {
                return false
            }
            offset += chunkLen
        }
        return !isStopped.get()
    }

    override fun onDestroy() {
        isStopped.set(true)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "OpenVoiceTtsService"
    }
}
