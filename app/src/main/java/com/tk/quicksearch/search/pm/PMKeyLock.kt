package com.tk.quicksearch.search.pm

import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import android.util.AtomicFile
import androidx.annotation.RequiresApi
import androidx.annotation.StringRes
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.R
import java.io.File
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlin.coroutines.cancellation.CancellationException
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext

/**
 * Keeps the vault's key encrypted to a Keystore key that works only for one operation after a strong
 * biometric, so nothing on the phone, Quick Search included, can open the vault without a fingerprint.
 * Enrolling another fingerprint destroys it. The master password is never stored.
 */
@RequiresApi(Build.VERSION_CODES.R)
internal object PMKeyLock {
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private const val KEY_ALIAS = "quicksearch_${PM_LEGACY_NAMESPACE}_vault_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val IV_SIZE = 12
    private const val TAG_SIZE_BITS = 128

    private fun file(context: Context) = AtomicFile(File(context.noBackupFilesDir, "${PM_LEGACY_NAMESPACE}_key"))

    fun hasSavedKey(context: Context): Boolean = file(context).baseFile.exists()

    /** Returns false when the fingerprint prompt was cancelled. */
    suspend fun save(activity: FragmentActivity, vaultKey: ByteArray): Boolean {
        val cipher =
            try {
                Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, createKey()) }
            } catch (error: java.security.GeneralSecurityException) {
                throw PMException(PMError.BIOMETRICS_UNAVAILABLE)
            } catch (error: java.security.ProviderException) {
                throw PMException(PMError.BIOMETRICS_UNAVAILABLE)
            }
        val unlocked = authenticate(activity, R.string.pm_prompt_connect, cipher) ?: return false
        runCatching { unlocked.iv + unlocked.doFinal(vaultKey) }
            .mapCatching { sealed -> withContext(Dispatchers.IO) { file(activity).writeSafely(sealed) } }
            .onFailure { throw if (it is CancellationException) it else PMException(PMError.BIOMETRICS_UNAVAILABLE) }
        return true
    }

    /** Returns null when the fingerprint prompt was cancelled. */
    suspend fun load(activity: FragmentActivity): ByteArray? {
        val sealed =
            withContext(Dispatchers.IO) { runCatching { file(activity).readFully() }.getOrNull() }
                ?.takeIf { it.size > IV_SIZE } ?: throw PMException(PMError.RECONNECT_NEEDED)
        val cipher =
            try {
                val key = keyStore().getKey(KEY_ALIAS, null) as? SecretKey
                    ?: throw PMException(PMError.RECONNECT_NEEDED)
                Cipher.getInstance(TRANSFORMATION).apply {
                    init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(TAG_SIZE_BITS, sealed, 0, IV_SIZE))
                }
            } catch (error: KeyPermanentlyInvalidatedException) {
                throw PMException(PMError.RECONNECT_NEEDED)
            } catch (error: java.security.GeneralSecurityException) {
                throw PMException(PMError.BIOMETRICS_UNAVAILABLE)
            } catch (error: java.security.ProviderException) {
                throw PMException(PMError.BIOMETRICS_UNAVAILABLE)
            }
        val unlocked = authenticate(activity, R.string.pm_prompt_unlock, cipher) ?: return null
        return runCatching { unlocked.doFinal(sealed, IV_SIZE, sealed.size - IV_SIZE) }
            .getOrElse { throw PMException(PMError.RECONNECT_NEEDED) }
    }

    fun delete(context: Context) {
        file(context).delete()
        runCatching { keyStore().deleteEntry(KEY_ALIAS) }
    }

    private fun keyStore() = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun createKey(): SecretKey =
        KeyGenerator
            .getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            .apply {
                init(
                    KeyGenParameterSpec
                        .Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                        .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                        .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                        .setKeySize(256)
                        .setUserAuthenticationRequired(true)
                        // A timeout of zero: every use needs its own fingerprint.
                        .setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
                        .setInvalidatedByBiometricEnrollment(true)
                        .setUnlockedDeviceRequired(true)
                        .build(),
                )
            }.generateKey()

    private suspend fun authenticate(
        activity: FragmentActivity,
        @StringRes title: Int,
        cipher: Cipher,
    ): Cipher? =
        withContext(Dispatchers.Main) {
            if (BiometricManager.from(activity).canAuthenticate(BIOMETRIC_STRONG) != BiometricManager.BIOMETRIC_SUCCESS) {
                throw PMException(PMError.BIOMETRICS_UNAVAILABLE)
            }
            suspendCancellableCoroutine { continuation ->
                val prompt =
                    BiometricPrompt(
                        activity,
                        ContextCompat.getMainExecutor(activity),
                        object : BiometricPrompt.AuthenticationCallback() {
                            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                                if (continuation.isActive) continuation.resume(result.cryptoObject?.cipher)
                            }

                            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                                if (continuation.isActive) continuation.resume(null)
                            }
                        },
                    )
                continuation.invokeOnCancellation {
                    ContextCompat.getMainExecutor(activity).execute { prompt.cancelAuthentication() }
                }
                prompt.authenticate(
                    BiometricPrompt.PromptInfo
                        .Builder()
                        .setTitle(activity.getString(title, PMService.displayName(activity)))
                        .setNegativeButtonText(activity.getString(android.R.string.cancel))
                        .setAllowedAuthenticators(BIOMETRIC_STRONG)
                        .build(),
                    BiometricPrompt.CryptoObject(cipher),
                )
            }
        }
}

internal fun AtomicFile.writeSafely(bytes: ByteArray) {
    val stream = startWrite()
    try {
        stream.write(bytes)
        finishWrite(stream)
    } catch (error: java.io.IOException) {
        failWrite(stream)
        throw error
    }
}

internal tailrec fun Context.findFragmentActivity(): FragmentActivity? =
    when (this) {
        is FragmentActivity -> this
        is ContextWrapper -> baseContext.findFragmentActivity()
        else -> null
    }

// Existing Keystore aliases, authenticated index data and provider IDs must remain byte-compatible.
internal const val PM_LEGACY_NAMESPACE = com.tk.quicksearch.BuildConfig.PM_NAMESPACE
