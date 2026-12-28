package com.tk.quicksearch.search.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PhoneNumberUtilsTest {
    @Test
    fun formattingDifferencesDoNotMakeNumbersDistinct() {
        assertTrue(PhoneNumberUtils.isSameNumber("(123) 456-7890", "123.456.7890"))
    }

    @Test
    fun countryCodeOnOnlyOneSideStillMatches() {
        assertTrue(PhoneNumberUtils.isSameNumber("+11234567890", "1234567890"))
        assertTrue(PhoneNumberUtils.isSameNumber("1234567890", "+91 12345 67890"))
        assertTrue(PhoneNumberUtils.isSameNumber("+358 1234567890", "1234567890"))
    }

    @Test
    fun differentNumbersDoNotMatch() {
        assertFalse(PhoneNumberUtils.isSameNumber("+11234567890", "+911234567890"))
        assertFalse(PhoneNumberUtils.isSameNumber("11234567890", "1234567890"))
        assertFalse(PhoneNumberUtils.isSameNumber("+11234567890", "9876543210"))
    }

    @Test
    fun internationalNumberAddsCountryCodeToCompleteLocalNumbers() {
        assertEquals("+14155552671", PhoneNumberUtils.toInternationalNumber("4155552671", "US"))
        assertEquals("+919876543210", PhoneNumberUtils.toInternationalNumber("9876543210", "IN"))
        assertEquals("+447911123456", PhoneNumberUtils.toInternationalNumber("07911123456", "GB"))
        assertEquals("+919876543210", PhoneNumberUtils.toInternationalNumber("+919876543210", "US"))
    }

    @Test
    fun internationalNumberRejectsIncompleteNumbers() {
        assertNull(PhoneNumberUtils.toInternationalNumber("415", "US"))
        assertNull(PhoneNumberUtils.toInternationalNumber("415555267", "US"))
        assertNull(PhoneNumberUtils.toInternationalNumber("5552671", "US"))
        assertNull(PhoneNumberUtils.toInternationalNumber("+91987654", "US"))
        assertNull(PhoneNumberUtils.toInternationalNumber("4155552671", null))
    }

    @Test
    fun whatsAppDigitsAddCountryCodeToLocalNumbers() {
        assertEquals("919876543210", PhoneNumberUtils.toWhatsAppDigits("98765 43210", "IN"))
        assertEquals("447911123456", PhoneNumberUtils.toWhatsAppDigits("07911 123456", "GB"))
        assertEquals("14155552671", PhoneNumberUtils.toWhatsAppDigits("(415) 555-2671", "US"))
    }

    @Test
    fun whatsAppDigitsKeepAnExistingCountryCode() {
        assertEquals("919876543210", PhoneNumberUtils.toWhatsAppDigits("+91 98765 43210", "US"))
        assertEquals("919876543210", PhoneNumberUtils.toWhatsAppDigits("919876543210", "IN"))
        assertEquals("919876543210", PhoneNumberUtils.toWhatsAppDigits("919876543210", "US"))
        assertEquals("447911123456", PhoneNumberUtils.toWhatsAppDigits("+44 (0)7911 123456", "US"))
    }

    @Test
    fun whatsAppDigitsNeverReinterpretAJid() {
        // Ten digits that would also be a valid US number.
        assertEquals("4155552671", PhoneNumberUtils.toWhatsAppDigits("4155552671@s.whatsapp.net", "US"))
    }

    @Test
    fun whatsAppDigitsFallBackToTheNumberAsSaved() {
        assertEquals("5552671", PhoneNumberUtils.toWhatsAppDigits("555-2671", "US"))
        assertNull(PhoneNumberUtils.toWhatsAppDigits("12-34", "US"))
    }

    @Test
    fun cleanKeepsLeadingPlusAndDropsFormatting() {
        assertEquals("+11234567890", PhoneNumberUtils.cleanPhoneNumber(" +1 (123) 456-7890 "))
        assertEquals("1234567890", PhoneNumberUtils.cleanPhoneNumber("123-456-7890"))
    }

    @Test
    fun numbersShorterThanSevenDigitsAreRejected() {
        assertNull(PhoneNumberUtils.cleanPhoneNumber("12-34-56"))
        assertNull(PhoneNumberUtils.cleanPhoneNumber("   "))
        assertFalse(PhoneNumberUtils.isValidPhoneNumber("123456"))
        assertTrue(PhoneNumberUtils.isValidPhoneNumber("123 4567"))
    }
}
