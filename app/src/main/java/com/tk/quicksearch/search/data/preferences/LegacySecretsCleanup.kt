package com.tk.quicksearch.search.data.preferences

import android.content.Context
import java.io.File

/**
 * Deletes what is left of the old androidx.security-crypto secrets store. Secrets moved to
 * [SecurePreferences] in 4.9; a store still present now belongs to an install that skipped
 * that release, and its values can no longer be read, so those users re-enter their API keys.
 */
internal object LegacySecretsCleanup {
    // security-crypto's default master key alias, used by MasterKey.Builder.
    private const val MASTER_KEY_ALIAS = "_androidx_security_master_key_"

    fun run(context: Context) {
        val legacyFile =
            File(context.applicationInfo.dataDir, "shared_prefs/${BasePreferences.ENCRYPTED_PREFS_NAME}.xml")
        if (!legacyFile.exists()) return
        context.deleteSharedPreferences(BasePreferences.ENCRYPTED_PREFS_NAME)
        KeystoreSecretCipher.deleteKeystoreEntry(MASTER_KEY_ALIAS)
    }
}
