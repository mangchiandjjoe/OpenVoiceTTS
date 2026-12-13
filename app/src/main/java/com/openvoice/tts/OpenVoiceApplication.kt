package com.openvoice.tts

import android.app.Application
import com.openvoice.tts.data.TtsPreferencesRepository
import com.openvoice.tts.download.ModelDownloadManager
import com.openvoice.tts.engine.PreviewAudioPlayer
import com.openvoice.tts.engine.SherpaTtsEngine

class OpenVoiceApplication : Application() {

    lateinit var preferencesRepository: TtsPreferencesRepository
        private set

    lateinit var modelDownloadManager: ModelDownloadManager
        private set

    lateinit var sherpaTtsEngine: SherpaTtsEngine
        private set

    lateinit var previewAudioPlayer: PreviewAudioPlayer
        private set

    override fun onCreate() {
        super.onCreate()
        preferencesRepository = TtsPreferencesRepository(applicationContext)
        modelDownloadManager = ModelDownloadManager(applicationContext, preferencesRepository)
        sherpaTtsEngine = SherpaTtsEngine()
        previewAudioPlayer = PreviewAudioPlayer(sherpaTtsEngine, modelDownloadManager)
    }

    override fun onTerminate() {
        previewAudioPlayer.stop()
        sherpaTtsEngine.release()
        super.onTerminate()
    }
}
