// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.domain.CoolOffPolicy
import com.whimsafe.app.domain.ImpulseEvaluation
import com.whimsafe.app.domain.ImpulseVerdict
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.ui.components.InfoTooltipButton
import com.whimsafe.app.ui.components.MetricPill
import com.whimsafe.app.ui.components.SectionHeader
import com.whimsafe.app.ui.components.WaterfallRow
import com.whimsafe.app.ui.components.WhimSafeIcons
import com.whimsafe.app.ui.components.WhimSafeVisualTokens
import com.whimsafe.app.ui.components.maskedCurrency
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.AmberContainer
import com.whimsafe.app.ui.theme.CoralContainer
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldContainer
import com.whimsafe.app.ui.theme.EmeraldDark
import com.whimsafe.app.ui.theme.EmeraldPrimary
import com.whimsafe.app.ui.theme.OnEmeraldContainer
import com.whimsafe.app.ui.viewmodel.WhimSafeUiState
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

@Composable
fun HomeScreen(
    state: WhimSafeUiState,
    onEvaluateImpulse: (String) -> ImpulseEvaluation,
    onEvaluateImpulseCents: (Long) -> ImpulseEvaluation,
    onConfirmBuy: (String, Long, Long, String) -> Unit,
    onSkipAndSave: (String, Long, String) -> Unit,
    onParkCoolOff: (String, Long, Long?, String) -> Unit,
    onBuyCoolOffItem: (CoolOffItemEntity, Long, String) -> Unit,
    onSkipCoolOffItem: (CoolOffItemEntity) -> Unit,
    onToggleWaterfall: () -> Unit,
    onSavePaydaySchedule: (PaydayScheduleType, String, Boolean, Int) -> Unit
) {
    var impulsePriceText by remember { mutableStateOf("") }
    var impulseItemName by remember { mutableStateOf("") }
    var showPaydaySheet by remember { mutableStateOf(false) }
    var warningCoolOffPurchase by remember { mutableStateOf<Pair<CoolOffItemEntity, ImpulseEvaluation>?>(null) }

    val evaluation = remember(impulsePriceText, state.breakdown, state.debts) {
        onEvaluateImpulse(impulsePriceText)
    }

    val savedByResisting = state.impulseDecisions.filter { it.skippedAndSaved }.sumOf { it.amountCents }
    val totalWaterfallDeductionsCents = state.breakdown.accountReservesCents +
        state.breakdown.unpaidBillsCents +
        state.breakdown.unpaidDebtMinimumsCents +
        state.breakdown.remainingNeedsBudgetCents +
        state.breakdown.savingsGoalDeductionsCents +
        state.breakdown.safetyCushionCents

    val nowEpochMs = System.currentTimeMillis()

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
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "SAFE TO SPEND ON A WHIM",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White.copy(alpha = 0.8f)
                        )
                        InfoTooltipButton(
                            title = "What Is Whim Balance?",
                            explanation = "Your Whim Balance is the exact cash you can spend guilt-free right now. WhimSafe automatically subtracts unpaid recurring bills, debt minimums, account minimum reserves, remaining Needs budgets, active savings goals, and your personal safety cushion."
                        )
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = maskedCurrency(state.breakdown.safeToSpendWhimCents),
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
                            value = "${maskedCurrency(state.breakdown.dailyWhimAllowanceCents)}/day",
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                            modifier = Modifier.weight(1f)
                        )
                        val paydayBadge = when {
                            state.paydayCountdown.adjustedFromWeekend -> "Auto • Fri"
                            state.paydayCountdown.isAutoComputed -> "Auto"
                            else -> "Manual"
                        }
                        MetricPill(
                            label = "Until Payday",
                            value = "${state.breakdown.daysUntilPayday} days",
                            containerColor = Color.White.copy(alpha = 0.16f),
                            contentColor = Color.White,
                            badgeText = paydayBadge,
                            modifier = Modifier.weight(1f),
                            onClick = { showPaydaySheet = true }
                        )
                    }
                }
            }
        }

        // 2. INSTANT "CAN I AFFORD THIS?" IMPULSE CHECKER (#1 Quick Chips + #2 Cool-Off)
        item {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Can I Afford This Impulse Buy?",
                        subtitle = "One-tap quick amounts or type any price — no app-hopping."
                    )

                    // #1 Quick-Amount Impulse Chips ($10 / $25 / $50 / $100)
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(WhimSafeVisualTokens.QuickImpulseAmountsDollars) { dollars ->
                            val chipText = dollars.toString()
                            val isSelected = impulsePriceText == chipText
                            FilterChip(
                                selected = isSelected,
                                onClick = {
                                    // Tapping the active chip clears it; tapping another populates Price ($)
                                    impulsePriceText = if (isSelected) "" else chipText
                                },
                                label = { Text("$$dollars", fontWeight = FontWeight.SemiBold) },
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = WhimSafeVisualTokens.CyanAccent.copy(alpha = 0.22f),
                                    selectedLabelColor = MaterialTheme.colorScheme.onSurface
                                )
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        // Price input intentionally remains visible during Privacy Mask so user sees what they type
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
                            ImpulseVerdict.SAFE_YES -> Triple(EmeraldContainer, OnEmeraldContainer, WhimSafeIcons.VerdictSafe)
                            ImpulseVerdict.CAUTION_TIGHT -> Triple(AmberContainer, Color(0xFF78350F), WhimSafeIcons.VerdictCaution)
                            ImpulseVerdict.WAIT_NO -> Triple(CoralContainer, Color(0xFF7F1D1D), WhimSafeIcons.VerdictWait)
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
                                    text = "After purchase: ${maskedCurrency(evaluation.remainingWhimAfterCents)} left • " +
                                        String.format(Locale.US, "%.1f", evaluation.equivalentDaysOfWhim) + " days of whim allowance",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = fg
                                )
                                if (evaluation.annualDebtInterestSavedIfRedirectedCents > 0L && evaluation.highestAprDebtName != null) {
                                    Text(
                                        text = "Opportunity cost: Putting this on ${evaluation.highestAprDebtName} saves ~${maskedCurrency(evaluation.annualDebtInterestSavedIfRedirectedCents)}/yr in interest.",
                                        style = MaterialTheme.typography.labelMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = fg
                                    )
                                }
                            }
                        }

                        // 360dp-safe ergonomic action bar: primary Buy & Log + 2-column Cool Off 24h / Skip & Save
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
                            modifier = Modifier.fillMaxWidth().heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
                        ) {
                            Text(text = "Buy & Log")
                        }
                        if (acct == null) {
                            Text(
                                text = "Add a checking or cash account with free cash to log a purchase.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    onParkCoolOff(
                                        impulseItemName,
                                        evaluation.amountCents,
                                        acct?.id,
                                        acct?.name ?: "None"
                                    )
                                    impulsePriceText = ""
                                    impulseItemName = ""
                                },
                                modifier = Modifier.weight(1f).heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
                            ) {
                                Text(text = "Cool Off 24h")
                            }
                            OutlinedButton(
                                onClick = {
                                    onSkipAndSave(impulseItemName, evaluation.amountCents, acct?.name ?: "None")
                                    impulsePriceText = ""
                                    impulseItemName = ""
                                },
                                modifier = Modifier.weight(1f).heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
                            ) {
                                Text(text = "Skip & Save")
                            }
                        }
                    }
                }
            }
        }

        // 2B. 24-HOUR COOL-OFF WISHLIST (#2) — collapses cleanly to zero height when empty
        if (state.coolOffItems.isNotEmpty()) {
            item {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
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
                                    imageVector = WhimSafeIcons.CoolOff,
                                    contentDescription = "Cool-Off Wishlist",
                                    tint = WhimSafeVisualTokens.CyanAccent
                                )
                                Text("24-Hour Cool-Off Wishlist", style = MaterialTheme.typography.titleMedium)
                            }
                            Text(
                                text = "${state.coolOffItems.size} cooling off",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.SemiBold,
                                color = WhimSafeVisualTokens.CyanAccent
                            )
                        }
                        Text(
                            text = "Parked urges do not deduct from your Whim Balance until you buy.",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        state.coolOffItems.forEach { item ->
                            val isReady = item.isReadyToDecide(nowEpochMs)
                            val countdownLabel = CoolOffPolicy.formatCountdown(item, nowEpochMs)
                            HorizontalDivider()
                            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(item.itemName, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                                        Text(
                                            text = countdownLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isReady) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isReady) WhimSafeVisualTokens.CyanAccent else MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = maskedCurrency(item.amountCents),
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = {
                                            // Re-evaluate against LIVE Whim Balance before buying (#2 rule conflict guard)
                                            val liveEval = onEvaluateImpulseCents(item.amountCents)
                                            val liveAcct = liveEval.recommendedAccount?.account
                                            if (liveEval.verdict == ImpulseVerdict.WAIT_NO || liveAcct == null) {
                                                warningCoolOffPurchase = item to liveEval
                                            } else {
                                                onBuyCoolOffItem(item, liveAcct.id, liveAcct.name)
                                            }
                                        },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Buy Now")
                                    }
                                    TextButton(
                                        onClick = { onSkipCoolOffItem(item) },
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        Text("Skip & Save")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // 3. COLLAPSIBLE BALANCE BREAKDOWN WATERFALL (#7 — defaults collapsed)
        item {
            val isExpanded = state.settings.waterfallExpanded
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(16.dp)) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = WhimSafeVisualTokens.MinTouchTarget)
                            .clickable(onClick = onToggleWaterfall),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Balance Breakdown", style = MaterialTheme.typography.titleMedium)
                            Text(
                                text = if (isExpanded) {
                                    "How your safe-to-spend number is calculated"
                                } else {
                                    "-${maskedCurrency(totalWaterfallDeductionsCents)} reserved • 7 items"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (isExpanded) WhimSafeIcons.CollapseWaterfall else WhimSafeIcons.ExpandWaterfall,
                            contentDescription = if (isExpanded) "Collapse balance breakdown" else "Expand balance breakdown",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    AnimatedVisibility(visible = isExpanded) {
                        Column(modifier = Modifier.padding(top = 8.dp)) {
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
            }
        }

        // 4. WHICH ACCOUNT TO USE RIGHT NOW (Visible above the fold when waterfall is collapsed!)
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
                            text = "${cushion.account.institution} • Total ${maskedCurrency(cushion.account.balanceCents)} " +
                                "(Earmarked ${maskedCurrency(cushion.earmarkedBillsCents + cushion.account.reservedCents)})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = maskedCurrency(cushion.freeToSpendCents),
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
                            text = "Saved by Resisting Impulses",
                            style = MaterialTheme.typography.titleMedium,
                            color = OnEmeraldContainer
                        )
                        Text(
                            text = maskedCurrency(savedByResisting),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = OnEmeraldContainer
                        )
                    }
                }
            }
        }
    }

    // Live re-evaluation warning dialog if Whim Balance dropped since parking a Cool-Off item (#2)
    warningCoolOffPurchase?.let { (item, liveEval) ->
        val fallbackAcct = liveEval.recommendedAccount?.account
            ?: state.accounts.firstOrNull { it.type == com.whimsafe.app.data.local.AccountType.CHECKING }
            ?: state.accounts.firstOrNull()
        AlertDialog(
            onDismissRequest = { warningCoolOffPurchase = null },
            title = { Text("Budget Tighter Since Parking") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${liveEval.headline}: ${liveEval.detail}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "Remaining Whim Balance after buying ${item.itemName}: ${maskedCurrency(liveEval.remainingWhimAfterCents)}",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = CoralDanger
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (fallbackAcct != null) {
                            onBuyCoolOffItem(item, fallbackAcct.id, fallbackAcct.name)
                        }
                        warningCoolOffPurchase = null
                    },
                    enabled = fallbackAcct != null,
                    colors = ButtonDefaults.buttonColors(containerColor = CoralDanger)
                ) {
                    Text("Buy Anyway")
                }
            },
            dismissButton = {
                TextButton(onClick = { warningCoolOffPurchase = null }) {
                    Text("Keep Waiting")
                }
            }
        )
    }

    // Auto-Countdown Payday Schedule Dialog (#5)
    if (showPaydaySheet) {
        PaydayScheduleDialog(
            state = state,
            onSave = { scheduleType, anchorIso, adjustWeekends, manualDays ->
                onSavePaydaySchedule(scheduleType, anchorIso, adjustWeekends, manualDays)
                showPaydaySheet = false
            },
            onDismiss = { showPaydaySheet = false }
        )
    }
}

