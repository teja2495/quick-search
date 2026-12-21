package com.tk.quicksearch.search.pm

import android.content.Context
import android.util.AtomicFile
import java.io.File
import java.io.IOException

/**
 * The vault from a backup file the user chose, still encrypted with the master password and kept out of
 * Android's backups. While it exists the connection reads it instead of Toolkit's copy.
 */
internal object PMImportStore {
    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "${PM_LEGACY_NAMESPACE}_import"))

    fun exists(context: Context): Boolean = file(context).baseFile.exists()

    fun save(context: Context, vault: ByteArray) {
        try {
            file(context).writeSafely(vault)
        } catch (error: IOException) {
            throw PMException(PMError.IMPORT_FAILED)
        }
    }

    fun read(context: Context): ByteArray =
        try {
            file(context).openRead().use { it.readBytesUpTo(PMVaultFile.MAX_FILE_BYTES) }
        } catch (error: IOException) {
            null
        } ?: throw PMException(PMError.VAULT_UNREADABLE)

    fun delete(context: Context) = file(context).delete()
}
