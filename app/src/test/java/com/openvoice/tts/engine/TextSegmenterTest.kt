package com.openvoice.tts.engine

import com.openvoice.tts.model.TtsLanguage
import org.junit.Assert.assertEquals
import org.junit.Test

class TextSegmenterTest {

    @Test
    fun `segments mixed Korean and English text when auto detection is enabled`() {
        val segments = TextSegmenter.segment(
            rawText = "안녕하세요 OpenVoice 엔진입니다.",
            defaultLanguage = TtsLanguage.KO,
            autoDetectMixedLanguage = true,
        )

        assertEquals(3, segments.size)
        assertEquals(TextSegment("안녕하세요", TtsLanguage.KO), segments[0])
        assertEquals(TextSegment("OpenVoice", TtsLanguage.EN), segments[1])
        assertEquals(TextSegment("엔진입니다.", TtsLanguage.KO), segments[2])
    }

    @Test
    fun `keeps single default language when auto detection is disabled`() {
        val segments = TextSegmenter.segment(
            rawText = "안녕하세요 OpenVoice!",
            defaultLanguage = TtsLanguage.KO,
            autoDetectMixedLanguage = false,
        )

        assertEquals(1, segments.size)
        assertEquals(TtsLanguage.KO, segments[0].language)
    }

    @Test
    fun `detectPrimaryLanguage identifies Korean vs English correctly`() {
        assertEquals(TtsLanguage.KO, TextSegmenter.detectPrimaryLanguage("한국어 문장입니다"))
        assertEquals(TtsLanguage.EN, TextSegmenter.detectPrimaryLanguage("Hello Android TTS"))
    }
}
