package com.tk.quicksearch.search.pm

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** The databases in `resources/pm` are synthetic. The tests encrypt them the way SQLCipher does. */
class PMVaultTest {
    private val itemId = "00112233-4455-6677-8899-aabbccddeeff"
    private val password = "correct hörse".toByteArray()

    @Test
    fun readsEveryLayoutPMMayUse() {
        for ((name, pageSize) in listOf("rowid" to 4096, "without_rowid" to 4096, "version3" to 1024)) {
            val vault = PMVaultFile.parse(packaged(encrypt(database(name), pageSize)))
            val key = vault.deriveKey(password)

            val index = vault.read(key) { it.index() }
            assertEquals(name, 401, index.size)
            assertEquals(PMItem(itemId, "Example", "example.org"), index.first { it.id == itemId })
            assertEquals("site400.example", index.first { it.id == "filler-400" }.host)

            val fields = vault.read(key) { it.fields(itemId) }
            assertEquals(name, listOf(1L, 12L, 5L, 6L, 8L, PMField.NOTE_ID), fields.map { it.id })
            assertEquals(listOf(5L, 8L), fields.filter { it.isMasked }.map { it.id })
            assertTrue(fields.all { it.isMasked == (it.value == null) })
            assertEquals("n".repeat(20_000), fields.last().value)

            assertEquals("synthetic pässword", vault.read(key) { it.value(itemId, 5) })
            assertEquals("1234", vault.read(key) { it.value(itemId, 8) })
        }
    }

    @Test
    fun refusesAWrongPasswordATamperedFileAndOtherVaults() {
        val encrypted = encrypt(database("rowid"), 4096)
        val vault = PMVaultFile.parse(packaged(encrypted))
        assertError(PMError.WRONG_PASSWORD) { vault.read(vault.deriveKey("wrong".toByteArray())) { } }
        assertError(PMError.WRONG_PASSWORD) { vault.deriveKey(ByteArray(0)) }

        val tampered = encrypted.copyOf().also { it[4096 * 2 + 10] = (it[4096 * 2 + 10] + 1).toByte() }
        val tamperedVault = PMVaultFile.parse(packaged(tampered))
        assertError(PMError.VAULT_UNREADABLE) { tamperedVault.read(tamperedVault.deriveKey(password)) { } }

        assertError(PMError.VAULT_UNREADABLE) { PMVaultFile.parse(packaged(encrypted).dropLast(1).toByteArray()) }
        assertError(PMError.VAULT_UNREADABLE) { PMVaultFile.parse(ByteArray(3)) }
        assertError(PMError.KEYFILE_UNSUPPORTED) { PMVaultFile.parse(packaged(encrypted) { put("have_keyfile", 1) }) }
        assertError(PMError.UNSUPPORTED_VAULT) { PMVaultFile.parse(packaged(encrypted) { put("kdf_algo", "argon2") }) }
    }

    @Test
    fun opensAVaultFromABackupFile() {
        val encrypted = encrypt(database("rowid"), 4096)
        val info = JSONObject().put("encryption_algo", "aes-256-cbc").put("kdf_algo", "pbkdf2").put("kdf_iter", ITERATIONS)
            .put("have_keyfile", 0).put("vault_name", "Vault é").toString().toByteArray()
        val entries =
            listOf(
                "primary/one.attachment" to ByteArray(50),
                PMBackupFile.DATABASE_ENTRY to encrypted,
                PMBackupFile.INFO_ENTRY to info,
                "backup.info" to "[]".toByteArray(),
            )
        val repacked = PMBackupFile.repack(zip(entries).inputStream())
        val vault = PMVaultFile.parse(repacked)
        assertEquals(401, vault.read(vault.deriveKey(password)) { it.index() }.size)
        assertError(PMError.WRONG_PASSWORD) { vault.read(vault.deriveKey("wrong".toByteArray())) { } }
        assertTrue("vault_name" !in String(repacked, 4, 300, Charsets.ISO_8859_1))

        fun refuses(file: ByteArray) =
            assertError(PMError.BACKUP_UNREADABLE) { PMBackupFile.repack(file.inputStream()) }
        refuses("not a zip".toByteArray())
        refuses(ByteArray(0))
        refuses(zip(entries.filter { it.first != PMBackupFile.DATABASE_ENTRY }))
        refuses(zip(entries.filter { it.first != PMBackupFile.INFO_ENTRY }))
        refuses(zip(entries.map { (name, data) -> name to if (name == PMBackupFile.INFO_ENTRY) "[".toByteArray() else data }))
        refuses(zip(entries).copyOf(encrypted.size / 2))
        refuses(zip(entries).also { it[encrypted.size / 2] = (it[encrypted.size / 2] + 1).toByte() })
    }

    @Test
    fun boundsMetadataAndRejectsIncompletePages() {
        val bytes = database("rowid")
        assertError(PMError.UNSUPPORTED_VAULT) { PMVaultFile.parse(packaged(bytes) { put("kdf_iter", 2_000_001) }) }
        assertError(PMError.UNSUPPORTED_VAULT) { PMVaultFile.parse(packaged(bytes) { put("kdf_iter", 4294967297L) }) }
        assertError(PMError.VAULT_UNREADABLE) { PMVaultFile.parse(packaged(bytes + 1)) }
        assertThrows(SqliteImage.FormatException::class.java) { SqliteImage(bytes + 1) }
        val bad = bytes.copyOf()
        bad[103] = 127
        assertThrows(SqliteImage.FormatException::class.java) { SqliteImage(bad).table("item") }
    }

