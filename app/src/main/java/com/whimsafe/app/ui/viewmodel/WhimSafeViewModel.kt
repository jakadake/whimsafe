// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

package com.whimsafe.app.ui.viewmodel

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.whimsafe.app.ai.AiChatResponse
import com.whimsafe.app.ai.AiEngineStatus
import com.whimsafe.app.ai.AiRiskProfile
import com.whimsafe.app.ai.BudgetStrategy
import com.whimsafe.app.ai.GeneratedBudgetPlan
import com.whimsafe.app.ai.InstalledModelStatus
import com.whimsafe.app.ai.LocalAiEngine
import com.whimsafe.app.ai.StatementAnalysisReport
import com.whimsafe.app.data.backup.VaultSnapshot
import com.whimsafe.app.data.local.AccountEntity
import com.whimsafe.app.data.local.AccountType
import com.whimsafe.app.data.local.BudgetCategoryEntity
import com.whimsafe.app.data.local.CoolOffItemEntity
import com.whimsafe.app.data.local.DebtEntity
import com.whimsafe.app.data.local.ImpulseDecisionEntity
import com.whimsafe.app.data.local.MerchantRuleEntity
import com.whimsafe.app.data.local.PaydayScheduleType
import com.whimsafe.app.data.local.RecurringBillEntity
import com.whimsafe.app.data.local.SavingsGoalEntity
import com.whimsafe.app.data.local.TransactionEntity
import com.whimsafe.app.data.local.UserFinanceSettings
import com.whimsafe.app.data.local.UserProfileEntity
import com.whimsafe.app.data.repository.FinanceRepository
import com.whimsafe.app.data.repository.UndoTicket
import com.whimsafe.app.data.repository.UndoTicketManager
import com.whimsafe.app.diagnostics.BlackBoxLogger
import com.whimsafe.app.diagnostics.HardwareSelfTestReport
import com.whimsafe.app.diagnostics.HardwareSelfTestRunner
import com.whimsafe.app.domain.BalanceBreakdown
import com.whimsafe.app.domain.BillAutoMatcher
import com.whimsafe.app.domain.BillMatchSuggestion
import com.whimsafe.app.domain.CoolOffPolicy
import com.whimsafe.app.domain.CycleResetEngine
import com.whimsafe.app.domain.CycleResetPreview
import com.whimsafe.app.domain.DebtPayoffCalculator
import com.whimsafe.app.domain.ImpulseEvaluation
import com.whimsafe.app.domain.LeakCatcherEngine
import com.whimsafe.app.domain.LeakCatcherReport
import com.whimsafe.app.domain.PaydayCountdownCalculator
import com.whimsafe.app.domain.PaydayCountdownResult
import com.whimsafe.app.domain.PayoffComparison
import com.whimsafe.app.domain.ReconciliationPlan
import com.whimsafe.app.domain.SyntheticPersonaBundle
import com.whimsafe.app.domain.SyntheticPersonaFactory
import com.whimsafe.app.domain.SyntheticPersonaType
import com.whimsafe.app.domain.TransactionReconciler
import com.whimsafe.app.domain.VaultMergeConflictPolicy
import com.whimsafe.app.domain.VaultMergeEngine
import com.whimsafe.app.domain.VaultMergePlan
import com.whimsafe.app.domain.VaultRestoreMode
import com.whimsafe.app.domain.WhimBalanceCalculator
import com.whimsafe.app.security.VaultBackupCrypto
import com.whimsafe.app.security.VaultChecksumProof
import com.whimsafe.app.security.VaultChecksumService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.util.Arrays
import kotlin.math.roundToLong

/** Staged CSV/statement import awaiting user confirmation in [ImportReconciliationDialog] (#9 + #10). */
data class PendingImportPreview(
    val reconciliationPlan: ReconciliationPlan,
    val billMatches: List<BillMatchSuggestion>,
    val matchedRuleIds: List<Long>
)

/**
 * Staged `.whimsafe` backup restore awaiting explicit user confirmation in `ProfileScreen` (#16).
 *
 * Carries both the decrypted [incomingSnapshot] and a live [mergePlan] against [currentSnapshot]
 * so the user can choose between **Intelligent Merge** (with conflict tie-breaker preview) and
 * full **Replace Vault** before a single SQLCipher row is modified.
 */
data class PendingRestorePreview(
    val incomingSnapshot: VaultSnapshot,
    val currentSnapshot: VaultSnapshot,
    val mergePlan: VaultMergePlan,
    val selectedMode: VaultRestoreMode,
    val conflictPolicy: VaultMergeConflictPolicy = VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL
)

