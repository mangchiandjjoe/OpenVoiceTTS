package com.openvoice.tts.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TtsModelSpecTest {

    @Test
    fun `language code normalization handles ISO 639-1 and ISO 639-2 codes`() {
        assertEquals(TtsLanguage.KO, TtsLanguage.fromCode("ko"))
        assertEquals(TtsLanguage.KO, TtsLanguage.fromCode("kor"))
        assertEquals(TtsLanguage.KO, TtsLanguage.fromCode("ko-KR"))
        assertEquals(TtsLanguage.EN, TtsLanguage.fromCode("en"))
        assertEquals(TtsLanguage.EN, TtsLanguage.fromCode("eng"))
        assertEquals(TtsLanguage.EN, TtsLanguage.fromCode("en_US"))
        assertNull(TtsLanguage.fromCode("fr"))
    }

    @Test
    fun `voiceName round-trips model id language and speaker id`() {
        val spec = TtsModelCatalog.builtInModels.first()
        val voiceName = spec.voiceName(TtsLanguage.KO, 4)
        val parsed = TtsModelSpec.parseVoiceName(voiceName)
        assertEquals(Triple(TtsLanguage.KO, spec.id, 4), parsed)
    }

    @Test
    fun `catalog provides both Korean and English downloadable models`() {
        val koModels = TtsModelCatalog.builtInModels.filter { it.supports(TtsLanguage.KO) }
        val enModels = TtsModelCatalog.builtInModels.filter { it.supports(TtsLanguage.EN) }
        assertTrue(koModels.size >= 4)
        assertTrue(enModels.size >= 5)
        assertTrue(
            TtsModelCatalog.builtInModels.all {
                it.downloadUrl.isNotBlank() || it.downloadFiles.isNotEmpty()
            }
        )
    }
}
