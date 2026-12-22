// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whimsafe.app.security.EncryptedPrefsCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "whimsafe_encrypted_prefs")

data class UserFinanceSettings(
    val monthlyNetIncomeCents: Long = 490_000L, // $4,900/mo default
    val daysUntilNextPayday: Int = 9,
    val safetyCushionCents: Long = 20_000L,      // $200 personal buffer
    val localLlmModelPath: String = "gemma3-1b-it-int4.task",
    val preferredAiMode: String = "AUTO_LOCAL"  // AUTO_LOCAL, GEMINI_NANO, MEDIAPIPE, FAST_HEURISTIC
)

/**
 * Stores user financial settings encrypted via Google Tink AES-256-GCM backed by Android Keystore.
 */
class PreferencesStore(private val context: Context) {
    private val cipher = EncryptedPrefsCipher(context.applicationContext)

    private object Keys {
        val ENCRYPTED_BLOB = stringPreferencesKey("settings_aead_blob_v1")
    }

    val settingsFlow: Flow<UserFinanceSettings> = context.dataStore.data.map { prefs ->
        val blob = prefs[Keys.ENCRYPTED_BLOB]
        val plain = blob?.let { cipher.decryptString(it) }
        deserialize(plain)
    }

    suspend fun updateSettings(transform: (UserFinanceSettings) -> UserFinanceSettings) {
        context.dataStore.edit { prefs ->
            val current = deserialize(prefs[Keys.ENCRYPTED_BLOB]?.let { cipher.decryptString(it) })
            val updated = transform(current).let {
                it.copy(
                    daysUntilNextPayday = it.daysUntilNextPayday.coerceIn(1, 31),
                    safetyCushionCents = it.safetyCushionCents.coerceAtLeast(0L)
                )
            }
            prefs[Keys.ENCRYPTED_BLOB] = cipher.encryptString(serialize(updated))
        }
    }

    private fun serialize(s: UserFinanceSettings): String {
        return listOf(
            s.monthlyNetIncomeCents.toString(),
            s.daysUntilNextPayday.toString(),
            s.safetyCushionCents.toString(),
            s.localLlmModelPath.replace("|", ""),
            s.preferredAiMode.replace("|", "")
        ).joinToString("|")
    }

    private fun deserialize(raw: String?): UserFinanceSettings {
        if (raw.isNullOrBlank()) return UserFinanceSettings()
        val parts = raw.split("|")
        if (parts.size < 5) return UserFinanceSettings()
        return UserFinanceSettings(
            monthlyNetIncomeCents = parts[0].toLongOrNull() ?: 490_000L,
            daysUntilNextPayday = parts[1].toIntOrNull()?.coerceIn(1, 31) ?: 9,
            safetyCushionCents = parts[2].toLongOrNull()?.coerceAtLeast(0L) ?: 20_000L,
            localLlmModelPath = parts[3].ifBlank { "gemma3-1b-it-int4.task" },
            preferredAiMode = parts[4].ifBlank { "AUTO_LOCAL" }
        )
    }
}
