package com.tk.quicksearch.search.pm

/**
 * Reads whole tables from an SQLite database held in memory. Android's SQLite can only open files, and a
 * decrypted vault must never become one.
 *
 * Read-only and deliberately small: UTF-8 databases, full table scans, with or without rowids.
 * See https://www.sqlite.org/fileformat2.html.
 */
internal class SqliteImage(private val image: ByteArray) {
    class FormatException(message: String) : Exception(message)

    class Table(
        private val columns: List<String>,
        /** The `INTEGER PRIMARY KEY` column, whose value is the rowid. */
        private val rowidColumn: Int,
        internal val rootPage: Int,
    ) {
        fun column(name: String): Int =
            columns.indexOf(name).also { if (it < 0) throw FormatException("no column $name") }

        internal fun isRowid(column: Int) = column == rowidColumn
    }

    /** One row, valid only inside the [scan] callback. Values are decoded when asked for. */
    inner class Row internal constructor(
        private val table: Table,
        private val rowid: Long,
        private val payload: ByteArray,
        private val start: Int,
        private val end: Int,
    ) {
        private val types = ArrayList<Long>()
        private val offsets = ArrayList<Int>()

        init {
            val cursor = Cursor(payload, start, end)
            val headerEnd = start + cursor.varint().toBoundedInt()
            check(headerEnd in cursor.position..end)
            var offset = headerEnd
            while (cursor.position < headerEnd) {
                val type = cursor.varint()
                check(type >= 0 && cursor.position <= headerEnd && types.size < 2000)
                types += type
                offsets += offset
                offset += sizeOf(type)
                check(offset in headerEnd..end)
            }
        }

        fun long(column: Int): Long? {
            if (table.isRowid(column)) return rowid
            return when (val type = types.getOrElse(column) { 0L }) {
                0L -> null
                in 1L..6L -> integer(payload, offsets[column], sizeOf(type))
                8L -> 0L
                9L -> 1L
                else -> if (type >= 13 && type % 2 == 1L) text(column)?.toLongOrNull() else null
            }
        }

        fun text(column: Int): String? {
            val type = types.getOrElse(column) { 0L }
            if (type < 12) return long(column)?.toString()
            return String(payload, offsets[column], sizeOf(type), Charsets.UTF_8)
        }

        fun bytes(column: Int): ByteArray? {
            val type = types.getOrElse(column) { 0L }
            return if (type < 12) null else payload.copyOfRange(offsets[column], offsets[column] + sizeOf(type))
        }

        /** Whether the value is neither null nor empty, without decoding it. */
        fun isNotEmpty(column: Int): Boolean {
            val type = types.getOrElse(column) { 0L }
            return type in 1L..9L || type > 13L
        }
    }

    private val pageSize: Int
    private val usableSize: Int

    init {
        check(image.size >= HEADER_SIZE)
        pageSize = integer(image, 16, 2).toInt().let { if (it and 0xffff == 1) 65536 else it and 0xffff }
        usableSize = pageSize - (image[20].toInt() and 0xff)
        check(pageSize >= 512 && pageSize <= image.size && usableSize >= 480)
        check(pageSize.countOneBits() == 1 && image.size % pageSize == 0)
        check(integer(image, 56, 4).toInt() == UTF_8)
    }

    fun table(name: String): Table {
        var found: Table? = null
        scan(SCHEMA) { row ->
            if (found != null || row.text(0) != "table" || !row.text(1).equals(name, ignoreCase = true)) return@scan
            found = parseTable(row.text(4).orEmpty(), row.long(3)?.toBoundedInt() ?: 0)
        }
        return found ?: throw FormatException("no table $name")
    }

    fun scan(table: Table, onRow: (Row) -> Unit) {
        try {
            scanPage(table, table.rootPage, HashSet(), 0, onRow)
        } catch (error: IndexOutOfBoundsException) {
            throw FormatException("truncated")
        }
    }

