package com.fernwallet.data.backup

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Known answers first (so a wrong or changed primitive can't hide behind a round trip), then the bounds and
 * the tampering cases. `vectors.json` is produced by `generate_vectors.py`, which uses Python's hashlib and
 * `cryptography` and shares no code with the app.
 */
class BackupCryptoTest {
    private val vectors: JsonObject = Json.parseToJsonElement(
        BackupCryptoTest::class.java.getResource("/backup-crypto/vectors.json")!!.readText()
    ).jsonObject

    private fun String.unhex(): ByteArray = ByteArray(length / 2) { substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    private fun ByteArray.hex(): String = joinToString("") { "%02x".format(it) }

    private fun containers(): JsonArray = vectors["container"]!!.jsonArray

    private fun failureOf(block: () -> Unit): ImportFailure = shouldThrow<BackupImportException> { block() }.failure

    // region known answers

    @Test
    fun `PBKDF2-HMAC-SHA256 gives the published RFC 7914 and RFC 6070 style values`() {
        val expected = mapOf(
            "passwd/1" to "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc",
            "password/1" to "120fb6cffcf8b32c43e7225256c4f837a86548c92ccc35480805987cb70be17b",
            "password/2" to "ae4d0c95af6b46d32d0adff928f06dd02a303f8ef3c251dfd6e2d85a95474c43",
        )
        vectors["kdf"]!!.jsonArray.map { it.jsonObject }.forEach { v ->
            val password = v["password"]!!.jsonPrimitive.content
            val iterations = v["iterations"]!!.jsonPrimitive.int
            val key = BackupCrypto.deriveKey(
                password.toCharArray(),
                v["salt"]!!.jsonPrimitive.content.unhex(),
                iterations
            )
            // The committed value comes from an independent implementation; the published ones are checked too.
            key.hex() shouldBe v["key"]!!.jsonPrimitive.content
            expected["$password/$iterations"]?.let { key.hex() shouldBe it }
        }
    }

    @Test
    fun `AES-256-GCM matches NIST test case 16 (with additional data)`() {
        val key = "feffe9928665731c6d6a8f9467308308feffe9928665731c6d6a8f9467308308".unhex()
        val iv = "cafebabefacedbaddecaf888".unhex()
        val aad = "feedfacedeadbeeffeedfacedeadbeefabaddad2".unhex()
        val plain = (
            "d9313225f88406e5a55909c5aff5269a86a7a9531534f7da2e4c303d8a318a72" +
                "1c3c0c95956809532fcf0e2449a6b525b16aedf5aa0de657ba637b39"
            ).unhex()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(128, iv))
        cipher.updateAAD(aad)

        cipher.doFinal(plain).hex() shouldBe (
            "522dc1f099567d07f47f37a32a84427d643a8cdcbfe5c0c97598a2bd2555d1aa" +
                "8cb08e48590dbb3da7b08b1056828838c5f61e6393ba7a0abcc9f662" +
                "76fc6ece0f4e1768cddf8853bb2d551b"
            )
    }

    @Test
    fun `a file made by the independent implementation decrypts, and ours is byte for byte the same`() {
        containers().map { it.jsonObject }.forEach { v ->
            val password = v["password"]!!.jsonPrimitive.content.toCharArray()
            val plain = v["plain"]!!.jsonPrimitive.content.unhex()
            val file = v["file"]!!.jsonPrimitive.content.unhex()

            BackupCrypto.decrypt(file, password).hex() shouldBe plain.hex()
            BackupCrypto.encryptWith(
                plain, password,
                iterations = v["iterations"]!!.jsonPrimitive.int,
                salt = v["salt"]!!.jsonPrimitive.content.unhex(),
                nonce = v["nonce"]!!.jsonPrimitive.content.unhex(),
            ).hex() shouldBe file.hex()
        }
    }

    @Test
    fun `the same password in decomposed Unicode opens the file (NFKC)`() {
        val v = containers()[1].jsonObject
        val decomposed = vectors["decomposedPassword"]!!.jsonPrimitive.content

        BackupCrypto.decrypt(v["file"]!!.jsonPrimitive.content.unhex(), decomposed.toCharArray()).hex() shouldBe
            v["plain"]!!.jsonPrimitive.content
    }

    // endregion

    // region round trip

    private val plain = """{"formatVersion":4}""".toByteArray()
    private val password = "correct horse battery staple".toCharArray()

    // Few iterations in the loops below: the cost is the KDF, and the minimum is what a reader accepts.
    private fun encrypt(data: ByteArray = plain, pw: CharArray = password) =
        BackupCrypto.encrypt(data, pw, iterations = BackupCrypto.MIN_ITERATIONS)

    @Test
    fun `round trip at the default cost`() {
        val file = BackupCrypto.encrypt(plain, password)

        BackupCrypto.isEncrypted(file) shouldBe true
        BackupCrypto.decrypt(file, password).hex() shouldBe plain.hex()
    }

    @Test
    fun `an empty and a large payload round trip`() {
        BackupCrypto.decrypt(encrypt(ByteArray(0)), password).size shouldBe 0
        val big = ByteArray(3 * 1024 * 1024).also { SecureRandom().nextBytes(it) }
        BackupCrypto.decrypt(encrypt(big), password).hex() shouldBe big.hex()
    }

    @Test
    fun `every file has its own salt and nonce, so the same input never gives the same file`() {
        val a = encrypt()
        val b = encrypt()

        a.hex() shouldNotBe b.hex()
        a.copyOfRange(0, 14 + 16).hex() shouldNotBe b.copyOfRange(0, 14 + 16).hex() // header incl. salt differs
        val nonces = (1..50).map { encrypt().copyOfRange(8 + 4 + 4 + 1 + 16 + 1, 8 + 4 + 4 + 1 + 16 + 1 + 12).hex() }
        nonces.toSet().size shouldBe nonces.size
    }

    @Test
    fun `the plaintext does not appear in the file`() {
        val marker = "SECRET-LEDGER-ENTRY-12345".toByteArray()

        String(encrypt(marker + marker), Charsets.ISO_8859_1).contains("SECRET-LEDGER") shouldBe false
    }

    // endregion

    // region wrong password, tampering, corruption

    @Test
    fun `a wrong password is rejected, as are a case change, a trailing space and an empty password`() {
        val file = encrypt()

        listOf(
            "wrong".toCharArray(),
            "Correct horse battery staple".toCharArray(),
            (String(password) + " ").toCharArray(),
            CharArray(0)
        )
            .forEach { failureOf { BackupCrypto.decrypt(file, it) } shouldBe ImportFailure.WRONG_PASSWORD_OR_CORRUPTED }
    }

    @Test
    fun `any single changed byte, anywhere in the file, is rejected and releases no plaintext`() {
        val file = encrypt()

        for (i in file.indices) {
            val tampered = file.copyOf().also { it[i] = (it[i].toInt() xor 0x01).toByte() }
            val failure = failureOf { BackupCrypto.decrypt(tampered, password) }
            // The magic makes it another file type, a version byte a newer file, the rest fails authentication.
            (
                failure in setOf(
                    ImportFailure.NOT_A_BACKUP,
                    ImportFailure.NEWER_VERSION,
                    ImportFailure.CORRUPTED,
                    ImportFailure.WRONG_PASSWORD_OR_CORRUPTED,
                )
                ) shouldBe true
        }
    }

    @Test
    fun `random bit flips and byte swaps are rejected (fuzz)`() {
        val file = encrypt()
        val random = java.util.Random(20261214)
        repeat(100) {
            val tampered = file.copyOf()
            repeat(1 + random.nextInt(4)) { tampered[random.nextInt(tampered.size)] = random.nextInt(256).toByte() }
            if (!tampered.contentEquals(
                    file
                )
            ) {
                shouldThrow<BackupImportException> { BackupCrypto.decrypt(tampered, password) }
            }
        }
    }

    @Test
    fun `a file cut at any length is rejected`() {
        val file = encrypt()

        for (length in 0 until file.size step 3) {
            shouldThrow<BackupImportException> { BackupCrypto.decrypt(file.copyOf(length), password) }
        }
        shouldThrow<BackupImportException> { BackupCrypto.decrypt(file.copyOf(file.size - 1), password) }
    }

    @Test
    fun `bytes appended to a file are rejected`() {
        shouldThrow<BackupImportException> { BackupCrypto.decrypt(encrypt() + byteArrayOf(0), password) }
    }

    @Test
    fun `two files cannot be spliced (header of one, ciphertext of another)`() {
        val a = encrypt("first".toByteArray())
        val b = encrypt("other".toByteArray())
        val headerSize = 8 + 4 + 4 + 1 + 16 + 1 + 12

        val spliced = a.copyOfRange(0, headerSize) + b.copyOfRange(headerSize, b.size)

        failureOf { BackupCrypto.decrypt(spliced, password) } shouldBe ImportFailure.WRONG_PASSWORD_OR_CORRUPTED
    }

    // endregion

    // region header bounds

    private fun withHeader(edit: (ByteArray) -> Unit): ByteArray = encrypt().also(edit)

    private val iterationsAt = 12
    private val saltLengthAt = 16
    private val nonceLengthAt = 16 + 1 + 16

    private fun setInt(b: ByteArray, at: Int, value: Int) {
        for (k in 0..3) b[at + k] = (value ushr (24 - 8 * k)).toByte()
    }

    @Test
    fun `iteration counts outside the bounds are refused before any key is derived`() {
        listOf(0, 1, BackupCrypto.MIN_ITERATIONS - 1, BackupCrypto.MAX_ITERATIONS + 1, Int.MAX_VALUE, -1).forEach { n ->
            val file = withHeader { setInt(it, iterationsAt, n) }
            val started = System.nanoTime()
            failureOf { BackupCrypto.decrypt(file, password) } shouldBe ImportFailure.CORRUPTED
            ((System.nanoTime() - started) < 50_000_000L) shouldBe true // no 2-billion-round KDF
        }
    }

    private fun corruptedBy(edit: (ByteArray) -> Unit) {
        failureOf { BackupCrypto.decrypt(withHeader(edit), password) } shouldBe ImportFailure.CORRUPTED
    }

    @Test
    fun `salt and nonce lengths outside the bounds are refused`() {
        corruptedBy { it[saltLengthAt] = 0 }
        corruptedBy { it[saltLengthAt] = 15 }
        corruptedBy { it[saltLengthAt] = 33 }
        failureOf {
            BackupCrypto.decrypt(withHeader { it[saltLengthAt] = 255.toByte() }, password)
        } shouldBe ImportFailure.CORRUPTED
        corruptedBy { it[nonceLengthAt] = 8 }
        corruptedBy { it[nonceLengthAt] = 16 }
    }

    @Test
    fun `unknown versions, algorithms and flags are a newer file, not a damaged one`() {
        for (at in 8..11) {
            val file = withHeader { it[at] = (it[at] + 1).toByte() }
            failureOf { BackupCrypto.decrypt(file, password) } shouldBe ImportFailure.NEWER_VERSION
        }
    }

    @Test
    fun `a file without the magic is not an encrypted backup`() {
        BackupCrypto.isEncrypted("PK\u0003\u0004".toByteArray()) shouldBe false
        BackupCrypto.isEncrypted(ByteArray(0)) shouldBe false
        failureOf { BackupCrypto.decrypt("{\"a\":1}".toByteArray(), password) } shouldBe ImportFailure.NOT_A_BACKUP
    }

    @Test
    fun `new files can't be made with out of range parameters`() {
        val random = SecureRandom()
        shouldThrow<IllegalArgumentException> {
            BackupCrypto.encrypt(
                plain,
                password,
                iterations = 1000,
                random = random
            )
        }
        shouldThrow<IllegalArgumentException> { BackupCrypto.encrypt(plain, CharArray(0)) }
        shouldThrow<IllegalArgumentException> {
            BackupCrypto.encryptWith(plain, password, BackupCrypto.MIN_ITERATIONS, ByteArray(8), ByteArray(12))
        }
        shouldThrow<IllegalArgumentException> {
            BackupCrypto.encryptWith(plain, password, BackupCrypto.MIN_ITERATIONS, ByteArray(16), ByteArray(8))
        }
    }

    @Test
    fun `the default cost is the one OWASP recommends`() {
        BackupCrypto.DEFAULT_ITERATIONS shouldBe 600_000
        val file = BackupCrypto.encrypt(plain, password)
        file.copyOfRange(12, 16).hex() shouldBe "000927c0" // 600000
    }

    // endregion
}
