package com.tk.quicksearch.search.utils

import com.google.i18n.phonenumbers.NumberParseException
import com.google.i18n.phonenumbers.PhoneNumberUtil
import java.util.Locale

/**
 * Utility functions for phone number normalization and duplicate detection.
 */
object PhoneNumberUtils {
    private const val MIN_COUNTRY_CODE_LENGTH = 1
    private const val MAX_COUNTRY_CODE_LENGTH = 3
    private val phoneNumberUtil = PhoneNumberUtil.getInstance()

    /**
     * Extracts all digits from a phone number string.
     */
    fun extractDigits(phoneNumber: String): String = phoneNumber.filter { it.isDigit() }

    /**
     * Checks if a phone number has a country code prefix (starts with + followed by digits).
     */
    fun hasCountryCode(phoneNumber: String): Boolean {
        val trimmed = phoneNumber.trim()
        return trimmed.startsWith("+") && trimmed.length > 1 && trimmed[1].isDigit()
    }

    /**
     * Checks if two phone numbers represent the same number.
     * One may have a country code while the other doesn't.
     *
     * Examples:
     * - "+11234567890" and "1234567890" -> true (US number)
     * - "+911234567890" and "1234567890" -> true (India number)
     * - "1234567890" and "1234567890" -> true (exact match)
     */
    fun isSameNumber(
        number1: String,
        number2: String,
    ): Boolean {
        val digits1 = extractDigits(number1)
        val digits2 = extractDigits(number2)

        if (digits1 == digits2) return true

        val hasCountryCode1 = hasCountryCode(number1)
        val hasCountryCode2 = hasCountryCode(number2)

        // If both have or both don't have country codes, they're not the same
        if (hasCountryCode1 == hasCountryCode2) return false

        // One has country code, the other doesn't - try removing country code
        val numberWithCountryCode = if (hasCountryCode1) digits1 else digits2
        val numberWithoutCountryCode = if (hasCountryCode1) digits2 else digits1

        return tryRemoveCountryCode(numberWithCountryCode, numberWithoutCountryCode)
    }

    /**
     * Tries to match a number with country code to a number without country code
     * by removing 1-3 digits from the start of the number with country code.
     */
    private fun tryRemoveCountryCode(
        numberWithCountryCode: String,
        numberWithoutCountryCode: String,
    ): Boolean {
        for (countryCodeLength in MIN_COUNTRY_CODE_LENGTH..MAX_COUNTRY_CODE_LENGTH) {
            if (numberWithCountryCode.length > countryCodeLength) {
                val numberWithoutCode = numberWithCountryCode.substring(countryCodeLength)
                if (numberWithoutCode == numberWithoutCountryCode) {
                    return true
                }
            }
        }
        return false
    }

    /**
     * Validates if a phone number is valid (non-empty and contains digits).
     */
    fun isValidPhoneNumber(phoneNumber: String): Boolean {
        if (phoneNumber.isBlank()) return false
        val digits = extractDigits(phoneNumber)
        return digits.isNotEmpty() && digits.length >= 7 // Minimum reasonable phone number length
    }

    /**
     * Cleans a phone number by removing non-digit characters except the leading +.
     * Returns null if the cleaned number is invalid.
     */
    fun cleanPhoneNumber(phoneNumber: String): String? {
        if (phoneNumber.isBlank()) return null

        val trimmed = phoneNumber.trim()
        val hasPlus = trimmed.startsWith("+")

        val digits = extractDigits(trimmed)
        if (digits.isEmpty() || digits.length < 7) return null

        return if (hasPlus) "+$digits" else digits
    }

    /**
     * Returns [phoneNumber] with its country code (E.164, e.g. "+14155552671"), or null unless it is
     * a complete, valid number. Numbers without a leading + are read as local to [region], an
     * ISO 3166 country code. The first call loads metadata from disk; call off the main thread.
     */
    fun toInternationalNumber(
        phoneNumber: String,
        region: String?,
    ): String? =
        try {
            phoneNumberUtil
                .parse(phoneNumber, region)
                .takeIf(phoneNumberUtil::isValidNumber)
                ?.let { phoneNumberUtil.format(it, PhoneNumberUtil.PhoneNumberFormat.E164) }
        } catch (_: NumberParseException) {
            null
        }

