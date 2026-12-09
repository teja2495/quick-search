package com.tk.quicksearch.search.data

import android.content.Context
import android.database.Cursor
import android.os.CancellationSignal
import android.provider.ContactsContract
import android.util.Log
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.ContactMethod
import com.tk.quicksearch.search.models.ContactMethodMimeTypes
import com.tk.quicksearch.search.models.SecondaryRankingSignal
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.search.utils.SearchQueryContext
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import java.util.Collections
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Repository for querying and managing contact data from the device's contacts provider.
 *
 * Responsibilities:
 * - Querying contacts by IDs or search query
 * - Aggregating multiple phone numbers per contact
 * - Fetching contact photos
 * - Managing contact permissions
 */
class ContactRepository(
    sourceContext: Context,
) {
    // Application context: instances are created from composables and background reloads may
    // outlive the caller.
    internal val context: Context = sourceContext.applicationContext
    internal val contentResolver = context.contentResolver
    internal val otherLabel by lazy { context.getString(R.string.contact_method_fallback_label) }

    // Cache GoogleMeet availability to avoid repeated PackageManager queries
    internal val isGoogleMeetInstalled: Boolean by lazy {
        try {
            context.packageManager.getPackageInfo("com.google.android.apps.tachyon", 0)
            true
        } catch (e: Exception) {
            false
        }
    }

    // Contact method display labels
    internal val callLabel by lazy { context.getString(R.string.contact_method_call_label) }
    internal val messageLabel by lazy { context.getString(R.string.contact_method_message_label) }
    internal val emailLabel by lazy { context.getString(R.string.contact_method_email_label) }
    internal val whatsAppVoiceCallLabel by lazy { context.getString(R.string.contact_method_whatsapp_voice_call_label) }
    internal val whatsAppMessageLabel by lazy { context.getString(R.string.contact_method_whatsapp_message_label) }
    internal val whatsAppVideoCallLabel by lazy { context.getString(R.string.contact_method_whatsapp_video_call_label) }
    internal val telegramMessageLabel by lazy { context.getString(R.string.contact_method_telegram_message_label) }
    internal val telegramVoiceCallLabel by lazy { context.getString(R.string.contact_method_telegram_voice_call_label) }
    internal val telegramVideoCallLabel by lazy { context.getString(R.string.contact_method_telegram_video_call_label) }
    internal val signalMessageLabel by lazy { context.getString(R.string.contact_method_signal_message_label) }
    internal val signalVoiceCallLabel by lazy { context.getString(R.string.contact_method_signal_voice_call_label) }
    internal val signalVideoCallLabel by lazy { context.getString(R.string.contact_method_signal_video_call_label) }
    internal val googleMeetLabel by lazy { context.getString(R.string.contact_method_google_meet_label) }
    internal val whatsAppBusinessVoiceCallLabel by lazy { context.getString(R.string.contacts_action_button_voice_call) }
    internal val whatsAppBusinessVideoCallLabel by lazy { context.getString(R.string.contacts_action_button_video_call) }
    internal val whatsAppBusinessChatLabel by lazy { context.getString(R.string.contacts_action_button_chat) }
    internal val packageNameByMimeCache = Collections.synchronizedMap(mutableMapOf<String, String?>())
    internal val customAppLabelCache = Collections.synchronizedMap(mutableMapOf<String, String>())
    internal val discoveredMollyPackageName: String? by lazy {
        runCatching {
            context.packageManager
                .getInstalledApplications(0)
                .firstOrNull { appInfo ->
                    appInfo.packageName.contains("molly", ignoreCase = true)
                }?.packageName
        }.getOrNull()
    }
    internal val isSignalPackageBrandedAsMolly: Boolean by lazy {
        runCatching {
            val appInfo = context.packageManager.getApplicationInfo(SIGNAL_PACKAGE, 0)
            val label = context.packageManager.getApplicationLabel(appInfo).toString()
            label.contains("molly", ignoreCase = true)
        }.getOrDefault(false)
    }
    companion object {
        // Process-wide so MainActivity, OverlayActivity and composable-owned instances share it.
        private val hydratedContactDetailsCache =
            Collections.synchronizedMap(
                object : LinkedHashMap<Long, CachedContactDetails>(MAX_HYDRATED_CONTACT_CACHE_SIZE, 0.75f, true) {
                    override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Long, CachedContactDetails>?): Boolean =
                        size > MAX_HYDRATED_CONTACT_CACHE_SIZE
                },
            )
        @Volatile private var hydratedCacheGeneration = Long.MIN_VALUE
        @Volatile private var phoneProjectionProvidesPhotoUri = true
        internal val installedPackageCache = ConcurrentHashMap<String, Boolean>()

        /** Releases the process-wide contact search caches under memory pressure. */
        fun releaseMemoryCaches() {
            hydratedContactDetailsCache.clear()
            installedPackageCache.clear()
            ContactSearchSnapshot.release()
        }

        // Common projection fields for phone number queries (PHOTO_URI avoids a second Contacts query)
        private val PHONE_PROJECTION =
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
                ContactsContract.CommonDataKinds.Phone.PHOTO_URI,
            )

        private val SNAPSHOT_PHONE_PROJECTION =
            PHONE_PROJECTION + ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_ALTERNATIVE

        // Projection fields for photo URI fallback queries
        private val PHOTO_PROJECTION =
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.PHOTO_URI,
            )

        // Projection fields for contact methods (Data table)
        internal val DATA_PROJECTION =
            arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA3,
                ContactsContract.Data.DATA4,
                ContactsContract.Data.DATA5,
                ContactsContract.Data.RES_PACKAGE,
                ContactsContract.Data.IS_PRIMARY,
                ContactsContract.Data.IS_SUPER_PRIMARY,
            )

        internal val SUPPORTED_DATA_MIMETYPE_SELECTION =
            "(${ContactsContract.Data.MIMETYPE} IN (?, ?) OR ${ContactsContract.Data.MIMETYPE} LIKE ?)"

        internal val SUPPORTED_DATA_MIMETYPE_ARGS =
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTENT_ITEM_TYPE,
                ContactsContract.CommonDataKinds.Email.CONTENT_ITEM_TYPE,
                "vnd.android.cursor.item/vnd.%",
            )

        // Sort by display name; TIMES_CONTACTED was removed in Android 11+ OEM builds and causes SQLiteException
        private const val SORT_ORDER = "${ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY} ASC"

        internal const val TAG = "ContactRepository"

        // MIME type prefixes
        internal const val VND_MIME_PREFIX = "vnd.android.cursor.item/vnd."
        internal const val SIGNAL_PACKAGE = "org.thoughtcrime.securesms"
        internal val PACKAGE_NAME_PATTERN = Regex("[a-zA-Z][a-zA-Z0-9_]*(?:\\.[a-zA-Z0-9_]+){1,}")
        internal val MOLLY_PACKAGE_CANDIDATES =
            listOf(
                "im.molly.app",
                "im.molly.im",
            )

        // Package name extraction constants
        internal const val PACKAGE_SEPARATOR = "."
        internal const val PACKAGE_PARTS_MIN_COUNT = 2
        private const val MAX_HYDRATED_CONTACT_CACHE_SIZE = 600
    }

    // ==================== Public API ====================

    fun hasPermission(): Boolean = PermissionUtils.hasContactsPermission(context)

    /**
     * Drops every cached contact read (search snapshot, hydrated details, avatars) and rebuilds the
     * search snapshot from ContactsProvider on the calling (background) thread.
     * Returns true when the provider read succeeds (even if there are no contacts).
     */
    fun refreshContactsProviderSnapshot(): Boolean {
        if (!hasPermission()) return false

        ContactsChangeTracker.markChanged()
        ContactSearchSnapshot.release()
        hydratedContactDetailsCache.clear()
        return runCatching { contactSearchEntries() }.isSuccess
    }

    /** Loads the search snapshot ahead of the first contact search; call off the main thread. */
    fun prewarmSearchSnapshot() {
        if (!hasPermission()) return
        runCatching {
            ContactSearchSnapshot.prewarm(contentResolver, ::loadContactSearchEntries)
        }.onFailure { Log.w(TAG, "Contact search snapshot prewarm failed", it) }
    }

    /** Whether the process-wide contact search snapshot is already loaded in memory. */
    fun hasWarmSearchSnapshot(): Boolean = ContactSearchSnapshot.hasCachedSnapshot()

    /**
     * Checks in O(n) memory lookups whether every contact in [contacts] already has its hydrated
     * photo and contact methods cached for the current provider generation.
     */
    fun areAllDetailsCached(contacts: List<ContactInfo>): Boolean {
        if (contacts.isEmpty()) return true
        val generation = ContactsChangeTracker.generation(contentResolver)
        if (generation != hydratedCacheGeneration) return false
        for (i in contacts.indices) {
            if (!hydratedContactDetailsCache.containsKey(contacts[i].contactId)) return false
        }
        return true
    }

    /**
     * Single-pass in-memory contact search and ranking over [ContactSearchSnapshot].
     * Eliminates per-keystroke ContactsProvider IPC and redundant normalization passes.
     */
    fun searchAndRankFromSnapshot(
        queryContext: SearchQueryContext,
        excludedContactIds: Set<Long>,
        contactNicknames: Map<Long, String>,
        recentContactScores: Map<Long, Int>,
        contactOpenCounts: Map<Long, Int>,
        secondaryRankingSignal: SecondaryRankingSignal,
        enableFuzzyMatching: Boolean,
        fuzzyCandidateLimit: Int,
        fuzzyMinScore: Int,
        fuzzyMaxEditDistance: Int,
        resultLimit: Int,
        allowNumberSearch: Boolean,
        ensureActive: () -> Unit = {},
    ): List<ContactInfo> {
        if (resultLimit <= 0 || queryContext.normalizedQuery.isBlank() || !hasPermission()) {
            return emptyList()
        }
        return ContactSearchSnapshot.searchAndRank(
            entries = contactSearchEntries(),
            queryContext = queryContext,
            excludedContactIds = excludedContactIds,
            contactNicknames = contactNicknames,
            recentContactScores = recentContactScores,
            contactOpenCounts = contactOpenCounts,
            secondaryRankingSignal = secondaryRankingSignal,
            enableFuzzyMatching = enableFuzzyMatching,
            fuzzyCandidateLimit = fuzzyCandidateLimit,
            fuzzyMinScore = fuzzyMinScore,
            fuzzyMaxEditDistance = fuzzyMaxEditDistance,
            resultLimit = resultLimit,
            allowNumberSearch = allowNumberSearch,
            ensureActive = ensureActive,
        )
    }

    /**
     * @param contactIds Set of contact IDs to retrieve
     * @return List of contacts sorted alphabetically by display name
     */
    fun getContactsByIds(contactIds: Set<Long>): List<ContactInfo> {
        if (contactIds.isEmpty() || !hasPermission()) {
            return emptyList()
        }

        val contacts = queryContactsByIds(contactIds)
        hydrateContactDetails(contacts, hasPhotoUriFromPhoneQuery = phoneProjectionProvidesPhotoUri)

        return contacts.values
            .map { it.toContactInfo() }
            .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }

    /**
     * Returns the lightweight phone-provider data for the requested contacts without hydrating
     * app-specific contact methods. Reuses the in-memory snapshot when already warm and fresh.
     */
    fun getContactsByIdsMinimal(
        contactIds: Set<Long>,
        cancellationSignal: CancellationSignal? = null,
    ): List<ContactInfo> {
        if (contactIds.isEmpty() || !hasPermission()) {
            return emptyList()
        }

        ContactSearchSnapshot.getByIdsIfFresh(contentResolver, contactIds)?.let { return it }

        return queryContactsByIds(contactIds, cancellationSignal)
            .values
            .map { it.toMinimalContactInfo() }
            .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }

    /**
     * @param query Search query string
     * @param limit Maximum number of unique contacts to return
     * @return List of contacts matching the query from the in-memory snapshot
     */
    fun searchContacts(
        query: String,
        limit: Int,
        allowNumberSearch: Boolean = false,
        cancellationSignal: CancellationSignal? = null,
    ): List<ContactInfo> {
        if (query.isBlank() || limit <= 0 || !hasPermission()) return emptyList()

        val normalizedProviderQuery = SearchTextNormalizer.normalizeQueryWhitespace(query)
        return ContactSearchSnapshot.findByNameTokens(
            entries = contactSearchEntries(),
            query = normalizedProviderQuery,
            limit = limit,
            excludedContactIds = emptySet(),
            allowNumberSearch = allowNumberSearch,
        )
    }

    /**
     * Returns recent contacts without provider-side query filtering.
     * Used by alias-triggered fuzzy search to broaden candidate coverage.
     */
    fun getRecentContacts(limit: Int): List<ContactInfo> {
        if (limit <= 0 || !hasPermission()) return emptyList()
        return contactSearchEntries().asSequence().take(limit).map { it.contact }.toList()
    }

    private fun contactSearchEntries(): List<ContactSearchEntry> =
        ContactSearchSnapshot.get(contentResolver, ::loadContactSearchEntries)

    private fun loadContactSearchEntries(): List<ContactSearchEntry> {
        val cursor =
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                SNAPSHOT_PHONE_PROJECTION,
                null,
                null,
                SORT_ORDER,
            ) ?: return emptyList()
        val contacts =
            cursor.use {
                processPhoneCursor(it, includeAlternativeName = true)
            }
        return contacts.values.map { contact ->
            ContactSearchEntry(
                contact = contact.toMinimalContactInfo(),
                primaryName = contact.displayName,
                alternativeName = contact.alternativeName,
            )
        }
    }

    /**
     * Hydrates photos + contact methods for already-ranked contacts.
     * Designed for keystroke search path: hydrate only the visible/top items.
     */
    fun hydrateContactsForDisplay(
        contacts: List<ContactInfo>,
        cancellationSignal: CancellationSignal? = null,
    ): List<ContactInfo> {
        if (contacts.isEmpty() || !hasPermission()) return contacts

        val generation = ContactsChangeTracker.generation(contentResolver)
        if (generation != hydratedCacheGeneration) {
            hydratedContactDetailsCache.clear()
            hydratedCacheGeneration = generation
        }

        // Fast path: every requested contact is already in the details cache — zero IPC and no
        // MutableContact / LinkedHashMap / sorting allocations.
        var missingContacts: LinkedHashMap<Long, MutableContact>? = null
        for (i in contacts.indices) {
            val contact = contacts[i]
            if (!hydratedContactDetailsCache.containsKey(contact.contactId)) {
                val map = missingContacts ?: LinkedHashMap<Long, MutableContact>().also { missingContacts = it }
                if (!map.containsKey(contact.contactId)) {
                    map[contact.contactId] =
                        MutableContact(
                            contactId = contact.contactId,
                            lookupKey = contact.lookupKey,
                            displayName = contact.displayName,
                            numbers = contact.phoneNumbers.toMutableList(),
                            phoneNumberLabels = contact.phoneNumberLabels.toMutableMap(),
                            photoUri = contact.photoUri,
                        )
                }
            }
        }

        val uncached = missingContacts
        if (uncached != null) {
            if (!phoneProjectionProvidesPhotoUri) {
                fetchPhotoUris(uncached, cancellationSignal)
            }
            fetchContactMethods(uncached, cancellationSignal)

            // Results read before a provider change finished must not repopulate the cleared cache.
            if (ContactsChangeTracker.currentGeneration() == generation) {
                uncached.forEach { (contactId, contact) ->
                    val finalizedMethods = finalizeContactMethods(contact.contactMethods)
                    hydratedContactDetailsCache[contactId] =
                        CachedContactDetails(
                            photoUri = contact.photoUri,
                            contactMethods = finalizedMethods,
                        )
                }
            }
        }

        return contacts.map { original ->
            val cached = hydratedContactDetailsCache[original.contactId]
            if (cached != null) {
                original.copy(
                    photoUri = cached.photoUri ?: original.photoUri,
                    contactMethods = cached.contactMethods,
                )
            } else {
                uncached?.get(original.contactId)?.toContactInfo() ?: original
            }
        }
    }

    // ==================== Private Helpers ====================

    private fun queryContactsByIds(
        contactIds: Set<Long>,
        cancellationSignal: CancellationSignal? = null,
    ): LinkedHashMap<Long, MutableContact> {
        val selection =
            buildInClause(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                contactIds,
            )

        val cursor =
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                PHONE_PROJECTION,
                selection,
                null,
                SORT_ORDER,
                cancellationSignal,
            ) ?: return LinkedHashMap()

        return cursor.use { processPhoneCursor(it) }
    }

    private fun processPhoneCursor(
        cursor: Cursor,
        limit: Int? = null,
        includeAlternativeName: Boolean = false,
    ): LinkedHashMap<Long, MutableContact> {
        val contacts = LinkedHashMap<Long, MutableContact>()

        val columnIndices = PhoneColumnIndices.fromCursor(cursor, includeAlternativeName)
        if (columnIndices.photoUriIndex < 0) {
            phoneProjectionProvidesPhotoUri = false
        }
        // Standard type labels repeat on almost every row; resolve each one from resources once.
        val typeLabels = HashMap<Int, String>()

        while (cursor.moveToNext()) {
            val contactId = cursor.getLong(columnIndices.idIndex)
            val lookupKey = cursor.getString(columnIndices.lookupIndex) ?: continue
            val displayName = cursor.getString(columnIndices.nameIndex) ?: continue
            val phoneNumber =
                cursor
                    .getString(columnIndices.numberIndex)
                    ?.takeIf { it.isNotBlank() } ?: continue
            val phoneNumberLabel = cursor.getPhoneNumberLabel(columnIndices, typeLabels)

            val existing = contacts[contactId]
            if (existing == null) {
                // Check limit before adding new contact
                if (limit != null && contacts.size >= limit) {
                    break
                }
                val photoUri =
                    if (columnIndices.photoUriIndex >= 0) {
                        cursor.getString(columnIndices.photoUriIndex)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                val alternativeName =
                    if (columnIndices.alternativeNameIndex >= 0) {
                        cursor.getString(columnIndices.alternativeNameIndex)?.takeIf { it.isNotBlank() }
                    } else {
                        null
                    }
                contacts[contactId] =
                    MutableContact(
                        contactId = contactId,
                        lookupKey = lookupKey,
                        displayName = displayName,
                        alternativeName = alternativeName,
                        numbers = mutableListOf(phoneNumber),
                        phoneNumberLabels = mutableMapOf(phoneNumber to phoneNumberLabel),
                        photoUri = photoUri,
                    )
            } else {
                addOrUpdatePhoneNumber(existing.numbers, existing.phoneNumberLabels, phoneNumber, phoneNumberLabel)
            }
        }

        return contacts
    }

    private fun fetchPhotoUris(
        contacts: LinkedHashMap<Long, MutableContact>,
        cancellationSignal: CancellationSignal?,
    ) {
        if (contacts.isEmpty()) return

        val selection = buildInClause(ContactsContract.Contacts._ID, contacts.keys)
        val cursor =
            contentResolver.query(
                ContactsContract.Contacts.CONTENT_URI,
                PHOTO_PROJECTION,
                selection,
                null,
                null,
                cancellationSignal,
            ) ?: return

        cursor.use { c ->
            val idIndex = c.getColumnIndexOrThrow(ContactsContract.Contacts._ID)
            val photoUriIndex = c.getColumnIndex(ContactsContract.Contacts.PHOTO_URI)

            while (c.moveToNext()) {
                val contactId = c.getLong(idIndex)
                val photoUri =
                    if (photoUriIndex >= 0) {
                        c.getString(photoUriIndex)
                    } else {
                        null
                    }

                contacts[contactId]?.photoUri = photoUri?.takeIf { it.isNotBlank() }
            }
        }
    }

    private fun hydrateContactDetails(
        contacts: LinkedHashMap<Long, MutableContact>,
        cancellationSignal: CancellationSignal? = null,
        hasPhotoUriFromPhoneQuery: Boolean = false,
    ) {
        if (contacts.isEmpty()) return

        // Photos and contact methods change with the provider; drop cached details when it does.
        val generation = ContactsChangeTracker.generation(contentResolver)
        if (generation != hydratedCacheGeneration) {
            hydratedContactDetailsCache.clear()
            hydratedCacheGeneration = generation
        }

        val missingContactIds = mutableListOf<Long>()
        contacts.forEach { (contactId, contact) ->
            val cached = hydratedContactDetailsCache[contactId]
            if (cached != null) {
                contact.photoUri = cached.photoUri ?: contact.photoUri
                contact.contactMethods.addAll(cached.contactMethods)
            } else {
                missingContactIds.add(contactId)
            }
        }

        if (missingContactIds.isEmpty()) return

        val missingContacts =
            LinkedHashMap<Long, MutableContact>(missingContactIds.size).apply {
                missingContactIds.forEach { contactId ->
                    contacts[contactId]?.let { put(contactId, it) }
                }
            }
        if (!hasPhotoUriFromPhoneQuery) {
            fetchPhotoUris(missingContacts, cancellationSignal)
        }
        fetchContactMethods(missingContacts, cancellationSignal)

        // Results read before a provider change finished must not repopulate the cleared cache.
        if (ContactsChangeTracker.currentGeneration() != generation) return
        missingContacts.forEach { (contactId, contact) ->
            hydratedContactDetailsCache[contactId] =
                CachedContactDetails(
                    photoUri = contact.photoUri,
                    contactMethods = finalizeContactMethods(contact.contactMethods),
                )
        }
    }

    internal fun buildInClause(
        columnName: String,
        ids: Collection<Long>,
    ): String {
        val idList = ids.joinToString(",")
        return "$columnName IN ($idList)"
    }

    /**
     * Adds or updates a phone number in the list, prioritizing numbers with country codes.
     * If a duplicate is found (same number, one with country code, one without),
     * the number with country code is kept and the one without is removed.
     */
    private fun addOrUpdatePhoneNumber(
        existingNumbers: MutableList<String>,
        phoneNumberLabels: MutableMap<String, String>,
        newNumber: String,
        newLabel: String,
    ) {
        // Check for exact match first
        if (existingNumbers.contains(newNumber)) {
            phoneNumberLabels.putIfAbsent(newNumber, newLabel)
            return
        }

        // Check for duplicate (same number but different format)
        val duplicateIndex =
            existingNumbers.indexOfFirst {
                PhoneNumberUtils.isSameNumber(it, newNumber)
            }

        if (duplicateIndex >= 0) {
            val existingNumber = existingNumbers[duplicateIndex]
            val newHasCountryCode = PhoneNumberUtils.hasCountryCode(newNumber)
            val existingHasCountryCode = PhoneNumberUtils.hasCountryCode(existingNumber)

            // Prioritize number with country code
            if (newHasCountryCode && !existingHasCountryCode) {
                existingNumbers[duplicateIndex] = newNumber
                phoneNumberLabels.remove(existingNumber)
                phoneNumberLabels[newNumber] = newLabel
            } else {
                phoneNumberLabels.putIfAbsent(existingNumber, newLabel)
            }
            // If existing has country code and new doesn't, ignore the new number
            // If both have or both don't have country codes, keep the existing one
        } else {
            // No duplicate found, add the new number
            existingNumbers.add(newNumber)
            phoneNumberLabels[newNumber] = newLabel
        }
    }

    private fun Cursor.getPhoneNumberLabel(
        columnIndices: PhoneColumnIndices,
        typeLabels: MutableMap<Int, String>,
    ): String {
        val type = getInt(columnIndices.typeIndex)
        val customLabel = getString(columnIndices.labelIndex)
        if (!customLabel.isNullOrEmpty()) {
            return ContactsContract.CommonDataKinds.Phone
                .getTypeLabel(context.resources, type, customLabel)
                .toString()
        }
        // Without a custom label the result depends on the type alone.
        return typeLabels.getOrPut(type) {
            ContactsContract.CommonDataKinds.Phone
                .getTypeLabel(context.resources, type, null)
                .toString()
        }
    }

    internal data class MutableContact(
        val contactId: Long,
        val lookupKey: String,
        val displayName: String,
        val alternativeName: String? = null,
        val numbers: MutableList<String>,
        val phoneNumberLabels: MutableMap<String, String> = mutableMapOf(),
        var photoUri: String? = null,
        val contactMethods: MutableList<ContactMethod> = mutableListOf(),
    ) {
        fun toContactInfo(): ContactInfo =
            ContactInfo(
                contactId = contactId,
                lookupKey = lookupKey,
                displayName = displayName,
                phoneNumbers = numbers,
                phoneNumberLabels = phoneNumberLabels.toMap(),
                photoUri = photoUri,
                contactMethods = finalizeContactMethods(contactMethods),
            )

        fun toMinimalContactInfo(): ContactInfo =
            ContactInfo(
                contactId = contactId,
                lookupKey = lookupKey,
                displayName = displayName,
                phoneNumbers = numbers.toList(),
                phoneNumberLabels = phoneNumberLabels.toMap(),
                photoUri = photoUri,
            )
    }

    private class CachedContactDetails(
        val photoUri: String?,
        val contactMethods: List<ContactMethod>,
    )

    private data class PhoneColumnIndices(
        val idIndex: Int,
        val lookupIndex: Int,
        val nameIndex: Int,
        val numberIndex: Int,
        val typeIndex: Int,
        val labelIndex: Int,
        val photoUriIndex: Int,
        val alternativeNameIndex: Int,
    ) {
        companion object {
            fun fromCursor(
                cursor: Cursor,
                includeAlternativeName: Boolean = false,
            ): PhoneColumnIndices =
                PhoneColumnIndices(
                    idIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID),
                    lookupIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY),
                    nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY),
                    numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    typeIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE),
                    labelIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL),
                    photoUriIndex = cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.PHOTO_URI),
                    alternativeNameIndex =
                        if (includeAlternativeName) {
                            cursor.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_ALTERNATIVE)
                        } else {
                            -1
                        },
                )
        }
    }
}
