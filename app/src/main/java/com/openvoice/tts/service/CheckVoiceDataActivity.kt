package com.openvoice.tts.service

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.openvoice.tts.OpenVoiceApplication
import com.openvoice.tts.model.TtsLanguage
import kotlinx.coroutines.runBlocking

/**
 * Handles [TextToSpeech.Engine.ACTION_CHECK_TTS_DATA] from Android System Settings
 * and third-party apps to advertise installed Korean & English voice packages.
 */
class CheckVoiceDataActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val app = application as OpenVoiceApplication
        app.modelDownloadManager.refreshInstalledModels()
        val settings = runBlocking { app.preferencesRepository.getSnapshot() }

        val available = ArrayList<String>()
        val unavailable = ArrayList<String>()

        for (lang in TtsLanguage.entries) {
            val localeTag = "${lang.iso3}-${lang.defaultCountryIso3}"
            val installed = app.modelDownloadManager.resolveInstalledModelForLanguage(
                language = lang,
                preferredModelId = settings.activeModelId(lang),
                customModels = settings.customModels,
            )
            if (installed != null) {
                available += localeTag
            } else {
                unavailable += localeTag
            }
        }

        val resultIntent = Intent().apply {
            putStringArrayListExtra(TextToSpeech.Engine.EXTRA_AVAILABLE_VOICES, available)
            putStringArrayListExtra(TextToSpeech.Engine.EXTRA_UNAVAILABLE_VOICES, unavailable)
        }

        setResult(TextToSpeech.Engine.CHECK_VOICE_DATA_PASS, resultIntent)
        finish()
    }
}
