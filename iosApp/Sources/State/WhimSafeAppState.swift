// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import Foundation
import WhimSafeCore

/// SwiftUI ObservableObject backed 100% by KMP `WhimSafeCore` domain, AI, backup/merge, and security engines.
@MainActor
public final class WhimSafeAppState: ObservableObject {
    @Published public var hasCompletedOnboarding: Bool = false
    @Published public var privacyMasked: Bool = false
    @Published public var waterfallExpanded: Bool = false
    @Published public var selectedRiskProfile: SharedAiRiskProfile = .mediumRisk
    @Published public var lastVaultMessage: String?

    @Published public var accounts: [SharedAccount] = []
    @Published public var bills: [SharedRecurringBill] = []
    @Published public var debts: [SharedDebt] = []
    @Published public var budgets: [SharedBudgetCategory] = []
    @Published public var savingsGoals: [SharedSavingsGoal] = []
    @Published public var coolOffItems: [SharedCoolOffItem] = []
    @Published public var merchantRules: [SharedMerchantRule] = []
    @Published public var transactions: [SharedTransaction] = []
    @Published public var impulseDecisions: [SharedImpulseDecision] = []
    @Published public var settings: SharedFinanceSettings = SharedFinanceSettings(
        monthlyNetIncomeCents: 490_000,
        daysUntilNextPayday: 10,
        safetyCushionCents: 25_000,
        localLlmModelPath: "gemma3-1b-it-int4.task",
        preferredAiMode: "AUTO_LOCAL",
        paydayScheduleType: .manual,
        paydayAnchorDateIso: "",
        adjustPaydayForWeekends: true,
        waterfallExpanded: false,
        aiRiskProfile: .mediumRisk
    )

    public init() {
        if let saved = try? EncryptedVaultStore.shared.load() {
            applySnapshotInMemory(saved)
            hasCompletedOnboarding = true
        }
    }

    public var breakdown: SharedBalanceBreakdown {
        WhimBalanceCalculator.shared.calculate(
            accounts: accounts,
            bills: bills,
            debts: debts,
            budgets: budgets,
            settings: settings,
            savingsGoals: savingsGoals
        )
    }

    public func evaluateImpulse(cents: Int64) -> SharedImpulseEvaluation {
        WhimBalanceCalculator.shared.evaluateImpulseBuy(
            amountCents: cents,
            breakdown: breakdown,
            debts: debts
        )
    }

    public func payoffComparison(extraMonthlyCents: Int64) -> SharedPayoffComparison {
        DebtPayoffCalculator.shared.compareStrategies(
            debts: debts,
            extraMonthlyPaymentCents: extraMonthlyCents
        )
    }

    public var leakReport: SharedLeakCatcherReport {
        LeakCatcherEngine.shared.analyze(
            transactions: transactions,
            budgets: budgets,
            debts: debts,
            impulseDecisions: impulseDecisions
        )
    }

    public func askLocalAi(question: String, profile: SharedAiRiskProfile? = nil) -> String {
        LocalFinancialAnalyzer.shared.answerQuickQuestion(
            question: question,
            breakdown: breakdown,
            debts: debts,
            transactions: transactions,
            riskProfile: profile ?? selectedRiskProfile
        )
    }

    // MARK: - Snapshot & Encrypted Persistence

    public func toSnapshot() -> SharedVaultSnapshot {
        SharedVaultSnapshot(
            schemaVersion: SharedVaultSnapshot.companion.CURRENT_SCHEMA_VERSION,
            exportedAtEpochMs: Int64(Date().timeIntervalSince1970 * 1000),
            accounts: accounts,
            transactions: transactions,
            budgets: budgets,
            bills: bills,
            debts: debts,
            savingsGoals: savingsGoals,
            coolOffItems: coolOffItems,
            merchantRules: merchantRules,
            impulseDecisions: impulseDecisions,
            settings: settings
        )
    }

