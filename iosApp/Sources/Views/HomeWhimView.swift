// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI
import WhimSafeCore

struct HomeWhimView: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @State private var impulseInput: String = "50"

    private let quickAmounts: [Int64] = [1_000, 2_500, 5_000, 10_000]

    private var parsedImpulseCents: Int64 {
        let cleaned = impulseInput.replacingOccurrences(of: "$", with: "").replacingOccurrences(of: ",", with: "")
        guard let dollars = Double(cleaned), dollars >= 0 else { return 0 }
        return Int64((dollars * 100.0).rounded())
    }

    var body: some View {
        let b = appState.breakdown
        let evaluation = appState.evaluateImpulse(cents: parsedImpulseCents)
        let masked = appState.privacyMasked

        ScrollView {
            VStack(spacing: 16) {
                // Hero Safe-to-Spend Card
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Text("Safe-to-Spend Whim Balance")
                            .font(.subheadline.weight(.medium))
                            .foregroundStyle(WhimSafeTheme.silverBorder)
                        Spacer()
                        Text("\(b.daysUntilPayday)d to payday")
                            .font(.caption.weight(.semibold))
                            .padding(.horizontal, 10)
                            .padding(.vertical, 4)
                            .background(WhimSafeTheme.electricCyan.opacity(0.2))
                            .foregroundStyle(WhimSafeTheme.electricCyan)
                            .clipShape(Capsule())
                    }
                    Text(WhimSafeCurrency.format(cents: b.safeToSpendWhimCents, masked: masked))
                        .font(.system(size: 38, weight: .bold, design: .rounded))
                        .foregroundStyle(.white)
                    Text("Daily allowance: \(WhimSafeCurrency.format(cents: b.dailyWhimAllowanceCents, masked: masked))/day")
                        .font(.subheadline)
                        .foregroundStyle(WhimSafeTheme.electricCyan)
                }
                .padding(20)
                .frame(maxWidth: .infinity, alignment: .leading)
                .background(WhimSafeTheme.deepBlueHero)
                .clipShape(RoundedRectangle(cornerRadius: 20))

                // Quick-Amount Impulse Checker
                VStack(alignment: .leading, spacing: 12) {
                    Text("Impulse Check")
                        .font(.headline)
                        .foregroundStyle(WhimSafeTheme.midnightInk)

                    HStack(spacing: 8) {
                        ForEach(quickAmounts, id: \.self) { cents in
                            Button("$\(cents / 100)") {
                                impulseInput = "\(cents / 100)"
                            }
                            .buttonStyle(.bordered)
                            .tint(parsedImpulseCents == cents ? WhimSafeTheme.electricCyan : WhimSafeTheme.mutedSlate)
                        }
                    }

                    TextField("Enter price (e.g. 45.00)", text: $impulseInput)
                        .keyboardType(.decimalPad)
                        .textFieldStyle(.roundedBorder)

                    VerdictCard(evaluation: evaluation, masked: masked)
                }
                .padding(16)
                .background(WhimSafeTheme.slateCard)
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(WhimSafeTheme.silverBorder, lineWidth: 1))

                // Collapsible Balance Breakdown Waterfall (collapsed by default per decision #7)
                VStack(alignment: .leading, spacing: 10) {
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            appState.waterfallExpanded.toggle()
                        }
                    } label: {
                        HStack {
                            Text("Balance Breakdown Waterfall")
                                .font(.headline)
                                .foregroundStyle(WhimSafeTheme.midnightInk)
                            Spacer()
                            Image(systemName: appState.waterfallExpanded ? "chevron.up" : "chevron.down")
                                .foregroundStyle(WhimSafeTheme.mutedSlate)
                        }
                    }
                    if appState.waterfallExpanded {
                        Divider()
                        WaterfallRow(label: "Spendable Liquid Cash", cents: b.totalLiquidCashCents, masked: masked)
                        WaterfallRow(label: "Account Reserves", cents: -b.accountReservesCents, masked: masked)
                        WaterfallRow(label: "Unpaid Bills", cents: -b.unpaidBillsCents, masked: masked)
                        WaterfallRow(label: "Unpaid Debt Minimums", cents: -b.unpaidDebtMinimumsCents, masked: masked)
                        WaterfallRow(label: "Remaining Needs Budget", cents: -b.remainingNeedsBudgetCents, masked: masked)
                        WaterfallRow(label: "Savings Goal Allocations", cents: -b.savingsGoalDeductionsCents, masked: masked)
                        WaterfallRow(label: "Safety Cushion", cents: -b.safetyCushionCents, masked: masked)
                    } else {
                        Text("Tap to inspect reserves, bills, debt minimums, needs & savings deductions.")
                            .font(.caption)
                            .foregroundStyle(WhimSafeTheme.mutedSlate)
                    }
                }
                .padding(16)
                .background(WhimSafeTheme.slateCard)
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(WhimSafeTheme.silverBorder, lineWidth: 1))

                // Free Cash by Account
                VStack(alignment: .leading, spacing: 10) {
                    Text("Free Cash by Account")
                        .font(.headline)
                        .foregroundStyle(WhimSafeTheme.midnightInk)
                    if b.accountCushions.isEmpty {
                        Text("No spendable accounts yet.")
                            .font(.subheadline)
                            .foregroundStyle(WhimSafeTheme.mutedSlate)
                    } else {
                        ForEach(b.accountCushions, id: \.account.id) { cushion in
                            HStack {
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(cushion.account.name)
                                        .font(.subheadline.weight(.semibold))
                                    Text(cushion.account.institution)
                                        .font(.caption)
                                        .foregroundStyle(WhimSafeTheme.mutedSlate)
                                }
                                Spacer()
                                Text(WhimSafeCurrency.format(cents: cushion.freeToSpendCents, masked: masked))
                                    .font(.subheadline.bold())
                            }
                            .padding(.vertical, 4)
                        }
                    }
                }
                .padding(16)
                .background(WhimSafeTheme.slateCard)
                .clipShape(RoundedRectangle(cornerRadius: 16))
                .overlay(RoundedRectangle(cornerRadius: 16).stroke(WhimSafeTheme.silverBorder, lineWidth: 1))
            }
            .padding(16)
        }
        .background(WhimSafeTheme.brushedSilverSurface)
    }
}

