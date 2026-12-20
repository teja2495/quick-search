package com.tk.quicksearch.search.pm

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.RequiresApi
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.tk.quicksearch.BuildConfig
import com.tk.quicksearch.R
import com.tk.quicksearch.search.utils.CachedSearchMatcher
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Searches the PM vault that the author's own Toolkit app copies from the Mac, still encrypted.
 *
 * Only for the author's own phone: both apps must be signed with [PERSONAL_KEY_SHA256], which signs
 * neither the published releases nor anyone else's builds, so nobody else sees a setting or results.
 * Personal release builds only: a debug build's memory can be read over adb, and published builds
 * compile the stand-ins in `src/public` instead.
 *
 * The master password is asked for once, to connect. After that a fingerprint unlocks the vault for
 * [SESSION_MS], or until Quick Search leaves the screen. Nothing decrypted is ever written.
 */
internal object PMService {
    /** Certificate digest of the author's local builds; not the key the published APKs are signed with. */
    private const val PERSONAL_KEY_SHA256 = "33a87c9368f6be7cfa86fc2b25c057ae42e7a1ef12d31170645d378d268372fa"
    private const val AUTHORITY = "com.tk.myapp.${PM_LEGACY_NAMESPACE}vault"
    private const val SESSION_MS = 60_000L
    private const val MIN_QUERY_LENGTH = 2
    private const val MAX_RESULTS = 5

    var isAvailable by mutableStateOf(false)
        private set
    var isConnected by mutableStateOf(false)
        private set

    /** The user's own name for PM, shown in place of "PM"; null for the default. */
    var customName by mutableStateOf<String?>(null)
        private set
    private var items by mutableStateOf<List<PMItem>>(emptyList())

    private var isNameLoaded = false

    /** The vault [items] was read from. */
    private var indexedVault: String? = null

    private var indexedRemovalId = ""
    private val session = PMSession()
    val lockGeneration: Long get() = session.generation
    private val handler by lazy { Handler(Looper.getMainLooper()) }
    private val lockAfterSession = Runnable { lock() }
    private val vaultAccess = Mutex()

    private class Search(val query: String, val items: List<PMItem>, val results: List<PMItem>)

    private var lastSearch: Search? = null
    private var matcher = CachedSearchMatcher(SearchTextCache())

    @ChecksSdkIntAtLeast(api = Build.VERSION_CODES.R)
    private val isSupported =
        BuildConfig.PM_INTEGRATION && !BuildConfig.DEBUG && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

    suspend fun refresh(context: Context) {
        if (!isSupported) return
        val appContext = context.applicationContext
        vaultAccess.withLock {
            val (available, index, state) =
                withContext(Dispatchers.IO) {
                    val available = isToolkitInstalled(appContext)
                    val saved = available && PMKeyLock.hasSavedKey(appContext)
                    Triple(
                        available,
                        if (saved) PMIndexStore.load(appContext) else null,
                        if (saved || (available && PMIndexStore.exists(appContext))) vaultState(appContext) else null,
                    )
                }
            if (available && !isNameLoaded) {
                customName = withContext(Dispatchers.IO) { PMPreferences(appContext).getName() }
                isNameLoaded = true
            }
            isAvailable = available
            if (state?.invalidates(index?.removalId) == true) {
                forget(appContext)
            } else if (index == null || index.vaultSha256 != indexedVault || index.removalId != indexedRemovalId) {
                if (index == null && isConnected) lock()
                show(index)
            }
        }
    }

    fun displayName(context: Context): String = customName ?: context.getString(R.string.pm_title)

    /** A blank [name] goes back to the default. It is kept while disconnected. */
    fun rename(context: Context, name: String) {
        val trimmed = name.trim().takeIf { it.isNotEmpty() }
        customName = trimmed
        PMPreferences(context).setName(trimmed)
    }

    /** Title and website matches, best first. Reads only the index in memory. */
    fun search(query: String): List<PMItem> {
        val items = items
        if (items.isEmpty() || query.trim().length < MIN_QUERY_LENGTH) return emptyList()
        lastSearch?.let { if (it.query == query && it.items === items) return it.results }
        val queryContext = SearchQueryContext.fromRawQuery(query)
        val results =
            items
                .map { it to matcher.match(primaryText = it.title, query = queryContext, nickname = it.host) }
                .filter { matcher.isMatch(it.second) }
                .sortedWith(compareBy({ it.second }, { it.first.title.lowercase() }))
                .take(MAX_RESULTS)
                .map { it.first }
        lastSearch = Search(query, items, results)
        return results
    }

    /** Throws when there is no vault to connect to, or it can't be used, before asking for its password. */
    suspend fun requireVault(context: Context) {
        val appContext = context.applicationContext
        withContext(Dispatchers.IO) {
            if (vaultState(appContext)?.present == false) throw PMException(PMError.VAULT_MISSING)
            readVault(appContext)
        }
    }

    /** Checks the master password, then keeps the key it derives behind a fingerprint. False when cancelled. */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun connect(activity: FragmentActivity, password: ByteArray): Boolean =
        vaultAccess.withLock {
            val (key, index) =
                withContext(Dispatchers.Default) {
                    val state = vaultState(activity)
                    if (state?.present == false) throw PMException(PMError.VAULT_MISSING)
                    val vault = readVault(activity)
                    val key = vault.deriveKey(password)
                    try {
                        key to PMIndexStore.Index(vault.sha256, vault.read(key) { it.index() }, state?.removalId.orEmpty())
                    } catch (error: PMException) {
                        key.fill(0)
                        throw error
                    }
                }
            var isSaved = false
            try {
                if (PMKeyLock.save(activity, key)) {
                    isSaved = withContext(Dispatchers.IO) { PMIndexStore.save(activity, index) }
                    if (!isSaved) throw PMException(PMError.VAULT_UNREADABLE)
                }
            } finally {
                key.fill(0)
                if (!isSaved) PMKeyLock.delete(activity)
            }
            if (isSaved) show(index)
            isSaved
        }

