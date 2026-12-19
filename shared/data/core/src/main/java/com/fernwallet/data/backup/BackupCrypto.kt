package com.fernwallet.data.backup

import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.OutputStream
import java.security.GeneralSecurityException
import java.security.SecureRandom
import java.text.Normalizer
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password protection for a backup file (SEC-08, proposal A): the whole backup ZIP is encrypted as one
 * AES-256-GCM message under a key derived from the password with PBKDF2-HMAC-SHA256. Only `javax.crypto`
 * primitives are used; nothing here is a home-made algorithm.
 *
 * File layout (all numbers big endian):
 *
 * | bytes | field                                                             |
 * |-------|-------------------------------------------------------------------|
 * | 8     | magic `"FERNENC\0"`                                                |
 * | 1     | container version, 1                                              |
 * | 1     | KDF id, 1 = PBKDF2-HMAC-SHA256                                    |
 * | 1     | cipher id, 1 = AES-256-GCM, 128 bit tag                           |
 * | 1     | flags, 0 (reserved; anything else is refused)                     |
 * | 4     | PBKDF2 iteration count                                            |
 * | 1     | salt length (16 to 32)                                            |
 * | n     | salt, from `SecureRandom`, new for every file                     |
 * | 1     | nonce length, 12                                                  |
 * | 12    | nonce, from `SecureRandom`, new for every file                    |
 * | rest  | ciphertext followed by the 16 byte GCM tag                         |
 *
 * The header (every byte before the ciphertext) is the GCM additional authenticated data, so a changed
 * iteration count, salt, nonce or version fails authentication like a changed ciphertext does. The password
 * is normalised to Unicode NFKC and encoded as UTF-8 before PBKDF2, so the same password typed on another
 * keyboard or platform still opens the file.
 *
 * Decryption authenticates the entire message before one byte of it is parsed, and a wrong password, a flipped
 * bit and a truncated file all end as [ImportFailure.WRONG_PASSWORD_OR_CORRUPTED]. There is no recovery: nothing
 * but the password can open the file.
 *
 * Why one message and not chunks: JCA/Conscrypt decrypt GCM only after the tag has been checked, so no
 * plaintext is ever released early; a chunked scheme would be a protocol of our own. The price is that a
 * file is held in memory twice while it is opened, which [MAX_FILE_BYTES] bounds.
 */
object BackupCrypto {
    private val MAGIC = byteArrayOf(0x46, 0x45, 0x52, 0x4E, 0x45, 0x4E, 0x43, 0x00) // "FERNENC\0"
    private const val VERSION = 1
    private const val KDF_PBKDF2_SHA256 = 1
    private const val CIPHER_AES_256_GCM = 1

    /** OWASP's recommendation for PBKDF2-HMAC-SHA256 (Password Storage Cheat Sheet, 2023). */
    const val DEFAULT_ITERATIONS = 600_000

    /** Read bounds: a header outside them is refused, so a crafted file can neither skip the work nor cost minutes. */
    const val MIN_ITERATIONS = 100_000
    const val MAX_ITERATIONS = 2_000_000

    const val SALT_BYTES = 16
    private const val MIN_SALT_BYTES = 16
    private const val MAX_SALT_BYTES = 32
    const val NONCE_BYTES = 12
    private const val TAG_BITS = 128
    private const val TAG_BYTES = TAG_BITS / 8
    private const val KEY_BITS = 256

    /**
     * A new backup password has at least this many characters (the UI and the controller enforce it; reading doesn't
     * need it), and at most [MAX_PASSWORD_LENGTH], which every entry point shares so no password is accepted in one
     * place and refused in another.
     */
    const val MIN_PASSWORD_LENGTH = 8
    const val MAX_PASSWORD_LENGTH = 1024

    /** True if a new password of this many characters is allowed. */
    fun isAcceptableLength(length: Int): Boolean = length in MIN_PASSWORD_LENGTH..MAX_PASSWORD_LENGTH

