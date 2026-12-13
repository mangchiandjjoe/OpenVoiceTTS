package com.openvoice.tts.model

import java.util.Locale

enum class TtsLanguage(
    val iso1: String,
    val iso3: String,
    val defaultCountryIso3: String,
    val defaultCountryIso2: String,
    val displayNameKo: String,
    val displayNameEn: String,
) {
    KO(
        iso1 = "ko",
        iso3 = "kor",
        defaultCountryIso3 = "KOR",
        defaultCountryIso2 = "KR",
        displayNameKo = "한국어",
        displayNameEn = "Korean",
    ),
    EN(
        iso1 = "en",
        iso3 = "eng",
        defaultCountryIso3 = "USA",
        defaultCountryIso2 = "US",
        displayNameKo = "영어",
        displayNameEn = "English",
    );

    fun toLocale(): Locale = Locale(iso1, defaultCountryIso2)

    companion object {
        fun fromCode(lang: String?): TtsLanguage? {
            val normalized = lang?.trim()?.lowercase(Locale.ROOT) ?: return null
            return when {
                normalized == "ko" || normalized == "kor" || normalized.startsWith("ko-") || normalized.startsWith("ko_") -> KO
                normalized == "en" || normalized == "eng" || normalized.startsWith("en-") || normalized.startsWith("en_") -> EN
                else -> null
            }
        }
    }
}

enum class TtsEngineType(val badge: String) {
    SUPERTONIC("Supertonic"),
    VITS_PIPER("Piper VITS"),
    VITS_MIMIC3("Mimic3 VITS"),
    KOKORO("Kokoro"),
}

data class SpeakerPreset(
    val id: Int,
    val name: String,
    val description: String = "",
)

data class ModelFileAsset(
    val fileName: String,
    val url: String,
)

data class TtsModelSpec(
    val id: String,
    val displayName: String,
    val description: String,
    val engineType: TtsEngineType,
    val languages: Set<TtsLanguage>,
    val downloadUrl: String,
    val approxSizeMb: Int,
    val defaultSampleRate: Int,
    val speakers: List<SpeakerPreset> = listOf(SpeakerPreset(0, "기본 화자")),
    val downloadFiles: List<ModelFileAsset> = emptyList(),
    val isCustom: Boolean = false,
) {
    fun supports(language: TtsLanguage): Boolean = language in languages

    fun voiceName(language: TtsLanguage, speakerId: Int): String =
        "openvoice-${language.iso1}-$id-s$speakerId"

    companion object {
        private val VOICE_NAME_REGEX = Regex("^openvoice-(ko|en)-(.+)-s(\\d+)$")

        fun parseVoiceName(voiceName: String): Triple<TtsLanguage, String, Int>? {
            val match = VOICE_NAME_REGEX.matchEntire(voiceName) ?: return null
            val lang = TtsLanguage.fromCode(match.groupValues[1]) ?: return null
            val modelId = match.groupValues[2]
            val sid = match.groupValues[3].toIntOrNull() ?: return null
            return Triple(lang, modelId, sid)
        }
    }
}

object TtsModelCatalog {
    private const val SHERPA_TTS_RELEASES =
        "https://github.com/k2-fsa/sherpa-onnx/releases/download/tts-models"

    private val supertonicSpeakers = listOf(
        SpeakerPreset(0, "여성 1 (F1)", "차분하고 또렷한 여성 음성"),
        SpeakerPreset(1, "여성 2 (F2)", "밝고 자연스러운 여성 음성"),
        SpeakerPreset(2, "여성 3 (F3)", "부드러운 내레이션 여성 음성"),
        SpeakerPreset(3, "여성 4 (F4)", "활기찬 여성 음성"),
        SpeakerPreset(4, "여성 5 (F5)", "안정적인 안내 여성 음성"),
        SpeakerPreset(5, "남성 1 (M1)", "신뢰감 있는 남성 음성"),
        SpeakerPreset(6, "남성 2 (M2)", "부드러운 대화형 남성 음성"),
        SpeakerPreset(7, "남성 3 (M3)", "저음 톤의 차분한 남성 음성"),
        SpeakerPreset(8, "남성 4 (M4)", "명료한 뉴스 톤 남성 음성"),
        SpeakerPreset(9, "남성 5 (M5)", "친근한 남성 음성"),
    )