    suspend fun disconnect(context: Context) = vaultAccess.withLock { forget(context) }

    /** Null when the fingerprint prompt was cancelled. */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun fields(activity: FragmentActivity, itemId: String): List<PMField>? =
        read(activity) { it.fields(itemId) }

    /** The masked field's value, or null when the fingerprint prompt was cancelled. */
    @RequiresApi(Build.VERSION_CODES.R)
    suspend fun value(activity: FragmentActivity, itemId: String, fieldId: Long): String? =
        read(activity) { it.value(itemId, fieldId) }

    fun isCurrent(generation: Long): Boolean {
        if (session.expired(SystemClock.elapsedRealtime())) lock()
        return session.key != null && generation == lockGeneration
    }

    fun lock() {
        handler.removeCallbacks(lockAfterSession)
        session.lock()
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private suspend fun <T : Any> read(activity: FragmentActivity, body: (PMDatabase) -> T): T? {
        val generation = lockGeneration
        return vaultAccess.withLock {
            if (!isConnected || generation != lockGeneration) return@withLock null
            try {
                val unlockedKey = session.key ?: run {
                    val loaded = PMKeyLock.load(activity) ?: return@withLock null
                    if (generation != lockGeneration) {
                        loaded.fill(0)
                        return@withLock null
                    }
                    startSession(loaded)
                    loaded
                }
                if (!isCurrent(generation)) return@withLock null
                val key = unlockedKey.copyOf()
                val knownVault = indexedVault
                val removalId = indexedRemovalId
                val (value, newIndex) =
                    withContext(Dispatchers.Default) {
                        try {
                            val state = vaultState(activity)
                            if (state?.invalidates(removalId) == true) {
                                throw PMException(PMError.RECONNECT_NEEDED)
                            }
                            val vault = readVault(activity)
                            vault.read(key) { database ->
                                // The Mac has synced a newer vault since: search its items from now on.
                                val index =
                                    if (vault.sha256 == knownVault) null else PMIndexStore.Index(vault.sha256, database.index(), removalId)
                                index?.let { PMIndexStore.save(activity, it) }
                                body(database) to index
                            }
                        } finally {
                            key.fill(0)
                        }
                    }
                if (!isCurrent(generation)) return@withLock null
                newIndex?.let(::show)
                value
            } catch (error: PMException) {
                // The master password changed, or the phone's fingerprints did.
                if (error.error != PMError.WRONG_PASSWORD && error.error != PMError.RECONNECT_NEEDED) throw error
                forget(activity)
                throw PMException(PMError.RECONNECT_NEEDED)
            }
        }
    }

    private fun startSession(key: ByteArray) {
        session.start(key, SystemClock.elapsedRealtime() + SESSION_MS)
        handler.postDelayed(lockAfterSession, SESSION_MS)
    }

    private suspend fun forget(context: Context) {
        lock()
        withContext(Dispatchers.IO) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) PMKeyLock.delete(context)
            PMIndexStore.delete(context)
        }
        show(null)
    }

    private fun show(index: PMIndexStore.Index?) {
        items = index?.items.orEmpty()
        indexedVault = index?.vaultSha256
        indexedRemovalId = index?.removalId.orEmpty()
        isConnected = index != null
        lastSearch = null
        matcher = CachedSearchMatcher(SearchTextCache())
    }

    private fun isToolkitInstalled(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val packageManager = context.packageManager
        val personalKey = PERSONAL_KEY_SHA256.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
        fun isPersonalBuild(packageName: String) =
            packageManager.hasSigningCertificate(packageName, personalKey, PackageManager.CERT_INPUT_SHA256)
        if (!isPersonalBuild(context.packageName)) return false
        val provider = packageManager.resolveContentProvider(AUTHORITY, 0) ?: return false
        return isPersonalBuild(provider.packageName)
    }

    // Only a signed Toolkit provider can confirm removal. Older providers and IPC failures
    // must not be mistaken for a request to erase the connection.
    private fun vaultState(context: Context): PMVaultState? {
        if (!isToolkitInstalled(context)) return null
        val response = runCatching {
            context.contentResolver.call(Uri.parse("content://$AUTHORITY/vault"), "vaultState", null, null)
        }.getOrNull() ?: return null
        val id = response.getString("removalId") ?: return null
        return if (response.containsKey("present")) PMVaultState(response.getBoolean("present"), id) else null
    }

    private fun readVault(context: Context): PMVaultFile {
        if (!isToolkitInstalled(context)) throw PMException(PMError.VAULT_MISSING)
        val bytes =
            try {
                context.contentResolver.openInputStream(Uri.parse("content://$AUTHORITY/vault"))?.use { stream ->
                    stream.readNBytesUpTo(PMVaultFile.MAX_FILE_BYTES)
                }
            } catch (error: java.io.IOException) {
                null
            } catch (error: SecurityException) {
                null
            }
        return PMVaultFile.parse(bytes ?: throw PMException(PMError.VAULT_MISSING))
    }

    private fun java.io.InputStream.readNBytesUpTo(limit: Int): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        while (true) {
            val count = read(buffer)
            if (count < 0) return output.toByteArray()
            if (output.size() + count > limit) throw PMException(PMError.VAULT_UNREADABLE)
            output.write(buffer, 0, count)
        }
    }
}
