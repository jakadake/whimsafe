// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import android.app.KeyguardManager
import android.content.Context
import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.File
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

class KeystoreVaultException(message: String, cause: Throwable? = null) : RuntimeException(message, cause)

/**
 * Envelope-encrypts WhimSafe's 256-bit SQLCipher passphrase using a non-exportable
 * Android Keystore AES-256-GCM master key (StrongBox preferred, TEE fallback).
 */
class KeystoreVault(private val context: Context) {

    companion object {
        private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
        private const val MASTER_KEY_ALIAS = "whimsafe_master_kek_v1"
        private const val WRAPPED_KEY_FILENAME = "whimsafe_db_key.enc"
        private const val GCM_IV_LENGTH = 12
        private const val GCM_TAG_BITS = 128
        private const val DB_KEY_BYTES = 32
    }

    private val wrappedKeyFile: File
        get() = File(context.noBackupFilesDir, WRAPPED_KEY_FILENAME)

    /**
     * Caller must zero the returned ByteArray immediately after passing it to SQLCipher.
     */
    @Synchronized
    fun getOrCreateDatabasePassphrase(): ByteArray {
        val masterKey = getOrCreateMasterKey()
        if (wrappedKeyFile.exists()) {
            val payload = wrappedKeyFile.readBytes()
            if (payload.size <= GCM_IV_LENGTH) {
                throw KeystoreVaultException("Wrapped database key file is corrupted; refusing to overwrite existing vault key.")
            }
            return try {
                val iv = payload.copyOfRange(0, GCM_IV_LENGTH)
                val ciphertext = payload.copyOfRange(GCM_IV_LENGTH, payload.size)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, masterKey, GCMParameterSpec(GCM_TAG_BITS, iv))
                cipher.doFinal(ciphertext)
            } catch (t: Throwable) {
                throw KeystoreVaultException("Failed to unwrap database key from Android Keystore.", t)
            }
        }

        val freshKey = ByteArray(DB_KEY_BYTES)
        SecureRandom().nextBytes(freshKey)

        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, masterKey)
        val iv = cipher.iv
        val encrypted = cipher.doFinal(freshKey)

        val combined = ByteArray(iv.size + encrypted.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(encrypted, 0, combined, iv.size, encrypted.size)
        wrappedKeyFile.writeBytes(combined)

        return freshKey
    }

    private fun getOrCreateMasterKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        keyStore.getKey(MASTER_KEY_ALIAS, null)?.let { return it as SecretKey }

        val keyguard = context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
        val deviceSecure = keyguard?.isDeviceSecure == true

        // 1. Secured physical devices (e.g. Pixel 10 Pro XL): StrongBox + UnlockedDeviceRequired -> TEE + UnlockedDeviceRequired
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && deviceSecure) {
            runCatching { return generateKey(useStrongBox = true, requireUnlocked = true) }
            runCatching { return generateKey(useStrongBox = false, requireUnlocked = true) }
        }
        // 2. Unsecured emulators / fallback: TEE/AndroidKeyStore non-exportable AES-256-GCM without requiring lockscreen PIN
        return generateKey(useStrongBox = false, requireUnlocked = false)
    }

    private fun generateKey(useStrongBox: Boolean, requireUnlocked: Boolean): SecretKey {
        val builder = KeyGenParameterSpec.Builder(
            MASTER_KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .setRandomizedEncryptionRequired(true)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            if (requireUnlocked) builder.setUnlockedDeviceRequired(true)
            if (useStrongBox) builder.setIsStrongBoxBacked(true)
        }

        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        keyGenerator.init(builder.build())
        return keyGenerator.generateKey()
    }
}