    /**
     * Returns the digits of [phoneNumber] with its country code, as wa.me links need, or null when it
     * is too short to be a phone number. Accepts a WhatsApp JID ("15551234567@s.whatsapp.net"), which
     * already has the country code. Other numbers without a leading + are read as local to [region],
     * then as international; a number that is valid as neither keeps its own digits.
     */
    fun toWhatsAppDigits(
        phoneNumber: String,
        region: String?,
    ): String? {
        val cleanNumber = cleanPhoneNumber(phoneNumber.substringBefore('@')) ?: return null
        val digits = cleanNumber.removePrefix("+")
        if ('@' in phoneNumber) return digits
        val international =
            toInternationalNumber(phoneNumber, region) ?: toInternationalNumber("+$digits", region)
        return international?.removePrefix("+") ?: digits
    }

    /**
     * Formats a phone number for display in a user-friendly format.
     * Examples:
     * - "+1234567890" -> "+1 234 567 8900"
     * - "1234567890" -> "(123) 456-7890" (for US/Canada numbers)
     * - "12345678901" -> "1 234 567 8901" (for international numbers without +)
     */
    fun formatPhoneNumberForDisplay(phoneNumber: String): String {
        if (phoneNumber.isBlank()) return phoneNumber

        val trimmed = phoneNumber.trim()
        val digits = extractDigits(trimmed)
        if (digits.isEmpty()) return phoneNumber

        val region = Locale.getDefault().country
        val regionCode = if (region.isNullOrBlank()) "ZZ" else region
        val parseRegion = if (trimmed.startsWith("+")) "ZZ" else regionCode

        return try {
            val parsed = phoneNumberUtil.parse(trimmed, parseRegion)
            val format =
                if (trimmed.startsWith("+")) {
                    PhoneNumberUtil.PhoneNumberFormat.INTERNATIONAL
                } else {
                    PhoneNumberUtil.PhoneNumberFormat.NATIONAL
                }
            phoneNumberUtil.format(parsed, format)
        } catch (e: NumberParseException) {
            formatPhoneNumberFallback(trimmed, digits)
        }
    }

    private fun formatPhoneNumberFallback(
        phoneNumber: String,
        digits: String,
    ): String {
        if (phoneNumber.startsWith("+")) {
            return formatInternationalNumber("+$digits")
        }

        if (digits.length == 10) {
            return formatUSNumber(digits)
        }

        return formatInternationalNumber(digits)
    }

    /**
     * Formats an international phone number with spaces.
     * Example: "+1234567890" -> "+1 234 567 8900"
     */
    private fun formatInternationalNumber(number: String): String {
        val digits = extractDigits(number)
        val hasPlus = number.startsWith("+")

        if (digits.length <= 3) return number

        val formatted = StringBuilder()
        if (hasPlus) formatted.append("+")

        // Handle country code (1-3 digits)
        val countryCodeLength =
            when {
                digits.length >= 10 -> 1

                // Common for +1, +7, etc.
                digits.length >= 9 -> 2

                // For +91, +44, etc.
                else -> 3
            }

        formatted.append(digits.substring(0, countryCodeLength))
        formatted.append(" ")

        val remainingDigits = digits.substring(countryCodeLength)
        var index = 0

        while (index < remainingDigits.length) {
            val chunkSize = if (remainingDigits.length - index <= 4) 4 else 3
            if (index > 0) formatted.append(" ")
            formatted.append(remainingDigits.substring(index, (index + chunkSize).coerceAtMost(remainingDigits.length)))
            index += chunkSize
        }

        return formatted.toString()
    }

    /**
     * Formats a US/Canada phone number as (XXX) XXX-XXXX
     */
    private fun formatUSNumber(digits: String): String {
        if (digits.length != 10) return digits
        return "(${digits.substring(0, 3)}) ${digits.substring(3, 6)}-${digits.substring(6)}"
    }
}
