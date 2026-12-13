package com.openvoice.tts.engine

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

class PitchShiftProcessorTest {

    private fun sineWave(freqHz: Double, sampleRate: Int, durationSec: Double): FloatArray {
        val n = (sampleRate * durationSec).toInt()
        return FloatArray(n) { i ->
            (0.5 * sin(2.0 * PI * freqHz * i / sampleRate)).toFloat()
        }
    }

    @Test
    fun `identity pitch and gain preserves audio length and amplitude`() {
        val input = sineWave(440.0, 22050, 0.25)
        val output = PitchShiftProcessor.process(input, sampleRate = 22050, pitch = 1.0f, gain = 1.0f)
        assertEquals(input.size, output.size)
        for (i in input.indices) {
            assertEquals(input[i], output[i], 0.01f)
        }
    }

    @Test
    fun `pitch shift preserves output duration while keeping bounded amplitude`() {
        val input = sineWave(220.0, 22050, 0.3)
        val higher = PitchShiftProcessor.process(input, sampleRate = 22050, pitch = 1.35f, gain = 1.0f)
        val lower = PitchShiftProcessor.process(input, sampleRate = 22050, pitch = 0.75f, gain = 1.0f)

        assertEquals(input.size, higher.size)
        assertEquals(input.size, lower.size)
        assertTrue(higher.all { abs(it) <= 1.0f })
        assertTrue(lower.all { abs(it) <= 1.0f })
    }

    @Test
    fun `floatToPcm16Le converts boundary values accurately`() {
        val pcm = PitchShiftProcessor.floatToPcm16Le(floatArrayOf(0f, 1f, -1f))
        assertEquals(6, pcm.size)

        fun readShort(offset: Int): Short {
            val lo = pcm[offset].toInt() and 0xFF
            val hi = pcm[offset + 1].toInt()
            return ((hi shl 8) or lo).toShort()
        }

        assertEquals(0.toShort(), readShort(0))
        assertEquals(Short.MAX_VALUE, readShort(2))
        assertEquals((-Short.MAX_VALUE).toShort(), readShort(4))
    }

    @Test
    fun `short high-sample-rate chunks do not become silent when pitch shifted`() {
        val input = sineWave(330.0, 44100, 0.015) // ~661 samples (< 1102 nominal window)
        val shifted = PitchShiftProcessor.process(input, sampleRate = 44100, pitch = 1.25f, gain = 1.0f)
        assertEquals(input.size, shifted.size)
        assertTrue(shifted.any { abs(it) > 0.05f })
    }

    @Test
    fun `trimEdgeSilence removes long leading and trailing silence while preserving speech`() {
        val sampleRate = 22050
        val silentLead = FloatArray(sampleRate / 2) // 500ms silence
        val speech = sineWave(440.0, sampleRate, 0.2)
        val silentTrail = FloatArray(sampleRate / 2) // 500ms silence
        val combined = silentLead + speech + silentTrail

        val trimmed = PitchShiftProcessor.trimEdgeSilence(combined, sampleRate)
        // Should be roughly speech + 25ms lead + 45ms trail (~0.27s << 1.2s original)
        assertTrue(trimmed.size < combined.size / 2)
        assertTrue(trimmed.size >= speech.size)
    }

    @Test
    fun `trimEdgeSilence pads trailing silence when requested pause exceeds model silence`() {
        val sampleRate = 22050
        val speech = sineWave(440.0, sampleRate, 0.1)
        val padded = PitchShiftProcessor.trimEdgeSilence(
            samples = speech,
            sampleRate = sampleRate,
            leadingKeepMs = 15,
            trailingKeepMs = 400,
        )
        // Expected: ~0.1s speech + 0.4s trailing = ~0.5s (11025 samples)
        assertTrue(padded.size >= (sampleRate * 0.48).toInt())
    }

    @Test
    fun `speed scaling via WSOLA changes duration proportionally without dropping energy`() {
        val sampleRate = 22050
        val input = sineWave(300.0, sampleRate, 0.5)
        val faster = PitchShiftProcessor.process(input, sampleRate = sampleRate, speed = 1.6f, pitch = 1.0f, gain = 1.0f)
        val expectedSamples = (input.size / 1.6f).toInt()
        assertTrue(abs(faster.size - expectedSamples) < sampleRate * 0.03)
        assertTrue(faster.any { abs(it) > 0.1f })
    }

    @Test
    fun `resamplePcm16Le adjusts byte count proportionally to target sample rate`() {
        val inputFloats = sineWave(300.0, 22050, 0.1)
        val pcm = PitchShiftProcessor.floatToPcm16Le(inputFloats)
        val upsampled = PitchShiftProcessor.resamplePcm16Le(pcm, fromSampleRate = 22050, toSampleRate = 44100)
        assertEquals(pcm.size * 2, upsampled.size)
    }

    @Test
    fun `trimEdgeSilence removes faint post-period breath floor tail cleanly`() {
        val sampleRate = 44100
        val speech = sineWave(220.0, sampleRate, 0.15)
        // Simulate 400ms of faint vocoder floor noise (0.006 peak) emitted after period-ended text
        val breathTail = FloatArray((sampleRate * 0.4).toInt()) { idx ->
            if (idx % 37 == 0) 0.006f else 0.001f
        }
        val trimmed = PitchShiftProcessor.trimEdgeSilence(
            samples = speech + breathTail,
            sampleRate = sampleRate,
            leadingKeepMs = 15,
            trailingKeepMs = 8,
        )
        // Expected length ~= speech (150ms) + 8ms (~7000 samples << 24255 raw)
        assertTrue(trimmed.size < speech.size + (sampleRate * 0.03).toInt())
        assertTrue(trimmed.size >= speech.size)
    }
}
