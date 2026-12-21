package com.tk.quicksearch.search.pm

import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.zip.ZipInputStream
import org.json.JSONException
import org.json.JSONObject

/**
 * PM's backup file: a zip of the vault's encrypted files. Same format handling as the macOS app's
 * `PMVaultBackup`. Attachments are left out, since this app doesn't show them.
 */
internal object PMBackupFile {
    const val DATABASE_ENTRY = "primary/vault.${PM_LEGACY_NAMESPACE}db"
    const val INFO_ENTRY = "primary/vault.json"
    private const val MAX_DATABASE_BYTES = 64 * 1024 * 1024
    private const val MAX_INFO_BYTES = 1024 * 1024
    private val KEY_PARAMETERS = listOf("encryption_algo", "kdf_algo", "kdf_iter", "have_keyfile")

    /** The vault in the form Toolkit hands it over, for [PMVaultFile.parse]. */
    fun repack(input: InputStream): ByteArray {
        var database: ByteArray? = null
        var info: ByteArray? = null
        try {
            ZipInputStream(input).use { zip ->
                while (database == null || info == null) {
                    val entry = zip.nextEntry ?: break
                    // Reading an entry to its end also checks its checksum.
                    when (entry.name) {
                        DATABASE_ENTRY -> database = zip.readUpTo(MAX_DATABASE_BYTES)
                        INFO_ENTRY -> info = zip.readUpTo(MAX_INFO_BYTES)
                    }
                }
            }
            val vault = database ?: throw PMException(PMError.BACKUP_UNREADABLE)
            val source = JSONObject(String(info ?: throw PMException(PMError.BACKUP_UNREADABLE), Charsets.UTF_8))
            val header = JSONObject()
            KEY_PARAMETERS.forEach { header.put(it, source.opt(it)) }
            val digest = MessageDigest.getInstance("SHA-256").digest(vault)
            header.put("sha256", digest.joinToString("") { "%02x".format(it) })
            val headerBytes = header.toString().toByteArray()
            return ByteBuffer
                .allocate(Int.SIZE_BYTES + headerBytes.size + vault.size)
                .putInt(headerBytes.size)
                .put(headerBytes)
                .put(vault)
                .array()
        } catch (error: IOException) {
            throw PMException(PMError.BACKUP_UNREADABLE)
        } catch (error: JSONException) {
            throw PMException(PMError.BACKUP_UNREADABLE)
        } catch (error: IllegalArgumentException) {
            // An entry name that isn't valid text.
            throw PMException(PMError.BACKUP_UNREADABLE)
        }
    }

    private fun InputStream.readUpTo(limit: Int): ByteArray =
        readBytesUpTo(limit) ?: throw PMException(PMError.BACKUP_UNREADABLE)
}

/** Null when there is more than [limit]. */
internal fun InputStream.readBytesUpTo(limit: Int): ByteArray? {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(64 * 1024)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) return null
        output.write(buffer, 0, count)
    }
}