    private func applySnapshotInMemory(_ snapshot: SharedVaultSnapshot) {
        accounts = snapshot.accounts
        transactions = snapshot.transactions
        budgets = snapshot.budgets
        bills = snapshot.bills
        debts = snapshot.debts
        savingsGoals = snapshot.savingsGoals
        coolOffItems = snapshot.coolOffItems
        merchantRules = snapshot.merchantRules
        impulseDecisions = snapshot.impulseDecisions
        settings = snapshot.settings
        waterfallExpanded = snapshot.settings.waterfallExpanded
        selectedRiskProfile = snapshot.settings.aiRiskProfile
    }

    public func applySnapshot(_ snapshot: SharedVaultSnapshot) {
        applySnapshotInMemory(snapshot)
        do {
            try EncryptedVaultStore.shared.save(snapshot: snapshot)
        } catch {
            lastVaultMessage = "Vault save warning: \(error.localizedDescription)"
        }
    }

    // MARK: - .whimsafe Backup Export, Decrypt & Intelligent Merge

    public func exportEncryptedBackup(passphrase: String) throws -> Data {
        let chars = passphrase.toKotlinCharArray()
        let bytes = try VaultBackupCrypto.shared.encryptSnapshot(snapshot: toSnapshot(), passphrase: chars)
        return bytes.toData()
    }

    public func decryptBackup(data: Data, passphrase: String) throws -> SharedVaultSnapshot {
        let chars = passphrase.toKotlinCharArray()
        return try VaultBackupCrypto.shared.decryptSnapshot(
            containerBytes: data.toKotlinByteArray(),
            passphrase: chars
        )
    }

    public func previewMerge(
        incoming: SharedVaultSnapshot,
        policy: SharedVaultMergeConflictPolicy
    ) -> SharedVaultMergePlan {
        VaultMergeEngine.shared.merge(current: toSnapshot(), incoming: incoming, policy: policy)
    }

    public func commitRestore(
        incoming: SharedVaultSnapshot,
        mode: SharedVaultRestoreMode,
        policy: SharedVaultMergeConflictPolicy
    ) {
        switch mode {
        case .intelligentMerge:
            let plan = previewMerge(incoming: incoming, policy: policy)
            applySnapshot(plan.mergedSnapshot)
            lastVaultMessage = "Merged vault: \(plan.summaryLine())"
        case .replaceAll:
            applySnapshot(incoming)
            lastVaultMessage = "Replaced vault (\(incoming.totalRecordCount) records)."
        default:
            let plan = previewMerge(incoming: incoming, policy: policy)
            applySnapshot(plan.mergedSnapshot)
            lastVaultMessage = "Merged vault: \(plan.summaryLine())"
        }
    }

    // MARK: - Zero-Data Vault Integrity Checksum

    public var vaultChecksumProof: SharedVaultChecksumProof {
        VaultChecksumService.shared.computeCanonicalProof(
            snapshot: toSnapshot(),
            hmacKeyBytes: nil,
            nowEpochMs: Int64(Date().timeIntervalSince1970 * 1000)
        )
    }

    // MARK: - Monthly Cycle Reset

    public var cycleResetPreview: SharedCycleResetPreview {
        CycleResetEngine.shared.buildPreview(
            accounts: accounts,
            bills: bills,
            debts: debts,
            budgets: budgets,
            savingsGoals: savingsGoals,
            settings: settings
        )
    }

