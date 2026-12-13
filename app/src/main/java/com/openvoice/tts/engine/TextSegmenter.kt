package com.openvoice.tts.engine

import com.openvoice.tts.model.TtsLanguage

data class TextSegment(
    val text: String,
    val language: TtsLanguage,
)

/**
 * Splits long text into natural sentence chunks and optionally separates Korean and English runs
 * when mixed-language auto-detection is enabled.
 */
object TextSegmenter {

    private val SENTENCE_SPLIT_REGEX = Regex("(?<=[.!?。！？][\"”'’)\\]]{0,2}|\\n)\\s+")

    fun segment(
        rawText: String,
        defaultLanguage: TtsLanguage,
        autoDetectMixedLanguage: Boolean,
    ): List<TextSegment> {
        val cleaned = rawText.trim()
        if (cleaned.isEmpty()) return emptyList()

        val sentences = cleaned
            .split(SENTENCE_SPLIT_REGEX)
            .map { it.trim() }
            .filter { it.isNotEmpty() }

        if (!autoDetectMixedLanguage) {
            return sentences.map { TextSegment(it, defaultLanguage) }
        }

        val result = mutableListOf<TextSegment>()
        for (sentence in sentences) {
            result += splitByScript(sentence, defaultLanguage)
        }
        return result
    }

    /**
     * Detects dominant language for a whole text string (useful in preview playground).
     */
    fun detectPrimaryLanguage(text: String, fallback: TtsLanguage = TtsLanguage.KO): TtsLanguage {
        var koCount = 0
        var enCount = 0
        for (ch in text) {
            when {
                isHangul(ch) -> koCount++
                isLatinLetter(ch) -> enCount++
            }
        }
        return when {
            koCount == 0 && enCount == 0 -> fallback
            koCount >= enCount -> TtsLanguage.KO
            else -> TtsLanguage.EN
        }
    }

    private fun splitByScript(sentence: String, defaultLanguage: TtsLanguage): List<TextSegment> {
        val segments = mutableListOf<TextSegment>()
        val buffer = StringBuilder()
        var currentLang: TtsLanguage? = null

        for (ch in sentence) {
            val charLang = when {
                isHangul(ch) -> TtsLanguage.KO
                isLatinLetter(ch) -> TtsLanguage.EN
                else -> null // digits, spaces, punctuation attach to current run
            }

            if (charLang != null && currentLang != null && charLang != currentLang) {
                val flushed = buffer.toString().trim()
                if (flushed.isNotEmpty()) {
                    segments += TextSegment(flushed, currentLang)
                }
                buffer.clear()
                currentLang = charLang
            } else if (charLang != null && currentLang == null) {
                currentLang = charLang
            }

            buffer.append(ch)
        }

        val remaining = buffer.toString().trim()
        if (remaining.isNotEmpty()) {
            segments += TextSegment(remaining, currentLang ?: defaultLanguage)
        }

        // Merge tiny isolated 1-char English artifacts back if needed, otherwise return cleanly
        return segments
    }

    private fun isHangul(ch: Char): Boolean {
        val code = ch.code
        return (code in 0xAC00..0xD7A3) || // Hangul Syllables
            (code in 0x1100..0x11FF) ||    // Hangul Jamo
            (code in 0x3130..0x318F)       // Hangul Compatibility Jamo
    }

    private fun isLatinLetter(ch: Char): Boolean {
        return (ch in 'A'..'Z') || (ch in 'a'..'z')
    }
}
