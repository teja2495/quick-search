package com.tk.quicksearch.search.pm

import java.util.Locale
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * What Quick Search reads from a decrypted vault. The same rules as the macOS app's `PMDatabase`:
 * deleted, trashed and archived items, old passwords, websites and autofill fields are left out.
 */
internal class PMDatabase(private val sqlite: SqliteImage) {
    private val items = sqlite.table("item")
    private val itemId = items.column("uuid")
    private val itemTitle = items.column("title")
    private val itemKey = items.column("key")
    private val itemNote = items.column("note")
    private val itemInactive = listOf("deleted", "trashed", "archived").map(items::column)

    private val fields = sqlite.table("itemfield")
    private val fieldItem = fields.column("item_uuid")
    private val fieldId = fields.column("item_field_uid")
    private val fieldLabel = fields.column("label")
    private val fieldType = fields.column("type")
    private val fieldSensitive = fields.column("sensitive")
    private val fieldValue = fields.column("value")
    private val fieldDeleted = fields.column("deleted")
    private val fieldOrder = fields.column("orde")

    /** Titles and hosts only: never read notes, passwords or other values for search. */
    fun index(): List<PMItem> {
        val titles = LinkedHashMap<String, String>()
        scanItems { row -> row.text(itemId)?.let { titles[it] = row.text(itemTitle).orEmpty() } }
        val hosts = HashMap<String, Pair<Long, String>>()
        scanFields { row ->
            if (type(row) != "url" || isSensitive(row)) return@scanFields
            val id = row.text(fieldItem)?.takeIf(titles::containsKey) ?: return@scanFields
            val order = row.long(fieldOrder) ?: 0L
            if (hosts[id]?.let { it.first <= order } == true) return@scanFields
            PMItem.normalizedHost(row.text(fieldValue).orEmpty())?.let { hosts[id] = order to it }
        }
        return titles.map { (id, title) -> PMItem(id, title, hosts[id]?.second) }
    }

    /** With their values, except masked ones, which [value] reads one at a time. */
    fun fields(id: String): List<PMField> {
        var isFound = false
        var note: String? = null
        scanItems { row ->
            if (row.text(itemId) != id) return@scanItems
            isFound = true
            note = row.text(itemNote)
        }
        if (!isFound) throw PMException(PMError.ITEM_MISSING)
        val found = ArrayList<Pair<Long, PMField>>()
        scanFields { row ->
            if (row.text(fieldItem) != id) return@scanFields
            val type = type(row)
            val label = row.text(fieldLabel).orEmpty().trim()
            if (type in HIDDEN_TYPES || type.startsWith(".") || label.equals("autofill info", ignoreCase = true)) return@scanFields
            val kind = PMField.Kind.of(type)
            val isMasked = kind.isEncrypted || (isSensitive(row) && kind != PMField.Kind.ONE_TIME_CODE)
            val value = if (isMasked) null else row.text(fieldValue)
            if (value?.startsWith("android://", ignoreCase = true) == true) return@scanFields
            val uid = row.long(fieldId) ?: return@scanFields
            found += (row.long(fieldOrder) ?: 0L) to
                PMField(uid, label, kind, isMasked, value)
        }
        val result = found.sortedBy { it.first }.map { it.second }
        val noteText = note
        if (noteText.isNullOrEmpty()) return result
        return result + PMField(PMField.NOTE_ID, "", PMField.Kind.NOTE, isMasked = false, value = noteText)
    }

    /** The value of the masked field [uid]. */
    fun value(id: String, uid: Long): String {
        var key: ByteArray? = null
        var isFound = false
        scanItems { row ->
            if (row.text(itemId) != id) return@scanItems
            isFound = true
            key = row.bytes(itemKey)
        }
        var value: String? = null
        if (isFound) {
            scanFields { row ->
                if (value != null || row.long(fieldId) != uid || row.text(fieldItem) != id) return@scanFields
                val raw = row.text(fieldValue)
                value = if (PMField.Kind.of(type(row)).isEncrypted) decrypt(raw.orEmpty(), key, id) else raw
            }
        }
        key?.fill(0)
        return value ?: throw PMException(PMError.ITEM_MISSING)
    }

    private fun scanItems(onRow: (SqliteImage.Row) -> Unit) =
        sqlite.scan(items) { row -> if (itemInactive.all { row.long(it) == 0L }) onRow(row) }

    private fun scanFields(onRow: (SqliteImage.Row) -> Unit) =
        sqlite.scan(fields) { row ->
            if (row.long(fieldDeleted) == 0L && row.isNotEmpty(fieldValue) && row.long(fieldId) !in OLD_PASSWORDS) onRow(row)
        }

    private fun type(row: SqliteImage.Row): String = row.text(fieldType).orEmpty().lowercase(Locale.ROOT)

    private fun isSensitive(row: SqliteImage.Row): Boolean = (row.long(fieldSensitive) ?: 0L) != 0L

    private operator fun LongRange.contains(value: Long?): Boolean = value != null && value >= first && value <= last

    companion object {
        /** PM keeps an item's old passwords as fields in this range, which its own password audit skips too. */
        private val OLD_PASSWORDS = 4001L..4998L
        private val HIDDEN_TYPES = setOf("section", "url")

        /**
         * Password values: hex of AES-256-GCM ciphertext + tag. The item's key holds the AES key and the
         * nonce; the item's UUID without dashes is the authenticated data.
         */
        private fun decrypt(hex: String, itemKey: ByteArray?, id: String): String? =
            runCatching {
                require(itemKey != null && itemKey.size == 44)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(itemKey, 0, 32, "AES"), GCMParameterSpec(128, itemKey, 32, 12))
                cipher.updateAAD(fromHex(id.replace("-", "")))
                val plain = cipher.doFinal(fromHex(hex))
                String(plain, Charsets.UTF_8).also { plain.fill(0) }
            }.getOrNull()

        private fun fromHex(hex: String): ByteArray {
            require(hex.length % 2 == 0)
            return ByteArray(hex.length / 2) { index ->
                val high = Character.digit(hex[index * 2], 16)
                val low = Character.digit(hex[index * 2 + 1], 16)
                require(high >= 0 && low >= 0)
                (high shl 4 or low).toByte()
            }
        }
    }
}
