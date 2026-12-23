// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.domain.RegionalDateFormatter
import com.whimsafe.app.domain.RegionalDateOrder
import com.whimsafe.app.domain.RegionalSecurityProfile
import com.whimsafe.app.security.PasswordAuditReport
import com.whimsafe.app.security.PasswordStrengthTier
import com.whimsafe.app.ui.theme.AmberCaution
import com.whimsafe.app.ui.theme.CoralDanger
import com.whimsafe.app.ui.theme.EmeraldPrimary
import kotlin.math.roundToLong

/**
 * Pure-Kotlin helper parsing user-entered currency text (tolerating `$`, `£`, `€`, commas, spaces)
 * into cents, returning `null` for blank or unparseable input so backspacing to empty never snaps
 * back to `"0.0"`.
 */
fun parseCurrencyInputToCents(raw: String): Long? {
    val cleaned = raw.trim()
        .replace("$", "")
        .replace("£", "")
        .replace("€", "")
        .replace("¥", "")
        .replace(",", "")
        .replace(" ", "")
    if (cleaned.isEmpty()) return null
    val parsed = cleaned.toDoubleOrNull() ?: return null
    if (parsed < 0.0) return null
    return (parsed * 100.0).roundToLong()
}

/** Filters decimal currency input cleanly while allowing empty string and up to 2 fractional digits. */
fun sanitizeDecimalInput(raw: String): String {
    val sb = StringBuilder()
    var seenDot = false
    var fracDigits = 0
    for (ch in raw) {
        when {
            ch in '0'..'9' -> {
                if (!seenDot) {
                    if (sb.length < 10) sb.append(ch)
                } else if (fracDigits < 2) {
                    sb.append(ch)
                    fracDigits++
                }
            }
            ch == '.' && !seenDot -> {
                seenDot = true
                sb.append('.')
            }
        }
    }
    return sb.toString()
}

/**
 * App-wide mobile UX modifier: tapping any non-interactive background area immediately clears
 * active text-field focus and collapses the soft keyboard without intercepting button clicks.
 */
fun Modifier.dismissKeyboardOnTapOutside(): Modifier = composed {
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    this.pointerInput(Unit) {
        detectTapGestures(onTap = {
            focusManager.clearFocus(force = true)
            keyboard?.hide()
        })
    }
}

/**
 * Mobile-friendly tappable `?` info button (48dp touch target) that opens a plain-English
 * explanation popover — designed for touchscreens where desktop hover tooltips do not exist.
 */
@Composable
fun InfoTooltipButton(
    title: String,
    explanation: String,
    modifier: Modifier = Modifier
) {
    var open by remember { mutableStateOf(false) }
    IconButton(
        onClick = { open = true },
        modifier = modifier.sizeIn(minWidth = 40.dp, minHeight = 40.dp)
    ) {
        Icon(
            imageVector = WhimSafeIcons.HelpTooltip,
            contentDescription = "Explain $title",
            tint = WhimSafeVisualTokens.CyanAccent,
            modifier = Modifier.size(20.dp)
        )
    }
    if (open) {
        AlertDialog(
            onDismissRequest = { open = false },
            title = { Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold) },
            text = { Text(explanation, style = MaterialTheme.typography.bodyMedium) },
            confirmButton = {
                TextButton(onClick = { open = false }) { Text("Got it") }
            }
        )
    }
}

/**
 * Custom [VisualTransformation] that auto-inserts regional `/` separators for digits-only DOB entry
 * (`04151992` -> `04/15/1992` in MDY/DMY, `19920415` -> `1992/04/15` in YMD) with exact cursor
 * mapping so backspacing across slashes feels completely natural.
 */
