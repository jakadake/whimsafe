// Copyright (c) 2026 Jacob Haapoja. Created 2026-12-03. All rights reserved.

import SwiftUI
import WhimSafeCore

struct AccountsView: View {
    @EnvironmentObject private var appState: WhimSafeAppState

    var body: some View {
        List(appState.accounts, id: \.id) { acct in
            HStack {
                VStack(alignment: .leading, spacing: 2) {
                    Text(acct.name).font(.headline)
                    Text("\(acct.institution) • \(acct.type.name)")
                        .font(.caption)
                        .foregroundStyle(WhimSafeTheme.mutedSlate)
                }
                Spacer()
                VStack(alignment: .trailing, spacing: 2) {
                    Text(WhimSafeCurrency.format(cents: acct.balanceCents, masked: appState.privacyMasked))
                        .font(.subheadline.bold())
                    if acct.reservedCents > 0 {
                        Text("Reserve \(WhimSafeCurrency.format(cents: acct.reservedCents, masked: appState.privacyMasked))")
                            .font(.caption2)
                            .foregroundStyle(WhimSafeTheme.mutedSlate)
                    }
                }
            }
        }
        .overlay {
            if appState.accounts.isEmpty {
                ContentUnavailableView("No Accounts", systemImage: "building.columns", description: Text("Load the sample profile or add accounts in Phase iOS-4."))
            }
        }
    }
}

