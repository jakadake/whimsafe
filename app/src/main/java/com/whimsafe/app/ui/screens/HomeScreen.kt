// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.ui.components.MetricPill
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.WaterfallRow
import com.whimsafe.app.ui.components.formatCurrency
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.AmberContainer
import com.whimsafe.app.ui.theme.CoralContainer
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldDark
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState
import java.util.Locale

@Composable
fun HomeScreen(
    state: WhimSafeUiState,
    onEvaluateImpulse: (String) -> com.whimsafe.app.domain.ImpulseEvaluation,
    onConfirmBuy: (String, Long, Long, String) -> Unit,
    onSkipAndSave: (String, Long, String) -> Unit
) {
    var impulsePriceText by remember { mutableStateOf("") }
    var impulseItemName by remember { mutableStateOf("") }
    val evaluation = remember(impulsePriceText, state.breakdown, state.debts) {
        onEvaluateImpulse(impulsePriceText)
    }

    val savedByResisting = state.impulseDecisions.filter { it.skippedAndSaved }.sumOf { it.amountCents }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // 1. HERO CARD: SAFE TO SPEND ON A WHIM
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = EmeraldDark)
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Text(
                        text = "SAFE TO SPEND ON A WHIM",
                        style = MaterialTheme.typography.labelMedium,
                        color = Color.White.copy(alpha = 0.8f)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = formatCurrency(state.breakdown.safeToSpendWhimCents),
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        MetricPill(
                            label = "Daily Whim Limit",
                            value = "${formatCurrency(state.breakdown.dailyWhimAllowanceCents)}/day",
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        )
                        MetricPill(
                            label = "Until Payday",
                            value = "${state.breakdown.daysUntilPayday} days",
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White
                        )
                    }
                }
            }
        }

        // 2. INSTANT "CAN I AFFORD THIS?" IMPULSE CHECKER
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Can I Afford This Impulse Buy?",
                        subtitle = "Instant check across all accounts — no app-hopping."
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = impulsePriceText,
                            onValueChange = { impulsePriceText = it.filter { ch -> ch.isDigit() || ch == '.' } },
                            label = { Text("Price ($)") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            modifier = Modifier.weight(0.42f)
                        )
                        OutlinedTextField(
                            value = impulseItemName,
                            onValueChange = { impulseItemName = it },
                            label = { Text("What is it? (optional)") },
                            singleLine = true,
                            modifier = Modifier.weight(0.58f)
                        )
                    }

                    if (evaluation.amountCents > 0L) {
                        val (bg, fg, icon) = when (evaluation.verdict) {
                            ImpulseVerdict.SAFE_YES -> Triple(EmeraldContainer, OnEmeraldContainer, Icons.Default.CheckCircle)
                            ImpulseVerdict.CAUTION_TIGHT -> Triple(AmberContainer, Color(0xFF78350F), Icons.Default.Warning)
                            ImpulseVerdict.WAIT_NO -> Triple(CoralContainer, Color(0xFF7F1D1D), Icons.Default.Shield)
                        }

                        Card(
                            colors = CardDefaults.cardColors(containerColor = bg),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Icon(imageVector = icon, contentDescription = null, tint = fg)
                                    Text(text = evaluation.headline, style = MaterialTheme.typography.titleMedium, color = fg)
                                }
                                Text(text = evaluation.detail, style = MaterialTheme.typography.bodyMedium, color = fg)
                                Text(
                                    text = "After purchase: ${formatCurrency(evaluation.remainingWhimAfterCents)} left • " +
                                        String.format(Locale.US, "%.1f", evaluation.equivalentDaysOfWhim) + " days of whim allowance",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fg
                                )
                                if (evaluation.annualDebtInterestSavedIfRedirectedCents > 0L && evaluation.highestAprDebtName != null) {
                                    Text(
                                        text = "Opportunity cost: Putting this on ${evaluation.highestAprDebtName} saves ~${formatCurrency(evaluation.annualDebtInterestSavedIfRedirectedCents)}/yr in interest.",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fg
                                    )
                                }
                            }
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            val acct = evaluation.recommendedAccount?.account
                            Button(
                                onClick = {
                                    if (acct != null) {
                                        onConfirmBuy(impulseItemName, evaluation.amountCents, acct.id, acct.name)
                                        impulsePriceText = ""
                                        impulseItemName = ""
                                    }
                                },
                                enabled = acct != null,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = if (evaluation.verdict == ImpulseVerdict.WAIT_NO) CoralDanger else EmeraldPrimary
                                ),
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Buy & Log")
                            }
                            OutlinedButton(
                                onClick = {
                                    onSkipAndSave(impulseItemName, evaluation.amountCents, acct?.name ?: "None")
                                    impulsePriceText = ""
                                    impulseItemName = ""
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Skip & Save")
                            }
                        }
                    }
                }
            }
        }

        // 3. TRANSPARENT BALANCE BREAKDOWN WATERFALL
        item {
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    SectionHeader(
                        title = "Balance Breakdown",
                        subtitle = "How your safe-to-spend number is calculated"
                    )
                    WaterfallRow("Spendable Liquid Cash", state.breakdown.totalLiquidCashCents)
                    WaterfallRow("Account Minimum Reserves", state.breakdown.accountReservesCents, isDeduction = true)
                    WaterfallRow("Upcoming Unpaid Bills", state.breakdown.unpaidBillsCents, isDeduction = true)
                    WaterfallRow("Minimum Debt Payments", state.breakdown.unpaidDebtMinimumsCents, isDeduction = true)
                    WaterfallRow("Remaining Needs Budget", state.breakdown.remainingNeedsBudgetCents, isDeduction = true)
                    WaterfallRow("Savings Goal Allocations", state.breakdown.savingsGoalDeductionsCents, isDeduction = true)
                    WaterfallRow("Personal Safety Cushion", state.breakdown.safetyCushionCents, isDeduction = true)
                    HorizontalDivider(modifier = Modifier.padding(vertical = 8.dp))
                    WaterfallRow(
                        label = "Safe to Spend on a Whim",
                        amountCents = state.breakdown.safeToSpendWhimCents,
                        isResult = true,
                        accentColor = if (state.breakdown.safeToSpendWhimCents > 0L) EmeraldPrimary else CoralDanger
                    )
                }
            }
        }

        // 4. WHICH ACCOUNT TO USE RIGHT NOW
        item {
            SectionHeader(
                title = "Free Cash by Account",
                subtitle = "Un-earmarked balance available right now"
            )
        }
        items(state.breakdown.accountCushions, key = { it.account.id }) { cushion ->
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(text = cushion.account.name, style = MaterialTheme.typography.titleMedium)
                        Text(
                            text = "${cushion.account.institution} • Total ${formatCurrency(cushion.account.balanceCents)} " +
                                "(Earmarked ${formatCurrency(cushion.earmarkedBillsCents + cushion.account.reservedCents)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = formatCurrency(cushion.freeToSpendCents),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (cushion.freeToSpendCents > 0L) EmeraldPrimary else AmberCaution
                    )
                }
            }
        }

        if (savedByResisting > 0L) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Saved by resisting impulses",
                            style = MaterialTheme.typography.titleMedium,
                            color = OnEmeraldContainer
                        )
                        Text(
                            text = formatCurrency(savedByResisting),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnEmeraldContainer
                        )
                    }
                }
            }
        }
    }
}