private class RegionalDobVisualTransformation(
    private val order: RegionalDateOrder
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val raw = RegionalDateFormatter.sanitizeDigits(text.text)
        val formatted = RegionalDateFormatter.formatDigitsWithSlashes(raw, order)
        val (firstSlash, secondSlash) = when (order) {
            RegionalDateOrder.MDY, RegionalDateOrder.DMY -> 2 to 4
            RegionalDateOrder.YMD -> 4 to 6
        }

        val mapping = object : OffsetMapping {
            override fun originalToTransformed(offset: Int): Int {
                val clamped = offset.coerceIn(0, raw.length)
                return when {
                    clamped <= firstSlash -> clamped
                    clamped <= secondSlash -> clamped + 1
                    else -> clamped + 2
                }.coerceAtMost(formatted.length)
            }

            override fun transformedToOriginal(offset: Int): Int {
                val clamped = offset.coerceIn(0, formatted.length)
                return when {
                    clamped <= firstSlash -> clamped
                    clamped <= secondSlash + 1 -> clamped - 1
                    else -> clamped - 2
                }.coerceIn(0, raw.length)
            }
        }
        return TransformedText(AnnotatedString(formatted), mapping)
    }
}

/**
 * Digits-only Regional Date of Birth text field:
 * - User types digits only (e.g. `04151992`); slashes auto-fill per system region (`MM/DD/YYYY` in US).
 * - Runs a live keystroke sweep catching invalid months/days/underage dates before form submit.
 * - Internally converts valid entries to ISO-8601 (`YYYY-MM-DD`) for encrypted SQLCipher storage.
 */