private struct VerdictCard: View {
    let evaluation: SharedImpulseEvaluation
    let masked: Bool

    private var tint: Color {
        switch evaluation.verdict {
        case .safeYes: return WhimSafeTheme.electricCyan
        case .cautionTight: return WhimSafeTheme.amberCaution
        case .waitNo: return WhimSafeTheme.coralDanger
        default: return WhimSafeTheme.mutedSlate
        }
    }

    private var background: Color {
        switch evaluation.verdict {
        case .safeYes: return WhimSafeTheme.iceCyanContainer
        case .cautionTight: return WhimSafeTheme.amberContainer
        case .waitNo: return WhimSafeTheme.coralContainer
        default: return WhimSafeTheme.brushedSilverSurface
        }
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(evaluation.headline)
                .font(.subheadline.bold())
                .foregroundStyle(WhimSafeTheme.midnightInk)
            Text(evaluation.detail)
                .font(.caption)
                .foregroundStyle(WhimSafeTheme.mutedSlate)
            Text("Remaining after purchase: \(WhimSafeCurrency.format(cents: evaluation.remainingWhimAfterCents, masked: masked))")
                .font(.caption.weight(.semibold))
                .foregroundStyle(tint)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(background)
        .clipShape(RoundedRectangle(cornerRadius: 12))
    }
}

private struct WaterfallRow: View {
    let label: String
    let cents: Int64
    let masked: Bool

    var body: some View {
        HStack {
            Text(label)
                .font(.subheadline)
                .foregroundStyle(WhimSafeTheme.mutedSlate)
            Spacer()
            Text(WhimSafeCurrency.format(cents: cents, masked: masked))
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(cents < 0 ? WhimSafeTheme.coralDanger : WhimSafeTheme.midnightInk)
        }
    }
}
