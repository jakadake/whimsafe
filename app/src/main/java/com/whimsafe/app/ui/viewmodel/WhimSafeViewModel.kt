// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.viewmodel

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whimsafe.app.ai.AiChatResponse
import com.whimsafe.app.ai.AiEngineStatus
import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ai.GeneratedBudgetPlan
import com.whimsafe.app.ai.LocalAiEngine
import com.whimsafe.app.ai.StatementAnalysisReport
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.repository.FinanceRepository
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.domain.DebtPayoffCalculator
import com.whimsafe.app.domain.ImpulseEvaluation
import com.whimsafe.app.domain.PayoffComparison
import com.whimsafe.app.domain.WhimBalanceCalculator
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

data class WhimSafeUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<BudgetCategoryEntity> = emptyList(),
    val bills: List<RecurringBillEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val savingsGoals: List<com.whimsafe.app.data.local.SavingsGoalEntity> = emptyList(),
    val impulseDecisions: List<ImpulseDecisionEntity> = emptyList(),
    val settings: UserFinanceSettings = UserFinanceSettings(),
    val userProfile: com.whimsafe.app.data.local.UserProfileEntity? = null,
    val breakdown: BalanceBreakdown = WhimBalanceCalculator.calculate(emptyList(), emptyList(), emptyList(), emptyList(), UserFinanceSettings()),
    val extraDebtPaymentCents: Long = 20_000L,
    val payoffComparison: PayoffComparison = DebtPayoffCalculator.compareStrategies(emptyList(), 20_000L),
    val aiStatus: AiEngineStatus = AiEngineStatus("Detecting local AI...", false, false),
    val generatedBudgetPlan: GeneratedBudgetPlan? = null,
    val statementReport: StatementAnalysisReport? = null,
    val aiChatResponse: AiChatResponse? = null,
    val isAiBusy: Boolean = false,
    val statusMessage: String? = null
)

private data class AiUiBundle(
    val extraDebtCents: Long,
    val aiStatus: AiEngineStatus,
    val budgetPlan: GeneratedBudgetPlan?,
    val statementReport: StatementAnalysisReport?,
    val chatResponse: AiChatResponse?,
    val isBusy: Boolean,
    val statusMessage: String?
)

