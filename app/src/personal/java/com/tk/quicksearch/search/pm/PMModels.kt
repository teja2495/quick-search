package com.tk.quicksearch.search.pm

import android.content.Context
import androidx.annotation.StringRes
import com.tk.quicksearch.R
import java.net.URI
import java.util.Locale

/** Only these properties may enter the saved search index. */
data class PMItem(
    val id: String,
    val title: String,
    val host: String?,
) {
    companion object {
        fun normalizedHost(raw: String): String? {
            val trimmed = raw.trim()
            val link = if ("://" in trimmed) trimmed else "https://$trimmed"
            // A stored address can be anything; one that doesn't parse just isn't searchable.
            val uri = runCatching { URI(link) }.getOrNull() ?: return null
            if (uri.scheme?.lowercase(Locale.ROOT) !in setOf("http", "https")) return null
            return uri.host?.lowercase(Locale.ROOT)?.removePrefix("www.")?.takeIf { it.isNotEmpty() }
        }
    }
}

/** One non-empty field of an item. [value] is null for a masked field until it is revealed. */
internal class PMField(
    /** PM's field ID, unique within the item; [NOTE_ID] for the item's note. */
    val id: Long,
    val label: String,
    val kind: Kind,
    /** A password, or another field PM hides (a PIN, a card's CVC). */
    val isMasked: Boolean,
    val value: String?,
) {
    enum class Kind(val pmType: String?, @get:StringRes val nameRes: Int) {
        USERNAME("username", R.string.pm_field_username),
        EMAIL("email", R.string.pm_field_email),
        PASSWORD("password", R.string.pm_field_password),
        ONE_TIME_CODE("totp", R.string.pm_field_one_time_code),
        NOTE(null, R.string.pm_field_note),
        PHONE("phone", R.string.pm_field_phone),
        DATE("date", R.string.pm_field_date),
        PIN("pin", R.string.pm_field_pin),
        CARDHOLDER("ccname", R.string.pm_field_cardholder),
        CARD_TYPE("cctype", R.string.pm_field_card_type),
        CARD_NUMBER("ccnumber", R.string.pm_field_card_number),
        CARD_CVC("cccvc", R.string.pm_field_card_cvc),
        CARD_PIN("ccpin", R.string.pm_field_pin),
        CARD_VALID_FROM("ccvalidfrom", R.string.pm_field_card_valid_from),
        CARD_EXPIRY("ccexpiry", R.string.pm_field_card_expiry),
        CARD_BANK("ccbankname", R.string.pm_field_card_bank),
        CARD_TRANSACTION_PASSWORD("cctxnpassword", R.string.pm_field_card_transaction_password),
        OTHER(null, R.string.pm_field_other),
        ;

        /** PM encrypts these once more with the item's own key. */
        val isEncrypted: Boolean get() = this == PASSWORD || this == CARD_TRANSACTION_PASSWORD

        companion object {
            fun of(type: String): Kind = entries.firstOrNull { it.pmType == type.lowercase(Locale.ROOT) } ?: OTHER
        }
    }

    companion object {
        const val NOTE_ID = -1L

        /** A card number without spaces or dashes; null when it has anything else in it. */
        fun cardDigits(value: String): String? =
            value.filterNot { it.isWhitespace() || it == '-' }.takeIf { it.isNotEmpty() && it.all(Char::isDigit) }

        /** [value] as shown: a card number in groups of four digits. */
        fun displayValue(kind: Kind, value: String): String =
            if (kind == Kind.CARD_NUMBER) cardDigits(value)?.chunked(4)?.joinToString(" ") ?: value else value

        /** [value] as copied. */
        fun copyValue(kind: Kind, value: String): String? =
            when (kind) {
                Kind.ONE_TIME_CODE -> OneTimeCode.parse(value)?.codeAt(System.currentTimeMillis() / 1000)
                Kind.CARD_NUMBER -> cardDigits(value) ?: value
                else -> value
            }
    }
}

internal class PMException(val error: PMError) : Exception(error.name)

internal enum class PMError(@get:StringRes val messageRes: Int) {
    VAULT_MISSING(R.string.pm_error_vault_missing),
    VAULT_UNREADABLE(R.string.pm_error_vault_unreadable),
    UNSUPPORTED_VAULT(R.string.pm_error_unsupported),
    KEYFILE_UNSUPPORTED(R.string.pm_error_keyfile),
    WRONG_PASSWORD(R.string.pm_error_wrong_password),
    BIOMETRICS_UNAVAILABLE(R.string.pm_error_biometrics),

    /** The saved key no longer opens the vault, or the phone's fingerprints changed. */
    RECONNECT_NEEDED(R.string.pm_error_reconnect),
    ITEM_MISSING(R.string.pm_error_item_missing),
    COPY_FAILED(R.string.pm_error_copy),
    BACKUP_UNREADABLE(R.string.pm_error_backup),
    IMPORT_FAILED(R.string.pm_error_import),
    ;

    fun message(context: Context): String = context.getString(messageRes, PMService.displayName(context))
}
