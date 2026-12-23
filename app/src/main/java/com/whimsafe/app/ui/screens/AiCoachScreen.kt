// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.app.ai.AiStarterPrompts
import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ui.components.BudgetStrategySelectorCard
import com.whimsafe.app.ui.components.InfoTooltipButton
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.maskedCurrency
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState

private val SAMPLE_CSV = """
Date,Description,Amount
2026-11-28,Starbucks Coffee,-7.85
2026-11-28,DoorDash Thai Kitchen,-38.40
2026-11-29,Amazon Marketplace,-64.99
2026-11-29,Trader Joe's,-92.15
2026-11-30,Netflix Subscription,-17.99
2026-12-01,Starbucks Coffee,-6.95
2026-12-01,Direct Deposit Payroll,2450.00
""".trimIndent()

@Composable
fun AiCoachScreen(
    state: WhimSafeUiState,
    onGenerateBudget: (BudgetStrategy) -> Unit,
    onApplyBudget: () -> Unit,
    onAnalyzeStatement: (String, Boolean) -> Unit,
    onAskQuestion: (String) -> Unit,
    onRequestSecondOpinion: (AiRiskProfile) -> Unit = {},
    onSelectRiskProfile: (AiRiskProfile) -> Unit = {}
) {
    var selectedStrategy by remember { mutableStateOf(BudgetStrategy.BALANCED_50_30_20) }
    var statementInput by remember { mutableStateOf("") }
    var questionInput by remember { mutableStateOf("") }
    var showSecondOpinionPicker by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. LOCAL AI ENGINE STATUS BADGE
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        text = state.aiStatus.privacyBadge,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = OnEmeraldContainer
                    )
                    Text(
                        text = "Active Tier: ${state.aiStatus.activeBackendName}",
                        style = MaterialTheme.typography.titleMedium,
                        color = OnEmeraldContainer
                    )
                    Text(
                        text = "Router Cascade: AICore Gemini Nano (${if (state.aiStatus.geminiNanoReady) "Ready" else "Unavailable"}) • " +
                            "Small Finance LLM (${if (state.aiStatus.mediaPipeModelReady) "Verified" else "Not Installed"}) • Fast Engine (<10ms)",
                        style = MaterialTheme.typography.labelMedium,
                        color = OnEmeraldContainer.copy(alpha = 0.85f)
                    )
                    if (state.aiStatus.guardrailActive && !state.aiStatus.guardrailReason.isNullOrBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = WhimSafeIcons.ThermalGuard,
                                contentDescription = "Thermal or Battery Guard Active",
                                tint = com.whimsafe.app.ui.theme.AmberCaution
                            )
                            Text(
                                text = state.aiStatus.guardrailReason,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = com.whimsafe.app.ui.theme.AmberCaution
                            )
                        }
                    }
                }
            }
            if (state.isAiBusy) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().padding(top = 8.dp))
            }
        }

        // 1B. DEFAULT RECOMMENDATION RISK LENS SELECTOR
        item {
            val activeLens = state.settings.aiRiskProfile
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = WhimSafeIcons.SecondOpinion,
                                contentDescription = null,
                                tint = WhimSafeVisualTokens.CyanAccent
                            )
                            Text("AI Recommendation Model", style = MaterialTheme.typography.titleMedium)
                            InfoTooltipButton(
                                title = "AI Recommendation Risk Models",
                                explanation = "Choose how conservative or flexible your on-device AI Coach should be:\n\n• Risk-Averse: caps single impulses at 35% of whim balance and pushes debt paydown & cushion first.\n• Medium Risk: balanced WhimSafe guardrails.\n• High Risk: flexible up to 90% of whim balance, while unpaid bills and reserves ALWAYS stay protected."
                            )
                        }
                        if (activeLens == AiRiskProfile.HIGH_RISK) {
                            Text(
                                text = "Bills protected",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = AmberCaution
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        AiRiskProfile.entries.forEach { profile ->
                            FilterChip(
                                selected = activeLens == profile,
                                onClick = { onSelectRiskProfile(profile) },
                                label = { Text(profile.label, maxLines = 1) }
                            )
                        }
                    }
                    Text(
                        text = activeLens.tagline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // 2. AI BUDGET GENERATOR
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Local AI Budget Generator", "Tailored to your bills, debt minimums, and income")
                    BudgetStrategySelectorCard(
                        selected = selectedStrategy,
                        onSelect = { selectedStrategy = it },
                        monthlyIncomeCents = state.settings.monthlyNetIncomeCents,
                        monthlyBillsCents = state.bills.sumOf { it.amountCents }
                    )
                    Button(
                        onClick = { onGenerateBudget(selectedStrategy) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Generate ${selectedStrategy.label} Budget")
                    }

                    state.generatedBudgetPlan?.let { plan ->
                        Text(plan.summary, style = MaterialTheme.typography.bodyMedium)
                        plan.categories.forEach { cat ->
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${cat.name} (${cat.group.name})", style = MaterialTheme.typography.labelMedium)
                                Text(maskedCurrency(cat.monthlyLimitCents), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Text(
                            "Computed by ${plan.engineUsed} in ${plan.latencyMs}ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(onClick = onApplyBudget, modifier = Modifier.fillMaxWidth()) {
                            Text("Apply This Budget to My Tracker")
                        }
                    }
                }
            }
        }

        // 3. BANK STATEMENT ANALYZER
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader("Local Bank Statement Analyzer", "Paste CSV lines to detect leaks, subscriptions & impulse spend")
                    OutlinedTextField(
                        value = statementInput,
                        onValueChange = { statementInput = it },
                        label = { Text("Paste CSV statement rows") },
                        minLines = 4,
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { statementInput = SAMPLE_CSV }, modifier = Modifier.weight(1f)) {
                            Text("Load Sample")
                        }
                        Button(
                            onClick = { onAnalyzeStatement(statementInput, true) },
                            enabled = statementInput.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Analyze & Import")
                        }
                    }

                    state.statementReport?.let { report ->
                        Text(report.narrative, style = MaterialTheme.typography.bodyMedium)
                        if (report.topLeaks.isNotEmpty()) {
                            Text("Top Categories:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            report.topLeaks.forEach { leak -> Text("• $leak", style = MaterialTheme.typography.bodyMedium) }
                        }
                        if (report.subscriptionFlags.isNotEmpty()) {
                            Text("Recurring & Frequent Spend:", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
                            report.subscriptionFlags.forEach { flag -> Text("• $flag", style = MaterialTheme.typography.bodyMedium) }
                        }
                        Text(
                            "Processed by ${report.engineUsed} in ${report.latencyMs}ms",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // 4. QUICK LOCAL Q&A (#8 Tap-to-Ask Starter Chips)
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            SectionHeader("Ask Local AI Coach", "Tap a starter chip or ask any offline question")
                        }
                        Text(
                            text = "<10ms offline",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = WhimSafeVisualTokens.CyanAccent
                        )
                    }
                    // #8 Horizontally scrollable Tap-to-Ask Starter Chips
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(AiStarterPrompts.ALL, key = { it.id }) { chip ->
                            AssistChip(
                                onClick = { onAskQuestion(chip.prompt) },
                                enabled = !state.isAiBusy,
                                leadingIcon = {
                                    Icon(
                                        imageVector = WhimSafeIcons.AiQuickChip,
                                        contentDescription = null,
                                        tint = WhimSafeVisualTokens.CyanAccent
                                    )
                                },
                                label = { Text(chip.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = questionInput,
                        onValueChange = { questionInput = it },
                        label = { Text("Ask about your finances") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            onAskQuestion(questionInput)
                            questionInput = ""
                        },
                        enabled = questionInput.isNotBlank() && !state.isAiBusy,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Ask On-Device AI")
                    }
                    state.aiChatResponse?.let { reply ->
                        val primaryBadgeColor = when (reply.riskProfile) {
                            AiRiskProfile.RISK_AVERSE -> EmeraldPrimary
                            AiRiskProfile.MEDIUM_RISK -> WhimSafeVisualTokens.CyanAccent
                            AiRiskProfile.HIGH_RISK -> AmberCaution
                        }
                        HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Primary • ${reply.riskProfile.label}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = WhimSafeVisualTokens.DeepBlueHero,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(primaryBadgeColor)
                                    .padding(horizontal = 8.dp, vertical = 2.dp)
                            )
                            Text(
                                text = "${reply.latencyMs}ms",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text(reply.answer, style = MaterialTheme.typography.bodyMedium)
                        Text(
                            reply.engineUsed +
                                if (reply.routingReason.isNotBlank()) " • ${reply.routingReason}" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        // "Get a Second Opinion" button & inline alternative risk-model picker
                        OutlinedButton(
                            onClick = { showSecondOpinionPicker = !showSecondOpinionPicker },
                            enabled = !state.isAiBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
                        ) {
                            Icon(
                                imageVector = WhimSafeIcons.SecondOpinion,
                                contentDescription = null,
                                tint = WhimSafeVisualTokens.CyanAccent
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(if (showSecondOpinionPicker) "Hide Second Opinion Models" else "Get a Second Opinion")
                        }

                        AnimatedVisibility(visible = showSecondOpinionPicker) {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Text(
                                    text = "Compare this exact question under another recommendation model:",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                reply.riskProfile.otherProfiles().forEach { altProfile ->
                                    OutlinedButton(
                                        onClick = {
                                            showSecondOpinionPicker = false
                                            onRequestSecondOpinion(altProfile)
                                        },
                                        enabled = !state.isAiBusy,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(modifier = Modifier.fillMaxWidth()) {
                                            Text(altProfile.label, fontWeight = FontWeight.SemiBold)
                                            Text(
                                                text = altProfile.tagline,
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        // Side-by-side / stacked Second Opinion comparison card
                        state.secondOpinionResponse?.let { second ->
                            val secondBadgeColor = when (second.riskProfile) {
                                AiRiskProfile.RISK_AVERSE -> EmeraldPrimary
                                AiRiskProfile.MEDIUM_RISK -> WhimSafeVisualTokens.CyanAccent
                                AiRiskProfile.HIGH_RISK -> AmberCaution
                            }
                            val thirdProfile = AiRiskProfile.entries.firstOrNull {
                                it != reply.riskProfile && it != second.riskProfile
                            }
                            Card(
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f)
                                ),
                                shape = RoundedCornerShape(12.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Second Opinion • ${second.riskProfile.label}",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = WhimSafeVisualTokens.DeepBlueHero,
                                            modifier = Modifier
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(secondBadgeColor)
                                                .padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                        Text(
                                            text = "${second.latencyMs}ms",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(second.answer, style = MaterialTheme.typography.bodyMedium)
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (thirdProfile != null) {
                                            TextButton(
                                                onClick = { onRequestSecondOpinion(thirdProfile) },
                                                enabled = !state.isAiBusy
                                            ) {
                                                Text("Try ${thirdProfile.label}")
                                            }
                                        }
                                        TextButton(
                                            onClick = { onSelectRiskProfile(second.riskProfile) },
                                            enabled = state.settings.aiRiskProfile != second.riskProfile
                                        ) {
                                            Text(
                                                if (state.settings.aiRiskProfile == second.riskProfile) "Current Default" else "Set as Default"
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