@Composable
fun RegionalDobTextField(
    rawDigits: String,
    onRawDigitsChange: (String) -> Unit,
    profile: RegionalSecurityProfile,
    modifier: Modifier = Modifier
) {
    val audit = remember(rawDigits, profile.dateOrder) {
        RegionalDateFormatter.validateLiveDobDigits(rawDigits, profile.dateOrder)
    }
    val visualTransformation = remember(profile.dateOrder) {
        RegionalDobVisualTransformation(profile.dateOrder)
    }
    val showError = rawDigits.isNotEmpty() && !audit.isValid &&
        (audit.isComplete || audit.helperOrErrorMessage.contains("must be", ignoreCase = true))

    OutlinedTextField(
        value = rawDigits,
        onValueChange = { onRawDigitsChange(RegionalDateFormatter.sanitizeDigits(it)) },
        label = { Text("Date of Birth (${profile.dateOrder.patternLabel})") },
        placeholder = {
            Text(
                text = "e.g. ${profile.dateOrder.exampleFormatted} (digits only)",
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        },
        visualTransformation = visualTransformation,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        singleLine = true,
        isError = showError,
        trailingIcon = {
            InfoTooltipButton(
                title = "Regional Date of Birth",
                explanation = "Enter 8 digits in your region's format (${profile.dateOrder.patternLabel}, e.g. ${profile.dateOrder.exampleFormatted}). " +
                    "Slashes are added automatically. WhimSafe stores your DOB internally in standard ISO format (YYYY-MM-DD) inside your local encrypted vault."
            )
        },
        supportingText = {
            val color = when {
                audit.isValid -> EmeraldPrimary
                showError -> CoralDanger
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            }
            Text(
                text = if (audit.isValid) "✓ ${audit.helperOrErrorMessage}" else audit.helperOrErrorMessage,
                color = color,
                style = MaterialTheme.typography.labelSmall
            )
        },
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Decoupled currency text field that NEVER traps `"0.0"` on backspace, allows clearing to empty `""`,
 * displays a crisp faded example placeholder, and optionally includes a tappable `?` tooltip.
 */
@Composable
fun CurrencyInputField(
    rawText: String,
    onRawTextChange: (String) -> Unit,
    label: String,
    placeholderExample: String,
    currencySymbol: String = "$",
    tooltipTitle: String? = null,
    tooltipBody: String? = null,
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = rawText,
        onValueChange = { onRawTextChange(sanitizeDecimalInput(it)) },
        label = { Text(label) },
        prefix = { Text(currencySymbol) },
        placeholder = {
            Text(
                text = placeholderExample,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
            )
        },
        trailingIcon = if (tooltipTitle != null && tooltipBody != null) {
            { InfoTooltipButton(title = tooltipTitle, explanation = tooltipBody) }
        } else null,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        singleLine = true,
        modifier = modifier.fillMaxWidth()
    )
}

/**
 * Real-time Vault Password auto-verification sweep card:
 * Displays a live strength bar and rule-by-rule green/red checklist as the user types so
 * invalid passwords are rejected immediately before ever tapping Submit/Continue.
 */
@Composable
fun LivePasswordAuditCard(
    audit: PasswordAuditReport,
    hasTypedPassword: Boolean,
    hasTypedConfirm: Boolean,
    modifier: Modifier = Modifier
) {
    val barColor = when (audit.strengthTier) {
        PasswordStrengthTier.EMPTY -> MaterialTheme.colorScheme.outlineVariant
        PasswordStrengthTier.WEAK -> CoralDanger
        PasswordStrengthTier.FAIR -> AmberCaution
        PasswordStrengthTier.STRONG -> WhimSafeVisualTokens.CyanAccent
        PasswordStrengthTier.VAULT_GRADE -> EmeraldPrimary
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
    ) {
        Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = audit.strengthTier.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = if (hasTypedPassword) barColor else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            LinearProgressIndicator(
                progress = { audit.strengthTier.fraction },
                color = barColor,
                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
            )

            // 2-column compact live checklist
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PasswordRuleLine("${audit.minLength}+ characters", audit.meetsMinLength, hasTypedPassword)
                    PasswordRuleLine("Uppercase (A–Z)", audit.hasUppercase, hasTypedPassword)
                    PasswordRuleLine("Lowercase (a–z)", audit.hasLowercase, hasTypedPassword)
                    PasswordRuleLine("Number (0–9)", audit.hasDigit, hasTypedPassword)
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    PasswordRuleLine("Symbol (!@#\$%)", audit.hasSymbol, hasTypedPassword)
                    if (hasTypedPassword && !audit.noWeakPattern) {
                        Text(
                            text = "⚠ Common pattern (advisory)",
                            style = MaterialTheme.typography.labelSmall,
                            color = AmberCaution
                        )
                    } else {
                        PasswordRuleLine("No weak pattern", audit.noWeakPattern, hasTypedPassword)
                    }
                    PasswordRuleLine("No username reuse", audit.noUsernameOverlap, hasTypedPassword)
                    PasswordRuleLine("Passwords match", audit.matchesConfirm, hasTypedConfirm)
                }
            }
            if (hasTypedPassword && audit.advisoryWarning != null) {
                Text(
                    text = "⚠ ${audit.advisoryWarning}",
                    style = MaterialTheme.typography.labelSmall,
                    color = AmberCaution
                )
            }
        }
    }
}

