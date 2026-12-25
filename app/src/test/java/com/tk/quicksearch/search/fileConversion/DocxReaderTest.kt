package com.tk.quicksearch.search.fileConversion

import com.tk.quicksearch.search.fileConversion.docx.Block
import com.tk.quicksearch.search.fileConversion.docx.DocxDocument
import com.tk.quicksearch.search.fileConversion.docx.DocxPackage
import com.tk.quicksearch.search.fileConversion.docx.DocxReader
import com.tk.quicksearch.search.fileConversion.docx.Inline
import com.tk.quicksearch.search.fileConversion.docx.VerticalMerge
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.xml.sax.SAXException

class DocxReaderTest {
    @get:Rule
    val folder = TemporaryFolder()

    private val namespaces =
        "xmlns:w=\"http://schemas.openxmlformats.org/wordprocessingml/2006/main\" " +
            "xmlns:m=\"http://schemas.openxmlformats.org/officeDocument/2006/math\" " +
            "xmlns:wps=\"http://schemas.microsoft.com/office/word/2010/wordprocessingShape\" " +
            "xmlns:wp=\"http://schemas.openxmlformats.org/drawingml/2006/wordprocessingDrawing\""

    private fun read(
        body: String,
        numbering: String? = null,
        styles: String? = null,
    ): DocxDocument {
        val file = folder.newFile()
        val related = listOfNotNull(numbering?.let { "numbering" to it }, styles?.let { "styles" to it })
        ZipOutputStream(file.outputStream()).use { zip ->
            fun add(
                name: String,
                content: String,
            ) {
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
            add("word/document.xml", "<w:document $namespaces><w:body>$body</w:body></w:document>")
            related.forEach { (name, content) -> add("word/$name.xml", "<w:$name $namespaces>$content</w:$name>") }
            add(
                "word/_rels/document.xml.rels",
                related.joinToString("", "<Relationships>", "</Relationships>") { (name, _) ->
                    "<Relationship Id=\"$name\" Type=\"http://x/$name\" Target=\"$name.xml\"/>"
                },
            )
        }
        return DocxPackage(file).use { DocxReader(it).read() }
    }

    private fun text(
        value: String,
        props: String = "",
    ) = "<w:r><w:rPr>$props</w:rPr><w:t>$value</w:t></w:r>"

    private fun paragraph(
        content: String,
        props: String = "",
    ) = "<w:p><w:pPr>$props</w:pPr>$content</w:p>"

    private fun DocxDocument.paragraphs() = sections.flatMap { it.blocks }.filterIsInstance<Block.Paragraph>()

    private fun Block.Paragraph.texts() = inlines.filterIsInstance<Inline.Text>()

    private fun Block.Paragraph.string() = texts().joinToString("") { it.text }

    @Test
    fun `a run's own formatting wins over its style`() {
        val styles =
            "<w:style w:type=\"paragraph\" w:styleId=\"Title\"><w:rPr><w:b/><w:sz w:val=\"40\"/></w:rPr></w:style>"
        val runs =
            read(paragraph(text("One") + text("Two", "<w:b w:val=\"0\"/>"), "<w:pStyle w:val=\"Title\"/>"), styles = styles)
                .paragraphs().single().texts()
        assertEquals(listOf(true, false), runs.map { it.props.bold == true })
        assertEquals(listOf(20f, 20f), runs.map { it.props.size })
    }

    @Test
    fun `numbers lists by level`() {
        fun level(
            index: Int,
            format: String,
            text: String,
        ) = "<w:lvl w:ilvl=\"$index\"><w:start w:val=\"1\"/><w:numFmt w:val=\"$format\"/><w:lvlText w:val=\"$text\"/></w:lvl>"

        fun item(level: Int) = paragraph(text("x"), "<w:numPr><w:ilvl w:val=\"$level\"/><w:numId w:val=\"1\"/></w:numPr>")
        val numbering =
            "<w:abstractNum w:abstractNumId=\"0\">${level(0, "decimal", "%1.")}${level(1, "lowerRoman", "%1.%2)")}</w:abstractNum>" +
                "<w:num w:numId=\"1\"><w:abstractNumId w:val=\"0\"/></w:num>"
        val markers =
            read(item(0) + item(1) + item(1) + item(0) + item(1), numbering).paragraphs().map { it.texts().first().text }
        assertEquals(listOf("1.", "1.i)", "1.ii)", "2.", "2.i)"), markers)
    }

