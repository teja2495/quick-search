package com.tk.quicksearch.search.data.preferences

import android.content.Context
import android.content.SharedPreferences
import com.tk.quicksearch.search.contacts.models.ContactCardAction
import java.util.concurrent.ConcurrentHashMap

/**
 * Preferences for contact-related settings such as pinned/excluded contacts and phone number
 * preferences.
 */
class ContactPreferences(
    context: Context,
) : BasePreferences(context) {
    // ============================================================================
    // Contact Preferences
    // ============================================================================

    fun getPinnedContactIds(): Set<Long> = getPinnedLongItems(BasePreferences.KEY_PINNED_CONTACT_IDS)

    fun getPinnedContactOrder(): List<Long> =
        getStringListPref(BasePreferences.KEY_PINNED_CONTACT_ORDER).mapNotNull { it.toLongOrNull() }

    fun setPinnedContactOrder(order: List<Long>): List<Long> =
        order.distinct().also {
            setStringListPref(BasePreferences.KEY_PINNED_CONTACT_ORDER, it.map(Long::toString))
        }

    fun getExcludedContactIds(): Set<Long> = getExcludedLongItems(BasePreferences.KEY_EXCLUDED_CONTACT_IDS)

    fun pinContact(contactId: Long): Set<Long> =
        pinLongItem(BasePreferences.KEY_PINNED_CONTACT_IDS, contactId).also {
            if (contactId !in getPinnedContactOrder()) {
                setPinnedContactOrder(getPinnedContactOrder() + contactId)
            }
        }

    fun unpinContact(contactId: Long): Set<Long> =
        unpinLongItem(BasePreferences.KEY_PINNED_CONTACT_IDS, contactId).also {
            setPinnedContactOrder(getPinnedContactOrder().filterNot { it == contactId })
        }

    fun excludeContact(contactId: Long): Set<Long> = excludeLongItem(BasePreferences.KEY_EXCLUDED_CONTACT_IDS, contactId)

    fun removeExcludedContact(contactId: Long): Set<Long> = removeExcludedLongItem(BasePreferences.KEY_EXCLUDED_CONTACT_IDS, contactId)

    fun clearAllExcludedContacts(): Set<Long> = clearAllExcludedLongItems(BasePreferences.KEY_EXCLUDED_CONTACT_IDS)

    fun getPreferredPhoneNumber(contactId: Long): String? = prefs.getString("${BasePreferences.KEY_PREFERRED_PHONE_PREFIX}$contactId", null)

    fun setPreferredPhoneNumber(
        contactId: Long,
        phoneNumber: String,
    ) {
        prefs
            .edit()
            .putString("${BasePreferences.KEY_PREFERRED_PHONE_PREFIX}$contactId", phoneNumber)
            .apply()
    }

    fun getLastShownPhoneNumber(contactId: Long): String? =
        prefs.getString("${BasePreferences.KEY_LAST_SHOWN_PHONE_PREFIX}$contactId", null)

    fun setLastShownPhoneNumber(
        contactId: Long,
        phoneNumber: String,
    ) {
        prefs
            .edit()
            .putString("${BasePreferences.KEY_LAST_SHOWN_PHONE_PREFIX}$contactId", phoneNumber)
            .apply()
    }

    fun isDirectDialEnabled(): Boolean = getBooleanPref(BasePreferences.KEY_DIRECT_DIAL_ENABLED, false)

    fun setDirectDialEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_DIRECT_DIAL_ENABLED, enabled)
    }

    fun hasSeenDirectDialChoice(): Boolean = getBooleanPref(BasePreferences.KEY_DIRECT_DIAL_CHOICE_SHOWN, false)

    fun setHasSeenDirectDialChoice(seen: Boolean) {
        setBooleanPref(BasePreferences.KEY_DIRECT_DIAL_CHOICE_SHOWN, seen)
    }

    fun isDirectDialManuallyDisabled(): Boolean = getBooleanPref(BasePreferences.KEY_DIRECT_DIAL_MANUALLY_DISABLED, false)

    fun setDirectDialManuallyDisabled(disabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_DIRECT_DIAL_MANUALLY_DISABLED, disabled)
    }

    fun isNumberSearchEnabled(): Boolean = getBooleanPref(BasePreferences.KEY_NUMBER_SEARCH_ENABLED, false)

    fun setNumberSearchEnabled(enabled: Boolean) {
        setBooleanPref(BasePreferences.KEY_NUMBER_SEARCH_ENABLED, enabled)
    }

    // ============================================================================
    // Custom Contact Card Actions
    // ============================================================================

    fun getPrimaryContactCardAction(contactId: Long): ContactCardAction? {
        ensureActionCache(prefs)
        val cached = primaryActionCache[contactId]
        if (cached != null) return cached.action
        val parsed =
            prefs
                .getString("${BasePreferences.KEY_CONTACT_PRIMARY_ACTION_PREFIX}$contactId", null)
                ?.let(ContactCardAction::fromSerializedString)
        primaryActionCache[contactId] = if (parsed != null) CachedAction(parsed) else EMPTY_ACTION
        return parsed
    }

    fun setPrimaryContactCardAction(
        contactId: Long,
        action: ContactCardAction,
    ) {
        ensureActionCache(prefs)
        primaryActionCache[contactId] = CachedAction(action)
        prefs
            .edit()
            .putString(
                "${BasePreferences.KEY_CONTACT_PRIMARY_ACTION_PREFIX}$contactId",
                action.toSerializedString(),
            ).apply()
    }

    fun getSecondaryContactCardAction(contactId: Long): ContactCardAction? {
        ensureActionCache(prefs)
        val cached = secondaryActionCache[contactId]
        if (cached != null) return cached.action
        val parsed =
            prefs
                .getString("${BasePreferences.KEY_CONTACT_SECONDARY_ACTION_PREFIX}$contactId", null)
                ?.let(ContactCardAction::fromSerializedString)
        secondaryActionCache[contactId] = if (parsed != null) CachedAction(parsed) else EMPTY_ACTION
        return parsed
    }

    fun setSecondaryContactCardAction(
        contactId: Long,
        action: ContactCardAction,
    ) {
        ensureActionCache(prefs)
        secondaryActionCache[contactId] = CachedAction(action)
        prefs
            .edit()
            .putString(
                "${BasePreferences.KEY_CONTACT_SECONDARY_ACTION_PREFIX}$contactId",
                action.toSerializedString(),
            ).apply()
    }

    companion object {
        private class CachedAction(
            val action: ContactCardAction?,
        )

        private val EMPTY_ACTION = CachedAction(null)
        private val primaryActionCache = ConcurrentHashMap<Long, CachedAction>()
        private val secondaryActionCache = ConcurrentHashMap<Long, CachedAction>()

        @Volatile
        private var cachedPrefs: SharedPreferences? = null

        // Strong reference required because SharedPreferences holds listeners weakly.
        private val actionChangeListener =
            SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
                when {
                    key == null -> {
                        primaryActionCache.clear()
                        secondaryActionCache.clear()
                    }
                    key.startsWith(BasePreferences.KEY_CONTACT_PRIMARY_ACTION_PREFIX) -> {
                        key.removePrefix(BasePreferences.KEY_CONTACT_PRIMARY_ACTION_PREFIX)
                            .toLongOrNull()
                            ?.let(primaryActionCache::remove)
                            ?: primaryActionCache.clear()
                    }
                    key.startsWith(BasePreferences.KEY_CONTACT_SECONDARY_ACTION_PREFIX) -> {
                        key.removePrefix(BasePreferences.KEY_CONTACT_SECONDARY_ACTION_PREFIX)
                            .toLongOrNull()
                            ?.let(secondaryActionCache::remove)
                            ?: secondaryActionCache.clear()
                    }
                }
            }

        private fun ensureActionCache(prefs: SharedPreferences) {
            if (cachedPrefs === prefs) return
            synchronized(this) {
                if (cachedPrefs === prefs) return
                cachedPrefs?.unregisterOnSharedPreferenceChangeListener(actionChangeListener)
                primaryActionCache.clear()
                secondaryActionCache.clear()
                prefs.registerOnSharedPreferenceChangeListener(actionChangeListener)
                cachedPrefs = prefs
            }
        }
    }

}
