package com.tk.quicksearch.search.pm

import java.net.URLDecoder
import java.nio.ByteBuffer
import java.util.Locale
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Time-based one-time codes (RFC 6238) from a bare Base32 secret or an `otpauth://` link. */
internal class OneTimeCode private constructor(
    private val secret: ByteArray,
    private val period: Int,
    private val digits: Int,
    private val algorithm: String,
) {
    fun codeAt(seconds: Long): String {
        val mac = Mac.getInstance(algorithm).apply { init(SecretKeySpec(secret, algorithm)) }
        val hash = mac.doFinal(ByteBuffer.allocate(8).putLong(seconds / period).array())
        val offset = hash.last().toInt() and 0x0f
        val number = ByteBuffer.wrap(hash, offset, 4).int and 0x7fffffff
        var modulus = 1L
        repeat(digits) { modulus *= 10 }
        return (number % modulus).toString().padStart(digits, '0')
    }

    fun secondsRemaining(seconds: Long): Int = period - (seconds % period).toInt()

    companion object {
        private val ALGORITHMS = setOf("SHA1", "SHA256", "SHA512")
        private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

        fun parse(value: String): OneTimeCode? {
            val trimmed = value.trim()
            val parameters =
                if (trimmed.startsWith("otpauth://", ignoreCase = true)) {
                    trimmed.substringAfter('?', "").split('&').associate {
                        it.substringBefore('=').lowercase(Locale.ROOT) to
                            runCatching { URLDecoder.decode(it.substringAfter('=', ""), "UTF-8") }.getOrDefault("")
                    }
                } else {
                    mapOf("secret" to trimmed)
                }
            val secret = parameters["secret"]?.let(::base32)?.takeIf { it.isNotEmpty() } ?: return null
            val period = parameters["period"]?.toIntOrNull() ?: 30
            val digits = parameters["digits"]?.toIntOrNull() ?: 6
            val algorithm = parameters["algorithm"]?.uppercase(Locale.ROOT) ?: "SHA1"
            if (period <= 0 || digits !in 4..9 || algorithm !in ALGORITHMS) return null
            return OneTimeCode(secret, period, digits, "Hmac$algorithm")
        }

        private fun base32(text: String): ByteArray? {
            val bytes = ArrayList<Byte>()
            var buffer = 0
            var bits = 0
            for (character in text.uppercase(Locale.ROOT)) {
                if (character in " -=") continue
                val value = ALPHABET.indexOf(character)
                if (value < 0) return null
                buffer = (buffer shl 5 or value) and 0xfff
                bits += 5
                if (bits >= 8) {
                    bits -= 8
                    bytes += (buffer shr bits).toByte()
                }
            }
            return bytes.toByteArray()
        }
    }
}