    private fun scanPage(table: Table, page: Int, visited: MutableSet<Int>, depth: Int, onRow: (Row) -> Unit) {
        check(depth <= 32 && visited.add(page))
        val base = pageStart(page)
        val header = base + if (page == 1) HEADER_SIZE else 0
        val type = image[header].toInt()
        val isInterior = type == INTERIOR_TABLE || type == INTERIOR_INDEX
        check(isInterior || type == LEAF_TABLE || type == LEAF_INDEX)
        val cellCount = integer(image, header + 3, 2).toInt() and 0xffff
        val cells = header + if (isInterior) 12 else 8
        val endOfPage = base + usableSize
        val contentStart = cells + cellCount * 2
        check(contentStart <= endOfPage)
        val seenCells = HashSet<Int>()
        for (index in 0 until cellCount) {
            val cell = base + (integer(image, cells + index * 2, 2).toInt() and 0xffff)
            check(cell in contentStart until endOfPage && seenCells.add(cell))
            val cursor = Cursor(image, cell, endOfPage)
            if (isInterior) scanPage(table, cursor.int(), visited, depth + 1, onRow)
            if (type == INTERIOR_TABLE) continue
            val size = cursor.varint().toBoundedInt()
            val rowid = if (type == LEAF_TABLE) cursor.varint() else 0L
            withPayload(cursor, size, visited, isTable = type == LEAF_TABLE) { payload, start, end ->
                onRow(Row(table, rowid, payload, start, end))
            }
        }
        if (isInterior) scanPage(table, integer(image, header + 8, 4).toInt(), visited, depth + 1, onRow)
    }

    /** A payload that fits its page is read in place; one that spills over is put together, then wiped. */
    private fun withPayload(cursor: Cursor, size: Int, visited: MutableSet<Int>, isTable: Boolean, body: (ByteArray, Int, Int) -> Unit) {
        val maxLocal = if (isTable) usableSize - 35 else (usableSize - 12) * 64 / 255 - 23
        val start = cursor.position
        if (size <= maxLocal) {
            check(start + size <= cursor.end)
            body(image, start, start + size)
            return
        }
        check(size <= minOf(image.size, 16 * 1024 * 1024))
        val minLocal = (usableSize - 12) * 32 / 255 - 23
        val local = (minLocal + (size - minLocal) % (usableSize - 4)).let { if (it <= maxLocal) it else minLocal }
        check(start + local + 4 <= cursor.end)
        val payload = ByteArray(size)
        try {
            image.copyInto(payload, 0, start, start + local)
            var filled = local
            var next = integer(image, start + local, 4).toInt()
            while (filled < size) {
                check(visited.add(next))
                val page = pageStart(next)
                val count = minOf(size - filled, usableSize - 4)
                image.copyInto(payload, filled, page + 4, page + 4 + count)
                filled += count
                next = integer(image, page, 4).toInt()
            }
            check(next == 0)
            body(payload, 0, size)
        } finally {
            payload.fill(0)
        }
    }

    private fun pageStart(page: Int): Int {
        check(page >= 1 && page <= image.size / pageSize)
        return (page - 1) * pageSize
    }

    private class Cursor(private val bytes: ByteArray, var position: Int, val end: Int) {
        fun int(): Int {
            check(position + 4 <= end)
            return integer(bytes, position, 4).toInt().also { position += 4 }
        }

        fun varint(): Long {
            var value = 0L
            for (index in 0 until 9) {
                check(position < end)
                val byte = bytes[position++].toInt()
                if (index == 8) return (value shl 8) or (byte and 0xff).toLong()
                value = (value shl 7) or (byte and 0x7f).toLong()
                if (byte >= 0) return value
            }
            return value
        }
    }

