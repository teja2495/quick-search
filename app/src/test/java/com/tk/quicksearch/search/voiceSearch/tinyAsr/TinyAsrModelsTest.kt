package com.tk.quicksearch.search.voiceSearch.tinyAsr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TinyAsrModelsTest {
    private fun modelFor(tag: String) = modelsFor(listOfNotNull(TinyAsrModels.languageFor(tag))).singleOrNull()

    private fun modelsFor(languages: List<String>) = TinyAsrModels.choose(languages).map { it.model.file.name }

    @Test
    fun picksTheModelOfTheLanguage() {
        assertEquals("en-ru-uk.tzf", modelFor("en-US"))
        assertEquals("en-es-it-pt.tzf", modelFor("pt-BR"))
        assertEquals("fr-de.tzf", modelFor("de"))
        assertEquals("zh.tzf", modelFor("zh-Hans-CN"))
        assertEquals("bn.tzf", modelFor("bn"))
        assertNull(modelFor("sw"))
    }

    @Test
    fun understandsOldAndNorwegianCodes() {
        assertEquals("id-ms.tzf", modelFor("in-ID"))
        assertEquals("he.tzf", modelFor("iw"))
        assertEquals("nl-sv-no-da-is-af.tzf", modelFor("nb-NO"))
    }

    @Test
    fun coversEveryAppLanguage() {
        val appLanguages =
            "en ar bn de el es fr hi id it ja ko nl pl pt-BR ru ta te th tr uk ur vi zh-CN".split(' ')
        appLanguages.forEach { assertNotNull(it, TinyAsrModels.languageFor(it)) }
    }

    @Test
    fun languagesShareOneDownloadWhenAModelHasBoth() {
        assertEquals(listOf("en-es-it-pt.tzf", "en-es-it-pt.tzf"), modelsFor(listOf("en", "es")))
        assertEquals(listOf("en-ru-uk.tzf", "en-ru-uk.tzf"), modelsFor(listOf("en", "ru")))
        assertEquals(listOf("en-ru-uk.tzf", "hi-mr-ur.tzf"), modelsFor(listOf("en", "hi")))
        assertEquals(listOf("gu-bn-pa-si-or-as.tzf", "gu-bn-pa-si-or-as.tzf"), modelsFor(listOf("bn", "gu")))
    }

    @Test
    fun onlySeveralLanguagesNeedTheDetector() {
        val detector = TinyAsrModels.LANGUAGE_DETECTOR
        assertTrue(detector !in TinyAsrModels.filesFor(TinyAsrModels.choose(listOf("en"))))
        assertEquals(3, TinyAsrModels.filesFor(TinyAsrModels.choose(listOf("en", "es"))).size)
        assertTrue(detector in TinyAsrModels.filesFor(TinyAsrModels.choose(listOf("en", "es"))))
        assertTrue(TinyAsrModels.filesFor(emptyList()).isEmpty())
    }

    @Test
    fun choosesTheSessionLanguage() {
        assertEquals("ku-Sorani", TinyAsrModels.languageCode(listOf("ku-Kurmanji", "ku-Sorani"), "ckb"))
        assertEquals("zh-Hant", TinyAsrModels.languageCode(listOf("zh-Hans", "zh-Hant"), "zh-TW"))
        assertEquals("zh-Hans", TinyAsrModels.languageCode(listOf("zh-Hans", "zh-Hant"), "zh-CN"))
        assertEquals("no-Bokmål", TinyAsrModels.languageCode(listOf("nl", "no-Bokmål", "no-Nynorsk"), "nb-NO"))
        assertEquals("uz-Latn", TinyAsrModels.languageCode(listOf("en", "uz-Latn", "uz-Cyrl"), "uz"))
        assertEquals("pt", TinyAsrModels.languageCode(listOf("en", "es", "it", "pt"), "pt-BR"))
        assertEquals("zh-CN", TinyAsrModels.languageCode(listOf("zh-CN", "zh"), "zh-cn"))
        assertNull(TinyAsrModels.languageCode(listOf("fr", "de"), "it"))
    }

    @Test
    fun checksumsAreComplete() {
        val files = TinyAsrModels.MODELS.map { it.file } + TinyAsrModels.VOICE_DETECTOR + TinyAsrModels.LANGUAGE_DETECTOR
        assertTrue(files.all { it.sha256.matches(Regex("[0-9a-f]{64}")) })
        assertEquals(files.size, files.map { it.sha256 }.toSet().size)
    }
}