    val builtInModels: List<TtsModelSpec> = listOf(
        TtsModelSpec(
            id = "supertonic-3-multilingual-int8",
            displayName = "Supertonic 3 다국어 (한/영 추천 · int8)",
            description = "한국어와 영어를 단일 모델로 자연스럽게 읽는 초고속 온디바이스 양자화(int8) 모델. 10개 화자 지원.",
            engineType = TtsEngineType.SUPERTONIC,
            languages = setOf(TtsLanguage.KO, TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/sherpa-onnx-supertonic-3-tts-int8-2026-05-11.tar.bz2",
            approxSizeMb = 123,
            defaultSampleRate = 44100,
            speakers = supertonicSpeakers,
        ),
        TtsModelSpec(
            id = "supertonic-3-multilingual-fp32",
            displayName = "Supertonic 3 다국어 고음질 (한/영 · 원본 FP32)",
            description = "양자화 손실이 없는 Supertone 공식 원본 FP32 가중치. 가장 자연스러운 한국어·영어 억양과 음질을 제공합니다.",
            engineType = TtsEngineType.SUPERTONIC,
            languages = setOf(TtsLanguage.KO, TtsLanguage.EN),
            downloadUrl = "",
            approxSizeMb = 380,
            defaultSampleRate = 44100,
            speakers = supertonicSpeakers,
            downloadFiles = listOf(
                ModelFileAsset(
                    "duration_predictor.onnx",
                    "https://huggingface.co/Supertone/supertonic-3/resolve/main/onnx/duration_predictor.onnx",
                ),
                ModelFileAsset(
                    "text_encoder.onnx",
                    "https://huggingface.co/Supertone/supertonic-3/resolve/main/onnx/text_encoder.onnx",
                ),
                ModelFileAsset(
                    "vector_estimator.onnx",
                    "https://huggingface.co/Supertone/supertonic-3/resolve/main/onnx/vector_estimator.onnx",
                ),
                ModelFileAsset(
                    "vocoder.onnx",
                    "https://huggingface.co/Supertone/supertonic-3/resolve/main/onnx/vocoder.onnx",
                ),
                ModelFileAsset(
                    "tts.json",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/tts.json",
                ),
                ModelFileAsset(
                    "unicode_indexer.bin",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/unicode_indexer.bin",
                ),
                ModelFileAsset(
                    "voice.bin",
                    "https://huggingface.co/csukuangfj2/sherpa-onnx-supertonic-3-tts-int8-2026-05-11/resolve/main/voice.bin",
                ),
            ),
        ),
        TtsModelSpec(
            id = "supertonic-2-multilingual-int8",
            displayName = "Supertonic 2 한/영 경량 (5개국어 특화)",
            description = "한국어·영어 등 5개 핵심 언어에 집중한 81MB 초경량 모델. v3와 다른 억양 톤과 빠른 반응 속도를 제공합니다.",
            engineType = TtsEngineType.SUPERTONIC,
            languages = setOf(TtsLanguage.KO, TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/sherpa-onnx-supertonic-tts-int8-2026-03-06.tar.bz2",
            approxSizeMb = 81,
            defaultSampleRate = 44100,
            speakers = supertonicSpeakers,
        ),
        TtsModelSpec(
            id = "vits-mimic3-ko-kss-low",
            displayName = "Mimic3 한국어 여성 (KSS 경량)",
            description = "KSS 데이터셋 기반 초경량 한국어 VITS 모델. 저사양 기기에서도 매우 빠르게 동작합니다.",
            engineType = TtsEngineType.VITS_MIMIC3,
            languages = setOf(TtsLanguage.KO),
            downloadUrl = "$SHERPA_TTS_RELEASES/vits-mimic3-ko_KO-kss_low.tar.bz2",
            approxSizeMb = 64,
            defaultSampleRate = 22050,
            speakers = listOf(SpeakerPreset(0, "KSS 여성")),
        ),
        TtsModelSpec(
            id = "kokoro-int8-en-v0-19",
            displayName = "Kokoro-82M 영어 고음질 (int8 · 11화자)",
            description = "자연스러운 미국/영국식 억양으로 호평받는 Kokoro-82M 영어 전용 경량 모델.",
            engineType = TtsEngineType.KOKORO,
            languages = setOf(TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/kokoro-int8-en-v0_19.tar.bz2",
            approxSizeMb = 99,
            defaultSampleRate = 24000,
            speakers = (0 until 11).map { idx ->
                SpeakerPreset(idx, "Kokoro 화자 #${idx + 1}")
            },
        ),
        TtsModelSpec(
            id = "vits-piper-en-us-lessac-medium",
            displayName = "Piper 영어 여성 — Lessac (중음질)",
            description = "자연스러운 미국 영어 여성 음성. 일상 읽기 및 전자책 낭독에 적합합니다.",
            engineType = TtsEngineType.VITS_PIPER,
            languages = setOf(TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/vits-piper-en_US-lessac-medium.tar.bz2",
            approxSizeMb = 63,
            defaultSampleRate = 22050,
            speakers = listOf(SpeakerPreset(0, "Lessac (US 여성)")),
        ),
        TtsModelSpec(
            id = "vits-piper-en-us-amy-low",
            displayName = "Piper 영어 여성 — Amy (초경량)",
            description = "빠른 반응 속도와 작은 용량을 갖춘 미국 영어 경량 모델.",
            engineType = TtsEngineType.VITS_PIPER,
            languages = setOf(TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/vits-piper-en_US-amy-low.tar.bz2",
            approxSizeMb = 60,
            defaultSampleRate = 16000,
            speakers = listOf(SpeakerPreset(0, "Amy (US 여성)")),
        ),
        TtsModelSpec(
            id = "vits-piper-en-us-ryan-medium",
            displayName = "Piper 영어 남성 — Ryan (중음질)",
            description = "또렷한 발음의 미국 영어 남성 음성 모델.",
            engineType = TtsEngineType.VITS_PIPER,
            languages = setOf(TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/vits-piper-en_US-ryan-medium.tar.bz2",
            approxSizeMb = 63,
            defaultSampleRate = 22050,
            speakers = listOf(SpeakerPreset(0, "Ryan (US 남성)")),
        ),
        TtsModelSpec(
            id = "vits-piper-en-us-libritts-r-medium",
            displayName = "Piper 영어 다화자 — LibriTTS-R",
            description = "다수의 미국 영어 화자를 선택할 수 있는 Piper VITS 모델 (대표 10개 화자 프리셋 제공).",
            engineType = TtsEngineType.VITS_PIPER,
            languages = setOf(TtsLanguage.EN),
            downloadUrl = "$SHERPA_TTS_RELEASES/vits-piper-en_US-libritts_r-medium.tar.bz2",
            approxSizeMb = 76,
            defaultSampleRate = 22050,
            speakers = (0 until 10).map { idx ->
                SpeakerPreset(idx, "LibriTTS 화자 #${idx + 1}")
            },
        ),
    )

    fun findById(id: String, customModels: List<TtsModelSpec> = emptyList()): TtsModelSpec? =
        builtInModels.firstOrNull { it.id == id } ?: customModels.firstOrNull { it.id == id }
}
