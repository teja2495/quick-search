package com.tk.quicksearch.search.pm

import java.nio.ByteBuffer
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject

/**
 * The encrypted vault as Toolkit hands it over: the header's length (Int), the header (JSON with the
 * key derivation from PM's `vault.json`), then PM's SQLCipher database.
 *
 * Decrypts into memory only, with the platform's own crypto. Same format handling as the macOS app's
 * `PMVaultFile`.
 */
internal class PMVaultFile private constructor(
    val sha256: String,
    private val iterations: Int,
    private val file: ByteArray,
    private val start: Int,
) {
    private val size = file.size - start

    /** How an SQLCipher version lays out a page: encrypted content, then IV + HMAC. */
    private enum class PageFormat(
        val pageSize: Int,
        val reservedSize: Int,
        val macSize: Int,
        val macAlgorithm: String,
    ) {
        VERSION_4(pageSize = 4096, reservedSize = 80, macSize = 64, macAlgorithm = "HmacSHA512"),
        VERSION_3(pageSize = 1024, reservedSize = 48, macSize = 20, macAlgorithm = "HmacSHA1"),
    }

    /** The database key, as PM derives it from the master password. Slow; the caller wipes the result. */
    fun deriveKey(password: ByteArray): ByteArray {
        if (password.isEmpty()) throw PMException(PMError.WRONG_PASSWORD)
        val salt = file.copyOfRange(start, start + SALT_SIZE)
        // PM derives 64 bytes; SQLCipher takes the first 32 as its raw key.
        val derived = pbkdf2("HmacSHA512", password, salt, iterations, length = 64)
        return derived.copyOf(KEY_SIZE).also { derived.fill(0) }
    }

    /** Runs [body] on the decrypted database and wipes it. Throws `WRONG_PASSWORD` when [key] doesn't open it. */
    fun <T> read(key: ByteArray, body: (PMDatabase) -> T): T {
        val image =
            PageFormat.entries.firstNotNullOfOrNull { decrypt(key, it) }
                ?: throw PMException(PMError.WRONG_PASSWORD)
        try {
            return body(PMDatabase(SqliteImage(image)))
        } catch (error: SqliteImage.FormatException) {
            throw PMException(PMError.UNSUPPORTED_VAULT)
        } finally {
            image.fill(0)
        }
    }

    /** Null when the first page fails authentication (another format, or the wrong key). */
    private fun decrypt(key: ByteArray, format: PageFormat): ByteArray? {
        val pageCount = size / format.pageSize
        if (pageCount == 0 || size % format.pageSize != 0) return null
        val macSalt = ByteArray(SALT_SIZE) { (file[start + it].toInt() xor 0x3a).toByte() }
        val macKey = pbkdf2(format.macAlgorithm, key, macSalt, iterations = 2, length = KEY_SIZE)
        val mac = Mac.getInstance(format.macAlgorithm).apply { init(SecretKeySpec(macKey, format.macAlgorithm)) }
        macKey.fill(0)
        val cipher = Cipher.getInstance("AES/CBC/NoPadding")
        val cipherKey = SecretKeySpec(key, "AES")
        val image = ByteArray(pageCount * format.pageSize)
        for (index in 0 until pageCount) {
            val page = index * format.pageSize
            // The first page starts with the salt, in place of SQLite's header string.
            val content = page + if (index == 0) SALT_SIZE else 0
            val iv = page + format.pageSize - format.reservedSize
            mac.update(file, start + content, iv + IV_SIZE - content)
            mac.update(ByteBuffer.allocate(4).order(java.nio.ByteOrder.LITTLE_ENDIAN).putInt(index + 1).array())
            val storedMac = file.copyOfRange(start + iv + IV_SIZE, start + iv + IV_SIZE + format.macSize)
            if (!MessageDigest.isEqual(mac.doFinal(), storedMac)) {
                image.fill(0)
                if (index == 0) return null
                throw PMException(PMError.VAULT_UNREADABLE)
            }
            cipher.init(Cipher.DECRYPT_MODE, cipherKey, IvParameterSpec(file, start + iv, IV_SIZE))
            cipher.doFinal(file, start + content, iv - content, image, content)
        }
        SQLITE_HEADER.copyInto(image)
        return image
    }

    companion object {
        private const val SALT_SIZE = 16
        private const val KEY_SIZE = 32
        private const val IV_SIZE = 16
        const val MAX_FILE_BYTES = 64 * 1024 * 1024 + 16 * 1024 + 4
        private const val MAX_HEADER_BYTES = 16 * 1024
        private val SQLITE_HEADER = "SQLite format 3\u0000".toByteArray(Charsets.US_ASCII)

        fun parse(file: ByteArray): PMVaultFile {
            val (header, start) =
                runCatching {
                    val headerSize = ByteBuffer.wrap(file).int
                    require(file.size <= MAX_FILE_BYTES && headerSize in 1..MAX_HEADER_BYTES)
                    val payloadSize = file.size - Int.SIZE_BYTES - headerSize
                    require(payloadSize in 1024..(64 * 1024 * 1024) && payloadSize % 1024 == 0)
                    JSONObject(String(file, Int.SIZE_BYTES, headerSize, Charsets.UTF_8)) to Int.SIZE_BYTES + headerSize
                }.getOrElse { throw PMException(PMError.VAULT_UNREADABLE) }
            val sha256 = header.optString("sha256")
            val digest = MessageDigest.getInstance("SHA-256").apply { update(file, start, file.size - start) }.digest()
            if (file.size - start <= SALT_SIZE || digest.joinToString("") { "%02x".format(it) } != sha256) {
                throw PMException(PMError.VAULT_UNREADABLE)
            }
            if (header.opt("have_keyfile") != 0) throw PMException(PMError.KEYFILE_UNSUPPORTED)
            val iterations = header.opt("kdf_iter") as? Int ?: throw PMException(PMError.UNSUPPORTED_VAULT)
            if (header.optString("kdf_algo") != "pbkdf2" ||
                header.optString("encryption_algo") != "aes-256-cbc" ||
                iterations !in 1..2_000_000
            ) {
                throw PMException(PMError.UNSUPPORTED_VAULT)
            }
            return PMVaultFile(sha256, iterations, file, start)
        }

        /** RFC 8018. Written out because the platform's takes characters, and SQLCipher's MAC key needs raw bytes. */
        internal fun pbkdf2(
            algorithm: String,
            password: ByteArray,
            salt: ByteArray,
            iterations: Int,
            length: Int,
        ): ByteArray {
            val mac = Mac.getInstance(algorithm).apply { init(SecretKeySpec(password, algorithm)) }
            val result = ByteArray(length)
            val block = ByteArray(mac.macLength)
            val sum = ByteArray(mac.macLength)
            var offset = 0
            var blockNumber = 1
            while (offset < length) {
                mac.update(salt)
                mac.update(ByteBuffer.allocate(4).putInt(blockNumber++).array())
                mac.doFinal(block, 0)
                block.copyInto(sum)
                repeat(iterations - 1) {
                    mac.update(block)
                    mac.doFinal(block, 0)
                    for (i in sum.indices) sum[i] = (sum[i].toInt() xor block[i].toInt()).toByte()
                }
                val count = minOf(sum.size, length - offset)
                sum.copyInto(result, offset, 0, count)
                offset += count
            }
            block.fill(0)
            sum.fill(0)
            return result
        }
    }
}
