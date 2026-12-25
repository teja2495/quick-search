package com.tk.quicksearch.search.fileConversion

import org.junit.Assert.assertEquals
import org.junit.Test

class ConversionTextTest {
    @Test
    fun `converts markdown blocks and inline styles`() {
        assertEquals("<h2>Plan</h2>", MarkdownHtml.convert("## Plan"))
        assertEquals(
            "<p>one <b>two</b> <i>three</i> <a href=\"https://a.b/c_d_e\">link</a></p>",
            MarkdownHtml.convert("one **two**\n*three* [link](https://a.b/c_d_e)"),
        )
        assertEquals(
            "<div>&nbsp;&nbsp;\u2022&nbsp;first</div><div>&nbsp;&nbsp;3.&nbsp;third</div>",
            MarkdownHtml.convert("- first\n3. third"),
        )
    }

    @Test
    fun `leaves code and html in markdown as text`() {
        assertEquals("<p><tt>**a**</tt> &lt;b&gt; snake_case_name</p>", MarkdownHtml.convert("`**a**` <b> snake_case_name"))
        assertEquals("<p><tt>#&nbsp;x<br></tt></p>", MarkdownHtml.convert("```\n# x\n```"))
    }

    @Test
    fun `strips html that isn't shown on the page`() {
        assertEquals(
            "<p>Hi</p>",
            TextToPdfConverter.stripUnrenderedHtml(
                "<HEAD><title>T</title></HEAD><!-- no --><script src=\"a\">x()</script><p>Hi</p><img src=\"a\">",
            ),
        )
    }

    @Test
    fun `detects the text encoding`() {
        assertEquals("héllo", TextToPdfConverter.decodeText("héllo".toByteArray()))
        assertEquals("héllo", TextToPdfConverter.decodeText(byteArrayOf(0xFF.toByte(), 0xFE.toByte()) + "héllo".toByteArray(Charsets.UTF_16LE)))
        assertEquals("héllo", TextToPdfConverter.decodeText("héllo".toByteArray(Charsets.ISO_8859_1)))
    }
}
