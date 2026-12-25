package com.tk.quicksearch.search.fileConversion.docx

import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.util.zip.ZipFile
import javax.xml.parsers.DocumentBuilderFactory
import org.w3c.dom.Element
import org.w3c.dom.Node

/** The parts of a .docx file, which is a ZIP of XML files and images. */
internal class DocxPackage(file: File) : Closeable {
    private val zip = ZipFile(file)
    private val relationships = HashMap<String, Map<String, String>>()

    /** Read once, as every footnote looks its part up here. */
    private val mainRelationships by lazy { relationshipElements(mainPart) }

    val mainPart: String =
        relationshipElements("")
            .firstOrNull { it.attr("Type")?.endsWith("/officeDocument") == true }
            ?.attr("Target")
            ?.let { resolve("", it) }
            ?: "word/document.xml"

    fun xml(part: String): Element? {
        val bytes = bytes(part) ?: return null
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(bytes.inputStream()).documentElement
    }

    fun bytes(part: String): ByteArray? {
        val entry = zip.getEntry(part) ?: return null
        val output = ByteArrayOutputStream()
        zip.getInputStream(entry).use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                output.write(buffer, 0, read)
                // Counted while reading, as a ZIP can claim any size.
                if (output.size() > MAX_PART_BYTES) throw IOException("The document is too large")
            }
        }
        return output.toByteArray()
    }

    /** The part that [id] in [part] points to. Links to other files and sites have none. */
    fun target(
        part: String,
        id: String?,
    ): String? =
        relationships.getOrPut(part) {
            relationshipElements(part)
                .filter { it.attr("TargetMode") != "External" }
                .mapNotNull { element ->
                    val target = element.attr("Target") ?: return@mapNotNull null
                    element.attr("Id")?.let { it to resolve(part, target) }
                }.toMap()
        }[id]

    /** The first part of [type] that the main part uses, such as its styles. */
    fun mainRelated(type: String): String? =
        mainRelationships.firstOrNull { it.attr("Type")?.endsWith("/$type") == true }?.attr("Target")
            ?.let { resolve(mainPart, it) }

    private fun relationshipElements(part: String): List<Element> {
        val folder = part.substringBeforeLast('/', "")
        val path = listOf(folder, "_rels", part.substringAfterLast('/') + ".rels").filter { it.isNotEmpty() }.joinToString("/")
        return xml(path)?.children().orEmpty()
    }

    private fun resolve(
        part: String,
        target: String,
    ): String {
        if (target.startsWith("/")) return target.drop(1)
        val segments = part.split('/').dropLast(1).toMutableList()
        target.split('/').forEach {
            when (it) {
                ".", "" -> Unit
                ".." -> segments.removeLastOrNull()
                else -> segments += it
            }
        }
        return segments.joinToString("/")
    }

    override fun close() = zip.close()

    private companion object {
        const val MAX_PART_BYTES = 40 * 1024 * 1024
    }
}

// Names are matched without their namespace, which differs between the two versions of the format.

internal val Node.simpleName: String get() = localName ?: nodeName.substringAfterLast(':')

internal fun Element.children(): List<Element> {
    val result = ArrayList<Element>()
    var node = firstChild
    while (node != null) {
        if (node is Element) result += node
        node = node.nextSibling
    }
    return result
}

internal fun Element.child(name: String): Element? {
    var node = firstChild
    while (node != null) {
        if (node is Element && node.simpleName == name) return node
        node = node.nextSibling
    }
    return null
}

internal fun Element.descendants(name: String): Sequence<Element> =
    sequence {
        children().forEach {
            if (it.simpleName == name) yield(it)
            yieldAll(it.descendants(name))
        }
    }

internal fun Element.attr(name: String): String? {
    for (index in 0 until attributes.length) {
        val attribute = attributes.item(index)
        if (attribute.simpleName == name) return attribute.nodeValue
    }
    return null
}

internal fun Element.childVal(name: String): String? = child(name)?.attr("val")

/** An on/off property, which is on when it has no value. */
internal fun Element.toggle(name: String): Boolean? = child(name)?.let { isOn(it.attr("val")) }

internal fun isOn(value: String?): Boolean = value !in setOf("0", "false", "off", "none")

/** A length in twentieths of a point, or with its unit written out. */
internal fun parseLength(value: String?): Float? {
    if (value == null) return null
    val unit = value.takeLast(2)
    val points =
        when (unit) {
            "pt" -> 1f
            "in" -> 72f
            "cm" -> 28.3465f
            "mm" -> 2.83465f
            "pc", "pi" -> 12f
            else -> return value.toFloatOrNull()?.div(20f)
        }
    return value.dropLast(2).toFloatOrNull()?.times(points)
}

internal fun Element.length(name: String): Float? = parseLength(attr(name))

/** Null for "auto" and for anything that isn't a color. */
internal fun parseColor(value: String?): Int? =
    value?.removePrefix("#")?.takeIf { it.length == 6 }?.toIntOrNull(16)?.let { it or (0xFF shl 24) }
