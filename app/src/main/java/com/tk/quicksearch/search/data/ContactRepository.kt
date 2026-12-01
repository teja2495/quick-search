package com.tk.quicksearch.search.data

import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteException
import android.net.Uri
import android.os.CancellationSignal
import android.provider.ContactsContract
import android.util.Log
import com.tk.quicksearch.R
import com.tk.quicksearch.search.models.ContactInfo
import com.tk.quicksearch.search.models.ContactMethod
import com.tk.quicksearch.search.models.ContactMethodMimeTypes
import com.tk.quicksearch.search.utils.PermissionUtils
import com.tk.quicksearch.search.utils.PhoneNumberUtils
import com.tk.quicksearch.search.utils.SearchTextNormalizer
import com.tk.quicksearch.shared.util.PackageConstants.WHATSAPP_BUSINESS_PACKAGE
import java.util.Collections
import java.util.Locale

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

        /** Releases the process-wide contact search caches under memory pressure. */
        fun releaseMemoryCaches() {
            hydratedContactDetailsCache.clear()
            ContactSearchSnapshot.release()
        }

        // Common projection fields for phone number queries
        private val PHONE_PROJECTION =
            arrayOf(
                ContactsContract.CommonDataKinds.Phone.CONTACT_ID,
                ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY,
                ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY,
                ContactsContract.CommonDataKinds.Phone.NUMBER,
                ContactsContract.CommonDataKinds.Phone.TYPE,
                ContactsContract.CommonDataKinds.Phone.LABEL,
            )

        // Projection fields for photo URI queries
        private val PHOTO_PROJECTION =
            arrayOf(
                ContactsContract.Contacts._ID,
                ContactsContract.Contacts.PHOTO_URI,
            )

        // Projection fields for contact methods (Data table)
        private val DATA_PROJECTION =
            arrayOf(
                ContactsContract.Data._ID,
                ContactsContract.Data.CONTACT_ID,
                ContactsContract.Data.MIMETYPE,
                ContactsContract.Data.DATA1,
                ContactsContract.Data.DATA2,
                ContactsContract.Data.DATA3,
                ContactsContract.Data.DATA4,
                ContactsContract.Data.DATA5,
                ContactsContract.Data.RES_PACKAGE,
                ContactsContract.Data.IS_PRIMARY,
                ContactsContract.Data.IS_SUPER_PRIMARY,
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

    /**
     * @param contactIds Set of contact IDs to retrieve
     * @return List of contacts sorted alphabetically by display name
     */
    fun getContactsByIds(contactIds: Set<Long>): List<ContactInfo> {
        if (contactIds.isEmpty() || !hasPermission()) {
            return emptyList()
        }

        val contacts = queryContactsByIds(contactIds)
        hydrateContactDetails(contacts)

        return contacts.values
            .map { it.toContactInfo() }
            .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }

    /**
     * Returns the lightweight phone-provider data for the requested contacts without hydrating
     * photos or app-specific contact methods. Used to restore pinned contacts promptly at startup.
     */
    fun getContactsByIdsMinimal(
        contactIds: Set<Long>,
        cancellationSignal: CancellationSignal? = null,
    ): List<ContactInfo> {
        if (contactIds.isEmpty() || !hasPermission()) {
            return emptyList()
        }

        return queryContactsByIds(contactIds, cancellationSignal)
            .values
            .map { it.toMinimalContactInfo() }
            .sortedBy { it.displayName.lowercase(Locale.getDefault()) }
    }

    /**
     * @param query Search query string
     * @param limit Maximum number of unique contacts to return
     * @return List of contacts sorted by match priority, then alphabetically
     */
    fun searchContacts(
        query: String,
        limit: Int,
        allowNumberSearch: Boolean = false,
        cancellationSignal: CancellationSignal? = null,
    ): List<ContactInfo> {
        if (query.isBlank() || limit <= 0 || !hasPermission()) return emptyList()

        val normalizedProviderQuery = SearchTextNormalizer.normalizeQueryWhitespace(query)
        val contacts = LinkedHashMap<Long, ContactInfo>()
        if (allowNumberSearch || normalizedProviderQuery.none(Char::isDigit)) {
            queryContactsBySearch(normalizedProviderQuery, limit, cancellationSignal).values.forEach { contact ->
                contacts[contact.contactId] = contact.toMinimalContactInfo()
            }
        }
        // CONTENT_FILTER_URI can miss middle/last name matches on some providers, so fill the rest
        // by requiring every query token somewhere in the display name.
        if (contacts.size < limit) {
            ContactSearchSnapshot
                .findByNameTokens(
                    entries = contactSearchEntries(),
                    query = normalizedProviderQuery,
                    limit = limit - contacts.size,
                    excludedContactIds = contacts.keys,
                ).forEach { contact -> contacts[contact.contactId] = contact }
        }
        return contacts.values.take(limit)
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
        val alternativeNames = HashMap<Long, String>()
        val cursor =
            contentResolver.query(
                ContactsContract.CommonDataKinds.Phone.CONTENT_URI,
                PHONE_PROJECTION + ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_ALTERNATIVE,
                null,
                null,
                SORT_ORDER,
            ) ?: return emptyList()
        val contacts =
            cursor.use {
                val idIndex = it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID)
                val alternativeIndex =
                    it.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_ALTERNATIVE)
                processPhoneCursor(it) { rowCursor ->
                    rowCursor.getString(alternativeIndex)?.let { name ->
                        alternativeNames[rowCursor.getLong(idIndex)] = name
                    }
                }
            }
        return contacts.values.map { contact ->
            ContactSearchEntry(
                contact = contact.toMinimalContactInfo(),
                primaryName = contact.displayName,
                alternativeName = alternativeNames[contact.contactId],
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

        val mutableContacts =
            LinkedHashMap<Long, MutableContact>(contacts.size).apply {
                contacts.forEach { contact ->
                    put(
                        contact.contactId,
                        MutableContact(
                            contactId = contact.contactId,
                            lookupKey = contact.lookupKey,
                            displayName = contact.displayName,
                            numbers = contact.phoneNumbers.toMutableList(),
                            phoneNumberLabels = contact.phoneNumberLabels.toMutableMap(),
                        ),
                    )
                }
            }

        hydrateContactDetails(mutableContacts, cancellationSignal)
        return contacts.mapNotNull { original ->
            mutableContacts[original.contactId]?.toContactInfo()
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

    private fun queryContactsBySearch(
        query: String,
        limit: Int,
        cancellationSignal: CancellationSignal?,
    ): LinkedHashMap<Long, MutableContact> {
        val filterUri = Uri.withAppendedPath(ContactsContract.CommonDataKinds.Phone.CONTENT_FILTER_URI, Uri.encode(query))
        val cursor =
            try {
                contentResolver.query(
                    filterUri,
                    PHONE_PROJECTION,
                    null,
                    null,
                    SORT_ORDER,
                    cancellationSignal,
                )
            } catch (exception: SQLiteException) {
                // Some OEM Contacts providers fail while resolving CONTENT_FILTER_URI. Returning no
                // provider-filtered matches lets searchContacts continue with the name-token fallback.
                Log.w(TAG, "Contacts filter query failed; using name-token fallback", exception)
                null
            } ?: return LinkedHashMap()

        return cursor.use { processPhoneCursor(it, limit) }
    }

    private fun processPhoneCursor(
        cursor: Cursor,
        limit: Int? = null,
        onRow: ((Cursor) -> Unit)? = null,
    ): LinkedHashMap<Long, MutableContact> {
        val contacts = LinkedHashMap<Long, MutableContact>()

        val columnIndices = PhoneColumnIndices.fromCursor(cursor)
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
            onRow?.invoke(cursor)

            val existing = contacts[contactId]
            if (existing == null) {
                // Check limit before adding new contact
                if (limit != null && contacts.size >= limit) {
                    break
                }
                contacts[contactId] =
                    MutableContact(
                        contactId = contactId,
                        lookupKey = lookupKey,
                        displayName = displayName,
                        numbers = mutableListOf(phoneNumber),
                        phoneNumberLabels = mutableMapOf(phoneNumber to phoneNumberLabel),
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

    /**
     * Fetches all contact methods for the given contacts from the Data table.
     * This includes phone, email, and app-specific methods like WhatsApp, Telegram, etc.
     */
    private fun fetchContactMethods(
        contacts: LinkedHashMap<Long, MutableContact>,
        cancellationSignal: CancellationSignal?,
    ) {
        if (contacts.isEmpty()) return

        val selection = buildInClause(ContactsContract.Data.CONTACT_ID, contacts.keys)

        val cursor =
            contentResolver.query(
                ContactsContract.Data.CONTENT_URI,
                DATA_PROJECTION,
                selection,
                null,
                "${ContactsContract.Data.IS_SUPER_PRIMARY} DESC, ${ContactsContract.Data.IS_PRIMARY} DESC",
                cancellationSignal,
            ) ?: return

        cursor.use { c ->
            val dataIdIndex = c.getColumnIndexOrThrow(ContactsContract.Data._ID)
            val contactIdIndex = c.getColumnIndexOrThrow(ContactsContract.Data.CONTACT_ID)
            val mimeTypeIndex = c.getColumnIndexOrThrow(ContactsContract.Data.MIMETYPE)
            val data1Index = c.getColumnIndexOrThrow(ContactsContract.Data.DATA1)
            val data2Index = c.getColumnIndexOrThrow(ContactsContract.Data.DATA2)
            val data3Index = c.getColumnIndexOrThrow(ContactsContract.Data.DATA3)
            val data4Index = c.getColumnIndexOrThrow(ContactsContract.Data.DATA4)
            val data5Index = c.getColumnIndexOrThrow(ContactsContract.Data.DATA5)
            val resPackageIndex = c.getColumnIndex(ContactsContract.Data.RES_PACKAGE)
            val isPrimaryIndex = c.getColumnIndexOrThrow(ContactsContract.Data.IS_PRIMARY)
            val isSuperPrimaryIndex = c.getColumnIndexOrThrow(ContactsContract.Data.IS_SUPER_PRIMARY)

            while (c.moveToNext()) {
                val dataId = c.getLong(dataIdIndex)
                val contactId = c.getLong(contactIdIndex)
                val contact = contacts[contactId] ?: continue

                val mimeType = c.getString(mimeTypeIndex) ?: continue
                val data1 = c.getString(data1Index) ?: continue
                val data2 = c.getString(data2Index)
                val data3 = c.getString(data3Index)
                val data4 = c.getString(data4Index)
                val data5 = c.getString(data5Index)
                val resPackage = if (resPackageIndex >= 0) c.getString(resPackageIndex) else null
                val isPrimary = c.getInt(isPrimaryIndex) == 1 || c.getInt(isSuperPrimaryIndex) == 1

                val method =
                    parseContactMethod(
                        mimeType = mimeType,
                        data1 = data1,
                        data2 = data2,
                        data3 = data3,
                        data4 = data4,
                        data5 = data5,
                        resPackage = resPackage,
                        dataId = dataId,
                        isPrimary = isPrimary,
                    )
                if (method != null) {
                    // For Phone methods, create both Phone and SMS methods for each phone number
                    if (method is ContactMethod.Phone) {
                        // Check if we already have a Phone method for this specific phone number
                        val hasPhoneForThisNumber =
                            contact.contactMethods.any {
                                it is ContactMethod.Phone && it.data == data1
                            }

                        if (!hasPhoneForThisNumber) {
                            contact.contactMethods.add(method)
                            // Also add SMS method for the same phone number
                            val smsMethod = ContactMethod.Sms(messageLabel, data1, dataId, isPrimary)
                            contact.contactMethods.add(smsMethod)
                            // Add Google Meet method if Meet is available
                            if (isGoogleMeetInstalled) {
                                val meetMethod =
                                    ContactMethod.GoogleMeet(
                                        displayLabel = context.getString(R.string.contact_method_google_meet_label),
                                        data = data1,
                                        dataId = dataId,
                                        isPrimary = isPrimary,
                                    )
                                contact.contactMethods.add(meetMethod)
                            }
                        }
                    } else {
                        contact.contactMethods.add(method)
                    }
                }
            }
        }
    }

    private fun hydrateContactDetails(
        contacts: LinkedHashMap<Long, MutableContact>,
        cancellationSignal: CancellationSignal? = null,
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
                contact.photoUri = cached.photoUri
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
        fetchPhotoUris(missingContacts, cancellationSignal)
        fetchContactMethods(missingContacts, cancellationSignal)

        // Results read before a provider change finished must not repopulate the cleared cache.
        if (ContactsChangeTracker.currentGeneration() != generation) return
        missingContacts.forEach { (contactId, contact) ->
            hydratedContactDetailsCache[contactId] =
                CachedContactDetails(
                    photoUri = contact.photoUri,
                    contactMethods = contact.contactMethods.toList(),
                )
        }
    }

    private fun buildInClause(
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

    private data class MutableContact(
        val contactId: Long,
        val lookupKey: String,
        val displayName: String,
        val numbers: MutableList<String>,
        val phoneNumberLabels: MutableMap<String, String> = mutableMapOf(),
        var photoUri: String? = null,
        val contactMethods: MutableList<ContactMethod> = mutableListOf(),
    ) {
        fun toContactInfo(): ContactInfo {
            // Linked contacts from different accounts can each carry the same email address.
            val seenEmails = mutableSetOf<String>()
            val uniqueMethods =
                contactMethods.filter { method ->
                    method !is ContactMethod.Email || seenEmails.add(method.data.trim().lowercase())
                }
            // Email comes last; sortedBy is stable, so each group keeps its original order.
            val reorderedMethods = uniqueMethods.sortedBy { if (it is ContactMethod.Email) 1 else 0 }

            return ContactInfo(
                contactId = contactId,
                lookupKey = lookupKey,
                displayName = displayName,
                phoneNumbers = numbers,
                phoneNumberLabels = phoneNumberLabels.toMap(),
                photoUri = photoUri,
                contactMethods = reorderedMethods,
            )
        }

        fun toMinimalContactInfo(): ContactInfo =
            ContactInfo(
                contactId = contactId,
                lookupKey = lookupKey,
                displayName = displayName,
                phoneNumbers = numbers.toList(),
                phoneNumberLabels = phoneNumberLabels.toMap(),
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
    ) {
        companion object {
            fun fromCursor(cursor: Cursor): PhoneColumnIndices =
                PhoneColumnIndices(
                    idIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.CONTACT_ID),
                    lookupIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LOOKUP_KEY),
                    nameIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME_PRIMARY),
                    numberIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.NUMBER),
                    typeIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.TYPE),
                    labelIndex = cursor.getColumnIndexOrThrow(ContactsContract.CommonDataKinds.Phone.LABEL),
                )
        }
    }
}