data class WhimSafeUiState(
    val accounts: List<AccountEntity> = emptyList(),
    val transactions: List<TransactionEntity> = emptyList(),
    val budgets: List<BudgetCategoryEntity> = emptyList(),
    val bills: List<RecurringBillEntity> = emptyList(),
    val debts: List<DebtEntity> = emptyList(),
    val savingsGoals: List<SavingsGoalEntity> = emptyList(),
    val coolOffItems: List<CoolOffItemEntity> = emptyList(),
    val merchantRules: List<MerchantRuleEntity> = emptyList(),
    val impulseDecisions: List<ImpulseDecisionEntity> = emptyList(),
    val settings: UserFinanceSettings = UserFinanceSettings(),
    val userProfile: UserProfileEntity? = null,
    val paydayCountdown: PaydayCountdownResult = PaydayCountdownCalculator.compute(LocalDate.now(), UserFinanceSettings()),
    val breakdown: BalanceBreakdown = WhimBalanceCalculator.calculate(emptyList(), emptyList(), emptyList(), emptyList(), UserFinanceSettings()),
    val cycleResetPreview: CycleResetPreview = CycleResetEngine.buildPreview(emptyList(), emptyList(), emptyList(), emptyList(), emptyList(), UserFinanceSettings()),
    val leakReport: LeakCatcherReport = LeakCatcherEngine.analyze(emptyList(), emptyList(), emptyList(), emptyList()),
    val pendingImportPreview: PendingImportPreview? = null,
    val extraDebtPaymentCents: Long = 20_000L,
    val payoffComparison: PayoffComparison = DebtPayoffCalculator.compareStrategies(emptyList(), 20_000L),
    val aiStatus: AiEngineStatus = AiEngineStatus("Detecting local AI...", false, false),
    val generatedBudgetPlan: GeneratedBudgetPlan? = null,
    val statementReport: StatementAnalysisReport? = null,
    val aiChatResponse: AiChatResponse? = null,
    val secondOpinionResponse: AiChatResponse? = null,
    val isAiBusy: Boolean = false,
    val isPrivacyMasked: Boolean = false,
    val activeUndoTicket: UndoTicket? = null,
    val statusMessage: String? = null,
    // Phase 2 Milestone 3 diagnostics & model manager state (#15, #17, #20):
    val selfTestReport: HardwareSelfTestReport? = null,
    val isSelfTestRunning: Boolean = false,
    val installedModels: List<InstalledModelStatus> = emptyList(),
    val freeStorageMb: Long = 0L,
    val blackBoxEntryCount: Int = 0,
    val blackBoxPreview: String = "",
    // Phase 2 Milestone 4 offline backup, sandbox persona, and zero-data checksum state (#16, #18, #21):
    val activeSandboxPersona: SyntheticPersonaType? = null,
    val pendingRestorePreview: PendingRestorePreview? = null,
    val vaultChecksumProof: VaultChecksumProof? = null
)

private data class AiUiBundle(
    val extraDebtCents: Long,
    val aiStatus: AiEngineStatus,
    val budgetPlan: GeneratedBudgetPlan?,
    val statementReport: StatementAnalysisReport?,
    val chatResponse: AiChatResponse?,
    val secondOpinionResponse: AiChatResponse? = null,
    val isBusy: Boolean,
    val statusMessage: String?
)

private data class QoLStateBundle(
    val coolOffItems: List<CoolOffItemEntity>,
    val merchantRules: List<MerchantRuleEntity>,
    val isPrivacyMasked: Boolean,
    val activeUndoTicket: UndoTicket?,
    val pendingImportPreview: PendingImportPreview?,
    val currentDate: LocalDate
)

private data class DiagnosticsBundle(
    val selfTestReport: HardwareSelfTestReport? = null,
    val isSelfTestRunning: Boolean = false,
    val installedModels: List<InstalledModelStatus> = emptyList(),
    val freeStorageMb: Long = 0L,
    val blackBoxEntryCount: Int = 0,
    val blackBoxPreview: String = "",
    val activeSandbox: SyntheticPersonaBundle? = null,
    val pendingRestorePreview: PendingRestorePreview? = null,
    val vaultChecksumProof: VaultChecksumProof? = null
)

