// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ai

import com.whimsafe.shared.ai.SharedAiRiskProfile

/**
 * Android adapter delegating risk-lens policy logic and prompt guidance to `:shared` [SharedAiRiskProfile].
 * Keeps `com.whimsafe.app.ai.AiRiskProfile` source-compatible across Compose screens, Tink prefs, and tests.
 */
enum class AiRiskProfile(
    val id: String,
    val label: String,
    val tagline: String,
    val maxWhimSpendRatio: Double,
    val highAprAlertThreshold: Double
) {
    RISK_AVERSE(
        id = SharedAiRiskProfile.RISK_AVERSE.id,
        label = SharedAiRiskProfile.RISK_AVERSE.label,
        tagline = SharedAiRiskProfile.RISK_AVERSE.tagline,
        maxWhimSpendRatio = SharedAiRiskProfile.RISK_AVERSE.maxWhimSpendRatio,
        highAprAlertThreshold = SharedAiRiskProfile.RISK_AVERSE.highAprAlertThreshold
    ),
    MEDIUM_RISK(
        id = SharedAiRiskProfile.MEDIUM_RISK.id,
        label = SharedAiRiskProfile.MEDIUM_RISK.label,
        tagline = SharedAiRiskProfile.MEDIUM_RISK.tagline,
        maxWhimSpendRatio = SharedAiRiskProfile.MEDIUM_RISK.maxWhimSpendRatio,
        highAprAlertThreshold = SharedAiRiskProfile.MEDIUM_RISK.highAprAlertThreshold
    ),
    HIGH_RISK(
        id = SharedAiRiskProfile.HIGH_RISK.id,
        label = SharedAiRiskProfile.HIGH_RISK.label,
        tagline = SharedAiRiskProfile.HIGH_RISK.tagline,
        maxWhimSpendRatio = SharedAiRiskProfile.HIGH_RISK.maxWhimSpendRatio,
        highAprAlertThreshold = SharedAiRiskProfile.HIGH_RISK.highAprAlertThreshold
    );

    internal fun toShared(): SharedAiRiskProfile = when (this) {
        RISK_AVERSE -> SharedAiRiskProfile.RISK_AVERSE
        MEDIUM_RISK -> SharedAiRiskProfile.MEDIUM_RISK
        HIGH_RISK -> SharedAiRiskProfile.HIGH_RISK
    }

    fun otherProfiles(): List<AiRiskProfile> = toShared().otherProfiles().map { it.toApp() }

    fun promptGuidance(): String = toShared().promptGuidance()

    companion object {
        fun fromRaw(raw: String?): AiRiskProfile = SharedAiRiskProfile.fromRaw(raw).toApp()

        private fun SharedAiRiskProfile.toApp(): AiRiskProfile = when (this) {
            SharedAiRiskProfile.RISK_AVERSE -> RISK_AVERSE
            SharedAiRiskProfile.MEDIUM_RISK -> MEDIUM_RISK
            SharedAiRiskProfile.HIGH_RISK -> HIGH_RISK
        }
    }
}
