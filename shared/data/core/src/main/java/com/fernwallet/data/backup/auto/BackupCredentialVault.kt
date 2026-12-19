package com.fernwallet.data.backup.auto

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.nio.CharBuffer
import java.nio.charset.StandardCharsets
import java.security.GeneralSecurityException
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject

/**
 * Keeps the password of scheduled encrypted backups, with the user's explicit consent, so a run can encrypt without
 * the user being there. It is stored only wrapped by an Android Keystore key; the key never leaves the Keystore.
 *
 * What this protects and what it doesn't: the wrapped value is useless to anyone who copies the app's files
 * (a file backup of the device, an image of the storage), because the key stays in the secure hardware or
 * system service. It does not protect against code running as Fern on an unlocked device, which could ask the
 * Keystore to unwrap it exactly as the scheduled run does. That is the cost of unattended encryption, and the
 * UI says so before the user agrees.
 */
interface BackupCredentialVault {
    /**
     * [password] wrapped by the Keystore key (made if there is none), as text for [AutoBackupStore]. Stores nothing:
     * the caller saves it together with the setting, in one step. The caller wipes its array.
     */
    fun wrap(password: CharArray): String

    /** The password, or null if none is saved or it can't be unwrapped (the key is gone). The caller wipes it. */
    fun load(): CharArray?

    fun hasCredential(): Boolean

    /** Deletes the key. The wrapped password is removed by the store, in the same step as the setting. */
    fun clear()
}

/**
 * Wrapping logic on any AES key, so it is tested on the JVM with a software key; [KeystoreCredentialVault] gives it
 * the Keystore's. AES-256-GCM with a fresh random IV for each value, the purpose as additional data, and the result
 * as "v1:" followed by Base64 of IV and ciphertext.
 */
internal class CredentialWrapper(private val key: () -> SecretKey?) {
    fun wrap(password: CharArray): String {
        val secretKey = checkNotNull(key()) { "No key" }
        val plain = StandardCharsets.UTF_8.encode(CharBuffer.wrap(password))
        val bytes = ByteArray(plain.remaining()).also { plain.get(it) }
        try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            // No IV given: the provider makes a random one (the Keystore insists on it).
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.updateAAD(PURPOSE)
            val sealed = cipher.iv + cipher.doFinal(bytes)
            return PREFIX + java.util.Base64.getEncoder().encodeToString(sealed)
        } finally {
            bytes.fill(0)
            if (plain.hasArray()) plain.array().fill(0)
        }
    }

    /** Null if [wrapped] isn't ours, the key is gone, or authentication fails. */
    @Suppress("ReturnCount")
    fun unwrap(wrapped: String): CharArray? {
        if (!wrapped.startsWith(PREFIX)) return null
        val secretKey = key() ?: return null
        val sealed = try {
            java.util.Base64.getDecoder().decode(wrapped.removePrefix(PREFIX))
        } catch (e: IllegalArgumentException) {
            return null
        }
        if (sealed.size <= IV_BYTES) return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(TAG_BITS, sealed, 0, IV_BYTES))
            cipher.updateAAD(PURPOSE)
            val bytes = cipher.doFinal(sealed, IV_BYTES, sealed.size - IV_BYTES)
            try {
                StandardCharsets.UTF_8.decode(java.nio.ByteBuffer.wrap(bytes)).let { chars ->
                    CharArray(chars.remaining()).also { chars.get(it) }
                }
            } finally {
                bytes.fill(0)
            }
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    companion object {
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val PREFIX = "v1:"
        private const val IV_BYTES = 12
        private const val TAG_BITS = 128
        private val PURPOSE = "fern-auto-backup-password-v1".toByteArray()
    }
}

class KeystoreCredentialVault @Inject constructor(
    private val store: AutoBackupStore,
) : BackupCredentialVault {
    private val wrapper = CredentialWrapper(::existingKey)

    override fun wrap(password: CharArray): String {
        // The key stays while it works: if the wrapped value can't be saved, the one that is saved still opens.
        // One that can't be used is replaced.
        if (existingKey() == null) createKey()
        return try {
            wrapper.wrap(password)
        } catch (e: GeneralSecurityException) {
            deleteKey()
            createKey()
            wrapper.wrap(password)
        }
    }

    override fun load(): CharArray? = store.wrappedCredential()?.let(wrapper::unwrap)

    override fun hasCredential(): Boolean = store.wrappedCredential() != null

    override fun clear() {
        deleteKey()
    }

    private fun keyStore(): KeyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }

    private fun existingKey(): SecretKey? = try {
        keyStore().getKey(ALIAS, null) as? SecretKey
    } catch (e: GeneralSecurityException) {
        null
    }

    private fun createKey() {
        val spec = KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            // The run has no user to ask; the key is still bound to this app and this device.
            .setUserAuthenticationRequired(false)
            .build()
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).apply { init(spec) }.generateKey()
    }

    private fun deleteKey() {
        try {
            keyStore().deleteEntry(ALIAS)
        } catch (e: GeneralSecurityException) {
            // Nothing to delete, or the Keystore is unavailable: the wrapped value is gone either way.
        }
    }

    private companion object {
        const val ANDROID_KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "fern_auto_backup_password_v1"
        const val KEY_BITS = 256
    }
}