class WhimSafeViewModel(
    private val repository: FinanceRepository,
    private val aiEngine: LocalAiEngine,
    private val selfTestRunner: HardwareSelfTestRunner? = null
) : ViewModel() {

    private val extraDebtCents = MutableStateFlow(20_000L)
    private val aiStatus = MutableStateFlow(AiEngineStatus("Local Fast Engine (On-Device)", false, false))
    private val generatedBudgetPlan = MutableStateFlow<GeneratedBudgetPlan?>(null)
    private val statementReport = MutableStateFlow<StatementAnalysisReport?>(null)
    private val aiChatResponse = MutableStateFlow<AiChatResponse?>(null)
    private val secondOpinionResponse = MutableStateFlow<AiChatResponse?>(null)
    private val isAiBusy = MutableStateFlow(false)
    private val statusMessage = MutableStateFlow<String?>(null)

    // Phase 2 Milestone 1, 2 & 3 reactive UI state flows
    private val isPrivacyMaskedFlow = MutableStateFlow(false)
    private val activeUndoTicketFlow = MutableStateFlow<UndoTicket?>(null)
    private val pendingImportPreviewFlow = MutableStateFlow<PendingImportPreview?>(null)
    private val currentDateFlow = MutableStateFlow(LocalDate.now())
    private val diagnosticsBundleFlow = MutableStateFlow(DiagnosticsBundle())
    private val activeSandboxPersonaFlow = MutableStateFlow<SyntheticPersonaBundle?>(null)
    private val undoTicketManager = UndoTicketManager()

    private val aiBundle = combine(
        extraDebtCents,
        aiStatus,
        generatedBudgetPlan,
        statementReport,
        aiChatResponse
    ) { extra, status, plan, report, chat ->
        AiUiBundle(extra, status, plan, report, chat, null, false, null)
    }.combine(secondOpinionResponse) { b, second -> b.copy(secondOpinionResponse = second) }
        .combine(isAiBusy) { b, busy -> b.copy(isBusy = busy) }
        .combine(statusMessage) { b, msg -> b.copy(statusMessage = msg) }

    private val qolBundle = combine(
        repository.pendingCoolOffItems,
        repository.merchantRules,
        isPrivacyMaskedFlow,
        activeUndoTicketFlow,
        currentDateFlow
    ) { coolOffs, rules, masked, undoTicket, today ->
        QoLStateBundle(
            coolOffItems = CoolOffPolicy.sortForDisplay(coolOffs, System.currentTimeMillis()),
            merchantRules = rules,
            isPrivacyMasked = masked,
            activeUndoTicket = undoTicket,
            pendingImportPreview = null,
            currentDate = today
        )
    }.combine(pendingImportPreviewFlow) { bundle, preview -> bundle.copy(pendingImportPreview = preview) }

    private val coreData = combine(
        repository.accounts,
        repository.transactions,
        repository.budgets,
        repository.bills,
        repository.debts
    ) { accounts, txs, budgets, bills, debts ->
        CoreFinanceBundle(accounts, txs, budgets, bills, debts)
    }.combine(repository.savingsGoals) { bundle, goals -> bundle.copy(savingsGoals = goals) }

    private val profileAndDecisions = combine(
        repository.impulseDecisions,
        repository.settings,
        repository.userProfile
    ) { decisions, settings, profile ->
        Triple(decisions, settings, profile)
    }

    val uiState: StateFlow<WhimSafeUiState> = combine(
        coreData,
        profileAndDecisions,
        aiBundle,
        qolBundle,
        diagnosticsBundleFlow.combine(activeSandboxPersonaFlow) { diag, sandbox -> diag.copy(activeSandbox = sandbox) }
    ) { core, (decisions, settings, profile), ai, qol, diag ->
        // Isolated in-memory Sandbox Overlay (#18): when active, project the synthetic persona
        // across every screen without ever touching the live SQLCipher DB or Tink preferences.
        val sandbox = diag.activeSandbox
        val effectiveAccounts = sandbox?.accounts ?: core.accounts
        val effectiveTransactions = sandbox?.transactions ?: core.transactions
        val effectiveBudgets = sandbox?.budgets ?: core.budgets
        val effectiveBills = sandbox?.bills ?: core.bills
        val effectiveDebts = sandbox?.debts ?: core.debts
        val effectiveGoals = sandbox?.savingsGoals ?: core.savingsGoals
        val effectiveCoolOffs = sandbox?.coolOffItems ?: qol.coolOffItems
        val effectiveMerchantRules = sandbox?.merchantRules ?: qol.merchantRules
        val effectiveDecisions = sandbox?.impulseDecisions ?: decisions
        val effectiveBaseSettings = sandbox?.settings ?: settings

        val paydayCountdown = PaydayCountdownCalculator.compute(qol.currentDate, effectiveBaseSettings)
        val effectiveSettings = effectiveBaseSettings.copy(daysUntilNextPayday = paydayCountdown.effectiveDaysUntilPayday)

        val breakdown = WhimBalanceCalculator.calculate(
            accounts = effectiveAccounts,
            bills = effectiveBills,
            debts = effectiveDebts,
            budgets = effectiveBudgets,
            settings = effectiveSettings,
            savingsGoals = effectiveGoals
        )
        val cyclePreview = CycleResetEngine.buildPreview(
            accounts = effectiveAccounts,
            bills = effectiveBills,
            debts = effectiveDebts,
            budgets = effectiveBudgets,
            savingsGoals = effectiveGoals,
            settings = effectiveSettings
        )
        val comparison = DebtPayoffCalculator.compareStrategies(effectiveDebts, ai.extraDebtCents)
        val leakReport = LeakCatcherEngine.analyze(
            transactions = effectiveTransactions,
            budgets = effectiveBudgets,
            debts = effectiveDebts,
            impulseDecisions = effectiveDecisions
        )

        WhimSafeUiState(
            accounts = effectiveAccounts,
            transactions = effectiveTransactions,
            budgets = effectiveBudgets,
            bills = effectiveBills,
            debts = effectiveDebts,
            savingsGoals = effectiveGoals,
            coolOffItems = effectiveCoolOffs,
            merchantRules = effectiveMerchantRules,
            impulseDecisions = effectiveDecisions,
            settings = effectiveBaseSettings,
            userProfile = profile,
            paydayCountdown = paydayCountdown,
            breakdown = breakdown,
            cycleResetPreview = cyclePreview,
            leakReport = leakReport,
            pendingImportPreview = qol.pendingImportPreview,
            extraDebtPaymentCents = ai.extraDebtCents,
            payoffComparison = comparison,
            aiStatus = ai.aiStatus,
            generatedBudgetPlan = ai.budgetPlan,
            statementReport = ai.statementReport,
            aiChatResponse = ai.chatResponse,
            secondOpinionResponse = ai.secondOpinionResponse,
            isAiBusy = ai.isBusy,
            isPrivacyMasked = qol.isPrivacyMasked,
            activeUndoTicket = qol.activeUndoTicket,
            statusMessage = ai.statusMessage,
            selfTestReport = diag.selfTestReport,
            isSelfTestRunning = diag.isSelfTestRunning,
            installedModels = diag.installedModels,
            freeStorageMb = diag.freeStorageMb,
            blackBoxEntryCount = diag.blackBoxEntryCount,
            blackBoxPreview = diag.blackBoxPreview,
            activeSandboxPersona = sandbox?.type,
            pendingRestorePreview = diag.pendingRestorePreview,
            vaultChecksumProof = diag.vaultChecksumProof
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), WhimSafeUiState())

    init {
        viewModelScope.launch {
            repository.ensureSeeded()
            refreshAiStatus()
            refreshDiagnosticsState()
        }
    }

    /** Refreshes Local Model Manager statuses, free storage, and Black-Box log counters (#17 & #20). */
    fun refreshDiagnosticsState() {
        viewModelScope.launch {
            val models = runCatching { aiEngine.modelManager.listModelStatuses() }.getOrDefault(emptyList())
            val freeMb = runCatching { aiEngine.modelManager.getFreeStorageMb() }.getOrDefault(0L)
            diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(
                installedModels = models,
                freeStorageMb = freeMb,
                blackBoxEntryCount = BlackBoxLogger.entryCount(),
                blackBoxPreview = BlackBoxLogger.readScrubbedLog()
            )
        }
    }

    /** Runs the 1-tap In-App Hardware & AI Self-Test panel checks (#15). */
    fun runHardwareSelfTest() {
        val runner = selfTestRunner ?: return
        viewModelScope.launch {
            diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(isSelfTestRunning = true)
            try {
                val report = runner.runSelfTest(uiState.value.settings)
                diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(
                    selfTestReport = report,
                    isSelfTestRunning = false
                )
                refreshAiStatus()
                refreshDiagnosticsState()
            } finally {
                diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(isSelfTestRunning = false)
            }
        }
    }

    fun buildShareableDiagnosticReport(): String {
        val runner = selfTestRunner ?: return "Diagnostics runner unavailable."
        val report = diagnosticsBundleFlow.value.selfTestReport ?: return "Run Self-Test first."
        return runner.exportPiiFreeMarkdown(report, BlackBoxLogger.readScrubbedLog())
    }

    fun importLocalModelUri(uri: Uri, targetFileName: String) {
        viewModelScope.launch {
            val result = aiEngine.modelManager.importModelFromUri(uri, targetFileName)
            if (result.isSuccess) {
                statusMessage.value = "Verified & installed $targetFileName"
            } else {
                statusMessage.value = "Model import rejected: ${result.exceptionOrNull()?.message ?: "invalid file"}"
            }
            refreshAiStatus()
            refreshDiagnosticsState()
        }
    }

    fun deleteLocalModel(fileName: String) {
        viewModelScope.launch {
            aiEngine.modelManager.deleteModel(fileName)
            statusMessage.value = "Removed local model $fileName"
            refreshAiStatus()
            refreshDiagnosticsState()
        }
    }

    fun clearBlackBoxLog() {
        BlackBoxLogger.clear()
        refreshDiagnosticsState()
        statusMessage.value = "Cleared local Black-Box log"
    }

    private fun refreshAiStatus() {
        viewModelScope.launch {
            aiStatus.value = aiEngine.detectStatus(uiState.value.settings)
        }
    }

    /** Refreshes the local calendar date on resume so auto-payday countdown updates across midnight (#5). */
    fun refreshPaydayDate() {
        val today = LocalDate.now()
        if (currentDateFlow.value != today) {
            currentDateFlow.value = today
        }
    }

    /** Toggles the session-scoped Top-Bar Privacy Mask (#4). */
    fun togglePrivacyMask() {
        isPrivacyMaskedFlow.value = !isPrivacyMaskedFlow.value
    }

    /**
     * Clears transient session states (Privacy Mask + active Undo ticket) when the vault locks
     * so stale undo tokens can never survive lock/unlock and Privacy Mask starts cleanly off.
     */
    fun resetTransientSecurityState() {
        isPrivacyMaskedFlow.value = false
        activeSandboxPersonaFlow.value = null
        secondOpinionResponse.value = null
        diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(pendingRestorePreview = null)
        invalidateUndoState()
    }

    /** Guards real SQLCipher/Tink mutations while the isolated Sandbox Persona Overlay (#18) is active. */
    private fun blockIfSandboxActive(): Boolean {
        if (activeSandboxPersonaFlow.value != null) {
            statusMessage.value = "Sandbox mode is read-only — tap Exit Sandbox to modify your real vault"
            return true
        }
        return false
    }

    /** Launches an isolated in-memory Synthetic Alpha Stress-Test Persona (#18) with zero DB writes. */
    fun enterSandboxPersona(type: SyntheticPersonaType) {
        viewModelScope.launch {
            invalidateUndoState()
            val bundle = withContext(Dispatchers.Default) { SyntheticPersonaFactory.build(type) }
            activeSandboxPersonaFlow.value = bundle
            statusMessage.value = "Sandbox active: ${type.title} (real vault untouched)"
        }
    }

    /** Exits the Synthetic Sandbox Overlay and immediately restores the real encrypted vault view. */
    fun exitSandboxPersona() {
        if (activeSandboxPersonaFlow.value == null) return
        activeSandboxPersonaFlow.value = null
        statusMessage.value = "Exited Sandbox — back on your encrypted vault"
    }

    /**
     * Exports the real encrypted SQLCipher vault + Tink settings into an offline passphrase-encrypted
     * `.whimsafe` container (Phase 2 #16). Passphrase chars are zeroed immediately in `finally`.
     */
    fun exportEncryptedBackup(passphrase: CharArray, writeBytes: (ByteArray) -> Unit) {
        if (blockIfSandboxActive()) {
            Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            try {
                val snapshot = repository.exportVaultSnapshot()
                val encrypted = withContext(Dispatchers.Default) {
                    VaultBackupCrypto.encryptSnapshot(snapshot, passphrase)
                }
                writeBytes(encrypted)
                statusMessage.value = "Exported encrypted backup (${snapshot.recordCountsSummary()})"
            } catch (e: Exception) {
                statusMessage.value = "Backup export failed: ${e.message ?: "check passphrase"}"
            } finally {
                Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    /**
     * Decrypts and verifies a `.whimsafe` archive in memory, computes an initial [VaultMergePlan]
     * against the current encrypted vault, and stages a [PendingRestorePreview] for explicit user
     * confirmation (Intelligent Merge vs Replace Vault) before modifying SQLCipher (#16).
     */
    fun stageEncryptedRestore(rawBytes: ByteArray, passphrase: CharArray) {
        if (blockIfSandboxActive()) {
            Arrays.fill(passphrase, '\u0000')
            return
        }
        viewModelScope.launch {
            try {
                val incoming = withContext(Dispatchers.Default) {
                    VaultBackupCrypto.decryptSnapshot(rawBytes, passphrase)
                }
                val current = repository.exportVaultSnapshot()
                val defaultPolicy = VaultMergeConflictPolicy.PREFER_NEWER_OR_LOCAL
                val initialPlan = withContext(Dispatchers.Default) {
                    VaultMergeEngine.merge(current, incoming, defaultPolicy)
                }
                val defaultMode = if (current.totalRecordCount > 0) {
                    VaultRestoreMode.INTELLIGENT_MERGE
                } else {
                    VaultRestoreMode.REPLACE_ALL
                }
                diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(
                    pendingRestorePreview = PendingRestorePreview(
                        incomingSnapshot = incoming,
                        currentSnapshot = current,
                        mergePlan = initialPlan,
                        selectedMode = defaultMode,
                        conflictPolicy = defaultPolicy
                    )
                )
            } catch (e: Exception) {
                statusMessage.value = "Restore rejected: ${e.message ?: "invalid passphrase or tampered archive"}"
            } finally {
                Arrays.fill(passphrase, '\u0000')
            }
        }
    }

    /** Switches the staged restore preview between Intelligent Merge and full Replace Vault. */
    fun setPendingRestoreMode(mode: VaultRestoreMode) {
        val preview = diagnosticsBundleFlow.value.pendingRestorePreview ?: return
        diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(
            pendingRestorePreview = preview.copy(selectedMode = mode)
        )
    }

    /** Updates the Intelligent Merge conflict tie-breaker and recomputes the live merge preview. */
    fun setPendingRestoreConflictPolicy(policy: VaultMergeConflictPolicy) {
        val preview = diagnosticsBundleFlow.value.pendingRestorePreview ?: return
        if (preview.conflictPolicy == policy) return
        viewModelScope.launch {
            val recomputed = withContext(Dispatchers.Default) {
                VaultMergeEngine.merge(preview.currentSnapshot, preview.incomingSnapshot, policy)
            }
            val latest = diagnosticsBundleFlow.value.pendingRestorePreview ?: return@launch
            diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(
                pendingRestorePreview = latest.copy(
                    conflictPolicy = policy,
                    mergePlan = recomputed
                )
            )
        }
    }

    /**
     * Atomically commits the staged `.whimsafe` restore into SQLCipher & Tink preferences (#16).
     * When [VaultRestoreMode.INTELLIGENT_MERGE] is selected, re-merges against a fresh read of the
     * live vault right before commit so concurrent edits made while the dialog was open are preserved.
     */
    fun confirmPendingRestore() {
        val preview = diagnosticsBundleFlow.value.pendingRestorePreview ?: return
        diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(pendingRestorePreview = null)
        viewModelScope.launch {
            invalidateUndoState()
            when (preview.selectedMode) {
                VaultRestoreMode.INTELLIGENT_MERGE -> {
                    val freshCurrent = repository.exportVaultSnapshot()
                    val finalPlan = withContext(Dispatchers.Default) {
                        VaultMergeEngine.merge(freshCurrent, preview.incomingSnapshot, preview.conflictPolicy)
                    }
                    repository.restoreFromSnapshot(finalPlan.mergedSnapshot)
                    computeVaultIntegrityChecksum()
                    statusMessage.value =
                        "Merged backup (+${finalPlan.totalAdded} added, ${finalPlan.totalMerged} merged, ${finalPlan.totalDuplicatesSkipped} skipped)"
                }

                VaultRestoreMode.REPLACE_ALL -> {
                    repository.restoreFromSnapshot(preview.incomingSnapshot)
                    computeVaultIntegrityChecksum()
                    statusMessage.value = "Restored vault (${preview.incomingSnapshot.recordCountsSummary()})"
                }
            }
        }
    }

    fun dismissPendingRestore() {
        diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(pendingRestorePreview = null)
    }

    /**
     * Computes a deterministic, zero-PII SHA-256 vault integrity proof over the real encrypted
     * vault for offline verification and future Zero-Data Checksum Server sync (Phase 2 #21).
     */
    fun computeVaultIntegrityChecksum() {
        viewModelScope.launch {
            val snapshot = repository.exportVaultSnapshot()
            val proof = withContext(Dispatchers.Default) {
                VaultChecksumService.computeCanonicalProof(snapshot)
            }
            diagnosticsBundleFlow.value = diagnosticsBundleFlow.value.copy(vaultChecksumProof = proof)
            statusMessage.value = "Vault integrity verified (${proof.vaultSha256Hex.take(12)}…)"
        }
    }

    /** Persists the user's Balance Breakdown Waterfall expand/collapse preference (#7). */
    fun toggleWaterfallExpanded() {
        viewModelScope.launch {
            repository.updateSettings { it.copy(waterfallExpanded = !it.waterfallExpanded) }
        }
    }

    /** Persists Auto-Countdown Payday Schedule settings (#5) after validating ISO anchor dates. */
    fun savePaydaySchedule(
        scheduleType: PaydayScheduleType,
        anchorDateIso: String,
        adjustForWeekends: Boolean,
        manualDays: Int
    ) {
        if (scheduleType != PaydayScheduleType.MANUAL) {
            val validationError = PaydayCountdownCalculator.validateAnchorDate(anchorDateIso)
            if (validationError != null) {
                statusMessage.value = validationError
                return
            }
        }
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    paydayScheduleType = scheduleType,
                    paydayAnchorDateIso = if (scheduleType == PaydayScheduleType.MANUAL) "" else anchorDateIso.trim(),
                    adjustPaydayForWeekends = adjustForWeekends,
                    daysUntilNextPayday = manualDays.coerceIn(1, 31)
                )
            }
            refreshPaydayDate()
            statusMessage.value = if (scheduleType == PaydayScheduleType.MANUAL) {
                "Payday countdown set to manual (${manualDays.coerceIn(1, 31)} days)"
            } else {
                "Auto payday countdown saved (${scheduleType.label})"
            }
        }
    }

    fun evaluateImpulse(amountDollarsText: String): ImpulseEvaluation {
        val cents = ((amountDollarsText.toDoubleOrNull() ?: 0.0) * 100.0).roundToLong().coerceAtLeast(0L)
        return WhimBalanceCalculator.evaluateImpulseBuy(cents, uiState.value.breakdown, uiState.value.debts)
    }

    fun evaluateImpulseCents(amountCents: Long): ImpulseEvaluation {
        return WhimBalanceCalculator.evaluateImpulseBuy(amountCents.coerceAtLeast(0L), uiState.value.breakdown, uiState.value.debts)
    }

    fun confirmImpulseBuy(itemName: String, amountCents: Long, accountId: Long, accountName: String) {
        if (amountCents <= 0L || blockIfSandboxActive()) return
        viewModelScope.launch {
            invalidateUndoState()
            val ticket = repository.recordImpulsePurchase(accountId, itemName, amountCents, accountName)
            if (ticket != null) {
                issueUndoTicket(ticket)
            } else {
                statusMessage.value = "Unable to log purchase: account not found"
            }
        }
    }

    fun resistImpulseBuy(itemName: String, amountCents: Long, accountName: String) {
        if (amountCents <= 0L || blockIfSandboxActive()) return
        viewModelScope.launch {
            repository.recordSkippedImpulse(itemName, amountCents, accountName)
            statusMessage.value = "Nice save! Added to your resisted impulse streak."
        }
    }

    /** Parks an impulse buy in the 24-Hour Cool-Off Wishlist (#2). */
    fun parkImpulseForCoolOff(itemName: String, amountCents: Long, accountId: Long?, accountName: String) {
        if (amountCents <= 0L || blockIfSandboxActive()) return
        viewModelScope.launch {
            val id = repository.parkCoolOffItem(itemName, amountCents, accountId, accountName)
            if (id != null) {
                statusMessage.value = "Parked for 24h cool-off. Revisit tomorrow with fresh eyes!"
            }
        }
    }

    /** Purchases a parked Cool-Off item against the live-evaluated checking account (#2 + #6 Undo). */
    fun buyCoolOffItem(item: CoolOffItemEntity, accountId: Long, accountName: String) {
        viewModelScope.launch {
            invalidateUndoState()
            val ticket = repository.resolveCoolOffAsPurchased(item.id, accountId, accountName)
            if (ticket != null) {
                issueUndoTicket(ticket)
            } else {
                statusMessage.value = "Unable to complete purchase: account unavailable"
            }
        }
    }

    /** Marks a parked Cool-Off item as skipped & saved (#2). */
    fun skipCoolOffItem(item: CoolOffItemEntity) {
        viewModelScope.launch {
            repository.resolveCoolOffAsSkipped(item.id)
            statusMessage.value = "Impulse resisted! Added to your saved streak."
        }
    }

    /** Executes the 4-second Undo rollback (#6) if the active ticket is still valid. */
    fun undoLastAction() {
        val current = activeUndoTicketFlow.value ?: return
        val consumed = undoTicketManager.consumeIfValid(current.tokenId, System.currentTimeMillis())
        activeUndoTicketFlow.value = null
        if (consumed == null) {
            statusMessage.value = "Undo window expired"
            return
        }
        viewModelScope.launch {
            val rolledBack = repository.rollbackUndoTicket(consumed)
            statusMessage.value = if (rolledBack) {
                "Action undone"
            } else {
                "Unable to undo: record changed"
            }
        }
    }

    fun dismissUndoTicket() {
        invalidateUndoState()
    }

    /** Executes One-Tap Monthly Cycle Reset (#3), invalidating any pending Undo ticket first. */
    fun confirmCycleReset() {
        if (blockIfSandboxActive()) return
        val preview = uiState.value.cycleResetPreview
        if (!preview.hasChanges) {
            statusMessage.value = "Cycle is already fresh"
            return
        }
        viewModelScope.launch {
            invalidateUndoState()
            repository.resetMonthlyCycle()
            statusMessage.value = "Started new monthly cycle"
        }
    }

    fun addAccount(name: String, institution: String, type: AccountType, balanceDollars: Double, reservedDollars: Double) {
        if (blockIfSandboxActive()) return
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
            invalidateUndoState()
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
                SavingsGoalEntity(
                    name = name.trim(),
                    targetAmountCents = (targetDollars * 100.0).roundToLong().coerceAtLeast(0L),
                    monthlyContributionCents = (monthlyDollars * 100.0).roundToLong().coerceAtLeast(0L)
                )
            )
            statusMessage.value = "Added savings goal $name"
        }
    }

    fun toggleSavingsGoalPause(goal: SavingsGoalEntity) {
        viewModelScope.launch { repository.toggleSavingsGoalPause(goal) }
    }

    fun contributeToSavingsGoal(goalId: Long, fromAccountId: Long, amountDollars: Double) {
        val cents = (amountDollars * 100.0).roundToLong()
        if (cents <= 0L) return
        viewModelScope.launch {
            invalidateUndoState()
            val ticket = repository.contributeToSavingsGoal(goalId, fromAccountId, cents)
            if (ticket != null) {
                issueUndoTicket(ticket)
            } else {
                statusMessage.value = "Contribution skipped (use a checking or cash account)"
            }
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
            invalidateUndoState()
            val ticket = repository.logDebtPayment(debtId, fromAccountId, cents)
            if (ticket != null) {
                issueUndoTicket(ticket)
            } else {
                statusMessage.value = "Unable to log debt payment"
            }
        }
    }

    fun setExtraDebtPayment(cents: Long) {
        extraDebtCents.value = cents.coerceAtLeast(0L)
    }

    fun updateDaysUntilPayday(days: Int) {
        viewModelScope.launch {
            repository.updateSettings {
                it.copy(
                    paydayScheduleType = PaydayScheduleType.MANUAL,
                    daysUntilNextPayday = days.coerceIn(1, 31)
                )
            }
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
                val report = aiEngine.analyzeStatement(state.settings, rawCsv, defaultAccountId, state.merchantRules)
                statementReport.value = report
                if (importIntoLedger && report.parsed.transactions.isNotEmpty()) {
                    val plan = TransactionReconciler.reconcile(
                        incoming = report.parsed.transactions,
                        existing = state.transactions
                    )
                    val nonDuplicateCandidates = plan.newTransactions + plan.whimMatches.map { it.incomingTransaction }
                    val billMatches = BillAutoMatcher.findAutoMatches(state.bills, nonDuplicateCandidates)
                    pendingImportPreviewFlow.value = PendingImportPreview(
                        reconciliationPlan = plan,
                        billMatches = billMatches,
                        matchedRuleIds = report.parsed.matchedRuleIds
                    )
                }
            } finally {
                isAiBusy.value = false
            }
        }
    }

    /** Commits the user-confirmed reconciliation & bill-match preview atomically (#9 + #10). */
    fun confirmPendingImport(selectedWhimIds: Set<Long>, selectedBillIds: Set<Long>) {
        val preview = pendingImportPreviewFlow.value ?: return
        pendingImportPreviewFlow.value = null
        viewModelScope.launch {
            invalidateUndoState()
            val confirmedWhims = preview.reconciliationPlan.whimMatches.filter { it.whimTransaction.id in selectedWhimIds }
            val uncheckedWhimIncoming = preview.reconciliationPlan.whimMatches
                .filter { it.whimTransaction.id !in selectedWhimIds }
                .map { it.incomingTransaction }
            val confirmedBills = preview.billMatches
                .filter { it.bill.id in selectedBillIds }
                .associate { it.bill.id to it.matchedTransaction.epochMs }

            val summary = repository.applyImportReconciliationPlan(
                newTransactions = preview.reconciliationPlan.newTransactions + uncheckedWhimIncoming,
                confirmedWhimMatches = confirmedWhims,
                confirmedBillMatches = confirmedBills,
                matchedRuleIds = preview.matchedRuleIds
            )
            statusMessage.value = "Imported ${summary.newTransactionsInserted} new • ${summary.whimsReconciled} reconciled • ${summary.billsAutoMarkedPaid} bills paid"
        }
    }

    fun dismissPendingImport() {
        pendingImportPreviewFlow.value = null
    }

    /** Saves a Smart Bill Auto-Matching rule from the Example Transaction Picker (#10). */
    fun saveBillAutoMatch(billId: Long, matchPattern: String, tolerancePercent: Int, exampleTransactionId: Long?) {
        viewModelScope.launch {
            repository.updateBillAutoMatch(billId, matchPattern, tolerancePercent, exampleTransactionId)
            statusMessage.value = if (matchPattern.isBlank()) {
                "Cleared bill auto-match rule"
            } else {
                "Saved smart bill auto-match rule (±${tolerancePercent.coerceIn(0, 50)}%)"
            }
        }
    }

    /** Teaches the On-Device Merchant Learning Dictionary (#19) & updates existing matching rows. */
    fun recategorizeMerchant(rawMerchant: String, category: String, isFrivolous: Boolean) {
        viewModelScope.launch {
            val updated = repository.recategorizeMerchantAndTransactions(rawMerchant, category, isFrivolous)
            statusMessage.value = "Learned rule for $rawMerchant ($updated tx updated)"
        }
    }

    fun deleteMerchantRule(ruleId: Long) {
        viewModelScope.launch {
            repository.deleteMerchantRule(ruleId)
            statusMessage.value = "Removed learned merchant rule"
        }
    }

    fun clearAllMerchantRules() {
        viewModelScope.launch {
            repository.clearAllMerchantRules()
            statusMessage.value = "Reset all learned merchant rules"
        }
    }

    fun askLocalAi(question: String) {
        if (question.isBlank() || isAiBusy.value) return
        viewModelScope.launch {
            isAiBusy.value = true
            secondOpinionResponse.value = null
            try {
                val state = uiState.value
                aiChatResponse.value = aiEngine.askFinanceQuestion(
                    question = question,
                    settings = state.settings,
                    breakdown = state.breakdown,
                    debts = state.debts,
                    transactions = state.transactions,
                    riskProfile = state.settings.aiRiskProfile
                )
            } finally {
                isAiBusy.value = false
            }
        }
    }

    /**
     * Re-evaluates the exact last AI Coach question under an alternative [AiRiskProfile]
     * ("Get a Second Opinion") and displays it alongside the primary answer for comparison.
     */
    fun requestSecondOpinion(targetProfile: AiRiskProfile) {
        val lastQuestion = aiChatResponse.value?.question?.takeIf { it.isNotBlank() } ?: return
        if (isAiBusy.value) return
        viewModelScope.launch {
            isAiBusy.value = true
            try {
                val state = uiState.value
                secondOpinionResponse.value = aiEngine.askFinanceQuestion(
                    question = lastQuestion,
                    settings = state.settings,
                    breakdown = state.breakdown,
                    debts = state.debts,
                    transactions = state.transactions,
                    riskProfile = targetProfile
                )
            } finally {
                isAiBusy.value = false
            }
        }
    }

    /** Persists the user's default Local AI recommendation risk lens in encrypted Tink settings. */
    fun setDefaultAiRiskProfile(profile: AiRiskProfile) {
        if (blockIfSandboxActive()) return
        viewModelScope.launch {
            repository.updateSettings { it.copy(aiRiskProfile = profile) }
            statusMessage.value = "Default AI lens set to ${profile.label}"
        }
    }

    fun saveUserProfile(profile: UserProfileEntity) {
        viewModelScope.launch {
            repository.saveUserProfile(profile)
            statusMessage.value = "Profile updated in encrypted vault"
        }
    }

    fun clearStatusMessage() {
        statusMessage.value = null
    }

    fun resetToEmptyState() {
        if (blockIfSandboxActive()) return
        viewModelScope.launch {
            invalidateUndoState()
            repository.clearAllData()
            statusMessage.value = "Cleared demo data. Add your real accounts or import a CSV."
        }
    }

    private fun issueUndoTicket(ticket: UndoTicket) {
        undoTicketManager.issue(ticket)
        activeUndoTicketFlow.value = ticket
    }

    private fun invalidateUndoState() {
        undoTicketManager.invalidateAll()
        activeUndoTicketFlow.value = null
    }

    private data class CoreFinanceBundle(
        val accounts: List<AccountEntity>,
        val transactions: List<TransactionEntity>,
        val budgets: List<BudgetCategoryEntity>,
        val bills: List<RecurringBillEntity>,
        val debts: List<DebtEntity>,
        val savingsGoals: List<SavingsGoalEntity> = emptyList()
    )

    class Factory(
        private val repository: FinanceRepository,
        private val aiEngine: LocalAiEngine,
        private val selfTestRunner: HardwareSelfTestRunner? = null
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return WhimSafeViewModel(repository, aiEngine, selfTestRunner) as T
        }
    }
}