@Composable
private fun PasswordRuleLine(label: String, passed: Boolean, active: Boolean) {
    val color = when {
        passed && active -> EmeraldPrimary
        !passed && active -> CoralDanger
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    val prefix = when {
        passed && active -> "✓"
        !passed && active -> "✗"
        else -> "•"
    }
    Text(
        text = "$prefix $label",
        style = MaterialTheme.typography.labelSmall,
        color = color
    )
}

/**
 * Interactive, visual Budget Strategy selector used in BOTH Initial Setup (Step 3) and Local AI.
 * Displays unmistakable selection states, plain-English explanations, a 4-segment visual
 * allocation bar, and live dollar-per-month previews that visibly shift when switching options.
 */
@Composable
fun BudgetStrategySelectorCard(
    selected: BudgetStrategy,
    onSelect: (BudgetStrategy) -> Unit,
    monthlyIncomeCents: Long,
    monthlyBillsCents: Long,
    currencySymbol: String = "$",
    modifier: Modifier = Modifier
) {
    val rawDiscretionary = (monthlyIncomeCents - monthlyBillsCents).coerceAtLeast(0L)
    val usingExamplePool = rawDiscretionary == 0L
    val previewPoolCents = if (usingExamplePool) 400_000L else rawDiscretionary
    val preview = selected.allocationPreview()

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Budgeting Strategy", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
            InfoTooltipButton(
                title = "How Budget Strategies Work",
                explanation = "After WhimSafe sets aside your fixed recurring bills and debt minimums, your leftover monthly income is split across Needs (groceries/gas), Fun & Whim, Emergency Savings, and Extra Debt Paydown. Tap each option to see the live split change."
            )
        }

        // 3 selectable strategy cards with unmistakable visual active state
        BudgetStrategy.entries.forEach { strat ->
            val isSelected = strat == selected
            val stratPreview = strat.allocationPreview()
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onSelect(strat) },
                shape = RoundedCornerShape(12.dp),
                border = if (isSelected) {
                    BorderStroke(2.dp, WhimSafeVisualTokens.CyanAccent)
                } else {
                    BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                },
                colors = CardDefaults.cardColors(
                    containerColor = if (isSelected) {
                        WhimSafeVisualTokens.DeepBlueHero.copy(alpha = 0.14f)
                    } else {
                        MaterialTheme.colorScheme.surface
                    }
                )
            ) {
                Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = strat.label,
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        if (isSelected) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = WhimSafeIcons.VerdictSafe,
                                    contentDescription = "Selected",
                                    tint = WhimSafeVisualTokens.CyanAccent,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = "Selected",
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = WhimSafeVisualTokens.CyanAccent
                                )
                            }
                        } else {
                            Text(
                                text = "Fun ${stratPreview.wantsPct}% • Debt ${stratPreview.extraDebtPct}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Text(
                        text = if (isSelected) stratPreview.explanation else strat.tagline,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Live 4-segment visual split bar + dollar preview for the currently selected strategy
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(12.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
        ) {
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = if (usingExamplePool) {
                        "Live Split Preview (Example ${currencySymbol}4,000/mo leftover pool):"
                    } else {
                        "Live Monthly Split (${formatCurrency(previewPoolCents)} after bills):"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                // Stacked horizontal color bar that visibly shifts when switching strategies
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                ) {
                    Box(modifier = Modifier.weight(preview.needsPct.toFloat()).height(10.dp).background(EmeraldPrimary))
                    Box(modifier = Modifier.weight(preview.wantsPct.toFloat()).height(10.dp).background(WhimSafeVisualTokens.CyanAccent))
                    Box(modifier = Modifier.weight(preview.savingsPct.toFloat()).height(10.dp).background(Color(0xFF6366F1)))
                    Box(modifier = Modifier.weight(preview.extraDebtPct.toFloat()).height(10.dp).background(AmberCaution))
                }

                val needsAmt = (previewPoolCents * preview.needsPct) / 100L
                val wantsAmt = (previewPoolCents * preview.wantsPct) / 100L
                val savingsAmt = (previewPoolCents * preview.savingsPct) / 100L
                val debtAmt = (previewPoolCents * preview.extraDebtPct) / 100L

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SplitLegendItem("Needs ${preview.needsPct}%", formatCurrency(needsAmt), EmeraldPrimary)
                    SplitLegendItem("Whim ${preview.wantsPct}%", formatCurrency(wantsAmt), WhimSafeVisualTokens.CyanAccent)
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    SplitLegendItem("Savings ${preview.savingsPct}%", formatCurrency(savingsAmt), Color(0xFF6366F1))
                    SplitLegendItem("Extra Debt ${preview.extraDebtPct}%", formatCurrency(debtAmt), AmberCaution)
                }
            }
        }
    }
}

@Composable
private fun SplitLegendItem(label: String, amount: String, dotColor: Color) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
        Box(modifier = Modifier.size(8.dp).clip(RoundedCornerShape(4.dp)).background(dotColor))
        Text("$label ($amount)", style = MaterialTheme.typography.labelSmall)
    }
}