    public func applyMonthlyCycleReset() {
        let resetBills = bills.map { b in
            SharedRecurringBill(
                id: b.id, name: b.name, amountCents: b.amountCents, dueDayOfMonth: b.dueDayOfMonth,
                accountId: b.accountId, isPaidThisCycle: false, isAutoPay: b.isAutoPay,
                matchPattern: b.matchPattern, amountTolerancePercent: b.amountTolerancePercent,
                exampleTransactionId: b.exampleTransactionId, lastAutoMatchedEpochMs: b.lastAutoMatchedEpochMs
            )
        }
        let resetDebts = debts.map { d in
            SharedDebt(
                id: d.id, name: d.name, lender: d.lender, balanceCents: d.balanceCents,
                aprPercent: d.aprPercent, minimumPaymentCents: d.minimumPaymentCents,
                dueDayOfMonth: d.dueDayOfMonth, isPaidThisCycle: false
            )
        }
        let resetBudgets = budgets.map { c in
            SharedBudgetCategory(
                id: c.id, name: c.name, group: c.group,
                monthlyLimitCents: c.monthlyLimitCents, spentThisMonthCents: 0
            )
        }
        let resetGoals = savingsGoals.map { g in
            SharedSavingsGoal(
                id: g.id, name: g.name, targetAmountCents: g.targetAmountCents,
                currentSavedCents: g.currentSavedCents, monthlyContributionCents: g.monthlyContributionCents,
                contributedThisCycleCents: 0, isPaused: g.isPaused,
                deductFromWhimBalance: g.deductFromWhimBalance, targetDateIso: g.targetDateIso
            )
        }
        bills = resetBills
        debts = resetDebts
        budgets = resetBudgets
        savingsGoals = resetGoals
        applySnapshot(toSnapshot())
        lastVaultMessage = "Monthly cycle reset complete."
    }

    // MARK: - CSV Statement Import & Reconciliation

    public func previewCsvImport(
        rawCsv: String,
        accountId: Int64
    ) -> (SharedParsedStatementResult, SharedReconciliationPlan) {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        let parsed = StatementParser.shared.parseCsv(
            rawText: rawCsv,
            targetAccountId: accountId,
            learnedRules: merchantRules,
            nowEpochMs: nowMs
        )
        let plan = TransactionReconciler.shared.reconcile(
            incoming: parsed.transactions,
            existing: transactions,
            dateWindowDays: TransactionReconciler.shared.DEFAULT_DATE_WINDOW_DAYS,
            amountVarianceRatio: TransactionReconciler.shared.DEFAULT_AMOUNT_VARIANCE_RATIO
        )
        return (parsed, plan)
    }

    public func commitCsvImport(plan: SharedReconciliationPlan) {
        var updatedTxs = transactions
        for match in plan.whimMatches where match.autoSelected {
            if let idx = updatedTxs.firstIndex(where: { $0.id == match.whimTransaction.id }) {
                let whim = updatedTxs[idx]
                updatedTxs[idx] = SharedTransaction(
                    id: whim.id,
                    accountId: whim.accountId,
                    merchant: whim.merchant,
                    category: whim.category,
                    amountCents: match.incomingTransaction.amountCents,
                    type: whim.type,
                    isFrivolous: whim.isFrivolous,
                    note: whim.note,
                    epochMs: whim.epochMs,
                    source: .reconciledWhim,
                    isReconciled: true,
                    originalWhimAmountCents: KotlinLong(value: whim.amountCents),
                    importFingerprint: match.incomingTransaction.importFingerprint
                )
            }
        }
        var nextId = (updatedTxs.map(\.id).max() ?? 0) + 1
        for tx in plan.newTransactions {
            updatedTxs.append(
                SharedTransaction(
                    id: nextId,
                    accountId: tx.accountId,
                    merchant: tx.merchant,
                    category: tx.category,
                    amountCents: tx.amountCents,
                    type: tx.type,
                    isFrivolous: tx.isFrivolous,
                    note: tx.note,
                    epochMs: tx.epochMs,
                    source: tx.source,
                    isReconciled: tx.isReconciled,
                    originalWhimAmountCents: tx.originalWhimAmountCents,
                    importFingerprint: tx.importFingerprint
                )
            )
            nextId += 1
        }
        transactions = updatedTxs
        applySnapshot(toSnapshot())
        lastVaultMessage = "Imported \(plan.newTransactions.count) new • skipped \(plan.exactDuplicatesSkipped) duplicates."
    }

    // MARK: - Onboarding & Sample Profile

    public func startEmptyVault() {
        hasCompletedOnboarding = true
    }

