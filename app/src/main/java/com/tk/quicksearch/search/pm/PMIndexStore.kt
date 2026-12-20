package com.tk.quicksearch.search.pm

import android.content.Context
import android.util.AtomicFile
import com.tk.quicksearch.search.data.preferences.KeystoreSecretCipher
import java.io.File
import org.json.JSONArray
import org.json.JSONObject

/**
 * What can be searched while the vault is locked: item IDs, titles and website hosts, encrypted with a
 * Keystore key and kept out of backups. Never usernames, passwords or any other field.
 */
internal object PMIndexStore {
    private const val ASSOCIATED_DATA = "${PM_LEGACY_NAMESPACE}_index"

    class Index(
        /** The vault this was read from. */
        val vaultSha256: String,
        val items: List<PMItem>,
        val removalId: String,
    )

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "${PM_LEGACY_NAMESPACE}_index"))

    /** Returns false when the Keystore or the disk refuses. */
    fun save(context: Context, index: Index): Boolean {
        val items = JSONArray()
        index.items.forEach { items.put(JSONArray().put(it.id).put(it.title).put(it.host ?: JSONObject.NULL)) }
        val json = JSONObject().put("vault", index.vaultSha256).put("removalId", index.removalId).put("items", items).toString()
        return runCatching {
            file(context).writeSafely(KeystoreSecretCipher.getOrCreate().encrypt(json, ASSOCIATED_DATA).toByteArray())
        }.isSuccess
    }

    fun load(context: Context): Index? =
        runCatching {
            val encrypted = String(file(context).readFully())
            val json = JSONObject(KeystoreSecretCipher.getOrCreate().decrypt(encrypted, ASSOCIATED_DATA)!!)
            val items = json.getJSONArray("items")
            Index(
                json.getString("vault"),
                List(items.length()) { position ->
                    val item = items.getJSONArray(position)
                    PMItem(item.getString(0), item.getString(1), if (item.isNull(2)) null else item.getString(2))
                },
                json.optString("removalId"),
            )
        }.getOrNull()

    fun exists(context: Context) = file(context).baseFile.exists()

    fun delete(context: Context) = file(context).delete()
}
