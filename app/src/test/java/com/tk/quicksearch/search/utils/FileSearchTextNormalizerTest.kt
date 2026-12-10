package com.tk.quicksearch.search.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileSearchTextNormalizerTest {
    @Test
    fun containsGlobPattern_matchesTurkishNamesFromAccentedOrPlainQuery() {
        val names = listOf("Çağrı Rapor.pdf", "çağrı.docx", "ÇAĞRI.txt", "cagri.txt")
        listOf("çağrı", "Çağrı", "cagri", "CAGRI").forEach { query ->
            val pattern = patternFor(query)
            names.forEach { name -> assertTrue("$query -> $name", globMatches(pattern, name)) }
        }
        assertFalse(globMatches(patternFor("çağrı"), "cagra.txt"))
    }

    @Test
    fun containsGlobPattern_matchesOtherTurkishLetters() {
        assertTrue(globMatches(patternFor("ögrenci"), "Öğrenci Listesi.xlsx"))
        assertTrue(globMatches(patternFor("üsküdar"), "ÜSKÜDAR.jpg"))
        assertTrue(globMatches(patternFor("isik"), "Işık.png"))
        assertTrue(globMatches(patternFor("istanbul"), "İstanbul.pdf"))
    }

    @Test
    fun containsGlobPattern_escapesGlobMetacharacters() {
        assertEquals("*[*][?][[]*", FileSearchTextNormalizer.containsGlobPattern("*?["))
    }

    @Test
    fun normalizeForFileSearch_handlesSeparatorsAsciiAndUnicodeWithoutRegexes() {
        assertEquals("teja karlapudi 2026 pdf", FileSearchTextNormalizer.normalizeForFileSearch("teja--karlapudi_2026.pdf"))
        assertEquals("clean name", FileSearchTextNormalizer.normalizeForFileSearch("clean name"))
        assertEquals("cagri rapor pdf", FileSearchTextNormalizer.normalizeForFileSearch("  ---Çağrı...Rapor.pdf---  "))
        assertEquals("isik not txt", FileSearchTextNormalizer.normalizeForFileSearch("Işık_Not.txt"))
        assertEquals("", FileSearchTextNormalizer.normalizeForFileSearch("---___...   "))
        assertEquals(listOf("teja", "karlapudi"), FileSearchTextNormalizer.queryTokens("Teja--Karlapudi"))
        assertEquals(emptyList<String>(), FileSearchTextNormalizer.queryTokens("..."))
    }

    @Test
    fun preparedFilePolicyMatchesDirectPolicy() {
        val queries = listOf("report", "teja karl", "budget 2026", "alias")
        val names = listOf("report_2026.pdf", "my-report.docx", "teja_karlapudi.pdf", "notes.txt")
        val nicknames = listOf(null, "alias", "work, alias doc")
        for (rawQuery in queries) {
            val ctx = SearchQueryContext.fromRawQuery(rawQuery)
            val preparedQuery = com.tk.quicksearch.search.files.FileSearchPolicy.prepareQuery(ctx)
            for (name in names) {
                val preparedName =
                    com.tk.quicksearch.search.files.FileSearchPolicy.prepareNormalizedDisplayName(
                        SearchTextNormalizer.normalizeForSearch(name),
                    )
                for (nick in nicknames) {
                    assertEquals(
                        "query=$rawQuery name=$name nick=$nick",
                        com.tk.quicksearch.search.files.FileSearchPolicy.matchPriority(name, nick, ctx),
                        com.tk.quicksearch.search.files.FileSearchPolicy.matchPriorityPrepared(
                            preparedName = preparedName,
                            nickname = nick,
                            preparedQuery = preparedQuery,
                        ),
                    )
                }
            }
        }
    }

    private fun patternFor(query: String): String =
        FileSearchTextNormalizer.containsGlobPattern(FileSearchTextNormalizer.queryTokens(SearchTextNormalizer.normalizeForSearch(query)).single())

    /** Mirrors SQLite GLOB for the subset the builder emits: leading/trailing `*` and `[...]` classes. */
    private fun globMatches(pattern: String, text: String): Boolean {
        val regex =
            buildString {
                var i = 0
                while (i < pattern.length) {
                    when (val c = pattern[i]) {
                        '*' -> append(".*")
                        '[' -> {
                            val end = pattern.indexOf(']', i + 2)
                            append('[').append(Regex.escape(pattern.substring(i + 1, end)).removePrefix("\\Q").removeSuffix("\\E")).append(']')
                            i = end
                        }
                        else -> append(Regex.escape(c.toString()))
                    }
                    i++
                }
            }
        return Regex(regex).matches(text)
    }
}