    public func loadAlphaSampleProfile() {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        accounts = [
            SharedAccount(
                id: 1, name: "Primary Checking", institution: "Northstar Bank",
                type: .checking, balanceCents: 315_000, reservedCents: 20_000,
                creditLimitCents: 0, includeInWhimBalance: true, lastSyncedEpochMs: nowMs
            ),
            SharedAccount(
                id: 2, name: "Emergency Savings", institution: "Northstar Bank",
                type: .savings, balanceCents: 450_000, reservedCents: 0,
                creditLimitCents: 0, includeInWhimBalance: false, lastSyncedEpochMs: nowMs
            )
        ]
        bills = [
            SharedRecurringBill(
                id: 1, name: "Rent", amountCents: 135_000, dueDayOfMonth: 1,
                accountId: 1, isPaidThisCycle: false, isAutoPay: true,
                matchPattern: "rent", amountTolerancePercent: 5,
                exampleTransactionId: nil, lastAutoMatchedEpochMs: nil
            ),
            SharedRecurringBill(
                id: 2, name: "Fiber Internet", amountCents: 7_000, dueDayOfMonth: 14,
                accountId: 1, isPaidThisCycle: false, isAutoPay: true,
                matchPattern: "fiber", amountTolerancePercent: 10,
                exampleTransactionId: nil, lastAutoMatchedEpochMs: nil
            )
        ]
        debts = [
            SharedDebt(
                id: 1, name: "Sapphire Visa", lender: "Chase", balanceCents: 280_000,
                aprPercent: 22.99, minimumPaymentCents: 9_500, dueDayOfMonth: 18, isPaidThisCycle: false
            ),
            SharedDebt(
                id: 2, name: "Auto Loan", lender: "Local CU", balanceCents: 640_000,
                aprPercent: 5.9, minimumPaymentCents: 24_000, dueDayOfMonth: 22, isPaidThisCycle: true
            )
        ]
        budgets = [
            SharedBudgetCategory(id: 1, name: "Groceries", group: .needs, monthlyLimitCents: 45_000, spentThisMonthCents: 22_000),
            SharedBudgetCategory(id: 2, name: "Dining & Coffee", group: .wants, monthlyLimitCents: 25_000, spentThisMonthCents: 16_500)
        ]
        savingsGoals = [
            SharedSavingsGoal(
                id: 1, name: "Summer Travel", targetAmountCents: 200_000, currentSavedCents: 60_000,
                monthlyContributionCents: 20_000, contributedThisCycleCents: 5_000,
                isPaused: false, deductFromWhimBalance: true, targetDateIso: "2027-07-01"
            )
        ]
        coolOffItems = []
        merchantRules = []
        transactions = [
            SharedTransaction(
                id: 1, accountId: 1, merchant: "SQ *Corner Cafe #104", category: "Dining & Coffee",
                amountCents: 650, type: .expense, isFrivolous: true, note: "Latte",
                epochMs: nowMs - 86_400_000, source: .importedStatement, isReconciled: false,
                originalWhimAmountCents: nil, importFingerprint: ""
            ),
            SharedTransaction(
                id: 2, accountId: 1, merchant: "SQ *Corner Cafe #104", category: "Dining & Coffee",
                amountCents: 725, type: .expense, isFrivolous: true, note: "Pastry + Coffee",
                epochMs: nowMs - 172_800_000, source: .importedStatement, isReconciled: false,
                originalWhimAmountCents: nil, importFingerprint: ""
            ),
            SharedTransaction(
                id: 3, accountId: 1, merchant: "StreamBox", category: "Subscriptions",
                amountCents: 1_599, type: .expense, isFrivolous: true, note: "Monthly plan",
                epochMs: nowMs - 259_200_000, source: .importedStatement, isReconciled: false,
                originalWhimAmountCents: nil, importFingerprint: ""
            )
        ]
        impulseDecisions = [
            SharedImpulseDecision(
                id: 1, itemName: "Noise Headphones", amountCents: 18_000,
                skippedAndSaved: true, recommendedAccount: "Primary Checking",
                epochMs: nowMs - 86_400_000
            )
        ]
        hasCompletedOnboarding = true
        applySnapshot(toSnapshot())
    }
}
