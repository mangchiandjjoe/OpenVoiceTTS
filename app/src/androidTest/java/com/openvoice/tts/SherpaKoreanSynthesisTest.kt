package com.openvoice.tts

import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import com.openvoice.tts.engine.PitchShiftProcessor
import com.openvoice.tts.engine.SherpaTtsEngine
import com.openvoice.tts.engine.SynthesisOptions
import com.openvoice.tts.model.TtsLanguage
import com.openvoice.tts.model.TtsModelCatalog
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.Locale
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.sqrt

class SherpaKoreanSynthesisTest {

    @Test
    fun inspectSupertonicKoreanWaveformForShortAndLongSentences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val modelDir = File(context.filesDir, "models/supertonic-3-multilingual-int8")
        if (!modelDir.isDirectory) {
            Log.w(TAG, "Model not installed in ${modelDir.absolutePath}; skipping")
            return
        }

        val spec = TtsModelCatalog.findById("supertonic-3-multilingual-int8")!!
        val engine = SherpaTtsEngine()
        val samplesToTest = listOf(
            "맞다." to 1.0f,
            "맞다." to 1.6f,
            "그렇게 나는 암자를 나와 산을 내려갔다." to 1.0f,
            "그렇게 나는 암자를 나와 산을 내려갔다." to 1.6f,
        )

        try {
            for ((text, speed) in samplesToTest) {
                val pcmOut = ByteArrayOutputStream()
                var sampleRate = 44100
                engine.synthesizeStreaming(
                    text = text,
                    spec = spec,
                    modelDir = modelDir,
                    options = SynthesisOptions(
                        language = TtsLanguage.KO,
                        speakerId = 0,
                        speed = speed,
                        pitch = 1.0f,
                        volumeGain = 1.0f,
                        interSentencePauseMs = 70,
                        numThreads = 2,
                        supertonicSteps = 5,
                    ),
                    cancelled = AtomicBoolean(false),
                    onStart = { sr -> sampleRate = sr },
                    onPcmChunk = { chunk ->
                        pcmOut.write(chunk)
                        true
                    },
                )
                val bytes = pcmOut.toByteArray()
                val totalSamples = bytes.size / 2
                val durationMs = totalSamples * 1000L / sampleRate
                val buckets = computeRmsBuckets(bytes, 10)
                Log.i(TAG, "SYNTH text='$text' speed=$speed sr=$sampleRate samples=$totalSamples dur=${durationMs}ms rms10=${buckets.joinToString(",")}")
                assertTrue("Expected audio for '$text'", totalSamples > 0)
            }
        } finally {
            engine.release()
        }
    }

    @Test
    fun inspectSystemTtsServiceTimingForKoreanSentences() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val modelDir = File(context.filesDir, "models/supertonic-3-multilingual-int8")
        if (!modelDir.isDirectory) {
            Log.w(TAG, "Model not installed in ${modelDir.absolutePath}; skipping")
            return
        }
        val initLatch = CountDownLatch(1)
        var initStatus = TextToSpeech.ERROR
        lateinit var tts: TextToSpeech

        tts = TextToSpeech(context, { status ->
            initStatus = status
            initLatch.countDown()
        }, context.packageName)

        assertTrue("TTS init timeout", initLatch.await(10, TimeUnit.SECONDS))
        assertTrue("TTS init failed: $initStatus", initStatus == TextToSpeech.SUCCESS)

        tts.language = Locale.KOREAN
        tts.setSpeechRate(1.0f)

        val doneLatch = CountDownLatch(2)
        val events = mutableListOf<String>()
        val t0 = System.currentTimeMillis()

        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                events += "${System.currentTimeMillis() - t0}ms: onStart($utteranceId)"
            }

            override fun onDone(utteranceId: String?) {
                events += "${System.currentTimeMillis() - t0}ms: onDone($utteranceId)"
                doneLatch.countDown()
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                events += "${System.currentTimeMillis() - t0}ms: onError($utteranceId)"
                doneLatch.countDown()
            }
        })

        tts.speak("맞다.", TextToSpeech.QUEUE_ADD, null, "u1")
        tts.speak("그렇게 나는 암자를 나와 산을 내려갔다.", TextToSpeech.QUEUE_ADD, null, "u2")

        assertTrue("Utterance timeout: $events", doneLatch.await(20, TimeUnit.SECONDS))
        Log.i(TAG, "TTS EVENTS: ${events.joinToString(" | ")}")
        tts.shutdown()
    }

    private fun computeRmsBuckets(pcm16: ByteArray, bucketCount: Int): List<Int> {
        val totalSamples = pcm16.size / 2
        if (totalSamples == 0) return emptyList()
        val perBucket = (totalSamples / bucketCount).coerceAtLeast(1)
        return (0 until bucketCount).map { b ->
            val start = b * perBucket
            val end = if (b == bucketCount - 1) totalSamples else minOf(totalSamples, (b + 1) * perBucket)
            var sumSq = 0.0
            for (i in start until end) {
                val lo = pcm16[i * 2].toInt() and 0xFF
                val hi = pcm16[i * 2 + 1].toInt()
                val s = ((hi shl 8) or lo).toShort() / 32768.0
                sumSq += s * s
            }
            (sqrt(sumSq / (end - start).coerceAtLeast(1)) * 1000).toInt()
        }
    }

    companion object {
        private const val TAG = "SherpaKoreanTest"
    }
}
