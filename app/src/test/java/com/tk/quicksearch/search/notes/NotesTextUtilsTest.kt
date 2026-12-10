package com.tk.quicksearch.search.notes

import org.junit.Assert.assertEquals
import org.junit.Test

class NotesTextUtilsTest {
    @Test
    fun `centers preview around matching line with two lines of context`() {
        val content = (1..7).joinToString("\n") { line -> "line $line" }

        assertEquals(
            "line 2\nline 3\nline 4\nline 5\nline 6",
            NotesTextUtils.matchCenteredPreview(content, "line 4"),
        )
    }

    @Test
    fun `uses normalized matching for preview`() {
        assertEquals(
            "before\nCafé plans\nafter",
            NotesTextUtils.matchCenteredPreview("before\nCafé plans\nafter", "cafe"),
        )
    }

    @Test
    fun `searchable plain text and previews match reference implementations across line endings and edge cases`() {
        val multiWsRegex = Regex("""\s+""")

        fun refPlainText(text: String): String = text.replace(multiWsRegex, " ").trim()

        fun refFirstLines(text: String, maxLines: Int = 3): String {
            if (text.isEmpty() || maxLines <= 0) return ""
            val normalized = text.replace("\r\n", "\n").replace('\r', '\n')
            val lines = normalized.split('\n')
            if (lines.size <= maxLines) return normalized.trimEnd()
            return lines.take(maxLines).joinToString("\n")
        }

        fun refMatchCentered(text: String, query: String, contextLines: Int = 2): String? {
            if (text.isEmpty() || query.isBlank() || contextLines < 0) return null
            val normalizedQuery = NotesTextUtils.normalize(query)
            if (normalizedQuery.isEmpty()) return null
            val normalizedBody = NotesTextUtils.normalize(refPlainText(text))
            if (!normalizedBody.contains(normalizedQuery)) return null

            val normalizedText = text.replace("\r\n", "\n").replace('\r', '\n')
            val lines = normalizedText.split('\n')
            var matchedLine =
                lines.indexOfFirst { line ->
                    NotesTextUtils.normalize(refPlainText(line)).contains(normalizedQuery)
                }
            if (matchedLine < 0) {
                val firstToken = normalizedQuery.substringBefore(' ')
                matchedLine =
                    lines.indexOfFirst { line ->
                        NotesTextUtils.normalize(refPlainText(line)).contains(firstToken)
                    }
            }
            if (matchedLine < 0) matchedLine = 0

            val start = (matchedLine - contextLines).coerceAtLeast(0)
            val endExclusive = (matchedLine + contextLines + 1).coerceAtMost(lines.size)
            return lines.subList(start, endExclusive).joinToString("\n").trimEnd()
        }

        val samples =
            listOf(
                "",
                "   ",
                "single line",
                "  leading\tand   multiple   spaces  ",
                "line 1\nline 2\nline 3\nline 4\nline 5",
                "line 1\r\nline 2\r\nline 3\r\nline 4   ",
                "line 1\rline 2\rline 3   \r",
                "only two\nlines   \n",
                "alpha\nbeta\ngamma delta\nepsilon\nzeta",
                "Café\r\nnaïve   résumé\nİstanbul\nend",
                "word1\nword2\nword3\nword4\nword5",
                "first   \n\n\nfourth\nfifth",
            )
        val queries =
            listOf(
                "",
                "   ",
                "line",
                "line 3",
                "line 1 line 2",
                "word1 word2",
                "word2 word3",
                "cafe",
                "naive resume",
                "istanbul",
                "missing",
                "missing multi",
                "alpha beta",
            )

        for (sample in samples) {
            assertEquals("plain:$sample", refPlainText(sample), NotesTextUtils.toSearchablePlainText(sample))
            for (maxLines in listOf(0, 1, 2, 3, 5)) {
                assertEquals(
                    "firstLines($maxLines):$sample",
                    refFirstLines(sample, maxLines),
                    NotesTextUtils.firstLinesPreview(sample, maxLines),
                )
            }
            for (query in queries) {
                for (ctx in listOf(0, 1, 2)) {
                    assertEquals(
                        "centered($query,$ctx):$sample",
                        refMatchCentered(sample, query, ctx),
                        NotesTextUtils.matchCenteredPreview(sample, query, ctx),
                    )
                }
            }
        }
    }

    private val fakeLinkPattern = Regex("""https?://\S+""")

    private fun fakeFindLinks(text: String): List<NotesTextUtils.LinkRange> =
        fakeLinkPattern.findAll(text).map { NotesTextUtils.LinkRange(it.range.first, it.range.last + 1, it.value) }.toList()

    private fun assertIncrementalMatchesFullScan(before: String, after: String) {
        val incremental =
            NotesTextUtils.updateLinkRanges(before, fakeFindLinks(before), after, ::fakeFindLinks)
        assertEquals("$before -> $after", fakeFindLinks(after), incremental)
    }

    @Test
    fun `incremental link ranges match a full rescan`() {
        val base = "intro http://a.example\nmiddle line\nend http://b.example tail"
        listOf(
            base,
            base.replace("middle", "middle http://c.example"),
            base.replace("intro ", ""),
            base.replace("\nmiddle line", ""),
            base.replace("middle line\n", "middle line\n\n"),
            base.replace("http://b.example", "http://bb.example"),
            "x" + base,
            base + " http://d.example",
            "",
            "http://only.example",
        ).forEach { after ->
            assertIncrementalMatchesFullScan(base, after)
            assertIncrementalMatchesFullScan(after, base)
        }
    }

    @Test
    fun `typing character by character keeps link ranges exact`() {
        val target = "call http://x.example now\nsecond http://y.example\nthird"
        var text = ""
        var links = emptyList<NotesTextUtils.LinkRange>()
        for (char in target) {
            val next = text + char
            links = NotesTextUtils.updateLinkRanges(text, links, next, ::fakeFindLinks)
            text = next
            assertEquals(fakeFindLinks(text), links)
        }
        // Delete from the middle back to the start.
        while (text.isNotEmpty()) {
            val cut = text.length / 2
            val next = text.removeRange(cut, cut + 1)
            links = NotesTextUtils.updateLinkRanges(text, links, next, ::fakeFindLinks)
            text = next
            assertEquals(fakeFindLinks(text), links)
        }
    }
}
