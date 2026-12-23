// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.data.local

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.security.EncryptedPrefsCipher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "whimsafe_encrypted_prefs")

/**
 * Supported payday recurrence modes for Auto-Countdown "Days Until Payday" (Phase 2 #5).
 *
 * - [MANUAL]: Uses the user-supplied static [UserFinanceSettings.daysUntilNextPayday] integer.
 * - [WEEKLY]: Every 7 days from [UserFinanceSettings.paydayAnchorDateIso].
 * - [BIWEEKLY]: Every 14 days from [UserFinanceSettings.paydayAnchorDateIso].
 * - [SEMI_MONTHLY]: Twice per calendar month (1st & 15th, or anchor day + 15-day offset).
 * - [MONTHLY]: Same day-of-month each month, clamped to month length (e.g., 31st -> Feb 28/29).
 */
enum class PaydayScheduleType(val label: String) {
    MANUAL("Manual"),
    WEEKLY("Weekly"),
    BIWEEKLY("Biweekly"),
    SEMI_MONTHLY("Semi-Monthly"),
    MONTHLY("Monthly")
}

/**
 * User-configurable financial settings persisted in Tink AES-256-GCM encrypted DataStore.
 *
 * All Phase 2 Milestone 1 fields carry safe defaults so existing Alpha Kit 1 callers and unit
 * tests remain source- and behavior-compatible without modification.
 */
data class UserFinanceSettings(
    val monthlyNetIncomeCents: Long = 490_000L, // $4,900/mo default
    val daysUntilNextPayday: Int = 9,
    val safetyCushionCents: Long = 20_000L,      // $200 personal buffer
    val localLlmModelPath: String = "gemma3-1b-it-int4.task",
    val preferredAiMode: String = "AUTO_LOCAL",  // AUTO_LOCAL, GEMINI_NANO, MEDIAPIPE, FAST_HEURISTIC
    // Phase 2 Milestone 1 additions (serialized as optional trailing fields 5..8):
    val paydayScheduleType: PaydayScheduleType = PaydayScheduleType.MANUAL,
    val paydayAnchorDateIso: String = "",        // YYYY-MM-DD when paydayScheduleType != MANUAL
    val adjustPaydayForWeekends: Boolean = true, // Sat/Sun payday rolls back to Friday
    val waterfallExpanded: Boolean = false,      // #7: Collapsed by default to keep Free Cash above fold
    val aiRiskProfile: AiRiskProfile = AiRiskProfile.MEDIUM_RISK // Default Local AI recommendation lens
)

/**
 * Pure JVM-testable serializer/deserializer for [UserFinanceSettings].
 *
 * Why a standalone codec?
 * Separating serialization from Android DataStore/Tink lets JUnit 4 tests verify v1 (5-field)
 * to v2 (9-field) backward compatibility, delimiter injection sanitization, and corrupt-blob
 * resilience without needing Robolectric or Android Keystore.
 *
 * Format (pipe-delimited plaintext encrypted by Tink AEAD):
 *   v1 (Alpha Kit 1): income|days|cushion|modelPath|aiMode
 *   v2 (Alpha 2 M1):  income|days|cushion|modelPath|aiMode|scheduleType|anchorIso|adjustWeekends|waterfallExpanded
 *   v3 (Second Op):   ...|waterfallExpanded|aiRiskProfile
 */
object UserFinanceSettingsCodec {
    /** Removes delimiter and control characters so user input can never forge extra fields. */
    private fun sanitizeField(raw: String): String =
        raw.replace("|", "")
            .replace("\r", "")
            .replace("\n", "")
            .trim()

