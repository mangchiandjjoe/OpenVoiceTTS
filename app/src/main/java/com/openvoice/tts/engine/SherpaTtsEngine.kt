package com.openvoice.tts.engine

import android.util.Log
import com.k2fsa.sherpa.onnx.GenerationConfig
import com.k2fsa.sherpa.onnx.OfflineTts
import com.k2fsa.sherpa.onnx.OfflineTtsConfig
import com.k2fsa.sherpa.onnx.OfflineTtsKokoroModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsSupertonicModelConfig
import com.k2fsa.sherpa.onnx.OfflineTtsVitsModelConfig
import com.openvoice.tts.model.TtsEngineType
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelSpec
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean

data class SynthesisOptions(
    val language: TtsLanguage,
    val speakerId: Int = 0,
    val speed: Float = 1.0f,
    val pitch: Float = 1.0f,
    val volumeGain: Float = 1.0f,
    val interSentencePauseMs: Int = 70,
    val numThreads: Int = 2,
    val supertonicSteps: Int = 5,
)

/**
 * Thread-safe wrapper around Sherpa-ONNX [OfflineTts] supporting Supertonic (multilingual KO/EN),
 * VITS/Piper/Mimic3, and Kokoro models loaded dynamically from internal app storage.
 */
class SherpaTtsEngine {

    private val lock = Any()
    private var loadedModelId: String? = null
    private var loadedThreads: Int = -1
    private var activeTts: OfflineTts? = null
    private var activeSampleRate: Int = 22050

    val currentSampleRate: Int
        get() = synchronized(lock) { activeSampleRate }

    /**
     * Ensures the requested [spec] in [modelDir] is loaded into memory.
     * Returns the native audio sample rate of the loaded model.
     */
    fun ensureLoaded(spec: TtsModelSpec, modelDir: File, numThreads: Int): Int {
        synchronized(lock) {
            if (loadedModelId == spec.id && loadedThreads == numThreads && activeTts != null) {
                return activeTts!!.sampleRate()
            }

            releaseSherpaLocked()

            val config = buildConfig(spec, modelDir, numThreads.coerceIn(1, 4))
            Log.i(TAG, "Loading Sherpa-ONNX model '${spec.id}' (${spec.engineType}) from ${modelDir.absolutePath}")
            val tts = OfflineTts(assetManager = null, config = config)
            activeTts = tts
            loadedModelId = spec.id
            loadedThreads = numThreads
            activeSampleRate = tts.sampleRate()
            return activeSampleRate
        }
    }

