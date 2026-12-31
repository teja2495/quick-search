package com.tk.quicksearch.search.voiceAssistant

import com.tk.quicksearch.search.models.ContactInfo

/** Finds who a spoken name means. */
internal object VoiceContacts {
    private const val MIN_PHONE_DIGITS = 3
    private val phoneNumber = Regex("""[+\d][\d\s().\-*#]*""")

    fun isPhoneNumber(spoken: String): Boolean =
        phoneNumber.matches(spoken.trim()) && spoken.count(Char::isDigit) >= MIN_PHONE_DIGITS

    /** The contacts with a number that [spoken] names. A full name or nickname wins over a part of one. */
    fun named(
        spoken: String,
        contacts: List<ContactInfo>,
        nicknameOf: (ContactInfo) -> String?,
    ): List<ContactInfo> = closest(spoken, contacts.filter { it.phoneNumbers.isNotEmpty() }, nicknameOf)

    /** Like [named], also for contacts without a number. */
    fun closest(
        spoken: String,
        contacts: List<ContactInfo>,
        nicknameOf: (ContactInfo) -> String? = { null },
    ): List<ContactInfo> {
        val people = contacts.distinctBy { it.contactId }
        val exact = people.filter { contact -> contact.names(nicknameOf).any { VoiceMatching.isExact(spoken, it) } }
        return exact.ifEmpty {
            people.filter { contact -> contact.names(nicknameOf).any { VoiceMatching.isNamed(spoken, it) } }
        }
    }

    private fun ContactInfo.names(nicknameOf: (ContactInfo) -> String?) = listOfNotNull(displayName, nicknameOf(this))
}
