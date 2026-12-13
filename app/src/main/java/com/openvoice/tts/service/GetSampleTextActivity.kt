package com.openvoice.tts.service

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.speech.tts.TextToSpeech
import com.openvoice.tts.R
import com.openvoice.tts.model.TtsLanguage

/**
 * Handles [TextToSpeech.Engine.ACTION_GET_SAMPLE_TEXT] so tapping "Play" in Android's
 * system Text-to-Speech settings reads a natural Korean or English sample sentence.
 */
class GetSampleTextActivity : Activity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val langExtra = intent?.getStringExtra("language")
        val lang = TtsLanguage.fromCode(langExtra) ?: TtsLanguage.KO
        val sampleText = when (lang) {
            TtsLanguage.KO -> getString(R.string.sample_text_ko)
            TtsLanguage.EN -> getString(R.string.sample_text_en)
        }

        val resultIntent = Intent().apply {
            putExtra(TextToSpeech.Engine.EXTRA_SAMPLE_TEXT, sampleText)
        }
        setResult(RESULT_OK, resultIntent)
        finish()
    }
}