    /**
     * Synthesizes [text] using [spec] and streams 16-bit signed LE PCM chunks to [onPcmChunk].
     * Calls [onStart] once with the actual model sample rate before emitting audio.
     */
    fun synthesizeStreaming(
        text: String,
        spec: TtsModelSpec,
        modelDir: File,
        options: SynthesisOptions,
        cancelled: AtomicBoolean,
        onStart: (sampleRate: Int) -> Unit,
        onPcmChunk: (pcm16Le: ByteArray) -> Boolean,
    ) {
        if (text.isBlank() || cancelled.get()) return

        synchronized(lock) {
            val sampleRate = ensureLoaded(spec, modelDir, options.numThreads)
            if (cancelled.get()) return

            val tts = activeTts ?: error("OfflineTts failed to initialize for ${spec.id}")

            onStart(sampleRate)

            val safeSpeed = options.speed.coerceIn(0.5f, 2.5f)
            val maxSpeakers = tts.numSpeakers().coerceAtLeast(1)
            val safeSid = options.speakerId.coerceIn(0, maxSpeakers - 1)
            // Supertonic's native `speed` parameter collapses short Korean words (e.g. "맞다.")
            // into silence/truncated syllables when speed > 1.0, so synthesize at 1.0x and apply
            // exact linear WSOLA time-scaling in DSP instead.
            val useDspSpeed = spec.engineType == TtsEngineType.SUPERTONIC
            val dspSpeed = if (useDspSpeed) safeSpeed else 1.0f

            val chunkCallback: (FloatArray) -> Int = { rawSamples ->
                if (cancelled.get()) {
                    0
                } else {
                    val trimmed = PitchShiftProcessor.trimEdgeSilence(
                        samples = rawSamples,
                        sampleRate = sampleRate,
                        leadingKeepMs = 15,
                        trailingKeepMs = if (options.interSentencePauseMs == 0) 3 else 8,
                    )
                    val processed = PitchShiftProcessor.process(
                        samples = trimmed,
                        sampleRate = sampleRate,
                        speed = dspSpeed,
                        pitch = options.pitch,
                        gain = options.volumeGain,
                    )
                    val withPause = PitchShiftProcessor.appendTrailingSilence(
                        samples = processed,
                        sampleRate = sampleRate,
                        pauseMs = (options.interSentencePauseMs - 8).coerceAtLeast(0),
                    )
                    val pcmBytes = PitchShiftProcessor.floatToPcm16Le(withPause)
                    val keepGoing = onPcmChunk(pcmBytes)
                    if (keepGoing && !cancelled.get()) 1 else 0
                }
            }

            val normalizedText = normalizePunctuation(text)
            if (normalizedText.isBlank()) return

            when (spec.engineType) {
                TtsEngineType.SUPERTONIC -> {
                    val genConfig = GenerationConfig(
                        sid = safeSid,
                        speed = 1.0f,
                        numSteps = options.supertonicSteps.coerceIn(2, 10),
                        extra = mapOf("lang" to options.language.iso1),
                    )
                    tts.generateWithConfigAndCallback(
                        text = normalizedText,
                        config = genConfig,
                        callback = chunkCallback,
                    )
                }

                TtsEngineType.VITS_PIPER,
                TtsEngineType.VITS_MIMIC3,
                TtsEngineType.KOKORO,
                -> {
                    tts.generateWithCallback(
                        text = normalizedText,
                        sid = safeSid,
                        speed = safeSpeed,
                        callback = chunkCallback,
                    )
                }
            }
        }
    }

    fun release() {
        synchronized(lock) {
            releaseSherpaLocked()
        }
    }

    private fun releaseSherpaLocked() {
        try {
            activeTts?.release()
        } catch (t: Throwable) {
            Log.w(TAG, "Failed releasing previous OfflineTts instance", t)
        } finally {
            activeTts = null
            loadedModelId = null
            loadedThreads = -1
        }
    }