    @Test
    fun leavesOutItemsThatAreNotActive() {
        val database = PMDatabase(SqliteImage(database("rowid")))
        assertTrue(database.index().none { it.title == "Archived" || it.title == "Trashed" })
        assertError(PMError.ITEM_MISSING) { database.fields("b") }
        assertError(PMError.ITEM_MISSING) { database.value("b", 1) }
        assertError(PMError.ITEM_MISSING) { database.value(itemId, 4001) }
    }

    @Test
    fun malformedDatabasesFailCleanly() {
        val source = database("version3")
        val random = java.util.Random(1)
        repeat(300) {
            val broken = source.copyOf()
            repeat(40) { broken[16 + random.nextInt(broken.size - 16)] = random.nextInt(256).toByte() }
            try {
                PMDatabase(SqliteImage(broken)).index()
            } catch (_: SqliteImage.FormatException) {
                // Expected for most of them.
            }
        }
    }

    @Test
    fun matchesKnownKeyDerivationAndCodes() {
        val key = PMVaultFile.pbkdf2("HmacSHA1", "password".toByteArray(), "salt".toByteArray(), 4096, 20)
        assertEquals("4b007901b765489abead49d926f721d065a429c1", key.joinToString("") { "%02x".format(it) })

        val secret = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ"
        assertEquals("94287082", OneTimeCode.parse("otpauth://totp/x?secret=$secret&digits=8")!!.codeAt(59))
        assertEquals("287082", OneTimeCode.parse(secret)!!.codeAt(59))
        assertNull(OneTimeCode.parse("not a secret!"))
    }

    @Test
    fun normalizesHostsAndCardNumbers() {
        assertEquals("example.org", PMItem.normalizedHost("www.Example.org/private?key=x"))
        assertNull(PMItem.normalizedHost("file:///private"))
        assertNull(PMItem.normalizedHost("not a url"))
        assertEquals("4111 1111 1111 1111", PMField.displayValue(PMField.Kind.CARD_NUMBER, "4111-1111 1111 1111"))
        assertEquals("4111111111111111", PMField.copyValue(PMField.Kind.CARD_NUMBER, "4111-1111 1111 1111"))
    }

    private fun assertError(expected: PMError, body: () -> Unit) {
        assertEquals(expected, assertThrows(PMException::class.java) { body() }.error)
    }

    private fun zip(entries: List<Pair<String, ByteArray>>): ByteArray {
        val output = java.io.ByteArrayOutputStream()
        java.util.zip.ZipOutputStream(output).use { zip ->
            for ((name, data) in entries) {
                zip.putNextEntry(java.util.zip.ZipEntry(name))
                zip.write(data)
            }
        }
        return output.toByteArray()
    }

    private fun database(name: String): ByteArray =
        javaClass.getResourceAsStream("/pm/$name.db")!!.use { it.readBytes() }

    private fun packaged(vault: ByteArray, change: JSONObject.() -> Unit = {}): ByteArray {
        val header =
            JSONObject()
                .put("sha256", MessageDigest.getInstance("SHA-256").digest(vault).joinToString("") { "%02x".format(it) })
                .put("encryption_algo", "aes-256-cbc")
                .put("kdf_algo", "pbkdf2")
                .put("kdf_iter", ITERATIONS)
                .put("have_keyfile", 0)
                .apply(change)
                .toString()
                .toByteArray()
        return ByteBuffer.allocate(4).putInt(header.size).array() + header + vault
    }

    private fun encrypt(plain: ByteArray, pageSize: Int): ByteArray {
        val (algorithm, macSize, reserved) =
            if (pageSize == 4096) Triple("HmacSHA512", 64, 80) else Triple("HmacSHA1", 20, 48)
        val salt = ByteArray(16) { (it * 7).toByte() }
        val key = PMVaultFile.pbkdf2("HmacSHA512", password, salt, ITERATIONS, 64).copyOf(32)
        val macSalt = ByteArray(16) { (salt[it].toInt() xor 0x3a).toByte() }
        val macKey = PMVaultFile.pbkdf2(algorithm, key, macSalt, 2, 32)
        val file = ByteArray(plain.size)
        salt.copyInto(file)
        for (index in 0 until plain.size / pageSize) {
            val content = index * pageSize + if (index == 0) 16 else 0
            val end = (index + 1) * pageSize - reserved
            val iv = ByteArray(16) { (index + it).toByte() }
            val cipher = Cipher.getInstance("AES/CBC/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
            cipher.doFinal(plain, content, end - content, file, content)
            iv.copyInto(file, end)
            val mac = Mac.getInstance(algorithm).apply { init(SecretKeySpec(macKey, algorithm)) }
            mac.update(file, content, end + 16 - content)
            mac.update(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(index + 1).array())
            mac.doFinal().copyInto(file, end + 16, 0, macSize)
        }
        return file
    }

    private companion object {
        const val ITERATIONS = 100
    }
}
