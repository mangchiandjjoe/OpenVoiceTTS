package com.openvoice.tts.engine

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import com.openvoice.tts.data.TtsSettings
import com.openvoice.tts.download.ModelDownloadManager
import com.openvoice.tts.model.TtsLanguage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Direct low-latency AudioTrack preview player used inside the Control Panel so users can
 * immediately audition voice, speed, pitch, and volume changes without leaving the app.
 */
class PreviewAudioPlayer(
    private val engine: SherpaTtsEngine,
    private val downloadManager: ModelDownloadManager,
) {
    private val cancelled = AtomicBoolean(false)
    @Volatile
    private var activeTrack: AudioTrack? = null

    fun stop() {
        cancelled.set(true)
        val track = activeTrack ?: return
        activeTrack = null
        try {
            if (track.state == AudioTrack.STATE_INITIALIZED) {
                if (track.playState == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause()
                    track.flush()
                    track.stop()
                }
            }
            track.release()
        } catch (t: Throwable) {
            Log.w(TAG, "Error stopping preview AudioTrack", t)
        }
    }

    suspend fun speak(
        text: String,
        settings: TtsSettings,
        forcedLanguage: TtsLanguage? = null,
        onError: (String) -> Unit,
    ) = withContext(Dispatchers.IO) {
        stop()
        cancelled.set(false)

        val defaultLang = forcedLanguage ?: TextSegmenter.detectPrimaryLanguage(text)
        val segments = TextSegmenter.segment(
            rawText = text,
            defaultLanguage = defaultLang,
            autoDetectMixedLanguage = forcedLanguage == null && settings.autoDetectMixedLanguage,
        )

        if (segments.isEmpty()) {
            onError("읽을 텍스트를 입력해 주세요.")
            return@withContext
        }

        var track: AudioTrack? = null
        var currentSampleRate = -1

        try {
            for (segment in segments) {
                if (cancelled.get()) break

                val spec = downloadManager.resolveInstalledModelForLanguage(
                    language = segment.language,
                    preferredModelId = settings.activeModelId(segment.language),
                    customModels = settings.customModels,
                ) ?: run {
                    onError("${segment.language.displayNameKo} 음성 모델이 설치되어 있지 않습니다. '음성 모델' 탭에서 먼저 다운로드해 주세요.")
                    return@withContext
                }

                val modelDir = downloadManager.getModelDir(spec.id)
                val options = SynthesisOptions(
                    language = segment.language,
                    speakerId = settings.activeSpeakerId(segment.language),
                    speed = settings.speechRate,
                    pitch = settings.pitch,
                    volumeGain = settings.volumeGain,
                    interSentencePauseMs = settings.interSentencePauseMs,
                    numThreads = settings.numThreads,
                    supertonicSteps = settings.supertonicSteps,
                )

                engine.synthesizeStreaming(
                    text = segment.text,
                    spec = spec,
                    modelDir = modelDir,
                    options = options,
                    cancelled = cancelled,
                    onStart = { sampleRate ->
                        if (track == null || currentSampleRate != sampleRate) {
                            track?.release()
                            val minBuf = AudioTrack.getMinBufferSize(
                                sampleRate,
                                AudioFormat.CHANNEL_OUT_MONO,
                                AudioFormat.ENCODING_PCM_16BIT,
                            ).coerceAtLeast(4096)

                            val created = AudioTrack.Builder()
                                .setAudioAttributes(
                                    AudioAttributes.Builder()
                                        .setUsage(AudioAttributes.USAGE_MEDIA)
                                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                                        .build()
                                )
                                .setAudioFormat(
                                    AudioFormat.Builder()
                                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                                        .setSampleRate(sampleRate)
                                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                                        .build()
                                )
                                .setBufferSizeInBytes(minBuf * 2)
                                .setTransferMode(AudioTrack.MODE_STREAM)
                                .build()
                            created.play()
                            track = created
                            activeTrack = created
                            currentSampleRate = sampleRate
                        }
                    },
                    onPcmChunk = { pcm ->
                        if (cancelled.get()) {
                            false
                        } else {
                            val written = track?.write(pcm, 0, pcm.size) ?: -1
                            written >= 0
                        }
                    },
                )
            }
        } catch (t: Throwable) {
            Log.e(TAG, "Preview synthesis failed", t)
            if (!cancelled.get()) {
                onError("음성 합성 오류: ${t.message ?: "알 수 없는 오류"}")
            }
        } finally {
            try {
                track?.let {
                    if (!cancelled.get() && it.playState == AudioTrack.PLAYSTATE_PLAYING) {
                        it.stop()
                    }
                    it.release()
                }
            } catch (_: Throwable) {
            }
            activeTrack = null
        }
    }

    companion object {
        private const val TAG = "PreviewAudioPlayer"
    }
}
