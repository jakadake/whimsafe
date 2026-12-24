// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.shared.ai

/**
 * Shared recommendation risk lenses powering the Local AI Coach's **"Get a Second Opinion"** switcher.
 *
 * Non-Negotiable Safety Floor Invariant:
 * Even under [HIGH_RISK], WhimSafe NEVER recommends spending money earmarked for unpaid recurring
 * bills, minimum debt payments, or account minimum reserves.
 */
enum class SharedAiRiskProfile(
    val id: String,
    val label: String,
    val tagline: String,
    val maxWhimSpendRatio: Double,
    val highAprAlertThreshold: Double
) {
    RISK_AVERSE(
        id = "risk_averse",
        label = "Risk-Averse",
        tagline = "Safety-first • Strict 35% whim cap • Debt & cushion priority",
        maxWhimSpendRatio = 0.35,
        highAprAlertThreshold = 10.0
    ),
    MEDIUM_RISK(
        id = "medium_risk",
        label = "Medium Risk",
        tagline = "Balanced guardrails • Steady payoff & guilt-free enjoyment",
        maxWhimSpendRatio = 0.75,
        highAprAlertThreshold = 18.0
    ),
    HIGH_RISK(
        id = "high_risk",
        label = "High Risk",
        tagline = "Opportunity-forward • Flexible whim spend (bills still protected)",
        maxWhimSpendRatio = 0.90,
        highAprAlertThreshold = 24.0
    );

    fun otherProfiles(): List<SharedAiRiskProfile> = entries.filter { it != this }

    fun promptGuidance(): String = when (this) {
        RISK_AVERSE ->
            "Risk lens: RISK-AVERSE (safety-first). Prioritize emergency reserves and paying down any debt >= 10% APR. " +
                "Warn against discretionary purchases above 35% of Safe-to-Spend Whim Balance and suggest a 24-hour cool-off."
        MEDIUM_RISK ->
            "Risk lens: MEDIUM RISK (balanced). Allow guilt-free discretionary spending inside Safe-to-Spend Whim Balance, " +
                "caution above 75% of remaining whim balance, and balance steady Avalanche debt paydown with lifestyle."
        HIGH_RISK ->
            "Risk lens: HIGH RISK (opportunity-forward). Allow flexible use up to 90% of Safe-to-Spend Whim Balance and focus " +
                "debt warnings on predatory APRs (>= 24%). HARD SAFETY FLOOR: NEVER advise dipping into unpaid bills, account minimum reserves, or debt minimums."
    }

    companion object {
        fun fromRaw(raw: String?): SharedAiRiskProfile {
            val cleaned = raw?.trim().orEmpty()
            if (cleaned.isEmpty()) return MEDIUM_RISK
            return entries.firstOrNull {
                it.name.equals(cleaned, ignoreCase = true) || it.id.equals(cleaned, ignoreCase = true)
            } ?: MEDIUM_RISK
        }
    }
}