    companion object {
        private const val HEADER_SIZE = 100
        private const val UTF_8 = 1
        private const val INTERIOR_INDEX = 0x02
        private const val INTERIOR_TABLE = 0x05
        private const val LEAF_INDEX = 0x0a
        private const val LEAF_TABLE = 0x0d
        private val SCHEMA = Table(listOf("type", "name", "tbl_name", "rootpage", "sql"), rowidColumn = -1, rootPage = 1)
        private val CONSTRAINTS = setOf("primary", "unique", "check", "foreign", "constraint")

        private fun check(condition: Boolean) {
            if (!condition) throw FormatException("malformed")
        }

        private fun Long.toBoundedInt(): Int {
            check(this in 0..Int.MAX_VALUE / 2)
            return toInt()
        }

        private fun sizeOf(type: Long): Int =
            when (type) {
                0L, 8L, 9L -> 0
                in 1L..4L -> type.toInt()
                5L -> 6
                6L, 7L -> 8
                10L, 11L -> throw FormatException("reserved type")
                else -> ((type - 12) / 2).toBoundedInt()
            }

        /** Big-endian, signed. */
        private fun integer(bytes: ByteArray, offset: Int, size: Int): Long {
            var value = bytes[offset].toLong()
            for (index in 1 until size) value = (value shl 8) or (bytes[offset + index].toLong() and 0xff)
            return value
        }

        /** Column names in storage order, from the table's own `CREATE TABLE`. */
        internal fun parseTable(sql: String, rootPage: Int): Table {
            check(sql.length <= 128 * 1024)
            val open = sql.indexOf('(')
            val close = sql.lastIndexOf(')')
            check(open in 0 until close)
            val definitions = splitTopLevel(sql.substring(open + 1, close)).map { it.trim() }
            val (constraints, columnDefinitions) =
                definitions.partition { it.substringBefore('(').trim().substringBefore(' ').lowercase() in CONSTRAINTS }
            val names = columnDefinitions.map(::firstName)
            val inlineKey = columnDefinitions.indexOfFirst { PRIMARY_KEY.containsMatchIn(it) }
            val tableKey =
                constraints
                    .firstOrNull { PRIMARY_KEY.containsMatchIn(it) }
                    ?.let { splitTopLevel(it.substring(it.indexOf('(') + 1, it.lastIndexOf(')'))) }
                    ?.map { firstName(it.trim()) }
                    .orEmpty()
            val key = if (inlineKey >= 0) listOf(names[inlineKey]) else tableKey
            if (WITHOUT_ROWID.containsMatchIn(sql.substring(close))) {
                // Stored like an index: the primary key's columns first, then the rest.
                val keyColumns = key.map { name -> names.first { it.equals(name, ignoreCase = true) } }
                return Table((keyColumns + (names - keyColumns.toSet())).map { it.lowercase() }, -1, rootPage)
            }
            val rowidColumn =
                names.indexOfFirst { it.equals(key.singleOrNull(), ignoreCase = true) }
                    .takeIf { it >= 0 && INTEGER_TYPE.containsMatchIn(columnDefinitions[it]) } ?: -1
            return Table(names.map { it.lowercase() }, rowidColumn, rootPage)
        }

        private val PRIMARY_KEY = Regex("""\bPRIMARY\s+KEY\b""", RegexOption.IGNORE_CASE)
        private val WITHOUT_ROWID = Regex("""\bWITHOUT\s+ROWID\b""", RegexOption.IGNORE_CASE)
        private val INTEGER_TYPE = Regex("""^\S+\s+INTEGER\b""", RegexOption.IGNORE_CASE)

        private fun firstName(definition: String): String {
            val closing = mapOf('"' to '"', '`' to '`', '\'' to '\'', '[' to ']')[definition.firstOrNull()]
            return if (closing != null) {
                definition.drop(1).substringBefore(closing)
            } else {
                definition.takeWhile { !it.isWhitespace() && it != '(' }
            }
        }

        private fun splitTopLevel(text: String): List<String> {
            val parts = ArrayList<String>()
            var depth = 0
            var quote: Char? = null
            var start = 0
            text.forEachIndexed { index, character ->
                when {
                    quote != null -> if (character == quote) quote = null
                    character == '\'' || character == '"' || character == '`' -> quote = character
                    character == '(' -> depth++
                    character == ')' -> depth--
                    character == ',' && depth == 0 -> {
                        parts += text.substring(start, index)
                        start = index + 1
                    }
                }
            }
            parts += text.substring(start)
            return parts
        }
    }
}