    /**
     * The largest encrypted file read or written: the largest backup the reader accepts (JSON of any
     * format and all images)
     * plus a megabyte for the ZIP's own bookkeeping and the header.
     */
    const val MAX_FILE_BYTES: Long =
        BackupArchive.MAX_LEGACY_JSON_BYTES + BackupArchive.MAX_MEDIA_TOTAL_BYTES + 1024L * 1024

    /** True if [prefix] (at least the first [MAGIC] bytes of a file) starts a password protected backup. */
    fun isEncrypted(prefix: ByteArray): Boolean =
        prefix.size >= MAGIC.size && prefix.copyOfRange(0, MAGIC.size).contentEquals(MAGIC)

    /** Number of bytes [isEncrypted] needs. */
    val MAGIC_SIZE: Int get() = MAGIC.size

    /** Encrypts [plain] under [password] with a fresh random salt and nonce. */
    fun encrypt(
        plain: ByteArray,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        val sealed =
            seal(
                plain,
                plain.size,
                password,
                iterations,
                randomBytes(random, SALT_BYTES),
                randomBytes(random, NONCE_BYTES)
            )
        return sealed.header + sealed.body
    }

    /**
     * Encrypts the first [length] bytes of [plain] and writes the container to [output]: the header and the
     * ciphertext one
     * after the other, so a large backup is not copied once more to put them together. Throws [BackupTooLargeException]
     * if the container would be larger than a reader accepts ([MAX_FILE_BYTES]), before any key is derived.
     */
    fun encryptTo(
        output: OutputStream,
        plain: ByteArray,
        length: Int,
        password: CharArray,
        iterations: Int = DEFAULT_ITERATIONS,
        random: SecureRandom = SecureRandom(),
    ) {
        val sealed =
            seal(plain, length, password, iterations, randomBytes(random, SALT_BYTES), randomBytes(random, NONCE_BYTES))
        output.write(sealed.header)
        output.write(sealed.body)
    }

    private fun randomBytes(random: SecureRandom, count: Int): ByteArray = ByteArray(count).also(random::nextBytes)

    /** [encrypt] with the random values given: for test vectors only; a nonce must never be used twice. */
    internal fun encryptWith(
        plain: ByteArray,
        password: CharArray,
        iterations: Int,
        salt: ByteArray,
        nonce: ByteArray,
    ): ByteArray = seal(plain, plain.size, password, iterations, salt, nonce).let { it.header + it.body }

    private class Sealed(val header: ByteArray, val body: ByteArray)

