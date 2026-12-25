package com.tk.quicksearch.search.fileConversion.docx

import org.w3c.dom.Element

/** Writes an equation on one line, such as "x = (a + b)/2", so that it still means the same. */
internal class DocxMath(private val base: RunProps) {
    private val inlines = ArrayList<Inline>()

    fun read(equation: Element): List<Inline> {
        inlines.clear()
        readAll(equation)
        return inlines.toList()
    }

    private fun readAll(
        parent: Element?,
        script: Int = 0,
    ) {
        parent?.children()?.forEach { read(it, script) }
    }

    private fun read(
        element: Element,
        script: Int,
    ) {
        fun props(name: String) = element.child("${element.simpleName}Pr")?.childVal(name)

        fun part(name: String) = readAll(element.child(name), script)
        when (element.simpleName) {
            "r" -> {
                val isPlain = element.child("rPr")?.childVal("sty") in setOf("p", "b") || element.child("rPr")?.child("nor") != null
                text(element.children().filter { it.simpleName == "t" }.joinToString("") { it.textContent }, script, !isPlain)
            }
            "sSup", "sSub", "sSubSup" -> {
                part("e")
                script(element.child("sub"), -1, script)
                script(element.child("sup"), 1, script)
            }
            "sPre" -> {
                script(element.child("sub"), -1, script)
                script(element.child("sup"), 1, script)
                part("e")
            }
            "limLow", "limUpp" -> {
                part("e")
                script(element.child("lim"), if (element.simpleName == "limLow") -1 else 1, script)
            }
            "f" -> {
                grouped(element.child("num"), script)
                // Without a bar it is a binomial, not a fraction.
                text(if (props("type") == "noBar") "\u00A6" else "/", script)
                grouped(element.child("den"), script)
            }
            "rad" -> {
                script(element.child("deg"), 1, script)
                text("\u221A", script)
                grouped(element.child("e"), script)
            }
            "nary" -> {
                text(props("chr") ?: "\u222B", script)
                script(element.child("sub"), -1, script)
                script(element.child("sup"), 1, script)
                text("\u2009", script)
                part("e")
            }
            "func" -> {
                part("fName")
                text("\u2009", script)
                part("e")
            }
            "d" -> {
                text(props("begChr") ?: "(", script)
                separated(element.children().filter { it.simpleName == "e" }, props("sepChr") ?: "|", script)
                text(props("endChr") ?: ")", script)
            }
            "acc" -> {
                part("e")
                text(props("chr") ?: "\u0302", script)
            }
            "m" -> {
                val rows = element.children().filter { it.simpleName == "mr" }
                text("[", script)
                rows.forEachIndexed { index, row ->
                    if (index > 0) text("; ", script)
                    separated(row.children().filter { it.simpleName == "e" }, ", ", script)
                }
                text("]", script)
            }
            "eqArr" -> separated(element.children().filter { it.simpleName == "e" }, "; ", script)
            else -> if (!element.simpleName.endsWith("Pr")) readAll(element, script)
        }
    }

    private fun separated(
        parts: List<Element>,
        separator: String,
        script: Int,
    ) = parts.forEachIndexed { index, part ->
        if (index > 0) text(separator, script)
        readAll(part, script)
    }

    /** Text can only be raised or lowered once, so what is further in is written with a sign. */
    private fun script(
        element: Element?,
        direction: Int,
        outer: Int,
    ) {
        if (element == null || element.descendants("t").none { it.textContent.isNotEmpty() }) return
        if (outer == 0) {
            readAll(element, direction)
        } else {
            text(if (direction > 0) "^" else "_", outer)
            grouped(element, outer)
        }
    }

    /** In brackets, unless it is a single number or letter. */
    private fun grouped(
        element: Element?,
        script: Int,
    ) {
        val content = element?.descendants("t")?.joinToString("") { it.textContent }.orEmpty().trim()
        val isSingle = content.length <= 1 || content.all(Char::isDigit)
        if (!isSingle) text("(", script)
        readAll(element, script)
        if (!isSingle) text(")", script)
    }

    private fun text(
        value: String,
        script: Int,
        italic: Boolean = false,
    ) {
        if (value.isEmpty()) return
        inlines += Inline.Text(value, base.copy(italic = italic, vertical = script.takeIf { it != 0 } ?: base.vertical))
    }
}
