// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import Foundation
import WhimSafeCore

/// SwiftUI ObservableObject backed 100% by KMP `WhimSafeCore` domain, AI, and security engines.
@MainActor
public final class WhimSafeAppState: ObservableObject {
    @Published public var hasCompletedOnboarding: Bool = false
    @Published public var privacyMasked: Bool = false
    @Published public var waterfallExpanded: Bool = false
    @Published public var selectedRiskProfile: SharedAiRiskProfile = .mediumRisk

    @Published public var accounts: [SharedAccount] = []
    @Published public var bills: [SharedRecurringBill] = []
    @Published public var debts: [SharedDebt] = []
    @Published public var budgets: [SharedBudgetCategory] = []
    @Published public var savingsGoals: [SharedSavingsGoal] = []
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

    public init() {}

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

    public func startEmptyVault() {
        hasCompletedOnboarding = true
    }

    /// Loads deterministic PII-free sample data for local previews and alpha testing.
    public func loadAlphaSampleProfile() {
        let nowMs = Int64(Date().timeIntervalSince1970 * 1000)
        accounts = [
            SharedAccount(
                id: 1,
                name: "Primary Checking",
                institution: "Northstar Bank",
                type: .checking,
                balanceCents: 315_000,
                reservedCents: 20_000,
                creditLimitCents: 0,
                includeInWhimBalance: true,
                lastSyncedEpochMs: nowMs
            ),
            SharedAccount(
                id: 2,
                name: "Emergency Savings",
                institution: "Northstar Bank",
                type: .savings,
                balanceCents: 450_000,
                reservedCents: 0,
                creditLimitCents: 0,
                includeInWhimBalance: false,
                lastSyncedEpochMs: nowMs
            )
        ]
        bills = [
            SharedRecurringBill(
                id: 1,
                name: "Rent",
                amountCents: 135_000,
                dueDayOfMonth: 1,
                accountId: 1,
                isPaidThisCycle: false,
                isAutoPay: true,
                matchPattern: "rent",
                amountTolerancePercent: 5,
                exampleTransactionId: nil,
                lastAutoMatchedEpochMs: nil
            ),
            SharedRecurringBill(
                id: 2,
                name: "Fiber Internet",
                amountCents: 7_000,
                dueDayOfMonth: 14,
                accountId: 1,
                isPaidThisCycle: false,
                isAutoPay: true,
                matchPattern: "fiber",
                amountTolerancePercent: 10,
                exampleTransactionId: nil,
                lastAutoMatchedEpochMs: nil
            )
        ]
        debts = [
            SharedDebt(
                id: 1,
                name: "Sapphire Visa",
                lender: "Chase",
                balanceCents: 280_000,
                aprPercent: 22.99,
                minimumPaymentCents: 9_500,
                dueDayOfMonth: 18,
                isPaidThisCycle: false
            ),
            SharedDebt(
                id: 2,
                name: "Auto Loan",
                lender: "Local CU",
                balanceCents: 640_000,
                aprPercent: 5.9,
                minimumPaymentCents: 24_000,
                dueDayOfMonth: 22,
                isPaidThisCycle: true
            )
        ]
        budgets = [
            SharedBudgetCategory(
                id: 1,
                name: "Groceries",
                group: .needs,
                monthlyLimitCents: 45_000,
                spentThisMonthCents: 22_000
            ),
            SharedBudgetCategory(
                id: 2,
                name: "Dining & Coffee",
                group: .wants,
                monthlyLimitCents: 25_000,
                spentThisMonthCents: 16_500
            )
        ]
        savingsGoals = [
            SharedSavingsGoal(
                id: 1,
                name: "Summer Travel",
                targetAmountCents: 200_000,
                currentSavedCents: 60_000,
                monthlyContributionCents: 20_000,
                contributedThisCycleCents: 5_000,
                isPaused: false,
                deductFromWhimBalance: true,
                targetDateIso: "2027-07-01"
            )
        ]
        transactions = [
            SharedTransaction(
                id: 1,
                accountId: 1,
                merchant: "SQ *Corner Cafe #104",
                category: "Dining & Coffee",
                amountCents: 650,
                type: .expense,
                isFrivolous: true,
                note: "Latte",
                epochMs: nowMs - 86_400_000,
                source: .importedStatement,
                isReconciled: false,
                originalWhimAmountCents: nil,
                importFingerprint: ""
            ),
            SharedTransaction(
                id: 2,
                accountId: 1,
                merchant: "SQ *Corner Cafe #104",
                category: "Dining & Coffee",
                amountCents: 725,
                type: .expense,
                isFrivolous: true,
                note: "Pastry + Coffee",
                epochMs: nowMs - 172_800_000,
                source: .importedStatement,
                isReconciled: false,
                originalWhimAmountCents: nil,
                importFingerprint: ""
            ),
            SharedTransaction(
                id: 3,
                accountId: 1,
                merchant: "StreamBox",
                category: "Subscriptions",
                amountCents: 1_599,
                type: .expense,
                isFrivolous: true,
                note: "Monthly plan",
                epochMs: nowMs - 259_200_000,
                source: .importedStatement,
                isReconciled: false,
                originalWhimAmountCents: nil,
                importFingerprint: ""
            )
        ]
        impulseDecisions = [
            SharedImpulseDecision(
                id: 1,
                itemName: "Noise Headphones",
                amountCents: 18_000,
                skippedAndSaved: true,
                recommendedAccount: "Primary Checking",
                epochMs: nowMs - 86_400_000
            )
        ]
        hasCompletedOnboarding = true
    }
}