struct BudgetsAndLeaksView: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @State private var segment: Int = 0

    var body: some View {
        VStack {
            Picker("Section", selection: $segment) {
                Text("Budgets").tag(0)
                Text("Leaks").tag(1)
            }
            .pickerStyle(.segmented)
            .padding(.horizontal)
            .padding(.top, 8)

            if segment == 0 {
                List {
                    Section("Budgets") {
                        ForEach(appState.budgets, id: \.id) { budget in
                            HStack {
                                VStack(alignment: .leading) {
                                    Text(budget.name).font(.subheadline.weight(.semibold))
                                    Text(budget.group.name).font(.caption).foregroundStyle(WhimSafeTheme.mutedSlate)
                                }
                                Spacer()
                                Text("\(WhimSafeCurrency.format(cents: budget.spentThisMonthCents, masked: appState.privacyMasked)) / \(WhimSafeCurrency.format(cents: budget.monthlyLimitCents, masked: appState.privacyMasked))")
                                    .font(.caption.bold())
                            }
                        }
                    }
                    Section("Upcoming Bills") {
                        ForEach(appState.bills, id: \.id) { bill in
                            HStack {
                                Text(bill.name)
                                Spacer()
                                Text(WhimSafeCurrency.format(cents: bill.amountCents, masked: appState.privacyMasked))
                                    .font(.subheadline.weight(.semibold))
                            }
                        }
                    }
                }
            } else {
                let report = appState.leakReport
                List {
                    Section("Leak Summary") {
                        HStack {
                            Text("Monthly Leaks")
                            Spacer()
                            Text(WhimSafeCurrency.format(cents: report.totalLeakCents, masked: appState.privacyMasked)).bold()
                        }
                        HStack {
                            Text("Annualized Drain")
                            Spacer()
                            Text(WhimSafeCurrency.format(cents: report.annualizedLeakCents, masked: appState.privacyMasked))
                                .foregroundStyle(WhimSafeTheme.coralDanger)
                        }
                        HStack {
                            Text("Resisted Savings")
                            Spacer()
                            Text(WhimSafeCurrency.format(cents: report.resistedSavingsCents, masked: appState.privacyMasked))
                                .foregroundStyle(WhimSafeTheme.electricCyan)
                        }
                    }
                    if !report.habitTraps.isEmpty {
                        Section("Habit Traps") {
                            ForEach(report.habitTraps, id: \.normalizedKey) { trap in
                                HStack {
                                    Text("\(trap.merchant) (\(trap.visitCount)x)")
                                    Spacer()
                                    Text(WhimSafeCurrency.format(cents: trap.totalSpentCents, masked: appState.privacyMasked))
                                }
                            }
                        }
                    }
                    if !report.mitigationTips.isEmpty {
                        Section("Mitigation Tips") {
                            ForEach(report.mitigationTips, id: \.title) { tip in
                                VStack(alignment: .leading, spacing: 4) {
                                    Text(tip.title).font(.subheadline.weight(.semibold))
                                    Text(tip.detail).font(.caption).foregroundStyle(WhimSafeTheme.mutedSlate)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

struct DebtsView: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @State private var extraDollars: Double = 200

    var body: some View {
        let comp = appState.payoffComparison(extraMonthlyCents: Int64(extraDollars * 100))
        List {
            Section("Avalanche vs Snowball Simulator") {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Extra monthly payment: \(WhimSafeCurrency.format(cents: Int64(extraDollars * 100), masked: appState.privacyMasked))")
                        .font(.subheadline.weight(.semibold))
                    Slider(value: $extraDollars, in: 0...1000, step: 25)
                        .tint(WhimSafeTheme.electricCyan)
                    if comp.avalanche.isPayoffPossible {
                        Text("Avalanche: \(comp.avalanche.monthsToDebtFree) mo • Saves \(WhimSafeCurrency.format(cents: comp.interestSavedByAvalancheCents, masked: appState.privacyMasked)) vs Snowball")
                            .font(.caption.bold())
                            .foregroundStyle(WhimSafeTheme.electricCyan)
                    } else {
                        Text("Warning: Payments do not cover monthly interest.")
                            .font(.caption.bold())
                            .foregroundStyle(WhimSafeTheme.coralDanger)
                    }
                }
                .padding(.vertical, 4)
            }

            Section("Active Debts") {
                ForEach(appState.debts, id: \.id) { debt in
                    HStack {
                        VStack(alignment: .leading) {
                            Text(debt.name).font(.subheadline.weight(.semibold))
                            Text("\(debt.lender) • \(String(format: "%.2f", debt.aprPercent))% APR")
                                .font(.caption)
                                .foregroundStyle(WhimSafeTheme.mutedSlate)
                        }
                        Spacer()
                        Text(WhimSafeCurrency.format(cents: debt.balanceCents, masked: appState.privacyMasked))
                            .font(.subheadline.bold())
                    }
                }
            }
        }
    }
}

struct LocalAiCoachView: View {
    @EnvironmentObject private var appState: WhimSafeAppState
    @State private var question: String = "Can I afford a $50 impulse purchase right now?"
    @State private var answer: String = ""

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                VStack(alignment: .leading, spacing: 8) {
                    Text("Get a Second Opinion")
                        .font(.headline)
                    Picker("Risk Profile", selection: $appState.selectedRiskProfile) {
                        Text("Risk-Averse").tag(SharedAiRiskProfile.riskAverse)
                        Text("Medium Risk").tag(SharedAiRiskProfile.mediumRisk)
                        Text("High Risk").tag(SharedAiRiskProfile.highRisk)
                    }
                    .pickerStyle(.segmented)
                    .onChange(of: appState.selectedRiskProfile) { _, _ in
                        answer = appState.askLocalAi(question: question)
                    }
                    Text(appState.selectedRiskProfile.tagline)
                        .font(.caption)
                        .foregroundStyle(WhimSafeTheme.mutedSlate)
                }

                // Starter Chips from :shared AiStarterPrompts
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 8) {
                        ForEach(AiStarterPrompts.shared.ALL, id: \.id) { chip in
                            Button(chip.label) {
                                question = chip.prompt
                                answer = appState.askLocalAi(question: chip.prompt)
                            }
                            .buttonStyle(.bordered)
                            .tint(WhimSafeTheme.electricCyan)
                        }
                    }
                }

                HStack {
                    TextField("Ask Local AI (<10ms on-device)", text: $question)
                        .textFieldStyle(.roundedBorder)
                    Button("Ask") {
                        answer = appState.askLocalAi(question: question)
                    }
                    .buttonStyle(.borderedProminent)
                    .tint(WhimSafeTheme.electricCyan)
                    .foregroundStyle(WhimSafeTheme.midnightInk)
                }

                if !answer.isEmpty {
                    VStack(alignment: .leading, spacing: 6) {
                        Text("\(appState.selectedRiskProfile.label) • Local Fast Engine")
                            .font(.caption.bold())
                            .foregroundStyle(WhimSafeTheme.electricCyan)
                        Text(answer)
                            .font(.subheadline)
                            .foregroundStyle(WhimSafeTheme.midnightInk)
                    }
                    .padding(14)
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .background(WhimSafeTheme.iceCyanContainer)
                    .clipShape(RoundedRectangle(cornerRadius: 14))
                }
            }
            .padding(16)
        }
        .background(WhimSafeTheme.brushedSilverSurface)
        .onAppear {
            if answer.isEmpty {
                answer = appState.askLocalAi(question: question)
            }
        }
    }
}
