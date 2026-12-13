package com.openvoice.tts.service

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import com.openvoice.tts.MainActivity

/**
 * Handles [android.speech.tts.TextToSpeech.Engine.ACTION_INSTALL_TTS_DATA] when the user taps
 * "Install voice data" in Android System TTS Settings, opening the Voice Models tab directly.
 */
class InstallVoiceDataActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val intent = Intent(this, MainActivity::class.java).apply {
            putExtra(MainActivity.EXTRA_INITIAL_TAB, MainActivity.TAB_MODELS)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        startActivity(intent)
        finish()
    }
}
