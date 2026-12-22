// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.security

import android.content.Context
import android.util.Base64
import com.google.crypto.tink.Aead
import com.google.crypto.tink.KeyTemplates
import com.google.crypto.tink.RegistryConfiguration
import com.google.crypto.tink.aead.AeadConfig
import com.google.crypto.tink.integration.android.AndroidKeysetManager
import java.nio.charset.StandardCharsets

/**
 * Google Tink AEAD (AES-256-GCM) helper backed by Android Keystore for encrypting
 * sensitive settings stored in Jetpack DataStore (income, safety cushion, model paths).
 */
class EncryptedPrefsCipher(context: Context) {

    companion object {
        private const val KEYSET_NAME = "whimsafe_tink_prefs_keyset"
        private const val PREF_FILE_NAME = "whimsafe_tink_keyset_prefs"
        private const val MASTER_KEY_URI = "android-keystore://whimsafe_tink_master_key"
        private val ASSOCIATED_DATA = "whimsafe.prefs.v1".toByteArray(StandardCharsets.UTF_8)
    }

    private val aead: Aead by lazy {
        AeadConfig.register()
        AndroidKeysetManager.Builder()
            .withSharedPref(context.applicationContext, KEYSET_NAME, PREF_FILE_NAME)
            .withKeyTemplate(KeyTemplates.get("AES256_GCM"))
            .withMasterKeyUri(MASTER_KEY_URI)
            .build()
            .keysetHandle
            .getPrimitive(RegistryConfiguration.get(), Aead::class.java)
    }

    fun encryptString(plaintext: String): String {
        val ciphertext = aead.encrypt(plaintext.toByteArray(StandardCharsets.UTF_8), ASSOCIATED_DATA)
        return Base64.encodeToString(ciphertext, Base64.NO_WRAP)
    }

    fun decryptString(encodedCiphertext: String): String? {
        return try {
            val bytes = Base64.decode(encodedCiphertext, Base64.NO_WRAP)
            val plain = aead.decrypt(bytes, ASSOCIATED_DATA)
            String(plain, StandardCharsets.UTF_8)
        } catch (_: Throwable) {
            null
        }
    }
}
