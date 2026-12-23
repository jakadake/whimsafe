// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.domain

import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.security.PasswordHasher
import java.time.LocalDate
import java.time.format.DateTimeParseException

enum class SetupStep(val index: Int, val title: String) {
    ACCOUNT_AND_PROFILE(0, "Create Account & Profile"),
    BANKS_AND_DOCUMENTS(1, "Link Banks or Import Statements"),
    INCOME_BILLS_BUDGETS(2, "Income, Bills & Spending Limits"),
    REVIEW_AND_FINISH(3, "Review & Encrypt Vault")
}

data class ProfileDraft(
    val fullName: String = "",
    val usernameOrEmail: String = "",
    val password: String = "",
    val confirmPassword: String = "",
    val dateOfBirthIso: String = "",
    val streetAddress: String = "",
    val city: String = "",
    val stateRegion: String = "",
    val postalCode: String = "",
    val country: String = "United States",
    val photoLocalPath: String? = null
)

data class SetupBillDraft(
    val name: String,
    val amountCents: Long,
    val dueDay: Int
)

data class InitialSetupState(
    val step: SetupStep = SetupStep.ACCOUNT_AND_PROFILE,
    val profile: ProfileDraft = ProfileDraft(),
    val startingCheckingName: String = "Primary Checking",
    val startingCheckingBank: String = "Manual Account",
    val startingCheckingBalanceCents: Long = 0L,
    val directBankSyncStatus: String = "WIP — Direct Open Banking sync coming in a future client/server release",
    val importedTransactions: List<TransactionEntity> = emptyList(),
    val importedBills: List<SetupBillDraft> = emptyList(),
    val monthlyNetIncomeCents: Long = 0L,
    val daysUntilNextPayday: Int = 14,
    val safetyCushionCents: Long = 20_000L,
    val monthlyWhimCapCents: Long = 30_000L,
    val budgetStrategy: BudgetStrategy = BudgetStrategy.BALANCED_50_30_20,
    val validationError: String? = null
)

object InitialSetupStateMachine {

    const val MAX_REASONABLE_CENTS = 10_000_000_000L // $100M sanity ceiling

    /** Validates ISO-8601 DOB (YYYY-MM-DD), real calendar date (incl. leap years), age 18..120. */
    fun validateDob(dobIso: String, today: LocalDate = LocalDate.now()): String? {
        val trimmed = dobIso.trim()
        if (!Regex("""^\d{4}-\d{2}-\d{2}$""").matches(trimmed)) {
            return "Enter date of birth as YYYY-MM-DD."
        }
        val parsed = try {
            LocalDate.parse(trimmed)
        } catch (_: DateTimeParseException) {
            return "Invalid calendar date for date of birth."
        }
        if (parsed.isAfter(today)) return "Date of birth cannot be in the future."
        if (parsed.isAfter(today.minusYears(18))) return "You must be at least 18 years old."
        if (parsed.isBefore(today.minusYears(120))) return "Enter a valid date of birth."
        return null
    }

    fun validateProfileStep(
        draft: ProfileDraft,
        today: LocalDate = LocalDate.now(),
        minPasswordLength: Int = PasswordHasher.MIN_PASSWORD_LENGTH
    ): String? {
        if (draft.fullName.trim().length < 2) return "Enter your full name."
        if (draft.usernameOrEmail.trim().length < 3) return "Enter a valid username or email."
        val pwAudit = PasswordHasher.evaluateLive(
            password = draft.password.toCharArray(),
            confirmPassword = draft.confirmPassword.toCharArray(),
            usernameOrEmail = draft.usernameOrEmail,
            minLength = minPasswordLength
        )
        pwAudit.blockingReason?.let { return it }
        validateDob(draft.dateOfBirthIso, today)?.let { return it }
        if (draft.streetAddress.trim().length < 4 || draft.city.trim().length < 2 || draft.postalCode.trim().length < 3) {
            return "Enter a complete payment address (street, city, and postal code)."
        }
        return null
    }

    fun validateFinancialsStep(state: InitialSetupState): String? {
        if (state.monthlyNetIncomeCents < 0L || state.monthlyNetIncomeCents > MAX_REASONABLE_CENTS) {
            return "Monthly income must be between $0 and $100,000,000."
        }
        if (state.safetyCushionCents < 0L || state.monthlyWhimCapCents < 0L) {
            return "Safety cushion and spending limits cannot be negative."
        }
        if (state.daysUntilNextPayday !in 1..31) {
            return "Days until next payday must be between 1 and 31."
        }
        if (state.importedBills.any { it.amountCents <= 0L || it.dueDay !in 1..31 }) {
            return "Each recurring bill must have a positive amount and due day 1–31."
        }
        return null
    }

    fun nextStep(state: InitialSetupState, today: LocalDate = LocalDate.now()): InitialSetupState {
        val error = when (state.step) {
            SetupStep.ACCOUNT_AND_PROFILE -> validateProfileStep(state.profile, today)
            SetupStep.BANKS_AND_DOCUMENTS -> {
                if (state.startingCheckingBalanceCents < -1_000_000_00L || state.startingCheckingBalanceCents > MAX_REASONABLE_CENTS) {
                    "Starting balance is out of supported range."
                } else null
            }
            SetupStep.INCOME_BILLS_BUDGETS -> validateFinancialsStep(state)
            SetupStep.REVIEW_AND_FINISH -> null
        }
        if (error != null) return state.copy(validationError = error)

        val nextIdx = (state.step.index + 1).coerceAtMost(SetupStep.entries.lastIndex)
        return state.copy(step = SetupStep.entries[nextIdx], validationError = null)
    }

    fun previousStep(state: InitialSetupState): InitialSetupState {
        val prevIdx = (state.step.index - 1).coerceAtLeast(0)
        return state.copy(step = SetupStep.entries[prevIdx], validationError = null)
    }

    fun attachImportedDocument(state: InitialSetupState, doc: ImportedDocumentResult): InitialSetupState {
        val newBills = doc.detectedBills.map { SetupBillDraft(it.name, it.amountCents, it.dueDayOfMonth) }
        return state.copy(
            importedTransactions = state.importedTransactions + doc.transactions,
            importedBills = state.importedBills + newBills,
            validationError = doc.warning
        )
    }
}