    @Test
    fun `leaves out hidden and deleted text`() {
        val body = paragraph(text("a") + text("b", "<w:vanish/>") + "<w:del>${text("c")}</w:del><w:ins>${text("d")}</w:ins>")
        assertEquals("ad", read(body).paragraphs().single().string())
    }

    @Test
    fun `reads merged cells`() {
        fun cell(
            value: String,
            props: String = "",
        ) = "<w:tc><w:tcPr>$props</w:tcPr>${paragraph(text(value))}</w:tc>"
        val table =
            read(
                "<w:tbl><w:tblGrid><w:gridCol w:w=\"1000\"/><w:gridCol w:w=\"2000\"/></w:tblGrid>" +
                    "<w:tr>${cell("a", "<w:gridSpan w:val=\"2\"/>")}</w:tr>" +
                    "<w:tr>${cell("b", "<w:vMerge w:val=\"restart\"/>")}${cell("c")}</w:tr>" +
                    "<w:tr>${cell("", "<w:vMerge/>")}${cell("d")}</w:tr></w:tbl>",
            ).sections.single().blocks.filterIsInstance<Block.Table>().single()
        assertEquals(listOf(50f, 100f), table.columnWidths)
        assertTrue(table.fitsWords)
        assertEquals(2, table.rows[0].cells.single().span)
        assertEquals(VerticalMerge.START, table.rows[1].cells[0].merge)
        assertEquals(VerticalMerge.CONTINUE, table.rows[2].cells[0].merge)
    }

    @Test
    fun `writes equations on one line`() {
        fun run(value: String) = "<m:r><m:t>$value</m:t></m:r>"
        val body =
            "<w:p><m:oMath>${run("x=")}<m:f><m:num>${run("a+b")}</m:num><m:den>${run("2")}</m:den></m:f>" +
                "<m:rad><m:deg/><m:e><m:sSup><m:e>${run("c")}</m:e><m:sup>${run("2")}</m:sup></m:sSup></m:e></m:rad></m:oMath></w:p>"
        val paragraph = read(body).paragraphs().single()
        assertEquals("x=(a+b)/2\u221A(c2)", paragraph.string())
        assertEquals(listOf("2"), paragraph.texts().filter { it.props.vertical == 1 }.map { it.text })
    }

    @Test
    fun `text stays readable without the shape behind it`() {
        val white = text("Title", "<w:color w:val=\"FFFFFF\"/>")
        val body =
            paragraph(
                "<w:r><w:drawing><wp:anchor><wps:txbx><w:txbxContent>${paragraph(white)}</w:txbxContent></wps:txbx></wp:anchor></w:drawing></w:r>",
            ) + paragraph(white)
        val colors = read(body).paragraphs().flatMap { it.texts() }.map { it.props.color }
        assertEquals(listOf(0xFF000000.toInt(), 0xFFFFFFFF.toInt()), colors)
    }

    @Test
    fun `sections keep their own page size`() {
        val section = "<w:sectPr><w:pgSz w:w=\"15840\" w:h=\"12240\"/></w:sectPr>"
        val document = read(paragraph(text("a"), section) + paragraph(text("b")))
        assertEquals(792f, document.sections[0].props.pageWidth)
        assertTrue(document.sections[1].props.pageWidth < document.sections[1].props.pageHeight)
    }

    @Test
    fun `survives missing and odd values`() {
        val body =
            paragraph(text("a", "<w:sz w:val=\"big\"/><w:color w:val=\"nope\"/>"), "<w:pStyle w:val=\"Gone\"/><w:numPr><w:numId w:val=\"9\"/></w:numPr>") +
                "<w:tbl/><w:tbl><w:tr/></w:tbl><w:p><w:r><w:drawing/><w:fldChar w:fldCharType=\"end\"/></w:r></w:p>" +
                "<w:sectPr><w:pgSz w:w=\"0\" w:h=\"x\"/><w:cols w:num=\"-3\"/></w:sectPr>"
        val document = read(body)
        assertEquals("a", document.paragraphs().first().string())
        assertTrue(document.sections.single().props.pageWidth > 0f)
    }

    @Test
    fun `reports files that aren't Word documents`() {
        val text = folder.newFile().apply { writeText("not a zip") }
        assertThrows(IOException::class.java) { DocxPackage(text) }
        val empty = folder.newFile()
        ZipOutputStream(empty.outputStream()).use { it.putNextEntry(ZipEntry("other.txt")) }
        assertThrows(IOException::class.java) { DocxPackage(empty).use { DocxReader(it).read() } }
        assertThrows(SAXException::class.java) { read("<w:p>") }
    }
}