@Composable
private fun PaydayScheduleDialog(
    state: WhimSafeUiState,
    onSave: (PaydayScheduleType, String, Boolean, Int) -> Unit,
    onDismiss: () -> Unit
) {
    var scheduleType by remember { mutableStateOf(state.settings.paydayScheduleType) }
    var anchorIso by remember {
        mutableStateOf(
            state.settings.paydayAnchorDateIso.ifBlank { LocalDate.now().plusDays(state.settings.daysUntilNextPayday.toLong()).toString() }
        )
    }
    var adjustWeekends by remember { mutableStateOf(state.settings.adjustPaydayForWeekends) }
    var manualDaysText by remember { mutableStateOf(state.settings.daysUntilNextPayday.toString()) }

    val anchorError = if (scheduleType == PaydayScheduleType.MANUAL) {
        null
    } else {
        PaydayCountdownCalculator.validateAnchorDate(anchorIso)
    }
    val manualDays = manualDaysText.toIntOrNull()?.coerceIn(1, 31) ?: state.settings.daysUntilNextPayday

    val previewSettings = state.settings.copy(
        paydayScheduleType = scheduleType,
        paydayAnchorDateIso = if (scheduleType == PaydayScheduleType.MANUAL) "" else anchorIso,
        adjustPaydayForWeekends = adjustWeekends,
        daysUntilNextPayday = manualDays
    )
    val previewResult = remember(previewSettings) {
        PaydayCountdownCalculator.compute(LocalDate.now(), previewSettings)
    }
    val dateFormatter = remember { DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Payday Auto-Countdown") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    "Choose how often you get paid so your Daily Whim Limit updates automatically every morning.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(PaydayScheduleType.entries) { type ->
                        FilterChip(
                            selected = scheduleType == type,
                            onClick = { scheduleType = type },
                            label = { Text(type.label) }
                        )
                    }
                }

                if (scheduleType == PaydayScheduleType.MANUAL) {
                    OutlinedTextField(
                        value = manualDaysText,
                        onValueChange = { manualDaysText = it.filter { ch -> ch.isDigit() }.take(2) },
                        label = { Text("Days until next payday (1-31)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else {
                    OutlinedTextField(
                        value = anchorIso,
                        onValueChange = { anchorIso = it },
                        label = { Text("Anchor Payday Date (YYYY-MM-DD)") },
                        isError = anchorError != null,
                        supportingText = anchorError?.let { err -> { Text(err) } },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Roll weekend paydays to Friday", style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "Standard ACH behavior for Sat/Sun paydays",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = adjustWeekends, onCheckedChange = { adjustWeekends = it })
                    }
                }

                // Live Intermediate Preview Card
                Card(
                    colors = CardDefaults.cardColors(containerColor = EmeraldContainer),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = if (previewResult.isAutoComputed && previewResult.nextPaydayDate != null) {
                                "Next payday: ${previewResult.nextPaydayDate.format(dateFormatter)} • ${previewResult.effectiveDaysUntilPayday} days"
                            } else {
                                "Manual countdown: ${previewResult.effectiveDaysUntilPayday} days"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = OnEmeraldContainer
                        )
                        if (previewResult.adjustedFromWeekend) {
                            Text(
                                text = "Weekend adjusted to Friday",
                                style = MaterialTheme.typography.labelSmall,
                                color = OnEmeraldContainer
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { onSave(scheduleType, anchorIso, adjustWeekends, manualDays) },
                enabled = anchorError == null
            ) {
                Text("Save Schedule")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