class WhimSafeViewModel(
    private val repository: FinanceRepository,
    private val aiEngine: LocalAiEngine
) : ViewModel() {

    private val extraDebtCents = MutableStateFlow(20_000L)
    private val aiStatus = MutableStateFlow(AiEngineStatus("Local Fast Engine (On-Device)", false, false))
    private val generatedBudgetPlan = MutableStateFlow<GeneratedBudgetPlan?>(null)
    private val statementReport = MutableStateFlow<StatementAnalysisReport?>(null)
    private val aiChatResponse = MutableStateFlow<AiChatResponse?>(null)
    private val isAiBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    private val aiBundle = combine(
        extraDebtCents,
        aiStatus,
        generatedBudgetPlan,
        statementReport,
        aiChatResponse
    ) { extra, status, plan, report, chat ->
        AiUiBundle(extra, status, plan, report, chat, false, null)
    }.combine(isAiBusy) { b, busy -> b.copy(isBusy = busy) }
        .combine(statusMessage) { b, msg -> b.copy(statusMessage = msg) }

    private val coreData = combine(
        repository.accounts,
        repository.transactions,
        repository.budgets,
        repository.bills,
        repository.debts
    ) { accounts, txs, budgets, bills, debts ->
        CoreFinanceBundle(accounts, txs, budgets, bills, debts)
    }.combine(repository.savingsGoals) { bundle, goals -> bundle.copy(savingsGoals = goals) }

    val uiState: StateFlow<WhimSafeUiState> = combine(
        coreData,
        repository.impulseDecisions,
        repository.settings,
        repository.userProfile,
        aiBundle
    ) { core, decisions, settings, profile, ai ->
        val breakdown = WhimBalanceCalculator.calculate(
            accounts = core.accounts,
            bills = core.bills,
            debts = core.debts,
            budgets = core.budgets,
            settings = settings,
            savingsGoals = core.savingsGoals
        )
        val comparison = DebtPayoffCalculator.compareStrategies(core.debts, ai.extraDebtCents)
        WhimSafeUiState(
            accounts = core.accounts,
            transactions = core.transactions,
            budgets = core.budgets,
            bills = core.bills,
            debts = core.debts,
            savingsGoals = core.savingsGoals,
            impulseDecisions = decisions,
            settings = settings,
            userProfile = profile,
            breakdown = breakdown,
            extraDebtPaymentCents = ai.extraDebtCents,
            payoffComparison = comparison,
            aiStatus = ai.aiStatus,
            generatedBudgetPlan = ai.budgetPlan,
            statementReport = ai.statementReport,
            aiChatResponse = ai.chatResponse,
            isAiBusy = ai.isBusy,
            statusMessage = ai.statusMessage
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), WhimSafeUiState())

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            refreshAiStatus()
        }
    }

    private fun refreshAiStatus() {
        viewModelScope.launch {
            aiStatus.value = aiEngine.detectStatus(uiState.value.settings)
        }
    }

    fun evaluateImpulse(amountDollarsText: String): ImpulseEvaluation {
        val cents = ((amountDollarsText.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L)
        return WhimBalanceCalculator.evaluateImpulseBuy(cents, uiState.value.breakdown, uiState.value.debts)
    }

    fun confirmImpulseBuy(itemName: String, amountCents: Long, accountId: Long, accountName: String) {
        if (amountCents <= 0L) return
        viewModelScope.launch {
            repository.recordImpulsePurchase(accountId, itemName, amountCents, accountName)
            statusMessage.value = "Logged purchase from $accountName"
        }
    }

    fun resistImpulseBuy(itemName: String, amountCents: Long, accountName: String) {
        if (amountCents <= 0L) return
        viewModelScope.launch {
            repository.recordSkippedImpulse(itemName, amountCents, accountName)
            statusMessage.value = "Nice save! Added to your resisted impulse streak."
        }
    }

    fun addAccount(name: String, institution: String, type: AccountType, balanceDollars: Double, reservedDollars: Double) {
        viewModelScope.launch {
            repository.addOrUpdateAccount(
                AccountEntity(
                    name = name.trim(),
                    institution = institution.trim(),
                    type = type,
                    balanceCents = (balanceDollars * 100.0).roundToLong(),
                    reservedCents = (reservedDollars * 100.0).roundToLong(),
                    includeInWhimBalance = type == AccountType.CHECKING || type == AccountType.CASH
                )
            )
            statusMessage.value = "Added $name"
        }
    }

    fun updateAccountBalance(account: AccountEntity, newBalanceDollars: Double) {
        viewModelScope.launch {
            repository.addOrUpdateAccount(
                account.copy(
                    balanceCents = (newBalanceDollars * 100.0).roundToLong(),
                    lastSyncedEpochMs = System.currentTimeMillis()
                )
            )
            statusMessage.value = "Updated ${account.name} balance"
        }
    }

    fun toggleBillPaid(bill: RecurringBillEntity) {
        viewModelScope.launch { repository.toggleBillPaid(bill) }
    }

    fun addSavingsGoal(name: String, targetDollars: Double, monthlyDollars: Double) {
        viewModelScope.launch {
            repository.addSavingsGoal(
                com.whimsafe.app.data.local.SavingsGoalEntity(
                    name = name.trim(),
                    targetAmountCents = (targetDollars * 100.0).roundToLong().coerceAtLeast(0L),
                    monthlyContributionCents = (monthlyDollars * 100.0).roundToLong().coerceAtLeast(0L)
                )
            )
            statusMessage.value = "Added savings goal $name"
        }
    }

    fun toggleSavingsGoalPause(goal: com.whimsafe.app.data.local.SavingsGoalEntity) {
        viewModelScope.launch { repository.toggleSavingsGoalPause(goal) }
    }

    fun contributeToSavingsGoal(goalId: Long, fromAccountId: Long, amountDollars: Double) {
        val cents = (amountDollars * 100.0).roundToLong()
        if (cents <= 0L) return
        viewModelScope.launch {
            repository.contributeToSavingsGoal(goalId, fromAccountId, cents)
            statusMessage.value = "Savings goal contribution recorded"
        }
    }

    fun addBill(name: String, amountDollars: Double, dueDay: Int, accountId: Long) {
        viewModelScope.launch {
            repository.addBill(
                RecurringBillEntity(
                    name = name.trim(),
                    amountCents = (amountDollars * 100.0).roundToLong(),
                    dueDayOfMonth = dueDay.coerceIn(1, 31),
                    accountId = accountId
                )
            )
            statusMessage.value = "Added bill $name"
        }
    }

    fun addDebt(name: String, lender: String, balanceDollars: Double, apr: Double, minPaymentDollars: Double, dueDay: Int) {
        viewModelScope.launch {
            repository.addDebt(
                DebtEntity(
                    name = name.trim(),
                    lender = lender.trim(),
                    balanceCents = (balanceDollars * 100.0).roundToLong(),
                    aprPercent = apr.coerceAtLeast(0.0),
                    minimumPaymentCents = (minPaymentDollars * 100.0).roundToLong(),
                    dueDayOfMonth = dueDay.coerceIn(1, 31)
                )
            )
            statusMessage.value = "Added debt $name"
        }
    }

    fun logDebtPayment(debtId: Long, fromAccountId: Long, paymentDollars: Double) {
        val cents = (paymentDollars * 100.0).roundToLong()
        if (cents <= 0L) return
        viewModelScope.launch {
            repository.logDebtPayment(debtId, fromAccountId, cents)
            statusMessage.value = "Debt payment logged & balance updated"
        }
    }

    fun setExtraDebtPayment(cents: Long) {
        extraDebtCents.value = cents.coerceAtLeast(0L)
    }

    fun updateDaysUntilPayday(days: Int) {
        viewModelScope.launch {
            repository.updateSettings { it.copy(daysUntilNextPayday = days.coerceIn(1, 31)) }
        }
    }

    fun generateAiBudget(strategy: BudgetStrategy) {
        viewModelScope.launch {
            isAiBusy.value = true
            try {
                val state = uiState.value
                generatedBudgetPlan.value = aiEngine.generateSmartBudget(
                    settings = state.settings,
                    bills = state.bills,
                    debts = state.debts,
                    strategy = strategy
                )
            } finally {
                isAiBusy.value = false
            }
        }
    }

    fun applyGeneratedBudget() {
        val plan = generatedBudgetPlan.value ?: return
        viewModelScope.launch {
            repository.replaceBudgets(plan.categories)
            statusMessage.value = "Applied ${plan.strategy.label} budget"
        }
    }

    fun analyzeBankStatement(rawCsv: String, importIntoLedger: Boolean = false) {
        viewModelScope.launch {
            isAiBusy.value = true
            try {
                val state = uiState.value
                val defaultAccountId = state.accounts.firstOrNull { it.type == AccountType.CHECKING }?.id
                    ?: state.accounts.firstOrNull()?.id ?: 1L
                val report = aiEngine.analyzeStatement(state.settings, rawCsv, defaultAccountId)
                statementReport.value = report
                if (importIntoLedger && report.parsed.transactions.isNotEmpty()) {
                    repository.importTransactions(report.parsed.transactions)
                    statusMessage.value = "Imported ${report.parsed.transactions.size} transactions locally"
                }
            } finally {
                isAiBusy.value = false
            }
        }
    }

    fun askLocalAi(question: String) {
        if (question.isBlank()) return
        viewModelScope.launch {
            isAiBusy.value = true
            try {
                val state = uiState.value
                aiChatResponse.value = aiEngine.askFinanceQuestion(
                    question = question,
                    settings = state.settings,
                    breakdown = state.breakdown,
                    debts = state.debts,
                    transactions = state.transactions
                )
            } finally {
                isAiBusy.value = false
            }
        }
    }

    fun saveUserProfile(profile: com.whimsafe.app.data.local.UserProfileEntity) {
        viewModelScope.launch {
            repository.saveUserProfile(profile)
            statusMessage.value = "Profile updated in encrypted vault"
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun resetToEmptyState() {
        viewModelScope.launch {
            repository.clearAllData()
            statusMessage.value = "Cleared demo data. Add your real accounts or import a CSV."
        }
    }

    private data class CoreFinanceBundle(
        val accounts: List<AccountEntity>,
        val transactions: List<TransactionEntity>,
        val budgets: List<BudgetCategoryEntity>,
        val bills: List<RecurringBillEntity>,
        val debts: List<DebtEntity>,
        val savingsGoals: List<com.whimsafe.app.data.local.SavingsGoalEntity> = emptyList()
    )

    class Factory(
        private val repository: FinanceRepository,
        private val aiEngine: LocalAiEngine
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WhimSafeViewModel(repository, aiEngine) as T
        }
    }
}