    fun serialize(s: UserFinanceSettings): String {
        val cleanAnchor = sanitizeField(s.paydayAnchorDateIso).let { candidate ->
            if (PaydayCountdownCalculator.validateAnchorDate(candidate) == null) candidate else ""
        }
        return listOf(
            s.monthlyNetIncomeCents.coerceAtLeast(0L).toString(),
            s.daysUntilNextPayday.coerceIn(1, 31).toString(),
            s.safetyCushionCents.coerceAtLeast(0L).toString(),
            sanitizeField(s.localLlmModelPath).ifBlank { "gemma3-1b-it-int4.task" },
            sanitizeField(s.preferredAiMode).ifBlank { "AUTO_LOCAL" },
            s.paydayScheduleType.name,
            cleanAnchor,
            s.adjustPaydayForWeekends.toString(),
            s.waterfallExpanded.toString(),
            s.aiRiskProfile.name
        ).joinToString("|")
    }

    fun deserialize(raw: String?): UserFinanceSettings {
        if (raw.isNullOrBlank()) return UserFinanceSettings()
        val parts = raw.split("|")
        // Reject malformed blobs with fewer than the original v1 5-field layout
        if (parts.size < 5) return UserFinanceSettings()

        val scheduleType = parts.getOrNull(5)
            ?.let { name -> runCatching { PaydayScheduleType.valueOf(name.trim()) }.getOrNull() }
            ?: PaydayScheduleType.MANUAL

        val anchorIso = parts.getOrNull(6)
            ?.trim()
            ?.takeIf { PaydayCountdownCalculator.validateAnchorDate(it) == null }
            ?: ""

        val adjustWeekends = parts.getOrNull(7)
            ?.trim()
            ?.toBooleanStrictOrNull()
            ?: true

        val waterfallExpanded = parts.getOrNull(8)
            ?.trim()
            ?.toBooleanStrictOrNull()
            ?: false

        val riskProfile = AiRiskProfile.fromRaw(parts.getOrNull(9))

        return UserFinanceSettings(
            monthlyNetIncomeCents = parts[0].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 490_000L,
            daysUntilNextPayday = parts[1].trim().toIntOrNull()?.coerceIn(1, 31) ?: 9,
            safetyCushionCents = parts[2].trim().toLongOrNull()?.coerceAtLeast(0L) ?: 20_000L,
            localLlmModelPath = sanitizeField(parts[3]).ifBlank { "gemma3-1b-it-int4.task" },
            preferredAiMode = sanitizeField(parts[4]).ifBlank { "AUTO_LOCAL" },
            paydayScheduleType = scheduleType,
            paydayAnchorDateIso = anchorIso,
            adjustPaydayForWeekends = adjustWeekends,
            waterfallExpanded = waterfallExpanded,
            aiRiskProfile = riskProfile
        )
    }
}

/**
 * Stores user financial settings encrypted via Google Tink AES-256-GCM backed by Android Keystore.
 * Preserves key `settings_aead_blob_v1` so upgrades from Alpha Kit 1 seamlessly migrate in place.
 */
class PreferencesStore(private val context: Context) {
    private val cipher = EncryptedPrefsCipher(context.applicationContext)

    private object Keys {
        val ENCRYPTED_BLOB = stringPreferencesKey("settings_aead_blob_v1")
    }

    val settingsFlow: Flow<UserFinanceSettings> = context.dataStore.data.map { prefs ->
        val blob = prefs[Keys.ENCRYPTED_BLOB]
        val plain = blob?.let { cipher.decryptString(it) }
        UserFinanceSettingsCodec.deserialize(plain)
    }

    suspend fun updateSettings(transform: (UserFinanceSettings) -> UserFinanceSettings) {
        context.dataStore.edit { prefs ->
            val current = UserFinanceSettingsCodec.deserialize(
                prefs[Keys.ENCRYPTED_BLOB]?.let { cipher.decryptString(it) }
            )
            val updated = transform(current).let {
                it.copy(
                    monthlyNetIncomeCents = it.monthlyNetIncomeCents.coerceAtLeast(0L),
                    daysUntilNextPayday = it.daysUntilNextPayday.coerceIn(1, 31),
                    safetyCushionCents = it.safetyCushionCents.coerceAtLeast(0L)
                )
            }
            prefs[Keys.ENCRYPTED_BLOB] = cipher.encryptString(UserFinanceSettingsCodec.serialize(updated))
        }
    }
}