    private fun seal(
        plain: ByteArray,
        length: Int,
        password: CharArray,
        iterations: Int,
        salt: ByteArray,
        nonce: ByteArray,
    ): Sealed {
        require(password.size in 1..MAX_PASSWORD_LENGTH) { "Password length out of range" }
        require(iterations in MIN_ITERATIONS..MAX_ITERATIONS) { "Iterations out of range" }
        require(salt.size in MIN_SALT_BYTES..MAX_SALT_BYTES) { "Salt length out of range" }
        require(nonce.size == NONCE_BYTES) { "Nonce length must be $NONCE_BYTES" }
        val header = header(iterations, salt, nonce)
        if (header.size.toLong() + length + TAG_BYTES > MAX_FILE_BYTES) {
            throw BackupTooLargeException("The encrypted backup would be larger than a restore accepts")
        }
        val key = deriveKey(password, salt, iterations)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, nonce))
            cipher.updateAAD(header)
            return Sealed(header, cipher.doFinal(plain, 0, length))
        } finally {
            key.fill(0)
        }
    }

    /**
     * Returns the plain bytes of [file], or throws [BackupImportException]: [ImportFailure.NOT_A_BACKUP] if it
     * isn't an encrypted Fern backup, [ImportFailure.NEWER_VERSION] if it uses a container this version
     * doesn't know, [ImportFailure.CORRUPTED] if its header is out of bounds, and
     * [ImportFailure.WRONG_PASSWORD_OR_CORRUPTED] if authentication fails.
     */
    fun decrypt(file: ByteArray, password: CharArray): ByteArray = decrypt(file, file.size, password)

    /** [decrypt] for the first [length] bytes of [file], which may be a larger buffer that was read into. */
    fun decrypt(file: ByteArray, length: Int, password: CharArray): ByteArray {
        val parsed = parseHeader(file, length)
        if (password.isEmpty() || password.size > MAX_PASSWORD_LENGTH) {
            throw BackupImportException(ImportFailure.WRONG_PASSWORD_OR_CORRUPTED)
        }
        val key = deriveKey(password, parsed.salt, parsed.iterations)
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(TAG_BITS, parsed.nonce))
            cipher.updateAAD(file, 0, parsed.headerSize)
            return cipher.doFinal(file, parsed.headerSize, length - parsed.headerSize)
        } catch (e: GeneralSecurityException) {
            // AEADBadTagException (wrong key or any changed byte) and anything else the cipher refuses.
            throw BackupImportException(ImportFailure.WRONG_PASSWORD_OR_CORRUPTED, e)
        } finally {
            key.fill(0)
        }
    }

    private class Header(val iterations: Int, val salt: ByteArray, val nonce: ByteArray, val headerSize: Int)

    @Suppress("ThrowsCount", "MagicNumber") // the iteration count is four big endian bytes
    private fun parseHeader(file: ByteArray, length: Int): Header {
        if (length < MAGIC.size || !isEncrypted(file)) throw BackupImportException(ImportFailure.NOT_A_BACKUP)
        if (length.toLong() > MAX_FILE_BYTES) throw BackupImportException(ImportFailure.TOO_LARGE)
        var i = MAGIC.size
        fun u8(): Int {
            if (i >= length) throw BackupImportException(ImportFailure.CORRUPTED)
            return file[i++].toInt() and 0xFF
        }
        // Versions, algorithms and flags this version doesn't know are a newer file, not a damaged one.
        val known = listOf(VERSION, KDF_PBKDF2_SHA256, CIPHER_AES_256_GCM, 0)
        if (listOf(u8(), u8(), u8(), u8()) != known) throw BackupImportException(ImportFailure.NEWER_VERSION)
        val iterations = (u8() shl 24) or (u8() shl 16) or (u8() shl 8) or u8()
        if (iterations !in MIN_ITERATIONS..MAX_ITERATIONS) throw BackupImportException(ImportFailure.CORRUPTED)
        val saltLength = u8()
        if (saltLength !in MIN_SALT_BYTES..MAX_SALT_BYTES) throw BackupImportException(ImportFailure.CORRUPTED)
        val salt = take(file, length, i, saltLength).also { i += saltLength }
        if (u8() != NONCE_BYTES) throw BackupImportException(ImportFailure.CORRUPTED)
        val nonce = take(file, length, i, NONCE_BYTES).also { i += NONCE_BYTES }
        if (length - i < TAG_BYTES) throw BackupImportException(ImportFailure.CORRUPTED)
        return Header(iterations, salt, nonce, headerSize = i)
    }

    private fun take(file: ByteArray, length: Int, from: Int, count: Int): ByteArray {
        if (from + count > length) throw BackupImportException(ImportFailure.CORRUPTED)
        return file.copyOfRange(from, from + count)
    }

    private fun header(iterations: Int, salt: ByteArray, nonce: ByteArray): ByteArray {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).run {
            write(MAGIC)
            writeByte(VERSION)
            writeByte(KDF_PBKDF2_SHA256)
            writeByte(CIPHER_AES_256_GCM)
            writeByte(0)
            writeInt(iterations)
            writeByte(salt.size)
            write(salt)
            writeByte(nonce.size)
            write(nonce)
        }
        return bytes.toByteArray()
    }

    /** The 256 bit key for [password]; the caller wipes it. */
    internal fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): ByteArray {
        val normalized = Normalizer.normalize(String(password), Normalizer.Form.NFKC).toCharArray()
        val spec = PBEKeySpec(normalized, salt, iterations, KEY_BITS)
        try {
            return SecretKeyFactory.getInstance(KDF_ALGORITHM).generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
            normalized.fill('\u0000')
        }
    }

    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
}