    private fun buildConfig(spec: TtsModelSpec, modelDir: File, numThreads: Int): OfflineTtsConfig {
        val root = resolveEffectiveRoot(modelDir)
        val modelConfig = when (spec.engineType) {
            TtsEngineType.SUPERTONIC -> {
                val durationPredictor = findFile(root, "duration_predictor.int8.onnx", "duration_predictor.onnx")
                val textEncoder = findFile(root, "text_encoder.int8.onnx", "text_encoder.onnx")
                val vectorEstimator = findFile(root, "vector_estimator.int8.onnx", "vector_estimator.onnx")
                val vocoder = findFile(root, "vocoder.int8.onnx", "vocoder.onnx")
                val ttsJson = findFile(root, "tts.json")
                val unicodeIndexer = findFile(root, "unicode_indexer.bin")
                val voiceStyle = findFile(root, "voice.bin")

                OfflineTtsModelConfig(
                    supertonic = OfflineTtsSupertonicModelConfig(
                        durationPredictor = durationPredictor.absolutePath,
                        textEncoder = textEncoder.absolutePath,
                        vectorEstimator = vectorEstimator.absolutePath,
                        vocoder = vocoder.absolutePath,
                        ttsJson = ttsJson.absolutePath,
                        unicodeIndexer = unicodeIndexer.absolutePath,
                        voiceStyle = voiceStyle.absolutePath,
                    ),
                    numThreads = numThreads,
                    debug = false,
                    provider = "cpu",
                )
            }

            TtsEngineType.VITS_PIPER,
            TtsEngineType.VITS_MIMIC3,
            -> {
                val onnxFile = root.listFiles()
                    ?.firstOrNull { it.isFile && it.name.endsWith(".onnx") }
                    ?: error("No .onnx model file found in ${root.absolutePath}")
                val tokensFile = findFile(root, "tokens.txt")
                val espeakDir = File(root, "espeak-ng-data").takeIf { it.isDirectory }
                val lexiconFile = root.listFiles()
                    ?.firstOrNull { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") }

                OfflineTtsModelConfig(
                    vits = OfflineTtsVitsModelConfig(
                        model = onnxFile.absolutePath,
                        lexicon = lexiconFile?.absolutePath ?: "",
                        tokens = tokensFile.absolutePath,
                        dataDir = espeakDir?.absolutePath ?: "",
                        noiseScale = 0.667f,
                        noiseScaleW = 0.8f,
                        lengthScale = 1.0f,
                    ),
                    numThreads = numThreads,
                    debug = false,
                    provider = "cpu",
                )
            }

            TtsEngineType.KOKORO -> {
                val onnxFile = findFile(root, "model.int8.onnx", "model.onnx")
                val voicesFile = findFile(root, "voices.bin")
                val tokensFile = findFile(root, "tokens.txt")
                val espeakDir = File(root, "espeak-ng-data").takeIf { it.isDirectory }
                val lexiconFiles = root.listFiles()
                    ?.filter { it.isFile && it.name.startsWith("lexicon") && it.name.endsWith(".txt") }
                    ?.joinToString(",") { it.absolutePath }
                    ?: ""

                OfflineTtsModelConfig(
                    kokoro = OfflineTtsKokoroModelConfig(
                        model = onnxFile.absolutePath,
                        voices = voicesFile.absolutePath,
                        tokens = tokensFile.absolutePath,
                        dataDir = espeakDir?.absolutePath ?: "",
                        lexicon = lexiconFiles,
                    ),
                    numThreads = numThreads,
                    debug = false,
                    provider = "cpu",
                )
            }
        }

        return OfflineTtsConfig(
            model = modelConfig,
            maxNumSentences = 1,
            silenceScale = 0.05f,
        )
    }

    /**
     * Archives extracted from `.tar.bz2` often contain a single top-level directory.
     * Descends into it automatically when no `.onnx` file sits directly in [modelDir].
     */
    private fun resolveEffectiveRoot(modelDir: File): File {
        val children = modelDir.listFiles().orEmpty()
        if (children.any { it.isFile && it.name.endsWith(".onnx") }) {
            return modelDir
        }
        val subDirs = children.filter { it.isDirectory && it.name != "espeak-ng-data" }
        if (subDirs.size == 1) {
            return subDirs.first()
        }
        return modelDir
    }

    private fun findFile(root: File, vararg candidates: String): File {
        for (name in candidates) {
            val f = File(root, name)
            if (f.isFile) return f
        }
        error("Required model file not found in ${root.absolutePath}. Looked for: ${candidates.joinToString()}")
    }

    internal fun normalizePunctuation(text: String): String {
        // Strip non-spoken quotation marks so sentences ending in `."` or `"` match `.` prosody/pauses.
        return text
            .replace('\u201C', ' ')
            .replace('\u201D', ' ')
            .replace('"', ' ')
            .replace('\u300C', ' ')
            .replace('\u300D', ' ')
            .replace('\u300E', ' ')
            .replace('\u300F', ' ')
            .replace('\u2018', '\'')
            .replace('\u2019', '\'')
            .replace("……", "...")
            .replace("…", "...")
            .replace('\u2014', '-')
            .replace('\u2013', '-')
            .replace(MULTI_SPACE_REGEX, " ")
            .trim()
    }

    companion object {
        private const val TAG = "SherpaTtsEngine"
        private val MULTI_SPACE_REGEX = Regex("\\s{2,}")
    }
}
